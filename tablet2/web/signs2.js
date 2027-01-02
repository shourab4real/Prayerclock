/* Hand signs on Tablet 2 for the music on Tablet 1. The app finds them and sends them there; this shows what they do. */
var Signs2 = (function () {
  var $ = function (i) { return document.getElementById(i); }, on = true, no = '', up = false, v = null, playing = true, t = 0, s = null, g = 0, looks = '', saw = 0, bad = '', home = null;
  var PIC = { play: '<path class="k" d="M8 5l11 7-11 7z"/>', pause: '<path class="k" d="M7 5h3.500v14H7zM13.500 5H17v14h-3.500z"/>', next: '<path class="k" d="M5 5l10 7-10 7z"/><path d="M18 5v14"/>', back: '<path class="k" d="M19 5L9 12l10 7z"/><path d="M6 5v14"/>' };
  try { on = localStorage.getItem('hands') !== '0'; home = JSON.parse(localStorage.getItem('finger') || 'null'); } catch (e) {}
  function show(h, ms) { var n = $('mring'); n.innerHTML = h; n.hidden = false; clearTimeout(t); t = setTimeout(function () { n.hidden = true; }, ms); }
  function dial() { var c = 2 * Math.PI * 44; return '<svg viewBox="0 0 100 100"><circle cx="50" cy="50" r="44"/><circle class="a" cx="50" cy="50" r="44" stroke-dasharray="' + (c * (s || 0)).toFixed(1) + ' ' + c.toFixed(1) + '" transform="rotate(-90 50 50)"/></svg><b>' + (s === null ? '' : Math.round(s * 100)) + '</b>'; }
  /* glides to where the volume is */
  function glide() { if (!up || s === null) s = v; if (g || s === v) return; g = setInterval(function () { s = Math.abs(v - s) < .004 || !up ? v : s + (v - s) * .4; if (up) show(dial(), 60000); if (s === v) { clearInterval(g); g = 0; } }, 40); }
  function gone() { up = false; $('mring').hidden = true; }
  function tell(ask) { PAD.send({ act: 'hands', on: on, ask: !!ask, home: home, teach: step === 'look' }); }
  /* --- teaching it the owner's finger, from where he will use it --- */
  var step = '', left = 0, tick = 0, trail = [], part = 0, beeps = null;
  function beep(f, ms, at) { try { beeps = beeps || new (window.AudioContext || webkitAudioContext)(); var o = beeps.createOscillator(), g = beeps.createGain(), t = beeps.currentTime + (at || 0); o.frequency.value = f; g.gain.setValueAtTime(.0001, t); g.gain.exponentialRampToValueAtTime(.18, t + .02); g.gain.exponentialRampToValueAtTime(.0001, t + ms / 1000); o.connect(g); g.connect(beeps.destination); o.start(t); o.stop(t + ms / 1000 + .05); } catch (e) {} }
  function write(h, p, go) { $('lsay').firstChild.textContent = h; $('lsay').children[1].textContent = p; $('lgo').hidden = !go; $('lgo').textContent = go || ''; }
  function fill(n) { part = n; $('lring').querySelector('.a').style.strokeDashoffset = 578 * (1 - n); }
  function wipe() { trail = []; $('ltrail').setAttribute('d', ''); $('ldot').setAttribute('cx', -999); }
  function learn() {
    if (!up) gone(); step = 'go'; left = 15; fill(0); wipe(); $('lring').className = ''; $('learn').hidden = false; $('lno').textContent = 'Cancel'; write('Go to your bed', 'Lie the way you always do. After the beep, hold one finger up and draw circles until the ring is full.', 'Start now'); $('lnum').textContent = left; beep(1, 10);
    clearInterval(tick); tick = setInterval(function () { left--; if (step === 'go') { $('lnum').textContent = left; if (left <= 0) watch(); } else if (step === 'look' && left <= 0) lose(); }, 1000);
  }
  function watch() { step = 'look'; left = 120; $('lnum').textContent = ''; write('One finger up, and circle', 'About one circle a second.'); beep(880, 250); tell(true); }
  function lose() { step = 'lost'; clearInterval(tick); wipe(); tell(false); write(no || 'I could not see it', no ? 'It needs the camera for this.' : 'Turn on a light or turn the tablet a little toward your bed. Then try again.', 'Try again'); beep(300, 400); }
  function close() { var was = step; step = ''; clearInterval(tick); $('learn').hidden = true; if (was === 'look') tell(false); }
  function taught(m) {
    if (m.e === 'learned') { home = m.home; try { localStorage.setItem('finger', JSON.stringify(home)); } catch (e) {} step = 'done'; clearInterval(tick); wipe(); fill(1); $('lring').className = 'ok'; write('It knows your finger', 'Play music and try it from your bed.'); $('lno').textContent = 'Done'; beep(660, 180); beep(880, 180, .18); beep(1320, 350, .36); setTimeout(function () { if (step === 'done') close(); }, 8000); return; }
    if (step !== 'look') return;
    if (m.at === 'lost') { wipe(); write('Hold it up again', 'I lost it for a moment. Keep circling.'); return; }
    if (m.at === 'shape') { fill(0); write('Only one finger', 'Close the other fingers and keep circling.'); return; }
    if (Math.floor(m.n * 5) > Math.floor(part * 5)) beep(700 + 120 * Math.floor(m.n * 5), 120);
    if (m.n > .02) write(m.n < .6 ? 'I see it. Keep circling' : 'Almost there', 'About one circle a second.'); fill(m.n);
    var x = 100 + Math.max(-70, Math.min(70, m.x * 60)), y = 100 + Math.max(-70, Math.min(70, m.y * 60)); trail.push(x.toFixed(1) + ' ' + y.toFixed(1)); if (trail.length > 24) trail.shift();
    $('ltrail').setAttribute('d', 'M' + trail.join('L')); $('ldot').setAttribute('cx', x); $('ldot').setAttribute('cy', y);
  }
  return {
    is: function (m) { if (typeof m.v === 'number') v = m.v; glide(); playing = m.p !== false; if (!m.on) gone(); else if (up) show(dial(), 60000); },
    saw: function (m) {
      if (m.e === 'lesson' || m.e === 'learned') return taught(m);
      if (m.e === 'pace' && m.every) looks = ', ' + (1000 / m.every).toFixed(0) + ' looks a second';
      if (m.e === 'no') { no = /NotAllowed/.test(m.why) ? 'Camera not allowed' : 'No camera'; if (step === 'look') lose(); return; } if (m.e === 'bad') { bad = m.why || 'error'; return; } if (m.e === 'on') { no = bad = ''; return; } if (m.e === 'armed') { saw++; bad = ''; return; }
      if (m.e === 'ring') { up = m.on; show(dial(), up ? 60000 : 700); }
      else if (m.e === 'palm') show('<i><svg viewBox="0 0 24 24">' + (playing ? PIC.pause : PIC.play) + '</svg></i>', 1100);
      else if (m.e === 'swipe') show('<i><svg viewBox="0 0 24 24">' + PIC[m.right ? 'next' : 'back'] + '</svg></i>', 1100);
    },
    gone: gone, start: function () { $('lno').onclick = close; $('lgo').onclick = function () { if (step === 'go') watch(); else learn(); }; tell(false); },
    back: function () { if (!step) return false; close(); return true; },
    more: function () { var L = [['Teach it my finger', home ? 'Learned. Do it again' : 'From your bed', learn]]; if (home) L.push(['My finger', 'Forget it', function () { home = null; try { localStorage.removeItem('finger'); } catch (e) {} tell(false); }]); return L; },
    row: function () { return ['Volume by finger', !on ? 'Off' : no || (bad ? 'Problem: ' + bad.slice(0, 60) : 'On' + looks + (saw ? ', finger seen ' + saw + (saw > 1 ? ' times' : ' time') : '')), function () { on = !on || !!no; no = ''; try { localStorage.setItem('hands', on ? '1' : '0'); } catch (e) {} if (!on) gone(); tell(on); }]; }
  };
})();
