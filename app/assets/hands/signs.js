/* What a hand means, from its 21 points seen over time. x grows to the owner's right, as he sees it; all lengths are in picture heights.
   finger: one raised finger, held for a moment, arms the volume; then every circle turns it. palm: an open hand held still. swipe: an open hand that sweeps sideways. */
function Signs(tell) {
  var armed = false, since = 0, seen = 0, path = [], turn = 0, spun = false, palmAt = 0, palmFrom = null, palmDone = false, P = [], quiet = 0, lastDir = 0, alive = 0, moved = 0, around = 0, wide = [], spent = false, last = '', palmEnd = 0, need = 1.5;
  function d(a, b) { return Math.hypot(a.x - b.x, a.y - b.y); }
  function shape(h) {
    var w = h[0], up = [[8, 6, 5], [12, 10, 9], [16, 14, 13], [20, 18, 17]].map(function (p) { return d(h[p[0]], w) > d(h[p[1]], w) * 1.08 && d(h[p[0]], h[p[2]]) > d(h[p[1]], h[p[2]]) * 1.35; });
    var tall = h[8].y < h[5].y && d(h[8], h[5]) > d(h[5], w) * .55;
    if (up[0] && !up[1] && !up[2] && !up[3] && tall) return 'finger';
    if (up[0] && up[1] && up[2] && up[3] && h[12].y < w.y && Math.abs(h[12].x - w.x) < (w.y - h[12].y) * .9 && d(h[8], h[20]) > d(h[5], h[17]) * 1.05) return 'palm';
    return '';
  }
  function hangs(h) { return h[8].y > h[0].y || h[5].y > h[0].y; }
  function points(h, size) { var a = d(h[8], h[0]); return !hangs(h) && h[8].y < h[5].y && a > size * 1.35 && a > d(h[12], h[0]) * 1.12 && a > d(h[16], h[0]) * 1.12; }
  function off(t) { if (armed) { armed = false; quiet = t + 500; tell({ e: 'ring', on: false }); } path = []; turn = 0; spun = false; since = 0; }
  return {
    armed: function () { return armed; },
    /* the hand that is seen now says nothing (it rests, or it is no hand at all): look elsewhere too */
    dull: function (t) { return !armed && (spent || last === '' || last === 'palm' && palmDone && t - palmEnd > 2500); },
    /* t: ms; h: the points, or null when no hand is seen */
    see: function (t, h) {
      if (!h) { if (armed ? t - seen > 1300 : t - seen > 350) { off(t); spent = false; last = ''; palmAt = 0; if (t - seen > 600) palmDone = false; P = []; } return; }
      var s = shape(h), size = d(h[0], h[9]) || .01, tip = h[8]; last = s;
      /* the volume */
      if (armed) {
        /* once on, it stays on while a pointing hand is up. In a circle the finger often looks smeared, so for the way around it is enough that it points more than the
           others do. A hand that hangs, rests, opens or is gone turns nothing, and ends it after a moment. */
        if (t - seen > 350) path = [];
        seen = t;
        var p = s === 'finger' || s !== 'palm' && points(h, size);
        if (p) { alive = t; if (go(t, tip, size)) moved = t; }
        else if (s !== 'palm' && !hangs(h) && t - alive < 1700 && go(t, tip, size)) { moved = around = t; } // smeared, but still going around
        else if (t - Math.max(alive, Math.min(around, alive + 1700)) > (hangs(h) ? 300 : 900)) off(t);
        if (armed && t - moved > 12000) { off(t); spent = true; } // nobody holds a finger up that long: something only looks like one
        return;
      }
      if (s === 'finger' && t > quiet && !spent) { if (!since || t - seen > 400) since = t; seen = t; P = []; palmAt = 0; if (t - since > 550) { armed = true; alive = moved = t; need = 1.5; path = [{ t: t, x: tip.x, y: tip.y }]; turn = 0; spun = false; tell({ e: 'ring', on: true }); } return; }
      if (s !== 'palm') { if (s === '' && t - seen > 350) spent = false; if (t - seen > 350) { since = 0; palmAt = 0; P = []; palmDone = false; } return; }
      since = 0; seen = t;
      /* an open hand: held still it pauses, swept sideways it skips */
      var c = { t: t, x: (h[0].x + h[9].x) / 2, y: (h[0].y + h[9].y) / 2 }; P.push(c); while (P.length && t - P[0].t > 700) P.shift();
      var a = P[0], dx = c.x - a.x, dy = c.y - a.y, one = P.every(function (p, i) { return !i || (p.x - P[i - 1].x) * dx > -size * Math.abs(dx) * .2; });
      if (t > quiet && Math.abs(dx) > size * 2.1 && Math.abs(dy) < Math.abs(dx) * .5 && one && P.length > 2) { quiet = t + 1300; palmAt = 0; palmDone = true; palmEnd = t; P = []; return tell({ e: 'swipe', right: dx > 0 }); }
      if (!palmAt || d(c, palmFrom) > size * .45) { palmAt = t; palmFrom = c; }
      if (!palmDone && t > quiet && t - palmAt > 900) { palmDone = true; palmEnd = t; tell({ e: 'palm' }); }
    }
  };
  /* follows the tip: each piece of its way is compared with the one before, and what always bends the same way is a circle */
  function go(t, p, size) {
    wide.push({ t: t, x: p.x, y: p.y }); while (t - wide[0].t > 1300) wide.shift();
    var X = wide.map(function (o) { return o.x; }), Y = wide.map(function (o) { return o.y; }), big = Math.max(Math.max.apply(0, X) - Math.min.apply(0, X), Math.max.apply(0, Y) - Math.min.apply(0, Y)); // a trembling finger is not a circle
    var l = path[path.length - 1]; if (!l) { path = [{ t: t, x: p.x, y: p.y }]; return; } if (Math.hypot(p.x - l.x, p.y - l.y) < size * .2) { if (t - l.t > 900) { if (spun) need = 1.1; turn = 0; spun = false; path = [l]; l.t = t; } return; }
    path.push({ t: t, x: p.x, y: p.y }); if (path.length > 3) path.shift(); if (path.length < 3) return;
    var a = path[0], b = path[1], c = path[2], q = Math.atan2(c.y - b.y, c.x - b.x) - Math.atan2(b.y - a.y, b.x - a.x); while (q > Math.PI) q -= 2 * Math.PI; while (q < -Math.PI) q += 2 * Math.PI;
    if (Math.abs(q) > 2.4) { turn *= .5; return; } // straight back: not a circle
    if (turn && q * turn < 0) turn *= .6; turn += q;
    if (big < size * .42 || !spun && Math.abs(turn) < need) return; // a quarter of a circle before anything happens
    if (!spun) { spun = true; lastDir = turn > 0 ? 1 : -1; }
    if (q * lastDir > 0) { tell({ e: 'turn', by: q / (2 * Math.PI) }); return true; } if (turn * lastDir < 0 && Math.abs(turn) > 1.8) lastDir = -lastDir;
  }
}
if (typeof module !== 'undefined') module.exports = Signs;
