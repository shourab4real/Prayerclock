/* Kasa switches, through the owner's own TP-Link account.
   Kept on this TV: a sign-in token for the older cloud, and a coded (hashed) copy of the account name and
   password, which newer devices need on the home Wi-Fi. Signing out removes both. */
var Kasa = (function () {
  var LOGIN = 'https://wap.tplinkcloud.com/';
  var s = { token: '', id: '', list: [] };
  try { var o = JSON.parse(localStorage.getItem('kasa')); if (o && o.list) s = o; } catch (e) {}
  s.list.forEach(function (d) { d.busy = d.wait = false; });
  if (!s.id) s.id = 'xxxxxxxx-xxxx-4xxx-8xxx-xxxxxxxxxxxx'.replace(/x/g, function () {
    return (window.crypto ? crypto.getRandomValues(new Uint8Array(1))[0] % 16 : Math.floor(Math.random() * 16)).toString(16); });
  function save() { try { localStorage.setItem('kasa', JSON.stringify(s)); } catch (e) {} }
  function safe(u) { return /^https:\/\/([a-z0-9-]+\.)*tplinkcloud\.com(:443)?\/?$/i.test(u || '') ? u.replace(/\/?$/, '/') : LOGIN; }

  function post(url, body, done, plain) {
    var x = new XMLHttpRequest(), over = false;
    function end(e, r) { if (!over) { over = true; done(e, r); } }
    x.open('POST', url); x.timeout = 15000;
    x.setRequestHeader('Content-Type', plain ? 'text/plain;charset=UTF-8' : 'application/json');
    x.onload = function () {
      var r; try { r = JSON.parse(x.responseText); } catch (e) { return end({ msg: 'The Kasa service gave an unexpected answer.' }); }
      if (r.error_code) {
        if (r.error_code === -20651) { s.token = ''; save(); }
        return end({ code: r.error_code, msg: r.msg || 'Kasa error ' + r.error_code });
      }
      end(null, r.result || {});
    };
    /* some TVs refuse the first form of request; every command here is safe to repeat */
    x.onerror = function () { if (over) return; if (plain) return end({ net: true, msg: 'Could not reach the Kasa service.' }); over = true; post(url, body, done, true); };
    x.ontimeout = function () { end({ net: true, msg: 'The Kasa service did not answer.' }); };
    x.send(JSON.stringify(body));
  }
  function call(url, body, done) { post(safe(url) + '?token=' + encodeURIComponent(s.token), body, done); }
  /* --- newer devices, over the home Wi-Fi --- */
  function prefix() {
    var ip = ''; try { ip = webapis.network.getIp(); } catch (e) {}
    if (/^\d+\.\d+\.\d+\.\d+$/.test(ip) && ip !== '0.0.0.0') s.net = ip.replace(/\d+$/, '');
    return s.net || '192.168.1.';
  }
  var scanning = false, scanned = 0;
  function scan(hashes, done) {
    if (scanning) return done({ msg: 'Still looking…' });
    scanning = true; scanned = Date.now();
    var W = {}, waiting = 0, over = null;
    function finish() {
      if (!over || waiting) return;
      scanning = false;
      if (over.ok) { s.hash = hashes.concat(s.hash || []).filter(function (x, i, L) { return L.indexOf(x) === i; }).slice(0, 6); s.wifi = s.wifi || {}; for (var k in W) { if (s.wifi[k] && s.wifi[k].listed) W[k].listed = 1; s.wifi[k] = W[k]; } merge(); save(); }
      done(null, over);
    }
    Local.scan(prefix(), hashes, function (ip, i) {
      var w = W[i.device_id] = { ip: ip, name: plain(i.nickname, true) || i.model || 'Switch' };
      if (i.device_on !== undefined) return;
      waiting++; /* a fan and light in one switch: list its parts */
      Local.call(ip, hashes, {}, { method: 'get_child_device_list', params: { start_index: 0 } }, function (e, r) {
        var L = r && r.result && r.result.child_device_list;
        if (L) w.kids = L.map(function (c, n) {
          var kind = /fan/i.test(c.category) ? 'Fan' : /dimmer|light/i.test(c.category) ? 'Light' : String(n + 1);
          var name = plain(c.nickname, true), base = w.name.replace(/\s*(fan|light)$/i, '');
          return { id: c.device_id, name: name && name !== w.name ? name : base + (base ? ' ' : '') + kind }; });
        waiting--; finish();
      });
    }, function (c) { over = c; finish(); });
  }
  function parts(d) { /* one entry, or one for each part */
    var w = s.wifi && s.wifi[d.dev]; if (!w) return [d];
    if (!w.kids) { d.name = w.name || d.name; return [d]; }
    return w.kids.map(function (k) { return { key: d.dev + k.id, dev: d.dev, child: k.id, smart: true, name: k.name, on: null, off: true }; });
  }
  function merge() {
    var have = {}, out = [];
    s.list.forEach(function (d) { if (!d.smart) return out.push(d); if (!have[d.dev]) { have[d.dev] = 1; out = out.concat(parts({ key: d.dev, dev: d.dev, smart: true, name: d.name, on: d.on, off: d.off })); } });
    for (var k in s.wifi || {}) if (!have[k]) out = out.concat(parts({ key: k, dev: k, smart: true, name: s.wifi[k].name, on: null, off: true }));
    s.list = sort(out);
  }
  function sort(L) { return L.sort(function (a, b) { return a.name.toLowerCase() < b.name.toLowerCase() ? -1 : 1; }); }
  function connect(user, pass, done) {
    var h = [Local.proof(user, pass)], l = user.toLowerCase(); if (l !== user) h.push(Local.proof(l, pass));
    h.push(Local.proof(l, 'kasaSetup')); /* some Kasa devices expect the account e-mail with this fixed word, as the Kasa app itself does */
    Local.account(user, pass);
    scan(h, function (e, c) {
      if (e) return done(e);
      if (!c.ok) return done({ msg: c.cookie ? 'Your email and password worked, but this screen could not keep a connection to the plugs. (W2)' :
        c.login && c.older ? 'Your email and password are right, but ' + c.login + ' devices refused them. In the Kasa app, go to Me, Settings, Third-Party Compatibility. Turn it off, then on, wait 2 minutes and try again. (W3)' :
        c.login ? 'Found ' + c.login + ' on your Wi-Fi, but they did not accept this. First check the password with Show. If it is right, open the Kasa app, go to Me, Settings, Third-Party Compatibility, turn it off, then on, and wait 2 minutes. (W1)' :
        'No newer Kasa devices answered. Check that this screen is on the same Wi-Fi as the plugs and that Third-Party Compatibility is on in the Kasa app. (W0)' });
      lookAll(function () { done(null, c); });
    });
  }
  function lookAll(done) {
    var L = s.list.filter(function (d) { return d.smart; }), left = L.length; if (!left) return done();
    L.forEach(function (d) { look(d, function () { if (!--left) { save(); done(); } }); });
  }
  function near(d, req, done) {
    var w = s.wifi && s.wifi[d.dev];
    if (!s.hash || !w) return done({ code: -20571, msg: d.name + ' is offline.' });
    Local.call(w.ip, s.hash, d, req, function (e, r) {
      if (!e) return done(null, r);
      if (Date.now() - scanned > 3e5) scan(s.hash, function () {}); /* it may have a new address */
      done({ code: -20571, msg: d.name + ' is not answering on your Wi-Fi.' });
    });
  }
  function tell(d, req, done) {
    if (d.smart) return near(d, req, done);
    call(d.url, { method: 'passthrough', params: { deviceId: d.dev, requestData: JSON.stringify(req) } }, function (e, r) {
      if (e) return done(e);
      var a = r.responseData; try { if (typeof a === 'string') a = JSON.parse(a); } catch (x) { a = null; }
      done(a ? null : { msg: d.name + ' did not answer.' }, a);
    });
  }
  function login(user, pass, done) {
    post(LOGIN, { method: 'login', params: { appType: 'Kasa_Android', cloudUserName: user, cloudPassword: pass, terminalUUID: s.id } }, function (e, r) {
      if (e || !r.token) return done(e || { msg: 'Kasa did not accept the sign-in.' });
      s.token = r.token; save(); find(done);
    });
  }
  /* newer devices send their names in base64 */
  function plain(name, smart) {
    if (!name || !/^[A-Za-z0-9+\/]+={0,2}$/.test(name) || !smart && (name.length < 12 || name.length % 4)) return name;
    try { var t = decodeURIComponent(escape(atob(name))); return /[A-Za-z0-9\u00c0-\uffff]/.test(t) && !/[\u0000-\u001f\u007f]/.test(t) ? t : name; } catch (e) { return name; }
  }
  /* ask the account for its switches, then each one for its name and state */
  function find(done) {
    call(LOGIN, { method: 'getDeviceList' }, function (e, r) {
      if (e) return done(e);
      var all = (r.deviceList || []).filter(function (d) { return !/CAMERA|HUB|ROUTER|EXTENDER|DOORBELL|CHIME|SENSOR|VACUUM|ROBOT/i.test(d.deviceType || ''); });
      if (!all.length) { s.list = []; merge(); save(); return lookAll(function () { done(null); }); }
      /* forget newer devices that were taken off the account */
      all.forEach(function (d) { var w = s.wifi && s.wifi[d.deviceId]; if (w) w.listed = 1; });
      for (var k in s.wifi || {}) if (s.wifi[k].listed && !all.some(function (d) { return d.deviceId === k; })) delete s.wifi[k];
      var found = [], left = all.length;
      all.forEach(function (d, i) {
        var base = { key: d.deviceId, dev: d.deviceId, url: safe(d.appServerUrl), name: plain(d.alias, /^SMART\./i.test(d.deviceType)) || 'Switch', smart: /^SMART\./i.test(d.deviceType), bulb: /SMARTBULB/i.test(d.deviceType), on: null, off: d.status !== 1 };
        function next(items) { found[i] = items; if (--left) return; s.list = [].concat.apply([], found); merge(); save(); lookAll(function () { done(null); }); }
        if (base.off || base.smart) { base.off = true; return next([base]); } /* newer ones are asked over Wi-Fi */
        look(base, function (e, info) {
          if (e || !info) { base.off = !!e; return next([base]); }
          if (info.children && info.children.length) return next(info.children.map(function (c) {
            return { key: d.deviceId + c.id, dev: d.deviceId, child: c.id, url: base.url, name: plain(c.alias) || base.name, on: c.state === 1, off: false }; }));
          next([base]);
        });
      });
    });
  }
  /* keep up with the account: new, renamed and removed devices, with no new sign-in.
     A newer device not met before is looked for on the Wi-Fi; a full look also runs every 6 hours. */
  var tries = {};
  function sync(done) {
    find(function (e) {
      if (e) return done(e);
      /* look for a new one right away, up to 3 times, then only with the 6-hour look */
      var fresh = s.list.filter(function (d) { return d.smart && !(s.wifi && s.wifi[d.dev]) && (tries[d.dev] || 0) < 3; });
      if (!s.hash || scanning || !(fresh.length || Date.now() - scanned > 216e5)) return done(null);
      fresh.forEach(function (d) { tries[d.dev] = (tries[d.dev] || 0) + 1; });
      scan(s.hash, function () { lookAll(function () { done(null); }); });
    });
  }
  /* reads one switch and updates it, unless it was pressed while the answer was on its way.
     In the regular checks (soft), one missed answer does not mark a switch offline; two in a row do. */
  function look(d, done, soft) {
    var n = d.asked;
    tell(d, d.smart ? { method: 'get_device_info' } : { system: { get_sysinfo: {} } }, function (e, a) {
      if (n !== d.asked) return done(null);
      if (e) { if (e.code === -20004 || /rate|too many/i.test(e.msg)) slow = Date.now() + 9e5; else if (!e.net && e.code !== -20651) { d.miss = (d.miss || 0) + 1; if (!soft || d.miss > 1) d.off = true; } return done(e); }
      d.miss = 0; var i = d.smart ? a.result : a.system && a.system.get_sysinfo, on;
      if (!i) return done({ msg: d.name + ' did not answer.' });
      if (d.child && !d.smart) i.children.forEach(function (c) { if (c.id === d.child || i.deviceId + c.id === d.child) on = c.state; });
      else on = d.smart ? i.device_on : d.bulb ? (i.light_state || {}).on_off : i.relay_state;
      if (on !== undefined) d.on = !!on;
      d.off = false; s.seen = s.seen || {}; s.seen[d.dev] = 1; done(null, i);
    });
  }
  /* A press works like the real switch: look first, then change what is really there.
     So if someone used the wall switch a moment ago, the press still does something. */
  function set(d, on, done, exact) { /* exact: never the other way round, for All off and for anything named Always On */
    d.asked = (d.asked || 0) + 1; var was = d.on, t = d.asked;
    d.asked--; look(d, function (e) {
      d.asked = t;
      if (e && (e.net || e.code === -20651)) return done(e);
      if (e && e.code === -20571 && d.smart && s.hash && !scanning && Date.now() - scanned > 6e4) return scan(s.hash, function () { put(d, on, done); }); /* it may have a new address */
      put(d, !exact && !/always\s*on/i.test(d.name) && !e && was !== null && d.on !== was ? !d.on : on, done);
    });
  }
  function put(d, on, done) {
    var q = d.smart ? { method: 'set_device_info', params: { device_on: on } } : d.bulb ? { 'smartlife.iot.smartbulb.lightingservice': { transition_light_state: { on_off: on ? 1 : 0 } } } : { system: { set_relay_state: { state: on ? 1 : 0 } } };
    if (d.child && !d.smart) q.context = { child_ids: [d.child] };
    d.asked = (d.asked || 0) + 1; d.miss = 0;
    tell(d, q, function (e, a) {
      if (e) { if (e.code === -20571) { d.off = true; e.msg = d.name + ' is offline.'; } return done(e); }
      var L = d.bulb && a['smartlife.iot.smartbulb.lightingservice'];
      var c = d.smart ? a.error_code : L ? (L.transition_light_state || {}).err_code || 0 : a.system && a.system.set_relay_state && a.system.set_relay_state.err_code;
      if (c !== 0) return done({ msg: d.name + ' did not switch.' });
      d.on = on; d.off = false; save(); done(null);
    });
  }
  /* which: 'near' for the ones on the Wi-Fi, 'far' for the ones through the Kasa service, nothing for all */
  var slow = 0, lastFar = 0;
  function refresh(done, which) {
    var seen = {}; /* one question per physical device */
    s.list.forEach(function (d) {
      if (d.busy || d.wait || seen[d.dev] && !d.child || which && (which === 'near') !== !!d.smart || hidden(d) && which || d.smart && which && !(s.wifi && s.wifi[d.dev])) return; seen[d.dev] = 1;
      var was = d.on + '|' + d.off; d.wait = true; look(d, function () { d.wait = false; if (was !== d.on + '|' + d.off) { save(); done(); } }, true);
    });
  }
  /* switches left off the screen, including any that have never answered this TV; each can be brought back in the clock settings */
  /* the Kasa service turns away anyone who asks too often: every 30 seconds, or every 5 minutes for a while after it says so */
  function far(done) { var t = Date.now(); if (t - lastFar < (t < slow ? 3e5 : 3e4)) return; lastFar = t; refresh(done, 'far'); }
  function hidden(d) { var h = s.hide && s.hide[d.key]; return h === undefined || h === null ? /^\s*(always\s*on|dimmer\s*switch)/i.test(d.name) || d.off && !(s.seen && s.seen[d.dev]) : h; }
  function waiting() { return s.list.filter(function (d) { return d.smart && d.off && !(s.wifi && s.wifi[d.dev]) && !(s.hide && s.hide[d.key]); }); }
  return { all: function () { return s.list; }, hidden: hidden,
    hide: function (d) { var v = !hidden(d); s.hide = s.hide || {}; s.hide[d.key] = v; save(); },
    list: function () { return s.list.filter(function (d) { return !hidden(d) && (d.smart || s.token); }); },
    /* newer devices the account has that this TV has not connected to yet */
    more: function () { return waiting().length; },
    skip: function () { s.hide = s.hide || {}; waiting().forEach(function (d) { s.hide[d.key] = true; }); save(); },
    connect: connect, rescan: function (done) { if (s.hash) scan(s.hash, function () { lookAll(done); }); else done(); }, ready: function () { return !!s.token; }, login: login, find: find, sync: sync, set: set, refresh: refresh, near: function (done) { if (s.hash) refresh(done, 'near'); }, far: far,
    out: function () { s.token = ''; s.list = []; delete s.hash; delete s.wifi; save(); } };
})();
