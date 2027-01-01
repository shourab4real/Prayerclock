package home.prayerclock;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** The clock fills the tablet. The page draws it; this does what the page asks for and shows the cameras and YouTube over it. */
public class MainActivity extends Activity {
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ExecutorService work = Executors.newSingleThreadExecutor();
  private final Net net = new Net();
  private FrameLayout root, cameras, tube;
  private LinearLayout book;
  private WebView bookWeb;
  private Athan athan;
  private WebView web, tubeWeb;
  private View tubeFull;
  private Store store;
  private Updater updater;
  private Library library;
  private Center center;
  private Eufy eufy;
  private Tv tv;
  private Cars cars;
  private Music music;
  private Tile tile;
  private Speakers speakers;
  private Reader reader;
  private Hands hands;
  private Guard guard;
  private Phone phone;
  private boolean wantHands;
  private Code code;
  private Voice voice;
  private long owner; // the PIN was just typed: the clock's Settings may be used until then
  private boolean toldPinned;
  private final Map<Feed, Picture> pictures = new LinkedHashMap<>();
  private List<Feed> onStage = new ArrayList<>();
  private Feed opened;
  private String camSetup = "";
  private int running;
  private boolean ready, front, night, checking;
  private float light = -1;
  private long touched, checked, gap = 180_000;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    getWindow().setStatusBarColor(Color.BLACK);
    if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
    getWindow().getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
    store = new Store(this);
    updater = new Updater(this);
    eufy = new Eufy(new Eufy.Safe() {
      public String get() { return store.hidden("eufy"); }
      public void put(String v) { store.put("_eufy", v); }
    }, Build.MODEL, String.valueOf(Build.VERSION.SDK_INT));
    Feed.keys = eufy::secret;
    tv = new Tv(new Tv.Safe() {
      public String get() { return store.hidden("tv"); }
      public void put(String v) { store.put("_tv", v); }
    }, js -> ui.post(() -> run(js)));
    cars = new Cars(new Cars.Safe() {
      public String get() { return store.hidden("cars"); }
      public void put(String v) { store.put("_cars", v); }
    }, js -> ui.post(() -> run(js)));
    music = new Music(new Music.Safe() {
      public String get() { return store.hidden("music"); }
      public void put(String v) { store.put("_music", v); }
    }, js -> ui.post(() -> run(js)));
    phone = new Phone(new Phone.Safe() { public String get() { return store.hidden("phone"); } public void put(String v) { store.put("_phone", v); } }, new Phone.Home() {
      public byte[] file(String n) { try { return java.nio.file.Files.readAllBytes(new java.io.File(updater.screens(), n.endsWith(".woff2") ? "fonts/" + n : n).toPath()); } catch (Exception e) { return null; } }
      public void ask(int id, JSONObject m) { ui.post(() -> run("window.Phone&&Phone.ask(" + id + "," + m + ")")); }
    });
    speakers = new Speakers(this, new Speakers.Out() {
      public void run(String js) { ui.post(() -> MainActivity.this.run(js)); }
      public void settings() { bluetooth(); }
    });
    music.listen();
    /* so the other tablet's "the TV is being used" gets through */
    try { android.net.wifi.WifiManager.MulticastLock l = ((android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createMulticastLock("tv"); l.setReferenceCounted(false); l.acquire(); } catch (Exception e) { /* it works without on most */ }
    library = new Library(this);
    center = new Center(new Center.Stage() {
      private final Runnable tick = () -> center.tick();
      public void shown(List<Feed> feeds, Feed opened) { stage(feeds, opened); }
      public void later(long ms) { ui.removeCallbacks(tick); ui.postDelayed(tick, ms); }
    });
    code = new Code(this);
    athan = new Athan(this, this::run, this::mayHear);
    voice = new Voice(this, this::run);
    if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) testing();
    startLink();
    root = new FrameLayout(this);
    root.setBackgroundColor(Color.BLACK);
    cameras = new FrameLayout(this);
    cameras.setBackgroundColor(Color.BLACK);
    cameras.setVisibility(View.GONE);
    cameras.setOnClickListener(v -> center.close());
    root.addView(cameras, full());
    guard = new Guard(this, root, new Tell.Safe() { public String get() { return store.hidden("away"); } public void put(String v) { store.put("_away", v); } }, new Tell.Safe() { public String get() { return store.hidden("tell"); } public void put(String v) { store.put("_tell", v); } }, new Guard.Home() {
      public void state(String j) { run("window.Guard&&Guard.push(" + j + ")"); if (guard != null && (front || !guard.tell.linked())) Stay.keep(MainActivity.this, guard.tell.linked()); }
      public boolean allowed() { return checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED; }
      public void ask() { requestPermissions(new String[] {android.Manifest.permission.CAMERA}, 9); }
      public boolean front() { return front; }
      public void update() { MainActivity.this.update(true, true); }
      public void wake() { MainActivity.this.wake(); }
    });
    hands = new Hands(this, root, j -> run("window.Music&&Music.hand(" + j + ")"));
    reader = new Reader(this, root, (id, list, in, all) -> {
      if (id == null) { if (in && list.length() > 0) music.mineAre(list, all); if (all) run("window.Music&&Music.read(" + list.length() + "," + in + ")"); }
      else if (list.length() > 0 || all) run("window.Music&&Music.songs(" + q(id) + "," + (list.length() > 0 || in ? list : "null") + "," + all + "," + in + ")");
    });
    tile = new Tile(this, root, new Tile.Out() {
      public void run(String js) { if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) MainActivity.this.run(js); else ui.post(() -> MainActivity.this.run(js)); }
      public void list(String id, JSONArray videos) { music.named(id, videos); }
      public void on(boolean playing) { bassNow(); if (voice != null) voice.music(playing); if (playing && !onStage.isEmpty()) still(); }
    });
    setContentView(root);
    /* make room for the keyboard */
    root.setOnApplyWindowInsetsListener((v, i) -> { v.setPadding(0, 0, 0, i.getInsets(WindowInsets.Type.ime()).bottom); return i; });
    /* while pinned, the tablet's own bars go away again as soon as someone swipes them in */
    getWindow().getDecorView().setOnApplyWindowInsetsListener((v, i) -> { if (pinned() && !i.isVisible(WindowInsets.Type.ime()) && i.isVisible(WindowInsets.Type.systemBars())) v.post(this::bars); return v.onApplyWindowInsets(i); });
    load();
  }

  /** Only in the test build: start with given settings and look for updates on the test computer. */
  private void testing() {
    try {
      String set = getIntent().getStringExtra("set"), from = getIntent().getStringExtra("from");
      if (from != null) { Updater.from = from; gap = 15_000; }
      String pcm = getIntent().getStringExtra("pcm");
      if (pcm != null) Ear.pretend = new File(getFilesDir(), pcm);
      if (getIntent().getStringExtra("eufy") != null) { Eufy.TEST = getIntent().getStringExtra("eufy"); Eufy.SERVICE = getIntent().getStringExtra("half"); }
      if (getIntent().getStringExtra("tvfast") != null) Tv.MINUTE = 8_000;
      String fake = getIntent().getStringExtra("cars");
      if (fake != null) { Cars.LOGIN = Cars.TOKEN = Cars.COGNITO = Cars.API = Cars.MFA = Cars.GMIN = Cars.GMAPI = fake; Cars.EVERY = 700; Cars.WAIT = 8000; }
      String mus = getIntent().getStringExtra("music");
      if (mus != null) { Music.AUTH = Music.API = Music.OEMBED = mus; Tile.SCRIPT = mus + "/iframe_api"; Reader.BASE = mus; SIGN = mus + "/signin"; }
      if (getIntent().getStringExtra("tell") != null) { Tell.API = getIntent().getStringExtra("tell"); Guard.LEAVE = 8_000; Guard.WAIT = 40_000; }
      if (getIntent().getStringExtra("mail") != null) { Live.SERVICE = getIntent().getStringExtra("mail"); Guard.near = true; }
      if (getIntent().getStringExtra("brain") != null) Brain.from = getIntent().getStringExtra("brain");
      if (getIntent().getStringExtra("live") != null) Talk.from = getIntent().getStringExtra("live");
      if (set == null) return;
      JSONObject o = new JSONObject(new String(Base64.getDecoder().decode(set), "UTF-8"));
      for (Iterator<String> i = o.keys(); i.hasNext(); ) { String k = i.next(); store.put(k, o.getString(k)); }
    } catch (Exception e) { android.util.Log.e("PrayerClock", "testing", e); }
  }

  private static FrameLayout.LayoutParams full() { return new FrameLayout.LayoutParams(-1, -1); }
  private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

  // --- the battery ---

  private String battery = "";
  private final android.content.BroadcastReceiver power = new android.content.BroadcastReceiver() {
    @Override public void onReceive(android.content.Context c, Intent i) {
      int l = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1), of = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
      if (l < 0 || of <= 0) return;
      String b = l * 100 / of + "," + (i.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0);
      if (!b.equals(battery)) { battery = b; tellBattery(); }
    }
  };
  private void tellBattery() { if (!battery.isEmpty()) run("window.PAD&&PAD.battery&&PAD.battery(" + battery + ")"); }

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
    s.setMediaPlaybackRequiresUserGesture(false);
    s.setTextZoom(100);
    web.setWebViewClient(new WebViewClient() {
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
      @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { root.removeView(v); v.destroy(); if (v == web) { web = null; load(); } return true; }
    });
    web.setWebChromeClient(new WebChromeClient() {
      @Override public boolean onConsoleMessage(ConsoleMessage m) { android.util.Log.i("PrayerClock", m.message() + " " + m.lineNumber()); return true; }
    });
    web.addJavascriptInterface(new Port(), "ClockPort");
    root.addView(web, (reader != null && reader.there() ? 1 : 0) + (hands != null && hands.there() ? 1 : 0) + (guard != null && guard.there() ? 1 : 0), full());
    if (tile != null) tile.over(web);
    try {
      File d = updater.screens();
      running = Integer.parseInt(d.getName());
      web.loadUrl(Uri.fromFile(new File(d, "index.html")).toString());
    } catch (Exception e) { android.util.Log.e("PrayerClock", "screens", e); }
    WebView mine = web;
    ui.postDelayed(() -> { if (mine == web && !ready && front) wrong("no answer"); }, 30000);
  }

  /** New screens that do not start are set aside, and the ones before come back. */
  private void wrong(String why) {
    android.util.Log.e("PrayerClock", "screens " + running + ": " + why);
    if (updater.failed(running)) load();
  }

  private void run(String js) { if (web != null) web.evaluateJavascript(js, null); }
  private static String q(String s) { return JSONObject.quote(s); }
  private void say(String s) { run("window.PAD&&PAD.say&&PAD.say(" + q(s) + ")"); }

  private final class Port {
    @JavascriptInterface public String start() {
      try { return new JSONObject().put("ip", Net.address()).put("saved", store.all()).put("version", updater.appVersion + "." + running).put("pinned", pinned()).put("code", code.set()).put("tv", tv.state()).put("cars", cars.state()).put("music", music.state()).put("mute", voice.muted()).put("taught", voice.taught()).put("mine", voice.knows()).put("only", voice.only()).put("easy", voice.easy()).put("live", voice.live()).put("two", link.state()).put("brain", !store.hidden("brain").isEmpty()).put("mic", checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED).toString(); } catch (Exception e) { return "{\"saved\":{}}"; }
    }
    @JavascriptInterface public void post(String text) {
      try {
        JSONObject m = new JSONObject(text);
        String act = m.getString("act");
        if (act.equals("http")) net.fetch(m, (id, status, body, late) -> { String t = "PAD.reply(" + id + "," + status + ",'" + Base64.getEncoder().encodeToString(body) + "'," + late + ")"; ui.post(() -> run(t)); });
        else if (act.equals("save")) store.put(m.getString("key"), m.getString("value"));
        else ui.post(() -> { try { handle(act, m); } catch (Exception e) { android.util.Log.e("PrayerClock", act, e); } });
      } catch (Exception e) { android.util.Log.e("PrayerClock", "message", e); }
    }
  }

  private final ExecutorService thoughts = Executors.newFixedThreadPool(2);
  /** A key is kept only after it has worked once. */
  private void brain(String key) {
    if (!Brain.looksRight(key)) { run("Voice.brain(null,'shape')"); return; }
    run("Voice.brain(null,'trying')");
    thoughts.execute(() -> {
      JSONObject r;
      try { r = Brain.ask(key, new JSONObject("{\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":\"Say hi.\"}]}],\"generationConfig\":{\"maxOutputTokens\":20}}")); } catch (Exception e) { r = new JSONObject(); }
      boolean ok = r.has("text") || r.optString("err").equals("busy");
      String why = ok ? "" : r.optString("err", "no");
      ui.post(() -> { if (ok) { store.put("_brain", key); voice.liveKey(key); } run("Voice.brain(" + (ok ? "true" : "null") + "," + q(why) + ")"); });
    });
  }

  // --- Tablet 2 ---

  private Link link;
  private void startLink() {
    link = new Link(true, new Link.Safe() { public String get() { return store.hidden("link"); } public void put(String v) { store.put("_link", v); } }, new Link.Heard() {
      @Override public void got(JSONObject m) { ui.post(() -> { try { fromTwo(m); } catch (Exception e) { android.util.Log.w("PrayerClock", "from Tablet 2", e); } }); }
      @Override public void sound(byte[] b, double is, double need, boolean v) { voice.farSound(b, is, need, v); }
      @Override public void state(String s, String code) { ui.post(() -> { run("PAD.two=" + q(s) + ";window.Voice&&Voice.two&&Voice.two(" + q(s) + "," + q(code) + ")"); if (s.equals("here")) voice.lendName(); if (s.equals("away")) voice.farGone(); voice.music(tile.playing()); run("window.Music&&Music.hand({e:'" + (s.equals("here") ? "hello" : "gone") + "'},2)"); }); }
    });
    voice.link(link);
    link.start();
    phone.start();
  }
  /** What the page asks about Tablet 2, and its answers for it. */
  private void link(JSONObject m) throws Exception {
    switch (m.optString("do")) {
      case "meet": link.introduce(); break;
      case "same": link.same(m.optBoolean("yes")); break;
      case "forget": link.forget(); break;
      case "phone": link.send(new JSONObject().put("t", "phone").put("m", m.getJSONObject("m"))); break;
      case "setup": link.send(voice.lend().put("t", "setup").put("id", m.optInt("id")).put("setup", m.getJSONObject("setup"))); break;
      case "did": link.send(new JSONObject().put("t", "did").put("id", m.optString("id")).put("result", m.optString("result"))); break;
      default:
    }
  }
  /** Only these few things may be asked from there. */
  private void fromTwo(JSONObject m) throws Exception {
    switch (m.optString("t")) {
      case "wake": voice.farWake(m.optBoolean("noisy")); break;
      case "setup": run("Voice.lend(" + m.optInt("id") + "," + q(m.optString("name")) + "," + q(m.optString("voice")) + "," + q(m.optString("said")) + ")"); break;
      case "do": run("Voice.lendDo(" + q(m.optString("id")) + "," + m.optJSONObject("args") + ")"); break;
      case "name": voice.lendName(); break;
      case "phoned": run("window.Phone&&Phone.two(" + m.optJSONObject("m") + ")"); break;
      case "hand": {
        JSONObject s = m.getJSONObject("s");
        String e = s.optString("e");
        if (e.equals("ring") || e.equals("turn") && Math.abs(s.optDouble("by", 9)) < 1 || e.equals("palm") || e.equals("swipe")) run("window.Music&&Music.hand(" + s + ",2)");
        break;
      }
      default:
    }
  }

  private void handle(String act, JSONObject m) throws Exception {
    switch (act) {
      case "ready": { ready = true; guard.state(); tellVersion(); voice.liveKey(store.hidden("brain")); pushCameras(); tellBattery(); int v = running; work.execute(() -> updater.worked(v)); if (goOn) { goOn = false; ui.postDelayed(() -> { if (ringing == null) tile.go(true); }, 1500); } break; }
      case "broken": if (!ready) wrong(m.optString("msg")); break;
      case "youtube":
        tube(true);
        if (m.has("q") && tubeWeb != null) tubeWeb.loadUrl("https://m.youtube.com/results?search_query=" + Uri.encode(m.getString("q")));
        break;
      case "listen":
        hints = m.optJSONArray("hints");
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) voice.listen(hints); else ask(android.Manifest.permission.RECORD_AUDIO, 3);
        break;
      case "waitName":
        waits = m.optBoolean("on");
        names = m.optJSONArray("names");
        if (waits && m.optBoolean("ask") && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) { ask(android.Manifest.permission.RECORD_AUDIO, 4); break; }
        voice.wait_(waits, names, m.optBoolean("ask"));
        mayHear();
        break;
      case "tv": tv.ask(m); break;
      case "car": car(m); break;
      case "music": music(m); break;
      case "think": {
        int id = m.getInt("id");
        JSONObject body = m.getJSONObject("body");
        String key = store.hidden("brain");
        if (!key.isEmpty()) thoughts.execute(() -> { JSONObject r = Brain.ask(key, body, t -> ui.post(() -> run("Voice.bit(" + id + "," + q(t) + ")"))); ui.post(() -> run("Voice.thought(" + id + "," + r + ")")); });
        break;
      }
      case "warm": { String key = store.hidden("brain"); if (!key.isEmpty()) thoughts.execute(() -> Brain.warm(key)); break; }
      case "only": voice.only(m.optBoolean("on")); break;
      case "easy": voice.easy(m.optInt("n", 1)); break;
      case "claps": voice.claps(m.optBoolean("on")); break;
      case "lookup": { int id = m.getInt("id"); String key = store.hidden("brain"), s = m.getString("q"), how = m.optString("how"); thoughts.execute(() -> { JSONObject r = Brain.look(key, s, how); ui.post(() -> run("Voice.looked(" + id + "," + r + ")")); }); break; }
      case "live": voice.talk(m.getJSONObject("setup"), m.optBoolean("tapped"), m.optBoolean("far")); break;
      case "link": link(m); break;
      case "liveOn": voice.live(m.optBoolean("on")); break;
      case "liveDone": voice.talkDone(m.optString("id"), m.optString("name"), m.optString("result")); break;
      case "liveSample": voice.sample(m.optString("voice"), m.optString("text")); break;
      case "enough": voice.enough(); break;
      case "brainKey": brain(m.optString("key").trim()); break;
      case "brainPaste": {
        android.content.ClipData d = getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
        brain(d == null || d.getItemCount() == 0 ? "" : String.valueOf(d.getItemAt(0).coerceToText(this)).trim());
        break;
      }
      case "brainOff": store.put("_brain", ""); voice.liveKey(""); run("Voice.brain(false,'')"); break;
      case "brainGet":
        if (pinned() && !owner()) { say("Unpin the clock first, then tap it again."); break; }
        leave(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))); } catch (Exception e) { say("This tablet has no web browser."); } });
        break;
      case "more": voice.more(m.optJSONArray("list")); break;
      case "speak": voice.say(m.getString("text")); break;
      case "hush": voice.hush(); break;
      case "teach": voice.teach(m.optString("step")); break;
      case "unlearn": voice.unlearn(); break;
      case "mute": voice.mute(m.optBoolean("on")); break;
      case "voice": voice.use(m.optString("name")); break;
      case "sayings": voice.ready(m.optJSONArray("list")); break;
      case "volume": {
        android.media.AudioManager s = getSystemService(android.media.AudioManager.class);
        int top = s.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC), v = m.has("v") ? (int) Math.round(top * m.getDouble("v")) : s.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) + (int) Math.round(top * m.optDouble("by", .15));
        s.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, Math.max(0, Math.min(top, v)), 0);
        break;
      }
      case "alarmAt": Wake.at(this, m.getLong("at")); break;
      case "ring": ring(m.optString("time"), m.optString("label")); break;
      case "athan": call(m); break;
      case "athanTry": if (ringing == null) { voice.hush(); athan.listen(m); } break;
      case "athanStop": if (ringing == null) athan.stop(); break;
      case "athanGet": athan.get(m.optJSONArray("list")); break;
      case "quran": book(true); break;
      case "face": leave(() -> {
        Intent i = Build.VERSION.SDK_INT >= 33 ? new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES) : new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(i.setType("image/*"), 6); } catch (Exception e) { say("This tablet has no picture chooser."); }
      }); break;
      case "code": code(m); break;
      case "ownerDone": owner = 0; break;
      case "bright":
        if (m.has("v")) { light = (float) Math.min(1, Math.max(.02, m.getDouble("v"))); dim(); } else run("Watch.bright(" + (light >= 0 ? light : Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128) / 255f) + ")");
        break;
      case "night": night = m.optBoolean("on"); center.night(night); dim(); break;
      case "cams": setCameras(m); break;
      case "camFind": new Thread(() -> { String t = "Cams.found(" + new JSONArray(Net.cameras()) + ")"; ui.post(() -> run(t)); }, "find").start(); break;
      case "eufyIn": { String a = m.getString("mail"), b = m.getString("pass"); eufy(() -> eufy.signIn(a, b, Locale.getDefault().getCountry())); break; }
      case "eufyCode": { String a = m.getString("code"); eufy(() -> eufy.code(a)); break; }
      case "eufyPic": { String a = m.getString("letters"); eufy(() -> eufy.letters(a)); break; }
      case "eufyOut": eufyWork.execute(eufy::out); break;
      case "camOpen": center.open(m.getInt("i")); break;
      case "homeSet": run("Home.done(" + m.getInt("id") + ",'Apple Home does not work on this tablet.')"); break;
      case "cal": calendar(); break;
      case "calAsk": ask(Library.CALENDAR, 1); break;
      case "photo": photo(m.optInt("w", 2000)); break;
      case "photoAsk": ask(Library.PHOTOS, 2); break;
      case "open": open(m); break;
      case "settings": leave(() -> startActivity(m.optBoolean("all") ? new Intent(Settings.ACTION_SETTINGS) : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))); break;
      case "pin": {
        if (pinned() && code.set() && !owner()) { run("Lock.ask()"); break; }
        if (!pinned() && !code.set()) { run("Lock.make(true)"); break; }
        pin(!pinned());
        break;
      }
      case "home":
        /* "Appear on top" lets the clock come back by itself after an update or a restart */
        if (!Settings.canDrawOverlays(this)) { leave(() -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())))); break; }
        RoleManager r = getSystemService(RoleManager.class);
        if (r != null && r.isRoleAvailable(RoleManager.ROLE_HOME) && !r.isRoleHeld(RoleManager.ROLE_HOME)) leave(() -> startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_HOME), 5));
        else leave(() -> startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)));
        break;
      case "phoned": phone.did(m.optInt("id"), m.optString("a")); break;
      case "phone":
        if (m.optString("do").equals("new")) phone.forget();
        run("window.Phone&&Phone.show(" + q(phone.address()) + ")");
        break;
      case "guard":
        switch (m.optString("do")) {
          case "on": guard.set(true); break;
          case "off": guard.set(false); break;
          case "test": guard.test(); break;
          case "token": guard.tell.token(m.optString("v")); break;
          case "forget": guard.forget(); break;
          case "key": work.execute(() -> { String k; try { k = guard.tell.open(); } catch (Exception e) { k = ""; } String v = k; ui.post(() -> run("window.Guard&&Guard.key(" + q(v) + ")")); }); break;
          default:
        }
        break;
      case "uncover": uncover(); if (!onStage.isEmpty()) center.close(); break;
      case "update": update(true); break;
      default:
    }
  }

  private boolean pinned() { return getSystemService(ActivityManager.class).getLockTaskModeState() != ActivityManager.LOCK_TASK_MODE_NONE; }

  // --- an alarm rings over everything, with the tablet's own alarm sound ---

  private FrameLayout ringing;
  private android.media.MediaPlayer bell;
  private final Runnable tired = () -> rung(false);
  private boolean calling; // the Athan, not an alarm
  private void cover(String label, String time, String more, String later) {
    voice.hush();
    ringing = new FrameLayout(this);
    ringing.setBackgroundColor(0xff1a0b04);
    ringing.setClickable(true);
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    l.setGravity(Gravity.CENTER);
    List<TextView> all = new ArrayList<>();
    for (String w : new String[] {label, time, more}) if (w != null) { TextView t = text(w, w == time ? 110 : w == more ? 26 : more == null ? 34 : 56); t.setBackground(null); if (w == more) { t.setTextColor(0xffe0944a); t.setGravity(Gravity.CENTER); } all.add(t); }
    TextView stop = text("Stop", 44);
    stop.setPadding(dp(110), dp(26), dp(110), dp(26));
    ((GradientDrawable) stop.getBackground()).setColor(0xffff9a2e);
    ((GradientDrawable) stop.getBackground()).setCornerRadius(dp(60));
    stop.setTextColor(0xff2a0f04);
    stop.setOnClickListener(v -> rung(false));
    all.add(stop);
    if (later != null) {
      TextView t = text(later, 30);
      t.setPadding(dp(60), dp(20), dp(60), dp(20));
      ((GradientDrawable) t.getBackground()).setColor(0xff4a2411);
      ((GradientDrawable) t.getBackground()).setCornerRadius(dp(50));
      t.setOnClickListener(v -> rung(true));
      all.add(t);
    }
    for (TextView x : all) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.bottomMargin = dp(22); x.setMaxLines(x.getText().toString().equals(more) ? 2 : 1); l.addView(x, p); }
    ringing.addView(l, full());
    root.addView(ringing, full());
    ringing.setElevation(dp(20));
    mayHear();
    still();
    if (tubeWeb != null) tubeWeb.evaluateJavascript("(function(){var v=document.querySelector('video');if(v&&!v.paused){window.__athan=v;v.pause()}})()", null);
    if (bookWeb != null) bookWeb.evaluateJavascript("document.querySelectorAll('audio,video').forEach(function(a){a.pause()})", null);
    dim();
  }

  /** A prayer time: its name over everything and the call to prayer. */
  private void call(JSONObject m) {
    if (ringing != null) return;
    athan.stop();
    calling = true;
    cover(m.optString("label"), m.optString("time"), m.optString("more"), null);
    athan.call(m, () -> { if (calling && ringing != null) rung(false); });
  }

  private void ring(String time, String label) {
    if (ringing != null) return;
    athan.stop();
    calling = false;
    cover(label, time, null, "Snooze 10 min");
    try {
      android.media.AudioManager s = getSystemService(android.media.AudioManager.class);
      int top = s.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM), least = Math.round(top * .5f);
      if (s.getStreamVolume(android.media.AudioManager.STREAM_ALARM) < least) s.setStreamVolume(android.media.AudioManager.STREAM_ALARM, least, 0);
      Uri u = android.media.RingtoneManager.getActualDefaultRingtoneUri(this, android.media.RingtoneManager.TYPE_ALARM);
      if (u == null) u = android.media.RingtoneManager.getValidRingtoneUri(this);
      bell = new android.media.MediaPlayer();
      bell.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build());
      bell.setDataSource(this, u);
      bell.setLooping(true);
      bell.prepare();
      bell.start();
    } catch (Exception e) { android.util.Log.w("PrayerClock", "bell", e); beep(); }
    ui.postDelayed(tired, 10 * 60_000L);
  }
  /** When the tablet has no alarm sound. */
  private void beep() {
    if (ringing == null) return;
    try { android.media.ToneGenerator g = new android.media.ToneGenerator(android.media.AudioManager.STREAM_ALARM, 100); g.startTone(android.media.ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 900); ui.postDelayed(g::release, 1000); } catch (Exception e) { /* silent tablet */ }
    ui.postDelayed(this::beep, 1500);
  }
  private void rung(boolean snooze) {
    if (ringing == null) return;
    ui.removeCallbacks(tired);
    root.removeView(ringing);
    ringing = null;
    if (bell != null) { bell.release(); bell = null; }
    boolean was = calling;
    calling = false;
    if (was) athan.stop();
    mayHear();
    dim();
    still();
    /* a video that the Athan stopped goes on */
    if (was && tubeWeb != null && onStage.isEmpty()) tubeWeb.evaluateJavascript("window.__athan&&(__athan.play(),__athan=null)", null);
    run(was ? "window.Athan&&Athan.ended()" : "Alarms.stopped(" + snooze + ")");
  }

  /** The picture chosen for the assistant: a small square copy, kept with the clock's other settings. */
  @Override protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (code != 6 || result != RESULT_OK || data == null || data.getData() == null) return;
    Uri u = data.getData();
    work.execute(() -> {
      try {
        Bitmap b = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(getContentResolver(), u), (d, info, s) -> {
          int w = info.getSize().getWidth(), h = info.getSize().getHeight();
          float z = Math.min(1, 440f / Math.min(w, h));
          d.setTargetSize(Math.max(1, Math.round(w * z)), Math.max(1, Math.round(h * z)));
          d.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
        });
        int n = Math.min(b.getWidth(), b.getHeight());
        /* a little above the middle, where faces are */
        Bitmap c = Bitmap.createBitmap(b, (b.getWidth() - n) / 2, (b.getHeight() - n) / 3, n, n);
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        c.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, o);
        String t = "Voice.face('data:image/webp;base64," + Base64.getEncoder().encodeToString(o.toByteArray()) + "')";
        ui.post(() -> run(t));
      } catch (Exception e) { android.util.Log.w("PrayerClock", "face", e); ui.post(() -> say("That picture could not be opened. Try another one.")); }
    });
  }

  private JSONArray hints, names;
  private boolean waits;
  /** It waits for its name only while the clock is showing: not behind YouTube, whose sound it would hear, and not during an alarm. */
  private void mayHear() { voice.may(front && tube == null && book == null && ringing == null && !athan.on()); }
  private boolean owner() { return System.currentTimeMillis() < owner; }
  private void pin(boolean on) {
    getSharedPreferences("clock-pin", 0).edit().putBoolean("on", on).commit();
    if (on) startLockTask(); else { owner = 0; stopLockTask(); }
    ui.postDelayed(this::tellPinned, 600);
  }
  /** Another screen of the tablet. While pinned nothing happens, unless the owner's PIN was just typed; the clock pins itself again on the way back. */
  private final Runnable watchPin = new Runnable() { @Override public void run() { if (!front) return; if (pinned() != toldPinned) tellPinned(); if (pinned() && barsShow()) again_(); else if (tries > 0 && ++calm > 25) tries = calm = 0; ui.postDelayed(this, 800); } };
  private void leave(Runnable go) {
    if (!pinned()) { go.run(); return; }
    if (!owner()) return;
    stopLockTask();
    ui.postDelayed(go, 400);
  }
  /** The page hides everything that leads out of the clock while it is pinned. */
  private void tellPinned() {
    boolean p = pinned();
    if (p != toldPinned) { toldPinned = p; bars(); if (opened != null) center.close(); }
    run("window.PAD&&PAD.pin&&PAD.pin(" + p + "," + code.set() + ")");
  }
  /** The cars. The page cannot ask for "unlock" here: that goes only together with the owner's PIN, which this app checks itself. */
  private void car(JSONObject m) throws Exception {
    String c = m.optString("car"), what = m.optString("do");
    switch (what) {
      case "lock": case "start": case "stop": cars.go(c, what); break;
      case "look": cars.look(); break;
      case "out": cars.out(c); break;
      case "dodge": if (code.set()) cars.dodgeIn(m.getString("mail"), m.getString("pass"), m.getString("pin")); break;
      case "gm": if (code.set()) garage(true); break;
      default:
    }
  }
  private void unlock(String c, String pin) {
    work.execute(() -> {
      boolean ok = code.set() && code.right(pin);
      int wait = code.wait_();
      ui.post(() -> { run("Lock.answer(" + ok + "," + wait + ")"); if (ok) for (String x : c.split(",")) if (Cars.known(x)) cars.go(x, "unlock"); });
    });
  }

  // --- music from the owner's YouTube playlists ---

  private boolean wantBars;
  private void music(JSONObject m) throws Exception {
    switch (m.optString("do")) {
      case "place": {
        double z = web.getWidth() / m.getDouble("of");
        tile.place((int) Math.round(m.getDouble("x") * z), (int) Math.round(m.getDouble("y") * z), (int) Math.ceil(m.getDouble("w") * z), (int) Math.ceil(m.getDouble("h") * z));
        break;
      }
      case "play": uncover(); if (m.has("list")) tile.playList(m.getString("list")); else tile.play(m.getString("v"), m.optInt("at")); break;
      case "go": if (m.optBoolean("on")) uncover(); tile.go(m.optBoolean("on")); break;
      case "seek": tile.seek(m.optInt("t")); break;
      case "loud": tile.loud(Math.max(0, Math.min(100, m.optInt("v", 100)))); break;
      case "close": tile.close(); break;
      case "bars": wantBars = m.optBoolean("on"); bassNow(); break;
      case "look": music.look(); break;
      case "songs": if (music.knows(m.getString("id"))) music.open(m.getString("id")); else if (Music.number(m.getString("id"))) reader.read(m.getString("id")); break;
      case "forget": music.forget(m.getString("id")); break;
      case "sign": signIn(); break;
      case "mine": reader.read(null); break;
      case "login": music.login(); break;
      case "door": if (m.optBoolean("on")) music.openDoor(); else music.closeDoor(); break;
      case "out": music.out(); break;
      case "speakers": if (m.optBoolean("ask") && !speakers.may()) requestPermissions(Speakers.needs(), 7); else speakers.show(); break;
      case "again": speakers.again(); break;
      case "volume": {
        android.media.AudioManager s = getSystemService(android.media.AudioManager.class);
        run("window.Music&&Music.volume(" + s.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) / (float) Math.max(1, s.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)) + ")");
        break;
      }
      case "two": link.send(new JSONObject().put("t", "hands").put("on", m.optBoolean("on")).put("v", m.optDouble("v")).put("up", m.optBoolean("up")).put("p", m.optBoolean("p"))); break;
      case "hands":
        wantHands = m.optBoolean("on");
        if (wantHands && m.optBoolean("ask") && checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(new String[] {android.Manifest.permission.CAMERA}, 8);
        handsNow();
        break;
      case "wake": speakers.wake(); break;
      case "rest": speakers.rest(); break;
      case "find": speakers.find(); break;
      case "quiet": speakers.quiet(); break;
      case "connect": speakers.connect(m.getString("id")); break;
      case "bluetooth": bluetooth(); break;
      default:
    }
  }
  /** The front camera is on only while there is music, the clock is in front, and the owner has said yes. */
  private void handsNow() { if (hands != null) hands.watch(wantHands && front && tile.there() && ringing == null && checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED); }
  private void uncover() { tube(false); book(false); }
  private void bassNow() { tile.bars(wantBars && front && tile.playing() && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED); }
  private void bluetooth() {
    if (pinned() && !owner()) { say("Unpin the clock first, then tap it again."); return; }
    leave(() -> { try { startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); } catch (Exception e) { say("This tablet has no Bluetooth list."); } });
  }
  /** The music waits while something covers its little window. After an alarm or YouTube it stays off. */
  private void still() {
    if (tile == null) return;
    boolean over = ringing != null || tube != null || book != null || garage != null || !front, cam = !onStage.isEmpty();
    boolean beside = cam && !over && tile.there() && (tile.playing() || tile.aside());
    boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(dp(200), dp(200), wide ? Gravity.TOP | Gravity.END : Gravity.BOTTOM | Gravity.END);
    at.setMargins(dp(8), dp(8), dp(8), dp(8));
    tile.aside(beside, at);
    cameras.setPadding(0, 0, beside && wide ? dp(216) : 0, beside && !wide ? dp(216) : 0);
    handsNow();
    tile.hold(over || cam && !beside, !(ringing != null && !calling) && tube == null && book == null);
  }

  // --- Chevrolet's own sign-in page, inside the clock ---

  private LinearLayout garage;
  private WebView garageWeb;
  private void garage(boolean on) {
    if (on == (garage != null)) return;
    if (!on) {
      root.removeView(garage);
      garageWeb.destroy();
      garage = null; garageWeb = null;
      return;
    }
    String at;
    try { at = cars.gmPage(); } catch (Exception e) { return; }
    TextView where = text("Chevrolet", 16);
    where.setBackground(null);
    garageWeb = new WebView(this);
    garageWeb.getSettings().setJavaScriptEnabled(true);
    garageWeb.getSettings().setDomStorageEnabled(true);
    garageWeb.getSettings().setAllowFileAccess(false);
    garageWeb.setWebViewClient(new WebViewClient() {
      private boolean back(Uri u) {
        if (!Cars.gmBack(String.valueOf(u))) return false;
        String q = u.getEncodedQuery() == null ? u.getEncodedFragment() : u.getEncodedQuery();
        Uri p = Uri.parse("https://x/?" + q);
        cars.gmIn(p.getQueryParameter("code"), p.getQueryParameter("state"));
        ui.post(() -> garage(false));
        return true;
      }
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return back(r.getUrl()) || r.isForMainFrame() && !Cars.gmMay(r.getUrl().getScheme(), r.getUrl().getHost()); }
      @Override public void onPageStarted(WebView v, String u, Bitmap b) { if (!back(Uri.parse(u))) where.setText(Uri.parse(u).getHost()); }
      @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { if (v == garageWeb) garage(false); return true; }
    });
    garage = new LinearLayout(this);
    garage.setOrientation(LinearLayout.VERTICAL);
    garage.setBackgroundColor(0xff1a0b04);
    LinearLayout top = new LinearLayout(this);
    top.setPadding(dp(14), dp(7), dp(14), dp(7));
    TextView x = text("\u2039  Cancel", 18);
    x.setOnClickListener(v -> garage(false));
    top.addView(x);
    top.addView(where);
    garage.addView(top, new LinearLayout.LayoutParams(-1, -2));
    garage.addView(garageWeb, new LinearLayout.LayoutParams(-1, 0, 1));
    root.addView(garage, full());
    garageWeb.loadUrl(at);
  }

  private void code(JSONObject m) {
    if (m.has("car")) { unlock(m.optString("car"), m.optString("code")); return; }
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

  // --- light: full by day, almost dark at night, brighter again while a camera is on the screen ---

  private void dim() {
    WindowManager.LayoutParams p = getWindow().getAttributes();
    boolean cam = !onStage.isEmpty();
    p.screenBrightness = ringing != null ? Math.max(.6f, light) : night ? cam ? Math.max(.35f, light) : .01f : light >= 0 ? light : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
    getWindow().setAttributes(p);
  }

  // --- calendar, photos, other apps ---

  private void ask(String permission, int code) {
    getSharedPreferences("asked", 0).edit().putBoolean(permission, true).apply();
    requestPermissions(new String[] {permission}, code);
  }
  @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
    if (code == 9) guard.now();
    else if (code == 8) { boolean yes = checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED; if (!yes) run("window.Music&&Music.hand({e:'no',why:'NotAllowedError'})"); handsNow(); }
    else if (code == 7) { speakers.show(); speakers.again(); }
    else if (code == 4) { if (r.length > 0 && r[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) { run("PAD.mic=true"); voice.wait_(waits, names, true); mayHear(); } else run("Voice.trouble('may')"); }
    else if (code == 3) { if (r.length > 0 && r[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) run("Voice.allowed()"); else run("Voice.trouble('may')"); }
    else if (code == 1) calendar(); else photo(getResources().getDisplayMetrics().widthPixels); }

  private void calendar() {
    String may = library.may(Library.CALENDAR);
    if (!may.equals("ok")) { run("Faces.cal('" + may + "',[])"); return; }
    work.execute(() -> { try { String t = "Faces.cal('ok'," + library.events() + ")"; ui.post(() -> run(t)); } catch (Exception e) { android.util.Log.w("PrayerClock", "calendar", e); } });
  }
  private void photo(int w) {
    String may = library.may(Library.PHOTOS);
    if (!may.equals("ok")) { run("Faces.photo('" + may + "','')"); return; }
    work.execute(() -> { try { String p = library.photo(w), t = p == null ? "Faces.photo('none','')" : "Faces.photo('ok','" + p + "')"; ui.post(() -> run(t)); } catch (Exception e) { android.util.Log.w("PrayerClock", "photo", e); } });
  }

  private void open(JSONObject m) {
    String name = m.optString("name").toLowerCase(Locale.ROOT);
    JSONArray apps = m.optJSONArray("apps");
    Intent go = null;
    for (int i = 0; apps != null && i < apps.length() && go == null; i++) go = getPackageManager().getLaunchIntentForPackage(apps.optString(i));
    if (go == null) for (ResolveInfo r : getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0))
      if (String.valueOf(r.loadLabel(getPackageManager())).toLowerCase(Locale.ROOT).contains(name)) { go = getPackageManager().getLaunchIntentForPackage(r.activityInfo.packageName); break; }
    if (go == null) go = new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?c=apps&q=" + Uri.encode(name)));
    center.close();
    if (pinned()) return;
    try { startActivity(go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { say(m.optString("name") + " is not on this tablet."); }
  }

  // --- cameras ---

  private interface Ask { JSONObject go() throws Exception; }
  private final java.util.concurrent.ExecutorService eufyWork = java.util.concurrent.Executors.newSingleThreadExecutor();
  /** One step of the eufy sign-in; the page hears how it went, and which cameras there are. */
  private void eufy(Ask a) {
    eufyWork.execute(() -> {
      JSONObject r;
      try {
        r = a.go();
        if (r.optString("step").equals("ok")) { JSONArray l = new JSONArray(); for (Box.Cam c : eufy.cams()) l.put(new JSONObject().put("sn", c.sn).put("name", c.name)); r.put("cams", l); }
      } catch (Exception e) {
        r = new JSONObject();
        String w = e instanceof Eufy.Refused ? e.getMessage() : e instanceof java.io.IOException ? "Could not reach eufy. Check the tablet's internet connection." : "Something went wrong: " + e;
        try { r.put("step", "no").put("msg", w); } catch (Exception x) { /* not possible */ }
      }
      String t = "window.Cams&&Cams.step(" + r + ")";
      ui.post(() -> run(t));
    });
  }

  private void setCameras(JSONObject m) throws Exception {
    String setup = m.optJSONArray("list") + m.optString("user") + "\n" + m.optString("pass"), pop = m.optString("pop", "always");
    if (setup.equals(camSetup)) { center.pop(pop); return; }
    camSetup = setup;
    List<Feed> list = new ArrayList<>();
    JSONArray l = m.getJSONArray("list");
    Feed.Watcher w = new Feed.Watcher() {
      public void look(Feed f, Feed.Look k) { ui.post(() -> { if (!center.feeds.contains(f)) return; if (f.timeUp && opened == f) center.close(); center.changed(f); pushCameras(); }); }
      public void remember(Feed f, boolean always) { getSharedPreferences("cameras", 0).edit().putBoolean(f.url, always).apply(); }
    };
    for (int i = 0; i < l.length(); i++) {
      String u = l.getJSONObject(i).getString("url");
      if (Center.home(u)) list.add(new Feed(i, l.getJSONObject(i).optString("name", "Camera"), u, l.getJSONObject(i).optString("user", m.optString("user")), l.getJSONObject(i).optString("pass", m.optString("pass")), getSharedPreferences("cameras", 0).getBoolean(u, false), w));
      String eye = l.getJSONObject(i).optString("eye");
      if (!eye.isEmpty()) for (Box.Cam c : eufy.cams()) if (c.sn.equals(eye) && Center.home(u)) { c.lan = Uri.parse(u).getHost(); list.get(list.size() - 1).eye = c; }
    }
    center.set(list, pop);
    if (front) center.run(true);
    pushCameras();
  }

  private void pushCameras() {
    try {
      JSONArray a = new JSONArray();
      for (Feed f : center.feeds) a.put(new JSONObject().put("id", f.id).put("look", f.look.name()));
      run("window.Cams&&Cams.push(" + a + ")");
    } catch (Exception e) { /* not possible */ }
  }

  /** The picture, or pictures when two cameras see something together, over the whole screen. */
  private void stage(List<Feed> want, Feed open) {
    for (Feed f : center.feeds) f.watch(want.contains(f), open == f);
    boolean was = !onStage.isEmpty();
    if (!want.equals(onStage) || open != opened) {
      for (Picture p : pictures.values()) p.end();
      pictures.clear();
      cameras.removeAllViews();
      LinearLayout column = new LinearLayout(this);
      column.setOrientation(getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE && want.size() > 1 ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
      for (Feed f : want) {
        FrameLayout pane = new FrameLayout(this);
        Picture p = new Picture(this, f);
        p.loops = open == null && f.eye == null;
        pictures.put(f, p);
        pane.addView(p, full());
        TextView words = text("", 20);
        words.setTag("words");
        words.setGravity(Gravity.CENTER);
        words.setBackground(null);
        pane.addView(words, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        FrameLayout.LayoutParams n = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        n.setMargins(dp(20), dp(20), 0, 0);
        TextView name = text(f.name, 18);
        name.setTag("name");
        pane.addView(name, n);
        column.addView(pane, column.getOrientation() == LinearLayout.HORIZONTAL ? new LinearLayout.LayoutParams(0, -1, 1) : new LinearLayout.LayoutParams(-1, 0, 1));
      }
      cameras.addView(column, full());
      if (!want.isEmpty()) cameras.addView(buttons(center::close, () -> { center.close(); tube(false); book(false); run("window.Nav&&Nav.home()"); }), corner(14));
      if (open != null && !pinned()) {
        TextView e = text("Open eufy app", 18);
        e.setOnClickListener(v -> { try { open(new JSONObject("{\"name\":\"eufy\",\"apps\":[\"com.oceanwing.battery.cam\"]}")); } catch (Exception x) { /* not possible */ } });
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        p.setMargins(0, 0, dp(24), dp(24));
        cameras.addView(e, p);
      }
      cameras.setVisibility(want.isEmpty() ? View.GONE : View.VISIBLE);
      cameras.bringToFront();
      /* a video waits while a camera is on the screen */
      if (tubeWeb != null && was == want.isEmpty()) tubeWeb.evaluateJavascript(want.isEmpty() ? "window.__held&&(__held.play(),__held=null)" : "(function(){var v=document.querySelector('video');if(v&&!v.paused){window.__held=v;v.pause()}})()", null);
    }
    onStage = want;
    opened = open;
    words();
    if (was == want.isEmpty()) { dim(); covered(); }
  }

  /** What is written over a camera that shows no video. It is written anew while the camera is open, since the answers change. */
  private final Runnable again = this::words;
  private void words() {
    ui.removeCallbacks(again);
    for (Feed f : onStage) {
      TextView t = ((View) pictures.get(f).getParent()).findViewWithTag("words");
      String s = f.look == Feed.Look.live || f.look == Feed.Look.moving ? (f.pictured() ? "" : "Motion. The picture is on its way.") : (f.look == Feed.Look.signIn ? "The camera did not accept the user name or password.\nCheck them in Settings, Camera links."
          : f.look == Feed.Look.offline ? "The camera is not answering.\nCheck that this tablet is on the same Wi-Fi." : f.look == Feed.Look.connecting ? "Connecting…" : "Waiting for video.\nThis camera may only send it when it sees something move.") + "\n\n" + f.about();
      Picture p = pictures.get(f);
      if (f.eye != null && opened != null && f.watching()) s = f.pictured() ? "" : "Waking the camera…\n" + f.eyeSays();
      if (opened == null) { /* it came up by itself */
        s = p.any ? "" : "Motion. The picture is on its way.";
        TextView name = ((View) p.getParent()).findViewWithTag("name");
        String called = f.name + (p.again ? "  \u00b7  Replay" : p.any ? "  \u00b7  Live" : "");
        if (!called.contentEquals(name.getText())) name.setText(called);
      }
      if (!s.contentEquals(t.getText())) t.setText(s);
    }
    if (!onStage.isEmpty()) ui.postDelayed(again, opened != null ? 1500 : 250);
  }

  /** Back and Home, in the same corner as on the clock's own pages. */
  private View buttons(Runnable back, Runnable home) {
    LinearLayout l = new LinearLayout(this);
    TextView b = text("\u2039  Back", 18), h = text("Home", 18);
    b.setOnClickListener(v -> back.run());
    h.setOnClickListener(v -> home.run());
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
    p.setMarginEnd(dp(10));
    l.addView(b, p);
    l.addView(h);
    return l;
  }
  private FrameLayout.LayoutParams corner(int up) {
    FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
    p.setMargins(dp(14), 0, 0, dp(up));
    return p;
  }

  private TextView text(String s, int size) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(size);
    t.setTextColor(0xffffd67f);
    t.setPadding(dp(16), dp(9), dp(16), dp(9));
    GradientDrawable g = new GradientDrawable();
    g.setColor(0xcc221008);
    g.setCornerRadius(dp(12));
    t.setBackground(g);
    return t;
  }

  private void covered() { mayHear(); still(); run("window.Watch&&Watch.away(" + (tube != null || book != null || !onStage.isEmpty()) + ")"); }

  // --- YouTube's own website, inside the clock ---

  private static boolean youtube(Uri u) {
    String h = String.valueOf(u.getHost()).toLowerCase(Locale.ROOT);
    for (String a : new String[] {"youtube.com", "google.com", "youtu.be"}) if (h.equals(a) || h.endsWith("." + a)) return "https".equals(u.getScheme());
    return false;
  }

  /** Signing in happens on Google's own page, once; the tablet keeps it, and the clock goes back to Music by itself. */
  static String SIGN = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2Ffeed%2Fplaylists"; // changed only in the test build
  private boolean signing;
  private void signIn() { tube(true); if (tubeWeb == null) return; signing = true; tubeWeb.loadUrl(SIGN); }
  private void signed(String url) {
    if (!signing || !Uri.parse(url).buildUpon().clearQuery().build().toString().endsWith("/feed/playlists")) return;
    signing = false;
    ui.postDelayed(() -> { if (tubeWeb == null) return; CookieManager.getInstance().flush(); tube(false); run("window.Music&&Music.signed()"); }, 1200);
  }

  private void tube(boolean on) {
    if (on == (tube != null)) return;
    if (on) book(false);
    center.close(); // a camera opened by hand does not stay behind it
    signing = false;
    if (!on) {
      tubeWeb.loadUrl("about:blank"); // stops the sound
      root.removeView(tube);
      tubeWeb.destroy();
      tube = null; tubeWeb = null; tubeFull = null;
    } else {
      tube = new FrameLayout(this);
      tube.setBackgroundColor(Color.BLACK);
      tubeWeb = new WebView(this);
      tubeWeb.setBackgroundColor(Color.BLACK);
      tubeWeb.getSettings().setJavaScriptEnabled(true);
      tubeWeb.getSettings().setDomStorageEnabled(true);
      tubeWeb.getSettings().setMediaPlaybackRequiresUserGesture(false);
      tubeWeb.setWebViewClient(new WebViewClient() {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !youtube(r.getUrl()); }
        @Override public void doUpdateVisitedHistory(WebView v, String u, boolean again) { if (v == tubeWeb) signed(u); }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { if (v == tubeWeb) { root.removeView(tube); v.destroy(); tube = null; tubeWeb = null; tubeFull = null; covered(); } return true; }
      });
      tubeWeb.setWebChromeClient(new WebChromeClient() {
        CustomViewCallback back;
        @Override public void onShowCustomView(View v, CustomViewCallback c) { if (tube == null) return; tubeFull = v; back = c; tube.addView(v, tube.getChildCount() - 1, full()); }
        @Override public void onHideCustomView() { if (tubeFull != null && tube != null) tube.removeView(tubeFull); tubeFull = null; if (back != null) back.onCustomViewHidden(); }
      });
      tube.addView(tubeWeb, full());
      tube.addView(buttons(this::onBackPressed, () -> { tube(false); run("window.Nav&&Nav.home()"); }), corner(62));
      root.addView(tube, full());
      tubeWeb.loadUrl("https://www.youtube.com");
    }
    covered();
  }

  // --- the Quran, from the app itself ---

  private void book(boolean on) {
    if (on == (book != null)) return;
    center.close();
    if (!on) {
      root.removeView(book);
      bookWeb.destroy();
      book = null; bookWeb = null;
    } else {
      tube(false);
      touched = System.currentTimeMillis();
      bookWeb = new WebView(this);
      bookWeb.setBackgroundColor(0xff0c4a44);
      bookWeb.setOverScrollMode(View.OVER_SCROLL_NEVER);
      WebSettings s = bookWeb.getSettings();
      s.setJavaScriptEnabled(true);
      s.setDomStorageEnabled(true);
      s.setMediaPlaybackRequiresUserGesture(false);
      s.setAllowFileAccess(false);
      s.setTextZoom(100);
      bookWeb.setWebViewClient(new WebViewClient() {
        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return Pages.mine(r.getUrl()) ? Pages.file(getAssets(), r.getUrl()) : null; }
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return r.isForMainFrame() && !Pages.may(r.getUrl()); }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { if (v == bookWeb) { root.removeView(book); v.destroy(); book = null; bookWeb = null; covered(); } return true; }
      });
      bookWeb.setWebChromeClient(new WebChromeClient() {
        @Override public boolean onConsoleMessage(ConsoleMessage m) { if (Pages.mine(Uri.parse(String.valueOf(m.sourceId())))) android.util.Log.i("PrayerClock", "quran " + m.message() + " " + m.lineNumber()); return true; }
      });
      book = new LinearLayout(this);
      book.setOrientation(LinearLayout.VERTICAL);
      book.setBackgroundColor(0xff1a0b04);
      book.addView(bookWeb, new LinearLayout.LayoutParams(-1, 0, 1));
      View b = buttons(this::onBackPressed, () -> { book(false); run("window.Nav&&Nav.home()"); });
      b.setPadding(dp(14), dp(7), 0, dp(7));
      book.addView(b, new LinearLayout.LayoutParams(-1, -2));
      root.addView(book, full());
      bookWeb.loadUrl(Pages.START);
    }
    covered();
  }

  // --- updates ---

  private final Runnable every = new Runnable() {
    @Override public void run() { if (!front) return; long now = System.currentTimeMillis(); if (now - checked > gap) update(false); if (book != null && now - touched > 45 * 60_000L) book(false); ui.postDelayed(this, Math.min(gap, 30_000)); }
  };

  /** The owner wants to see the room, but the screen is dark or something else is in front. */
  @SuppressWarnings("deprecation") private void wake() {
    try { getSystemService(android.os.PowerManager.class).newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK | android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP, "PrayerClock:wake").acquire(8000); } catch (Exception e) { android.util.Log.w("PrayerClock", "wake", e); }
    try { getApplicationContext().startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { android.util.Log.w("PrayerClock", "wake", e); }
  }
  private void update(boolean told) { update(told, false); }
  private String versionNow() { return updater.appVersion + "." + running; }
  /** To the owner's Telegram, where he asked. */
  private void write(String t) { guard.tell.say(t, null, null); }
  /** Says so in his Telegram when another version runs than last time. */
  private void tellVersion() {
    SharedPreferences p = getSharedPreferences("updates", 0);
    String v = versionNow();
    if (!guard.tell.linked() || v.equals(p.getString("toldVersion", ""))) return;
    p.edit().putString("toldVersion", v).apply();
    guard.tell.news("Tablet 1 is now on version " + v + ".", true);
  }
  private void update(boolean told, boolean far) {
    if (checking) { if (far) write("Tablet 1 is on version " + versionNow() + ". It is already looking for an update."); else if (told) say("Already looking for one."); return; }
    if (far) write("Tablet 1 is on version " + versionNow() + ". Looking for an update…");
    checking = true;
    checked = System.currentTimeMillis();
    if (told && !far) say("Looking for an update. This can take a minute.");
    new Thread(() -> {
      String r = updater.check(told);
      ui.post(() -> {
        checking = false;
        if (told) run("window.PAD&&PAD.looked&&PAD.looked()");
        if (far) {
          if (r.equals("web")) { write("Installing the new version. You get a message here when it is done."); swap(true); }
          else write(r.isEmpty() ? "That is the newest version." : r.equals("app") ? "Installing the new version. The clock closes and opens again, and you get a message here when it is done." : r.equals("waiting") ? "Android is installing it right now." : r.equals("allow") ? "Android has not allowed PrayerClock to install updates yet. That takes one tap on Tablet 1: Settings, then Update." : r);
        }
        else if (r.equals("web")) swap(told);
        else if (r.equals("allow")) allow();
        else if (told) say(r.isEmpty() ? "The clock is up to date." : r.equals("app") ? "Installing the update. The clock will close and open again." : r.equals("waiting") ? "Android is still installing it. Give it a minute." : r);
      });
    }, "update").start();
  }

  /** Android wants one yes before an app may update itself. The update goes on by itself when the owner comes back. */
  private void allow() {
    getSharedPreferences("updates", 0).edit().putLong("allowing", System.currentTimeMillis()).commit();
    android.widget.Toast.makeText(this, "Turn this on for PrayerClock, then go back", android.widget.Toast.LENGTH_LONG).show();
    leave(() -> { try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:" + getPackageName()))); } catch (Exception e) { say("In the tablet's Settings, allow PrayerClock to install unknown apps."); } });
  }
  private void allowed() {
    SharedPreferences p = getSharedPreferences("updates", 0);
    if (!p.contains("allowing") || !getPackageManager().canRequestPackageInstalls()) return;
    boolean soon = System.currentTimeMillis() - p.getLong("allowing", 0) < 10 * 60_000L;
    p.edit().remove("allowing").commit();
    if (soon) ui.postDelayed(() -> update(true), 1500);
  }

  /** New screens are shown when nobody is using the clock. */
  private boolean goOn; // the music stood still for the new screens, and goes on after them
  private void swap(boolean now) {
    if (now) { /* the owner asked for it: right away, also while music plays */
      if (ringing != null) { say("The update is ready. It goes in after the alarm."); ui.postDelayed(() -> swap(false), 5000); return; }
      goOn = tile.playing();
      if (goOn) tile.go(false);
      say("Installing the update.");
      ui.postDelayed(this::load, goOn ? 900 : 300);
      return;
    }
    run("window.PAD&&PAD.fresh&&PAD.fresh()");
    if (ringing != null || tile.playing() || wantBars || System.currentTimeMillis() - touched < 20_000 || tube != null || book != null || garage != null || !onStage.isEmpty()) { ui.postDelayed(() -> swap(false), 5000); return; }
    load();
  }

  @Override protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    if (i.hasExtra("js") && web != null && (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) web.evaluateJavascript(i.getStringExtra("js"), r -> android.util.Log.i("PrayerClock", "js " + r));
    if (i.hasExtra("book") && bookWeb != null && (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) bookWeb.evaluateJavascript(i.getStringExtra("book"), r -> android.util.Log.i("PrayerClock", "book " + r));
    if (i.hasExtra("tube") && tubeWeb != null && (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) tubeWeb.evaluateJavascript(i.getStringExtra("tube"), r -> android.util.Log.i("PrayerClock", "tube " + r));
    if (i.hasExtra("tunes") && (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) voice.music(i.getStringExtra("tunes").equals("on"));
    if ("installed".equals(i.getAction())) {
      if (i.getIntExtra(PackageInstaller.EXTRA_STATUS, 0) == PackageInstaller.STATUS_PENDING_USER_ACTION) {
        Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
        if (ask != null && !pinned()) startActivity(ask); else updater.over();
        guard.tell.news("An update is waiting, but Android wants a tap on Tablet 1 for this one: Settings, then Update.", true);
      } else {
        String m = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        updater.over();
        android.util.Log.w("PrayerClock", "install " + m);
        if (i.getIntExtra(PackageInstaller.EXTRA_STATUS, 0) != PackageInstaller.STATUS_SUCCESS) { say("Android did not install the update: " + m); guard.tell.news("Android did not install the update on Tablet 1: " + m, true); }
      }
    } else if (Intent.ACTION_MAIN.equals(i.getAction()) && i.hasCategory(Intent.CATEGORY_HOME)) { garage(false); tube(false); book(false); center.close(); run("window.Nav&&Nav.home()"); }
  }

  // --- the screen ---

  @Override protected void onPostResume() {
    super.onPostResume();
    /* pinned before an update or a restart: pin it again */
    if (getSharedPreferences("clock-pin", 0).getBoolean("on", false) && !pinned()) ui.postDelayed(() -> { if (front && !pinned()) try { startLockTask(); } catch (Exception e) { /* not in front */ } }, 1500);
    ui.postDelayed(this::tellPinned, 3000);
  }

  @Override public boolean dispatchTouchEvent(MotionEvent e) { touched = System.currentTimeMillis(); return super.dispatchTouchEvent(e); }
  @Override public void onWindowFocusChanged(boolean on) {
    super.onWindowFocusChanged(on);
    if (!on) return;
    tellPinned();
    bars();
  }
  private int tries, calm;
  private boolean barsShow() {
    WindowInsets i = getWindow().getDecorView().getRootWindowInsets();
    return i != null && !i.isVisible(WindowInsets.Type.ime()) && i.isVisible(WindowInsets.Type.systemBars());
  }
  /** Some tablets keep their buttons after the first request to hide them, and ignore the same request made twice:
      ask to show them first, so that hiding is a change, and take turns with the kind of bar that goes away by itself. */
  @SuppressWarnings("deprecation") private void again_() {
    WindowInsetsController c = getWindow().getInsetsController();
    /* only a few times: asking on and on would make the screen stutter */
    if (c == null || ++tries != 2 && tries != 6 && tries != 14) return;
    c.setSystemBarsBehavior(tries == 6 ? WindowInsetsController.BEHAVIOR_SHOW_BARS_BY_SWIPE : WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    if (tries != 6) c.show(WindowInsets.Type.navigationBars());
    getWindow().getDecorView().post(() -> c.hide(WindowInsets.Type.systemBars()));
  }
  private void bars() {
    getWindow().setDecorFitsSystemWindows(false);
    WindowInsetsController c = getWindow().getInsetsController();
    if (c != null) { c.setSystemBarsBehavior(pinned() ? WindowInsetsController.BEHAVIOR_SHOW_BARS_BY_SWIPE : WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); c.hide(WindowInsets.Type.systemBars()); }
  }
  @Override protected void onStart() { super.onStart(); front = true; guard.now(); tv.front(true); tile.front(true); still(); bassNow(); registerReceiver(power, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)); mayHear(); center.run(true); run("window.PAD&&(PAD.ip=" + q(Net.address()) + ",PAD.awake&&PAD.awake())"); if (web != null) web.onResume(); ui.removeCallbacks(every); ui.postDelayed(every, 5000); ui.removeCallbacks(watchPin); ui.postDelayed(watchPin, 800); }
  @Override protected void onStop() { super.onStop(); front = false; guard.now(); tv.front(false); still(); tile.front(false); bassNow(); try { unregisterReceiver(power); } catch (Exception e) { /* was not on */ } owner = 0; voice.hush(); mayHear(); run("window.Voice&&Voice.close()"); center.run(false); store.flush(); if (web != null) web.onPause(); if (tubeWeb != null) tubeWeb.onPause(); if (bookWeb != null) bookWeb.onPause(); if (!calling && athan.on()) athan.stop(); }
  @Override protected void onResume() { super.onResume(); allowed(); if (tubeWeb != null) tubeWeb.onResume(); if (bookWeb != null) bookWeb.onResume(); }
  @Override protected void onDestroy() { super.onDestroy(); if (link != null) link.end(); athan.stop(); tile.close(); tile.bars(false); speakers.end(); music.end(); phone.end(); reader.end(); hands.end(); guard.end(); voice.end(); if (bell != null) bell.release(); if (bookWeb != null) bookWeb.destroy(); center.clear(); if (web != null) { web.destroy(); web = null; } if (tubeWeb != null) tubeWeb.destroy(); if (garageWeb != null) garageWeb.destroy(); }
  @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); }
  @Override @SuppressWarnings("deprecation") public void onBackPressed() {
    if (ringing != null) { if (calling) rung(false); return; }
    if (!onStage.isEmpty()) center.close();
    else if (garageWeb != null) { if (garageWeb.canGoBack()) garageWeb.goBack(); else garage(false); }
    else if (tubeFull != null) tubeFull.post(() -> { if (tubeWeb != null) tubeWeb.evaluateJavascript("document.exitFullscreen&&document.exitFullscreen()", null); });
    else if (tubeWeb != null) { if (tubeWeb.canGoBack()) tubeWeb.goBack(); else tube(false); }
    else if (bookWeb != null) bookWeb.evaluateJavascript("!!(window.clockBack&&clockBack())", r -> { if (bookWeb == null || "true".equals(r)) return; if (Pages.mine(Uri.parse(String.valueOf(bookWeb.getUrl())))) book(false); else if (bookWeb.canGoBack()) bookWeb.goBack(); else bookWeb.loadUrl(Pages.START); });
    else run("window.Nav&&Nav.back()");
  }
}
