package home.prayerclock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/** Brings the clock back after it updated itself or the tablet was turned on. */
public class Again extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i) {
    android.util.Log.i("PrayerClock", "again " + i.getAction() + " " + Settings.canDrawOverlays(c));
    Wake.at(c, c.getSharedPreferences("clock-alarm", 0).getLong("at", 0));
    if (Settings.canDrawOverlays(c)) c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
  }
}
