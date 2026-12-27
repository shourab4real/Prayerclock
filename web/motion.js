/* What the cameras saw while nobody looked: each camera and when, for a week. */
var Motion = (function () {
  var $ = function (i) { return document.getElementById(i); }, B = document.body, L = [], sure = 0;
  try { L = JSON.parse(localStorage.getItem('motion')) || []; } catch (e) {}
  function keep() { try { localStorage.setItem('motion', JSON.stringify(L)); } catch (e) {} }
  var D = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
  function text(t) { var d = new Date(t), m = d.getMinutes(); return (d.getHours() % 12 || 12) + ':' + (m < 10 ? '0' : '') + m + (d.getHours() < 12 ? ' AM' : ' PM'); }
  function day(t) { var a = new Date(), b = new Date(t); a.setHours(0, 0, 0, 0); b.setHours(0, 0, 0, 0); var n = Math.round((a - b) / 864e5); return n < 1 ? 'Today' : n === 1 ? 'Yesterday' : D[b.getDay()]; }
  function esc(t) { return String(t).replace(/[&<>"]/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; }); }
  /* newest first; the same camera again within two minutes is the same visit */
  function add(name) {
    var now = Date.now(), x = L.filter(function (e) { return e.n === name; })[0];
    if (x && now - x.e < 120000 && now >= x.e) x.e = now; else L.unshift({ n: name, t: now, e: now });
    L = L.filter(function (e) { return now - e.t < 7 * 864e5; }).slice(0, 300); keep(); paint();
  }
  function paint() {
    if (!B.classList.contains('motioning')) return; var last = '';
    $('mobox').innerHTML = L.map(function (e) { var d = day(e.t), h = d === last ? '' : '<h2>' + d + '</h2>'; last = d; return h + '<div class="al mo"><b>' + text(e.t) + '</b><span>' + esc(e.n) + (e.e - e.t > 60000 ? ' · until ' + text(e.e) : '') + '</span></div>'; }).join('') || '<p>Nothing yet. When a camera sees something move, it is listed here.</p>';
    if (L.length) $('mobox').innerHTML += '<div class="alr"><button id="moclear">' + (sure ? 'Tap again to clear' : 'Clear the list') + '</button></div>';
  }
  function open(v) { Faces.close(); Watch.panel(false); if (v) { Alarms.open(false); Athan.open(false); } sure = 0; B.classList.toggle('motioning', v); paint(); if (v) $('motion').scrollTop = 0; }
  $('mobox').onclick = function (e) { if (e.target.id !== 'moclear') return; if (!sure) sure = 1; else { L = []; sure = 0; keep(); } paint(); };
  $('modone').onclick = function () { open(false); };
  return { add: add, open: open, last: function () { return L[0]; }, text: text, day: day, today: function () { return L.filter(function (e) { return day(e.t) === 'Today'; }); } };
})();
