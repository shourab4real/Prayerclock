package home.prayerclock;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;

/** Web requests for the page: only the mosque, weather, Kasa and Dreo services, and plugs on the home network. */
final class Net {
  interface Done { void reply(int id, int status, byte[] body, boolean late); }

  private static final String[] ALLOWED = {"masjidal.com", "tplinkcloud.com", "dreo-tech.com", "open-meteo.com"};
  private final ExecutorService pool = Executors.newCachedThreadPool();
  private final Map<String, String> cookies = new ConcurrentHashMap<>();

  static boolean homeAddress(int a, int b) { return a == 10 || a == 192 && b == 168 || a == 172 && b >= 16 && b <= 31; }

  static boolean allowed(URL u) {
    String h = u.getHost().toLowerCase(Locale.ROOT);
    if (u.getProtocol().equals("https")) {
      for (String a : ALLOWED) if (h.equals(a) || h.endsWith("." + a)) return true;
      return false;
    }
    if (!u.getProtocol().equals("http") || !h.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return false;
    String[] n = h.split("\\.");
    return homeAddress(Integer.parseInt(n[0]), Integer.parseInt(n[1]));
  }

  void fetch(JSONObject m, Done done) {
    pool.execute(() -> {
      int id = m.optInt("id"), status = 0;
      byte[] body = {};
      boolean late = false;
      HttpURLConnection c = null;
      try {
        URL u = new URL(m.getString("url"));
        if (allowed(u)) {
          boolean plug = u.getProtocol().equals("http");
          int ms = m.optInt("ms", 15000);
          c = (HttpURLConnection) u.openConnection();
          c.setConnectTimeout(ms);
          c.setReadTimeout(ms);
          c.setUseCaches(false);
          c.setInstanceFollowRedirects(false);
          c.setRequestMethod(m.optString("method", "GET"));
          JSONObject h = m.optJSONObject("headers");
          if (h != null) for (Iterator<String> i = h.keys(); i.hasNext(); ) { String k = i.next(); c.setRequestProperty(k, h.getString(k)); }
          /* a plug knows its session by a cookie, which starts over with each first handshake */
          if (plug) {
            c.setRequestProperty("Connection", "close");
            if (u.getPath().endsWith("handshake1")) cookies.remove(u.getHost());
            else if (cookies.get(u.getHost()) != null) c.setRequestProperty("Cookie", cookies.get(u.getHost()));
          }
          byte[] out = Base64.getDecoder().decode(m.optString("body"));
          if (out.length > 0) {
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(out.length);
            try (OutputStream o = c.getOutputStream()) { o.write(out); }
          }
          status = c.getResponseCode();
          InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
          if (in != null) body = all(in, 20_000_000);
          String set = c.getHeaderField("Set-Cookie");
          if (plug && set != null) cookies.put(u.getHost(), set.split(";")[0]);
        }
      } catch (SocketTimeoutException e) { status = 0; late = true; } catch (Exception e) { status = 0; } finally { if (c != null) c.disconnect(); }
      done.reply(id, status, status == 0 ? new byte[0] : body, late);
    });
  }

  static byte[] all(InputStream in, int most) throws IOException {
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    byte[] b = new byte[16384];
    try (InputStream i = in) {
      for (int n; (n = i.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > most) throw new IOException("too big"); }
    }
    return o.toByteArray();
  }

  /** Everything on the home Wi-Fi that answers like a camera system, such as a HomeBase with NAS (RTSP) turned on. */
  static List<String> cameras() {
    String me = address();
    List<String> found = Collections.synchronizedList(new ArrayList<>());
    if (me.isEmpty()) return found;
    String front = me.substring(0, me.lastIndexOf('.') + 1);
    ExecutorService many = Executors.newFixedThreadPool(48);
    for (int i = 1; i < 255; i++) {
      String host = front + i;
      if (host.equals(me)) continue;
      many.execute(() -> {
        try (Socket s = new Socket()) {
          s.connect(new InetSocketAddress(host, 554), 1200);
          s.setSoTimeout(2500);
          s.getOutputStream().write(("OPTIONS rtsp://" + host + "/live0 RTSP/1.0\r\nCSeq: 1\r\nUser-Agent: PrayerClock\r\n\r\n").getBytes("UTF-8"));
          byte[] b = new byte[5];
          int n = 0;
          for (int k; n < 5 && (k = s.getInputStream().read(b, n, 5 - n)) > 0; ) n += k;
          if (n == 5 && new String(b, "UTF-8").equals("RTSP/")) found.add(host);
        } catch (Exception e) { /* nothing there */ }
      });
    }
    many.shutdown();
    try { many.awaitTermination(25, TimeUnit.SECONDS); } catch (InterruptedException e) { /* what was found so far */ }
    many.shutdownNow();
    List<String> out = new ArrayList<>(found);
    out.sort(Comparator.comparingInt(h -> Integer.parseInt(h.substring(h.lastIndexOf('.') + 1))));
    return out;
  }

  /** This tablet's address on the Wi-Fi. */
  static String address() {
    String found = "";
    try {
      for (NetworkInterface i : Collections.list(NetworkInterface.getNetworkInterfaces())) {
        if (!i.isUp() || i.isLoopback()) continue;
        for (InetAddress a : Collections.list(i.getInetAddresses())) {
          byte[] b = a.getAddress();
          if (b.length == 4 && homeAddress(b[0] & 255, b[1] & 255) && (found.isEmpty() || i.getName().startsWith("wlan"))) found = a.getHostAddress();
        }
      }
    } catch (Exception e) { /* no network */ }
    return found;
  }
}
