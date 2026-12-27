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
import java.util.concurrent.LinkedBlockingQueue;

/** Listens to the room. Until its name is called nothing is turned into words: Called compares the sound itself. Then only
    that piece of talk is handed over. The last two seconds are kept in memory and never saved. */
final class Ear extends Thread {
  interface Heard {
    void speech(ParcelFileDescriptor sound);
    void name();
    void silent();
    void clip(short[] said);
  }
  static final int RATE = 16000, STEP = 320; // 20 ms
  static final int NAME = 0, ASK = 1, TEACH = 2;
  private static InputStream playing;
  static File pretend; // only in the test build: sound to use instead of the microphone
  private static final byte[] END = new byte[0];
  private final Heard heard;
  private final Called called;
  private final int mode;
  private volatile boolean on = true;
  volatile boolean failed;

  Ear(int mode, Called called, Heard h) { super("ear"); this.mode = mode; this.called = called; heard = h; if (called != null) called.forget(); }
  void end() { on = false; }

  private LinkedBlockingQueue<byte[]> out;
  private double gain = 1, voice = 0;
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
    for (int i = 0; i < x.length; i++) { double v = x[i] * gain; if (v > 20000) v = 20000 + (v - 20000) * .3; if (v < -20000) v = -20000 + (v + 20000) * .3; int s = (int) Math.max(-32768, Math.min(32767, v)); b[2 * i] = (byte) s; b[2 * i + 1] = (byte) (s >> 8); }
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
      double[] levels = new double[100];
      int at = 0, loud = 0, quiet = 0, length = 0, rest = 0;
      short[] four = new short[Sound.STEP];
      double floor = 60;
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
          for (int i = 0; i < n / 2; i++) x[i] = (short) (b[2 * i] & 255 | b[2 * i + 1] << 8);
        }
        double sum = 0, mean = 0;
        for (short v : x) mean += v;
        mean /= STEP;
        for (short v : x) sum += (v - mean) * (v - mean);
        double level = Math.sqrt(sum / STEP);
        /* the quietest moment of the last two seconds is the room itself */
        levels[at % 100] = level;
        if (++at % 5 == 0) { double m = 1e9; for (int i = 0; i < Math.min(at, 100); i++) m = Math.min(m, levels[i]); floor = floor * .8 + Math.max(8, m * 1.25) * .2; }
        boolean talk = level > Math.max(45, floor * (out != null || clip != null ? 1.8 : 2.2));
        if (talk) voice = Math.max(level, voice * .97 + level * .03); else voice *= .9995;
        gain += (Math.max(1, Math.min(14, 3200 / Math.max(60, voice))) - gain) * .1;
        loud = talk ? loud + 1 : Math.max(0, loud - 1);
        quiet = talk ? 0 : quiet + 1;
        before.add(x);
        if (before.size() > 110) before.poll();
        if (rest > 0) rest--;

        if (mode == TEACH) {
          if (clip == null) { if (loud >= 5) { clip = new java.util.ArrayList<>(); int skip = Math.max(0, before.size() - 40); for (short[] y : before) if (skip-- <= 0) clip.add(y); } }
          else {
            clip.add(x);
            if (quiet > 32 || clip.size() > 500) { short[] y = new short[clip.size() * STEP]; for (int i = 0; i < clip.size(); i++) System.arraycopy(clip.get(i), 0, y, i * STEP, STEP); clip = null; loud = 0; heard.clip(y); }
          }
          continue;
        }

        if (out != null) {
          out.add(louder(x));
          length++;
          if (quiet > 32 || length > 600) { out.add(END); out = null; loud = 0; heard.silent(); }
        } else if ((mode == ASK || called == null) && loud >= 5) { open(before, 45); length = quiet = 0; }
        if (mode != NAME || called == null) continue;
        System.arraycopy(x, 0, four, (at - 1) % 4 * STEP, STEP);
        if (at % 4 != 0) continue;
        double like = called.feed(four);
        if (like < Called.MAYBE) continue;
        if (out == null) { open(before, 100); length = 0; }
        if (like >= Called.SURE && rest == 0) { rest = 75; heard.name(); }
      }
    } catch (Exception e) { failed = true; android.util.Log.w("PrayerClock", "ear", e); } finally {
      if (out != null) out.add(END);
      if (mic != null) try { mic.release(); } catch (Exception e) { /* gone */ }
    }
  }
}
