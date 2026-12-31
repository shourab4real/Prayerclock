/* What a hand means, from its 21 points seen over time. x grows to the owner's right, as he sees it; all lengths are in picture heights.
   One thing counts: a finger that goes in a circle turns the volume. Nothing has to be held still first and no angle is asked for; the circle itself says that it is meant.
   Two small nets (know.js) say how much a hand looks like a pointing one and how much a way looks like a circle. */
function Signs(tell) {
  var START = 2.6, ROUND = .9, FINGER = .72, KEEP = .75, HOLD = .55, FLAT = .55; // radians before it begins, how sure it must be of a circle, and of a finger
  var shown = false, seen = 0, alive = 0, moved = 0, beat = 0, ang = null, angAt = 0, pace = 0, going = 0, dir = 0, back = 0, lately = -1e9, since = 0, stir = 0, wide = [], ai = 0, down = false;
  function d(a, b) { return Math.hypot(a.x - b.x, a.y - b.y); }
  function fresh() { ang = null; pace = going = back = 0; }
  function off(t, kept) { fresh(); wide = []; if (shown) { shown = false; lately = kept ? t : -1e9; tell({ e: 'ring', on: false }); } }
  /* what the owner taught (lesson.js): a hand like the one he showed counts at any angle. It never makes another finger count less */
  var me = null, there = false;
  /* the net learned from hands that stand up; a tilted one is stood up before it is shown to it */
  function stood(h) { var w = h[0], a = Math.atan2(h[9].x - w.x, w.y - h[9].y); if (Math.abs(a) < .25 || Math.abs(a) > 1.75) return 0; var c = Math.cos(-a), s = Math.sin(-a); return pointing(h.map(function (p) { var x = p.x - w.x, y = p.y - w.y; return { x: x * c - y * s, y: x * s + y * c }; })); }
  function score(h, size) {
    var p = Math.max(pointing(h), stood(h)); there = false; if (!me) return p;
    there = size > me.s * .5 && size < me.s * 2; var v = posed(h), m = 9; me.v.forEach(function (k) { m = Math.min(m, apart(v, k)); }); return m < me.a * 1.5 ? Math.max(p, .95) : p;
  }
  /* how much it looked like a finger lately */
  function finger() { var s = 0; wide.forEach(function (o) { s += o.f; }); return wide.length ? s / wide.length : 0; }
  return {
    learn: function (o) { me = o ? { a: o.a, m: o.m, s: o.s, v: o.v.map(function (k) { return k.map(function (n) { return n / 100; }); }) } : null; },
    /* it is on, or on the way: the eye stays with this hand */
    armed: function () { return shown || wide.length > 2 && Math.abs(going) > .8 && finger() > FINGER; },
    /* the hand that is seen now says nothing (it rests, or it is no hand at all): look elsewhere too */
    dull: function (t) { return !shown && (t - stir > 3000 || finger() < .3 && t - since > 700); },
    /* t: ms; h: the points, or null when no hand is seen */
    see: function (t, h) {
      if (!h) { if (t - seen > (shown ? 1300 : 900)) off(t, true); return; }
      var size = d(h[0], h[9]) || .01, tip = h[8]; if (t - seen > 1500) { fresh(); wide = []; since = stir = t; } seen = t;
      ai = score(h, size); down = h[8].y > h[0].y && h[5].y > h[0].y; // hangs down
      if (ai > .4 && !down) alive = t;
      /* the ring stays as long as the finger is up. In the middle of a circle it often looks smeared; an open, resting or hanging hand ends it after a moment */
      else if (shown && t - alive > (down ? 350 : 1100)) return off(t, false);
      if (down && t - alive > 350) { fresh(); wide = []; return; }
      if (go(t, tip, size)) moved = t;
      if (shown && t - beat > 500) { beat = t; tell({ e: 'hold' }); }
      if (shown && t - moved > 7000) off(t, false); // nobody holds a finger up that long
    }
  };
  /* a circle seen from the side is flat: pulled round before it is judged */
  function level(P) {
    var n = P.length, x = 0, y = 0, a = 0, b = 0, c = 0; P.forEach(function (p) { x += p.x / n; y += p.y / n; }); P.forEach(function (p) { a += (p.x - x) * (p.x - x) / n; b += (p.x - x) * (p.y - y) / n; c += (p.y - y) * (p.y - y) / n; });
    var m = (a + c) / 2, r = Math.hypot((a - c) / 2, b), k = Math.min(1 / FLAT, Math.sqrt((m + r) / Math.max(1e-9, m - r))), f = Math.atan2(2 * b, a - c) / 2, C = Math.cos(f), S = Math.sin(f);
    return P.map(function (p) { var u = (p.x - x) * C + (p.y - y) * S, v = ((p.y - y) * C - (p.x - x) * S) * k; return { x: u, y: v }; });
  }
  /* follows the tip around the middle of the way it went lately: the angle moves exactly as the finger does, also when a look was missed in between, and back at once when it turns back */
  function go(t, p, size) {
    if (me && there) p = { x: me.m[0] * p.x + me.m[1] * p.y, y: me.m[2] * p.x + me.m[3] * p.y }; // seen from the side a circle is flat
    if (wide.length && t - wide[wide.length - 1].t < 60) return ang !== null; // closer together, the trembling is bigger than the way
    wide.push({ t: t, x: p.x, y: p.y, f: ai }); while (t - wide[0].t > 1900) wide.shift();
    var a = 9, b = -9, c = 9, e = -9; wide.forEach(function (o) { a = Math.min(a, o.x); b = Math.max(b, o.x); c = Math.min(c, o.y); e = Math.max(e, o.y); });
    var w = b - a, h = e - c, big = Math.max(w, h), x = p.x - (a + b) / 2, y = p.y - (c + e) / 2;
    if (big > size * .3) stir = t;
    if (big < size * (shown ? .3 : .55)) { fresh(); return false; } // a trembling finger is not a circle
    /* a moment that says nothing (a smeared look, the middle of the way) is passed over; the next good one goes on from the last good one, so no piece of the circle is lost */
    if (ang !== null && t - angAt > 1100) { ang = null; pace = 0; if (!shown) going *= .5; }
    if (Math.min(w, h) < big * (shown ? .25 : .35) || Math.hypot(x, y) < big * .2) { if (!shown) fresh(); return shown && ang !== null; }
    var n = Math.atan2(y / h, x / w), was = ang, gap = Math.max(1, t - angAt); if (was === null) { ang = n; angAt = t; pace = 0; return false; }
    var q = n - was, near = gap > 160 ? pace * gap : 0; while (q - near > Math.PI) q -= 2 * Math.PI; while (q - near < -Math.PI) q += 2 * Math.PI;
    if (Math.abs(q) > (Math.abs(near) > .5 ? 5 : 2.7)) { ang = null; return false; }
    var now = pace * .5 + q / gap * .5; if (Math.abs(now) > (gap < 70 ? .04 : .02)) { ang = null; pace = 0; return false; } // nobody circles three times a second
    var ok = circling(level(wide.filter(function (o) { return t - o.t < Math.max(500, Math.min(1500, 8 / Math.max(Math.abs(now), .0001))); })));
    if ((ok < KEEP || finger() < HOLD) && shown) return false;
    pace = now; ang = n; angAt = t;
    if (!shown) {
      going += q; if (Math.abs(going) < (t - lately < 4000 ? 1.5 : START) || ok < ROUND || finger() < FINGER) return false;
      shown = true; dir = going > 0 ? 1 : -1; alive = t; back = 0; tell({ e: 'ring', on: true });
    }
    /* it turns around only after a clear piece of the other way, so it never goes up and down by itself */
    if (q * dir < 0) { back += Math.abs(q); if (back < 1.1) return true; dir = -dir; } back = 0;
    if (Math.abs(q) < .005) return true; tell({ e: 'turn', by: Math.round(q / (2 * Math.PI) * 1000) / 1000 }); return true;
  }
}
if (typeof module !== 'undefined') module.exports = Signs;
