# test build only: the finder tells what it sees at every look, and shows a small picture of it now and then
p='app/assets/hands/look.js';s=open(p).read()
def r(a,c):
    global s
    assert s.count(a)==1,a; s=s.replace(a,c)
r("  if (!pts) { lost++;","""  if (stats.pic === undefined || t - (self.lastPic || 0) > 1500) { stats.pic = 1; self.lastPic = t; var c2 = new OffscreenCanvas(96, 96); c2.getContext('2d').drawImage(crop, 0, 0, 96, 96); var b = await c2.convertToBlob({ type: 'image/jpeg', quality: .5 }), u = new Uint8Array(await b.arrayBuffer()), q9 = ''; u.forEach(function (x) { q9 += String.fromCharCode(x); }); console.log('PIC ' + Math.round(t) + ' ' + btoa(q9)); }
  if (!pts) { console.log('LOOK ' + Math.round(t) + ' none ' + [z.x, z.y, z.w].map(Math.round) + ' ' + Math.round(performance.now() - a)); lost++;""")
r("  signs.see(t, h);\n","  console.log('LOOK ' + Math.round(t) + ' hand ' + [z.x, z.y, z.w].map(Math.round) + ' ' + Math.round(performance.now() - a) + ' ai ' + pointing(h).toFixed(2) + ' tip ' + h[8].x.toFixed(3) + ',' + h[8].y.toFixed(3) + ' size ' + Math.hypot(h[0].x - h[9].x, h[0].y - h[9].y).toFixed(3) + ' moved ' + (mv ? Math.round(mv.x) + ',' + Math.round(mv.y) : '-'));\n  signs.see(t, h);\n")
r("var signs = Signs(say);","var signs = Signs(function (o) { if (o.e !== 'hold') console.log('SIGN ' + JSON.stringify(o)); say(o); });")
open(p,'w').write(s)
