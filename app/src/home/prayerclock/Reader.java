package home.prayerclock;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.*;
import android.widget.FrameLayout;
import java.util.ArrayDeque;
import org.json.JSONArray;
import org.json.JSONObject;

/** Opens the owner's own playlists page on YouTube behind the clock, with the sign-in this tablet already has, and notes what is written there:
    which playlists there are, or which songs are on one. Only when the owner opens Music or taps a playlist. */
final class Reader {
  /** id: null for the list of playlists. in: false when nobody is signed in. all: nothing more is coming. */
  interface Got { void got(String id, JSONArray list, boolean in, boolean all); }
  static String BASE = "https://www.youtube.com"; // changed only in the test build

  private final Context at;
  private final FrameLayout root;
  private final Got got;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ArrayDeque<String> line = new ArrayDeque<>();
  private WebView view;
  private String now; // "" is the list of playlists
  private int count, same, turn, out, toldAt;
  private long began;

  Reader(Context at, FrameLayout root, Got got) { this.at = at; this.root = root; this.got = got; }

  boolean there() { return view != null; }
  /** A playlist that was just tapped goes first. */
  void read(String id) {
    String w = id == null ? "" : id;
    if (w.equals(now)) return;
    line.remove(w);
    if (w.isEmpty()) line.addLast(w); else { line.addFirst(w); if (now != null) { String was = now; now = null; if (was.isEmpty()) line.addLast(was); } }
    if (now == null) next();
  }
  void end() { ui.removeCallbacksAndMessages(null); line.clear(); now = null; if (view != null) { root.removeView(view); view.destroy(); view = null; } }

  @SuppressLint("SetJavaScriptEnabled") private void next() {
    ui.removeCallbacksAndMessages(null);
    now = line.poll();
    if (now == null) { ui.postDelayed(this::end, 60_000); return; }
    if (view == null) {
      view = new WebView(at);
      WebSettings s = view.getSettings();
      s.setJavaScriptEnabled(true);
      s.setDomStorageEnabled(true);
      s.setAllowFileAccess(false);
      s.setLoadsImagesAutomatically(false);
      view.setWebViewClient(new WebViewClient() {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { String h = String.valueOf(r.getUrl().getHost()); return !(h.equals("youtube.com") || h.endsWith(".youtube.com") || h.equals("accounts.google.com") || h.equals("consent.youtube.com") || BASE.startsWith("http:")); }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { if (v == view) { root.removeView(v); v.destroy(); view = null; if (now != null) done(new JSONArray(), true); } return true; }
      });
      view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
      root.addView(view, 0, new FrameLayout.LayoutParams(-1, -1)); // behind the clock's own page, which covers all of it
    }
    count = same = out = toldAt = 0;
    began = System.currentTimeMillis();
    turn++;
    view.loadUrl(BASE + (now.isEmpty() ? "/feed/playlists" : "/playlist?list=" + now));
    look(turn);
  }
  private void done(JSONArray l, boolean in) { String w = now; now = null; got.got(w.isEmpty() ? null : w, l, in, true); if (now == null) next(); }

  private void look(int mine) {
    ui.postDelayed(() -> {
      if (mine != turn || now == null || view == null) return;
      view.evaluateJavascript(LOOK.replace("WANTED", JSONObject.quote(now)), r -> {
        if (mine != turn || now == null) return;
        JSONArray l = new JSONArray();
        boolean in = true, here = false;
        try { JSONObject o = new JSONObject(new JSONArray("[" + r + "]").getString(0)); l = o.getJSONArray("l"); in = o.getBoolean("in"); here = o.getBoolean("here"); } catch (Exception e) { /* the page is not there yet */ }
        long ms = System.currentTimeMillis() - began;
        if (here && !in && l.length() == 0) { if (++out > 4) { done(l, false); return; } }
        if (l.length() > count) { boolean first = count == 0; count = l.length(); same = 0; if (first || count - toldAt >= 200) { toldAt = count; got.got(now.isEmpty() ? null : now, l, true, false); if (mine != turn) return; } } else if (count > 0) same++;
        if (count > 0 && same >= 5 || count >= 3000 || ms > (count > 0 ? 120_000 : 25_000)) { android.util.Log.i("PrayerClock", "read " + (now.isEmpty() ? "playlists" : "songs") + " " + count + " in " + ms + " ms"); done(l, true); return; }
        look(mine);
      });
    }, 600);
  }

  /** Reads links with their headings: a playlist or a song each. Then it scrolls down, so that YouTube shows the rest. */
  private static final String LOOK = "(function(){var W=WANTED,M={},L=[],T=function(n){return (n&&(n.innerText||n.textContent)||'').replace(/\\s+/g,' ').trim()},H='h3,h4';"
      + "function P(a){try{return new URL(a.href,location.href).searchParams}catch(e){return new URLSearchParams()}}"
      + "function key(a){var p=P(a),l=p.get('list')||'';if(!W)return/^(PL|OL|FL|LL$)/.test(l)?l:'';return l===W&&/watch/.test(a.href)?p.get('v')||'':''}"
      /* the largest box around a link that belongs to it alone */
      + "function box(a,k){var b=a;for(var i=0;i<12&&b.parentElement&&b.parentElement!==document.body;i++){var o=b.parentElement.querySelectorAll('a[href*=\"list=\"]'),x=false;for(var j=0;j<o.length&&!x;j++){var q=key(o[j]);if(q&&q!==k)x=true}if(x)break;b=b.parentElement}return b}"
      + "document.querySelectorAll('a[href*=\"list=\"]').forEach(function(a){var k=key(a);if(!k||a.closest('ytd-guide-renderer,ytd-mini-guide-renderer,tp-yt-app-drawer'))return;var e=M[k];if(!e){e=M[k]={k:k,a:a,n:'',i:+P(a).get('index')||0};L.push(e)}var h=a.closest(H)||a.querySelector(H);if(!e.n&&h)e.n=T(h)});"
      + "var K=window.__read=window.__read||{};var R=L.map(function(e){var o=K[W+e.k];if(o&&(!W||o.t||o.z>6))return o;var b=box(e.a,e.k),t=T(b);if(!e.n)e.n=T(b.querySelector(H));var r={n:e.n};if(!W){r.id=e.k;var c=/([\\d,.]+)\\s*(videos?|songs?|episodes?|tracks?)\\b/i.exec(t);r.c=c?+c[1].replace(/\\D/g,''):0}else{r.v=e.k;var d=/(?:^|\\s)((?:\\d+:)?\\d{1,2}:\\d\\d)(?=\\s|$)/.exec(t);if(d)r.t=d[1].split(':').reduce(function(s,x){return s*60+ +x},0);var w=[].filter.call(b.querySelectorAll('a[href^=\"/@\"],a[href^=\"/channel/\"],a[href^=\"/user/\"]'),function(x){return T(x)})[0];r.a=T(w).replace(/ - Topic$/,'')}r.z=(o?o.z:0)+1;K[W+e.k]=r;return r}).filter(function(r){return r.n&&!/^\\[?(Private|Deleted) video\\]?$/.test(r.n)});"
      + "scrollTo(0,document.documentElement.scrollHeight);var s=!!document.querySelector('a[href*=\"ServiceLogin\"]');return JSON.stringify({l:R,in:!s,here:document.readyState!=='loading'&&!!document.body&&document.body.innerText.length>40})})()";
}
