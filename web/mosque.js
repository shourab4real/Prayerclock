/* Live schedule of Darul Uloom Michigan (Warren), from the feed the mosque itself keeps up to date.
   Times are minutes after midnight. a = adhan, q = iqamah, j = Friday prayers. */
var Mosque = (function () {
  var ID = 'OLnzqQLM', URL = 'https://masjidal.com/api/v1/time/range?masjid_id=' + ID;
  var KEYS = ['fajr', 'sunrise', 'zuhr', 'asr', 'maghrib', 'isha'];
  /* copy taken 25 December 2026, used until the first live update */
  var days = {"2026-12-24":{"a":[396,480,753,923,1026,1110],"q":[440,null,840,945,1028,1155],"j":[780,860]},"2026-12-25":{"a":[397,480,753,924,1027,1110],"q":[450,null,840,945,1029,1155],"j":[780,860]},"2026-12-26":{"a":[397,481,754,925,1027,1111],"q":[450,null,840,945,1029,1155],"j":[780,860]},"2026-12-27":{"a":[397,481,754,925,1028,1112],"q":[450,null,840,945,1030,1155],"j":[780,860]},"2026-12-28":{"a":[398,481,755,926,1029,1112],"q":[450,null,840,945,1031,1155],"j":[780,860]},"2026-12-29":{"a":[398,482,755,927,1029,1113],"q":[450,null,840,945,1031,1155],"j":[780,860]},"2026-12-30":{"a":[398,482,756,928,1030,1114],"q":[450,null,840,945,1032,1155],"j":[780,860]},"2026-12-31":{"a":[398,482,756,928,1031,1115],"q":[450,null,840,945,1033,1155],"j":[780,860]},"2027-01-01":{"a":[398,482,757,929,1032,1115],"q":[450,null,840,960,1034,1155],"j":[780,860]},"2027-01-02":{"a":[399,482,757,930,1033,1116],"q":[450,null,840,960,1035,1155],"j":[780,860]},"2027-01-03":{"a":[399,482,758,931,1034,1117],"q":[450,null,840,960,1036,1155],"j":[780,860]},"2027-01-04":{"a":[399,482,758,932,1035,1118],"q":[450,null,840,960,1037,1155],"j":[780,860]},"2027-01-05":{"a":[399,482,759,933,1036,1119],"q":[450,null,840,960,1038,1155],"j":[780,860]},"2027-01-06":{"a":[399,482,759,934,1037,1120],"q":[450,null,840,960,1039,1155],"j":[780,860]},"2027-01-07":{"a":[399,482,760,935,1038,1121],"q":[450,null,840,960,1040,1155],"j":[780,860]},"2027-01-08":{"a":[399,482,760,936,1039,1121],"q":[440,null,840,960,1041,1155],"j":[780,860]},"2027-01-09":{"a":[399,481,760,937,1040,1122],"q":[440,null,840,960,1042,1155],"j":[780,860]},"2027-01-10":{"a":[399,481,761,938,1041,1123],"q":[440,null,840,960,1043,1155],"j":[780,860]}};
  var updated = 0;
  try {
    var s = JSON.parse(localStorage.getItem('mosque'));
    if (s && s.days) { for (var d in s.days) days[d] = s.days[d]; updated = s.updated; }
  } catch (e) {}
  function key(d) { function p(n) { return (n < 10 ? '0' : '') + n; } return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate()); }
  function mins(t) {
    var m = /^\s*(\d+):(\d+)\s*([AP])M/i.exec(t || '');
    return m ? (m[1] % 12 + (/p/i.test(m[3]) ? 12 : 0)) * 60 + +m[2] : null;
  }
  function read(json) {
    var out = {}, n = 0;
    json.data.salah.forEach(function (r) {
      var a = KEYS.map(function (k) { return mins(r[k]); });
      if (a.indexOf(null) < 0) { out[key(new Date(r.date))] = { a: a, q: [], j: [] }; n++; }
    });
    json.data.iqamah.forEach(function (r) {
      var d = out[key(new Date(r.date))]; if (!d) return;
      d.q = KEYS.map(function (k) { return mins(r[k]); });
      d.j = [r.jummah1, r.jummah2, r.jummah3].map(mins).filter(function (x) { return x !== null; });
    });
    if (!n) throw new Error('empty');
    return out;
  }
  function refresh(done) {
    var from = new Date(), to = new Date(); from.setDate(from.getDate() - 1); to.setDate(to.getDate() + 16);
    var x = new XMLHttpRequest();
    x.open('GET', URL + '&from_date=' + key(from) + '&to_date=' + key(to)); x.timeout = 20000;
    x.onload = function () {
      try {
        var got = read(JSON.parse(x.responseText)); for (var d in got) days[d] = got[d];
        var old = key(from); for (d in days) if (d < old) delete days[d];
        updated = Date.now();
        try { localStorage.setItem('mosque', JSON.stringify({ days: days, updated: updated })); } catch (e) {}
        done(true);
      } catch (e) { done(false); }
    };
    x.onerror = x.ontimeout = function () { done(false); };
    x.send();
  }
  return { name: 'Darul Uloom Michigan', get: function (d) { return days[key(d)]; }, refresh: refresh, updated: function () { return updated; } };
})();
