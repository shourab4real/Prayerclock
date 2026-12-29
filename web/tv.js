/* The Samsung TV: what the page knows about it, its lines in Settings, and what may be asked of it. The talking to it is in Tv.java. */
var TV = (function () {
  var s = PAD.tv || {}, wait = {}, last = 0, found = null, pick = 0, busy = '', env = null, sure = 0;
  var MSG = { allow: 'The TV did not say yes. Turn it on, tap Connect again, and press Allow with the TV remote.', denied: 'The TV said no to this tablet. On the TV, open Settings, then Device Connection Manager, and allow PrayerClock tablet.', none: 'I am not connected to your TV yet. Tap Samsung TV in Settings first.' };
  function ask(m, done) { var id = ++last; wait[id] = done; m.act = 'tv'; m.id = id; PAD.send(m); }
  function done(id, bad) { var f = wait[id]; delete wait[id]; if (f) f(bad ? MSG[bad] || bad : null); }
  function state(n) { s = n; if (env) env.look(); }
  function look() {
    if (busy) return; busy = 'Looking…'; found = null; env.look(); env.say('Looking for your TV. It has to be turned on.'); var id = ++last;
    wait[id] = function (L) { busy = ''; found = L; pick = 0; env.look(); if (!L.length) env.say('No Samsung TV answered. Turn the TV on, and check that it is on the same Wi-Fi as this tablet.'); else if (L.length === 1) connect(L[0]); else env.say('There is more than one. Tap the name to choose, then tap Connect.'); };
    PAD.send({ act: 'tv', do: 'find', id: id });
  }
  function connect(t) {
    if (busy) return; busy = 'Press Allow on the TV'; env.look(); env.say('Now look at your TV and press Allow with its remote.');
    ask({ do: 'connect', tv: t }, function (bad) { busy = ''; if (!bad) found = null; env.look(); env.say(bad || 'Connected to ' + t.name + '. Try saying “turn off the TV”.'); });
  }
  function rows(esc) {
    if (busy) return [['Samsung TV', busy, function () {}]];
    if (!s.ready) return found && found.length > 1 ? [['Which TV', esc(found[pick].name), function (d) { pick = (pick + d + found.length) % found.length; }], ['Samsung TV', 'Connect', function () { connect(found[pick]); }]] : [['Samsung TV', 'Connect', look]];
    return [['Samsung TV <small>' + esc(s.name) + '</small>', s.on === null ? 'Checking…' : s.on ? 'On. Tap to turn off' : 'Off. Tap to turn on', function () { var on = !s.on; busy = on ? 'Turning on…' : 'Turning off…'; ask({ do: on ? 'on' : 'off' }, function (bad) { busy = ''; env.look(); if (bad) env.say(bad); }); }],
      ['Keep PrayerClock on the TV', s.keep ? 'On' : 'Off', function () { s.keep = !s.keep; ask({ do: 'keep', on: s.keep }); }],
      ['TV connection', 'Remove', function () { if (Date.now() - sure > 6000) { sure = Date.now(); return env.say('Tap again to disconnect the TV.'); } sure = 0; ask({ do: 'forget' }, function () { env.look(); env.say('The TV is not connected any more.'); }); }]];
  }
  /* what was meant, or null when the TV was not. "t" is made plain by the assistant: small letters, no signs */
  var NAME = { clock: 'PrayerClock', youtube: 'YouTube', netflix: 'Netflix' };
  function meant(t) {
    t = t.replace(/\bt ?v\b|\btee vee\b|\btelevision\b|\btelly\b/g, 'tv'); var tv = /\btv\b/.test(t), r;
    if (/\b(put|bring|get|show|open)\b.*\b(clock|prayer clock|prayerclock|prayer times)\b.*\bback\b|\b(put|bring|get)\b.*\bback the (prayer ?)?clock\b/.test(t) && (tv || s.ready)) return { do: 'open', app: 'clock' };
    if (!tv && !(s.ready && /^ (please )?(open|put on|play|watch|start) netflix( please)? $/.test(t))) return null;
    if (/\btv (show|series|guide)s?\b/.test(t)) return null;
    if (/\b(leave|keep)\b.*\btv\b.*\balone\b|\b(dont|do not|stop)\b.*\b(clock|keep|keeping)\b/.test(t)) return { do: 'keep', on: false };
    if (/\bkeep\b.*\b(clock|prayer)\b/.test(t)) return { do: 'keep', on: true };
    if (/^ (is|are) .*\b(on|off)\b|\bwhats on\b|\bwhat is on\b/.test(t)) return { do: 'state' };
    if (/\b(open|put|play|watch|start|show|go|switch|turn|launch)\b/.test(t) && (r = /\b(you ?tube|netflix|clock|prayer ?clock|prayer times)\b/.exec(t))) return { do: 'open', app: /tube/.test(r[1]) ? 'youtube' : r[1] === 'netflix' ? 'netflix' : 'clock' };
    r = /\b(\d+)\b/.exec(t); var n = r ? Math.min(30, +r[1]) : /\b(lot|way|much)\b/.test(t) ? 10 : /\b(little|bit)\b/.test(t) ? 2 : 4;
    if (/\b(un)?mute\b/.test(t)) return { do: 'key', key: 'MUTE', say: /\bunmute\b/.test(t) ? 'The TV sound is back.' : 'The TV is muted.' };
    if (/\b(volume|turn|sound|make|louder|quieter|lower|raise)\b/.test(t)) {
      if (/\bvolume\b.*\bto \d|\bvolume (at )?\d/.test(t)) return { no: 'I can only turn the TV up or down, not to an exact number. Try: TV volume up 5.' };
      if (/\b(up|louder|raise|higher)\b/.test(t)) return { do: 'key', key: 'VOLUP', n: n, say: 'The TV is louder.' }; if (/\b(down|quieter|lower|softer)\b/.test(t)) return { do: 'key', key: 'VOLDOWN', n: n, say: 'The TV is quieter.' };
    }
    if (/\bpause\b|\bstop\b/.test(t)) return { do: 'key', key: 'PAUSE', say: 'Paused.' }; if (/\b(resume|unpause|continue|play)\b/.test(t)) return { do: 'key', key: 'PLAY', say: 'Playing.' };
    if (/\bgo back\b|\bback on\b/.test(t)) return { do: 'key', key: 'RETURN', say: 'Back.' }; if (/\bhome\b/.test(t)) return { do: 'key', key: 'HOME', say: 'The TV home screen.' };
    if (/\b(turn|switch|shut|power|put)\b.*\boff\b|\btv off\b|\bshut down\b/.test(t)) return { do: 'off', say: 'The TV is off.' }; if (/\b(turn|switch|power|put)\b.*\bon\b|\btv on $|\bwake\b/.test(t)) return { do: 'on', say: 'The TV is on.' };
    return null;
  }
  return { start: function (e) { env = e; }, rows: rows, state: state, done: done, found: function (id, L) { var f = wait[id]; delete wait[id]; if (f) f(L); }, ask: ask, meant: meant, get: function () { return s; }, none: MSG.none, title: function (k) { return NAME[k]; } };
})();
