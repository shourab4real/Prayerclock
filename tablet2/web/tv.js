/* The Samsung TV: what the page knows about it and what may be asked of it. The talking to it is in Tv.java. */
var TV = (function () {
  var s = PAD.tv || {}, wait = {}, last = 0, found = null, pick = 0, busy = '', env = null, sure = 0;
  var MSG = { allow: 'The TV did not say yes. Turn it on, tap TV again, and press Allow with the TV remote.', denied: 'The TV said no to this tablet. On the TV, open Settings, then Device Connection Manager, and allow PrayerClock tablet 2.', none: 'Tap TV to connect it first.' };
  function ask(m, done) { var id = ++last; wait[id] = done; m.act = 'tv'; m.id = id; PAD.send(m); }
  function look() {
    if (busy) return; busy = 'Looking…'; found = null; env.look(); env.say('Looking for your TV. It has to be turned on.'); var id = ++last;
    wait[id] = function (L) { busy = ''; found = L; pick = 0; env.look(); if (!L.length) env.say('No Samsung TV answered. Turn the TV on, and check that it is on the same Wi-Fi as this tablet.'); else if (L.length === 1) connect(L[0]); else env.say('There is more than one TV. Choose it in Settings.'); };
    PAD.send({ act: 'tv', do: 'find', id: id });
  }
  function connect(t) {
    if (busy) return; busy = 'Press Allow on the TV'; env.look(); env.say('Now look at your TV and press Allow with its remote.');
    ask({ do: 'connect', tv: t }, function (bad) { busy = ''; if (!bad) found = null; env.look(); env.say(bad || 'Connected to ' + t.name + '.'); });
  }
  function rows(esc) {
    if (busy) return [['Samsung TV', busy, function () {}]];
    if (!s.ready) return found && found.length > 1 ? [['Which TV', esc(found[pick].name), function () { pick = (pick + 1) % found.length; }], ['Samsung TV', 'Connect', function () { connect(found[pick]); }]] : [['Samsung TV', 'Connect', look]];
    return [['Samsung TV <small>' + esc(s.name) + '</small>', 'Disconnect', function () { if (Date.now() - sure > 6000) { sure = Date.now(); return env.say('Tap again to disconnect the TV.'); } sure = 0; ask({ do: 'forget' }, function () { env.look(); env.say('The TV is not connected any more.'); }); }]];
  }
  return { start: function (e) { env = e; }, rows: rows, look: look, ask: ask, get: function () { return s; }, busy: function () { return !!busy; }, state: function (n) { s = n; if (env) env.look(); },
    done: function (id, bad) { var f = wait[id]; delete wait[id]; if (f) f(bad ? MSG[bad] || bad : null); }, found: function (id, L) { var f = wait[id]; delete wait[id]; if (f) f(L); } };
})();
