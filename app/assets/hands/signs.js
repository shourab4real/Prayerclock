/* What a hand means, from its 21 points seen over time. x grows to the owner's right, as he sees it; all lengths are in picture heights.
   Two small nets (know.js) say whether a hand points and whether a way is a circle; the rules here say when that counts. Only one thing counts: one raised finger, held still for a moment, arms the volume; then its circles turn it. */
function Signs(tell) {
  var armed = false, since = 0, seen = 0, count = 0, first = null, sure = 0, miss = 0, back = 0, dir = 0, big1 = 1, beat = 0, ang = null, angAt = 0, pace = 0, going = 0, started = false, shown = false, quiet = 0, alive = 0, moved = 0, around = 0, wide = [], spent = false, last = '';
  function d(a, b) { return Math.hypot(a.x - b.x, a.y - b.y); }
  function shape(h) {
    var w = h[0], up = [[8, 6, 5], [12, 10, 9], [16, 14, 13], [20, 18, 17]].map(function (p) { return d(h[p[0]], w) > d(h[p[1]], w) * 1.08 && d(h[p[0]], h[p[2]]) > d(h[p[1]], h[p[2]]) * 1.35; });
    var tall = h[8].y < h[5].y && d(h[8], h[5]) > d(h[5], w) * .55;
    if (up[0] && !up[1] && !up[2] && !up[3] && tall) return 'finger';
    if (up[0] && up[1] && up[2] && up[3] && h[12].y < w.y && Math.abs(h[12].x - w.x) < (w.y - h[12].y) * .9 && d(h[8], h[20]) > d(h[5], h[17]) * 1.05) return 'palm';
    return '';
  }
  function hangs(h) { return h[8].y > h[0].y || h[5].y > h[0].y; }
  function off(t) { if (armed) { armed = false; quiet = t + 500; if (shown) { shown = false; tell({ e: 'ring', on: false }); } } wide = []; ang = null; going = 0; started = false; since = 0; }
  /* what the owner taught (lesson.js). A hand like the one he showed counts from any angle; from his place, one that is unlike it does not count */
  var me = null, there = false, same = false;
  function score(h, size) {
    var ai = pointing(h); same = there = false; if (!me) return ai;
    there = size > me.s * .5 && size < me.s * 2; var v = posed(h), m = 9; me.v.forEach(function (k) { m = Math.min(m, apart(v, k)); });
    same = m < me.a; return same ? Math.max(ai, .95) : there && m > me.a * 3 ? Math.min(ai, .3) : ai;
  }
  return {
    learn: function (o) { me = o ? { a: o.a, m: o.m, s: o.s, v: o.v.map(function (k) { return k.map(function (n) { return n / 100; }); }) } : null; },
    armed: function () { return armed; },
    /* the hand that is seen now says nothing (it rests, or it is no hand at all): look elsewhere too */
    dull: function (t) { return !armed && (spent || last !== 'finger' && !same); },
    /* t: ms; h: the points, or null when no hand is seen */
    see: function (t, h) {
      if (!h) { if (armed ? t - seen > 1000 : t - seen > 900) { off(t); spent = false; last = ''; } return; }
      var s = shape(h), size = d(h[0], h[9]) || .01, tip = h[8]; last = s;
      /* the volume */
      if (armed) {
        /* once on, it stays on while a pointing hand is up. In a circle the finger often looks smeared, so for the way around it is enough that it points more than the
           others do. A hand that hangs, rests, opens or is gone turns nothing, and ends it after a moment. */
        seen = t;
        var ai = score(h, size), down = hangs(h) && !same, p = ai > .5 && !down;
        if (p) { alive = t; if (go(t, tip, size)) moved = t; }
        else if (ai > .1 && !down && t - alive < 900 && go(t, tip, size)) { moved = around = t; } // smeared, but still going around
        else if (t - Math.max(alive, Math.min(around, alive + 900)) > (down ? 300 : 900)) off(t);
        if (armed && shown && t - beat > 500) { beat = t; tell({ e: 'hold' }); }
        if (armed && t - moved > 7000) { off(t); spent = true; } // nobody holds a finger up that long: something only looks like one
        return;
      }
      /* it begins only on purpose: one finger straight up, held still for half a second. Hands that talk, scratch or hold a phone do not do that */
      var ai1 = score(h, size), f = ai1 > .6 && (same || h[5].y - h[8].y > Math.abs(h[8].x - h[5].x) * .9 && !hangs(h));
      if (since && !f && ++miss > 1 + count * .15) since = 0;
      if (f && spent) { seen = t; return; }
      if (f && t > quiet) {
        last = 'finger'; if (!since || t - seen > 700 || d(tip, first) > size * 2.6 || size / big1 > 1.3 || big1 / size > 1.3) { since = t; count = sure = miss = 0; first = tip; big1 = size; } if (ai1 > .85) sure++; seen = t; count++;
        if (count > 2 && sure > count * .5 && t - since > 450) { armed = true; tell({ e: 'armed' }); alive = moved = t; ang = null; going = back = dir = 0; started = false; wide = []; } return;
      }
      if (t - seen > 350) spent = false; if (t - seen > 700) since = 0;
    }
  };
  /* follows the tip around the middle of the way it went lately: the angle moves exactly as the finger does, also when a look was missed in between, and back at once when it turns back */
  function go(t, p, size) {
    if (me && there) p = { x: me.m[0] * p.x + me.m[1] * p.y, y: me.m[2] * p.x + me.m[3] * p.y }; // seen from the side a circle is flat
    wide.push({ t: t, x: p.x, y: p.y }); while (t - wide[0].t > 1900) wide.shift();
    var a = 9, b = -9, c = 9, e = -9; wide.forEach(function (o) { a = Math.min(a, o.x); b = Math.max(b, o.x); c = Math.min(c, o.y); e = Math.max(e, o.y); });
    var w = b - a, h = e - c, big = Math.max(w, h), x = p.x - (a + b) / 2, y = p.y - (c + e) / 2;
    if (big < size * (started ? .4 : .55)) { ang = null; going = pace = back = dir = 0; started = false; return false; } // a trembling finger is not a circle
    /* a moment that says nothing (a smeared look, the middle of the way) is passed over; the next good one goes on from the last good one, so no piece of the circle is lost */
    if (ang !== null && t - angAt > 1100) { ang = null; pace = 0; }
    if (Math.min(w, h) < big * (started ? .3 : .42) || Math.hypot(x, y) < big * .2) { if (!started) ang = null; return started && ang !== null; }
    var n = Math.atan2(y, x), was = ang, gap = t - angAt; if (was === null) { ang = n; angAt = t; pace = 0; return false; }
    var q = n - was, near = gap > 160 ? pace * gap : 0; while (q - near > Math.PI) q -= 2 * Math.PI; while (q - near < -Math.PI) q += 2 * Math.PI;
    if (Math.abs(q) > (Math.abs(near) > .5 ? 5 : 2.7)) { ang = null; return false; }
    var now = pace * .5 + q / gap * .5; if (Math.abs(now) > .02) { ang = null; pace = 0; return false; } // nobody circles three times a second
    var ok = circling(wide.filter(function (o) { return t - o.t < Math.max(500, Math.min(1500, 8 / Math.max(Math.abs(now), .0001))); }));
    if (ok < .35 && started) return false;
    pace = now; ang = n; angAt = t;
    if (!started) {
      going += q; if (Math.abs(going) < 3.6 || ok < .6) return false;
      started = true; dir = going > 0 ? 1 : -1; if (!shown) { shown = true; tell({ e: 'ring', on: true }); } 
    }
    /* it turns around only after a clear piece of the other way, so it never goes up and down by itself */
    if (q * dir < 0) { back += Math.abs(q); if (back < 1.3) return false; dir = -dir;  } back = 0;
    if (Math.abs(q) < .005) return true; tell({ e: 'turn', by: Math.round(q / (2 * Math.PI) * 1000) / 1000 }); return true;
  }
}
if (typeof module !== 'undefined') module.exports = Signs;
