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

/** Notices when someone starts and stops talking, and hands over only that piece of sound. While the room is quiet nothing is
    recognized. Sound is kept for about a second in memory and never saved. */
final class Ear extends Thread {
  interface Heard { void speech(ParcelFileDescriptor sound); }
  static final int RATE = 16000, STEP = 320; // 20 ms
  private static InputStream playing;
  static File pretend; // only in the test build: sound to use instead of the microphone
  private static final byte[] END = new byte[0];
  private final Heard heard;
  private volatile boolean on = true;
  volatile boolean failed;

  Ear(Heard h) { super("ear"); heard = h; }
  void end() { on = false; }

  @Override @android.annotation.SuppressLint("MissingPermission") public void run() {
    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
    AudioRecord mic = null;
    InputStream file = null;
    LinkedBlockingQueue<byte[]> out = null;
    try {
      if (pretend != null) { if (playing == null) playing = new FileInputStream(pretend); file = playing; }
      else {
        mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(RATE, AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) * 4));
        mic.startRecording();
        if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) { failed = true; return; }
      }
      ArrayDeque<byte[]> before = new ArrayDeque<>();
      double floor = 120;
      int loud = 0, quiet = 0, length = 0;
      while (on) {
        byte[] b = new byte[STEP * 2];
        if (mic != null) { int n = mic.read(b, 0, b.length); if (n < 0) { failed = true; return; } if (n < b.length) continue; }
        else { Thread.sleep(20); int n = file.read(b); if (n <= 0) java.util.Arrays.fill(b, (byte) 0); }
        double sum = 0;
        for (int i = 0; i < b.length; i += 2) { int v = (short) (b[i] & 255 | b[i + 1] << 8); sum += (double) v * v; }
        double level = Math.sqrt(sum / STEP);
        /* the quiet of this room: falls fast, rises slowly, so a fan or the fire does not count as talking */
        floor = level < floor ? floor * .9 + level * .1 : Math.min(3000, floor * 1.004 + .05);
        boolean talk = level > Math.max(180, floor * 2.6);
        if (out == null) {
          before.add(b);
          if (before.size() > 45) before.poll();
          loud = talk ? loud + 1 : Math.max(0, loud - 1);
          if (loud < 6) continue;
          ParcelFileDescriptor[] p = ParcelFileDescriptor.createPipe();
          LinkedBlockingQueue<byte[]> q = out = new LinkedBlockingQueue<>();
          q.addAll(before);
          before.clear();
          quiet = length = 0;
          Thread w = new Thread(() -> {
            try (OutputStream o = new ParcelFileDescriptor.AutoCloseOutputStream(p[1])) { for (byte[] x; (x = q.take()) != END; ) o.write(x); } catch (Exception e) { /* nobody listens any more */ }
          }, "ear-out");
          w.setDaemon(true);
          w.start();
          heard.speech(p[0]);
        } else {
          out.add(b);
          length++;
          quiet = talk ? 0 : quiet + 1;
          if (quiet > 32 || length > 600) { out.add(END); out = null; loud = 0; }
        }
      }
    } catch (Exception e) { failed = true; android.util.Log.w("PrayerClock", "ear", e); } finally {
      if (out != null) out.add(END);
      if (mic != null) try { mic.release(); } catch (Exception e) { /* gone */ }
    }
  }
}
