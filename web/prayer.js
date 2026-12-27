/* Offline prayer time calculation (standard solar-angle method). */
var Prayer = (function () {
  var R = Math.PI / 180;
  function sin(d) { return Math.sin(d * R); }
  function cos(d) { return Math.cos(d * R); }
  function tan(d) { return Math.tan(d * R); }
  function mod(a, b) { a = a % b; return a < 0 ? a + b : a; }
  var METHODS = [
    { name: 'ISNA (North America)', fajr: 15, isha: 15 },
    { name: 'Muslim World League', fajr: 18, isha: 17 },
    { name: 'Egyptian', fajr: 19.5, isha: 17.5 },
    { name: 'Karachi', fajr: 18, isha: 18 },
    { name: 'Umm al-Qura (Makkah)', fajr: 18.5, ishaMin: 90 }
  ];
  function sun(jd) {
    var D = jd - 2451545, g = mod(357.529 + 0.98560028 * D, 360),
      q = mod(280.459 + 0.98564736 * D, 360),
      L = q + 1.915 * sin(g) + 0.020 * sin(2 * g),
      e = 23.439 - 0.00000036 * D,
      ra = mod(Math.atan2(cos(e) * sin(L), cos(L)) / R / 15, 24),
      eq = q / 15 - ra;
    if (eq > 12) eq -= 24;
    if (eq < -12) eq += 24;
    return { dec: Math.asin(sin(e) * sin(L)) / R, eq: eq };
  }
  /* Returns Date objects for the civil day containing `day`. */
  function times(day, lat, lng, methodIndex, hanafi) {
    var m = METHODS[methodIndex] || METHODS[0];
    var utc0 = Date.UTC(day.getFullYear(), day.getMonth(), day.getDate());
    var jd0 = utc0 / 86400000 + 2440587.5;
    function noon(t) { return 12 - sun(jd0 + t / 24).eq - lng / 15; }
    function hour(angle, guess, sign) { /* angle = degrees below horizon */
      var t = guess, i, s, c;
      for (i = 0; i < 4; i++) {
        s = sun(jd0 + t / 24);
        c = (-sin(angle) - sin(lat) * sin(s.dec)) / (cos(lat) * cos(s.dec));
        if (c > 1 || c < -1) return null;
        t = noon(t) + sign * Math.acos(c) / R / 15;
      }
      return t;
    }
    var n = noon(noon(12));
    var rise = hour(0.833, n - 6, -1), set = hour(0.833, n + 6, 1);
    if (rise === null) { rise = n - 6; set = n + 6; }
    var asr = n + 3, i, s, a;
    for (i = 0; i < 4; i++) {
      s = sun(jd0 + asr / 24);
      a = Math.atan(1 / ((hanafi ? 2 : 1) + tan(Math.abs(lat - s.dec)))) / R;
      var h = hour(-a, asr, 1);
      if (h !== null) asr = h;
    }
    /* In far-north summers twilight may never end: cap by share of the night. */
    var night = 24 - (set - rise), fajr = hour(m.fajr, rise - 1.5, -1), isha;
    var cap = m.fajr / 60 * night;
    if (fajr === null || rise - fajr > cap && lat > 48) fajr = rise - cap;
    if (m.ishaMin) isha = set + m.ishaMin / 60;
    else {
      isha = hour(m.isha, set + 1.5, 1); cap = m.isha / 60 * night;
      if (isha === null || isha - set > cap && lat > 48) isha = set + cap;
    }
    function d(t) { return new Date(Math.round((utc0 + t * 3600000) / 60000) * 60000); }
    return { Fajr: d(fajr), Sunrise: d(rise), Dhuhr: d(n + 1 / 60), Asr: d(asr), Maghrib: d(set), Isha: d(isha) };
  }
  return { times: times, METHODS: METHODS };
})();
if (typeof module !== 'undefined') module.exports = Prayer;
