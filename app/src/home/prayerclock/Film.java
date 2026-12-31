package home.prayerclock;

import android.graphics.*;
import android.media.*;
import android.util.Base64;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.concurrent.LinkedBlockingQueue;

/** Makes a video (MP4, H.264, no sound) out of single pictures, on a thread of its own. */
final class Film extends Thread {
  interface Done { void film(File f); }
  private static final Object[] END = {};
  private final LinkedBlockingQueue<Object[]> in = new LinkedBlockingQueue<>(240);
  private final int w, h;
  private final File to;
  private final Done done;
  Film(int w, int h, File to, Done done) { super("film"); this.w = w / 2 * 2; this.h = h / 2 * 2; this.to = to; this.done = done; setPriority(MIN_PRIORITY + 1); }
  /** A picture and when it was, in ms from the beginning. When the tablet cannot keep up, some are left out. */
  void add(int ms, String jpg) { in.offer(new Object[] {ms, jpg}); }
  void end() { while (!in.offer(END)) in.poll(); }

  @Override public void run() {
    MediaCodec c = null;
    MediaMuxer m = null;
    boolean good = false;
    try {
      MediaFormat f = MediaFormat.createVideoFormat("video/avc", w, h);
      f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
      f.setInteger(MediaFormat.KEY_BIT_RATE, 2_000_000);
      f.setInteger(MediaFormat.KEY_FRAME_RATE, 10);
      f.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT601_NTSC);
      f.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
      f.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
      f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
      c = MediaCodec.createEncoderByType("video/avc");
      c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
      c.start();
      m = new MediaMuxer(to.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
      MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
      int track = -1, n = 0;
      long last = -1;
      int[] px = new int[w * h];
      boolean fed = false;
      while (true) {
        if (!fed) {
          Object[] x = in.poll(40, java.util.concurrent.TimeUnit.SECONDS);
          boolean end = x == null || x == END;
          Bitmap p = null;
          if (!end) { byte[] j = Base64.decode((String) x[1], Base64.DEFAULT); p = BitmapFactory.decodeByteArray(j, 0, j.length); if (p == null || p.getWidth() < w || p.getHeight() < h) continue; }
          int i = c.dequeueInputBuffer(5_000_000);
          if (i < 0) throw new IllegalStateException("the encoder is stuck");
          if (end) { c.queueInputBuffer(i, 0, 0, last + 100_000, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true; }
          else {
            long at = Math.max(last + 1000, ((Integer) x[0]) * 1000L);
            p.getPixels(px, 0, w, 0, 0, w, h);
            p.recycle();
            fill(c.getInputImage(i), px);
            c.queueInputBuffer(i, 0, w * h * 3 / 2, at, 0);
            last = at; n++;
          }
        }
        for (int o; (o = c.dequeueOutputBuffer(b, fed ? 3_000_000 : 0)) != MediaCodec.INFO_TRY_AGAIN_LATER; ) {
          if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = m.addTrack(c.getOutputFormat()); m.start(); continue; }
          if (o < 0) continue;
          ByteBuffer d = c.getOutputBuffer(o);
          if (b.size > 0 && track >= 0 && (b.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) m.writeSampleData(track, d, b);
          c.releaseOutputBuffer(o, false);
          if ((b.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) { good = track >= 0 && n > 5; fed = true; break; }
        }
        if (fed) break;
      }
    } catch (Exception e) { android.util.Log.w("PrayerClock", "film", e); }
    try { if (c != null) { c.stop(); c.release(); } } catch (Exception e) { /* over */ }
    try { if (m != null) { m.stop(); m.release(); } } catch (Exception e) { good = false; }
    if (good) done.film(to); else to.delete();
  }
  private void fill(Image im, int[] px) {
    Image.Plane[] p = im.getPlanes();
    ByteBuffer y = p[0].getBuffer(), u = p[1].getBuffer(), v = p[2].getBuffer();
    int ys = p[0].getRowStride(), yp = p[0].getPixelStride(), us = p[1].getRowStride(), up = p[1].getPixelStride(), vs = p[2].getRowStride(), vp = p[2].getPixelStride();
    for (int r = 0, k = 0; r < h; r++) for (int q = 0; q < w; q++, k++) {
      int a = px[k], R = a >> 16 & 255, G = a >> 8 & 255, B = a & 255;
      y.put(r * ys + q * yp, (byte) ((66 * R + 129 * G + 25 * B + 128 >> 8) + 16));
      if ((r & 1) == 0 && (q & 1) == 0) { u.put(r / 2 * us + q / 2 * up, (byte) ((-38 * R - 74 * G + 112 * B + 128 >> 8) + 128)); v.put(r / 2 * vs + q / 2 * vp, (byte) ((112 * R - 94 * G - 18 * B + 128 >> 8) + 128)); }
    }
  }
}
