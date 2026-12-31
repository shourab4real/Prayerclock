/* Hand signs on Tablet 2 for the music on Tablet 1. The app finds them and sends them there; this shows what they do. */
var Signs2 = (function () {
  var $ = function (i) { return document.getElementById(i); }, on = true, no = '', up = false, v = null, playing = true, t = 0, s = null, g = 0, looks = '', saw = 0, bad = '';
  var PIC = { play: '<path class="k" d="M8 5l11 7-11 7z"/>', pause: '<path class="k" d="M7 5h3.500v14H7zM13.500 5H17v14h-3.500z"/>', next: '<path class="k" d="M5 5l10 7-10 7z"/><path d="M18 5v14"/>', back: '<path class="k" d="M19 5L9 12l10 7z"/><path d="M6 5v14"/>' };
  try { on = localStorage.getItem('hands') !== '0'; } catch (e) {}
  function show(h, ms) { var n = $('mring'); n.innerHTML = h; n.hidden = false; clearTimeout(t); t = setTimeout(function () { n.hidden = true; }, ms); }
  function dial() { var c = 2 * Math.PI * 44; return '<svg viewBox="0 0 100 100"><circle cx="50" cy="50" r="44"/><circle class="a" cx="50" cy="50" r="44" stroke-dasharray="' + (c * (s || 0)).toFixed(1) + ' ' + c.toFixed(1) + '" transform="rotate(-90 50 50)"/></svg><b>' + (s === null ? '' : Math.round(s * 100)) + '</b>'; }
  /* glides to where the volume is */
  function glide() { if (!up || s === null) s = v; if (g || s === v) return; g = setInterval(function () { s = Math.abs(v - s) < .004 || !up ? v : s + (v - s) * .4; if (up) show(dial(), 60000); if (s === v) { clearInterval(g); g = 0; } }, 40); }
  function gone() { up = false; $('mring').hidden = true; }
  function tell(ask) { PAD.send({ act: 'hands', on: on, ask: !!ask }); }
  return {
    is: function (m) { if (typeof m.v === 'number') v = m.v; glide(); playing = m.p !== false; if (!m.on) gone(); else if (up) show(dial(), 60000); },
    saw: function (m) {
      if (m.e === 'pace' && m.every) looks = ', ' + (1000 / m.every).toFixed(0) + ' looks a second';
      if (m.e === 'no') { no = /NotAllowed/.test(m.why) ? 'Camera not allowed' : 'No camera'; return; } if (m.e === 'bad') { bad = m.why || 'error'; return; } if (m.e === 'on') { no = bad = ''; return; } if (m.e === 'armed') { saw++; bad = ''; return; }
      if (m.e === 'ring') { up = m.on; show(dial(), up ? 60000 : 700); }
      else if (m.e === 'palm') show('<i><svg viewBox="0 0 24 24">' + (playing ? PIC.pause : PIC.play) + '</svg></i>', 1100);
      else if (m.e === 'swipe') show('<i><svg viewBox="0 0 24 24">' + PIC[m.right ? 'next' : 'back'] + '</svg></i>', 1100);
    },
    gone: gone, start: function () { tell(false); },
    row: function () { return ['Volume by finger', !on ? 'Off' : no || (bad ? 'Problem: ' + bad.slice(0, 60) : 'On' + looks + (saw ? ', finger seen ' + saw + (saw > 1 ? ' times' : ' time') : '')), function () { on = !on || !!no; no = ''; try { localStorage.setItem('hands', on ? '1' : '0'); } catch (e) {} if (!on) gone(); tell(on); }]; }
  };
})();
