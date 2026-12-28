/* Newer Kasa devices do not answer through the older cloud, so they are reached directly over the home Wi-Fi.
   This is TP-Link's local "KLAP" protocol: two handshakes, then encrypted requests. */
var Local = (function () {
  var old = [], C = CryptoJS, H = C.enc.Hex, sessions = {}, lines = {};
  function bytes(wa) { var n = wa.sigBytes, b = new Uint8Array(n); for (var i = 0; i < n; i++) b[i] = wa.words[i >>> 2] >>> (24 - i % 4 * 8) & 255; return b; }
  function words(b) { var w = []; for (var i = 0; i < b.length; i++) w[i >>> 2] |= b[i] << (24 - i % 4 * 8); return C.lib.WordArray.create(w, b.length); }
  function join() { var n = 0, i, o; for (i = 0; i < arguments.length; i++) n += arguments[i].length; o = new Uint8Array(n); for (n = i = 0; i < arguments.length; i++) { o.set(arguments[i], n); n += arguments[i].length; } return o; }
  function text(t) { return bytes(C.enc.Utf8.parse(t)); }
  function sha(b) { return bytes(C.SHA256(words(b))); }
  function same(a, b) { if (a.length !== b.length) return false; for (var i = 0; i < a.length; i++) if (a[i] !== b[i]) return false; return true; }
  function int4(n) { return new Uint8Array([n >>> 24 & 255, n >>> 16 & 255, n >>> 8 & 255, n & 255]); }
  /* the older form of the same check; a match proves the account is right even though the device is one the cloud handles */
  function oldProof(user, pass) { return C.MD5(C.MD5(user).concat(C.MD5(pass))).toString(H); }
  function proof(user, pass) { return C.SHA256(C.SHA1(user).concat(C.SHA1(pass))).toString(H); }

  function post(ip, path, body, ms, done) {
    var x = new XMLHttpRequest(), over = false;
    function end(s, b) { if (!over) { over = true; done(s, b); } }
    try {
      x.open('POST', 'http://' + ip + '/app/' + path); x.responseType = 'arraybuffer'; x.timeout = ms;
      x.withCredentials = true; /* the device keeps track of the session with a cookie */
      x.onload = function () { end(x.status, new Uint8Array(x.response || 0)); };
      x.onerror = x.ontimeout = function () { end(0); };
      x.send(body);
    } catch (e) { end(0); }
  }
  /* done(error code, session): 'none' no such device, 'login' wrong account, 'cookie' session refused */
  function shake(ip, hashes, ms, done) {
    var a = crypto.getRandomValues(new Uint8Array(16));
    post(ip, 'handshake1', a, ms, function (s, b) {
      if (!s) return done('none');
      if (s !== 200 || b.length !== 48) return done('other');
      var r = b.subarray(0, 16), sig = b.subarray(16), h = null;
      hashes.forEach(function (x) { var k = bytes(H.parse(x)); if (!h && same(sha(join(a, r, k)), sig)) h = k; });
      if (!h) return done(old.some(function (x) { return same(sha(join(a, bytes(H.parse(x)))), sig); }) ? 'older' : 'login');
      post(ip, 'handshake2', sha(join(r, a, h)), 5000, function (s) {
        if (s !== 200) return done(s ? 'cookie' : 'none');
        var all = join(a, r, h), iv = sha(join(text('iv'), all));
        done(null, { key: sha(join(text('lsk'), all)).subarray(0, 16), iv: iv.subarray(0, 12), sig: sha(join(text('ldk'), all)).subarray(0, 28),
          seq: iv[28] << 24 | iv[29] << 16 | iv[30] << 8 | iv[31], made: Date.now() });
      });
    });
  }
  function ask(ip, S, req, done) {
    S.seq = S.seq + 1 | 0;
    var n = int4(S.seq), o = { iv: words(join(S.iv, n)), mode: C.mode.CBC, padding: C.pad.Pkcs7 }, key = words(S.key);
    var c = bytes(C.AES.encrypt(C.enc.Utf8.parse(JSON.stringify(req)), key, o).ciphertext);
    post(ip, 'request?seq=' + S.seq, join(sha(join(S.sig, n, c)), c), 8000, function (s, b) {
      if (s !== 200) return done(s === 403 ? 'cookie' : 'none');
      try {
        var body = b.subarray(32); if (!same(sha(join(S.sig, n, body)), b.subarray(0, 32))) return done('other');
        done(null, JSON.parse(C.AES.decrypt(C.lib.CipherParams.create({ ciphertext: words(body) }), key, o).toString(C.enc.Utf8)));
      } catch (e) { done('other'); }
    });
  }
  /* one request at a time for each device */
  function call(ip, hashes, req, done) {
    var L = lines[ip] = lines[ip] || []; L.push(run); if (L.length === 1) run();
    function end(e, r) { done(e, r); L.shift(); if (L.length) L[0](); }
    function run(again) {
      var S = sessions[ip];
      if (S && Date.now() - S.made < 72e6) return ask(ip, S, req, function (e, r) { if (e && again !== 1) { delete sessions[ip]; return run(1); } end(e, r); });
      shake(ip, hashes, 5000, function (e, S) { if (e) return end(e); sessions[ip] = S; ask(ip, S, req, end); });
    }
  }
  function wrap(d, req) { return d.child ? { method: 'control_child', params: { device_id: d.child, requestData: req } } : req; }
  function open(d, r) { return d.child && r && r.result && r.result.responseData ? r.result.responseData : r; }
  /* look at every address on the home network once: found(ip, info), then done(counts) */
  function scan(prefix, hashes, found, done) {
    var n = 1, busy = 0, c = { replied: 0, login: 0, cookie: 0, ok: 0, older: 0 };
    function next() {
      while (busy < 30 && n < 255) one(prefix + n++);
      if (!busy && n >= 255) done(c);
    }
    function one(ip) {
      busy++;
      function end() { busy--; next(); }
      delete sessions[ip];
      shake(ip, hashes, 2500, function (e, S) {
        if (e === 'login' || e === 'cookie' || e === 'older') { c.replied++; c[e]++; }
        if (e) return end();
        c.replied++; sessions[ip] = S;
        call(ip, hashes, { method: 'get_device_info' }, function (e, r) {
          if (e === 'cookie') c.cookie++;
          if (e || !r.result || r.error_code) return end();
          c.ok++; found(ip, r.result); end();
        });
      });
    }
    next();
  }
  return { proof: proof, account: function (user, pass) { old = [oldProof(user, pass), oldProof(user.toLowerCase(), pass)]; }, call: function (ip, h, d, req, done) { call(ip, h, wrap(d, req), function (e, r) { done(e, open(d, r)); }); }, scan: scan };
})();
