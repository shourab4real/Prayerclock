/* The looking happens here, on a thread of its own: every page of the app shares one other thread, and the music page's wave must not wait for a hand. */
self.window = self;
self.document = { createElement: function (k) { if (k === 'canvas') return new OffscreenCanvas(1, 1); var f = {}; return { addEventListener: function (e, h) { f[e] = h; }, setAttribute: function (a, v) { this[a] = v; }, go: function () { try { importScripts(this.src); f.load && f.load(); } catch (e) { f.error && f.error(e); } } }; },
  body: { appendChild: function (x) { x.go && setTimeout(function () { x.go(); }, 0); } }, addEventListener: function () {}, removeEventListener: function () {}, getElementById: function () { return null; }, querySelector: function () { return null; } };
importScripts('hands.js', 'signs.js');
var W = 1280, H = 720, S = 720, C = 288, crop = new OffscreenCanvas(288, 288), g = crop.getContext('2d', { alpha: false }), small = new OffscreenCanvas(64, 36), s = small.getContext('2d', { alpha: false, willReadFrequently: true });
var net = null, pts = null, back = null, heat = new Float32Array(64 * 36), at = null, way = null, lost = 0, bored = 0, n = 0, stats = { looks: 0, ms: 0, found: 0 };
function say(o) { postMessage({ say: o }); }
var signs = Signs(say);
async function ready() {
  if (net) return; net = new Hands({ locateFile: function (f) { return f; } });
  net.setOptions({ maxNumHands: 1, modelComplexity: 0, minDetectionConfidence: .6, minTrackingConfidence: .5 });
  net.onResults(function (r) { pts = r.multiHandLandmarks && r.multiHandLandmarks[0] || null; }); await net.initialize();
  g.fillStyle = '#432'; g.fillRect(0, 0, C, C); var a = performance.now(); await net.send({ image: crop }); var b = performance.now(); await net.send({ image: crop }); say({ e: 'ready', first: Math.round(b - a), next: Math.round(performance.now() - b) }); pts = null;
}
/* where something has just moved: a hand that goes up always does */
function moved(src) {
  s.drawImage(src, 0, 0, 64, 36); var p = s.getImageData(0, 0, 64, 36).data, N = 64 * 36, sum = 0, i, y = new Float32Array(N); for (i = 0; i < N; i++) { y[i] = p[4 * i] * .3 + p[4 * i + 1] * .6 + p[4 * i + 2] * .1; sum += y[i]; }
  if (back) { var k = sum / (back.sum || 1); for (i = 0; i < N; i++) { var m = Math.abs(y[i] - back.y[i] * k); heat[i] = heat[i] * .955 + (m > 9 ? Math.min(40, m) : 0) * .3; back.y[i] += (y[i] - back.y[i]) * .25; } back.sum = back.sum * .75 + sum * .25; } else back = { y: y, sum: sum };
  return sum / N;
}
/* the warmest places, apart from each other */
function warm(k) {
  var h = heat.slice(), L = []; for (var j = 0; j < k; j++) { var b = 0, w = -1; for (var y = 1; y < 35; y++) for (var x = 1; x < 63; x++) { var i = y * 64 + x, v = h[i] + .5 * (h[i - 1] + h[i + 1] + h[i - 64] + h[i + 64]); if (v > b) { b = v; w = i; } } if (b < 6) break;
    var X = w % 64, Y = w / 64 | 0; L.push({ x: (X + .5) * W / 64, y: (Y + .5) * H / 36 }); for (y = Math.max(0, Y - 5); y < Math.min(36, Y + 6); y++) for (x = Math.max(0, X - 5); x < Math.min(64, X + 6); x++) h[y * 64 + x] = 0; } return L;
}
async function look(src, t) {
  var z, light = moved(src);
  var held = signs.armed();
  if (at && lost < (held ? 3 : 5)) z = at;
  /* lost in the middle of a circle: look around the same place, wider and wider, instead of starting over */
  else if (at && held && lost % 4 !== 3) z = { x: at.x, y: at.y, w: Math.min(S * 1.7, at.w * [1.5, 1, 2.2][lost % 4]) };
  else if (held && at) { var o = warm(1)[0]; z = { x: o ? o.x : at.x, y: o ? o.y : at.y, w: at.w * 1.3 }; }
  else { at = null; var L = warm(3); if (!L.length) { signs.see(t, null); return; } var i = n++ % 7, q = L[(i % 3) % L.length]; z = { x: q.x, y: q.y, w: [330, 330, 330, 190, 190, 620, 1000][i] * S / 720 }; }
  g.fillStyle = '#000'; g.fillRect(0, 0, C, C); g.imageSmoothingQuality = 'high'; g.drawImage(src, z.x - z.w / 2, z.y - z.w / 2, z.w, z.w, 0, 0, C, C);
  var a = performance.now(); await net.send({ image: crop }); if (!pts && held && lost < 3) await net.send({ image: crop }); /* it lets go first and searches the second time */ stats.looks++; stats.ms += performance.now() - a;
  if (!pts) { lost++; if (lost > 40) bored = 0; signs.see(t, null); return; }
  stats.found++; lost = 0;
  /* as the owner sees it: left and right swapped, in the picture's short side */
  var h = pts.map(function (p) { return { x: (W - (z.x + (p.x - .5) * z.w)) / S, y: (z.y + (p.y - .5) * z.w) / S }; });
  var x0 = 9, x1 = -9, y0 = 9, y1 = -9; h.forEach(function (p) { x0 = Math.min(x0, p.x); x1 = Math.max(x1, p.x); y0 = Math.min(y0, p.y); y1 = Math.max(y1, p.y); });
  var cx = W - (x0 + x1) / 2 * S, cy = (y0 + y1) / 2 * S, big = Math.max(x1 - x0, y1 - y0) * S, w = Math.max(120, Math.min(S * 1.7, big * 3.2));
  if (held && at) {
    /* the finder looks for the hand where it was in the last picture. In a circle it never is, so the zoom rides along with it, a step ahead: inside the zoom the hand then hardly moves */
    var q = way, v = q && t - q.t < 260 ? { x: (cx - q.x) / (t - q.t), y: (cy - q.y) / (t - q.t) } : { x: 0, y: 0 }, f = Math.min(200, q ? t - q.t : 0) * .9; way = { t: t, x: cx, y: cy };
    at = { x: cx + v.x * f, y: cy + v.y * f, w: z !== at || w > at.w * 1.35 || w < at.w * .65 ? w : at.w };
  } else {
    way = null;
    /* the zoom stays put until the hand comes near its edge or its size no longer fits, because each jump costs a moment */
    if (!at || Math.abs(cx - at.x) > at.w * .2 || Math.abs(cy - at.y) > at.w * .2 || w > at.w * 1.5 || w < at.w * .6) at = { x: cx, y: cy, w: w };
  }
  signs.see(t, h);
  /* a hand at rest must not keep the eye: after a second it looks around again, and stays only with a hand that means something */
  if (!signs.dull(t)) bored = 0; else { if (!bored) bored = t; if (t - bored > 1000) at = null; }
}
onmessage = async function (e) {
  var m = e.data;
  if (m.fresh) { W = m.fresh[0]; H = m.fresh[1]; S = Math.min(W, H); back = null; heat.fill(0); at = null; lost = 9; return; }
  if (m.end) { at = null; signs.see(m.end, null); return; }
  try { await ready(); if (m.pic) await look(m.pic, m.t); } catch (x) { say({ e: 'bad', why: String(x && x.message || x).slice(0, 160) }); }
  if (m.pic) m.pic.close();
  if (stats.looks >= 100) { say({ e: 'pace', ms: Math.round(stats.ms / stats.looks), found: stats.found }); stats = { looks: 0, ms: 0, found: 0 }; }
  postMessage({ next: 1, near: !!at });
};
