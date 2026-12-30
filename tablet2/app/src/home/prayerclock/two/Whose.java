package home.prayerclock.two;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.List;

/** Tells its owner from other people by the way its name is said: how high the voice is, and the sound of each part of the words.
    It compares with the five times the owner said it. When it cannot tell, it lets the voice through. Only these numbers are kept. */
final class Whose {
  private static final int C = 13;
  private final float[][][] said;
  private final double[] high;
  private final double most;
  private Whose(float[][][] s, double[] h, double m) { said = s; high = h; most = m; }

  /** How sure it is that this was somebody else: above 1 it was. 0 when it cannot tell. */
  double other(Sound.Numbers n, short[] x) {
    int[] w = Called.words(x);
    if (w == null || w[1] - w[0] < 16000 * .3) return 0;
    int from = Math.max(w[0], w[1] - 16000 * 13 / 10);
    float[][] f = shape(n, x, from, w[1]);
    if (f == null) return 0;
    double d = near(f, -1), p = pitch(x, from, w[1]), a = d / most, b = 0;
    if (p > 0 && high[1] > 0) b = Math.max(0, Math.abs(12 * Math.log(p / high[0]) / Math.log(2)) - 1) / Math.max(3.5, high[1]);
    return Math.max(a * a * .75 + b * b * .55, Math.max(a - .25, b - .15));
  }
  private double near(float[][] f, int but) {
    double[] d = new double[said.length];
    for (int i = 0; i < d.length; i++) d[i] = i == but ? 1e9 : apart(f, said[i]);
    Arrays.sort(d);
    return (d[0] + d[1]) / 2;
  }

  static Whose learn(Sound.Numbers n, List<short[]> names) {
    float[][][] s = new float[names.size()][][];
    double[] h = new double[s.length];
    int k = 0;
    for (short[] x : names) { int[] w = Called.words(x); if (w == null) continue; s[k] = shape(n, x, w[0], w[1]); if (s[k] == null) continue; h[k++] = pitch(x, w[0], w[1]); }
    if (k < 4) return null;
    s = Arrays.copyOf(s, k);
    Whose w = new Whose(s, null, 1);
    double[] d = new double[k];
    for (int i = 0; i < k; i++) d[i] = w.near(s[i], i);
    Arrays.sort(d);
    /* the owner across the room or half asleep sounds further off than these five */
    double most = Math.max(5.5, Math.max(d[k - 1] * 1.55, d[k / 2] * 1.9));
    h = Arrays.copyOf(h, k);
    Arrays.sort(h);
    int z = 0;
    while (z < k && h[z] == 0) z++;
    double mid = z == k ? 0 : h[z + (k - z) / 2], wide = z == k ? 0 : Math.max(3.5, 12 * Math.log(h[k - 1] / h[z]) / Math.log(2) * 1.2);
    return new Whose(s, new double[] {mid, k - z < 3 ? 0 : wide}, most);
  }

  /** How different two recordings of a call sound: the same words in the same voice are close, other talk is not. -1 when it cannot tell. */
  static double unlike(Sound.Numbers n, short[] a, short[] b) {
    int[] p = Called.words(a), q = Called.words(b);
    if (p == null || q == null) return -1;
    float[][] x = shape(n, a, p[0], p[1]), y = shape(n, b, q[0], q[1]);
    return x == null || y == null ? -1 : apart(x, y);
  }

  /** The words as a row of moments, each 13 numbers for the shape of the mouth; the room and the distance are taken out. */
  private static float[][] shape(Sound.Numbers n, short[] x, int from, int to) {
    int m = (Math.min(to, x.length) - from - Sound.WIN) / 160;
    if (m < 20) return null;
    Sound s = new Sound(n);
    float[][] o = new float[m][C];
    for (int i = 0; i < m; i++) { float[] e = s.at(x, from + i * 160); for (int c = 0; c < C; c++) { double v = 0; for (int b = 0; b < Sound.BANDS; b++) v += e[b] * Math.cos(Math.PI * (c + 1) * (b + .5) / Sound.BANDS); o[i][c] = (float) (v * (1 + 3 * Math.sin(Math.PI * (c + 1) / 22.0))); } }
    for (int c = 0; c < C; c++) { double a = 0, b = 0; for (float[] f : o) a += f[c] / m; for (float[] f : o) b += (f[c] - a) * (f[c] - a) / m; b = Math.sqrt(b) + 1e-3; for (float[] f : o) f[c] = (float) ((f[c] - a) / Math.pow(b, .5)); }
    return o;
  }
  /** How far apart two of them are, when one may be said a little slower than the other. */
  private static double apart(float[][] a, float[][] b) {
    int n = a.length, m = b.length;
    double[] p = new double[m + 1], q = new double[m + 1];
    Arrays.fill(p, 1e18);
    p[0] = 0;
    for (int i = 1; i <= n; i++) {
      Arrays.fill(q, 1e18);
      for (int j = Math.max(1, (int) ((i - .5) * m / n - m * .28)), e = Math.min(m, (int) ((i - .5) * m / n + m * .28) + 1); j <= e; j++) {
        double d = 0;
        for (int c = 0; c < C; c++) { double v = a[i - 1][c] - b[j - 1][c]; d += v * v; }
        q[j] = Math.sqrt(d) + Math.min(p[j - 1], Math.min(p[j], q[j - 1]) + .15);
      }
      double[] t = p; p = q; q = t;
    }
    return p[m] / (n + m);
  }
  /** How high the voice is, in beats per second; 0 when that is not clear. */
  static double pitch(short[] x, int from, int to) {
    double[] all = new double[400];
    int k = 0;
    double loud = 0;
    for (int i = from; i < to; i++) loud += (double) x[i] * x[i] / Math.max(1, to - from);
    for (int p = from; p + 1040 < Math.min(to, x.length) && k < 400; p += 160) {
      double e = 0;
      for (int i = 0; i < 640; i++) e += (double) x[p + i] * x[p + i];
      if (e / 640 < loud * .5) continue;
      double best = 0;
      int at = 0;
      double[] r = new double[401];
      for (int l = 40; l <= 230; l++) { double s = 0, f = 0; for (int i = 0; i < 640; i += 2) { s += (double) x[p + i] * x[p + i + l]; f += (double) x[p + i + l] * x[p + i + l]; } r[l] = s * 2 / Math.sqrt(e * f * 2 + 1); if (r[l] > best) { best = r[l]; at = l; } }
      if (best < .62) continue;
      for (int l = 41; l < at; l++) if (r[l] > best * .9 && r[l] >= r[l - 1] && r[l] >= r[l + 1]) { at = l; break; }
      all[k++] = 16000.0 / at;
    }
    if (k < 8) return 0;
    Arrays.sort(all, 0, k);
    return all[k / 2];
  }

  void keep(File to) throws java.io.IOException {
    File t = new File(to.getPath() + ".new");
    try (DataOutputStream o = new DataOutputStream(new java.io.BufferedOutputStream(new FileOutputStream(t)))) {
      o.writeInt(2); o.writeDouble(high[0]); o.writeDouble(high[1]); o.writeDouble(most); o.writeInt(said.length);
      for (float[][] s : said) { o.writeInt(s.length); for (float[] f : s) for (float v : f) o.writeFloat(v); }
    }
    if (!t.renameTo(to)) throw new java.io.IOException("keep");
  }
  static Whose kept(File f) {
    try (DataInputStream d = new DataInputStream(new java.io.BufferedInputStream(new FileInputStream(f)))) {
      if (d.readInt() != 2) return null;
      double[] h = {d.readDouble(), d.readDouble()};
      double m = d.readDouble();
      float[][][] s = new float[Math.min(9, d.readInt())][][];
      for (int i = 0; i < s.length; i++) { s[i] = new float[Math.min(900, d.readInt())][C]; for (float[] r : s[i]) for (int c = 0; c < C; c++) r[c] = d.readFloat(); }
      return new Whose(s, h, m);
    } catch (Exception e) { return null; }
  }
}
