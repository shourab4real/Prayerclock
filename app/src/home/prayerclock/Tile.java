package home.prayerclock;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.media.audiofx.Visualizer;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.*;
import android.widget.FrameLayout;
import org.json.JSONArray;
import org.json.JSONObject;

/** YouTube's own player for other pages, in a small window that is always visible while it plays.
    The clock's page says where the window goes and what to play; nothing is ever drawn over it.
    What the player does is asked for twice a second, so YouTube's page gets no way into the app. */
final class Tile {
  interface Out { void run(String js); void list(String id, JSONArray videos); void on(boolean playing); }
  static String SCRIPT = "https://www.youtube.com/iframe_api", HOME = "https://home.prayerclock"; // changed only in the test build

  private final Context at;
  private final FrameLayout root;
  private final Out out;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private WebView view;
  private FrameLayout.LayoutParams place;
  private String last = "", list = "", first = "";
  private boolean playing, held, again;

  private View over; // the clock's page
  void over(View v) { over = v; if (view != null) { root.removeView(view); root.addView(view, root.indexOfChild(v) + 1, place); } }
  Tile(Context at, FrameLayout root, Out out) { this.at = at; this.root = root; this.out = out; }

  boolean there() { return view != null; }
  boolean playing() { return playing; }

  void place(int x, int y, int w, int h) {
    place = new FrameLayout.LayoutParams(w, h);
    place.leftMargin = x;
    place.topMargin = y;
    if (view != null && !aside) view.setLayoutParams(place);
  }
  private boolean aside;
  private FrameLayout.LayoutParams corner;
  boolean aside() { return aside; }
  /** While a camera is on the screen the little window stands beside it, so that the music goes on. */
  void aside(boolean on, FrameLayout.LayoutParams where) {
    if (on) corner = where;
    if (on == aside) return;
    aside = on;
    if (view != null) { view.setElevation(on ? 8 : 0); view.setLayoutParams(on ? corner : place); }
  }

  @SuppressLint("SetJavaScriptEnabled") private void make() {
    if (view != null || place == null) return;
    WebView v = view = new WebView(at);
    v.setBackgroundColor(Color.BLACK);
    v.setOverScrollMode(View.OVER_SCROLL_NEVER);
    WebSettings s = v.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setAllowFileAccess(false);
    s.setMediaPlaybackRequiresUserGesture(false);
    if (SCRIPT.startsWith("http:")) s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
    CookieManager.getInstance().setAcceptThirdPartyCookies(v, true); // so YouTube can know the owner's own sign-in
    v.setWebViewClient(new WebViewClient() {
      @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) { return r.isForMainFrame(); }
      @Override public boolean onRenderProcessGone(WebView w, RenderProcessGoneDetail d) { if (w == view) close(); return true; }
    });
    v.loadDataWithBaseURL(HOME, PAGE.replace("SCRIPT", SCRIPT).replace("HOME", HOME), "text/html", "utf-8", null);
    /* just above the clock's page, below cameras, alarms and YouTube */
    root.addView(v, Math.min(root.getChildCount(), root.indexOfChild(over) + 1), place);
    if (aside) { v.setElevation(8); v.setLayoutParams(corner); }
    last = "";
    look();
  }
  /** What to play; it waits here until the player's page is there to hear it. */
  private void ask(String what) { first = (held ? "later" : "ask") + "(" + what + ")"; if (!last.isEmpty()) { js(first); first = ""; } }
  private void js(String s) { if (view != null) view.evaluateJavascript(s, null); }

  void play(String video, int from) { if (!Music.number(video)) return; make(); list = ""; ask("{v:" + JSONObject.quote(video) + ",t:" + Math.max(0, from) + "}"); }
  void playList(String id) { if (!Music.number(id)) return; make(); list = id; ask("{l:" + JSONObject.quote(id) + "}"); }
  void go(boolean on) { if (held) { again = on; return; } js("window.P&&P." + (on ? "playVideo" : "pauseVideo") + "&&P." + (on ? "playVideo()" : "pauseVideo()")); }
  void seek(int t) { js("window.P&&P.seekTo&&P.seekTo(" + Math.max(0, t) + ",true)"); }
  void loud(int v) { js("loud(" + v + ")"); }
  void close() {
    ui.removeCallbacks(again_);
    if (view != null) { root.removeView(view); view.destroy(); view = null; }
    again = false;
    if (playing) { playing = false; out.on(false); }
    out.run("window.Music&&Music.now({s:-9})");
  }
  /** Something covers it: YouTube's player may not go on out of sight. */
  void hold(boolean on, boolean goOn) {
    if (on == held) { if (on && !goOn) again = false; return; }
    if (on) { again = goOn && playing; js("window.P&&P.pauseVideo&&P.pauseVideo()"); held = true; }
    else { held = false; js("window.P&&(want?go():" + again + "&&P.playVideo&&P.playVideo())"); again = false; }
  }
  void front(boolean on) { if (view != null) { if (on) view.onResume(); else view.onPause(); } }

  private final Runnable again_ = this::look;
  private void look() {
    if (view == null) return;
    ui.removeCallbacks(again_);
    view.evaluateJavascript("window.look?look():null", r -> {
      if (view == null) return;
      try {
        if (r != null && !r.equals("null") && !r.equals(last)) {
          last = r;
          if (!first.isEmpty()) { js(first); first = ""; }
          JSONObject o = new JSONObject(new JSONArray("[" + r + "]").getString(0));
          boolean p = o.optInt("s") == 1 || o.optInt("s") == 3;
          if (p != playing) { playing = p; out.on(p); }
          JSONArray ids = o.optJSONArray("ids");
          o.remove("ids");
          if (ids != null && ids.length() > 0 && !list.isEmpty()) { String l = list; list = ""; js("ids=null"); out.list(l, ids); }
          out.run("window.Music&&Music.now(" + o + ")");
        }
      } catch (Exception e) { android.util.Log.w("PrayerClock", "music look", e); }
      ui.postDelayed(again_, 500);
    });
  }

  private static final String PAGE = "<!doctype html><meta name=viewport content='width=device-width,initial-scale=1'><style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe,#p{position:absolute;left:0;top:0;width:100%;height:100%;border:0}</style><div id=p></div><script>"
      + "var P,S={s:-9,e:0,en:0,n:0},ready=false,want=null,ids=null,wl=false,wt=0,V=100;"
      + "function onYouTubeIframeAPIReady(){P=new YT.Player('p',{width:'100%',height:'100%',playerVars:{autoplay:1,playsinline:1,controls:0,rel:0,enablejsapi:1,origin:'HOME'},events:{onReady:function(){ready=true;S.s=want?3:-1;loud(V);go()},onStateChange:function(e){S.s=e.data;if(e.data===0)S.n++;if(e.data===1){S.e=0;if(wl){wl=false;ids=P.getPlaylist()}}},onError:function(e){S.e=e.data;S.en++}}})}"
      + "function ask(w){want=w;go()}function later(w){want=w}function loud(v){V=v;if(ready)P.setVolume(v)}"
      + "function go(){if(!want||!ready)return;var w=want;want=null;S.e=0;S.s=3;if(w.v){wl=false;P.loadVideoById(w.v,w.t||0)}else{wl=true;wt=Date.now();P.loadPlaylist({listType:'playlist',list:w.l})}}"
      + "function look(){if(wl&&Date.now()-wt>5000){var q=P.getPlaylist&&P.getPlaylist();if(q&&q.length){wl=false;ids=q}}var d=ready&&P.getVideoData?P.getVideoData()||{}:{};return JSON.stringify({s:ready?S.s:3,c:ready&&P.getCurrentTime?Math.floor(P.getCurrentTime()||0):0,d:ready&&P.getDuration?Math.round(P.getDuration()||0):0,e:S.e,en:S.en,n:S.n,v:d.video_id||'',t:d.title||'',a:d.author||'',ids:ids})}"
      + "</script><script src='SCRIPT' onerror='S.e=-1;S.en++'></script>";

  // --- how loud each part of the sound is, for the bars behind the lists ---

  private Visualizer ear;
  private long heard, began;
  private boolean told;
  void bars(boolean on) {
    if (!on) { if (ear != null) { try { ear.setEnabled(false); ear.release(); } catch (Exception e) { /* gone */ } ear = null; } return; }
    if (ear != null) return;
    try {
      Visualizer v = new Visualizer(0);
      v.setCaptureSize(Math.min(1024, Visualizer.getCaptureSizeRange()[1]));
      try { v.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED); } catch (Exception e) { /* as it is */ }
      v.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
        public void onWaveFormDataCapture(Visualizer x, byte[] b, int r) { }
        public void onFftDataCapture(Visualizer x, byte[] f, int r) { bands(f, r / 1000f); }
      }, Math.min(20_000, Visualizer.getMaxCaptureRate()), false, true);
      v.setEnabled(true);
      ear = v; began = System.currentTimeMillis(); heard = 0; told = false;
    } catch (Throwable e) { android.util.Log.w("PrayerClock", "bars " + e); out.run("window.Music&&Music.bars(null)"); }
  }
  /** 32 bands from 40 Hz to 12 kHz, each a letter from a (silent) to z. */
  private void bands(byte[] f, float rate) {
    int n = f.length / 2;
    float hz = rate / 2 / n, top = 0;
    char[] c = new char[32];
    for (int k = 0; k < 32; k++) {
      double a = 40 * Math.pow(300, k / 32.0), b = 40 * Math.pow(300, (k + 1) / 32.0);
      int i = Math.max(1, (int) (a / hz)), j = Math.max(i + 1, (int) Math.ceil(b / hz));
      double m = 0;
      for (int q = i; q < j && q < n; q++) m = Math.max(m, Math.hypot(f[2 * q], f[2 * q + 1]));
      double v = m < 1 ? 0 : Math.min(1, Math.log10(m) / 2.1 * (.82 + .3 * k / 32));
      top = (float) Math.max(top, v);
      c[k] = (char) ('a' + Math.round(v * 25));
    }
    long now = System.currentTimeMillis();
    if (top > .05) heard = now;
    if (heard == 0 && playing && now - began > 8000 && !told) { told = true; out.run("window.Music&&Music.bars(null)"); }
    String s = new String(c);
    ui.post(() -> out.run("Music.bars('" + s + "')"));
  }
}
