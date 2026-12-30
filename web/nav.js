/* Back and Home, always in the corner. Back closes what is open, then goes to the page before; Home goes to the big clock. */
var Nav = (function () {
  var $ = function (i) { return document.getElementById(i); }, B = document.body, been = [], going = false;
  /* closes the top thing that is open; false when only a page is showing */
  function shut() {
    var has = function (c) { return B.classList.contains(c); };
    if (has('talk')) Voice.close();
    else if (!$('lock').hidden) $('kc').click();
    else if (!$('ask').hidden) $('keep').click();
    else if (!$('agent').hidden) $('agent').querySelector('.done').click();
    else if (!$('brainset').hidden) $('brainset').querySelector('.done').click();
    else if (!$('eyeset').hidden) $('eyeset').querySelector('.done').click();
    else if (!$('carset').hidden) $('carset').querySelector('.done').click();
    else if (!$('camset').hidden) $('camset').querySelector('.done').click();
    else if (!$('login').hidden) $('login').querySelector('.done').click();
    else if (!$('settings').hidden) $('settings').querySelector('.done').click();
    else if (has('editing')) $('edone').click();
    else if (has('musicing')) Music.close();
    else if (has('caring')) Cars.close();
    else if (has('alarming')) $('aldone').click();
    else if (has('athaning')) $('atdone').click();
    else if (has('timing')) $('tdone').click();
    else if (has('cc')) Watch.panel(false);
    else if (has('apps')) Faces.close();
    else return false;
    return true;
  }
  function back() {
    if (shut()) return;
    been.pop(); var p = been.pop() || 'clock'; Faces.to(p);
  }
  function home() { for (var i = 0; i < 8 && shut(); i++) { } been = []; Faces.to('clock'); }
  function bar() { $('nav').className = [].some.call(document.querySelectorAll('.sheet'), function (n) { return !n.hidden; }) ? 'bar' : ''; }
  [].forEach.call(document.querySelectorAll('.sheet'), function (n) { new MutationObserver(bar).observe(n, { attributes: true, attributeFilter: ['hidden'] }); });
  $('nback').onclick = back; $('nhome').onclick = home;
  return { back: back, home: home, seen: function (f) { if (been[been.length - 1] !== f) been.push(f); if (been.length > 30) been.shift(); } };
})();
