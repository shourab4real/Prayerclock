/* The switches as a round group in the middle of the screen: big in the centre, smaller toward the edge.
   Circles are made once and then only changed, and they are moved with transforms, so a tap or a drag answers at once. */
var Bubbles = (function () {
  var $ = function (i) { return document.getElementById(i); }, S = $('strip'), made = {}, order = [], first = [];
  try { first = JSON.parse(localStorage.getItem('bubbles')) || []; } catch (e) {}
  var I = {
    note: '<path d="M9 18V6l11-2v12"/><circle cx="6.500" cy="18" r="2.500"/><circle cx="17.500" cy="16" r="2.500"/>',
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
    car: '<path d="M3 16v-3.200c0-.8.500-1.400 1.300-1.600L7 10.500l2.600-3.200c.4-.5 1-.8 1.700-.8h4c.8 0 1.500.4 1.900 1l1.900 3 1 .3c.7.2 1.100.8 1.100 1.500V16h-2M9.500 16h5M3 16h1.500"/><circle cx="7" cy="16.500" r="2.300"/><circle cx="17" cy="16.500" r="2.300"/>',
    garage: '<path d="M3 21V9l9-5 9 5v12M7 21v-9h10v9M7 15h10M7 18h10"/>',
    play: '<rect x="3" y="5.500" width="18" height="13" rx="4"/><path d="M10.500 9.500v5l4.200-2.500z"/>',
    time: '<circle cx="12" cy="13" r="8"/><path d="M12 9v4l2.500 2M9.500 2.500h5"/>',
    bell: '<path d="M6 16V11a6 6 0 0 1 12 0v5l1.500 2h-15zM10 20.500a2 2 0 0 0 4 0M12 3v2"/>',
    minaret: '<path d="M4 21h16M6 21v-7a6 6 0 0 1 10 0v7M11 9.500V7M18.500 21V8M17 8h3M18.500 8V4.500M9.500 21v-3.500a1.500 1.500 0 0 1 3 0V21"/>',
    quran: '<path d="M12 6.500C10 4.800 7 4.300 3.500 4.500v14c3.500-.2 6.500.3 8.500 2 2-1.700 5-2.200 8.500-2v-14C17 4.300 14 4.800 12 6.500zM12 6.500v14"/>',
    off: '<path d="M12 3v8M7 6.500a7.500 7.500 0 1 0 10 0"/>', add: '<path d="M12 5v14M5 12h14"/>'
  };
  function icon(d) {
    var n = d.add || d.name; if (d.add) return 'add'; if (d.icon) return d.icon; if (d.kind) return { cam: 'cam', garage: 'garage' }[d.kind] || 'lock';
    if (d.heat || /heat/i.test(n)) return 'heat'; if (/fan/i.test(n)) return 'fan'; if (/shower/i.test(n)) return 'shower'; if (/shelf/i.test(n)) return 'shelf'; if (/closet/i.test(n)) return 'closet';
    if (/\bled\b|strip/i.test(n)) return 'strip'; if (/sound|speaker|music/i.test(n)) return 'sound'; if (/\btv\b/i.test(n)) return 'tv'; return /light|lamp|bulb/i.test(n) ? 'bulb' : 'plug';
  }
  /* the places: a honeycomb around the middle, as wide or as tall as the screen allows, so the circles can be bigger */
  var P = [[0, 0]], T = null;
  function shape(n, a, o) {
    var L = []; for (var r = -9; r <= 9; r++) for (var q = -14; q <= 14; q++) L.push([(q + (r & 1) / 2) * 184 + o[0], r * 160 + o[1]]);
    L = L.map(function (p, i) { return [p, p[0] * p[0] / (a * a) + p[1] * p[1], i]; }).sort(function (x, y) { return x[1] - y[1] || x[2] - y[2]; }).slice(0, n).map(function (x) { return x[0]; });
    /* back to the middle, and the middle one first */
    var b = [0, 1].map(function (k) { var v = L.map(function (p) { return p[k]; }), hi = Math.max.apply(null, v), lo = Math.min.apply(null, v); return [(hi + lo) / 2, (hi - lo) / 2]; });
    L = L.map(function (p) { return [p[0] - b[0][0], p[1] - b[1][0]]; }).sort(function (x, y) { return x[0] * x[0] + x[1] * x[1] * 1.3 - y[0] * y[0] - y[1] * y[1] * 1.3; });
    var t = { P: L, x: b[0][1], y: b[1][1], ex: b[0][1] + 60, ey: b[1][1] + 60 }, off = 0; L.forEach(function (p) { off += p[0]; }); t.even = Math.abs(off / n) / 184;
    for (t.z = 1.66; t.z > 1.02 && !clear(t); t.z -= .03);
    return t;
  }
  /* where circle i goes, and how big, before any dragging */
  function spot(t, p, z, dx, dy) { var x = p[0] + dx, y = p[1] + dy, d = Math.min(Math.sqrt(x * x / (t.ex * t.ex) + y * y / (t.ey * t.ey)), 1.6), f = 1 - .08 * d * d; return [w / 2 + x * f * z, h / 2 + y * f * z, Math.max(.3, 1.06 - .17 * d * d) * z]; }
  /* inside the screen, and clear of the time and of the buttons in the corners */
  function clear(t) {
    return t.P.every(function (p) {
      var c = spot(t, p, t.z, 0, 0), r = 82 * c[2] + 12;
      function hits(x0, y0, x1, y1) { var a = Math.max(x0, Math.min(x1, c[0])) - c[0], b = Math.max(y0, Math.min(y1, c[1])) - c[1]; return a * a + b * b < r * r; }
      return c[0] - r > 6 && c[0] + r < w - 6 && c[1] - r > 0 && c[1] + r < h && !hits(0, 0, 420, 215) && !hits(0, h - 90, 410, h) && !hits(w - 190, 0, w, 60);
    });
  }
  function rank(d) { var i = first.indexOf(d.key); return i >= 0 ? i - 1000 : d.add ? 900 : d.tail ? 800 : d.kind ? 500 : /^room light/i.test(d.name) ? -1 : icon(d) === 'bulb' || icon(d) === 'strip' ? 0 : icon(d) === 'fan' ? 1 : 2; }
  function put(n, c, v) { if (n[c] !== v) n[c] = v; }
  function draw(L) {
    var keep = {};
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
  var ox = 0, oy = 0, w = 0, h = 0, raf = 0, drag = null, moved = false, scale = 1, maxX = 0, maxY = 0;
  function size(W, H) { w = W; h = H; lay(); }
  var laid = '';
  function lay() {
    if (!w || !order.length) return;
    var now = order.length + ' ' + w + ' ' + h; if (now === laid) return place(); laid = now;
    var best = null; [1, 1.2, .85, 1.45, .7, 1.75].forEach(function (a) { [[0, 0], [92, 0], [0, 80], [92, 80]].forEach(function (o) { var t = shape(order.length, a, o); t.v = t.z - t.even * .25; if (!best || t.v > best.v + .015) best = t; }); });
    P = best.P;
    /* fits everything when it can; never so small that a name cannot be read, then it is dragged */
    scale = Math.max(1.02, best.z); T = best;
    maxX = Math.max(60, (best.x + 82) * scale - w / 2 + 90) / scale; maxY = Math.max(60, (best.y + 82) * scale - h / 2 + 90) / scale;
    place();
  }
  function place() {
    for (var i = 0; i < order.length; i++) {
      var c = spot(T, P[i], scale, ox, oy); order[i].n.style.transform = 'translate3d(' + c[0].toFixed(1) + 'px,' + c[1].toFixed(1) + 'px,0) scale(' + c[2].toFixed(3) + ')';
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
