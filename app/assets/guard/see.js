/* Finds a person, on a thread of its own. First something has to move; then the places where it moves are looked at closely (MediaPipe Pose, Apache License 2.0, on this tablet itself).
   Only a person who moves counts: a coat on a chair, a picture on the wall, a curtain or a light that goes on does not. */
self.window = self;
self.document = { createElement: function (k) { if (k === 'canvas') return new OffscreenCanvas(1, 1); var f = {}; return { addEventListener: function (e, h) { f[e] = h; }, setAttribute: function (a, v) { this[a] = v; }, go: function () { try { importScripts(this.src); f.load && f.load(); } catch (e) { f.error && f.error(e); } } }; },
  body: { appendChild: function (x) { x.go && setTimeout(function () { x.go(); }, 0); } }, addEventListener: function () {}, removeEventListener: function () {}, getElementById: function () { return null; }, querySelector: function () { return null; } };
importScripts('pose.js');
var A = 64, B = 36, C = 256, c = new OffscreenCanvas(C, C), g = c.getContext('2d', { alpha: false }), s = new OffscreenCanvas(A, B).getContext('2d', { alpha: false, willReadFrequently: true });
var net = null, pts = null, back = null, heat = new Float32Array(A * B), light = 90, turn = 0, last = null, seen = [], held = false;
s.imageSmoothingQuality = 'medium';
async function ready() {
  if (net) return; net = new Pose({ locateFile: function (f) { return f; } }); net.onResults(function (r) { pts = r.poseLandmarks || null; });
  net.setOptions({ modelComplexity: 0, smoothLandmarks: false, enableSegmentation: false, useCpuInference: true, minDetectionConfidence: .5, minTrackingConfidence: .5 }); await net.initialize(); g.fillRect(0, 0, C, C); await net.send({ image: c });
}
/* what moves, as a warmth that fades within a few seconds; the whole picture getting lighter or darker is no movement */
function moves(p) {
  s.drawImage(p, 0, 0, A, B); var d = s.getImageData(0, 0, A, B).data, y = new Float32Array(A * B), sum = 0, i; for (i = 0; i < y.length; i++) { y[i] = d[4 * i] * .3 + d[4 * i + 1] * .6 + d[4 * i + 2] * .1; sum += y[i]; }
  var hot = 0; if (back) { var k = (sum + 1) / (back.sum + 1), dark = Math.max(1, Math.min(3, 90 * y.length / (sum || 1))); if (k > 1.25 || k < .8) { back = { y: y, sum: sum }; heat.fill(0); light = sum / y.length; return 0; }
    for (i = 0; i < y.length; i++) { var m = Math.abs(y[i] - back.y[i] * k) * dark; heat[i] = heat[i] * .8 + (m > 10 ? Math.min(40, m) : 0) * .4; if (heat[i] > 5) hot++; back.y[i] += (y[i] - back.y[i]) * .3; } back.sum = back.sum * .7 + sum * .3; } else back = { y: y, sum: sum };
  light = sum / y.length; return hot;
}
/* the warmest place and how far the warmth around it reaches */
function where() {
  var b = 0, w = -1, i; for (i = 0; i < heat.length; i++) if (heat[i] > b) { b = heat[i]; w = i; } if (b < 5) return null; var x0 = w % A, x1 = x0, y0 = w / A | 0, y1 = y0, more = true;
  while (more) { more = false; for (var y = Math.max(0, y0 - 2); y <= Math.min(B - 1, y1 + 2); y++) for (var x = Math.max(0, x0 - 2); x <= Math.min(A - 1, x1 + 2); x++) if (heat[y * A + x] > 5 && (x < x0 || x > x1 || y < y0 || y > y1)) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); more = true; } }
  return { x: (x0 + x1 + 1) / 2 / A, y: (y0 + y1 + 1) / 2 / B, w: (x1 - x0 + 1) / A, h: (y1 - y0 + 1) / B };
}
/* a person within this square of the picture: where, or null */
async function person(p, W, H, z) {
  g.filter = 'none'; g.fillStyle = '#000'; g.fillRect(0, 0, C, C); if (held) { held = false; await net.send({ image: c }); } /* a black picture makes it forget the last body, so that each look is a new one */
  g.filter = light < 70 ? 'brightness(' + Math.min(3, 90 / Math.max(light, 8)).toFixed(1) + ')' : 'none'; g.drawImage(p, z.x - z.w / 2, z.y - z.w / 2, z.w, z.w, 0, 0, C, C); g.filter = 'none';
  pts = null; await net.send({ image: c }); if (!pts) return null; held = true; var q = pts, v = function (i) { return q[i].visibility; };
  var l = q[11], r = q[12], n = q[0], a = q[23], b = q[24], wide = Math.hypot(l.x - r.x, l.y - r.y), tall = Math.hypot((a.x + b.x - l.x - r.x) / 2, (a.y + b.y - l.y - r.y) / 2);
  /* something small and low that runs by, like a cat, looks like a body without width or arms */
  if (wide < tall * .22 && Math.max(v(13), v(14)) < .9) return null;
  /* both shoulders plainly, and a head or hips with them, in the measures of a body */
  if (Math.min(v(11), v(12)) < .8 || Math.max(v(0), Math.min(v(23), v(24))) < .8 || tall < .05 || wide > tall * 1.6 || (l.y + r.y) / 2 - n.y < 0 && v(0) > .8 && tall > wide * 3) return null;
  var S = [0, 7, 8, 11, 12, 13, 14, 15, 16, 23, 24].filter(function (i) { return v(i) > .5; }), X = S.map(function (i) { return z.x + (q[i].x - .5) * z.w; }), Y = S.map(function (i) { return z.y + (q[i].y - .5) * z.w; }), m = wide * z.w * .4;
  return { x0: Math.min.apply(0, X) - m, x1: Math.max.apply(0, X) + m, y0: Math.min.apply(0, Y) - m, y1: Math.max.apply(0, Y) + m, sure: Math.min(v(11), v(12), v(23), v(24)) > .95 && Math.max(v(13), v(14)) > .7 && wide > tall * .25 };
}
async function again(p, W, H, S, o) {
  var wide = Math.max(o.x1 - o.x0, o.y1 - o.y0), tall = o.y1 - o.y0, X = (o.x0 + o.x1) / 2, Y = (o.y0 + o.y1) / 2;
  for (var i = 0; i < 2; i++) { var q = await person(p, W, H, { x: X, y: Y, w: Math.max(S * .2, wide * (i ? 1.9 : 1.45)) }); if (q && Math.abs((q.x0 + q.x1) / 2 - X) < wide * .4 && Math.abs((q.y0 + q.y1) / 2 - Y) < wide * .4 && q.y1 - q.y0 > tall * .5 && q.y1 - q.y0 < tall * 2) return true; } return false;
}
/* how much of what moves is where the person is */
function warm(o, W, H) { var n = 0; for (var y = 0; y < B; y++) for (var x = 0; x < A; x++) if (heat[y * A + x] > 5) { var X = (x + .5) / A * W, Y = (y + .5) / B * H; if (X > o.x0 && X < o.x1 && Y > o.y0 && Y < o.y1) n++; } return n; }
onmessage = async function (e) {
  var m = e.data, o = null, hot = 0, why = ''; if (m.clear) { back = last = null; heat.fill(0); seen = []; return; }
  try {
    var p = m.pic, W = p.width, H = p.height, S = Math.min(W, H); hot = moves(p);
    if (last && !m.on && m.t - last.t > 7000) last = null;
    if (hot >= 2 || m.on || last) { /* somebody it has just seen is looked for again also when he stands still */
      var was = last;
      await ready(); var h = where(), L = [];
      if (last) L.push({ x: (last.x0 + last.x1) / 2, y: (last.y0 + last.y1) / 2, w: Math.max(S * .3, Math.max(last.x1 - last.x0, last.y1 - last.y0) * 1.7) });
      if (h) { var u = Math.max(h.w * W, h.h * H); L.push({ x: h.x * W, y: h.y * H, w: Math.max(S * .4, u * 1.5) }, { x: h.x * W, y: h.y * H + S * .1, w: Math.max(S * .7, u * 2.2) }); } L.push({ x: W / 2, y: H / 2, w: Math.max(W, H) });
      /* two looks each time, at places that take turns */
      for (var k = 0; k < 2 && !o; k++) o = await person(p, W, H, k === 0 && last ? L[0] : L[turn++ % L.length]);
      /* before anyone is woken up: looked at once more, closely, it has to be the same body again */
      var same = o && was && Math.abs(was.x0 + was.x1 - o.x0 - o.x1) < (was.y1 - was.y0) * 1.2 && Math.abs(was.y0 + was.y1 - o.y0 - o.y1) < (was.y1 - was.y0) * .8;
      if (o && !m.on && !same && !await again(p, W, H, S, o)) { o = null; why = 'not again'; }
      if (o && !m.on && !same && warm(o, W, H) < 2) { o = null; why = 'still'; }
      last = o || (last && m.t - last.t < 7000 ? last : null); if (o) o.t = m.t;
      seen.push([m.t, !!o]); while (m.t - seen[0][0] > 7000) seen.shift();
    }
    p.close(); var n = seen.filter(function (x) { return x[1]; }).length;
    postMessage({ hot: hot, one: !!o, person: !!o && (m.on || n >= 2 || o.sure && light > 40), light: Math.round(light), why: why });
  } catch (x) { try { m.pic.close(); } catch (y) {} postMessage({ bad: String(x && x.message || x).slice(0, 160) }); }
};
