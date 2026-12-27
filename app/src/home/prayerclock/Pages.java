package home.prayerclock;

import android.content.res.AssetManager;
import android.net.Uri;
import android.webkit.WebResourceResponse;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Collections;

/** The Quran reader comes inside the app. It is shown from an address of its own that never leaves the tablet. */
final class Pages {
  static final String HOST = "quran.prayerclock.invalid", START = "https://" + HOST + "/index.html";

  static boolean mine(Uri u) { return HOST.equals(u.getHost()); }
  /** Its pages, and quran.com, where it finds recitation and tafsir. */
  static boolean may(Uri u) {
    String h = String.valueOf(u.getHost());
    return "https".equals(u.getScheme()) && (h.equals(HOST) || h.equals("quran.com") || h.endsWith(".quran.com"));
  }

  static WebResourceResponse file(AssetManager a, Uri u) {
    String n = u.getLastPathSegment();
    try {
      if (n == null || !n.matches("[A-Za-z0-9_-]+\\.(html|json|woff2|otf)")) throw new java.io.FileNotFoundException();
      InputStream in = a.open("quran/" + n);
      String t = n.endsWith("html") ? "text/html" : n.endsWith("json") ? "application/json" : n.endsWith("otf") ? "font/otf" : "font/woff2";
      return new WebResourceResponse(t, t.startsWith("font") ? null : "utf-8", in);
    } catch (Exception e) { return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", Collections.emptyMap(), new ByteArrayInputStream(new byte[0])); }
  }
}
