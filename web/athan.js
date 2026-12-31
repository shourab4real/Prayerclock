/* The Athan: at each prayer time of the mosque the chosen voice calls over everything on the screen. Fajr has its own, with "prayer is better than sleep".
   Recordings: IslamWeb.net (free for personal use, source named), AlAdhan.com, and Ahmed Khalaf (CC BY 4.0). The tablet fetches a voice when it is chosen or played. */
var Athan = (function () {
  var $ = function (i) { return document.getElementById(i); }, B = document.body, env = null, told = null, plan = {}, calling = false, trying = null, mode = '';
  var I = 'https://raw.githubusercontent.com/nandxorandor/athan/ad2bf1799add51cca4aaf1f123b1c212378c7786/app/src/main/assets/athan/', A = 'https://cdn.aladhan.com/audio/adhans/';
  /* id, name, about it, address, how much louder or quieter to play it, fingerprint */
  var DAY = [
    ['alafasy', 'Mishary Alafasy', 'Kuwait. Slow and soft, 4 min', I + 'fajr/168409.mp3', -4.300, '957724488d78ebdd3a69c0f8a42a5a542bc8fafbe3513f7fbdd5f5693a89d944'],
    /* his Fajr Athan with the two "prayer is better than sleep" calls left out */
    ['alafasy-2', 'Mishary Alafasy, second style', 'Kuwait, 2 and a half min', I + 'fajr/168410.mp3', -1, 'e025f8cf040e6490edc3aef1dc13b5883339b6b9481092b4bed00b7b54087d5a', [128200, 156500]],
    ['zahrani', 'Mansour Al-Zahrani', '2 min', A + 'a11-mansour-al-zahrani.mp3', 0, ''],
    ['nafees', 'Ahmad Al-Nafees', '3 and a half min', A + 'a1.mp3', 0, ''],
    ['ozcan', 'Mustafa Özcan', 'Turkey. The Istanbul style, 4 min', A + 'a2.mp3', 0, ''],
    ['haddad', 'Ahmed Al-Haddad', '2 and a half min', I + 'various/f30b7631d625.mp3', 1, '208ae7a67ed5ed4c77dba9b75210802cd3d27d835a273dba9d29f8833f91fb48'],
    ['kourdi', 'Ahmad Al-Kourdi', '3 min', I + 'various/8c052a5edec1.mp3', -2.700, 'db0d0adb871c00be78c8517f2cbe4c483d3cd87994ded29b304d8c03ee37a031'],
    ['basit', 'Abdul Basit Abdus-Samad', 'Egypt. An old classic recording, 3 min', I + 'egyptian/025.mp3', -3, '02daab97cb430a52a528d31f6dd6cfd0f00ea0465c490d430e1e35e06db5274b'],
    ['own-day', 'Ahmed Khalaf', 'Comes with the app, 2 and a half min', '', 0, '']
  ], FAJR = [
    ['alafasy-fajr', 'Mishary Alafasy', 'Kuwait. Slow and soft, 5 min', I + 'fajr/168411.mp3', -4.300, 'ab56a0d4b0e4cd143f331c4e8c26abef747b39516bff50c72e8c5bb0c4dcee9f'],
    ['alafasy-fajr2', 'Mishary Alafasy, second style', 'Kuwait, 3 min', I + 'fajr/168410.mp3', -1, 'e025f8cf040e6490edc3aef1dc13b5883339b6b9481092b4bed00b7b54087d5a'],
    ['majlad-fajr', 'Ahmad Nawaf Al-Majlad', '3 min', I + 'fajr/673503.mp3', 5.500, 'c8bc1e18fa99114ea9d8cad2e57938a283c5f396519e795e1deb32753adb916d'],
    ['own-fajr', 'Ahmed Khalaf', 'Comes with the app, 1 and a half min', '', 0, '']
  ];
  var N = [0, 2, 3, 4, 5], VOL = [['Quiet', .35], ['Medium', .65], ['Loud', 1]];
  var s = { on: [1, 0, 1, 1, 1, 1], day: 'alafasy', fajr: 'alafasy-fajr', vol: .65, done: {} };
  try { var o = JSON.parse(localStorage.getItem('athan')); if (o) for (var k in o) s[k] = o[k]; } catch (e) {}
  /* chosen for Fajr when it was not offered for the other prayers yet */
  if (!s.both) { s.both = 1; if (s.fajr === 'alafasy-fajr2' && s.day === 'alafasy') s.day = 'alafasy-2'; }
  function keep() { try { localStorage.setItem('athan', JSON.stringify(s)); } catch (e) {} }
  function pick(L, id) { return L.filter(function (v) { return v[0] === id; })[0] || L[0]; }
  function mine(fajr) { return fajr ? pick(FAJR, s.fajr) : pick(DAY, s.day); }
  function pack(v, act) { return { act: act, id: v[0], url: v[3], db: v[4], sha: v[5], cut: v[6], vol: s.vol, fajr: FAJR.indexOf(v) >= 0 }; }
  function fetch_() { PAD.send({ act: 'athanGet', list: [mine(true), mine(false)].filter(function (v) { return v[3]; }).map(function (v) { return pack(v, ''); }) }); }
  /* the times are remembered by prayer and day: after Isha the page already shows tomorrow */
  function learn() {
    var p = Faces.told; if (!p || p === told) return; told = p; var now = Date.now(), had = JSON.stringify(plan);
    for (var k in plan) if (plan[k].at < now - 36e5) delete plan[k];
    N.forEach(function (i) { var t = p.day.a[i]; if (!t) return; var day = new Date(t).toDateString(), fri = i === 2 && p.day.j.length, q = fri ? p.day.j[0] : p.day.q[i];
      if (+t > now - 120000) plan[i + day] = { at: +t, i: i, name: fri ? "Jumu'ah" : p.names[i], time: say(t), q: q ? (fri ? 'Prayer at ' : 'Iqamah at ') + say(q) : '' }; });
    if (had !== JSON.stringify(plan)) Alarms.plan();
  }
  function say(t) { var f = Faces.told.fmt(t); return f.t + ' ' + f.a; }
  function next() { var b = 0, now = Date.now(); for (var k in plan) { var x = plan[k]; if (s.on[x.i] && x.at > now && !s.done[k] && (!b || x.at < b)) b = x.at; } return b; }
  function check() {
    learn(); if (calling || Alarms.ringing()) return; var now = Date.now();
    for (var k in plan) { var x = plan[k]; if (x.at > now || now - x.at > 120000 || !s.on[x.i] || s.done[k]) continue;
      for (var d in s.done) if (now - s.done[d] > 2 * 864e5) delete s.done[d];
      s.done[k] = now; keep(); Alarms.plan(); return call(x); }
  }
  function call(x) {
    var v = mine(x.i === 0), m = pack(v, 'athan'); calling = true; trying = null; Watch.up(); Voice.close();
    m.label = x.name; m.time = x.time; m.more = (x.q ? x.q + '\n' : '') + v[1]; PAD.send(m); paint();
  }
  function ended() { calling = false; paint(); }
  function state(id, st) { if (st === 'over' || st === 'bad') { if (trying === id) trying = null; if (st === 'bad') env.say('That voice could not be fetched. Check the internet and try again.'); } else { trying = id; mode = st; } paint(); }
  function b(t, act, i, c) { return '<button data-a="' + act + '" data-i="' + i + '"' + (c ? ' class="on"' : '') + '>' + t + '</button>'; }
  function rows(L, id, w) { return L.map(function (v) { var me = trying === v[0]; return '<div class="al vo' + (v[0] === id ? ' me' : '') + '"><div data-a="' + w + '" data-i="' + v[0] + '" role="button"><b>' + v[1] + '</b><span>' + v[2] + '</span></div>' + b(me ? mode === 'wait' ? 'Getting it…' : 'Stop' : 'Listen', 'try', v[0], me) + b(v[0] === id ? 'Chosen' : 'Choose', w, v[0], v[0] === id) + '</div>'; }).join(''); }
  function paint() {
    if (!B.classList.contains('athaning')) return;
    $('atbox').innerHTML = '<p>It plays at the Adhan times of your prayer page. Tap a prayer to turn it on or off.</p><div class="ald atp">' + N.map(function (i) { return b(['Fajr', '', 'Dhuhr', 'Asr', 'Maghrib', 'Isha'][i], 'on', i, s.on[i]); }).join('') + '</div><div class="ald atp">' + VOL.map(function (v, i) { return b(v[0], 'vol', i, s.vol === v[1]); }).join('') + '</div><h2>Voice for Fajr</h2>' + rows(FAJR, s.fajr, 'fajr') + '<h2>Voice for the other prayers</h2>' + rows(DAY, s.day, 'day') + '<p class="src">Recordings: IslamWeb.net, AlAdhan.com, and Ahmed Khalaf (CC BY 4.0).</p>';
  }
  function open(v) { Faces.close(); Watch.panel(false); if (B.classList.contains('alarming')) Alarms.open(false); if (!v && trying) hush(); B.classList.toggle('athaning', v); paint(); if (v) $('athan').scrollTop = 0; }
  function hush() { trying = null; PAD.send({ act: 'athanStop' }); }
  $('atbox').onclick = function (e) {
    var n = e.target.closest('[data-a]'); if (!n) return; var k = n.getAttribute('data-a'), i = n.getAttribute('data-i');
    if (k === 'on') { s.on[i] = s.on[i] ? 0 : 1; Alarms.plan(); }
    else if (k === 'vol') s.vol = VOL[i][1];
    else if (k === 'try') { if (trying === i) hush(); else { trying = i; mode = 'wait'; PAD.send(pack(DAY.concat(FAJR).filter(function (v) { return v[0] === i; })[0], 'athanTry')); } }
    else { s[k] = i; fetch_(); }
    keep(); paint();
  };
  $('atdone').onclick = function () { open(false); };
  function all(v) { N.forEach(function (i) { s.on[i] = v ? 1 : 0; }); keep(); Alarms.plan(); paint(); }
  return {
    start: function (e) { env = e; setInterval(check, 1000); check(); fetch_(); setInterval(fetch_, 6 * 36e5); }, check: check, next: next, ended: ended, state: state, open: open, all: all, calling: function () { return calling; },
    word: function () { var n = N.filter(function (i) { return s.on[i]; }).length; return !n ? 'Off' : n === 5 ? mine(false)[1] : n + ' of 5 prayers'; },
    set: function (i, v) { s.on[i] = v ? 1 : 0; keep(); Alarms.plan(); paint(); },
    get: function () { return { on: N.map(function (i) { return [i, ['Fajr', '', 'Dhuhr', 'Asr', 'Maghrib', 'Isha'][i], !!s.on[i]]; }), vol: VOL.map(function (v, i) { return [i, v[0], s.vol === v[1]]; }), fajr: FAJR.map(function (v) { return [v[0], v[1], v[0] === mine(true)[0]]; }), day: DAY.map(function (v) { return [v[0], v[1], v[0] === mine(false)[0]]; }) }; },
    put: function (k, v) { if (k === 'on' && N.indexOf(+v) >= 0) { s.on[+v] = s.on[+v] ? 0 : 1; Alarms.plan(); } else if (k === 'vol' && VOL[+v]) s.vol = VOL[+v][1]; else if (k === 'fajr' && FAJR.concat(DAY).some(function (x) { return x[0] === v; }) || k === 'day' && DAY.some(function (x) { return x[0] === v; })) { s[k] = v; fetch_(); } else return; keep(); paint(); },
    play: function (fajr) { var v = mine(fajr); trying = v[0]; mode = 'wait'; open(true); PAD.send(pack(v, 'athanTry')); }
  };
})();
