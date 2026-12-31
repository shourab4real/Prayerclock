/* Away mode: this tablet's front camera looks after the room while the owner is out (Guard.java). It is turned on from his phone; here is only its row in Settings, behind the PIN. */
var Guard = (function () {
  var s = { linked: false, on: '' }, keys = [];
  function send(o) { o.act = 'guard'; PAD.send(o); }
  return {
    push: function (o) { s = o; }, state: function () { return s; }, send: send,
    key: function (k) { keys.splice(0).forEach(function (f) { f(k); }); }, open: function (f) { keys.push(f); send({ do: 'key' }); },
    row: function () { return ['Away mode', s.on ? 'On since ' + s.on + '. Turn off' : s.linked ? 'Off. Turn it on from your phone' : 'Set it up on your phone', function () { if (s.on) { send({ do: 'off' }); s.on = ''; } else PAD.last = ''; }]; }
  };
})();
