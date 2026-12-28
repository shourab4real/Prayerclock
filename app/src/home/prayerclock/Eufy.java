package home.prayerclock;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The owner's own eufy account, asked once: which cameras there are, and the keys to talk with the HomeBase at home (Box.java).
 * After that the cameras are watched over the home Wi-Fi, without eufy's service. The password is never kept.
 * The way the service talks was learned from the open project eufy-sdk (Apache-2.0, mega-yfue).
 */
final class Eufy {
  interface Safe { String get(); void put(String v); }

  /** What eufy answered, in words for the owner. */
  static final class Refused extends Exception {
    final int code, status;
    Refused(int code, int status, String m) { super(m); this.code = code; this.status = status; }
  }

  static String TEST = ""; // a pretend service, for tests on a computer
  private static final String APP_KEY = "2500a7d5617812f9d52515b2c8f20a3d", LIFE_KEY = "118c12c81e211149304bd70a0c071d01";
  static String SERVICE = "04c5c00c4f8d1197cc7c3167c52bf7acb054d722f0ef08dcd7e0883236e0d72a3868d9750cb47fa4619248f3d83f0f662671dadc6e2d31c2f41db0161651c7c076";

  private final Safe safe;
  private final String phone, system;
  private JSONObject s; // everything kept: the token, the cameras, the keys
  private String key = "", ident = "", lifeKey = "", lifeIdent = "";
  private String mail = "", pass = "", picture = ""; // only while signing in
  private boolean half; // signed in, but a code is still needed

  Eufy(Safe safe, String phone, String system) {
    this.safe = safe; this.phone = phone; this.system = system;
    try { s = new JSONObject(safe.get()); } catch (Exception e) { s = new JSONObject(); }
    known = s.optJSONArray("cams");
    key = s.optString("key"); ident = s.optString("ident");
  }

  synchronized boolean in() { return s.has("token") && !half; }
  synchronized void out() { s = new JSONObject(); key = ident = lifeKey = lifeIdent = mail = pass = picture = ""; half = false; known = null; safe.put(""); }

  private volatile JSONArray known; // read by the screen, which must not wait for a sign-in
  List<Box.Cam> cams() {
    List<Box.Cam> l = new ArrayList<>();
    JSONArray a = known;
    for (int i = 0; a != null && i < a.length(); i++) {
      JSONObject o = a.optJSONObject(i);
      Box.Cam c = new Box.Cam();
      c.sn = o.optString("sn"); c.name = o.optString("name"); c.model = o.optString("model"); c.box = o.optString("box"); c.did = o.optString("did"); c.account = o.optString("account"); c.lan = o.optString("lan");
      c.channel = o.optInt("channel"); c.ability = o.optInt("ability");
      l.add(c);
    }
    return l;
  }

  private void keep() throws Exception { s.put("key", key).put("ident", ident); safe.put(s.toString()); }

  // --- signing in: "ok", "code" (sent by email), or "picture" (a picture with letters to type) ---

  synchronized JSONObject signIn(String mail, String pass, String country) throws Exception {
    out();
    this.mail = mail.trim(); this.pass = pass;
    byte[] id = new byte[8];
    new SecureRandom().nextBytes(id);
    s.put("device", Box.hex(id)).put("country", country.length() == 2 ? country : "US");
    return login("", "");
  }
  synchronized JSONObject code(String code) throws Exception { return login(code.trim(), ""); }
  synchronized JSONObject letters(String letters) throws Exception { return login("", letters.trim()); }

  private JSONObject login(String code, String letters) throws Exception {
    if (mail.isEmpty()) throw new Refused(0, 0, "Please type your email and password again.");
    if (!s.has("region")) place();
    if (key.isEmpty()) exchange(false);
    JSONObject r;
    try {
      String host = host("passport"), p = pass;
      if (post(host, "/passport/validate_email", new JSONObject().put("email", mail), false).optString("enc_text").equals("sha2")) p = Box.hex(MessageDigest.getInstance("SHA-256").digest(pass.trim().getBytes(StandardCharsets.UTF_8)));
      KeyPair k = pair();
      byte[] shared = Box.agree(k.getPrivate(), point(SERVICE));
      Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
      c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(shared, "AES"), new IvParameterSpec(shared, 0, 16));
      JSONObject b = new JSONObject().put("email", mail).put("password", b64(c.doFinal(p.getBytes(StandardCharsets.UTF_8)))).put("ab", s.optString("country"))
          .put("client_secret_info", new JSONObject().put("public_key", hex(k.getPublic()))).put("verify_code", code).put("login_id", "");
      if (code.isEmpty()) b.put("answer", letters).put("captcha_id", letters.isEmpty() ? "" : picture);
      r = post(host, "/passport/login", b, half);
    } catch (Refused e) {
      if (e.code == 26502 && !s.optBoolean("moved")) { s.put("moved", true); s.remove("region"); key = ""; return login(code, letters); }
      if (e.code != 100032 && e.code != 100033) throw e;
      JSONObject c = post(host("passport"), "/passport/generate/captcha", new JSONObject(), false);
      picture = c.optString("captcha_id");
      return new JSONObject().put("step", "picture").put("image", c.optString("item")).put("again", e.code == 100033);
    }
    String user = text(r, "ap_cloud_user_id", "user_id", "userId"), token = text(r, "auth_token", "token");
    if (user.isEmpty() || token.isEmpty()) throw new Refused(0, 200, "eufy did not finish the sign-in");
    s.put("user", user).put("own", text(r, "user_id", "userId", "ap_cloud_user_id")).put("token", token);
    JSONObject fa = r.optJSONObject("fa_info");
    if (code.isEmpty() && fa != null && !fa.optString("info").isEmpty() && !fa.isNull("info")) {
      half = true;
      post(host("push"), "/app/sendmsg/verify_code", new JSONObject().put("biz_type", 1004).put("message_type", 2).put("transaction", String.valueOf(System.currentTimeMillis())), true);
      return new JSONObject().put("step", "code");
    }
    half = false;
    pass = picture = "";
    exchange(false); // once more, now that eufy knows who asks
    find();
    mail = "";
    return new JSONObject().put("step", "ok");
  }

  /** Which of eufy's two regions the account lives in. */
  private void place() throws Exception {
    JSONObject d = reply(http("https://mega-us-pr.eufy.com/passport/estimate_domain", new JSONObject().put("ab", s.optString("country")).put("mode", 1).toString(), head("application/json")));
    String all = d.toString(), life = "";
    JSONObject p = d.optJSONObject("product_domains");
    if (p != null) life = p.optString("eufy_security");
    s.put("region", all.contains("-eu-") ? "eu-pr" : "us-pr").put("life", life.isEmpty() ? "security-app.eufylife.com" : life);
  }

  /** All cameras that hang on a HomeBase, and how to reach it. */
  synchronized void find() throws Exception {
    Map<String, JSONObject> all = new LinkedHashMap<>();
    List<JSONObject> asks = new ArrayList<>(Collections.singletonList(new JSONObject()));
    Exception last = null;
    int good = 0;
    try {
      JSONArray h = post(host("house"), "/app/house/get_house_list", new JSONObject(), true).optJSONArray("house_infos");
      for (int i = 0; h != null && i < h.length(); i++) asks.add(new JSONObject().put("house_id", h.getJSONObject(i).optString("house_id")));
    } catch (Refused e) { if (e.status == 401) throw e; }
    for (JSONObject a : asks) try {
      JSONArray d = post(host("house"), "/app/house/get_devs_list", a, true).optJSONArray("devices");
      good++;
      for (int i = 0; d != null && i < d.length(); i++) if (!d.getJSONObject(i).optString("device_sn").isEmpty()) all.put(d.getJSONObject(i).optString("device_sn"), d.getJSONObject(i));
    } catch (Refused e) { if (e.status == 401) throw e; last = e; }
    if (good == 0 && last != null) throw last;
    JSONArray cams = new JSONArray();
    for (JSONObject d : all.values()) {
      String sn = d.optString("device_sn"), model = d.optString("device_model"), box = text(d, "parent_sn", "station_sn");
      if (!all.containsKey(box)) box = sn;
      JSONObject b = all.get(box);
      if (b == null) b = d;
      if (!model.matches("T8(1|2|4|6|B|E|P|W).*") || b.optString("p2p_did").split("-").length != 3) continue;
      JSONObject m = b.optJSONObject("member");
      String account = s.optString("user");
      if (m != null && !m.optString("admin_user_id").isEmpty() && m.optInt("member_type") != 2 && m.optString("member_user_id").equals(account)) account = m.optString("admin_user_id");
      String able = param(b, 1103);
      if (!able.matches("[+-]?\\d{1,9}")) able = param(d, 1103);
      cams.put(new JSONObject().put("sn", sn).put("name", text(d, "device_name", "device_alias_name", "alias_name")).put("model", model)
          .put("box", box).put("did", b.optString("p2p_did")).put("account", account).put("lan", near(b)).put("channel", d.optInt("device_channel")).put("ability", able.matches("[+-]?\\d{1,9}") ? Integer.parseInt(able) : 0));
    }
    s.put("cams", cams);
    known = cams;
    keep();
  }

  /** The key the HomeBase asked for, kept from then on. Asked of eufy only the first time. */
  synchronized String secret(Box.Cam c, int id, boolean newer, boolean anew) throws Exception {
    String name = c.account + "_" + id + (newer ? "e" : "r");
    JSONObject k = s.optJSONObject("keys");
    if (k == null) s.put("keys", k = new JSONObject());
    if (!anew && !k.optString(name).isEmpty()) return k.optString(name);
    Object r = postAny(s.optString("life"), "/v3/app/cipher/get_ciphers", new JSONObject().put("cipher_ids", new JSONArray().put(id)).put("user_id", c.account).put(newer ? "station_sn" : "sn", c.box), true);
    JSONArray a = r instanceof JSONArray ? (JSONArray) r : r instanceof JSONObject ? ((JSONObject) r).optJSONArray(((JSONObject) r).has("ciphers") ? "ciphers" : "data") : null;
    String v = a == null || a.length() == 0 ? "" : a.getJSONObject(0).optString(newer ? "ecc_private_key" : "private_key");
    if (!v.isEmpty()) { k.put(name, v); keep(); }
    return v;
  }

  private static String param(JSONObject d, int type) {
    JSONArray a = d.optJSONArray("params");
    for (int i = 0; a != null && i < a.length(); i++) { JSONObject p = a.optJSONObject(i); if (p != null && p.optInt("param_type") == type) return p.optString("param_value"); }
    return "";
  }
  /** The box's address at home, as it last told eufy. */
  private static String near(JSONObject d) {
    String best = "";
    long when = -1;
    JSONArray a = d.optJSONArray("params");
    for (int i = 0; a != null && i < a.length(); i++) { JSONObject p = a.optJSONObject(i); if (p != null && home(p.optString("param_value")) && p.optLong("update_time") > when) { best = p.optString("param_value"); when = p.optLong("update_time"); } }
    for (String k : new String[] {"local_ip", "ip_addr"}) if (best.isEmpty() && home(d.optString(k))) best = d.optString(k);
    return best;
  }
  private static boolean home(String s) { if (!s.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return false; String[] n = s.split("\\."); return Net.homeAddress(Integer.parseInt(n[0]), Integer.parseInt(n[1])); }
  private static String text(JSONObject o, String... names) { for (String n : names) if (!o.isNull(n) && !o.optString(n).isEmpty()) return o.optString(n); return ""; }

  // --- how the service wants to be spoken to ---

  private String host(String service) { return "app-" + service + "-" + s.optString("region") + ".eufy.com"; }

  private Map<String, String> head(String type) {
    Map<String, String> h = new LinkedHashMap<>();
    String v = "6.0.41_26142", c = s.optString("country");
    for (String[] x : new String[][] {{"app-name", "eufy_mega"}, {"app-version", v}, {"app_version", v}, {"os-type", "android"}, {"os_type", "android"}, {"os-version", system}, {"os_version", system}, {"phone-model", phone}, {"phone_model", phone},
        {"model-type", "PHONE"}, {"country", c}, {"ab_code", c}, {"openudid", s.optString("device")}, {"language", "en"}, {"test-flag", "false"}, {"timezone", TimeZone.getDefault().getID()}, {"user-agent", "PrayerClock"}, {"accept", "application/json"}, {"content-type", type}}) h.put(x[0], x[1]);
    return h;
  }
  private void sign(Map<String, String> h) throws Exception {
    if (!s.has("token")) return;
    h.put("x-auth-token", s.optString("token")); h.put("authorization", s.optString("token"));
    h.put("gtoken", Box.hex(MessageDigest.getInstance("MD5").digest(s.optString("own").getBytes(StandardCharsets.UTF_8))));
  }
  private static void stamp(Map<String, String> h, String id, String with, String body) throws Exception {
    String t = String.valueOf(System.currentTimeMillis() / 1000), once = UUID.randomUUID().toString().replace("-", "");
    h.put("x-encryption-info", "algo_ecdh"); h.put("x-replay-info", "replay"); h.put("x-key-ident", id); h.put("x-request-ts", t); h.put("x-request-once", once);
    h.put("x-signature", Box.hex(Box.mac(with.getBytes(StandardCharsets.UTF_8), (t + "+" + once + "+" + body).getBytes(StandardCharsets.UTF_8))));
  }

  /** Both sides make the same key out of each other's open half. */
  private void exchange(boolean life) throws Exception {
    String start = life ? LIFE_KEY : APP_KEY, id = UUID.randomUUID().toString().replace("-", "");
    KeyPair k = pair();
    String mine = seal(hex(k.getPublic()), start);
    Map<String, String> h = head("application/json");
    stamp(h, id, start, mine);
    if (!half) sign(h);
    JSONObject r = reply(http("https://" + (life ? s.optString("life") + "/v3" : host("openapi")) + "/openapi/oauth/key/exchange", new JSONObject().put("client_public_key", mine).toString(), h));
    String got = Box.hex(Box.agree(k.getPrivate(), point(new String(open(r.getString("server_public_key"), start), StandardCharsets.UTF_8)))).substring(0, 32);
    if (life) { lifeKey = got; lifeIdent = id; } else { key = got; ident = id; }
  }

  private JSONObject post(String host, String path, JSONObject body, boolean mine) throws Exception { Object o = postAny(host, path, body, mine); return o instanceof JSONObject ? (JSONObject) o : new JSONObject(); }

  private Object postAny(String host, String path, JSONObject body, boolean mine) throws Exception {
    boolean life = host.contains("eufylife");
    Refused last = null;
    for (int round = 0; round < 2; round++) {
      if (life ? lifeKey.isEmpty() : key.isEmpty()) exchange(life);
      String with = life ? lifeKey : key;
      for (String type : life ? new String[] {"text/plain", "application/json"} : new String[] {"application/json", "text/plain"}) {
        String b = seal(body.toString(), with);
        Map<String, String> h = head(type);
        stamp(h, life ? lifeIdent : ident, with, b);
        if (mine) sign(h);
        Reply r = http("https://" + host + path, b, h);
        JSONObject o;
        try { o = new JSONObject(r.text); } catch (Exception e) { last = new Refused(0, r.status, "eufy answered " + r.status); continue; }
        Object d = o.opt("data");
        if (r.status == 200 && o.optInt("code", -1) == 0) {
          if (!(d instanceof String) || ((String) d).isEmpty()) return d == null ? new JSONObject() : d;
          byte[] x = open((String) d, with);
          if (x.length > 18 && x[0] == 0x1f && (x[1] & 255) == 0x8b) x = Net.all(new GZIPInputStream(new java.io.ByteArrayInputStream(x)), 20_000_000);
          return new org.json.JSONTokener(new String(x, StandardCharsets.UTF_8)).nextValue();
        }
        last = new Refused(o.optInt("code"), r.status, words(o.optString("msg"), o.optInt("code"), r.status));
        if (!(r.status == 403 && last.code == 4416 || last.code == 10000 || r.status == 400)) break;
      }
      if (last.code != 4404 && last.status != 463 && last.status != 403) break;
      if (life) lifeKey = ""; else key = "";
    }
    throw last;
  }

  private static String words(String m, int code, int status) {
    if (status == 401) return "The eufy sign-in has ended. Please sign in again.";
    return "eufy said: " + (m.isEmpty() ? "no" : m.replaceAll("(?i)token\\s*[=:]\\s*\\S+", "").trim()) + " (" + code + ")";
  }

  private static final class Reply { int status; String text = ""; }
  private static Reply http(String url, String body, Map<String, String> h) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL(TEST.isEmpty() ? url : TEST + url.replace("https://", "/")).openConnection();
    try {
      c.setConnectTimeout(20_000); c.setReadTimeout(20_000); c.setUseCaches(false); c.setInstanceFollowRedirects(false); c.setRequestMethod("POST"); c.setDoOutput(true);
      for (Map.Entry<String, String> e : h.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
      byte[] b = body.getBytes(StandardCharsets.UTF_8);
      try (OutputStream o = c.getOutputStream()) { o.write(b); }
      Reply r = new Reply();
      r.status = c.getResponseCode();
      InputStream in = r.status >= 400 ? c.getErrorStream() : c.getInputStream();
      if (in != null) r.text = new String(Net.all(in, 20_000_000), StandardCharsets.UTF_8);
      return r;
    } finally { c.disconnect(); }
  }
  private static JSONObject reply(Reply r) throws Exception {
    JSONObject o;
    try { o = new JSONObject(r.text); } catch (Exception e) { throw new Refused(0, r.status, "eufy answered " + r.status); }
    if (r.status != 200 || o.optInt("code", -1) != 0 || o.optJSONObject("data") == null) throw new Refused(o.optInt("code"), r.status, words(o.optString("msg"), o.optInt("code"), r.status));
    return o.getJSONObject("data");
  }

  private static KeyPair pair() throws Exception { KeyPairGenerator g = KeyPairGenerator.getInstance("EC"); g.initialize(new ECGenParameterSpec("secp256r1")); return g.generateKeyPair(); }
  private static String hex(PublicKey k) { ECPoint w = ((ECPublicKey) k).getW(); return "04" + Box.hex(Box.fixed(w.getAffineX(), 32)) + Box.hex(Box.fixed(w.getAffineY(), 32)); }
  private static PublicKey point(String hex) throws Exception {
    AlgorithmParameters p = AlgorithmParameters.getInstance("EC");
    p.init(new ECGenParameterSpec("secp256r1"));
    return KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(new java.math.BigInteger(hex.substring(2, 66), 16), new java.math.BigInteger(hex.substring(66, 130), 16)), p.getParameterSpec(ECParameterSpec.class)));
  }
  private static String b64(byte[] b) { return Base64.getEncoder().encodeToString(b); }
  private static String seal(String m, String key) throws Exception {
    byte[] iv = new byte[16];
    new SecureRandom().nextBytes(iv);
    Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
    c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(Box.unhex(key), "AES"), new IvParameterSpec(iv));
    return b64(Box.join(iv, c.doFinal(m.getBytes(StandardCharsets.UTF_8))));
  }
  private static byte[] open(String m, String key) throws Exception {
    byte[] b = Base64.getDecoder().decode(m);
    Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
    c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(Box.unhex(key), "AES"), new IvParameterSpec(b, 0, 16));
    return c.doFinal(b, 16, b.length - 16);
  }
}
