package home.prayerclock;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/** Answers for talk the clock cannot answer itself, from Google's Gemini, with the owner's own key. The key stays in the
    tablet's locked storage: the page can use it but never read it. Nothing is kept here about what was said. */
final class Brain {
  static String from = "https://generativelanguage.googleapis.com/v1beta/models/"; // changed only in the test build
  private static final String[] MODELS = {"gemini-3.5-flash-lite", "gemini-3.1-flash-lite"};
  private static int first; // the one that worked last

  static boolean looksRight(String k) { return k != null && k.matches("[A-Za-z0-9._\\-]{20,300}"); }

  /** {"text":...} or {"err": "key" | "busy" | "net" | "no"}. */
  static JSONObject ask(String key, JSONObject body) {
    String err = "no";
    for (int i = 0; i < MODELS.length; i++) {
      int m = (first + i) % MODELS.length;
      try {
        JSONObject r = one(key, MODELS[m], body);
        if (r.has("text")) { first = m; return r; }
        err = r.optString("err");
        if (err.equals("key") || err.equals("no")) break; // the other one would say the same
      } catch (IOException e) { err = "net"; break; } catch (Exception e) { err = "no"; android.util.Log.w("PrayerClock", "brain " + e.getClass().getSimpleName()); }
    }
    try { return new JSONObject().put("err", err); } catch (Exception e) { return new JSONObject(); }
  }

  private static JSONObject one(String key, String model, JSONObject body) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL(from + model + ":generateContent").openConnection();
    try {
      c.setConnectTimeout(4000);
      c.setReadTimeout(9000);
      c.setInstanceFollowRedirects(false);
      c.setRequestMethod("POST");
      c.setRequestProperty("Content-Type", "application/json");
      c.setRequestProperty("x-goog-api-key", key);
      c.setDoOutput(true);
      byte[] b = body.toString().getBytes(StandardCharsets.UTF_8);
      c.setFixedLengthStreamingMode(b.length);
      try (OutputStream o = c.getOutputStream()) { o.write(b); }
      int s = c.getResponseCode();
      InputStream in = s >= 400 ? c.getErrorStream() : c.getInputStream();
      String t = in == null ? "" : new String(Net.all(in, 500_000), StandardCharsets.UTF_8);
      if (s != 200) {
        android.util.Log.w("PrayerClock", "brain answered " + s);
        String e = s == 401 || s == 403 || s == 400 && t.contains("API_KEY") || s == 400 && t.toLowerCase(java.util.Locale.ROOT).contains("api key") ? "key" : s == 429 || s == 404 || s >= 500 ? "busy" : "no";
        return new JSONObject().put("err", e);
      }
      JSONArray l = new JSONObject(t).optJSONArray("candidates");
      JSONObject say = l == null || l.length() == 0 ? null : l.getJSONObject(0).optJSONObject("content");
      JSONArray p = say == null ? null : say.optJSONArray("parts");
      StringBuilder out = new StringBuilder();
      for (int i = 0; p != null && i < p.length(); i++) if (!p.getJSONObject(i).optBoolean("thought")) out.append(p.getJSONObject(i).optString("text"));
      return out.toString().trim().isEmpty() ? new JSONObject().put("err", "no") : new JSONObject().put("text", out.toString().trim());
    } finally { c.disconnect(); }
  }
}
