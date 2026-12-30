package home.prayerclock.two;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.nio.file.Files;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** The microphone of this tablet. It waits for two names: the one of Tablet 1, which then gets what is said, and its own, which it answers itself.
    Until one of them is called nothing leaves this tablet. */
final class Listen {
  interface Page { void run(String js); }
  private final Activity a;
  private final Page page;
  private final Link link;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final SharedPreferences p;
  private Sound.Numbers numbers;
  private Called ones, own; // how the two names sound
  private Ear ear;
  private int job;
  private boolean front, teaching, sentences, loading, loaded;
  private boolean on;
  private long hold;
  private final List<short[]> names = new ArrayList<>(), talks = new ArrayList<>();
  private boolean odd1;

  Listen(Activity a, Page page, Link link) { this.a = a; this.page = page; this.link = link; p = a.getSharedPreferences("listen", 0); on = p.getBoolean("on", true); Called.limit = Called.LIMITS[p.getInt("easy", 1)]; }
  void easy(int n) { n = Math.max(0, Math.min(2, n)); p.edit().putInt("easy", n).apply(); Called.limit = Called.LIMITS[n]; tell(); }

  private File file(String n) { return new File(a.getFilesDir(), n); }
  private synchronized Sound.Numbers numbers() throws java.io.IOException { if (numbers == null) numbers = new Sound.Numbers(a.getAssets().open("ear.bin")); return numbers; }
  private boolean may() { return a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }
  private static void log(String s) { android.util.Log.i("Tablet2", s); }

  JSONObject state() { try { return new JSONObject().put("on", on).put("mic", may()).put("taught", Called.ours(file("own.bin"))).put("easy", p.getInt("easy", 1)).put("link", link.state()); } catch (Exception e) { return new JSONObject(); } }
  private void tell() { page.run("window.Ears&&Ears.is(" + state() + ")"); }

  void front(boolean f) { front = f; if (!f) end(); tend(); }
  void on(boolean o) { on = o; p.edit().putBoolean("on", o).apply(); if (!o) end(); tend(); tell(); }

  private void load() {
    if (loaded || loading) return;
    loading = true;
    new Thread(() -> {
      Called x = null, y = null;
      try { x = Called.kept(numbers(), file("one.bin")); y = Called.kept(numbers(), file("own.bin")); } catch (Exception e) { android.util.Log.w("Tablet2", "names", e); }
      Called m = x, n = y;
      ui.post(() -> { loading = false; loaded = true; ones = m; own = n; stop(); tend(); });
    }, "load").start();
  }

  /** Opens or closes the microphone as things change. */
  void tend() {
    load();
    ui.removeCallbacks(again);
    boolean go = front && may() && (teaching || !loading && on && (own != null || ones != null && link.here()));
    if (go && System.currentTimeMillis() < hold) { ui.postDelayed(again, hold - System.currentTimeMillis() + 50); go = false; }
    if (!go) { stop(); return; }
    int want = teaching ? Ear.TEACH : Ear.NAME;
    if (ear != null && !ear.failed && job == want) return;
    stop();
    job = want;
    boolean both = ones != null && link.here();
    Ear[] me = new Ear[1];
    me[0] = ear = new Ear(want, want == Ear.TEACH ? null : both ? ones : own, new Ear.Heard() {
      @Override public void speech(ParcelFileDescriptor f) { try { f.close(); } catch (Exception e) { /* closed */ } }
      @Override public void name(boolean trusted, boolean noisy) { int w = me[0].who; ui.post(() -> { if (ear == me[0]) called(both ? w : 1, trusted, noisy); }); }
      @Override public void silent() { }
      @Override public void pause(boolean spoke) { }
      @Override public void claps() { }
      @Override public void almost(String why) { log("almost " + why); }
      @Override public void sounded(float[] x, float[] missed) { }
      @Override public void clip(short[] x) { ui.post(() -> { if (ear == me[0]) Listen.this.clip(x); }); }
    });
    ear.words = false;
    if (both && own != null) ear.other = own;
    ear.start();
    ui.postDelayed(() -> { if (ear == me[0] && ear.failed) { ear = null; hold = System.currentTimeMillis() + 5000; tend(); } }, 1500);
  }
  private final Runnable again = this::tend;
  private void stop() { if (ear != null) { ear.end(); ear = null; } }

  // --- its name was called ---

  private Talk talk;
  private Far far;
  private int asked;
  private boolean waiting;

  private void called(int who, boolean trusted, boolean noisy) {
    if (talk != null || waiting) return;
    log("called " + (who == 0 ? "Tablet 1" : "this one") + " " + trusted + " " + noisy);
    if (!trusted) return; // it may have been the TV; a second call counts
    if (who == 0) { far = new Far(); ear.to(far, false); return; }
    page.run("Ears.woke()");
    ask(false);
  }
  /** Tapped instead of called. */
  void tapped() { if (talk != null || waiting || ear == null || job != Ear.NAME) { page.run("Ears.fail('off')"); return; } ask(true); }
  private boolean tap;
  private void ask(boolean tapped) { tap = tapped; waiting = true; int id = ++asked; page.run("Ears.ask(" + id + ")"); ui.postDelayed(() -> { if (waiting && id == asked) { waiting = false; page.run("Ears.fail('one')"); } }, 2500); }
  /** What Tablet 1 lent for this talk: who it is, what it can do, and the key. It is forgotten afterwards. */
  private void begin(JSONObject m) throws Exception {
    if (!waiting || m.optInt("id") != asked) return;
    waiting = false;
    if (!m.optBoolean("ok") || ear == null) { page.run("Ears.fail(" + JSONObject.quote(m.optString("why", "")) + ")"); return; }
    Talk[] me = new Talk[1];
    me[0] = talk = new Talk(m.getString("key"), m.getJSONObject("setup"), m.getInt("kind"), null, false, (what, d) -> ui.post(() -> {
      if (me[0] != talk) return;
      if (what.equals("do")) { try { if (!link.send(new JSONObject().put("t", "do").put("id", d.optString("id")).put("args", d.optJSONObject("args")))) talk.done(d.optString("id"), d.optString("name"), "Tablet 1 is not answering, so nothing was done."); } catch (Exception e) { /* no */ } }
      if (what.equals("fail") || what.equals("end")) talk = null;
      page.run("Ears.live(" + JSONObject.quote(what) + "," + d + ")");
      if (talk == null) tend();
    }));
    ear.to(talk, tap);
    talk.start();
  }
  /** One sentence in a voice, to choose from. */
  private String sample;
  void sample(String text) { if (talk != null || waiting) return; sample = text; waiting = true; int id = ++asked; page.run("Ears.ask(" + id + ")"); ui.postDelayed(() -> { if (waiting && id == asked) { waiting = false; sample = null; } }, 2500); }
  private void speak(JSONObject m) throws Exception {
    String t = sample;
    sample = null;
    waiting = false;
    if (!m.optBoolean("ok")) return;
    JSONObject s = m.getJSONObject("setup");
    s.put("systemInstruction", new JSONObject("{\"parts\":[{\"text\":\"Say exactly what you are asked to say, warmly, and nothing else.\"}]}"));
    Talk[] me = new Talk[1];
    me[0] = talk = new Talk(m.getString("key"), s, m.getInt("kind"), t, false, (what, d) -> ui.post(() -> { if (me[0] == talk && (what.equals("end") || what.equals("fail"))) talk = null; }));
    talk.start();
  }
  void end() { waiting = false; Talk t = talk; talk = null; if (t != null) t.end(); if (far != null) far.stop(); }

  /** Sends what is heard to Tablet 1, until that says it is enough. */
  private final class Far implements Guest {
    private volatile boolean over;
    private final long since = System.currentTimeMillis();
    void stop() { over = true; }
    @Override public boolean over() { return over || !link.here() || System.currentTimeMillis() - since > 180_000; }
    @Override public boolean speaking() { return false; }
    @Override public void interrupt() { }
    @Override public void tapped() { }
    @Override public void called(Collection<byte[]> before, boolean noisy) { try { link.send(new JSONObject().put("t", "wake").put("noisy", noisy)); } catch (Exception e) { /* no */ } for (byte[] b : before) link.sound(b, 0, 0, true); }
    @Override public void hear(byte[] b, double is, double need, boolean voice) { link.sound(b, is, need, voice); }
  }

  // --- what Tablet 1 says ---

  void got(JSONObject m) throws Exception {
    switch (m.optString("t")) {
      case "stop": if (far != null) far.stop(); break;
      case "setup": if (sample != null) { if (m.optInt("id") == asked) speak(m); } else begin(m); break;
      case "did": if (talk != null) talk.done(m.optString("id"), "home", m.optString("result")); break;
      case "name": {
        byte[] b = m.has("model") ? Base64.getDecoder().decode(m.getString("model")) : new byte[0];
        if (b.length > 200_000) break;
        File f = file("one.bin");
        if (b.length == 0) { f.delete(); ones = null; stop(); tend(); break; }
        if (f.length() == b.length && Arrays.equals(Files.readAllBytes(f.toPath()), b) && ones != null) break;
        Files.write(f.toPath(), b);
        ones = Called.kept(numbers(), f);
        log("knows Tablet 1's name " + (ones != null));
        if (talk == null && !waiting) { stop(); tend(); }
        break;
      }
      default:
    }
  }
  void linked(boolean here) { if (!here && far != null) far.stop(); if (talk == null && !teaching) { stop(); tend(); } tell(); }

  // --- learning its own name ---

  void teach(String step) {
    if (step.equals("name")) { names.clear(); talks.clear(); end(); }
    teaching = step.equals("name") || step.equals("talk");
    sentences = step.equals("talk");
    if (step.equals("learn")) {
      loading = true;
      List<short[]> n = new ArrayList<>(names), t = new ArrayList<>(talks);
      names.clear(); talks.clear();
      new Thread(() -> {
        Called c = null;
        try { c = Called.learn(numbers(), n, t); if (c != null) c.keep(file("own.bin")); } catch (Exception e) { c = null; android.util.Log.w("Tablet2", "learn", e); }
        Called d = c;
        ui.post(() -> { loading = false; if (d != null) { own = d; own.taught = null; } stop(); tend(); page.run("Ears.learned(" + (d != null) + ")"); tell(); });
      }, "learn").start();
    }
    stop();
    tend();
  }
  void forgetName() { file("own.bin").delete(); own = null; stop(); tend(); tell(); }
  private void clip(short[] x) {
    if (!teaching) return;
    int[] w = Called.words(x);
    boolean ok = sentences ? w != null && w[1] - w[0] > 16000 : Called.name(x), odd = false;
    if (ok && !sentences && !names.isEmpty() && !odd1) try { double d = 99; for (short[] y : names) d = Math.min(d, Whose.unlike(numbers(), y, x)); odd = d > 9.4; } catch (Exception e) { /* taken as it is */ }
    odd1 = odd;
    if (odd) ok = false;
    if (ok) (sentences ? talks : names).add(x);
    page.run("Ears.got(" + ok + "," + sentences + ",'" + (ok ? "" : odd ? "odd" : w == null ? "soft" : sentences || w[1] - w[0] < 16000 * .4 ? "short" : "loud") + "')");
  }
}
