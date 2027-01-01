package home.prayerclock;

import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.util.*;
import javax.crypto.Cipher;
import org.json.*;

/** Tells the owner's phone, through a Telegram bot of his own. Pictures and videos wait in a private folder of this app until they are sent, also without internet, and are then gone from here.
    Only the one chat that was opened with the secret link hears anything, and only that chat can ask for something: to see the room live, one photo, to turn Away mode on or off, or to look for an update. */
final class Tell {
  interface Asked { void asked(String what); } // live, photo, away on, away off, update or stop
  interface Safe { String get(); void put(String v); }
  static String API = "https://api.telegram.org";
  static long MOST = 400_000_000;
  private final Safe safe;
  private final File box;
  private final Runnable changed;
  private final Asked asked;
  private JSONObject s;
  private volatile String said = "";
  private volatile boolean busy, over;
  private KeyPair pair;
  private final Object bell = new Object();
  private final java.util.concurrent.atomic.AtomicInteger asking = new java.util.concurrent.atomic.AtomicInteger();

  Tell(Safe safe, File box, Runnable changed, Asked asked) {
    this.asked = asked; this.safe = safe; this.box = box; this.changed = changed;
    try { s = new JSONObject(safe.get()); } catch (Exception e) { s = new JSONObject(); }
    box.mkdirs();
    Thread t = new Thread(this::post, "tell");
    t.setDaemon(true);
    t.start();
  }
  synchronized boolean linked() { return s.has("chat"); }
  /** For the page and the phone. No secret is in it, except the link that opens the bot for the first time. */
  synchronized JSONObject state() throws JSONException {
    JSONObject o = new JSONObject().put("linked", s.has("chat")).put("busy", busy).put("said", said);
    if (s.has("bot")) o.put("bot", s.optString("bot"));
    if (s.has("chat")) o.put("who", s.optString("who"));
    else if (s.has("code")) o.put("link", "https://t.me/" + s.optString("bot") + "?start=" + s.optString("code"));
    int n = 0; String[] l = box.list(); if (l != null) for (String f : l) if (f.endsWith(".json")) n++;
    return o.put("waiting", n);
  }
  private synchronized void keep() { safe.put(s.toString()); }
  synchronized void forget() { s = new JSONObject(); said = ""; busy = false; asking.incrementAndGet(); keep(); File[] l = box.listFiles(); if (l != null) for (File f : l) f.delete(); changed.run(); }
  void end() { over = true; synchronized (bell) { bell.notifyAll(); } }

  // --- getting to know the bot ---

  /** The phone's way here is not locked, so it locks the bot's secret with this before it sends it. */
  synchronized String open() throws Exception {
    if (pair == null) { KeyPairGenerator g = KeyPairGenerator.getInstance("RSA"); g.initialize(2048); pair = g.generateKeyPair(); }
    return ((RSAPublicKey) pair.getPublic()).getModulus().toString(16);
  }
  void token(String locked) {
    int me = asking.incrementAndGet();
    busy = true; said = ""; changed.run();
    new Thread(() -> {
      try {
        String t;
        try {
          Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
          synchronized (this) { c.init(Cipher.DECRYPT_MODE, pair.getPrivate()); }
          byte[] b = new BigInteger(locked, 16).toByteArray(), full = new byte[256];
          int n = Math.min(256, b.length);
          System.arraycopy(b, b.length - n, full, 256 - n, n);
          t = new String(c.doFinal(full), StandardCharsets.UTF_8).trim();
        } catch (Exception e) { fail(me, "That did not arrive whole. Please try again."); return; }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d{6,14}:[A-Za-z0-9_-]{30,60}").matcher(t);
        if (!m.find()) { fail(me, "That does not look like the bot’s code. It is a long one with a : in it, like 123456789:AB…"); return; }
        t = m.group();
        JSONObject r = call(t, "getMe", new JSONObject(), 15_000);
        if (!r.optBoolean("ok")) { fail(me, r.optInt("error_code") == 401 || r.optInt("error_code") == 404 ? "Telegram does not know that code. Copy it again from BotFather." : "Telegram said no. Please try again."); return; }
        byte[] c = new byte[15];
        new SecureRandom().nextBytes(c);
        synchronized (this) {
          if (asking.get() != me) return;
          s = new JSONObject().put("token", t).put("bot", r.getJSONObject("result").optString("username")).put("code", Base64.getUrlEncoder().withoutPadding().encodeToString(c));
          keep();
        }
        busy = false; changed.run();
        call(t, "deleteWebhook", new JSONObject(), 15_000);
        meet(me);
      } catch (Exception e) { fail(me, "Telegram cannot be reached. Is the tablet’s internet on?"); }
    }, "bot").start();
  }
  private void fail(int me, String why) { if (asking.get() != me) return; busy = false; said = why; changed.run(); }
  /** After a restart in the middle of it. */
  void go() { boolean half; synchronized (this) { half = s.has("code") && !s.has("chat"); } if (half) { int me = asking.incrementAndGet(); new Thread(() -> meet(me), "bot").start(); } else if (linked()) { boolean old; synchronized (this) { old = !s.has("keys"); } if (old) { synchronized (this) { try { s.put("keys", 1); } catch (JSONException e) { /* not possible */ } keep(); } put("keys", null, "New: tap “Watch live” below to see your room live from anywhere, or “Photo now” for one photo.", false); } int me = asking.incrementAndGet(); new Thread(() -> ears(me), "ears").start(); } }
  /** Waits for the owner to tap Start in the bot he opened with the secret link. */
  private void meet(int me) {
    String t, code;
    synchronized (this) { t = s.optString("token"); code = s.optString("code"); }
    long from = 0, till = System.currentTimeMillis() + 1_800_000;
    while (!over && asking.get() == me && System.currentTimeMillis() < till) try {
      JSONObject r = call(t, "getUpdates", new JSONObject().put("timeout", 25).put("offset", from).put("allowed_updates", new JSONArray().put("message")), 40_000);
      JSONArray l = r.optJSONArray("result");
      if (l == null) { Thread.sleep(3000); continue; }
      for (int i = 0; i < l.length(); i++) {
        JSONObject u = l.getJSONObject(i), m = u.optJSONObject("message");
        from = Math.max(from, u.optLong("update_id") + 1);
        if (m == null || !m.getJSONObject("chat").optString("type").equals("private") || !MessageDigest.isEqual(m.optString("text").trim().getBytes(StandardCharsets.UTF_8), ("/start " + code).getBytes(StandardCharsets.UTF_8))) continue;
        synchronized (this) {
          if (asking.get() != me) return;
          s.put("chat", m.getJSONObject("chat").getLong("id")).put("who", m.getJSONObject("chat").optString("first_name"));
          s.remove("code");
          s.put("keys", 1);
          keep();
        }
        call(t, "getUpdates", new JSONObject().put("timeout", 0).put("offset", from), 15_000);
        put("keys", null, "Connected. When Away mode is on and someone is in the room, you get a photo here right away, then a video. Tap “Watch live” below to see your room any time.", false);
        changed.run();
        ears(me);
        return;
      }
    } catch (InterruptedException e) { return; } catch (Exception e) { try { Thread.sleep(5000); } catch (InterruptedException x) { return; } }
  }

  /** Hears what the owner taps in his chat. Everybody else is ignored without a word, and so is what was asked while the tablet was off. */
  private void ears(int me) {
    long from = 0, good = 0; // when Telegram last answered
    while (!over && asking.get() == me) try {
      String t; long chat;
      synchronized (this) { t = s.optString("token"); chat = s.optLong("chat"); }
      if (chat == 0) return;
      JSONObject r = call(t, "getUpdates", new JSONObject().put("timeout", 25).put("offset", from).put("allowed_updates", new JSONArray().put("message")), 35_000);
      JSONArray l = r.optJSONArray("result");
      if (l == null) { android.util.Log.w("PrayerClock", "telegram " + r.optInt("error_code")); Thread.sleep(r.optInt("error_code") == 401 ? 60_000 : 4000); continue; }
      if (asking.get() != me) return;
      long now = System.currentTimeMillis(), since = good;
      good = now;
      boolean late = false; LinkedHashSet<String> all = new LinkedHashSet<>();
      for (int i = 0; i < l.length(); i++) try {
        JSONObject u = l.getJSONObject(i), m = u.optJSONObject("message");
        from = Math.max(from, u.optLong("update_id") + 1);
        if (m == null || m.getJSONObject("chat").optLong("id") != chat || !m.getJSONObject("chat").optString("type").equals("private")) continue;
        String w = m.optString("text").toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", "").trim();
        String a = w.equals("watch live") || w.equals("live") ? "live" : w.equals("photo now") || w.equals("photo") ? "photo" : w.equals("away on") || w.equals("away off") ? w : w.equals("update") ? "update" : w.equals("stop") ? "stop" : "?";
        if (now / 1000 - m.optLong("date") > 120) { if (!a.equals("?")) late = true; continue; }
        /* tapped more than once: each thing is done once, and of Away on and off the last one counts */
        if (a.startsWith("away")) { all.remove("away on"); all.remove("away off"); }
        all.remove(a); all.add(a);
      } catch (JSONException e) { /* not for us */ }
      if (all.size() > 1) all.remove("?");
      for (String a : all) if (a.equals("?")) put("keys", null, "Tap “Watch live” to see your room, “Photo now” for one photo, “Away on” or “Away off”, or “Update” for the newest version.", true); else asked.asked(a);
      if (late && all.isEmpty()) put("keys", null, since > 0 ? "Tablet 1 had no internet or was asleep since " + new java.text.SimpleDateFormat("h:mm a", Locale.US).format(new Date(since)) + ", so it did not hear you. It does now: tap again." : "PrayerClock was not running on Tablet 1 when you asked. It is now, so tap again.", false);
    } catch (InterruptedException e) { return; } catch (Throwable e) { android.util.Log.w("PrayerClock", "telegram " + e); try { Thread.sleep(3000); } catch (InterruptedException x) { return; } }
  }
  private static JSONObject keys() throws JSONException { return new JSONObject().put("keyboard", new JSONArray().put(new JSONArray().put(new JSONObject().put("text", "Watch live")).put(new JSONObject().put("text", "Photo now"))).put(new JSONArray().put(new JSONObject().put("text", "Away on")).put(new JSONObject().put("text", "Away off"))).put(new JSONArray().put(new JSONObject().put("text", "Update")))).put("resize_keyboard", true).put("is_persistent", true); }
  /** An answer that must be there now, not after a video that is still on its way. */
  void say(String text, String button, String url) {
    String t; long chat;
    synchronized (this) { t = s.optString("token"); chat = s.optLong("chat"); }
    if (chat == 0) return;
    new Thread(() -> { for (int n = 0; n < 10; n++) try {
      JSONObject m = new JSONObject().put("chat_id", chat).put("text", text).put("link_preview_options", new JSONObject().put("is_disabled", true));
      m.put("reply_markup", url == null ? keys() : new JSONObject().put("inline_keyboard", new JSONArray().put(new JSONArray().put(new JSONObject().put("text", button).put("url", url)))));
      if (url != null) m.put("protect_content", true); // the link cannot be passed on by mistake
      JSONObject r = call(t, "sendMessage", m, 15_000);
      if (r.optBoolean("ok")) return;
      android.util.Log.w("PrayerClock", "telegram said " + r.optInt("error_code") + " " + r.optString("description"));
      if (r.optInt("error_code") == 400) { m.remove("protect_content"); m.remove("link_preview_options"); if (url != null) m.remove("reply_markup"); call(t, "sendMessage", m.put("text", url == null ? text : text + "\n" + url), 15_000); return; }
      Thread.sleep(3000);
    } catch (Exception e) { try { Thread.sleep(2000); } catch (InterruptedException x) { return; } } }).start();
  }
  private volatile long shown; // the message whose picture changes
  /** When live video cannot get through: one message in the chat whose picture changes every few seconds. */
  void show(byte[] jpg, Runnable then) { show(jpg, then, false); }
  void show(byte[] jpg, Runnable then, boolean last) {
    if (jpg == null) { shown = 0; return; }
    String t; long chat;
    synchronized (this) { t = s.optString("token"); chat = s.optLong("chat"); }
    if (chat == 0) return;
    new Thread(() -> {
      File f = room(".jpg");
      try {
        Files.write(f.toPath(), jpg);
        String text = last ? "Ended. Tap “Watch live” to see more." : "Your room, " + new java.text.SimpleDateFormat("h:mm:ss a", Locale.US).format(new Date());
        JSONObject r = shown == 0 ? file(t, "sendPhoto", chat, "photo", f, text, true) : file(t, "editMessageMedia", chat, "live", f, text, true, shown);
        if (r.optBoolean("ok") && shown == 0) shown = r.getJSONObject("result").getLong("message_id");
        if (r.optInt("error_code") == 429) Thread.sleep(1000L * Math.min(30, r.optJSONObject("parameters") == null ? 5 : r.optJSONObject("parameters").optInt("retry_after", 5)));
      } catch (Exception e) { /* the next one */ }
      f.delete();
      if (then != null) then.run();
    }).start();
  }

  // --- what waits to be sent ---

  void text(String t, boolean quiet) { put("text", null, t, quiet); }
  /** With the buttons below the chat, as this version has them. */
  void news(String t, boolean quiet) { put("keys", null, t, quiet); }
  void photo(byte[] jpg, String t) { put("photo", jpg, t, false); }
  File room(String end) { return new File(box, "new-" + System.nanoTime() + end); }
  void video(File f, String t) { add("video", f, t, true); }
  private void put(String kind, byte[] b, String t, boolean quiet) { try { File f = b == null ? null : room(".jpg"); if (f != null) Files.write(f.toPath(), b); add(kind, f, t, quiet); } catch (IOException e) { /* no room left */ } }
  private synchronized void add(String kind, File f, String t, boolean quiet) {
    if (!s.has("chat")) { if (f != null) f.delete(); return; }
    try {
      String n = String.format(Locale.ROOT, "%015d-%06d", System.currentTimeMillis(), System.nanoTime() / 1000 % 1_000_000);
      JSONObject o = new JSONObject().put("kind", kind).put("text", t).put("quiet", quiet);
      if (f != null) { File to = new File(box, n + (kind.equals("photo") ? ".jpg" : ".mp4")); if (!f.renameTo(to)) return; o.put("file", to.getName()); }
      File w = new File(box, n + ".part");
      Files.write(w.toPath(), o.toString().getBytes(StandardCharsets.UTF_8));
      w.renameTo(new File(box, n + ".json"));
      tidy();
    } catch (Exception e) { /* no room left */ }
    synchronized (bell) { bell.notifyAll(); }
  }
  /** Without internet for long, the oldest videos make room; the photos stay. */
  private void tidy() {
    File[] l = box.listFiles();
    if (l == null) return;
    Arrays.sort(l, Comparator.comparing(File::getName));
    long all = 0;
    for (File f : l) { all += f.length(); if (f.getName().startsWith("new-") && System.currentTimeMillis() - f.lastModified() > 600_000) f.delete(); }
    for (File f : l) if (all > MOST && f.getName().endsWith(".mp4") && !f.getName().startsWith("new-")) { all -= f.length(); f.delete(); new File(box, f.getName().replace(".mp4", ".json")).delete(); }
  }
  private void post() {
    int bad = 0;
    while (!over) {
      File next = null;
      String[] l = box.list((d, n) -> n.endsWith(".json"));
      if (l != null && l.length > 0) {
        Arrays.sort(l);
        next = new File(box, l[0]);
        /* a photo goes before the videos that still wait: it is the alarm */
        for (String n : l) if (new File(box, n.replace(".json", ".jpg")).exists()) { next = new File(box, n); break; }
      }
      String t; long chat;
      synchronized (this) { t = s.optString("token"); chat = s.optLong("chat"); }
      long rest = 0;
      if (next == null || chat == 0) rest = 30_000;
      else {
        File f = null;
        try {
          JSONObject o = new JSONObject(new String(Files.readAllBytes(next.toPath()), StandardCharsets.UTF_8));
          String kind = o.getString("kind");
          f = o.has("file") ? new File(box, o.getString("file")) : null;
          JSONObject r = f == null ? call(t, "sendMessage", with(new JSONObject().put("chat_id", chat).put("text", o.getString("text")).put("disable_notification", o.optBoolean("quiet")), kind.equals("keys")), 20_000)
              : file(t, kind.equals("photo") ? "sendPhoto" : "sendVideo", chat, kind, f, o.getString("text"), o.optBoolean("quiet"));
          int no = r.optInt("error_code");
          if (r.optBoolean("ok") || no == 400 || no == 413) { if (!r.optBoolean("ok")) said = "Telegram did not take one of the " + kind + "s."; else said = ""; next.delete(); if (f != null) f.delete(); bad = 0; changed.run(); }
          else if (no == 429) rest = 1000L * Math.max(2, r.optJSONObject("parameters") == null ? 10 : r.optJSONObject("parameters").optInt("retry_after", 10));
          else { said = no == 401 ? "The bot’s code no longer works. Connect Telegram again." : no == 403 ? "The bot is blocked in Telegram. Open it and tap Start." : "Telegram has trouble right now."; rest = 60_000; changed.run(); }
        } catch (JSONException e) { next.delete(); if (f != null) f.delete(); }
        catch (FileNotFoundException | NoSuchFileException e) { next.delete(); }
        catch (Exception e) { rest = Math.min(60_000, 3000L << Math.min(4, bad++)); }
      }
      if (rest > 0) synchronized (bell) { try { bell.wait(rest); } catch (InterruptedException e) { return; } }
    }
  }

  // --- the wire ---

  private static JSONObject with(JSONObject m, boolean keys) throws JSONException { return keys ? m.put("reply_markup", keys()) : m; }

  private static HttpURLConnection line(String token, String what, int ms) throws IOException {
    HttpURLConnection c = (HttpURLConnection) new URL(API + "/bot" + token + "/" + what).openConnection();
    c.setConnectTimeout(12_000); c.setReadTimeout(ms); c.setUseCaches(false); c.setInstanceFollowRedirects(false); c.setRequestMethod("POST"); c.setDoOutput(true);
    return c;
  }
  private static JSONObject answer(HttpURLConnection c) throws IOException {
    try { int n = c.getResponseCode(); InputStream in = n >= 400 ? c.getErrorStream() : c.getInputStream(); String a = in == null ? "" : new String(Net.all(in, 4_000_000), StandardCharsets.UTF_8); try { return new JSONObject(a); } catch (JSONException e) { try { return new JSONObject().put("ok", false).put("error_code", n); } catch (JSONException x) { throw new IOException(x); } } }
    finally { c.disconnect(); }
  }
  private static JSONObject call(String token, String what, JSONObject m, int ms) throws IOException {
    HttpURLConnection c = line(token, what, ms);
    c.setRequestProperty("Content-Type", "application/json");
    try (OutputStream o = c.getOutputStream()) { o.write(m.toString().getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { c.disconnect(); throw e; }
    return answer(c);
  }
  private static JSONObject file(String token, String what, long chat, String field, File f, String text, boolean quiet) throws IOException { return file(token, what, chat, field, f, text, quiet, 0); }
  private static JSONObject file(String token, String what, long chat, String field, File f, String text, boolean quiet, long message) throws IOException {
    String cut = "----clock" + System.nanoTime();
    StringBuilder h = new StringBuilder();
    String[][] all = {{"chat_id", String.valueOf(chat)}, {"caption", text}, {"disable_notification", String.valueOf(quiet)}, {"supports_streaming", "true"}};
    if (message != 0) all = new String[][] {{"chat_id", String.valueOf(chat)}, {"message_id", String.valueOf(message)}, {"media", "{\"type\":\"photo\",\"media\":\"attach://live\",\"caption\":" + JSONObject.quote(text) + "}"}};
    boolean pic = !field.equals("video");
    for (String[] x : all) h.append("--").append(cut).append("\r\nContent-Disposition: form-data; name=\"").append(x[0]).append("\"\r\n\r\n").append(x[1]).append("\r\n");
    h.append("--").append(cut).append("\r\nContent-Disposition: form-data; name=\"").append(field).append("\"; filename=\"").append(pic ? "room.jpg" : "room.mp4").append("\"\r\nContent-Type: ").append(pic ? "image/jpeg" : "video/mp4").append("\r\n\r\n");
    byte[] a = h.toString().getBytes(StandardCharsets.UTF_8), z = ("\r\n--" + cut + "--\r\n").getBytes(StandardCharsets.UTF_8);
    try (InputStream in = new FileInputStream(f)) {
      HttpURLConnection c = line(token, what, 90_000);
      c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + cut);
      c.setFixedLengthStreamingMode(a.length + f.length() + z.length);
      try (OutputStream o = c.getOutputStream()) { o.write(a); byte[] b = new byte[65536]; for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n); o.write(z); } catch (IOException e) { c.disconnect(); throw e; }
      return answer(c);
    }
  }
}
