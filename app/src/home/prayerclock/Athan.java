package home.prayerclock;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Handler;
import android.os.Looper;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Plays the call to prayer. The chosen voices are fetched once from where they are published and kept on the tablet;
 * two short recordings that come with the app are used until then, so a prayer is never silent.
 */
final class Athan {
  interface Page { void run(String js); } // the clock's own page
  private final Context app;
  private final Page page;
  private final Runnable changed; // it started or stopped
  private final File dir;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ExecutorService work = Executors.newSingleThreadExecutor();
  private final SharedPreferences prefs;
  private MediaPlayer player;
  private LoudnessEnhancer louder;
  private Runnable done;
  private int turn; // each new play or stop makes the ones before it void

  Athan(Context c, Page p, Runnable r) {
    app = c;
    page = p;
    changed = r;
    dir = new File(c.getFilesDir(), "athan");
    dir.mkdirs();
    prefs = c.getSharedPreferences("athan", 0);
    quiet(); // if the app was closed in the middle of one
  }

  boolean on() { return player != null; }

  private static boolean known(URL u) {
    return u.getProtocol().equals("https") && (u.getHost().equals("cdn.aladhan.com") && u.getPath().startsWith("/audio/adhans/")
        || u.getHost().equals("raw.githubusercontent.com") && u.getPath().startsWith("/nandxorandor/athan/"));
  }
  private File file(String id) { return id.matches("[a-z0-9-]{1,40}") ? new File(dir, id + ".mp3") : null; }

  /** Fetches the ones that are not here yet. */
  void get(JSONArray list) {
    for (int i = 0; list != null && i < list.length(); i++) { JSONObject v = list.optJSONObject(i); if (v != null) work.execute(() -> fetch(v)); }
  }

  private boolean fetch(JSONObject v) {
    File to = file(v.optString("id"));
    if (to == null) return false;
    if (to.exists()) return true;
    HttpURLConnection c = null;
    File part = new File(dir, to.getName() + ".part");
    try {
      URL u = new URL(v.getString("url"));
      if (!known(u)) return false;
      c = (HttpURLConnection) u.openConnection();
      c.setConnectTimeout(20000);
      c.setReadTimeout(30000);
      c.setInstanceFollowRedirects(false);
      if (c.getResponseCode() != 200) throw new IOException("answer " + c.getResponseCode());
      byte[] b = Net.all(c.getInputStream(), 15_000_000);
      boolean sound = b.length > 200_000 && (b[0] == 'I' && b[1] == 'D' && b[2] == '3' || (b[0] & 255) == 255 && (b[1] & 0xe0) == 0xe0);
      long whole = c.getContentLengthLong();
      if (!sound || whole > 0 && whole != b.length) throw new IOException("not a recording");
      String want = v.optString("sha");
      if (!want.isEmpty()) {
        StringBuilder s = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format("%02x", x));
        if (!s.toString().equals(want)) throw new IOException("a different recording");
      }
      JSONArray cut = v.optJSONArray("cut");
      if (cut != null) b = Cut.out(b, cut.getLong(0), cut.getLong(1));
      try (OutputStream o = new FileOutputStream(part)) { o.write(b); }
      if (!part.renameTo(to)) throw new IOException("could not keep it");
      android.util.Log.i("PrayerClock", "athan kept " + to.getName() + " " + b.length);
      return true;
    } catch (Exception e) { android.util.Log.w("PrayerClock", "athan " + v.optString("id") + " " + e); return false; } finally { if (c != null) c.disconnect(); }
  }

  /** At a prayer time: at once, with the recording from the app if the chosen one is not here. */
  void call(JSONObject v, Runnable over) {
    int t = begin(over);
    File f = file(v.optString("id"));
    if (f != null && f.exists()) start(t, v, f); else { start(t, v, null); work.execute(() -> fetch(v)); }
  }

  /** To hear a voice before choosing it. */
  void listen(JSONObject v) {
    String id = v.optString("id");
    int t = begin(() -> state(id, "over"));
    File f = file(id);
    if (f == null) return;
    if (id.startsWith("own")) { start(t, v, null); state(id, "on"); return; }
    if (!f.exists()) state(id, "wait");
    work.execute(() -> { boolean ok = fetch(v); ui.post(() -> { if (t != turn) return; if (ok) { state(id, "on"); start(t, v, f); } else { done = null; stop(); state(id, "bad"); } }); });
  }
  private void state(String id, String s) { page.run("window.Athan&&Athan.state(" + JSONObject.quote(id) + ",'" + s + "')"); }

  private int begin(Runnable over) { stop(); done = over; return ++turn; }

  private void start(int t, JSONObject v, File f) {
    boolean own = f == null;
    try {
      MediaPlayer p = new MediaPlayer();
      player = p;
      p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
      if (own) try (AssetFileDescriptor a = app.getAssets().openFd(v.optBoolean("fajr") ? "athan/fajr.ogg" : "athan/day.ogg")) { p.setDataSource(a.getFileDescriptor(), a.getStartOffset(), a.getLength()); }
      else p.setDataSource(f.getPath());
      p.setOnPreparedListener(x -> { if (t != turn) return; loud(v.optDouble("vol", .7)); level(p, own ? 0 : (float) v.optDouble("db", 0)); p.start(); changed.run(); android.util.Log.i("PrayerClock", "athan plays " + (own ? "own" : f.getName()) + " " + p.getDuration() / 1000 + "s"); });
      p.setOnCompletionListener(x -> { if (t == turn) stop(); });
      p.setOnErrorListener((x, a, b) -> { android.util.Log.w("PrayerClock", "athan error " + a + " " + b); if (t == turn) broken(t, v, f); return true; });
      p.prepareAsync();
    } catch (Exception e) { android.util.Log.w("PrayerClock", "athan", e); broken(t, v, f); }
  }
  /** A file that does not play is thrown away, and the one from the app is used. */
  private void broken(int t, JSONObject v, File f) {
    free();
    if (f == null) { stop(); return; }
    f.delete();
    start(t, v, null);
  }

  /** The recordings are not equally loud; this makes them so. */
  private void level(MediaPlayer p, float db) {
    try {
      if (db < 0) { float g = (float) Math.pow(10, db / 20); p.setVolume(g, g); }
      else if (db > 0) { louder = new LoudnessEnhancer(p.getAudioSessionId()); louder.setTargetGain(Math.round(db * 100)); louder.setEnabled(true); }
    } catch (Exception e) { /* as it is */ }
  }
  private void loud(double v) {
    try {
      AudioManager s = app.getSystemService(AudioManager.class);
      if (!prefs.contains("before")) prefs.edit().putInt("before", s.getStreamVolume(AudioManager.STREAM_ALARM)).commit();
      s.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, (int) Math.round(s.getStreamMaxVolume(AudioManager.STREAM_ALARM) * Math.min(1, v))), 0);
    } catch (Exception e) { /* the tablet does not allow it now */ }
  }
  /** The alarm volume goes back to what it was. */
  private void quiet() {
    int b = prefs.getInt("before", -1);
    if (b < 0) return;
    prefs.edit().remove("before").commit();
    try { app.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_ALARM, b, 0); } catch (Exception e) { /* same */ }
  }

  private void free() {
    if (louder != null) { try { louder.release(); } catch (Exception e) { /* gone */ } louder = null; }
    if (player != null) { player.release(); player = null; }
  }
  void stop() {
    turn++;
    free();
    quiet();
    Runnable d = done;
    done = null;
    if (d != null) d.run();
    changed.run();
  }
}
