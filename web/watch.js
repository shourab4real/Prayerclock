/* The watch side: a dial face, a face of widgets, a pull-down panel, timers, night mode, and editing faces by holding one. */
var Watch = (function () {
  var $ = function (i) { return document.getElementById(i); }, B = document.body, env = null, last = null;
  var s = { mods: ['time', 'prayer', 'weather', 'cal', 'home', 'day'], night: 'auto', from: 23, to: 6 };
  try { var o = JSON.parse(localStorage.getItem('watch')); if (o) for (var k in o) s[k] = o[k]; } catch (e) {}
  function keep() { try { localStorage.setItem('watch', JSON.stringify(s)); } catch (e) {} }
  function esc(t) { return String(t).replace(/[&<>"]/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; }); }
  var DAY = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'], MON = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  function lit() { return env ? env.tiles().filter(function (d) { return d.on && !d.off && !d.kind; }).length : 0; }
  function short(ms) { var m = Math.max(0, Math.ceil(ms / 60000)), h = Math.floor(m / 60); return (h ? h + 'h ' : '') + m % 60 + 'm'; }
  /* --- widgets: [name, face it opens, picture of it now] --- */
  var KINDS = {
    time: ['Time', 'clock', function () { return '<b class="big">' + last.t + '</b><em>' + last.a + '</em>'; }],
    prayer: ['Next prayer', 'prayer', function () { return '<i>' + esc(last.label) + '</i><b>' + last.at.t + '</b><em>in ' + short(last.goal - Date.now()) + '</em>'; }],
    weather: ['Weather', 'weather', function () { var w = Faces.now(); return w ? w.art + '<b>' + w.deg + '°</b><em>' + w.say + '</em>' : '<i>Weather</i><em>Checking</em>'; }],
    cal: ['Up next', 'cal', function () { var e = Faces.soon(); return e && e.t !== undefined ? '<i>' + (e.all ? 'All day' : e.s < Date.now() ? 'Now' : (new Date(e.s).toDateString() === new Date().toDateString() ? '' : DAY[new Date(e.s).getDay()].slice(0, 3) + ' ') + Faces.clock(e.s)) + '</i><strong>' + esc(e.t) + '</strong>' : '<i>Calendar</i><em>' + (e === 'none' ? 'Nothing coming up' : 'Tap to set up') + '</em>'; }],
    home: ['Home', 'switch', function () { var n = lit(); return '<i>Home</i><b>' + n + '</b><em>' + (n === 1 ? 'thing on' : 'things on') + '</em>'; }],
    day: ['Date', 'cal', function () { var d = last.now; return '<i>' + DAY[d.getDay()] + '</i><b>' + d.getDate() + '</b><em>' + MON[d.getMonth()] + '</em>'; }],
    timer: ['Timer', '', function () { return '<i>Timer</i><b>' + (T ? left() : '0:00') + '</b><em>' + (T ? 'left' : 'Tap to start') + '</em>'; }]
  };
  var ORDER = Object.keys(KINDS), slot = -1;
  function cell(k) { return '<div class="w w-' + k + '" role="button" aria-label="' + KINDS[k][0] + '" data-w="' + k + '">' + KINDS[k][2]() + '</div>'; }
  /* drawn again only when something in it changed */
  var had = {}; function fill(id, L) { var h = L.map(cell).join(''); if (had[id] !== h) { had[id] = h; $(id).innerHTML = h; } }
  function widgets() {
    if (!last || !env) return;
    fill('mods', s.mods); fill('comps', ['prayer', 'weather', 'home', 'day']);
    if (B.classList.contains('apps')) top();
  }
  function top() { if (last) $('top').innerHTML = cell('time') + cell('prayer') + cell('weather'); }
  function tap(e) { var n = e.target.closest('.w'), k = n && n.getAttribute('data-w'); if (!k || held) return; if (k === 'timer') timer(true); else Faces.to(KINDS[k][1]); }
  ['mods', 'comps', 'top'].forEach(function (i) { $(i).onclick = tap; });
  /* --- dial --- */
  function dial() {
    var m = '', i, a; function P(r, t) { return (500 + r * Math.sin(t)).toFixed(1) + ' ' + (500 - r * Math.cos(t)).toFixed(1); }
    for (i = 0; i < 60; i++) { a = i * Math.PI / 30; m += '<path d="M' + P(478, a) + 'L' + P(i % 5 ? 460 : 436, a) + '" class="' + (i % 5 ? 'm' : 'h') + '"/>'; }
    for (i = 1; i < 13; i++) { a = i * Math.PI / 6; m += '<text x="' + (500 + 368 * Math.sin(a)).toFixed(1) + '" y="' + (500 - 368 * Math.cos(a) + 34).toFixed(1) + '">' + i + '</text>'; }
    $('dial').innerHTML = '<svg viewBox="0 0 1000 1000"><defs><linearGradient id="g" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff0b0"/><stop offset=".5" stop-color="#ffb347"/><stop offset="1" stop-color="#f0560f"/></linearGradient></defs><circle cx="500" cy="500" r="494" class="rim"/>' + m +
      '<path id="glow" class="arc"/><path id="arc" class="arc"/><text x="500" y="700" id="dn" class="dn"></text><g id="hh"><path d="M500 540V262"/></g><g id="mh"><path d="M500 552V120"/></g><g id="sh"><path d="M500 580V96"/></g><circle cx="500" cy="500" r="17" class="pin"/></svg>';
  }
  function hands() {
    if (!last || !$('hh')) return; var d = new Date(), sec = d.getSeconds(), min = d.getMinutes() + sec / 60, h = d.getHours() % 12 + min / 60;
    $('hh').setAttribute('transform', 'rotate(' + h * 30 + ' 500 500)'); $('mh').setAttribute('transform', 'rotate(' + min * 6 + ' 500 500)'); $('sh').setAttribute('transform', 'rotate(' + sec * 6 + ' 500 500)');
    /* a glowing arc on the rim runs from now to the next prayer, when it is under 12 hours away */
    var away = (last.goal - d) / 36e5, a = h * Math.PI / 6, b = a + away * Math.PI / 6; if (away <= 0 || away >= 11.900) { $('arc').setAttribute('d', ''); $('glow').setAttribute('d', ''); return; }
    function P(t) { return (500 + 494 * Math.sin(t)).toFixed(1) + ' ' + (500 - 494 * Math.cos(t)).toFixed(1); }
    var D = 'M' + P(a) + 'A494 494 0 ' + (away > 6 ? 1 : 0) + ' 1 ' + P(b); $('arc').setAttribute('d', D); $('glow').setAttribute('d', D);
  }
  /* --- timers: they keep the time of day they end, so a restart does not lose them --- */
  var T = s.end || 0, ring = null, sound = null;
  function left() { var n = Math.max(0, Math.ceil((T - Date.now()) / 1000)), h = Math.floor(n / 3600), m = Math.floor(n / 60) % 60, c = n % 60; return (h ? h + ':' + (m < 10 ? '0' : '') : '') + m + ':' + (c < 10 ? '0' : '') + c; }
  function wake() { try { sound = sound || new (window.AudioContext || window.webkitAudioContext)(); if (sound.state !== 'running') sound.resume(); } catch (e) {} }
  function begin(min) { wake(); T = Math.max(T, Date.now()) + min * 60000; s.end = T; keep(); paint(); }
  function stop() { T = 0; s.end = 0; keep(); clearInterval(ring); ring = null; B.classList.remove('ringing'); paint(); }
  function beep() { if (!sound) return; [0, .22, .44].forEach(function (at) { var o = sound.createOscillator(), g = sound.createGain(), t = sound.currentTime + at; o.frequency.value = 880; o.connect(g); g.connect(sound.destination); g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(.35, t + .02); g.gain.exponentialRampToValueAtTime(.001, t + .18); o.start(t); o.stop(t + .2); }); }
  function paint() {
    $('pill').hidden = !T; $('pill').textContent = ring ? 'Time is up. Tap to stop' : T ? left() : '';
    if (B.classList.contains('timing')) { $('tnow').textContent = T ? left() : '0:00'; $('tset').innerHTML = [1, 5, 10, 15, 30, 60].map(function (n) { return '<button data-m="' + n + '">+' + (n === 60 ? '1 hr' : n + ' min') + '</button>'; }).join('') + (T ? '<button data-m="0">Stop</button>' : ''); }
  }
  function second() {
    if (T && !ring && Date.now() >= T) { if (Date.now() - T > 600000) return stop(); up(); B.classList.add('ringing'); beep(); var n = 0; ring = setInterval(function () { if (++n > 120) return stop(); beep(); }, 1500); }
    if (T) paint(); if (Faces.here() === 'dial' && !document.hidden) hands();
    if (Faces.here() === 'mod' && T) { var w = document.querySelector('#mods .w-timer b'); if (w) w.textContent = left(); }
  }
  function timer(v) { Faces.close(); panel(false); B.classList.toggle('timing', v); paint(); }
  $('tset').onclick = function (e) { var m = e.target.getAttribute('data-m'); if (m === '0') stop(); else if (m) begin(+m); };
  $('tdone').onclick = function () { timer(false); }; $('pill').onclick = function () { if (ring) stop(); else timer(true); };
  /* --- pull-down panel --- */
  var light = .6;
  function panel(v) { B.classList.toggle('cc', v); if (v) { PAD.send({ act: 'bright' }); buttons(); } }
  var ICON = { moon: 'M20 14.500A8.500 8.500 0 1 1 9.500 4a7 7 0 0 0 10.500 10.500z', time: 'M9 1h6v2H9zM12 5a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM11 8h2v7h-2z', off: 'M11 2h2v10h-2zM7 5.500 8.300 7a6.500 6.500 0 1 0 7.400 0L17 5.500a8.500 8.500 0 1 1-10 0z', set: 'M3 6h10v2H3zM17 6h4v2h-4zM13.500 4H16v6h-2.500zM3 16h4v2H3zM11 16h10v2H11zM7.500 14H10v6H7.500z', face: 'M5 3h14v18H5zM7 5v14h10V5z' };
  function buttons() { $('ccb').innerHTML = [['moon', 'Night mode', B.classList.contains('dark')], ['time', 'Timer', !!T], ['off', sureOff ? 'Tap again' : 'All off', false], ['face', 'Edit faces', false], ['set', 'Settings', false]].filter(function (b) { return !PAD.pinned || b[0] !== 'face'; }).map(function (b) { return '<div class="cb' + (b[2] ? ' on' : '') + '" role="button" aria-label="' + b[1] + '" data-c="' + b[0] + '"><u><svg viewBox="0 0 24 24"><path fill-rule="evenodd" d="' + ICON[b[0]] + '"/></svg></u><span>' + b[1] + '</span></div>'; }).join(''); }
  var sureOff = 0;
  $('ccb').onclick = function (e) {
    var n = e.target.closest('.cb'), c = n && n.getAttribute('data-c'); if (!c) return;
    if (c === 'moon') { panel(false); return sleep(true); }
    if (c === 'time') return timer(true);
    if (c === 'set') { panel(false); return Faces.settings(); }
    if (c === 'face') { panel(false); return edit(true); }
    if (!sureOff) { sureOff = setTimeout(function () { sureOff = 0; buttons(); }, 5000); return buttons(); }
    clearTimeout(sureOff); sureOff = 0; panel(false);
    allOff();
  };
  function allOff() { /* never the doors, nor anything named Always On */
    var L = env.tiles().filter(function (d) { return d.on && !d.off && !d.busy && !d.kind && !/always\s*on/i.test(d.name); }), bad = 0, wait = L.length;
    if (!wait) return env.say('Everything is already off.');
    L.forEach(function (d) { env.flip(d, function (e) { if (e) bad++; if (!--wait) env.say(bad ? bad + ' did not turn off. Check the Home face.' : 'Everything is off.'); }); });
  }
  $('cc').onclick = function (e) { if (e.target === $('cc')) panel(false); };
  function level(v) { light = Math.max(.02, Math.min(1, v)); $('light').firstElementChild.style.height = light * 100 + '%'; }
  function drag(e) { var r = $('light').getBoundingClientRect(), t = e.touches ? e.touches[0] : e; level((r.bottom - t.clientY) / r.height); PAD.send({ act: 'bright', v: light }); if (e.cancelable) e.preventDefault(); }
  $('light').addEventListener('touchstart', drag, { passive: false }); $('light').addEventListener('touchmove', drag, { passive: false });
  /* --- night: black, with a dim ember clock. A tap brings the light back for a minute --- */
  var awake = 0, manual = false, away = false; /* away: YouTube or the cameras are covering the clock */
  function dark(h) { return s.from > s.to ? h >= s.from || h < s.to : h >= s.from && h < s.to; }
  function sleep(v) { manual = v; if (v) { awake = 0; night(); } else night(); }
  function busy() { return away || window.Music && Music.stay() && Date.now() - touched < 600000 || B.classList.contains('timing') || B.classList.contains('alarming') || B.classList.contains('athaning') || B.classList.contains('editing') || ring || !$('settings').hidden || !$('login').hidden || !$('camset').hidden || !$('eyeset').hidden || !$('lock').hidden || !$('agent').hidden || B.classList.contains('talk'); }
  function night() {
    var on = (manual || s.night === 'auto' && dark(new Date().getHours())) && Date.now() > awake && !busy();
    if (on === B.classList.contains('asleep')) return;
    B.classList.toggle('asleep', on); B.classList.toggle('dark', on); $('night').hidden = !on; PAD.send({ act: 'night', on: on }); if (env) env.burn(); if (on) { Faces.close(); panel(false); Music.dark(); }
  }
  function up() { awake = Date.now() + 60000; if (B.classList.contains('asleep')) night(); }
  $('night').onclick = function () { manual = false; up(); };
  /* --- leave it alone for 2 minutes and it goes back to the face --- */
  var touched = Date.now();
  document.addEventListener('touchstart', function () { touched = Date.now(); if (awake > Date.now()) awake = Date.now() + 60000; if (T) wake(); }, { passive: true, capture: true });
  function idle() { if (Date.now() - touched > 120000) { Faces.close(); panel(false); if (window.Music && Music.showing() && !Music.stay()) Music.dark(); if (B.classList.contains('editing')) edit(false); if (B.classList.contains('timing')) timer(false); if (B.classList.contains('alarming')) Alarms.open(false); if (B.classList.contains('athaning')) Athan.open(false); } night(); }
  /* --- hold a face to edit --- */
  var hold, held = false, hx, hy;
  $('faces').addEventListener('touchstart', function (e) {
    held = false; clearTimeout(hold); if (e.touches.length > 1 || e.target.closest('.s,button')) return; hx = e.touches[0].clientX; hy = e.touches[0].clientY;
    if (!PAD.pinned) hold = setTimeout(function () { held = true; edit(true); }, 700);
  }, { passive: true });
  $('faces').addEventListener('touchmove', function (e) { if (Math.abs(e.touches[0].clientX - hx) + Math.abs(e.touches[0].clientY - hy) > 14) clearTimeout(hold); }, { passive: true });
  ['touchend', 'touchcancel'].forEach(function (t) { $('faces').addEventListener(t, function () { clearTimeout(hold); if (held) setTimeout(function () { held = false; }, 500); }, { passive: true }); });
  var PIC = { clock: '<text x="50" y="62" class="t">10:09</text>', dial: '<circle cx="50" cy="50" r="38"/><path d="M50 50V24M50 50l18 11"/>', mod: '<rect x="12" y="18" width="34" height="28" rx="6"/><rect x="54" y="18" width="34" height="28" rx="6"/><rect x="12" y="54" width="34" height="28" rx="6"/><rect x="54" y="54" width="34" height="28" rx="6"/>', prayer: '<path d="M14 24h72M14 42h72M14 60h72M14 78h72"/>', 'switch': '<rect x="22" y="20" width="22" height="60" rx="6"/><rect x="56" y="20" width="22" height="60" rx="6"/><path d="M33 34v12M67 54v12"/>', weather: '<circle cx="50" cy="50" r="16"/><path d="M50 16v10M50 74v10M16 50h10M74 50h10M26 26l7 7M67 67l7 7M74 26l-7 7M33 67l-7 7"/>', cal: '<rect x="18" y="22" width="64" height="58" rx="8"/><path d="M18 40h64M34 14v14M66 14v14"/>', photo: '<rect x="14" y="22" width="72" height="56" rx="8"/><path d="M20 72l20-24 14 14 10-10 16 20"/>' };
  function edit(v) { B.classList.toggle('editing', v); slot = -1; if (v) { Faces.close(); panel(false); cards(); } else widgets(); }
  function cards() {
    var wid = slot >= 0; $('eh').textContent = wid ? 'Modular widgets' : 'Faces'; $('edone').textContent = wid ? 'Back' : 'Done';
    $('ehint').textContent = wid ? 'Tap a box to change what it shows.' : 'Use the arrows to change the order.';
    $('cards').className = wid ? 'six' : '';
    $('cards').innerHTML = wid ? s.mods.map(function (k, i) { return '<div class="card" role="button" data-s="' + i + '"><b>' + KINDS[k][0] + '</b></div>'; }).join('') : Faces.names().map(function (f) {
      return '<div class="card' + (f.on ? '' : ' no') + '"><svg viewBox="0 0 100 100" data-go="' + f.id + '">' + PIC[f.id] + '</svg><b>' + f.name + '</b><div class="row"><button data-e="up" data-f="' + f.id + '" aria-label="Move left">‹</button><button data-e="down" data-f="' + f.id + '" aria-label="Move right">›</button></div>' +
        (f.id === 'clock' ? '<button data-e="none">Always on</button>' : '<button data-e="on" data-f="' + f.id + '">' + (f.on ? 'Hide' : 'Show') + '</button>') + (f.id === 'photo' ? '' : '<button data-e="bg" data-f="' + f.id + '">' + (f.plain ? 'Black wall' : 'Wood wall') + '</button>') + (f.id === 'mod' ? '<button data-e="wid">Widgets</button>' : '') + '</div>'; }).join('');
  }
  $('cards').onclick = function (e) {
    if (held) return; /* this is the finger that opened the editor being lifted */
    var c = e.target.closest('[data-s]'), a = e.target.getAttribute('data-e'), f = e.target.getAttribute('data-f'), g = e.target.closest('[data-go]');
    if (c) { var i = +c.getAttribute('data-s'); s.mods[i] = ORDER[(ORDER.indexOf(s.mods[i]) + 1) % ORDER.length]; keep(); return cards(); }
    if (a === 'up') Faces.move(f, -1); else if (a === 'down') Faces.move(f, 1); else if (a === 'on') Faces.toggle(f); else if (a === 'bg') { Faces.plain(f); if (env) env.burn(); } else if (a === 'wid') slot = 0;
    else if (g) { edit(false); return Faces.to(g.getAttribute('data-go')); } else return;
    cards();
  };
  $('edone').onclick = function () { if (held) return; if (slot >= 0) { slot = -1; cards(); } else edit(false); };
  function hr(h) { return (h % 12 || 12) + (h < 12 ? ' AM' : ' PM'); }
  dial();
  return {
    start: function (e) { env = e; setInterval(second, 1000); setInterval(idle, 5000); },
    minute: function (d) { last = d; if (!env) return; $('dn').textContent = DAY[d.now.getDay()].slice(0, 3) + ' ' + d.now.getDate(); $('nt').textContent = d.t; $('nn').textContent = d.next; $('swc').textContent = d.t; $('swn').textContent = d.next; var k = d.now.getMinutes(); $('nin').style.transform = 'translate(' + (k % 7 - 3) * 14 + 'px,' + (k % 5 - 2) * 14 + 'px)'; widgets(); hands(); night(); },
    away: function (v) { away = v; touched = Date.now(); if (!v) awake = Date.now() + 60000; },
    allOff: allOff, left: function () { return T ? T - Date.now() : 0; }, begin: function (min) { stop(); begin(min); }, stop: stop, sleep: sleep, light: function (v) { level(v); PAD.send({ act: 'bright', v: light }); }, lightNow: function () { return light; }, up: up, widgets: widgets, top: top, panel: panel, timer: timer, bright: function (v) { level(v); }, face: function (f) { if (f === 'dial') hands(); if (env) env.burn(); },
    rows: function () {
      return [['Night mode', s.night === 'auto' ? 'Every night' : 'Only when I turn it on', function () { s.night = s.night === 'auto' ? 'off' : 'auto'; keep(); }],
        ['Night starts', hr(s.from), function (d) { s.from = (s.from + d + 24) % 24; keep(); }], ['Night ends', hr(s.to), function (d) { s.to = (s.to + d + 24) % 24; keep(); }]];
    }
  };
})();
