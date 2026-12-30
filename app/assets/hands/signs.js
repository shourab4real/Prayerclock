/* What a hand means, from its 21 points seen over time. x grows to the owner's right, as he sees it; all lengths are in picture heights.
   finger: one raised finger, held for a moment, arms the volume; then every circle turns it. palm: an open hand held still. swipe: an open hand that sweeps sideways. */
function Signs(tell) {
  var armed = false, since = 0, seen = 0, path = [], turn = 0, spun = false, palmAt = 0, palmFrom = null, palmDone = false, P = [], quiet = 0, lastDir = 0, alive = 0, home = 0, open = 0, need = 2.2;
  function d(a, b) { return Math.hypot(a.x - b.x, a.y - b.y); }
  function shape(h) {
    var w = h[0], up = [[8, 6, 5], [12, 10, 9], [16, 14, 13], [20, 18, 17]].map(function (p) { return d(h[p[0]], w) > d(h[p[1]], w) * 1.08 && d(h[p[0]], h[p[2]]) > d(h[p[1]], h[p[2]]) * 1.35; });
    var tall = h[8].y < h[5].y && d(h[8], h[5]) > d(h[5], w) * .55;
    if (up[0] && !up[1] && !up[2] && !up[3] && tall) return 'finger';
    if (up[0] && up[1] && up[2] && up[3] && h[12].y < w.y && Math.abs(h[12].x - w.x) < (w.y - h[12].y) * .9 && d(h[8], h[20]) > d(h[5], h[17]) * 1.05) return 'palm';
    return '';
  }
  function off(t) { if (armed) { armed = false; quiet = t + 500; tell({ e: 'ring', on: false }); } path = []; turn = 0; spun = false; since = 0; }
  return {
    armed: function () { return armed; },
    /* t: ms; h: the points, or null when no hand is seen */
    see: function (t, h) {
      if (!h) { if (armed ? t - seen > 2200 : t - seen > 350) { off(t); palmAt = 0; if (t - seen > 600) palmDone = false; P = []; } return; }
      var s = shape(h), size = d(h[0], h[9]) || .01, tip = h[8];
      /* the volume */
      if (armed) {
        /* once on, it stays on until the hand goes down. In a circle the finger often looks bent or smeared, so any hand that is up or turning counts;
           only a hand that rests with no finger up, or one held wide open, ends it */
        if (t - seen > 350) path = [];
        seen = t; if (s === 'finger') { alive = t; home = tip.y; } if (s !== 'palm') open = 0; else if (!open) open = t;
        if (open && t - open > 700 || t - alive > (tip.y > home + size * 1.5 ? 1500 : 7000)) return off(t);
        if (!open && go(t, tip, size)) alive = t;
        return;
      }
      if (s === 'finger' && t > quiet) { if (!since || t - seen > 400) since = t; seen = t; P = []; palmAt = 0; if (t - since > 550) { armed = true; alive = t; open = 0; need = 2.2; path = [{ t: t, x: tip.x, y: tip.y }]; turn = 0; spun = false; tell({ e: 'ring', on: true }); } return; }
      if (s !== 'palm') { if (t - seen > 350) { since = 0; palmAt = 0; P = []; palmDone = false; } return; }
      since = 0; seen = t;
      /* an open hand: held still it pauses, swept sideways it skips */
      var c = { t: t, x: (h[0].x + h[9].x) / 2, y: (h[0].y + h[9].y) / 2 }; P.push(c); while (P.length && t - P[0].t > 700) P.shift();
      var a = P[0], dx = c.x - a.x, dy = c.y - a.y, one = P.every(function (p, i) { return !i || (p.x - P[i - 1].x) * dx > -size * Math.abs(dx) * .2; });
      if (t > quiet && Math.abs(dx) > size * 2.1 && Math.abs(dy) < Math.abs(dx) * .5 && one && P.length > 2) { quiet = t + 1300; palmAt = 0; palmDone = true; P = []; return tell({ e: 'swipe', right: dx > 0 }); }
      if (!palmAt || d(c, palmFrom) > size * .45) { palmAt = t; palmFrom = c; }
      if (!palmDone && t > quiet && t - palmAt > 900) { palmDone = true; tell({ e: 'palm' }); }
    }
  };
  /* follows the tip: each piece of its way is compared with the one before, and what always bends the same way is a circle */
  function go(t, p, size) {
    var l = path[path.length - 1]; if (!l) { path = [{ t: t, x: p.x, y: p.y }]; return; } if (Math.hypot(p.x - l.x, p.y - l.y) < size * .16) { if (t - l.t > 900) { if (spun) need = 1.2; turn = 0; spun = false; path = [l]; l.t = t; } return; }
    path.push({ t: t, x: p.x, y: p.y }); if (path.length > 3) path.shift(); if (path.length < 3) return;
    var a = path[0], b = path[1], c = path[2], q = Math.atan2(c.y - b.y, c.x - b.x) - Math.atan2(b.y - a.y, b.x - a.x); while (q > Math.PI) q -= 2 * Math.PI; while (q < -Math.PI) q += 2 * Math.PI;
    if (Math.abs(q) > 2.4) { turn *= .5; return; } // straight back: not a circle
    if (turn && q * turn < 0) turn *= .6; turn += q;
    if (!spun && Math.abs(turn) < need) return; // a third of a circle before anything happens
    if (!spun) { spun = true; lastDir = turn > 0 ? 1 : -1; }
    if (q * lastDir > 0) { tell({ e: 'turn', by: q / (2 * Math.PI) }); return true; } if (turn * lastDir < 0 && Math.abs(turn) > 1) lastDir = -lastDir;
  }
}
if (typeof module !== 'undefined') module.exports = Signs;
