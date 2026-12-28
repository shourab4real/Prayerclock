/* eufy cameras that send video over the home Wi-Fi: "NAS (RTSP)" in the eufy app, plus a Front Door button that opens that app.
   The Android app itself plays the video and fills the screen when a camera sees motion (Cameras.java). */
var Cams = (function () {
  var $ = function (i) { return document.getElementById(i); }, N = 3, env, look = {};
  var s = { list: [], user: '', pass: '', pop: 'always', hide: {}, seen: {} };
  try { var o = JSON.parse(localStorage.getItem('cams')); if (o && o.list) s = o; s.hide = s.hide || {}; s.seen = s.seen || {}; } catch (e) {}
  var WORD = { connecting: '…', waiting: 'Ready', live: 'Live', moving: 'Motion', signIn: 'Sign-in', noVideo: 'Ready', offline: 'Offline' }, POP = { day: 'Not at night', always: 'Day and night', off: 'Never' };
  function send() { PAD.send({ act: 'cams', list: s.list, user: s.user, pass: s.pass, pop: s.pop }); }
  function keep() { try { localStorage.setItem('cams', JSON.stringify(s)); } catch (e) {} }
  function save() { keep(); send(); }
  function ready() { return s.list.length > 0; }
  function all() {
    if (!ready()) return [];
    return s.list.map(function (c, i) { var l = look[i] || 'connecting'; return { key: 'cam' + i, i: i, eufy: true, kind: 'cam', name: c.name, on: l === 'moving', off: l === 'offline', word: !s.seen[i] && /^(waiting|noVideo)$/.test(l) ? 'No video yet' : WORD[l] }; })
      .concat(PAD.pinned ? [] : { key: 'camdoor', eufy: true, kind: 'eufydoor', name: 'Front Door', on: false, off: false, word: 'Open eufy' });
  }
  function hidden(d) { return !!s.hide[d.key]; }
  function tap(d) {
    if (d.kind === 'cam') return PAD.send({ act: 'camOpen', i: d.i });
    PAD.send({ act: 'open', name: 'eufy', apps: ['com.oceanwing.battery.cam'] });
  }
  /* a link in, its parts out; null if it is not a camera on the home network */
  function read(t) {
    t = t.trim(); if (!/^rtsp:/i.test(t)) t = 'rtsp://' + t; var m = /^\s*(rtsp):\/\/(?:([^:@\/\s]*)(?::([^@\/\s]*))?@)?((\d{1,3})\.(\d{1,3})\.\d{1,3}\.\d{1,3})(:\d+)?(\/\S*)?\s*$/i.exec(t); if (!m) return null;
    var a = +m[5], b = +m[6]; if (!(a === 10 || a === 192 && b === 168 || a === 172 && b > 15 && b < 32)) return null;
    function un(x) { try { return decodeURIComponent(x || ''); } catch (e) { return x || ''; } }
    return { url: 'rtsp://' + m[4] + (m[7] || '') + (m[8] || '/live0'), user: un(m[2]), pass: un(m[3]) };
  }
  /* the sign-in used when none is typed: that of an earlier camera on the same box, or else of the first */
  function box(u) { return u.replace(/^rtsp:\/\//, '').split('/')[0]; }
  function twin(L, u) { return L.filter(function (c) { return box(c.url) === box(u); }).pop() || L[0]; }
  /* live0 -> live1, live2 */
  function step(url, n) { return url.replace(/(\d+)(\/?)$/, function (x, d, e) { return +d + n + e; }); }
  function plan(f) {
    var L = f.links.map(function (t) { return t.trim() ? read(t) : undefined; }), first = L[0], i, bad = L.indexOf(null);
    if (bad >= 0) return { msg: 'Link ' + (bad + 1) + ' does not look right. It should start with rtsp:// and then your HomeBase address, like rtsp://192.168.1.50/live0' };
    if (!first) return { msg: 'Type the first link.' };
    var out = [], have = [], prev = first.url;
    for (i = 0; i < N; i++) {
      var l = L[i], u = l ? l.url : step(prev, 1), n = 0; /* an empty one, or the same link twice, is the next camera on that box */
      while (have.indexOf(u) >= 0 && n++ < 9) { var v = step(u, 1); if (v === u) break; u = v; }
      if (have.indexOf(u) >= 0) { if (l) return { msg: 'Link ' + (i + 1) + ' is the same as another one, so it would show the same camera.' }; continue; }
      have.push(u); prev = u;
      var near = twin(out, u);
      var user = (f.users[i] || '').trim() || l && l.user || (near ? near.user : ''), pass = (f.passes[i] || '').trim() || l && l.pass || (near ? near.pass : '');
      if (!user || !pass) return { msg: 'Type the user name and password of camera ' + (i + 1) + ', from its NAS (RTSP) page.' };
      out.push({ name: f.names[i].trim() || 'Camera ' + (i + 1), url: u, user: user, pass: pass });
    }
    return { list: out };
  }
  function open() {
    hosts = []; $('camset').hidden = false; $('cwhy').textContent = ''; secret(true); $('cshow').textContent = 'Show passwords';
    for (var i = 0; i < N; i++) { var c = s.list[i]; $('cn' + i).value = c ? c.name : ''; $('cl' + i).value = c ? c.url : ''; var u = c ? c.user || s.user : '', w = c ? c.pass || s.pass : '', o = c && twin(s.list.slice(0, i), c.url), same = o && u === (o.user || s.user) && w === (o.pass || s.pass); $('cu' + i).value = same ? '' : u; $('cw' + i).value = same ? '' : w; }
  }
  function secret(v) { for (var i = 0; i < N; i++) $('cw' + i).type = v ? 'password' : 'text'; }
  function close() { [].forEach.call($('camset').querySelectorAll('input'), function (n) { n.blur(); }); for (var i = 0; i < N; i++) $('cw' + i).value = ''; $('camset').hidden = true; if (env) env.closed(); }
  $('camset').querySelector('.done').onclick = close;
  /* the app looks on the Wi-Fi for a HomeBase; another tap tries the next one if there are several */
  var hosts = [], late;
  function use() { hosts.slice(0, N).forEach(function (h, i) { $('cl' + i).value = 'rtsp://' + h + '/live0'; }); $('cwhy').textContent = 'Found ' + hosts.slice(0, 6).join(', ') + '. Check that these numbers match the links in the eufy app, then type the user names and passwords and tap Connect.'; }
  $('cfind').onclick = function () {
    $('cwhy').textContent = 'Looking on your Wi-Fi. This takes about 10 seconds.'; clearTimeout(late); late = setTimeout(function () { found([]); }, 35000); PAD.send({ act: 'camFind' });
  };
  function found(L) { clearTimeout(late); hosts = L || []; if (hosts.length) use(); else $('cwhy').textContent = 'No cameras answered. In the eufy app, make sure NAS (RTSP) is turned on, and that this tablet is on the same Wi-Fi as the HomeBase. Then tap Find my cameras again.'; }
  $('cshow').onclick = function () { var on = $('cw0').type === 'password'; secret(!on); $('cshow').textContent = on ? 'Hide passwords' : 'Show passwords'; };
  $('camform').onsubmit = function (e) {
    e.preventDefault(); var f = { links: [], names: [], users: [], passes: [] };
    for (var i = 0; i < N; i++) { f.links.push($('cl' + i).value); f.names.push($('cn' + i).value); f.users.push($('cu' + i).value); f.passes.push($('cw' + i).value); }
    var p = plan(f); if (p.msg) { $('cwhy').textContent = p.msg; return; }
    p.list.forEach(function (c) { var o = s.list.filter(function (x) { return x.name === c.name; })[0]; c.eye = o && o.eye || ''; }); s.list = p.list; if (s.eyes && s.eyes.length) match(s.list, s.eyes); s.user = p.list[0].user; s.pass = p.list[0].pass; s.seen = {}; look = {}; save(); close(); env.draw(); env.say('Connecting to ' + s.list.length + ' cameras. Walk past one to test it.');
  };
  /* the full live video: a eufy sign-in on this tablet, once. The app itself does it (Eufy.java); nothing of it is kept here but the camera names */
  var step = '', wait = false;
  function eye(k, again) {
    step = k; wait = false; $('eyeset').hidden = false; $('ewhy').textContent = '';
    $('el0').hidden = $('el1').hidden = $('eshow').hidden = k !== 'in'; $('el2').hidden = k === 'in'; $('eimg').hidden = k !== 'picture'; $('ecode').value = '';
    $('et').textContent = k === 'in' ? 'Sign in with your eufy account so motion shows the full live video here, not only its first seconds. You do this once. Your password goes only to eufy and is not kept. If this signs you out on your phone, just sign in there again; this tablet keeps working.'
      : k === 'code' ? 'Eufy sent a code to your email. Type it here.' : 'Eufy wants to know that a person is signing in. Type the letters you see.';
    $('eask').textContent = k === 'code' ? 'Code from the email' : 'The letters'; $('ecode').inputMode = k === 'code' ? 'numeric' : 'text';
    $('esave').textContent = k === 'in' ? 'Sign in' : 'Continue'; if (again) $('ewhy').textContent = 'Those were not the letters. Try these.';
    (k === 'in' ? $('email') : $('ecode')).focus();
  }
  function eyeClose() { ['email', 'epass', 'ecode'].forEach(function (i) { $(i).value = ''; $(i).blur(); }); $('eimg').src = 'data:,'; $('epass').type = 'password'; $('eshow').textContent = 'Show password'; $('eyeset').hidden = true; wait = false; if (env) env.closed(); }
  $('eyeset').querySelector('.done').onclick = eyeClose;
  $('eshow').onclick = function () { var on = $('epass').type === 'password'; $('epass').type = on ? 'text' : 'password'; $('eshow').textContent = on ? 'Hide password' : 'Show password'; };
  $('eyeform').onsubmit = function (e) {
    e.preventDefault(); if (wait) return;
    var m = $('email').value.trim(), p = $('epass').value, c = $('ecode').value.trim();
    if (step === 'in' ? !m || !p : !c) { $('ewhy').textContent = step === 'in' ? 'Type your eufy email and password.' : 'Type what is asked above.'; return; }
    wait = true; $('ewhy').textContent = step === 'in' ? 'Signing in…' : 'One moment…';
    PAD.send(step === 'in' ? { act: 'eufyIn', mail: m, pass: p } : step === 'code' ? { act: 'eufyCode', code: c } : { act: 'eufyPic', letters: c });
  };
  function plain(n) { return String(n).toLowerCase().replace(/[^a-z0-9\u00c0-\uffff]+/g, ' ').replace(/\b(eufy|cam|camera|the|my)\b/g, '').replace(/\s+/g, ' ').trim(); }
  /* which eufy camera is which: the same name, then a name inside the other, then the only one left */
  function match(L, E) {
    var used = {}, i;
    function give(f) { L.forEach(function (c) { if (c.eye) return; var x = E.filter(function (e) { return !used[e.sn] && f(plain(c.name), plain(e.name)); }); if (x.length === 1) { c.eye = x[0].sn; used[c.eye] = 1; } }); }
    L.forEach(function (c) { if (c.eye && E.some(function (e) { return e.sn === c.eye; }) && !used[c.eye]) used[c.eye] = 1; else c.eye = ''; });
    give(function (a, b) { return a && a === b; }); give(function (a, b) { return a.length > 2 && b.length > 2 && (a.indexOf(b) >= 0 || b.indexOf(a) >= 0); });
    give(function (a, b) { return a && b && a.split(' ').some(function (w) { return w.length > 2 && b.split(' ').indexOf(w) >= 0; }); });
    var left = L.filter(function (c) { return !c.eye; }), free = E.filter(function (e) { return !used[e.sn]; }); if (left.length === 1 && free.length === 1) left[0].eye = free[0].sn;
    return L;
  }
  function did(r) {
    wait = false; if (r.step === 'no') { if ($('eyeset').hidden) return; $('ewhy').textContent = r.msg; return; }
    if (r.step === 'code') return eye('code');
    if (r.step === 'picture') { eye('picture', r.again); $('eimg').src = /^data:image\//.test(r.image) ? r.image : 'data:image/png;base64,' + r.image; return; }
    s.eyes = r.cams || []; eyeClose();
    if (!s.eyes.length) { save(); return env.say('Signed in, but this eufy account has no cameras on a HomeBase.'); }
    match(s.list, s.eyes); save(); env.draw();
    var no = s.list.filter(function (c) { return !c.eye; }), f = s.list.map(function (c) { return !!c.eye; }).indexOf(true);
    env.say(no.length ? 'Signed in. In Settings, choose which eufy camera ' + no.map(function (c) { return c.name; }).join(' and ') + (no.length > 1 ? ' are.' : ' is.') : 'Signed in. Here is ' + s.list[f].name + ', live.');
    if (!no.length) setTimeout(function () { PAD.send({ act: 'camOpen', i: f }); }, 1200);
  }
  /* the lines in Settings */
  function lines() {
    if (!ready()) return [];
    if (!s.eyes || !s.eyes.length) return [['Full live video on motion', 'Sign in to eufy', function () { eye('in'); }]];
    return s.list.map(function (c) {
      var K = [''].concat(s.eyes.map(function (e) { return e.sn; })), n = K.indexOf(c.eye || ''), e = s.eyes[n - 1];
      return [c.name.replace(/[<>&]/g, '') + ' is this eufy camera', e ? e.name.replace(/[<>&]/g, '') : 'Choose', function (d) { c.eye = K[(n + (d || 1) + K.length) % K.length]; save(); }];
    }).concat([['Eufy account', 'Sign out', function () { s.eyes = []; s.list.forEach(function (c) { c.eye = ''; }); save(); PAD.send({ act: 'eufyOut' }); }]]);
  }
  return {
    step: did, lines: lines, match: match, found: found, start: function (e) { env = e; send(); }, ready: ready, all: all, list: function () { return all().filter(function (d) { return !hidden(d); }); }, hidden: hidden, tap: tap, open: open, plan: plan,
    hide: function (d) { s.hide[d.key] = !hidden(d); save(); },
    push: function (L) { look = {}; (L || []).forEach(function (c) { look[c.id] = c.look; if (/^(live|moving)$/.test(c.look) && !s.seen[c.id]) { s.seen[c.id] = 1; keep(); } }); if (env) env.draw(); },
    out: function () { if (s.eyes && s.eyes.length) PAD.send({ act: 'eufyOut' }); s = { list: [], user: '', pass: '', pop: s.pop, hide: {}, seen: {} }; look = {}; save(); },
    pop: function (d) { var K = ['always', 'day', 'off']; if (d === undefined) return POP[s.pop]; s.pop = K[(K.indexOf(s.pop) + d + 3) % 3]; save(); }
  };
})();
