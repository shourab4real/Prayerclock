package home.prayerclock.two;

/** Hears two claps: each is a sudden, short, bright sound out of near silence, far louder than the room, with nothing else around them.
    Talk, music, a door or something put down do not come and go like that. */
final class Clap {
  private static final int PART = 80; // 5 ms
  private final double[] level = new double[260];
  private int at, busy, last = -1000, before = -1000, two = -1000;
  private double room = 30, prev;
  private int peak = -1;
  private double top, sharp, energy;

  /** 20 ms of sound; true when the second clap is over and it stayed quiet after it. least: how loud the room usually is. */
  boolean hear(short[] x, double least) {
    boolean yes = false;
    for (int p = 0; p + PART <= x.length; p += PART) {
      double e = 0, h = 0;
      for (int i = p; i < p + PART; i++) { double v = x[i]; e += v * v; h += (v - prev) * (v - prev); prev = v; }
      double l = Math.sqrt(e / PART);
      level[at % level.length] = l;
      if (peak < 0) {
        double quiet = mean(at - 12, at - 2);
        if (l > Math.max(700, Math.max(room, quiet) * 7) && l > least * 1.6 && l > mean(at - 3, at - 3) * 2.2) { peak = at; top = l; sharp = h; energy = e; }
      } else {
        if (l > top) { if (at - peak > 4) { fail(); at++; continue; } top = l; }
        if (at - peak <= 3) { sharp += h; energy += e; }
        int since = at - peak;
        /* it must be mostly gone after 70 ms and bright: high sounds change much from one number to the next */
        if (since == 14) {
          double left = mean(at - 2, at), bright = sharp / Math.max(1, energy);
          if (left > top * .34 || bright < .16) { fail(); at++; continue; }
          int gap = peak - last;
          if (gap >= 28 && gap <= 170 && peak - before > 260) { two = at; before = last; last = peak; }
          else { if (gap < 260) { before = last; two = -1000; } last = peak; }
          peak = -1;
        }
      }
      /* the usual sound of the room, which claps do not change */
      if (peak < 0 && at % 4 == 0) room += (Math.min(l, room * 3 + 5) - room) * (l < room ? .05 : .006);
      if (two > 0 && at - two == 84) { yes = mean(at - 68, at) < top * .22; two = -1000; if (!yes) fail(); }
      at++;
    }
    return yes;
  }
  private void fail() { peak = -1; two = -1000; before = last = at; }
  private double mean(int a, int b) { double s = 0; int n = 0; for (int i = Math.max(0, a); i <= b; i++) { s += level[i % level.length]; n++; } return n == 0 ? 0 : s / n; }
}
