package home.prayerclock.two;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInstaller;
import android.graphics.Color;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.*;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.File;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** Tablet 2: nothing but the wall switches. The page draws them; this does what the page asks for. */
public class MainActivity extends Activity {
  private static final String TAG = "Tablet2";
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ExecutorService work = Executors.newSingleThreadExecutor();
  private final Net net = new Net();
  private FrameLayout root;
  private WebView web;
  private Store store;
  private Updater updater;
  private Code code;
  private Tv tv;
  private Link link;
  private Listen listen;
  private Hands hands;
  private boolean wantHands, music, askedHands, teaching;
  private long owner; // the PIN was just typed: Settings may be used until then
  private boolean toldPinned, ready, front, checking, resting, typing;
  private int running, tries, calm;
  private float light = -1;
  private long touched = System.currentTimeMillis(), checked, gap = 180_000, restAfter = 60_000;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    setShowWhenLocked(true);
    setTurnScreenOn(true);
    getWindow().getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
    store = new Store(this);
    updater = new Updater(this);
    code = new Code(this);
    tv = new Tv(new Tv.Safe() {
      public String get() { return store.hidden("tv"); }
      public void put(String v) { store.put("_tv", v); }
    }, js -> ui.post(() -> run(js)));
    if (debug()) testing();
    link = new Link(false, new Link.Safe() { public String get() { return store.hidden("link"); } public void put(String v) { store.put("_link", v); } }, new Link.Heard() {
      @Override public void got(JSONObject m) { ui.post(() -> { try { if (m.optString("t").equals("hands")) music(m); else if (m.optString("t").equals("phone")) run("window.Phone2&&Phone2.got(" + m.optJSONObject("m") + ")"); else listen.got(m); } catch (Exception e) { android.util.Log.w(TAG, "from Tablet 1", e); } }); }
      @Override public void sound(byte[] b, double is, double need, boolean v) { }
      @Override public void state(String s, String c) { ui.post(() -> { run("window.Ears&&Ears.two(" + q(s) + "," + q(c) + ")"); listen.linked(s.equals("here")); if (!s.equals("here") && music) { music = false; handsNow(); run("window.Signs2&&Signs2.gone()"); } }); }
    });
    listen = new Listen(this, this::run, link);
    link.start();
    root = new FrameLayout(this);
    hands = new Hands(this, root, j -> { try { hand(new JSONObject(j)); } catch (Exception e) { /* not a sign */ } });
    root.setBackgroundColor(Color.BLACK);
    setContentView(root);
    /* make room for the keyboard */
    root.setOnApplyWindowInsetsListener((v, i) -> { typing = i.isVisible(WindowInsets.Type.ime()); v.setPadding(0, 0, 0, i.getInsets(WindowInsets.Type.ime()).bottom); return i; });
    /* while pinned, the tablet's own bars go away again as soon as someone swipes them in */
    getWindow().getDecorView().setOnApplyWindowInsetsListener((v, i) -> { if (pinned() && !i.isVisible(WindowInsets.Type.ime()) && i.isVisible(WindowInsets.Type.systemBars())) v.post(this::bars); return v.onApplyWindowInsets(i); });
    load();
  }

  private boolean debug() { return (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0; }
  /** Only in the test build: start with given settings and look for updates on the test computer. */
  private void testing() {
    try {
      String set = getIntent().getStringExtra("set"), from = getIntent().getStringExtra("from");
      if (from != null) { Updater.from = from; gap = 15_000; Net.quiet = true; }
      if (getIntent().getStringExtra("pcm") != null) Ear.pretend = new File(getFilesDir(), getIntent().getStringExtra("pcm"));
      if (getIntent().getStringExtra("live") != null) Talk.from = getIntent().getStringExtra("live");
      if (getIntent().getStringExtra("one") != null) Link.fixed = getIntent().getStringExtra("one");
      if (set == null) return;
      JSONObject o = new JSONObject(new String(Base64.getDecoder().decode(set), "UTF-8"));
      for (Iterator<String> i = o.keys(); i.hasNext(); ) { String k = i.next(); store.put(k, o.getString(k)); }
    } catch (Exception e) { android.util.Log.e(TAG, "testing", e); }
  }

  // --- the page ---

  private void load() {
    ready = false;
    if (web != null) { root.removeView(web); web.destroy(); }
    web = new WebView(this);
    web.setBackgroundColor(Color.BLACK);
    web.setOverScrollMode(View.OVER_SCROLL_NEVER);
    web.setVerticalScrollBarEnabled(false);
    web.setHorizontalScrollBarEnabled(false);
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setAllowFileAccess(true);
    s.setTextZoom(100);
    web.setWebViewClient(new WebViewClient() {
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
      @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { root.removeView(v); v.destroy(); if (v == web) { web = null; load(); } return true; }
    });
    web.setWebChromeClient(new WebChromeClient() {
      @Override public boolean onConsoleMessage(ConsoleMessage m) { android.util.Log.i(TAG, m.message() + " " + m.lineNumber()); return true; }
    });
    web.addJavascriptInterface(new Port(), "ClockPort");
    root.addView(web, hands.there() ? 1 : 0, new FrameLayout.LayoutParams(-1, -1));
    try {
      File d = updater.screens();
      running = Integer.parseInt(d.getName());
      web.loadUrl(Uri.fromFile(new File(d, "index.html")).toString());
    } catch (Exception e) { android.util.Log.e(TAG, "screens", e); }
    WebView mine = web;
    ui.postDelayed(() -> { if (mine == web && !ready && front) wrong("no answer"); }, 30000);
  }

  /** New screens that do not start are set aside, and the ones before come back. */
  private void wrong(String why) {
    android.util.Log.e(TAG, "screens " + running + ": " + why);
    if (updater.failed(running)) load();
  }

  private void run(String js) { if (web != null) web.evaluateJavascript(js, null); }
  private static String q(String s) { return JSONObject.quote(s); }
  private void say(String s) { run("window.PAD&&PAD.say&&PAD.say(" + q(s) + ")"); }

  private final class Port {
    @JavascriptInterface public String start() {
      try { return new JSONObject().put("ip", Net.address()).put("saved", store.all()).put("version", updater.appVersion + "." + running).put("pinned", pinned()).put("code", code.set()).put("tv", tv.state()).put("ears", listen.state()).toString(); } catch (Exception e) { return "{\"saved\":{}}"; }
    }
    @JavascriptInterface public void post(String text) {
      try {
        JSONObject m = new JSONObject(text);
        String act = m.getString("act");
        if (act.equals("http")) net.fetch(m, (id, status, body, late) -> { String t = "PAD.reply(" + id + "," + status + ",'" + Base64.getEncoder().encodeToString(body) + "'," + late + ")"; ui.post(() -> run(t)); });
        else if (act.equals("save")) store.put(m.getString("key"), m.getString("value"));
        else ui.post(() -> { try { handle(act, m); } catch (Exception e) { android.util.Log.e(TAG, act, e); } });
      } catch (Exception e) { android.util.Log.e(TAG, "message", e); }
    }
  }

  // --- hands: this tablet's front camera watches too while Tablet 1 has music, and passes on what it sees ---

  private boolean camera() { return checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED; }
  private void handsNow() { if (hands != null) { hands.watch((wantHands && music || teaching) && front && camera()); hands.teach(teaching); } }
  private void music(JSONObject m) {
    boolean was = music;
    music = m.optBoolean("on");
    if (music && !was && wantHands && front && !camera() && !askedHands) { askedHands = true; requestPermissions(new String[] {android.Manifest.permission.CAMERA}, 8); }
    handsNow();
    run("window.Signs2&&Signs2.is(" + m + ")");
  }
  private void hand(JSONObject o) throws Exception {
    String e = o.optString("e");
    if (e.equals("ring") || e.equals("turn") || e.equals("palm") || e.equals("swipe")) { link.send(new JSONObject().put("t", "hand").put("s", o)); if (!e.equals("turn")) { touched = System.currentTimeMillis(); rest(false); } }
    else if (e.equals("learned")) { teaching = false; hands.home(o.getJSONObject("home").toString()); handsNow(); android.util.Log.i(TAG, "hands learned"); }
    else if (!e.equals("lesson") && !e.equals("hold")) android.util.Log.i(TAG, "hands " + o);
    run("window.Signs2&&Signs2.saw(" + o + ")");
  }

  private void handle(String act, JSONObject m) throws Exception {
    switch (act) {
      case "ready": { ready = true; battery = ""; int v = running; work.execute(() -> updater.worked(v)); break; }
      case "broken": if (!ready) wrong(m.optString("msg")); break;
      case "code": code(m); break;
      case "tv": tv.ask(m); break;
      case "ears": ears(m); break;
      case "phoned": link.send(new JSONObject().put("t", "phoned").put("m", m.getJSONObject("m"))); break;
      case "hands":
        wantHands = m.optBoolean("on");
        teaching = m.optBoolean("teach");
        if (m.has("home")) hands.home(m.isNull("home") ? null : m.getJSONObject("home").toString());
        if (teaching) { touched = System.currentTimeMillis() + 150_000; rest(false); }
        if ((wantHands || teaching) && m.optBoolean("ask") && !camera()) requestPermissions(new String[] {android.Manifest.permission.CAMERA}, 8);
        handsNow();
        break;
      case "ownerDone": owner = 0; break;
      case "light": light = m.isNull("v") ? -1 : (float) Math.min(1, Math.max(.05, m.getDouble("v"))); restAfter = m.optLong("rest", 60_000); touched = System.currentTimeMillis(); rest(false); break;
      case "pin":
        if (pinned() && code.set() && !owner()) { run("Lock.ask()"); break; }
        if (!pinned() && !code.set()) { run("Lock.make(true)"); break; }
        pin(!pinned());
        break;
      case "home":
        /* "Appear on top" lets it come back by itself after an update or a restart */
        if (!Settings.canDrawOverlays(this)) { leave(() -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())))); break; }
        RoleManager r = getSystemService(RoleManager.class);
        if (r != null && r.isRoleAvailable(RoleManager.ROLE_HOME) && !r.isRoleHeld(RoleManager.ROLE_HOME)) leave(() -> startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_HOME), 5));
        else leave(() -> startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)));
        break;
      case "tablet": leave(() -> startActivity(new Intent(Settings.ACTION_SETTINGS))); break;
      case "update": update(true); break;
      default:
    }
  }

  private void ears(JSONObject m) throws Exception {
    boolean mic = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    switch (m.optString("do")) {
      case "meet": if (!mic) requestPermissions(new String[] {android.Manifest.permission.RECORD_AUDIO}, 3); link.introduce(); break;
      case "same": link.same(m.optBoolean("yes")); break;
      case "forget": link.forget(); break;
      case "on": listen.on(m.optBoolean("on")); break;
      case "easy": listen.easy(m.optInt("n", 1)); break;
      case "teach": if (!mic && m.optString("step").equals("name")) { requestPermissions(new String[] {android.Manifest.permission.RECORD_AUDIO}, 4); break; } listen.teach(m.optString("step")); break;
      case "newName": listen.forgetName(); break;
      case "setup": link.send(new JSONObject().put("t", "setup").put("id", m.optInt("id")).put("name", m.optString("name")).put("voice", m.optString("voice")).put("said", m.optString("said"))); break;
      case "tap": if (!mic) requestPermissions(new String[] {android.Manifest.permission.RECORD_AUDIO}, 3); else listen.tapped(); break;
      case "sample": listen.sample(m.optString("text")); break;
      case "wake": touched = System.currentTimeMillis(); rest(false); break;
      case "end": listen.end(); break;
      default:
    }
  }
  @Override public void onRequestPermissionsResult(int code, String[] n, int[] r) {
    if (code == 8) { if (!camera()) run("window.Signs2&&Signs2.saw({e:'no',why:'NotAllowedError'})"); handsNow(); return; }
    boolean ok = r.length > 0 && r[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
    listen.tend();
    run("window.Ears&&Ears.may(" + ok + "," + (code == 4) + ")");
    if (ok && code == 4) listen.teach("name");
  }

  // --- pinned: nothing else opens without the owner's PIN ---

  private boolean pinned() { return getSystemService(ActivityManager.class).getLockTaskModeState() != ActivityManager.LOCK_TASK_MODE_NONE; }
  private boolean owner() { return System.currentTimeMillis() < owner; }
  private void pin(boolean on) {
    getSharedPreferences("clock-pin", 0).edit().putBoolean("on", on).commit();
    if (on) startLockTask(); else { owner = 0; stopLockTask(); }
    ui.postDelayed(this::tellPinned, 600);
  }
  private final Runnable watchPin = new Runnable() { @Override public void run() {
    if (!front) return;
    if (pinned() != toldPinned) tellPinned();
    if (pinned() && barsShow()) again_(); else if (tries > 0 && ++calm > 25) tries = calm = 0;
    if (!resting && !typing && restAfter > 0 && System.currentTimeMillis() - touched > restAfter) rest(true);
    ui.postDelayed(this, 1000);
  } };
  /** Another screen of the tablet. While pinned nothing happens, unless the owner's PIN was just typed; it pins itself again on the way back. */
  private void leave(Runnable go) {
    if (!pinned()) { go.run(); return; }
    if (!owner()) return;
    stopLockTask();
    ui.postDelayed(go, 400);
  }
  private void tellPinned() {
    boolean p = pinned();
    if (p != toldPinned) { toldPinned = p; bars(); }
    run("window.PAD&&PAD.pin&&PAD.pin(" + p + "," + code.set() + ")");
  }
  private void code(JSONObject m) {
    String c = m.optString("code"), old = m.optString("old");
    boolean make = m.optBoolean("make"), pin = m.optBoolean("pin");
    work.execute(() -> {
      boolean ok;
      try {
        ok = !make ? code.right(c) : !code.set() || code.right(old);
        if (ok && make) code.keep(c);
      } catch (Exception e) { ok = false; }
      boolean good = ok;
      int wait = code.wait_();
      ui.post(() -> {
        if (good && !make) owner = System.currentTimeMillis() + 5 * 60_000L;
        run("Lock.answer(" + good + "," + wait + ")");
        if (good && make && pin && !pinned()) pin(true); else tellPinned();
      });
    });
  }

  // --- light: the screen uses the most battery, so it rests when nobody touches it ---

  private void rest(boolean on) {
    if (resting != on) { resting = on; run("window.PAD&&PAD.rest&&PAD.rest(" + on + ")"); }
    WindowManager.LayoutParams p = getWindow().getAttributes();
    float own = light >= 0 ? light : Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128) / 255f;
    float to = on ? Math.min(own, .06f) : light >= 0 ? light : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
    if (p.screenBrightness != to) { p.screenBrightness = to; getWindow().setAttributes(p); }
  }

  private String battery = "";
  private final android.content.BroadcastReceiver power = new android.content.BroadcastReceiver() {
    @Override public void onReceive(android.content.Context c, Intent i) {
      int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), of = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
      if (l < 0 || of <= 0) return;
      String b = l * 100 / of + "," + (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0);
      if (!b.equals(battery)) { battery = b; run("window.PAD&&PAD.battery&&PAD.battery(" + b + ")"); }
    }
  };

  // --- updates ---

  private final Runnable every = new Runnable() {
    @Override public void run() { if (!front) return; if (System.currentTimeMillis() - checked > gap) update(false); ui.postDelayed(this, Math.min(gap, 30_000)); }
  };

  private void update(boolean told) {
    if (checking) return;
    checking = true;
    checked = System.currentTimeMillis();
    if (told) say("Looking for an update. This can take a minute.");
    new Thread(() -> {
      String r = updater.check(told);
      ui.post(() -> {
        checking = false;
        if (r.equals("web")) swap(told);
        else if (r.equals("allow")) allow();
        else if (told) say(r.isEmpty() ? "Tablet 2 is up to date." : r.equals("app") ? "Installing the update. The switches will close and open again." : r.equals("waiting") ? "Android is still installing it. Give it a minute." : r);
      });
    }, "update").start();
  }

  /** Android wants one yes before an app may update itself. The update goes on by itself when the owner comes back. */
  private void allow() {
    getSharedPreferences("updates", 0).edit().putLong("allowing", System.currentTimeMillis()).commit();
    android.widget.Toast.makeText(this, "Turn this on for Tablet 2, then go back", android.widget.Toast.LENGTH_LONG).show();
    leave(() -> { try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); } catch (Exception e) { say("In the tablet's Settings, allow Tablet 2 to install unknown apps."); } });
  }
  private void allowed() {
    SharedPreferences p = getSharedPreferences("updates", 0);
    if (!p.contains("allowing") || !getPackageManager().canRequestPackageInstalls()) return;
    boolean soon = System.currentTimeMillis() - p.getLong("allowing", 0) < 10 * 60_000L;
    p.edit().remove("allowing").commit();
    if (soon) ui.postDelayed(() -> update(true), 1500);
  }

  /** New screens are shown when nobody is using the switches. */
  private void swap(boolean now) {
    if (!now && System.currentTimeMillis() - touched < 20_000) { ui.postDelayed(() -> swap(false), 5000); return; }
    load();
  }

  @Override protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    if (i.hasExtra("js") && web != null && debug()) web.evaluateJavascript(i.getStringExtra("js"), r -> android.util.Log.i(TAG, "js " + r));
    if (i.hasExtra("sign") && debug()) try { hand(new JSONObject(i.getStringExtra("sign"))); } catch (Exception e) { android.util.Log.w(TAG, "sign", e); }
    if (!"installed".equals(i.getAction())) return;
    int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, 0);
    if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
      Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
      if (ask != null && !pinned()) startActivity(ask); else updater.over();
    } else {
      updater.over();
      if (st != PackageInstaller.STATUS_SUCCESS) say("Android did not install the update: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
    }
  }

  // --- the screen ---

  @Override protected void onPostResume() {
    super.onPostResume();
    /* pinned before an update or a restart: pin it again */
    if (getSharedPreferences("clock-pin", 0).getBoolean("on", false) && !pinned()) ui.postDelayed(() -> { if (front && !pinned()) try { startLockTask(); } catch (Exception e) { /* not in front */ } }, 1500);
    ui.postDelayed(this::tellPinned, 3000);
  }
  @Override public boolean dispatchTouchEvent(MotionEvent e) { touched = System.currentTimeMillis(); if (resting) rest(false); return super.dispatchTouchEvent(e); }
  @Override public void onWindowFocusChanged(boolean on) { super.onWindowFocusChanged(on); if (on) { tellPinned(); bars(); } }
  private boolean barsShow() {
    WindowInsets i = getWindow().getDecorView().getRootWindowInsets();
    return i != null && !i.isVisible(WindowInsets.Type.ime()) && i.isVisible(WindowInsets.Type.systemBars());
  }
  /** Some tablets keep their buttons after the first request to hide them, and ignore the same request made twice:
      ask to show them first, so that hiding is a change, and take turns with the kind of bar that goes away by itself. */
  @SuppressWarnings("deprecation") private void again_() {
    WindowInsetsController c = getWindow().getInsetsController();
    if (c == null || ++tries != 2 && tries != 6 && tries != 14) return;
    c.setSystemBarsBehavior(tries == 6 ? WindowInsetsController.BEHAVIOR_SHOW_BARS_BY_SWIPE : WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    if (tries != 6) c.show(WindowInsets.Type.navigationBars());
    getWindow().getDecorView().post(() -> c.hide(WindowInsets.Type.systemBars()));
  }
  @SuppressWarnings("deprecation") private void bars() {
    getWindow().setDecorFitsSystemWindows(false);
    WindowInsetsController c = getWindow().getInsetsController();
    if (c != null) { c.setSystemBarsBehavior(pinned() ? WindowInsetsController.BEHAVIOR_SHOW_BARS_BY_SWIPE : WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); c.hide(WindowInsets.Type.systemBars()); }
  }
  @Override protected void onStart() {
    super.onStart(); tv.front(true); listen.front(true);
    front = true; handsNow(); touched = System.currentTimeMillis(); battery = "";
    rest(false);
    registerReceiver(power, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    if (web != null) web.onResume();
    run("window.PAD&&(PAD.ip=" + q(Net.address()) + ",PAD.awake&&PAD.awake())");
    ui.removeCallbacks(every); ui.postDelayed(every, 5000);
    ui.removeCallbacks(watchPin); ui.postDelayed(watchPin, 800);
  }
  @Override protected void onStop() { super.onStop(); tv.front(false); listen.front(false); front = false; handsNow(); try { unregisterReceiver(power); } catch (Exception e) { /* was not on */ } owner = 0; store.flush(); if (web != null) web.onPause(); }
  @Override protected void onResume() { super.onResume(); allowed(); }
  @Override protected void onDestroy() { super.onDestroy(); if (link != null) link.end(); if (hands != null) hands.end(); if (web != null) { web.destroy(); web = null; } }
  @Override @SuppressWarnings("deprecation") public void onBackPressed() { run("window.PAD&&PAD.back&&PAD.back()"); }
}
