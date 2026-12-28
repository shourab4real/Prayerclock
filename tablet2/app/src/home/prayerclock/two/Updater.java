package home.prayerclock.two;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONObject;

/**
 * Keeps Tablet 2 up to date from the owner's own GitHub. The screens are a small signed bundle that is swapped in place;
 * the app itself is installed only when its own code changed. Nothing is used unless it is signed with this app's key,
 * is newer, and starts properly; otherwise the last good screens stay.
 */
final class Updater {
  static String from = "https://github.com/Shourab4real/prayerclock/releases/latest/download/";
  private final Context app;
  private final SharedPreferences prefs;
  private final File dir;
  int appVersion;

  Updater(Context c) {
    app = c;
    prefs = c.getSharedPreferences("updates", Context.MODE_PRIVATE);
    dir = new File(c.getFilesDir(), "web");
    dir.mkdirs();
    try { appVersion = (int) c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode(); } catch (Exception e) { appVersion = 1; }
  }

  // --- the screens to show ---

  private boolean bad(int v) { return prefs.getStringSet("bad", Collections.emptySet()).contains("" + v); }

  /** The newest screens that have not failed. Unpacks the ones that came with the app the first time. */
  synchronized File screens() throws IOException {
    int own = Integer.parseInt(new String(Net.all(app.getAssets().open("web/version.txt"), 100), StandardCharsets.UTF_8).trim());
    File base = new File(dir, "" + own);
    if (!new File(base, ".done").exists() || prefs.getInt("unpackedBy", 0) != appVersion) {
      copy("web", base);
      new File(base, ".done").createNewFile();
      prefs.edit().putInt("unpackedBy", appVersion).putInt("base", own).commit();
    }
    int best = own;
    for (File f : files(dir)) {
      int v = number(f.getName());
      if (v > best && !bad(v) && new File(f, ".done").exists()) best = v;
    }
    return new File(dir, "" + best);
  }

  /** These screens started properly: they are the ones to go back to, and older ones can go. */
  synchronized void worked(int v) {
    for (File f : files(dir)) { int n = number(f.getName()); if (n < v && n != prefs.getInt("base", 0) || bad(n)) delete(f); }
  }

  int version() { try { return number(screens().getName()); } catch (Exception e) { return 0; } }
  /** These screens did not start. False when there is nothing older to go back to. */
  boolean failed(int v) {
    if (v <= prefs.getInt("base", 0)) return false;
    Set<String> s = new HashSet<>(prefs.getStringSet("bad", Collections.emptySet()));
    s.add("" + v);
    prefs.edit().putStringSet("bad", s).commit();
    return true;
  }

  private static File[] files(File d) { File[] f = d.listFiles(); return f == null ? new File[0] : f; }
  private static int number(String s) { try { return Integer.parseInt(s); } catch (Exception e) { return -1; } }
  private static void delete(File f) { if (!Files.isSymbolicLink(f.toPath())) for (File x : files(f)) delete(x); f.delete(); }

  private void copy(String what, File to) throws IOException {
    String[] list = app.getAssets().list(what);
    if (list != null && list.length > 0) { to.mkdirs(); for (String n : list) copy(what + "/" + n, new File(to, n)); return; }
    try (InputStream i = app.getAssets().open(what); OutputStream o = new FileOutputStream(to)) { byte[] b = new byte[1 << 16]; for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n); }
  }

  // --- looking for something newer ---

  /** Returns "web" when new screens are ready, "app" when the app is being installed, "" when up to date, or a problem to show. */
  synchronized String check(boolean asked) {
    try {
      byte[] m = get("tablet2.json", 100_000), sig = get("tablet2.sig", 10_000);
      if (!signed(m, sig)) return "The update was not signed by you, so it was not used.";
      JSONObject j = new JSONObject(new String(m, StandardCharsets.UTF_8));
      if (!j.optString("for").equals("tablet2")) return "This update is for another tablet, so it was not used.";
      /* if Android needs a tap for this one, do not ask for it again and again; new screens can still come meanwhile */
      String tried = j.getInt("app") + " ";
      boolean may = app.getPackageManager().canRequestPackageInstalls();
      if (j.getInt("app") > appVersion && asked && !may) return "allow";
      if (j.getInt("app") > appVersion && may && (asked || !prefs.getString("tried", "").equals(tried) || System.currentTimeMillis() - prefs.getLong("triedAt", 0) > 12 * 3600_000L)) {
        /* Android is still busy with this one: starting over would cancel it */
        if (waiting(tried)) return "waiting";
        prefs.edit().putString("tried", tried).putLong("triedAt", System.currentTimeMillis()).commit();
        byte[] apk = get("PrayerClock-Tablet2.apk", 300_000_000);
        if (!sha(apk).equals(j.getString("apkSha"))) return "The update did not arrive whole. It will try again.";
        install(apk, tried);
        return "app";
      }
      int v = j.getInt("web");
      if (v <= version() || bad(v) || j.optInt("needs") > appVersion) return "";
      byte[] zip = get("tablet2.zip", 60_000_000);
      if (!sha(zip).equals(j.getString("webSha"))) return "The update did not arrive whole. It will try again.";
      unpack(zip, v);
      return "web";
    } catch (FileNotFoundException e) { return "There is no update yet."; } catch (Exception e) { android.util.Log.w("Tablet2", "update", e); return "Could not reach the updates. It will try again."; }
  }

  private void unpack(byte[] zip, int v) throws Exception {
    File to = new File(dir, "" + v), base = new File(dir, "" + prefs.getInt("base", 0));
    delete(to);
    to.mkdirs();
    String root = to.getCanonicalPath() + File.separator;
    try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
      for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
        File f = new File(to, e.getName());
        if (!f.getCanonicalPath().startsWith(root)) throw new IOException("bad name");
        if (e.isDirectory()) { f.mkdirs(); continue; }
        f.getParentFile().mkdirs();
        Files.copy(z, f.toPath());
      }
    }
    /* big files that did not change, such as the fire, are not sent again */
    for (File f : files(base)) { File x = new File(to, f.getName()); if (!x.exists()) android.system.Os.symlink(f.getPath(), x.getPath()); }
    new File(to, ".done").createNewFile();
  }

  private static byte[] get(String name, int most) throws IOException {
    HttpURLConnection c = (HttpURLConnection) new URL(from + name).openConnection();
    c.setConnectTimeout(20000);
    c.setReadTimeout(30000);
    c.setUseCaches(false);
    try {
      if (c.getResponseCode() == 404) throw new FileNotFoundException();
      if (c.getResponseCode() != 200) throw new IOException("answer " + c.getResponseCode());
      return Net.all(c.getInputStream(), most);
    } finally { c.disconnect(); }
  }

  private static String sha(byte[] b) throws Exception {
    StringBuilder s = new StringBuilder();
    for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format("%02x", x));
    return s.toString();
  }

  /** Signed with the same key as this app? */
  private boolean signed(byte[] data, byte[] sig) throws Exception {
    PackageInfo p = app.getPackageManager().getPackageInfo(app.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
    PublicKey k = CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(p.signingInfo.getApkContentsSigners()[0].toByteArray())).getPublicKey();
    Signature s = Signature.getInstance("SHA256withRSA");
    s.initVerify(k);
    s.update(data);
    return s.verify(sig);
  }

  private boolean waiting(String tried) {
    if (!prefs.getString("sessionFor", "").equals(tried) || System.currentTimeMillis() - prefs.getLong("sessionAt", 0) > 3 * 60_000L) return false;
    return app.getPackageManager().getPackageInstaller().getSessionInfo(prefs.getInt("session", -1)) != null;
  }
  void over() { prefs.edit().remove("sessionFor").apply(); }

  /** Android itself also refuses an app that is not signed with the same key. */
  private void install(byte[] apk, String tried) throws Exception {
    PackageInstaller in = app.getPackageManager().getPackageInstaller();
    for (PackageInstaller.SessionInfo s : in.getMySessions()) try { in.abandonSession(s.getSessionId()); } catch (Exception e) { /* gone */ }
    PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
    p.setAppPackageName(app.getPackageName());
    p.setSize(apk.length);
    if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
    int id = in.createSession(p);
    prefs.edit().putInt("session", id).putString("sessionFor", tried).putLong("sessionAt", System.currentTimeMillis()).commit();
    try (PackageInstaller.Session s = in.openSession(id)) {
      try (OutputStream o = s.openWrite("app", 0, apk.length)) { o.write(apk); s.fsync(o); }
      Intent back = new Intent(app, MainActivity.class).setAction("installed").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
      s.commit(PendingIntent.getActivity(app, 7, back, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
    }
  }
}
