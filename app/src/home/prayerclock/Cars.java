package home.prayerclock;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/** The owner's two cars, through the same services as the makers' own phone apps: "gm" is the Corvette, "dodge" the Charger.
    Sign-ins stay in the tablet's locked storage; the page only hears whether a car is connected and what became of an order.
    An order goes out once and is never repeated by itself: a second start or unlock must come from the owner.
    How the two services are asked was learned from the open projects OnStarJS (MIT) and py-uconnect (Apache-2.0). */
final class Cars {
  interface Safe { String get(); void put(String v); }
  interface Out { void run(String js); }

  /** Why something did not work, in words for the owner. */
  static final class No extends Exception { final String kind; No(String kind, String m) { super(m); this.kind = kind; } }

  // changed only in the test build
  static String LOGIN = "https://login-us.dodge.com", TOKEN = "https://authz.sdpr-02.fcagcv.com", COGNITO = "https://cognito-identity.us-east-1.amazonaws.com", API = "https://channels.sdpr-02.fcagcv.com", MFA = "https://mfa.fcl-02.fcagcv.com";
  static String GMIN = "https://custlogin.gm.com", GMAPI = "https://na-mobile-api.gm.com";
  static long EVERY = 3000, WAIT = 100_000;

  private static final String LOGIN_KEY = "4_dSRvo6ZIpp8_St7BF9VHGA", API_KEY = "OgNqp2eAv84oZvMrXPIzP8mR8a6d9bVm1aaH9LqU", MFA_KEY = "fNQO6NjR1N6W0E5A6sTzR3YY4JGbuPv48Nj9aZci";
  private static final String FLOW = "/gmb2cprod.onmicrosoft.com/B2C_1A_SEAMLESS_MOBILE_SignUpOrSignIn/oauth2/v2.0/", CLIENT = "3ff30506-d242-4bed-835b-422bf992622e", BACK = "msauth.com.gm.myChevrolet://auth";
  private static final String BROWSER = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

  private final Safe safe;
  private final Out out;
  private final Map<String, ExecutorService> line = new HashMap<>();
  private final Map<String, String> busy = new HashMap<>();
  private JSONObject all = new JSONObject();

  Cars(Safe safe, Out out) {
    this.safe = safe;
    this.out = out;
    try { all = new JSONObject(safe.get()); } catch (Exception e) { /* none yet */ }
    for (String c : new String[] {"gm", "dodge"}) line.put(c, Executors.newSingleThreadExecutor());
  }

  static boolean known(String c) { return "gm".equals(c) || "dodge".equals(c); }
  private synchronized JSONObject car(String c) { JSONObject o = all.optJSONObject(c); return o == null ? new JSONObject() : o; }
  /** Changes some of what is kept about a car; null takes it away. A car that was signed out meanwhile stays away. */
  private synchronized void keep(String c, Object... kv) {
    try {
      JSONObject o = all.optJSONObject(c);
      if (o == null) return;
      for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
      safe.put(all.toString());
    } catch (Exception e) { /* not possible */ }
  }
  private synchronized void make(String c, JSONObject o) throws Exception { all.put(c, o); safe.put(all.toString()); }

  /** What the page may know. */
  synchronized JSONObject state() {
    JSONObject r = new JSONObject();
    try {
      for (String c : new String[] {"gm", "dodge"}) {
        JSONObject o = car(c);
        r.put(c, new JSONObject().put("in", o.has("vin")).put("ended", o.optBoolean("ended")).put("lock", o.optString("lock")).put("lockAt", o.optLong("lockAt")).put("told", o.optBoolean("told"))
            .put("run", o.optBoolean("run")).put("runAt", o.optLong("runAt")).put("busy", busy.getOrDefault(c, "")).put("said", o.optString("said")));
      }
    } catch (Exception e) { /* not possible */ }
    return r;
  }
  private void show() { out.run("window.Cars&&Cars.state(" + state() + ")"); }

  // --- asked by the page ---

  /** lock, unlock, start or stop. The app itself has checked the owner's PIN before "unlock" comes here. */
  void go(String c, String what) {
    synchronized (this) {
      if (!known(c) || !Arrays.asList("lock", "unlock", "start", "stop").contains(what)) return;
      if (busy.containsKey(c)) { tell(c, what, "busy", ""); return; }
      busy.put(c, what);
    }
    show();
    line.get(c).execute(() -> {
      String how = "ok", why = "";
      try {
        if (!car(c).has("vin")) throw new No("in", "");
        if (car(c).optBoolean("ended")) throw new No("ended", "");
        if (c.equals("gm")) gmDo(what); else dodgeDo(what);
        long now = System.currentTimeMillis();
        if (what.endsWith("lock")) keep(c, "lock", what.equals("lock") ? "locked" : "unlocked", "lockAt", now, "told", true);
        else keep(c, "run", what.equals("start"), "runAt", now);
      } catch (No e) {
        how = e.kind; why = String.valueOf(e.getMessage());
        if (how.equals("ended")) keep(c, "ended", true);
      } catch (Exception e) { how = "odd"; why = e.getClass().getSimpleName(); }
      synchronized (this) { busy.remove(c); }
      android.util.Log.i("PrayerClock", "car " + c + " " + what + " " + how);
      show();
      tell(c, what, how, why);
    });
  }
  private void tell(String c, String what, String how, String why) { out.run("window.Cars&&Cars.done(" + JSONObject.quote(c) + "," + JSONObject.quote(what) + "," + JSONObject.quote(how) + "," + JSONObject.quote(clean(why)) + ")"); }
  /** Something a service said, short and plain enough to read out. */
  static String clean(String s) { s = String.valueOf(s).replaceAll("[^A-Za-z0-9 .,'()-]", " ").replaceAll("\\s+", " ").trim(); return s.length() > 120 ? s.substring(0, 120) : s; }

  void out(String c) {
    if (!known(c)) return;
    synchronized (this) { all.remove(c); safe.put(all.toString()); if (c.equals("dodge")) { aws = null; pinToken = null; } else { gmToken = null; } }
    show();
  }

  /** Dodge: is it locked, does it run? Chevrolet does not say, so for that car the page shows the last order. */
  void look() {
    if (!car("dodge").has("vin") || car("dodge").optBoolean("ended")) return;
    line.get("dodge").execute(() -> { try { dodgeLook(); show(); } catch (No e) { if (e.kind.equals("ended")) { keep("dodge", "ended", true); show(); } } catch (Exception e) { /* the last known stays */ } });
  }

  private void step(String c, String s, String m) { out.run("window.Cars&&Cars.step(" + JSONObject.quote(c) + "," + JSONObject.quote(s) + "," + JSONObject.quote(m) + ")"); }

  // --- asking ---

  private static final class Said {
    int status; String text = "";
    JSONObject json() { try { return new JSONObject(text); } catch (Exception e) { return new JSONObject(); } }
  }
  /** Sends something, once: a body of a known length is never sent again by Android itself when the line breaks.
      order: something for the car was on its way, so when no answer comes nobody knows whether the car got it. */
  private static Said ask(String method, String url, Map<String, String> head, byte[] body, List<String> jar, boolean order) throws No {
    HttpURLConnection c = null;
    boolean on = false;
    try {
      c = (HttpURLConnection) new URL(url).openConnection();
      c.setConnectTimeout(15000);
      c.setReadTimeout(30000);
      c.setInstanceFollowRedirects(false);
      c.setUseCaches(false);
      c.setRequestMethod(method);
      c.setRequestProperty("Connection", "close");
      for (Map.Entry<String, String> h : head.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
      if (jar != null && !jar.isEmpty()) c.setRequestProperty("Cookie", String.join("; ", jar));
      if (body != null) {
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(body.length);
        try (OutputStream o = c.getOutputStream()) { on = true; o.write(body); }
      }
      Said r = new Said();
      r.status = c.getResponseCode();
      InputStream in = r.status >= 400 ? c.getErrorStream() : c.getInputStream();
      if (in != null) r.text = new String(Net.all(in, 5_000_000), StandardCharsets.UTF_8);
      if (jar != null) for (Map.Entry<String, List<String>> h : c.getHeaderFields().entrySet()) if ("set-cookie".equalsIgnoreCase(h.getKey())) for (String v : h.getValue()) {
        String one = v.split(";")[0], name = one.split("=")[0] + "=";
        jar.removeIf(x -> x.startsWith(name));
        jar.add(one);
      }
      return r;
    } catch (IOException e) { throw new No(order && on ? "late" : "net", e.getClass().getSimpleName()); } finally { if (c != null) c.disconnect(); }
  }
  private static Said post(String url, Map<String, String> h, String body, List<String> jar, boolean order) throws No { return ask("POST", url, h, utf(body), jar, order); }
  private static String form(String... kv) { StringBuilder b = new StringBuilder(); try { for (int i = 0; i < kv.length; i += 2) b.append(i > 0 ? "&" : "").append(kv[i]).append('=').append(URLEncoder.encode(kv[i + 1], "UTF-8")); } catch (Exception e) { /* UTF-8 is there */ } return b.toString(); }
  private static byte[] utf(String s) { return s.getBytes(StandardCharsets.UTF_8); }
  private static void rest() throws No { try { Thread.sleep(EVERY); } catch (InterruptedException e) { throw new No("late", ""); } }

  // --- Dodge ---

  private String[] aws; // key, secret, session, account
  private long awsUntil, pinUntil;
  private String pinToken;

  void dodgeIn(String mail, String pass, String pin) {
    line.get("dodge").execute(() -> {
      JSONObject before = car("dodge");
      try {
        step("dodge", "wait", "Signing in to Dodge…");
        aws = null; pinToken = null;
        dodgeLogin(mail, pass);
        step("dodge", "wait", "Looking for your car…");
        Said r = dodge("GET", API, API_KEY, "/v4/accounts/{uid}/vehicles/?brand=ALL&sdp=ALL&stage=ALL", null, false);
        good(r);
        JSONArray l = r.json().optJSONArray("vehicles");
        JSONObject v = pickDodge(l);
        if (v == null) throw new No("none", l == null || l.length() == 0 ? "Dodge let this tablet in, but shows no car on this account." : "Dodge shows " + l.length() + " cars on this account, but none is a Charger.");
        JSONArray s = v.optJSONArray("services");
        JSONArray can = new JSONArray();
        for (int i = 0; s != null && i < s.length(); i++) { JSONObject x = s.optJSONObject(i); if (x != null && "true".equals(x.optString("serviceEnabled"))) can.put(x.optString("service")); }
        JSONObject o = new JSONObject().put("mail", mail).put("pass", pass).put("pin", pin).put("vin", v.getString("vin")).put("sdp", v.optString("sdp").matches("[A-Za-z0-9_]{1,20}") ? v.optString("sdp") : "ignite").put("can", can);
        make("dodge", o);
        /* tries the car's PIN now, not when the owner is in a hurry; it only asks for a permission and does nothing to the car */
        try { dodgePin(); } catch (No e) { if (e.kind.equals("pin")) { undo("dodge", before); throw e; } }
        step("dodge", "ok", "");
        show();
        try { dodgeLook(); show(); } catch (Exception e) { /* later */ }
      } catch (No e) { step("dodge", "no", e.kind.equals("ended") ? "Dodge did not accept this email and password." + (clean(e.getMessage()).isEmpty() ? "" : " It said: " + clean(e.getMessage())) : e.kind.equals("pin") ? "The sign-in works, but Dodge did not accept the PIN. Check it before you try again: too many wrong tries lock it." : e.kind.equals("net") ? "Could not reach Dodge. Check the tablet's internet connection." : clean(e.getMessage())); }
      catch (Exception e) { step("dodge", "no", "Something went wrong: " + e.getClass().getSimpleName()); }
    });
  }
  private synchronized void undo(String c, JSONObject before) { try { if (before.has("vin")) all.put(c, before); else all.remove(c); safe.put(all.toString()); } catch (Exception e) { /* not possible */ } }

  static JSONObject pickDodge(JSONArray l) {
    JSONObject one = null;
    int dodges = 0;
    for (int i = 0; l != null && i < l.length(); i++) {
      JSONObject v = l.optJSONObject(i);
      if (v == null || !v.optString("vin").matches("[A-HJ-NPR-Z0-9]{17}")) continue;
      if ((v.optString("modelDescription") + " " + v.optString("model") + " " + v.optString("nickname")).toLowerCase(Locale.ROOT).contains("charger")) return v;
      if (v.optString("make").equalsIgnoreCase("dodge")) { dodges++; one = v; }
    }
    return dodges == 1 ? one : null; // never a guess between two
  }

  private void dodgeLogin(String mail, String pass) throws Exception {
    List<String> jar = new ArrayList<>();
    Map<String, String> h = new HashMap<>();
    h.put("User-Agent", BROWSER);
    ask("GET", LOGIN + "/accounts.webSdkBootstrap?" + form("apiKey", LOGIN_KEY), h, null, jar, false);
    h.put("Content-Type", "application/x-www-form-urlencoded");
    String base = form("targetEnv", "jssdk", "loginMode", "standard", "sdk", "js_latest", "authMode", "cookie", "sdkBuild", "12234", "format", "json", "APIKey", LOGIN_KEY);
    JSONObject r = gigya(post(LOGIN + "/accounts.login", h, base + "&" + form("loginID", mail, "password", pass, "sessionExpiration", "300", "include", "profile,data,emails,subscriptions,preferences"), jar, false));
    String uid = r.optString("UID"), t = r.optJSONObject("sessionInfo") == null ? "" : r.getJSONObject("sessionInfo").optString("login_token");
    if (!uid.matches("[A-Za-z0-9_-]{8,80}") || t.isEmpty()) throw new No("odd", "Dodge answered in a way this tablet does not know yet.");
    r = gigya(post(LOGIN + "/accounts.getJWT", h, base + "&" + form("login_token", t, "fields", "profile.firstName,profile.lastName,profile.email,country,locale,data.disclaimerCodeGSDP"), jar, false));
    Said s = post(TOKEN + "/v2/cognito/identity/token", heads(API_KEY), new JSONObject().put("gigya_token", r.optString("id_token")).toString(), null, false);
    good(s);
    r = s.json();
    Map<String, String> a = new HashMap<>();
    a.put("Content-Type", "application/x-amz-json-1.1");
    a.put("X-Amz-Target", "AWSCognitoIdentityService.GetCredentialsForIdentity");
    s = post(COGNITO + "/", a, new JSONObject().put("IdentityId", r.optString("IdentityId")).put("Logins", new JSONObject().put("cognito-identity.amazonaws.com", r.optString("Token"))).toString(), null, false);
    good(s);
    JSONObject k = s.json().optJSONObject("Credentials");
    if (k == null) throw new No("odd", "Dodge answered in a way this tablet does not know yet.");
    awsUntil = (long) (k.optDouble("Expiration", 0) * 1000) - 5 * 60_000;
    aws = new String[] {k.getString("AccessKeyId"), k.getString("SecretKey"), k.getString("SessionToken"), uid};
    pinToken = null;
  }
  private static JSONObject gigya(Said s) throws No {
    JSONObject r = s.json();
    if (s.status >= 500 || s.status == 429 || !r.has("statusCode")) throw new No("odd", "Dodge's sign-in is not answering right now. Try again later.");
    int e = r.optInt("errorCode");
    if (e == 0 && r.optInt("statusCode") == 200) return r;
    if (e == 403048 || e >= 500000) throw new No("odd", "Dodge's sign-in is busy right now. Try again later.");
    throw new No("ended", r.optString("errorDetails", r.optString("errorMessage")));
  }
  private static void good(Said s) throws No {
    if (s.status >= 200 && s.status < 300) return;
    JSONObject r = s.json();
    throw new No(s.status == 429 || s.status >= 500 ? "down" : "no", r.optString("debugMsg", r.optString("message", "It answered " + s.status + ".")));
  }
  private static Map<String, String> heads(String key) {
    Map<String, String> h = new TreeMap<>();
    h.put("User-Agent", BROWSER);
    h.put("Content-Type", "application/json");
    h.put("x-clientapp-name", "CWP");
    h.put("x-clientapp-version", "1.0");
    h.put("x-originator-type", "web");
    h.put("clientrequestid", UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT).substring(0, 16));
    h.put("x-api-key", key);
    h.put("locale", "en_us");
    return h;
  }

  private Said dodge(String method, String at, String key, String path, JSONObject body, boolean order) throws Exception {
    if (aws == null || System.currentTimeMillis() > awsUntil) { JSONObject o = car("dodge"); if (!o.has("pass")) throw new No("ended", ""); dodgeLogin(o.getString("mail"), o.getString("pass")); }
    path = path.replace("{uid}", aws[3]);
    byte[] b = body == null ? new byte[0] : utf(body.toString());
    Map<String, String> h = heads(key);
    h.putAll(sign(method, new URL(at + path), b, aws[0], aws[1], aws[2], "us-east-1", "execute-api", Instant.now()));
    Said s = ask(method, at + path, h, body == null ? null : b, null, order);
    if (s.status == 401 || s.status == 403) aws = null; // a new sign-in next time
    return s;
  }

  /** Amazon's way of signing a request (Signature Version 4), with the address sent exactly as it is signed. */
  static Map<String, String> sign(String method, URL u, byte[] body, String key, String secret, String session, String region, String service, Instant now) throws Exception {
    String t = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC).format(now), day = t.substring(0, 8), scope = day + "/" + region + "/" + service + "/aws4_request";
    TreeMap<String, String> s = new TreeMap<>();
    s.put("host", u.getHost() + (u.getPort() > 0 ? ":" + u.getPort() : ""));
    s.put("x-amz-date", t);
    if (session != null) s.put("x-amz-security-token", session);
    StringBuilder h = new StringBuilder();
    for (Map.Entry<String, String> e : s.entrySet()) h.append(e.getKey()).append(':').append(e.getValue()).append('\n');
    String names = String.join(";", s.keySet());
    String q = u.getQuery() == null ? "" : u.getQuery();
    String[] parts = q.split("&");
    Arrays.sort(parts);
    String canon = method + "\n" + (u.getPath().isEmpty() ? "/" : u.getPath()) + "\n" + String.join("&", parts) + "\n" + h + "\n" + names + "\n" + hex(sha(body));
    byte[] k = mac(mac(mac(mac(utf("AWS4" + secret), day), region), service), "aws4_request");
    Map<String, String> r = new HashMap<>();
    r.put("X-Amz-Date", t);
    if (session != null) r.put("X-Amz-Security-Token", session);
    r.put("Authorization", "AWS4-HMAC-SHA256 Credential=" + key + "/" + scope + ", SignedHeaders=" + names + ", Signature=" + hex(mac(k, "AWS4-HMAC-SHA256\n" + t + "\n" + scope + "\n" + hex(sha(utf(canon))))));
    return r;
  }
  private static byte[] sha(byte[] b) throws Exception { return MessageDigest.getInstance("SHA-256").digest(b); }
  private static byte[] mac(byte[] k, String s) throws Exception { Mac m = Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(k, "HmacSHA256")); return m.doFinal(utf(s)); }
  private static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }

  private String dodgePin() throws Exception {
    if (pinToken != null && System.currentTimeMillis() < pinUntil) return pinToken;
    JSONObject o = car("dodge");
    if (o.optBoolean("badPin")) throw new No("pin", ""); // never the same wrong PIN twice: that would lock it
    Said s = dodge("POST", MFA, MFA_KEY, "/v1/accounts/{uid}/" + o.optString("sdp", "ignite") + "/pin/authenticate/", new JSONObject().put("pin", Base64.getEncoder().encodeToString(utf(o.optString("pin")))), false);
    if (s.status == 429 || s.status >= 500) throw new No("down", "");
    String t = s.json().optString("token");
    if (s.status >= 400 || t.isEmpty()) { keep("dodge", "badPin", true); throw new No("pin", ""); }
    long ms = s.json().optLong("expiry");
    pinToken = t;
    pinUntil = System.currentTimeMillis() + ms - 15_000;
    return t;
  }
  private boolean can(String s) { JSONArray l = car("dodge").optJSONArray("can"); for (int i = 0; l != null && i < l.length(); i++) if (s.equals(l.optString(i))) return true; return false; }

  private void dodgeDo(String what) throws Exception {
    String c = what.equals("lock") ? "RDL" : what.equals("unlock") ? "RDU" : what.equals("start") ? "REON" : "REOFF";
    /* a car that only warms itself up, such as an electric one, has that instead of an engine to start */
    if (c.startsWith("REO") && !can(c)) { String p = what.equals("start") ? "ROPRECOND" : "ROPRECOND_OFF"; if (can(p)) c = p; }
    if (!can(c)) throw new No("cannot", "");
    String pin = dodgePin(), v = "/vehicles/" + car("dodge").getString("vin") + "/";
    Said s = dodge("POST", API, API_KEY, "/v1/accounts/{uid}" + v + "remote/", new JSONObject().put("command", c).put("pinAuth", pin), true);
    good(s);
    JSONObject r = s.json();
    String id = r.optString("correlationId"), st = r.optString("responseStatus", r.optString("requestStatus"));
    if (bad(st) || !id.matches("[A-Za-z0-9._-]{4,100}")) throw new No("no", r.optString("debugMsg", r.optString("message")));
    List<String> at = new ArrayList<>(Arrays.asList("last-status/", "status/"));
    for (long end = System.currentTimeMillis() + WAIT; System.currentTimeMillis() < end; ) {
      rest();
      for (String e : new ArrayList<>(at)) try {
        s = dodge("GET", API, API_KEY, "/v1/accounts/{uid}" + v + "remote/" + id + "/" + e, null, false);
        if (s.status == 404) { at.remove(e); continue; }
        r = s.json();
        st = r.optString("status", r.optString("responseStatus"));
        if (done(st)) return;
        if (bad(st)) throw new No("no", r.optString("debugMsg", r.optString("message")));
      } catch (No x) { if (x.kind.equals("no")) throw x; /* otherwise it is asked again until the time is over */ }
      try {
        JSONObject n = dodge("GET", API, API_KEY, "/v1/accounts/{uid}" + v + "notifications/", null, false).json().optJSONObject("notifications");
        JSONArray l = n == null ? null : n.optJSONArray("items");
        for (int i = 0; l != null && i < l.length(); i++) {
          JSONObject x = l.optJSONObject(i);
          if (x == null || !id.equals(x.optString("correlationId")) || x.optJSONObject("notification") == null || x.getJSONObject("notification").optJSONObject("data") == null) continue;
          st = x.getJSONObject("notification").getJSONObject("data").optString("status");
          if (done(st)) return;
          if (bad(st)) throw new No("no", "");
        }
      } catch (No x) { if (x.kind.equals("no")) throw x; }
    }
    throw new No("late", "");
  }
  static boolean done(String s) { return Arrays.asList("success", "succeeded", "completed", "complete").contains(s.toLowerCase(Locale.ROOT)); }
  static boolean bad(String s) { return Arrays.asList("fail", "failure", "failed", "error", "rejected", "timeout").contains(s.toLowerCase(Locale.ROOT)); }

  private void dodgeLook() throws Exception {
    Said s = dodge("GET", API, API_KEY, "/v1/accounts/{uid}/vehicles/" + car("dodge").getString("vin") + "/remote/status/", null, false);
    good(s);
    JSONObject r = s.json(), d = r.optJSONObject("doors"), e = r.optJSONObject("engine"), v = r.optJSONObject("evRunning");
    long at = r.optLong("timestamp"), now = System.currentTimeMillis();
    if (at <= 0 || at > now) at = now;
    JSONObject o = car("dodge");
    if (d != null) {
      int in = 0, open = 0;
      for (Iterator<String> i = d.keys(); i.hasNext(); ) { JSONObject x = d.optJSONObject(i.next()); String t = x == null ? "" : x.optString("status"); if (t.equals("LOCKED")) in++; else if (t.equals("UNLOCKED")) open++; }
      /* what the car said before the last order is old news */
      if (in + open > 0 && at > o.optLong("lockAt")) keep("dodge", "lock", open > 0 ? "unlocked" : "locked", "lockAt", at, "told", false);
    }
    String t = (e == null ? "" : e.optString("status")) + " " + (v == null ? "" : v.optString("status"));
    if ((t.contains("ON") || t.contains("OFF")) && at > o.optLong("runAt")) keep("dodge", "run", t.contains("ON"), "runAt", t.contains("ON") && o.optBoolean("run") ? o.optLong("runAt") : at);
  }

  // --- Chevrolet ---

  private String gmToken, verifier, stamp;
  private long gmUntil;
  private static String random() { byte[] b = new byte[32]; new SecureRandom().nextBytes(b); return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }

  /** Chevrolet's own sign-in page. The owner types there; this app never sees the password. */
  String gmPage() throws Exception {
    verifier = random();
    stamp = random();
    return GMIN + FLOW + "authorize?" + form("client_id", CLIENT, "response_type", "code", "redirect_uri", BACK, "scope", "https://gmb2cprod.onmicrosoft.com/" + CLIENT + "/Test.Read openid profile offline_access",
        "code_challenge", Base64.getUrlEncoder().withoutPadding().encodeToString(sha(utf(verifier))), "code_challenge_method", "S256", "bundleID", "com.gm.myChevrolet", "mode", "dark",
        "evar25", "mobile_mychevrolet_chevrolet_us_app_launcher_sign_in_or_create_account", "channel", "lightreg", "ui_locales", "en-US", "brand", "chevrolet", "state", stamp);
  }
  static boolean gmBack(String url) { return url.toLowerCase(Locale.ROOT).startsWith("msauth.com.gm.mychevrolet:"); }
  /** Pages the sign-in may show: only Chevrolet's own. */
  static boolean gmMay(String scheme, String host) { host = String.valueOf(host).toLowerCase(Locale.ROOT); if (GMIN.startsWith("http://")) return true; for (String a : new String[] {"gm.com", "chevrolet.com", "onstar.com"}) if (host.equals(a) || host.endsWith("." + a)) return "https".equals(scheme); return false; }

  void gmIn(String code, String state) {
    line.get("gm").execute(() -> {
      try {
        step("gm", "wait", "Looking for your car…");
        if (code == null || verifier == null || !String.valueOf(stamp).equals(state)) throw new No("odd", "Chevrolet did not finish the sign-in. Try it once more.");
        String v = verifier;
        verifier = stamp = null;
        JSONObject r = gmTokens("grant_type", "authorization_code", "client_id", CLIENT, "code", code, "redirect_uri", BACK, "code_verifier", v);
        JSONObject o = new JSONObject().put("ms", r.getString("access_token")).put("msUntil", System.currentTimeMillis() + r.optLong("expires_in", 600) * 1000).put("refresh", r.optString("refresh_token")).put("device", UUID.randomUUID().toString());
        gmToken = null;
        String vin = gmVin(gmTrade(o));
        make("gm", o.put("vin", vin));
        step("gm", "ok", "");
        show();
      } catch (No e) { step("gm", "no", e.kind.equals("net") ? "Could not reach Chevrolet. Check the tablet's internet connection." : e.kind.equals("ended") ? "Chevrolet did not accept the sign-in. Try it once more." : clean(e.getMessage()).isEmpty() ? "Chevrolet is not answering right now. Try again later." : clean(e.getMessage())); }
      catch (Exception e) { step("gm", "no", "Something went wrong: " + e.getClass().getSimpleName()); }
    });
  }
  private static Map<String, String> plain() { Map<String, String> h = new HashMap<>(); h.put("Content-Type", "application/x-www-form-urlencoded"); h.put("Accept", "application/json"); return h; }
  private JSONObject gmTokens(String... kv) throws Exception {
    Said s = post(GMIN + FLOW + "token", plain(), form(kv), null, false);
    JSONObject r = s.json();
    if (s.status == 200 && r.has("access_token")) return r;
    /* only a clear no ends the sign-in; a blocked or broken answer may pass */
    if (s.status == 400 && r.optString("error").equals("invalid_grant") || s.status == 401) throw new No("ended", "");
    throw new No("down", "Chevrolet is not letting this tablet in right now. Try again in a few hours.");
  }
  /** The sign-in is traded for a key to the cars, which lasts about half an hour. */
  private String gmTrade(JSONObject o) throws Exception {
    Said s = post(GMAPI + "/sec/authz/v3/oauth/token", plain(), form("grant_type", "urn:ietf:params:oauth:grant-type:token-exchange", "subject_token", o.getString("ms"), "subject_token_type", "urn:ietf:params:oauth:token-type:access_token", "scope", "onstar gmoc user_trailer user msso priv", "device_id", o.getString("device")), null, false);
    JSONObject r = s.json();
    if (s.status == 401) throw new No("ended", "");
    if (s.status != 200 || !r.has("access_token")) throw new No("down", "Chevrolet is not letting this tablet in right now. Try again later.");
    gmToken = r.getString("access_token");
    gmUntil = System.currentTimeMillis() + r.optLong("expires_in", 600) * 1000 - 5 * 60_000;
    return gmToken;
  }
  static String gmVin(String token) throws No {
    List<String> l = new ArrayList<>();
    try {
      JSONArray v = new JSONObject(new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8)).optJSONArray("vehs");
      for (int i = 0; v != null && i < v.length(); i++) { String x = v.getJSONObject(i).optString("vin").toUpperCase(Locale.ROOT); if (x.matches("[A-HJ-NPR-Z0-9]{17}")) l.add(x); }
    } catch (Exception e) { /* none */ }
    for (String x : l) if (x.startsWith("1G1Y")) return x; // a Corvette
    if (l.size() == 1) return l.get(0);
    throw new No("none", l.isEmpty() ? "Chevrolet let this tablet in, but shows no car on this account." : "Chevrolet shows " + l.size() + " cars on this account, but none is a Corvette.");
  }
  private String gmKey() throws Exception {
    if (gmToken != null && System.currentTimeMillis() < gmUntil) return gmToken;
    JSONObject o = car("gm");
    if (System.currentTimeMillis() > o.optLong("msUntil") - 60_000) {
      if (o.optString("refresh").isEmpty()) throw new No("ended", "");
      JSONObject r = gmTokens("grant_type", "refresh_token", "client_id", CLIENT, "refresh_token", o.getString("refresh"));
      keep("gm", "ms", r.getString("access_token"), "msUntil", System.currentTimeMillis() + r.optLong("expires_in", 600) * 1000, "refresh", r.optString("refresh_token", o.getString("refresh")));
    }
    return gmTrade(car("gm"));
  }
  private Map<String, String> gmHeads() throws Exception {
    Map<String, String> h = new HashMap<>();
    h.put("Accept", "application/json");
    h.put("Accept-Language", "en-US");
    h.put("appversion", "myOwner-chevrolet-android-8.23.0-0");
    h.put("locale", "en-US");
    h.put("Content-Type", "application/json; charset=UTF-8");
    h.put("User-Agent", "myOwner App");
    h.put("push-request", "allow");
    h.put("Authorization", "Bearer " + gmKey());
    return h;
  }

  private void gmDo(String what) throws Exception {
    String vin = car("gm").getString("vin"), c = what.equals("stop") ? "cancelStart" : what, body = what.equals("lock") ? "{\"lockDoorRequest\":{\"delay\":0}}" : what.equals("unlock") ? "{\"unlockDoorRequest\":{\"delay\":0}}" : "{}";
    boolean old = car("gm").optBoolean("v1");
    String now = GMAPI + "/veh/cmd/v3/" + c + "/" + vin, was = GMAPI + "/api/v1/account/vehicles/" + vin + "/commands/" + c;
    Said s;
    try { s = post(old ? was : now, gmHeads(), body, null, true); } catch (No e) { said(what, null, e.getMessage()); throw e; }
    /* some cars know only the older way; a 400 means that nothing was sent to the car */
    if (!old && s.status == 400) { said(what, s, "new way"); Said o = post(was, gmHeads(), body, null, true); if (o.status < 300) { s = o; keep("gm", "v1", true); } }
    /* the key was too old and nothing was done: once more with a new one */
    if (s.status == 401) { gmToken = null; s = post(car("gm").optBoolean("v1") ? was : now, gmHeads(), body, null, true); }
    said(what, s, "");
    if (s.status == 401) { gmToken = null; throw new No("ended", ""); }
    if (s.status == 403) throw new No("plan", "");
    if (s.status == 429 || s.status >= 500) throw new No("down", "");
    if (s.status >= 400) throw new No("no", why(s.json()));
    /* Chevrolet took it. From here on trouble with asking how it went says nothing about the car. */
    String at = "";
    for (long end = System.currentTimeMillis() + WAIT; ; ) {
      JSONObject r = s == null ? new JSONObject() : s.json();
      if (r.optJSONObject("commandResponse") != null) r = r.getJSONObject("commandResponse");
      String st = r.optString("status");
      if (done(st)) return;
      if (bad(st)) throw new No("no", why(r));
      String next = r.isNull("url") ? null : place(r.optString("url"));
      if (next != null) at = next;
      if (at.isEmpty()) throw new No("sent", "");
      if (System.currentTimeMillis() > end) throw new No("late", "");
      rest();
      try { s = ask("GET", at, gmHeads(), null, null, false); said(what, s, "asking how it went"); if (s.status >= 400 && s.status < 500 && s.status != 429 && s.status != 401) throw new No("sent", ""); if (s.status >= 400) { if (s.status == 401) gmToken = null; s = null; } }
      catch (No e) { if (e.kind.equals("sent")) throw e; s = null; }
    }
  }
  /** Where to ask how it went, however Chevrolet writes the address: whole, without https, or only its end. Null when it is not Chevrolet's: the key to the car goes nowhere else. */
  static String place(String url) {
    try {
      String u = url.trim();
      if (u.isEmpty()) return null;
      if (u.startsWith("//")) u = "https:" + u;
      else if (u.matches("[A-Za-z0-9.-]+\\.gm\\.com(:443)?/.*")) u = "https://" + u;
      if (GMAPI.startsWith("https:") && u.startsWith("http://")) u = "https://" + u.substring(7).replaceFirst("^([^/:]+):80(?=/)", "$1");
      u = new URL(new URL(GMAPI + "/"), u).toString();
      return ours(u) ? u : null;
    } catch (Exception e) { return null; }
  }
  static boolean ours(String url) {
    try {
      URL u = new URL(url), g = new URL(GMAPI);
      int a = u.getPort() < 0 ? u.getDefaultPort() : u.getPort(), b = g.getPort() < 0 ? g.getDefaultPort() : g.getPort();
      return u.getUserInfo() == null && u.getProtocol().equals(g.getProtocol()) && a == b && (u.getHost().equals(g.getHost()) || g.getHost().endsWith("gm.com") && u.getHost().endsWith(".gm.com"));
    } catch (Exception e) { return false; }
  }
  /** The shape of Chevrolet's last answer, for Settings, so that a photo of it helps when something fails. No car number, no key, no names. */
  private void said(String what, Said s, String how) {
    StringBuilder b = new StringBuilder(what).append(how == null || how.isEmpty() ? "" : ", " + how).append(": ");
    if (s == null) b.append("the line broke"); else { b.append(s.status).append(' '); shape(b, s.json(), 0); if (s.json().length() == 0) b.append(s.text.length()).append(" letters"); }
    keep("gm", "said", b.length() > 420 ? b.substring(0, 420) : b.toString());
  }
  static void shape(StringBuilder b, JSONObject o, int deep) {
    for (Iterator<String> i = o.keys(); i.hasNext(); ) {
      String k = i.next();
      Object v = o.opt(k);
      b.append(hide(k)).append('=');
      if (v instanceof JSONObject && deep < 2) { b.append('('); shape(b, (JSONObject) v, deep + 1); b.append(") "); }
      else if (v instanceof JSONObject || v instanceof JSONArray) b.append("… ");
      else if (k.toLowerCase(Locale.ROOT).matches(".*(status|url|code|type|message|description|error).*")) b.append(hide(String.valueOf(v))).append(' ');
      else b.append(o.isNull(k) ? "null " : "… ");
    }
  }
  private static String hide(String s) { s = s.replaceAll("[A-Za-z0-9_-]*[0-9][A-Za-z0-9_-]{6,}|[A-Za-z0-9_-]{6,}[0-9][A-Za-z0-9_-]*", "#").replaceAll("\\S+@\\S+", "#"); return s.length() > 130 ? s.substring(0, 130) : s; }
  private static String why(JSONObject r) {
    JSONObject e = r.optJSONObject("error");
    if (e == null && r.optJSONObject("body") != null) e = r.optJSONObject("body").optJSONObject("error");
    return e != null ? e.optString("description", e.optString("message")) : r.optString("message", r.optString("error"));
  }

}
