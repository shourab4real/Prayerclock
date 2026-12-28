package home.prayerclock.two;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.HandlerThread;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

/** Saved settings and sign-ins, encrypted with a key that never leaves the tablet's security chip. */
final class Store {
  private final SharedPreferences prefs;
  private final Handler writer;
  private JSONObject all = new JSONObject();

  Store(Context c) {
    prefs = c.getSharedPreferences("clock", Context.MODE_PRIVATE);
    HandlerThread t = new HandlerThread("store");
    t.start();
    writer = new Handler(t.getLooper());
    String s = prefs.getString("all", null);
    if (s != null) try {
      byte[] b = Base64.getDecoder().decode(s);
      Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
      x.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, b, 0, 12));
      all = new JSONObject(new String(x.doFinal(b, 12, b.length - 12), StandardCharsets.UTF_8));
    } catch (Exception e) { /* start fresh; the sign-ins have to be typed again */ }
  }

  private static SecretKey key() throws Exception {
    KeyStore k = KeyStore.getInstance("AndroidKeyStore");
    k.load(null);
    if (k.containsAlias("clock")) return (SecretKey) k.getKey("clock", null);
    KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
    g.init(new KeyGenParameterSpec.Builder("clock", KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
    return g.generateKey();
  }

  /** What the pages may know: all but the names that begin with a line. */
  synchronized JSONObject all() {
    try { JSONObject o = new JSONObject(all.toString()); for (java.util.Iterator<String> i = all.keys(); i.hasNext(); ) { String k = i.next(); if (k.startsWith("_")) o.remove(k); } return o; } catch (Exception e) { return new JSONObject(); }
  }
  synchronized String hidden(String k) { return all.optString("_" + k); }

  synchronized void put(String k, String v) {
    if (v.equals(all.optString(k, null))) return;
    try { all.put(k, v); } catch (Exception e) { return; }
    writer.removeCallbacksAndMessages(null);
    writer.postDelayed(this::write, 400);
  }

  void flush() { writer.removeCallbacksAndMessages(null); writer.post(this::write); }

  private void write() {
    try {
      byte[] in;
      synchronized (this) { in = all.toString().getBytes(StandardCharsets.UTF_8); }
      Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
      x.init(Cipher.ENCRYPT_MODE, key());
      byte[] iv = x.getIV(), body = x.doFinal(in), out = new byte[iv.length + body.length];
      System.arraycopy(iv, 0, out, 0, iv.length);
      System.arraycopy(body, 0, out, iv.length, body.length);
      prefs.edit().putString("all", Base64.getEncoder().encodeToString(out)).commit();
    } catch (Exception e) { android.util.Log.e("Tablet2", "could not save", e); }
  }
}
