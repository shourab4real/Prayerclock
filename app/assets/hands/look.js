/* The looking happens here, on a thread of its own: every page of the app shares one other thread, and the music page's wave must not wait for a hand. */
self.window = self;
self.document = { createElement: function (k) { if (k === 'canvas') return new OffscreenCanvas(1, 1); var f = {}; return { addEventListener: function (e, h) { f[e] = h; }, setAttribute: function (a, v) { this[a] = v; }, go: function () { try { importScripts(this.src); f.load && f.load(); } catch (e) { f.error && f.error(e); } } }; },
  body: { appendChild: function (x) { x.go && setTimeout(function () { x.go(); }, 0); } }, addEventListener: function () {}, removeEventListener: function () {}, getElementById: function () { return null; }, querySelector: function () { return null; } };
importScripts('hands.js', 'know.js', 'lesson.js', 'signs.js');
var W = 1280, H = 720, S = 720, C = 288, crop = new OffscreenCanvas(288, 288), g = crop.getContext('2d', { alpha: false });
var net = null, pts = null, home = null, lesson = null, tile = 0, at = null, lost = 0, bored = 0, light = 90, known = null, stir = 1, n = 0, m = 0, stats = { looks: 0, ms: 0, found: 0 };
function say(o) { postMessage({ say: o }); }
var signs = Signs(say);
/* The finder can work on the graphics chip or on the processor. Which one is quicker differs from tablet to tablet, and some graphics chips give nonsense: both are timed once, the quicker one stays. */
var cpu = true, odd = 0;
async function use(c) { cpu = c; net.setOptions({ maxNumHands: 1, modelComplexity: 0, useCpuInference: c, minDetectionConfidence: .6, minTrackingConfidence: .5 }); await net.initialize(); g.filter = 'none'; g.fillStyle = '#432'; g.fillRect(0, 0, C, C); await net.send({ image: crop }); }
async function speed() { var L = []; for (var i = 0; i < 5; i++) { var a = performance.now(); await net.send({ image: crop }); L.push(performance.now() - a); } return L.sort(function (x, y) { return x - y; })[2]; }
async function ready() {
  if (net) return; net = new Hands({ locateFile: function (f) { return f; } }); net.onResults(function (r) { pts = r.multiHandLandmarks && r.multiHandLandmarks[0] || null; });
  await use(true); var a = await speed(), b = 9999;
  if (a > 30) { try { await use(false); b = await speed(); } catch (e) {} if (a <= b * 1.15) await use(true); }
  pts = null; say({ e: 'ready', cpu: Math.round(a), gpu: Math.round(b), on: cpu ? 'cpu' : 'gpu' });
}
/* where something has just moved: a hand that goes up always does. One of these watches the whole picture; another only the owner's place, much finer */
function Heat(A, B, eager) {
  var c = new OffscreenCanvas(A, B), s = c.getContext('2d', { alpha: false, willReadFrequently: true }), N = A * B, heat = new Float32Array(N), been = new Float32Array(N), stay = new Float32Array(N), when = 0, tries = {}, back = null, box = [0, 0, 1, 1]; s.imageSmoothingQuality = 'medium';
  return {
    clear: function () { back = null; heat.fill(0); been.fill(0); stay.fill(0); tries = {}; },
    /* the place that is worth the next look. Each look there makes the others more likely, and every new look at a place takes another zoom */
    pick: function (zooms) {
      var o = this.warm(1)[0]; if (!o) return null; var X = (o.x - box[0]) / box[2] * A | 0, Y = (o.y - box[1]) / box[3] * B | 0, key = (X / 5 | 0) + '.' + (Y / 5 | 0), z = zooms[(tries[key] = (tries[key] || 0) + 1) % zooms.length];
      var rx = Math.max(4, z / box[2] * A * .45 | 0), ry = Math.max(4, z / box[3] * B * .45 | 0); for (var y = Math.max(0, Y - ry); y <= Math.min(B - 1, Y + ry); y++) for (var x = Math.max(0, X - rx); x <= Math.min(A - 1, X + rx); x++) been[y * A + x] += 1; return { x: o.x, y: o.y, w: z };
    },
    see: function (src, x, y, w, h) {
      box = [x, y, w, h]; s.drawImage(src, x, y, w, h, 0, 0, A, B); var p = s.getImageData(0, 0, A, B).data, sum = 0, i, g = new Float32Array(N); for (i = 0; i < N; i++) { g[i] = p[4 * i] * .3 + p[4 * i + 1] * .6 + p[4 * i + 2] * .1; sum += g[i]; }
      var now = performance.now(), keep = Math.exp(-Math.min(1000, now - when) / 1600), cool = Math.exp(-Math.min(1000, now - when) / 4000); when = now;
      if (back) { var k = sum / (back.sum || 1), dark = Math.max(1, Math.min(3, 90 * N / (sum || 1))), low = eager ? 5 : 9; for (i = 0; i < N; i++) { var m = Math.abs(g[i] - back.y[i] * k) * dark; been[i] *= cool; stay[i] = stay[i] * keep + (m > low ? 1 - keep : 0); heat[i] = heat[i] * .955 + (m > low ? Math.min(40, m) : 0) * .3; back.y[i] += (g[i] - back.y[i]) * .25; } back.sum = back.sum * .75 + sum * .25; } else back = { y: g, sum: sum };
      return sum / N;
    },
    /* the warmest places, apart from each other */
    warm: function (k, wide) {
      var h = heat.slice(), L = [], x, y, r = wide || 5; for (var j = 0; j < k; j++) { var b = 0, w = -1; for (y = 1; y < B - 1; y++) for (x = 1; x < A - 1; x++) { var i = y * A + x, v = h[i] + .5 * (h[i - 1] + h[i + 1] + h[i - A] + h[i + A]); if (v < 6) continue; if (eager) v *= .03 + stay[i] * stay[i]; v /= 1 + .7 * been[i]; /* a finger that circles stays where it is, somebody who walks by does not */ if (v > b) { b = v; w = i; } } if (w < 0) break;
        var X = w % A, Y = w / A | 0; L.push({ x: box[0] + (X + .5) * box[2] / A, y: box[1] + (Y + .5) * box[3] / B }); for (y = Math.max(0, Y - r); y <= Math.min(B - 1, Y + r); y++) for (x = Math.max(0, X - r); x <= Math.min(A - 1, X + r); x++) h[y * A + x] = 0; } return L;
    }
  };
}
var room = Heat(64, 36), fine = Heat(128, 72, true), bed = Heat(64, 48, true);
function clear() { room.clear(); fine.clear(); bed.clear(); }
/* the owner's place in this picture, with room to move, and the zoom that fits his hand there */
function place() { var z = home.z * S, x = home.x * W, y = home.y * H, w = Math.max(2.2 * z, home.rx * W + 1.6 * z), h = Math.max(2.2 * z, home.ry * H + 1.6 * z); var a = Math.max(0, x - w), b = Math.max(0, y - h); return { x: a, y: b, w: Math.min(W, x + w) - a, h: Math.min(H, y + h) - b, z: Math.max(72, z * 3.6) }; }
/* goes over a part of the picture piece by piece */
function piece(p, z) { var nx = Math.max(1, Math.ceil((p.w - z * .3) / (z * .6))), ny = Math.max(1, Math.ceil((p.h - z * .3) / (z * .6))), i = tile++ % (nx * ny); return { x: p.x + p.w * (i % nx + .5) / nx, y: p.y + p.h * ((i / nx | 0) + .5) / ny, w: z }; }
/* Where the hand went since the last look. The finder only looks where the hand was; when it is not there any more it has to search again, which takes three times as long, and by then the
   hand is somewhere else again. So the hand's own colours are looked up in the new picture first, which takes a few milliseconds, and the zoom moves along with it. */
var P = 96, pc = new OffscreenCanvas(P, P), pg = pc.getContext('2d', { alpha: false, willReadFrequently: true }), skin = null;
var BONES = [[0, 1], [1, 2], [2, 3], [3, 4], [0, 5], [5, 6], [6, 7], [7, 8], [5, 9], [9, 10], [10, 11], [9, 13], [13, 14], [13, 17], [17, 18], [0, 17], [0, 9]];
function patch(src, x, y, k) { pg.fillStyle = '#000'; pg.fillRect(0, 0, P, P); pg.drawImage(src, x - P * k / 2, y - P * k / 2, P * k, P * k, 0, 0, P, P); return pg.getImageData(0, 0, P, P).data; }
/* remembers the hand: its colours along the bones, from the picture it was found in */
function learn(src, q, cx, cy, big) {
  var k = big / 30, d = patch(src, cx, cy, k), L = [], used = {};
  BONES.forEach(function (b) { for (var f = 0; f <= 1; f += .125) { var x = Math.round((q[b[0]].x + (q[b[1]].x - q[b[0]].x) * f - cx) / k + P / 2), y = Math.round((q[b[0]].y + (q[b[1]].y - q[b[0]].y) * f - cy) / k + P / 2), i = y * P + x; if (x < 1 || y < 1 || x > P - 2 || y > P - 2 || used[i]) continue; used[i] = 1; L.push([x - P / 2, y - P / 2, d[4 * i], d[4 * i + 1], d[4 * i + 2]]); } });
  skin = L.length > 30 ? { x: cx, y: cy, k: k, L: L } : null;
}
function follow(src) {
  if (!skin) return null; var d = patch(src, skin.x, skin.y, skin.k), L = skin.L, n = L.length, R = 33, best = 1e9, still = 0, bx = 0, by = 0;
  function off(x, y, stop) { var e = 0; for (var i = 0; i < n; i++) { var o = L[i], X = o[0] + x + P / 2, Y = o[1] + y + P / 2; if (X < 0 || Y < 0 || X >= P || Y >= P) { e += 90; continue; } var j = 4 * (Y * P + X); e += Math.min(120, Math.abs(d[j] - o[2]) + Math.abs(d[j + 1] - o[3]) + Math.abs(d[j + 2] - o[4])); if (e > stop) return e; } return e; }
  still = off(0, 0, 1e9); best = still * .97; for (var y = -R; y <= R; y += 3) for (var x = -R; x <= R; x += 3) { var e = off(x, y, best); if (e < best) { best = e; bx = x; by = y; } }
  var cx = bx, cy = by; for (y = cy - 2; y <= cy + 2; y++) for (x = cx - 2; x <= cx + 2; x++) { e = off(x, y, best); if (e < best) { best = e; bx = x; by = y; } }
  return best / n < 75 ? { x: bx * skin.k, y: by * skin.k } : null;
}
function keep(o) { home = o && o.v ? o : null; signs.learn(home); }
async function look(src, t) {
  var z, held = signs.armed(); if (!held || n++ % 6 === 0) light = room.see(src, 0, 0, W, H); var here = home && !lesson && place(); if (here && !held) bed.see(src, here.x, here.y, here.w, here.h); if (!at) fine.see(src, 0, 0, W, H);
  var mv = at && !lost && follow(src); if (mv) at = { x: at.x + mv.x, y: at.y + mv.y, w: at.w };
  if (at && lost < (held ? 3 : 5)) z = at;
  /* lost in the middle of a circle: look around the same place, wider and wider, instead of starting over */
  else if (at && held && lost % 4 !== 3) z = { x: at.x, y: at.y, w: Math.min(S * 1.7, at.w * [1.5, 1, 2.2][lost % 4]) };
  else if (held && at) { var o = room.warm(1)[0]; z = { x: o ? o.x : at.x, y: o ? o.y : at.y, w: at.w * 1.3 }; }
  else {
    /* looks where something moves, wide enough to take in a hand that is not in the middle of it; also where a hand was last, and now and then everywhere, for one that is held still */
    at = null; var k = S / 720, o = null, i = m++, L, q, c2;
    /* being taught, it does not know yet where the owner is: every place where something moves gets its turn, near and far */
    if (lesson) { stir = 1; z = i % 6 < 5 && fine.pick([85 * k, 140 * k, 230 * k, 60 * k]) || piece({ x: 0, y: 0, w: W, h: H }, [260, 420][(i / 40 | 0) % 2] * k); }
    /* first of all the owner's own place: where it moves there, and piece by piece */
    else if (here && i % 4 !== 3) { q = i % 4 < 2 && bed.pick([here.z * 1.4, here.z]); stir = q ? 1 : stir; z = q || piece(here, here.z); }
    /* a finger that circles stays where it is, near or far: every other look goes to such a place */
    else if ((here ? i / 4 | 0 : i) % 3 && (q = fine.pick([430 * k, 140 * k, 230 * k, 90 * k]))) { stir = 1; z = q; }
    else {
    i = here ? i / 12 | 0 : i / 3 | 0; L = room.warm(2); stir = L.length; q = L[0]; c2 = L[1] || q; i %= 6; var A = [q && [q, 520], c2 && [c2, 520], known && t - known.t < 60000 && [known, 520], q && [q, 860], c2 && [c2, 300], null]; o = A[i];
    if (!o) { var e = (m / 2 | 0) % 3; o = [{ x: W * [.5, .25, .75][e], y: H * .5 }, 760]; }
    z = { x: o[0].x, y: o[0].y, w: o[1] * k }; }
    z.y = Math.max(z.w * .3, Math.min(H - z.w * .3, z.y));
  }
  g.fillStyle = '#000'; g.fillRect(0, 0, C, C); g.imageSmoothingQuality = 'medium'; g.filter = light < 70 ? 'brightness(' + Math.min(3, 90 / Math.max(light, 8)).toFixed(1) + ')' : 'none'; /* a dark room */
  g.drawImage(src, z.x - z.w / 2, z.y - z.w / 2, z.w, z.w, 0, 0, C, C); g.filter = 'none';
  var a = performance.now(); await net.send({ image: crop }); if (!pts && at && lost < 3) await net.send({ image: crop }); /* it lets go first and searches the second time */ stats.looks++; stats.ms += performance.now() - a;
  if (pts) { var pz = Math.hypot(pts[0].x - pts[9].x, pts[0].y - pts[9].y); if (!(pz > .02 && pz < 1.5 && Math.abs(pts[8].x - .5) < 1.5 && Math.abs(pts[8].y - .5) < 1.5)) { pts = null; if (!cpu && ++odd > 3) { odd = 0; await use(true); pts = null; say({ e: 'switched' }); } } else odd = 0; } // no hand looks like that: the graphics gave nonsense
  if (!pts) { lost++; if (lost > 40) bored = 0; if (lesson) { lesson.see(t, null); if (lost > 5) at = null; } else signs.see(t, null); return; }
  stats.found++; lost = 0;
  /* as the owner sees it: left and right swapped, in the picture's short side */
  var h = pts.map(function (p) { return { x: (W - (z.x + (p.x - .5) * z.w)) / S, y: (z.y + (p.y - .5) * z.w) / S }; });
  var x0 = 9, x1 = -9, y0 = 9, y1 = -9; h.forEach(function (p) { x0 = Math.min(x0, p.x); x1 = Math.max(x1, p.x); y0 = Math.min(y0, p.y); y1 = Math.max(y1, p.y); });
  var cx = W - (x0 + x1) / 2 * S, cy = (y0 + y1) / 2 * S, big = Math.max(x1 - x0, y1 - y0) * S, w = Math.max(72, Math.min(S * 1.7, big * 3.2));
  known = { x: cx, y: cy, t: t };
  learn(src, pts.map(function (p) { return { x: z.x + (p.x - .5) * z.w, y: z.y + (p.y - .5) * z.w }; }), cx, cy, big);
  /* the zoom stays put around the hand until its size no longer fits or it nears the edge, because the finder has to start over after each jump */
  if (!at || Math.abs(cx - at.x) > at.w * .2 || Math.abs(cy - at.y) > at.w * .2 || w > at.w * 1.5 || w < at.w * .6 || z !== at) at = { x: cx, y: cy, w: w };
  if (lesson) {
    var got = lesson.see(t, h, { x: cx / W, y: cy / H, z: big / S }); if (got) { lesson = null; at = null; keep(got); say({ e: 'learned', home: got }); }
    else if (!lesson.busy(t)) at = null; // a hand that only rests
    return;
  }
  signs.see(t, h);
  /* a hand at rest must not keep the eye: after a second it looks around again, and stays only with a hand that means something */
  if (!signs.dull(t)) bored = 0; else { if (!bored) bored = t; if (t - bored > 1000) { at = null; bored = 0; } }
}
onmessage = async function (e) {
  var m = e.data;
  if (m.fresh) { W = m.fresh[0]; H = m.fresh[1]; S = Math.min(W, H); clear(); at = null; lost = 9; return; }
  if (m.home !== undefined) { keep(m.home); return; }
  if (m.lesson !== undefined) { signs.see(m.t, null); lesson = m.lesson ? Lesson(say) : null; at = null; lost = 9; clear(); return; }
  if (m.end) { at = null; signs.see(m.end, null); return; }
  try { await ready(); if (m.pic) await look(m.pic, m.t); } catch (x) { say({ e: 'bad', why: String(x && x.message || x).slice(0, 160) }); }
  if (m.pic) m.pic.close();
  if (stats.looks >= 60) { var nw = performance.now(); say({ e: 'pace', ms: Math.round(stats.ms / stats.looks), every: Math.round((nw - (stats.from || nw)) / stats.looks), found: stats.found }); stats = { looks: 0, ms: 0, found: 0, from: performance.now() }; }
  postMessage({ next: 1, near: !!at || !!lesson, calm: !at && !stir });
};
