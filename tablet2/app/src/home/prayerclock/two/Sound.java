package home.prayerclock.two;

import java.io.DataInputStream;
import java.io.InputStream;
import java.util.Arrays;

/** Turns sound into 96 numbers, twelve times a second, that say which speech sounds were just heard. The numbers inside come from
    Google's published "speech embedding" model (Apache 2.0); the arithmetic is done here, step by step as sound arrives, so
    each moment is worked out only once. */
final class Sound {
  static final int HOP = 160, WIN = 512, BANDS = 32, OUT = 96, STEP = 1280;
  /** What never changes: the numbers, and examples of ordinary talk to compare a name with. */
  static final class Numbers {
    final float[] window;
    final float[][] bands;
    final Layer[] layers;
    final byte[][] talk;
    static final class Layer { boolean conv; int out, in, kh, kw, pad; float[] w, b; }
    Numbers(InputStream s) throws java.io.IOException {
      try (DataInputStream d = new DataInputStream(new java.io.BufferedInputStream(s, 1 << 16))) {
        if (d.readInt() != 0x45415231) throw new java.io.IOException("ear");
        window = floats(d, WIN);
        bands = new float[BANDS][];
        for (int i = 0; i < BANDS; i++) bands[i] = floats(d, 257);
        layers = new Layer[d.readInt()];
        for (int i = 0; i < layers.length; i++) {
          Layer l = layers[i] = new Layer();
          l.conv = d.readInt() == 1;
          int p = d.readInt(), q = d.readInt(), r = d.readInt(), t = d.readInt();
          l.pad = d.readInt();
          if (l.conv) { l.out = p; l.in = q; l.kh = r; l.kw = t; l.w = turned(floats(d, p * q * r * t), p, q, r * t); l.b = floats(d, p); } else { l.kh = p; l.kw = q; }
        }
        talk = new byte[d.readInt()][];
        for (int i = 0; i < talk.length; i++) { talk[i] = new byte[d.readInt() * OUT]; d.readFully(talk[i]); }
      }
    }
    /** Laid out so that all results of one input lie side by side, which the processor can do several at a time. */
    private static float[] turned(float[] w, int out, int in, int places) { float[] o = new float[w.length]; for (int c = 0; c < out; c++) for (int d = 0; d < in; d++) for (int k = 0; k < places; k++) o[(k * in + d) * out + c] = w[(c * in + d) * places + k]; return o; }
    private static float[] floats(DataInputStream d, int n) throws java.io.IOException { byte[] b = new byte[n * 4]; d.readFully(b); float[] f = new float[n]; java.nio.ByteBuffer.wrap(b).asFloatBuffer().get(f); return f; }
  }

  private final Numbers n;
  /** For each layer the moments it still needs from before. A moment is [place in band * channels + channel]. */
  private final float[][][] held;
  private final int[] have;
  private final float[] rest = new float[WIN + STEP];
  private int kept, seen;
  private float top = -100;
  private final double[] re = new double[WIN], im = new double[WIN];
  private static final double[] COS = new double[WIN / 2], SIN = new double[WIN / 2];
  static { for (int i = 0; i < WIN / 2; i++) { COS[i] = Math.cos(2 * Math.PI * i / WIN); SIN[i] = -Math.sin(2 * Math.PI * i / WIN); } }

  Sound(Numbers n) { this.n = n; held = new float[n.layers.length][4][]; have = new int[n.layers.length]; }

  /** Takes 80 ms of sound (1280 numbers) and gives the 96 numbers, or null during the first moments. */
  float[] hear(short[] x, int at) {
    for (int i = 0; i < STEP; i++) rest[kept + i] = x[at + i];
    kept += STEP;
    int p = 0;
    float[] out = null;
    for (; p + WIN <= kept; p += HOP) { float[] o = through(0, moment(p)); if (o != null) out = o; }
    System.arraycopy(rest, p, rest, 0, kept - p);
    kept -= p;
    return out;
  }

  /** The loudness of each band at one moment of a recording. */
  float[] at(short[] x, int p) { for (int i = 0; i < WIN; i++) rest[i] = x[p + i]; top = -100; return moment(0); }

  private float[] moment(int p) {
    for (int i = 0; i < WIN; i++) { re[i] = rest[p + i] * n.window[i]; im[i] = 0; }
    for (int i = 1, j = 0; i < WIN; i++) { int b = WIN >> 1; for (; (j & b) != 0; b >>= 1) j ^= b; j ^= b; if (i < j) { double t = re[i]; re[i] = re[j]; re[j] = t; } }
    for (int len = 2; len <= WIN; len <<= 1) {
      int h = len / 2, s = WIN / len;
      for (int i = 0; i < WIN; i += len) for (int k = 0; k < h; k++) {
        double c = COS[k * s], d = SIN[k * s], xr = re[i + k + h] * c - im[i + k + h] * d, xi = re[i + k + h] * d + im[i + k + h] * c;
        re[i + k + h] = re[i + k] - xr; im[i + k + h] = im[i + k] - xi; re[i + k] += xr; im[i + k] += xi;
      }
    }
    float[] o = new float[BANDS];
    top -= .02f;
    for (int m = 0; m < BANDS; m++) { double s = 0; float[] f = n.bands[m]; for (int k = 0; k < 257; k++) if (f[k] != 0) s += f[k] * (re[k] * re[k] + im[k] * im[k]); o[m] = (float) (10 * Math.log10(Math.max(1e-10, s))); top = Math.max(top, o[m]); }
    for (int m = 0; m < BANDS; m++) o[m] = Math.max(o[m], top - 80) / 10 + 2;
    return o;
  }

  private float[] through(int at, float[] x) {
    for (int k = at; k < n.layers.length; k++) {
      Numbers.Layer l = n.layers[k];
      if (l.kh > 1) {
        float[][] h = held[k];
        h[have[k]++] = x;
        if (have[k] < l.kh) return null;
        x = l.conv ? conv(l, h) : pool(l, h, channels(k));
        if (l.conv) { for (int i = 1; i < l.kh; i++) h[i - 1] = h[i]; have[k]--; } else have[k] = 0;
      } else { one[0] = x; x = l.conv ? conv(l, one) : pool(l, one, channels(k)); }
    }
    return x;
  }
  private final float[][] one = new float[1][];
  private int channels(int k) { while (--k >= 0) if (n.layers[k].conv) return n.layers[k].out; return 1; }

  private float[] conv(Numbers.Layer l, float[][] x) {
    int wide = x[0].length / l.in, w = wide + 2 * l.pad - l.kw + 1;
    float[] o = new float[w * l.out];
    boolean last = l.b[0] == 0 && l.b[1] == 0;
    int out = l.out;
    float[] sum = new float[out], w8 = l.w;
    for (int f = 0; f < w; f++) {
      System.arraycopy(l.b, 0, sum, 0, out);
      for (int i = 0; i < l.kh; i++) {
        float[] r = x[i];
        for (int j = 0; j < l.kw; j++) {
          int q = f + j - l.pad;
          if (q < 0 || q >= wide) continue;
          int u = q * l.in, v = (i * l.kw + j) * l.in * out;
          for (int d = 0; d < l.in; d++, v += out) add(sum, w8, v, r[u + d], out);
        }
      }
      for (int c = 0; c < out; c++) { float s = sum[c]; o[f * out + c] = last ? s : Math.max(s < 0 ? s * .2f : s, -.4f); }
    }
    return o;
  }
  private static void add(float[] to, float[] w, int at, float by, int n) { for (int c = 0; c < n; c++) to[c] += w[at + c] * by; }
  private static float[] pool(Numbers.Layer l, float[][] x, int ch) {
    int w = x[0].length / ch / l.kw;
    float[] o = new float[w * ch];
    Arrays.fill(o, -1e9f);
    for (int i = 0; i < l.kh; i++) for (int f = 0; f < w; f++) for (int j = 0; j < l.kw; j++) for (int c = 0; c < ch; c++) o[f * ch + c] = Math.max(o[f * ch + c], x[i][(f * l.kw + j) * ch + c]);
    return o;
  }
}
