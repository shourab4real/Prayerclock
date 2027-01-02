/* The looking happens here, on a thread of its own: every page of the app shares one other thread, and nothing there should wait for a picture. The camera's pictures come straight to this place, are
   looked at once and dropped. Nothing is kept and nothing leaves the tablet. */
importScripts('orbit.js', 'judge.js', 'learned.js', 'signs.js');
var code = fetch('move.wasm').then(function (r) { return r.arrayBuffer(); }).then(function (b) { return WebAssembly.compile(b); });
var judge = Judge(LEARNED), O = null, signs = null, size = '', run = 0, home = null, teaching = false, last = -1e9, cost = 0, still = 0, beat = 0, sum = { n: 0, from: 0, starts: 0 }, cv = null, g = null;
function say(o) { if (o.e === 'armed') sum.starts++; postMessage({ say: o }); }
/* a new start: the pictures may have another size, and their clock starts over */
async function fresh(w, h) { O = Orbit(await WebAssembly.instantiate(await code, {}), w, h); signs = Signs(O, judge, say); signs.learn(home); if (teaching) signs.teach(true); size = w + 'x' + h; last = -1e9; still = 0; }
/* As many pictures as the camera gives (up to 30 a second), fewer when nothing moves or when the tablet is slow */
function early(t) { var quiet = signs && !signs.on() && !teaching && still > 60, gap = cost > 45 ? 95 : cost > 22 || quiet ? 58 : 28; return t - last < gap; }
/* f: a picture from the camera, or a small one drawn by the page; t: ms */
async function picture(f, t, w, h) {
  if (early(t)) return; var a = performance.now(), stride, k;
  if (f.copyTo && /^(NV12|I420)$/.test(f.format)) { if (size !== w + 'x' + h) await fresh(w, h); stride = (await f.copyTo(O.plane().subarray(0, f.allocationSize())))[0].stride; }
  else { k = Math.max(1, Math.max(w, h) / 640); var x = Math.round(w / k), y = Math.round(h / k); if (size !== x + 'x' + y) await fresh(x, y); if (!cv || cv.width !== x || cv.height !== y) { cv = new OffscreenCanvas(x, y); g = cv.getContext('2d', { alpha: false, willReadFrequently: true }); g.imageSmoothingQuality = 'medium'; }
    g.drawImage(f, 0, 0, x, y); var p = g.getImageData(0, 0, x, y).data, q = O.plane(), n = x * y; for (var i = 0, j = 0; i < n; i++, j += 4) q[i] = (p[j] * 77 + p[j + 1] * 151 + p[j + 2] * 28) >> 8; stride = x; }
  last = t; O.see(t, stride); signs.see(t); var s = O.stat(); still = Math.max(s[1], s[2], s[3]) > .004 ? 0 : still + 1;
  var b = performance.now(); cost += (b - a - cost) * (cost ? .05 : 1); sum.n++; if (b - beat > 700) { beat = b; postMessage({ beat: 1 }); }
  if (!sum.from) sum.from = b; else if (b - sum.from > 15000) { say({ e: 'pace', ms: Math.round(cost), every: Math.round((b - sum.from) / sum.n), found: sum.starts, size: size }); sum = { n: 0, from: b, starts: 0 }; }
}
async function read(stream) {
  var me = ++run, r = stream.getReader(), x; size = '';
  try { while (me === run && !(x = await r.read()).done) { var f = x.value; try { if (me === run) await picture(f, f.timestamp / 1000, f.visibleRect ? f.visibleRect.width : f.displayWidth, f.visibleRect ? f.visibleRect.height : f.displayHeight); } finally { f.close(); } } } catch (e) { bad(e); }
  try { r.cancel(); } catch (e) {}
}
function bad(e) { say({ e: 'bad', why: String(e && e.message || e).slice(0, 160) }); }
function end() { run++; if (signs) signs.end(last); size = ''; cost = 0; sum = { n: 0, from: 0, starts: 0 }; }
onmessage = async function (e) {
  var m = e.data;
  if (m.frames) return read(m.frames);
  if (m.home !== undefined) { home = m.home; if (signs) signs.learn(home); return; }
  if (m.lesson !== undefined) { teaching = m.lesson; if (signs) signs.teach(teaching); return; }
  if (m.end) return end();
  if (m.pic) { try { await picture(m.pic, m.t, m.pic.width, m.pic.height); } catch (x) { bad(x); } m.pic.close(); postMessage({ next: 1 }); }
};
