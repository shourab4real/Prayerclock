package home.prayerclock.two;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.ByteArrayInputStream;
import java.util.Collections;

/** Hand signs in front of the tablet while music is on. The front camera's picture goes only to a page that comes inside the app (assets/hands),
    which finds the hand on the tablet itself. That page has no way to the internet, and nothing is kept. */
final class Hands {
  interface Out { void sign(String json); }
  private static final String HOST = "hands.prayerclock.invalid";
  private final Context at;
  private final FrameLayout root;
  private final Out out;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private WebView view;
  private boolean on, ready, lesson;
  private String home = "null";
  private final Runnable drop = this::end, again = () -> watch(true);

  Hands(Context at, FrameLayout root, Out out) { this.at = at; this.root = root; this.out = out; }
  boolean there() { return view != null; }

  private static WebResourceResponse none() { return new WebResourceResponse("text/plain", "utf-8", 403, "No", Collections.emptyMap(), new ByteArrayInputStream(new byte[0])); }
  void watch(boolean yes) {
    ui.removeCallbacks(again);
    if (yes == on) return;
    on = yes;
    ui.removeCallbacks(drop);
    if (!yes) { if (view != null && ready) view.evaluateJavascript("stop()", null); ui.postDelayed(drop, 90_000); return; }
    if (view == null) make(); else if (ready) view.evaluateJavascript("start()", null);
  }
  /** What the owner taught it (numbers only), and the teaching itself. */
  void home(String o) { home = o == null ? "null" : o; if (ready) view.evaluateJavascript("home(" + home + ")", null); }
  void teach(boolean yes) { if (yes == lesson) return; lesson = yes; if (ready) view.evaluateJavascript("lesson(" + yes + ")", null); }
  void end() { ui.removeCallbacks(drop); on = ready = false; if (view != null) { root.removeView(view); view.destroy(); view = null; } }

  @SuppressLint("SetJavaScriptEnabled") private void make() {
    ready = false;
    WebView v = view = new WebView(at);
    WebSettings s = v.getSettings();
    s.setJavaScriptEnabled(true);
    s.setAllowFileAccess(false);
    s.setAllowContentAccess(false);
    s.setMediaPlaybackRequiresUserGesture(false);
    v.addJavascriptInterface(new Object() { @JavascriptInterface public void sign(String j) { if (j != null && j.length() < 12000) ui.post(() -> { if (view == v && on) out.sign(j); }); } }, "Clock");
    v.setWebViewClient(new WebViewClient() {
      @Override public WebResourceResponse shouldInterceptRequest(WebView w, WebResourceRequest r) {
        String n = r.getUrl().getLastPathSegment();
        if (!HOST.equals(r.getUrl().getHost()) || n == null || !n.matches("[A-Za-z0-9_-]+\\.(html|js|wasm|data|tflite|binarypb)")) return none();
        try { return new WebResourceResponse(n.endsWith("html") ? "text/html" : n.endsWith("js") ? "text/javascript" : n.endsWith("wasm") ? "application/wasm" : "application/octet-stream", n.endsWith("html") || n.endsWith("js") ? "utf-8" : null, at.getAssets().open("hands/" + n)); } catch (Exception e) { return none(); }
      }
      @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) { return true; }
      @Override public void onPageFinished(WebView w, String u) { if (w != view || ready) return; ready = true; w.evaluateJavascript("home(" + home + ")" + (lesson ? ";lesson(true)" : "") + (on ? ";start()" : ""), null); }
      @Override public boolean onRenderProcessGone(WebView w, RenderProcessGoneDetail d) { if (w == view) { boolean was = on; end(); if (was) ui.postDelayed(again, 3000); } return true; }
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
