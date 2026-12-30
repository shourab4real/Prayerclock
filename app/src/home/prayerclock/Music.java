package home.prayerclock;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** The owner's YouTube playlists: the login with a code typed on the phone, the lists, and what is on them.
    Only the right to read is asked for. The page never sees the login; it hears names and video numbers.
    A small web page for the owner's phone, on the home Wi-Fi, takes what is awkward to type on the tablet. */
final class Music {
  interface Safe { String get(); void put(String v); }
  interface Out { void run(String js); }
  private static final class No extends Exception { No(String m) { super(m); } }

  // changed only in the test build
  static String AUTH = "https://oauth2.googleapis.com", API = "https://www.googleapis.com/youtube/v3", OEMBED = "https://www.youtube.com/oembed";
  static final String DEVICE = "https://www.google.com/device";

  private final Safe safe;
  private final Out out;
  private final ScheduledExecutorService work = Executors.newSingleThreadScheduledExecutor();
  private final ExecutorService many = Executors.newFixedThreadPool(6);
  private final Map<String, JSONArray> songs = new ConcurrentHashMap<>();
  private final Map<String, String> titles = new ConcurrentHashMap<>();
  private JSONObject all = new JSONObject();
  private JSONArray lists = new JSONArray();
  private String token = "", why = "", code = "", codeAt = "";
  private long tokenTill;
  private int round;

  Music(Safe safe, Out out) {
    this.safe = safe;
    this.out = out;
    try { all = new JSONObject(safe.get()); lists = all.optJSONArray("lists") == null ? new JSONArray() : all.getJSONArray("lists"); } catch (Exception e) { /* none yet */ }
  }

  static boolean number(String s) { return s != null && s.matches("[A-Za-z0-9_-]{2,80}"); }
  private synchronized void keep(Object... kv) {
    try { for (int i = 0; i < kv.length; i += 2) all.put((String) kv[i], kv[i + 1]); safe.put(all.toString()); } catch (Exception e) { /* not possible */ }
  }
  private synchronized String kept(String k) { return all.optString(k); }
  private synchronized JSONArray links() { JSONArray l = all.optJSONArray("links"); return l == null ? new JSONArray() : l; }

  /** What the page may know. */
  synchronized JSONObject state() {
    JSONObject r = new JSONObject();
    try {
      JSONArray l = new JSONArray();
      for (int i = 0; i < lists.length(); i++) l.put(lists.get(i));
      for (int i = 0; i < links().length(); i++) l.put(new JSONObject(links().getJSONObject(i).toString()).put("link", true));
      r.put("has", !kept("id").isEmpty()).put("in", !kept("refresh").isEmpty()).put("ended", all.optBoolean("ended")).put("lists", l).put("why", why)
          .put("code", code).put("at", codeAt).put("door", door == null ? "" : door);
    } catch (Exception e) { /* not possible */ }
    return r;
  }
  private void show() { out.run("window.Music&&Music.state(" + state() + ")"); }
  private void trouble(String s) { why = s; show(); }

  // --- the web ---

  private static JSONObject web(String url, Map<String, String> form, String bearer) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(15000);
    c.setReadTimeout(20000);
    if (bearer != null) c.setRequestProperty("Authorization", "Bearer " + bearer);
    try {
      if (form != null) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : form.entrySet()) b.append(b.length() > 0 ? "&" : "").append(enc(e.getKey())).append('=').append(enc(e.getValue()));
        c.setDoOutput(true);
        try (OutputStream o = c.getOutputStream()) { o.write(b.toString().getBytes(StandardCharsets.UTF_8)); }
      }
      int s = c.getResponseCode();
      InputStream in = s < 400 ? c.getInputStream() : c.getErrorStream();
      String t = in == null ? "" : new String(all(in, 4_000_000), StandardCharsets.UTF_8);
      JSONObject r;
      try { r = new JSONObject(t); } catch (Exception e) { r = new JSONObject(); }
      return r.put("_s", s);
    } finally { c.disconnect(); }
  }
  private static byte[] all(InputStream in, int most) throws IOException {
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    byte[] b = new byte[8192];
    for (int n; (n = in.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > most) throw new IOException("too much"); }
    return o.toByteArray();
  }
  private static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return ""; } }
  private static Map<String, String> form(String... kv) { Map<String, String> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]); return m; }

  // --- logging in: Google shows a code here, and the owner types it on the phone ---

  void login() { int n = ++round; work.execute(() -> begin(n)); }
  private void begin(int n) {
    try {
      if (kept("id").isEmpty()) return;
      JSONObject r = web(AUTH + "/device/code", form("client_id", kept("id"), "scope", "https://www.googleapis.com/auth/youtube.readonly"), null);
      if (r.optInt("_s") != 200) { code = ""; trouble(badId(r)); return; }
      String d = r.getString("device_code");
      code = r.getString("user_code");
      codeAt = r.optString("verification_url", DEVICE);
      why = "";
      show();
      long till = System.currentTimeMillis() + r.optLong("expires_in", 1800) * 1000;
      ask(n, d, Math.max(1, r.optInt("interval", 5)), till);
    } catch (Exception e) { trouble("I could not reach Google. Check the internet."); }
  }
  private static String badId(JSONObject r) {
    String e = r.optString("error");
    return e.equals("invalid_client") ? "Google did not accept the client ID or its secret. Copy both again. The type must be \u201cTVs and Limited Input devices\u201d." : "Google did not give a code (" + e + "). Try again in a moment.";
  }
  private void ask(int n, String d, int every, long till) {
    work.schedule(() -> {
      if (n != round) return;
      if (System.currentTimeMillis() > till) { begin(n); return; } // a fresh code
      int next = every;
      try {
        JSONObject r = web(AUTH + "/token", form("client_id", kept("id"), "client_secret", kept("secret"), "device_code", d, "grant_type", "urn:ietf:params:oauth:grant-type:device_code"), null);
        String e = r.optString("error");
        if (r.optInt("_s") == 200) {
          if (!r.optString("scope", "youtube").contains("youtube")) { code = ""; trouble("Google did not allow the playlists. Log in again and tick the YouTube box."); return; }
          token = r.getString("access_token");
          tokenTill = System.currentTimeMillis() + r.optLong("expires_in", 3600) * 1000 - 60_000;
          code = ""; why = "";
          keep("refresh", r.getString("refresh_token"), "ended", false);
          show();
          load();
          return;
        }
        if (e.equals("slow_down")) next += 5;
        else if (e.equals("access_denied")) { code = ""; trouble("Google said no. If it says the app is being tested, add your own email as a test user, then try again."); return; }
        else if (e.equals("expired_token") || e.equals("invalid_grant")) { begin(n); return; }
        else if (e.equals("invalid_client")) { code = ""; trouble(badId(r)); return; }
      } catch (Exception e) { /* the internet was away for a moment: ask again */ }
      ask(n, d, next, till);
    }, every, TimeUnit.SECONDS);
  }

  private String bearer() throws Exception {
    if (System.currentTimeMillis() < tokenTill) return token;
    if (kept("refresh").isEmpty()) throw new No("");
    JSONObject r = web(AUTH + "/token", form("client_id", kept("id"), "client_secret", kept("secret"), "refresh_token", kept("refresh"), "grant_type", "refresh_token"), null);
    if (r.optInt("_s") == 400 || r.optInt("_s") == 401) { keep("refresh", "", "ended", true); throw new No("Google logged this tablet out. Scan the code to log in again."); }
    if (r.optInt("_s") != 200) throw new IOException("token " + r.optInt("_s"));
    token = r.getString("access_token");
    tokenTill = System.currentTimeMillis() + r.optLong("expires_in", 3600) * 1000 - 60_000;
    return token;
  }
  private JSONObject get(String what) throws Exception {
    JSONObject r = web(API + "/" + what, null, bearer());
    if (r.optInt("_s") == 401) { tokenTill = 0; r = web(API + "/" + what, null, bearer()); }
    if (r.optInt("_s") == 200) return r;
    String t = String.valueOf(r.optJSONObject("error"));
    if (t.contains("accessNotConfigured") || t.contains("SERVICE_DISABLED")) throw new No("Turn on \u201cYouTube Data API v3\u201d for your Google project, then try again.");
    if (t.contains("quotaExceeded")) throw new No("Google\u2019s free limit for today is used up. The songs already here still play.");
    if (t.contains("youtubeSignupRequired") || t.contains("channelNotFound")) throw new No("This Google account has no YouTube channel, so it has no playlists.");
    throw new IOException("answer " + r.optInt("_s"));
  }

  /** Looks at the playlists again; what was added on YouTube shows up here. */
  void look() { if (!kept("refresh").isEmpty()) work.execute(this::load); }
  private void load() {
    try {
      JSONArray l = new JSONArray();
      String page = "";
      for (int k = 0; k < 6; k++) {
        JSONObject r = get("playlists?part=snippet,contentDetails&mine=true&maxResults=50" + (page.isEmpty() ? "" : "&pageToken=" + enc(page)));
        JSONArray a = r.optJSONArray("items");
        for (int i = 0; a != null && i < a.length(); i++) {
          JSONObject o = a.getJSONObject(i);
          if (number(o.getString("id"))) l.put(new JSONObject().put("id", o.getString("id")).put("n", o.getJSONObject("snippet").optString("title")).put("c", o.optJSONObject("contentDetails") == null ? 0 : o.getJSONObject("contentDetails").optInt("itemCount")));
        }
        page = r.optString("nextPageToken");
        if (page.isEmpty()) break;
      }
      /* what the owner gave a thumbs-up, first of all */
      try {
        JSONObject r = get("playlistItems?part=id&maxResults=1&playlistId=LL");
        int n = r.optJSONObject("pageInfo") == null ? 0 : r.getJSONObject("pageInfo").optInt("totalResults");
        JSONArray with = new JSONArray().put(new JSONObject().put("id", "LL").put("n", "Liked").put("c", n));
        for (int i = 0; i < l.length(); i++) with.put(l.get(i));
        l = with;
      } catch (No e) { throw e; } catch (Exception e) { /* only the playlists, then */ }
      JSONArray now = l;
      synchronized (this) { lists = now; }
      keep("lists", l);
      why = "";
    } catch (No e) { why = e.getMessage(); } catch (Exception e) { why = lists.length() > 0 ? "" : "I could not reach YouTube. Check the internet."; }
    show();
  }

  /** The songs of one playlist: first what is known, then what is on it now. */
  void open(String id) {
    if (!number(id)) return;
    JSONArray was = songs.get(id);
    if (was != null) tell(id, was);
    if (!mine(id)) return; // a playlist added by its link: the player itself knows what is on it
    many.execute(() -> {
      try {
        JSONArray l = new JSONArray();
        String page = "";
        for (int k = 0; k < 20; k++) {
          JSONObject r;
          synchronized (songs) { r = get("playlistItems?part=snippet&maxResults=50&playlistId=" + enc(id) + (page.isEmpty() ? "" : "&pageToken=" + enc(page))); }
          JSONArray a = r.optJSONArray("items");
          StringBuilder v = new StringBuilder();
          int from = l.length();
          for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject s = a.getJSONObject(i).getJSONObject("snippet");
            String x = s.optJSONObject("resourceId") == null ? "" : s.getJSONObject("resourceId").optString("videoId");
            if (!number(x) || !s.has("videoOwnerChannelTitle")) continue; // taken down or private
            l.put(new JSONObject().put("v", x).put("n", s.optString("title")).put("a", s.optString("videoOwnerChannelTitle").replaceFirst(" - Topic$", "")));
            v.append(v.length() > 0 ? "," : "").append(x);
          }
          if (v.length() > 0) times(l, from, v.toString());
          page = r.optString("nextPageToken");
          if (page.isEmpty()) break;
        }
        songs.put(id, l);
        tell(id, l);
      } catch (No e) { trouble(e.getMessage()); } catch (Exception e) { if (was == null) out.run("window.Music&&Music.songs(" + JSONObject.quote(id) + ",null)"); }
    });
  }
  /** How long each one is, and whether its owner lets it play outside YouTube. */
  private void times(JSONArray l, int from, String ids) throws Exception {
    JSONObject r;
    synchronized (songs) { r = get("videos?part=contentDetails,status&maxResults=50&id=" + ids); }
    Map<String, JSONObject> m = new HashMap<>();
    JSONArray a = r.optJSONArray("items");
    for (int i = 0; a != null && i < a.length(); i++) m.put(a.getJSONObject(i).optString("id"), a.getJSONObject(i));
    for (int i = from; i < l.length(); i++) {
      JSONObject o = m.get(l.getJSONObject(i).getString("v"));
      if (o == null) continue;
      try { l.getJSONObject(i).put("t", Duration.parse(o.getJSONObject("contentDetails").getString("duration")).getSeconds()); } catch (Exception e) { /* live ones have none */ }
      if (o.optJSONObject("status") != null && !o.getJSONObject("status").optBoolean("embeddable", true)) l.getJSONObject(i).put("no", true);
    }
  }
  private void tell(String id, JSONArray l) { out.run("window.Music&&Music.songs(" + JSONObject.quote(id) + "," + l + ")"); }
  private synchronized boolean mine(String id) { for (int i = 0; i < lists.length(); i++) if (id.equals(lists.optJSONObject(i).optString("id"))) return true; return false; }

  /** The player told what is on a playlist that was added by its link; here come the names. */
  void named(String id, JSONArray videos) {
    if (!number(id)) return;
    many.execute(() -> {
      try {
        List<Future<?>> f = new ArrayList<>();
        ExecutorService p = Executors.newFixedThreadPool(6);
        for (int i = 0; i < Math.min(200, videos.length()); i++) { String v = videos.optString(i); if (number(v) && !titles.containsKey(v)) f.add(p.submit(() -> { JSONObject r = embed("https://www.youtube.com/watch?v=" + v); if (r != null) titles.put(v, r.optString("title") + "\n" + r.optString("author_name").replaceFirst(" - Topic$", "")); return null; })); }
        for (Future<?> x : f) try { x.get(); } catch (Exception e) { /* that one stays without a name */ }
        p.shutdown();
        JSONArray l = new JSONArray();
        for (int i = 0; i < Math.min(200, videos.length()); i++) { String v = videos.optString(i), t = titles.get(v); if (!number(v)) continue; String[] n = t == null ? new String[] {"Song " + (i + 1), ""} : t.split("\n", -1); l.put(new JSONObject().put("v", v).put("n", n[0]).put("a", n[1])); }
        synchronized (this) { JSONArray a = links(); for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("id").equals(id)) a.getJSONObject(i).put("c", l.length()); }
        keep("links", links());
        songs.put(id, l);
        tell(id, l);
        show();
      } catch (Exception e) { android.util.Log.w("PrayerClock", "music names", e); }
    });
  }
  private static JSONObject embed(String url) throws Exception { JSONObject r = web(OEMBED + "?format=json&url=" + enc(url), null, null); return r.optInt("_s") == 200 ? r : null; }

  boolean knows(String id) { return !kept("refresh").isEmpty() && mine(id); }
  /** The owner's playlists as his own page on YouTube shows them, with the liked ones first. */
  void mineAre(JSONArray l, boolean all) {
    try {
      JSONArray a = new JSONArray().put(new JSONObject().put("id", "LL").put("n", "Liked").put("c", 0));
      Set<String> have = new HashSet<>(Collections.singleton("LL"));
      for (int i = 0; i < l.length(); i++) { JSONObject o = l.getJSONObject(i); if (number(o.optString("id")) && have.add(o.getString("id"))) a.put(new JSONObject().put("id", o.getString("id")).put("n", o.optString("n")).put("c", o.optInt("c"))); }
      /* until the whole page was read, the ones known before stay */
      JSONArray was = links();
      for (int i = 0; !all && i < was.length(); i++) if (have.add(was.getJSONObject(i).optString("id"))) a.put(was.get(i));
      if (a.toString().equals(was.toString())) return;
      keep("links", a);
      show();
    } catch (Exception e) { android.util.Log.w("PrayerClock", "playlists", e); }
  }
  void forget(String id) {
    JSONArray a = links(), b = new JSONArray();
    for (int i = 0; i < a.length(); i++) if (!a.optJSONObject(i).optString("id").equals(id)) b.put(a.optJSONObject(i));
    keep("links", b);
    show();
  }
  /** Takes the login off this tablet, and tells Google. */
  void out() {
    round++;
    String r = kept("refresh");
    token = code = why = ""; tokenTill = 0;
    synchronized (this) { lists = new JSONArray(); }
    songs.clear();
    keep("refresh", "", "ended", false, "lists", new JSONArray());
    show();
    if (!r.isEmpty()) work.execute(() -> { try { web(AUTH + "/revoke", form("token", r), null); } catch (Exception e) { /* it runs out by itself */ } });
  }

  // --- the page for the owner's phone, only while the tablet shows its code ---

  static int PORT = 47814;
  private ServerSocket open;
  private String door, key;
  private ScheduledFuture<?> shutting;
  /** One door for the phone. It opens only once the owner has used it, and answers only to its secret addresses:
      the setup page's, which works for half an hour, and the lasting one that "Play on clock" on the phone uses. */
  synchronized void listen() {
    if (open != null || kept("share").isEmpty()) return;
    try {
      ServerSocket s = new ServerSocket();
      s.setReuseAddress(true);
      s.bind(new InetSocketAddress(PORT));
      open = s;
      Thread t = new Thread(() -> { while (!s.isClosed()) try { Socket c = s.accept(); many.execute(() -> guest(c)); } catch (Exception e) { return; } }, "phone");
      t.setDaemon(true);
      t.start();
    } catch (Exception e) { android.util.Log.w("PrayerClock", "music door", e); }
  }
  synchronized void end() { try { if (open != null) open.close(); } catch (Exception e) { /* closed */ } open = null; }
  private static String secret() { byte[] b = new byte[9]; new SecureRandom().nextBytes(b); return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }
  void openDoor() {
    if (kept("share").isEmpty()) keep("share", secret());
    listen();
    if (open == null || Net.address().isEmpty()) { door = null; trouble("The tablet is not on Wi-Fi."); return; }
    if (key == null) key = secret();
    door = "http://" + Net.address() + ":" + PORT + "/" + key;
    if (shutting != null) shutting.cancel(false);
    shutting = work.schedule(() -> { closeDoor(); show(); }, 30, TimeUnit.MINUTES);
    show();
  }
  void closeDoor() { door = null; key = null; }

  private static String line(InputStream in) throws IOException { StringBuilder b = new StringBuilder(); for (int c; (c = in.read()) >= 0 && c != '\n'; ) { if (c != '\r') b.append((char) c); if (b.length() > 4000) throw new IOException("long"); } return b.toString(); }
  private void guest(Socket c) {
    try (Socket x = c) {
      InetAddress who = x.getInetAddress();
      if (!who.isSiteLocalAddress() && !who.isLoopbackAddress()) return;
      x.setSoTimeout(10000);
      InputStream in = new BufferedInputStream(x.getInputStream());
      String[] first = line(in).split(" ");
      int n = 0;
      for (String h; !(h = line(in)).isEmpty(); ) if (h.toLowerCase(Locale.ROOT).startsWith("content-length:")) n = Integer.parseInt(h.substring(15).trim());
      String k = key, body = "<p>This page has closed. Scan the code on the tablet again.</p>";
      String mine = "/play/" + kept("share") + "?v=";
      if (first.length > 1 && !kept("share").isEmpty() && first[1].startsWith(mine)) { reply(x, "text/plain", hand(first[1].substring(mine.length()))); return; }
      if (first.length > 1 && k != null && (first[1].equals("/" + k) || first[1].equals("/" + k + "/now"))) {
        if (first[1].endsWith("/now")) { reply(x, "text/plain", code.isEmpty() ? kept("refresh").isEmpty() ? "" : "in" : code); return; }
        String said = "";
        if (first[0].equals("POST") && n > 0 && n < 6000) {
          byte[] b = new byte[n];
          for (int i = 0; i < n; ) { int r = in.read(b, i, n - i); if (r < 0) throw new IOException("short"); i += r; }
          Map<String, String> f = new HashMap<>();
          for (String p : new String(b, StandardCharsets.UTF_8).split("&")) { int e = p.indexOf('='); if (e > 0) f.put(p.substring(0, e), URLDecoder.decode(p.substring(e + 1), "UTF-8").trim()); }
          said = f.containsKey("link") ? link(f.get("link")) : account(f.getOrDefault("id", ""), f.getOrDefault("secret", ""));
        }
        body = page(said);
      }
      reply(x, "text/html", HEAD + body);
    } catch (Exception e) { /* the phone went away */ }
  }
  private static void reply(Socket x, String type, String t) throws IOException {
    byte[] b = t.getBytes(StandardCharsets.UTF_8);
    OutputStream o = x.getOutputStream();
    o.write(("HTTP/1.1 200 OK\r\nContent-Type: " + type + "; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\nContent-Length: " + b.length + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
    o.write(b);
    o.flush();
  }

  static String listOf(String s) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("[?&]list=([A-Za-z0-9_-]{10,80})").matcher(s); return m.find() ? m.group(1) : s.matches("(PL|OL|FL|UU)[A-Za-z0-9_-]{10,70}") ? s : ""; }
  /** A YouTube link from the phone's Share button: that song starts here, at the same place when the link says it. */
  private String hand(String s) throws Exception {
    if (s.contains("%3A") || s.contains("%2F")) s = URLDecoder.decode(s, "UTF-8");
    String v = video(s);
    if (v.isEmpty()) return "That is not a YouTube song.";
    java.util.regex.Matcher t = java.util.regex.Pattern.compile("[?&](?:t|start)=(\\d{1,6})").matcher(s);
    out.run("window.Music&&Music.sent(" + JSONObject.quote(v) + "," + (t.find() ? t.group(1) : "0") + ")");
    return "Playing on the clock";
  }
  static String video(String s) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:https?://)?(?:[a-z]+\\.)?(?:youtu\\.be/|youtube\\.com/(?:watch\\?(?:.*&)?v=|shorts/|live/|embed/))([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])").matcher(s); return m.find() ? m.group(1) : ""; }
  private String link(String s) {
    String id = listOf(s);
    if (id.isEmpty()) return "That is not a playlist link. In YouTube, open the playlist, tap Share, then Copy link.";
    try {
      JSONObject r = embed("https://www.youtube.com/playlist?list=" + id);
      if (r == null) return "YouTube does not show that playlist. If it is private, change it to Unlisted in YouTube and try again.";
      synchronized (this) {
        JSONArray a = links();
        for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("id").equals(id)) return r.optString("title") + " is already on the tablet.";
        a.put(new JSONObject().put("id", id).put("n", r.optString("title", "Playlist")).put("c", 0));
        keep("links", a);
      }
      show();
      return "Added: " + r.optString("title") + ". It is on the tablet now.";
    } catch (Exception e) { return "The tablet could not reach YouTube. Try again."; }
  }
  private String account(String id, String secret) {
    if (!id.matches("[0-9]+-[a-z0-9]+\\.apps\\.googleusercontent\\.com") || !secret.matches("[A-Za-z0-9_-]{16,64}")) return "That does not look right. The client ID ends with apps.googleusercontent.com, and the secret usually starts with GOCSPX.";
    keep("id", id, "secret", secret);
    login();
    return "Saved. Now log in below.";
  }

  private static String safe(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }
  private static final String HEAD = "<!doctype html><html lang=en><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>PrayerClock music</title><style>body{margin:0;padding:28px 22px 60px;background:#0b0502;color:#e8b566;font:18px/1.5 -apple-system,system-ui,sans-serif;max-width:560px}h1{font-size:30px;margin:0 0 6px;color:#ffc65c}h2{font-size:22px;margin:38px 0 8px;color:#ffc65c}a{color:#ffb845}input{width:100%;box-sizing:border-box;font-size:17px;padding:15px;margin:8px 0;border:0;border-radius:14px;background:#24130a;color:#ffc65c}button,.b{display:block;width:100%;box-sizing:border-box;border:0;border-radius:14px;padding:16px;margin:12px 0;background:#ffb845;color:#1c0c03;font-size:18px;font-weight:700;text-align:center;text-decoration:none}li{margin:0 0 14px}ol{padding-left:24px}.s{background:#24130a;border-radius:14px;padding:14px 16px}.c{font-size:36px;font-weight:700;letter-spacing:2px;text-align:center;color:#ffc65c;margin:10px 0}</style>";
  private String page(String said) {
    boolean has = !kept("id").isEmpty();
    String h = "<h1>Music on your clock</h1>" + (said.isEmpty() ? "" : "<p class=s>" + safe(said) + "</p>");
    String log = "<div id=log hidden><p>Tap this, then Continue, and pick your Google account.</p><a class=b id=go target=_blank href='" + DEVICE + "'>Log in with Google</a><p>Google should show this code:</p><p class=c id=code></p></div><p id=done hidden class=s>Logged in. Your playlists are on the tablet.</p>"
        + "<script>setInterval(function f(){fetch('/" + key + "/now').then(function(r){return r.text()}).then(function(t){if(t.length>40)return;log.hidden=!t||t=='in';done.hidden=t!='in';if(t&&t!='in'){code.textContent=t;go.href='" + DEVICE + "?user_code='+encodeURIComponent(t)}}).catch(function(){})},2500)</script>";
    String a = "<h2>Log in to YouTube</h2>" + (has ? log : "<p>Google lets an app see your playlists only after you register it once. It is free and needs no card. After this, logging in is just a code.</p>") + (has ? "<h2>Change the Google setup</h2>" : "") + "<ol><li><a target=_blank href='https://console.cloud.google.com/projectcreate'>Make a project</a>. Any name.</li>"
        + "<li><a target=_blank href='https://console.cloud.google.com/apis/library/youtube.googleapis.com'>Open YouTube Data API v3</a> and tap Enable.</li>"
        + "<li><a target=_blank href='https://console.cloud.google.com/auth/overview'>Open Google Auth Platform</a>, tap Get started, type any app name and your email, and choose External.</li>"
        + "<li><a target=_blank href='https://console.cloud.google.com/auth/audience'>Open Audience</a>. Under Test users, add your own Gmail. If Publish app can be tapped, tap it, so the login does not run out every 7 days.</li>"
        + "<li><a target=_blank href='https://console.cloud.google.com/auth/clients/create'>Create a client</a>. For the type choose <b>TVs and Limited Input devices</b>. Copy the client ID and the secret it shows.</li>"
        + "<li>Paste both here. They stay on your tablet.</li></ol><form method=post><input name=id placeholder='Client ID' autocomplete=off autocapitalize=off><input name=secret type=password placeholder='Client secret' autocomplete=off><button>Save</button></form>";
    String share = "<h2>Play on clock, from the Share button</h2><p>Set it up once on your iPhone. After that: in YouTube tap Share, then Play on clock.</p><ol><li>Open the Shortcuts app, tap + and name it <b>Play on clock</b>.</li><li>Tap the (i) and turn on <b>Show in Share Sheet</b>.</li><li>Add the action <b>Get Contents of URL</b>. In its URL box paste this address, then add <b>Shortcut Input</b> right after it, with no space:</li></ol><p class=s id=adr style='overflow-wrap:anywhere;user-select:all;-webkit-user-select:all'>http://" + Net.address() + ":" + PORT + "/play/" + kept("share") + "?v=</p><p>Keep this address to yourself: any phone on your Wi-Fi that has it can play songs on the tablet.</p>";
    return h + a + (kept("refresh").isEmpty() ? "" : share);
  }
}
