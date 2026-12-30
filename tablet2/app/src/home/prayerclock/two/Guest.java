package home.prayerclock.two;

import java.util.Collection;

/** Gets what the microphone hears once its name was called: a conversation here, or the other tablet. */
interface Guest {
  boolean over();
  boolean speaking();
  void interrupt();
  void tapped();
  void called(Collection<byte[]> before, boolean noisy);
  void hear(byte[] b, double is, double need, boolean voice);
}
