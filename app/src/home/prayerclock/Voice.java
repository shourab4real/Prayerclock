package home.prayerclock;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.MediaPlayer;
import android.net.ConnectivityManager;
import android.os.*;
import android.speech.*;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.io.File;
import java.util.*;
import org.json.JSONArray;

/** Turns speech into words and answers into speech, with what the tablet already has.
    While it waits for its name it uses only the recognizer that works inside the tablet, so what is said in the room is not
    sent anywhere; the page throws away everything without the name. */
final class Voice implements RecognitionListener {
  interface Page { void run(String js); }
  private final Activity a;
  private final Page page;
  private final Handler ui = new Handler(Looper.getMainLooper());

  Voice(Activity a, Page p) { this.a = a; page = p; mute = a.getSharedPreferences("clock-voice", 0).getBoolean("mute", false); only = a.getSharedPreferences("clock-voice", 0).getBoolean("only2", false); Called.limit = Called.LIMITS[easy()]; }

  // --- speaking: answers are made into sound once and kept, so the short ones start at once ---

  private static final String GOOGLE = "com.google.android.tts";
  private TextToSpeech mouth;
  private boolean speaks, talking;
  private String voice = "";
  private final List<String> later = new ArrayList<>();
  private String wanted; // being made into sound, to be played as soon as it is ready
  private MediaPlayer player;
  private int turn;

  private void mouth() {
    if (mouth != null) return;
    TextToSpeech.OnInitListener ready = ok -> ui.post(() -> {
      if (ok != TextToSpeech.SUCCESS || mouth == null) { later.clear(); if (talking) done(); return; }
      speaks = true;
      mouth.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
      mouth.setLanguage(Locale.US);
      pick();
      List<String> l = new ArrayList<>(later);
      later.clear();
      for (String s : l) make(s);
    });
    boolean google = false;
    try { a.getPackageManager().getPackageInfo(GOOGLE, 0); google = true; } catch (Exception e) { /* the tablet's own voice */ }
    mouth = google ? new TextToSpeech(a, ready, GOOGLE) : new TextToSpeech(a, ready);
    mouth.setSpeechRate(1.06f);
    mouth.setOnUtteranceProgressListener(new UtteranceProgressListener() {
      @Override public void onStart(String id) { if (id.startsWith("live")) ui.post(() -> { if (id.equals(live)) { ui.removeCallbacks(slow); log("voice starts"); } }); }
      @Override public void onStop(String id, boolean cut) { ui.post(() -> { if (!id.startsWith("live")) made(id, false); }); }
      @Override public void onDone(String id) { ui.post(() -> made(id, true)); }
      @Override public void onError(String id) { ui.post(() -> made(id, false)); }
    });
  }
  private boolean online() { ConnectivityManager c = a.getSystemService(ConnectivityManager.class); return c != null && c.getActiveNetwork() != null; }
  /** English voices, the most natural first. The ones made online sound the most like a person. */
  private List<android.speech.tts.Voice> voices() {
    List<android.speech.tts.Voice> l = new ArrayList<>();
    try {
      for (android.speech.tts.Voice v : mouth.getVoices())
        if (v.getLocale() != null && "en".equals(v.getLocale().getLanguage()) && !v.getName().endsWith("-language") && !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) l.add(v);
    } catch (Exception e) { /* none */ }
    l.sort(Comparator.comparingInt((android.speech.tts.Voice v) -> (v.isNetworkConnectionRequired() ? 0 : 1000) + (Locale.US.getCountry().equals(v.getLocale().getCountry()) ? 0 : 500) - v.getQuality() / 10 + liked(v.getName())).thenComparing(android.speech.tts.Voice::getName));
    return l;
  }
  private static int liked(String n) { String[] k = {"-tpf-", "-iom-", "-sfg-", "-tpd-", "-iob-", "-iol-", "-tpc-", "-iog-"}; for (int i = 0; i < k.length; i++) if (n.contains(k[i])) return i; return 20; }
  private void pick() {
    android.speech.tts.Voice best = null, local = null;
    List<android.speech.tts.Voice> l = voices();
    for (android.speech.tts.Voice v : l) { if (best == null || v.getName().equals(voice)) best = v; if (local == null && !v.isNetworkConnectionRequired()) local = v; }
    if (best != null && best.isNetworkConnectionRequired() && !online() && local != null) best = local;
    if (best != null) mouth.setVoice(best);
    chosen = best == null ? "" : best.getName();
    this.local = false;
    JSONArray n = new JSONArray();
    for (android.speech.tts.Voice v : l) n.put(v.getName());
    page.run("Voice.voices(" + n + "," + org.json.JSONObject.quote(best == null ? "" : best.getName()) + ")");
  }
  void use(String name) { voice = name == null ? "" : name; mouth(); if (speaks) pick(); }
  private File file(String s) {
    File d = new File(a.getCacheDir(), "said");
    d.mkdirs();
    return new File(d, Integer.toHexString((s + chosen).hashCode()) + "-" + s.length() + ".wav");
  }
  /** Ahead of time, for what it says all the time. */
  void ready(JSONArray l) { mouth(); for (int i = 0; l != null && i < l.length(); i++) if (speaks) make(l.optString(i)); else later.add(l.optString(i)); }
  private final Map<String, String> making = new HashMap<>();
  private String chosen = ""; // the voice everything kept was said with
  private void make(String s) {
    if (local) pick();
    File f = file(s);
    if (f.length() > 100) { if (s.equals(wanted)) play(f); return; }
    if (making.containsValue(s)) return;
    String id = "u" + ++turn;
    making.put(id, s);
    if (mouth.synthesizeToFile(s, new Bundle(), new File(f.getPath() + id), id) != TextToSpeech.SUCCESS) made(id, false);
  }
  private void made(String id, boolean ok) {
    if (id.startsWith("live")) { if (id.equals(live) && talking) { if (ok || local) done(); else live(saying, true); } return; }
    String s = making.remove(id);
    if (s == null || mouth == null) return;
    File f = file(s), t = new File(f.getPath() + id);
    if (ok) { trim(t); ok = t.renameTo(f); }
    if (!s.equals(wanted)) return;
    if (ok) play(f); else live(s, true);
  }
  /** Takes the silence off both ends, so it answers and listens sooner. */
  private static void trim(File f) {
    try {
      byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
      if (b.length < 2000 || b[36] != 'd' || b[37] != 'a' || b[22] != 1 || b[34] != 16) return;
      int rate = b[24] & 255 | (b[25] & 255) << 8 | (b[26] & 255) << 16, from = 44, to = b.length / 2 * 2 - 2;
      while (to > from && Math.abs((short) (b[to] & 255 | b[to + 1] << 8)) < 260) to -= 2;
      while (from < to && Math.abs((short) (b[from] & 255 | b[from + 1] << 8)) < 260) from += 2;
      if (to <= from) return;
      from = Math.max(44, from - rate / 20 * 2);
      to = Math.min(b.length / 2 * 2, to + rate / 8 * 2);
      int n = to - from;
      byte[] o = new byte[44 + n];
      System.arraycopy(b, 0, o, 0, 44);
      System.arraycopy(b, from, o, 44, n);
      for (int i = 0; i < 4; i++) { o[4 + i] = (byte) (36 + n >> 8 * i); o[40 + i] = (byte) (n >> 8 * i); }
      java.nio.file.Files.write(f.toPath(), o);
    } catch (Exception e) { /* played as it is */ }
  }
  /** The voice needs the internet and it is slow or gone: use one that is on the tablet. */
  private void live(String s, boolean inside) {
    ui.removeCallbacks(slow);
    wanted = null;
    saying = s;
    if (s == null) { done(); return; }
    if (inside && !local) { local = true; for (android.speech.tts.Voice v : voices()) if (!v.isNetworkConnectionRequired()) { mouth.setVoice(v); break; } ui.postDelayed(better, 60_000); }
    live = "live" + ++turn;
    if (mouth.speak(s, TextToSpeech.QUEUE_FLUSH, null, live) != TextToSpeech.SUCCESS) { done(); return; }
    if (!local) ui.postDelayed(slow, 1300);
  }
  private String live = "", saying; // what is being said while it is made
  private final List<String> after = new ArrayList<>();
  /** The rest of an answer, right behind what is being said now. */
  void more(JSONArray l) {
    for (int i = 0; l != null && i < l.length(); i++) {
      String s = l.optString(i);
      if (s.isEmpty()) continue;
      if (!talking) say(s);
      else if (saying == null || !after.isEmpty()) after.add(s);
      else { live = "live" + ++turn; saying = s; if (mouth.speak(s, TextToSpeech.QUEUE_ADD, null, live) != TextToSpeech.SUCCESS) { done(); return; } }
    }
  }
  private boolean local; // the internet was slow: for a minute the voice inside the tablet is used
  private final Runnable better = this::better;
  private void better() { if (!speaks || !local) return; if (talking) ui.postDelayed(better, 5000); else pick(); }
  private static void log(String s) { android.util.Log.i("PrayerClock", s); }
  private void play(File f) {
    log("voice starts");
    wanted = null;
    ui.removeCallbacks(slow);
    quiet();
    try {
      player = new MediaPlayer();
      player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
      player.setDataSource(f.getPath());
      player.setOnCompletionListener(p -> done());
      player.setOnErrorListener((p, x, y) -> { done(); return true; });
      player.prepare();
      player.start();
      f.setLastModified(System.currentTimeMillis());
    } catch (Exception e) { android.util.Log.w("PrayerClock", "play", e); f.delete(); done(); }
  }
  private void quiet() { if (player != null) { player.release(); player = null; } }
  private final Runnable slow = () -> { if (speaks && (wanted != null || saying != null)) live(wanted != null ? wanted : saying, true); };
  private void done() {
    String s = saying;
    talking = false;
    wanted = saying = null;
    ui.removeCallbacks(slow);
    quiet();
    if (!after.isEmpty()) { say(after.remove(0)); return; }
    page.run("Voice.spoken()");
    tend();
    if (s != null && !local && speaks && s.length() < 60 && !s.matches(".*\\d.*")) make(s); // it may say this one again
  }
  void say(String s) {
    talking = true;
    wanted = s;
    saying = null;
    tend();
    mouth();
    ui.removeCallbacks(slow);
    /* what was made before starts at once; anything new is said while it is being made */
    if (!speaks) { ui.postDelayed(slow, 2200); later.add(s); }
    else { File f = file(s); if (f.length() > 100) play(f); else if (making.containsValue(s)) ui.postDelayed(slow, 900); else { quiet(); live(s, false); } }
    tidy();
  }
  private void tidy() {
    File[] l = new File(a.getCacheDir(), "said").listFiles();
    if (l == null || l.length < 120) return;
    Arrays.sort(l, Comparator.comparingLong(File::lastModified));
    for (int i = 0; i < l.length - 80; i++) l[i].delete();
  }

  // --- it gets to know the way it is really called ---

  private final List<float[]> fresh = new ArrayList<>(); // how the last call sounded, until it is clear that it was one
  private int news;
  private boolean learning;
  private File heardFile(boolean yes) { return new File(a.getFilesDir(), yes ? "calls.bin" : "nots.bin"); }
  private static List<float[]> rows(File f) {
    List<float[]> l = new ArrayList<>();
    try (java.io.DataInputStream d = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.io.FileInputStream(f)))) { int n = Math.min(200, d.readInt()), w = Math.min(4000, d.readInt()); for (int i = 0; i < n; i++) { float[] r = new float[w]; for (int k = 0; k < w; k++) r[k] = d.readFloat(); l.add(r); } } catch (Exception e) { /* none yet */ }
    return l;
  }
  private static void rows(File f, List<float[]> l) {
    File t = new File(f.getPath() + ".new");
    try (java.io.DataOutputStream o = new java.io.DataOutputStream(new java.io.BufferedOutputStream(new java.io.FileOutputStream(t)))) { o.writeInt(l.size()); o.writeInt(l.get(0).length); for (float[] r : l) for (float v : r) o.writeFloat(v); } catch (Exception e) { return; }
    t.renameTo(f);
  }
  /** yes: it was really called, and a call missed just before it counts too. Otherwise it only sounded like it. */
  private static final boolean LEARNS = false; // a call that was none made it easier to wake by mistake, again and again: it keeps to what the owner taught it
  private void real(boolean yes) {
    if (!LEARNS || fresh.isEmpty() || called == null) { fresh.clear(); return; }
    List<float[]> l = new ArrayList<>(yes ? fresh : fresh.subList(0, 1));
    fresh.clear();
    news += l.size();
    boolean now = news >= 2 && !learning;
    if (now) { news = 0; learning = true; }
    Called c = called;
    new Thread(() -> {
      android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
      Called b = null;
      try {
        List<float[]> all = rows(heardFile(yes));
        all.addAll(l);
        while (all.size() > (yes ? 60 : 30)) all.remove(0);
        rows(heardFile(yes), all);
        if (now) { Called base = Called.kept(numbers(), taughtFile().exists() ? taughtFile() : mine()); List<float[]> y = rows(heardFile(true)), n = rows(heardFile(false)); if (base != null && !y.isEmpty()) b = base.better(y, rows(lessons()), n); if (b != null) { if (!taughtFile().exists()) java.nio.file.Files.copy(mine().toPath(), taughtFile().toPath()); b.keep(mine()); } log("knows its name better: " + (b != null) + " from " + y.size() + " and " + n.size()); }
      } catch (Exception e) { android.util.Log.w("PrayerClock", "better", e); }
      Called d = b;
      ui.post(() -> { if (now) learning = false; if (d == null || called != c) return; called = d; lendName(); if (talk == null && !teaching) { stopMic(); tend(); } });
    }, "better").start();
  }
  /** What it learned by itself goes; its name sounds again as the owner taught it. */
  private void asTaught() { try { if (taughtFile().length() > 0) java.nio.file.Files.copy(taughtFile().toPath(), mine().toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); taughtFile().delete(); heardFile(true).delete(); heardFile(false).delete(); } catch (Exception e) { log("not as taught"); } }
  private File lessons() { return new File(a.getFilesDir(), "lessons.bin"); }
  private File taughtFile() { return new File(a.getFilesDir(), "taught.bin"); } // as it was taught, before it learned more by itself
  private void forgetCalls() { heardFile(true).delete(); heardFile(false).delete(); taughtFile().delete(); lessons().delete(); fresh.clear(); news = 0; }

  // --- Tablet 2 hears for this one too ---

  private Link link;
  private boolean far; // the talk now gets its sound from there
  private volatile Talk farTalk;
  private volatile List<byte[]> farLead; // what came until the talk was ready
  private boolean farNoisy;
  private long wokeAt, farAt;
  void link(Link l) { link = l; }
  private void tell(String t) { if (link != null) try { link.send(new org.json.JSONObject().put("t", t)); } catch (Exception e) { /* no */ } }
  /** Its name was called there first. */
  void farWake(boolean noisy) {
    if (handsOver() || talk != null || mute || !may || teaching || System.currentTimeMillis() - wokeAt < 2500 || !live().optBoolean("ok")) { tell("stop"); return; }
    farNoisy = noisy;
    farAt = System.currentTimeMillis();
    farLead = new ArrayList<>();
    log("called through Tablet 2");
    page.run("Voice.far()");
    ui.postDelayed(() -> { if (farLead != null && farTalk == null) farOver(); }, 3000);
  }
  /** On the link's own thread. */
  void farSound(byte[] b, double is, double need, boolean voice) {
    Talk t = farTalk;
    if (t != null) { t.hear(b, is, need, voice); return; }
    List<byte[]> l = farLead;
    if (l != null) synchronized (l) { if (l.size() < 700) l.add(b); }
  }
  private void farOver() { far = false; farTalk = null; farLead = null; tell("stop"); }
  void farGone() { if (far && talk != null) { endTalk(); page.run("Voice.live('end',{})"); } else farLead = null; }
  /** What Tablet 2 needs for a talk of its own; it does not keep any of it. */
  org.json.JSONObject lend() throws org.json.JSONException { return new org.json.JSONObject().put("key", key).put("kind", kind).put("ok", live().optBoolean("ok")).put("why", whyNot); }
  /** The sound of this tablet's name, so that Tablet 2 knows it too. */
  void lendName() { if (link == null) return; try { org.json.JSONObject m = new org.json.JSONObject().put("t", "name"); if (mine().length() > 0) m.put("model", Base64.getEncoder().encodeToString(java.nio.file.Files.readAllBytes(mine().toPath()))); link.send(m); } catch (Exception e) { log("name not sent"); } }

  // --- a real conversation ---

  private Talk talk;
  private int kind = -1, misses; // which of Google's live models works with this key
  private long pause; // the free share is used up, or it did not work: the ordinary way until then
  private boolean trying;
  private String whyNot = "";
  private String key = "";
  private boolean liveOn = true;
  /** For the page: may it be used now, and if not, why. */
  org.json.JSONObject live() { try { return new org.json.JSONObject().put("on", liveOn).put("ok", liveOn && kind >= 0 && !key.isEmpty() && System.currentTimeMillis() > pause).put("why", whyNot); } catch (Exception e) { return new org.json.JSONObject(); } }
  private void tellLive() { page.run("PAD.live=" + live() + ";Voice.liveIs&&Voice.liveIs()"); }
  void live(boolean on) { liveOn = on; a.getSharedPreferences("clock-voice", 0).edit().putBoolean("live", on).apply(); if (!on) endTalk(); tellLive(); if (on) findLive(0); }
  /** Finds out ahead of time which live model this key may use, so that a call never has to wait for that. */
  void liveKey(String k) { if (k.equals(key)) return; key = k; if (k.isEmpty()) { endTalk(); tellLive(); return; } android.content.SharedPreferences p = a.getSharedPreferences("clock-voice", 0); liveOn = p.getBoolean("live", true); kind = p.getInt("kind", -1); if (kind >= Talk.KINDS) kind = -1; findLive(0); }
  private void findLive(int from) {
    if (trying || key.isEmpty() || !liveOn) return;
    if (kind >= 0 && from == 0) { tellLive(); return; }
    trying = true;
    probe(from, "");
  }
  private void probe(int n, String why) {
    if (n >= Talk.KINDS) { trying = false; whyNot = why; android.util.Log.w("PrayerClock", "no live voice: " + why); tellLive(); ui.postDelayed(() -> findLive(0), 20 * 60_000); return; }
    try {
      new Talk(key, sample(""), n, null, true, (what, d) -> ui.post(() -> {
        if (what.equals("up")) { trying = false; kind = n; misses = 0; whyNot = ""; a.getSharedPreferences("clock-voice", 0).edit().putInt("kind", n).apply(); tellLive(); }
        else if (what.equals("fail")) { String w = d.optString("why"); log("live kind " + n + ": " + w); if (w.equals("net")) { trying = false; whyNot = "net"; tellLive(); ui.postDelayed(() -> findLive(0), 60_000); } else probe(n + 1, w); }
      })).start();
    } catch (Exception e) { trying = false; }
  }
  private static org.json.JSONObject sample(String voice) throws org.json.JSONException {
    org.json.JSONObject s = new org.json.JSONObject("{\"generationConfig\":{\"responseModalities\":[\"AUDIO\"]},\"tools\":[{\"functionDeclarations\":[{\"name\":\"home\",\"description\":\"Does things in the home.\",\"parameters\":{\"type\":\"OBJECT\",\"properties\":{\"commands\":{\"type\":\"ARRAY\",\"items\":{\"type\":\"STRING\"}}}}}]},{\"googleSearch\":{}}],\"realtimeInputConfig\":{\"automaticActivityDetection\":{\"disabled\":true}},\"inputAudioTranscription\":{},\"outputAudioTranscription\":{}}");
    if (!voice.isEmpty()) s.getJSONObject("generationConfig").put("speechConfig", new org.json.JSONObject("{\"voiceConfig\":{\"prebuiltVoiceConfig\":{\"voiceName\":\"" + voice.replaceAll("[^A-Za-z]", "") + "\"}}}"));
    return s;
  }
  /** Starts one: after its name (the last three seconds go along) or after a tap. */
  void talk(org.json.JSONObject setup, boolean tapped, boolean fromFar) {
    List<byte[]> lead = farLead;
    if (fromFar && lead == null) { page.run("Voice.live('end',{})"); return; }
    endTalk();
    if (mute || kind < 0 || key.isEmpty()) { page.run("Voice.live('fail',{why:'off'})"); return; }
    quiet(); after.clear(); wanted = saying = null; talking = asking = false;
    if (mouth != null && speaks) mouth.stop();
    if (tapped && !inside) drop();
    if (mic != null && ears != Ear.NAME) stopMic();
    Talk[] me = new Talk[1];
    me[0] = talk = new Talk(key, setup, kind, null, false, (what, d) -> ui.post(() -> {
      if (me[0] != talk) return;
      if (what.equals("up")) misses = 0;
      if (what.equals("do") || what.equals("end") && me[0].turns() > 1) real(true); else if (what.equals("end") && me[0].notForIt()) real(false);
      if (what.equals("fail")) { talk = null; String w = d.optString("why").toLowerCase(Locale.ROOT); broke(w); }
      if (what.equals("end")) talk = null;
      page.run("Voice.live(" + org.json.JSONObject.quote(what) + "," + d + ")");
      if (talk == null) { if (me[0] == farTalk) farOver(); tend(); }
    }));
    if (fromFar) {
      far = true;
      talk.start();
      synchronized (lead) { talk.called(new ArrayList<>(lead), farNoisy); farTalk = talk; farLead = null; }
      return;
    }
    tend();
    if (mic == null) { talk = null; page.run("Voice.live('fail',{why:'mic'})"); return; }
    mic.to(talk, tapped);
    talk.start();
  }
  private void broke(String why) {
    log("live broke: " + why);
    boolean spent = why.contains("quota") || why.contains("exhaust") || why.contains("429") || why.contains("billing");
    if (spent) { pause = System.currentTimeMillis() + 15 * 60_000; whyNot = "busy"; ui.postDelayed(this::tellLive, 15 * 60_000 + 500); }
    else if (!why.equals("net") && !why.equals("off") && ++misses >= 2) { int k = kind; kind = -1; misses = 0; whyNot = why; if (!trying) { trying = true; probe((k + 1) % Talk.KINDS, why); } }
    tellLive();
  }
  void talkDone(String id, String name, String what) { if (talk != null) talk.done(id, name, what); }
  /** One sentence in a voice, to choose from. */
  void sample(String voice, String text) {
    endTalk();
    if (kind < 0 || key.isEmpty()) return;
    try {
      Talk[] me = new Talk[1];
      org.json.JSONObject s = sample(voice);
      s.put("systemInstruction", new org.json.JSONObject().put("parts", new JSONArray().put(new org.json.JSONObject().put("text", "Say exactly what you are asked to say, warmly, and nothing else."))));
      me[0] = talk = new Talk(key, s, kind, text, false, (what, d) -> ui.post(() -> { if (me[0] == talk && (what.equals("end") || what.equals("fail"))) talk = null; }));
      talk.start();
    } catch (Exception e) { talk = null; }
  }
  private void endTalk() { Talk t = talk; talk = null; if (t != null) { t.end(); if (t == farTalk) farOver(); } }

  // --- listening ---

  private SpeechRecognizer ear;
  private boolean inside; // ear is the recognizer inside the tablet
  private Ear mic;
  private int ears; // what mic is listening for
  private Sound.Numbers numbers;
  private Called called; // the sound of its name, once the owner has taught it
  private boolean teaching, talkNow, loading;
  private final List<short[]> names5 = new ArrayList<>(), talk3 = new ArrayList<>();
  private boolean want, may, asking, plain; // wait for its name; the clock is in front; one request now; that request uses the tablet's ordinary recognizer
  private boolean fetch, busy;
  private ParcelFileDescriptor sound, next;
  private JSONArray names;
  private int bad;
  private long hold;
  private long deaf; // the recognizer has trouble until then; its name is heard without it, so the microphone stays open

  private File mine() { return new File(a.getFilesDir(), "name.bin"); }
  private File whoseFile() { return new File(a.getFilesDir(), "voice.bin"); }
  private Whose whose;
  private boolean only, claps;
  boolean knows() { return whoseFile().exists(); }
  boolean only() { return only; }
  void only(boolean on) { only = on; a.getSharedPreferences("clock-voice", 0).edit().putBoolean("only2", on).apply(); stopMic(); tend(); }
  void claps(boolean on) { if (claps == on) return; claps = on; stopMic(); tend(); }
  boolean taught() { return Called.ours(mine()); }
  /** 0: only when it is very sure, 1, 2: sooner. */
  int easy() { return a.getSharedPreferences("clock-voice", 0).getInt("easy", 1); }
  void easy(int n) { n = Math.max(0, Math.min(2, n)); a.getSharedPreferences("clock-voice", 0).edit().putInt("easy", n).apply(); Called.limit = Called.LIMITS[n]; }
  private synchronized Sound.Numbers numbers() throws java.io.IOException { if (numbers == null) numbers = new Sound.Numbers(a.getAssets().open("ear.bin")); return numbers; }
  private void load() {
    if (called != null || loading || !taught()) return;
    loading = true;
    new Thread(() -> {
      Called c = null;
      try { asTaught(); c = Called.kept(numbers(), mine()); whose = Whose.kept(whoseFile()); } catch (Exception e) { android.util.Log.w("PrayerClock", "name", e); }
      Called d = c;
      ui.post(() -> { loading = false; called = d; if (d != null) { stopMic(); tend(); } });
    }, "load").start();
  }
  /** step: "name" (say it), "talk" (read a sentence), "learn", "" (stop). */
  void teach(String step) {
    if (step.equals("name")) { names5.clear(); talk3.clear(); }
    boolean on = step.equals("name") || step.equals("talk");
    talkNow = step.equals("talk");
    if (step.equals("learn")) loading = true;
    if (on != teaching) { teaching = on; stopMic(); }
    tend();
    if (!step.equals("learn")) return;
    List<short[]> n = new ArrayList<>(names5), t = new ArrayList<>(talk3);
    names5.clear();
    talk3.clear();
    new Thread(() -> {
      Called c = null;
      try { c = Called.learn(numbers(), n, t); if (c != null) { c.keep(mine()); forgetCalls(); rows(lessons(), c.taught); c.taught = null; } Whose w = Whose.learn(numbers(), n); whose = w; if (w != null) w.keep(whoseFile()); else whoseFile().delete(); android.util.Log.i("PrayerClock", "learned in " + Called.took); } catch (Exception e) { c = null; android.util.Log.w("PrayerClock", "learn", e); }
      Called d = c;
      ui.post(() -> { loading = false; if (d != null) { called = d; lendName(); } stopMic(); tend(); page.run("PAD.mine=" + knows() + ";Voice.learned(" + (d != null) + ")"); });
    }, "learn").start();
  }
  /** Another name: what was learned about the old one goes. */
  void unlearn() { forgetCalls(); mine().delete(); whoseFile().delete(); whose = null; called = null; stopMic(); tend(); }
  private boolean odd1;
  private void clip(short[] x) {
    if (!teaching) return;
    int[] w = Called.words(x);
    boolean ok = talkNow ? w != null && w[1] - w[0] > 16000 : Called.name(x);
    /* all five have to be the same words; a cough or somebody else is asked for again, once */
    boolean odd = false;
    if (ok && !talkNow && !names5.isEmpty() && !odd1) try { double d = 99; for (short[] y : names5) d = Math.min(d, Whose.unlike(numbers(), y, x)); odd = d > 9.4; } catch (Exception e) { /* taken as it is */ }
    odd1 = odd;
    if (odd) ok = false;
    if (ok) (talkNow ? talk3 : names5).add(x);
    String why = ok ? "" : odd ? "odd" : w == null ? "soft" : talkNow || w[1] - w[0] < 16000 * .4 ? "short" : "loud";
    log("heard " + (w == null ? 0 : (w[1] - w[0]) / 16) + " ms of " + x.length / 16 + (ok ? "" : ", " + why));
    page.run("Voice.got(" + ok + "," + talkNow + ",'" + why + "')");
  }

  void wait_(boolean on, JSONArray n, boolean asked) { want = on; names = n; bad = 0; hold = 0; if (asked) fetch = true; tend(); }
  /** Only while the clock itself is showing. */
  void may(boolean on) { if (may == on) return; may = on; tend(); }

  /** While music plays here the songs would call this tablet by mistake: then its microphone stays closed, and Tablet 2, with its own name, does the listening. A tap still works. */
  private boolean tunes;
  private final Runnable tunesOver = () -> { tunes = false; tend(); };
  void music(boolean on) { ui.removeCallbacks(tunesOver); if (on) { if (!tunes) { tunes = true; log("music: Tablet 2 listens"); } tend(); } else if (tunes) ui.postDelayed(tunesOver, 12_000); }
  private boolean handsOver() { return tunes && link != null && link.here(); }
  private boolean mute;
  boolean muted() { return mute; }
  /** Muted means the microphone is closed: nothing can open it until the owner unmutes. It stays muted after a restart. */
  void mute(boolean on) {
    mute = on;
    a.getSharedPreferences("clock-voice", 0).edit().putBoolean("mute", on).commit();
    if (on) { asking = false; if (!inside) drop(); }
    tend();
  }

  /** One request, after a tap or after its name. */
  void listen(JSONArray hints) {
    if (mute) return;
    quiet();
    after.clear();
    wanted = saying = null;
    talking = false;
    asking = true;
    if (hints != null && names == null) names = hints;
    plain = !(want && can() && System.currentTimeMillis() > Math.max(hold, deaf));
    if (plain) {
      stopMic();
      boolean any = SpeechRecognizer.isRecognitionAvailable(a);
      if (!any && !(Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(a))) { asking = false; page.run("Voice.trouble('none')"); return; }
      drop();
      ear = any ? SpeechRecognizer.createSpeechRecognizer(a) : SpeechRecognizer.createOnDeviceSpeechRecognizer(a);
      inside = false;
      ear.setRecognitionListener(this);
      ear.startListening(words(false));
    } else { tend(); page.run("Voice.ready()"); }
  }
  private boolean can() { return Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(a); }
  private final Runnable again = this::tend;

  /** Opens or closes the microphone as things change. */
  private void tend() {
    ui.removeCallbacks(again);
    long now = System.currentTimeMillis();
    load();
    boolean go = !mute && (teaching || !loading && (want || talk != null || asking && !plain)) && may && !talking && !(asking && plain) && a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    if (go && talk == null && !asking && !teaching && handsOver()) go = false;
    if (go && now < hold) { ui.postDelayed(again, hold - now + 50); go = false; }
    if (!go) { stopMic(); return; }
    int job = teaching ? Ear.TEACH : asking ? Ear.ASK : Ear.NAME;
    if (mic != null && !mic.failed && ears == job) return;
    if (mic != null) stopMic();
    if (!teaching && !can() && !(called != null && kind >= 0 && !key.isEmpty())) { want = false; page.run("Voice.trouble('name')"); return; }
    Ear[] me = new Ear[1];
    ears = job;
    me[0] = mic = new Ear(job, job == Ear.NAME ? called : null, new Ear.Heard() {
      @Override public void speech(ParcelFileDescriptor p) { ui.post(() -> Voice.this.speech(me[0], p)); }
      @Override public void name(boolean trusted, boolean noisy) { ui.post(() -> { if (mic != me[0]) return; if (far || farLead != null) { if (farTalk != null && farTalk.speaking()) farTalk.interrupt(); return; } if (trusted) wokeAt = System.currentTimeMillis(); page.run("Voice.woke(" + trusted + "," + noisy + ")"); }); }
      @Override public void silent() { ui.post(() -> { if (mic == me[0]) page.run("Voice.silent()"); }); }
      @Override public void pause(boolean spoke) { ui.post(() -> { if (mic == me[0]) page.run("Voice.pause(" + spoke + ")"); }); }
      @Override public void sounded(float[] now, float[] missed) { ui.post(() -> { fresh.clear(); fresh.add(now); if (missed != null) fresh.add(missed); }); }
      @Override public void almost(String why) { ui.post(() -> { if (mic == me[0]) page.run("Voice.almost('" + why + "')"); }); }
      @Override public void claps() { ui.post(() -> { if (mic == me[0]) page.run("Voice.clap()"); }); }
      @Override public void clip(short[] x) { ui.post(() -> { if (mic == me[0]) Voice.this.clip(x); }); }
    });
    if (job == Ear.NAME && claps) mic.clap = new Clap();
    if (job == Ear.NAME && only && called != null) { mic.whose = whose; mic.numbers = numbers; }
    mic.start();
    ui.postDelayed(() -> { if (mic == me[0] && mic.failed) { mic = null; hold = System.currentTimeMillis() + 5000; tend(); } }, 1500);
  }
  private void stopMic() {
    if (talk != null && mic != null && !far) { endTalk(); page.run("Voice.live('end',{})"); }
    if (mic != null) { mic.end(); mic = null; }
    shut(next);
    next = null;
    if (inside && ear != null && busy) ear.cancel();
    if (inside) { busy = false; shut(sound); sound = null; last = null; ui.removeCallbacks(settle); ui.removeCallbacks(stuck); }
  }
  private static void shut(ParcelFileDescriptor p) { if (p != null) try { p.close(); } catch (Exception e) { /* closed */ } }
  private void drop() { if (ear != null) ear.destroy(); ear = null; busy = false; shut(sound); sound = null; }

  /** Someone started talking. */
  private void speech(Ear from, ParcelFileDescriptor p) {
    if (from != mic || talk != null && ears != Ear.NAME || Build.VERSION.SDK_INT < 33 || !can() || System.currentTimeMillis() < deaf) { shut(p); return; }
    if (busy) { shut(next); next = p; return; }
    if (ear == null || !inside) { drop(); ear = SpeechRecognizer.createOnDeviceSpeechRecognizer(a); ear.setRecognitionListener(this); inside = true; }
    sound = p;
    busy = true;
    last = null;
    told = false;
    ear.startListening(words(true).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, p).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, Ear.RATE));
    ui.removeCallbacks(stuck);
    ui.postDelayed(stuck, 16_000);
  }
  private JSONArray last; // the best words so far of this piece
  private boolean told;
  private final Runnable settle = this::finish;
  /** The page has heard enough: do not wait for the room to be quiet. */
  void enough() { if (!asking) return; if (inside) { if (last != null) finish(); } else if (ear != null) ear.stopListening(); }
  /** The recognizer gives its last words as "partial" ones, and its result is then empty: take the last words. */
  private void finish() {
    ui.removeCallbacks(settle);
    if (told) return;
    if (last == null) { if (!asking) { told = true; page.run("Voice.heard([],true)"); } return; }
    told = true;
    JSONArray l = last;
    boolean ask = asking;
    if (ask) { asking = false; ui.postDelayed(again, 50); }
    page.run((ask ? "Voice.hear(" : "Voice.heard(") + l + (ask ? ")" : ",true)"));
  }
  private final Runnable stuck = () -> { if (inside && busy) { drop(); free(); } };
  /** That piece is finished; take the one that came meanwhile. */
  private void free() {
    ui.removeCallbacks(stuck);
    busy = false;
    shut(sound);
    sound = null;
    ParcelFileDescriptor p = next;
    next = null;
    if (p != null && mic != null) speech(mic, p); else shut(p);
  }

  private Intent words(boolean offline) {
    Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
    if (offline) i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
    if (Build.VERSION.SDK_INT >= 33 && names != null) {
      ArrayList<String> h = new ArrayList<>();
      for (int k = 0; k < names.length(); k++) h.add(names.optString(k));
      i.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, h);
    }
    return i;
  }

  void hush() {
    endTalk();
    later.clear();
    after.clear();
    ui.removeCallbacks(slow);
    wanted = saying = null;
    talking = asking = false;
    quiet();
    if (mouth != null && speaks) mouth.stop();
    if (!inside && ear != null) drop();
    tend();
  }
  void end() { want = false; key = ""; hush(); stopMic(); drop(); if (mouth != null) mouth.shutdown(); mouth = null; speaks = false; ui.removeCallbacksAndMessages(null); }

  private static JSONArray list(Bundle b) { ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION); return new JSONArray(l == null ? new ArrayList<>() : l); }
  @Override public void onResults(Bundle b) {
    JSONArray l = list(b);
    boolean ask = asking, nothing = l.length() == 0 || l.optString(0).trim().isEmpty();
    bad = 0;
    if (inside) { if (!nothing) last = l; finish(); free(); return; }
    if (!ask) return;
    asking = false;
    drop();
    page.run("Voice.hear(" + l + ")");
    tend();
  }
  @Override public void onPartialResults(Bundle b) {
    JSONArray l = list(b);
    if (l.length() == 0 || l.optString(0).trim().isEmpty() || inside && told) return;
    if (inside) {
      last = l;
      ui.removeCallbacks(settle);
      if (l.length() > 1) ui.postDelayed(settle, 380); // several guesses: it thinks the sentence is over
    }
    page.run(asking ? "Voice.part(" + l + ")" : "Voice.heard(" + l + ",false)");
  }
  @Override public void onError(int e) {
    if (inside) {
      boolean none = e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
      if (!none) android.util.Log.w("PrayerClock", "ear " + e);
      if (none) finish();
      free();
      if (none) { bad = 0; return; }
      if (e == 12 || e == 13) { /* the English words are not on the tablet yet */
        if (fetch) {
          fetch = false;
          if (Build.VERSION.SDK_INT >= 33 && ear != null) try { ear.triggerModelDownload(words(true)); } catch (Exception x) { /* later */ }
          page.run("Voice.trouble('words')");
        }
        rest(30_000);
      } else if (++bad > 3) { drop(); rest(Math.min(60_000, 2000L * bad)); }
      return;
    }
    if (!asking) return;
    asking = false;
    drop();
    page.run("Voice.trouble('" + (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "quiet" : e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ? "net" : e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "may" : "" + e) + "')");
    tend();
  }
  private void rest(long ms) { long t = System.currentTimeMillis() + ms; if (called != null) { deaf = t; return; } hold = t; tend(); }
  @Override public void onReadyForSpeech(Bundle b) { if (asking && !inside) page.run("Voice.ready()"); }
  @Override public void onBeginningOfSpeech() { }
  @Override public void onRmsChanged(float v) { }
  @Override public void onBufferReceived(byte[] b) { }
  @Override public void onEndOfSpeech() { }
  @Override public void onEvent(int t, Bundle b) { }
}
