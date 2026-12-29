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
  interface Bit { void so(String text); }
  static JSONObject ask(String key, JSONObject body) { return ask(key, body, t -> { }); }
  private static long warmed;
  /** Opens the line before the question is finished, so the answer comes sooner. It asks nothing and sends nothing that was said. */
  static void warm(String key) {
    synchronized (Brain.class) { if (System.currentTimeMillis() - warmed < 45_000) return; warmed = System.currentTimeMillis(); }
    try {
      HttpURLConnection c = (HttpURLConnection) new URL(from + MODELS[first]).openConnection();
      c.setConnectTimeout(4000);
      c.setReadTimeout(4000);
      c.setInstanceFollowRedirects(false);
      c.setRequestProperty("x-goog-api-key", key);
      InputStream in = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
      if (in != null) Net.all(in, 200_000);
    } catch (Exception e) { /* the question will open it */ }
  }
  /** so: what was answered until now, while the rest is still being written. */
  static JSONObject ask(String key, JSONObject body, Bit so) {
    String err = "no";
    for (int i = 0; i < MODELS.length; i++) {
      int m = (first + i) % MODELS.length;
      try {
        boolean[] some = new boolean[1];
        Bit b = t -> { some[0] = true; so.so(t); };
        JSONObject r;
        /* a line kept open from before may have been closed at the other end: once more on a new one */
        try { r = one(key, MODELS[m], body, b); } catch (java.net.SocketTimeoutException e) { throw e; } catch (IOException e) { if (some[0]) throw e; r = one(key, MODELS[m], body, b); }
        if (r.has("text")) { first = m; return r; }
        err = r.optString("err");
        if (err.equals("key") || err.equals("no")) break; // the other one would say the same
      } catch (IOException e) { err = "net"; break; } catch (Exception e) { err = "no"; android.util.Log.w("PrayerClock", "brain " + e.getClass().getSimpleName()); }
    }
    try { return new JSONObject().put("err", err); } catch (Exception e) { return new JSONObject(); }
  }

  /** Looks something up on the web. Google lets its free plan do that with these models only. {"text", "q"} or {"err"}. */
  static JSONObject look(String key, String q, String how) {
    String err = "no";
    try {
      JSONObject body = new JSONObject().put("systemInstruction", new JSONObject("{\"parts\":[{}]}")).put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", new JSONArray().put(new JSONObject().put("text", q)))))
          .put("tools", new JSONArray().put(new JSONObject().put("google_search", new JSONObject()))).put("generationConfig", new JSONObject().put("maxOutputTokens", 400));
      body.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).put("text", how);
      for (String m : new String[] {"gemini-2.5-flash-lite", "gemini-2.5-flash"}) {
        HttpURLConnection c = (HttpURLConnection) new URL(from + m + ":generateContent").openConnection();
        try {
          c.setConnectTimeout(4000);
          c.setReadTimeout(15000);
          c.setInstanceFollowRedirects(false);
          c.setRequestMethod("POST");
          c.setRequestProperty("Content-Type", "application/json");
          c.setRequestProperty("x-goog-api-key", key);
          c.setDoOutput(true);
          byte[] b = body.toString().getBytes(StandardCharsets.UTF_8);
          c.setFixedLengthStreamingMode(b.length);
          try (OutputStream o = c.getOutputStream()) { o.write(b); }
          int s = c.getResponseCode();
          if (s != 200) { android.util.Log.w("PrayerClock", "look answered " + s); err = s == 429 ? "busy" : "no"; continue; }
          JSONObject a = new JSONObject(new String(Net.all(c.getInputStream(), 2_000_000), StandardCharsets.UTF_8)).getJSONArray("candidates").getJSONObject(0);
          StringBuilder t = new StringBuilder();
          JSONArray p = a.getJSONObject("content").getJSONArray("parts");
          for (int i = 0; i < p.length(); i++) if (!p.getJSONObject(i).optBoolean("thought")) t.append(p.getJSONObject(i).optString("text"));
          JSONObject g = a.optJSONObject("groundingMetadata");
          JSONArray w = g == null ? null : g.optJSONArray("webSearchQueries");
          if (t.toString().trim().isEmpty()) continue;
          return new JSONObject().put("text", t.toString().trim()).put("q", w == null || w.length() == 0 ? q : w.optString(0));
        } finally { c.disconnect(); }
      }
    } catch (IOException e) { err = "net"; } catch (Exception e) { android.util.Log.w("PrayerClock", "look " + e.getClass().getSimpleName()); }
    try { return new JSONObject().put("err", err); } catch (Exception e) { return new JSONObject(); }
  }

  private static JSONObject one(String key, String model, JSONObject body, Bit so) throws Exception {
    boolean fine = false;
    HttpURLConnection c = (HttpURLConnection) new URL(from + model + ":streamGenerateContent?alt=sse").openConnection();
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
      if (s != 200) {
        InputStream in = c.getErrorStream();
        String t = in == null ? "" : new String(Net.all(in, 500_000), StandardCharsets.UTF_8);
        android.util.Log.w("PrayerClock", "brain answered " + s);
        String e = s == 401 || s == 403 || s == 400 && t.contains("API_KEY") || s == 400 && t.toLowerCase(java.util.Locale.ROOT).contains("api key") ? "key" : s == 429 || s == 404 || s >= 500 ? "busy" : "no";
        return new JSONObject().put("err", e);
      }
      StringBuilder out = new StringBuilder();
      try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
        for (String l; (l = r.readLine()) != null && out.length() < 20_000; ) {
          if (!l.startsWith("data:")) continue;
          JSONArray q = new JSONObject(l.substring(5)).optJSONArray("candidates");
          JSONObject say = q == null || q.length() == 0 ? null : q.getJSONObject(0).optJSONObject("content");
          JSONArray p = say == null ? null : say.optJSONArray("parts");
          int had = out.length();
          for (int i = 0; p != null && i < p.length(); i++) if (!p.getJSONObject(i).optBoolean("thought")) out.append(p.getJSONObject(i).optString("text"));
          if (out.length() > had) so.so(out.toString());
        }
      } catch (IOException | org.json.JSONException e) { if (out.length() < 20) throw e; }
      fine = true;
      return out.toString().trim().isEmpty() ? new JSONObject().put("err", "no") : new JSONObject().put("text", out.toString().trim());
    } finally { if (!fine) c.disconnect(); } // otherwise the line stays open for the next question
  }
}
