/* Tablet 2: the wall switches, their spots, and Settings. */
(function () {
  var $ = function (i) { return document.getElementById(i); }, wall = $('wall');
  function load(k, d) { try { return JSON.parse(localStorage.getItem(k)) || d; } catch (e) { return d; } }
  function keep(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) {} }
  function esc(t) { return String(t).replace(/[&<>"]/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; }); }
  var clearing;
  function say(s) { $('msg').textContent = s; $('msg').style.opacity = 1; clearTimeout(clearing); clearing = setTimeout(function () { $('msg').style.opacity = 0; }, 5000); }

  /* --- the switches, each in its own spot --- */
  var spots = load('spots', []);
  function svc(d) { return d.dreo ? Dreo : Kasa; }
  function all() { return Kasa.list().concat(Dreo.list()); }
  /* a new switch gets the next free spot; one that is hidden or gone for a while keeps its own */
  function mine() {
    var L = all(), n = spots.length;
    L.forEach(function (d) { if (spots.indexOf(d.key) < 0) spots.push(d.key); });
    if (spots.length !== n) keep('spots', spots);
    return L.sort(function (a, b) { return spots.indexOf(a.key) - spots.indexOf(b.key); });
  }
  function byKey(k) { return all().filter(function (d) { return d.key === k; })[0]; }
  function trade(a, b) { var i = spots.indexOf(a), j = spots.indexOf(b); if (i < 0 || j < 0) return; spots[i] = b; spots[j] = a; keep('spots', spots); }

  var level = -1, CW = 308, CH = 520, EDGE = 12, z = 1, W = 0, H = 0, at = [], tiles = {}, want = {}, order = [];
  /* they fill the whole screen: the best number of columns, then every spot is stretched to its share; a shorter last row gets wider ones */
  function place(n) {
    W = window.innerWidth; H = window.innerHeight; at = []; $('gear').hidden = !n; $('batt').hidden = !n || level < 0; if (!n) return;
    var best = 0, cols = 1;
    for (var c = 1; c <= n; c++) { var r = Math.ceil(n / c), k = Math.min(W / (c * 308), H / (r * 520)); if (k > best + 1e-6) { best = k; cols = c; } }
    z = best; var rows = Math.ceil(n / cols), full = W / z - 2 * EDGE; CH = (H / z - EDGE) / rows;
    for (var i = 0; i < n; i++) { var row = Math.floor(i / cols), many = row === rows - 1 ? n - row * cols : cols; CW = full / many; at.push([EDGE + (i - row * cols) * CW, EDGE + row * CH, CW]); }
    CW = full / cols; wall.style.zoom = z; /* the gear sits on the last switch's wood, above the strip that Android keeps for its own swipes */ $('gear').style.bottom = 62 * z + 10 + 'px'; $('gear').style.right = (EDGE + 10) * z + 6 + 'px'; $('batt').style.bottom = 62 * z + 16 + 'px'; $('batt').style.left = (at[n - 1][0] + 19) * z + 6 + 'px'; wall.style.setProperty('--h', (CH - 70).toFixed(1) + 'px');
  }
  function put(n, p, up) { n.style.width = p[2].toFixed(1) + 'px'; n.style.transform = 'translate(' + p[0].toFixed(1) + 'px,' + p[1].toFixed(1) + 'px)' + (up ? ' scale(1.05)' : ''); }
  function fit(s, room) { room = room || s.room; if (!room) return; s.room = room; s.style.fontSize = ''; var w = s.scrollWidth; if (w > room) s.style.fontSize = Math.max(22, 38 * (room - 2) / w) + 'px'; }
  function make(d) {
    var n = document.createElement('div'); n.setAttribute('role', 'switch'); n.innerHTML = '<div class="g"></div><div class="p"><div class="i"><div class="k"><b></b></div><div class="l"></div></div></div><span></span>';
    n.key = d.key; wall.appendChild(n); return tiles[d.key] = n;
  }
  function draw() {
    if (drag) return;
    var L = mine(), keys = {};
    place(L.length); order = L.map(function (d) { return d.key; });
    L.forEach(function (d, i) {
      var fresh = !tiles[d.key], n = tiles[d.key] || make(d), on = d.key in want ? want[d.key] : !!d.on, off = d.off && !(d.key in want);
      keys[d.key] = 1;
      var c = 's w' + i % 3 + (off ? ' off' : on ? ' on' : '') + (n === down ? ' press' : ''), w = off ? 'Offline' : on ? 'On' : 'Off', b = n.querySelector('b'), s = n.lastChild;
      if (n.className !== c) n.className = c;
      if (b.textContent !== w) { b.textContent = w; n.setAttribute('aria-checked', on && !off); }
      var room = at[i][2] - 24; if (s.textContent !== d.name || s.room !== room) { s.textContent = d.name; n.setAttribute('aria-label', d.name); s.style.width = room + 'px'; fit(s, room); }
      if (fresh) { n.style.transition = 'none'; put(n, at[i]); n.offsetWidth; n.style.transition = ''; } else put(n, at[i]);
    });
    for (var k in tiles) if (!keys[k]) { tiles[k].remove(); delete tiles[k]; }
    $('empty').hidden = !!L.length || Kasa.ready() || Dreo.ready();
    /* a sign-in that ended by itself: say so, and where to tap */
    var over = !Kasa.ready() && Kasa.all().length ? 'Kasa' : !Dreo.ready() && Dreo.all().length ? 'Dreo' : ''; $('again').hidden = !over; $('again').textContent = over ? 'Your ' + over + ' sign-in has ended. Tap here to sign in again.' : '';
    if (!L.length && $('empty').hidden && !shownNone) { shownNone = true; say('No switches to show. Hold a finger on the screen for Settings.'); }
  }
  var shownNone = false;
  window.addEventListener('resize', function () { if (document.activeElement && document.activeElement.tagName === 'INPUT' && Math.abs(window.innerWidth - W) < 2) return; if (drag) end(false); draw(); });
  if (document.fonts) Promise.all([document.fonts.load('700 38px Mulish'), document.fonts.load('500 20px Mulish')]).then(function () { for (var k in tiles) fit(tiles[k].lastChild); });

  /* --- on and off --- */
  var sure = null, sureAt = 0;
  function trouble(e) { return e.ended ? 'Your Dreo sign-in has ended. Sign in again in Settings.' : e.code === -20651 ? 'Your Kasa sign-in has ended. Sign in again in Settings.' : e.msg; }
  function flip(d) {
    if (!d || d.busy) return;
    var on = !d.on, twice = sure === d.key && Date.now() - sureAt < 6000;
    /* a heater should never come on by a stray touch */
    if (!twice && (on && d.heat && !d.off || !on && /always\s*on/i.test(d.name))) { sure = d.key; sureAt = Date.now(); return say('Tap again to turn ' + (on ? 'on ' : 'off ') + d.name + '.'); }
    sure = null; d.busy = true; if (!d.off) want[d.key] = on; draw(); /* it moves under the finger; if the real one does not follow, it goes back */
    svc(d).set(d, on, function (e) { d.busy = false; delete want[d.key]; if (e) say(trouble(e)); draw(); });
  }

  /* --- fingers: tap to switch, hold and move to another spot, hold on the wall for Settings --- */
  var down = null, from, hold, drag = null, wide;
  function press(n, on) { if (n) n.classList.toggle('press', on); }
  function cancel() { clearTimeout(hold); press(down, false); down = null; from = null; }
  document.addEventListener('pointerdown', function (e) {
    if (!e.isPrimary || drag || !(e.target === document.body || e.target === document.documentElement || wall.contains(e.target))) return;
    cancel(); from = [e.clientX, e.clientY];
    var n = e.target.closest('.p,.s>span'); n = n && n.closest('.s');
    if (n) { down = n; press(n, true); hold = setTimeout(function () { lift(n); }, 480); }
    else hold = setTimeout(function () { from = null; settings(); }, 900);
  });
  function lift(n) {
    var i = order.indexOf(n.key); if (i < 0) return cancel();
    drag = { n: n, key: n.key, i: i, to: i, dx: 0, dy: 0, far: false }; press(n, false); down = null;
    document.body.classList.add('moving'); n.classList.add('up'); put(n, at[i], true);
    var s = drag.spot = document.createElement('div'); s.id = 'spot'; wall.insertBefore(s, wall.firstChild); mark(i);
    if (order.length > 1) say('Move it to the spot you want.');
  }
  function mark(i) { drag.spot.style.transform = 'translate(' + (at[i][0] + 3) + 'px,' + (at[i][1] - 5) + 'px)'; drag.spot.style.width = at[i][2] - 6 + 'px'; }
  document.addEventListener('pointermove', function (e) {
    if (!e.isPrimary || !from) return;
    var x = e.clientX - from[0], y = e.clientY - from[1];
    if (!drag) { if (Math.abs(x) + Math.abs(y) > 28) cancel(); return; }
    if (Math.abs(x) + Math.abs(y) > 14) drag.far = true;
    var p = at[drag.i], me = [p[0] + x / z, p[1] + y / z, p[2]], best = 1e9, to = drag.i;
    put(drag.n, me, true);
    at.forEach(function (q, i) { var a = Math.abs(q[0] - me[0]) / CW, b = Math.abs(q[1] - me[1]) / CH, m = Math.max(a, b); if (m < best) { best = m; to = i; } });
    if (best > .62) to = drag.i;
    if (to === drag.to) return;
    /* the one in that spot steps over to the empty one; any other goes back home */
    if (drag.to !== drag.i) { var o = tiles[order[drag.to]]; o.classList.remove('trade'); put(o, at[drag.to]); }
    if (to !== drag.i) { var t = tiles[order[to]]; t.classList.add('trade'); put(t, at[drag.i]); }
    drag.to = to; mark(to);
  });
  function end(done) {
    var d = drag; drag = null; from = null; if (!d) return;
    document.body.classList.remove('moving'); d.n.classList.remove('up'); d.spot.remove();
    for (var k in tiles) tiles[k].classList.remove('trade');
    if (done && d.to !== d.i) { trade(d.key, order[d.to]); say(byName(d.key) + ' and ' + byName(order[d.to]) + ' traded spots.'); }
    else if (done && !d.far && !PAD.pinned) hideAsk(byKey(d.key));
    draw();
  }
  function byName(k) { var d = byKey(k); return d ? d.name : 'Switch'; }
  document.addEventListener('pointerup', function (e) {
    if (!e.isPrimary) return; if (drag) return end(true);
    var n = down; cancel(); if (n) flip(byKey(n.key));
  });
  document.addEventListener('pointercancel', function (e) { if (!e.isPrimary) return; if (drag) end(false); cancel(); });
  document.addEventListener('contextmenu', function (e) { if (e.target.tagName !== 'INPUT') e.preventDefault(); });
  var asking = null;
  function hideAsk(d) { if (!d) return; asking = d; $('ask').querySelector('h2').textContent = d.name; $('ask').hidden = false; }
  $('keep').onclick = function () { asking = null; $('ask').hidden = true; };
  $('remove').onclick = function () { var d = asking; asking = null; $('ask').hidden = true; if (d && !svc(d).hidden(d)) svc(d).hide(d); known = null; draw(); };

  /* --- keeping up with the real switches: often while someone is near, less while the screen rests --- */
  var resting = false, skip = 0;
  function quick(now) {
    if (document.hidden || signing) return;
    if (now !== true && resting && ++skip % 3) return;
    Dreo.soon(draw); if (!Kasa.ready()) return; Kasa.near(draw); Kasa.far(draw);
  }
  setInterval(quick, 5000);
  var known = null;
  function keepUp() { /* devices added, renamed or removed in their own apps */
    if (document.hidden || signing || open || asking || drag || all().some(function (d) { return d.busy; })) return;
    known = known || all().map(function (d) { return d.key; });
    if (Kasa.ready()) Kasa.sync(kept); if (Dreo.ready()) Dreo.find(kept);
    function kept(e) {
      if (e) { if (!e.net && !e.svc) say(trouble(e)); return draw(); }
      if (known) { var N = all().filter(function (d) { return known.indexOf(d.key) < 0; }); if (N.length) say(N.length < 4 ? 'Added ' + N.map(function (d) { return d.name; }).join(', ') + '.' : N.length + ' switches added.'); }
      known = all().map(function (d) { return d.key; }); draw();
    }
  }
  setInterval(keepUp, 300000);

  /* --- sign-in --- */
  var signing = false, trying = false, kind = '', KEEP = ' The tablet keeps a coded copy of your password in locked storage, so you do not have to sign in again. Signing out removes it.';
  function openLogin(k) {
    kind = k; signing = true; $('why').textContent = ''; $('login').hidden = false; $('login').scrollTop = 0;
    $('lh').textContent = k === 'dreo' ? 'Dreo devices' : k === 'wifi' ? 'Your newer Kasa plugs' : 'Kasa switches';
    $('lt').textContent = (k === 'dreo' ? 'Sign in with the email and password from your Dreo app.' : k === 'wifi' ? 'Type your Kasa email and password once more, to reach these plugs over your Wi-Fi.' : 'Sign in with your TP-Link account, the one you use in the Kasa app.') + KEEP;
    $('signin').textContent = k === 'wifi' ? 'Connect' : 'Sign in'; $('mail').focus();
  }
  function closeLogin() { signing = trying = false; known = null; $('pass').value = ''; reveal(false); count(); $('mail').blur(); $('pass').blur(); $('login').hidden = true; draw(); if (open) rows(); }
  function reveal(on) { $('pass').type = on ? 'text' : 'password'; $('show').textContent = on ? 'Hide password' : 'Show password'; }
  function count() { var n = $('pass').value.length; $('many').textContent = n ? '(' + n + ' characters)' : ''; }
  $('pass').addEventListener('input', count);
  $('show').onclick = function () { reveal($('pass').type === 'password'); };
  $('login').querySelector('.done').onclick = closeLogin;
  $('again').onclick = function () { openLogin(/Dreo/.test($('again').textContent) ? 'dreo' : 'kasa'); };
  $('ek').onclick = function () { openLogin('kasa'); }; $('ed').onclick = function () { openLogin('dreo'); };
  function hint(s) { say(s + (load('told', 0) ? '' : ' For Settings, hold a finger on the empty wall.')); keep('told', 1); }
  $('form').onsubmit = function (e) {
    e.preventDefault(); if (trying) return;
    var m = $('mail').value.trim(), p = $('pass').value;
    if (!m || !p) { $('why').textContent = 'Enter your email and password.'; return; }
    trying = true; reveal(false); $('mail').blur(); $('pass').blur();
    if (kind === 'wifi') return joinWifi(m, p);
    $('why').textContent = 'Signing in…';
    (kind === 'dreo' ? Dreo : Kasa).login(m, p, function (e) {
      trying = false; if (!signing) return draw();
      var who = kind === 'dreo' ? 'Dreo' : 'Kasa';
      if (e) { $('why').textContent = e.net ? e.msg + " Check the tablet's internet connection." : who + ' said: ' + e.msg + ' (' + (e.code || 'no code') + ')'; return; }
      if (kind === 'kasa' && Kasa.more()) { trying = true; kind = 'wifi'; return joinWifi(m, p); }
      var n = (kind === 'dreo' ? Dreo : Kasa).list().length; closeLogin(); hint(n ? n + ' ' + who + (n === 1 ? ' switch' : ' switches') + ' added.' : 'Signed in to ' + who + ', but no devices were found.');
    });
  };
  function joinWifi(m, p) {
    $('why').textContent = 'Looking for your plugs on the Wi-Fi. This can take 30 seconds.';
    Kasa.connect(m, p, function (e, c) {
      trying = false; draw(); if (!signing) return;
      if (e) { $('why').textContent = e.msg; return; }
      closeLogin(); hint(Kasa.list().length + ' switches added.' + (c.login ? ' ' + c.login + ' refused this password.' : ''));
    });
  }

  /* --- settings: tap the words on the right to change a line --- */
  var open = false, cfg = load('two', { rest: 60, light: null }), RESTS = [[60, 'After 1 minute'], [300, 'After 5 minutes'], [0, 'Never']], LIGHTS = [[null, "Tablet's own"], [.25, '25%'], [.5, '50%'], [.75, '75%'], [1, '100%']];
  function light() { PAD.send({ act: 'light', v: cfg.light, rest: cfg.rest * 1000 }); }
  function next(L, v) { var i = 0; L.forEach(function (x, n) { if (x[0] === v) i = n; }); return L[(i + 1) % L.length][0]; }
  function word(L, v) { return (L.filter(function (x) { return x[0] === v; })[0] || L[0])[1]; }
  function list() {
    var R = [];
    function shows(d) { R.push([esc(d.name) + ' <small>' + (d.dreo ? 'Dreo' : 'Kasa') + (d.off ? ', offline' : '') + '</small>', svc(d).hidden(d) ? 'Hidden' : 'Showing', function () { svc(d).hide(d); known = null; draw(); }]); }
    R.push(['Switches']);
    if (Kasa.ready()) { Kasa.all().slice().sort(bySpot).forEach(shows); if (Kasa.more()) R.push([Kasa.more() + ' newer Kasa not connected yet', 'Connect', function () { openLogin('wifi'); }]); }
    if (Dreo.ready()) Dreo.all().forEach(shows);
    if (Kasa.ready()) R.push(['New Kasa switches', 'Look for them', function () { say('Looking…'); Kasa.find(function (e) { if (!e) Kasa.rescan(function () { draw(); if (open) rows(); }); say(e ? trouble(e) : Kasa.all().length + ' found in your Kasa account.'); }); }]);
    R.push(['Spots', 'Put in A to Z order', function () { var N = {}; Kasa.all().concat(Dreo.all()).forEach(function (d) { N[d.key] = d.name.toLowerCase(); }); spots.sort(function (a, b) { return (N[a] || '~') < (N[b] || '~') ? -1 : 1; }); keep('spots', spots); draw(); say('Your switches are in A to Z order.'); }]);
    R.push(['Accounts']);
    R.push(Kasa.ready() ? ['Kasa', 'Sign out', out('Kasa', Kasa)] : ['Kasa', 'Sign in', function () { openLogin('kasa'); }], Dreo.ready() ? ['Dreo', 'Sign out', out('Dreo', Dreo)] : ['Dreo', 'Sign in', function () { openLogin('dreo'); }]);
    R.push(['Screen']);
    R.push(['Dim when nobody touches it', word(RESTS, cfg.rest), function () { cfg.rest = next(RESTS, cfg.rest); keep('two', cfg); light(); }], ['Brightness', word(LIGHTS, cfg.light), function () { cfg.light = next(LIGHTS, cfg.light); keep('two', cfg); light(); }]);
    R.push(['This tablet']);
    R.push(['Pin it, so nothing else opens', PAD.pinned ? 'On. Tap to unpin' : 'Off. Tap to pin', function () { PAD.send({ act: 'pin' }); }], ['PIN for Settings and unpinning', PAD.code ? 'Change' : 'Choose one', function () { Lock.make(false); }], ['Open by itself when the tablet turns on', 'Set up', function () { PAD.send({ act: 'home' }); }], ['Tablet 2, version ' + esc(PAD.version || ''), 'Check for update', function () { PAD.send({ act: 'update' }); }]);
    return R;
  }
  function bySpot(a, b) { var i = spots.indexOf(a.key), j = spots.indexOf(b.key); return (i < 0 ? 999 : i) - (j < 0 ? 999 : j); }
  var outAt = {};
  function out(n, s) { return function () { if (Date.now() - (outAt[n] || 0) > 6000) { outAt[n] = Date.now(); return say('Tap again to sign out of ' + n + '.'); } outAt[n] = 0; s.out(); draw(); say('Signed out of ' + n + '.'); }; }
  function rows() { $('rows').innerHTML = list().map(function (r, i) { return r.length < 2 ? '<div class="h">' + r[0] + '</div>' : '<div class="r"><span>' + r[0] + '</span><b role="button" data-r="' + i + '">' + r[1] + '</b></div>'; }).join(''); }
  $('rows').onclick = function (e) { var i = e.target.getAttribute('data-r'), r = i && list()[+i]; if (r) { r[2](); rows(); } };
  function show() { open = true; $('settings').hidden = false; $('settings').scrollTop = 0; rows(); }
  function settings() { if (PAD.pinned && PAD.code) return Lock.ask(show); show(); }
  $('gear').onclick = settings;
  function shut() { open = false; $('settings').hidden = true; PAD.send({ act: 'ownerDone' }); draw(); }
  $('settings').querySelector('.done').onclick = shut;

  /* --- what the app tells the page --- */
  PAD.say = say;
  PAD.settings = settings;
  PAD.back = function () { if (!$('lock').hidden) return $('kc').click(); if (!$('ask').hidden) return $('keep').click(); if (signing) return closeLogin(); if (open) shut(); };
  PAD.pin = function (on, code) { if (PAD.pinned === on && PAD.code === code) return; PAD.pinned = on; PAD.code = code; if (on && open && !Lock.fresh()) shut(); if (open) rows(); };
  PAD.rest = function (on) { resting = on; if (on) { if (open && !signing) shut(); } else quick(true); };
  PAD.battery = function (n, plug) {
    var b = $('batt'), first = level < 0; level = n; b.className = plug ? 'plug' : n <= 15 ? 'low' : ''; b.lastChild.textContent = n + '%'; b.querySelector('.f').setAttribute('width', (19 * n / 100).toFixed(1)); if (first) b.hidden = !order.length;
    $('low').hidden = plug || n > 15; $('low').textContent = 'Battery ' + n + '%. Plug it in.'; };
  PAD.awake = function () { draw(); quick(true); };
  document.addEventListener('visibilitychange', function () { if (!document.hidden) PAD.awake(); });
  draw(); light(); PAD.send({ act: 'ready' }); quick(true); setTimeout(keepUp, 4000);
})();
