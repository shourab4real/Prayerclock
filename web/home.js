/* Apple Home devices. Not on Android; kept so the pages stay the same as on the iPad. */
var Home = (function () {
  var s = { hide: {} }, L = [], state = '', wait = {}, last = 0, changed = function () {};
  try { var o = JSON.parse(localStorage.getItem('home')); if (o && o.hide) s = o; } catch (e) {}
  function save() { try { localStorage.setItem('home', JSON.stringify(s)); } catch (e) {} }
  function key(n) { return String(n).toLowerCase().replace(/[^a-z0-9\u00c0-\uffff]+/g, ''); }
  /* a Kasa or Dreo switch that is also in Apple Home is shown once */
  function twin(d) { var k = key(d.name); return Kasa.list().concat(Dreo.list()).some(function (x) { return !x.off && key(x.name) === k; }); }
  function hidden(d) { var h = s.hide[d.key]; return h === undefined ? !/garage|lock/.test(d.kind) && ( /^\s*(always\s*on|dimmer\s*switch)/i.test(d.name) || twin(d)) : h; }
  return {
    /* from the app: the whole list, or why there is none */
    push: function (why, list) {
      state = why; var old = {}; L.forEach(function (d) { old[d.key] = d; });
      L = (list || []).map(function (n) { var d = old[n.key] || n; for (var k in n) if (!(d.busy && k === 'on')) d[k] = n[k]; d.home = true; return d; });
      changed();
    },
    done: function (id, e) { var f = wait[id]; delete wait[id]; if (f) f(e ? { msg: e } : null); },
    onchange: function (f) { changed = f; }, state: function () { return state; },
    all: function () { return L; }, list: function () { return L.filter(function (d) { return !hidden(d); }); }, hidden: hidden,
    hide: function (d) { s.hide[d.key] = !hidden(d); save(); },
    set: function (d, on, done) {
      var id = ++last, t = setTimeout(function () { Home.done(id, d.name + ' did not answer.'); }, d.kind ? 70000 : 12000); /* time to use Touch ID */
      wait[id] = function (e) { clearTimeout(t); if (!e && !d.kind) { d.on = on; d.off = false; } done(e); };
      PAD.send({ act: 'homeSet', id: id, key: d.key, on: on });
    },
    refresh: function () { PAD.send({ act: 'homeRefresh' }); }
  };
})();
