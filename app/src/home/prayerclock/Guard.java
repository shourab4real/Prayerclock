package home.prayerclock;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.View;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONObject;

/** Away mode: while the owner is out, the front camera looks after the room. Someone who comes in is photographed at once and filmed, and both go to the owner's Telegram (Tell.java).
    The looking is done by a page inside the app (assets/guard) that has no way to the internet. The clock itself shows nothing of it. */
final class Guard {
  interface Home { void state(String json); boolean allowed(); void ask(); boolean front(); void update(); void wake(); }
  private static final String HOST = "guard.prayerclock.invalid";
  static long LEAVE = 60_000; // to get out of the room
  static long WAIT = 180_000, LONG = 1_800_000; // a live link waits this long for the phone; watching ends after this long
  static boolean near = false; // only for tests: no help from outside to find the phone
  private final Context at;
  private final FrameLayout root;
  private final Tell.Safe safe;
  private final Home home;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final Runnable this_ = this::now;
  final Tell tell;
  private JSONObject s; // on: since when, or not there
  private WebView view;
  private volatile Film film;
  private boolean on, ready, trial;
  private String trouble = "";
  private long started;
  private int again;
  private Live live;
  private long liveAt, linked; // since when; when the phone was last there
  private boolean line;
  private int pics; // pictures still to come in Telegram, when live video does not get through

  Guard(Context at, FrameLayout root, Tell.Safe mine, Tell.Safe bot, Home home) {
    this.at = at; this.root = root; this.safe = mine; this.home = home;
    try { s = new JSONObject(mine.get()); } catch (Exception e) { s = new JSONObject(); }
    tell = new Tell(bot, new File(at.getFilesDir(), "guard"), () -> ui.post(this::state), what -> ui.post(() -> asked(what)));
    tell.go();
  }
  boolean there() { return view != null; }
  boolean away() { return s.has("on"); }
  private static String clock(long t) { return new SimpleDateFormat("h:mm a", Locale.US).format(new Date(t)); }

  /** From the phone, or from Settings on this tablet. */
  void set(boolean yes) { set(yes, false); }
  private void set(boolean yes, boolean far) {
    if (yes == away()) { state(); return; }
    if (yes && !tell.linked()) { state(); return; }
    try { if (yes) s = new JSONObject().put("on", System.currentTimeMillis()); else s = new JSONObject(); } catch (Exception e) { return; }
    safe.put(s.toString());
    trouble = "";
    if (yes && !home.allowed()) home.ask();
    String say = yes ? "Away mode is on. It starts watching in a minute." : "Away mode is off.";
    if (far) tell.say(say, null, null); else tell.text(say, true);
    now();
  }
  void forget() { set(false); hush("Telegram was disconnected."); tell.forget(); }
  /** One photo, to see that it works and what the camera sees. */
  void test() { if (!tell.linked()) return; trouble = ""; if (!home.allowed()) { trouble = "ask"; home.ask(); state(); return; } trial = true; now(); if (ready && on) view.evaluateJavascript("test()", null); }

  // --- the owner looks, from wherever he is ---

  private void asked(String what) { asked(what, 0); }
  private void asked(String what, int n) {
    /* dark, or something else is in front: bring the clock back first */
    if (!home.front() && n < 16 && (what.equals("live") || what.equals("photo") || what.equals("away on"))) { if (n == 0 || n == 8) home.wake(); ui.postDelayed(() -> asked(what, n + 1), 500); return; }
    if (what.equals("stop")) { boolean was = live != null || pics > 0; hush("Live view has ended."); tell.say(was ? "Live view is off." : "Nothing is being watched right now.", null, null); return; }
    if (what.equals("update")) { home.update(); return; }
    if (what.equals("away off")) { if (away()) set(false, true); else tell.say("Away mode is already off.", null, null); return; }
    if (what.equals("away on") && away()) { tell.say("Away mode is already on, since " + clock(s.optLong("on")) + (home.allowed() && home.front() && trouble.isEmpty() ? "." : ", but the camera is not working right now. Is PrayerClock open on Tablet 1?"), null, null); return; }
    if (!home.allowed()) { tell.say("Tablet 1 has not allowed its camera yet. At home, open Tablet 1’s page on your phone, tap “Send me a test photo”, then tap Allow on the tablet.", null, null); return; }
    if (!home.front()) { tell.say("PrayerClock is not open on Tablet 1, and it could not be opened from here, so the camera cannot be used.", null, null); return; }
    if (what.equals("away on")) { set(true, true); return; }
    if (what.equals("photo")) { test(); return; }
      hush("A newer live view was opened.");
      Live l = live = new Live();
      liveAt = linked = System.currentTimeMillis(); line = false; trouble = "";
      now();
      ui.postDelayed(liveOn, 3000);
      tell.say("Your room is ready. The link works for 3 minutes and only for you, so do not share it.", "Open live view", l.link());
  }
  private void picture() { if (pics <= 0 || live == null) return; if (on && ready) view.evaluateJavascript("still()", null); ui.postDelayed(next, 8000); }
  private final Runnable next = this::picture;
  private final Runnable liveOn = new Runnable() { @Override public void run() {
    if (live == null) return;
    long t = System.currentTimeMillis();
    if (line || pics > 0) linked = t;
    /* the service that brings the two together cannot be reached from here */
    if (!live.open && on && ready && pics == 0 && t - liveAt > 15_000 && t - liveAt < 60_000 && !live.sorry) { live.sorry = true; tell.say("Live video cannot connect right now. Here is your room, with a new picture every few seconds.", null, null); pics = 60; tell.show(null, null); picture(); }
    /* the phone is there, but the video does not get through */
    if (!line && pics == 0 && live.asked > 0 && t - live.asked > 25_000) { live.asked = 0; pics = 60; tell.show(null, null); picture(); }
    if (t - liveAt > LONG) { hush("Live view ends after 30 minutes. Tap “Watch live” in Telegram to go on."); return; }
    if (t - linked > WAIT) { hush("Live view has ended. Tap “Watch live” in Telegram to see it again."); return; }
    ui.postDelayed(this, 3000);
  } };
  private void hush(String why) { ui.removeCallbacks(liveOn); ui.removeCallbacks(next); pics = 0; line = false; if (live == null) return; live = null; if (view != null && ready) view.evaluateJavascript("shut(" + JSONObject.quote(why) + ")", null); now(); }

  /** While Away mode is on the clock does not stay away: somebody may have pressed the button that darkens the screen. */
  private final Runnable back = new Runnable() { @Override public void run() { if (!away() || home.front()) return; home.wake(); ui.postDelayed(this, 60_000); } };

  /** Starts or stops the camera, as things are now. */
  void now() {
    ui.removeCallbacks(this_);
    long wait = s.optLong("on") + LEAVE - System.currentTimeMillis();
    if (away() && wait > LEAVE) wait = 0; // the tablet's clock was changed
    boolean want = home.front() && home.allowed() && (trial || live != null || away() && wait <= 0);
    if (away() && wait > 0) ui.postDelayed(this_, wait + 50);
    ui.removeCallbacks(back);
    if (away() && !home.front()) ui.postDelayed(back, 5000);
    if (want && !on) { on = true; started = System.currentTimeMillis(); if (view == null) make(); else if (ready) view.evaluateJavascript("start()", null); }
    else if (!want && on) { on = false; if (view != null && ready) view.evaluateJavascript("stop()", null); ui.postDelayed(() -> { if (!on) drop(); }, 4000); }
    if (on && ready && live != null && !live.told) { live.told = true; view.evaluateJavascript("invite('" + live.secret() + "'," + JSONObject.quote(Live.SERVICE) + "," + near + ")", null); }
    if (on && ready) view.evaluateJavascript("guard(" + (away() && wait <= 0) + ")", null);
    state();
  }
  void state() {
    try { home.state(tell.state().put("on", away() ? clock(s.optLong("on")) : "").put("in", away() ? Math.max(0, Math.min(LEAVE, s.optLong("on") + LEAVE - System.currentTimeMillis())) / 1000 : 0).put("camera", home.allowed()).put("trouble", trouble).toString()); } catch (Exception e) { /* not possible */ }
  }
  private void drop() { on = ready = line = false; if (live != null) live.told = false; finish(); if (view != null) { root.removeView(view); view.destroy(); view = null; } }
  void end() { ui.removeCallbacksAndMessages(null); live = null; drop(); tell.end(); }
  private void finish() { Film f = film; film = null; if (f != null) f.end(); }

  private void heard(String j) {
    try {
      JSONObject m = new JSONObject(j);
      long t = System.currentTimeMillis();
      switch (m.optString("e")) {
        case "on": trouble = ""; again = 0; if (trial) view.evaluateJavascript("setTimeout(test,1500)", null); state(); break;
        case "no": trouble = m.optString("why").equals("NotAllowedError") ? "ask" : "camera"; trial = false; on = false; if (away()) ui.postDelayed(this_, Math.min(60_000, 4000L << Math.min(4, again++))); state(); break;
        case "photo":
          if (m.optString("pic").isEmpty()) break;
          tell.photo(Base64.decode(m.getString("pic"), Base64.DEFAULT), m.optBoolean("trial") ? "This is what Tablet 1 sees. " + clock(t) : "Someone is in your room. " + clock(t));
          if (m.optBoolean("trial")) { trial = false; now(); }
          break;
        case "open": if (live != null) live.open = true; break;
        case "asked": linked = t; if (live != null && live.asked == 0) live.asked = t; break;
        case "line": line = m.optString("is").equals("connected"); if (line && live != null) { live.asked = 0; pics = 0; } if (line || live != null) linked = m.optString("is").equals("closed") ? Math.min(linked, t) - WAIT + 45_000 : t; android.util.Log.i("PrayerClock", "live " + m.optString("is")); break;
        case "still":
          if (pics <= 0 || live == null || m.optString("pic").isEmpty()) break;
          pics--;
          ui.removeCallbacks(next);
          tell.show(Base64.decode(m.getString("pic"), Base64.DEFAULT), () -> ui.post(() -> { ui.removeCallbacks(next); ui.postDelayed(next, 2000); }), pics == 0);
          if (pics == 0) hush("Live view has ended.");
          break;
        case "clip": {
          finish();
          String say = "Video from " + clock(t) + (m.optBoolean("many") ? ". Someone is still there; from now on one video every 5 minutes." : "");
          film = new Film(m.getInt("w"), m.getInt("h"), tell.room(".mp4"), f -> tell.video(f, say));
          film.start();
          break;
        }
        case "end": finish(); break;
        default: android.util.Log.i("PrayerClock", "guard " + (j.length() < 300 ? j : ""));
      }
    } catch (Exception e) { android.util.Log.w("PrayerClock", "guard", e); }
  }

  private static WebResourceResponse none() { return new WebResourceResponse("text/plain", "utf-8", 403, "No", Collections.emptyMap(), new ByteArrayInputStream(new byte[0])); }
  @SuppressLint("SetJavaScriptEnabled") private void make() {
    ready = false;
    WebView v = view = new WebView(at);
    WebSettings s = v.getSettings();
    s.setJavaScriptEnabled(true);
    s.setAllowFileAccess(false);
    s.setAllowContentAccess(false);
    s.setMediaPlaybackRequiresUserGesture(false);
    v.addJavascriptInterface(new Object() {
      @JavascriptInterface public void sign(String j) { if (j != null && j.length() < 6_000_000) ui.post(() -> { if (view == v) heard(j); }); }
      @JavascriptInterface public void frame(int ms, String jpg) { Film f = film; if (f != null && jpg != null && jpg.length() < 4_000_000) f.add(ms, jpg); }
    }, "Clock");
    if (near) s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
    v.setWebViewClient(new WebViewClient() {
      @Override public WebResourceResponse shouldInterceptRequest(WebView w, WebResourceRequest r) {
        String n = r.getUrl().getLastPathSegment();
        if (!HOST.equals(r.getUrl().getHost()) || n == null || !n.matches("[A-Za-z0-9_-]+\\.(html|js|wasm|data|tflite|binarypb)")) return none();
        try { return new WebResourceResponse(n.endsWith("html") ? "text/html" : n.endsWith("js") ? "text/javascript" : n.endsWith("wasm") ? "application/wasm" : "application/octet-stream", n.endsWith("html") || n.endsWith("js") ? "utf-8" : null, at.getAssets().open("guard/" + n)); } catch (Exception e) { return none(); }
      }
      @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) { return true; }
      @Override public void onPageFinished(WebView w, String u) { if (w != view || ready) return; ready = true; if (on) { w.evaluateJavascript("start()", null); now(); } }
      @Override public boolean onRenderProcessGone(WebView w, RenderProcessGoneDetail d) { if (w == view) { drop(); ui.postDelayed(this_, 3000); } return true; }
    });
    v.setWebChromeClient(new WebChromeClient() {
      @Override public void onPermissionRequest(PermissionRequest r) {
        if (on && HOST.equals(r.getOrigin().getHost()) && r.getResources().length == 1 && PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r.getResources()[0])) r.grant(r.getResources()); else r.deny();
      }
    });
    v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    root.addView(v, 0, new FrameLayout.LayoutParams(64, 64)); // behind the clock's own page
    v.loadUrl("https://" + HOST + "/index.html");
  }
}
