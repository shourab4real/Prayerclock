package home.prayerclock;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;

/** Listens to the room. Until its name is called nothing is turned into words: Called compares the sound itself. Then only
    that piece of talk is handed over. The last two seconds are kept in memory and never saved. */
final class Ear extends Thread {
  interface Heard {
    void speech(ParcelFileDescriptor sound);
    /** trusted: it stood out from everything heard in the last minute, so it was not the TV. noisy: something keeps talking in the room. */
    void name(boolean trusted, boolean noisy);
    void silent();
    /** Its caller stopped for a moment after saying the name. spoke: something else was said after the name first. */
    void pause(boolean spoke);
    void clip(short[] said);
    void claps();
    /** It heard something like its name and did not answer: "far" from sure, or "other" voice. */
    void almost(String why);
    /** How its name sounded this time, and the time before when that was missed: only numbers, to know it better next time. */
    void sounded(float[] now, float[] missed);
  }
  static final int RATE = 16000, STEP = 320; // 20 ms
  private final Bands bands = new Bands();
  private final double[][] parts = new double[150][];
  private double[] hush;
  private int softs, rise, fall;
  private double recent, top;
  static final int NAME = 0, ASK = 1, TEACH = 2;
  private static InputStream playing;
  private static int steps;
  static File pretend; // only in the test build: sound to use instead of the microphone
  private static final byte[] END = new byte[0];
  private final Heard heard;
  private final Called called;
  private final int mode;
  private volatile boolean on = true;
  volatile boolean failed;

  private volatile Guest guest; // a conversation that gets everything from now on
  private boolean given, says;
  private boolean tapped;
  void to(Guest t, boolean tapped) { this.tapped = tapped; given = false; guest = t; }
  Called other; // a second name: on Tablet 2, its own
  boolean words = true; // pieces of talk are wanted, to be turned into words
  int who; // which of the two was called: 0 or 1
  private int peakWho;
  Clap clap; // when claps are wanted
  Whose whose; // when only the owner may call it
  Sound.Numbers numbers;
  Ear(int mode, Called called, Heard h) { super("ear"); this.mode = mode; this.called = called; heard = h; if (called != null) called.forget(); }
  private void forget() { if (called != null) called.forget(); if (other != null) other.forget(); }
  void end() { on = false; }

  /* how loud the one who called it is: a TV or a fan in the room is softer than that, and does not count as going on talking */
  private static double caller;
  private static long callerAt;
  private final double[] levels = new double[110];
  private double line;
  private int low, spoke = -1;
  private boolean known; // it was called by this listening
  /* the loudest moment of each of the last 60 seconds: how loud the TV, or people talking, usually are here */
  private static final double[] minute = new double[60];
  private static int seconds;
  private final double[] wait = {-1, -1, -1};
  private double most;
  private void room(int at) {
    most = Math.max(most, smooth(at));
    if (at % 50 != 0) return;
    if (wait[2] >= 0) minute[seconds++ % 60] = wait[2]; // two seconds late, so that a call does not count as the room
    wait[2] = wait[1]; wait[1] = wait[0]; wait[0] = most;
    most = 0;
  }
  private static double usual(double part) {
    int n = Math.min(seconds, 60);
    if (n < 4) return 0;
    double[] s = java.util.Arrays.copyOf(minute, n);
    java.util.Arrays.sort(s);
    return s[(int) ((n - 1) * part)];
  }
  private double near() { return mode == ASK ? System.nanoTime() - callerAt < 25_000_000_000L ? Math.max(caller * .16, Math.min(caller * .5, usual(.85) * 1.1)) : 0 : known ? caller * .25 : 0; }
  private void calledNow(int at) {
    int n = Math.min(at, levels.length), old = Math.max(0, n - 55);
    double[] now = new double[Math.min(n, 50)], was = new double[old];
    for (int i = 0; i < now.length; i++) now[i] = levels[(at - 1 - i) % levels.length];
    for (int i = 0; i < old; i++) was[i] = levels[(at - 56 - i) % levels.length];
    java.util.Arrays.sort(now);
    java.util.Arrays.sort(was);
    caller = now[now.length * 4 / 5];
    callerAt = System.nanoTime();
    known = true;
    line = Math.min(caller * .6, Math.max(caller * .3, old > 10 ? was[old / 2] * 1.4 : 0));
    spoke = low = 0;
    while (low < now.length - 1 && smooth(at - low) < line) low++;
  }
  /** A voice clearly louder than the talk that fills the room: the TV may have covered a part of the name. */
  private boolean over(int at) {
    double[] now = new double[Math.min(Math.min(at, levels.length), 50)];
    for (int i = 0; i < now.length; i++) now[i] = levels[(at - 1 - i) % levels.length];
    java.util.Arrays.sort(now);
    double c = now[now.length * 4 / 5];
    return c > usual(.85) * 1.8 && usual(.5) > c * .12;
  }
  /** Somebody else said its name. With a TV on it cannot tell, and then loudness decides. */
  private boolean stranger(ArrayDeque<short[]> before) {
    if (whose == null) return false;
    int n = Math.min(before.size(), 88), skip = before.size() - n, k = 0;
    short[] y = new short[n * STEP];
    for (short[] b : before) if (skip-- <= 0) System.arraycopy(b, 0, y, STEP * k++, STEP);
    double o = whose.other(numbers, y);
    android.util.Log.i("PrayerClock", String.format(java.util.Locale.ROOT, "whose %.2f", o));
    return o > 1;
  }
  /* Someone who was not answered calls again. The second time within twenty seconds it needs much less to answer, and never asks whose voice it is. */
  private static long tried;
  private int peakAt = -1, nearAt = -100;
  private double peak;
  private float[] peakRow;
  private static float[] missedRow;
  private static boolean again() { return tried != 0 && System.nanoTime() - tried < 20_000_000_000L; }
  private void missed(String why) { tried = System.nanoTime(); missedRow = peakRow; java.util.Arrays.fill(wait, -1); most = 0; heard.almost(why); }
  /** How sure it has to be. Asked for less in a quiet room and when called again; with a TV on that holds only for a voice louder than the TV. */
  private double bar(int at) {
    double[] now = new double[Math.min(Math.min(at, levels.length), 50)];
    for (int i = 0; i < now.length; i++) now[i] = levels[(at - 1 - i) % levels.length];
    java.util.Arrays.sort(now);
    double c = now[now.length * 4 / 5];
    boolean calm = usual(.5) <= c * .12, clear = calm || c > usual(.85) * 1.3;
    return again() && clear ? 1.1 : calm ? 1.5 : over(at) ? 1.6 : 2.1;
  }
  private double voiced(int at) { double[] now = new double[Math.min(Math.min(at, levels.length), 50)]; for (int i = 0; i < now.length; i++) now[i] = levels[(at - 1 - i) % levels.length]; java.util.Arrays.sort(now); return now[now.length * 4 / 5]; }
  private double smooth(int at) { return (levels[(at - 1) % levels.length] + levels[(at + levels.length - 2) % levels.length] + levels[(at + levels.length - 3) % levels.length]) / 3; }

  /* while it talks itself, the tablet takes its own voice out of what the microphone hears, if it can */
  private android.media.audiofx.AcousticEchoCanceler less;
  private void still(AudioRecord mic) {
    try {
      if (less != null) { less.release(); less = null; }
      if (mic != null && android.media.audiofx.AcousticEchoCanceler.isAvailable()) { less = android.media.audiofx.AcousticEchoCanceler.create(mic.getAudioSessionId()); if (less != null) less.setEnabled(true); }
    } catch (Exception e) { less = null; }
  }

  private LinkedBlockingQueue<byte[]> out;
  private final Level ear = new Level();
  private void open(ArrayDeque<short[]> before, int most) throws java.io.IOException {
    ParcelFileDescriptor[] p = ParcelFileDescriptor.createPipe();
    LinkedBlockingQueue<byte[]> q = out = new LinkedBlockingQueue<>();
    int skip = Math.max(0, before.size() - most);
    for (short[] x : before) if (skip-- <= 0) q.add(louder(x));
    Thread w = new Thread(() -> {
      try (OutputStream o = new ParcelFileDescriptor.AutoCloseOutputStream(p[1])) { for (byte[] x; (x = q.take()) != END; ) o.write(x); } catch (Exception e) { /* nobody listens any more */ }
    }, "ear-out");
    w.setDaemon(true);
    w.start();
    heard.speech(p[0]);
  }
  /** A voice from across the room is made as loud as one close by. */
  private byte[] louder(short[] x) {
    byte[] b = new byte[x.length * 2];
    for (int i = 0; i < x.length; i++) { double v = x[i] * ear.gain; if (v > 20000) v = 20000 + (v - 20000) * .3; if (v < -20000) v = -20000 + (v + 20000) * .3; int s = (int) Math.max(-32768, Math.min(32767, v)); b[2 * i] = (byte) s; b[2 * i + 1] = (byte) (s >> 8); }
    return b;
  }

  @Override @android.annotation.SuppressLint("MissingPermission") public void run() {
    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
    AudioRecord mic = null;
    InputStream file = null;
    try {
      if (pretend != null) { if (playing == null) playing = new FileInputStream(pretend); file = playing; }
      else {
        mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(RATE * 4, AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) * 4));
        mic.startRecording();
        if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) { failed = true; return; }
      }
      ArrayDeque<short[]> before = new ArrayDeque<>();
      java.util.ArrayList<short[]> clip = null;
      int at = 0, loud = 0, quiet = 0, length = 0, rest = 0;
      short[] four = new short[Sound.STEP];
      long next = System.nanoTime();
      while (on) {
        short[] x = new short[STEP];
        if (mic != null) { int n = mic.read(x, 0, STEP); if (n < 0) { failed = true; return; } if (n < STEP) continue; }
        else {
          next += 20_000_000L;
          long w = (next - System.nanoTime()) / 1_000_000L;
          if (w > 0) Thread.sleep(w); else if (w < -2000) next = System.nanoTime();
          byte[] b = new byte[STEP * 2];
          int n = file.read(b);
          if (++steps % 5 == 0) android.util.Log.i("PrayerClock", "POS " + steps);
          for (int i = 0; i < n / 2; i++) x[i] = (short) (b[2 * i] & 255 | b[2 * i + 1] << 8);
        }
        double sum = 0, mean = 0;
        for (short v : x) mean += v;
        mean /= STEP;
        for (short v : x) sum += (v - mean) * (v - mean);
        double level = Math.sqrt(sum / STEP);
        ear.feed(level, out != null || clip != null, mode != NAME);
        boolean talk = ear.talk && level > near();
        levels[at % levels.length] = level;
        at++;
        Guest now = guest;
        if (mode == NAME && now == null) room(at); // a conversation is not the usual sound of the room
        if (clap != null && mode == NAME && now == null && clap.hear(x, usual(.6))) heard.claps();
        if (spoke >= 0) {
          if (smooth(at) < line) low++; else { low = 0; spoke++; }
          if (low >= 26) { heard.pause(spoke > 15); spoke = -1; }
        }
        loud = talk ? loud + 1 : Math.max(0, loud - 1);
        quiet = talk ? 0 : quiet + 1;
        before.add(x);
        if (before.size() > 150) before.poll();
        if (rest > 0) rest--;

        if (mode == TEACH) {
          /* the same measure as words(), against the quiet moments of the last three seconds; while a piece is taken the room stays as it was */
          double[] b5 = bands.of(x, 0, STEP);
          if (clip == null) { parts[softs++ % parts.length] = b5; if (softs > 15 && softs % 5 == 0 || hush == null) hush = Bands.room(parts, Math.min(softs, parts.length), .2); }
          recent = recent * .6 + Bands.over(b5, hush) * .4;
          if (clip == null) top = 0; else top = Math.max(top, recent);
          boolean up = softs > 25 && recent > (clip == null ? 1.3 : Math.max(1.18, 1 + (top - 1) * .05));
          rise = up ? rise + 1 : Math.max(0, rise - 1);
          fall = up ? 0 : fall + 1;
          if (clip == null) { if (rise >= 7) { clip = new java.util.ArrayList<>(); int skip = Math.max(0, before.size() - 40); for (short[] y : before) if (skip-- <= 0) clip.add(y); } }
          else {
            clip.add(x);
            if (fall > 38 || clip.size() > 330) { short[] y = new short[clip.size() * STEP]; for (int i = 0; i < clip.size(); i++) System.arraycopy(clip.get(i), 0, y, i * STEP, STEP); clip = null; rise = fall = 0; heard.clip(y); }
          }
          continue;
        }

        if (out != null) {
          out.add(louder(x));
          length++;
          if (quiet > 25 || length > 400) { out.add(END); out = null; loud = 0; heard.silent(); }
        } else if (now == null && (mode == ASK || called == null) && words && loud >= 8) { open(before, 45); length = quiet = 0; }
        if (now != null) {
          if (now.over()) { still(null); guest = null; given = false; forget(); rest = 25; continue; }
          boolean first = !given;
          if (first) { given = true; still(mic); if (tapped) now.tapped(); else { List<byte[]> l = new ArrayList<>(); for (short[] y : before) l.add(louder(y)); now.called(l, usual(.5) > caller * .12 && usual(.85) > ear.floor * 1.8); /* a fan is not a TV */ } }
          /* what counts as the owner still talking: a part of how loud the name was called, and more than a TV has */
          double need = tapped ? Math.max(24, usual(.85) * 1.1) : Math.max(caller * .15, Math.min(caller * .45, usual(.85) * 1.1));
          if (!first || tapped) now.hear(louder(x), smooth(at), Math.max(need, ear.floor * 1.5), ear.talk);
          if (called != null && now.speaking()) { if (!says) { says = true; forget(); } System.arraycopy(x, 0, four, (at - 1) % 4 * STEP, STEP); if (at % 4 == 0) { double l = called.feed(four); if (other != null) l = Math.max(l, other.feed(called)); if (l >= 2.1) now.interrupt(); } } else says = false;
          continue;
        }
        if (mode != NAME || called == null) continue;
        System.arraycopy(x, 0, four, (at - 1) % 4 * STEP, STEP);
        if (at % 4 != 0) continue;
        double like = called.feed(four);
        int which = 0;
        if (other != null) { double l = other.feed(called); if (l > like) { like = l; which = 1; } }
        if (rest == 0 && at - nearAt > 100 && (called.near || other != null && other.near)) { nearAt = at; heard.almost("far"); }
        if (peakAt >= 0 && at - peakAt > 45) { peakAt = -1; if (rest == 0) missed("far"); }
        if (like < (again() ? 1.1 : Called.MAYBE)) continue;
        if (words && out == null) { open(before, 100); length = quiet = 0; }
        if (rest == 0 && like < bar(at)) { if (peakAt < 0 || like > peak) { peakAt = at; peak = like; peakRow = called.now(); } continue; }
        if (rest == 0) { rest = 75; peakAt = -1; who = which; boolean second = again(), plain = usual(.85) < ear.floor * 1.8 || like >= 3 && voiced(at) > usual(.85) * 1.1; /* a fan hums all the time: whoever calls over it is no TV */ heard.sounded(called.now(), second ? missedRow : null); missedRow = null; length = quiet = 0; calledNow(at); java.util.Arrays.fill(wait, -1); most = 0; double u = usual(.85); boolean noisy = usual(.5) > caller * .12; if (noisy || second || !stranger(before)) { tried = caller > u * 1.4 ? 0 : System.nanoTime(); heard.name(plain || caller > u * (second ? 1 : 1.3), noisy); } else { spoke = -1; missed("other"); android.util.Log.i("PrayerClock", "another voice"); } }
      }
    } catch (Exception e) { failed = true; android.util.Log.w("PrayerClock", "ear", e); } finally {
      still(null);
      if (out != null) out.add(END);
      if (mic != null) try { mic.release(); } catch (Exception e) { /* gone */ }
    }
  }
}
