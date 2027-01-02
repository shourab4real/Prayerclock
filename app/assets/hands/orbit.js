/* Finds what goes around in a circle, anywhere in the picture, near or far. Every camera picture is compared with the one a moment before; for each little window, at four sizes, it works out which way things
   move there. Something that goes in a circle moves in a direction that turns steadily: right, down, left, up. Waving goes to and fro, walking goes one way: neither turns.
   GAPS: how far apart (ms) the two pictures are, for each size: the finest looks for small steps, the coarse ones for big, quick circles, which would be too far along otherwise.
   The sums over all points are made by move.wasm (from tools/move.ts), everything after that here. */
function Orbit(move, W0, H0) {
  var F = Math.max(1, Math.round(Math.max(W0, H0) / 640)), W = Math.floor(W0 / F), H = Math.floor(H0 / F), C = 8, R = 2, KEEP = 96, KC = 500, LAG = 130, GAPS = [60, 40, 30, 30], LV = [], times = [], n = 0, last = 0, m = move.exports; m.reset();
  var plane = m.take(Math.ceil(W0 * H0 * 1.5) + 65536), tmp = m.take(W0 * 2 + 64), l, k;
  for (l = 0; l < 4; l++) { var w = W >> l, h = H >> l, nx = w / C | 0, ny = h / C | 0, N = nx * ny, P = []; for (k = 0; k < 10; k++) P.push(m.take(w * h * 4 + 64)); var act = m.take(w * h * 4 + 64), s = m.take(N * 24);
    LV.push({ l: l, w: w, h: h, nx: nx, ny: ny, N: N, pics: P, act: act, sp: s, b: new Float32Array(N * 6), vx: [], vy: [], C: new Float32Array(N), P: new Float32Array(N), E: new Float32Array(N), M: new Float32Array(N), slow: new Float32Array(N), floor: 1, all: 0, busy: 0 }); for (k = 0; k < KEEP; k++) { LV[l].vx.push(new Float32Array(N)); LV[l].vy.push(new Float32Array(N)); } }
  LV.forEach(function (L) { new Uint8Array(m.memory.buffer, L.act, L.w * L.h * 4).fill(0); L.s = new Float32Array(m.memory.buffer, L.sp, L.N * 6); }); var t = new Float32Array(LV[0].N * 6);
  /* the brightness is in the first plane already (frame), or put there in any size that fits (stride: bytes in one line); t: ms */
  function see(t, stride) { var slot = n % 10; m.small(plane, stride || W0, F, W, H, LV[0].pics[slot], tmp); go(t, slot); }
  /* for tests: a picture that is small already */
  function put(g, t) { var slot = n % 10; new Float32Array(m.memory.buffer, LV[0].pics[slot], W * H).set(g); go(t, slot); }
  function go(t, slot) {
    var l, dt = Math.min(200, t - last) || 33; last = t; times[n % KEEP] = t; for (l = 1; l < 4; l++) m.half(LV[l - 1].pics[slot], LV[l - 1].w, LV[l].pics[slot], LV[l].w, LV[l].h);
    /* the pictures to compare with, one for each size */
    var kA = 1 - Math.exp(-dt / 500), kC = 1 - Math.exp(-dt / KC), lag = 1, most = 1, bk = []; for (l = 0; l < 4; l++) { var back = 1; while (back < 8 && back < n && t - times[(n - back + KEEP) % KEEP] < GAPS[l]) back++; bk.push(back); most = Math.max(most, back); } if (n < most + 1) { n++; return; }
    while (lag < KEEP - 2 && lag < n - most && t - times[(n - lag + KEEP) % KEEP] < LAG) lag++;
    for (l = 0; l < 4; l++) level(LV[l], slot, (n - bk[l]) % 10, t - times[(n - bk[l] + KEEP) % KEEP], kA, kC, n % KEEP, (n - lag + KEEP) % KEEP, 1 << l); n++;
  }
  function level(L, slot, rs, rt, kA, kC, at, bt, unit) {
    var nx = L.nx, ny = L.ny, N = L.N, s = L.s, b = L.b, x, y, i, j, k, sum, o; L.floor = L.floor * .8 + .2 * m.middle(L.act, L.w * L.h); var nf = L.floor;
    m.squares(L.pics[slot], L.pics[rs], L.act, L.w, nx, ny, kA, nf * 1.45 + .5, 1 / (nf * .9 + .8), L.sp);
    /* windows of five by five little squares */
    for (y = 0; y < ny; y++) for (k = 0; k < 6; k++) { sum = 0; o = y * nx * 6 + k; for (x = 0; x < Math.min(nx, R); x++) sum += s[o + x * 6]; for (x = 0; x < nx; x++) { if (x + R < nx) sum += s[o + (x + R) * 6]; if (x - R - 1 >= 0) sum -= s[o + (x - R - 1) * 6]; t[o + x * 6] = sum; } }
    for (x = 0; x < nx; x++) for (k = 0; k < 6; k++) { sum = 0; o = x * 6 + k; for (y = 0; y < Math.min(ny, R); y++) sum += t[y * nx * 6 + o]; for (y = 0; y < ny; y++) { if (y + R < ny) sum += t[(y + R) * nx * 6 + o]; if (y - R - 1 >= 0) sum -= t[(y - R - 1) * nx * 6 + o]; b[y * nx * 6 + o] = sum; } }
    /* movement that has gone on for long (a fan, a television) does not count as the movement in the room */
    var al = 0, busy = 0, kS = Math.min(.05, kC * .05), vx = L.vx[at], vy = L.vy[at], ux = L.vx[bt], uy = L.vy[bt], sc = -4 * unit * 1000 / rt; for (i = 0; i < N; i++) { var e = s[i * 6 + 5]; L.slow[i] += kS * (e - L.slow[i]); e -= 1.6 * L.slow[i]; if (e > 0) al += e; if (e > 24) busy++; }
    L.busy += kC * (busy / N - L.busy); L.all += kC * (al - L.all);
    for (i = 0, j = 0; i < N; i++, j += 6) { var xx = b[j], xy = b[j + 1], yy = b[j + 2], tr = xx + yy, X = 0, Y = 0; if (tr > 60) { var la = tr * .03 + 40 * nf; xx += la; yy += la; var D = sc / (xx * yy - xy * xy); X = (yy * b[j + 3] - xy * b[j + 4]) * D; Y = (xx * b[j + 4] - xy * b[j + 3]) * D; }
      vx[i] = X; vy[i] = Y; L.C[i] += kC * (ux[i] * Y - uy[i] * X - L.C[i]); L.P[i] += kC * (X * X + Y * Y - L.P[i]); L.M[i] += kC * (b[j + 5] - L.M[i]); }
  }
  /* the places where something seems to go around: the best of each size, near and far */
  function places(k, least) {
    var out = []; LV.forEach(function (L) { var un = 1 << L.l, p0 = 90 * un * un, all = []; for (var i = 0; i < L.N; i++) { var P = L.P[i]; if (P < p0 * .3) continue; var q = L.C[i] / (P + p0), Q = Math.abs(q); if (Q < least) continue; var a = Math.min(1, L.M[i] / (L.all + 1e-6)); if (a < .04) continue; all.push({ l: L.l, i: i, x: (i % L.nx + .5) * C * un, y: ((i / L.nx | 0) + .5) * C * un, r: (R + .5) * C * un, q: q, a: a, s: Q * Math.sqrt(Math.min(.6, a)) * Math.min(1, Math.sqrt(P) / (30 * un)), v: Math.sqrt(P) }); }
      all.sort(function (a, b) { return b.s - a.s; }); for (var j = 0, c = 0; j < all.length && c < k; j++) { var o = all[j]; if (out.every(function (u) { return u.l !== o.l || Math.hypot(u.x - o.x, u.y - o.y) > o.r * .7; })) { out.push(o); c++; } } });
    return out.sort(function (a, b) { return b.s - a.s; });
  }
  /* the way it went over the last ms: steps added up, from all the windows around it that turn the same way (a hand fills more than one) */
  function path(p, ms) {
    var L = LV[p.l], X = p.i % L.nx, Y = p.i / L.nx | 0, sg = p.q > 0 ? 1 : -1, V = [], sum = 0; for (var y = Math.max(0, Y - 2); y <= Math.min(L.ny - 1, Y + 2); y++) for (var x = Math.max(0, X - 2); x <= Math.min(L.nx - 1, X + 2); x++) { var i = y * L.nx + x, q = sg * L.C[i] / (L.P[i] + 90 * (1 << 2 * p.l)); if (q > Math.abs(p.q) * .5) { var w = q * L.M[i]; V.push(i, w); sum += w; } }
    if (!sum) return []; var O = [], px = 0, py = 0, a = Math.min(n - 1, KEEP - 1); while (a > 1 && times[(n - 1) % KEEP] - times[(n - a + KEEP) % KEEP] > ms) a--;
    for (; a >= 1; a--) { var k = (n - a + KEEP) % KEEP, pk = (k + KEEP - 1) % KEEP, d = (times[k] - times[pk]) / 1000, vx = L.vx[k], vy = L.vy[k], u = 0, v = 0; if (!(d > 0 && d < .3)) d = .03; for (var j = 0; j < V.length; j += 2) { u += vx[V[j]] * V[j + 1]; v += vy[V[j]] * V[j + 1]; } px += u / sum * d; py += v / sum * d; O.push({ t: times[k], x: px, y: py }); } return O;
  }
  /* how well a steady turning fits the last ms of such a way; null when there is too little of it */
  var wt = new Float64Array(m.memory.buffer, m.wayT(), 128), wx = new Float64Array(m.memory.buffer, m.wayX(), 128), wy = new Float64Array(m.memory.buffer, m.wayY(), 128), wo = new Float64Array(m.memory.buffer, m.wayO(), 8);
  function turning(O, t, ms, turns) { var a = 0; while (a < O.length && t - O[a].t > ms) a++; var N = O.length - a; if (N < 6) return null; var c = (O[a].t + O[O.length - 1].t) / 2; for (var i = 0; i < N; i++) { var o = O[a + i]; wt[i] = (o.t - c) / 1000; wx[i] = o.x; wy[i] = o.y; } if (!m.turning(N, turns || .5, 20)) return null; return { fit: wo[0], round: wo[1], turns: wo[2], dir: wo[3], size: wo[4], end: wo[5], drift: wo[6], w: wo[7] }; }
  return { see: see, put: put, places: places, path: path, turning: turning, LV: LV, W: W, H: H, F: F, plane: function () { return new Uint8Array(m.memory.buffer, plane, Math.ceil(W0 * H0 * 1.5) + 65536); }, stat: function () { return [LV[0].floor, LV[0].busy, LV[1].busy, LV[2].busy, LV[3].busy]; } };
}
if (typeof module !== 'undefined') module.exports = Orbit;
