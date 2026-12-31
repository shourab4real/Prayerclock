/* Tablet 2 listens: for the name of Tablet 1, which then answers there, and for its own, which it answers here. */
var Ears = (function () {
  var $ = function (i) { return document.getElementById(i); }, B = document.body, env = null, st = PAD.ears || {}, state = st.link || 'none', me = { name: '', voice: 'Puck' }, teach = null, on = false, who = '', you = '', it = '', gone, log = [], logAt = 0, sure = 0;
  try { var o = JSON.parse(localStorage.getItem('ears')); if (o) for (var k in o) me[k] = o[k]; } catch (e) {}
  var VOICES = [['Puck', 'upbeat'], ['Aoede', 'easygoing'], ['Kore', 'firm'], ['Charon', 'calm and deep'], ['Leda', 'young'], ['Fenrir', 'lively'], ['Orus', 'steady'], ['Zephyr', 'bright'], ['Sulafat', 'warm'], ['Achird', 'friendly']];
  var READ = ['I have to wake up early tomorrow, so do not stay up too late.', 'Hey, how was your day today? Mine was pretty good.', 'I am going to the store to get some milk and bread.'];
  function keep() { try { localStorage.setItem('ears', JSON.stringify(me)); } catch (e) {} }
  function send(d, m) { m = m || {}; m.act = 'ears'; m.do = d; PAD.send(m); }
  function name() { return me.name || 'Tablet 2'; }
  function show(q, a) { on = true; $('ears').hidden = false; $('eq').textContent = q; $('ea').textContent = a; $('ea').className = a.length > 80 ? 'long' : ''; }
  function note() { if (you) log.push('Person: "' + you.slice(0, 200) + '"'); if (it) log.push('You: "' + it.slice(0, 300) + '"'); log = log.slice(-10); logAt = Date.now(); you = it = ''; }
  function hide() { note(); on = false; clearTimeout(gone); $('ears').hidden = true; $('ears').className = ''; }
  function close() { if (!on) return; send('end'); hide(); }
  function draw() { show(you.trim() ? '“' + you.trim() + '”' : '', it || (who === 'wait' ? '…' : who === 'it' || you.trim() ? '' : name() + ' is listening…')); $('ears').className = who === 'wait' ? 'wait' : who === 'it' ? 'it' : ''; }
  function woke() { you = it = who = ''; send('wake'); draw(); clearTimeout(gone); gone = setTimeout(close, 300000); }
  function ask(id) { send('setup', { id: id, name: name(), voice: me.voice, said: Date.now() - logAt < 300000 && log.length ? 'A moment ago you two said: ' + log.slice(-8).join(' ') : '' }); }
  function live(e, d) {
    if (!on) return; d = d || {}; send('wake'); if (e === 'you') you = d.t; else if (e === 'say') it = d.t; else if (e === 'turn') { if (d.who === 'talk') note(); who = d.who; }
    else if (e === 'end') return hide(); else if (e === 'fail') return fail(d.why || 'net'); draw();
  }
  function fail(why) { if (!on) return; show('', why === 'one' ? 'Tablet 1 is not answering. Is PrayerClock open there?' : why === 'busy' || /quota|exhaust/i.test(why) ? 'The free talk time is used up. Try again in a while.' : why === 'off' ? 'I cannot listen right now.' : 'I cannot reach the internet right now.'); clearTimeout(gone); gone = setTimeout(hide, 4000); }
  /* --- being introduced to Tablet 1 --- */
  function two(s, code) {
    state = s; var d = $('pair'); if (d) d.remove(); if (s === 'failed') env.say(code === 'tap' ? 'I found Tablet 1. Now open Settings on it and tap Tablet 2. I keep trying.' : 'I cannot find Tablet 1 on this Wi-Fi yet. Is PrayerClock open on it? I keep trying.');
    if (s === 'code') {
      d = document.createElement('div'); d.id = 'pair'; d.innerHTML = '<h1>Does Tablet 1 show the same number?</h1><b>' + String(code).replace(/[^0-9 ]/g, '') + '</b><div><button>Yes, the same</button><button>No</button></div>'; B.appendChild(d); var b = d.querySelectorAll('button');
      b[0].onclick = function () { send('same', { yes: true }); d.innerHTML = '<h1>Now tap Yes on Tablet 1 too.</h1>'; }; b[1].onclick = function () { send('same', { yes: false }); d.remove(); };
    } if (s === 'here' && was !== 'here') env.say('Connected to Tablet 1.'); was = s; env.look();
  }
  var was = state;
  /* --- its name and how the owner says it --- */
  function sheet(t, h, rest) { var d = $('teach'); if (!d) { d = document.createElement('div'); d.id = 'teach'; B.appendChild(d); } d.innerHTML = '<h1></h1><p></p>' + (rest || '') + '<div><button class="no">Cancel</button></div>'; d.firstChild.textContent = t; d.children[1].textContent = h; d.querySelector('.no').onclick = function () { if (teach) send('teach', { step: '' }); teach = null; d.remove(); }; return d; }
  function rename() {
    var d = sheet('A name for this tablet', 'Choose one that sounds different from Tablet 1’s name. Two or three syllables work best.', '<input id="ename" maxlength="20" autocomplete="off" autocorrect="off" spellcheck="false"><div><button class="ok">Next</button></div>'); $('ename').value = me.name;
    d.querySelector('.ok').onclick = function () { var n = $('ename').value.replace(/[^A-Za-zÀ-ɏ' -]/g, '').trim(); if (n.length < 2) return; $('ename').blur(); if (n !== me.name) { me.name = n; keep(); send('newName'); st.taught = false; } env.look(); begin(); };
  }
  function begin() { if (!me.name) return rename(); teach = { n: 0, no: 0 }; ask3(); send('teach', { step: 'name' }); }
  function ask3(why) {
    var s = teach.n >= 5; sheet(s ? 'Now read this: “' + READ[teach.n - 5] + '”' : 'Say “Wake up ' + name() + '”' + (teach.n ? ' again' : ''),
      (why ? why === 'loud' ? 'Something else is talking or playing. Turn it off for a minute, then say it again. ' : why === 'odd' ? 'That sounded different from before. Say it once more. ' : why === 'soft' ? 'That was too soft next to the other sounds here. Come closer' + (teach.no > 1 ? ', or turn the fan off for a minute' : '') + '. ' : 'I only got a part of it. Say it once more. ' : teach.n === 2 ? 'Good. Now step back a few steps. ' : teach.n === 3 || teach.n === 4 ? 'Good. Now from across the room, in your normal voice. ' : teach.n ? 'Good. ' : 'Wait for the count to change before saying it again. ') + (s ? teach.n - 4 + ' of 3' : teach.n + ' of 5'));
  }
  function got(ok, talk, why) {
    if (!teach || talk !== teach.n >= 5) return; if (!ok) { teach.no++; return ask3(why || 'short'); } teach.no = 0;
    if (++teach.n === 5) send('teach', { step: 'talk' }); if (teach.n < 8) return ask3(); sheet('Learning your voice…', 'This can take up to a minute.').querySelector('.no').remove(); send('teach', { step: 'learn' });
  }
  function learned(ok) { if (!teach) return; if (!ok) { begin(); return; } teach = null; st.taught = true; var d = $('teach'); if (d) d.remove(); env.say('Got it. Say “Wake up ' + name() + '” any time.'); env.look(); }
  function rows(esc) {
    var R = [], v = VOICES.filter(function (x) { return x[0] === me.voice; })[0] || VOICES[0];
    R.push(['Tablet 1', { none: 'Tap to connect', failed: 'Trying…', open: 'Tap to connect', code: 'Check the number', away: 'Looking for it. Tap to connect again', here: 'Connected' }[state] || 'Tap to connect', function () {
      if (state === 'here') { if (Date.now() - sure > 6000) { sure = Date.now(); return env.say('Tap again to disconnect from Tablet 1.'); } sure = 0; return send('forget'); } env.say('Looking for Tablet 1…'); send('meet'); }]);
    R.push(['This tablet’s own name', me.name ? esc(me.name) : 'Choose one', rename]); if (me.name) R.push(['Teach it your voice', st.taught ? 'Done. Tap to do it again' : 'Not done yet', begin], ['Its voice', v[0] + ' <small>' + v[1] + '</small>', function () { me.voice = VOICES[(VOICES.indexOf(v) + 1) % VOICES.length][0]; keep(); if (state === 'here') send('sample', { text: 'Say: Hi, it is ' + name() + '. How do I sound?' }); }]);
    if (me.name || state === 'here') R.push(['How easily it wakes', ['Careful', 'Normal', 'Easy'][st.easy === undefined ? 1 : st.easy], function () { send('easy', { n: ((st.easy === undefined ? 1 : st.easy) + 1) % 3 }); }]);
    R.push(['Listening', st.on === false ? 'Off, the microphone is closed' : st.mic ? 'On' : 'Tap to allow the microphone', function () { if (st.on !== false && !st.mic) return send('tap'); st.on = st.on === false; send('on', { on: st.on }); }]); return R;
  }
  /* its picture, and its name and picture from the owner's phone */
  var pic = ''; try { pic = localStorage.getItem('earpic') || ''; } catch (e) {} if (!/^data:image\/(webp|jpeg|png);base64,[A-Za-z0-9+\/=]+$/.test(pic)) pic = '';
  function face() { var o = $('ears').querySelector('.o'); o.style.background = pic ? 'center/cover url(' + pic + ')' : ''; o.firstChild.style.display = pic ? 'none' : ''; }
  function set(n, p) {
    if (p != null && (p === '' || /^data:image\/(webp|jpeg|png);base64,[A-Za-z0-9+\/=]+$/.test(p))) { pic = p; try { localStorage.setItem('earpic', p); } catch (e) {} face(); }
    if (n == null) return 'Saved.'; n = String(n).replace(/[^A-Za-zÀ-ɏ' -]/g, '').trim().slice(0, 20); if (n.length < 2) return 'Use a name with at least 2 letters.'; if (n === me.name) return 'Saved.';
    me.name = n; keep(); send('newName'); st.taught = false; env.look(); return 'Saved. Now teach it how you say “Wake up ' + n + '”.';
  }
  face();
  return { who: function () { return { name: me.name, pic: pic, taught: !!st.taught }; }, set: set, learn: function () { if (me.name) begin(); }, start: function (e) { env = e; $('ears').onclick = close; }, rows: rows, is: function (s) { st = s; state = s.link || state; if (env) env.look(); }, two: two, woke: woke, ask: ask, live: live, fail: fail, got: got, learned: learned, may: function (ok, teaching) { st.mic = ok; if (!ok && teaching) { teach = null; var d = $('teach'); if (d) d.remove(); env.say('It needs the microphone to hear you.'); } env.look(); }, back: function () { var d = $('teach'); if (d) { var n = d.querySelector('.no'); if (n) n.click(); return true; } if (on) { close(); return true; } return false; } };
})();
