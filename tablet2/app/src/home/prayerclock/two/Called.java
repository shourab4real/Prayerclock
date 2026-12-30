package home.prayerclock.two;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Knows the sound of its owner saying "Wake up" and its name. It learns from five recordings and three ordinary sentences,
    practises them as if said across the room and over noise, and keeps only the numbers it learned, not the recordings.
    Two things have to agree: the line it learned between the call and ordinary talk, and a direct comparison with the way the
    owner said it. Either alone wakes up in the middle of conversations. */
final class Called {
  static final double SURE = 2.6, MAYBE = 1.2;
  private static final int[] BACK = {0, 3, 6};
  private static final int N = Sound.OUT * BACK.length;
  private final Sound.Numbers numbers;
  private final double[] w, mid, wide; // w[N] is the constant
  private Sound sound;
  /** How far the sound may be from the way it was taught. Real calls stay under 4.8 and ordinary talk above 5.4. */
  static volatile double limit = 5.2;
  static final double[] LIMITS = {4.8, 5.2, 5.7};
  boolean near; // it sounded like a call, and was only just too far from what it was taught
  private float[][][] own = {}; // the owner's calls, moment by moment
  private final float[][] past = new float[40][];
  private int count;
  private double before = -99;

  private Called(Sound.Numbers n, double[] w, double[] mid, double[] wide) { numbers = n; this.w = w; this.mid = mid; this.wide = wide; sound = new Sound(n); }

  // --- listening ---

  void forget() { sound = new Sound(numbers); count = 0; before = -99; }
  /** 80 ms of sound; more than SURE: that was its name; more than MAYBE: worth checking the words. */
  double feed(short[] x) { return take(sound.hear(x, 0)); }
  private float[] ear;
  /** The same moment for another name, without working it out again. */
  double feed(Called first) { return take(first.ear); }
  private double take(float[] e) {
    ear = e;
    if (e == null) return -99;
    past[count++ % past.length] = unit(e);
    double s = score(row(k -> past[(Math.max(0, count - 1 - k)) % past.length])), both = (s + before) / 2;
    before = s;
    near = false;
    if (count < 2) return -99;
    if (both < 1) return both;
    double far = far(k -> k < count && k < past.length ? past[(count - 1 - k) % past.length] : null);
    near = far > limit && far < limit + .25 && both > 1.5;
    return far > limit ? Math.min(both, .9) : both;
  }
  /** How far what was just heard is from the closest of the owner's calls, when it may be said slower or quicker. back(0) is now. */
  private double far(At back) {
    double best = 99;
    for (float[][] t : own) {
      int m = t.length, w = 0;
      while (w < m * 2 && back.get(w) != null) w++;
      double[] q = new double[w], z = new double[w];
      for (int i = 0; i < m; i++) {
        float[] a = t[m - 1 - i];
        for (int j = 0; j < w; j++) {
          double from = i == 0 ? j <= 1 ? 0 : 1e9 : Math.min(q[j], Math.min(j > 0 ? q[j - 1] : 1e9, j > 1 ? q[j - 2] : 1e9)), d = 0;
          if (from < 1e8) { float[] b = back.get(j); for (int k = 0; k < a.length; k++) { double v = a[k] - b[k]; d += v * v; } }
          z[j] = from + Math.sqrt(d);
        }
        double[] h = q; q = z; z = h;
      }
      for (double v : q) best = Math.min(best, v / m);
    }
    return best;
  }
  /** The last moments of a call, up to where the words end, from a recording that was put in another place. */
  private static float[][] shape(List<float[]> l, int said) {
    int e = Math.min(l.size() - 1, (14400 + said - 76 * 160 - 400) / Sound.STEP + 1), s = Math.max(0, e - Math.max(6, said / Sound.STEP - 4));
    return l.subList(s, e + 1).toArray(new float[0][]);
  }
  /** What its ear made of the last second, as numbers. */
  float[] now() { return row(k -> past[(Math.max(0, count - 1 - k)) % past.length]); }
  private double score(float[] f) { double s = w[N]; for (int i = 0; i < N; i++) s += w[i] * (f[i] - mid[i]) / wide[i]; return s; }

  private interface At { float[] get(int back); }
  private static float[] row(At a) { float[] f = new float[N]; for (int k = 0; k < BACK.length; k++) System.arraycopy(a.get(BACK[k]), 0, f, k * Sound.OUT, Sound.OUT); return f; }
  private static float[] unit(float[] e) { double s = 0; for (float v : e) s += v * v; float z = (float) (10 / Math.sqrt(s + 1e-9)); float[] o = new float[e.length]; for (int i = 0; i < o.length; i++) o[i] = e[i] * z; return o; }

  static String took = "";
  List<float[]> taught; // some of what it was taught, right after learning
  // --- learning ---

  /** Where the words are in a recording, in samples: {from, to}; null when nothing clear was said. A fan or the like may be running. */
  static int[] words(short[] x) {
    int n = x.length / 160;
    if (n < 30) return null;
    Bands h = new Bands();
    h.of(x, 0, 320); // it needs a moment to settle
    double[][] all = new double[n][];
    for (int i = 0; i < n; i++) all[i] = h.of(x, i * 160, 160);
    double[] room = Bands.room(all, n, .12), s = new double[n], m = new double[n];
    for (int i = 0; i < n; i++) s[i] = Bands.over(all[i], room);
    for (int i = 0; i < n; i++) { double q = 0; int c = 0; for (int k = Math.max(0, i - 4); k <= Math.min(n - 1, i + 4); k++) { q += s[k]; c++; } m[i] = q / c; }
    double[] o = m.clone();
    java.util.Arrays.sort(o);
    double top = o[n - 1 - n / 50], low = Math.max(1.2, 1 + (top - 1) * .05);
    if (top < 1.38) return null;
    /* the pieces that stand out, joined over the small gaps between words; the one with the most voice in it counts */
    int a = -1, z = -1, best = -1, end = -1;
    double sum = 0, most = 0;
    for (int i = 0; i <= n + 45; i++) {
      boolean on = i < n && m[i] > low;
      if (on) { if (a < 0) { a = i; sum = 0; } z = i + 1; sum += m[i] - low; }
      else if (a >= 0 && i - z >= 45) { if (sum > most) { most = sum; best = a; end = z; } a = -1; }
    }
    if (best < 0 || end - best < 20) return null;
    return new int[] {best * 160, Math.min(n, end) * 160};
  }
  /** Good enough to learn a name from: one short call, not a sentence and not a click. */
  static boolean name(short[] x) { int[] w = words(x); return w != null && w[1] - w[0] > 16000 * .35 && w[1] - w[0] < 16000 * 2.1; }

  /** The recording as it would sound in another place. how: loudness, how far above the noise (dB), echo (seconds), echo strength. */
  private static final double[][] PLACES = {{2500, 28, .15, .1}, {400, 14, .45, 1}, {1200, 9, .3, .35}, {1500, 20, .25, .25}, {500, 5, .4, .8}, {300, 9, .5, 1.3}};
  /* Its name is also called out loud, annoyed or half asleep: the voice is then higher and quicker, or lower and slower. {speed, place} */
  private static final double[][] MOODS = {{1.1, 0}, {1.19, 3}, {1.19, 1}, {1.3, 2}, {.9, 3}, {.82, 1}};
  private static short[] mood(short[] x, double fast) { short[] o = new short[(int) (x.length / fast)]; for (int i = 0; i < o.length; i++) { double q = i * fast; int k = Math.min(x.length - 2, (int) q); o[i] = (short) (x[k] + (x[k + 1] - x[k]) * (q - k)); } return o; }
  private static short[] place(short[] x, int from, int to, double[] how, Random r) {
    int n = to - from, echo = (int) (16000 * how[2]), pre = 14400;
    double[] y = new double[n + echo];
    for (int i = 0; i < n; i++) y[i] = x[from + i];
    int taps = 420;
    int[] d = new int[taps];
    double[] g = new double[taps];
    double e = 0;
    for (int t = 0; t < taps; t++) { d[t] = 40 + r.nextInt(echo - 40); g[t] = r.nextGaussian() * Math.exp(-6.9 * d[t] / echo); e += g[t] * g[t]; }
    double z = Math.sqrt(how[3] / e);
    for (int t = 0; t < taps; t++) { float c = (float) (g[t] * z); int o = d[t]; for (int i = 0; i < n; i++) y[o + i] += c * x[from + i]; }
    double p = 0;
    for (double v : y) p += v * v;
    double k = how[0] / Math.sqrt(p / y.length + 1), noise = how[0] / Math.pow(10, how[1] / 20), a = 0, b = 0;
    short[] o = new short[(pre + y.length + 9600) / Sound.STEP * Sound.STEP];
    /* noise like a room's: more low than high */
    for (int i = 0; i < o.length; i++) {
      double q = r.nextGaussian();
      a = .97 * a + q * .18; b = .75 * b + q * .3;
      double v = (a * .8 + b * .8 + q * .22) * noise * 1.05 + (i >= pre && i - pre < y.length ? y[i - pre] * k : 0);
      o[i] = (short) Math.max(-32768, Math.min(32767, v));
    }
    return o;
  }
  private static final int WAYS = PLACES.length + MOODS.length;
  private static List<float[]> all(Sound.Numbers n, short[] x) { Sound s = new Sound(n); List<float[]> l = new ArrayList<>(); for (int i = 0; i + Sound.STEP <= x.length; i += Sound.STEP) { float[] e = s.hear(x, i); if (e != null) l.add(unit(e)); } return l; }
  private static float[] row(List<float[]> l, int i) { return row(k -> l.get(Math.max(0, i - k))); }

  private static List<float[]> strangers(Sound.Numbers n) {
    List<float[]> no = new ArrayList<>();
    for (int c = 0; c < n.talk.length; c++) {
      byte[] t = n.talk[c];
      List<float[]> l = new ArrayList<>();
      for (int i = 0; i < t.length; i += Sound.OUT) { float[] e = new float[Sound.OUT]; for (int k = 0; k < e.length; k++) e[k] = t[i + k]; l.add(unit(e)); }
      for (int i = c % 3; i < l.size(); i += 3) no.add(row(l, i));
    }
    return no;
  }
  /** Knows the name a little better from how it was really called (yes), and from what only sounded like it (not). Stays close to what it was taught;
      null when that would make it answer to ordinary talk. */
  Called better(List<float[]> real, List<float[]> taught, List<float[]> not) {
    List<float[]> no = strangers(numbers), yes = new ArrayList<>(real), x;
    yes.addAll(taught);
    x = new ArrayList<>(yes);
    x.addAll(no);
    x.addAll(not);
    float[][] f = new float[x.size()][N];
    double[] g = new double[f.length];
    for (int i = 0; i < f.length; i++) {
      for (int k = 0; k < N; k++) f[i][k] = (float) ((x.get(i)[k] - mid[k]) / wide[k]);
      g[i] = i < real.size() ? Math.min(6, 60.0 / real.size()) : i < yes.size() ? 60.0 / taught.size() : i < yes.size() + no.size() ? 100.0 / no.size() : Math.min(.8, 8.0 / not.size());
    }
    Called c = new Called(numbers, solve(f, g, yes.size(), w), mid, wide);
    c.own = own;
    int was = 0, is = 0;
    for (float[] r : no) { if (score(r) > 1.5) was++; if (c.score(r) > 1.5) is++; }
    return is > was + 1 + no.size() / 2000 ? null : c;
  }

  private static final List<Integer> SHAPES = java.util.Arrays.asList(0, 1, 4);
  static Called learn(Sound.Numbers n, List<short[]> names, List<short[]> talk) {
    long t0 = System.nanoTime();
    List<float[]> yes = new ArrayList<>(), own = new ArrayList<>(), no = new ArrayList<>(), half = java.util.Collections.synchronizedList(new ArrayList<>());
    List<float[][]> shapes = java.util.Collections.synchronizedList(new ArrayList<>());
    /* the tablet has several processors: every recording in every place is worked out side by side */
    List<short[]> said = new ArrayList<>(names);
    said.addAll(talk);
    List<List<float[]>> rows = java.util.stream.IntStream.range(0, said.size() * WAYS).parallel().mapToObj(q -> {
      int way = q % WAYS, spot = way < PLACES.length ? way : (int) MOODS[way - PLACES.length][1];
      short[] x = said.get(q / WAYS);
      if (way >= PLACES.length) x = mood(x, MOODS[way - PLACES.length][0]);
      boolean name = q / WAYS < names.size();
      List<float[]> o = new ArrayList<>();
      int[] w = words(x);
      if (w == null) return o;
      int from = name ? Math.max(0, w[0] - 640) : w[0], to = name ? Math.min(x.length, w[1] + 320) : w[1];
      List<float[]> l = all(n, place(x, from, to, PLACES[spot], new Random(q + 7)));
      for (int i = 0; i < l.size(); i++) {
        /* its first number is ready when 76 steps have gone in, and then one every 1280 */
        double late = (i * Sound.STEP + 76 * 160 + 400 - 14400 - (w[1] - from)) / 16000.0;
        if (!name || late >= 0 && late <= .26) o.add(row(l, i));
      }
      /* only its first words, or only the name, is ordinary talk: people wake each other up, and talk about it */
      if (name && way < 6 && SHAPES.indexOf(way) >= 0) shapes.add(shape(l, to - from));
      if (name && way % 3 == 0) for (int e = 0; e < 2; e++) {
        int cut = from + (to - from) * (e == 0 ? 52 : 48) / 100;
        l = all(n, place(x, e == 0 ? from : cut, e == 0 ? cut : to, PLACES[spot], new Random(q + 99)));
        for (int i = 0; i < l.size(); i++) half.add(row(l, i));
      }
      return o;
    }).collect(java.util.stream.Collectors.toList());
    for (int q = 0; q < rows.size(); q++) (q / WAYS < names.size() ? yes : own).addAll(rows.get(q));
    no.addAll(strangers(n));
    long t1 = System.nanoTime();
    if (yes.size() < 20) return null;
    double[] mid = new double[N], wide = new double[N];
    for (float[] f : no) for (int i = 0; i < N; i++) mid[i] += f[i] / no.size();
    for (float[] f : no) for (int i = 0; i < N; i++) wide[i] += (f[i] - mid[i]) * (f[i] - mid[i]) / no.size();
    for (int i = 0; i < N; i++) wide[i] = Math.sqrt(wide[i]) + 1e-3;
    own.addAll(half);
    double part = own.isEmpty() ? 0 : .2;
    List<float[]> x = new ArrayList<>(yes);
    x.addAll(no);
    x.addAll(own);
    float[][] f = new float[x.size()][N];
    double[] g = new double[f.length];
    for (int i = 0; i < f.length; i++) {
      for (int k = 0; k < N; k++) f[i][k] = (float) ((x.get(i)[k] - mid[k]) / wide[k]);
      g[i] = .1 * 2000 * (i < yes.size() ? .5 / yes.size() : i < yes.size() + no.size() ? .5 * (1 - part) / no.size() : .5 * part / own.size());
    }
    double[] w = solve(f, g, yes.size(), null);
    took = (t1 - t0) / 1_000_000 + " + " + (System.nanoTime() - t1) / 1_000_000 + " ms";
    Called c = new Called(n, w, mid, wide);
    c.own = shapes.toArray(new float[0][][]);
    c.taught = new ArrayList<>();
    for (int i = 0; i < yes.size(); i += Math.max(1, yes.size() / 90)) c.taught.add(yes.get(i));
    return c;
  }

  /** The line that best divides the first "yes" rows from the rest (logistic regression, by Newton's method). */
  private static double[] solve(float[][] f, double[] g, int yes, double[] from) {
    int d = N + 1;
    double[] w = from == null ? new double[d] : from.clone();
    for (int turn = 0; turn < 14; turn++) {
      double[] s = new double[d];
      float[][] h = new float[d][d];
      for (int i = 0; i < d; i++) { s[i] = from != null ? 2 * (w[i] - from[i]) : i < N ? w[i] : 0; h[i][i] = from != null ? 2 : i < N ? 1 : 1e-6f; }
      for (int r = 0; r < f.length; r++) {
        float[] x = f[r];
        double z = w[N];
        for (int i = 0; i < N; i++) z += w[i] * x[i];
        double p = 1 / (1 + Math.exp(-z)), e = g[r] * (p - (r < yes ? 1 : 0)), c = g[r] * p * (1 - p);
        for (int i = 0; i < N; i++) s[i] += e * x[i];
        s[N] += e;
        if (c < 1e-7) continue;
        for (int i = 0; i < N; i++) { float v = (float) (c * x[i]); float[] q = h[i]; for (int j = 0; j <= i; j++) q[j] += v * x[j]; h[N][i] += v; }
        h[N][N] += c;
      }
      double[] t = divide(h, s);
      double move = 0;
      for (int i = 0; i < d; i++) { w[i] -= t[i]; move = Math.max(move, Math.abs(t[i])); }
      if (move < 1e-3) break;
    }
    return w;
  }
  /** Solves h t = s for a symmetric h (Cholesky). */
  private static double[] divide(float[][] h, double[] s) {
    int d = s.length;
    double[][] l = new double[d][];
    for (int i = 0; i < d; i++) {
      l[i] = new double[i + 1];
      for (int j = 0; j <= i; j++) { double v = h[i][j]; for (int k = 0; k < j; k++) v -= l[i][k] * l[j][k]; l[i][j] = i == j ? Math.sqrt(Math.max(1e-9, v)) : v / l[j][j]; }
    }
    double[] t = s.clone();
    for (int i = 0; i < d; i++) { for (int k = 0; k < i; k++) t[i] -= l[i][k] * t[k]; t[i] /= l[i][i]; }
    for (int i = d - 1; i >= 0; i--) { for (int k = i + 1; k < d; k++) t[i] -= l[k][i] * t[k]; t[i] /= l[i][i]; }
    return t;
  }

  // --- keeping ---

  void keep(File to) throws java.io.IOException {
    File t = new File(to.getPath() + ".new");
    try (DataOutputStream o = new DataOutputStream(new java.io.BufferedOutputStream(new FileOutputStream(t)))) {
      o.writeInt(KIND);
      for (double[] a : new double[][] {w, mid, wide}) for (double v : a) o.writeDouble(v);
      o.writeInt(own.length);
      for (float[][] s : own) { o.writeInt(s.length); for (float[] e : s) for (float v : e) o.writeFloat(v); }
    }
    if (!t.renameTo(to)) throw new java.io.IOException("keep");
  }
  private static final int KIND = 2; // 1 was "Hey" and the name, without the owner's calls
  /** Was this taught the way it listens now? */
  static boolean ours(File f) { try (DataInputStream d = new DataInputStream(new FileInputStream(f))) { return d.readInt() == KIND; } catch (Exception e) { return false; } }
  static Called kept(Sound.Numbers n, File f) {
    try (DataInputStream d = new DataInputStream(new java.io.BufferedInputStream(new FileInputStream(f)))) {
      if (d.readInt() != KIND) return null;
      double[] w = new double[N + 1], m = new double[N], s = new double[N];
      for (double[] a : new double[][] {w, m, s}) for (int i = 0; i < a.length; i++) a[i] = d.readDouble();
      Called c = new Called(n, w, m, s);
      int k = d.readInt();
      if (k < 1 || k > 60) return null;
      c.own = new float[k][][];
      for (int i = 0; i < k; i++) { int l = d.readInt(); if (l < 1 || l > 40) return null; c.own[i] = new float[l][Sound.OUT]; for (float[] e : c.own[i]) for (int j = 0; j < e.length; j++) e[j] = d.readFloat(); }
      return c;
    } catch (Exception e) { return null; }
  }
}
