/* The owner's YouTube playlists: the lists, what plays next, the bass behind them, and the Bluetooth speakers.
   YouTube's own player sits in a small window of the app (Tile.java) over #mvid here, or over #dvid beside the clock. */
var Music = (function () {
  var $ = function (i) { return document.getElementById(i); }, B = document.body, env = null, S = PAD.music || { lists: [] }, SP = { list: [] };
  var on = false, side = '', setup = false, seen = '', L = {}, Q = null, at = -1, now = { s: -9 }, shuffle = false, been = [], bad = 0, wait = '', docked = false, still = 0, tick, looks = 0, bass = [], shown = [], raf = 0, noBass = false, low = false, pend = null;
  try { shuffle = localStorage.getItem('shuffle') === '1'; } catch (e) {}
  function send(o) { o.act = 'music'; PAD.send(o); }
  function esc(t) { return String(t).replace(/[&<>"]/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; }); }
  function any() { return S.lists.length > 0; }
  function list(id) { return S.lists.filter(function (x) { return x.id === id; })[0]; }
  function playing() { return now.s === 1 || now.s === 3; }
  function song() { return Q && L[Q] && L[Q][at] || null; }
  function time(s) { if (!s) return ''; var h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60; return (h ? h + ':' + ('0' + m).slice(-2) : m) + ':' + ('0' + s % 60).slice(-2); }
  var I = { sh: '<path d="M4 7h3l9 10h4M4 17h3l2.500-2.800M13.500 9.800L16 7h4M18 4.500L20.500 7 18 9.500M18 14.500l2.500 2.500-2.500 2.500"/>', back: '<path class="k" d="M19 5.500v13L9 12z"/><path d="M5.500 5.500v13"/>', next: '<path class="k" d="M5 5.500v13L15 12z"/><path d="M18.500 5.500v13"/>', pause: '<path class="k" d="M7.500 5.500h2v13h-2zM14.500 5.500h2v13h-2z"/>', play: '<path class="k" d="M8 5v14l11-7z"/>', bt: '<path d="M7 7.500l10 9-5 4.500V3l5 4.500-10 9"/>', sp: '<rect x="6" y="3" width="12" height="18" rx="3"/><circle cx="12" cy="14" r="3.500"/><path d="M12 7v.01"/>', x: '<path d="M6 6l12 12M18 6L6 18"/>' };
  function v(k) { return '<svg viewBox="0 0 24 24">' + I[k] + '</svg>'; }
  function qr(t) { var q = qrcode(0, 'M'), n, d = ''; q.addData(t); q.make(); n = q.getModuleCount(); for (var y = 0; y < n; y++) for (var x = 0; x < n; x++) if (q.isDark(y, x)) d += 'M' + (x + 3) + ' ' + (y + 3) + 'h1v1h-1z'; return '<svg class="qr" shape-rendering="crispEdges" viewBox="0 0 ' + (n + 6) + ' ' + (n + 6) + '"><path d="' + d + '"/></svg>'; }

  /* --- the screen --- */
  function put(i, h) { var n = $(i); if (n.was !== h) { n.was = h; n.innerHTML = h; } }
  function paint() {
    var c = song(), s = now.s, need = !!(on && (!any() || setup || S.ended) && !(now.s !== -9 && !Q));
    B.classList.toggle('mset', need); if (env && !$('settings').hidden) env.look();
    if (on) {
      put('mlists', S.lists.map(function (x) { return '<div class="it' + (x.id === seen ? ' on' : '') + '" role="button" data-l="' + x.id + '"><span>' + esc(x.n) + '</span><em>' + (x.c || '') + '</em></div>'; }).join('') + (any() ? '<div class="it dim" role="button" data-l="+"><span>' + (S.in ? 'Account' : 'Update playlists') + '</span></div>' : ''));
      var p = list(seen), A = L[seen]; $('mname').textContent = p ? p.n : '';
      put('msongs', A ? A.length ? A.map(function (x, i) { return '<div class="it' + (Q === seen && i === at ? ' on' : '') + (x.no ? ' no' : '') + '" role="button" data-s="' + i + '"><span>' + esc(x.n) + '</span><em>' + (x.t ? time(x.t) : '') + '</em></div>'; }).join('') : '<p>Nothing on this playlist yet.</p>' : p ? '<p>' + (A === null ? 'I could not get the songs. Tap the playlist again.' : 'Getting the songs…') + '</p>' : '');
      $('mt').textContent = c ? c.n : now.t || (any() ? 'Pick a song' : ''); $('ma').textContent = c ? c.a : now.a || '';
      put('mk', '<div role="button" aria-label="Shuffle" data-k="sh"' + (shuffle ? ' class="lit"' : '') + '>' + v('sh') + '</div><div role="button" aria-label="Back" data-k="back">' + v('back') + '</div><div role="button" class="pp" aria-label="' + (playing() ? 'Pause' : 'Play') + '" data-k="pp">' + v(playing() ? 'pause' : 'play') + '</div><div role="button" aria-label="Next" data-k="next">' + v('next') + '</div><div role="button" aria-label="Bluetooth speakers" data-k="sp"' + (SP.list.some(function (x) { return x.on; }) ? ' class="lit"' : '') + '>' + v('bt') + '</div>');
      power(); where();
      $('mwhy').textContent = need ? '' : S.why || '';
      if (need) door();
      $('mspk').hidden = side !== 'sp'; if (side === 'sp') speakers_();
    }
    $('dt').textContent = c ? c.n : now.t || ''; $('da').textContent = c ? c.a : now.a || '';
    put('dk', '<div role="button" aria-label="' + (playing() ? 'Pause' : 'Play') + '" class="pp" data-k="pp">' + v(playing() ? 'pause' : 'play') + '</div><div role="button" aria-label="Next" data-k="next">' + v('next') + '</div><div role="button" aria-label="Turn the music off" data-k="off">' + v('x') + '</div>');
    place();
  }
  /* where YouTube's window goes: in the middle of this screen, or in a strip beside the clock, which makes room for it */
  function place() {
    var d = !on && s_() !== -9; if (d !== docked) { docked = d; B.classList.toggle('docked', d); env.size(); }
    if (s_() === -9 && !pend) return; var n = $(on ? 'mvid' : 'dvid'), r = n.getBoundingClientRect(); if (!r.width) return;
    var k = [r.left, r.top, r.width, r.height, window.innerWidth].map(Math.round).join(); if (k !== place.was) { place.was = k; send({ do: 'place', x: r.left, y: r.top, w: r.width, h: r.height, of: window.innerWidth }); }
  }
  function s_() { return pend ? 3 : now.s; }
  function door() {
    var h; if (S.has && S.code) h = '<h2>Scan with your phone to log in</h2>' + qr(S.at.replace(/^http:/, 'https:') + '?user_code=' + encodeURIComponent(S.code)) + '<p>Scan it, tap Continue, and pick your Google account.<br>Your phone should show this code:</p><b>' + esc(S.code) + '</b>';
    else if (S.has && S.ended && !setup) h = '<h2>Log in again</h2><p>One moment…</p>';
    else if (!S.in && !S.door) h = '<h2>Music</h2>' + (outside ? '<p>Sign in to YouTube once. Your playlists then come by themselves.</p><div class="row"><button class="big" data-b="sign">Sign in</button></div>' : failed ? '<p>I could not read your playlists. Check the internet.</p><div class="row"><button class="big" data-b="mine">Try again</button></div>' : '<p>Getting your playlists…</p>');
    else h = '<h2>' + (S.in ? 'Your account' : 'Log in to YouTube') + '</h2>' + (S.door ? qr(S.door) : '') + '<p>' + (S.in ? 'Scan this to set up “Play on clock” on your phone.' : 'Scan this with your phone to log in.') + '<br>The phone must be on the same Wi-Fi.</p>';
    if (S.why) h += '<p class="y">' + esc(S.why) + '</p>';
    h += '<div class="row">' + (S.has && !S.in && !S.code ? '<button data-b="login">Log in</button>' : '') + (S.has && S.code ? '<button data-b="door">Google setup</button>' : '') + (S.in ? '<button data-b="out">Log out</button>' : '') + (any() ? '<button data-b="done">Done</button>' : '') + '</div>'; put('mdoor', h);
  }
  function openSetup() { if (!S.in && !S.has) return mine(true); setup = true; if (now.s !== -9) off(); if (S.has && !S.in) send({ do: 'login' }); else send({ do: 'door', on: true }); }
  /* the owner's playlists, from the YouTube sign-in this tablet has; looked at again when Music opens */
  var outside = false, failed = false, readAt = 0;
  function mine(now_) { if (S.in || !now_ && Date.now() - readAt < 600000) return; readAt = Date.now(); outside = failed = false; send({ do: 'mine' }); if (now_ && any()) env.say('Looking for new playlists…'); paint(); }
  function read(n, in_) { outside = !in_; failed = in_ && !n; if (!n) readAt = 0; if (outside && any()) { env.say('YouTube signed this tablet out. Sign in once more.'); setup = true; } paint(); }
  function signed() { outside = false; setup = false; readAt = 0; if (!on) show(true); mine(true); }
  function show(v_) {
    if (v_ === on) return; on = v_; B.classList.toggle('musicing', v_); side = ''; clearInterval(tick);
    if (v_) {
      if (any() && !S.ended) { send({ do: 'look' }); if (!seen || !list(seen)) seen = Q || S.lists[0].id; open_(seen, true); } else if (!any()) setup = false; else { setup = false; send({ do: 'login' }); }
      if (!S.has) mine(); send({ do: 'again' }); send({ do: 'speakers' });
      /* what was added on YouTube shows up by itself */
      tick = setInterval(function () { if (!document.hidden && S.in) { send({ do: 'look' }); if (list(seen) && !list(seen).link) send({ do: 'songs', id: seen }); } }, 300000);
    } else { setup = false; send({ do: 'door', on: false }); send({ do: 'quiet' }); }
    send({ do: 'bars', on: v_ }); if (v_) askLoud(); paint(); if (v_) { bars_(); setTimeout(place, 60); }
  }
  function open_(id, quiet) {
    seen = id; if (!list(id)) return;
    send({ do: 'songs', id: id }); paint();
  }
  /* --- playing --- */
  function start(id, i, how) {
    var p = list(id); if (!p) return false; seen = id; been = []; bad = 0;
    if (!L[id] || !L[id].length) { Q = id; at = -1; wait = id; send({ do: 'songs', id: id }); paint(); return true; }
    Q = id; at = i === undefined ? first() : i; if (at < 0) return false; pend = { v: L[id][at].v };
    now = { s: 3 }; ship(); return true;
  }
  /* a song sent from the phone's Share button */
  function sent(v, t) { Q = null; at = -1; been = []; bad = 0; wait = ''; setup = false; pend = { v: v, at: t || 0 }; now = { s: 3, t: 'From your phone' }; ship(); }
  function ship() { paint(); var p = pend; pend = null; if (!p) return; p.do = 'play'; send(p); paint(); }
  function first() { var A = L[Q] || [], ok = A.map(function (x, i) { return x.no ? -1 : i; }).filter(function (i) { return i >= 0; }); return !ok.length ? -1 : shuffle ? ok[Math.floor(Math.random() * ok.length)] : ok[0]; }
  function step(d) {
    var A = L[Q]; if (!A || !A.length) return; var i = at;
    if (d < 0) { if (been.length) i = been.pop(); else for (var a = 0; a < A.length; a++) { i = (i - 1 + A.length) % A.length; if (!A[i].no) break; } }
    else { been.push(at); if (been.length > 100) been.shift(); if (shuffle && A.length > 2) { var tries = 0; do i = Math.floor(Math.random() * A.length); while ((i === at || A[i].no || been.slice(-Math.floor(A.length / 2)).indexOf(i) >= 0) && ++tries < 60); } else for (var b = 0; b < A.length; b++) { i = (i + 1) % A.length; if (!A[i].no) break; } }
    at = i; pend = { v: A[i].v }; now = { s: 3 }; ship();
  }
  function pause() { if (s_() !== -9) { send({ do: 'go', on: false }); } }
  function resume() { if (now.s === -9) { if (Q && (!seen || seen === Q) && L[Q] && at >= 0) { pend = { v: L[Q][at].v }; now = { s: 3 }; ship(); return true; } var id = seen && list(seen) ? seen : any() ? S.lists[0].id : ''; return id ? start(id) : false; } send({ do: 'go', on: true }); return true; }
  function off() { wait = ''; send({ do: 'close' }); }
  function press(k) { if (k === 'pp') playing() ? pause() : resume(); else if (k === 'next') step(1); else if (k === 'back') step(-1); else if (k === 'off') off(); else if (k === 'sh') { shuffle = !shuffle; try { localStorage.setItem('shuffle', shuffle ? '1' : '0'); } catch (e) {} paint(); } else if (k === 'sp') { side = side === 'sp' ? '' : 'sp'; if (side) send({ do: 'speakers', ask: true }); else send({ do: 'quiet' }); paint(); } }
  function key(e) { var n = e.target.closest('[data-k]'); if (n) press(n.getAttribute('data-k')); }
  $('mk').onclick = key; $('dk').onclick = key; $('dt').onclick = $('da').onclick = function () { env.shut(); show(true); };
  $('mlists').onclick = function (e) { var n = e.target.closest('[data-l]'), id = n && n.getAttribute('data-l'); if (!n) return; if (id === '-') { if (Q === seen) off(); send({ do: 'forget', id: seen }); delete L[seen]; seen = ''; return; } if (id === '+') { openSetup(); return paint(); } open_(id); $('msongs').scrollTop = 0; };
  $('msongs').onclick = function (e) { var n = e.target.closest('[data-s]'), i = n && +n.getAttribute('data-s'); if (!n) return; if (L[seen][i].no) return env.say('Its owner lets that song play only on YouTube itself.'); if (Q === seen && i === at && now.s !== -9) return press('pp'); start(seen, i); };
  $('mdoor').onclick = function (e) { var b = e.target.getAttribute('data-b'); if (b === 'done') { setup = false; send({ do: 'door', on: false }); paint(); } else if (b === 'sign') send({ do: 'sign' }); else if (b === 'mine') mine(true); else if (b === 'login') send({ do: 'login' }); else if (b === 'door') { setup = true; S.code = ''; send({ do: 'door', on: true }); } else if (b === 'out') { off(); L = {}; Q = null; seen = ''; send({ do: 'out' }); send({ do: 'door', on: true }); } else if (b === 'forget') { if (Q === seen) off(); send({ do: 'forget', id: seen }); seen = ''; } };
  /* --- from the app --- */
  function state(n) {
    var was = S; S = n; if (S.in && !was.in) { setup = false; env.say('Logged in. Here are your playlists.'); } if (!was.lists.length && any()) { setup = false; }
    if (on && any() && (!seen || !list(seen))) { open_(S.lists[0].id, true); } if (on && S.ended && !was.ended) send({ do: 'login' }); paint();
  }
  function songs(id, A) {
    if (A === null && L[id]) return; var c = Q === id && song(); L[id] = A;
    if (Q === id && A) { var vid = c ? c.v : now.v, i = A.map(function (x) { return x.v; }).indexOf(vid); if (i >= 0) at = i; }
    if (wait === id && A) { wait = ''; if (A.length) return start(id); env.say('That playlist is empty.'); } paint();
  }
  var ended = 0, errs = 0;
  function now_(n) {
    var o = now; now = n; if (Date.now() - askedAt < 1500 && o.v === n.v && o.c !== undefined) n.c = o.c; if (on) where(); if (n.s === -9) { ended = errs = 0; still = 0; paint(); watch(); return; }
    if (n.n > ended) { ended = n.n; if (n.s === 0) { step(1); return; } } if (n.s === 1) bad = 0;
    if (n.en > errs) { errs = n.en; bad++; var c = song();
      if (n.e === -1) env.say('I could not reach YouTube. Check the internet.'); else if (n.e === 153) env.say('YouTube did not accept this player. Tell me so I can fix it.'); else if (!Q) env.say('That one cannot be played here. Its owner lets it play only on YouTube itself.'); else if (!L[Q]) env.say('That one cannot be played here.'); else if (bad > 5) { env.say('Several songs in a row will not play here.'); off(); } else { env.say((c ? c.n : 'That song') + ' cannot be played here, so I skipped it.'); step(1); } return; }
    /* a playlist that the player goes through by itself */
    if (n.v && L[Q] && (!song() || song().v !== n.v)) { var i = L[Q].map(function (x) { return x.v; }).indexOf(n.v); if (i >= 0) at = i; }
    if (playing()) still = 0; else if (!still) still = Date.now(); if (o.s !== n.s || o.v !== n.v || o.t !== n.t) paint(); watch();
  }
  setInterval(function () { if (still && !on && Date.now() - still > 600000) off(); }, 30000);
  /* the assistant listens or talks: the music goes low */
  new MutationObserver(function () { var t = B.classList.contains('talk'); if (t !== low) { low = t; if (now.s !== -9) send({ do: 'loud', v: t ? 12 : 100 }); } }).observe(B, { attributes: true, attributeFilter: ['class'] });
  /* --- where the song is: drag or tap to go to another part --- */
  var part = -1, askedAt = 0;
  function long() { var c = song(); return now.d || c && c.t || 0; }
  function clock(s) { s = Math.max(0, Math.floor(s)); var h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60; return (h ? h + ':' + ('0' + m).slice(-2) : m) + ':' + ('0' + s % 60).slice(-2); }
  function where() {
    var n = $('mseek'), d = now.s === -9 ? 0 : long(), c = part >= 0 ? part * d : now.c || 0; if (!d) c = 0; n.classList.toggle('none', !d);
    n.children[0].textContent = clock(c); n.children[2].textContent = clock(d); var x = d ? Math.min(100, c / d * 100) + '%' : '0%'; n.querySelector('i').style.width = x; n.querySelector('u').style.left = x; n.setAttribute('aria-valuetext', clock(c));
  }
  function to(t) { var d = long(); if (now.s === -9 || !d) return false; now.c = Math.max(0, Math.min(d - 1, t)); askedAt = Date.now(); send({ do: 'seek', t: Math.round(now.c) }); where(); return true; }
  function aim(e) { var r = $('mseek').children[1].getBoundingClientRect(); part = Math.max(0, Math.min(1, (e.clientX - r.left) / r.width)); where(); }
  $('mseek').addEventListener('pointerdown', function (e) { if (now.s === -9 || !long()) return; try { $('mseek').setPointerCapture(e.pointerId); } catch (x) {} aim(e); });
  $('mseek').addEventListener('pointermove', function (e) { if (part >= 0) aim(e); });
  $('mseek').addEventListener('pointerup', function () { if (part >= 0) { var t = part * long(); part = -1; to(t); } });
  $('mseek').addEventListener('pointercancel', function () { part = -1; where(); });
  /* --- the bass: the real sound, in the middle the lowest --- */
  var top_ = .5, caps = [], fall = [], beat = 0;
  function bars_() {
    raf = 0; if (!on) return; var c = $('mbass'), W = c.clientWidth, H = c.clientHeight, g = c.getContext('2d'), M = 24, w = W / (2 * M), live = playing(), moving = false, k, v = [];
    if (c.width !== W || c.height !== H) { c.width = W; c.height = H; } g.clearRect(0, 0, W, H);
    /* 24 out of the 32 parts, evened out with their neighbors; quiet songs reach as high as loud ones */
    for (k = 0; k < M; k++) { var q = k * 31 / (M - 1), a = Math.floor(q), x = (bass[a] || 0) * (1 - q + a) + (bass[a + 1] || 0) * (q - a); v[k] = live ? x * (1 + .55 * k / M) : 0; }
    var m = Math.max.apply(null, v); top_ = Math.max(.3, m > top_ ? top_ + (m - top_) * .4 : top_ - (top_ - m) * .004);
    var low_ = live ? Math.min(1, ((bass[1] || 0) + (bass[2] || 0) + (bass[3] || 0)) / 3 / top_) : 0; beat += (low_ * low_ * low_ - beat) * (low_ * low_ * low_ > beat ? .5 : .12);
    if (beat > .01) { var r = g.createRadialGradient(W / 2, H, 0, W / 2, H, W * .62); r.addColorStop(0, 'rgba(255,120,24,' + .34 * beat + ')'); r.addColorStop(.5, 'rgba(190,70,10,' + .15 * beat + ')'); r.addColorStop(1, 'rgba(120,40,4,0)'); g.fillStyle = r; g.fillRect(0, 0, W, H); moving = true; }
    for (k = 0; k < M; k++) {
      var e = 0, n = 0; for (var z = -2; z <= 2; z++) if (v[k + z] !== undefined) { e += v[k + z] * (3 - Math.abs(z)); n += 3 - Math.abs(z); }
      var goal_ = Math.pow(Math.min(1, e / n / top_), 1.7), h = shown[k] || 0, o = caps[k] || 0, u = fall[k] || 0;
      shown[k] = h += (goal_ - h) * (goal_ > h ? .5 : .14); caps[k] = o += (h - o) * (h > o ? .3 : .06); fall[k] = u += (h - u) * (h > u ? .14 : .03); if (h + o + u > .008) moving = true; else shown[k] = caps[k] = fall[k] = 0;
    }
    /* three soft waves, one behind the other: the last ones sink more slowly */
    if (moving) [[fall, 1, 'rgba(120,48,8,.5)', 0], [caps, .93, 'rgba(176,78,14,.5)', 0], [shown, .84, 'rgba(236,122,30,.55)', 1]].forEach(function (A) {
      var P = [], N = 2 * M, y = function (a) { return H - 6 - a * H * .93 * A[1]; }; for (var i = 0; i < N; i++) P.push([(i + .5) * W / N, y(A[0][i < M ? M - 1 - i : i - M])]); P.unshift([0, P[0][1]]); P.push([W, P[N][1]]);
      function line() { g.moveTo(0, P[0][1]); for (var i = 1; i < P.length - 1; i++) g.quadraticCurveTo(P[i][0], P[i][1], (P[i][0] + P[i + 1][0]) / 2, (P[i][1] + P[i + 1][1]) / 2); g.lineTo(W, P[P.length - 1][1]); }
      var f = g.createLinearGradient(0, H * .06, 0, H); f.addColorStop(0, A[2]); f.addColorStop(.55, A[2].replace(/[\d.]+\)$/, '.26)')); f.addColorStop(1, A[2].replace(/[\d.]+\)$/, '.1)'));
      g.beginPath(); line(); g.lineTo(W, H); g.lineTo(0, H); g.closePath(); g.fillStyle = f; g.fill();
      if (A[3]) { g.beginPath(); line(); g.lineJoin = 'round'; g.strokeStyle = 'rgba(255,140,40,.13)'; g.lineWidth = 22; g.stroke(); g.strokeStyle = 'rgba(255,160,56,.2)'; g.lineWidth = 11; g.stroke(); g.strokeStyle = 'rgba(255,186,84,.5)'; g.lineWidth = 3; g.stroke(); }
    });
    if (moving || live && !noBass) raf = requestAnimationFrame(bars_);
  }
  function bars(t) { if (t === null) { noBass = true; bass = []; return; } noBass = false; for (var i = 0; i < 32; i++) bass[i] = (t.charCodeAt(i) - 97) / 25; if (!raf && on) raf = requestAnimationFrame(bars_); }
  /* --- the sound system: its switch goes on, then the tablet connects to it by itself --- */
  var goal = 0;
  function amp() { return env ? env.tiles().filter(function (d) { return !d.kind && /\b(sound|speakers?|stereo|sound ?bar|receiver|amp)\b/i.test(d.name); })[0] : null; }
  function power() {
    var d = amp(), n = $('msw'), c = SP.list.some(function (x) { return x.on; }); n.hidden = !d; if (!d) return; if (c || !d.on && !d.busy) goal = 0;
    n.className = (d.on && !d.off ? 'on' : '') + (d.busy || goal > Date.now() ? ' busy' : '') + (d.off ? ' gone' : ''); put('msw', '<i>' + v('sp') + '</i><b>' + esc(d.name) + '</b><em>' + (d.off ? 'Offline' : d.busy ? '…' : !d.on ? 'Off' : c ? 'Connected' : goal > Date.now() ? 'Connecting…' : 'On') + '</em>');
  }
  function sound(v_, done) {
    var d = amp(); if (!d) return; goal = v_ ? Date.now() + 75000 : 0; if (v_) send({ do: 'speakers', ask: true });
    env.set(d, v_, function (e) { if (e) goal = 0; else if (v_) { send({ do: 'wake' }); setTimeout(paint, 76000); } else send({ do: 'rest' }); paint(); if (done) done(e); }); paint();
  }
  $('msw').onclick = function () { var d = amp(); if (!d || d.busy) return; if (d.off) return env.say(d.name + ' is offline.'); sound(!d.on); };
  /* --- how loud: the tablet's own music volume, so it also works on a Bluetooth speaker --- */
  var loudAt = 0, dragging = false;
  function level(x) { x = Math.max(0, Math.min(1, x)); $('mvol').querySelector('i').style.width = x * 100 + '%'; $('mvol').setAttribute('aria-valuenow', Math.round(x * 100)); return x; }
  function slide(e) { var r = $('mvol').querySelector('div').getBoundingClientRect(), x = level((e.clientX - r.left) / r.width); lev = goal = x; loudAt = Date.now(); if (slide.was !== Math.round(x * 50)) { slide.was = Math.round(x * 50); PAD.send({ act: 'volume', v: x }); } }
  $('mvol').addEventListener('pointerdown', function (e) { dragging = true; slide.was = -1; try { $('mvol').setPointerCapture(e.pointerId); } catch (x) {} slide(e); });
  $('mvol').addEventListener('pointermove', function (e) { if (dragging) slide(e); });
  ['pointerup', 'pointercancel'].forEach(function (k) { $('mvol').addEventListener(k, function () { dragging = false; }); });
  function askLoud(any_) { if ((on || any_ === true) && !document.hidden) send({ do: 'volume' }); } setInterval(askLoud, 2000);
  /* --- hand signs, seen by the front camera while music is on: a finger that circles is the volume, an open hand pauses, a sweep skips --- */
  var hands = false, /* only Tablet 2 watches for hands: this tablet's own camera stays closed */ handsNo = '', asked = false, watching = null, lev = .3, sentLev = -1, ringT = 0, up = false, by_ = 0, did_ = 0, didBy = 0, told2 = '', toldAt = 0, ups = {}, turned = 0, goal = .3, gliding = 0, looks = '', beat = 0;
  function watch() { var w = hands && now.s !== -9 && (playing() || !still || Date.now() - still < 300000), a = w && on && !asked; if (w === watching && !a) return; watching = w; if (!w) ups[1] = false; if (!w && by_ !== 2) { up = false; $('mring').hidden = true; } if (a) asked = true; send({ do: 'hands', on: w, ask: a }); }
  setInterval(watch, 5000);
  /* Tablet 2 watches for hands as well while there is music here; it is told whether there is, and how loud it is */
  /* the owner can turn it off */
  var far = true; try { far = localStorage.getItem('handsTwo') !== '0'; } catch (e) {}
  function two() { var m = { do: 'two', on: far && now.s !== -9 && (playing() || !still || Date.now() - still < 300000), v: Math.round(lev * 1000) / 1000, up: up && by_ === 2, p: playing() }, s = JSON.stringify(m); if (s === told2 && Date.now() - toldAt < 20000 || PAD.two !== 'here') return; told2 = s; toldAt = Date.now(); send(m); }
  setInterval(two, 3000);
  function ring(h, ms) { var n = $('mring'); n.innerHTML = h; n.hidden = false; clearTimeout(ringT); if (ms) ringT = setTimeout(function () { n.hidden = true; }, ms); }
  function dial() { var r = 44, c = 2 * Math.PI * r; return '<svg viewBox="0 0 100 100"><circle cx="50" cy="50" r="44"/><circle class="a" cx="50" cy="50" r="44" stroke-dasharray="' + (c * lev).toFixed(1) + ' ' + c.toFixed(1) + '" transform="rotate(-90 50 50)"/></svg><b>' + Math.round(lev * 100) + '</b>'; }
  /* the ring lives only as long as a hand is really seen: without a word from the camera for a moment it goes, whatever got lost */
  setInterval(function () { if (up && Date.now() - beat > (by_ === 2 ? 4000 : 2000)) { ups = {}; up = false; $('mring').hidden = true; two(); } }, 500);
  function hand(m, from) {
    from = from || 1; if (from !== 2 || !far && m.e !== 'hello' && m.e !== 'gone' || m.e === 'palm' || m.e === 'swipe') return;
    if (m.e === 'hold') { if (up && by_ === from) beat = Date.now(); return; }
    if (from === 2) { if (m.e === 'hello') { told2 = ''; return two(); } if (m.e === 'gone') { ups[2] = false; if (up && by_ === 2) { up = false; $('mring').hidden = true; } return; } }
    if (m.e === 'no') { handsNo = /NotAllowed/.test(m.why) ? 'Camera not allowed' : 'No camera'; return; } if (m.e === 'on') { handsNo = ''; return; }
    if (m.e === 'pace' && m.every) looks = ', ' + (1000 / m.every).toFixed(0) + ' looks a second';
    if (m.e === 'pace' || m.e === 'bad' || m.e === 'ready') return console.log('hands ' + JSON.stringify(m)); if (now.s === -9 || from === 1 && !hands) return;
    /* both tablets may see the same hand: the one that turns it has it, and one that only holds a ring up does not keep the other from working */
    var t = Date.now(), other = up && by_ !== from, idle = t - turned > 700;
    if (m.e === 'ring') { ups[from] = m.on; if (m.on) { if (other) return; by_ = from; up = true; beat = t; goal = lev; turned = 0; askLoud(true); sentLev = -1; ring(dial(), 60000); } else { if (other || !up) return; if (ups[3 - from]) { by_ = 3 - from; return two(); } up = false; ring(dial(), 700); } two(); }
    else if (m.e === 'turn') { if (from === 1 && !ups[1] || other && !idle) return; up = ups[from] = true; beat = t; if (other) goal = lev; by_ = from; turned = t; goal = Math.max(0, Math.min(1, goal + m.by * .22)); loudAt = t; glide(); }
    else { if (up && !idle || t - did_ < 1500 && didBy !== from) return; did_ = t; didBy = from; up = false; ups = {};
      if (m.e === 'palm') { ring('<i>' + v(playing() ? 'pause' : 'play') + '</i>', 1100); press('pp'); } else { ring('<i>' + v(m.right ? 'next' : 'back') + '</i>', 1100); press(m.right ? 'next' : 'back'); } two(); }
  }
  /* the looks come in steps, the volume does not: it glides after the finger */
  function glide() {
    if (gliding) return; gliding = setInterval(function () {
      var d = goal - lev; lev = Math.abs(d) < .004 ? goal : lev + d * .3; loudAt = Date.now(); level(lev); two(); if (up) ring(dial(), 60000);
      if (Math.abs(lev - sentLev) >= .015 || lev === goal && lev !== sentLev) { sentLev = lev; PAD.send({ act: 'volume', v: lev }); }
      if (lev === goal) { clearInterval(gliding); gliding = 0; }
    }, 40);
  }
  /* --- speakers --- */
  function speakers(n) { SP = n; paint(); }
  function speakers_() {
    var h = SP.may === 'ask' ? '<p>Allow “Nearby devices”, so the clock can see your speakers.</p><button data-p="ask">Allow</button>' : SP.may === 'none' ? '<p>This tablet has no Bluetooth.</p>' : SP.may === 'off' ? '<p>Bluetooth is off.</p><button data-p="set">Turn it on</button>'
      : SP.list.map(function (x) { return '<div class="it' + (x.on ? ' on' : '') + '" role="button" data-p="' + x.id + '"><span>' + esc(x.n) + '</span><em>' + (x.on ? 'Connected' : x.busy ? 'Connecting…' : x.known ? '' : 'New') + '</em></div>'; }).join('') + (SP.list.length ? '' : '<p>' + (SP.looking ? 'Looking…' : 'No speakers yet.') + '</p>') + '<button data-p="find">' + (SP.looking ? 'Looking for new ones…' : 'Find a new speaker') + '</button>' + (no_ ? '<p>' + esc(no_) + ' did not answer. Turn it on and tap it again, or connect it in the tablet’s own list.</p><button data-p="set">Open the tablet’s list</button>' : '');
    put('mspl', h);
  }
  var no_ = ''; $('mspl').onclick = function (e) { var n = e.target.closest('[data-p]'), p = n && n.getAttribute('data-p'); if (!n) return; if (p === 'ask') send({ do: 'speakers', ask: true }); else if (p === 'set') send({ do: 'bluetooth' }); else if (p === 'find') { no_ = ''; send({ do: 'find' }); } else { no_ = ''; send({ do: 'connect', id: p }); } };
  /* --- what was meant, or null when it was not about the music. "t" is made plain by the assistant --- */
  function named(q) {
    if (/^ *(my |the )?(liked?|likes|favou?rites?)( (songs?|videos?|music|playlist))* *$/.test(q) && list('LL')) return { list: 'LL' }; q = q.replace(/\b(the|my|some|a|playlist|play list|songs?|music|please|from)\b/g, ' ').replace(/\s+/g, ' ').trim(); if (!q) return null; var f = function (n) { return String(n).toLowerCase().replace(/['’]/g, '').replace(/[^a-z0-9 ]/g, ' ').replace(/\b(the|my|playlist|songs?|music)\b/g, ' ').replace(/\s+/g, ' ').trim(); };
    var e = S.lists.filter(function (x) { return f(x.n) === q; })[0] || S.lists.filter(function (x) { var n = f(x.n); return n && q.replace(/s$/, '') === n.replace(/s$/, ''); })[0] || (q.length > 3 && S.lists.filter(function (x) { return (' ' + f(x.n) + ' ').indexOf(' ' + q + ' ') >= 0; })[0]); if (e) return { list: e.id };
    var P = [Q, seen].concat(S.lists.map(function (x) { return x.id; })); for (var i = 0; i < P.length; i++) { var A = L[P[i]] || []; for (var j = 0; j < A.length; j++) if (f(A[j].n) === q || q.length > 5 && f(A[j].n).indexOf(q) === 0) return { list: P[i], i: j }; } return null;
  }
  function meant(t) {
    if (!any() || /\b(you ?tube|tv|quran|athan|adhan|alarm|timer|dont|car|corvette|charger)\b/.test(t)) return null; var r, here = now.s !== -9;
    if (/^ (please )?(play |go to )?(the )?(next|skip)( (this|that|the|it|to the next))?( (song|track|one))?( please)? $/.test(t)) return here ? { do: 'next' } : null;
    if (/^ (please )?(play |go (back )?to )?(the )?(previous|last) (song|track|one)( again)?( please)? $/.test(t)) return here ? { do: 'back' } : null;
    if (/^ (please )?(pause|stop|turn off|shut off|close)( the| my| this)? (music|songs?|playlist)( please)? $/.test(t) || here && /^ pause $/.test(t)) return { do: /pause/.test(t) ? 'pause' : 'stop' };
    if (/^ (please )?(resume|continue|unpause|keep playing)( the| my)?( music| songs?| playlist)?( please)? $/.test(t)) return here || /music|song|playlist/.test(t) ? { do: 'resume' } : null;
    if (/^ (please )?(play|start|put on|turn on)( the| my| some)? (music|songs|playlist)( please)? $/.test(t)) return { do: 'resume' };
    if (here && (r = /^ (?:please )?(?:skip|go|jump|fast|move|rewind)(?: it| the song)?( forward| ahead| back| backwards?)?(?: by)?(?: (\d+|ten|fifteen|twenty|thirty|a) (seconds?|minutes?))?(?: (forward|ahead|back))?(?: please)? $/.exec(t)) && (r[1] || r[2] || r[4] || /rewind/.test(t))) { var am = { ten: 10, fifteen: 15, twenty: 20, thirty: 30, a: 1 }[r[2]] || +r[2] || 10; if (/minute/.test(r[3] || '')) am *= 60; return { do: 'jump', by: /back|rewind/.test(t) ? -am : am }; }
    if (here && /\b(what|whats|which)\b.*\b(playing|song|track)\b|\bwho sings\b/.test(t)) return { do: 'what' };
    if (/^ (please )?(open|show)( me)?( the| my)? (music|playlists?)( please)? $/.test(t)) return { do: 'open' };
    if (r = /^ (?:please |can you )*(?:(shuffle)|play|start|put on)\b(.*?)( shuffled)? $/.exec(t)) { var m = named(' ' + r[2] + ' '); if (m) return { do: 'play', m: m, shuffle: !!(r[1] || r[3]) }; if (/\bplay ?list\b/.test(r[2])) return { do: 'none' }; }
    return null;
  }
  /* does it, and says what in a few words */
  function act(m) {
    var c = song(); if (m.do === 'next') { step(1); return 'Next song.'; } if (m.do === 'back') { step(-1); return 'Going back.'; } if (m.do === 'pause') { pause(); return 'Paused.'; } if (m.do === 'stop') { off(); return 'Music off.'; }
    if (m.do === 'resume') return resume() ? 'Playing.' : 'There is no playlist yet. Open Music on the tablet.'; if (m.do === 'what') return c || now.t ? (c ? c.n : now.t) + (c && c.a ? ', by ' + c.a : '') + '.' : 'I am not sure.';
    if (m.do === 'jump') return to((now.c || 0) + m.by) ? (m.by > 0 ? 'Going forward.' : 'Going back.') : 'I cannot do that yet.';
    if (m.do === 'open') { env.shut(); show(true); return 'Here is your music.'; } if (m.do === 'none') return 'I do not see that playlist. You have ' + S.lists.slice(0, 6).map(function (x) { return x.n; }).join(', ') + '.';
    if (m.shuffle) shuffle = true; start(m.m.list, m.m.i); return 'Playing ' + (m.m.i === undefined ? list(m.m.list).n : L[m.m.list][m.m.i].n) + '.';
  }
  return { qr: qr, start: function (e) { env = e; paint(); }, open: function () { show(true); }, close: function () { if (side) { side = ''; send({ do: 'quiet' }); return paint(); } if (setup && any()) { setup = false; send({ do: 'door', on: false }); return paint(); } show(false); }, hand: hand, volume: function (x) { if (!dragging && Date.now() - loudAt > 1500) { level(x); lev = goal = x; two(); if (!$('mring').hidden && $('mring').querySelector('b')) ring(dial(), up ? 60000 : 2500); } }, read: read, signed: signed, sent: sent, switched: function () { if (on) power(); }, noSound: function (k) { goal = 0; paint(); env.say(k ? 'The sound system is on, but it did not connect. Tap the speaker button and pick it.' : 'Tap the speaker button and pick your sound system once. After that it connects by itself.'); }, state: state, songs: songs, now: now_, bars: bars, speakers: speakers, speakerNo: function (n) { no_ = n; paint(); },
    place: function () { place.was = ''; place(); }, width: function () { return docked ? 216 : 0; }, stay: function () { return on && (playing() || B.classList.contains('mset')); }, showing: function () { return on; }, dark: function () { if (on) { side = ''; show(false); } }, any: any, names: function () { return S.lists.map(function (x) { return x.n; }); }, meant: meant, act: act,
    row: function () { return ['Music from YouTube', S.ended ? 'Log in again' : S.in ? S.lists.length + ' playlists' : any() ? S.lists.length + ' playlists' : 'Open', function () { env.shut(); show(true); }]; }, rowBass: function () { return [['Volume by finger, seen by Tablet 2', far ? 'On' : 'Off', function () { far = !far; try { localStorage.setItem('handsTwo', far ? '1' : '0'); } catch (e) {} if (!far) { ups = {}; up = false; clearInterval(gliding); gliding = 0; $('mring').hidden = true; } told2 = ''; two(); }]].concat(noBass ? [['Bass bars', 'This tablet does not share its sound', function () {}]] : []); } };
})();
