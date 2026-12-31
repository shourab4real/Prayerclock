package home.prayerclock;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import org.json.*;

/** One time of watching the room live. The video goes straight from this tablet to the owner's phone, locked by the browsers themselves. To find each other they leave a few notes in a public mailbox (ntfy.sh);
    the notes are locked with a new secret each time, which only the link in the owner's own Telegram chat holds. */
final class Live {
  interface Room { void offer(String id, String sdp); void blocked(); }
  static String BOX = "https://ntfy.sh", PAGE = "https://shourab4real.github.io/Prayerclock/";
  private final byte[] key = new byte[32];
  private final String topic;
  private final Room room;
  private final Map<String, String[]> bits = new HashMap<>();
  private final Set<String> had = new HashSet<>();
  private volatile boolean over;
  private volatile HttpURLConnection open;
  private volatile String last = "";

  Live(Room room) throws Exception {
    this.room = room;
    new SecureRandom().nextBytes(key);
    MessageDigest d = MessageDigest.getInstance("SHA-256");
    d.update(key); d.update("topic".getBytes(StandardCharsets.UTF_8));
    StringBuilder b = new StringBuilder("pc");
    for (byte x : Arrays.copyOf(d.digest(), 20)) b.append(String.format("%02x", x));
    topic = b.toString();
    Thread t = new Thread(this::listen, "live");
    t.setDaemon(true);
    t.start();
  }
  String link() { return PAGE + "#" + Base64.getUrlEncoder().withoutPadding().encodeToString(key); }
  void end(String why) { if (over) return; over = true; String i = last; HttpURLConnection c = open; new Thread(() -> { if (c != null) c.disconnect(); if (!i.isEmpty()) try { post("over", i, why); } catch (Exception e) { /* the phone sees it anyway */ } }).start(); }
  void answer(String id, String sdp) { new Thread(() -> { for (int n = 0; n < 3; n++) try { post("answer", id, sdp); return; } catch (Exception e) { try { Thread.sleep(1000); } catch (InterruptedException x) { return; } } }).start(); }

  private void post(String kind, String id, String text) throws Exception {
    int n = Math.max(1, (text.length() + 1999) / 2000);
    for (int i = 0; i < n; i++) {
      byte[] iv = new byte[12];
      new SecureRandom().nextBytes(iv);
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
      byte[] x = c.doFinal(new JSONObject().put("f", "tablet").put("k", kind).put("i", id).put("p", i).put("n", n).put("d", text.substring(i * 2000, Math.min(text.length(), i * 2000 + 2000))).toString().getBytes(StandardCharsets.UTF_8)), all = Arrays.copyOf(iv, 12 + x.length);
      System.arraycopy(x, 0, all, 12, x.length);
      HttpURLConnection h = (HttpURLConnection) new URL(BOX + "/" + topic + "?firebase=no").openConnection();
      h.setConnectTimeout(10_000); h.setReadTimeout(10_000); h.setRequestMethod("POST"); h.setDoOutput(true);
      h.setRequestProperty("Content-Type", "text/plain");
      try (OutputStream o = h.getOutputStream()) { o.write(Base64.getUrlEncoder().withoutPadding().encode(all)); }
      int code = h.getResponseCode();
      h.disconnect();
      if (code != 200) throw new IOException("mailbox " + code);
    }
  }
  private void listen() {
    while (!over) {
      try {
        HttpURLConnection h = (HttpURLConnection) new URL(BOX + "/" + topic + "/json?since=all").openConnection();
        open = h;
        h.setConnectTimeout(10_000); h.setReadTimeout(80_000);
        if (h.getResponseCode() == 200) try (BufferedReader r = new BufferedReader(new InputStreamReader(h.getInputStream(), StandardCharsets.UTF_8))) { for (String l; !over && (l = r.readLine()) != null; ) if (l.length() < 20_000) heard(l); }
      } catch (Exception e) { /* again */ }
      if (!over) try { Thread.sleep(1500); } catch (InterruptedException e) { return; }
    }
  }
  private void heard(String l) {
    try {
      JSONObject m = new JSONObject(l);
      if (!"message".equals(m.optString("event")) || had.size() > 500 || !had.add(m.optString("id"))) return;
      byte[] a = Base64.getUrlDecoder().decode(m.getString("message"));
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, a, 0, 12));
      JSONObject o = new JSONObject(new String(c.doFinal(a, 12, a.length - 12), StandardCharsets.UTF_8));
      int n = o.getInt("n"), p = o.getInt("p");
      if (!"phone".equals(o.optString("f")) || n < 1 || n > 20 || p < 0 || p >= n) return;
      String id = o.getString("i"), k = o.getString("k");
      String[] all = bits.computeIfAbsent(id + " " + k, x -> new String[n]);
      if (all.length != n) return;
      all[p] = o.getString("d");
      if (Arrays.asList(all).contains(null)) return;
      if (k.equals("offer")) { last = id; room.offer(id, String.join("", all)); } else if (k.equals("blocked")) room.blocked();
    } catch (Exception e) { /* not a note of ours */ }
  }
}
