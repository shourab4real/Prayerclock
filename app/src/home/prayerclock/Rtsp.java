package home.prayerclock;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * The RTSP conversation with one camera. It has no network code: bytes go in with take(), and what
 * to do next comes out through Events. Video arrives inside the same connection.
 */
final class Rtsp {
  enum Problem { SIGN_IN, NO_VIDEO, OTHER, CALL_BACK }

  interface Events {
    void send(byte[] data);
    void playing();
    void frame(Frame f);
    void failed(Problem p);
  }

  /** One picture of video, as the camera sent it. */
  static final class Frame {
    boolean hevc, key;
    long stamp; // the camera's own clock, 90000 a second
    /** SPS and PPS, with VPS first for HEVC */
    List<byte[]> sets = new ArrayList<>();
    List<byte[]> nals = new ArrayList<>();
    int bytes() { int n = 0; for (byte[] b : nals) n += b.length; return n; }
    /** the picture the way Android's decoder wants it */
    static byte[] joined(List<byte[]> parts) {
      int n = 0;
      for (byte[] p : parts) n += p.length + 4;
      byte[] o = new byte[n];
      n = 0;
      for (byte[] p : parts) {
        o[n + 3] = 1;
        System.arraycopy(p, 0, o, n + 4, p.length);
        n += p.length + 4;
      }
      return o;
    }
  }

  private final String user, pass;
  private String address;
  private final Events out;
  private byte[] buf = new byte[1 << 17];
  private int head, tail;
  private int cseq, nonceCount, channel;
  volatile String way = "";
  volatile int packets; // pieces of video so far
  private String step = "OPTIONS", stepUrl = "", session = "", base = "";
  private String[] stepHeaders = {};
  private boolean signed, basic, getParameter, ended;
  boolean playing;
  volatile boolean asked; // it wanted a sign-in
  volatile String said = ""; // its last answer, for the owner to read
  long heard = System.nanoTime();
  private final Map<Integer, String> pending = new HashMap<>();
  private Map<String, String> challenge = new HashMap<>();
  private Depacketizer pictures = new Depacketizer(false, new ArrayList<>());

  /** The ways to ask for video: with the sound, as most programs do; the picture alone; in packets of its own (UDP). */
  static final int SOUND = 0, ALONE = 1, PACKETS = 2, WAYS = 3;
  private int kind = SOUND, port;
  private String sound = "";
  Rtsp ask(int kind, int port) { this.kind = kind; this.port = port; return this; }
  static String name(int kind) { return "way " + (kind + 1); }
  /** What the pieces of video were, for a day when they make no picture. */
  String pieces() { return packets + " pieces: " + pictures.tell(); }
  /** What it was asked last, for the owner to read. */
  String asking() { return step; }

  Rtsp(String address, String user, String pass, Events out) {
    this.address = address; this.user = user; this.pass = pass; this.out = out;
  }

  /**
   * The ways to begin. Some boxes hang up on a caller they do not like, without a word:
   * 0 ours, 1 as ffmpeg does it, 2 as VLC does it, 3 the sign-in at once, 4 the sign-in on a connection of its own,
   * 5 the sign-in after a second, 6 with the short name of the camera, 7 the older kind of sign-in (basic) even if it offers the newer.
   */
  static final int MANNERS = 8, AT_ONCE = 3, CALLS_BACK = 4, SLOW = 5, SHORT = 6, OLDER = 7;
  volatile String offered = ""; // the kinds of sign-in it knows, and what program it is, for the owner to read
  private int manner;
  private boolean carried;
  Rtsp manner(int m, Map<String, String> number) {
    manner = m;
    if (m == 1) address = address.replaceFirst("^(rtsp://[^/:]+)(/|$)", "$1:554$2");
    if (m == AT_ONCE) basic = true;
    if (m == CALLS_BACK && number != null) { challenge = number; carried = true; }
    return this;
  }
  Map<String, String> number() { return challenge; }
  private String agent() { return manner == 1 ? "Lavf58.76.100" : manner == 2 ? "LibVLC/3.0.20 (LIVE555 Streaming Media v2016.11.28)" : "PrayerClock"; }
  /** How far the sign-in got, for the owner to read. */
  String signing() { return manner == AT_ONCE || carried ? "with the sign-in" : signed ? "after the sign-in" + (basic ? " (basic)" : " (digest)") : "before any sign-in"; }

  void start() { if (manner == AT_ONCE || carried) ask("DESCRIBE", address, "Accept: application/sdp"); else ask("OPTIONS", address); }

  void keepAlive() { if (playing) send(getParameter ? "GET_PARAMETER" : "OPTIONS", base, "Session: " + session); }

  void goodbye() {
    if (playing && !ended) send("TEARDOWN", base, "Session: " + session);
    ended = true;
  }

  private void ask(String method, String url, String... headers) {
    step = method; stepUrl = url; stepHeaders = headers; signed = false;
    send(method, url, headers);
  }

  private void send(String method, String url, String... headers) {
    pending.put(++cseq, method);
    StringBuilder t = new StringBuilder(method + " " + url + " RTSP/1.0\r\nCSeq: " + cseq + "\r\n");
    String a = authorization(method, url), who = "User-Agent: " + agent() + "\r\n";
    if (manner != 2) t.append(who);
    if (a != null) t.append("Authorization: ").append(a).append("\r\n");
    if (manner == 2) t.append(who);
    for (String h : headers) t.append(h).append("\r\n");
    out.send(t.append("\r\n").toString().getBytes(StandardCharsets.UTF_8));
  }

  private String authorization(String method, String url) {
    if (basic) return "Basic " + Base64.getEncoder().encodeToString((user + ":" + pass).getBytes(StandardCharsets.UTF_8));
    String realm = challenge.get("realm"), nonce = challenge.get("nonce");
    if (realm == null || nonce == null) return null;
    String a1 = md5(user + ":" + realm + ":" + pass), a2 = md5(method + ":" + url);
    String line = "Digest username=\"" + user + "\", realm=\"" + realm + "\", nonce=\"" + nonce + "\", uri=\"" + url + "\"";
    boolean auth = false;
    if (manner == SHORT) { url = url.replaceFirst("^rtsp://[^/]*", ""); a2 = md5(method + ":" + url); line = "Digest username=\"" + user + "\", realm=\"" + realm + "\", nonce=\"" + nonce + "\", uri=\"" + url + "\""; }
    String qop = challenge.get("qop");
    if (qop != null) for (String q : qop.split(",")) auth |= q.trim().equals("auth");
    if (auth) {
      String nc = String.format("%08x", ++nonceCount), c = String.format("%08x", new Random().nextInt());
      line += ", qop=auth, nc=" + nc + ", cnonce=\"" + c + "\", response=\"" + md5(a1 + ":" + nonce + ":" + nc + ":" + c + ":auth:" + a2) + "\"";
    } else line += ", response=\"" + md5(a1 + ":" + nonce + ":" + a2) + "\"";
    if (challenge.get("opaque") != null) line += ", opaque=\"" + challenge.get("opaque") + "\"";
    return line;
  }

  /** Digest sign-in is defined with MD5; it protects nothing else here. */
  static String md5(String s) {
    try {
      StringBuilder o = new StringBuilder();
      for (byte b : MessageDigest.getInstance("MD5").digest(s.getBytes(StandardCharsets.UTF_8))) o.append(String.format("%02x", b));
      return o.toString();
    } catch (Exception e) { throw new IllegalStateException(e); }
  }

  private void fail(Problem p) { if (!ended) { ended = true; out.failed(p); } }

  void take(byte[] data, int n) {
    heard = System.nanoTime();
    if (tail + n > buf.length) {
      int live = tail - head;
      byte[] to = live + n > buf.length ? new byte[Math.max(buf.length * 2, live + n)] : buf;
      System.arraycopy(buf, head, to, 0, live);
      buf = to; head = 0; tail = live;
    }
    System.arraycopy(data, 0, buf, tail, n);
    tail += n;
    while (!ended && next()) { }
    if (tail - head > 8_000_000) fail(Problem.OTHER);
  }

  /** One message or one piece of video; false when more bytes are needed. */
  private boolean next() {
    int left = tail - head;
    if (left < 4) return false;
    if (buf[head] == 0x24) {
      int size = (buf[head + 2] & 255) << 8 | buf[head + 3] & 255;
      if (left < 4 + size) return false;
      int on = buf[head + 1] & 255, from = head + 4;
      head = from + size;
      if (on == channel && (playing || step.equals("PLAY"))) { packets++; pictures.take(buf, from, from + size, out); }
      return true;
    }
    int end = head;
    while (end + 3 < tail && !(buf[end] == 13 && buf[end + 1] == 10 && buf[end + 2] == 13 && buf[end + 3] == 10)) end++;
    if (end + 3 >= tail) return false;
    String[] lines = new String(buf, head, end - head, StandardCharsets.UTF_8).split("\r\n");
    Map<String, List<String>> h = new HashMap<>();
    for (int i = 1; i < lines.length; i++) {
      int c = lines[i].indexOf(':');
      if (c > 0) h.computeIfAbsent(lines[i].substring(0, c).toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(lines[i].substring(c + 1).trim());
    }
    int size = number(one(h, "content-length"), 0);
    if (size < 0 || size > 1_000_000) { fail(Problem.OTHER); return false; }
    if (tail < end + 4 + size) return false;
    String body = new String(buf, end + 4, size, StandardCharsets.UTF_8);
    head = end + 4 + size;
    String[] first = lines[0].split(" ", 3);
    if (first.length >= 2 && first[0].startsWith("RTSP/")) answered(number(first[1], 0), h, body);
    return true;
  }

  private static int number(String s, int or) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return or; } }
  private static String one(Map<String, List<String>> h, String k) { List<String> l = h.get(k); return l == null ? "" : l.get(0); }

  private void answered(int code, Map<String, List<String>> h, String body) {
    String method = pending.remove(number(one(h, "cseq"), cseq));
    if (method == null) method = step;
    if (playing || !method.equals(step)) return;
    said = (step.equals("DESCRIBE") && code == 404 ? "there is nothing here now (404)" : step + " " + code) + (step.equals("DESCRIBE") && code != 401 && !asked ? ", and it did not ask for a sign-in" : "");
    if (code == 401) {
      asked = true;
      List<String> offers = h.get("www-authenticate");
      offered = kinds(offers) + (one(h, "server").isEmpty() ? "" : ", program: " + one(h, "server"));
      if (manner == AT_ONCE || manner == OLDER && signed) { said = "it refused the basic sign-in (401)"; fail(Problem.SIGN_IN); return; }
      if (manner == OLDER) { basic = signed = true; send(step, stepUrl, stepHeaders); return; }
      if (manner == SLOW) try { Thread.sleep(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
      if (manner == CALLS_BACK && !carried && learn(offers) && !basic) { fail(Problem.CALL_BACK); return; }
      /* refused once: the number that signs may have been too old, or the camera only pretends to know the newer kind of sign-in */
      if (signed) { if (basic || again) { said = "wrong user name or password (401)"; fail(Problem.SIGN_IN); return; } again = true; }
      if (again && !String.valueOf(offers).toLowerCase(Locale.ROOT).replace(" ", "").contains("stale=true") && plain(offers)) basic = true;
      else if (!learn(offers)) { fail(Problem.SIGN_IN); return; }
      signed = true;
      send(step, stepUrl, stepHeaders);
      return;
    }
    if (code == 403) { fail(Problem.SIGN_IN); return; }
    if (step.equals("OPTIONS")) { /* some cameras refuse this one but work anyway */
      getParameter = String.valueOf(h.get("public")).toUpperCase(Locale.ROOT).contains("GET_PARAMETER");
      ask("DESCRIBE", address, "Accept: application/sdp");
      return;
    }
    if (code != 200 && step.equals("SETUP") && sound == null) { play(); return; } // no sound, then
    if (code != 200) { fail(code == 404 || code >= 453 && code <= 455 || code == 503 ? Problem.NO_VIDEO : Problem.OTHER); return; }
    switch (step) {
      case "DESCRIBE":
        base = one(h, "content-base"); if (base.isEmpty()) base = one(h, "content-location"); if (base.isEmpty()) base = address;
        Track t = Track.read(body);
        if (t == null) { said = "no video in its description"; fail(Problem.NO_VIDEO); return; }
        pictures = new Depacketizer(t.hevc, t.sets);
        sound = kind == SOUND ? t.sound : "";
        ask("SETUP", join(base, t.control), (kind == PACKETS ? "Transport: RTP/AVP;unicast;client_port=" + port + "-" + (port + 1) : "Transport: RTP/AVP/TCP;unicast;interleaved=0-1"));
        break;
      case "SETUP":
        session = one(h, "session").split(";")[0].trim();
        if (sound == null) { play(); break; } // that was the answer about the sound
        /* the camera may choose another channel than the one asked for */
        java.util.regex.Matcher c = java.util.regex.Pattern.compile("interleaved=(\\d+)").matcher(one(h, "transport").toLowerCase(Locale.ROOT));
        boolean same = c.find();
        channel = same ? number(c.group(1), 0) : 0;
        if (!same && kind != PACKETS) way = ", but it wants to send the video another way (" + one(h, "transport").replaceAll(";.*", "") + ")";
        if (!sound.isEmpty()) { String c2 = sound; sound = null; ask("SETUP", join(base, c2), "Transport: RTP/AVP/TCP;unicast;interleaved=2-3", "Session: " + session); }
        else play();
        break;
      case "PLAY":
        playing = true;
        out.playing();
        break;
      default:
    }
  }

  /** Digest or Basic and their settings, without the numbers that change. */
  private static String kinds(List<String> offers) {
    if (offers == null) return "no kind of sign-in";
    StringBuilder b = new StringBuilder();
    for (String o : offers) {
      String[] p = o.trim().split(" ", 2);
      b.append(b.length() > 0 ? " and " : "").append(p[0]);
      if (p.length > 1) { Map<String, String> f = fields(p[1]); for (String k : new String[] {"algorithm", "qop", "stale"}) if (f.get(k) != null) b.append(" ").append(k).append("=").append(f.get(k)); }
    }
    return b.toString();
  }

  private boolean again;
  private static boolean plain(List<String> offers) { if (offers != null) for (String o : offers) if (o.toLowerCase(Locale.ROOT).startsWith("basic")) return true; return false; }

  private void play() { ask("PLAY", base, "Session: " + session, "Range: npt=0.000-"); }
  /** One packet that came by itself. */
  void packet(byte[] b, int n) { heard = System.nanoTime(); if (playing || step.equals("PLAY")) { packets++; pictures.take(b, 0, n, out); } }

  private boolean learn(List<String> offers) {
    if (offers == null) return false;
    for (String o : offers) if (o.toLowerCase(Locale.ROOT).startsWith("digest")) {
      Map<String, String> c = fields(o.substring(6));
      String a = c.get("algorithm");
      if ((a == null || a.equalsIgnoreCase("MD5")) && c.get("nonce") != null) { challenge = c; nonceCount = 0; return true; }
    }
    for (String o : offers) if (o.toLowerCase(Locale.ROOT).startsWith("basic")) { basic = true; return true; }
    return false;
  }

  static Map<String, String> fields(String text) {
    Map<String, String> m = new HashMap<>();
    StringBuilder k = new StringBuilder(), v = new StringBuilder();
    boolean value = false, quoted = false;
    for (char c : (text + ",").toCharArray()) {
      if (c == '"') quoted = !quoted;
      else if (c == ',' && !quoted) {
        if (k.toString().trim().length() > 0) m.put(k.toString().trim().toLowerCase(Locale.ROOT), v.toString().trim());
        k.setLength(0); v.setLength(0); value = false;
      } else if (c == '=' && !value) value = true;
      else (value ? v : k).append(c);
    }
    return m;
  }

  static String join(String base, String control) {
    if (control.toLowerCase(Locale.ROOT).startsWith("rtsp://")) return control;
    if (control.isEmpty() || control.equals("*")) return base;
    return base + (base.endsWith("/") || control.startsWith("/") ? "" : "/") + control;
  }

  /** The video part of a camera's description of itself. */
  static final class Track {
    int type = 96; boolean hevc; String control = "", sound = ""; List<byte[]> sets = new ArrayList<>();
    static Track read(String sdp) {
      Track t = new Track();
      boolean video = false, known = false, done = false, ear = false;
      for (String raw : sdp.split("\r?\n")) {
        String l = raw.trim(), u = l.toUpperCase(Locale.ROOT);
        if (l.startsWith("m=")) {
          ear = l.startsWith("m=audio") && t.sound.isEmpty();
          if (video) done = true;
          video = !done && l.startsWith("m=video");
          if (video) t.type = number(l.substring(l.lastIndexOf(' ') + 1), 96);
        } else if (ear && l.startsWith("a=control:")) t.sound = l.substring(10).trim();
        else if (!video) continue;
        else if (l.startsWith("a=control:")) t.control = l.substring(10);
        else if (l.startsWith("a=rtpmap:")) {
          if (u.contains("H265") || u.contains("HEVC")) t.hevc = known = true;
          if (u.contains("H264")) known = true;
        } else if (l.startsWith("a=fmtp:") && l.indexOf(' ') > 0) {
          Map<String, String> f = new HashMap<>();
          for (String p : l.substring(l.indexOf(' ')).split(";")) { String[] kv = p.split("=", 2); if (kv.length == 2) f.put(kv[0].trim().toLowerCase(Locale.ROOT), kv[1].trim()); }
          for (String k : new String[] {"sprop-parameter-sets", "sprop-vps", "sprop-sps", "sprop-pps"}) if (f.get(k) != null)
            for (String s : f.get(k).split(",")) try { t.sets.add(Base64.getDecoder().decode(s)); } catch (IllegalArgumentException e) { /* sent again with the video */ }
        }
      }
      return known ? t : null;
    }
  }

  /** Puts the small pieces a camera sends back together into whole pictures. */
  static final class Depacketizer {
    final boolean hevc;
    private final TreeMap<Integer, byte[]> sets = new TreeMap<>();
    private Frame now = new Frame();
    private ByteArrayOutputStream piece;
    private long time = -1;
    private int sequence = -1;
    private boolean torn = true; // wait for a whole picture before showing anything
    private boolean freshSets; // what the decoder needs came by just now, so the next picture stands on its own
    private int gaps, small;
    private final TreeMap<Integer, Integer> seen = new TreeMap<>();
    private final int given;
    String tell() { return (hevc ? "H265" : "H264") + ", kinds " + seen + ", gaps " + gaps + ", pictures " + small + ", settings given " + given + " now " + sets.size(); }

    Depacketizer(boolean hevc, List<byte[]> list) {
      this.hevc = hevc;
      for (byte[] d : list) if (d.length > 0) sets.put(kind(d[0]), d);
      given = sets.size();
    }
    private int kind(byte b) { return hevc ? b >> 1 & 0x3f : b & 0x1f; }

    void take(byte[] b, int s, int to, Events out) {
      if (to - s <= 12 || (b[s] >> 6 & 3) != 2) return;
      int number = (b[s + 2] & 255) << 8 | b[s + 3] & 255;
      long stamp = (b[s + 4] & 255L) << 24 | (b[s + 5] & 255) << 16 | (b[s + 6] & 255) << 8 | b[s + 7] & 255;
      int from = s + 12 + (b[s] & 15) * 4;
      if ((b[s] & 0x10) != 0) { if (from + 4 > to) return; from += 4 + ((b[from + 2] & 255) << 8 | b[from + 3] & 255) * 4; }
      if ((b[s] & 0x20) != 0) to -= b[to - 1] & 255;
      if (from >= to) return;
      if (sequence >= 0 && number != (sequence + 1 & 0xffff)) { torn = true; piece = null; gaps++; }
      sequence = number;
      if (time >= 0 && time != stamp) finish(out);
      time = stamp;
      unpack(b, from, to);
      if ((b[s + 1] & 0x80) != 0) finish(out);
    }

    private void unpack(byte[] b, int s, int to) {
      int header = hevc ? 2 : 1;
      if (to - s <= header) return;
      int k = kind(b[s]);
      if (k == (hevc ? 48 : 24)) { // several small ones together
        for (int i = s + header; i + 2 <= to; ) {
          int n = (b[i] & 255) << 8 | b[i + 1] & 255;
          i += 2;
          if (n == 0 || i + n > to) return;
          add(Arrays.copyOfRange(b, i, i + n));
          i += n;
        }
      } else if (k == (hevc ? 49 : 28)) { // one part of a big one
        if (to - s <= header + 1) return;
        int f = b[s + header];
        if ((f & 0x80) != 0) {
          piece = new ByteArrayOutputStream(32768);
          if (hevc) { piece.write(b[s] & 0x81 | (f & 0x3f) << 1); piece.write(b[s + 1]); } else piece.write(b[s] & 0xe0 | f & 0x1f);
        } else if (piece == null) return;
        piece.write(b, s + header + 1, to - s - header - 1);
        if ((f & 0x40) != 0) { add(piece.toByteArray()); piece = null; }
      } else if (k < (hevc ? 48 : 24)) add(Arrays.copyOfRange(b, s, to));
    }

    /** Some boxes put a whole picture with its settings in one piece, with the marks of a video file between them. Inside a proper part these marks cannot occur. */
    private void add(byte[] d) {
      int from = 0;
      for (int i = 0; i + 3 <= d.length; i++) if (d[i] == 0 && d[i + 1] == 0 && d[i + 2] == 1) {
        int end = i; while (end > from && d[end - 1] == 0) end--;
        if (end > from) one(from == 0 && end == d.length ? d : Arrays.copyOfRange(d, from, end));
        from = i + 3; i += 2;
      }
      if (from < d.length) one(from == 0 ? d : Arrays.copyOfRange(d, from, d.length));
    }

    private void one(byte[] d) {
      int k = kind(d[0]);
      seen.merge(k, 1, Integer::sum);
      if (hevc ? k >= 32 && k <= 34 : k == 7 || k == 8) { sets.put(k, d); freshSets = true; }
      else if (hevc ? k < 32 : k >= 1 && k <= 5) { now.nals.add(d); now.key |= freshSets || (hevc ? k >= 16 && k <= 21 : k == 5); }
    }

    private void finish(Events out) {
      Frame f = now;
      f.stamp = time;
      now = new Frame();
      time = -1;
      if (f.nals.isEmpty()) return;
      small++; freshSets = false;
      if (f.key && sets.size() >= (hevc ? 3 : 2)) torn = false;
      if (torn) return;
      f.hevc = hevc;
      f.sets.addAll(sets.values());
      out.frame(f);
    }
  }

  /** For a camera that never stops sending: a moving picture takes more bytes than a still one. */
  static final class MotionGuess {
    private double usual = -1;
    private int above, below, held;
    boolean moving;
    /** Once a second, with the bytes of that second's pictures, not counting whole (key) pictures. */
    void second(int bytes) {
      if (usual < 0) { usual = bytes; return; }
      if (moving) {
        held++;
        below = bytes < usual * 1.5 + 4000 ? below + 1 : 0;
        if (below >= 6) moving = false;
        if (held > 90) { moving = false; usual = bytes; } // the light or the view changed for good
      } else {
        above = bytes > usual * 2.2 + 12_000 ? above + 1 : 0;
        if (above >= 2) { moving = true; held = below = above = 0; } else if (above == 0) usual = usual * .95 + bytes * .05;
      }
    }
  }
}
