/* What a hand means, from its 21 points seen over time. x grows to the owner's right, as he sees it; all lengths are in picture heights.
   Only one thing counts: one raised finger, held still for a second, arms the volume; then its circles turn it. */
function Signs(tell) {
  var armed = false, since = 0, seen = 0, count = 0, first = null, sure = 0, miss = 0, back = 0, dir = 0, big1 = 1, beat = 0, ang = null, angAt = 0, pace = 0, going = 0, started = false, quiet = 0, alive = 0, moved = 0, around = 0, wide = [], spent = false, last = '';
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
  /* to begin, it must be plain: one finger straight up, clearly longer than the rest, held still for a moment. A hand that holds a phone, or lies there, points somewhere too */
  function plain(h, size) { var f = h[5], up = f.y - h[8].y; return points(h, size) && up > Math.abs(h[8].x - f.x) * 1.2 && up > size * .55 && [12, 16, 20].every(function (i) { return up > (f.y - h[i].y) * 1.0 + size * .3; }) && h[0].y - h[9].y > Math.abs(h[0].x - h[9].x) * .9; }
  function upright(h) { return h[5].y - h[8].y > Math.abs(h[8].x - h[5].x) * 1.2 && h[0].y - h[9].y > Math.abs(h[0].x - h[9].x) * .7; }
  function off(t) { if (armed) { armed = false; quiet = t + 500; tell({ e: 'ring', on: false }); } wide = []; ang = null; going = 0; started = false; since = 0; }
  return {
    armed: function () { return armed; },
    /* the hand that is seen now says nothing (it rests, or it is no hand at all): look elsewhere too */
    dull: function (t) { return !armed && (spent || last !== 'finger'); },
    /* t: ms; h: the points, or null when no hand is seen */
    see: function (t, h) {
      if (!h) { if (armed ? t - seen > 1300 : t - seen > 900) { off(t); spent = false; last = ''; } return; }
      var s = shape(h), size = d(h[0], h[9]) || .01, tip = h[8]; last = s;
      /* the volume */
      if (armed) {
        /* once on, it stays on while a pointing hand is up. In a circle the finger often looks smeared, so for the way around it is enough that it points more than the
           others do. A hand that hangs, rests, opens or is gone turns nothing, and ends it after a moment. */
        seen = t;
        var p = s === 'finger' || s !== 'palm' && points(h, size);
        if (p) { alive = t; if (go(t, tip, size)) moved = t; }
        else if (s !== 'palm' && !hangs(h) && t - alive < 900 && go(t, tip, size)) { moved = around = t; } // smeared, but still going around
        else if (t - Math.max(alive, Math.min(around, alive + 900)) > (hangs(h) ? 300 : 900)) off(t);
        if (armed && t - beat > 500) { beat = t; tell({ e: 'hold' }); }
        if (armed && t - moved > 7000) { off(t); spent = true; } // nobody holds a finger up that long: something only looks like one
        return;
      }
      /* it begins only on purpose: one finger straight up, held still for a good second. Hands that talk, scratch or hold a phone do not do that */
      var f = (s === 'finger' || s !== 'palm' && points(h, size)) && upright(h);
      if (since && !f && ++miss > 1 + count * .15) since = 0;
      if (f && spent) { seen = t; return; }
      if (f && t > quiet) {
        last = 'finger'; if (!since || t - seen > 700 || d(tip, first) > size * .5 || size / big1 > 1.3 || big1 / size > 1.3) { since = t; count = sure = miss = 0; first = tip; big1 = size; } if (plain(h, size)) sure++; seen = t; count++;
        if (count > 3 && sure > count * .55 && t - since > 850) { armed = true; alive = moved = t; ang = null; going = back = dir = 0; started = false; wide = []; tell({ e: 'ring', on: true }); } return;
      }
      if (t - seen > 350) spent = false; if (t - seen > 700) since = 0;
    }
  };
  /* follows the tip around the middle of the way it went lately: the angle moves exactly as the finger does, also when a look was missed in between, and back at once when it turns back */
  function go(t, p, size) {
    wide.push({ t: t, x: p.x, y: p.y }); while (t - wide[0].t > 1900) wide.shift();
    var a = 9, b = -9, c = 9, e = -9; wide.forEach(function (o) { a = Math.min(a, o.x); b = Math.max(b, o.x); c = Math.min(c, o.y); e = Math.max(e, o.y); });
    var w = b - a, h = e - c, big = Math.max(w, h), x = p.x - (a + b) / 2, y = p.y - (c + e) / 2;
    if (big < size * .6 || Math.min(w, h) < big * .45 || Math.hypot(x, y) < big * .2) { ang = null; if (big < size * .6) going = pace = back = dir = 0, started = false; return false; } // a trembling finger, or one that goes to and fro, is not a circle
    var n = Math.atan2(y, x), was = ang, gap = t - angAt; ang = n; angAt = t; if (was === null || gap > 1200) { pace = 0; return false; }
    var q = n - was, near = gap > 200 ? pace * gap : 0; while (q - near > Math.PI) q -= 2 * Math.PI; while (q - near < -Math.PI) q += 2 * Math.PI;
    if (Math.abs(q) > (Math.abs(near) > .5 ? 5 : 2.7)) { ang = null; return false; }
    pace = pace * .5 + q / gap * .5; if (Math.abs(pace) > .013) return false; // nobody circles twice a second
    if (!started) { going = going * q < 0 ? q : going + q; if (Math.abs(going) < 2) return false; started = true; dir = going > 0 ? 1 : -1; }
    /* it turns around only after a clear piece of the other way, so it never goes up and down by itself */
    if (q * dir < 0) { back += Math.abs(q); if (back < 1.3) return false; dir = -dir; } back = 0;
    if (Math.abs(q) < .02) return false; tell({ e: 'turn', by: Math.round(q / (2 * Math.PI) * 1000) / 1000 }); return true;
  }
}
if (typeof module !== 'undefined') module.exports = Signs;
