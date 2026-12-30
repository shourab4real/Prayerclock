package home.prayerclock;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** One real conversation: the owner's voice goes straight to Google's live model and its voice comes straight back, so there is no
    turning into words and reading aloud in between. The line is opened when its name was called and closed when the talk is over;
    before and after that nothing leaves the tablet. When somebody stops or starts talking is decided here, from how loud the one
    who called is, so a TV does not keep it waiting and does not get answers. */
final class Talk implements Guest {
  interface Page {
    /** up, you (words so far), say (words so far), do (a job), turn ("you" or "it" or "wait"), end (""), fail (why). */
    void tell(String what, JSONObject d);
  }
  static String from = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"; // changed only in the test build
  static final String[] MODELS = {"gemini-3.8-live", "gemini-4-live", "gemini-live-1"};
  static final int KINDS = MODELS.length * 2; // each with looking things up on the web, and without
  private static final byte[] STOP = new byte[0];

  private final Page page;
  private final String key;
  private final JSONObject setup;
  private final int kind;
  private final String text; // to be said once, without listening
  private final boolean only; // only to see whether it works
  private final LinkedBlockingQueue<String> out = new LinkedBlockingQueue<>();
  private final LinkedBlockingQueue<byte[]> sound = new LinkedBlockingQueue<>();
  private volatile Line line;
  private volatile boolean up, over;
  private volatile long began = System.nanoTime();

  Talk(String key, JSONObject setup, int kind, String text, boolean only, Page p) { this.key = key; this.setup = setup; this.kind = kind; this.text = text; this.only = only; page = p; }

  // --- the line ---

  void start() {
    Thread t = new Thread(this::run, "talk");
    t.setDaemon(true);
    t.start();
    if (!only) { Thread s = new Thread(this::play, "talk-sound"); s.setDaemon(true); s.start(); }
  }
  private void run() {
    String why = "net";
    try {
      line = new Line(from, key);
      if (over) return;
      JSONObject s = new JSONObject(setup.toString()).put("model", "models/" + MODELS[kind / 2]);
      if (kind % 2 == 1) { JSONArray a = s.optJSONArray("tools"), b = new JSONArray(); for (int i = 0; a != null && i < a.length(); i++) if (!a.getJSONObject(i).has("googleSearch")) b.put(a.getJSONObject(i)); s.put("tools", b); }
      line.write(1, new JSONObject().put("setup", s).toString());
      line.wait(only ? 9000 : 6000);
      while (!up) { String m = line.read(); if (m == null) { why = line.why; return; } if (new JSONObject(m).has("setupComplete")) up = true; }
      line.wait(0);
      why = "";
      log("live line is up after " + ms(began) + " ms, kind " + kind);
      tell("up", new JSONObject().put("kind", kind));
      if (only) return;
      Thread w = new Thread(this::write, "talk-out");
      w.setDaemon(true);
      w.start();
      if (text != null) { said = true; out.add("{\"realtimeInput\":{\"text\":" + JSONObject.quote(text) + "}}"); }
      while (!over) {
        String m = line.read();
        if (m == null) { why = line.why; return; }
        take(new JSONObject(m));
      }
    } catch (Exception e) { if (!over) { log("live " + e.getClass().getSimpleName() + " " + (e instanceof IOException ? e.getMessage() : "")); if (line != null && !line.why.isEmpty()) why = line.why; else why = "net"; } }
    finally {
      if (!over && !only) { if (!up || !answered) fail(why); else finish(); }
      if (only) { if (!up) try { tell("fail", new JSONObject().put("why", why)); } catch (Exception e) { /* nobody */ } shut(); }
    }
  }
  private void write() { try { while (!over) { String m = out.poll(500, TimeUnit.MILLISECONDS); if (m != null) line.write(1, m); } } catch (Exception e) { if (!over && line != null) line.close(); } }
  private void fail(String why) { if (over) return; log("live failed: " + why); JSONObject d = new JSONObject(); try { d.put("why", why).put("up", up); } catch (Exception e) { /* no */ } end(); tell("fail", d); }
  private void finish() { if (over) return; end(); tell("end", new JSONObject()); }
  void end() { over = true; sound.clear(); sound.add(STOP); shut(); }
  private void shut() { Line l = line; if (l != null) new Thread(l::close).start(); }
  @Override public boolean over() { return over; }
  private void tell(String what, JSONObject d) { page.tell(what, d); }
  private static long ms(long from) { return (System.nanoTime() - from) / 1_000_000; }
  private static void log(String s) { android.util.Log.i("PrayerClock", s); }

  // --- what comes back ---

  private volatile boolean answered; // it has said or done something
  private volatile boolean its, more; // it is its turn; more of this turn is still coming
  private volatile boolean skip; // it was interrupted: the rest of that turn is not played
  private volatile boolean bye;
  private volatile int jobs;
  private final StringBuilder you = new StringBuilder(), say = new StringBuilder();
  private volatile long asked; // when the owner stopped talking
  private boolean first;

  private void take(JSONObject m) throws Exception {
    JSONObject c = m.optJSONObject("serverContent");
    if (c != null) {
      if (c.optBoolean("interrupted")) { sound.clear(); flush = true; skip = false; more = false; }
      JSONObject t = c.optJSONObject("inputTranscription");
      if (t != null && !t.optString("text").isEmpty()) { you.append(t.optString("text")); if (follow && itself(you.toString(), before)) { log("live heard itself"); finish(); return; } tell("you", new JSONObject().put("t", you.toString().trim())); }
      t = c.optJSONObject("outputTranscription");
      if (t != null && !skip && !t.optString("text").isEmpty()) { say.append(t.optString("text")); tell("say", new JSONObject().put("t", say.toString().trim())); }
      t = c.optJSONObject("modelTurn");
      JSONArray p = t == null ? null : t.optJSONArray("parts");
      for (int i = 0; p != null && i < p.length(); i++) {
        JSONObject d = p.getJSONObject(i).optJSONObject("inlineData");
        if (d == null || !d.optString("mimeType").startsWith("audio/")) continue;
        answered = more = its = true;
        if (first) { first = false; log("live voice " + ms(asked) + " ms after the last word"); }
        if (!skip) sound.add(Base64.getDecoder().decode(d.getString("data")));
      }
      if (c.optBoolean("generationComplete") || c.optBoolean("turnComplete")) more = skip = false;
      if (c.optBoolean("turnComplete")) turnDone = true;
    }
    JSONObject j = m.optJSONObject("toolCall");
    JSONArray f = j == null ? null : j.optJSONArray("functionCalls");
    for (int i = 0; f != null && i < f.length(); i++) {
      JSONObject g = f.getJSONObject(i);
      answered = true;
      if (g.optString("name").equals("end_conversation")) { bye = true; result(g.optString("id"), g.optString("name"), "ok"); its = false; continue; }
      jobs++;
      did = true;
      log("live asks for " + g.optString("name") + " " + ms(asked) + " ms after the last word");
      tell("do", new JSONObject().put("id", g.optString("id")).put("name", g.optString("name")).put("args", g.optJSONObject("args")));
    }
    if (m.has("goAway")) bye = true;
  }
  /** What became of a job it asked for. */
  void result(String id, String name, String what) {
    try { out.add(new JSONObject().put("toolResponse", new JSONObject().put("functionResponses", new JSONArray().put(new JSONObject().put("id", id).put("name", name).put("response", new JSONObject().put("result", what))))).toString()); } catch (Exception e) { /* no */ }
  }
  void done(String id, String name, String what) { if (jobs > 0) jobs--; asked = System.nanoTime(); result(id, name, what); }

  // --- its voice ---

  /** Over Bluetooth its voice is heard long after it was sent. Until it has really been heard, what the microphone hears is itself. */
  private volatile int late = 150;
  private static int late(AudioTrack a) {
    try { android.media.AudioDeviceInfo d = a.getRoutedDevice(); int t = d == null ? 0 : d.getType(); return t == 8 || t == 7 || t == 26 || t == 27 || t == 30 ? 900 : 150; } catch (Exception e) { return 150; }
  }
  /** The words it was just asked are the words it just said: it heard itself, and that ends the talk. */
  static boolean itself(String you, String it) {
    String[] a = you.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N} ]", "").trim().split("\\s+"), b = it.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N} ]", "").trim().split("\\s+");
    if (a.length < 3 || b.length < 3 || it.trim().endsWith("?") && a.length < 5) return false; // a choice it offered may be repeated
    int[][] n = new int[a.length + 1][b.length + 1];
    for (int i = 1; i <= a.length; i++) for (int k = 1; k <= b.length; k++) n[i][k] = a[i - 1].equals(b[k - 1]) ? n[i - 1][k - 1] + 1 : Math.max(n[i - 1][k], n[i][k - 1]);
    return n[a.length][b.length] >= a.length * .75;
  }
  private String before = ""; // what it said before the owner's last words
  private volatile boolean flush, turnDone;
  private volatile boolean speaking;
  private volatile long quietAt = System.nanoTime(); // when it was last heard
  private void play() {
    AudioTrack a = null;
    long wrote = 0, sentAt = 0;
    try {
      int min = AudioTrack.getMinBufferSize(24000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
      a = new AudioTrack(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
          new AudioFormat.Builder().setSampleRate(24000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(), Math.max(min, 9600), AudioTrack.MODE_STREAM, android.media.AudioManager.AUDIO_SESSION_ID_GENERATE);
      a.play();
      if (text == null) { byte[] c = chime(); a.write(c, 0, c.length); wrote += c.length / 2; }
      boolean padded = true;
      while (!over) {
        if (flush) { flush = false; a.pause(); a.flush(); a.play(); wrote = 0; padded = true; speaking = false; quietAt = System.nanoTime(); }
        byte[] b = sound.poll(30, TimeUnit.MILLISECONDS);
        if (b == STOP) break;
        if (b != null) {
          if (!speaking) { speaking = true; echo = 0; late = late(a); spokeAt = System.nanoTime(); tell("turn", new JSONObject().put("who", "it")); }
          padded = false;
          /* small bites, so that it can be interrupted at once */
          for (int i = 0; i < b.length && !flush && !over; i += 1920) { int n = Math.min(1920, b.length - i); a.write(b, i, n); wrote += n / 2; }
          continue;
        }
        if (!padded && !more) { a.write(new byte[14400], 0, 14400); wrote += 7200; padded = true; }
        if (speaking && !more && padded && (a.getPlaybackHeadPosition() & 0xffffffffL) >= wrote - 7000) { if (sentAt == 0) { sentAt = System.nanoTime(); late = late(a); } if (ms(sentAt) >= late) { speaking = false; quietAt = System.nanoTime(); } } else sentAt = 0;
        if (!speaking && !more && sound.isEmpty()) after();
      }
      if (!flush && text != null) Thread.sleep(150);
    } catch (Exception e) { log("live sound " + e); if (!over) fail("sound"); } finally { if (a != null) try { a.pause(); a.flush(); a.release(); } catch (Exception e) { /* gone */ } }
  }
  /** Two soft notes: it is listening. */
  private static byte[] chime() {
    int n = 24000 * 17 / 100;
    byte[] b = new byte[n * 2];
    for (int i = 0; i < n; i++) {
      double t = i / 24000.0, u = t - .07, v = Math.sin(2 * Math.PI * 660 * t) * Math.min(1, t / .004) * Math.exp(-t / .045);
      if (u > 0) v += Math.sin(2 * Math.PI * 990 * u) * Math.min(1, u / .004) * Math.exp(-u / .04);
      int s = (int) (v * 3800);
      b[2 * i] = (byte) s; b[2 * i + 1] = (byte) (s >> 8);
    }
    return b;
  }
  /** Nobody is talking: whose turn is it, or is it over? */
  private void after() throws Exception {
    if (its && turnDone) {
      its = turnDone = false;
      quietAt = System.nanoTime();
      if (bye || text != null) { finish(); return; }
      /* it answered a sound in which there were no words */
      if (follow && you.toString().replaceAll("[^\\p{L}\\p{N}]", "").length() < 2) { log("live answered nothing"); finish(); return; }
      question = say.toString().trim().endsWith("?");
      tell("turn", new JSONObject().put("who", "you"));
    }
    if (text != null) { if (ms(began) > 15000) fail("slow"); return; }
    if (bye && jobs == 0 && ms(quietAt) > 1200 && !its) { finish(); return; }
    if (talking || !up) { if (!up && ms(began) > 7000) fail("slow"); return; }
    if (jobs > 0) { if (ms(asked) > 45_000) finish(); return; }
    if (asked != 0 && !answeredSince()) { if (ms(asked) > 7000) { if (answered) finish(); else fail("silent"); } return; }
    if (said && ms(quietAt) > (question ? 10_000 : loudRoom ? 5000 : 8000)) finish();
    if (!said && ms(began) > 9000) finish();
  }
  private boolean question, said;
  private volatile boolean follow; // what is heard now was said without its name
  private boolean answeredSince() { return quietAt > asked; }

  // --- the owner's voice ---

  private volatile boolean talking, loudRoom;
  private int low, high, long_;
  private double echo;
  private long spokeAt;
  private final double[] turn = new double[250]; // how loud this sentence was, over the last five seconds
  private int tn, more_;
  private double mine;
  private boolean words; // more than the name was said
  private final ArrayDeque<byte[]> lead = new ArrayDeque<>();
  private byte[] half;

  /** It was called: what was said since, starting a moment before the name. */
  @Override public void called(Collection<byte[]> before, boolean noisy) { loudRoom = noisy; talking = said = true; low = long_ = tn = more_ = 0; mine = 0; out.add("{\"realtimeInput\":{\"activityStart\":{}}}"); for (byte[] b : before) send(b); }
  /** It was tapped: wait for the first word. */
  @Override public void tapped() { began = System.nanoTime(); }
  /** 20 ms from the microphone. is: how loud. need: what the voice of the one who called has at least. voice: it sounds like talk. */
  @Override public void hear(byte[] b, double is, double need, boolean voice) {
    if (over || text != null) return;
    if (talking) {
      send(b);
      long_++;
      /* quiet is judged by this very sentence: well below how loud it was said, whatever else is on in the room */
      turn[tn++ % turn.length] = is;
      if (long_ % 10 == 0 && words) { double[] s = Arrays.copyOf(turn, Math.min(tn, turn.length)); Arrays.sort(s); mine = s[s.length * 4 / 5]; }
      if (is < Math.max(need, mine * .3)) low++; else { low = Math.max(0, low - 4); if (long_ > 14 && ++more_ > 6) words = true; }
      /* only its name was said: it goes on listening for the rest, and asks after two seconds */
      if (low >= (words ? 32 : 100) || long_ > 800) stop();
      return;
    }
    lead.add(b);
    if (lead.size() > 65) lead.poll();
    boolean loud;
    if (speaking) {
      /* its own voice comes back through the microphone: only a clearly louder one interrupts it */
      if (ms(spokeAt) < 700 + late) { echo = Math.max(echo, is); high = 0; return; }
      loud = is > Math.max(need * 1.2, echo * 1.5) && is > 24;
      echo += (is - echo) * (is > echo ? loud ? .004 : .05 : .002);
    } else { loud = is > need && voice; if (ms(quietAt) < 200) { high = 0; return; } }
    high = loud ? high + 1 : Math.max(0, high - 1);
    if (high < (speaking ? 11 : loudRoom ? 9 : 6)) return;
    begin();
  }
  @Override public boolean speaking() { return speaking; }
  /** Its name was called while it was talking: that always stops it. */
  int turns() { return turns; }
  /** It ended the talk at once, without a job: that was not meant for it. */
  boolean notForIt() { return bye && turns <= 1 && !did; }
  private volatile int turns;
  private volatile boolean did;
  @Override public void interrupt() { if (!talking && !over) begin(); }
  private void begin() {
    if (speaking || more) { if (more) skip = true; sound.clear(); flush = true; log("live was interrupted"); }
    high = low = long_ = tn = more_ = 0;
    mine = 0;
    words = talking = said = true;
    its = turnDone = false;
    you.setLength(0);
    before = say.toString();
    follow = turns > 0;
    out.add("{\"realtimeInput\":{\"activityStart\":{}}}");
    for (byte[] x : lead) send(x);
    lead.clear();
    try { tell("turn", new JSONObject().put("who", "talk")); } catch (Exception e) { /* no */ }
  }
  private void stop() {
    talking = false;
    turns++;
    if (half != null) { put(half); half = null; }
    out.add("{\"realtimeInput\":{\"activityEnd\":{}}}");
    asked = System.nanoTime();
    first = true;
    say.setLength(0);
    log("live: the owner stopped, " + long_ * 20 + " ms");
    try { tell("turn", new JSONObject().put("who", "wait")); } catch (Exception e) { /* no */ }
  }
  private void send(byte[] b) { if (half == null) { half = b; return; } byte[] t = Arrays.copyOf(half, half.length + b.length); System.arraycopy(b, 0, t, half.length, b.length); half = null; put(t); }
  private void put(byte[] b) { out.add("{\"realtimeInput\":{\"audio\":{\"mimeType\":\"audio/pcm;rate=16000\",\"data\":\"" + Base64.getEncoder().encodeToString(b) + "\"}}}"); }

  // --- a web socket ---

  private static final class Line implements Closeable {
    private final Socket s;
    private final DataInputStream in;
    private final OutputStream out;
    private final SecureRandom any = new SecureRandom();
    volatile String why = "";
    Line(String to, String key) throws Exception {
      URI u = URI.create(to);
      boolean tls = u.getScheme().equals("wss");
      int port = u.getPort() > 0 ? u.getPort() : tls ? 443 : 80;
      Socket p = new Socket();
      boolean fine = false;
      try {
        p.connect(new InetSocketAddress(u.getHost(), port), 4000);
        p.setTcpNoDelay(true);
        p.setSoTimeout(5000);
        if (tls) {
          SSLSocket t = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(p, u.getHost(), port, true);
          p = t;
          SSLParameters q = t.getSSLParameters();
          q.setEndpointIdentificationAlgorithm("HTTPS"); // it has to prove that it is Google
          t.setSSLParameters(q);
          t.startHandshake();
          if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(u.getHost(), t.getSession())) throw new IOException("not Google");
        }
        s = p;
        in = new DataInputStream(new BufferedInputStream(s.getInputStream(), 65536));
        out = s.getOutputStream();
        byte[] k = new byte[16];
        any.nextBytes(k);
        out.write(("GET " + u.getPath() + "?key=" + java.net.URLEncoder.encode(key, "UTF-8") + " HTTP/1.1\r\nHost: " + u.getHost() + (u.getPort() > 0 ? ":" + port : "")
            + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: " + Base64.getEncoder().encodeToString(k) + "\r\nSec-WebSocket-Version: 13\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
        StringBuilder h = new StringBuilder();
        while (h.indexOf("\r\n\r\n") < 0) { int c = in.read(); if (c < 0 || h.length() > 16000) throw new IOException("no line"); h.append((char) c); }
        if (!h.toString().startsWith("HTTP/1.1 101")) { why = h.substring(0, Math.min(40, Math.max(0, h.indexOf("\r")))); throw new IOException("no line: " + why); }
        fine = true;
      } finally { if (!fine) try { p.close(); } catch (IOException e) { /* closed */ } }
    }
    void wait(int ms) throws IOException { s.setSoTimeout(ms); }
    synchronized void write(int kind, String t) throws IOException { write(kind, t.getBytes(StandardCharsets.UTF_8)); }
    synchronized void write(int kind, byte[] b) throws IOException {
      int h = b.length < 126 ? 2 : b.length < 65536 ? 4 : 10;
      byte[] o = new byte[h + 4 + b.length], k = new byte[4];
      any.nextBytes(k);
      o[0] = (byte) (0x80 | kind);
      if (h == 2) o[1] = (byte) (0x80 | b.length); else if (h == 4) { o[1] = (byte) (0x80 | 126); o[2] = (byte) (b.length >> 8); o[3] = (byte) b.length; }
      else { o[1] = (byte) (0x80 | 127); for (int i = 0; i < 4; i++) o[6 + i] = (byte) (b.length >> 24 - 8 * i); }
      System.arraycopy(k, 0, o, h, 4);
      for (int i = 0; i < b.length; i++) o[h + 4 + i] = (byte) (b[i] ^ k[i & 3]);
      out.write(o);
      out.flush();
    }
    /** The next whole message, or null at the end; why then says what the other side gave as its reason. */
    String read() throws IOException {
      ByteArrayOutputStream all = new ByteArrayOutputStream();
      while (true) {
        int a = in.read(), b = in.read();
        if (a < 0 || b < 0) return null;
        long n = b & 127;
        if (n == 126) n = in.readUnsignedShort(); else if (n == 127) n = in.readLong();
        if (n < 0 || n + all.size() > 8_000_000) throw new IOException("too big");
        byte[] d = new byte[(int) n];
        in.readFully(d);
        int kind = a & 15;
        if (kind == 8) { if (d.length >= 2) why = ((d[0] & 255) << 8 | d[1] & 255) + " " + new String(d, 2, d.length - 2, StandardCharsets.UTF_8); return null; }
        if (kind == 9) { write(10, d); continue; }
        if (kind == 10) continue;
        all.write(d);
        if ((a & 128) != 0) return new String(all.toByteArray(), StandardCharsets.UTF_8);
      }
    }
    @Override public void close() { try { write(8, new byte[] {3, (byte) 232}); } catch (IOException e) { /* gone */ } try { s.close(); } catch (IOException e) { /* closed */ } }
  }
}
