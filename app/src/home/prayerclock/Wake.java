package home.prayerclock;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Brings the clock to the front when an alarm is due. The clock itself then rings. */
public class Wake extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i) {
    try { c.startActivity(new Intent(c, MainActivity.class).setAction("alarm").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { android.util.Log.w("PrayerClock", "alarm", e); }
  }
  static void at(Context c, long t) {
    c.getSharedPreferences("clock-alarm", 0).edit().putLong("at", t).apply();
    AlarmManager m = c.getSystemService(AlarmManager.class);
    PendingIntent go = PendingIntent.getBroadcast(c, 9, new Intent(c, Wake.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    m.cancel(go);
    if (t <= System.currentTimeMillis()) return;
    try {
      if (Build.VERSION.SDK_INT < 31 || m.canScheduleExactAlarms()) m.setAlarmClock(new AlarmManager.AlarmClockInfo(t, PendingIntent.getActivity(c, 10, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)), go);
      else m.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, go);
    } catch (Exception e) { android.util.Log.w("PrayerClock", "alarm", e); }
  }
}
