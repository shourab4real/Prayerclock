package home.prayerclock.two;

import android.content.Context;
import android.content.SharedPreferences;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** The owner's PIN for unpinning. Only a one-way scramble of it is kept, and guessing gets slower and slower. */
final class Code {
  private final SharedPreferences p;
  Code(Context c) { p = c.getSharedPreferences("clock-code", Context.MODE_PRIVATE); }

  boolean set() { return p.contains("hash"); }
  /** Seconds until the next try is allowed. */
  synchronized int wait_() { long n = p.getLong("until", 0) - System.currentTimeMillis(); return n <= 0 ? 0 : (int) Math.min(900, n / 1000 + 1); }

  synchronized boolean right(String code) {
    if (wait_() > 0) return false;
    boolean ok = false;
    try { ok = MessageDigest.isEqual(Base64.getDecoder().decode(p.getString("hash", "")), scramble(code, Base64.getDecoder().decode(p.getString("salt", "")))); } catch (Exception e) { /* not right */ }
    int bad = ok ? 0 : p.getInt("bad", 0) + 1;
    p.edit().putInt("bad", bad).putLong("until", bad < 5 ? 0 : System.currentTimeMillis() + Math.min(900, 30L << Math.min(5, bad - 5)) * 1000).commit();
    return ok;
  }
  synchronized void keep(String code) throws Exception {
    if (!code.matches("\\d{4,8}")) throw new IllegalArgumentException();
    byte[] salt = new byte[16];
    new SecureRandom().nextBytes(salt);
    p.edit().putString("salt", Base64.getEncoder().encodeToString(salt)).putString("hash", Base64.getEncoder().encodeToString(scramble(code, salt))).putInt("bad", 0).putLong("until", 0).commit();
  }
  private static byte[] scramble(String code, byte[] salt) throws Exception {
    return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(code.toCharArray(), salt, 30_000, 256)).getEncoded();
  }
}
