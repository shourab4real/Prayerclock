/* Settings asked for from the owner's phone. They come from Tablet 1 over the locked line. */
var Phone2 = (function () {
  var env = null, HERE = /^(Pin |PIN |Open by itself|Tablet 1$)/, HEREV = /^(Sign (in|out)|Set up|Change|Choose one|Connect)$/, CARD = /^This tablet.s own name/;
  function plain(s) { return String(s).replace(/<[^>]*>/g, ' ').replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#39;/g, "'").replace(/\s+/g, ' ').trim(); }
  function name(s) { return plain(String(s).replace(/<small>[^]*?<\/small>/g, '')); }
  function here(r) { return HERE.test(name(r[0])) || HEREV.test(plain(r[1])); }
  function rows() { return env.list().map(function (r, i) { if (r.length < 2) return { h: plain(r[0]) }; var a = name(r[0]), s = /<small>([^]*?)<\/small>/.exec(r[0]); return CARD.test(a) ? null : { i: i, a: a, s: s ? plain(s[1]) : '', v: plain(r[1]), here: here(r) }; }).filter(Boolean); }
  function got(m) {
    var said = ''; PAD.last = '';
    try {
      if (m.do === 'tap') { var L = env.list(), r = L[m.i]; if (!r || r.length < 2 || name(r[0]) !== m.a) r = L.filter(function (x) { return x.length > 1 && name(x[0]) === m.a; })[0]; if (!r) said = 'That has changed. Look again.'; else if (here(r)) said = 'That one is only on the tablet itself.'; else { env.go(r); said = PAD.last; } }
      else if (m.do === 'agent') said = Ears.set(m.name, m.pic);
      else if (m.do === 'teach') { said = 'Go to Tablet 2. It is asking you to say the name.'; setTimeout(Ears.learn, 200); }
    } catch (e) { said = 'That did not work.'; }
    setTimeout(function () { PAD.send({ act: 'phoned', m: { k: m.k, v: PAD.version || '', rows: rows(), agent: Ears.who(), said: said } }); }, m.do === 'tap' ? 250 : 0);
  }
  return { start: function (e) { env = e; }, got: got };
})();
