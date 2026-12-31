/* The owner shows his finger once, from where he will use it. This keeps what is special about it: where in the picture he is, how big his hand looks from there,
   what it looks like, and how round his circle looks from the side. Only numbers are kept, no picture. */
function posed(h) { var w = h[0], s = Math.hypot(h[9].x - w.x, h[9].y - w.y) + 1e-6, v = []; h.forEach(function (p) { v.push((p.x - w.x) / s, (p.y - w.y) / s); }); return v; }
function apart(a, b) { var e = 0; for (var i = 0; i < 42; i++) e += (a[i] - b[i]) * (a[i] - b[i]); return Math.sqrt(e / 21); }
/* the way of the finger, straightened: a circle seen from the side is flat, this makes it round again */
function round(P) {
  var n = P.length, x = 0, y = 0, a = 0, b = 0, c = 0; P.forEach(function (p) { x += p.x / n; y += p.y / n; }); P.forEach(function (p) { a += (p.x - x) * (p.x - x) / n; b += (p.x - x) * (p.y - y) / n; c += (p.y - y) * (p.y - y) / n; });
  var t = (a + c) / 2, r = Math.hypot((a - c) / 2, b), big = Math.sqrt(t + r), low = Math.sqrt(Math.max(0, t - r)), f = Math.atan2(2 * b, a - c) / 2, q = low / (big || 1), k = 1 / Math.max(q, .2), C = Math.cos(f), S = Math.sin(f);
  return { x: x, y: y, big: big, flat: q, m: [C * C + k * S * S, C * S * (1 - k), C * S * (1 - k), S * S + k * C * C] };
}
function Lesson(tell) {
  var way = [], all = [], ang = null, sum = 0, seen = 0, told = 0, hint = 0, NEED = 5, live = 0, sum0 = 0, way1 = 0, back = 0;
  function mid(L) { L = L.slice().sort(function (a, b) { return a - b; }); return L[L.length >> 1]; }
  return {
    busy: function (t) { return t - live < 2500; },
    /* t: ms; h: the points as the owner sees them, in picture heights; c: where the hand is in the picture and how big, in parts of its width, height and height */
    see: function (t, h, c) {
      if (!h) { if (seen && t - seen > 1500) { way = []; ang = null; if (t - told > 700) { told = t; tell({ e: 'lesson', at: 'lost', n: Math.abs(sum) / 2 / Math.PI }); } } return null; }
      var ai = pointing(h), tip = h[8], size = Math.hypot(h[0].x - h[9].x, h[0].y - h[9].y);
      if (way.length && Math.hypot(tip.x - way[way.length - 1].x, tip.y - way[way.length - 1].y) > size * 4 && t - seen < 400) return null; // another hand, or none
      if (!seen || t - seen > 1500) live = t; if (Math.abs(sum - sum0) > 1.5) { sum0 = sum; live = t; }
      seen = t; way.push({ t: t, x: tip.x, y: tip.y }); while (t - way[0].t > 2200) way.shift();
      var r = round(way), dx = tip.x - r.x, dy = tip.y - r.y, going = false;
      if (way.length > 5 && r.big > size * .16 && r.flat > .2) {
        var a = Math.atan2(r.m[2] * dx + r.m[3] * dy, r.m[0] * dx + r.m[1] * dy); if (ang !== null) { var q = a - ang; while (q > Math.PI) q -= 2 * Math.PI; while (q < -Math.PI) q += 2 * Math.PI; if (Math.abs(q) < 2.6) { going = true; if (q * way1 >= 0) { way1 = way1 || (q > 0 ? 1 : -1); sum += Math.max(0, Math.abs(q) - back); back = Math.max(0, back - Math.abs(q)); } else if ((back += Math.abs(q)) > 2) { way1 = -way1; sum += back; back = 0; } } } /* either way around counts */ ang = a;
      } else ang = null;
      all.push({ v: posed(h), s: size, tip: tip, c: c, ai: ai, go: going }); if (all.length > 900) all.shift();
      var n = Math.abs(sum) / 2 / Math.PI; if (t - told > 60) { told = t; tell({ e: 'lesson', at: 'seen', n: Math.min(n, NEED) / NEED, x: Math.round((tip.x - r.x) / size * 100) / 100, y: Math.round((tip.y - r.y) / size * 100) / 100 }); }
      if (n < NEED) return null;
      var L = all.filter(function (o) { return o.go; }), x = mid(L.map(function (o) { return o.c.x; })), y = mid(L.map(function (o) { return o.c.y; })), z = mid(L.map(function (o) { return o.c.z; }));
      L = L.filter(function (o) { return Math.abs(o.c.x - x) < z * 3 && Math.abs(o.c.y - y) < z * 4 && o.c.z > z * .5 && o.c.z < z * 2; });
      if (L.length < 25) return null;
      if (mid(L.map(function (o) { return o.ai; })) < .25) { sum = sum0 = 0; all = []; if (t - hint > 3000) { hint = t; tell({ e: 'lesson', at: 'shape' }); } return null; } // more than one finger is up
      L = L.filter(function (o) { return o.ai > .15; });
      /* some two dozen looks that differ the most stand for all of them; the others say how near one has to come */
      var K = [L[0]]; while (K.length < Math.min(24, L.length)) { var best = null, far = -1; L.forEach(function (o) { var m = 9; K.forEach(function (k) { m = Math.min(m, apart(o.v, k.v)); }); if (m > far && m < .6) { far = m; best = o; } }); if (!best || far < .02) break; K.push(best); }
      var N = L.map(function (o) { var m = 9; L.forEach(function (k) { if (k !== o && k.c !== o.c && Math.abs(L.indexOf(k) - L.indexOf(o)) > 3) m = Math.min(m, apart(o.v, k.v)); }); return m; }).sort(function (p, q) { return p - q; }), near = N[N.length * .95 | 0];
      var w = []; all.forEach(function (o) { if (o.go) w.push(o.tip); }); var R = lately(w), xs = L.map(function (o) { return o.c.x; }).sort(function (p, q) { return p - q; }), ys = L.map(function (o) { return o.c.y; }).sort(function (p, q) { return p - q; }), at = function (A, f) { return A[Math.min(A.length - 1, A.length * f | 0)]; };
      return { x: +((at(xs, .05) + at(xs, .95)) / 2).toFixed(4), y: +((at(ys, .05) + at(ys, .95)) / 2).toFixed(4), rx: +((at(xs, .95) - at(xs, .05)) / 2).toFixed(4), ry: +((at(ys, .95) - at(ys, .05)) / 2).toFixed(4), z: +z.toFixed(4), s: +mid(L.map(function (o) { return o.s; })).toFixed(4),
        flat: +R.flat.toFixed(2), m: (R.flat > .8 ? [1, 0, 0, 1] : R.m).map(function (v) { return +v.toFixed(3); }), a: +Math.max(.1, Math.min(.3, near * 1.4)).toFixed(3), v: K.map(function (o) { return o.v.map(function (n) { return Math.round(n * 100); }); }) };
    }
  };
  /* the usual flatness, over pieces of the way */
  function lately(w) { var L = [], k = Math.max(8, w.length / 5 | 0); for (var i = 0; i + k <= w.length; i += k >> 1) L.push(round(w.slice(i, i + k))); L.sort(function (a, b) { return a.flat - b.flat; }); return L[L.length >> 1]; }
}
if (typeof module !== 'undefined') module.exports = { Lesson: Lesson, posed: posed, apart: apart, round: round };
