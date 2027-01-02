// The heavy part of watching the movement (orbit.js): makes the picture small, and adds up how each little square changes. Same sums as the plain version, four points at a time.
let top: usize = 0;
export function reset(): void { top = __heap_base; }
export function take(bytes: i32): usize { const p = (top + 15) & ~15; top = p + <usize>bytes; const need = <i32>((top + 65535) >>> 16) - memory.size(); if (need > 0) memory.grow(need); return p; }
// y: the brightness plane, W0 wide (stride in bytes); every f x f points become one; out: float, w x h. tmp: W0 * 2 bytes
export function small(y: usize, stride: i32, f: i32, w: i32, h: i32, out: usize, tmp: usize): void {
  const n = w * f, k: f32 = <f32>1.0 / <f32>(f * f);
  for (let r = 0; r < h; r++) {
    memory.fill(tmp, 0, <usize>(n * 2 + 32));
    for (let q = 0; q < f; q++) { let p = y + <usize>((r * f + q) * stride); let x = 0; for (; x + 16 <= n; x += 16) { const v = v128.load(p + x), t = tmp + <usize>(x * 2); v128.store(t, i16x8.add(v128.load(t), i16x8.extend_low_i8x16_u(v))); v128.store(t, i16x8.add(v128.load(t, 16), i16x8.extend_high_i8x16_u(v)), 16); } for (; x < n; x++) { const t = tmp + <usize>(x * 2); store<u16>(t, load<u16>(t) + <u16>load<u8>(p + x)); } }
    let o = out + <usize>(r * w * 4), t = tmp;
    if (f == 3) for (let x = 0; x < w; x++) { store<f32>(o, <f32>(<i32>load<u16>(t) + <i32>load<u16>(t, 2) + <i32>load<u16>(t, 4)) * k); t += 6; o += 4; }
    else if (f == 2) for (let x = 0; x < w; x++) { store<f32>(o, <f32>(<i32>load<u16>(t) + <i32>load<u16>(t, 2)) * k); t += 4; o += 4; }
    else if (f == 1) for (let x = 0; x < w; x++) { store<f32>(o, <f32>load<u16>(t)); t += 2; o += 4; }
    else for (let x = 0; x < w; x++) { let s = 0; for (let q = 0; q < f; q++) { s += <i32>load<u16>(t); t += 2; } store<f32>(o, <f32>s * k); o += 4; }
  }
}
// half as big
export function half(a: usize, aw: i32, b: usize, bw: i32, bh: i32): void {
  const q = f32x4.splat(0.25);
  for (let y = 0; y < bh; y++) { let u = a + <usize>(2 * y * aw * 4), v = u + <usize>(aw * 4), o = b + <usize>(y * bw * 4); let x = 0;
    for (; x + 4 <= bw; x += 4) { const s0 = f32x4.add(v128.load(u), v128.load(v)), s1 = f32x4.add(v128.load(u, 16), v128.load(v, 16)); v128.store(o, f32x4.mul(f32x4.add(v128.shuffle<f32>(s0, s1, 0, 2, 4, 6), v128.shuffle<f32>(s0, s1, 1, 3, 5, 7)), q)); u += 32; v += 32; o += 16; }
    for (; x < bw; x++) { store<f32>(o, (load<f32>(u) + load<f32>(u, 4) + load<f32>(v) + load<f32>(v, 4)) * <f32>0.25); u += 8; v += 8; o += 4; } }
}
// one size: a = now, r = a moment ago, act = how much each point has been changing; s = six sums for each square of 8 x 8
export function squares(a: usize, r: usize, act: usize, w: i32, nx: i32, ny: i32, kA: f32, lo: f32, hi: f32, s: usize): void {
  memory.fill(s, 0, <usize>(nx * ny * 24));
  const KA = f32x4.splat(kA), LO = f32x4.splat(lo), HI = f32x4.splat(hi), ONE = f32x4.splat(1), W4: usize = <usize>(w * 4), first = i32x4(0, -1, -1, -1), last = i32x4(-1, -1, -1, 0), full = i32x4.splat(-1);
  for (let y = 1; y < ny * 8 - 1; y++) {
    let p: usize = <usize>(y * w * 4), c = s + <usize>((y >> 3) * nx * 24);
    for (let x = 0; x < nx; x++) {
      let s0 = f32x4.splat(0), s1 = s0, s2 = s0, s3 = s0, s4 = s0, s5 = s0, some = false;
      for (let q = 0; q < 2; q++) {
        const d = f32x4.sub(v128.load(a + p), v128.load(r + p)), m = f32x4.abs(d); let e = v128.load(act + p); e = f32x4.add(e, f32x4.mul(f32x4.sub(m, e), KA)); v128.store(act + p, e);
        let g = f32x4.gt(e, LO); if (x == 0 && q == 0) g = v128.and(g, first); else if (x == nx - 1 && q == 1) g = v128.and(g, last);
        if (v128.any_true(g)) { some = true;
          const f = v128.and(g, f32x4.min(ONE, f32x4.mul(f32x4.sub(e, LO), HI)));
          const gx = f32x4.add(f32x4.sub(v128.load(a + p + 4), v128.load(a + p - 4)), f32x4.sub(v128.load(r + p + 4), v128.load(r + p - 4))), gy = f32x4.add(f32x4.sub(v128.load(a + p + W4), v128.load(a + p - W4)), f32x4.sub(v128.load(r + p + W4), v128.load(r + p - W4)));
          const fx = f32x4.mul(f, gx), fy = f32x4.mul(f, gy);
          s0 = f32x4.add(s0, f32x4.mul(fx, gx)); s1 = f32x4.add(s1, f32x4.mul(fx, gy)); s2 = f32x4.add(s2, f32x4.mul(fy, gy)); s3 = f32x4.add(s3, f32x4.mul(fx, d)); s4 = f32x4.add(s4, f32x4.mul(fy, d)); s5 = f32x4.add(s5, f32x4.mul(f, m)); }
        p += 16;
      }
      if (some) { add(c, s0); add(c + 4, s1); add(c + 8, s2); add(c + 12, s3); add(c + 16, s4); add(c + 20, s5); }
      c += 24;
    }
  }
}
// @ts-ignore: decorator
@inline function add(p: usize, v: v128): void { store<f32>(p, load<f32>(p) + f32x4.extract_lane(v, 0) + f32x4.extract_lane(v, 1) + f32x4.extract_lane(v, 2) + f32x4.extract_lane(v, 3)); }
// the middle value of some three thousand points
const H = memory.data(4 * 1024, 16);
export function middle(act: usize, n: i32): f32 {
  memory.fill(H, 0, 4096); const st = max(1, n / 3001); let c = 0; for (let i = st >> 1; i < n; i += st) { let b = <i32>(load<f32>(act + <usize>(i * 4)) * 40.0); if (b > 1023) b = 1023; const p = H + <usize>(b * 4); store<i32>(p, load<i32>(p) + 1); c++; }
  let k = 0; for (let b = 0; b < 1024; b++) { const m = load<i32>(H + <usize>(b * 4)); if (k + m > c >> 1) return (<f32>b + <f32>((c >> 1) - k) / <f32>m) / 40.0; k += m; } return 25.6;
}
// The steady turning that fits a way best (turning in signs.js tells what it means). In: T, X, Y at WT, WX, WY (f64, up to 128). Out at WO: fit, round, turns, dir, size, end, drift, w
const WT = memory.data(128 * 8, 16), WX = memory.data(128 * 8, 16), WY = memory.data(128 * 8, 16), WC = memory.data(128 * 8, 16), WS = memory.data(128 * 8, 16), WO = memory.data(8 * 8, 16), WA = memory.data(4 * 6 * 8, 16), SX = memory.data(4 * 8, 16), SY = memory.data(4 * 8, 16), BX = memory.data(4 * 8, 16), BY = memory.data(4 * 8, 16);
export function wayT(): usize { return WT; } export function wayX(): usize { return WX; } export function wayY(): usize { return WY; } export function wayO(): usize { return WO; }
// @ts-ignore: decorator
@inline function A(i: i32, j: i32): usize { return WA + <usize>((i * 6 + j) * 8); }
// @ts-ignore: decorator
@inline function at(p: usize, i: i32): f64 { return load<f64>(p + <usize>(i << 3)); }
// @ts-ignore: decorator
@inline function put(p: usize, i: i32, v: f64): void { store<f64>(p + <usize>(i << 3), v); }
// places, drift and swing for one speed w; the error, or -1
function solve(n: i32, k: i32, w: f64): f64 {
  memory.fill(WA, 0, 4 * 6 * 8);
  let s01 = 0.0, s02 = 0.0, s03 = 0.0, s11 = 0.0, s12 = 0.0, s13 = 0.0, s22 = 0.0, s23 = 0.0, s33 = 0.0, x0 = 0.0, x1 = 0.0, x2 = 0.0, x3 = 0.0, y0 = 0.0, y1 = 0.0, y2 = 0.0, y3 = 0.0;
  /* cos and sin of even steps would be quicker, but the pictures do not come evenly */
  for (let m = 0; m < n; m++) { const t = at(WT, m), x = at(WX, m), y = at(WY, m); s01 += t; s11 += t * t; x0 += x; x1 += t * x; y0 += y; y1 += t * y; if (k == 4) { const c = Math.cos(w * t), s = Math.sin(w * t); put(WC, m, c); put(WS, m, s); s02 += c; s03 += s; s12 += t * c; s13 += t * s; s22 += c * c; s23 += c * s; s33 += s * s; x2 += c * x; x3 += s * x; y2 += c * y; y3 += s * y; } }
  store<f64>(A(0, 0), <f64>n); store<f64>(A(0, 1), s01); store<f64>(A(1, 0), s01); store<f64>(A(1, 1), s11); store<f64>(A(0, k), x0); store<f64>(A(1, k), x1); store<f64>(A(0, k + 1), y0); store<f64>(A(1, k + 1), y1);
  if (k == 4) { store<f64>(A(0, 2), s02); store<f64>(A(2, 0), s02); store<f64>(A(0, 3), s03); store<f64>(A(3, 0), s03); store<f64>(A(1, 2), s12); store<f64>(A(2, 1), s12); store<f64>(A(1, 3), s13); store<f64>(A(3, 1), s13); store<f64>(A(2, 2), s22); store<f64>(A(2, 3), s23); store<f64>(A(3, 2), s23); store<f64>(A(3, 3), s33); store<f64>(A(2, 4), x2); store<f64>(A(3, 4), x3); store<f64>(A(2, 5), y2); store<f64>(A(3, 5), y3); }
  for (let i = 0; i < k; i++) { let p = i; for (let j = i + 1; j < k; j++) if (Math.abs(load<f64>(A(j, i))) > Math.abs(load<f64>(A(p, i)))) p = j; if (p != i) for (let j = 0; j < k + 2; j++) { const q = load<f64>(A(i, j)); store<f64>(A(i, j), load<f64>(A(p, j))); store<f64>(A(p, j), q); }
    const d = load<f64>(A(i, i)); if (Math.abs(d) < 1e-7) return -1; for (let j = 0; j < k; j++) if (j != i) { const f = load<f64>(A(j, i)) / d; for (let m = i; m < k + 2; m++) store<f64>(A(j, m), load<f64>(A(j, m)) - f * load<f64>(A(i, m))); } }
  for (let i = 0; i < k; i++) { put(SX, i, load<f64>(A(i, k)) / load<f64>(A(i, i))); put(SY, i, load<f64>(A(i, k + 1)) / load<f64>(A(i, i))); }
  let e = 0.0; for (let m = 0; m < n; m++) { const t = at(WT, m); let u = at(SX, 0) + t * at(SX, 1) - at(WX, m), v = at(SY, 0) + t * at(SY, 1) - at(WY, m); if (k == 4) { const c = at(WC, m), s = at(WS, m); u += c * at(SX, 2) + s * at(SX, 3); v += c * at(SY, 2) + s * at(SY, 3); } e += u * u + v * v; } return e;
}
export function turning(n: i32, turns: f64, most: f64): i32 {
  const span = at(WT, n - 1) - at(WT, 0); if (span < 0.3) return 0; const gap = span / <f64>(n - 1), base = solve(n, 2, 0); let err = -1.0, w0 = 0.0; const lo = Math.max(2.3, turns * 2 * Math.PI / span), hi = Math.min(most, 2.6 / gap);
  for (let w = lo; w <= hi; w *= 1.13) { const e = solve(n, 4, w); if (e >= 0 && (err < 0 || e < err)) { err = e; w0 = w; memory.copy(BX, SX, 32); memory.copy(BY, SY, 32); } } if (err < 0) return 0;
  const c = w0; for (let q = 0; q < 4; q++) { const f = q == 0 ? 1 / 1.065 : q == 1 ? 1.065 : q == 2 ? 1 / 1.03 : 1.03, w = c * f; if (w < lo * .999 || w > hi * 1.01) continue; const e = solve(n, 4, w); if (e >= 0 && e < err) { err = e; w0 = w; memory.copy(BX, SX, 32); memory.copy(BY, SY, 32); } }
  const x2 = at(BX, 2), x3 = at(BX, 3), y2 = at(BY, 2), y3 = at(BY, 3), D = x2 * y3 - x3 * y2, E = x2 * x2 + x3 * x3 + y2 * y2 + y3 * y3, size = Math.sqrt(E / 2); let b = base / <f64>(2 * n - 4); if (b == 0) b = 1e-9;
  let off = 0.0; for (let m = n - 2; m < n; m++) { const t = at(WT, m), cc = Math.cos(w0 * t), s = Math.sin(w0 * t), u = at(BX, 0) + t * at(BX, 1) + cc * x2 + s * x3 - at(WX, m), v = at(BY, 0) + t * at(BY, 1) + cc * y2 + s * y3 - at(WY, m); off += Math.sqrt(u * u + v * v); }
  put(WO, 0, 1 - err / <f64>max(1, 2 * n - 9) / b); put(WO, 1, 2 * Math.abs(D) / (E == 0 ? 1e-9 : E)); put(WO, 2, w0 * span / 2 / Math.PI); put(WO, 3, D > 0 ? 1 : -1); put(WO, 4, size); put(WO, 5, off / 2 / (size == 0 ? 1e-9 : size)); put(WO, 6, Math.sqrt(at(BX, 1) * at(BX, 1) + at(BY, 1) * at(BY, 1)) * 2 * Math.PI / w0 / (size == 0 ? 1e-9 : size)); put(WO, 7, w0); return 1;
}
