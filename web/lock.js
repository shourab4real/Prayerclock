/* The PIN pad. The app itself checks the PIN; this only collects the digits. */
var Lock = (function () {
  var $ = function (i) { return document.getElementById(i); }, typed = '', mode = '', first = '', old = '', pin = false, then = null, car = '', busy = false, at = 0, tick;
  $('kp').innerHTML = [1, 2, 3, 4, 5, 6, 7, 8, 9, 'Delete', 0, 'OK'].map(function (k) { return '<b role="button" class="' + (k === 'OK' || k === 'Delete' ? 'w' : '') + '" data-k="' + k + '">' + k + '</b>'; }).join('');
  function dots() { var h = '', n = Math.max(4, typed.length); for (var i = 0; i < n; i++) h += '<i' + (i < typed.length ? ' class="on"' : '') + '></i>'; $('kd').innerHTML = h; }
  function show(m, title, why) { mode = m; typed = ''; $('kh').textContent = title; $('kw').textContent = why || ''; $('lock').hidden = false; dots(); }
  function close() { clearInterval(tick); $('lock').hidden = true; typed = first = old = ''; busy = false; then = null; }
  function ask(go, title, c) { car = c || ''; then = go || function () { PAD.send({ act: 'pin' }); }; show('ask', title || 'Enter your PIN'); }
  function make(p) { car = ''; pin = p; if (PAD.code) show('old', 'Enter your PIN now'); else show('new', 'Choose a PIN', '4 to 8 numbers. You need it to unpin the clock.'); }
  function ok() {
    if (busy || typed.length < 4) { if (!busy) $('kw').textContent = 'Use at least 4 numbers.'; return; }
    if (mode === 'ask' || mode === 'old') { busy = true; if (mode === 'old') old = typed; $('kw').textContent = 'Checking…'; return PAD.send(car ? { act: 'code', code: typed, car: car } : { act: 'code', code: typed }); }
    if (mode === 'new') { first = typed; return show('again', 'Type it once more'); }
    if (typed !== first) { first = ''; return show('new', 'Choose a PIN', 'Those were different. Try again.'); }
    busy = true; PAD.send({ act: 'code', make: true, code: typed, old: old, pin: pin });
  }
  function answer(good, wait) {
    busy = false; clearInterval(tick);
    if (good) {
      if (!car) at = Date.now(); if (mode === 'ask') { var f = then; close(); return f && f(); }
      if (mode === 'old') return show('new', 'Choose a new PIN', '4 to 8 numbers.');
      close(); return PAD.say('Your PIN is saved.');
    }
    typed = ''; dots(); if (!wait) { $('kw').textContent = 'That is not the PIN.'; return; }
    busy = true; function left() { if (wait <= 0) { clearInterval(tick); busy = false; $('kw').textContent = 'Try again.'; return; } $('kw').textContent = 'Too many tries. Wait ' + wait-- + ' seconds.'; } left(); tick = setInterval(left, 1000);
  }
  $('kp').onclick = function (e) {
    var k = e.target.getAttribute('data-k'); if (!k || busy) return;
    if (k === 'OK') return ok(); if (k === 'Delete') typed = typed.slice(0, -1); else if (typed.length < 8) typed += k; dots();
  };
  $('kc').onclick = close;
  return { ask: ask, make: make, answer: answer, fresh: function () { return Date.now() - at < 300000; } };
})();
