package home.prayerclock;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.*;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.*;

/**
 * Live video straight from a eufy HomeBase, over the home Wi-Fi only, for one camera and one viewing.
 * The way the box talks was learned from two open projects: eufy-security-client (MIT, bropat) and
 * eufy-sdk (Apache-2.0, mega-yfue). Nothing here goes to the internet; Keys may, once, for a key that is not known yet.
 */
final class Box implements Runnable {
  /** The private key that opens what the box calls cipher number id; null if there is none. May take a while. Anew: the one given before did not fit. */
  interface Keys { String find(int id, boolean newer, boolean anew) throws Exception; }
  interface Out { void frame(Rtsp.Frame f); void says(String what); void over(String why); }

  /** What is known of a camera and the box it belongs to. */
  static final class Cam {
    String sn = "", name = "", model = "", box = "", did = "", account = "", lan = "";
    int channel, ability;
  }

  static int PORT = 32108;
  private static final int LOOK = 0xf130, HERE = 0xf141, CHECK = 0xf141, READY = 0xf142, DATA = 0xf1d0, ACK = 0xf1d1, PING = 0xf1e0, PONG = 0xf1e1, END = 0xf1f0;
  private static final int VIDEO = 1300, GATEWAY = 1100, SAY = 1350, ALIVE = 1139, ASKS = 1152;
  private static final byte[] AAD = "eufy security".getBytes(StandardCharsets.US_ASCII);
  private static final List<String> OLD = Arrays.asList("T8001", "T8002", "T8010", "T8030", "T8021", "T8025"); // boxes that talk with the first key from the start

  private final Cam cam;
  private final Keys keys;
  private final Out out;
  private volatile boolean stopped;
  private Thread thread;

  Box(Cam cam, Keys keys, Out out) { this.cam = cam; this.keys = keys; this.out = out; }

  synchronized void start() { if (thread == null && !stopped) { thread = new Thread(this, "eufy " + cam.channel); thread.start(); } }
  void stop() { stopped = true; }

  // --- the talk ---

  private DatagramSocket socket;
  private InetAddress peer;
  private int port;
  private int sequence, counter, mode, version = 1, gcmWord = 0x01020304, bump = 10;
  private byte[] first, ecb, gcm; // the keys: the one made of names, and those the box gives
  private boolean newer, keyed, asking;
  private final ConcurrentLinkedQueue<Runnable> todo = new ConcurrentLinkedQueue<>();
  private final LinkedHashMap<Integer, byte[]> unheard = new LinkedHashMap<>(); // sent and not yet confirmed
  private KeyPair ec, rsa;
  private long started, sentStart, lastPicture, lastPacket;
  private String why = "";

  private static long now() { return System.nanoTime() / 1_000_000; }

  @Override public void run() {
    try { talk(); } catch (Exception e) { if (why.isEmpty()) why = "trouble: " + e; } finally {
      if (socket != null) { try { if (peer != null) { stopVideo(); send(END, new byte[0]); } } catch (Exception e) { /* gone */ } socket.close(); }
      out.over(stopped ? "" : why);
    }
  }

  private void talk() throws Exception {
    first = ascii(tail(cam.box, 7) + cam.did.substring(Math.min(7, cam.did.length()), Math.min(16, cam.did.length())));
    byte[] id = did(cam.did);
    socket = new DatagramSocket();
    socket.setBroadcast(true);
    try { socket.setReceiveBufferSize(4 << 20); } catch (Exception e) { /* what there is */ }
    socket.setSoTimeout(20);
    started = now();
    long looked = 0, alive = 0, stationPing = 0, resent = 0;
    int silent = 0;
    byte[] b = new byte[65536], pong = {};
    out.says("looking for the HomeBase");
    while (!stopped) {
      long t = now();
      if (peer == null) {
        if (t - started > 10_000) { why = "the HomeBase did not answer on the Wi-Fi"; return; }
        if (t - looked > 700) {
          looked = t;
          if (!cam.lan.isEmpty()) sendTo(InetAddress.getByName(cam.lan), PORT, LOOK, new byte[2]);
          try { sendTo(InetAddress.getByName("255.255.255.255"), PORT, LOOK, new byte[2]); } catch (Exception e) { /* only the known address, then */ }
        }
      } else {
        for (Runnable r; (r = todo.poll()) != null; ) r.run();
        if (sentStart == 0 && (keyed || !asking && mode > 0 && t - connected > 600 || t - connected > (asking ? 9000 : 1500))) startVideo();
        if (t - lastPacket > 1000 && t - alive > 1000) {
          alive = t;
          if (++silent > 8) { why = "the HomeBase stopped answering"; return; }
          send(PING, pong);
        }
        if (sentStart > 0 && t - stationPing > 3000) { stationPing = t; command(ALIVE, 255, new byte[0], false, 0); }
        if (!unheard.isEmpty() && t - resent > 1000) { resent = t; send(DATA, unheard.values().iterator().next()); }
        holes(t);
        if (sentStart > 0 && lastPicture == 0 && t - sentStart > 20_000) { why = video > 0 ? "video came but could not be opened (" + video + " pieces, " + lost + ")" : "the camera did not start its video" + answer; return; }
        if (lastPicture > 0 && t - lastPicture > 4_000) { why = "the video stopped"; return; }
      }
      DatagramPacket p = new DatagramPacket(b, b.length);
      try { socket.receive(p); } catch (SocketTimeoutException e) { continue; }
      int n = p.getLength();
      if (n < 4) continue;
      int kind = (b[0] & 255) << 8 | b[1] & 255;
      if (peer == null) {
        if (kind == HERE && n >= 24 && same(b, 4, id)) {
          byte[] check = Arrays.copyOf(id, 23);
          for (int d : new int[] {0, -3, -2, -1, 1, 2, 3}) if (p.getPort() + d > 0 && p.getPort() + d < 65536) sendTo(p.getAddress(), p.getPort() + d, CHECK, check);
        } else if (kind == READY && (n < 24 || same(b, 4, id))) {
          peer = p.getAddress(); port = p.getPort(); connected = lastPacket = now();
          out.says("found the HomeBase, waking the camera");
          byte[] none = {0, 0, 0, 0, 1, 0, (byte) 255, 0, 0, 0};
          datagram(GATEWAY, none);
        }
        continue;
      }
      if (!p.getAddress().equals(peer) || p.getPort() != port) continue;
      if (kind == DATA || kind == PING || kind == PONG) silent = 0;
      if (kind == DATA) { lastPacket = now(); data(b, n); }
      else if (kind == PING) send(PONG, new byte[0]);
      else if (kind == PONG) pong = Arrays.copyOfRange(b, 4, n);
      else if (kind == ACK && n >= 10 && (b[4] & 255) == 0xd1 && b[5] == 0) { int c = be16(b, 6); for (int i = 0; i < c && 10 + 2 * i <= n; i++) unheard.remove(be16(b, 8 + 2 * i)); }
      else if (kind == END) { why = "the HomeBase ended the talk"; return; }
    }
  }
  private long connected;

  private void sendTo(InetAddress to, int port, int kind, byte[] body) throws Exception {
    byte[] m = new byte[4 + body.length];
    m[0] = (byte) (kind >> 8); m[1] = (byte) kind; m[2] = (byte) (body.length >> 8); m[3] = (byte) body.length;
    System.arraycopy(body, 0, m, 4, body.length);
    socket.send(new DatagramPacket(m, m.length, to, port));
  }
  private void send(int kind, byte[] body) throws Exception { sendTo(peer, port, kind, body); }

  /** One command, kept until the box confirms it. */
  private void datagram(int command, byte[] body) throws Exception {
    byte[] m = join(new byte[] {(byte) 0xd1, 0, (byte) (sequence >> 8), (byte) sequence, 'X', 'Z', 'Y', 'H', (byte) command, (byte) (command >> 8)}, body);
    unheard.put(sequence, m);
    sequence = sequence + 1 & 0xffff;
    send(DATA, m);
  }

  private void command(int cmd, int channel, byte[] plain, boolean text, int stream) throws Exception {
    byte[] body = plain;
    int sign = 0, ver = 1;
    if (mode <= 0 && OLD.contains(cam.box.substring(0, Math.min(5, cam.box.length())))) { ecb = first; mode = 1; }
    if (mode >= 1 && cmd != ALIVE) {
      if (version == 8) {
        byte[] nonce = new byte[12];
        new SecureRandom().nextBytes(nonce);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(gcm, "AES"), new GCMParameterSpec(128, nonce));
        c.updateAAD(AAD);
        byte[] x = c.doFinal(plain);
        int n = x.length - 16;
        body = join(Arrays.copyOfRange(x, n, x.length), nonce, le32(gcmWord++), Arrays.copyOf(x, n));
        ver = 8;
      } else body = aes(Cipher.ENCRYPT_MODE, ecb, pad(text ? Arrays.copyOf(plain, plain.length + 1) : plain));
      sign = mode;
    }
    datagram(cmd, join(le32(body.length), new byte[] {(byte) ver, (byte) counter++, (byte) channel, (byte) sign, (byte) stream, 0}, body));
  }

  // --- the camera on and off ---

  private void startVideo() throws Exception {
    sentStart = now();
    String key;
    if (newer || cam.ability >= 128) {
      if (ec == null) { KeyPairGenerator g = KeyPairGenerator.getInstance("EC"); g.initialize(new ECGenParameterSpec("secp256r1")); ec = g.generateKeyPair(); }
      ECPoint w = ((java.security.interfaces.ECPublicKey) ec.getPublic()).getW();
      key = hex(fixed(w.getAffineX(), 32)) + hex(fixed(w.getAffineY(), 32));
    } else {
      if (rsa == null) { KeyPairGenerator g = KeyPairGenerator.getInstance("RSA"); g.initialize(1024); rsa = g.generateKeyPair(); }
      key = hex(fixed(((RSAPublicKey) rsa.getPublic()).getModulus(), 128));
    }
    out.says("asked the camera for live video");
    if (one("T81A0 T8200X T8201X T8202 T8400 T8401 T8410 T8411 T8414 T8419 T8422 T8423 T8424 T8426 T8441 T8442 T8452 T8453 T84A1")) command(1700, cam.channel, utf(start(key)), true, 0);
    else command(SAY, cam.channel, utf(start(key)), true, bump++);
  }

  private boolean one(String models) { for (String m : models.split(" ")) if (cam.model.equals(m)) return true; return false; }

  /** The words that start a camera, as eufy's own app says them to this kind of box and camera. */
  String start(String key) {
    String who = "\"" + cam.account + "\"", t = "\"" + System.currentTimeMillis() + "\"";
    if (one("T81A0 T8200X T8201X T8202 T8400 T8401 T8410 T8411 T8414 T8419 T8422 T8423 T8424 T8426 T8441 T8442 T8452 T8453 T84A1"))
      return "{\"commandType\":1000,\"data\":{\"account_id\":" + who + ",\"cmd\":1000,\"mChannel\":" + cam.channel + ",\"mValue3\":0,\"mValue5\":0,\"mValueStrSub\":" + who + ",\"accountId\":" + who + ",\"camera_type\":0,\"encryptkey\":\"" + key + "\",\"entrytype\":0,\"ivalue\":1,\"restore\":0,\"streamtype\":0,\"video_type\":12,\"transaction\":" + t + "}}";
    boolean third = cam.box.startsWith("T8030"), sub = one("T8110 T8110E T8115 T8119 T8126 T8144 T814X T814XS T8170 T8170E T8200 T8201 T8210 T8210C T8214 T8220 T8221 T8222 T8223 T8224 T8354 T8410C T8420");
    return "{\"account_id\":" + who + ",\"cmd\":1003,\"mChannel\":" + cam.channel + ",\"mValue3\":1003,\"mValue5\":" + (one("T8420") ? 5 : 0) + (sub ? ",\"mValueStrSub\":" + who : "")
        + ",\"payload\":{\"ClientOS\":\"ANDROID\",\"accountId\":" + who + ",\"key\":\"" + key + "\",\"streamtype\":0,\"entrytype\":0,\"camera_type\":0,\"chn_list\":[]"
        + (sub ? "" : ",\"cameraType\":0") + (sub && !third ? "" : ",\"stitch_mode\":1") + (third ? ",\"extValue\":1000,\"audio_chn\":0,\"pip_cord\":\"\"" + (sub ? ",\"station_video_type\":0" : "") : "") + "},\"transaction\":" + t + "}";
  }

  private void stopVideo() throws Exception {
    if (sentStart == 0) return;
    if (cam.box.startsWith("T8030") && !one("T8115 T8180 T8215 T8217 T8223 T8224 T8354 T8404"))
      command(SAY, cam.channel, utf("{\"account_id\":\"" + cam.account + "\",\"cmd\":1004,\"mChannel\":" + cam.channel + ",\"mValue3\":0,\"payload\":{\"channel\":" + cam.channel + ",\"transaction\":\"" + System.currentTimeMillis() + "\"}}"), true, 0);
    else command(1004, cam.channel, le32(cam.channel), false, 0);
    Thread.sleep(60);
  }

  // --- what comes back ---

  private final int[] at = {-1, -1, -1, -1};
  @SuppressWarnings("unchecked") private final TreeMap<Integer, byte[]>[] early = new TreeMap[] {new TreeMap<>(), new TreeMap<>(), new TreeMap<>(), new TreeMap<>()};
  private final long[] hole = new long[4];
  private final ByteArrayOutputStream[] rest = {new ByteArrayOutputStream(), new ByteArrayOutputStream(), new ByteArrayOutputStream(), new ByteArrayOutputStream()};
  private int video, lost;
  private String answer = "";

  /** Pieces are numbered for each kind; one that comes too early waits for those before it. */
  private void data(byte[] b, int n) throws Exception {
    if (n < 8) return;
    int kind = b[5] & 3, no = be16(b, 6);
    send(ACK, new byte[] {(byte) 0xd1, b[5], 0, 1, b[6], b[7]});
    int step = at[kind] < 0 ? 1 : no - at[kind] & 0xffff;
    if (step == 0) return;
    byte[] body = Arrays.copyOfRange(b, 8, n);
    if (step > 0x8000) {
      if (0x10000 - step <= 1024) return; // had it
      early[kind].clear(); drop(kind); at[kind] = no; whole(kind, body); return; // it began to count anew
    }
    if (step > 1) {
      if (early[kind].isEmpty()) hole[kind] = now();
      early[kind].put(at[kind] + step, body);
      if (early[kind].size() > 400) skip(kind);
      return;
    }
    at[kind] = no;
    whole(kind, body);
    next(kind);
  }
  /** What waited and now follows. The keys run on past 65535, so that they stay in order. */
  private void next(int kind) throws Exception {
    while (!early[kind].isEmpty()) {
      int k = early[kind].firstKey();
      if ((k & 0xffff) != (at[kind] + 1 & 0xffff)) break;
      byte[] body = early[kind].remove(k);
      at[kind] = k & 0xffff;
      whole(kind, body);
    }
    if (!early[kind].isEmpty() && early[kind].firstKey() >= 0x10000 && at[kind] < 0x8000) { TreeMap<Integer, byte[]> m = new TreeMap<>(); for (Map.Entry<Integer, byte[]> e : early[kind].entrySet()) m.put(e.getKey() - 0x10000, e.getValue()); early[kind].clear(); early[kind].putAll(m); }
    hole[kind] = now();
  }
  private void holes(long t) throws Exception { for (int k = 0; k < 4; k++) if (!early[k].isEmpty() && t - hole[k] > (k == 1 ? 700 : 250)) skip(k); }
  private void skip(int kind) throws Exception { drop(kind); lost++; at[kind] = early[kind].firstKey() - 1 & 0xffff; next(kind); }
  private void drop(int kind) { rest[kind].reset(); if (kind == 1) { torn = true; unit.reset(); } }

  /** Messages lie end to end across the pieces: XZYH, what it is, how long, and the message. */
  private void whole(int kind, byte[] body) throws Exception {
    ByteArrayOutputStream r = rest[kind];
    if (r.size() == 0 && !(body.length > 0 && body[0] == 'X' && (body.length < 4 || body[1] == 'Z' && body[2] == 'Y' && body[3] == 'H'))) return; // the middle of something lost
    r.write(body);
    byte[] a = null;
    int from = 0;
    while (r.size() - from >= 16) {
      if (a == null) { if (need[kind] > r.size()) return; a = r.toByteArray(); }
      if (a[from] != 'X' || a[from + 1] != 'Z' || a[from + 2] != 'Y' || a[from + 3] != 'H') { from = a.length; break; }
      int size = le(a, from + 6);
      if (size < 0 || size > 8_000_000) { from = a.length; break; }
      if (a.length - from - 16 < size) { need[kind] = size + 16; break; }
      need[kind] = 0;
      message(kind, a[from + 4] & 255 | (a[from + 5] & 255) << 8, a[from + 10] & 255, a[from + 12] & 255, a[from + 13] & 255, Arrays.copyOfRange(a, from + 16, from + 16 + size));
      from += 16 + size;
    }
    if (a != null && from > 0) { r.reset(); if (from < a.length) r.write(a, from, a.length - from); }
  }
  private final int[] need = new int[4];

  private void message(int kind, int cmd, int ver, int channel, int sign, byte[] body) throws Exception {
    if (cmd == VIDEO) { if (channel == cam.channel || cam.box.equals(cam.sn)) picture(body, sign); return; }
    if (cmd == GATEWAY) { gateway(sign == 0 ? body : aes(Cipher.DECRYPT_MODE, first, pad(body)), ver); return; }
    if (cmd == ASKS && kind == 2) command(ASKS, 0, new byte[136], false, 0);
    if (kind == 0 && (cmd == SAY || cmd == 1700) && sentStart > 0 && lastPicture == 0) { int code = body.length == 0 ? 0 : le(Arrays.copyOf(body, Math.max(4, body.length)), 0); if (code != 0 && body.length <= 132) answer = " (it answered " + code + ")"; }
  }

  /** The box names a key; whoever has the account's keys can open the talk's own key with it. */
  private void gateway(byte[] b, int ver) throws Exception {
    int id = b.length >= 4 ? le(b, 0) : 0;
    if (id >= 1) {
      version = ver;
      gcm = Arrays.copyOf(ascii(tail(cam.box, 7) + cam.account.substring(Math.min(7, cam.account.length()))), 32);
    } else if (id == 0 || !OLD.contains(cam.box.substring(0, 5))) return;
    ecb = first; mode = 1; newer |= ver == 8;
    if (id < 1 || asking || keyed) return;
    asking = true;
    boolean ecc = ver == 8;
    byte[] sealed = Arrays.copyOfRange(b, 4, Math.min(b.length, 4 + (ecc ? 129 : 128)));
    new Thread(() -> {
      byte[] k = null;
      String trouble = "";
      try {
        for (int turn = 0; turn < 2 && k == null; turn++) {
          String mine = keys.find(id, ecc, turn > 0);
          if (mine == null || mine.isEmpty()) { trouble = "eufy gave no key for this HomeBase"; break; }
          trouble = "the key for this HomeBase does not fit";
          try { k = ecc ? unwrap(sealed, 0, mine.substring(0, 64)) : unrsa(sealed, mine); } catch (GeneralSecurityException | IllegalArgumentException e) { /* not this one */ }
        }
      } catch (Exception e) { trouble = "could not get the HomeBase's key: " + e.getMessage(); }
      byte[] got = k;
      String t = trouble;
      todo.add(() -> {
        asking = false;
        if (got == null) { out.says(t); return; }
        if (ecc) { gcm = Arrays.copyOf(got, 32); mode = 8; } else { ecb = Arrays.copyOf(got, 16); mode = 2; }
        keyed = true;
      });
    }, "eufy key").start();
  }

  // --- pictures ---

  private byte[] media;
  private boolean torn = true, hevc;
  private final ByteArrayOutputStream unit = new ByteArrayOutputStream();
  private int unitNo;
  private long unitTime;
  private boolean unitKey;
  private final TreeMap<Integer, byte[]> sets = new TreeMap<>();

  private void picture(byte[] b, int sign) throws Exception {
    video++;
    if (b.length < 22) return;
    int size = le(b, 0), no = be(b, 6);
    boolean key = (b[4] & 1) == 1;
    long time = le(b, 14) & 0xffffffffL;
    byte[] v = open(b, sign, size, key);
    if (v == null || v.length == 0) { lost++; torn = true; unit.reset(); return; }
    boolean begins = v.length > 3 && v[0] == 0 && v[1] == 0 && (v[2] == 1 || v[2] == 0 && v[3] == 1), full = size == 64000;
    if (unit.size() > 0 && !begins && no == unitNo && (time - unitTime & 0xffffffffL) <= 100) {
      unit.write(v);
      if (!full) { byte[] all = unit.toByteArray(); unit.reset(); show(all, unitKey, unitTime); }
      return;
    }
    if (unit.size() > 0) { unit.reset(); torn = true; }
    if (!begins) return;
    if (full) { unit.write(v); unitNo = no; unitTime = time; unitKey = key; } else show(v, key, time);
  }

  private byte[] open(byte[] b, int sign, int size, boolean key) {
    if (ec != null) try {
      if (key && b.length >= 0x97) { byte[] m = unwrap(b, 0x16, hex(fixed(((java.security.interfaces.ECPrivateKey) ec.getPrivate()).getS(), 32))); if (m != null) media = Arrays.copyOf(m, 32); }
      if (media != null && b.length >= 0xb3) {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(media, "AES"), new GCMParameterSpec(128, b, 0xa7, 12));
        c.updateAAD(AAD);
        byte[] x = Arrays.copyOfRange(b, 0xb3, b.length + 16);
        System.arraycopy(b, 0x97, x, b.length - 0xb3, 16);
        return c.doFinal(x);
      }
    } catch (Exception e) { /* not sealed this way */ }
    if (b.length > 25 && b[22] == 0 && b[23] == 0 && (b[24] == 1 || b[24] == 0 && b[25] == 1)) return Arrays.copyOfRange(b, 22, Math.min(b.length, size > 0 ? 22 + size : b.length));
    if (sign > 0 && size >= 128 && rsa != null && b.length >= 151 + 128) try {
      Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
      c.init(Cipher.DECRYPT_MODE, rsa.getPrivate());
      byte[] k = c.doFinal(b, 22, 128);
      if (k.length < 16) return null;
      byte[] head = aes(Cipher.DECRYPT_MODE, Arrays.copyOf(k, k.length >= 32 ? 32 : 16), Arrays.copyOfRange(b, 151, 279));
      return join(head, Arrays.copyOfRange(b, 279, Math.min(b.length, 151 + size)));
    } catch (Exception e) { return null; }
    return sign == 0 && size > 0 ? Arrays.copyOfRange(b, 22, Math.min(b.length, 22 + size)) : null;
  }

  /** A whole picture, in the shape the rest of the clock knows. */
  private void show(byte[] v, boolean key, long time) {
    Rtsp.Frame f = new Rtsp.Frame();
    List<byte[]> nals = new ArrayList<>();
    int from = -1;
    for (int i = 0; i + 2 < v.length; i++) if (v[i] == 0 && v[i + 1] == 0 && v[i + 2] == 1) {
      if (from >= 0) { int e = i; while (e > from && v[e - 1] == 0) e--; if (e > from) nals.add(Arrays.copyOfRange(v, from, e)); }
      from = i + 3; i += 2;
    }
    if (from >= 0 && from < v.length) nals.add(Arrays.copyOfRange(v, from, v.length));
    if (nals.isEmpty()) return;
    int h = nals.get(0)[0] >> 1 & 0x3f, a = nals.get(0)[0] & 0x1f;
    if (h >= 32 && h <= 34 && (nals.get(0)[0] & 0x81) == 0) { if (!hevc) sets.clear(); hevc = true; } else if (a == 7 || a == 8) { if (hevc) sets.clear(); hevc = false; }
    for (byte[] n : nals) {
      int k = hevc ? n[0] >> 1 & 0x3f : n[0] & 0x1f;
      if (hevc ? k >= 32 && k <= 34 : k == 7 || k == 8) sets.put(k, n);
      else if (hevc ? k < 32 : k >= 1 && k <= 5) { f.nals.add(n); f.key |= hevc ? k >= 16 && k <= 21 : k == 5; }
    }
    if (f.nals.isEmpty()) return;
    f.key |= key;
    if (f.key && sets.size() >= (hevc ? 3 : 2)) torn = false;
    if (torn) return;
    f.hevc = hevc;
    f.stamp = time * 90 & 0xffffffffL;
    f.sets.addAll(sets.values());
    if (lastPicture == 0) out.says("live video after " + (now() - started) / 100 / 10.0 + " s");
    lastPicture = now();
    out.frame(f);
  }

  // --- small tools ---

  /** ephemeral point (33), iv (16), sealed (48), proof (32): the key inside, or null if it is not for this private key. */
  static byte[] unwrap(byte[] b, int o, String mine) {
    try {
      if (b.length < o + 129) return null;
      KeyFactory kf = KeyFactory.getInstance("EC");
      AlgorithmParameters ap = AlgorithmParameters.getInstance("EC");
      ap.init(new ECGenParameterSpec("secp256r1"));
      ECParameterSpec curve = ap.getParameterSpec(ECParameterSpec.class);
      BigInteger p = ((ECFieldFp) curve.getCurve().getField()).getP(), x = new BigInteger(1, Arrays.copyOfRange(b, o + 1, o + 33));
      BigInteger y = x.modPow(BigInteger.valueOf(3), p).add(curve.getCurve().getA().multiply(x)).add(curve.getCurve().getB()).mod(p).modPow(p.add(BigInteger.ONE).shiftRight(2), p);
      if (y.testBit(0) != ((b[o] & 1) == 1)) y = p.subtract(y);
      byte[] s = agree(kf.generatePrivate(new ECPrivateKeySpec(new BigInteger(mine, 16), curve)), kf.generatePublic(new ECPublicKeySpec(new ECPoint(x, y), curve)));
      byte[] label = ascii("ECIES"), t = mac(s, label), k1 = mac(s, join(t, label)), t2 = mac(s, t), k = join(k1, mac(s, join(t2, label)));
      if (!MessageDigest.isEqual(mac(Arrays.copyOfRange(k, 16, 48), Arrays.copyOfRange(b, o + 33, o + 97)), Arrays.copyOfRange(b, o + 97, o + 129))) return null;
      Cipher c = Cipher.getInstance("AES/CBC/NoPadding");
      c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(k, 0, 16, "AES"), new IvParameterSpec(b, o + 33, 16));
      return Arrays.copyOf(c.doFinal(b, o + 49, 48), 32);
    } catch (Exception e) { return null; }
  }
  static byte[] agree(PrivateKey a, PublicKey b) throws Exception { javax.crypto.KeyAgreement g = javax.crypto.KeyAgreement.getInstance("ECDH"); g.init(a); g.doPhase(b, true); return g.generateSecret(); }

  private static byte[] unrsa(byte[] sealed, String mine) throws Exception {
    byte[] der = Base64.getDecoder().decode(mine.replaceAll("-----(BEGIN|END) (RSA )?PRIVATE KEY-----", "").replaceAll("[^A-Za-z0-9+/=]", ""));
    Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
    c.init(Cipher.DECRYPT_MODE, KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der)));
    return Arrays.copyOf(c.doFinal(sealed), 16);
  }

  static byte[] mac(byte[] key, byte[] m) throws Exception { Mac h = Mac.getInstance("HmacSHA256"); h.init(new SecretKeySpec(key, "HmacSHA256")); return h.doFinal(m); }
  /* the box itself uses this plain kind of AES for its first key */
  private static byte[] aes(int how, byte[] key, byte[] m) throws Exception { Cipher c = Cipher.getInstance("AES/ECB/NoPadding"); c.init(how, new SecretKeySpec(key, "AES")); return c.doFinal(m); }
  private static byte[] pad(byte[] m) { return Arrays.copyOf(m, Math.max(16, (m.length + 15) / 16 * 16)); }
  static byte[] join(byte[]... a) { int n = 0; for (byte[] x : a) n += x.length; byte[] o = new byte[n]; n = 0; for (byte[] x : a) { System.arraycopy(x, 0, o, n, x.length); n += x.length; } return o; }
  static byte[] fixed(BigInteger v, int n) { byte[] a = v.toByteArray(), o = new byte[n]; int k = Math.min(a.length, n); System.arraycopy(a, a.length - k, o, n - k, k); return o; }
  static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16)); return s.toString(); }
  static byte[] unhex(String s) { byte[] o = new byte[s.length() / 2]; for (int i = 0; i < o.length; i++) o[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16); return o; }
  private static byte[] ascii(String s) { return s.getBytes(StandardCharsets.ISO_8859_1); }
  private static byte[] utf(String s) { return s.getBytes(StandardCharsets.UTF_8); }
  private static String tail(String s, int n) { return s.substring(Math.max(0, s.length() - n)); }
  private static byte[] le32(int v) { return new byte[] {(byte) v, (byte) (v >> 8), (byte) (v >> 16), (byte) (v >> 24)}; }
  private static int le(byte[] b, int o) { return b[o] & 255 | (b[o + 1] & 255) << 8 | (b[o + 2] & 255) << 16 | (b[o + 3] & 255) << 24; }
  private static int be(byte[] b, int o) { return b[o] & 255 | (b[o + 1] & 255) << 8; }
  private static int be16(byte[] b, int o) { return (b[o] & 255) << 8 | b[o + 1] & 255; }
  private static boolean same(byte[] b, int o, byte[] id) { for (int i = 0; i < 20; i++) if (b[o + i] != id[i]) return false; return true; }
  /** AAAA-000000-BBBBB as the box writes it. */
  static byte[] did(String s) {
    String[] p = s.split("-");
    byte[] o = new byte[20], a = ascii(p[0]), c = ascii(p[2]);
    System.arraycopy(a, 0, o, 0, Math.min(8, a.length));
    int n = Integer.parseInt(p[1]);
    for (int i = 0; i < 4; i++) o[8 + i] = (byte) (n >> 24 - 8 * i);
    System.arraycopy(c, 0, o, 12, Math.min(8, c.length));
    return o;
  }
}
