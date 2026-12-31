/* What the owner's phone asks for (Phone.java): both tablets' settings, as rows, and the assistants' names and pictures. */
var Phone = (function () {
  var env = null, wait = {}, n = 0;
  /* these stay on the tablets: passwords, PINs, keys, and what an account is taken off with */
  var HERE = /^(Pin |PIN |Open the clock by itself|Open by itself|Camera links|Its brain|Your phone|Cars)/, HEREV = /^(Sign (in|out)|Take off this tablet|Set up|Change|Choose one|Connect)$/, CARD = /^(Assistant|What it calls you|This tablet.s own name|Athan at prayer times|Away mode$)/;
  function plain(s) { return String(s).replace(/<[^>]*>/g, ' ').replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#39;/g, "'").replace(/\s+/g, ' ').trim(); }
  function name(s) { return plain(String(s).replace(/<small>[^]*?<\/small>/g, '')); }
  function out(L) {
    return L.map(function (r, i) { if (r.length < 2) return { h: plain(r[0]) }; var a = name(r[0]), v = plain(r[1]), s = /<small>([^]*?)<\/small>/.exec(r[0]); return CARD.test(a) ? null : { i: i, a: a, s: s ? plain(s[1]) : '', v: v, here: HERE.test(a) || HEREV.test(v), two: r[2] && r[2].length > 0 }; }).filter(Boolean);
  }
  function tap(L, m, go) { var r = L[m.i]; if (!r || name(r[0]) !== m.a) r = L.filter(function (x) { return x.length > 1 && name(x[0]) === m.a; })[0]; if (!r) return 'That has changed. Pull down to look again.'; if (HERE.test(name(r[0])) || HEREV.test(plain(r[1]))) return 'That one is only on the tablet itself.'; PAD.last = ''; go(r, m.d < 0 ? -1 : 1); return PAD.last || ''; }
  function pic(p) { return p === '' || /^data:image\/(jpeg|png|webp);base64,[A-Za-z0-9+\/=]{20,160000}$/.test(p); }
  function one() { return { v: PAD.version || '', rows: out(env.list()), agent: Voice.who(), athan: Athan.get(), pinned: !!PAD.pinned, guard: window.Guard ? Guard.state() : null }; }
  function done(id, a) { PAD.send({ act: 'phoned', id: id, a: JSON.stringify(a) }); }
  /* Tablet 2 is asked over the locked line between the tablets */
  function two(m, f) { if (PAD.two !== 'here') return f({ off: 'Tablet 2 is not connected right now.' }); var k = ++n; wait[k] = f; m.k = k; PAD.send({ act: 'link', do: 'phone', m: m }); setTimeout(function () { if (wait[k]) { delete wait[k]; f({ off: 'Tablet 2 did not answer. It may still need its update.' }); } }, 3500); }
  function ask(id, m) {
    var said = '';
    try {
      if (m.tab === 2) return two({ do: m.do, i: m.i, a: m.a, d: m.d, name: m.name, pic: m.pic != null && pic(m.pic) ? m.pic : undefined }, function (r) { done(id, { two: r, said: r.said || r.off || '' }); });
      if (m.do === 'key') { var gone = false; Guard.open(function (k) { if (!gone) { gone = true; done(id, { key: k }); } }); setTimeout(function () { if (!gone) { gone = true; done(id, { bad: 'Tablet 1 did not answer. Please try again.' }); } }, 6000); return; }
      if (m.do === 'away') { if (/^(on|off|test|forget)$/.test(m.k)) Guard.send({ do: m.k }); else if (m.k === 'token' && /^[0-9a-f]{100,600}$/.test(m.v)) Guard.send({ do: 'token', v: m.v }); }
      if (m.do === 'tap') said = tap(env.list(), m, env.go);
      else if (m.do === 'agent') said = Voice.set(m.name, m.me, m.pic != null && pic(m.pic) ? m.pic : undefined);
      else if (m.do === 'teach') { said = 'Go to Tablet 1. It is asking you to say the name.'; setTimeout(Voice.learn, 200); }
      else if (m.do === 'athan') Athan.put(m.k, m.v);
      if (m.do === 'all') return two({ do: 'all' }, function (r) { done(id, { one: one(), two: r }); });
    } catch (e) { said = 'That did not work.'; }
    setTimeout(function () { done(id, { one: one(), said: said }); }, m.do === 'tap' ? 250 : m.do === 'away' ? 350 : 0);
  }
  /* --- on this tablet: the code to scan --- */
  function show(url) {
    var d = document.getElementById('phonecode'); if (d) d.remove(); if (!url) return env.say('The tablet is not on Wi-Fi.');
    d = document.createElement('div'); d.id = 'phonecode'; d.innerHTML = '<div><h1>Scan this with your phone</h1>' + Music.qr(url) + '<p>Then tap Share and Add to Home Screen. It works at home, on your own Wi-Fi. Only scan it with a phone that may change these settings.</p><button class="done">Done</button><button class="new">Make a new code</button></div>';
    document.body.appendChild(d); d.querySelector('.done').onclick = function () { d.remove(); }; var b = d.querySelector('.new'), sure = 0; b.onclick = function () { if (Date.now() - sure > 6000) { sure = Date.now(); b.textContent = 'Tap again. The old code stops working'; return; } PAD.send({ act: 'phone', do: 'new' }); };
  }
  return { start: function (e) { env = e; }, ask: ask, show: show, two: function (m) { var f = wait[m.k]; delete wait[m.k]; if (f) f(m); }, row: function () { return ['Your phone', 'Show the code', function () { PAD.send({ act: 'phone', do: 'code' }); }]; }, out: out, tap: tap, pic: pic };
})();
