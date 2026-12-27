package home.prayerclock;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.provider.CalendarContract;
import android.provider.MediaStore;
import java.io.ByteArrayOutputStream;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** The tablet's own calendar and photos. Nothing here leaves the tablet. */
final class Library {
  static final String CALENDAR = Manifest.permission.READ_CALENDAR;
  static final String PHOTOS = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE;
  private final Activity a;
  private long last;

  Library(Activity a) { this.a = a; }

  /** "ok", "ask" or "no" */
  String may(String permission) {
    if (a.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return "ok";
    return a.getSharedPreferences("asked", 0).getBoolean(permission, false) && !a.shouldShowRequestPermissionRationale(permission) ? "no" : "ask";
  }

  JSONArray events() throws Exception {
    Calendar d = Calendar.getInstance();
    long from = d.getTimeInMillis();
    d.set(Calendar.HOUR_OF_DAY, 0); d.set(Calendar.MINUTE, 0); d.set(Calendar.SECOND, 0);
    long day = d.getTimeInMillis();
    d.add(Calendar.DATE, 7);
    long to = d.getTimeInMillis();
    Uri.Builder u = CalendarContract.Instances.CONTENT_URI.buildUpon();
    ContentUris.appendId(u, day);
    ContentUris.appendId(u, to);
    JSONArray out = new JSONArray();
    TimeZone here = TimeZone.getDefault();
    try (Cursor c = a.getContentResolver().query(u.build(), new String[] {"title", "begin", "end", "allDay", "displayColor"}, "visible=1", null, "begin ASC")) {
      while (c != null && c.moveToNext() && out.length() < 60) {
        long s = c.getLong(1), e = c.getLong(2);
        boolean all = c.getInt(3) == 1;
        if (all) { s -= here.getOffset(s); e -= here.getOffset(e); } // all-day events are kept in UTC
        if (e <= from || s >= to) continue;
        String t = c.getString(0);
        out.put(new JSONObject().put("t", t == null || t.isEmpty() ? "Event" : t).put("s", s).put("e", e).put("all", all).put("c", String.format("#%06x", c.getInt(4) & 0xffffff)));
      }
    }
    return out;
  }

  /** A favourite photo, or a recent one if there are none; null when there are no photos. */
  String photo(int width) throws Exception {
    List<Long> ids = ids(Build.VERSION.SDK_INT >= 30 ? "is_favorite=1" : null);
    if (ids.isEmpty()) ids = ids(null);
    if (ids.isEmpty()) return null;
    long id = ids.get(new Random().nextInt(ids.size()));
    if (id == last && ids.size() > 1) id = ids.get(new Random().nextInt(ids.size()));
    last = id;
    int most = Math.min(2400, Math.max(1000, width));
    Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(a.getContentResolver(), ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)), (d, info, s) -> {
      float z = Math.min(1f, most / (float) Math.max(info.getSize().getWidth(), info.getSize().getHeight()));
      d.setTargetSize(Math.max(1, (int) (info.getSize().getWidth() * z)), Math.max(1, (int) (info.getSize().getHeight() * z)));
      d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
    });
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    b.compress(Bitmap.CompressFormat.JPEG, 82, o);
    b.recycle();
    return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(o.toByteArray());
  }

  private List<Long> ids(String where) {
    List<Long> l = new ArrayList<>();
    try (Cursor c = a.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[] {"_id"}, where, null, "date_added DESC")) {
      while (c != null && c.moveToNext() && l.size() < 300) l.add(c.getLong(0));
    }
    return l;
  }
}
