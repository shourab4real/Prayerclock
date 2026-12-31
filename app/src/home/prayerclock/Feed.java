package home.prayerclock;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** One camera on the home Wi-Fi. It stays connected and says when video starts and stops. All its work is on its own thread. */
final class Feed implements Runnable {
  enum Look { connecting, waiting, live, moving, signIn, noVideo, offline }

  interface Watcher { void look(Feed f, Look l); void remember(Feed f, boolean always); }
  interface Screen { void frame(Rtsp.Frame f); }

  // --- the full live video, straight from the HomeBase (Box.java); the camera's own signal above only says that something moves ---

  static long FULL = 15_000, WAKE = 27_000, BY_HAND = 300_000; // this long on the screen, at most this long to wake up, and at most when opened by hand
  private static final long REST = 8_000; // the box may send its signal for our own watching too, which is not motion
  interface Secrets { String find(Box.Cam c, int id, boolean newer, boolean anew) throws Exception; }
  static Secrets keys;
  volatile Box.Cam eye;
  private volatile Box box;
  private volatile boolean full;
  volatile boolean timeUp;
  private boolean hand;
  private int turns;
  private long watchBegan, fullBegan;
  private volatile long restUntil;
  private volatile String eyeSays = "";
  boolean watching() { return box != null; }
  String eyeSays() { return eyeSays; }

  /** The camera came on the screen, or left it. */
  synchronized void watch(boolean on, boolean byHand) {
    if (on) {
      hand = byHand;
      if (box != null || eye == null || stopped || timeUp) return;
      watchBegan = now(); fullBegan = 0; turns = 0;
      begin();
    } else { timeUp = false; if (box != null) enough(); }
  }
  private void begin() {
    Box[] me = {null};
    Box.Cam cam = eye;
    me[0] = new Box(cam, (id, newer, anew) -> keys == null ? "" : keys.find(cam, id, newer, anew), new Box.Out() {
      public void frame(Rtsp.Frame f) { whole(me[0], f); }
      public void says(String w) { if (box == me[0]) { eyeSays = w; wrote("live: " + w); } }
      public void over(String why) { ended(me[0], why); }
    });
    box = me[0];
    box.start();
  }
  private void enough() {
    Box b = box;
    box = null; full = false; restUntil = now() + REST; ours = now() + OURS; fresh = true;
    if (b != null) b.stop();
    synchronized (lock) { recent.clear(); }
  }
  private void whole(Box from, Rtsp.Frame f) {
    boolean first;
    synchronized (this) {
      if (box != from) return;
      first = !full;
      if (first && !f.key) return;
      if (first && fullBegan == 0) fullBegan = now();
      full = true;
      seen = System.currentTimeMillis();
      synchronized (lock) {
        if (f.key) recent.clear();
        if (recent.size() < 400) recent.add(f);
        if (screen != null) screen.frame(f);
      }
    }
    if (first) shows(hand ? Look.live : Look.moving);
  }
  /** Asked again and again, by the clock and not by the pictures, so that a picture that froze goes away too. */
  private void late() {
    synchronized (this) {
      if (box == null) return;
      long on = now() - (fullBegan > 0 ? fullBegan : watchBegan);
      if (on < (hand ? BY_HAND : fullBegan > 0 ? FULL : WAKE)) return;
      wrote(fullBegan > 0 ? "live: shown for " + on / 1000 + " s" : "live: the camera did not wake up"); timeUp = hand; enough();
    }
    shows(Look.noVideo);
  }
  private void ended(Box from, String why) {
    synchronized (this) {
      if (box != from || why.isEmpty()) return;
      eyeSays = why; wrote("live: " + why);
      /* it broke off: go on if there is still time to fill */
      if (++turns < 4 && now() - (fullBegan > 0 ? fullBegan : watchBegan) < (hand ? BY_HAND : fullBegan > 0 ? FULL : WAKE) - 3000) { full = false; begin(); return; }
      timeUp = hand && fullBegan > 0;
      enough();
    }
    shows(Look.noVideo);
  }
  private void shows(Look l) { if (stopped) return; look = l; watcher.look(this, l); }

  static long CLIP = 200; // longer than any clip, in seconds
  private static final long AGAIN = 6_000; // without video this long, connect anew
  private int pieces;
  final int id;
  final String name, url;
  final String user, pass;
  private final Watcher watcher;
  volatile Look look = Look.connecting;
  volatile String note = ""; // what happened last, in words
  private final java.util.ArrayDeque<String> diary = new java.util.ArrayDeque<>(); // each new answer and when it came, for a day when nobody was watching
  private String lastNote = "";
  private final java.util.Set<String> told = new java.util.HashSet<>(); // while a box keeps refusing, each answer is written once
  private int tries;
  private String until = "";
  private static String clock() { return new java.text.SimpleDateFormat("h:mm:ss", java.util.Locale.US).format(new java.util.Date()); }
  private void refused(String n) {
    synchronized (diary) { tries++; until = clock(); if (told.isEmpty()) tries = 1; }
    if (told.add(n)) wrote(n); else note = n;
  }
  void wrote(String n) {
    note = n;
    synchronized (diary) {
      if (n.equals(lastNote)) return;
      lastNote = n;
      diary.add(clock() + "  " + n);
      while (diary.size() > 16) diary.poll();
    }
  }
  volatile long seen; // the last video, time of day
  private volatile boolean stopped = true;
  private volatile Socket socket;
  private Thread thread;
  /** True for a camera that sends video all the time, so "video started" does not mean motion. */
  private boolean always;
  private Rtsp.MotionGuess guess;
  private volatile long lastFrame;
  private long firstFrame, lastEver;
  private boolean fresh, wasRunning;
  private long oldVideo = -60_000; // the last piece of video that was no motion
  /** Our own watching keeps the camera sending for a while, in several short pieces: those are not motion either. */
  private boolean old() { return fresh || eye != null && (now() < ours || now() - oldVideo < 12_000); }
  /** The box keeps a clip of our own watching and sends it some 10 or 20 seconds later. Taken for motion, it opened the camera again and again.
   *  So the first clip in the minute after watching is ours; the one after that is motion again, since we did not watch in between. */
  static long OURS = 60_000;
  private volatile long ours;
  private void mine() { if (now() < ours) { ours = 0; oldVideo = now(); wrote("a clip of our own watching, not motion"); } }
  private int bytes;
  private Look end;
  private double wait;
  private final Object lock = new Object();
  private final List<Rtsp.Frame> recent = new ArrayList<>();
  private Screen screen;

  Feed(int id, String name, String url, String user, String pass, boolean always, Watcher w) {
    this.id = id; this.name = name; this.url = url; this.user = user; this.pass = pass; this.always = always; watcher = w;
  }

  /** For the owner: the address without the sign-in, the last answer, and the last video. */
  String about() {
    StringBuilder b = new StringBuilder(url.replaceFirst("rtsp://([^@/]*@)?", ""));
    if (seen == 0 && pieces > 0) b.append(": video is coming (").append(pieces).append(" pieces) but there is no whole picture yet");
    b.append("\n\nWhat it answered, and when:");
    synchronized (diary) { for (String d : diary) b.append("\n").append(d); if (diary.isEmpty()) b.append("\nNothing yet"); if (tries > 0) b.append("\nRefused ").append(tries).append(tries == 1 ? " time" : " times").append(", last at ").append(until); }
    return b.toString();
  }

  synchronized void start() {
    if (!stopped) return;
    stopped = false; fresh = true;
    thread = new Thread(this, "camera " + id);
    thread.start();
  }

  synchronized void stop() {
    stopped = true;
    if (box != null) enough();
    timeUp = false;
    if (thread != null) thread.interrupt();
    Socket s = socket;
    if (s != null) new Thread(() -> { try { s.close(); } catch (Exception e) { /* closed */ } }).start();
    look = Look.connecting;
  }

  /** From the last whole picture on, so a camera appears at once. Null to stop. */
  void show(Screen s) {
    synchronized (lock) { screen = s; if (s != null) for (Rtsp.Frame f : recent) s.frame(f); }
  }

  private static long now() { return System.nanoTime() / 1_000_000; }
  private void say(Look l) { if (box == null && look != l && !stopped) { look = l; watcher.look(this, l); } }

  @Override public void run() {
    Thread me = Thread.currentThread();
    while (!stopped && thread == me) {
      late();
      if (full || now() < restUntil) { try { Thread.sleep(200); } catch (InterruptedException e) { return; } continue; }
      end = Look.offline; wait = 5;
      try { talk(); } catch (Exception e) {
        Rtsp r = now;
        /* cut off while it has video: ask in another way, and at once, since a clip is short */
        if (r != null && !(e instanceof SocketTimeoutException) && !(e instanceof java.net.ConnectException)) { cut(r, "it cut the connection off"); say(end); try { Thread.sleep((long) (wait * 1000)); } catch (InterruptedException x) { return; } forget(); firstFrame = 0; continue; }
        wrote(e instanceof java.net.ConnectException ? "it refused the connection" : e instanceof SocketTimeoutException ? "nothing answers at this address" : String.valueOf(e.getMessage())); }
      forget();
      if (now() >= restUntil && !full) fresh = false;
      firstFrame = 0;
      if (stopped || thread != me) return;
      say(end);
      try { Thread.sleep((long) (wait * 1000)); } catch (InterruptedException e) { return; }
    }
  }

  private static final Map<String, Integer> GOOD = new java.util.concurrent.ConcurrentHashMap<>(); // the way that works, for each box
  private volatile Rtsp now;
  private int kind = -1, cuts;
  private static final Map<String, Integer> LIKED = new java.util.concurrent.ConcurrentHashMap<>(); // the way to begin that works, for each camera, since each has its own setting
  private static final Map<String, long[]> BUSY = new java.util.concurrent.ConcurrentHashMap<>(); // a box that is being asked for a clip: by whom, until when
  private int manner;
  private int gone;
  volatile boolean coming; // video has begun
  boolean pictured() { return lastFrame > 0 || full; }
  private boolean polite;
  private boolean cutting; // it has video but keeps refusing us
  private Map<String, String> number;
  private void cut(Rtsp r, String what) {
    if (lastFrame > 0) { ended(what); return; }
    end = Look.noVideo;
    BUSY.put(box(), new long[] {id, now() + 3000}); // the other cameras hold still, the box can only talk to a few
    if (r.asking().equals("OPTIONS") || r.asking().equals("DESCRIBE")) { /* it does not like how we begin */
      if (!r.offered.isEmpty() && told.add(r.offered)) wrote("it offers this sign-in: " + r.offered);
      refused("hello " + (manner + 1) + ": " + what + " at " + r.asking() + " " + r.signing());
      number = null;
      cutting = true;
      cuts++;
      if (LIKED.containsKey(url)) { if (cuts % 3 == 0) LIKED.remove(url); wait = .3; return; }
      manner = (manner + 1) % Rtsp.MANNERS;
      wait = manner == 0 ? 2 : .2; // after a whole round a little rest, in case it only needs a moment
      return;
    }
    LIKED.put(url, manner);
    if (r.packets > 0) wrote("no whole picture in " + r.pieces());
    wrote(what + " at " + r.asking() + " (hello " + (manner + 1) + ", " + Rtsp.name(kind) + ")");
    if (!GOOD.containsKey(box())) kind = (kind + 1) % Rtsp.WAYS;
    else if (cuts % 3 == 2) GOOD.remove(box());
    wait = ++cuts % 9 == 0 ? 3 : .3;
  }
  /** The video is over. When the box ends it early, ask in the other way next time: with the sound, or the picture alone. */
  private void ended(String what) {
    long s = (lastFrame - videoBegan + 500) / 1000;
    wrote(what + " after " + s + " s of video (" + Rtsp.name(kind) + ")");
    if (s < 8 && kind != Rtsp.PACKETS) GOOD.put(box(), kind == Rtsp.SOUND ? Rtsp.ALONE : Rtsp.SOUND);
    end = Look.noVideo; wait = .3;
  }
  private long videoBegan;
  private String box() { return url.replaceFirst("(rtsp://[^/]*).*", "$1"); }

  private void forget() { synchronized (lock) { if (!full) recent.clear(); } }

  private void talk() throws Exception {
    now = null;
    for (long[] b; !stopped && (b = BUSY.get(box())) != null && b[0] != id && b[1] > now(); ) Thread.sleep(200);
    if (LIKED.containsKey(url)) manner = LIKED.get(url);
    if (GOOD.containsKey(box())) kind = GOOD.get(box()); else if (kind < 0) kind = Rtsp.SOUND;
    java.net.DatagramSocket[] own = kind == Rtsp.PACKETS ? pair() : null;
    URI u = new URI(url);
    long began = now(), tick = began;
    int ticks = 0;
    long flowed = 0; pieces = 0; coming = false;
    guess = new Rtsp.MotionGuess(); firstFrame = 0; bytes = 0; wasRunning = false; lastFrame = 0;
    try (Socket s = new Socket()) {
      socket = s;
      s.connect(new InetSocketAddress(u.getHost(), u.getPort() < 0 ? 554 : u.getPort()), 6000);
      s.setTcpNoDelay(true);
      s.setSoTimeout(250);
      boolean[] over = {false}, broke = {false};
      Rtsp[] mine = {null};
      Rtsp r = new Rtsp(url, user, pass, new Rtsp.Events() {
        public void send(byte[] d) { try { s.getOutputStream().write(d); } catch (Exception e) { over[0] = broke[0] = true; } }
        public void playing() { LIKED.put(url, manner); wrote("signed in and connected, waiting for video (hello " + (manner + 1) + ", " + Rtsp.name(kind) + ")" + mine[0].way); say(Look.waiting); }
        public void frame(Rtsp.Frame f) { got(f); }
        public void failed(Rtsp.Problem p) {
          over[0] = true;
          if (p == Rtsp.Problem.CALL_BACK) { number = mine[0].number(); end = look; wait = .05; return; }
          number = null;
          /* it asked who we are, so there was video a moment ago: ask again at once, a few times */
          boolean askedUs = mine[0].asked || manner == Rtsp.AT_ONCE && gone > 0; // told at once who we are, it has no need to ask
          if (p == Rtsp.Problem.NO_VIDEO && askedUs && !polite && ++gone < 20) {
            if (!mine[0].offered.isEmpty() && told.add(mine[0].offered)) wrote("it offers this sign-in: " + mine[0].offered);
            refused("hello " + (manner + 1) + ": it took the sign-in and then said nothing is here (404)");
            end = Look.noVideo; wait = .2; return; // this way of signing in is fine, so keep it
          }
          if (p == Rtsp.Problem.NO_VIDEO) polite = askedUs; // this one asks who we are even with nothing to show
          gone = 0;
          if (p == Rtsp.Problem.NO_VIDEO) { manner = 0; cutting = false; told.clear(); }
          /* a box that hangs up on some and refuses others has not said that the password is wrong: go on with the next way */
          if (p == Rtsp.Problem.SIGN_IN && cutting) {
            refused("hello " + (manner + 1) + ": " + mine[0].said);
            BUSY.put(box(), new long[] {id, now() + 3000});
            manner = (manner + 1) % Rtsp.MANNERS; end = Look.noVideo; wait = manner == 0 ? 2 : .2; return;
          }
          /* an unusual way was refused: that says nothing about the password, so ask the usual way */
          if (p == Rtsp.Problem.SIGN_IN && manner != 0) { refused("hello " + (manner + 1) + ": " + mine[0].said); LIKED.remove(url); manner = 0; end = Look.noVideo; wait = .5; return; }
          wrote(mine[0].said);
          /* asking again and again with a wrong password could lock the camera's sign-in */
          if (p == Rtsp.Problem.SIGN_IN) { end = Look.signIn; wait = 90; } else if (p == Rtsp.Problem.NO_VIDEO) { end = Look.noVideo; wait = 1; } else wait = 3;
        }
      }).ask(kind, own == null ? 0 : own[0].getLocalPort()).manner(manner, number);
      number = null;
      mine[0] = now = r;
      r.start();
      byte[] b = new byte[65536];
      while (!stopped && !over[0]) {
        try {
          if (own != null && r.playing) {
            java.net.DatagramPacket d = new java.net.DatagramPacket(b, b.length);
            try { own[0].receive(d); if (d.getAddress().equals(s.getInetAddress())) r.packet(b, d.getLength()); } catch (SocketTimeoutException e) { /* none */ }
          }
          if (own != null && r.playing && s.getInputStream().available() == 0) { /* only packets now */ } else {
          int n = s.getInputStream().read(b);
          if (n < 0) { if (r.playing && lastFrame == 0 && r.packets > 0) wrote("no whole picture in " + r.pieces()); if (!r.playing) { cut(r, "it hung up"); return; } if (lastFrame > 0) { ended("it ended the connection"); return; } wrote("it closed the connection after " + r.said); end = Look.noVideo; wait = 1; return; }
          r.take(b, n);
          }
        } catch (SocketTimeoutException e) { /* nothing for a moment */ }
        long t = now();
        late();
        if (full || t < restUntil) { end = look; wait = .2; break; } // the real thing is on
        /* show the camera with the first piece of video; the picture itself follows */
        if (r.packets != pieces) { flowed = t; pieces = r.packets; if (lastFrame == 0 && !coming && !always) { if (old()) { mine(); if (!fresh) oldVideo = t; } else { coming = true; say(Look.moving); } } }
        if (over[0] || t - tick < 1000) continue;
        tick = t; ticks++;
        if (!r.playing) { if (t - began > 12000) { wrote("it stopped answering after " + r.said); return; } continue; }
        /* some base stations send a clip only to those who asked after it began: ask again now and then */
        if (coming && lastFrame == 0 && t - flowed > 3000) coming = false;
        /* while pieces come in, a whole picture is on its way: some cameras send one only every few seconds */
        if (t - Math.max(began, lastFrame) > (t - flowed < 2500 ? 20_000 : AGAIN)) {
          if (lastFrame == 0 && r.packets > 0) wrote("no whole picture in " + r.pieces());
          if (lastFrame == 0) { if (!GOOD.containsKey(box())) kind = (kind + 1) % Rtsp.WAYS; } end = Look.waiting; wait = .2; break; }
        if (ticks % 20 == 0) r.keepAlive();
        if ((System.nanoTime() - r.heard) / 1_000_000_000L > 65) return;
        second(t, began);
      }
      if (broke[0] && !stopped) { cut(r, "it cut the connection off"); return; }
      r.goodbye();
    } finally { socket = null; if (own != null) for (java.net.DatagramSocket x : own) x.close(); }
  }

  /** Two doors next to each other, as the rules ask: an even one for the video and the next for its reports. */
  private static java.net.DatagramSocket[] pair() throws java.io.IOException {
    for (int i = 0; ; i++) {
      int p = 20000 + 2 * (int) (Math.random() * 12000);
      java.net.DatagramSocket a = null;
      try { a = new java.net.DatagramSocket(p); a.setReceiveBufferSize(1 << 20); a.setSoTimeout(20); return new java.net.DatagramSocket[] {a, new java.net.DatagramSocket(p + 1)}; }
      catch (java.net.SocketException e) { if (a != null) a.close(); if (i > 20) throw e; }
    }
  }

  private void second(long t, long began) {
    long quiet = t - lastFrame;
    if (always) {
      guess.second(bytes);
      if (lastEver > 0 && t - lastEver > 60000) learn(false);
    } else if (firstFrame > 0) {
      if (quiet > 3000) { firstFrame = 0; forget(); }
      else if (t - firstFrame > CLIP * 1000) learn(true);
    }
    bytes = 0;
    if (lastFrame == 0 || quiet > 3000) {
      wasRunning = false;
      if (t - began > 6000) fresh = false;
      if (!(coming && lastFrame == 0)) say(Look.waiting);
    } else say(moving() ? Look.moving : Look.live);
  }

  private boolean moving() { return always ? guess.moving : !wasRunning; }
  private void learn(boolean on) { always = on; guess = new Rtsp.MotionGuess(); watcher.remember(this, on); }

  private void got(Rtsp.Frame f) {
    if (full) return;
    if (lastFrame == 0) { videoBegan = now(); wrote("video came"); GOOD.put(box(), kind); cuts = 0; }
    lastFrame = lastEver = now();
    seen = System.currentTimeMillis();
    /* video that was already running at the first connection is not taken for motion */
    if (firstFrame == 0) { firstFrame = lastFrame; wasRunning = old(); mine(); fresh = false; }
    if (wasRunning) oldVideo = lastFrame;
    if (!f.key) bytes += f.bytes();
    synchronized (lock) {
      if (f.key) recent.clear();
      if (recent.size() < 400) recent.add(f);
      if (screen != null) screen.frame(f);
    }
    if (!always) say(moving() ? Look.moving : Look.live);
  }
}
