package home.prayerclock;

import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** The Bluetooth speakers and headphones: the known ones, which one is on, and new ones nearby.
    Android lets only its own Settings order a known speaker to connect. So the speaker is called first, which many answer
    by connecting; when it does not, the owner is offered Android's own list. */
@SuppressLint("MissingPermission")
final class Speakers {
  interface Out { void run(String js); void settings(); }
  private static final UUID SOUND = UUID.fromString("0000110b-0000-1000-8000-00805f9b34fb");
  private final Context at;
  private final Out out;
  private final SharedPreferences kept;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ExecutorService work = Executors.newCachedThreadPool();
  private final BluetoothAdapter radio;
  private final Map<String, BluetoothDevice> found = new LinkedHashMap<>();
  private BluetoothA2dp sound;
  private boolean open, looking;
  private String calling = "";

  Speakers(Context at, Out out) {
    this.at = at; this.out = out;
    kept = at.getSharedPreferences("speakers", 0);
    BluetoothManager m = at.getSystemService(BluetoothManager.class);
    radio = m == null ? null : m.getAdapter();
  }
  static String[] needs() { return Build.VERSION.SDK_INT >= 31 ? new String[] {"android.permission.BLUETOOTH_CONNECT", "android.permission.BLUETOOTH_SCAN"} : new String[] {"android.permission.ACCESS_FINE_LOCATION"}; }
  boolean may() { for (String p : needs()) if (at.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false; return true; }

  private final BroadcastReceiver news = new BroadcastReceiver() {
    @Override public void onReceive(Context c, Intent i) {
      BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
      String a = String.valueOf(i.getAction());
      if (a.equals(BluetoothDevice.ACTION_FOUND) && d != null && plays(d) && d.getName() != null) found.put(d.getAddress(), d);
      if (a.equals(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)) looking = false;
      if (a.equals(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) && d != null && i.getIntExtra(BluetoothProfile.EXTRA_STATE, 0) == BluetoothProfile.STATE_CONNECTED) { kept.edit().putString("last", d.getAddress()).apply(); calling = ""; }
      if (a.equals(BluetoothDevice.ACTION_BOND_STATE_CHANGED) && d != null && d.getBondState() == BluetoothDevice.BOND_BONDED) { found.remove(d.getAddress()); call(d, false); }
      show();
    }
  };
  /** Starts listening for changes; needs the permission. */
  private void begin() {
    if (open || radio == null) return;
    open = true;
    IntentFilter f = new IntentFilter();
    for (String s : new String[] {BluetoothDevice.ACTION_FOUND, BluetoothAdapter.ACTION_DISCOVERY_FINISHED, BluetoothAdapter.ACTION_STATE_CHANGED, BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED, BluetoothDevice.ACTION_BOND_STATE_CHANGED}) f.addAction(s);
    at.registerReceiver(news, f);
    radio.getProfileProxy(at, new BluetoothProfile.ServiceListener() {
      public void onServiceConnected(int p, BluetoothProfile x) { sound = (BluetoothA2dp) x; ui.post(() -> { show(); last(); }); }
      public void onServiceDisconnected(int p) { sound = null; }
    }, BluetoothProfile.A2DP);
  }
  void end() { if (!open) return; open = false; try { at.unregisterReceiver(news); radio.cancelDiscovery(); if (sound != null) radio.closeProfileProxy(BluetoothProfile.A2DP, sound); } catch (Exception e) { /* gone */ } sound = null; }

  private static boolean plays(BluetoothDevice d) { BluetoothClass c = d.getBluetoothClass(); return c != null && (c.getMajorDeviceClass() == BluetoothClass.Device.Major.AUDIO_VIDEO || c.hasService(BluetoothClass.Service.RENDER)); }
  private boolean on(BluetoothDevice d) { try { return sound != null && sound.getConnectionState(d) == BluetoothProfile.STATE_CONNECTED; } catch (Exception e) { return false; } }

  /** Tells the page. */
  void show() {
    JSONObject r = new JSONObject();
    try {
      JSONArray l = new JSONArray();
      if (radio == null) r.put("may", "none");
      else if (!may()) r.put("may", "ask");
      else {
        begin();
        r.put("may", radio.isEnabled() ? "ok" : "off").put("looking", looking);
        for (BluetoothDevice d : radio.getBondedDevices()) if (plays(d)) l.put(one(d, true));
        for (BluetoothDevice d : found.values()) if (d.getBondState() != BluetoothDevice.BOND_BONDED) l.put(one(d, false));
      }
      r.put("list", l);
    } catch (Exception e) { android.util.Log.w("PrayerClock", "speakers", e); }
    out.run("window.Music&&Music.speakers(" + r + ")");
  }
  private JSONObject one(BluetoothDevice d, boolean known) throws Exception { String n = d.getName(); return new JSONObject().put("id", d.getAddress()).put("n", n == null ? "Speaker" : n).put("on", on(d)).put("known", known).put("busy", d.getAddress().equals(calling)); }

  void find() { if (radio == null || !may()) return; begin(); if (!radio.isEnabled()) { out.settings(); return; } found.clear(); radio.cancelDiscovery(); looking = radio.startDiscovery(); show(); }
  void quiet() { if (looking) { radio.cancelDiscovery(); looking = false; } }
  void connect(String id) {
    if (radio == null || !may() || !BluetoothAdapter.checkBluetoothAddress(id)) return;
    if (!radio.isEnabled()) { out.settings(); return; }
    quiet();
    BluetoothDevice d = radio.getRemoteDevice(id);
    if (on(d)) return;
    if (d.getBondState() == BluetoothDevice.BOND_BONDED) call(d, true);
    else { calling = id; show(); if (!d.createBond()) { calling = ""; show(); } else ui.postDelayed(() -> { if (calling.equals(id)) { calling = ""; show(); } }, 40000); }
  }
  /** The speaker that was used last is called by itself when nothing else is connected. */
  private void last() {
    String id = kept.getString("last", "");
    if (id.isEmpty() || sound == null || !radio.isEnabled() || !sound.getConnectedDevices().isEmpty()) return;
    for (BluetoothDevice d : radio.getBondedDevices()) if (d.getAddress().equals(id)) call(d, false);
  }
  /** Its power has just come on: it is called again and again until it answers, for a minute at most. */
  private long till;
  private final Runnable ring = this::ring;
  void wake() { till = System.currentTimeMillis() + 65_000; ui.removeCallbacks(ring); ui.postDelayed(ring, 2500); }
  void rest() { till = 0; ui.removeCallbacks(ring); }
  private void ring() {
    if (radio == null || !may() || till == 0) return;
    begin();
    if (!radio.isEnabled()) { rest(); out.settings(); return; }
    if (sound != null && !sound.getConnectedDevices().isEmpty()) { rest(); show(); return; }
    if (sound != null && kept.getString("last", "").isEmpty()) {
      /* never connected from here: with only one known speaker there is no doubt which one it is */
      BluetoothDevice only = null; int n = 0;
      for (BluetoothDevice d : radio.getBondedDevices()) if (plays(d)) { only = d; n++; }
      if (n != 1) { rest(); out.run("window.Music&&Music.noSound(false)"); return; }
      kept.edit().putString("last", only.getAddress()).apply();
    }
    if (System.currentTimeMillis() > till) { rest(); out.run("window.Music&&Music.noSound(true)"); return; }
    if (calling.isEmpty()) last();
    ui.postDelayed(ring, 4000);
  }
  void again() { if (may()) { if (open) last(); else begin(); } }
  private void call(BluetoothDevice d, boolean byHand) {
    String id = d.getAddress();
    calling = id;
    show();
    work.execute(() -> { try (BluetoothSocket s = d.createInsecureRfcommSocketToServiceRecord(SOUND)) { s.connect(); } catch (Exception e) { /* the call is what matters, not the answer */ } });
    ui.postDelayed(() -> { if (!calling.equals(id)) return; calling = ""; show(); if (byHand && !on(d)) out.run("window.Music&&Music.speakerNo(" + JSONObject.quote(d.getName() == null ? "The speaker" : d.getName()) + ")"); }, 9000);
  }
}
