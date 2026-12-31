(function () {
  var $ = function (i) { return document.getElementById(i); };
  var NAMES = ['Fajr', 'Sunrise', 'Dhuhr', 'Asr', 'Maghrib', 'Isha'];
  /* To add your city, copy a line: [name, latitude, longitude] */
  var CITIES = [
    ['Warren', 42.5050, -83.0820], ['Detroit', 42.3314, -83.0458], ['Dearborn', 42.3223, -83.1763], ['Hamtramck', 42.3928, -83.0496],
    ['Sterling Heights', 42.5803, -83.0302], ['Troy', 42.6064, -83.1498],
    ['Canton', 42.3086, -83.4822], ['Ann Arbor', 42.2808, -83.7430], ['Flint', 43.0125, -83.6875],
    ['Lansing', 42.7325, -84.5555], ['Grand Rapids', 42.9634, -85.6681]
  ];
  var cfg = { calc: 0, city: 0, method: 0, hanafi: 1, adj: [0, 0, 0, 0, 0, 0] };
  try { var o = JSON.parse(localStorage.getItem('cfg2')); if (o && o.adj) cfg = o; } catch (e) {}
  function save() { try { localStorage.setItem('cfg2', JSON.stringify(cfg)); } catch (e) {} }

  function fmt(d) { var h = d.getHours() % 12 || 12, m = d.getMinutes(); return { t: h + ':' + (m < 10 ? '0' : '') + m, a: d.getHours() < 12 ? 'AM' : 'PM' }; }
  /* One day: a = adhan times, q = iqamah times (null if unknown), j = Friday prayers */
  function at_(d, m) { return m === null || m === undefined ? null : new Date(d.getFullYear(), d.getMonth(), d.getDate(), Math.floor(m / 60), m % 60); }
  function day(d) {
    var r = !cfg.calc && Mosque.get(d), T;
    if (r) return { live: true, a: r.a.map(function (m) { return at_(d, m); }), q: NAMES.map(function (n, i) { return i === 1 ? null : at_(d, r.q[i]); }), j: d.getDay() === 5 ? r.j.map(function (m) { return at_(d, m); }) : [] };
    var c = CITIES[cfg.city] || CITIES[0]; T = Prayer.times(d, c[1], c[2], cfg.method, cfg.hanafi);
    return { live: false, a: NAMES.map(function (n, i) { return new Date(T[n].getTime() + (cfg.calc ? cfg.adj[i] : 0) * 60000); }), q: [null, null, null, null, null, null], j: [] };
  }
  var DAYS = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'],
    MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
  /* as big as it can be without touching the fireplace; wide times such as 10:00 are a little smaller */
  function sizeClock() {
    var c = $('clock'); c.style.fontSize = '400px';
    var w = $('hm').offsetWidth + $('ap').offsetWidth + 20; var most = W > 1500 ? 1240 : 1100; if (w > most) c.style.fontSize = Math.floor(400 * most / w) + 'px';
  }
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(sizeClock);
  var W = 1920, H = 1260, shown = '';
  function draw(force) {
    var now = new Date(), f = fmt(now), key = now.getDate() + f.t + f.a;
    if (key === shown && !force) return;
    shown = key;
    $('hm').textContent = f.t; $('ap').textContent = f.a; sizeClock();
    var D = day(now), n = -1, i;
    function end(i) { return i === 2 && D.j.length ? D.j[D.j.length - 1] : D.q[i] || D.a[i]; }
    /* a prayer stays current until its iqamah has passed */
    for (i = 0; i < 6; i++) if (i !== 1 && end(i) > now) { n = i; break; }
    var tomorrow = n < 0;
    if (tomorrow) { D = day(new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1)); n = 0; }
    $('date').textContent = DAYS[now.getDay()] + ', ' + MONTHS[now.getMonth()] + ' ' + now.getDate() + '  ·  ' + (D.live ? Mosque.name : CITIES[cfg.city][0] + ' (calculated)');
    var fri = n === 2 && D.j.length, label = fri ? "Jumu'ah" : NAMES[n], goal = D.a[n];
    if (goal <= now) {
      if (fri) { goal = D.j.filter(function (t) { return t > now; })[0]; }
      else { goal = D.q[n]; label += ' iqamah'; }
    }
    var left = Math.ceil((goal - now) / 60000), h = Math.floor(left / 60), m = left % 60;
    $('next').textContent = label + (tomorrow ? ' tomorrow' : '') + ' in ' + (h ? h + ' hr ' : '') + (m || !h ? m + ' min' : '');
    $('list').innerHTML = '<div class="p h"><span>&nbsp;</span><span>Adhan</span><span>Iqamah</span></div>' + NAMES.map(function (x, i) {
      var f2 = i === 2 && D.j.length, q = f2 ? D.j.map(function (t) { return fmt(t).t; }).join('<br>') : D.q[i] ? fmt(D.q[i]).t : '';
      return '<div class="p' + (i === n ? ' on' : (i === 1 ? D.a[1] : end(i)) <= now ? ' past' : '') + '"><span>' + (f2 ? "Jumu'ah" : x) + '</span><span>' + fmt(D.a[i]).t + '</span><i' + (f2 && D.j.length > 1 ? ' class="two"' : '') + '>' + q + '</i></div>';
    }).join('');
    Faces.prayer({ day: D, on: n, fmt: fmt, names: NAMES, next: $('next').textContent, place: $('date').textContent, past: function (i) { return (i === 1 ? D.a[1] : end(i)) <= now; } });
    Faces.time(f.t + ' ' + f.a, $('next').textContent); Watch.minute({ now: now, t: f.t, a: f.a, next: $('next').textContent, label: label, goal: goal, at: fmt(goal), date: now });
    /* nudge the text a few pixels each minute to protect the panel */
    var k = Math.floor(now.getTime() / 60000);
    $('clock').style.transform = $('home').style.transform = 'translate(' + (k % 9 - 4) * 4 + 'px,' + (Math.floor(k / 9) % 5 - 2) * 4 + 'px)';
  }
  /* one drawing size, scaled to any tablet and either way up */
  function size() {
    var full = window.innerWidth, w = full - Music.width(), h = window.innerHeight, tall = h > w;
    if (/^(mail|pass|c[nluw]\d|aname|ame|bkey|email|epass|ecode|kn\d|kmail|kpass|kpin)$/.test((document.activeElement || {}).id) && Math.abs(w - size.w) < 2) return; /* the keyboard is up */
    size.w = w; W = tall ? 1240 : 1920; var z = w / W; H = Math.round(h / z);
    document.body.classList.toggle('tall', tall);
    [].forEach.call(document.querySelectorAll('#stage,.sheet,#ask,#grid,.pane,#night,#lock,#voice'), function (n) { n.style.width = W + 'px'; n.style.height = H + 'px'; n.style.transform = 'scale(' + z + ')'; }); $('nav').style.transform = 'scale(' + z + ')'; $('nav').style.minWidth = W + 'px';
    Music.place(); sizeClock(); Faces.size(W, H); Bubbles.size(W, H - 40); drawSwitches();
  }
  window.addEventListener('resize', size);

  function burn() {} /* the wall is a still picture now */
  var timer;
  function say(s) { PAD.last = s; $('msg').textContent = s; $('msg').style.opacity = 1; clearTimeout(timer); timer = setTimeout(function () { $('msg').style.opacity = 0; }, 6000); }

  /* --- switches --- */
  var no = {}; try { no = JSON.parse(localStorage.getItem('no')) || {}; } catch (e) {}
  function setNo(k, v) { no[k] = v; try { localStorage.setItem('no', JSON.stringify(no)); } catch (e) {} }
  function svc(d) { return d.eufy ? Cams : d.home ? Home : d.dreo ? Dreo : Kasa; }
  function mine() { return Kasa.list().concat(Dreo.list(), Home.list(), Cams.list()); }
  function tiles() {
    var L = mine(), n = Kasa.more();
    if (!Kasa.ready()) { if (!no.kasa) L.push({ key: '+kasa', add: 'Add Kasa switches', kind: 'kasa' }); }
    else if (n) L.push({ key: '+wifi', add: 'Connect ' + n + ' more', kind: 'wifi' });
    if (!Dreo.ready() && !no.dreo) L.push({ key: '+dreo', add: 'Add Dreo devices', kind: 'dreo' });
    if (!Cams.ready() && !no.cams) L.push({ key: '+cams', add: 'Add Eufy cameras', kind: 'cams' });
    return L;
  }
  function esc(t) { return String(t).replace(/[&<>"]/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; }); }
  /* round buttons that are not switches */
  var EXTRA = [{ key: ':yt', tail: 1, icon: 'play', name: 'YouTube', run: function () { PAD.send({ act: 'youtube' }); } }, { key: ':time', tail: 1, icon: 'time', name: 'Timer', run: function () { Watch.timer(true); } }, { key: ':alarm', tail: 1, icon: 'bell', name: 'Alarm', run: function () { Alarms.open(true); } }, { key: ':off', tail: 1, icon: 'off', name: 'All off', run: function () { if (sure === ':off' && Date.now() - sureAt < 6000) { sure = null; return Watch.allOff(); } sure = ':off'; sureAt = Date.now(); say('Tap again to turn everything off.'); } }, { key: ':quran', tail: 1, icon: 'quran', name: 'Quran', run: function () { PAD.send({ act: 'quran' }); } }, { key: ':athan', tail: 1, icon: 'minaret', name: 'Athan', run: function () { Athan.open(true); } }, { key: ':cars', tail: 1, icon: 'car', name: 'Cars', run: function () { Cars.open(); } }, { key: ':music', tail: 1, icon: 'note', name: 'Music', run: function () { Music.open(); } }];
  function drawSwitches() {
    var T = tiles().concat(EXTRA), a = Alarms.next(); EXTRA[2].word = a ? Faces.clock(a.at) : '';
    Bubbles.draw(T); Music.switched();
    Watch.widgets();
  }
  function byKey(k) { return tiles().concat(EXTRA).filter(function (d) { return d.key === k; })[0]; }
  var sure = null, sureAt = 0;
  function flip(d) {
    if (!d || d.busy) return;
    if (d.run) return d.run();
    if (d.kind === 'cams') return Cams.open();
    if (d.add) return openLogin(d.kind);
    if (d.eufy) return Cams.tap(d);
    if (d.kind === 'garage' || d.kind === 'lock') return door(d);
    var on = !d.on, twice = sure === d.key && Date.now() - sureAt < 6000;
    /* a heater should never come on by a stray touch */
    if (!twice && (on && d.heat && !d.off || !on && /always\s*on/i.test(d.name))) { sure = d.key; sureAt = Date.now(); return say('Tap again to turn ' + (on ? 'on ' : 'off ') + d.name + '.'); }
    sure = null; d.busy = true; drawSwitches();
    svc(d).set(d, on, function (e) { d.busy = false; if (e) say(trouble(e)); drawSwitches(); });
  }
  /* The app itself asks for the screen lock before anything opens or unlocks. */
  function door(d) {
    if (d.off) return say(d.name + ' is offline.');
    var open = !d.on;
    if (d.kind === 'garage' && !open && !(sure === d.key && Date.now() - sureAt < 8000)) { sure = d.key; sureAt = Date.now(); return say('Look at the door first. If it is clear, tap again to close ' + d.name + '.'); }
    sure = null; d.busy = true; drawSwitches();
    Home.set(d, open, function (e) { d.busy = false; if (e && e.msg !== 'cancel') say(e.msg); drawSwitches(); Home.refresh(); });
  }
  function trouble(e) { return e.ended ? 'Your Dreo sign-in has ended. Tap Add Dreo devices to sign in again.' : e.code === -20651 ? 'Your Kasa sign-in has ended. Tap Add Kasa switches to sign in again.' : e.msg; }
  /* tap to switch, hold to take one off the screen */
  var held, hold, from;
  $('strip').addEventListener('pointerdown', function (e) {
    var n = e.target.closest('.s'); held = false; from = [e.clientX, e.clientY]; clearTimeout(hold);
    if (n) hold = setTimeout(function () { held = true; askRemove(byKey(n.getAttribute('data-k'))); }, 650);
  });
  function drop() { clearTimeout(hold); }
  $('strip').addEventListener('pointermove', function (e) { if (from && Math.abs(e.clientX - from[0]) + Math.abs(e.clientY - from[1]) > 12) drop(); });
  ['pointerup', 'pointercancel', 'scroll'].forEach(function (t) { $('strip').addEventListener(t, drop); });
  $('strip').addEventListener('click', function (e) { var n = e.target.closest('.s'); drop(); if (n && !held) flip(byKey(n.getAttribute('data-k'))); held = false; });
  document.addEventListener('contextmenu', function (e) { if (e.target.tagName !== 'INPUT') e.preventDefault(); });
  var asking = null;
  function askRemove(d) {
    if (!d || PAD.pinned) return; asking = d; $('mid').hidden = !!d.add; $('remove').hidden = !!d.run;
    $('ask').querySelector('h2').textContent = d.kind === 'wifi' ? 'Stop asking to connect these?' : d.add ? 'Take this button off the screen?' : d.name; $('ask').hidden = false;
  }
  $('keep').onclick = function () { asking = null; $('ask').hidden = true; };
  $('mid').onclick = function () { var d = asking; asking = null; $('ask').hidden = true; if (d) { Bubbles.middle(d); drawSwitches(); } };
  $('remove').onclick = function () {
    var d = asking; asking = null; $('ask').hidden = true; if (!d) return;
    if (d.kind === 'wifi') Kasa.skip(); else if (d.add) setNo(d.kind, true); else if (!svc(d).hidden(d)) svc(d).hide(d);
    known = null; drawSwitches();
  };
  function refresh() { if (document.hidden || signing) return; quick(); if (Dreo.ready()) Dreo.refresh(drawSwitches); Home.refresh(); }
  /* the ones on the Wi-Fi are checked every 5 seconds, the others every 30 */
  function quick() { if (document.hidden || signing) return; Dreo.soon(drawSwitches); if (!Kasa.ready()) return; Kasa.near(drawSwitches); Kasa.far(drawSwitches); }
  setInterval(quick, 5000);
  Home.onchange(drawSwitches);
  /* every 5 minutes, pick up devices added, renamed or removed in their own apps */
  var known = null;
  function keepUp() {
    if (document.hidden || signing || open || asking || tiles().some(function (d) { return d.busy; })) return;
    function own() { return Kasa.list().concat(Dreo.list()); }
    known = known || own().map(function (d) { return d.key; });
    if (Kasa.ready()) Kasa.sync(kept); if (Dreo.ready()) Dreo.find(kept);
    function kept(e) {
      if (e) { if (!e.net && !e.svc) say(trouble(e)); return drawSwitches(); }
      var N = own(), names = N.filter(function (d) { return known.indexOf(d.key) < 0; }).map(function (d) { return d.name; });
      if (names.length) say(names.length < 4 ? 'Added ' + names.join(', ') + '.' : names.length + ' switches added.');
      known = N.map(function (d) { return d.key; }); drawSwitches();
    }
  }
  /* --- sign-in --- */
  var signing = false, trying = false, kind = '', KEEP = ' The tablet keeps a coded copy of your password in locked storage, so you do not have to sign in again. Signing out removes it.';
  function openLogin(k) {
    kind = k; signing = true; $('why').textContent = ''; $('login').hidden = false;
    $('lh').textContent = k === 'dreo' ? 'Dreo devices' : k === 'wifi' ? 'Your newer Kasa plugs' : 'Kasa switches';
    $('lt').textContent = (k === 'dreo' ? 'Sign in with the email and password from your Dreo app.' : k === 'wifi' ? 'Type your Kasa email and password once more, to reach these plugs over your Wi-Fi.' : 'Sign in with your TP-Link account, the one you use in the Kasa app.') + KEEP;
    $('signin').textContent = k === 'wifi' ? 'Connect' : 'Sign in'; $('mail').focus();
  }
  function closeLogin() { signing = trying = false; known = null; $('pass').value = ''; reveal(false); count(); $('mail').blur(); $('pass').blur(); $('login').hidden = true; size(); }
  function reveal(on) { $('pass').type = on ? 'text' : 'password'; $('show').textContent = on ? 'Hide password' : 'Show password'; }
  function count() { var n = $('pass').value.length; $('many').textContent = n ? '(' + n + ' characters)' : ''; }
  $('pass').addEventListener('input', count);
  $('show').onclick = function () { reveal($('pass').type === 'password'); };
  $('login').querySelector('.done').onclick = closeLogin;
  $('form').onsubmit = function (e) {
    e.preventDefault(); if (trying) return;
    var m = $('mail').value.trim(), p = $('pass').value;
    if (!m || !p) { $('why').textContent = 'Enter your email and password.'; return; }
    trying = true; reveal(false); $('mail').blur(); $('pass').blur();
    if (kind === 'wifi') return joinWifi(m, p);
    $('why').textContent = 'Signing in…';
    (kind === 'dreo' ? Dreo : Kasa).login(m, p, function (e) {
      trying = false; if (!signing) return drawSwitches();
      var who = kind === 'dreo' ? 'Dreo' : 'Kasa';
      if (e) { $('why').textContent = e.net ? e.msg + " Check the tablet's internet connection." : who + ' said: ' + e.msg + ' (' + (e.code || 'no code') + ')'; return; }
      if (kind === 'kasa' && Kasa.more()) { trying = true; kind = 'wifi'; return joinWifi(m, p); }
      var n = (kind === 'dreo' ? Dreo : Kasa).list().length; closeLogin(); say(n ? n + ' ' + who + (n === 1 ? ' switch' : ' switches') + ' added.' : 'Signed in to ' + who + ', but no devices were found.');
    });
  };
  function joinWifi(m, p) {
    $('why').textContent = 'Looking for your plugs on the Wi-Fi. This can take 30 seconds.';
    Kasa.connect(m, p, function (e, c) {
      trying = false; drawSwitches(); if (!signing) return;
      if (e) { $('why').textContent = e.msg; return; }
      closeLogin(); say(Kasa.list().filter(function (d) { return d.smart && !d.off; }).length + ' newer connected.' + (c.login ? ' ' + c.login + ' refused this password.' : ''));
    });
  }
  /* --- clock settings: tap an arrow to change a line --- */
  var open = false, looking = false, fresh = false, lookT = 0;
  PAD.fresh = function () { fresh = true; if (open) rows(); }; PAD.looked = function () { looking = false; if (open) rows(); };
  function list() {
    var R = [['Update <small>version ' + (PAD.version || '') + '</small>', looking ? 'Looking…' : fresh ? 'New one ready. Tap to install' : 'Tap to update', function () { if (looking) return; looking = true; clearTimeout(lookT); lookT = setTimeout(function () { looking = false; if (open) rows(); }, 90000); PAD.send({ act: 'update' }); }],
      ['Pin the clock, so nothing else opens', PAD.pinned ? 'On. Tap to unpin' : 'Off. Tap to pin', function () { PAD.send({ act: 'pin' }); }],
      Phone.row(),
      ['Prayer times from', cfg.calc ? 'Calculation' : Mosque.name, function () { cfg.calc = cfg.calc ? 0 : 1; }]];
    function wrap(v, n) { return (v + n) % n; }
    R.push(['City', CITIES[cfg.city][0], function (d) { cfg.city = wrap(cfg.city + d, CITIES.length); Faces.weather(true); }]);
    if (!cfg.calc) {
      var u = Mosque.updated(), f = u && fmt(new Date(u)), t = new Date(u);
      R.push(['Times last updated', u ? MONTHS[t.getMonth()].slice(0, 3) + ' ' + t.getDate() + ', ' + f.t + ' ' + f.a : 'Not yet', function () { update(true); }]);
    } else {
      R.push(['Calculation', Prayer.METHODS[cfg.method].name, function (d) { cfg.method = wrap(cfg.method + d, Prayer.METHODS.length); }]);
      R.push(['Asr', cfg.hanafi ? 'Hanafi (later)' : 'Standard', function () { cfg.hanafi = cfg.hanafi ? 0 : 1; }]);
      var T = day(new Date()).a;
      NAMES.forEach(function (n, i) { var a = cfg.adj[i], q = fmt(T[i]); R.push([n + '  ' + q.t + ' ' + q.a, (a > 0 ? '+' : '') + a + ' min', function (d) { cfg.adj[i] = Math.max(-60, Math.min(60, a + d)); }]); });
    }
    function shows(d) { R.push([esc(d.name) + (d.home ? ' <small>Apple Home</small>' : d.eufy ? ' <small>Eufy</small>' : d.dreo ? ' <small>Dreo</small>' : ' <small>Kasa</small>'), (d.off ? 'Offline, ' : '') + (svc(d).hidden(d) ? 'Hidden' : 'Showing'), function () { svc(d).hide(d); known = null; drawSwitches(); }]); }
    if (Kasa.ready()) {
      R.push(['Kasa switches', 'Look for new ones', function () { say('Looking…'); Kasa.find(function (e) { if (!e) Kasa.rescan(function () { drawSwitches(); if (open) rows(); }); say(e ? trouble(e) : Kasa.all().length + ' found in your Kasa account.'); }); }]);
      Kasa.all().forEach(shows); R.push(['Kasa account', 'Sign out', function () { Kasa.out(); drawSwitches(); }]);
    } else if (no.kasa) R.push(['Kasa button', 'Show it again', function () { setNo('kasa', false); drawSwitches(); }]);
    if (Dreo.ready()) { Dreo.all().forEach(shows); R.push(['Dreo account', 'Sign out', function () { Dreo.out(); drawSwitches(); }]); }
    else if (no.dreo) R.push(['Dreo button', 'Show it again', function () { setNo('dreo', false); drawSwitches(); }]);
    if (Cams.ready()) { Cams.all().forEach(shows); R = R.concat([['Cameras fill the screen on motion', Cams.pop(), function (d) { Cams.pop(d); }], ['Camera links', 'Change', function () { Cams.open(); }]].concat(Cams.lines(), [ ['Eufy cameras', 'Take off this tablet', function () { Cams.out(); drawSwitches(); }]])); }
    else if (no.cams) R.push(['Eufy cameras button', 'Show it again', function () { setNo('cams', false); drawSwitches(); }]);
    if (Home.state()) R.push(['Apple Home', Home.state() === 'ok' ? Home.all().length + ' switches' : Home.state(), function () { if (Home.state() !== 'ok') PAD.send({ act: 'settings' }); else Home.refresh(); }]);
    Home.all().forEach(shows);
    R.push(['Athan at prayer times', Athan.word(), function () { $('settings').querySelector('.done').click(); Athan.open(true); }]);
    R.push(Cars.row()); R.push(Music.row()); R = R.concat(Music.rowBass());
    if (window.TV) TV.rows(esc).forEach(function (r) { R.push(r); });
    Voice.rows(esc).forEach(function (r) { R.push(r); });
    Watch.rows().forEach(function (r) { R.push(r); });
    if (window.Guard) R.push(Guard.row());
    R.push(['PIN for Settings and unpinning', PAD.code ? 'Change' : 'Choose one', function () { Lock.make(false); }], ['Open the clock by itself', 'Set up', function () { PAD.send({ act: 'home' }); }]);
    Faces.rows().forEach(function (r) { R.push(r); });
    return R;
  }
  function rows() { $('rows').innerHTML = list().map(function (r, i) { return '<div class="r"><span>' + r[0] + '</span><i data-r="' + i + '" data-d="-1">‹</i><b data-r="' + i + '" data-d="1">' + r[1] + '</b><i data-r="' + i + '" data-d="1">›</i></div>'; }).join(''); }
  $('rows').onclick = function (e) { var i = e.target.getAttribute('data-r'), r = i && list()[+i]; if (r) { r[2](+e.target.getAttribute('data-d')); save(); rows(); draw(true); } };
  Watch.start({ say: say, burn: burn, tiles: mine, flip: function (d, done) { d.busy = true; drawSwitches(); svc(d).set(d, false, function (e) { d.busy = false; drawSwitches(); done(e); }, true); } });
  Faces.settings = function () { if (PAD.pinned && PAD.code) return Lock.ask(Settings); Settings(); };
  function Settings() { open = true; $('settings').hidden = false; rows(); }
  $('settings').querySelector('.done').onclick = function () { open = false; $('settings').hidden = true; PAD.send({ act: 'ownerDone' }); };
  var again;
  function update(tell) {
    Mosque.refresh(function (ok) {
      clearTimeout(again); again = setTimeout(update, ok ? 3 * 3600000 : 5 * 60000);
      if (ok) draw(true); if (open) rows();
      if (tell === true) say(ok ? 'Mosque times updated.' : 'Could not reach the mosque schedule. Check the internet connection.');
    });
  }
  PAD.awake = function () { draw(true); Alarms.check(); Athan.check(); burn(); refresh(); Faces.wake(); };
  document.addEventListener('visibilitychange', function () { if (!document.hidden) PAD.awake(); });
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(drawSwitches);
  Cams.start({ say: say, draw: drawSwitches, closed: function () { size(); if (open) rows(); } });
  Phone.start({ say: say, list: list, go: function (r, d) { r[2](d); save(); if (open) rows(); draw(true); } });
  Faces.start({ say: say, place: function () { return CITIES[cfg.city] || CITIES[0]; }, look: refresh }); size(); draw(true); update(); PAD.send({ act: 'ready' });
  /* the tablet's battery, in the corner */
  PAD.battery = function (n, plug) { var b = $('batt'); b.hidden = false; b.className = (plug ? 'plug' : '') + (n <= 15 && !plug ? ' low' : ''); b.firstChild.textContent = n + '%'; b.querySelector('.f').setAttribute('width', Math.max(2, 35 * n / 100)); b.setAttribute('aria-label', 'Battery ' + n + ' percent' + (plug ? ', charging' : '')); PAD.level = n; };
  PAD.say = say; /* messages from the app */
  PAD.pin = function (on, code) { if (PAD.pinned === on && PAD.code === code) return; PAD.pinned = on; PAD.code = code; document.body.classList.toggle('pinned', on); if (on && open && !Lock.fresh()) $('settings').querySelector('.done').click(); if (open) rows(); Faces.redo(); drawSwitches(); PAD.send({ act: 'cal' }); };
  document.body.classList.toggle('pinned', !!PAD.pinned);
  Alarms.start({ say: say, draw: drawSwitches });
  Athan.start({ say: say });
  TV.start({ say: say, look: function () { if (open) rows(); } });
  Music.start({ say: say, tiles: mine, set: function (d, on, done) { d.busy = true; drawSwitches(); svc(d).set(d, on, function (e) { d.busy = false; if (e) say(trouble(e)); drawSwitches(); done(e); }, true); }, size: size, look: function () { if (open) rows(); }, shut: function () { if (open) $('settings').querySelector('.done').click(); Watch.panel(false); Faces.close(); } });
  Cars.start({ say: say, look: function () { if (open) rows(); }, closed: function () { size(); if (open) rows(); } });
  Voice.start({ tiles: mine, say: say, closed: function () { size(); if (open) rows(); }, place: function () { return (CITIES[cfg.city] || CITIES[0])[0]; }, set: function (d, on, done) { d.busy = true; drawSwitches(); svc(d).set(d, on, function (e) { d.busy = false; drawSwitches(); done(e); }, true); } });
  var tick = 0;
  setInterval(function () { if (++tick % 3) refresh(); else keepUp(); }, 100000);
  keepUp(); setInterval(draw, 1000);
})();
