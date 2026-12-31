/* Tablet 2: the wall switches, their spots, and Settings. */
(function () {
  var $ = function (i) { return document.getElementById(i); }, wall = $('wall');
  function load(k, d) { try { return JSON.parse(localStorage.getItem(k)) || d; } catch (e) { return d; } }
  function keep(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) {} }
  function esc(t) { return String(t).replace(/[&<>"]/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; }); }
  var clearing;
  function say(s) { PAD.last = s; $('msg').textContent = s; $('msg').style.opacity = 1; clearTimeout(clearing); clearing = setTimeout(function () { $('msg').style.opacity = 0; }, 5000); }

  /* --- the switches, each in its own spot --- */
  var spots = load('spots', []), cfg = load('two', { rest: 60, light: null });
  function svc(d) { return d.group ? Pair : d.dreo ? Dreo : Kasa; }
  /* two LED strips work as one switch: on when either is on, and one tap changes both */
  var Pair = { hidden: function () { return false; }, hide: function (d) { d.group.forEach(function (x) { if (!svc(x).hidden(x)) svc(x).hide(x); }); }, set: function (d, on, done) {
    var left = d.group.length, bad = null; d.group.forEach(function (x) { x.busy = true; svc(x).set(x, on, function (e) { x.busy = false; if (e) bad = e; if (!--left) done(bad); }, true); });
  } }, led = null;
  function isLed(d) { return /^\s*leds?\b/i.test(d.name); }
  function all() {
    var L = Kasa.list().concat(Dreo.list()), G = L.filter(isLed); if (cfg.apart || G.length < 2) return L;
    led = led || { key: 'group:led', name: 'LEDs' }; led.group = G; led.on = G.some(function (d) { return d.on && !d.off; }); led.off = G.every(function (d) { return d.off; });
    /* it takes the spot of the first of them */
    if (spots.indexOf(led.key) < 0) { var i = spots.length; G.forEach(function (d) { var k = spots.indexOf(d.key); if (k >= 0 && k < i) i = k; }); if (i < spots.length) { spots.splice(i, 0, led.key); keep('spots', spots); } }
    return L.map(function (d) { return d === G[0] ? led : d; }).filter(function (d) { return G.indexOf(d) < 0; });
  }
  /* a new switch gets the next free spot; one that is hidden or gone for a while keeps its own */
  function mine() {
    var L = all(), n = spots.length;
    L.forEach(function (d) { if (spots.indexOf(d.key) < 0) spots.push(d.key); });
    if (spots.length !== n) keep('spots', spots);
    return L.sort(function (a, b) { return spots.indexOf(a.key) - spots.indexOf(b.key); });
  }
  function byKey(k) { return all().filter(function (d) { return d.key === k; })[0]; }
  function trade(a, b) { var i = spots.indexOf(a), j = spots.indexOf(b); if (i < 0 || j < 0) return; spots[i] = b; spots[j] = a; keep('spots', spots); }

  /* the TV: switches like the others, in the last row */
  var TVS = [['power', 'TV'], ['vol', 'Volume'], ['youtube', 'YouTube'], ['off', 'All off']], tvOn = true, tvLit = false, tvSoon = null, ICON = { mute: '<path class="f" d="M3 9.500v5h3.500L11 18.500v-13L6.500 9.500z"/><path d="M15.500 9.500l5 5M20.500 9.500l-5 5"/>', youtube: '<rect x="2" y="5" width="20" height="14" rx="4"/><path class="f" d="M10 9v6l5-3z"/>', off: '<path d="M20 14.500A8.500 8.500 0 1 1 9.500 4a7 7 0 0 0 10.500 10.500z"/>', clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3.500 2"/>' }, tvs = {};
  /* lying down, the TV's buttons are on a long remote beside the switches; standing up there is no room for it, and they are switches */
  var far = $('remote'), beside = false;
  function onWall() { return beside ? TVS.slice(3) : TVS; }
  function drop(n) { n.remove(); if (n.glow) n.glow.remove(); }
  function drawRemote(from) {
    var see = beside && !!from; far.hidden = !see; [$('batt'), $('gear')].forEach(function (x) { var to = see ? $('rb') : document.body; if (x.parentNode !== to) to.appendChild(x); });
    if (see) ['power', 'pad', 'back', 'youtube', 'vol'].forEach(function (k) { var n = $('r-' + k); n.key = 'tv:' + k; n.className = 'rk ' + k + (k === 'power' && tvLit ? ' on' : '') + (n === down ? ' press' : ''); });
  }
  function drawTv(from) {
    tvLit = tvSoon !== null ? tvSoon : !!(TV.get().ready && TV.get().on); drawRemote(from); var here = onWall();
    TVS.forEach(function (t) { var n = tvs[t[0]]; if (n && (!tvOn || !from || here.indexOf(t) < 0)) { drop(n); delete tvs[t[0]]; } }); if (!tvOn || !from) return;
    here.forEach(function (t, i) {
      var n = tvs[t[0]];
      if (!n) { n = tvs[t[0]] = make({ key: 'tv:' + t[0] }); delete tiles[n.key]; n.lastChild.textContent = t[1]; n.querySelector('b').innerHTML = t[0] === 'power' ? '' : t[0] === 'vol' ? '<em>+</em><em>\u2212</em>' : '<svg viewBox="0 0 24 24">' + ICON[t[0]] + '</svg>'; }
      n.className = 's tv ' + (t[0] === 'off' ? 'alloff' : t[0]) + ' w' + (from + i) % 3 + (t[0] === 'power' && tvLit ? ' on' : '') + (n === down ? ' press' : ''); if (t[0] === 'power') n.querySelector('b').textContent = tvLit ? 'On' : 'Off';
      var p = at[from + i], room = p[2] - 24; n.lastChild.style.width = room + 'px'; fit(n.lastChild, room); put(n, p);
    });
  }
  var offAt = 0;
  function tvTap(k, low) {
    if (k === 'off') {
      if (Date.now() - offAt > 6000) { offAt = Date.now(); return say('Tap again to turn off the lights, the sound system and the TV.'); } offAt = 0;
      var L = all().filter(function (d) { return !d.off && d.on && !d.busy && !/always\s*on/i.test(d.name) && /light|lamp|bulb|\bleds?\b|chandelier|sound|speaker|music|stereo/i.test(d.name); }), S = TV.get();
      say('Good night.'); L.forEach(function (d) { d.busy = true; want[d.key] = false; svc(d).set(d, false, function (e) { d.busy = false; delete want[d.key]; if (e) say(trouble(e)); draw(); }, true); });
      if (S.ready && S.on) power(false); return draw();
    }
    if (TV.busy()) return say('Look at your TV and press Allow with its remote.'); if (!TV.get().ready) return TV.look();
    if (k === 'power') return power(!tvLit);
    if (k === 'vol') return TV.ask({ do: 'key', key: low ? 'VOLDOWN' : 'VOLUP', n: 2 }, oops); /* the one on the wall; the remote's is in pad() */
    if (k === 'youtube') { if (!TV.get().on) { tvSoon = true; say('Turning on the TV…'); } else say('Opening YouTube…'); draw(); TV.ask({ do: 'open', app: 'youtube' }, function (e) { tvSoon = null; oops(e); draw(); }); }
  }
  /* these work the moment they are touched. The middle of the round pad is OK; an arrow or the volume that is held goes on */
  var warmAt = 0;
  function warm() { if (Date.now() - warmAt > 20000 && TV.get().ready && TV.get().on) { warmAt = Date.now(); PAD.send({ act: 'tv', do: 'ready' }); } }
  function pad(n, e) {
    var b = n.getBoundingClientRect(), x = (e.clientX - b.left) / b.width - .5, y = (e.clientY - b.top) / b.height - .5, k = n.id === 'r-back' ? 'RETURN' : n.id === 'r-vol' ? (x < 0 ? 'VOLDOWN' : 'VOLUP') : Math.sqrt(x * x + y * y) < .25 ? 'ENTER' : Math.abs(x) > Math.abs(y) ? (x < 0 ? 'LEFT' : 'RIGHT') : y < 0 ? 'UP' : 'DOWN', times = 0;
    n.setAttribute('data-k', k); if (TV.busy() || !TV.get().ready) return tvTap('pad'); var mine = {}; n.turn = mine;
    (function go() { TV.ask({ do: 'key', key: k, n: 1 }, function (e) { if (e) return oops(e); if (k !== 'ENTER' && k !== 'RETURN' && down === n && n.turn === mine && times < 60) hold = setTimeout(function () { if (down === n && n.turn === mine) go(); }, times++ ? 130 : 420); }); })();
  }
  function oops(e) { if (e) say(e); }
  function power(on) { if (tvSoon !== null) return; tvSoon = on; draw(); if (on) say('Turning on the TV…'); TV.ask({ do: on ? 'on' : 'off' }, function (e) { tvSoon = null; if (e && !/already/.test(e)) say(e); draw(); }); }
  var level = -1, CW = 308, CH = 520, EDGE = 12, z = 1, W = 0, H = 0, at = [], tiles = {}, want = {}, order = [];
  /* they fill the whole screen: the best number of columns, then every spot is stretched to its share; a shorter last row gets wider ones */
  /* the gear and the battery sit on the last switch's wood, above the strip that Android keeps for its own swipes */
  function corners() {
    var p = at[at.length - 1], b = $('batt').style, g = $('gear').style; wall.style.zoom = z; wall.style.setProperty('--h', (CH - 70).toFixed(1) + 'px');
/* beside the last switch, where its plate leaves room */ var side = Math.max(0, (p[2] - (CH - 70) * .7) / 2 * z), foot = 62 * z + 8;
    g.bottom = foot + 'px'; g.right = W - (p[0] + p[2]) * z + Math.max(0, side - 48) / 2 + 'px'; b.bottom = foot + 4 + 'px'; b.transform = ''; b.left = p[0] * z + Math.max(0, side - 54) / 2 + 'px';
  }
  function byRemote(n) {
    /* 1340 by 800 is the owner's tablet: the remote is 236 by 772 there */
    var all = n + 1, m = Math.min(H / 800, W / 1100), R = [], i, k, r; far.style.zoom = m; far.style.height = (H - 28 * m) / m + 'px';
    var rows = Math.min(3, all), cols = Math.ceil(all / rows), room = W - 300 * m; while (cols > 5 && room / cols / (H / rows) < .72) { rows++; cols = Math.ceil(all / rows); }
    z = Math.min(H / (rows * 440), room / (cols * 330)); CH = (H / z - EDGE) / rows; CW = Math.min(366, (room - 24 * m) / z / cols);
    for (i = all; i > 0; i -= cols) R.push(Math.min(cols, i));
    var grid = cols * CW * z, gap = Math.max(0, Math.min(62 * m, (W - grid - 236 * m) / 3)), left = Math.max(4, (W - grid - gap - 236 * m) / 2 - (CW - (CH - 70) * .755) / 4 * z);
    far.style.left = (left + grid + gap) / m + 'px'; far.style.top = '14px';
    R.forEach(function (c, r) { for (k = 0; k < c; k++) at.push([left / z + ((cols - c) / 2 + k) * CW, EDGE + r * CH, CW]); });
    wall.style.zoom = z; wall.style.setProperty('--h', (CH - 70).toFixed(1) + 'px'); ['bottom', 'right', 'left', 'transform'].forEach(function (x) { $('gear').style[x] = $('batt').style[x] = ''; });
  }
  function even(n, last, tall) {
    /* three full rows whenever that comes out even; otherwise the TV has its own row */
    var R = [], i, k, all = n + last, side = tall ? 3 : all / 3, cols = tall ? 3 : 6; if (all % 3 === 0 && all > 8 && all < 22) { cols = side; for (i = all; i > 0; i -= cols) R.push(cols); n = last = 0; }
    for (i = n; i > 0; i -= cols) R.push(Math.min(cols, i)); for (i = last; i > 0; i -= cols) R.push(Math.min(cols, i));
    z = Math.min(W / (cols * 308), H / (R.length * 440)); var full = W / z - 2 * EDGE; CW = full / cols; CH = (H / z - EDGE) / R.length;
    R.forEach(function (m, r) { for (k = 0; k < m; k++) at.push([EDGE + (full - m * CW) / 2 + k * CW, EDGE + r * CH, CW]); }); corners();
  }
  function place(n) {
    W = window.innerWidth; H = window.innerHeight; at = []; $('gear').hidden = !n; $('batt').hidden = !n || level < 0; if (!n) return;
    var best = 0, cols = 1, tall = W < H;
    var last = tvOn ? TVS.length : 0;
    /* with the TV's row every switch has the same size, and a shorter row stands in the middle */
    beside = !!last && !tall; if (beside) return byRemote(n); if (last) return even(n, last, tall);
    for (var c = 1; c <= n; c++) { var r = Math.ceil(n / c), k = Math.min(W / (c * 308), H / (r * 520)); if (k > best + 1e-6) { best = k; cols = c; } }
    z = best; var rows = Math.ceil(n / cols), full = W / z - 2 * EDGE; CH = (H / z - EDGE) / rows;
    for (var i = 0; i < n; i++) { var row = Math.floor(i / cols), many = row === rows - 1 ? n - row * cols : cols; CW = full / many; at.push([EDGE + (i - row * cols) * CW, EDGE + row * CH, CW]); }
    CW = full / cols; corners();
  }
  function put(n, p, up) { if (n.glow) { n.glow.className = 'glow' + (/ on\b/.test(n.className) ? ' on' : '') + (/ off\b/.test(n.className) ? ' off' : ''); n.glow.style.width = p[2].toFixed(1) + 'px'; n.glow.style.transform = 'translate(' + p[0].toFixed(1) + 'px,' + p[1].toFixed(1) + 'px)'; } n.style.width = p[2].toFixed(1) + 'px'; n.style.transform = 'translate(' + p[0].toFixed(1) + 'px,' + p[1].toFixed(1) + 'px)' + (up ? ' scale(1.05)' : ''); }
  function fit(s, room) { room = room || s.room; if (!room) return; s.room = room; s.style.fontSize = ''; var w = s.scrollWidth; if (w > room) s.style.fontSize = Math.max(22, 38 * (room - 2) / w) + 'px'; }
  function make(d) {
    var n = document.createElement('div'); n.setAttribute('role', 'switch'); n.innerHTML = '<div class="g"></div><div class="p"><div class="i"><div class="k"><div class="dle"><b></b></div></div><u></u><u></u></div></div><span></span>';
    n.key = d.key; wall.appendChild(n);
    /* its light lies on the wall behind all of them */
    var g = n.glow = document.createElement('div'); g.className = 'glow'; g.innerHTML = '<i></i>'; wall.insertBefore(g, wall.firstChild); return tiles[d.key] = n;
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
    drawTv(L.length);
    for (var k in tiles) if (!keys[k]) { drop(tiles[k]); delete tiles[k]; }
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
    if (!e.isPrimary || drag || !(e.target === document.body || e.target === document.documentElement || wall.contains(e.target) || far.contains(e.target) && !e.target.closest('#gear'))) return;
    cancel(); from = [e.clientX, e.clientY]; warm();
    var n = e.target.closest('.p,.s>span,.rk'); n = n && n.closest('.s,.rk');
    if (n && /^tv:/.test(n.key)) { down = n; press(n, true); if (/^r-(pad|vol|back)$/.test(n.id)) pad(n, e); }
    else if (n) { down = n; press(n, true); hold = setTimeout(function () { lift(n); }, 480); }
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
    at.forEach(function (q, i) { if (i >= order.length) return; var a = Math.abs(q[0] - me[0]) / CW, b = Math.abs(q[1] - me[1]) / CH, m = Math.max(a, b); if (m < best) { best = m; to = i; } });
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
    var n = down; cancel(); if (!n || /^r-(pad|vol|back)$/.test(n.id)) return; if (/^tv:/.test(n.key)) { var b = (n.querySelector('.k') || n).getBoundingClientRect(); return tvTap(n.key.slice(3), e.clientY > b.top + b.height / 2); } flip(byKey(n.key));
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
  var open = false, RESTS = [[60, 'After 1 minute'], [300, 'After 5 minutes'], [0, 'Never']], LIGHTS = [[null, "Tablet's own"], [.25, '25%'], [.5, '50%'], [.75, '75%'], [1, '100%']];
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
    if (Kasa.all().concat(Dreo.all()).filter(isLed).length > 1) R.push(['Both LEDs on one switch', cfg.apart ? 'No' : 'Yes', function () { cfg.apart = !cfg.apart; keep('two', cfg); known = null; draw(); }]);
    R.push(['TV']); TV.rows(esc).forEach(function (x) { R.push(x); });
    R.push(['Music on Tablet 1'], Signs2.row()); Signs2.more().forEach(function (x) { R.push(x); }); R.push(['Voice']); Ears.rows(esc).forEach(function (x) { R.push(x); });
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
  PAD.back = function () { if (Signs2.back() || Ears.back()) return; if (!$('lock').hidden) return $('kc').click(); if (!$('ask').hidden) return $('keep').click(); if (signing) return closeLogin(); if (open) shut(); };
  PAD.pin = function (on, code) { if (PAD.pinned === on && PAD.code === code) return; PAD.pinned = on; PAD.code = code; if (on && open && !Lock.fresh()) shut(); if (open) rows(); };
  PAD.rest = function (on) { resting = on; if (on) { if (open && !signing) shut(); } else quick(true); };
  PAD.battery = function (n, plug) {
    var b = $('batt'), first = level < 0; level = n; b.className = plug ? 'plug' : n <= 15 ? 'low' : ''; b.lastChild.textContent = n + '%'; b.querySelector('.f').setAttribute('width', (19 * n / 100).toFixed(1)); if (first) b.hidden = !order.length;
    $('low').hidden = plug || n > 15; $('low').textContent = 'Battery ' + n + '%. Plug it in.'; };
  PAD.awake = function () { draw(); quick(true); };
  document.addEventListener('visibilitychange', function () { if (!document.hidden) PAD.awake(); });
  Ears.start({ say: say, look: function () { if (open) rows(); } });
  Signs2.start();
  Phone2.start({ list: list, go: function (r) { r[2](); if (open) rows(); } });
  TV.start({ say: say, look: function () { draw(); if (open) rows(); } });
  draw(); light(); PAD.send({ act: 'ready' }); quick(true); setTimeout(keepUp, 4000);
})();
