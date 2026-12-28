package home.prayerclock.two;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/** Brings the switches back after an update or a restart. */
public class Again extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i) {
    android.util.Log.i("Tablet2", "again " + i.getAction() + " " + Settings.canDrawOverlays(c));
    if (Settings.canDrawOverlays(c)) c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
  }
}
