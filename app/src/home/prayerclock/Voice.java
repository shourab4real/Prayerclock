package home.prayerclock;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.*;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.*;
import org.json.JSONArray;

/** Turns speech into words and answers into speech, with what the tablet already has.
    After a tap, or after its name, it listens for one request. While it waits for its name it uses only the recognizer that
    works inside the tablet, so what is said in the room is not sent anywhere; the page throws away everything without the name. */
final class Voice implements RecognitionListener {
  interface Page { void run(String js); }
  private final Activity a;
  private final Page page;
  private SpeechRecognizer ear;
  private TextToSpeech mouth;
  private boolean speaks, listening;
  private String later;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private boolean want, may, waking, talking; // the owner wants it to wait for its name; the clock is in front; it is waiting; it is speaking
  private JSONArray names;
  private long began;
  private int quick;

  Voice(Activity a, Page p) {
    this.a = a;
    page = p;
  }
  private void mouth() {
    if (mouth != null) return;
    mouth = new TextToSpeech(a, ok -> a.runOnUiThread(() -> {
      if (ok != TextToSpeech.SUCCESS || mouth == null) { later = null; done(); return; }
      mouth.setLanguage(Locale.US);
      speaks = true;
      if (later != null) { String s = later; later = null; say(s); }
    }));
    mouth.setOnUtteranceProgressListener(new UtteranceProgressListener() {
      @Override public void onStart(String id) { }
      @Override public void onDone(String id) { a.runOnUiThread(() -> done()); }
      @Override public void onError(String id) { onDone(id); }
    });
  }
  private void done() { talking = false; page.run("Voice.spoken()"); tend(); }
  void say(String s) {
    talking = true;
    tend();
    mouth();
    if (!speaks) { later = s; return; }
    mouth.speak(s, TextToSpeech.QUEUE_FLUSH, null, "a");
  }

  void listen(JSONArray hints) {
    hush();
    mouth();
    boolean any = SpeechRecognizer.isRecognitionAvailable(a);
    if (!any && !(Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(a))) { page.run("Voice.trouble('none')"); return; }
    if (ear != null) ear.destroy();
    ear = any ? SpeechRecognizer.createSpeechRecognizer(a) : SpeechRecognizer.createOnDeviceSpeechRecognizer(a);
    ear.setRecognitionListener(this);
    Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
    if (Build.VERSION.SDK_INT >= 33 && hints != null) {
      ArrayList<String> h = new ArrayList<>();
      for (int k = 0; k < hints.length(); k++) h.add(hints.optString(k));
      i.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, h);
    }
    listening = true;
    ear.startListening(i);
  }

  // --- waiting for its name ---

  private boolean fetch; // the owner just turned it on: the tablet may ask once to download its English words
  void wait_(boolean on, JSONArray n, boolean asked) { want = on; names = n; quick = 0; if (asked) fetch = true; tend(); }
  /** Only while the clock itself is showing. */
  void may(boolean on) { if (may == on) return; may = on; quick = 0; tend(); }
  private final Runnable again = this::tend;
  private void tend() {
    ui.removeCallbacks(again);
    boolean go = want && may && !listening && !talking && a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    if (go == waking) return;
    if (!go) { waking = false; if (ear != null) ear.cancel(); return; }
    if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(a)) { want = false; page.run("Voice.trouble('name')"); return; }
    if (ear != null) ear.destroy();
    ear = SpeechRecognizer.createOnDeviceSpeechRecognizer(a);
    ear.setRecognitionListener(this);
    waking = true;
    began = System.currentTimeMillis();
    ear.startListening(name());
  }
  private Intent name() {
    Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
    if (Build.VERSION.SDK_INT >= 33) {
      /* one long session instead of starting over every few seconds */
      i.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS).putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3_600_000);
      ArrayList<String> h = new ArrayList<>();
      for (int k = 0; names != null && k < names.length(); k++) h.add(names.optString(k));
      i.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, h);
    }
    return i;
  }
  /** That session ended: start the next one, more slowly when they keep ending at once. */
  private void next(int e) {
    waking = false;
    quick = System.currentTimeMillis() - began < 1500 ? quick + 1 : 0;
    if (e == 12 || e == 13) { /* the English words are not on the tablet yet */
      if (fetch) {
        fetch = false;
        if (Build.VERSION.SDK_INT >= 33 && ear != null) try { ear.triggerModelDownload(name()); } catch (Exception x) { /* later */ }
        page.run("Voice.trouble('words')");
      }
      ui.postDelayed(again, 60_000);
    } else ui.postDelayed(again, quick < 3 ? 250 : Math.min(60_000, 1000L << Math.min(6, quick - 3)));
  }
  void hush() {
    later = null;
    talking = waking = false;
    if (mouth != null && speaks) mouth.stop();
    listening = false;
    if (ear != null) ear.cancel();
    ui.removeCallbacks(again);
    ui.postDelayed(again, 600);
  }
  void end() { want = false; hush(); ui.removeCallbacks(again); if (ear != null) ear.destroy(); if (mouth != null) mouth.shutdown(); ear = null; mouth = null; speaks = false; }

  private static JSONArray words(Bundle b) { ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION); return new JSONArray(l == null ? new ArrayList<>() : l); }
  @Override public void onResults(Bundle b) { if (waking) { page.run("Voice.heard(" + words(b) + ",true)"); next(0); return; } if (!listening) return; listening = false; page.run("Voice.hear(" + words(b) + ")"); ui.postDelayed(again, 600); }
  @Override public void onPartialResults(Bundle b) { if (waking) page.run("Voice.heard(" + words(b) + ",false)"); else if (listening) page.run("Voice.part(" + words(b) + ")"); }
  @Override public void onSegmentResults(Bundle b) { if (waking) page.run("Voice.heard(" + words(b) + ",true)"); }
  @Override public void onEndOfSegmentedSession() { if (waking) next(0); }
  @Override public void onError(int e) {
    if (waking) { next(e); return; }
    if (!listening) return;
    listening = false;
    ui.postDelayed(again, 600);
    page.run("Voice.trouble('" + (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "quiet" : e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ? "net" : e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "may" : "" + e) + "')");
  }
  @Override public void onReadyForSpeech(Bundle b) { if (listening) page.run("Voice.ready()"); }
  @Override public void onBeginningOfSpeech() { }
  @Override public void onRmsChanged(float v) { }
  @Override public void onBufferReceived(byte[] b) { }
  @Override public void onEndOfSpeech() { }
  @Override public void onEvent(int t, Bundle b) { }
}
