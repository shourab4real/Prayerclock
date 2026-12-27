package home.prayerclock;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/** One camera on the home Wi-Fi. It stays connected and says when video starts and stops. All its work is on its own thread. */
final class Feed implements Runnable {
  enum Look { connecting, waiting, live, moving, signIn, noVideo, offline }

  interface Watcher { void look(Feed f, Look l); void remember(Feed f, boolean always); }
  interface Screen { void frame(Rtsp.Frame f); }

  static long CLIP = 200; // longer than any clip, in seconds
  final int id;
  final String name, url;
  private final String user, pass;
  private final Watcher watcher;
  volatile Look look = Look.connecting;
  private volatile boolean stopped = true;
  private volatile Socket socket;
  private Thread thread;
  /** True for a camera that sends video all the time, so "video started" does not mean motion. */
  private boolean always;
  private Rtsp.MotionGuess guess;
  private long lastFrame, firstFrame;
  private boolean fresh, wasRunning;
  private int bytes;
  private Look end;
  private double wait;
  private final Object lock = new Object();
  private final List<Rtsp.Frame> recent = new ArrayList<>();
  private Screen screen;

  Feed(int id, String name, String url, String user, String pass, boolean always, Watcher w) {
    this.id = id; this.name = name; this.url = url; this.user = user; this.pass = pass; this.always = always; watcher = w;
  }

  synchronized void start() {
    if (!stopped) return;
    stopped = false; fresh = true;
    thread = new Thread(this, "camera " + id);
    thread.start();
  }

  synchronized void stop() {
    stopped = true;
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
  private void say(Look l) { if (look != l && !stopped) { look = l; watcher.look(this, l); } }

  @Override public void run() {
    Thread me = Thread.currentThread();
    while (!stopped && thread == me) {
      end = Look.offline; wait = 5;
      try { talk(); } catch (Exception e) { /* tried again below */ }
      synchronized (lock) { recent.clear(); }
      fresh = false; firstFrame = 0;
      if (stopped || thread != me) return;
      say(end);
      try { Thread.sleep((long) (wait * 1000)); } catch (InterruptedException e) { return; }
    }
  }

  private void talk() throws Exception {
    URI u = new URI(url);
    long began = now(), tick = began;
    int ticks = 0;
    guess = new Rtsp.MotionGuess(); firstFrame = 0; bytes = 0; wasRunning = false; lastFrame = 0;
    try (Socket s = new Socket()) {
      socket = s;
      s.connect(new InetSocketAddress(u.getHost(), u.getPort() < 0 ? 554 : u.getPort()), 6000);
      s.setTcpNoDelay(true);
      s.setSoTimeout(250);
      boolean[] over = {false};
      Rtsp r = new Rtsp(url, user, pass, new Rtsp.Events() {
        public void send(byte[] d) { try { s.getOutputStream().write(d); } catch (Exception e) { over[0] = true; } }
        public void playing() { say(Look.waiting); }
        public void frame(Rtsp.Frame f) { got(f); }
        public void failed(Rtsp.Problem p) {
          over[0] = true;
          /* asking again and again with a wrong password could lock the camera's sign-in */
          if (p == Rtsp.Problem.SIGN_IN) { end = Look.signIn; wait = 600; } else if (p == Rtsp.Problem.NO_VIDEO) { end = Look.noVideo; wait = 2; } else wait = 3;
        }
      });
      r.start();
      byte[] b = new byte[65536];
      while (!stopped && !over[0]) {
        try {
          int n = s.getInputStream().read(b);
          if (n < 0) { end = Look.noVideo; wait = 1.5; return; }
          r.take(b, n);
        } catch (SocketTimeoutException e) { /* nothing for a moment */ }
        long t = now();
        if (over[0] || t - tick < 1000) continue;
        tick = t; ticks++;
        if (!r.playing) { if (t - began > 12000) return; continue; }
        if (ticks % 20 == 0) r.keepAlive();
        if ((System.nanoTime() - r.heard) / 1_000_000_000L > 65) return;
        second(t, began);
      }
      r.goodbye();
    } finally { socket = null; }
  }

  private void second(long t, long began) {
    long quiet = t - lastFrame;
    if (always) {
      guess.second(bytes);
      if (lastFrame > 0 && quiet > 60000) learn(false);
    } else if (firstFrame > 0) {
      if (quiet > 3000) { firstFrame = 0; synchronized (lock) { recent.clear(); } }
      else if (t - firstFrame > CLIP * 1000) learn(true);
    }
    bytes = 0;
    if (lastFrame == 0 || quiet > 3000) {
      wasRunning = false;
      if (t - began > 6000) fresh = false;
      say(Look.waiting);
    } else say(moving() ? Look.moving : Look.live);
  }

  private boolean moving() { return always ? guess.moving : !wasRunning; }
  private void learn(boolean on) { always = on; guess = new Rtsp.MotionGuess(); watcher.remember(this, on); }

  private void got(Rtsp.Frame f) {
    lastFrame = now();
    /* video that was already running at the first connection is not taken for motion */
    if (firstFrame == 0) { firstFrame = lastFrame; wasRunning = fresh; fresh = false; }
    if (!f.key) bytes += f.bytes();
    synchronized (lock) {
      if (f.key) recent.clear();
      if (recent.size() < 400) recent.add(f);
      if (screen != null) screen.frame(f);
    }
    if (!always) say(moving() ? Look.moving : Look.live);
  }
}
