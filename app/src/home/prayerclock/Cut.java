package home.prayerclock;

import java.io.ByteArrayOutputStream;

/** Leaves a part out of an MP3 by dropping whole frames (26 ms each), without decoding it. Used to make an ordinary Athan of a Fajr one. */
final class Cut {
  private static final int[] V1 = {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320}, V2 = {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160}, HZ = {44100, 48000, 32000};

  static byte[] out(byte[] b, long from, long to) throws java.io.IOException {
    ByteArrayOutputStream o = new ByteArrayOutputStream(b.length);
    int i = 0, frames = 0;
    if (b[0] == 'I' && b[1] == 'D' && b[2] == '3') i = 10 + (b[6] << 21 | b[7] << 14 | b[8] << 7 | b[9]);
    double ms = 0;
    while (i + 4 <= b.length) {
      int v = b[i + 1] >> 3 & 3, rate = b[i + 2] >> 4 & 15, hz = b[i + 2] >> 2 & 3;
      if ((b[i] & 255) != 255 || (b[i + 1] & 0xe0) != 0xe0 || v == 1 || (b[i + 1] >> 1 & 3) != 1 || rate == 0 || rate == 15 || hz == 3) { i++; continue; }
      int per = v == 3 ? 1152 : 576, h = v == 3 ? HZ[hz] : v == 2 ? HZ[hz] / 2 : HZ[hz] / 4;
      int n = per / 8 * (v == 3 ? V1 : V2)[rate] * 1000 / h + (b[i + 2] >> 1 & 1);
      if (i + n > b.length) break;
      /* a first frame that only tells the length would now be wrong */
      if (frames++ == 0 && length(b, i, n)) { i += n; continue; }
      if (ms < from || ms >= to) o.write(b, i, n);
      ms += per * 1000.0 / h;
      i += n;
    }
    if (ms < to || o.size() < 100_000) throw new java.io.IOException("not the recording that was expected");
    return o.toByteArray();
  }

  private static boolean length(byte[] b, int i, int n) {
    for (int k = i + 4; k < Math.min(i + 44, i + n - 4); k++) if (b[k] == 'X' && b[k + 1] == 'i' && b[k + 2] == 'n' && b[k + 3] == 'g' || b[k] == 'I' && b[k + 1] == 'n' && b[k + 2] == 'f' && b[k + 3] == 'o') return true;
    return false;
  }
}
