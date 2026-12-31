package home.prayerclock;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;

/** The owner's phone changes the settings of both tablets on a page this one hands out, on the home Wi-Fi only. The page has a secret address that is
    shown here once as a code to scan. Passwords, PINs and unlocking are not on it: the way to the phone is not locked like the one between the tablets. */
final class Phone {
  interface Safe { String get(); void put(String v); }
  interface Home {
    /** The page itself, and the pictures and writing that go with it; null when there is none. */
    byte[] file(String name);
    /** For the clock's own page to answer with did(id). */
    void ask(int id, JSONObject m);
  }
  static int PORT = 47815;
  private final Safe safe;
  private final Home home;
  private final ExecutorService many = new ThreadPoolExecutor(0, 6, 30, TimeUnit.SECONDS, new SynchronousQueue<>(), r -> { Thread t = new Thread(r, "phone"); t.setDaemon(true); return t; }, new ThreadPoolExecutor.DiscardPolicy());
  private final Map<Integer, CompletableFuture<String>> waiting = new ConcurrentHashMap<>();
  private final java.util.concurrent.atomic.AtomicInteger last = new java.util.concurrent.atomic.AtomicInteger();
  private ServerSocket open;

  Phone(Safe safe, Home home) { this.safe = safe; this.home = home; }

  /** Open only once the owner has asked for it. */
  synchronized void start() {
    if (open != null || safe.get().isEmpty()) return;
    try {
      ServerSocket s = new ServerSocket();
      s.setReuseAddress(true);
      /* a door that was just closed takes a moment to let go */
      for (int i = 0; ; i++) try { s.bind(new InetSocketAddress(PORT)); break; } catch (BindException e) { if (i > 9) throw e; Thread.sleep(80); }
      open = s;
      Thread t = new Thread(() -> { while (!s.isClosed()) try { Socket c = s.accept(); try { many.execute(() -> guest(c)); } catch (RuntimeException e) { c.close(); } } catch (Exception e) { return; } }, "phone-door");
      t.setDaemon(true);
      t.start();
    } catch (Exception e) { android.util.Log.w("PrayerClock", "phone door", e); }
  }
  synchronized void end() { try { if (open != null) open.close(); } catch (IOException e) { /* closed */ } open = null; }
  /** The address for the code to scan. */
  synchronized String address() {
    if (safe.get().isEmpty()) { byte[] b = new byte[18]; new SecureRandom().nextBytes(b); safe.put(Base64.getUrlEncoder().withoutPadding().encodeToString(b)); }
    start();
    return open == null || Net.address().isEmpty() ? "" : "http://" + Net.address() + ":" + PORT + "/" + safe.get() + "/";
  }
  /** The old code stops working at once. */
  synchronized void forget() { end(); safe.put(""); }
  void did(int id, String answer) { CompletableFuture<String> f = waiting.remove(id); if (f != null) f.complete(answer); }

  private static String line(InputStream in) throws IOException { StringBuilder b = new StringBuilder(); for (int c; (c = in.read()) >= 0 && c != '\n'; ) { if (c != '\r') b.append((char) c); if (b.length() > 4000) throw new IOException("long"); } return b.toString(); }
  private void guest(Socket c) {
    try (Socket x = c) {
      InetAddress who = x.getInetAddress();
      if (!who.isSiteLocalAddress() && !who.isLoopbackAddress()) return;
      x.setSoTimeout(8000);
      InputStream in = new BufferedInputStream(x.getInputStream());
      String[] first = line(in).split(" ");
      int n = 0;
      String at = "";
      boolean ours = false;
      for (String h; !(h = line(in)).isEmpty(); ) {
        int k = h.indexOf(':');
        if (k < 0) continue;
        String name = h.substring(0, k).trim().toLowerCase(Locale.ROOT), v = h.substring(k + 1).trim();
        if (name.equals("content-length")) n = Integer.parseInt(v); else if (name.equals("host")) at = v; else if (name.equals("x-clock")) ours = v.equals("1");
      }
      String key = safe.get();
      /* only by its number: a web site cannot give the tablet a name of its own and come in that way */
      if (first.length < 2 || key.isEmpty() || !at.matches("[0-9.]+:[0-9]+")) { reply(x, 404, "text/plain", new byte[0]); return; }
      String[] p = first[1].split("\\?")[0].split("/", -1);
      if (p.length != 3 || !MessageDigest.isEqual(p[1].getBytes(StandardCharsets.UTF_8), key.getBytes(StandardCharsets.UTF_8))) { reply(x, 404, "text/html; charset=utf-8", "<meta name=viewport content='width=device-width'><body style='background:#000;color:#ffb845;font:20px sans-serif;padding:30px'>Scan the code in Settings on Tablet 1 again.".getBytes(StandardCharsets.UTF_8)); return; }
      if (first[0].equals("GET")) {
        String f = p[2].isEmpty() ? "phone.html" : p[2];
        String type = f.equals("phone.html") ? "text/html; charset=utf-8" : f.endsWith(".woff2") ? "font/woff2" : f.equals("phone-icon.png") ? "image/png" : null;
        byte[] b = type == null || !f.matches("[a-z0-9-]+\\.[a-z0-9]+") ? null : home.file(f);
        if (b == null) reply(x, 404, "text/plain", new byte[0]); else reply(x, 200, type, b);
        return;
      }
      if (!first[0].equals("POST") || !ours || !p[2].equals("ask") || n <= 0 || n > 200_000) { reply(x, 404, "text/plain", new byte[0]); return; }
      byte[] b = new byte[n];
      for (int i = 0; i < n; ) { int r = in.read(b, i, n - i); if (r < 0) throw new IOException("short"); i += r; }
      JSONObject m = new JSONObject(new String(b, StandardCharsets.UTF_8));
      int id = last.incrementAndGet();
      CompletableFuture<String> f = new CompletableFuture<>();
      waiting.put(id, f);
      String a;
      try { home.ask(id, m); a = f.get(7, TimeUnit.SECONDS); } catch (TimeoutException e) { a = "{\"bad\":\"Tablet 1 did not answer. Is PrayerClock open on it?\"}"; } finally { waiting.remove(id); }
      reply(x, 200, "application/json; charset=utf-8", a.getBytes(StandardCharsets.UTF_8));
    } catch (Exception e) { /* the phone went away */ }
  }
  private static void reply(Socket x, int how, String type, byte[] b) throws IOException {
    OutputStream o = x.getOutputStream();
    o.write(("HTTP/1.1 " + how + (how == 200 ? " OK" : " No") + "\r\nContent-Type: " + type + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nConnection: close\r\nContent-Length: " + b.length + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
    o.write(b);
    o.flush();
  }
}
