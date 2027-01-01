package home.prayerclock;

import java.security.SecureRandom;
import java.util.Base64;

/** One time of watching the room live: a new secret, which only the link in the owner's own Telegram chat holds. The camera's page (assets/guard) does the rest. */
final class Live {
  static String SERVICE = "wss://0.peerjs.com/peerjs", PAGE = "https://shourab4real.github.io/Prayerclock/";
  private final byte[] key = new byte[32];
  boolean open, sorry; // the service answers; he was told that it does not
  boolean told; // the camera's page knows of it
  long asked; // since when the phone tries to see the room; 0 once it did
  Live() { new SecureRandom().nextBytes(key); }
  String link() { return PAGE + "#" + Base64.getUrlEncoder().withoutPadding().encodeToString(key); }
  String secret() { StringBuilder b = new StringBuilder(); for (byte x : key) b.append(String.format("%02x", x)); return b.toString(); }
}
