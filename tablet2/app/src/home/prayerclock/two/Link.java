package home.prayerclock.two;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.*;
import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.json.JSONObject;

/** The line between the two tablets, on the home Wi-Fi only. They are introduced once: both show a number, made from fresh keys, and the owner
    says on both that it is the same one, so nobody in between can take part. After that everything is locked with a key only these two have. */
final class Link {
  interface Safe { String get(); void put(String v); }
  interface Heard {
    /** Something the other tablet said. */
    void got(JSONObject m);
    /** 20 ms from the other tablet's microphone, and what it knows about it. */
    void sound(byte[] b, double is, double need, boolean voice);
    /** "none", "open" (waiting to be introduced), "code" (show this number), "away", "here", or "failed". */
    void state(String s, String code);
  }
  static int PORT = 47812, ASK = 47813; // changed only in the test build
  static String fixed = ""; // the same: where Tablet 1 is
  private static final int MOST = 400_000;
  private final boolean one; // this is Tablet 1, which waits; Tablet 2 comes to it
  private final Safe safe;
  private final Heard heard;
  private volatile boolean over;
  private volatile Wire wire;
  private volatile long open; // until then Tablet 1 may be introduced
  private volatile Meeting meeting;
  private volatile String now = "";
  private volatile boolean meet, joined;

  Link(boolean one, Safe safe, Heard heard) { this.one = one; this.safe = safe; this.heard = heard; }
  private static final Link[] last = new Link[2]; // the app may make its screen anew: then the old line lets go first, or the new one never gets the door
  void start() {
    synchronized (last) { int i = one ? 1 : 0; if (last[i] != null && last[i] != this) last[i].end(); last[i] = this; }
    thread(one ? this::serve : this::call, "link");
    if (one) thread(this::answer, "link-ask");
  }
  private volatile ServerSocket door;
  private volatile DatagramSocket asked;
  void end() {
    over = true;
    ServerSocket d = door; DatagramSocket a = asked; Wire w = wire; Meeting m = meeting;
    try { if (d != null) d.close(); } catch (IOException e) { /* closed */ }
    if (a != null) a.close();
    if (m != null) m.no();
    if (w != null) w.close();
    synchronized (this) { notifyAll(); }
  }
  private static void thread(Runnable r, String n) { Thread t = new Thread(r, n); t.setDaemon(true); t.start(); }
  private static void log(String s) { android.util.Log.i("Tablet2", "link " + s); }
  private void state(String s, String code) { if (over) return; now = s; heard.state(s, code); }
  String state() { return key() == null ? (one && System.currentTimeMillis() < open ? "open" : "none") : here() ? "here" : "away"; }
  boolean here() { return wire != null; }
  private byte[] key() { String k = safe.get(); try { byte[] b = Base64.getDecoder().decode(k); return b.length == 32 ? b : null; } catch (Exception e) { return null; } }
  void forget() { meetTill = 0; safe.put(""); Wire w = wire; if (w != null) w.close(); state("none", ""); }

  /** Tablet 1: for three minutes it may be found by a tablet it does not know. Tablet 2: goes and looks for it. */
  void introduce() { if (one) { open = System.currentTimeMillis() + 180_000; state("open", ""); } else { meetTill = System.currentTimeMillis() + 180_000; why = ""; meet = true; synchronized (this) { notifyAll(); } } }
  private volatile long meetTill; // Tablet 2 keeps trying that long, so it does not matter which one is tapped first
  private int turn;
  private String why = "";
  private void failed(String s) { if (!s.equals(why)) { why = s; state("failed", s); } }
  /** The owner says whether both show the same number. */
  void same(boolean yes) { Meeting m = meeting; if (m == null) return; if (yes) m.yes(); else { m.no(); state(key() == null ? "none" : "away", ""); } }

  boolean send(JSONObject m) { Wire w = wire; if (w == null) return false; byte[] b = m.toString().getBytes(StandardCharsets.UTF_8), o = new byte[b.length + 1]; System.arraycopy(b, 0, o, 1, b.length); return w.queue(o); }
  void sound(byte[] b, double is, double need, boolean voice) {
    Wire w = wire;
    if (w == null) return;
    ByteBuffer o = ByteBuffer.allocate(10 + b.length);
    o.put((byte) 1).putFloat((float) is).putFloat((float) need).put((byte) (voice ? 1 : 0)).put(b);
    w.queue(o.array());
  }

  // --- finding each other ---

  private void answer() {
    while (!over) {
      try (DatagramSocket s = new DatagramSocket(null)) {
        asked = s;
        s.setReuseAddress(true);
        s.bind(new InetSocketAddress(ASK));
        DatagramPacket p = new DatagramPacket(new byte[64], 64);
        while (!over) {
          p.setLength(64);
          s.receive(p);
          if (!home(p.getAddress()) || !new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8).equals("PrayerClock who")) continue;
          if (key() == null && System.currentTimeMillis() > open) continue;
          byte[] b = "PrayerClock 1".getBytes(StandardCharsets.UTF_8);
          s.send(new DatagramPacket(b, b.length, p.getAddress(), p.getPort()));
        }
      } catch (Exception e) { if (over) return; log("ask " + e.getClass().getSimpleName()); nap(2_000); }
    }
  }
  static boolean home(InetAddress a) { byte[] b = a.getAddress(); return b.length == 4 && (a.isLoopbackAddress() || Net.homeAddress(b[0] & 255, b[1] & 255)); }
  private InetAddress find() {
    try (DatagramSocket s = new DatagramSocket()) {
      if (!fixed.isEmpty()) return InetAddress.getByName(fixed);
      s.setBroadcast(true);
      s.setSoTimeout(700);
      byte[] b = "PrayerClock who".getBytes(StandardCharsets.UTF_8);
      for (int i = 0; i < 4; i++) {
        for (String to : new String[] {Net.address().replaceAll("\\d+$", "255"), "255.255.255.255"}) if (!to.isEmpty()) try { s.send(new DatagramPacket(b, b.length, InetAddress.getByName(to), ASK)); } catch (IOException e) { /* the other may go */ }
        /* some routers do not pass on what is meant for everyone: then every address at home is asked by itself */
        if (i == 1 && Net.address().matches("[0-9.]+")) { String net = Net.address().replaceAll("\\d+$", ""); for (int k = 1; k < 255; k++) try { s.send(new DatagramPacket(b, b.length, InetAddress.getByName(net + k), ASK)); } catch (IOException e) { /* nobody there */ } }
        try { DatagramPacket p = new DatagramPacket(new byte[64], 64); s.receive(p); if (home(p.getAddress()) && new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8).equals("PrayerClock 1")) return p.getAddress(); } catch (SocketTimeoutException e) { /* again */ }
      }
    } catch (Exception e) { log("find " + e.getClass().getSimpleName()); }
    return null;
  }
  private void serve() {
    while (!over) {
      try (ServerSocket s = new ServerSocket()) {
        door = s;
        s.setReuseAddress(true);
        s.bind(new InetSocketAddress(PORT));
        while (!over) {
          Socket c = s.accept();
          if (!home(c.getInetAddress())) { c.close(); continue; }
          thread(() -> { try { c.setTcpNoDelay(true); c.setSoTimeout(6000); talk(c); } catch (Exception e) { log("in " + e.getClass().getSimpleName()); } finally { try { c.close(); } catch (IOException e) { /* closed */ } } }, "link-in");
        }
      } catch (Exception e) { if (over) return; log("serve " + e.getClass().getSimpleName()); nap(700); }
    }
  }
  private void call() {
    InetAddress at = null;
    int fails = 0;
    while (!over) {
      boolean m = meet || System.currentTimeMillis() < meetTill && (key() == null || (turn++ & 1) == 0); // what it knew already is tried as well
      meet = false;
      if (m || key() != null) {
        if (at == null || m) at = find();
        if (at == null) { if (m) failed("find"); }
        else try (Socket c = new Socket()) {
          c.connect(new InetSocketAddress(at, PORT), 3000);
          c.setTcpNoDelay(true);
          c.setSoTimeout(6000);
          if (m) meetOne(c); else hello(c);
          fails = 0;
        } catch (Exception e) { if (m && System.currentTimeMillis() < meetTill) failed("tap"); if (joined) fails = 0; if (++fails > 1) at = null; }
        joined = false;
      }
      synchronized (this) { if (!meet && !over) try { wait(System.currentTimeMillis() < meetTill ? 1500 : key() == null ? 600_000 : Math.min(20_000, 1500L * (fails + 1))); } catch (InterruptedException e) { return; } }
    }
  }

  // --- being introduced ---

  private final class Meeting {
    final Socket s; final byte[] key; final Wire w;
    private boolean mine, theirs, done;
    Meeting(Socket s, byte[] key) throws Exception { this.s = s; this.key = key; w = new Wire(s, key, new byte[16], new byte[16]); }
    synchronized void yes() { mine = true; w.queue(new byte[] {0, 'y'}); finish(); }
    synchronized void other() { theirs = true; finish(); }
    private void finish() { if (!mine || !theirs || done) return; done = true; safe.put(Base64.getEncoder().encodeToString(key)); open = 0; log("introduced"); state("away", ""); nap(250); w.close(); }
    void no() { w.close(); }
    void run() throws Exception {
      Meeting was = meeting;
      if (was != null) was.no();
      meeting = this;
      s.setSoTimeout(120_000);
      w.begin();
      int n = new BigInteger31(mac(key, "number".getBytes(StandardCharsets.UTF_8))).mod(1_000_000);
      meetTill = 0;
      state("code", String.format(Locale.ROOT, "%03d %03d", n / 1000, n % 1000));
      try { for (byte[] m; (m = w.read()) != null; ) if (m.length == 2 && m[1] == 'y') other(); }
      catch (IOException e) { /* over, one way or the other */ }
      finally { if (meeting == this) meeting = null; w.close(); if (!done && !now.equals("none")) state(key() == null ? "none" : "away", ""); }
    }
  }
  private static final class BigInteger31 { final java.math.BigInteger v; BigInteger31(byte[] b) { v = new java.math.BigInteger(1, b); } int mod(int m) { return v.mod(java.math.BigInteger.valueOf(m)).intValue(); } }
  private static KeyPair pair() throws GeneralSecurityException { KeyPairGenerator g = KeyPairGenerator.getInstance("EC"); g.initialize(new ECGenParameterSpec("secp256r1")); return g.generateKeyPair(); }
  private static byte[] secret(KeyPair mine, byte[] theirs) throws GeneralSecurityException {
    PublicKey p = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(theirs));
    ECParameterSpec q = ((ECPublicKey) p).getParams();
    if (!q.getCurve().equals(((ECPublicKey) mine.getPublic()).getParams().getCurve())) throw new GeneralSecurityException("curve");
    ECPoint w = ((ECPublicKey) p).getW();
    java.math.BigInteger f = ((ECFieldFp) q.getCurve().getField()).getP(), x = w.getAffineX(), y = w.getAffineY();
    if (!y.multiply(y).mod(f).equals(x.multiply(x).multiply(x).add(q.getCurve().getA().multiply(x)).add(q.getCurve().getB()).mod(f))) throw new GeneralSecurityException("point");
    KeyAgreement a = KeyAgreement.getInstance("ECDH");
    a.init(mine.getPrivate());
    a.doPhase(p, true);
    return a.generateSecret();
  }
  static byte[] mac(byte[] key, byte[]... parts) throws GeneralSecurityException { Mac m = Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(key, "HmacSHA256")); for (byte[] p : parts) { m.update(ByteBuffer.allocate(4).putInt(p.length).array()); m.update(p); } return m.doFinal(); }
  private static byte[] fresh() { byte[] b = new byte[16]; new SecureRandom().nextBytes(b); return b; }
  private static String b64(byte[] b) { return Base64.getEncoder().encodeToString(b); }
  private static byte[] b64(String s) { return Base64.getDecoder().decode(s); }

  /** Tablet 2 first promises its key without showing it, so neither side can pick one to get a certain number. */
  private void meetOne(Socket c) throws Exception {
    KeyPair k = pair();
    byte[] pub = k.getPublic().getEncoded(), n = fresh();
    line(c, new JSONObject().put("meet", b64(MessageDigest.getInstance("SHA-256").digest(join(pub, n)))));
    JSONObject a = line(c);
    if (a == null) throw new IOException("closed");
    line(c, new JSONObject().put("key", b64(pub)).put("n", b64(n)));
    byte[] p1 = b64(a.getString("key")), n1 = b64(a.getString("n"));
    new Meeting(c, mac(secret(k, p1), p1, pub, n1, n)).run();
  }
  private void talk(Socket c) throws Exception {
    JSONObject m = line(c);
    if (m == null) return;
    if (m.has("hi")) { hello1(c, b64(m.getString("hi"))); return; }
    if (!m.has("meet") || System.currentTimeMillis() > open) return;
    KeyPair k = pair();
    byte[] pub = k.getPublic().getEncoded(), n = fresh();
    line(c, new JSONObject().put("key", b64(pub)).put("n", b64(n)));
    JSONObject b = line(c);
    if (b == null) return;
    byte[] p2 = b64(b.getString("key")), n2 = b64(b.getString("n"));
    if (!MessageDigest.isEqual(b64(m.getString("meet")), MessageDigest.getInstance("SHA-256").digest(join(p2, n2)))) return;
    new Meeting(c, mac(secret(k, p2), pub, p2, n, n2)).run();
  }
  private static byte[] join(byte[] a, byte[] b) { byte[] o = Arrays.copyOf(a, a.length + b.length); System.arraycopy(b, 0, o, a.length, b.length); return o; }
  private static void line(Socket c, JSONObject m) throws IOException { c.getOutputStream().write((m + "\n").getBytes(StandardCharsets.UTF_8)); c.getOutputStream().flush(); }
  private static JSONObject line(Socket c) throws Exception { ByteArrayOutputStream o = new ByteArrayOutputStream(); InputStream in = c.getInputStream(); while (true) { int b = in.read(); if (b < 0) return null; if (b == '\n') return new JSONObject(o.toString("UTF-8")); o.write(b); if (o.size() > 2000) return null; } }

  // --- the locked line ---

  private void hello(Socket c) throws Exception {
    byte[] k = key(), n = fresh();
    if (k == null) return;
    line(c, new JSONObject().put("hi", b64(n)));
    JSONObject a = line(c);
    if (a == null) throw new IOException("closed");
    live(new Wire(c, k, b64(a.getString("hi")), n), c);
  }
  private void hello1(Socket c, byte[] n2) throws Exception {
    byte[] k = key(), n = fresh();
    if (k == null) return;
    line(c, new JSONObject().put("hi", b64(n)));
    live(new Wire(c, k, n, n2), c);
  }
  private void live(Wire w, Socket c) throws Exception {
    w.begin();
    w.queue(new byte[] {2});
    boolean in = false;
    try {
      while (!over) {
        byte[] m = w.read(); // only the other tablet can lock something that opens here
        if (m == null) return;
        if (!in) { in = true; c.setSoTimeout(25_000); Wire was = wire; wire = w; if (was != null) was.close(); joined = true; meetTill = 0; log("together"); state("here", ""); }
        if (m.length == 0 || m[0] == 2) continue;
        if (over) return;
        if (m[0] == 0) heard.got(new JSONObject(new String(m, 1, m.length - 1, StandardCharsets.UTF_8)));
        else if (m[0] == 1 && m.length > 10) { ByteBuffer b = ByteBuffer.wrap(m); b.get(); double is = b.getFloat(), need = b.getFloat(); boolean v = b.get() != 0; heard.sound(Arrays.copyOfRange(m, 10, m.length), is, need, v); }
      }
    } finally { w.close(); if (wire == w) { wire = null; if (key() != null) state("away", ""); } if (!in && !one) throw new IOException("not the same key"); }
  }

  private final class Wire {
    private final Socket s; private final DataInputStream in; private final OutputStream out;
    private final SecretKeySpec to, from;
    private long sent, got;
    private final LinkedBlockingQueue<byte[]> q = new LinkedBlockingQueue<>(3000);
    private volatile boolean shut;
    Wire(Socket s, byte[] k, byte[] n1, byte[] n2) throws Exception {
      this.s = s; in = new DataInputStream(new BufferedInputStream(s.getInputStream())); out = s.getOutputStream();
      byte[] a = mac(k, "1 to 2".getBytes(StandardCharsets.UTF_8), n1, n2), b = mac(k, "2 to 1".getBytes(StandardCharsets.UTF_8), n1, n2);
      to = new SecretKeySpec(one ? a : b, "AES"); from = new SecretKeySpec(one ? b : a, "AES");
    }
    boolean queue(byte[] b) { return !shut && q.offer(b); }
    void begin() { thread(() -> { try { while (!shut) { byte[] b = q.poll(8, TimeUnit.SECONDS); write(b == null ? new byte[] {2} : b); } } catch (Exception e) { /* the reader notices */ } close(); }, "link-out"); }
    private static byte[] iv(long n) { return ByteBuffer.allocate(12).putInt(0).putLong(n).array(); }
    private void write(byte[] b) throws Exception { Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, to, new GCMParameterSpec(128, iv(sent++))); byte[] e = c.doFinal(b); out.write(ByteBuffer.allocate(4 + e.length).putInt(e.length).put(e).array()); out.flush(); }
    byte[] read() throws Exception {
      int n;
      try { n = in.readInt(); } catch (EOFException e) { return null; }
      if (n < 16 || n > MOST) throw new IOException("size");
      byte[] b = new byte[n];
      in.readFully(b);
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.DECRYPT_MODE, from, new GCMParameterSpec(128, iv(got++)));
      return c.doFinal(b);
    }
    void close() { shut = true; try { s.close(); } catch (IOException e) { /* closed */ } }
  }
  private static void nap(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
}
