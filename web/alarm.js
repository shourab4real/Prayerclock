/* Alarms: a time, and the days it repeats. The app rings them (over YouTube and the cameras too) and wakes the clock for them. */
var Alarms = (function () {
  var $ = function (i) { return document.getElementById(i); }, B = document.body, L = [], ed = null, ringing = null, env = null, told = null;
  try { L = JSON.parse(localStorage.getItem('alarms')) || []; } catch (e) {}
  var D = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
  function two(n) { return (n < 10 ? '0' : '') + n; }
  function text(a) { return (a.h % 12 || 12) + ':' + two(a.m) + (a.h < 12 ? ' AM' : ' PM'); }
  function days(a) { var k = a.days.slice().sort().join(''); return !k ? 'Once' : k === '0123456' ? 'Every day' : k === '12345' ? 'Weekdays' : k === '06' ? 'Weekends' : a.days.slice().sort().map(function (d) { return D[d]; }).join(', '); }
  function keep() { try { localStorage.setItem('alarms', JSON.stringify(L)); } catch (e) {} plan(); if (env) env.draw(); }
  /* the first time it is due after a moment, or the last time before it */
  function when(a, from, back) {
    if (a.snooze && (back ? a.snooze <= from : a.snooze > from)) return a.snooze;
    for (var i = 0; i <= 7; i++) { var d = new Date(from); d.setDate(d.getDate() + (back ? -i : i)); d.setHours(a.h, a.m, 0, 0); if ((back ? +d <= from : +d > from) && (!a.days.length || a.days.indexOf(d.getDay()) >= 0)) return +d; }
    return 0;
  }
  function next() { var b = null, now = Date.now(); L.forEach(function (a) { if (!a.on) return; var t = when(a, now); if (t && (!b || t < b.at)) b = { at: t, a: a }; }); return b; }
  function plan() { var n = next(), t = n ? n.at : 0, a = window.Athan ? Athan.next() : 0; if (a && (!t || a < t)) t = a; if (t !== told) { told = t; PAD.send({ act: 'alarmAt', at: t }); } }
  function check() {
    if (ringing || window.Athan && Athan.calling()) return; var now = Date.now();
    L.some(function (a) {
      if (!a.on) return false; var t = when(a, now, true); if (!t || t <= (a.done || 0) || now - t > 600000) return false;
      ringing = a; a.done = now; a.snooze = 0; if (!a.days.length) a.on = false; keep(); told = null; plan(); Watch.up();
      PAD.send({ act: 'ring', time: text({ h: new Date(now).getHours(), m: new Date(now).getMinutes() }), label: 'Alarm' }); return true;
    });
  }
  function stopped(snooze) { var a = ringing; ringing = null; if (!a) return; if (snooze) { a.on = true; a.snooze = Date.now() + 600000; env.say('It will ring again in 10 minutes.'); } keep(); paint(); }
  function add(h, m, d) { var a = L.filter(function (x) { return x.h === h && x.m === m && x.days.slice().sort().join() === d.slice().sort().join(); })[0]; if (!a) L.push(a = { h: h, m: m, days: d }); a.on = true; a.snooze = 0; a.done = Date.now(); L.sort(function (x, y) { return x.h * 60 + x.m - y.h * 60 - y.m; }); keep(); return a; }
  function far(a) { var m = Math.max(1, Math.round((when(a, Date.now()) - Date.now()) / 60000)), h = Math.floor(m / 60), d = Math.floor(h / 24); function n(v, w) { return v ? v + ' ' + w + (v === 1 ? '' : 's') : ''; } return [n(d, 'day'), n(h % 24, 'hour'), d ? '' : n(m % 60, 'minute')].filter(Boolean).join(' and '); }
  function b(t, act, i, c) { return '<button data-a="' + act + '" data-i="' + (i === undefined ? '' : i) + '"' + (c ? ' class="' + c + '"' : '') + '>' + t + '</button>'; }
  function paint() {
    if (!B.classList.contains('alarming')) return;
    $('alh').textContent = ed ? (ed.i >= 0 ? 'Change alarm' : 'New alarm') : 'Alarms';
    $('albox').innerHTML = ed ? '<div class="alt"><div>' + b('+', 'h+') + '<b>' + (ed.h % 12 || 12) + '</b>' + b('–', 'h-') + '</div><i>:</i><div>' + b('+', 'm+') + '<b>' + two(ed.m) + '</b>' + b('–', 'm-') + '</div><div>' + b('AM', 'am', '', ed.h < 12 ? 'on' : '') + b('PM', 'pm', '', ed.h < 12 ? '' : 'on') + '</div></div><div class="ald">' + D.map(function (d, i) { return b(d, 'day', i, ed.days.indexOf(i) >= 0 ? 'on' : ''); }).join('') + '</div><p>' + (ed.days.length ? days(ed) : 'Rings once. Tap days to repeat it.') + '</p><div class="alr">' + b('Save', 'save', '', 'on') + (ed.i >= 0 ? b('Delete', 'del') : '') + '</div>'
      : (L.map(function (a, i) { return '<div class="al' + (a.on ? '' : ' no') + '"><div data-a="edit" data-i="' + i + '" role="button"><b>' + text(a) + '</b><span>' + days(a) + (a.on && a.snooze > Date.now() ? ' · snoozed' : '') + '</span></div>' + b(a.on ? 'On' : 'Off', 'flip', i, a.on ? 'on' : '') + '</div>'; }).join('') || '<p>No alarms yet.</p>') + '<div class="alr">' + b('Add alarm', 'new', '', 'on') + '</div>';
  }
  function open(v) { Faces.close(); Watch.panel(false); if (v && B.classList.contains('athaning')) Athan.open(false); ed = null; B.classList.toggle('alarming', v); paint(); }
  $('albox').onclick = function (e) {
    var n = e.target.closest('[data-a]'); if (!n) return; var k = n.getAttribute('data-a'), i = +n.getAttribute('data-i');
    if (k === 'new') ed = { i: -1, h: 6, m: 0, days: [] };
    else if (k === 'edit') ed = { i: i, h: L[i].h, m: L[i].m, days: L[i].days.slice() };
    else if (k === 'flip') { L[i].on = !L[i].on; L[i].snooze = 0; L[i].done = Date.now(); keep(); }
    else if (k === 'h+' || k === 'h-') ed.h = (ed.h + (k === 'h+' ? 1 : 23)) % 24;
    else if (k === 'm+' || k === 'm-') ed.m = k === 'm+' ? (Math.floor(ed.m / 5) * 5 + 5) % 60 : (Math.ceil(ed.m / 5) * 5 + 55) % 60;
    else if (k === 'am') ed.h %= 12; else if (k === 'pm') ed.h = ed.h % 12 + 12;
    else if (k === 'day') { var j = ed.days.indexOf(i); if (j < 0) ed.days.push(i); else ed.days.splice(j, 1); }
    else if (k === 'del') { L.splice(ed.i, 1); ed = null; keep(); }
    else if (k === 'save') { if (ed.i >= 0) L.splice(ed.i, 1); var a = add(ed.h, ed.m, ed.days); ed = null; env.say('Alarm set. It rings in ' + far(a) + '.'); }
    paint();
  };
  $('aldone').onclick = function () { if (ed) { ed = null; paint(); } else open(false); };
  return {
    start: function (e) { env = e; plan(); setInterval(check, 1000); check(); }, check: check, stopped: stopped, open: open, plan: plan, ringing: function () { return !!ringing; }, add: add, text: text, days: days, far: far,
    next: next, on: function () { return L.filter(function (a) { return a.on; }); }, off: function () { L = L.filter(function (a) { return a.days.length; }); L.forEach(function (a) { a.on = false; a.snooze = 0; }); keep(); paint(); }
  };
})();
