package home.prayerclock.two;

/** Tells talking from the sound of the room. Talking starts when it stands out from the room, and is over when it falls well below the voice itself, so a fan or an echo does not keep it going. */
final class Level {
  private final double[] last = new double[150]; // three seconds
  private int at;
  private static double room = 20; // known from the last time it listened
  double floor = room, voice = 0, gain = 1;
  private double peak;
  boolean talk;

  /** One step of 20 ms. open: a piece of talk is being taken. soft: a request is expected, so a quiet voice is enough. */
  void feed(double level, boolean open, boolean soft) {
    last[at % last.length] = level;
    int n = Math.min(++at, last.length);
    if (at % 5 == 0) {
      double[] s = java.util.Arrays.copyOf(last, n);
      java.util.Arrays.sort(s);
      /* while someone talks the quiet moments tell the room; otherwise its usual sound does */
      double m = open ? s[n / 20] * 1.2 : s[n / 4] * 1.1;
      floor = floor * .8 + Math.max(3, m) * .2;
      if (!open) room = Math.min(60, floor);
    }
    if (open) { peak = Math.max(level, peak * .993); talk = level > Math.max(floor * 1.5, peak * .13); }
    else { talk = level > Math.max(soft ? 20 : 26, floor * (soft ? 2 : 2.2)); peak = talk ? Math.max(level, peak * .9) : peak * .9; }
    if (talk) voice = Math.max(level, voice * .97 + level * .03); else voice *= .9995;
    gain += (Math.max(1, Math.min(60, 3200 / Math.max(20, voice))) - gain) * .1;
  }
}
