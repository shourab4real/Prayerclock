/* Says how sure it is that somebody is drawing a circle right now, and which way around. It learned that from thousands of circles of recorded people, near and far, slow and quick, in bright and dark pictures,
   and from hours of everyday movement that is none (talking with the hands, walking, dancing, getting dressed, a fan, a television). It sees what orbit.js measured, in all four sizes at once, and goes through
   two hundred and fifty small trees of questions about it; the sum of their answers is its word. */
function Judge(K) {
  var F = new Int16Array(K.f), V = new Float64Array(K.v), R = new Uint16Array(K.r), T = K.t, x = new Float64Array(146), lim = function (v, a, b) { return v < a ? a : v > b ? b : v; };
  function word() { var s = K.base; for (var k = 0; k < T.length; k++) { var i = T[k]; while (F[i] >= 0) i += x[F[i]] <= V[i] ? 1 : R[i]; s += V[i]; } return 1 / (1 + Math.exp(-s)); }
  /* L: the places, each {l, q, a, v, F}; F: for each length of time what turning() says, or 0; st: orbit's stat(); d: +1 or -1, the way around that is asked for */
  function judge(L, st, d) {
    x.fill(0); var any = 0, i, k;
    for (i = 0; i < L.length; i++) { var p = L[i], l = p.l, un = 1 << l, b = l * 35; if (p.q * d < 0) { x[b + 34] = Math.max(x[b + 34], Math.abs(p.q)); continue; } if (x[b]) continue; any = 1; x[b] = 1; x[b + 1] = Math.abs(p.q); x[b + 2] = p.a; x[b + 3] = Math.log1p(p.v / un) / 5;
      for (k = 0; k < p.F.length; k++) { var r = p.F[k], c = b + 4 + k * 6; if (r) { x[c] = Math.max(0, (r.fit - .5) * 2); x[c + 1] = r.round; x[c + 2] = lim(r.turns * r.dir * d, -4, 4) / 2; x[c + 3] = Math.min(2, r.end) / 2; x[c + 4] = Math.min(4, r.drift) / 4; x[c + 5] = Math.log1p(r.size / un) / 3; } } }
    if (!any) return 0; x[140] = Math.log1p(st[0]) / 2; for (k = 1; k < 5; k++) x[140 + k] = Math.sqrt(st[k]); x[145] = 1; return word();
  }
  judge.test = function (v) { x.set(v); return word(); }; return judge;
}
if (typeof module !== 'undefined') module.exports = Judge;
