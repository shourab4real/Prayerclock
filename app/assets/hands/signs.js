/* What a hand means, from its 21 points seen over time. x grows to the owner's right, as he sees it; all lengths are in picture heights.
   One thing counts: a finger that goes in a circle turns the volume. Nothing has to be held still first and no angle is asked for; the circle itself says that it is meant.
   From afar every look trembles a little. So single steps are not trusted: the steady turning that fits best to the last second and a half is looked for, together with a slow drift of the arm. */
function Signs(tell) {
  /* one very clean circle is enough, or two shaky ones: the more turns were seen, the less each has to fit. When it is on, a little less will do */
  var SURE = { a: .978, k: .03, low: .8, round: .5, finger: .45, turns: .75, less: 0, lround: .1, lturns: .2, one: 1200, two: 2800 };
  var shown = false, seen = 0, alive = 0, moved = 0, beat = 0, since = 0, stir = 0, last = 0, dir = 0, other = 0, good = 0, way = [], ai = 0, down = false;
  function d(a, b) { return Math.hypot(a.x - b.x, a.y - b.y); }
  function off(t) { way = []; good = 0; if (shown) { shown = false; tell({ e: 'ring', on: false }); } }
  /* what the owner taught (lesson.js): a hand like the one he showed counts at any angle. It never makes another finger count less */
  var me = null;
  /* the net learned from hands that stand up; a tilted one is stood up before it is shown to it */
  function stood(h) { var w = h[0], a = Math.atan2(h[9].x - w.x, w.y - h[9].y); if (Math.abs(a) < .25 || Math.abs(a) > 1.75) return 0; var c = Math.cos(-a), s = Math.sin(-a); return pointing(h.map(function (p) { var x = p.x - w.x, y = p.y - w.y; return { x: x * c - y * s, y: x * s + y * c }; })); }
  function score(h) {
    var p = Math.max(pointing(h), stood(h)); if (!me) return p;
    var v = posed(h), m = 9; me.v.forEach(function (k) { m = Math.min(m, apart(v, k)); }); return m < me.a * 1.5 ? Math.max(p, .95) : p;
  }
  /* how much it looked like a finger lately */
  function finger() { var s = 0; way.forEach(function (o) { s += o.f; }); return way.length ? s / way.length : 0; }
  return {
    learn: function (o) { me = o ? { a: o.a, v: o.v.map(function (k) { return k.map(function (n) { return n / 100; }); }) } : null; },
    /* it is on, or on the way: the eye stays with this hand */
    armed: function () { return shown || good > 0; },
    /* the hand that is seen now says nothing (it rests, or it is no hand at all): look elsewhere too */
    dull: function (t) { return !shown && (t - stir > 3000 || finger() < .3 && t - since > 700); },
    /* t: ms; h: the points, or null when no hand is seen */
    see: function (t, h) {
      if (!h) { if (t - seen > (shown ? 1500 : 900)) off(t); return; }
      var size = d(h[0], h[9]) || .01; if (t - seen > 1500) { way = []; since = stir = t; } seen = t;
      ai = score(h); down = h[8].y > h[0].y && h[5].y > h[0].y; // hangs down
      if (ai > .35 && !down) alive = t;
      /* the ring stays as long as the finger is up. In the middle of a circle it often looks smeared; an open, resting or hanging hand ends it after a moment */
      else if (shown && t - alive > (down ? 400 : 1300)) return off(t);
      if (down) { if (t - alive > 350) way = []; return; }
      if (way.length && t - way[way.length - 1].t < 30) return;
      /* from afar single points tremble, but all 21 together hardly do: the whole hand is the first thing to go by, and the outer finger for one who circles from the wrist */
      var X = 0, Y = 0; h.forEach(function (p) { X += p.x / 21; Y += p.y / 21; });
      way.push({ t: t, x: X, y: Y, u: (h[8].x + h[7].x + h[6].x + h[5].x) / 4, v: (h[8].y + h[7].y + h[6].y + h[5].y) / 4, f: ai, s: size });
      while (t - way[0].t > SURE.two) way.shift();
      go(t);
      if (shown && t - beat > 500) { beat = t; tell({ e: 'hold' }); }
      if (shown && t - moved > 7000) off(t); // nobody holds a finger up that long
    }
  };
  function go(t) {
    var n = way.length, dt = Math.min(400, t - last); last = t; if (n < 5) return;
    var sizes = way.map(function (o) { return o.s; }).sort(function (a, b) { return a - b; }), size = sizes[n >> 1], f = finger(), L = shown ? 1 : 0, r = null, ok = false;
    if (spread() > size * .3) stir = t;
    if (f > SURE.finger - .2 * L) [[SURE.one, 0], [SURE.two, 0], [SURE.one, 1], [SURE.two, 1]].some(function (c) {
      var P = way.filter(function (o) { return t - o.t <= c[0]; }); if (P.length < (L ? 6 : 7)) return false; if (c[1]) P = P.map(function (o) { return { t: o.t, x: o.u, y: o.v }; });
      r = turning(P, L ? SURE.turns - SURE.lturns : c[0] === SURE.two ? 1.15 : SURE.turns); /* an arm that gets tired drifts in a slow bow: slow ones have to go around more than once */ if (!r) return false;
      return ok = r.fit > Math.max(SURE.low, SURE.a - SURE.k * Math.max(0, r.turns - .8)) - L * SURE.less && r.round > SURE.round - L * SURE.lround && r.size > size * (c[1] ? .2 : .14) * (L ? .7 : 1) && r.end < 1;
    });
    if (typeof SEE === 'function') SEE(t, r, size, finger(), n);
    if (!ok) { good = 0; return; }
    good += dt; if (!shown) { shown = true; dir = r.dir; other = 0; alive = moved = t; tell({ e: 'ring', on: true }); return; }
    moved = t;
    /* it turns around only when the other way is seen for a moment, so it never goes up and down by itself */
    if (r.dir !== dir) { other += dt; if (other < 150) return; dir = r.dir; } other = 0;
    tell({ e: 'turn', by: Math.round(dir * r.w * dt / 1000 / (2 * Math.PI) * 1000) / 1000 });
  }
  function spread() { var a = 9, b = -9, c = 9, e = -9; way.forEach(function (o) { a = Math.min(a, o.x); b = Math.max(b, o.x); c = Math.min(c, o.y); e = Math.max(e, o.y); }); return Math.max(b - a, e - c); }
}
/* The steady turning that fits a way best: x and y each as a place, a drift, and a swing of the same speed. From the two swings comes how round it is and which way it goes.
   fit: how much of the movement it explains; end: how far off it is at the last looks, in radiuses, so that it ends when the finger stops */
function turning(P, turns) {
  var n = P.length, t0 = (P[0].t + P[n - 1].t) / 2, T = P.map(function (p) { return (p.t - t0) / 1000; }), span = T[n - 1] - T[0], gap = 0, best = null, i; if (span < .35) return null;
  for (i = 1; i < n; i++) gap += T[i] - T[i - 1]; gap /= n - 1;
  var base = solve(P, T, 0), lo = turns * 2 * Math.PI / span, hi = Math.min(15, 2.6 / gap); if (lo < 2.3) lo = 2.3;
  for (var w = lo; w <= hi; w *= 1.07) { var r = solve(P, T, w); if (r && (!best || r.err < best.err)) { best = r; best.w = w; } }
  if (!best) return null; var D = best.x[2] * best.y[3] - best.x[3] * best.y[2], E = best.x[2] * best.x[2] + best.x[3] * best.x[3] + best.y[2] * best.y[2] + best.y[3] * best.y[3];
  best.fit = 1 - best.err / Math.max(1, 2 * n - 9) / (base.err / (2 * n - 4) || 1e-9); best.round = 2 * Math.abs(D) / (E || 1e-9); best.turns = best.w * span / 2 / Math.PI; best.dir = D > 0 ? 1 : -1; best.size = Math.sqrt(E / 2);
  best.end = (best.off[n - 1] + best.off[n - 2]) / 2 / (best.size || 1e-9); return best;
}
function solve(P, T, w) {
  var k = w ? 4 : 2, n = P.length, A = [], i, j, m; for (i = 0; i < k; i++) { A.push([]); for (j = 0; j < k + 2; j++) A[i].push(0); }
  var B = T.map(function (t) { return w ? [1, t, Math.cos(w * t), Math.sin(w * t)] : [1, t]; });
  for (m = 0; m < n; m++) for (i = 0; i < k; i++) { for (j = 0; j < k; j++) A[i][j] += B[m][i] * B[m][j]; A[i][k] += B[m][i] * P[m].x; A[i][k + 1] += B[m][i] * P[m].y; }
  for (i = 0; i < k; i++) { var p = i; for (j = i + 1; j < k; j++) if (Math.abs(A[j][i]) > Math.abs(A[p][i])) p = j; var s = A[i]; A[i] = A[p]; A[p] = s; if (Math.abs(A[i][i]) < 1e-7) return null; for (j = 0; j < k; j++) if (j !== i) { var f = A[j][i] / A[i][i]; for (m = i; m < k + 2; m++) A[j][m] -= f * A[i][m]; } }
  var x = [], y = [], e = 0, off = []; for (i = 0; i < k; i++) { x.push(A[i][k] / A[i][i]); y.push(A[i][k + 1] / A[i][i]); }
  for (m = 0; m < n; m++) { var u = -P[m].x, v = -P[m].y; for (i = 0; i < k; i++) { u += B[m][i] * x[i]; v += B[m][i] * y[i]; } off.push(Math.hypot(u, v)); e += u * u + v * v; }
  return { x: x, y: y, err: e, off: off };
}
if (typeof module !== 'undefined') module.exports = Signs;
