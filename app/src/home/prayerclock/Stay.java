package home.prayerclock;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.*;
import android.provider.Settings;

/** Android puts an app to sleep when the screen goes dark or something else is in front. While the owner's Telegram is connected this keeps the clock awake, so that he always gets an answer. */
public class Stay extends Service {
  private PowerManager.WakeLock awake;
  private WifiManager.WifiLock wifi;
  static boolean on;
  static void keep(Context c, boolean yes) {
    if (yes == on) return;
    try { if (yes) c.startForegroundService(new Intent(c, Stay.class)); else c.stopService(new Intent(c, Stay.class)); on = yes; } catch (Exception e) { android.util.Log.w("PrayerClock", "stay", e); }
  }
  @Override public IBinder onBind(Intent i) { return null; }
  @Override @SuppressWarnings("deprecation") public void onCreate() {
    super.onCreate();
    NotificationManager m = getSystemService(NotificationManager.class);
    NotificationChannel c = new NotificationChannel("stay", "Listening to your Telegram", NotificationManager.IMPORTANCE_MIN);
    c.setShowBadge(false);
    m.createNotificationChannel(c);
    Notification n = new Notification.Builder(this, "stay").setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("PrayerClock listens to your Telegram").setContentIntent(PendingIntent.getActivity(this, 3, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build();
    if (Build.VERSION.SDK_INT >= 34) startForeground(3, n, 1 << 30); else startForeground(3, n);
    awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PrayerClock:stay");
    awake.acquire();
    wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "PrayerClock:stay");
    wifi.acquire();
  }
  /** Without an intent, Android had to end the whole app and now brought only this back. */
  @Override public int onStartCommand(Intent i, int f, int id) {
    if (i == null && Settings.canDrawOverlays(this)) try { startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { android.util.Log.w("PrayerClock", "stay", e); }
    return START_STICKY;
  }
  @Override public void onDestroy() { super.onDestroy(); on = false; if (awake != null && awake.isHeld()) awake.release(); if (wifi != null && wifi.isHeld()) wifi.release(); }
}
