/* The owner's two cars: their screen, their sign-in, and what may be asked of them. The talking to them is in Cars.java.
   Lock and stop work at once, start asks first, and unlock works only with the tablet's PIN, which the app itself checks. */
var Cars = (function () {
  var $ = function (i) { return document.getElementById(i); }, B = document.body, env = null, S = PAD.cars || {}, sure = '', sureAt = 0, tick;
  var N = { gm: 'Corvette', dodge: 'Charger' }, IDS = ['gm', 'dodge'], RUN = 15 * 60000;
  try { var o = JSON.parse(localStorage.getItem('cars')); if (o) IDS.forEach(function (c) { if (o[c]) N[c] = String(o[c]).slice(0, 20); }); } catch (e) {}
  function keep() { try { localStorage.setItem('cars', JSON.stringify(N)); } catch (e) {} }
  function s(c) { return S[c] || {}; }
  function esc(t) { return String(t).replace(/[&<>"]/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; }); }
  function at(t) { var d = new Date(t); return (d.getHours() % 12 || 12) + ':' + ('0' + d.getMinutes()).slice(-2) + (d.getHours() < 12 ? ' AM' : ' PM'); }
  function when(t) { return (new Date(t).toDateString() === new Date().toDateString() ? '' : new Date(t).toLocaleDateString('en-US', { month: 'short', day: 'numeric' }) + ', ') + at(t); }
  /* Chevrolet does not say how the car is, so only a fresh order is taken as true; the engine stops by itself after a while */
  function running(c) { var x = s(c); return !!x.run && (c === 'dodge' || Date.now() - x.runAt < RUN); }
  function locked(c) { var x = s(c); return x.lock === 'locked' && (c === 'dodge' || Date.now() - x.lockAt < 600000); }
  function open_(c) { var x = s(c); return x.lock === 'unlocked' && (c === 'dodge' || Date.now() - x.lockAt < 600000); }
  var NOW = { lock: 'Locking…', unlock: 'Unlocking…', start: 'Starting…', stop: 'Stopping…' };
  function words(c) {
    var x = s(c); if (!x.in) return ['Not connected yet', '']; if (x.ended) return ['Signed out', 'Sign in again to use it'];
    if (x.busy) return [NOW[x.busy], 'Waiting for the car'];
    var a = locked(c) ? 'Locked' : open_(c) ? 'Unlocked' : x.lock ? 'Last ' + x.lock + ' ' + when(x.lockAt) : 'Connected';
    return [a, running(c) ? 'Started ' + at(x.runAt) : c === 'dodge' && x.runAt ? 'Engine off' : ''];
  }
  var I = { lock: '<rect x="5" y="10.500" width="14" height="10" rx="2.500"/><path d="M8 10.500V7.500a4 4 0 0 1 8 0v3M12 14.500v2"/>', unlock: '<rect x="5" y="10.500" width="14" height="10" rx="2.500"/><path d="M8 10.500V7a4 4 0 0 1 7.600-1.700M12 14.500v2"/>', start: '<path d="M12 3v8M7 6.500a7.500 7.500 0 1 0 10 0"/>', stop: '<path d="M12 3v8M7 6.500a7.500 7.500 0 1 0 10 0"/>' };
  function paint() {
    if (env && !$('settings').hidden) env.look(); if (!B.classList.contains('caring')) return;
    $('carbox').innerHTML = IDS.map(function (c) {
      var x = s(c), w = words(c), run = running(c) ? 'stop' : 'start', bs = !x.in || x.ended ? '<button data-c="' + c + '" data-a="in">Sign in</button>' : ['lock', 'unlock', run].map(function (a) {
        var on = a === 'lock' ? locked(c) : a === 'unlock' ? open_(c) : a === 'stop', ask = a === 'start' && sure === c && Date.now() - sureAt < 6000;
        return '<div role="button" class="o' + (on ? ' on' : '') + (x.busy === a ? ' busy' : '') + '" data-c="' + c + '" data-a="' + a + '"><svg viewBox="0 0 24 24">' + I[a] + '</svg><b>' + (ask ? 'Tap again' : a.replace(/^./, function (l) { return l.toUpperCase(); })) + '</b></div>';
      }).join('');
      return '<div class="car"><div class="cn"><b>' + esc(N[c]) + '</b><span>' + w[0] + '</span><i>' + w[1] + '</i></div><div class="cb2">' + bs + '</div></div>';
    }).join('');
  }
  function show(on) { B.classList.toggle('caring', on); clearInterval(tick); if (on) { paint(); look(); tick = setInterval(function () { paint(); look(); }, 60000); } }
  function look() { if (s('dodge').in && !document.hidden) PAD.send({ act: 'car', do: 'look' }); }
  $('cardone').onclick = function () { show(false); };
  $('carbox').onclick = function (e) {
    var n = e.target.closest('[data-a]'); if (!n) return; var c = n.getAttribute('data-c'), a = n.getAttribute('data-a');
    if (a === 'in') return setup(); if (s(c).busy) return env.say('The ' + N[c] + ' is still busy with the last one.');
    if (a === 'unlock') return unlock([c]);
    if (a === 'start' && !(sure === c && Date.now() - sureAt < 6000)) { sure = c; sureAt = Date.now(); setTimeout(paint, 6100); return paint(); }
    sure = ''; go(c, a);
  };
  function go(c, a) { PAD.send({ act: 'car', car: c, do: a }); }
  function unlock(L) {
    if (!PAD.code) { env.say('First choose a PIN. Unlocking a car always asks for it.'); return Lock.make(false); }
    Watch.up(); Lock.ask(function () {}, 'PIN to unlock the ' + L.map(function (c) { return N[c]; }).join(' and '), L.join(','));
  }
  /* --- what became of it: always said out loud and shown --- */
  function result(c, a, how, why) {
    var n = 'The ' + N[c], unsure = { lock: 'it is locked', unlock: 'it is unlocked', start: 'it started', stop: 'it stopped' }[a], did = { lock: 'lock', unlock: 'unlock', start: 'start', stop: 'stop' }[a], maker = c === 'gm' ? 'Chevrolet' : 'Dodge';
    switch (how) {
      case 'ok': return n + { lock: ' is locked.', unlock: ' is unlocked.', start: ' is running.', stop: ' is off.' }[a];
      case 'late': return 'I sent it, but the ' + N[c] + ' did not answer. I am not sure ' + unsure + ', so please check the car.';
      case 'sent': return maker + ' took the request, but cannot tell me how it went. Please check that ' + { lock: 'the ' + N[c] + ' is locked', unlock: 'the ' + N[c] + ' is unlocked', start: 'the ' + N[c] + ' started', stop: 'the ' + N[c] + ' stopped' }[a] + '.';
      case 'net': return 'I could not reach ' + maker + ', so the ' + N[c] + ' did not ' + did + '. Check the internet.';
      case 'down': return maker + ' had a problem just now. I am not sure ' + unsure + ', so please check the car.';
      case 'no': return n + ' did not ' + did + '.' + (why ? ' It said: ' + why.replace(/\.$/, '') + '.' : a === 'start' ? ' Check that the doors, the hood and the trunk are closed.' : a === 'lock' ? ' Check that every door is closed.' : '');
      case 'ended': return maker + ' signed this tablet out. Open Cars and sign in again.';
      case 'pin': return 'Dodge did not accept the car’s PIN. Open Cars and type it again.';
      case 'plan': return maker + ' did not allow that. Check that your plan includes it.';
      case 'cannot': return n + ' cannot do that from an app.';
      case 'busy': return n + ' is still busy with the last one.';
      case 'in': return n + ' is not connected yet. Open Cars to sign in.';
      default: return 'Something went wrong with the ' + N[c] + '. Please check the car.';
    }
  }
  function done(c, a, how, why) { Voice.tell(result(c, a, how, why)); }
  /* --- what was meant, or null when no car was. "t" is made plain by the assistant --- */
  function which(t) {
    if (/\b(both|all) (of )?(the |my )?cars\b|\b(the|my) cars\b/.test(t)) return IDS.slice();
    var f = t.replace(/ /g, ''), L = IDS.filter(function (c) { var n = N[c].toLowerCase().replace(/[^a-z0-9 ]/g, '').trim(); return n && t.indexOf(' ' + n + ' ') >= 0 || (c === 'gm' ? /\b(corvettes?|core ?vet(te)?s?|vettes?|vet|chevy|chevrolet)\b/ : /\b(chargers?|dodge)\b/).test(t); });
    if (L.length) return L; if (/\b(the|my|a) car\b/.test(t)) { L = IDS.filter(function (c) { return s(c).in; }); return L.length === 1 ? L : 'ask'; } return null;
  }
  function meant(t) {
    t = t.replace(/\bun lock/g, 'unlock'); if (/\b(dont|do not|never|cant|wont)\b/.test(t)) return null; var L = which(t), a = null; if (!L) return null;
    if (/^ (is|are|did|was|whats|what|check)\b/.test(t) && /\b(lock|locked|unlocked|on|off|running|started|status|open)\b/.test(t)) a = 'state';
    else if (/\bunlock\b|\bopen\b.*\bdoors?\b/.test(t)) a = 'unlock'; else if (/\block\b/.test(t)) a = 'lock';
    else if (/\b(stop|shut|kill|cancel)\b|\b(turn|switch)\b.*\boff\b/.test(t)) a = 'stop';
    else if (/\b(start|crank|warm up|fire up|warm)\b|\b(turn|switch)\b.*\bon\b/.test(t)) a = 'start';
    if (!a || L === 'ask' && !IDS.some(function (c) { return s(c).in; })) return null; return { do: a, cars: L, sure: /^ confirm start\b/.test(t), plain: !/\b(turn|switch)\b/.test(t) };
  }
  function tells(L) { return L.map(function (c) { var w = words(c); return 'The ' + N[c] + (/^(Locked|Unlocked|Connected|Not|Signed)/.test(w[0]) ? ' is ' : ': ') + w[0].toLowerCase() + (w[1] ? ', ' + w[1].replace(/^./, function (l) { return l.toLowerCase(); }) : '') + '.'; }).join(' '); }
  function names(L) { return L.map(function (c) { return N[c]; }).join(' and the '); }
  /* --- signing in --- */
  function setup() { if (PAD.pinned && PAD.code) return Lock.ask(setup_); setup_(); }
  function setup_() { $('kn0').value = N.gm; $('kn1').value = N.dodge; $('kpass').value = $('kpin').value = $('kwhy').textContent = $('kgwhy').textContent = ''; hide(true); buttons(); $('carset').hidden = false; }
  function buttons() { IDS.forEach(function (c) { var x = s(c), n = c === 'gm' ? 'Chevrolet' : 'Dodge'; $(c === 'gm' ? 'kgm' : 'kdodge').textContent = x.in ? 'Sign in again' : 'Sign in to ' + n; $(c === 'gm' ? 'kgout' : 'kdout').hidden = !x.in; }); $('kgsaid').textContent = s('gm').said ? 'Chevrolet’s last answer: ' + s('gm').said : ''; }
  function hide(on) { $('kpass').type = $('kpin').type = on ? 'password' : 'text'; $('kshow').textContent = on ? 'Show what I type' : 'Hide what I type'; }
  function blur() { ['kn0', 'kn1', 'kmail', 'kpass', 'kpin'].forEach(function (i) { $(i).blur(); }); }
  function name_() { ['gm', 'dodge'].forEach(function (c, i) { var v = $('kn' + i).value.replace(/[^A-Za-z0-9' -]/g, '').trim(); if (v.length > 1) N[c] = v.slice(0, 20); }); keep(); }
  function first() { if (PAD.code) return true; env.say('First choose a PIN for this tablet. Unlocking a car always asks for it.'); Lock.make(false); return false; }
  $('kshow').onclick = function () { hide($('kpass').type !== 'password'); };
  $('kgm').onclick = function () { blur(); name_(); if (!first()) return; $('kgwhy').textContent = 'Sign in on Chevrolet’s own page.'; PAD.send({ act: 'car', do: 'gm' }); };
  $('carform').onsubmit = function (e) {
    e.preventDefault(); var m = $('kmail').value.trim(), p = $('kpass').value, n = $('kpin').value.trim(); blur(); name_();
    if (!m || !p || !/^\d{4,8}$/.test(n)) { $('kwhy').textContent = 'Type the email, the password and the PIN from the Dodge app.'; return; } if (!first()) return;
    hide(true); PAD.send({ act: 'car', do: 'dodge', mail: m, pass: p, pin: n });
  };
  function out(c) { if (sure !== 'out' + c || Date.now() - sureAt > 6000) { sure = 'out' + c; sureAt = Date.now(); return env.say('Tap again to take the ' + N[c] + ' off this tablet.'); } sure = ''; PAD.send({ act: 'car', do: 'out', car: c }); }
  $('kgout').onclick = function () { out('gm'); }; $('kdout').onclick = function () { out('dodge'); };
  $('carset').querySelector('.done').onclick = function () { blur(); name_(); $('kpass').value = $('kpin').value = ''; $('carset').hidden = true; env.closed(); paint(); };
  function step(c, k, m) {
    var w = $(c === 'gm' ? 'kgwhy' : 'kwhy'); w.textContent = k === 'ok' ? 'Connected. Try “lock the ' + N[c] + '” while you can see the car.' : m; if (k === 'ok' && c === 'dodge') $('kpass').value = $('kpin').value = '';
    if (k !== 'wait' && $('carset').hidden) env.say(w.textContent);
  }
  return { start: function (e) { env = e; }, open: function () { show(true); }, close: function () { show(false); }, state: function (n) { S = n; if (!$('carset').hidden) buttons(); paint(); }, done: done, step: step, go: go, unlock: unlock, meant: meant, tells: tells, names: names, setup: setup, result: result,
    ready: function (c) { return !!s(c).in && !s(c).ended; }, busy: function (c) { return s(c).busy; }, any: function () { return IDS.some(function (c) { return s(c).in; }); }, all: function () { return IDS.map(function (c) { return N[c]; }); }, hints: function () { return IDS.some(function (c) { return s(c).in; }) ? [N.gm, N.dodge] : []; },
    row: function () { var L = IDS.filter(function (c) { return s(c).in; }); return ['Cars', L.length ? esc(L.map(function (c) { return N[c]; }).join(' and ')) : 'Set up', setup]; } };
})();
