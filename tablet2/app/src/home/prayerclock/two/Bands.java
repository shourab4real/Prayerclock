package home.prayerclock.two;

/** How far a sound stands out from the room, looked at in five parts of the voice's range by themselves. A fan is loud in some of them
    only, so a soft voice still shows in the others. About 1 is the room itself. */
final class Bands {
  static final int N = 5;
  private static final double[] MID = {350, 700, 1300, 2300, 3900};
  private final double[][] c = new double[N][3], z = new double[N][2];
  Bands() { for (int b = 0; b < N; b++) { double w = 2 * Math.PI * MID[b] / 16000, a = Math.sin(w) / (2 * 1.3), k = 1 + a; c[b][0] = a / k; c[b][1] = -2 * Math.cos(w) / k; c[b][2] = (1 - a) / k; } }
  /** The loudness of each part in this piece. */
  double[] of(short[] x, int from, int n) {
    double[] o = new double[N];
    for (int b = 0; b < N; b++) {
      double p = z[b][0], q = z[b][1], g = c[b][0], d = c[b][1], e = c[b][2], s = 0;
      for (int i = from; i < from + n; i++) { double v = x[i] * g, y = v + p; p = q - d * y; q = -v - e * y; s += y * y; }
      z[b][0] = p; z[b][1] = q;
      o[b] = Math.sqrt(s / n);
    }
    return o;
  }
  /** The usual quiet of each part: what a fifth of these moments stay under. */
  static double[] room(double[][] all, int n, double part) {
    double[] o = new double[N], s = new double[n];
    for (int b = 0; b < N; b++) { for (int i = 0; i < n; i++) s[i] = all[i][b]; java.util.Arrays.sort(s); o[b] = Math.max(1.2, s[(int) (n * part)] * 1.1); }
    return o;
  }
  static double over(double[] is, double[] room) { double s = 0; for (int b = 0; b < N; b++) { double r = is[b] / room[b]; s += r * r; } return Math.sqrt(s / N); }
}
