/* The link between this page and the Android app around it (MainActivity.java).
   Requests go out through the app, because a web page may not talk to the Kasa and Dreo services or to plugs on the Wi-Fi. */
var PAD = window.PAD || {};
(function () {
  var port = window.ClockPort, wait = {}, last = 0;
  PAD.app = !!port;
  PAD.send = function (m) { if (port) port.post(JSON.stringify(m)); };
  if (port) { var s = JSON.parse(port.start()); PAD.ip = s.ip; PAD.saved = s.saved; PAD.version = s.version; PAD.pinned = !!s.pinned; PAD.code = !!s.code; PAD.mic = !!s.mic; PAD.mute = !!s.mute; PAD.taught = !!s.taught; PAD.brain = !!s.brain; PAD.tv = s.tv; PAD.cars = s.cars; PAD.music = s.music; PAD.mine = !!s.mine; PAD.only = !!s.only; PAD.easy = s.easy; PAD.live = s.live || {}; PAD.two = s.two; }
  window.addEventListener('error', function (e) { PAD.send({ act: 'broken', msg: String(e.message || 'error') + ' ' + String(e.filename || '').split('/').pop() + ':' + (e.lineno || 0) }); });
  /* saved settings live in the app's own locked storage; put them back before anything reads them */
  var kept = PAD.saved || {}; if (port) try { localStorage.clear(); } catch (e) {}
  for (var k in kept) try { localStorage.setItem(k, kept[k]); } catch (e) {}
  if (port) { var set = Storage.prototype.setItem; Storage.prototype.setItem = function (k, v) { set.call(this, k, v); PAD.send({ act: 'save', key: String(k), value: String(v) }); }; }
  window.webapis = { network: { getIp: function () { return PAD.ip || ''; } } };
  function unpack(t) { var s = atob(t || ''), b = new Uint8Array(s.length); for (var i = 0; i < s.length; i++) b[i] = s.charCodeAt(i); return b; }
  function pack(b) { var s = ''; for (var i = 0; i < b.length; i++) s += String.fromCharCode(b[i]); return btoa(s); }
  PAD.reply = function (id, status, body, late) {
    var x = wait[id]; delete wait[id]; if (!x) return;
    if (!status) { var f = late ? x.ontimeout : x.onerror; if (f) f.call(x); return; }
    var b = unpack(body); x.status = status; x.readyState = 4;
    if (x.responseType === 'arraybuffer') x.response = b.buffer; else x.response = x.responseText = new TextDecoder().decode(b);
    if (x.onload) x.onload.call(x);
  };
  function Req() { this.status = 0; this.readyState = 0; this.timeout = 0; this.responseType = ''; this.responseText = ''; this.response = null; this.head = {}; }
  Req.prototype.open = function (m, u) { this.m = m; this.u = u; };
  Req.prototype.setRequestHeader = function (k, v) { this.head[k] = v; };
  Req.prototype.send = function (b) {
    var id = ++last; wait[id] = this;
    if (typeof b === 'string') b = new TextEncoder().encode(b);
    PAD.send({ act: 'http', id: id, method: this.m, url: this.u, headers: this.head, body: b ? pack(b) : '', ms: this.timeout || 15000 });
  };
  if (port) window.XMLHttpRequest = Req;
})();
