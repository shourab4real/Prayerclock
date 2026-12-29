package home.prayerclock;

import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** The owner's Samsung TV, over the home Wi-Fi only: on, off, its buttons, its apps, and the prayer clock kept on its screen.
    The TV asks its owner once to allow this tablet. Everything here happens one after another on one thread. */
final class Tv {
  interface Safe { String get(); void put(String v); }
  interface Page { void run(String js); }

  private static final int REST = 8001, TLS = 8002;
  static long MINUTE = 60_000; // shorter only in the test build
  private static final String CLOCK = "clock";
  /** The first one that is on this TV is used. The ones after Netflix are only looked for, so that nobody is disturbed while watching. */
  private static final Map<String, String[]> APPS = new LinkedHashMap<>();
  static {
    APPS.put(CLOCK, new String[] {"PrayrClock.PrayerClock"});
    APPS.put("youtube", new String[] {"111299001912", "9Ur5IzDKqV.TizenYouTube"});
    APPS.put("netflix", new String[] {"3201907018807", "11101200001", "org.tizen.netflix-app"});
    String[] watch = {"3201910019365", "3201512006785", "3201901017640", "3201601007625", "3202301029760", "3201807016597", "3201606009684", "3202006020991", "3201710014981", "3201707014489", "3201504001965", "3201512006963", "org.tizen.browser"};
    for (String w : watch) APPS.put(w, new String[] {w});
  }
  private static final Set<String> KEYS = new HashSet<>(Arrays.asList("VOLUP", "VOLDOWN", "MUTE", "PLAY", "PAUSE", "RETURN", "HOME", "ENTER", "UP", "DOWN", "LEFT", "RIGHT"));

  private final Safe safe;
  private final Page page;
  private final ScheduledExecutorService one = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "tv"));
  private JSONObject cfg = new JSONObject();
  private volatile boolean front;
  private Boolean on; // null until it was asked once
  private boolean reach, tells = true;
  private long slept; // when it was turned off from here, on a TV that does not tell
  private String app, told = "";
  private int misses;
  private Object mark = new Object(); // a new one for every request, so an older plan gives up
  private long alone, opened, searched;
  private boolean watched, enough, dark, sure = true;
  private volatile long handed = -99 * MINUTE; // when the TV was last used from the other tablet
  private volatile boolean held; // something was opened on purpose, and the TV may not say what is on its screen
  private final Map<String, String> good = new HashMap<>();
  private final Set<String> missing = new HashSet<>();

  Tv(Safe s, Page p) {
    safe = s;
    page = p;
    try { cfg = new JSONObject(s.get()); } catch (Exception e) { /* no TV yet */ }
    one.scheduleWithFixedDelay(() -> { if (front && ready()) try { poll(); if (on == Boolean.TRUE) guard(); tell(); } catch (Throwable e) { log("poll", e); } }, 3, 20, TimeUnit.SECONDS);
    Thread t = new Thread(this::hear, "tv-other");
    t.setDaemon(true);
    t.start();
  }
  /** The other tablet says on this Wi-Fi when its remote is used. All it can do here is keep the clock from coming back for a while. */
  private void hear() {
    while (true) {
      try (DatagramSocket s = new DatagramSocket(null)) {
        s.setReuseAddress(true);
        s.bind(new InetSocketAddress(47811));
        DatagramPacket p = new DatagramPacket(new byte[64], 64);
        while (true) {
          p.setLength(64);
          s.receive(p);
          byte[] from = p.getAddress().getAddress();
          if (from.length != 4 || !Net.homeAddress(from[0] & 255, from[1] & 255)) continue;
          String w = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
          if (w.equals("PrayerClock hand") || w.equals("PrayerClock open")) { handed = SystemClock.elapsedRealtime(); if (w.endsWith("open")) held = true; }
          else if (w.equals("PrayerClock clock")) { handed = -99 * MINUTE; held = false; }
        }
      } catch (Exception e) { log("other tablet", e); nap(30_000); }
    }
  }
  private boolean inUse(long ms) { return SystemClock.elapsedRealtime() - handed < ms; }
  private static void log(String w, Throwable e) { android.util.Log.w("PrayerClock", "tv " + w + ": " + e); }
  private synchronized boolean ready() { return cfg.has("ip") && cfg.optBoolean("ok"); }
  private synchronized String get(String k) { return cfg.optString(k); }
  private synchronized boolean keep() { return cfg.optBoolean("keep", true); }
  private synchronized void set(Object... kv) {
    try { for (int i = 0; i < kv.length; i += 2) if (kv[i + 1] == null) cfg.remove((String) kv[i]); else cfg.put((String) kv[i], kv[i + 1]); } catch (Exception e) { return; }
    safe.put(cfg.toString());
  }
  void front(boolean f) { front = f; }

  synchronized JSONObject state() {
    JSONObject o = new JSONObject();
    try { o.put("ready", ready()).put("name", cfg.optString("name", "TV")).put("keep", keep()).put("on", on == null ? JSONObject.NULL : on).put("app", app == null ? "" : app); } catch (Exception e) { /* cannot happen */ }
    return o;
  }
  private void tell() { String s = state().toString(); if (!s.equals(told)) { told = s; page.run("window.TV&&TV.state(" + s + ")"); } }

  /** A request from the page. The answer is TV.done(id, what went wrong or null). */
  void ask(JSONObject m) {
    int id = m.optInt("id");
    String what = m.optString("do");
    one.execute(() -> {
      String bad = null;
      try {
        if (what.equals("find")) { page.run("TV.found(" + id + "," + find(null) + ")"); return; }
        if (what.equals("connect")) connect(m);
        else if (!ready()) bad = "none";
        else if (what.equals("keep")) { set("keep", m.optBoolean("on")); alone = 0; enough = false; if (keep()) { poll(); if (on == Boolean.TRUE && app == null) alone = 1; } }
        else if (what.equals("forget")) { mark = new Object(); synchronized (this) { cfg = new JSONObject(); } safe.put(""); on = null; app = null; }
        else {
          mark = new Object();
          switch (what) {
            case "on": power(true); break;
            case "off": power(false); break;
            case "open": open(m.getString("app")); break;
            case "key": keys(m.getString("key"), Math.max(1, Math.min(30, m.optInt("n", 1)))); break;
            default: bad = "What?";
          }
        }
      } catch (Bad e) { bad = e.getMessage(); } catch (Exception e) { log(what, e); bad = "The TV is not answering."; }
      tell();
      page.run("TV.done(" + id + "," + (bad == null ? "null" : JSONObject.quote(bad)) + ")");
    });
  }
  private static final class Bad extends Exception { Bad(String m) { super(m); } }

  // --- asking the TV about itself ---

  private static final class Answer { int status; JSONObject body = new JSONObject(); }
  private static Answer rest(String ip, String path, String method, int ms) throws IOException {
    String[] n = ip.split("\\.");
    if (!ip.matches("\\d{1,3}(\\.\\d{1,3}){3}") || !Net.homeAddress(Integer.parseInt(n[0]), Integer.parseInt(n[1]))) throw new IOException("not at home");
    HttpURLConnection c = (HttpURLConnection) new URL("http://" + ip + ":" + REST + path).openConnection();
    try {
      c.setConnectTimeout(ms);
      c.setReadTimeout(ms);
      c.setUseCaches(false);
      c.setInstanceFollowRedirects(false);
      c.setRequestProperty("Connection", "close");
      c.setRequestMethod(method);
      if (method.equals("POST")) { c.setDoOutput(true); c.setFixedLengthStreamingMode(0); c.getOutputStream().close(); }
      Answer a = new Answer();
      a.status = c.getResponseCode();
      InputStream in = a.status >= 400 ? c.getErrorStream() : c.getInputStream();
      if (in != null) try { a.body = new JSONObject(new String(Net.all(in, 200_000), StandardCharsets.UTF_8)); } catch (org.json.JSONException e) { /* some answer with nothing */ }
      return a;
    } finally { c.disconnect(); }
  }

  private void poll() {
    boolean now = false;
    try {
      JSONObject d = rest(get("ip"), "/api/v2/", "GET", 2500).body.optJSONObject("device");
      if (d == null || !d.optString("id").equals(get("id"))) throw new IOException("something else has this address");
      boolean back = !reach;
      reach = true;
      misses = 0;
      tells = d.has("PowerState");
      if (tells || back) slept = 0;
      now = !tells || d.optString("PowerState").equals("on");
      /* some TVs still answer for a while after they were turned off, and do not say that their screen is dark */
      if (slept > 0) { if (SystemClock.elapsedRealtime() - slept > 15_000 && look() && app != null) slept = 0; else now = false; }
      if (!now) dark = true;
      if (d.optString("wifiMac").matches("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}") && !d.optString("wifiMac").equals(get("mac"))) set("mac", d.optString("wifiMac"));
    } catch (IOException e) {
      reach = false;
      if (misses >= 3) dark = true; // a slow answer is not the same as being turned off
      if (++misses < 2 && on == Boolean.TRUE) return; // one lost answer does not mean off
      if (misses > 2 && SystemClock.elapsedRealtime() - searched > 20 * MINUTE) moved(); // the router may have given it another address
    }
    Boolean was = on;
    synchronized (this) { on = now; if (!now) app = null; }
    if (!now) { if (dark && !inUse(MINUTE)) held = false; alone = 0; watched = enough = false; missing.clear(); return; }
    boolean woke = was == Boolean.FALSE && dark;
    dark = false;
    if (woke && keep()) { Object m = mark; one.schedule(() -> greet(m, 0), 4, TimeUnit.SECONDS); }
    look();
  }

  /** What is on its screen, as far as the TV tells: one of the apps above, or null for anything else. */
  private boolean look() {
    String seen = null;
    boolean answered = false, lost = false;
    List<String> order = new ArrayList<>(APPS.keySet());
    if (app != null) { order.remove(app); order.add(0, app); }
    for (String k : order) {
      if (seen != null) break;
      if (missing.contains(k)) continue;
      boolean here = false;
      for (String id : good.containsKey(k) ? new String[] {good.get(k)} : APPS.get(k)) try {
        Answer a = rest(get("ip"), "/api/v2/applications/" + id, "GET", 2500);
        answered = true;
        if (a.status >= 300) continue;
        here = true;
        good.put(k, id);
        if (a.body.optBoolean("visible")) seen = k;
        break;
      } catch (IOException e) { here = lost = true; }
      if (!here) missing.add(k);
    }
    sure = answered && (seen != null || !lost); // one lost answer could have been the one on its screen
    if (sure) synchronized (this) { app = seen; }
    return answered;
  }

  // --- the clock stays on its screen ---

  /** It was just turned on: bring up the clock, a few times if the TV is still starting. */
  private void greet(Object m, int n) {
    try {
      if (m != mark || on != Boolean.TRUE || !keep() || inUse(2 * MINUTE)) return;
      look();
      if (CLOCK.equals(app) || n > 0 && app != null) { tell(); return; }
      start(CLOCK);
      nap(2500);
      look();
      tell();
      if (CLOCK.equals(app)) { opened = SystemClock.elapsedRealtime(); return; }
    } catch (Exception e) { log("greet", e); }
    if (n < 6) one.schedule(() -> greet(m, n + 1), 4 + 2 * n, TimeUnit.SECONDS);
  }

  /** Back to the clock soon after a film app is closed, or after five minutes of nothing it knows. The TV does not say what "nothing" is,
      so if someone leaves the clock again right after it was brought back, it is left alone until the TV is turned on again. */
  private void guard() {
    long now = SystemClock.elapsedRealtime();
    if (!keep() || !sure) return;
    if (CLOCK.equals(app)) { if (!inUse(MINUTE / 2)) held = false; alone = 0; watched = false; if (now - opened > 10 * MINUTE) enough = false; return; }
    if (app != null) { alone = 0; watched = true; enough = false; return; }
    if (alone == 0) { alone = now; return; }
    if (enough || inUse(3 * MINUTE) || held && !watched || now - alone < (watched ? 2 * MINUTE : 5 * MINUTE)) return;
    held = false;
    enough = true;
    watched = false;
    alone = 0;
    opened = now;
    try { start(CLOCK); } catch (Exception e) { log("clock back", e); enough = false; }
  }

  // --- on and off ---

  private void power(boolean want) throws Exception {
    poll();
    if ((on == Boolean.TRUE) == want) { if (want) throw new Bad("The TV says it is on already."); return; }
    if (!want) {
      if (get("frame").equals("true")) hold("KEY_POWER", 3500); // a short press only shows pictures on these
      else send(1, "KEY_POWER");
      if (!tells) slept = SystemClock.elapsedRealtime();
      for (int i = 0; i < 8; i++) { nap(1200); poll(); if (on != Boolean.TRUE) return; }
      throw new Bad("The TV did not turn off.");
    }
    /* right after it was turned off it still listens, so its power button works; later it sleeps, and only the wake signal reaches it */
    long end = SystemClock.elapsedRealtime() + 34_000, pressed = 0, dark = 0;
    boolean heard = false;
    for (int i = 0; SystemClock.elapsedRealtime() < end; i++) {
      long now = SystemClock.elapsedRealtime();
      if (reach) {
        heard = true;
        if (dark == 0) dark = now;
        if ((i == 0 || now - dark > 3000) && (pressed == 0 || now - pressed > 9000)) {
          try { send(1, "KEY_POWER"); pressed = SystemClock.elapsedRealtime(); if (!tells) { slept = 0; nap(2500); poll(); return; } } catch (Exception e) { log("power", e); wake(); }
        } else if (pressed > 0 && now - pressed > 5000) wake();
      } else { dark = 0; wake(); if (i == 6) moved(); }
      nap(1000);
      poll();
      if (on == Boolean.TRUE) return;
    }
    String set = " On the TV, open Settings, then Network, then Expert Settings, and turn on Power On with Mobile.";
    if (heard) throw new Bad("The TV hears me, but its screen stays off." + set);
    throw new Bad(get("mac").isEmpty() ? "The TV is asleep, and it never told me how to wake it up. Turn it on with its remote, then connect it again in Settings." : "The TV is asleep and does not hear me." + set);
  }

  /** The signal that wakes a sleeping TV, by the number of its network part. */
  private void wake() {
    String mac = get("mac"), ip = get("ip");
    if (!mac.matches("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}")) return;
    byte[] b = new byte[102];
    Arrays.fill(b, 0, 6, (byte) 255);
    String[] h = mac.split(":");
    for (int i = 6; i < 102; i++) b[i] = (byte) Integer.parseInt(h[i % 6], 16);
    String me = Net.address();
    try (DatagramSocket s = me.isEmpty() ? new DatagramSocket() : new DatagramSocket(0, InetAddress.getByName(me))) { // out through the Wi-Fi
      s.setBroadcast(true);
      for (int n = 0; n < 3; n++) {
        for (String to : new String[] {"255.255.255.255", ip.replaceAll("\\d+$", "255"), ip}) for (int port : new int[] {9, 7}) try { s.send(new DatagramPacket(b, b.length, InetAddress.getByName(to), port)); } catch (IOException e) { /* the others may go */ }
        nap(120);
      }
    } catch (Exception e) { log("wake", e); }
  }

  // --- its apps ---

  private void open(String k) throws Exception {
    if (!k.equals(CLOCK) && !k.equals("youtube") && !k.equals("netflix")) throw new Bad("I cannot open that one.");
    poll();
    boolean cold = on != Boolean.TRUE;
    if (cold) { power(true); mark = new Object(); /* not the clock, then */ nap(4000); }
    if (k.equals(CLOCK)) { enough = held = false; alone = 0; handed = -99 * MINUTE; } else held = true;
    for (int i = 0; ; i++) {
      Exception bad = null;
      try { start(k); } catch (Exception e) { bad = e; }
      nap(i == 0 ? 1500 : 2500);
      /* open it again only when something else is clearly still there; starting it twice would throw out what was just begun */
      if (bad == null && (look() && k.equals(app) || app == null || !sure)) break;
      if (i < (cold ? 6 : 3)) continue;
      if (bad == null) break;
      throw bad instanceof Bad ? bad : new Bad("The TV did not open " + title(k) + ".");
    }
    if (k.equals(CLOCK)) opened = SystemClock.elapsedRealtime();
  }
  private static String title(String k) { return k.equals(CLOCK) ? "PrayerClock" : k.equals("youtube") ? "YouTube" : "Netflix"; }
  private void start(String k) throws Exception {
    boolean known = false;
    for (String id : good.containsKey(k) ? new String[] {good.get(k)} : APPS.get(k)) {
      int s = rest(get("ip"), "/api/v2/applications/" + id, "POST", 6000).status;
      if (s < 300) { good.put(k, id); return; }
      if (s != 404) known = true;
    }
    if (!known) { missing.remove(k); good.remove(k); throw new Bad(title(k) + " is not on this TV."); }
    throw new IOException("did not start");
  }

  // --- its buttons ---

  private void keys(String k, int n) throws Exception {
    if (!KEYS.contains(k)) throw new Bad("I do not have that button.");
    poll();
    if (on != Boolean.TRUE) throw new Bad("The TV is off.");
    send(n, "KEY_" + k);
  }
  private static String press(String how, String key) throws Exception {
    return new JSONObject().put("method", "ms.remote.control").put("params", new JSONObject().put("Cmd", how).put("DataOfCmd", key).put("Option", "false").put("TypeOfRemote", "SendRemoteKey")).toString();
  }
  private void send(int n, String key) throws Exception {
    try (Wire w = wire(9000)) { for (int i = 0; i < n; i++) { w.write(1, press("Click", key).getBytes(StandardCharsets.UTF_8)); nap(130); } nap(250); }
  }
  private void hold(String key, long ms) throws Exception {
    try (Wire w = wire(9000)) { w.write(1, press("Press", key).getBytes(StandardCharsets.UTF_8)); nap(ms); w.write(1, press("Release", key).getBytes(StandardCharsets.UTF_8)); nap(250); }
  }
  private static void nap(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

  // --- finding it, and being allowed ---

  private static JSONArray find(String id) {
    String me = Net.address();
    JSONArray out = new JSONArray();
    if (me.isEmpty()) return out;
    String front = me.substring(0, me.lastIndexOf('.') + 1);
    SortedMap<Integer, JSONObject> found = Collections.synchronizedSortedMap(new TreeMap<>());
    ExecutorService many = Executors.newFixedThreadPool(48);
    for (int i = 1; i < 255; i++) {
      int n = i;
      if (!(front + n).equals(me)) many.execute(() -> {
        try {
          JSONObject d = rest(front + n, "/api/v2/", "GET", 2000).body.optJSONObject("device");
          if (d == null || !d.optString("type").contains("Samsung") || d.optString("id").isEmpty() || id != null && !id.equals(d.optString("id"))) return;
          found.put(n, new JSONObject().put("ip", front + n).put("id", d.optString("id")).put("name", d.optString("name", "TV").replaceAll("^\\[TV\\] *", "")).put("mac", d.optString("wifiMac"))
              .put("tls", d.optString("TokenAuthSupport").equals("true")).put("frame", d.optString("FrameTVSupport")));
        } catch (Exception e) { /* not a TV */ }
      });
    }
    many.shutdown();
    try { many.awaitTermination(25, TimeUnit.SECONDS); } catch (InterruptedException e) { /* what was found so far */ }
    many.shutdownNow();
    synchronized (found) { for (JSONObject o : found.values()) out.put(o); }
    return out;
  }
  private void moved() {
    searched = SystemClock.elapsedRealtime();
    JSONObject o = find(get("id")).optJSONObject(0);
    if (o != null && !o.optString("ip").equals(get("ip"))) set("ip", o.optString("ip"));
  }
  private void connect(JSONObject m) throws Exception {
    JSONObject t = m.getJSONObject("tv");
    String had = t.optString("id").equals(get("id")) ? get("token") : "";
    synchronized (this) { cfg = new JSONObject(); }
    for (String k : new String[] {"ip", "id", "name", "mac", "frame"}) set(k, t.optString(k));
    set("tls", t.optBoolean("tls"), "token", had.isEmpty() ? null : had);
    good.clear();
    missing.clear();
    slept = 0;
    on = null;
    try (Wire w = wire(40_000)) { set("ok", true); }
    poll();
    if (keep() && on == Boolean.TRUE && app == null) { alone = 1; watched = true; } // bring up the clock at the next look
  }

  private static final class Wire implements Closeable {
    private final Socket s;
    private final DataInputStream in;
    private final OutputStream out;
    private final SecureRandom any = new SecureRandom();
    Wire(Socket s) throws IOException { this.s = s; in = new DataInputStream(new BufferedInputStream(s.getInputStream())); out = s.getOutputStream(); }
    void write(int kind, byte[] b) throws IOException {
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      o.write(0x80 | kind);
      if (b.length < 126) o.write(0x80 | b.length); else { o.write(0x80 | 126); o.write(b.length >> 8); o.write(b.length); }
      byte[] k = new byte[4];
      any.nextBytes(k);
      o.write(k);
      for (int i = 0; i < b.length; i++) o.write(b[i] ^ k[i % 4]);
      out.write(o.toByteArray());
      out.flush();
    }
    /** The next whole message, or null at the end. */
    String read() throws IOException {
      ByteArrayOutputStream all = new ByteArrayOutputStream();
      while (true) {
        int a = in.read(), b = in.read();
        if (a < 0 || b < 0) return null;
        long n = b & 127;
        if (n == 126) n = in.readUnsignedShort(); else if (n == 127) n = in.readLong();
        if (n < 0 || n > 2_000_000) throw new IOException("too big");
        byte[] k = (b & 128) != 0 ? new byte[4] : null, d = new byte[(int) n];
        if (k != null) in.readFully(k);
        in.readFully(d);
        if (k != null) for (int i = 0; i < d.length; i++) d[i] ^= k[i % 4];
        int kind = a & 15;
        if (kind == 8) return null;
        if (kind == 9) { write(10, d); continue; }
        if (kind == 10) continue;
        all.write(d);
        if ((a & 128) != 0) return new String(all.toByteArray(), StandardCharsets.UTF_8);
      }
    }
    @Override public void close() { try { s.close(); } catch (IOException e) { /* closed already */ } }
  }

  /** The line its own remote apps use. The TV makes its own certificate, so it cannot be checked against a public one; this never leaves the home network. */
  private Wire wire(int wait) throws Exception {
    boolean tls;
    synchronized (this) { tls = cfg.optBoolean("tls"); }
    String ip = get("ip"), token = get("token");
    Socket s = new Socket();
    Wire w = null;
    boolean fine = false;
    try {
      s.connect(new InetSocketAddress(ip, tls ? TLS : REST), 6000);
      s.setSoTimeout(wait);
      if (tls) {
        SSLContext c = SSLContext.getInstance("TLS");
        c.init(null, new TrustManager[] {new X509TrustManager() {
          public void checkClientTrusted(X509Certificate[] x, String a) {}
          public void checkServerTrusted(X509Certificate[] x, String a) {}
          public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        }}, null);
        SSLSocket t = (SSLSocket) c.getSocketFactory().createSocket(s, ip, TLS, true);
        s = t;
        t.startHandshake();
      }
      w = new Wire(s);
      byte[] k = new byte[16];
      new SecureRandom().nextBytes(k);
      String name = Base64.getUrlEncoder().withoutPadding().encodeToString("PrayerClock tablet".getBytes(StandardCharsets.UTF_8));
      w.out.write(("GET /api/v2/channels/samsung.remote.control?name=" + name + (token.isEmpty() ? "" : "&token=" + URLEncoder.encode(token, "UTF-8")) + " HTTP/1.1\r\nHost: " + ip + ":" + (tls ? TLS : REST)
          + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: " + Base64.getEncoder().encodeToString(k) + "\r\nSec-WebSocket-Version: 13\r\n\r\n").getBytes(StandardCharsets.UTF_8));
      w.out.flush();
      StringBuilder head = new StringBuilder();
      while (head.indexOf("\r\n\r\n") < 0) { int c = w.in.read(); if (c < 0 || head.length() > 8000) throw new IOException("no line"); head.append((char) c); }
      if (!head.toString().startsWith("HTTP/1.1 101")) throw new IOException("no line: " + head.substring(0, Math.min(40, head.length())));
      while (true) {
        String t;
        try { t = w.read(); } catch (SocketTimeoutException e) { throw new Bad("allow"); }
        if (t == null) throw new Bad("allow");
        JSONObject m = new JSONObject(t);
        String e = m.optString("event");
        if (e.equals("ms.channel.connect")) {
          JSONObject d = m.optJSONObject("data");
          String n = d == null ? "" : d.optString("token");
          if (!n.isEmpty() && !n.equals(token)) set("token", n);
          fine = true;
          return w;
        }
        if (e.equals("ms.channel.unauthorized")) throw new Bad("denied");
        if (e.equals("ms.channel.timeOut")) throw new Bad("allow");
      }
    } finally { if (!fine) { if (w != null) w.close(); try { s.close(); } catch (IOException e) { /* closed already */ } } }
  }
}
