package home.prayerclock;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.speech.*;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.*;
import org.json.JSONArray;

/** Turns speech into words and answers into speech, with what the tablet already has. It listens only after a tap. */
final class Voice implements RecognitionListener {
  interface Page { void run(String js); }
  private final Activity a;
  private final Page page;
  private SpeechRecognizer ear;
  private TextToSpeech mouth;
  private boolean speaks, listening;
  private String later;

  Voice(Activity a, Page p) {
    this.a = a;
    page = p;
  }
  private void mouth() {
    if (mouth != null) return;
    mouth = new TextToSpeech(a, ok -> a.runOnUiThread(() -> {
      if (ok != TextToSpeech.SUCCESS || mouth == null) { later = null; page.run("Voice.spoken()"); return; }
      mouth.setLanguage(Locale.US);
      speaks = true;
      if (later != null) { String s = later; later = null; say(s); }
    }));
    mouth.setOnUtteranceProgressListener(new UtteranceProgressListener() {
      @Override public void onStart(String id) { }
      @Override public void onDone(String id) { a.runOnUiThread(() -> page.run("Voice.spoken()")); }
      @Override public void onError(String id) { onDone(id); }
    });
  }
  void say(String s) {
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
  void hush() {
    later = null;
    if (mouth != null && speaks) mouth.stop();
    listening = false;
    if (ear != null) ear.cancel();
  }
  void end() { hush(); if (ear != null) ear.destroy(); if (mouth != null) mouth.shutdown(); ear = null; mouth = null; speaks = false; }

  private static JSONArray words(Bundle b) { ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION); return new JSONArray(l == null ? new ArrayList<>() : l); }
  @Override public void onResults(Bundle b) { if (!listening) return; listening = false; page.run("Voice.hear(" + words(b) + ")"); }
  @Override public void onPartialResults(Bundle b) { if (listening) page.run("Voice.part(" + words(b) + ")"); }
  @Override public void onError(int e) {
    if (!listening) return;
    listening = false;
    page.run("Voice.trouble('" + (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "quiet" : e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ? "net" : e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "may" : "" + e) + "')");
  }
  @Override public void onReadyForSpeech(Bundle b) { page.run("Voice.ready()"); }
  @Override public void onBeginningOfSpeech() { }
  @Override public void onRmsChanged(float v) { }
  @Override public void onBufferReceived(byte[] b) { }
  @Override public void onEndOfSpeech() { }
  @Override public void onEvent(int t, Bundle b) { }
}
