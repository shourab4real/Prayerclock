package home.prayerclock;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.view.Surface;
import android.view.TextureView;
import android.view.ViewGroup;
import java.nio.ByteBuffer;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** One camera's video, decoded by the tablet's video chip and shown as large as it fits. */
final class Picture extends ViewGroup implements Feed.Screen, TextureView.SurfaceTextureListener {
  private final TextureView view;
  private final Feed feed;
  private final LinkedBlockingQueue<Rtsp.Frame> queue = new LinkedBlockingQueue<>();
  private volatile Thread thread;
  private volatile int w = 16, h = 9;
  /* a clip is often over in a few seconds: it is shown again and again until the camera leaves the screen or new video comes */
  boolean loops;
  volatile boolean again, any;
  private final java.util.ArrayList<Rtsp.Frame> clip = new java.util.ArrayList<>();
  private long clipBytes;
  private static final long QUIET = 1500;
  static volatile int drawn; // for the test build

  Picture(Context c, Feed f) {
    super(c);
    feed = f;
    view = new TextureView(c);
    view.setSurfaceTextureListener(this);
    addView(view);
  }

  @Override protected void onMeasure(int a, int b) { setMeasuredDimension(MeasureSpec.getSize(a), MeasureSpec.getSize(b)); }
  @Override protected void onLayout(boolean c, int l, int t, int r, int b) {
    int W = r - l, H = b - t;
    float s = Math.min(W / (float) w, H / (float) h);
    int x = Math.round(w * s), y = Math.round(h * s);
    view.layout((W - x) / 2, (H - y) / 2, (W + x) / 2, (H + y) / 2);
  }

  @Override public void frame(Rtsp.Frame f) { if (queue.size() < 900) queue.add(f); }

  @Override public void onSurfaceTextureAvailable(SurfaceTexture t, int a, int b) {
    thread = new Thread(() -> decode(new Surface(t)), "video");
    thread.start();
    feed.show(this);
  }
  @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture t) { end(); return false; } // the video thread lets go of it
  @Override public void onSurfaceTextureSizeChanged(SurfaceTexture t, int a, int b) { }
  @Override public void onSurfaceTextureUpdated(SurfaceTexture t) { }

  void end() { feed.show(null); Thread t = thread; thread = null; if (t != null) t.interrupt(); }

  private static long now() { return System.nanoTime() / 1_000_000; }

  private void decode(Surface surface) {
    Thread me = Thread.currentThread();
    MediaCodec codec = null;
    byte[] setup = {};
    long stamp = 0, heard = now(), due = 0;
    int at = 0;
    MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    try {
      while (thread == me) {
        Rtsp.Frame f = queue.poll(15, TimeUnit.MILLISECONDS);
        if (f != null) {
          if (again && !f.key) f = null; // new video begins with a whole picture
          else { again = false; heard = now(); any = true; if (loops && clip.size() < 1200 && clipBytes < 40_000_000) { clip.add(f); clipBytes += f.bytes(); } }
        }
        if (f == null && loops && clip.size() > 10 && now() - heard > QUIET) {
          if (!again) { again = true; at = 0; due = 0; }
          if (now() >= due) {
            f = clip.get(at);
            long gap = at + 1 < clip.size() ? (clip.get(at + 1).stamp - f.stamp & 0xffffffffL) / 90 : 1000; // a moment of rest at the end
            due = Math.max(due, now() - 100) + (at + 1 < clip.size() && (gap < 5 || gap > 500) ? 66 : gap);
            at = (at + 1) % clip.size();
          }
        }
        try {
          if (f != null) {
            byte[] sets = Rtsp.Frame.joined(f.sets);
            if (f.key && (codec == null || !java.util.Arrays.equals(sets, setup))) {
              if (codec != null) codec.release();
              codec = open(f, sets, surface);
              setup = sets;
            }
            if (codec != null) {
              byte[] data = Rtsp.Frame.joined(f.nals);
              int i = -1;
              for (int n = 0; n < 40 && i < 0 && thread == me; n++) { i = codec.dequeueInputBuffer(10_000); if (i < 0) draw(codec, info, 0); }
              if (i >= 0) {
                ByteBuffer b = codec.getInputBuffer(i);
                if (b.capacity() < data.length) data = new byte[0];
                b.clear();
                b.put(data);
                codec.queueInputBuffer(i, 0, data.length, stamp += 33_000, f.key ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
              }
            }
          }
          if (codec != null) draw(codec, info, 0);
        } catch (IllegalStateException e) { /* a bad picture: begin again at the next whole one */
          if (codec != null) codec.release();
          codec = null;
        }
      }
    } catch (InterruptedException e) { /* finished */ } catch (Exception e) { android.util.Log.e("PrayerClock", "video", e); }
    if (codec != null) codec.release();
    surface.release();
  }

  private MediaCodec open(Rtsp.Frame f, byte[] sets, Surface s) throws Exception {
    String type = f.hevc ? "video/hevc" : "video/avc";
    MediaFormat m = MediaFormat.createVideoFormat(type, 1920, 1080);
    m.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 2_000_000);
    if (f.hevc) m.setByteBuffer("csd-0", ByteBuffer.wrap(sets));
    else for (int i = 0; i < 2; i++) m.setByteBuffer("csd-" + i, ByteBuffer.wrap(Rtsp.Frame.joined(f.sets.subList(i, i + 1))));
    MediaCodec c = MediaCodec.createDecoderByType(type);
    c.configure(m, s, null, 0);
    c.start();
    return c;
  }

  private void draw(MediaCodec c, MediaCodec.BufferInfo info, long wait) {
    for (int i; (i = c.dequeueOutputBuffer(info, wait)) != MediaCodec.INFO_TRY_AGAIN_LATER; ) {
      if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
        MediaFormat m = c.getOutputFormat();
        int a = m.getInteger(MediaFormat.KEY_WIDTH), b = m.getInteger(MediaFormat.KEY_HEIGHT);
        if (m.containsKey("crop-right")) { a = m.getInteger("crop-right") + 1 - m.getInteger("crop-left"); b = m.getInteger("crop-bottom") + 1 - m.getInteger("crop-top"); }
        w = Math.max(1, a);
        h = Math.max(1, b);
        post(this::requestLayout);
      } else if (i >= 0) { c.releaseOutputBuffer(i, true); drawn++; }
    }
  }
}
