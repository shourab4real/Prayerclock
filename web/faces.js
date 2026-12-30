/* Full-screen faces you swipe between, and a grid of app icons under a swipe up. */
var Faces = (function () {
  var $ = function (i) { return document.getElementById(i); }, F = $('faces'), W = 1920, H = 1260, at = 0, env = null;
  var shown = '', ALL = [['clock', 'Clock'], ['dial', 'Watch'], ['mod', 'Modular'], ['prayer', 'Prayer times'], ['switch', 'Switches'], ['weather', 'Weather'], ['cal', 'Calendar'], ['photo', 'Photos']];
  /* the icons: name, color, picture, Android apps to try */
  var APPS = [
    ['YouTube', '#c4371a', 'M4 6h16v12H4zM10 9v6l5-3z', ['com.google.android.youtube']],
    ['Music', '#d9601a', 'M9 4l11-2v13a3 3 0 1 1-2-2.800V6.500L11 7.800V17a3 3 0 1 1-2-2.800z', ['com.google.android.apps.youtube.music', 'com.spotify.music', 'com.sec.android.app.music']],
    ['Photos', '#e08a1e', 'M3 5h18v14H3zM5 17h14l-5-7-3.500 4.500L8.500 12zM8 7.500a1.500 1.500 0 1 0 .01 0z', ['com.sec.android.gallery3d', 'com.google.android.apps.photos']],
    ['Calendar', '#b84a14', 'M4 5h3V3h2v2h6V3h2v2h3v16H4zM6 10v9h12v-9z', ['com.samsung.android.calendar', 'com.google.android.calendar']],
    ['Maps', '#9c5418', 'M12 2a7 7 0 0 0-7 7c0 5 7 13 7 13s7-8 7-13a7 7 0 0 0-7-7zm0 4.500a2.500 2.500 0 1 1-.01 0z', ['com.google.android.apps.maps']],
    ['myQ', '#b85a10', 'M12 3 2 8v13h3V11h14v10h3V8zM7 13h10v2H7zM7 16h10v2H7zM7 19h10v2H7z', ['com.chamberlain.android.liftmaster.myq']],
    ['eufy', '#8a4a18', 'M12 2l9 3v7c0 5-4 8.500-9 10-5-1.500-9-5-9-10V5zM11 15.500l6-6-1.500-1.500L11 12.500 8.500 10 7 11.500z', ['com.oceanwing.battery.cam']]
  ];
  var off = {}; try { off = JSON.parse(localStorage.getItem('faces')) || {}; } catch (e) {}
  function keep() { try { localStorage.setItem('faces', JSON.stringify(off)); } catch (e) {} }
  function sorted() { var o = off.order || []; return ALL.slice().sort(function (a, b) { var x = o.indexOf(a[0]), y = o.indexOf(b[0]); return (x < 0 ? 50 + ALL.indexOf(a) : x) - (y < 0 ? 50 + ALL.indexOf(b) : y); }); }
  function on() { return sorted().filter(function (f) { return f[0] === 'clock' || !off['f:' + f[0]]; }); }
  function here() { return (on()[at] || on()[0])[0]; }
  function show() {
    var L = on(), dots = L.map(function (f, i) { return '<i data-i="' + i + '" role="button" aria-label="' + f[1] + '"></i>'; }).join('');
    sorted().forEach(function (f, i) { $('f-' + f[0]).style.order = i; }); if (dots !== shown) { shown = dots; $('dots').innerHTML = dots; }
    ALL.forEach(function (f) { $('f-' + f[0]).hidden = f[0] !== 'clock' && !!off['f:' + f[0]]; });
    marks();
    document.body.setAttribute('data-face', here()); document.body.classList.toggle('plain', !!off['w:' + here()]);
  }
  function marks() {
    [].forEach.call($('dots').children, function (n, i) { n.className = i === at ? 'on' : ''; });
    if (document.body.getAttribute('data-face') !== here()) document.body.setAttribute('data-face', here());
    document.body.classList.toggle('plain', !!off['w:' + here()]);
  }
  /* The pages move as finished pictures (transform only), so nothing has to be drawn again on the way.
     Pages far from the one showing rest, and work such as looking up the weather waits until the page has stopped. */
  var settle, x = 0, moving = false;
  function put(v, ms) { x = v; F.style.transition = ms ? 'transform ' + ms + 'ms cubic-bezier(.22,.8,.3,1)' : 'none'; F.style.transform = 'translate3d(' + v + 'px,0,0)'; }
  function near(a, b) { on().forEach(function (f, i) { $('f-' + f[0]).style.visibility = i >= a && i <= b ? '' : 'hidden'; }); }
  function go(i, now) {
    var was = at; at = Math.max(0, Math.min(on().length - 1, i)); var far = Math.abs(at - was) > 1; clearTimeout(settle);
    if (now || far) { near(at - 1, at + 1); put(-at * W, 0); marks(); if (far && !now && F.animate) $('f-' + here()).animate([{ opacity: .1 }, { opacity: 1 }], 200); }
    else { near(Math.min(at, was) - 1, Math.max(at, was) + 1); put(-at * W, 260); marks(); }
    moving = !now; settle = setTimeout(function () { moving = false; near(at - 1, at + 1); entered(); }, now ? 0 : 320);
  }
  function entered() {
    off.last = here(); keep(); Watch.face(here()); Nav.seen(here());
    if (here() === 'switch' && env) env.look();
    if (here() === 'weather') weather();
    if (here() === 'cal') PAD.send({ act: 'cal' });
    clearInterval(turn); if (here() === 'photo') { next(); turn = setInterval(next, 20000); }
  }
  $('dots').onclick = function (e) { var i = e.target.getAttribute('data-i'); if (i) go(+i); };
  /* --- swipe up for the apps, down to go back --- */
  /* the page follows the finger, then turns by how far or how fast it went */
  var s0 = null, raf = 0;
  document.addEventListener('touchstart', function (e) {
    var t = e.touches[0]; if (s0 && s0.on) go(at); s0 = null;
    if (e.touches.length > 1 || !e.target.closest('#faces') || e.target.closest('.o') || document.body.classList.contains('editing')) return;
    s0 = { x: t.clientX, y: t.clientY, z: (window.innerWidth - (window.Music ? Music.width() : 0)) / W, from: moving ? new DOMMatrix(getComputedStyle(F).transform).m41 : -at * W, last: t.clientX, when: e.timeStamp, speed: 0, on: false };
  }, { passive: true });
  document.addEventListener('touchmove', function (e) {
    var s = s0; if (!s) return; var t = e.touches[0], dx = t.clientX - s.x, dy = t.clientY - s.y;
    if (!s.on) { if (Math.abs(dy) > 12 && Math.abs(dy) > Math.abs(dx)) { s0 = null; return; } if (Math.abs(dx) < 10) return; if (document.body.classList.contains('editing')) { s0 = null; return; } s.on = true; s.x += dx > 0 ? 10 : -10; clearTimeout(settle); near(at - 1, at + 1); }
    var dt = e.timeStamp - s.when; if (dt > 0) { s.speed = s.speed * .4 + (t.clientX - s.last) / dt * .6; s.last = t.clientX; s.when = e.timeStamp; }
    follow(s, t.clientX);
    if (!raf) raf = requestAnimationFrame(function () { raf = 0; if (s0 && s0.on) put(s0.to, 0); });
  }, { passive: true });
  function follow(s, x) { var v = s.from + (x - s.x) / s.z, end = -(on().length - 1) * W; s.to = v > 0 ? v / 3 : v < end ? end + (v - end) / 3 : v; }
  function lift(e) {
    var s = s0; s0 = null; if (!s || !s.on) return; if (e.timeStamp - s.when > 90) s.speed = 0;
    if (e.type === 'touchend') follow(s, e.changedTouches[0].clientX);
    var d = (s.to + at * W) / W, i = at;
    if (e.type === 'touchend') { if (s.speed < -.35 || d < -.22 && s.speed < .2) i++; else if (s.speed > .35 || d > .22 && s.speed > -.2) i--; }
    go(i);
  }
  document.addEventListener('touchend', lift, { passive: true }); document.addEventListener('touchcancel', lift, { passive: true });
  var y0 = null, x0, scroller;
  function grid(v) { document.body.classList.toggle('apps', v); if (v) { icons(); Watch.top(); } }
  document.addEventListener('touchstart', function (e) {
    var t = e.touches[0]; y0 = null; if (e.touches.length > 1 || e.target.closest('.sheet,#ask,#edit,#timer,#alarm,#athan,#lock,#nav,#voice,#night,.slide')) return;
    /* a face that scrolls up and down keeps its own swipes; the bar at the bottom always works */
    if (e.target.closest('.o')) return; scroller = e.target.closest('#cal'); if (scroller && scroller.scrollHeight > scroller.clientHeight + 4 && !e.target.closest('#bar')) return;
    y0 = t.clientY; x0 = t.clientX;
  }, { passive: true });
  document.addEventListener('touchend', function (e) {
    if (y0 === null) return; var t = e.changedTouches[0], up = y0 - t.clientY, side = Math.abs(t.clientX - x0); y0 = null;
    if (Math.abs(up) > 70 && Math.abs(up) > side * 1.6) { if (document.body.classList.contains('cc')) { if (up > 0) Watch.panel(false); } else if (up > 0) grid(true); else if (document.body.classList.contains('apps')) grid(false); else Watch.panel(true); }
  }, { passive: true });
  $('bar').onclick = function (e) { if (!e.target.getAttribute('data-i')) grid(true); };
  $('gdone').onclick = function () { grid(false); };
  function icon(name, color, path, id) { return '<div class="app" role="button" aria-label="' + name + '" data-a="' + id + '"><u style="background:radial-gradient(circle at 35% 25%,rgba(255,235,180,.45),transparent 60%),' + color + '"><svg viewBox="0 0 24 24"><path fill-rule="evenodd" d="' + path + '"/></svg></u><span>' + name + '</span></div>'; }
  function icons() {
    $('icons').innerHTML = icon('Quran', '#a8641a', 'M12 6.500C10 4.800 7 4.300 3 4.500v14c4-.2 7 .3 9 2 2-1.700 5-2.200 9-2v-14c-4-.2-7 .3-9 2zM11 8v9.500c-1.700-.8-3.700-1.100-6-1.100V6.500c2.500 0 4.500.4 6 1.500zM13 8c1.500-1.100 3.500-1.500 6-1.500v9.900c-2.300 0-4.300.3-6 1.100z', 'quran') + APPS.map(function (a, i) { return off['a:' + a[0]] || PAD.pinned && i ? '' : icon(a[0], a[1], a[2], i); }).join('') +
      icon('Timer', '#c25a12', 'M9 1h6v2H9zM12 5a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM11 8h2v7h-2z', 'time') + icon('Alarm', '#a84a12', 'M12 2a7 7 0 0 0-7 7v6l-2 3v1h18v-1l-2-3V9a7 7 0 0 0-7-7zM9.500 20.500a2.500 2.500 0 0 0 5 0z', 'alarm') + icon('Athan', '#b05a14', 'M18 3h2v3h1v2h-1v13H4v-7a7 7 0 0 1 6-6.900V5h2v2.100A7 7 0 0 1 17 10V8h-1V6h2zM9 21h4v-3.500a2 2 0 0 0-4 0z', 'athan') +
      icon('Settings', '#6e3b18', 'M3 6h10v2H3zM17 6h4v2h-4zM13.500 4H16v6h-2.500zM3 16h4v2H3zM11 16h10v2H11zM7.500 14H10v6H7.500z', 'set') + (PAD.pinned ? '' : icon('Tablet settings', '#5a3a20', 'M5 2h14v20H5zM7 5v12h10V5zM11 18.500h2v2h-2z', 'tab'));
  }
  $('icons').onclick = function (e) {
    var n = e.target.closest('.app'), k = n && n.getAttribute('data-a'); if (!k) return; if (pressed) { pressed = false; return; }
    if (k === 'set') { grid(false); return api.settings(); }
    if (k === 'tab') return PAD.send({ act: 'settings', all: true });
    if (k === 'quran') return PAD.send({ act: 'quran' });
    if (k === 'athan') return Athan.open(true);
    if (k === 'alarm') return Alarms.open(true);
    if (k === 'time') return Watch.timer(true);
    if (APPS[k][0] === 'Music') { grid(false); return Music.open(); }
    if (APPS[k][0] === 'YouTube') return PAD.send({ act: 'youtube' });
    PAD.send({ act: 'open', name: APPS[k][0], apps: APPS[k][3] });
  };
  /* hold YouTube for the real app, with your account */
  var press, pressed = false; $('icons').addEventListener('touchstart', function (e) { var n = e.target.closest('.app'); clearTimeout(press); pressed = false; if (n && !PAD.pinned && n.getAttribute('data-a') === '0') press = setTimeout(function () { pressed = true; PAD.send({ act: 'open', name: APPS[0][0], apps: APPS[0][3] }); }, 650); }, { passive: true });
  ['touchend', 'touchmove'].forEach(function (t) { $('icons').addEventListener(t, function () { clearTimeout(press); }, { passive: true }); });
  var cams = 0;
  /* --- prayer --- */
  function prayer(p) {
    api.told = p;
    var D = p.day; $('ph').textContent = p.next;
    $('pfoot').textContent = p.place;
    $('ptable').innerHTML = '<div class="pr h"><span></span><b>Adhan</b><b>Iqamah</b></div>' + p.names.map(function (n, i) {
      var fri = i === 2 && D.j.length, a = p.fmt(D.a[i]), q = fri ? D.j.map(function (t) { return p.fmt(t).t; }).join(' · ') : D.q[i] ? p.fmt(D.q[i]).t : '';
      return '<div class="pr' + (i === p.on ? ' on' : p.past(i) ? ' past' : '') + '"><span>' + (fri ? "Jumu'ah" : n) + '</span><b>' + a.t + ' <small>' + a.a + '</small></b><b>' + q + '</b></div>';
    }).join('');
  }
  /* --- weather --- */
  var SUN = '<circle cx="32" cy="32" r="13"/><g stroke-width="5" stroke-linecap="round"><path d="M32 6v7M32 51v7M6 32h7M51 32h7M14 14l5 5M45 45l5 5M50 14l-5 5M19 45l-5 5"/></g>', MOON = '<path d="M42 40A20 20 0 0 1 26 12a21 21 0 1 0 28 27 20 20 0 0 1-12 1z"/>',
    CLOUD = '<path d="M18 46a11 11 0 0 1 1-22 15 15 0 0 1 28-2 12 12 0 0 1 1 24z"/>', SMALL = '<path d="M18 38a10 10 0 0 1 1-20 14 14 0 0 1 26-2 11 11 0 0 1 1 22z"/>';
  function kind(c) { return c === 0 ? ['Clear', 'sun'] : c < 3 ? [c === 1 ? 'Mostly clear' : 'Partly cloudy', 'part'] : c === 3 ? ['Cloudy', 'cloud'] : c < 50 ? ['Fog', 'fog'] : c < 56 ? ['Drizzle', 'rain'] : c < 58 ? ['Freezing drizzle', 'ice'] : c < 66 ? ['Rain', 'rain'] : c < 68 ? ['Freezing rain', 'ice'] : c < 78 ? [c === 75 ? 'Heavy snow' : 'Snow', 'snow'] : c < 83 ? ['Rain showers', 'rain'] : c < 87 ? ['Snow showers', 'snow'] : ['Thunderstorm', 'storm']; }
  function art(k, night) {
    var s = { sun: night ? MOON : SUN, part: '<g transform="translate(18 -4) scale(.7)">' + (night ? MOON : SUN) + '</g><g class="c">' + CLOUD + '</g>', cloud: CLOUD, fog: SMALL + '<g stroke-width="4" stroke-linecap="round"><path d="M12 46h38M18 55h30"/></g>',
      rain: SMALL + '<g stroke-width="4" stroke-linecap="round"><path d="M20 45l-4 10M33 45l-4 10M46 45l-4 10"/></g>', snow: SMALL + '<circle cx="18" cy="48" r="3"/><circle cx="32" cy="54" r="3"/><circle cx="46" cy="48" r="3"/>',
      ice: SMALL + '<g stroke-width="4" stroke-linecap="round"><path d="M20 45l-4 10M46 45l-4 10"/></g><circle cx="32" cy="52" r="3"/>', storm: SMALL + '<path d="M34 40l-10 12h7l-3 10 12-14h-7l4-8z"/>' }[k];
    return '<svg class="wx" viewBox="0 0 64 64">' + s + '</svg>';
  }
  var got = null; try { got = JSON.parse(localStorage.getItem('weather')); } catch (e) {}
  function weather(force) {
    if (!env) return; var p = env.place();
    paint(p);
    if (!force && got && got.city === p[0] && Date.now() - got.at < 15 * 60000) return;
    var x = new XMLHttpRequest();
    x.open('GET', 'https://api.open-meteo.com/v1/forecast?latitude=' + p[1] + '&longitude=' + p[2] + '&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m,is_day&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&temperature_unit=fahrenheit&wind_speed_unit=mph&timezone=auto&forecast_days=6');
    x.timeout = 20000;
    x.onload = function () { try { var r = JSON.parse(x.responseText); if (!r.current || !r.daily) return; got = { city: p[0], at: Date.now(), now: r.current, days: r.daily }; localStorage.setItem('weather', JSON.stringify(got)); paint(p); } catch (e) {} };
    x.onerror = x.ontimeout = function () { paint(p); }; x.send();
  }
  function paint(p) {
    $('wh').textContent = p[0]; Watch.widgets();
    /* never show an old reading as if it were now */
    if (!got || got.city !== p[0] || Date.now() - got.at > 3 * 3600000) { $('wnow').innerHTML = '<p class="none">Getting the weather. If this stays, check the internet connection.</p>'; $('wdays').innerHTML = ''; return; }
    var n = got.now, d = got.days, k = kind(n.weather_code), r = Math.round;
    $('wnow').innerHTML = art(k[1], !n.is_day) + '<div class="deg">' + r(n.temperature_2m) + '°</div><div class="say"><b>' + k[0] + '</b><span>Feels like ' + r(n.apparent_temperature) + '°</span><span>Wind ' + r(n.wind_speed_10m) + ' mph</span></div>';
    $('wdays').innerHTML = d.time.map(function (t, i) { var q = t.split('-'), w = new Date(+q[0], q[1] - 1, +q[2]), kk = kind(d.weather_code[i]), wet = d.precipitation_probability_max[i];
      return '<div class="wd"><b>' + (w.toDateString() === new Date().toDateString() ? 'Today' : ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'][w.getDay()]) + '</b>' + art(kk[1]) + '<span>' + r(d.temperature_2m_max[i]) + '° <i>' + r(d.temperature_2m_min[i]) + '°</i></span><small>' + (wet >= 10 ? wet + '% chance' : '&nbsp;') + '</small></div>'; }).join('');
  }
  /* --- calendar: the app reads it, only on this tablet --- */
  function esc(t) { return String(t).replace(/[&<>"]/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; }); }
  function clock(ms) { var d = new Date(ms), h = d.getHours() % 12 || 12, m = d.getMinutes(); return h + ':' + (m < 10 ? '0' : '') + m + (d.getHours() < 12 ? ' AM' : ' PM'); }
  function button(where, act, text, label) { if (act === 'settings' && PAD.pinned) { $(where).innerHTML = '<p class="none">' + text + '</p>'; return; } $(where).innerHTML = '<div class="allow"><p>' + text + '</p><button data-act="' + act + '">' + label + '</button></div>'; $(where).querySelector('button').onclick = function () { PAD.send({ act: act }); }; }
  var soon = null;
  function cal(state, list) {
    soon = { state: state, list: list }; Watch.widgets();
    if (state === 'ask') return button('cal', 'calAsk', 'Show your calendar here? It stays on this tablet.', 'Allow calendar');
    if (state !== 'ok') return button('cal', 'settings', 'Calendar is turned off for this app.', 'Open Settings');
    var by = {}, order = [], today = new Date(); today.setHours(0, 0, 0, 0);
    list.forEach(function (e) { var d = new Date(Math.max(e.s, +today)); d.setHours(0, 0, 0, 0); if (!by[+d]) { by[+d] = []; order.push(+d); } by[+d].push(e); });
    $('cal').innerHTML = order.map(function (k) {
      var d = new Date(k), n = Math.round((d - today) / 864e5);
      return '<h2>' + (n === 0 ? 'Today' : n === 1 ? 'Tomorrow' : d.toLocaleDateString('en-US', { weekday: 'long', month: 'long', day: 'numeric' })) + '</h2>' + by[k].map(function (e) { return '<div class="ev"><i style="background:' + (/^#[0-9a-f]{6}$/i.test(e.c) ? e.c : '#ff9a2e') + '"></i><b>' + (e.all ? 'All day' : e.s < k ? 'Until ' + clock(e.e) : clock(e.s)) + '</b><span>' + esc(e.t) + '</span></div>'; }).join('');
    }).join('') || '<p class="none">Nothing on your calendar for the next 7 days.</p>';
  }
  /* --- photos --- */
  var turn, front = false;
  function next() { if (!document.hidden) PAD.send({ act: 'photo', w: Math.round(window.innerWidth * (window.devicePixelRatio || 1)) }); }
  function photo(state, src) {
    var on = state === 'ok'; $('pmsg').hidden = on;
    if (state === 'ask') return button('pmsg', 'photoAsk', 'Show your photos here? Your Favorites are used if you have any. They stay on this tablet.', 'Allow photos');
    if (state === 'none') { $('pmsg').innerHTML = '<p class="none">There are no photos to show yet.</p>'; return; }
    if (!on) return button('pmsg', 'settings', 'Photos is turned off for this app.', 'Open Settings');
    var im = new Image(); im.onload = function () { front = !front; var a = $(front ? 'pa' : 'pb'), b = $(front ? 'pb' : 'pa'); a.style.backgroundImage = 'url(' + src + ')'; a.style.opacity = 1; b.style.opacity = 0; }; im.src = src;
  }
  var api = {
    names: function () { return sorted().map(function (f) { return { id: f[0], name: f[1], on: !(f[0] !== 'clock' && off['f:' + f[0]]), plain: !!off['w:' + f[0]] }; }); },
    toggle: function (id) { off['f:' + id] = !off['f:' + id]; keep(); go(0, true); },
    plain: function (id) { off['w:' + id] = !off['w:' + id]; keep(); show(); },
    move: function (id, d) { var o = sorted().map(function (f) { return f[0]; }), i = o.indexOf(id), j = i + d; if (j < 0 || j >= o.length) return; o.splice(i, 1); o.splice(j, 0, id); off.order = o; keep(); go(0, true); },
    to: function (id) { on().forEach(function (f, i) { if (f[0] === id) go(i); }); grid(false); }, here: here, close: function () { grid(false); },
    now: function () { return got && env && got.city === env.place()[0] && Date.now() - got.at < 3 * 3600000 ? { deg: Math.round(got.now.temperature_2m), say: kind(got.now.weather_code)[0], art: art(kind(got.now.weather_code)[1], !got.now.is_day), hi: Math.round(got.days.temperature_2m_max[0]), lo: Math.round(got.days.temperature_2m_min[0]) } : null; },
    soon: function () { if (!soon || soon.state !== 'ok') return soon && soon.state; var n = Date.now(); return soon.list.filter(function (e) { return e.e > n; })[0] || 'none'; }, clock: clock,
    redo: function () { if (document.body.classList.contains('apps')) icons(); }, days: function () { return got && env && got.city === env.place()[0] && Date.now() - got.at < 6 * 3600000 ? got.days.time.map(function (t, i) { return { say: kind(got.days.weather_code[i])[0], hi: Math.round(got.days.temperature_2m_max[i]), lo: Math.round(got.days.temperature_2m_min[i]), wet: got.days.precipitation_probability_max[i] }; }) : null; },
    settings: function () {}, prayer: prayer, weather: weather, cal: cal, photo: photo,
    cameras: function (n) { cams = n; if (document.body.classList.contains('apps')) icons(); },
    time: function (t, n) { $('pt').innerHTML = '<b>' + t + '</b><span>' + n + '</span>'; },
    size: function (w, h) { W = w; H = h; put(-at * W, 0); },
    start: function (e) { env = e; if (off.last) on().forEach(function (f, i) { if (f[0] === off.last) at = i; }); show(); setTimeout(function () { go(at, true); }, 50); setInterval(function () { weather(); PAD.send({ act: 'cal' }); }, 5 * 60000); weather(); PAD.send({ act: 'cal' }); },
    wake: function () { grid(false); entered(); },
    rows: function () {
      return ALL.slice(1).map(function (f) { return [f[1] + ' <small>Face</small>', off['f:' + f[0]] ? 'Hidden' : 'Showing', function () { off['f:' + f[0]] = !off['f:' + f[0]]; keep(); go(0, true); }]; })
        .concat(APPS.map(function (a) { return [a[0] + ' <small>App icon</small>', off['a:' + a[0]] ? 'Hidden' : 'Showing', function () { off['a:' + a[0]] = !off['a:' + a[0]]; keep(); }]; }));
    }
  };
  return api;
})();
