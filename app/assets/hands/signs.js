/* What the movement in front of the camera means. One thing counts: somebody draws circles in the air. That turns the volume for as long as he goes on, the way he goes around.
   orbit.js says where something goes around, the judge how sure it is that this is a circle drawn on purpose. Its word is added up from look to look: a clean circle has enough after about one turn, a shaky one
   a little later, everyday movement does not get there. From then on the turning itself is followed, picture by picture, so the volume goes as far as the finger went and stops when it stops. */
function Signs(O, judge, tell) {
  var SPANS = [600, 850, 1200, 1800, 2700], SET = { look: 90, keep: .8, doubt: 1, sure: 8, again: 1.5, home: .7, gift: .5, fit: .8, most: .6, stay: 3, hold: 1, turned: 1.5, back: 2.5, reach: 1.2, quiet: 1500, near: 9000 };
  var next = 0, last = -1e4, E = [0, 0], on = false, at = null, from = 0, moved = 0, way = 0, owed = 0, kept = 0, was = null, home = null, lesson = null, W = O.W, H = O.H;
  function places(t) { return O.places(2, .18).map(function (p) { p.way = O.path(p, 2800); p.F = SPANS.map(function (T) { return O.turning(p.way, t, T, .5) || 0; }); return p; }); }
  function near(p, o, k) { return Math.hypot(p.x - o.x, p.y - o.y) < k * Math.max(p.r, o.r); }
  function best(L, d) { for (var i = 0; i < L.length; i++) if (L[i].q * d > 0) return L[i]; return null; }
  function off(t) { if (!on) return; on = false; E = [0, 0]; was = { x: at.x, y: at.y, r: at.r, t: t }; at = null; if (!lesson) tell({ e: 'ring', on: false }); }
  /* as the owner sees it: the camera looks at him, so left and right are swapped, and with them the way around */
  function turn(by) { if (lesson) lesson.sum += Math.abs(by); else tell({ e: 'turn', by: Math.round(-by * 1000) / 1000 }); }
  function begin(t, L, d) {
    at = best(L, d); if (!at) return; on = true; from = moved = t; way = d; owed = 0; if (!lesson) { tell({ e: 'armed' }); tell({ e: 'ring', on: true }); }
    /* a part of what he has drawn already counts, so that it answers right away */
    var r = at.F.filter(function (x) { return x && x.dir === d; })[0]; if (r) turn(d * Math.min(SET.gift, r.turns));
  }
  function go(t, L) {
    /* the same hand in this look: the strongest place around the last one. For a moment there may be none; then the last place is looked at again */
    var c = null, s; L.forEach(function (p) { if (Math.hypot(p.x - at.x, p.y - at.y) < SET.reach * Math.max(at.r, 30) && (!c || p.s > c.s)) c = p; }); if (c) at = c; else at.way = O.path(at, 1600);
    s = steps(at.way, t, from); from = t; if (s && s.speed > .35) {
      /* only what goes around counts, and only as long as the judge still sees a circle. What the arm does before and after one is kept back for a moment: if it turns out to be a part of the next circle it
         counts after all, otherwise never. Somebody who circles often turns around in the middle: the other way needs a little less proof */
      var r = c && (at.F[0] || at.F[1] || at.F[2]), ok = r && r.fit > SET.fit && r.end < 1 && r.round > .2 && E[r.dir > 0 ? 0 : 1] > (r.dir === way ? SET.stay : SET.turned); if (!owed) kept = t; owed += s.by;
      if (ok && owed * r.dir > 0) { way = r.dir; var by = way * Math.min(SET.most, Math.abs(owed)); owed = 0; if (Math.abs(by) > .002) { turn(by); moved = t; } } else if (t - kept > 700) owed = 0;
      if (lesson) show(t, s);
    }
    if (t - moved > SET.quiet) off(t);
  }
  function show(t, s) {
    var o = lesson, n = Math.round(Math.min(1, o.sum / 5) * 1000) / 1000, a = s.ang - way * Math.PI / 2, mid = function (L, f) { L = L.slice().sort(function (p, q) { return p - q; }); return L[Math.min(L.length - 1, L.length * f | 0)]; }, half = function (L) { return (mid(L, .95) - mid(L, .05)) / 2; }, r4 = function (v) { return Math.round(v * 1e4) / 1e4; };
    o.seen = t; o.x.push(at.x); o.y.push(at.y); o.r.push(at.r); o.flat.push(s.flat); if (t - o.told > 60) { o.told = t; tell({ e: 'lesson', at: 'seen', n: n, x: Math.round(-Math.cos(a) * 100) / 100, y: Math.round(Math.sin(a) * 100) / 100 }); }
    if (n < 1 || o.x.length < 20) return; var h = { x: r4(mid(o.x, .5) / W), y: r4(mid(o.y, .5) / H), rx: r4(Math.max(.02, half(o.x) / W)), ry: r4(Math.max(.02, half(o.y) / H)), z: r4(mid(o.r, .5) / H), flat: r4(mid(o.flat, .5)), v: 2 };
    off(t); lesson = null; S.learn(h); tell({ e: 'learned', home: h });
  }
  var S = {
    set: SET, spy: null, on: function () { return on; },
    /* the owner's place, taught once: a circle there needs less proof */
    learn: function (o) { home = o && o.rx ? { x: o.x * W, y: o.y * H, r: Math.max(o.rx * W, o.ry * H, (o.z || .08) * H) } : null; },
    /* teaching: he draws circles from where he will use it, until it has seen five turns */
    teach: function (yes) { off(last); lesson = yes ? { sum: 0, x: [], y: [], r: [], flat: [], told: 0, seen: 0 } : null; E = [0, 0]; was = null; },
    /* after every picture; t: ms */
    see: function (t) {
      if (t < next) return; var dt = Math.min(300, t - last) / 100, L = places(t), st = O.stat(), k; last = t; next = t + SET.look - 15;
      for (k = 0; k < 2; k++) {
        var d = 1 - 2 * k, p = judge(L, st, d), b = best(L, d), c = lesson ? SET.doubt - 2 : SET.doubt; if (on) c -= d === way ? SET.hold : SET.back; if (b && was && t - was.t < SET.near && near(b, was, 3)) c -= SET.again; else if (b && home && near(b, home, 1.6)) c -= SET.home;
        E[k] = Math.min(20, Math.max(0, E[k] * Math.pow(SET.keep, dt) + (p > 0 ? Math.max(-6, Math.log(p / (1.00001 - p))) - c : -6) * dt));
      }
      if (S.spy) S.spy(t, L, E, on);
      if (lesson && !on && lesson.seen && t - lesson.seen > 1800 && t - lesson.told > 900) { lesson.told = t; tell({ e: 'lesson', at: 'lost', n: Math.min(1, lesson.sum / 5) }); }
      if (on) return go(t, L); k = E[0] >= E[1] ? 0 : 1; if (E[k] > SET.sure) begin(t, L, 1 - 2 * k);
    },
    end: function (t) { off(t); E = [0, 0]; was = null; }
  };
  return S;
}
/* How far the movement has turned since a moment, in turns, and how lively it is right now (1: as lively as in the last second and a half). The way is made round first, because a circle seen from the side is flat. */
function steps(P, t, from) {
  var V = [], i, n; for (i = 1; i < P.length; i++) { var d = (P[i].t - P[i - 1].t) / 1000; if (P[i].t >= t - 1500 && d > 0) V.push({ t: P[i].t, x: (P[i].x - P[i - 1].x) / d, y: (P[i].y - P[i - 1].y) / d }); } n = V.length; if (n < 5) return null;
  var S = V.map(function (v, i) { var a = V[Math.max(0, i - 1)], b = V[Math.min(n - 1, i + 1)]; return { t: v.t, x: (a.x + 2 * v.x + b.x) / 4, y: (a.y + 2 * v.y + b.y) / 4 }; }), X = 0, Y = 0, a = 0, b = 0, c = 0;
  S.forEach(function (v) { X += v.x / n; Y += v.y / n; }); S.forEach(function (v) { var x = v.x - X, y = v.y - Y; a += x * x / n; b += x * y / n; c += y * y / n; });
  var m = (a + c) / 2, r = Math.hypot((a - c) / 2, b), big = Math.sqrt(m + r) || 1e-6, low = Math.sqrt(Math.max(0, m - r)), f = Math.atan2(2 * b, a - c) / 2, k = 1 / Math.max(low / big, .3), C = Math.cos(f), Z = Math.sin(f), sum = 0, was = null, live = 0, cnt = 0, ang = 0;
  S.forEach(function (v) { var x0 = v.x - X, y0 = v.y - Y, x = (C * x0 + Z * y0) / big, y = (C * y0 - Z * x0) * k / big, s = Math.hypot(x, y) / 1.414, g = Math.atan2(y, x); if (was !== null && v.t > from && s > .35) { var q = g - was; if (q > Math.PI) q -= 2 * Math.PI; if (q < -Math.PI) q += 2 * Math.PI; sum += q; } was = s > .35 ? g : null; if (v.t > t - 130) { live += s; cnt++; ang = g; } });
  return { by: sum / 2 / Math.PI, speed: cnt ? live / cnt : 0, flat: low / big, ang: ang + f };
}
if (typeof module !== 'undefined') module.exports = { Signs: Signs, steps: steps };
