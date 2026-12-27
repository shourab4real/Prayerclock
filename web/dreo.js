/* Dreo devices, through the owner's own Dreo account.
   Kept on this TV: a sign-in token and a coded (hashed) copy of the password, so the owner is not asked again
   when the token runs out. Signing out removes both. */
var Dreo = (function () {
  var s = { list: [] }, raw = {};
  try { var o = JSON.parse(localStorage.getItem('dreo')); if (o && o.list) s = o; } catch (e) {}
  function save() { try { localStorage.setItem('dreo', JSON.stringify(s)); } catch (e) {} }
  s.list.forEach(function (d) { d.busy = false; });
  /* two services: 'app' knows every device; 'open' is Dreo's published one, used if the first is not reachable */
  var SVC = {
    app: { host: 'https://app-api-', ua: 'dreo/2.8.2', list: '/api/v2/user-device/device/list', state: '/api/user-device/device/state',
      body: { acceptLanguage: 'en', client_id: '7de37c362ee54dcf9c4561812309347a', client_secret: '32dfa0764f25451d99f94e1693498791', encrypt: 'ciphertext', grant_type: 'email-password', himei: 'faede31549d649f58864093158787ec9', scope: 'all' } },
    open: { host: 'https://open-api-', ua: 'openapi/1.0.0', list: '/api/device/list', state: '/api/device/state',
      body: { client_id: '89ef537b2202481aaaf9077068bcb0c9', client_secret: '41b20a1f60e9499e89c8646c31f93ea1', grant_type: 'openapi', scope: 'all' } }
  };
  function send(k, path, q, body, done) {
    var v = SVC[k], x = new XMLHttpRequest(), over = false, u = v.host + (s.eu ? 'eu' : 'us') + '.dreo-tech.com' + path + '?timestamp=' + Date.now();
    function end(e, r) { if (!over) { over = true; done(e, r); } }
    if (k === 'open') u += '&pydreover=1.0.0';
    for (var i in q || {}) u += '&' + i + '=' + encodeURIComponent(q[i]);
    x.open(body ? 'POST' : 'GET', u); x.timeout = 15000;
    x.setRequestHeader('Content-Type', 'application/json; charset=UTF-8'); x.setRequestHeader('ua', v.ua); x.setRequestHeader('lang', 'en');
    if (s.tok && s.tok[k] && path !== '/api/oauth/login') x.setRequestHeader('Authorization', 'Bearer ' + s.tok[k]);
    x.onload = function () {
      var r; try { r = JSON.parse(x.responseText); } catch (e) {}
      if (x.status === 401) return end({ auth: true, code: 401, msg: 'the sign-in was not accepted' });
      if (x.status !== 200 || !r) return end({ svc: true, code: 'HTTP ' + x.status, msg: 'the service did not answer properly' });
      if (r.code !== 0) return end({ code: r.code, msg: r.msg || 'error' });
      end(null, r.data || {});
    };
    x.onerror = function () { end({ net: true, svc: true, msg: 'Could not reach the Dreo service.' }); };
    x.ontimeout = function () { end({ net: true, svc: true, msg: 'The Dreo service did not answer.' }); };
    x.send(body ? JSON.stringify(body) : null);
  }
  function enter(k, done, again) {
    var b = { email: s.user, password: s.hash }, B = SVC[k].body; for (var i in B) b[i] = B[i];
    send(k, '/api/oauth/login', null, b, function (e, r) {
      if (e) { if (!e.net && !e.auth && String(e.code) !== '100021' && !/credential|password/i.test(e.msg)) e.svc = true; return done(e); }
      var t = String(r.access_token || ''), p = t.split(':'), eu = (p[1] || r.region) === 'EU';
      if (k === 'app' && eu !== !!s.eu && !again) { s.eu = eu; return enter(k, done, true); }
      if (!t) return done({ svc: true, code: 'no token', msg: 'the sign-in was not completed' });
      if (k === 'open') s.eu = eu;
      s.tok = s.tok || {}; s.tok[k] = p[0]; save(); done(null);
    });
  }
  /* any request; signs in again by itself if the token has run out */
  function ask(k, path, q, body, done) {
    function go(last) { send(k, path, q, body, function (e, r) {
      if (!e || !e.auth || last || !s.hash) return done(e, r);
      enter(k, function (x) { if (x) { if (!x.svc) { x.ended = true; s.ready = false; s.hash = ''; s.tok = {}; save(); } return done(x); } go(true); });
    }); }
    if (s.tok && s.tok[k]) go(); else enter(k, function (e) { if (e) done(e); else go(true); });
  }
  function either(run, done) {
    var first = s.via || 'app', other = first === 'app' ? 'open' : 'app';
    run(first, function (e, r) {
      if (!e || !e.svc) return done(e, r, first);
      run(other, function (e2, r2) { if (e2) return done(e2.svc ? e : e2); s.via = other; save(); done(null, r2, other); });
    });
  }
  function yes(v) { return v === true || v === 1 || v === 'true'; }
  /* both services' answers, as one plain set of values */
  function values(k, m) {
    var v = {}, i; for (i in m || {}) v[i] = m[i] && typeof m[i] === 'object' && 'state' in m[i] ? m[i].state : m[i];
    if (k === 'open') { v.poweron = v.power_switch; v.lighton = v.light_switch; delete v.fanon; }
    return v;
  }
  function has(v) { return v !== undefined && v !== null; }
  function parts(d, v) { /* a ceiling fan with a light is two switches */
    var sn = d.sn || d.deviceSn, name = String(d.deviceName || d.productName || 'Dreo').trim(), ceil = /HCF/i.test(d.model || '');
    var heat = /HSH|^WH/i.test(d.model || '') || /heater/i.test(d.productName || '');
    var a = { key: 'dreo' + sn, dev: sn, dreo: true, name: name, part: 'fan', ceil: ceil, heat: heat, on: null, off: true };
    if (!ceil || !has(v.lighton)) return [a];
    var base = name.replace(/\s*(fan|light)$/i, '');
    a.name = /fan$/i.test(name) ? name : name + ' Fan';
    return [a, { key: a.key + 'light', dev: sn, dreo: true, name: (base ? base + ' ' : '') + 'Light', part: 'light', ceil: true, on: null, off: true }];
  }
  function apply(d, v) {
    d.off = has(v.connected) && !yes(v.connected);
    var gate = !d.ceil || !has(v.poweron) || yes(v.poweron);
    if (d.part === 'light') d.on = gate && yes(v.lighton);
    else d.on = d.ceil && has(v.fanon) ? gate && yes(v.fanon) : yes(has(v.poweron) ? v.poweron : v.fanon);
  }
  function read(sn, done) {
    either(function (k, cb) { ask(k, SVC[k].state, { deviceSn: sn }, null, function (e, r) { cb(e, r && values(k, r.mixed || r)); }); }, function (e, v) {
      if (!e) raw[sn] = v; done(e, v);
    });
  }
  function find(done) {
    either(function (k, cb) {
      ask(k, SVC[k].list, k === 'app' ? { acceptLanguage: 'en', method: 'devices', pageNo: 1, pageSize: 100 } : null, null, cb);
    }, function (e, r) {
      if (e) return done(e);
      var L = (r.list || r || []); L = (L.filter ? L : []).filter(function (d) { return d && (d.sn || d.deviceSn) && !/KCM/i.test(d.model || ''); });
      var out = [], left = L.length; if (!left) { s.list = []; save(); return done(null); }
      L.forEach(function (d, i) {
        read(d.sn || d.deviceSn, function (e, v) {
          var old = s.list.filter(function (x) { return x.dev === (d.sn || d.deviceSn); });
          var P = e && old.length ? old : parts(d, v || {}); if (!e) P.forEach(function (p) { apply(p, v); });
          out[i] = P; if (--left) return;
          s.list = [].concat.apply([], out); save(); done(null);
        });
      });
    });
  }
  function login(user, pass, done) {
    var was = s; s = { list: [], user: user, hash: CryptoJS.MD5(pass).toString() };
    find(function (e) { if (e) { s = was; return done(e); } s.ready = true; save(); done(null); });
  }
  /* --- commands go over one live connection, closed a minute after the last one --- */
  var ws = null, wait = [], idle, beat;
  function shut() { clearInterval(beat); clearTimeout(idle); var w = ws; ws = null; if (w) try { w.close(); } catch (e) {} }
  function rest() { clearTimeout(idle); idle = setTimeout(shut, 60000); }
  function line(done) {
    if (ws && ws.readyState === 1) return done(null, ws);
    shut(); var over = false, w, t = setTimeout(function () { end({ svc: true, msg: 'no connection' }); }, 8000);
    function end(e) { if (over) return; over = true; clearTimeout(t); if (e && ws === w) shut(); done(e, w); }
    try { w = ws = new WebSocket('wss://wsb-' + (s.eu ? 'eu' : 'us') + '.dreo-tech.com/websocket?accessToken=' + encodeURIComponent(s.tok.app) + '&timestamp=' + Date.now()); } catch (e) { return end({ svc: true, msg: 'no connection' }); }
    w.onopen = function () { w.send('2'); beat = setInterval(function () { if (w.readyState === 1) w.send('2'); }, 15000); end(null); };
    w.onclose = w.onerror = function () { if (ws === w) shut(); end({ svc: true, msg: 'no connection' }); };
    w.onmessage = function (ev) {
      var m; try { m = JSON.parse(ev.data); } catch (e) { return; }
      wait.slice().forEach(function (x) { x(m); });
    };
  }
  function viaLine(sn, params, done) {
    line(function (e, w) {
      if (e) return done(e);
      rest(); var over = false, t = setTimeout(function () { end({ quiet: true, msg: 'no answer' }); }, 6000);
      function end(e) { if (over) return; over = true; clearTimeout(t); wait.splice(wait.indexOf(hear), 1); done(e); }
      function hear(m) {
        if (!m || m.devicesn !== sn || !/^control-(reply|report)$/.test(m.method)) return;
        var r = m.reported || {}; end(has(r.error_code) && +r.error_code ? { code: r.error_code, msg: r.error_msg || 'refused' } : null);
      }
      wait.push(hear);
      try { w.send(JSON.stringify({ devicesn: sn, method: 'control', params: params, timestamp: String(Date.now()) })); } catch (x) { end({ svc: true, msg: 'no connection' }); }
    });
  }
  function viaOpen(d, on, done) {
    ask('open', '/api/device/control', null, { devicesn: d.dev, desired: d.part === 'light' ? { light_switch: on } : { power_switch: on } }, done);
  }
  /* the fan and light of a ceiling fan share one master switch on some models */
  function plan(d, on) {
    var v = raw[d.dev] || {}, p = {}, key = d.part === 'light' ? 'lighton' : d.ceil && has(v.fanon) ? 'fanon' : has(v.poweron) || !has(v.fanon) ? 'poweron' : 'fanon';
    p[key] = on; if (!d.ceil || key === 'poweron' || !has(v.poweron)) return p;
    var others = ['fanon', 'lighton', 'atmon'].filter(function (k) { return k !== key && has(v[k]); });
    if (on && !yes(v.poweron)) { p.poweron = true; others.forEach(function (k) { p[k] = false; }); }
    else if (!on && !others.some(function (k) { return yes(v[k]); })) p.poweron = false;
    return p;
  }
  /* a press flips what is really there; exact is for All off. A heater is never turned on because the screen was out of date */
  function set(d, on, done, exact) {
    d.asked = (d.asked || 0) + 1;
    function end(e) {
      if (e) return done(e.net || e.ended ? e : { msg: d.name + ' did not switch. Dreo said: ' + e.msg + (e.code ? ' (' + e.code + ')' : '') });
      d.on = on; d.off = false; save(); done(null);
    }
    function go() {
      if (d.off) return done({ msg: d.name + ' is offline.' });
      if (s.via === 'open') return viaOpen(d, on, end);
      viaLine(d.dev, plan(d, on), function (e) {
        if (!e) return end(null);
        if (e.quiet) return read(d.dev, function (x, v) { /* it may have switched without saying so */
          var c = { part: d.part, ceil: d.ceil }; if (!x) apply(c, v); end(!x && c.on === on ? null : e); });
        if (!e.svc) return end(e);
        viaOpen(d, on, function (x) { end(x && e); });
      });
    }
    read(d.dev, function (e, v) { if (e && (e.net || e.ended)) return end(e); if (!e) { var was = d.on; apply(d, v); if (was !== null && d.on === on) { if (exact || d.off || d.heat && !on) return end(null); on = !on; } } go(); });
  }
  var lastLook = 0;
  function soon(done) { if (s.ready && Date.now() - lastLook > 3e4) refresh(done); }
  function refresh(done) {
    lastLook = Date.now();
    var seen = {};
    s.list.forEach(function (d) {
      if (seen[d.dev]) return; seen[d.dev] = 1;
      var L = s.list.filter(function (x) { return x.dev === d.dev; }), n = L.map(function (x) { return x.asked; });
      read(d.dev, function (e, v) { if (!e) { L.forEach(function (x, i) { if (!x.busy && x.asked === n[i]) apply(x, v); }); save(); } done(); });
    });
  }
  function hidden(d) { return !!(s.hide && s.hide[d.key]); }
  return { ready: function () { return !!s.ready; }, all: function () { return s.list; }, list: function () { return s.list.filter(function (d) { return !hidden(d); }); },
    hidden: hidden, hide: function (d) { s.hide = s.hide || {}; s.hide[d.key] = !hidden(d); save(); },
    login: login, find: find, set: set, refresh: refresh, soon: soon, out: function () { shut(); s = { list: [] }; raw = {}; save(); } };
})();
