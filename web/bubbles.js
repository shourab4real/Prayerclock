/* The switches as a round group in the middle of the screen: big in the centre, smaller toward the edge.
   Circles are made once and then only changed, and they are moved with transforms, so a tap or a drag answers at once. */
var Bubbles = (function () {
  var $ = function (i) { return document.getElementById(i); }, S = $('strip'), made = {}, order = [], first = [];
  try { first = JSON.parse(localStorage.getItem('bubbles')) || []; } catch (e) {}
  var I = {
    bulb: '<path d="M9 18h6M10 21h4M8.500 15c-1.700-1.300-2.700-3-2.700-5.200a6.200 6.200 0 0 1 12.400 0c0 2.200-1 3.900-2.700 5.200z"/>',
    fan: '<circle cx="12" cy="12" r="1.800"/><path d="M12 10.200c-2.600-2-2.600-6.700.4-7 3-.2 3.300 4 .8 7M13.600 13c3-1.300 7.100 1 5.900 3.800-1.200 2.700-5 .9-6.300-2.500M10.400 13c-.4 3.300-4.500 5.700-6.300 3.300-1.800-2.400 1.500-5 5.500-4.500"/>',
    shower: '<path d="M5 21V6a3 3 0 0 1 6 0v1M7 11a4 4 0 0 1 8 0zM8 14.500v1.500M11 14.500v3M14 14.500v1.500M9.500 19v1.500M12.800 19.500v1"/>',
    strip: '<path d="M3 8h18v8H3zM7 12h.01M12 12h.01M17 12h.01M7 4v1M12 3.500V5M17 4v1"/>',
    shelf: '<path d="M3 11h18M3 19h18M5 11V6h3v5M10 11V5h3v6M15 19v-4a2.500 2.500 0 0 1 5 0v4"/>',
    closet: '<path d="M5 21V3h14v18M12 3v18M10 12v1M14 12v1M3 21h18"/>',
    sound: '<rect x="6" y="3" width="12" height="18" rx="2"/><circle cx="12" cy="14.500" r="3.200"/><circle cx="12" cy="7" r="1.200"/>',
    tv: '<rect x="3" y="5" width="18" height="12" rx="2"/><path d="M8 21h8M12 17v4"/>',
    heat: '<path d="M12 21c-4 0-6.500-2.600-6.500-6 0-4.500 4.500-6 4.500-11 3 1.500 4.500 4 4.500 6.500 1-.5 1.500-1.500 1.500-2.500 1.700 1.800 2.500 4 2.500 7 0 3.400-2.500 6-6.500 6z"/>',
    plug: '<path d="M9 3v5M15 3v5M6 8h12v3a6 6 0 0 1-12 0zM12 17v4"/>',
    cam: '<rect x="3" y="7" width="12" height="10" rx="2.500"/><path d="M15 11l6-3v8l-6-3"/>',
    lock: '<rect x="5" y="10.500" width="14" height="10" rx="2.500"/><path d="M8 10.500V7.500a4 4 0 0 1 8 0v3M12 14.500v2"/>',
    garage: '<path d="M3 21V9l9-5 9 5v12M7 21v-9h10v9M7 15h10M7 18h10"/>',
    play: '<rect x="3" y="5.500" width="18" height="13" rx="4"/><path d="M10.500 9.500v5l4.200-2.500z"/>',
    time: '<circle cx="12" cy="13" r="8"/><path d="M12 9v4l2.500 2M9.500 2.500h5"/>',
    bell: '<path d="M6 16V11a6 6 0 0 1 12 0v5l1.500 2h-15zM10 20.500a2 2 0 0 0 4 0M12 3v2"/>',
    minaret: '<path d="M4 21h16M6 21v-7a6 6 0 0 1 10 0v7M11 9.500V7M18.500 21V8M17 8h3M18.500 8V4.500M9.500 21v-3.500a1.500 1.500 0 0 1 3 0V21"/>',
    quran: '<path d="M12 6.500C10 4.800 7 4.300 3.500 4.500v14c3.500-.2 6.500.3 8.500 2 2-1.700 5-2.200 8.500-2v-14C17 4.300 14 4.800 12 6.500zM12 6.500v14"/>',
    walk: '<circle cx="13" cy="4.500" r="1.800"/><path d="M12.500 8.500l-2 5.500 3.500 2.500 1 4.500M10.500 14l-1.500 3.500L6 20.500M12.500 8.500L9 10l-1 3M12.500 8.500l2.500 3 3 .8"/>',
    off: '<path d="M12 3v8M7 6.500a7.500 7.500 0 1 0 10 0"/>', add: '<path d="M12 5v14M5 12h14"/>'
  };
  function icon(d) {
    var n = d.add || d.name; if (d.add) return 'add'; if (d.icon) return d.icon; if (d.kind) return { cam: 'cam', garage: 'garage' }[d.kind] || 'lock';
    if (d.heat || /heat/i.test(n)) return 'heat'; if (/fan/i.test(n)) return 'fan'; if (/shower/i.test(n)) return 'shower'; if (/shelf/i.test(n)) return 'shelf'; if (/closet/i.test(n)) return 'closet';
    if (/\bled\b|strip/i.test(n)) return 'strip'; if (/sound|speaker|music/i.test(n)) return 'sound'; if (/\btv\b/i.test(n)) return 'tv'; return /light|lamp|bulb/i.test(n) ? 'bulb' : 'plug';
  }
  /* the places, ring by ring */
  var P = [[0, 0]];
  function places(n) {
    var D = [[1, 0], [0, 1], [-1, 1], [-1, 0], [0, -1], [1, -1]];
    for (var k = 1; P.length < n; k++) {
      if (P.length > 3 * k * (k + 1)) continue;
      var q = 0, r = -k; D.forEach(function (d) { for (var i = 0; i < k; i++) { P.push([q, r]); q += d[0]; r += d[1]; } });
    }
  }
  function rank(d) { var i = first.indexOf(d.key); return i >= 0 ? i - 1000 : d.add ? 900 : d.tail ? 800 : d.kind ? 500 : /^room light/i.test(d.name) ? -1 : icon(d) === 'bulb' || icon(d) === 'strip' ? 0 : icon(d) === 'fan' ? 1 : 2; }
  function put(n, c, v) { if (n[c] !== v) n[c] = v; }
  function draw(L) {
    places(L.length); var keep = {};
    L = L.map(function (d, i) { return [d, rank(d), i]; }).sort(function (a, b) { return a[1] - b[1] || a[2] - b[2]; }).map(function (x) { return x[0]; });
    order = L.map(function (d) {
      var m = made[d.key], ic = icon(d); keep[d.key] = 1;
      if (!m) {
        var n = document.createElement('div'); n.setAttribute('role', 'button'); n.setAttribute('data-k', d.key); n.innerHTML = '<svg viewBox="0 0 24 24"></svg><b></b><em></em>'; S.appendChild(n);
        m = made[d.key] = { n: n, svg: n.firstChild, b: n.childNodes[1], em: n.lastChild };
      }
      var word = d.add ? '' : d.off ? 'Offline' : d.kind || d.tail ? d.word || '' : d.on === null ? '…' : '', on = d.on && !d.off;
      if (m.ic !== ic) { m.ic = ic; m.svg.innerHTML = I[ic]; }
      put(m.b, 'textContent', d.add || d.name); put(m.em, 'textContent', word);
      put(m.n, 'className', 's o' + (on ? ' on' : '') + (d.off ? ' gone' : '') + (d.busy ? ' busy' : '') + (d.add ? ' add' : '') + (on && ic === 'fan' ? ' spin' : '') + ((d.add || d.name).length > 13 ? ' long' : ''));
      m.n.setAttribute('aria-label', (d.add || d.name) + (d.kind || d.add || d.tail ? '' : on ? ', on' : ', off') + (word ? ', ' + word : ''));
      return m;
    });
    for (var k in made) if (!keep[k]) { S.removeChild(made[k].n); delete made[k]; }
    lay();
  }
  var ox = 0, oy = 0, w = 0, h = 0, raf = 0, drag = null, moved = false, scale = 1, R = 1, maxX = 0, maxY = 0;
  function size(W, H) { w = W; h = H; lay(); }
  function lay() {
    if (!w || !order.length) return;
    var far = 0, n = order.length, k = 0; while (3 * k * (k + 1) + 1 < n) k++;
    k = Math.max(1, k); R = k * 184 + 62;
    /* fits everything when it can; never so small that a name cannot be read, then it is dragged */
    scale = Math.max(1.02, Math.min(1.75, w / (k * 368 + 176), (h - 20) / (k * 320 + 166)));
    var zx = (k * 184 + 90) * scale * .9 - w / 2, zy = (k * 160 + 90) * scale * .9 - h / 2; maxX = Math.max(60, zx + 90) / scale; maxY = Math.max(60, zy + 90) / scale;
    place();
  }
  function place() {
    for (var i = 0; i < order.length; i++) {
      var x = (P[i][0] + P[i][1] / 2) * 184 + ox, y = P[i][1] * 160 + oy, d = Math.min(Math.sqrt(x * x + y * y) / R, 1.6), s = Math.max(.3, 1.06 - .3 * d * d), f = 1 - .12 * d * d;
      order[i].n.style.transform = 'translate3d(' + (w / 2 + x * f * scale).toFixed(1) + 'px,' + (h / 2 + y * f * scale).toFixed(1) + 'px,0) scale(' + (s * scale).toFixed(3) + ')';
    }
  }
  function loop() {
    raf = 0; if (!drag) { ox *= .84; oy *= .84; if (Math.abs(ox) + Math.abs(oy) < .5) ox = oy = 0; }
    place(); if (!drag && (ox || oy)) go();
  }
  function go() { if (!raf) raf = requestAnimationFrame(loop); }
  S.addEventListener('pointerdown', function (e) { moved = false; if (!e.target.closest('.o')) return; drag = { id: e.pointerId, x: e.clientX, y: e.clientY, ox: ox, oy: oy }; });
  S.addEventListener('pointermove', function (e) {
    if (!drag || e.pointerId !== drag.id) return; var z = S.getBoundingClientRect().width / w * scale, dx = (e.clientX - drag.x) / z, dy = (e.clientY - drag.y) / z;
    if (!moved && Math.abs(e.clientX - drag.x) + Math.abs(e.clientY - drag.y) < 12) return;
    if (!moved) { moved = true; try { S.setPointerCapture(e.pointerId); } catch (x) {} }
    ox = Math.max(-maxX, Math.min(maxX, drag.ox + dx)); oy = Math.max(-maxY, Math.min(maxY, drag.oy + dy)); go();
  });
  ['pointerup', 'pointercancel'].forEach(function (t) { S.addEventListener(t, function () { if (drag) { drag = null; go(); } }); });
  /* the finger that dragged must not also press */
  S.addEventListener('click', function (e) { if (moved) { moved = false; e.stopImmediatePropagation(); } }, true);
  return { draw: draw, size: size, middle: function (d) { first = first.filter(function (k) { return k !== d.key; }); first.unshift(d.key); try { localStorage.setItem('bubbles', JSON.stringify(first)); } catch (e) {} } };
})();
