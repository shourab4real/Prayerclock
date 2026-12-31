/* Ask the clock. The tablet turns speech into words; this works out what was meant, does it, and answers. */
var Voice = (function () {
  var $ = function (i) { return document.getElementById(i); }, B = document.body, env = null, pending = null, gone, miss = '', first = false, tail = null, still, teach = null, calledAt = 0, until = 0, WAIT = 15000, /* how long it waits for a request after it said yes */ voices = [], busy = false;
  /* its name, what it calls the owner, whether it waits for its name, and how the tablet hears that name */
  var who = { name: '', me: '', on: false, as: [], voice: '' }; try { var o = JSON.parse(localStorage.getItem('agent')); if (o) for (var k in o) who[k] = o[k]; } catch (e) {}
  /* only something that starts like "hey" and is close to the name may stand for it */
  who.as = (who.as || []).filter(near);
  function keep() { try { localStorage.setItem('agent', JSON.stringify(who)); } catch (e) {} }
  var using = '', pic = localStorage.getItem('agentpic') || ''; if (!/^data:image\/(webp|jpeg|png);base64,[A-Za-z0-9+\/=]+$/.test(pic)) pic = '';
  function face(p) { if (p !== undefined) { pic = p; try { localStorage.setItem('agentpic', p); } catch (e) {} } [].forEach.call(document.querySelectorAll('.orb'), function (n) { n.style.backgroundImage = pic ? 'url(' + pic + ')' : ''; }); $('aoff').hidden = !pic; $('apick').textContent = pic ? 'Change the picture' : 'Choose a picture'; }
  function name() { return who.name || 'Clock'; }
  function ok() { return 'OK' + (who.me ? ', ' + who.me : '') + '. '; }
  function waitName(ask) { PAD.send({ act: 'waitName', on: !!who.on, ask: !!ask, names: ['Wake up ' + name(), name()].concat(hints()) }); }
  function hearing(v) { busy = v; B.classList.toggle('hearing', v); $('nmic').className = v ? 'on' : ''; }
  /* while several things are done in one go, their replies are gathered here instead of being said one by one */
  var batch = null;
  function show(h, a) { if (batch) return; B.classList.add('talk'); $('vn').textContent = who.name; $('vh').textContent = h; $('va').textContent = a; $('va').className = a.length > 90 ? 'long' : ''; }
  /* a conversation: after it did something it asks if there is more, after an answer it just keeps listening for a moment */
  var more = false, follow = false, turnNo = 0, MORE = ['Anything else?', 'What else?', 'Need anything else?'];
  /* --- its brain: Google's AI, with the owner's own key, for everything the clock cannot answer itself --- */
  var past = [], pastAt = 0, asked = 0, deep = false;
  var LOCAL = /\b(weather|temperature|rain|raining|snow|snowing|forecast|umbrella|battery|alarms?|timer|calendar|appointments?|brightness|volume|iqama\w*|prayer times?|next prayer|time is it|whats the time|day is it|(date|day) (is )?today|(turn|switch|shut|put|power|leave)\b.*\b(on|off)|(whats|what is|which|is|are|anything)\b.*\b(on|off)( right)?( now)? $|remember|remind|scheduled|planned|look up|your name|my name|you ?tube|night mode|cameras?|settings?)\b/;
  /* the TV, unless a switch has that name, like TV light */
  var tvAt = 0; /* after the TV was meant, "it" is the TV for a while */
  function tv(t) { if (Date.now() - tvAt < 120000) t = t.replace(/^ (please |can you |now )?(turn|switch|mute|unmute|pause|make) it\b/, ' $2 the tv'); var m = TV.meant(t); if (!m) return null; var f = find(t); return f.L && f.L.length && !f.all && f.L.some(function (d) { return /\btv\b|television/i.test(d.name); }) ? null : m; }
  function doTv(h, m) {
    var S = TV.get(), n = 'The TV'; if (m.no) return answer(h, m.no); if (!S.ready) return answer(h, TV.none);
    if (m.do === 'state') return answer(h, S.on === null ? 'I cannot tell right now.' : !S.on ? n + ' is off.' : n + ' is on' + (S.app && TV.title(S.app) ? ', showing ' + TV.title(S.app) : '') + '.');
    var end = m.do === 'open' ? TV.title(m.app) + ' is on the TV.' : m.do === 'keep' ? m.on ? 'I will keep the clock on the TV.' : 'I will leave the TV alone.' : m.say;
    tvAt = Date.now(); var mine = turn = {}, quietly = !!batch, long = !batch && (m.do === 'on' || m.do === 'open' && !S.on); lastL = null;
    /* a TV takes a while to start: it says so only once that is true */
    if (long) { first = more = follow = deep = false; hearing(false); pending = null; show(h, 'Turning on the TV…'); clearTimeout(gone); slow = true; speak('One moment.'); gone = setTimeout(close, 75000); }
    else did(h, m.do === 'key' || m.do === 'keep' || quietly ? end : 'One moment…');
    TV.ask(m, function (bad) { var here = turn === mine && B.classList.contains('talk') && !busy; if (long && slow && turn === mine) { slow = false; return answer(h, bad || end); } if (bad) { if (here) answer(h, bad); else { env.say(bad); if (!busy) speak(bad); } } else if (here && !quietly) show(h, end); });
    return true;
  }
  /* --- the cars: locking and stopping at once, starting after a yes, unlocking only with the PIN on the tablet --- */
  var live_ = false, two_ = false, carAsk = null, YES = /\b(yes|yeah|yep|yup|ya|sure|ok|okay|do it|go ahead|please|start it|confirm|correct|right)\b/, NOPE = /\b(no|nope|nah|dont|not|cancel|stop|never|wait)\b/;
  function car(t) { var m = window.Cars && Cars.meant(t); if (!m) return null; if (!m.plain) { var f = find(t); if (f.L && f.L.length && !f.all) return null; } return m; }
  function music(t) { return window.Music && Music.meant(t) || null; }
  /* Tablet 2 does not pass on the words, only what to do: there the yes has to come as a second order, after the time it takes to ask and to answer, and it counts once */
  function heardYes() { if (two_) return !!(carAsk && carAsk.two && Date.now() - carAsk.at > 2500 && Date.now() - carAsk.at < 60000); if (carAsk && carAsk.two) return false; var y = lv ? clean(lv.you) : ''; return !!(carAsk && lv && Date.now() - carAsk.at < 90000 && lv.turns > carAsk.turns && YES.test(y) && !NOPE.test(y)); }
  function doCar(h, m, t) {
    var L = m.cars, n; if (L === 'ask') return answer(h, 'Which car, the ' + Cars.all().join(' or the ') + '?', { go: function (h2, t2) { var x = Cars.meant(' ' + m.do + t2); return x && x.cars !== 'ask' ? doCar(h2, x, t2) : false; } });
    n = Cars.names(L); if (m.do === 'state') return answer(h, Cars.tells(L));
    var off = L.filter(function (c) { return !Cars.ready(c); }); if (off.length) { return answer(h, 'The ' + Cars.names(off) + (off.length > 1 ? ' are' : ' is') + ' not connected. Open Cars on the tablet and sign in.'); }
    if (whenIn(t)) return answer(h, 'I can plan locking a car, but I only ' + m.do + ' it right when you ask.');
    if (m.do === 'unlock') { if (!PAD.code) return answer(h, 'First choose a PIN in Settings. Unlocking a car always asks for it.'); if (two_) { PAD.send({ act: 'uncover' }); Watch.up(); } setTimeout(function () { Cars.unlock(L); }, 300); if (batch) { batch.push({ a: 'The PIN pad is open on the tablet. It is not unlocked until the PIN is typed there.', say: true }); return true; } return did(h, 'Type your PIN on the tablet.', 'Type your PIN on the tablet.', true); }
    function go() { L.forEach(function (c) { Cars.go(c, m.do); }); var w = { lock: 'Locking', start: 'Starting', stop: 'Stopping' }[m.do] + ' the ' + n + '.'; if (batch) { batch.push({ a: w + ' It can take up to a minute, and the tablet will say when the car answers.', say: true }); return true; } return did(h, w + ' I will tell you when it answers.', w + ' I will tell you.', true); }
    if (m.do !== 'start') return go();
    if (live_ && m.sure) { if (heardYes() && carAsk.cars === L.join()) { carAsk = null; return go(); } batch.push({ a: 'Not started: no yes was heard.', say: true }); }
    if (live_) { carAsk = { cars: L.join(), at: Date.now(), turns: lv ? lv.turns : 0, two: two_ }; batch.ask = { ask: 'Start the ' + n + '?', how: 'Never answer for the person. Only after the person has said yes to that, call the tool again with "confirm start the ' + n + '".', go: function () { return false; } }; return true; }
    return answer(h, 'Start the ' + n + '?', yes(go));
  }
  /* something that took a while is done: said and shown, but never in the middle of a talk */
  var news = [], newsT; function tell(a) { env.say(a); news.push([a, Date.now()]); clearTimeout(newsT); newsT = setTimeout(tellNow, 50); }
  function tellNow() {
    if (!news.length) return; if ((B.classList.contains('talk') || busy || lv) && Date.now() - news[0][1] < 45000) { newsT = setTimeout(tellNow, 400); return; }
    var a = news.map(function (x) { return x[0]; }).join(' '); news = []; if (B.classList.contains('talk')) close(); Watch.up(); more = follow = deep = false; pending = null; show('', a); clearTimeout(gone); gone = setTimeout(close, 12000); speak(a);
  }
  var turn = null, slow = false, lastL = null, lastAt = 0;
  function general(t, d) {
    if (/^ (what|whats|which|who|whos|any|recommend|suggest|can you recommend|can you suggest)\b.*\b(tv (shows?|series)|shows?|movies?|films?)\b/.test(t) && !tv(t)) return true;
    if (car(t) || tv(t) || LOCAL.test(t) || /^ (turn|switch|set|open|show|play|stop|start|cancel|watch|put|close|go|call|wake|mute|good night|thanks?|thank you)\b/.test(t)) return false;
    if (prayerIn(t) >= 0 && /\b(when|what time|how long|is|at)\b/.test(t)) return false;
    var f = find(t); if (f.ask || f.all || f.L && f.L.length) return false;
    return d || /^ ((so|and|ok|okay|well|hey|but|also) )?(who|whos|why|how|hows|what|whats|where|wheres|which|when|can|could|do|does|did|is|are|was|were|should|would|will|tell|explain|give|write|help|i|im|ive|id|my|lets|we|you|youre|have|has|say|translate|name|recommend|suggest|any)\b/.test(t);
  }
  function manner() {
    var d = new Date(), L = switches().filter(function (x) { return !x.off; }).map(function (x) { return x.name + (x.on ? ' (on)' : ' (off)'); });
    return 'You are ' + name() + ', the voice assistant of a tablet in a home. Your words are spoken aloud. Talk like a warm, relaxed friend: one or two short sentences, plain words, contractions, no lists, no markdown, no emoji. When it feels natural, end with a short question to keep the talk going, but not every time. ' +
      'You are an AI and say so if asked. Never invent facts; say when you are not sure. For health, law, money or religious rulings keep it general and suggest asking a doctor, a professional or an imam. ' +
      'Now it is ' + d.toLocaleDateString('en-US', { weekday: 'long', month: 'long', day: 'numeric', year: 'numeric' }) + ', ' + (d.getHours() % 12 || 12) + ':' + ('0' + d.getMinutes()).slice(-2) + (d.getHours() < 12 ? ' AM' : ' PM') + '. ' + room() + ' Use these facts when they help, and do not recite them. ' +
      'The words come from speech recognition and may have small mistakes; answer what was most likely meant, also when it is said indirectly: "it is dark in here" means a light. ' +
      'If the person wants something done, write one line for each thing, every line starting with DO: and using exactly one of these commands: turn on NAME, turn off NAME, turn off all the lights, set a timer for N minutes, set an alarm for H:MM AM, play WORDS on YouTube, open the Quran, remind me to WORDS at H:MM PM, remember that WORDS, look up WORDS. ' +
      'Any turn on or turn off command may end with a time: in N minutes, at H:MM PM, every day at H:MM PM, at sunset, at Fajr (or another prayer), or 10 minutes before Fajr. "for N minutes" after turn on also turns it off again. ' +
      'For news, sports scores, prices, opening hours, who holds an office now, or anything recent, never answer from memory: reply only with DO: look up and a short search. You may add one short friendly sentence before the DO lines, but not with look up. Never say something is done without its DO line, and never use DO when it was only mentioned. ' +
      (TV.get().ready ? 'You can also use: turn on the TV, turn off the TV, turn the TV up, turn the TV down, mute the TV, open YouTube on the TV, open the clock on the TV. ' : '') + (window.Cars && Cars.any() ? 'You can also use for the cars (' + Cars.all().join(', ') + '): lock the NAME, unlock the NAME, start the NAME, stop the NAME. ' : '') +
      (window.Music && Music.any() ? 'For the person\'s own music you can also use: play the NAME playlist, next song, previous song, pause the music, resume the music, stop the music, what song is playing. The playlists are: ' + Music.names().slice(0, 40).join(', ') + '. ' : '') +
      (L.length ? 'The switches are: ' + L.join(', ') + '.' : 'There are no switches.');
  }
  function think(h, text) {
    if (Date.now() - pastAt > 300000) past = []; pastAt = Date.now(); first = follow = more = false; st = null; hearing(false); pending = null; show(h, 'Thinking…'); var id = ++asked;
    past.push({ role: 'user', parts: [{ text: String(text).slice(0, 600) }] }); while (past.length > 13) past.splice(0, 2);
    PAD.send({ act: 'think', id: id, body: { systemInstruction: { parts: [{ text: manner() }] }, contents: past, generationConfig: { maxOutputTokens: 300, temperature: .7 } } });
    think.h = h; think.t = clean(text); clearTimeout(gone); gone = setTimeout(function () { thought(id, { err: 'net' }); }, 20000); return true;
  }
  var MAY = /^ ((turn|switch) (on|off) .+|set (a |an )?(timer|alarm) .+|play .+ on you ?tube|open the quran|turn the tv (up|down)( by \d+)?|(un)?mute the tv|open (youtube|netflix|the clock) on the tv|whats? (is )?the weather( tomorrow)?|when is \w+|remind me .+|remember (that )?.+|look up .+|cancel .*(planned|reminders?|scheduled).*) $/;
  function thought(id, r) {
    if (id !== asked || !B.classList.contains('talk') || busy) return; asked++; var h = think.h, a = String(r && r.text || ''); var m = (a.match(/DO:[^\n]{3,200}/g) || []).map(function (x) { return x.slice(3).replace(/[."\s]+$/, '').trim(); }); if (st) { var s0 = st; st = null; var lq = m.filter(function (x) { return /^\s*look up\b/i.test(x); })[0]; if (lq) { past = past.slice(0, -2); return live(h, lq.replace(/^\s*look up( for)?\s*/i, '')); } if (m.length) each(h, m.filter(function (x) { return (music(clean(x)) || MAY.test(clean(x)) || car(clean(x))); })); return rest(h, a, s0); }
    if (!a) { past.pop(); miss = ''; if (r && r.err === 'key') return answer(h, 'My Google key is not working. Check it in Settings.'); var c = chat(think.t); if (c) return answer(h, c);
      return answer(h, r && r.err === 'busy' ? 'I have used up my free questions for now. I can still do the switches and the prayer times.' : r && r.err === 'net' ? 'I cannot reach the internet right now.' : 'I do not have an answer for that one.'); }
    past.push({ role: 'model', parts: [{ text: a }] });
    if (m.length) { var C = m.filter(function (x) { return (MAY.test(clean(x)) || car(clean(x)) || music(clean(x))); }).slice(0, 8), q = C.filter(function (x) { return /^\s*look up\b/i.test(x); })[0], text = tidy(a.replace(/DO:[^\n]*/g, ' ')); if (q) { past.pop(); past.pop(); return live(h, q.replace(/^\s*look up( for)?\s*/i, '')); } if (C.length && many(h, C, text) !== false) { deep = !!text && !pending; return; } a = text || miss || 'Sorry, I could not do that one.'; miss = ''; }
    a = tidy(a);
    /* said one sentence at a time: the first starts at once, while the next is being made */
    var P = pieces(a);
    answer(h, a, null, P[0]); deep = true; if (P.length > 1) PAD.send({ act: 'more', list: P.slice(1).map(human) }); clearTimeout(gone); gone = setTimeout(close, 60000);
  }
  /* the answer comes in pieces: the first whole sentence is said while the rest is still being written */
  var st = null;
  function tidy(a) { return a.replace(/DO:.*/g, '').replace(/[*_#`]+/g, '').replace(/\p{Extended_Pictographic}\uFE0F?/gu, '').replace(/\s+/g, ' ').trim(); }
  function bit(id, text) {
    if (id !== asked || st || !B.classList.contains('talk') || busy || /DO/.test(text.slice(0, 12)) || /DO:/.test(text)) return;
    var m = /^.{22,}?[.!?](?=\s\S)/.exec(tidy(text)); if (!m) return; answer(think.h, m[0]); more = false; st = { said: m[0], idle: false }; clearTimeout(gone); gone = setTimeout(close, 60000);
  }
  function pieces(a) {
    var S = a.match(/[^.!?]+(?:[.!?]+(?=\s|$)|[.!?](?=\S)[^.!?]*|$)+/g) || [a], P = []; S.forEach(function (x) { x = x.trim(); if (!x) return; if (P.length && (P[P.length - 1].length < 25 || x.length < 12)) P[P.length - 1] += ' ' + x; else P.push(x); }); return P;
  }
  function rest(h, a, s) {
    past.push({ role: 'model', parts: [{ text: a || s.said }] }); a = tidy(a); if (a.indexOf(s.said) !== 0) a = s.said;
    show(h, a); var P = pieces(a.slice(s.said.length)); more = who.on && !PAD.mute && !loud(); deep = true; clearTimeout(gone); gone = setTimeout(close, 60000);
    if (P.length) PAD.send({ act: 'more', list: P.map(human) }); else if (s.idle) spoken();
  }
  function brain(on, why) {
    if (on !== null) PAD.brain = on; var W = $('bwhy'); $('boff').hidden = !PAD.brain;
    W.textContent = why === 'trying' ? 'Trying the key…' : why === 'shape' ? 'That does not look like a key. Copy the whole key and try again.' : why === 'key' ? 'Google did not accept this key.' : why === 'net' ? 'Could not reach Google. Check the internet connection.' : why ? 'That did not work. Try again in a minute.' : on ? 'It works. Say “Wake up ' + name() + '” and ask anything.' : on === false ? 'Off. The key was removed from this tablet.' : '';
    if (on) $('bkey').value = ''; if (!$('settings').hidden) env.closed();
  }
  function openBrain() { $('bkey').value = ''; brain(null, ''); if (PAD.brain) $('bwhy').textContent = 'It is on.'; $('brainset').hidden = false; }
  $('bget').onclick = function () { PAD.send({ act: 'brainGet' }); }; $('bpaste').onclick = function () { PAD.send({ act: 'brainPaste' }); }; $('boff').onclick = function () { past = []; PAD.send({ act: 'brainOff' }); };
  $('brainform').onsubmit = function (e) { e.preventDefault(); $('bkey').blur(); PAD.send({ act: 'brainKey', key: $('bkey').value }); };
  $('brainset').querySelector('.done').onclick = function () { $('bkey').value = ''; $('bkey').blur(); $('brainset').hidden = true; env.closed(); };
  /* while the TV talks it does not keep listening by itself, or it would talk with the TV */
  function another() { if (!who.on || PAD.mute || loud()) return ''; more = true; return ' ' + MORE[turnNo++ % MORE.length]; }
  function close() { if (batch) return; lvNote(); lv = null; slow = false; st = null; clearTimeout(enough); more = follow = deep = false; asked++; clearTimeout(gone); if (busy || B.classList.contains('talk')) PAD.send({ act: 'hush' }); hearing(false); pending = null; tail = null; tone = false; clearTimeout(still); B.classList.remove('talk'); }
  var enough, soFar = '';
  /* one request after it said yes: when the words stop changing, that was it */
  function partly(L) {
    clearTimeout(gone); gone = setTimeout(close, 9000); if (!busy || !L[0]) return; show('“' + L[0] + '”', ''); if (L[0] === soFar) return; soFar = L[0]; clearTimeout(enough);
    var t = clean(L[0]); enough = setTimeout(function () { if (busy) PAD.send({ act: 'enough' }); }, whole(t) ? 320 : hanging(t) ? 1500 : 700);
  }
  function hanging(t) { return /\b(and|or|the|a|an|to|for|at|in|on the|of|my|with|then|is|turn|set|what|whats|can you|please) $/.test(t); }
  function warm() { if (PAD.brain) PAD.send({ act: 'warm' }); }
  function listen() { if (lvCan() && !pending) { clearTimeout(gone); Watch.up(); hearing(true); show('', name() + ' is listening…'); lvStart(true); lv.tapped = true; gone = setTimeout(close, 20000); return; } soFar = ''; clearTimeout(enough); warm(); slow = doubt = false; clearTimeout(gone); if (!pending) first = true; Watch.up(); hearing(true); show('', pending ? pending.ask : follow ? deep ? '' : 'Anything else?' : name() + ' is listening…'); PAD.send({ act: 'listen', hints: hints() }); clearTimeout(gone); var ms = follow ? 8000 : who.on ? WAIT : 25000; until = Date.now() + ms; gone = setTimeout(close, ms); }
  /* it did what was asked: say a short OK at once, and show the rest */
  function did(h, a, extra, last) { if (batch) { batch.push({ a: a }); return true; } slow = false; st = null; first = more = follow = deep = false; hearing(false); pending = null; show(h, a); clearTimeout(gone); speak(ok().trim() + (extra ? ' ' + extra : '') + (last ? '' : another())); gone = setTimeout(close, 9000); return true; }
  /* the same, when it opens something that covers the screen: then the talk is over */
  function leave(h, a) { return did(h, a, '', true); }
  function speak(a) { PAD.send({ act: 'speak', text: human(a) }); }
  /* how a person would say it */
  function human(a) {
    return a.replace(/°/g, ' degrees').replace(/\b(\d+) hr\b/g, '$1 hours').replace(/\b1 hours\b/g, '1 hour').replace(/\b(\d+) min\b/g, '$1 minutes').replace(/\b1 minutes\b/g, '1 minute').replace(/ · /g, ', ').replace(/:00 (AM|PM)/g, ' $1').replace(/\b(Maghrib|Fajr|Asr|Isha|Dhuhr|Sunrise|Iqamah|It|Which one|Jumu'ah) is\b/g, "$1's").replace(/\bI am\b/g, "I'm").replace(/\b([Dd])id not\b/g, "$1idn't").replace(/\bcannot\b/g, "can't").replace(/\bcould not\b/g, "couldn't").replace(/\bdo not\b/g, "don't").replace(/Dhuhr/g, 'Zuhr').replace(/Jumu'ah/g, 'Jummah').replace(/[“”]/g, '');
  }
  function sayings() { PAD.send({ act: 'sayings', list: [yes_(), ok().trim(), 'Sorry, I didn\'t get that.'].concat(MORE.map(function (m) { return ok().trim() + ' ' + m; })).map(human) }); }
  /* --- a real conversation: its owner's voice goes to Google's live voice, which answers with its own. What is asked for in the room is done here. --- */
  var lv = null, lvLog = [], lvAt = 0, VOICES = [['Puck', 'upbeat'], ['Aoede', 'easygoing'], ['Kore', 'firm'], ['Charon', 'calm and deep'], ['Leda', 'young'], ['Fenrir', 'lively'], ['Orus', 'steady'], ['Zephyr', 'bright'], ['Sulafat', 'warm'], ['Achird', 'friendly']];
  function lvCan() { return !!(PAD.live && PAD.live.ok && PAD.brain && !PAD.mute); }
  function lvVoice() { return VOICES.some(function (v) { return v[0] === who.lv; }) ? who.lv : 'Achird'; }
  function lvSetup(two) {
    var my = two ? two.name : name(), d = new Date(), L = switches().filter(function (x) { return !x.off; }).map(function (x) { return x.name + (x.on ? ' (on)' : ' (off)'); }), N = function (t) { return { type: 'STRING', description: t }; };
    var how = 'You are ' + my + ', the voice of a home, talking out loud with the person who lives there' + (who.me ? ', ' + who.me : '') + '. You were just called with "Wake up ' + my + '": that is only how you are called, not a request to wake somebody or to set an alarm. ' +
      'Talk like a real, warm, quick person: natural, relaxed, usually one short sentence, two at most unless asked for more. Never read lists out loud, never repeat the question back, never say you are ready to help. If only your name was said, answer with just a word or two, like "Yeah?" or "Mm-hm?". ' +
      'You are an AI and say so if asked. Always speak English, whatever language you think you hear. If you hear only noise, silence, music or your own words, call end_conversation at once and say nothing. ' +
      'You control this home with the tool "home". When something should be done, call it at once, before saying anything, with every thing in one call, then confirm in one to four words, like "Done" or "Fan is on". Never say something is done unless the tool said so. If the tool says something went wrong, or asks which one, tell the person that. Understand what is meant, also when it is said indirectly: "it is dark in here" means a light, "I am going to bed" may mean lights and TV off: do the obvious thing, and ask only when it is really unclear. ' +
      'For news, sports, prices, opening hours, who holds an office now, or anything recent, look it up with Google Search and give just the answer. Never invent facts; say when you are not sure. For health, law, money or religious rulings keep it general and suggest a doctor, a professional or an imam. ' +
      'There may be a TV or other people in the room. If what you hear was clearly not said to you, or the person is finished ("thanks", "that is all", "never mind", "stop"), call end_conversation, after at most two words. Do not end every answer with a question. ' +
      'Now it is ' + d.toLocaleDateString('en-US', { weekday: 'long', month: 'long', day: 'numeric', year: 'numeric' }) + ', ' + (d.getHours() % 12 || 12) + ':' + ('0' + d.getMinutes()).slice(-2) + (d.getHours() < 12 ? ' AM' : ' PM') + '. ' + room() + ' ' +
      (L.length ? 'The switches are: ' + L.join(', ') + '. ' : '') + (two ? 'You speak from the small tablet with the switches; the big tablet in the same room is called ' + name() + '. ' + (two.said || '') : Date.now() - lvAt < 300000 && lvLog.length ? 'A moment ago you two said: ' + lvLog.slice(-8).join(' ') : '');
    var can = 'turn on NAME; turn off NAME; turn off all the lights; set a timer for N minutes; cancel the timer; set an alarm for H:MM AM; play WORDS on YouTube; open the Quran; remind me to WORDS at H:MM PM; remember that WORDS; forget WORDS; what is planned; cancel everything planned' + (two ? '; brightness N percent, of the big tablet; open the music page; open the cars page; show the switches; show the photos; go to the clock; open YouTube; close YouTube; close everything; night mode on; night mode off; turn on the Athan; turn off the Athan' + (Cams.ready() ? '; show the NAME camera. The cameras are: ' + Cams.all().map(function (c) { return c.name; }).join(', ') : '') : '; brightness N percent; volume N percent') +
      (TV.get().ready ? '; turn on the TV; turn off the TV; turn the TV up; turn the TV down; mute the TV; open YouTube on the TV; open the clock on the TV' : '') + (Cars.any() ? '; lock the CAR; unlock the CAR; start the CAR; stop the CAR; is the CAR locked. The cars are: ' + Cars.all().join(', ') + '. The car needs up to a minute, so never say that it is done: say that you will tell the person when it answers' : '') + (window.Music && Music.any() ? (two ? '; volume N percent, for the music on the big tablet' : '') + '; play the PLAYLIST playlist; next song; previous song; pause the music; resume the music; stop the music; skip forward 30 seconds; go back 30 seconds; what song is playing. The playlists are: ' + Music.names().slice(0, 40).join(', ') : '');
    return { generationConfig: { responseModalities: ['AUDIO'], speechConfig: { voiceConfig: { prebuiltVoiceConfig: { voiceName: two ? two.voice : lvVoice() } } } }, systemInstruction: { parts: [{ text: how }] },
      tools: [{ functionDeclarations: [{ name: 'home', description: 'Does one or more things in this home right away or later, and says what happened.', parameters: { type: 'OBJECT', properties: { commands: { type: 'ARRAY', items: { type: 'STRING' }, description: 'Each is exactly one of these, with the capital words filled in: ' + can + '. A turn on or turn off command may end with a time: in N minutes, at H:MM PM, every day at H:MM PM, at sunset, at Fajr (or another prayer), 10 minutes before Fajr. "for N minutes" after turn on also turns it off again. Use the names of the switches exactly.' } }, required: ['commands'] } },
        { name: 'end_conversation', description: 'Ends the talk and stops listening.', parameters: { type: 'OBJECT', properties: { why: N('In a few words') } } }] }, { googleSearch: {} }],
      realtimeInputConfig: { automaticActivityDetection: { disabled: true } }, inputAudioTranscription: {}, outputAudioTranscription: {} };
  }
  function lvStart(tapped, far) { lv = { turns: 0, up: false, you: '', say: '', held: false, did: false, t: Date.now() }; pending = null; PAD.send({ act: 'live', tapped: !!tapped, far: !!far, setup: lvSetup() }); }
  /* --- Tablet 2: it hears for this one, and has a name and talks of its own; what it is asked for is done here --- */
  function farWoke() { if (!lvCan() || lv || teach || busy || !$('agent').hidden) return; clearTimeout(gone); clearTimeout(still); pending = null; tail = null; Watch.up(); hearing(true); show('', name() + ' is listening…'); almost('two'); lvStart(false, true); }
  function lend(id, n, v, said) { PAD.send({ act: 'link', do: 'setup', id: id, setup: lvSetup({ name: String(n || 'Tablet 2').slice(0, 30), voice: /^[A-Za-z]{2,20}$/.test(v) ? v : 'Puck', said: String(said || '').slice(0, 2500) }) }); }
  function lendDo(id, args) { var r; try { r = batch ? 'Try again in a moment.' : lvDo(args || {}, true); } catch (e) { r = 'It did not work.'; } PAD.send({ act: 'link', do: 'did', id: id, result: r }); }
  var TWO = { none: 'Tap to connect', open: 'Now tap Tablet 1 in Tablet 2’s Settings', code: 'Check the number', away: 'Looking for it…', here: 'Connected', failed: 'Tap to connect' };
  function two(s, code) {
    var d = $('pair'); if (d) d.remove(); if (s === 'code') {
      d = document.createElement('div'); d.id = 'pair'; d.innerHTML = '<h1>Does Tablet 2 show the same number?</h1><b>' + String(code).replace(/[^0-9 ]/g, '') + '</b><div><button>Yes, the same</button><button>No</button></div>'; document.body.appendChild(d); var B2 = d.querySelectorAll('button');
      B2[0].onclick = function () { PAD.send({ act: 'link', do: 'same', yes: true }); d.innerHTML = '<h1>Now tap Yes on Tablet 2 too.</h1>'; }; B2[1].onclick = function () { PAD.send({ act: 'link', do: 'same', yes: false }); d.remove(); };
    } if (env && !$('settings').hidden) env.closed(); }
  function lvShow() { if (!lv) return; var h = clean(lv.you).trim() ? '“' + (called(lv.you) !== null && called(lv.you).trim() ? called(lv.you).trim() : lv.you) + '”' : ''; show(h, lv.say || (lv.who === 'wait' ? '…' : lv.who === 'it' ? '' : h ? '' : name() + ' is listening…')); }
  function lvNote() { if (!lv) return; if (lv.you) lvLog.push('Person: "' + lv.you.slice(0, 200) + '"'); if (lv.say) lvLog.push('You: "' + lv.say.slice(0, 300) + '"'); lvLog = lvLog.slice(-12); lvAt = Date.now(); lv.you = lv.say = ''; }
  function lvEvent(e, d) {
    if (!lv) return; d = d || {};
    if (e === 'up') { lv.up = true; tail = null; tone = doubt = false; clearTimeout(still); clearTimeout(gone); gone = setTimeout(close, 300000); hearing(lv.who !== 'wait'); return; }
    if (e === 'fail') {
      /* the ordinary way takes over, with the words the tablet understood itself */
      var o = lv, words = (o.up ? o.own : tail) || ''; lv = null; if (o.did || !B.classList.contains('talk')) return close();
      if (o.tapped) return listen(); if (o.up || o.held) { tail = words; tone = true; busy = true; return commit(true); } return;
    }
    if (e === 'end') { lvNote(); lv = null; clearTimeout(gone); hearing(false); tail = null; tone = false; B.classList.remove('talk'); return; }
    if (e === 'you') { lv.you = d.t; lv.did = true; return lvShow(); }
    if (e === 'say') { lv.say = d.t; lv.did = true; return lvShow(); }
    if (e === 'turn') { if (d.who === 'talk') { lvNote(); lv.turns++; } lv.who = d.who; hearing(d.who === 'you' || d.who === 'talk'); if (d.who !== 'you') lvShow(); return; }
    /* the words of a yes can come a moment after the voice acts on it */
    if (e === 'do' && /confirm start/i.test(JSON.stringify(d.args || {})) && !heardYes() && (d.tries = (d.tries || 0) + 1) < 13) { setTimeout(function () { lvEvent('do', d); }, 200); return; }
    if (e === 'do') { lv.did = true; var r; try { r = lvDo(d.args || {}); } catch (x) { r = 'It did not work.'; } PAD.send({ act: 'liveDone', id: d.id, name: d.name, result: r }); }
  }
  var LMAY = /^ ((cancel|stop) (the |my |all )?(timers?|alarms?)|(set )?(the )?(brightness|volume)( to)? \d+( percent)?|what( is|s) (planned|scheduled)|cancel everything planned|forget .+) $/;
  /* what Tablet 2 may open and close here */
  var PAGE = /^ (?:(?:open|show|go to|bring up|close|exit|leave|go) )(?:me )?(?:the |my |to the )?(music|cars?|switches|photos?|pictures?|clock|home|calendar|you ?tube|quran|camera|cameras|everything|it)(?: page| app| screen)?(?: on the big tablet)? $/, TMAY = /^ (open you ?tube|night mode (on|off)|turn (on|off) night mode|turn (on|off) the (\w+ )?(athan|adhan|azan)( for \w+)?|show (me )?(the )?.+ camera) $/;
  function page(h, t) {
    var m = PAGE.exec(t), k = m && m[1], away = /^ (close|exit|leave) /.test(t); if (!m || !away && /^(you ?tube|quran|cameras?|everything|it)$/.test(k)) return false;
    PAD.send({ act: 'uncover' }); Watch.up(); if (away || /^(clock|home)$/.test(k)) { Nav.home(); return did(h, away ? 'Closed.' : 'The clock is up.'); }
    if (k !== 'music') Nav.home(); if (k === 'music') Music.open(); else if (/^car/.test(k)) Cars.open(); else Faces.to(/^(photo|picture)/.test(k) ? 'photo' : k === 'calendar' ? 'cal' : 'switch');
    return did(h, 'It is open on the big tablet.');
  }
  function lvDo(a, two) {
    if (a && a.commands && a.commands.length === undefined) a = { commands: [a.commands] };
    var C = (Array.isArray(a.commands) ? a.commands : [a.commands]).map(String).filter(Boolean).slice(0, 10), no = [], go = C.filter(function (c) { var t = clean(c); var m = car(t); if (two && (PAGE.test(t) || TMAY.test(t))) return true; if (/^ look up/.test(t) || !m && !music(t) && !MAY.test(t) && !LMAY.test(t)) { no.push(c); return false; } return true; });
    miss = ''; live_ = true; two_ = !!two; var o; try { o = each('', go); } finally { live_ = two_ = false; } var S = o.out.map(function (x) { return x.a; }); miss = ''; pending = null;
    if (o.ask) S.push('Ask the person: ' + o.ask.ask + ' ' + (o.ask.how || 'Then call the tool again with the full name.')); if (o.bad.length || no.length) S.push('Not possible: ' + o.bad.concat(no).join('; ') + '.');
    env.say(o.out.map(function (x) { return x.a; }).join(' ')); return S.join(' ') || 'Done.';
  }
  function lvRow() { var s = PAD.live || {}; return !PAD.brain ? 'Needs the Google key' : !s.on ? 'Off' : s.ok ? 'On' : s.why === 'busy' ? 'Free time used up, back soon' : s.why === 'net' ? 'No internet' : s.why ? 'Not available: ' + String(s.why).slice(0, 90).replace(/[&<>]/g, '') : 'Getting ready…'; }
  function yes_() { return 'Yes' + (who.me ? ', ' + who.me : '') + '?'; }
  /* the prayer times are asked most: their answers are made ahead, so they start at once */
  var dry = null;
  function prepare() { if (!who.on || !Faces.told || B.classList.contains('talk')) return; var L = dry = []; try { [0, 2, 3, 4, 5].forEach(function (i) { prayer('', ' when is ' + P[i][0].toLowerCase() + ' ', i); }); } catch (e) {} dry = null; if (L.length) PAD.send({ act: 'sayings', list: L.map(human) }); }
  function answer(h, a, ask, plain, last) {
    if (dry) { dry.push(plain || a); return; }
    if (batch) { if (ask) { ask.ask = a; batch.ask = ask; } else batch.push({ a: plain || a, say: true }); return true; }
    first = follow = deep = false; more = !ask && !last && who.on && !PAD.mute && !loud();
    slow = false; st = null; hearing(false); pending = ask || null; if (ask) ask.ask = a; show(h, a); clearTimeout(gone);
    speak(plain || a); gone = setTimeout(close, 15000);
  }
  function hints() { return env.tiles().map(function (d) { return d.name; }).concat(Cars.hints(), window.Music ? Music.names().slice(0, 30) : [], P.map(function (p) { return p[0]; }), ['Iqamah', 'Adhan'], TV.get().ready ? ['TV', 'Netflix'] : []); }

  /* --- words --- */
  var P = [['Fajr', /\b(fajr|fajar|fajer|fudger|fudge|fager|badger|budger|fudger's|major)\b/], ['Sunrise', /\bsun ?rise\b/], ['Dhuhr', /\b(dhuhr|duhr|dhur|zuhr|zuhur|zohr|zohar|thuhr|duhur|dora|door|juhr|doer|dore|dhuhur|the hur|jumm?ah?|juma|friday prayer)\b/], ['Asr', /\b(asr|asar|asser|usher|answer|azure|a sir|us are|osser|assur|other)\b/], ['Maghrib', /\b(maghrib|magrib|maghreb|my grip|mughrib|my crib|migrib|mc?grib|mag rib|mogrib|mugrib|magreb|maverick|married|margaret|mary|microbe|mud grip)\b/], ['Isha', /\b(isha|esha|asia|aisha|usha|issa|eesha|e shot|ish?ah)\b/]];
  var N = { a: 1, an: 1, one: 1, two: 2, to: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9, ten: 10, eleven: 11, twelve: 12, thirteen: 13, fourteen: 14, fifteen: 15, sixteen: 16, seventeen: 17, eighteen: 18, nineteen: 19, twenty: 20, thirty: 30, forty: 40, fifty: 50, sixty: 60, ninety: 90 };
  function digits(t) { return t.replace(/\b(twenty|thirty|forty|fifty)[ -](one|two|three|four|five|six|seven|eight|nine)\b/g, function (_, a, b) { return N[a] + N[b]; }).replace(/\b(one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|sixty|ninety)\b/g, function (w) { return N[w]; }); }
  function clean(t) { return ' ' + digits(String(t).toLowerCase().replace(/\b([ap])\.? ?m\b\.?/g, '$1m').replace(/l\.? ?e\.? ?d\b\.?/g, 'led').replace(/[’']/g, '').replace(/[^a-z0-9:%. ]/g, ' ').replace(/\.(?!\d)/g, ' ')).replace(/\s+/g, ' ').trim().replace(/^(1|one|win|wen|went) (is|s)\b/, 'when is') + ' '; }
  function part(w) { return w.replace(/(.{3,})s$/, '$1'); }
  function parts(n) { return clean(n).trim().split(' ').map(part).filter(Boolean); }
  function list(L, or) { return L.length < 2 ? L.join('') : L.slice(0, -1).join(', ') + (or ? ' or ' : ' and ') + L[L.length - 1]; }
  /* --- which devices --- */
  function light(d) { return /light|lamp|bulb|\bled\b|chandelier/i.test(d.name); }
  function switches() { return env.tiles().filter(function (d) { return !d.kind; }); }
  function find(t) {
    var L = switches(), W = t.trim().split(' ').map(part), flat = W.join(''), ex = /\b(except|but not|besides|other than)\b(.*)/.exec(t), skip = [];
    if (ex) { skip = named(L, ex[2]); t = t.slice(0, ex.index); }
    function named(L, t) {
      var W = t.trim().split(' ').map(part);
      var M = L.filter(function (d) { var p = parts(d.name); return p.length && (p.every(function (x) { return W.indexOf(x) >= 0; }) || W.some(function (x, i) { return W.slice(i).join('').indexOf(p.join('')) === 0; })); }); /* a name written as one word counts from the start of a word only: the bathroom light is not the room light */
      var F = W.join(''), J = function (d) { return parts(d.name).join(''); }; M = M.filter(function (d) { return !M.some(function (o) { return o !== d && J(o).length > J(d).length && J(o).slice(-J(d).length) === J(d) && F.split(J(d)).length < 3; }); }); /* "bath room light" */
      return M.filter(function (d) { var p = parts(d.name); return !M.some(function (o) { var q = parts(o.name); return o !== d && q.length > p.length && p.every(function (x) { return q.indexOf(x) >= 0; }); }); });
    }
    function rest(M) { return M.filter(function (d) { return skip.indexOf(d) < 0; }); }
    var all = /\b(all|every|both|everything|whole house)\b/.test(t);
    if (all && /\bfans?\b/.test(t)) return { all: true, L: rest(L.filter(function (d) { return /fan/i.test(d.name); })), what: 'fans' };
    if (all && /\b(lights?|lamps?)\b/.test(t)) return { all: true, L: rest(L.filter(light)), what: 'lights' };
    if (/\b(everything|all off|all on|all the switches|all switches|all of (them|it)|whole house)\b/.test(t)) return { all: true, L: rest(L), what: 'everything' };
    /* two LED strips are one light, unless only one of them is named */
    if (/\bleds?\b/.test(t)) { var E = L.filter(function (d) { return /^\s*leds?\b/i.test(d.name); }); if (E.length > 1 && !E.some(function (d) { return parts(d.name).some(function (x) { return !/^(led|trim|strip|light)$/.test(x) && W.indexOf(x) >= 0; }); })) return { all: true, L: rest(E), what: 'LEDs' }; }
    var F = named(L, t); if (F.length) return { L: F };
    if (/\blights\b/.test(t)) { var near = L.filter(function (d) { return light(d) && parts(d.name).some(function (x) { return x !== 'light' && W.indexOf(x) >= 0; }); }); if (near.length) return { L: near }; return { all: true, L: L.filter(light), what: 'lights' }; }
    var best = 0, M = [], plain = !W.some(function (x) { return x && !/^(light|lamp|fan|switch|heater|a|in|and|then|now|up|for|me|can|you|could|would|to|it|down)$/.test(x); });
    /* 'the light' may be any light, but 'the kitchen light' is not the closet light */
    L.forEach(function (d) { var n = parts(d.name).filter(function (x) { return (plain || !/^(light|lamp|fan|switch|system)$/.test(x)) && x.length > 2 && W.indexOf(x) >= 0; }).length; if (n > best) { best = n; M = [d]; } else if (n && n === best) M.push(d); });
    return M.length > 1 ? { ask: M } : { L: M };
  }
  function flip(h, L, on, say) {
    tvAt = 0; lastL = L.slice(); lastAt = Date.now(); var quietly = !!batch;
    var C = L.filter(function (d) { return d.off; }), G = L.filter(function (d) { return !d.off && !(d.on === on); }), bad = [], n = G.length;
    if (!L.length) return answer(h, 'I could not find that one.');
    if (!n) return answer(h, C.length === L.length ? list(C.map(function (d) { return d.name; })) + (C.length > 1 ? ' are offline.' : ' is offline.') : (say || list(L.map(function (d) { return d.name; }))) + (L.length > 1 || say ? ' are' : ' is') + ' already ' + (on ? 'on.' : 'off.'));
    did(h, quietly ? (say || list(G.map(function (d) { return d.name; }))) + (G.length > 1 || say ? ' are ' : ' is ') + (on ? 'on.' : 'off.') : 'One moment…');
    G.forEach(function (d) { env.set(d, on, function (e) { if (e) bad.push(d.name); if (--n) return; var ok = G.length - bad.length;
      var done = bad.length ? list(bad) + ' did not answer.' + (ok ? ' The rest ' + (ok > 1 ? 'are ' : 'is ') + (on ? 'on.' : 'off.') : '') : (say || list(G.map(function (d) { return d.name; }))) + (G.length > 1 || say ? ' are ' : ' is ') + (on ? 'on.' : 'off.') + (C.length ? ' ' + list(C.map(function (d) { return d.name; })) + (C.length > 1 ? ' are offline.' : ' is offline.') : ''); if (!B.classList.contains('talk')) { if (bad.length) env.say(done); return; } if (bad.length) answer(h, done); else if (!quietly) show(h, done); }); });
  }
  function change(h, t, on) {
    var f = find(t); if (f.ask) { var A = f.ask; return answer(h, 'Which one: ' + list(A.map(function (d) { return d.name; }), true) + '?', { go: function (h2, t2) { if (/\b(all|both)\b/.test(t2)) return flip(h, A, on); var g = find(t2); return g.L && g.L.length ? sure(h2, g.L, on) : false; } }); }
    if (!f.L.length) return f.all ? answer(h, 'I do not see any ' + (f.what === 'everything' ? 'switches' : f.what) + ' here yet.') : false;
    /* never a heater, nor something meant to stay on, in one go with the rest */
    var L = f.all ? f.L.filter(function (d) { return on ? !d.heat && !/heat/i.test(d.name) : !/always\s*on/i.test(d.name); }) : f.L;
    if (f.all && f.what === 'everything' && on) return answer(h, 'Turn on everything? Say yes or no.', yes(function () { flip(h, L, true, 'All of them'); }));
    return f.all ? flip(h, L, on, f.what === 'everything' ? 'All of them' : 'The ' + f.what) : sure(h, L, on);
  }
  function sure(h, L, on) {
    var R = L.filter(function (d) { return on ? d.heat || /heat/i.test(d.name) : /always\s*on/i.test(d.name); }); if (!R.length) { flip(h, L, on); return true; }
    answer(h, 'Turn ' + (on ? 'on ' : 'off ') + list(L.map(function (d) { return d.name; })) + '? Say yes or no.', yes(function () { flip(h, L, on); })); return true;
  }
  function yes(f) { return { go: function (h, t) { if (/\b(yes|yeah|yep|sure|ok|okay|do it|please)\b/.test(t)) { f(); return true; } if (/\b(no|nope|dont|cancel|stop|never)\b/.test(t)) { answer(h, 'OK, I left it.'); return true; } return false; } }; }
  /* --- times --- */
  function span(m) { m = Math.max(0, Math.ceil(m)); var h = Math.floor(m / 60), n = m % 60; return (h ? h + (h === 1 ? ' hour' : ' hours') : '') + (h && n ? ' and ' : '') + (n || !h ? n + (n === 1 ? ' minute' : ' minutes') : ''); }
  function long(t) { /* a length of time, in minutes */
    if (/half an hour|half hour/.test(t) && !/\d+ (hours?|and)/.test(t)) return 30; var m = 0, r;
    if (r = /(\d+(?:\.\d+)?|\ban?) (?:hours?|hrs?)\b/.exec(t)) m += (parseFloat(r[1]) || 1) * 60 + (/and a half/.test(t) ? 30 : 0);
    if (r = /(\d+(?:\.\d+)?|\ban?) ?(?:minutes?|mins?|m)\b/.exec(t)) m += (parseFloat(r[1]) || 1) + (!/hour/.test(t) && /and a half/.test(t) ? .5 : 0);
    if (r = /(\d+) ?(?:seconds?|secs?)\b/.exec(t)) m += r[1] / 60; return m;
  }
  function hour(t) { /* a time of day */
    var r = /\b(\d{1,2})(?::(\d\d)| (\d\d))? ?(am|pm)?\b/.exec(t.replace(/\boclock\b/g, '')), h, m, x = 0; if (/\bnoon\b/.test(t)) return { h: 12, m: 0 }; if (/\bmidnight\b/.test(t)) return { h: 0, m: 0 }; if (!r) return null;
    h = +r[1]; m = +(r[2] || r[3] || 0); if (!r[2] && !r[3] && (x = /\b(\d{3,4}) ?(am|pm)?\b/.exec(t))) { h = Math.floor(x[1] / 100); m = x[1] % 100; r[4] = x[2]; }
    if (/half past/.test(t)) m = 30; if (h > 23 || m > 59) return null; var ap = r[4] || (/\b(morning|tomorrow morning)\b/.test(t) ? 'am' : /\b(afternoon|evening|night|tonight)\b/.test(t) ? 'pm' : '');
    if (h <= 12 && ap) h = h % 12 + (ap === 'pm' ? 12 : 0); else if (h <= 12 && !ap) { var now = new Date(), n = now.getHours() * 60 + now.getMinutes(), a = h % 12 * 60 + m; /* the next time the clock shows it */ if (a <= n && a + 720 > n) h = h % 12 + 12; else h = h % 12; }
    return { h: h, m: m };
  }
  var DAYS = ['sunday', 'monday', 'tuesday', 'wednesday', 'thursday', 'friday', 'saturday'];
  function days(t) { if (/\b(every ?day|daily|each day)\b/.test(t)) return [0, 1, 2, 3, 4, 5, 6]; if (/\bweekdays?\b/.test(t)) return [1, 2, 3, 4, 5]; if (/\bweekends?\b/.test(t)) return [0, 6]; var L = []; DAYS.forEach(function (d, i) { if (new RegExp('\\b' + d + 's?\\b').test(t)) L.push(i); }); return L; }
  function alarm(h, t) {
    if (/\b(stop|cancel|delete|remove|turn off|clear)\b/.test(t)) { var n = Alarms.on().length; if (!n) return answer(h, 'No alarms are on.'); Alarms.off(); return did(h, n > 1 ? 'All ' + n + ' alarms are off.' : 'Your alarm is off.'); }
    if (/\b(what|when|do i have|any|which|is there)\b/.test(t)) { var x = Alarms.next(); return answer(h, x ? 'Your next alarm is at ' + Alarms.text({ h: new Date(x.at).getHours(), m: new Date(x.at).getMinutes() }) + ', in ' + Alarms.far(x.a) + '.' : 'You have no alarms on.'); }
    var p = prayerIn(t, true), a = hour(t), m = long(t);
    if (p >= 0 && Faces.told) { var d = Faces.told.day.a[p]; a = { h: d.getHours(), m: d.getMinutes() }; if (m) { d = new Date(+d + (/\bafter\b/.test(t) ? 1 : -1) * m * 60000); a = { h: d.getHours(), m: d.getMinutes() }; } }
    else if (m && /\b(in|from now)\b/.test(t)) { d = new Date(Date.now() + Math.max(1, m) * 60000); a = { h: d.getHours(), m: d.getMinutes() }; }
    if (!a) { if (/\b(set|add|make|wake|new)\b/.test(t)) return answer(h, 'For what time?', { go: function (h2, t2) { if (!hour(t2) && prayerIn(t2, true) < 0 && !long(t2)) return false; alarm(h2, ' set alarm ' + t2); return true; } }); Alarms.open(true); return answer(h, 'Here are your alarms.'); }
    var L = days(t), s = Alarms.add(a.h, a.m, L); return did(h, 'Alarm set for ' + Alarms.text(s) + (L.length ? ', ' + Alarms.days(s).toLowerCase().replace(/\b(sun|mon|tue|wed|thu|fri|sat)\b/g, function (w) { return DAYS.filter(function (d) { return d.indexOf(w) === 0; })[0].replace(/^./, function (c) { return c.toUpperCase(); }); }) : '') + '. It rings in ' + Alarms.far(s) + '.', Alarms.text(s) + '.');
  }
  /* --- prayer times --- */
  function prayerIn(t, loose) { for (var i = 0; i < 6; i++) { var r = P[i][1].exec(t); if (r && (loose || !/^(door|answer|other|doer|major|badger|usher|married|margaret|mary|microbe|maverick)$/.test(r[1]) || /\b(prayer|pray|time|when|iqama|adhan|azan|athan)\b/.test(t))) return i; } return -1; }
  function prayer(h, t, i) {
    var p = Faces.told; if (!p) return answer(h, 'The prayer times are not ready yet.'); var D = p.day, now = Date.now(), iq = /\b(iqama\w*|ikama\w*|iqaama\w*|a karma|jamat|jamaat|jamaah|congregation|comma)\b/.test(t);
    function say(d) { var f = p.fmt(d); return f.t + ' ' + f.a; }
    if (i < 0 && /\b(all|times|schedule|list)\b/.test(t)) { Faces.to('prayer'); return answer(h, p.names.filter(function (n, k) { return k !== 1; }).map(function (n) { return n + ' ' + say(D.a[p.names.indexOf(n)]); }).join(', ') + '.'); }
    if (i < 0) return answer(h, p.next + '. ' + (D.q[p.on] ? 'Iqamah is at ' + say(D.q[p.on]) + '.' : ''));
    var fri = i === 2 && D.j.length, a = D.a[i], q = fri ? D.j[0] : D.q[i], name = fri ? "Jumu'ah" : p.names[i], day = +a - now > 0 && new Date(a).toDateString() !== new Date().toDateString() ? ' tomorrow' : '';
    if (/\b(how long|how much time|how many|until|till)\b/.test(t)) { var g = iq && q ? q : a; if (g < now) return answer(h, name + (iq ? ' iqamah' : '') + ' was at ' + say(g) + '.' + (!iq && q > now ? ' Iqamah is in ' + span((q - now) / 60000) + '.' : '')); return answer(h, name + (iq ? ' iqamah' : '') + ' is in ' + span((g - now) / 60000) + ', at ' + say(g) + '.'); }
    if (iq && q) return answer(h, name + ' iqamah is at ' + say(q) + day + '.');
    return answer(h, name + ' is at ' + say(a) + day + '.' + (i !== 1 && q ? ' ' + (fri ? 'The prayer' : 'Iqamah') + ' is at ' + (fri ? list(D.j.map(say)) : say(q)) + '.' : ''));
  }
  function weather(h, t) {
    Faces.to('weather'); var w = Faces.now(), L = Faces.days(), i = /\btomorrow\b/.test(t) ? 1 : 0; if (!w || !L) return answer(h, 'The weather is not ready yet.');
    DAYS.forEach(function (d, k) { if (t.indexOf(d) >= 0) i = (k - new Date().getDay() + 7) % 7; }); var d = L[i]; if (!d) return answer(h, 'I can see the next ' + L.length + ' days only.');
    var n = i === 0 ? 'today' : i === 1 ? 'tomorrow' : 'on ' + DAYS[(new Date().getDay() + i) % 7].replace(/^./, function (c) { return c.toUpperCase(); });
    if (/\b(rain|snow|umbrella|wet)\b/.test(t)) return answer(h, d.wet + '% chance of rain or snow ' + n + '. ' + d.say + ', high ' + d.hi + '°.');
    return answer(h, (i ? '' : 'It is ' + w.deg + '° and ' + w.say.toLowerCase() + ' in ' + env.place() + '. ') + (i ? d.say + ' ' + n + ', high ' : 'High today ') + d.hi + '°, low ' + d.lo + '°.' + (d.wet >= 30 ? ' ' + d.wet + '% chance of rain or snow.' : ''));
  }
  function pickOne(L) { return L[Math.floor(Math.random() * L.length)]; }
  /* ordinary talk that needs no knowledge of the world */
  function chat(t) {
    var me = who.me ? ', ' + who.me : '', H = new Date().getHours(), n = switches().filter(function (x) { return x.on && !x.off; }).length;
    if (/\bhow (are|r) (you|u)\b|\bhows it going\b|\bhow do you do\b|\bwhats up\b|\bhow have you been\b/.test(t)) return pickOne(['I am doing well' + me + '. How about you?', 'All good here. How is your day going?', 'Doing great, thanks for asking. And you?']);
    if (/^ (oh )?((im|i am|its|it was|it is|it went|my day (was|is)|doing) )?((pretty|very|really|all|so|just|not too) )?(good|great|fine|well|okay|ok|not bad|alhamdulillah|hamdulillah)( (thanks?|thank you|today|alhamdulillah|hamdulillah|and you|how about you))* $/.test(t)) return pickOne(['Glad to hear it.', 'Good to hear' + me + '.', 'That is nice to hear.']);
    if (/\b(im|i am|feeling|feel|so)\b.*\b(bored)\b/.test(t)) return 'I can put on a video, or tell you a joke. What would you like?';
    if (/\b(im|i am|feeling|feel|had a)\b.*\b(sad|down|upset|stressed|bad day|rough day)\b/.test(t)) return 'I am sorry to hear that' + me + '. I hope it gets easier. Is there anything I can do?';
    if (/^ good (morning|afternoon|evening) /.test(t)) { var w = Faces.now(); return 'Good ' + (H < 12 ? 'morning' : H < 17 ? 'afternoon' : 'evening') + me + '.' + (w ? ' It is ' + w.deg + '° and ' + w.say.toLowerCase() + '.' : '') + (Faces.told ? ' ' + Faces.told.next + '.' : ''); }
    if (/\b(im|i am) (home|back)\b/.test(t)) return 'Welcome home' + me + '.' + (n ? ' ' + n + (n > 1 ? ' things are on.' : ' thing is on.') : ' Want some lights on?');
    if (/\b(im|i am) (leaving|going out|heading out)\b/.test(t)) return 'See you later' + me + '.' + (n ? ' You left ' + n + (n > 1 ? ' things' : ' thing') + ' on. Say turn everything off if you want.' : ' Everything is off.');
    if (/\b(joke|make me laugh|something funny)\b/.test(t)) return pickOne(['Why did the scarecrow win an award? He was outstanding in his field.', 'What do you call a fish with no eyes? A fsh.', 'Why do bicycles fall over? They are two tired.', 'What did one wall say to the other? I will meet you at the corner.', 'Why was the math book sad? It had too many problems.']);
    if (/\b(are you|you are|youre) (a )?(real|human|person|robot|ai|a i)\b/.test(t)) return 'I am the assistant in this tablet, not a person. But I am happy to help.';
    if (/\b(i love you|i like you|youre (the best|awesome|great|amazing|smart|funny)|you are (the best|awesome|great|amazing|smart|funny)|good job|well done|nice job)\b/.test(t)) return pickOne(['Thank you' + me + '. That is kind of you.', 'Thanks. I do my best.']);
    if (/\b(can you hear me|are you there|you there)\b/.test(t)) return 'I am here' + me + '. Go ahead.';
    if (/\bsorry\b/.test(t) && t.trim().split(' ').length < 5) return 'No problem at all.';
    if (/^ (bye|goodbye|good bye|see you|see ya|talk to you later)\b/.test(t)) return 'Bye' + me + '. Talk to you later.';
    return '';
  }
  /* it finished a sentence */
  function spoken() { if (!B.classList.contains('talk') || busy || slow) return; if (st) { st.idle = true; return; } if (pending && !PAD.mute) { listen(); return; } if (more && !PAD.mute) { more = false; follow = true; listen(); return; } clearTimeout(gone); gone = setTimeout(close, 2600); }
  /* --- several things in one sentence: "turn off the TV and turn on the fan" --- */
  var VERB = /^ ?(please |can you |could you )?(turn|switch|shut|open|play|put|set|mute|unmute|pause|start|stop|when|remind|remember|make|dim|wake|close|watch|cancel|lock|unlock)\b/;
  function doable(t) {
    var c = car(t); if (c) return c.do === 'lock'; if (tv(t)) return true; if (/^ ?(set|start|make|remind|remember|wake)\b.*\b(alarm|timer|me|that)\b|\bopen (the )?(quran|you ?tube)\b|^ ?when is\b|\b(volume|brightness)\b|\bplay .+ on you ?tube\b/.test(t)) return true;
    if (!/\b(on|off)\b/.test(t)) return false; var f = find(' ' + t.replace(/\b(turn|switch|shut|put|on|off|the|please|my)\b/g, ' ').replace(/\s+/g, ' ').trim() + ' '); return !!(f.L && f.L.length || f.ask);
  }
  function split(t) {
    if (/\b(except|but not|besides|other than)\b/.test(t) || /^ (remember|remind|play|look up|dont forget)\b/.test(t)) return null;
    var S = t.split(/ (?:and then|and also|after that|then|and|also|plus) /).map(function (x) { return ' ' + x.trim() + ' '; }).filter(function (x) { return x.trim(); }), C = [], how = ''; if (S.length < 2) return null;
    for (var i = 0; i < S.length; i++) {
      var x = S[i], v = VERB.test(x), w = /\b(on|off)\b/.exec(x); if (!v && !how && !w) return null;
      if (!v) x = w ? ' turn' + x : ' turn ' + how + x; if (w = /\b(on|off)\b/.exec(x)) how = w[1]; else how = '';
      C.push(x);
    }
    /* "turn the fan and the light off": the end says it for the first ones too */
    for (i = C.length - 2; i >= 0; i--) if (/^ (turn|switch) /.test(C[i]) && !/\b(on|off|up|down)\b/.test(C[i]) && (w = /\b(on|off)\b/.exec(C[i + 1]))) C[i] = C[i].replace(/^ (turn|switch) /, ' turn ' + w[1] + ' ');
    var end = whenIn(C[C.length - 1]); if (end && C.length > 1 && !C.slice(0, -1).some(whenIn)) C = C.map(function (c, k) { return k < C.length - 1 ? c.trimEnd() + ' ' + end.said + ' ' : c; });
    return C.every(function (c) { var e = whenIn(c); return doable(e ? e.rest : c); }) ? C : null;
  }
  /* does them all and gathers what each one said */
  function each(h, C) {
    var o = { out: [], bad: [], ask: null }; C.forEach(function (c) {
      batch = []; var ok = false; try { ok = act(h, clean(c), c) !== false; } catch (e) {} var b = batch; batch = null; if (!ok) o.bad.push(c.trim()); if (b.ask && !o.ask) o.ask = b.ask; o.out = o.out.concat(b);
    }); return o;
  }
  function many(h, C, text) {
    miss = ''; var o = each(h, C), S = o.out.filter(function (x) { return x.say; }).map(function (x) { return x.a; }), A = o.out.map(function (x) { return x.a; }); miss = '';
    if (!A.length && !o.ask) return false; if (o.bad.length) S.push('But I did not get the part about ' + o.bad.join(' and ') + '.');
    if (o.ask) { answer(h, (S.length ? S.join(' ') + ' ' : '') + o.ask.ask, o.ask); return true; }
    if (text) { answer(h, text + (S.length ? ' ' + S.join(' ') : '')); return true; }
    return did(h, A.join(' '), S.join(' '));
  }
  /* --- later: "in 30 minutes", "at 10", "every night at 11", "10 minutes before Fajr" --- */
  var jobs = [], notes = []; try { jobs = JSON.parse(localStorage.getItem('jobs')) || []; notes = JSON.parse(localStorage.getItem('notes')) || []; } catch (e) {}
  function keepJobs() { try { localStorage.setItem('jobs', JSON.stringify(jobs)); } catch (e) {} if (env && !$('settings').hidden) env.closed(); }
  var LONG = '(?:(?:a|an|half an?|\\d+(?:\\.\\d+)?) ?(?:and a half )?(?:hours?|hrs?|minutes?|mins?|seconds?|secs?)(?: and (?:a half|\\d+ minutes?))?)';
  var DAYW = '(?:every ?day|every night|every morning|every evening|daily|each day|each night|on weekdays|weekdays|on weekends|weekends|(?:every |on )?(?:sundays?|mondays?|tuesdays?|wednesdays?|thursdays?|fridays?|saturdays?))';
  function whenIn(t) {
    var m, w = {}, again = new RegExp('\\b' + DAYW + '\\b').exec(t), day = /\b(tomorrow|tonight|this evening|in the morning|in the evening|at night)\b/.exec(t), said = [];
    if (m = new RegExp('\\b(?:in|after) (' + LONG + ')(?: from now)?\\b').exec(t)) { w.at = Date.now() + Math.max(.05, long(' ' + m[1] + ' ')) * 60000; w.text = 'in ' + span(long(' ' + m[1] + ' ')); }
    else if (m = new RegExp('\\b(?:(' + LONG + ') (before|after)|at|when its|after|before) (sun ?set|' + P.map(function (p) { return p[1].source.replace(/\\b/g, '').replace(/^\(|\)$/g, ''); }).join('|').replace(/\(/g, '(?:') + ')\\b').exec(t)) {
      var i = /sun ?set/.test(m[3]) ? 4 : prayerIn(' ' + m[3] + ' ', true); if (i < 0) return null; w.p = i; w.off = m[1] ? (m[2] === 'before' ? -1 : 1) * long(' ' + m[1] + ' ') : 0; w.text = (m[1] ? span(long(' ' + m[1] + ' ')) + ' ' + m[2] + ' ' : 'at ') + (/sun ?set/.test(m[3]) ? 'sunset' : P[i][0]); }
    else if (m = /\bat (\d{1,2}(?::\d\d| \d\d)?(?: ?(?:am|pm))?|\d{3,4}(?: ?(?:am|pm))?|noon|midnight)( oclock)?\b/.exec(t)) { var c = hour(' ' + m[1] + ' ' + (again ? again[0] : '') + ' ' + (day ? day[0] : '') + ' '); if (!c) return null; w.h = c.h; w.m = c.m; w.text = 'at ' + Alarms.text(c); }
    else return null;
    said.push(m[0]); if (again) { w.days = days(/night|morning|evening/.test(again[0]) ? ' every day ' : ' ' + again[0] + ' '); w.text += w.days.length === 7 ? ' every day' : ', ' + Alarms.days({ days: w.days }); said.unshift(again[0]); }
    if (day) { if (day[0] === 'tomorrow' && !w.at) { w.next = true; w.text += ' tomorrow'; } said.push(day[0]); }
    var rest = t; said.forEach(function (x) { rest = rest.replace(x, ' '); }); w.said = said.join(' '); w.rest = ' ' + rest.replace(/\s+/g, ' ').trim() + ' '; return w;
  }
  /* the time of day it is meant for, on the day of d */
  function moment(w, d) { var x = new Date(d); if (w.p !== undefined) { if (!Faces.told) return 0; var a = Faces.told.day.a[w.p]; x.setHours(a.getHours(), a.getMinutes(), 0, 0); return +x + (w.off || 0) * 60000; } x.setHours(w.h, w.m, 0, 0); return +x; }
  function plan(w, job) {
    job.text = w.text; if (w.days && w.days.length) { job.w = { p: w.p, off: w.off, h: w.h, m: w.m }; job.days = w.days; var n = moment(job.w, Date.now()); if (n && n <= Date.now()) job.last = new Date().toDateString(); }
    else { job.at = w.at || moment(w, Date.now() + (w.next ? 864e5 : 0)); if (!job.at) return false; if (job.at <= Date.now()) job.at += 864e5; }
    job.made = Date.now(); jobs.push(job); if (jobs.length > 60) jobs.shift(); keepJobs(); return true;
  }
  function later(h, t) {
    var w, r = new RegExp('^(.*\\bon\\b.*) for (' + LONG + ')( .*)?$').exec(t.trimEnd());
    /* "turn on the fan for 30 minutes": now, and off again later */
    if (r && doable(r[1] + ' ') && !/\b(alarm|timer)\b/.test(t)) { var off = r[1].replace(/\bon\b/, 'off') + ' ', n = long(' ' + r[2] + ' '); if (!plan({ at: Date.now() + n * 60000, text: 'in ' + span(n) }, { cmd: off })) return false; var o = each(h, [r[1] + ' ']); if (o.ask) { answer(h, o.ask.ask, o.ask); return true; } did(h, o.out.map(function (x) { return x.a; }).join(' ') + ' Off again in ' + span(n) + '.', 'For ' + span(n) + '.'); return true; }
    if (/\b(alarm|timer|wake|weather|remind|when|what|calendar)\b/.test(t)) return false; w = whenIn(t); if (!w || !doable(w.rest)) return false;
    if (!plan(w, { cmd: w.rest })) return false; did(h, capital(w.rest.trim()) + ' ' + w.text + '.', capital(w.text) + '.'); return true;
  }
  function remind(h, t, raw) {
    var m = /^ (?:please |can you |could you )?(?:remind me|give me a reminder)(?: to| about| that)? (.*)$/.exec(t); if (!m) return false; var w = whenIn(' ' + m[1]);
    if (!w) { var what = m[1]; answer(h, 'When should I remind you?', { go: function (h2, t2) { if (/^ \d/.test(t2)) t2 = ' at' + t2; if (!whenIn(t2)) return false; return remind(h2, ' remind me to ' + what.trim() + t2) !== false; } }); return true; }
    var x = w.rest.trim().replace(/^(to|about|that) /, '').replace(/\bmy\b/g, 'your').replace(/\bi\b/g, 'you') || 'what you wanted'; if (!plan(w, { say: x })) return false; did(h, 'I will remind you to ' + x + ' ' + w.text + '.', capital(w.text) + '.'); return true;
  }
  function planned(h, t) {
    if (/^ (cancel|undo|forget|delete|scratch) (that|it)( one)? $/.test(t) && jobs.length && Date.now() - jobs[jobs.length - 1].made < 180000) { jobs.pop(); keepJobs(); did(h, 'Canceled.'); return true; }
    if (/\b(cancel|delete|remove|clear|stop)\b.*\b(schedules?|scheduled|planned|reminders?|plans)\b/.test(t)) { if (!jobs.length) answer(h, 'Nothing is planned.'); else { jobs = []; keepJobs(); did(h, 'Everything planned is canceled.'); } return true; }
    if (/\b(whats|what is|what do you have|anything|show|list|what)\b.*\b(scheduled|planned|reminders?)\b/.test(t)) { answer(h, jobs.length ? jobs.slice(0, 5).map(title).join(' ') : 'Nothing is planned.'); return true; }
    return false;
  }
  function title(j) { var at = j.at ? new Date(j.at) : null, near = at && (at.toDateString() === new Date().toDateString() ? '' : ' ' + capital(DAYS[at.getDay()])); return capital(j.say ? 'Remind you to ' + j.say : j.cmd.trim()) + ' ' + (at ? 'at ' + Alarms.text({ h: at.getHours(), m: at.getMinutes() }) + near : j.text) + '.'; }
  function due() {
    var now = Date.now(), D = new Date(), did_ = false; jobs.slice().forEach(function (j) {
      var t = j.at || (j.days.indexOf(D.getDay()) >= 0 && j.last !== D.toDateString() ? moment(j.w, now) : 0); if (!t || now < t) return;
      if (j.at) jobs.splice(jobs.indexOf(j), 1); else j.last = D.toDateString(); did_ = true; if (now - t > (j.say || /\boff\b/.test(j.cmd) ? 3600000 : 600000)) return;
      if (j.say) { Watch.up(); env.say('Reminder: ' + j.say + '.'); if (!B.classList.contains('talk')) { show('Reminder', capital(j.say) + '.'); clearTimeout(gone); gone = setTimeout(close, 30000); } speak('Hey' + (who.me ? ' ' + who.me : '') + ', a reminder to ' + j.say + '.'); return; }
      var o = each('', [j.cmd]); env.say(o.ask ? capital(j.cmd.trim()) + ' needs your yes, so I left it.' : o.out.length ? o.out.map(function (x) { return x.a; }).join(' ') : 'I could not ' + j.cmd.trim() + '.');
    }); if (did_) keepJobs();
  }
  /* --- things it was asked to remember; they stay on this tablet, and go along with a question to its brain --- */
  function note(h, t, raw) {
    var m = /\b(?:remember|don'?t forget|make a note)(?: that| of)?:? (.+)$/i.exec(String(raw || t).trim());
    if (/^ (please |can you |hey )?(remember|dont forget|make a note)\b/.test(t) && m && !/^ (please )?remember (when|me|last|the time)\b/.test(t)) { var x = m[1].replace(/[.\s]+$/, '').slice(0, 200); notes = notes.filter(function (n) { return n.toLowerCase() !== x.toLowerCase(); }); notes.push(x); if (notes.length > 40) notes.shift(); keepNotes(); did(h, 'I will remember: ' + x + '.', 'I will remember that.'); return true; }
    /* its "Yes" can cover the first word of a sentence that goes right on */
    if ((m = /^ that ((?:my|our|i|the) .+ (?:is|are|was|has|have|like|likes|need|needs)\b.*)$/.exec(t)) && !batch) return note(h, ' remember' + t, 'remember ' + String(raw || t).trim());
    if (/^ (do )?you remember $/.test(t)) t = ' what do you remember ';
    if (/\b(what|whats|tell me)\b.*\b(you )?(remember|told you|asked you to remember)\b/.test(t) && !/\bremember (me|when)\b/.test(t)) { answer(h, notes.length ? 'You told me: ' + notes.slice(-6).join('. ') + '.' : 'You have not asked me to remember anything yet.'); return true; }
    if (/^ (please )?forget\b/.test(t)) {
      if (/\b(everything|all|it all)\b/.test(t)) { notes = []; keepNotes(); did(h, 'I forgot all of it.'); return true; }
      if (/^ (please )?forget (that|it) $/.test(t) && notes.length) { var g = notes.pop(); keepNotes(); did(h, 'Forgotten: ' + g + '.', 'Forgotten.'); return true; }
      var W = t.replace(/\b(please|forget|about|that|the|my|i|told|you)\b/g, ' ').trim().split(/ +/).filter(function (w) { return w.length > 2; }), left = notes.filter(function (n) { var c = clean(n); return !W.length || !W.every(function (w) { return c.indexOf(w) >= 0; }); }); if (left.length < notes.length) { notes = left; keepNotes(); did(h, 'Forgotten.'); return true; }
    }
    return false;
  }
  function keepNotes() { try { localStorage.setItem('notes', JSON.stringify(notes)); } catch (e) {} }
  /* --- live: one of Google's free models may look on the web --- */
  function lookUp(h, t, raw) {
    var m = /^ (?:please |can you )?(?:look up|google|search the web for|search for|check online)(?: for)? (.+) $/.exec(t); if (!m || !PAD.brain || batch && batch.length) return false;
    var q = (/(?:look up|google|search the web for|search for|check online)(?: for)? (.+)$/i.exec(String(raw || '').trim()) || [0, m[1]])[1]; if (batch) batch.live = q; live(h, q); return true;
  }
  function live(h, q) {
    batch = null; if (Date.now() - pastAt > 300000) past = []; pastAt = Date.now(); first = follow = more = false; st = null; hearing(false); pending = null; show(h, 'Looking it up…'); slow = true; speak('Let me check.'); var id = ++asked; think.h = h; think.q = q;
    PAD.send({ act: 'lookup', id: id, q: q, how: 'Now it is ' + new Date().toString().slice(0, 21) + ' in ' + env.place() + '. Answer in one or two short spoken sentences with the exact facts, no lists, no links. If the web does not say, say so.' }); clearTimeout(gone); gone = setTimeout(function () { looked(id, { err: 'net' }); }, 25000);
  }
  function looked(id, r) {
    if (id !== asked || !B.classList.contains('talk') || busy) return; asked++; slow = false; var a = tidy(String(r && r.text || '')).replace(/\s*\[[\d, ]+\]/g, '');
    if (!a) return answer(think.h, r && r.err === 'busy' ? 'I have used up my free look-ups for now.' : 'I could not check that on the web right now.');
    past.push({ role: 'user', parts: [{ text: think.q }] }, { role: 'model', parts: [{ text: a }] }); var P2 = pieces(a); answer(think.h, a + '  (Google Search: ' + (r.q || think.q) + ')', null, P2[0]); deep = true; if (P2.length > 1) PAD.send({ act: 'more', list: P2.slice(1).map(human) }); clearTimeout(gone); gone = setTimeout(close, 60000);
  }
  /* what it knows about the room right now, for its brain */
  function room() {
    var o = []; try { var w = Faces.now(), D = Faces.days(); if (w) o.push('Weather in ' + env.place() + ': now ' + w.deg + ' F, ' + w.say + '.'); if (D) o.push('Forecast: ' + D.slice(0, 4).map(function (d, i) { return (i ? i === 1 ? 'tomorrow' : DAYS[(new Date().getDay() + i) % 7] : 'today') + ' ' + d.say + ' high ' + d.hi + ' low ' + d.lo + (d.wet ? ' rain or snow ' + d.wet + '%' : ''); }).join('; ') + '.'); } catch (e) {}
    try { var p = Faces.told, f = function (d) { var x = p.fmt(d); return x.t + ' ' + x.a; }; if (p) o.push('Prayer times at the mosque today: ' + p.names.map(function (n, i) { return n + ' ' + f(p.day.a[i]) + (p.day.q[i] ? ' (iqamah ' + f(p.day.q[i]) + ')' : ''); }).join(', ') + '.'); } catch (e) {}
    try { o.push('Islamic date: ' + new Date().toLocaleDateString('en-u-ca-islamic-umalqura', { day: 'numeric', month: 'long', year: 'numeric' }) + '.'); } catch (e) {}
    try { var S = TV.get(); if (S.ready) o.push('The TV is ' + (S.on ? 'on' + (TV.title(S.app) ? ' and shows ' + TV.title(S.app) : '') : 'off') + '.'); var n = Alarms.next(); o.push(n ? 'Next alarm: ' + new Date(n.at).toString().slice(0, 21) + '.' : 'No alarm is set.'); if (Watch.left() > 0) o.push('A timer has ' + span(Watch.left() / 60000) + ' left.'); if (PAD.level !== undefined) o.push('Tablet battery ' + PAD.level + '%.'); } catch (e) {}
    if (jobs.length) o.push('Planned: ' + jobs.slice(0, 8).map(title).join(' ')); if (notes.length) o.push('The person asked you to remember: ' + notes.join('; ') + '.'); if (who.me) o.push('The person is called ' + who.me + '.');
    return o.join(' ');
  }
  function capital(s) { return s.replace(/^./, function (c) { return c.toUpperCase(); }); }
  /* returns false when it was not understood */
  function act(h, t, raw) {
    var r, on, i, d;
    if (two_ && page(h, t)) return true;
    if (/^ (stop|cancel|never ?mind|nothing|close|thats all|thank you|thanks|shut up|be quiet) $/.test(t)) { if (/thank/.test(t)) return answer(h, pickOne(['You are welcome.', 'Any time.', 'Happy to help.']), null, null, true); close(); return true; }
    if (r = remind(h, t, raw) || note(h, t, raw) || planned(h, t) || lookUp(h, t, raw)) return true;
    if ((r = car(t)) && !(r.do === 'lock' && whenIn(t))) return doCar(h, r, t); if (later(h, t)) return true;
    if (/\b(unpin|pin the (clock|app)|settings?)\b/.test(t) && !/\b(athan|adhan|azan)\b/.test(t)) { close(); Faces.settings(); return true; }
    if (r = tv(t)) return doTv(h, r);
    /* the Quran and the Athan */
    if (/\b(quran|koran|kuran|qur an|mushaf)\b/.test(t) && !/\b(play|watch|listen|recitation|video|you ?tube)\b/.test(t)) { leave(h, 'Opening the Quran.'); setTimeout(function () { PAD.send({ act: 'quran' }); }, 900); return true; }
    if (/\b(athan|athaan|adhan|azan|azaan|adan|a than|a thon|adhaan)\b/.test(t) && !/\b(when|what time|how long|until|till|you ?tube)\b/.test(t)) {
      i = prayerIn(t, true); on = /\b(off|stop|disable|mute|no)\b/.test(t) ? false : /\b(on|enable)\b/.test(t) ? true : null;
      if (on !== null) { if (i >= 0 && i !== 1) Athan.set(i, on); else Athan.all(on); return did(h, 'The Athan is ' + (on ? 'on' : 'off') + (i >= 0 && i !== 1 ? ' for ' + P[i][0] : '') + '.'); }
      if (/\b(play|hear|listen|test)\b/.test(t)) { leave(h, 'Here is the Athan.'); setTimeout(function () { close(); Athan.play(i === 0); }, 1500); return true; }
      if (/\b(voice|voices|setting|settings|change|open|show|choose|pick)\b/.test(t)) { close(); Athan.open(true); return true; }
    }
    /* the owner's own playlists */
    if ((r = music(t)) && !whenIn(t)) { var ma = Music.act(r); if (r.do === 'what' || r.do === 'none') return answer(h, ma); return did(h, ma, ma, true); }
    /* video */
    if (r = /^ (?:please |can you )*(?:play|watch|put on|search(?: youtube)?(?: for)?|find|look up)\b(.*)$/.exec(t)) { var q = r[1].replace(/\b(on|in|from) (you ?tube)\b/g, ' ').replace(/\byou ?tube\b/, ' ').replace(/^ *(for|me|some|a video of|videos? (of|about)) /, ' ').trim(); if (q) { leave(h, 'Here is ' + q + ' on YouTube.'); setTimeout(function () { PAD.send({ act: 'youtube', q: q }); }, 1600); return true; } }
    if (/\byou ?tube\b/.test(t)) { leave(h, 'Opening YouTube.'); setTimeout(function () { PAD.send({ act: 'youtube' }); }, 900); return true; }
    if (/\b(alarms?|wake me)\b/.test(t)) return alarm(h, t);
    if (/\btimer|countdown\b/.test(t) || /^ (set|start) .*(minutes?|hours?|seconds?) $/.test(t) || Watch.left() > 0 && /\b(time|much|long)\b.*\bleft\b/.test(t)) {
      if (/\b(stop|cancel|end|clear|turn off|delete)\b/.test(t)) { Watch.stop(); return did(h, 'Timer stopped.'); }
      if (/\b(how|left|much|whats)\b/.test(t)) { d = Watch.left(); return answer(h, d > 0 ? span(d / 60000) + ' left.' : 'No timer is running.'); }
      d = long(t); if (!d) return answer(h, 'For how long?', { go: function (h2, t2) { var m = long(t2) || +(/\d+/.exec(t2) || [0])[0]; if (!m) return false; Watch.begin(m); did(h2, 'Timer set for ' + (m < 1 ? Math.round(m * 60) + ' seconds.' : span(m) + '.')); return true; } });
      if (d > 1440) return answer(h, 'A timer can be up to 24 hours.'); Watch.begin(d); return did(h, 'Timer set for ' + (d < 1 ? Math.round(d * 60) + ' seconds.' : span(d) + '.'));
    }
    /* cameras and doors */
    d = env.tiles().filter(function (x) { return x.kind === 'cam'; });
    if (/\b(cameras?|driveway|backyard|back yard|front yard|doorbell|garage cam)\b/.test(t) && /\b(show|see|look|check|open|view|whos)\b/.test(t) && !d.some(function (x) { return parts(x.name).every(function (w) { return t.split(' ').map(part).indexOf(w) >= 0; }); })) {
      if (!d.length) return answer(h, 'No cameras are set up yet. Tap Add Eufy cameras on the switches page first.');
      if (!/\bcameras?\b/.test(t)) return answer(h, 'I do not have that one. Your cameras are ' + list(d.map(function (x) { return x.name; })) + '.');
    }
    var cam = d.filter(function (x) { return parts(x.name).every(function (w) { return t.split(' ').map(part).indexOf(w) >= 0; }); })[0];
    if (d.length && (/\bcameras?\b/.test(t) || cam && /\b(show|see|look|check|open|whos|view)\b/.test(t))) { if (cam || d.length === 1) { cam = cam || d[0]; leave(h, cam.name + '.'); setTimeout(function () { Cams.tap(cam); }, 700); return true; } return answer(h, 'Which one: ' + list(d.map(function (x) { return x.name; }), true) + '?', { go: function (h2, t2) { return act(h2, ' show' + t2 + 'camera ', t2); } }); }
    if (/\b(un)?lock\b|\b(open|close) (the )?(front |back )?(door|garage)\b/.test(t) && !/\bclock\b/.test(t)) return answer(h, 'I cannot open or lock doors. Use the eufy or myQ app for that.');
    /* screen and sound */
    if (/\b(bright|brighter|brightness|dim|dimmer|darker)\b/.test(t) && !switches().some(function (x) { return /dimmer/i.test(x.name) && find(t).L && find(t).L.indexOf(x) >= 0; })) { r = /(\d+)/.exec(t); d = r ? r[1] / 100 : /\b(full|max|maximum|all the way)\b/.test(t) ? 1 : Watch.lightNow() + (/\b(dim|dimmer|darker|down|lower|less)\b/.test(t) ? -.25 : .25); Watch.light(d); return did(h, 'Brightness is ' + Math.round(Math.max(.02, Math.min(1, d)) * 100) + ' percent.'); }
    if (/\b(volume|louder|quieter|mute)\b/.test(t)) { r = /(\d+)/.exec(t); PAD.send(r ? { act: 'volume', v: Math.min(1, r[1] / 100) } : /\bmute\b/.test(t) ? { act: 'volume', v: 0 } : { act: 'volume', by: /\b(down|lower|quieter)\b/.test(t) ? -.15 : .15 }); return did(h, 'Done.'); }
    if (/\bnight mode\b|^ good ?night $/.test(t)) { if (/\boff\b/.test(t)) { Watch.sleep(false); return did(h, 'Night mode is off.'); } answer(h, 'Good night' + (who.me ? ', ' + who.me : '') + '. Sleep well.', null, null, true); setTimeout(function () { close(); Watch.sleep(true); }, 1800); return true; }
    /* switches */
    if (/\b(whats|what is|what are|which|anything|are any|what)\b.*\bon( right)?( now)? $|\b(what|which|any)\b.*\b(lights?|switch(es)?|things?)\b.*\bon\b/.test(t) && !/\bcalendar|schedule\b/.test(t)) { d = switches().filter(function (x) { return x.on && !x.off && (!/\blights?\b/.test(t) || light(x)); }); return answer(h, d.length ? list(d.map(function (x) { return x.name; })) + (d.length > 1 ? ' are on.' : ' is on.') : 'Nothing is on.'); }
    if (/^ (is|are) /.test(t) && /\b(on|off)\b/.test(t)) { d = find(t); if (d.L && d.L.length) return answer(h, d.L.map(function (x) { return x.name + ' is ' + (x.off ? 'offline' : x.on ? 'on' : 'off'); }).join(', ') + '.'); }
    on = /\b(turn|switch|power|shut|put|leave)\b.*\boff\b|\boff\b|\bshut down\b|\bkill\b/.test(t) ? false : /\b(turn|switch|power|put)\b.*\bon\b|\bon $|\bstart\b/.test(t) ? true : null;
    if (on === null && (r = /\b(turn|switch) (?:the )?(.*)/.exec(t)) && find(t).L && find(t).L.length) { d = find(t).L; return answer(h, 'Turn ' + list(d.map(function (x) { return x.name; })) + ' on or off?', { go: function (h2, t2) { if (/\boff\b/.test(t2)) { flip(h2, d, false); return true; } if (/\b(on|own)\b/.test(t2)) return sure(h2, d, true); return false; } }); }
    if (on !== null && lastL && Date.now() - lastAt < 300000 && /\b(it|them|that|those|both)\b/.test(t) && !(find(t).L || []).length && !find(t).ask) return sure(h, lastL, on);
    if (on !== null) { r = change(h, t.replace(/\b(turn|switch|power|shut|put|on|off|the|please|my|start)\b/g, ' ').replace(/\s+/g, ' '), on); if (r !== false) return true; if (/\b(turn|switch|shut)\b/.test(t)) { miss = miss || (switches().length ? 'I could not find that switch.' : 'No switches are added yet. Tap Add Kasa switches or Add Dreo devices first.'); return false; } }
    if (/\bspeed\b/.test(t)) return answer(h, 'I can turn a fan on or off, but not change its speed yet.');
    if (/\bbattery\b/.test(t)) return answer(h, PAD.level === undefined ? 'I cannot see the battery.' : 'The battery is at ' + PAD.level + ' percent.');
    if (/\b(im|i am|feeling|feel)\b.*\b(tired|sleepy|exhausted)\b/.test(t)) return answer(h, 'You should get some rest' + (who.me ? ', ' + who.me : '') + '. Want me to turn off the lights?', yes(function () { flip(h, switches().filter(light), false, 'The lights'); }));
    if (r = chat(t)) return answer(h, r, null, null, /^ (bye|good ?bye|see|talk)/.test(t));
    /* prayer, weather, day */
    i = prayerIn(t); if (i >= 0 || /\b(prayers?|pray|namaz|salah|salat|iqama\w*|adhan|azan|athan)\b/.test(t)) return prayer(h, t, i);
    if (/\b(weather|temperature|rain|raining|snow|snowing|umbrella|forecast|hot|cold|degrees|outside|jacket|coat)\b/.test(t)) return weather(h, t);
    if (/\b(calendar|appointments?|meetings?|schedule|next event|my day)\b/.test(t)) { Faces.to('cal'); d = Faces.soon(); return answer(h, d && d.t !== undefined ? 'Next is ' + d.t + ', ' + (d.all ? 'all day' : d.s < Date.now() ? 'now' : (new Date(d.s).toDateString() === new Date().toDateString() ? 'today' : capital(DAYS[new Date(d.s).getDay()])) + ' at ' + Faces.clock(d.s)) + '.' : d === 'none' ? 'Nothing is coming up.' : 'Tap Allow calendar first, then ask me again.'); }
    d = new Date(); if (/\b(what|whats|tell me)\b.*\btime\b|^ time $/.test(t)) return answer(h, 'It is ' + (d.getHours() % 12 || 12) + ':' + (d.getMinutes() < 10 ? '0' : '') + d.getMinutes() + (d.getHours() < 12 ? ' AM.' : ' PM.'));
    if (/\b(what|whats)\b.*\b(day|date)\b|^ (date|day) $/.test(t)) return answer(h, 'It is ' + d.toLocaleDateString('en-US', { weekday: 'long', month: 'long', day: 'numeric' }) + '.');
    /* pages */
    if (/^ (go )?back $/.test(t)) { close(); Nav.back(); return true; }
    if (/\b(home|main) ?(screen|page)?\b|\bclock\b/.test(t)) { close(); Nav.home(); return true; }
    if (/\bphotos?|pictures?\b/.test(t)) { close(); Faces.to('photo'); return true; }
    if (/\b(switches|devices|controls)\b/.test(t)) { close(); Faces.to('switch'); return true; }
    if (/\b(watch|dial)\b/.test(t)) { close(); Faces.to('dial'); return true; }
    if (/\b(whats|what is) your name\b|\bwho are you\b/.test(t)) return answer(h, 'I am ' + name() + '.');
    if (/\b(whats|what is) my name\b|\bwho am i\b/.test(t)) return answer(h, who.me ? 'You are ' + who.me + '.' : 'You have not told me. Add it in Settings.');
    if (/\bcall me\b|\bchange your name\b/.test(t)) return answer(h, 'You can change the names in Settings.');
    if (/\b(help|what can you do|what can i (say|ask))\b/.test(t)) return answer(h, 'Try: turn off all the lights. When is Maghrib? Set an alarm for 6 AM. Or, show the driveway.');
    if (/^ (hi|hello|hey|salam|assalamu? ?alaikum|as salam.*|salaam.*)\b/.test(t)) return answer(h, /sala+m/.test(t) ? 'Wa alaikum assalam.' : 'Hello. What can I do?');
    return false;
  }
  function hear(L) {
    if (!B.classList.contains('talk')) return; L = (L || []).filter(Boolean); clearTimeout(enough); hearing(false); var p = pending, f = follow, d = deep; pending = null; deep = false; follow = false; miss = '';
    if (f) {
      if (!L.length) return close(); var c = clean(L[0]);
      /* its name again, out of habit */
      if (called(L[0]) !== null && !called(L[0]).trim() || /^ hey( \w+){1,2} $/.test(un(c)) && !DO.test(un(c).replace(/^ \w+/, ''))) { answer('', yes_(), { go: function () { return false; } }); return; }
      if (d ? /^ (no (thanks?|thank you|im (good|done))|nothing( else)?|thats (it|all)( .*)?|(im|i am) (done|all set)|bye|good ?bye|stop|never ?mind|thank you|thanks) $/.test(c) : /^ (no|nope|nah|not (now|really)|nothing|thats (it|all)|(im|i am|were) (good|fine|ok|okay|done|all set)|all (good|set)|never ?mind)( |$)/.test(c) && c.trim().split(' ').length < 7) { answer('“' + L[0] + '”', ok().trim(), null, null, true); return; }
      if (!d && /^ (yes|yeah|yep|sure|actually)( please)? $/.test(c)) { answer('“' + L[0] + '”', 'What is it?', { go: function () { return false; } }); return; }
    } if (!L.length) return trouble('quiet');
    /* only the name of a switch: its first words were missed */
    var bare = clean(L[0]).replace(/\b(the|my|please)\b/g, ' ').trim().split(/ +/).map(part).join(''), one = switches().filter(function (x) { return parts(x.name).join('') === bare; })[0];
    if (one) return answer('“' + L[0] + '”', one.name + ', on or off?', { go: function (h2, t2) { if (/\boff\b/.test(t2)) { flip(h2, [one], false); return true; } if (/\b(on|own)\b/.test(t2)) return sure(h2, [one], true); return false; } });
    if (!p) { var C2 = split(clean(L[0])); if (C2 && many('“' + L[0] + '”', C2) !== false) return; }
    if (PAD.brain && !p && L[0] && (!f || d)) { var c0 = clean(L[0]); if (L[0].split(' ').length < 40 && (general(c0, d) || !doubt && chat(c0))) return think('“' + L[0] + '”', L[0]); }
    /* the tablet gives a few guesses at what was said; use the first one that makes sense */
    for (var i = 0; i < L.length; i++) { var t = clean(L[i]), h = '“' + L[i] + '”'; if (p && p.go(h, t) !== false) return; if (act(h, t, L[i]) !== false) return; }
    if (doubt && !miss) { doubt = false; return close(); }
    /* it kept listening by itself: other people's talk in the room is left alone */
    if (f && !d && !miss && (!DO.test(clean(L[0])) || L[0].split(' ').length > 9)) return close();
    if (PAD.brain && !miss && (!f || d)) return think('“' + L[0] + '”', L[0]);
    answer('“' + L[0] + '”', miss || 'Sorry' + (who.me ? ', ' + who.me : '') + '. I did not get that. Ask me what I can do.', null, miss || 'Sorry, I didn\'t get that.');
  }
  function trouble(k) {
    if (k === 'name') { who.on = false; keep(); teach = null; if (!$('agent').hidden) shut(); return env.say('This tablet cannot wait for a name by itself yet. Update "Speech Recognition and Synthesis" in the Play Store, then turn it on again. The microphone button still works.'); }
    if (k === 'words') return env.say('The tablet is getting its English words, to hear ' + name() + '. Give it a few minutes on Wi-Fi.');
    if (k === 'may' && !B.classList.contains('talk')) { who.on = false; keep(); teach = null; if (!$('agent').hidden) shut(); return env.say('The microphone is not allowed yet, so it cannot hear its name. Turn it on again and choose While using the app.'); }
    if (!B.classList.contains('talk')) return; if (k === 'quiet' && who.on) { /* the tablet's own listening gives up sooner: start it again until the time is over */ if (busy && until - Date.now() > 1000) return PAD.send({ act: 'listen', hints: hints() }); return close(); } hearing(false); pending = null; clearTimeout(gone); gone = setTimeout(close, 7000);
    show('', k === 'quiet' ? 'I did not hear anything. Tap the microphone to try again.' : k === 'net' ? 'I need the internet to understand speech.' : k === 'may' ? 'The microphone is not allowed yet. Tap it again and choose While using the app.' : k === 'none' ? 'This tablet has no speech service. Install or update the Google app, then try again.' : 'Listening stopped (' + k + '). Tap the microphone to try again.');
  }
  /* --- "Hey" and its name --- */
  /* the bones of a word, so Noor, Nur and Nour are the same */
  function bones(w) { return w.toLowerCase().replace(/[^a-z]/g, '').replace(/ph/g, 'f').replace(/ck|q/g, 'k').replace(/c(?=[eiy])/g, 's').replace(/c/g, 'k').replace(/z/g, 's').replace(/x/g, 'ks').replace(/wh/g, 'w').replace(/kn/g, 'n').replace(/th/g, 't').replace(/v/g, 'f').replace(/(.)\1+/g, '$1').replace(/^[aeiouhy]+/, 'a').replace(/(?!^)[aeiouhyw]/g, ''); }
  function apart(a, b) { var p = [], i, j; for (j = 0; j <= b.length; j++) p[j] = j; for (i = 1; i <= a.length; i++) { var d = p[0]; p[0] = i; for (j = 1; j <= b.length; j++) { var t = p[j]; p[j] = Math.min(p[j] + 1, p[j - 1] + 1, d + (a[i - 1] === b[j - 1] ? 0 : 1)); d = t; } } return p[b.length]; }
  function same(w, n) { w = w.toLowerCase(); n = n.toLowerCase().replace(/[^a-z]/g, ''); if (w === n) return true; var a = bones(w), b = bones(n); return a === b && apart(w, n) <= Math.max(1, Math.floor(n.length / 2)) || n.length > 4 && apart(w, n) <= Math.floor(n.length / 4); }
  /* what was said after its name, or null when it was not called */
  function called(text) {
    var t = un(clean(text)), i, W = t.trim().split(' ');
    for (i = 0; i < who.as.length; i++) { var at = t.indexOf(' ' + who.as[i] + ' '); if (at >= 0) return t.slice(at + who.as[i].length + 1); }
    for (i = 0; i < W.length - 1; i++) if (W[i] === 'hey') for (var n = 3; n; n--) if (i + n < W.length && same(W.slice(i + 1, i + 1 + n).join(''), name())) return ' ' + W.slice(i + 1 + n).join(' ') + ' ';
    return null;
  }
  /* its call, however the tablet writes it down, becomes one word; a plain "hey" is not its call any more */
  function un(t) { return t.replace(/\b(hey|hay|hei|heya)\b/g, 'hoy').replace(/\b((wake|wakes|walk|woke|make|wait|week|way|weka?) ?up|wakeup|wake)(?= [a-z])/, 'hey'); }
  function near(w) { var x = String(w).split(' '); return /^hey$/.test(x[0]) && x.length > 1 && x.length < 5 && (function (r, n) { var a = bones(r), b = bones(n); return r.length > 2 && r[0] === n[0] && (apart(r, n) <= Math.max(1, Math.floor(n.length / 2) - 1) || a.length >= b.length && apart(a, b) <= 1); })(x.slice(1).join(''), who.name.toLowerCase().replace(/[^a-z]/g, '')); }
  function commit(early) {
    clearTimeout(still); if (lv) { lv.held = true; return; } var t = (tail || '').trim(); tail = null; tone = false; calledAt = early === true ? 0 : Date.now(); if (t) return hear([t]);
    /* it sounded like its name, but the words say it was ordinary talk */
    if (doubt && said.split(' ').length > 4) return close(); doubt = false;
    /* only its name: answer, then listen */
    hearing(false); var a = yes_(); show('', a); first = false; pending = { ask: a, go: function () { return false; } }; clearTimeout(gone); gone = setTimeout(close, 9000); speak(a);
  }
  /* The app knows the sound of its name. "tone": it was sure, so the words only have to say what is wanted. */
  var tone = false, doubt = false, said = '', DO = /\b(tv|mute|unmute|pause|turn|switch|set|when|whens|what|whats|which|is|are|will|how|show|play|open|stop|cancel|tell|wake|make|call|good|go|mute|volume|brightness|brighter|dimmer|start|put|close|search|find|night|lights?|weather|time|help|remind|timer|alarm|unlock|lock|next|do|can|could|please|who|where|watch|salam|assalamu)\b/;
  function after(text) {
    var t = called(text); if (t !== null) return t; var W = un(clean(text)).trim().split(' ').filter(Boolean), n = name().trim().split(/\s+/).length;
    if (W.length <= n + 2 && !DO.test(W.slice(1).join(' '))) return ' '; var i = 1; for (; i < Math.min(W.length, n + 4); i++) if (DO.test(W[i])) break; if (DO.test(W[0]) && W.length > 1) i = 0;
    return ' ' + W.slice(i < Math.min(W.length, n + 4) ? i : n + 1).join(' ') + ' ';
  }
  /* does it already say what to do, with nothing left hanging? */
  function whole(t) {
    if (hanging(t)) return false;
    if (/\b(turn|switch) (on|off) (the |my )?tv( please)? $/.test(t)) return true;
    if (window.Cars && car(t) || music(t)) return true;
    if (/\b(on|off)\b/.test(t) && /\b(turn|switch|shut|put)\b/.test(t)) { var f = find(' ' + clean(t).replace(/\b(turn|switch|shut|put|on|off|the|please|my)\b/g, ' ').replace(/\s+/g, ' ')); return !!(f.L && f.L.length); }
    return /\b(when|whats|what is|what time|how long)\b/.test(t) && prayerIn(t) >= 0 || /\b(open|play) (the )?(quran|you ?tube|athan|adhan) $/.test(t) || /\bwhat time is it $|\bhow are you $|\bweather( today| tomorrow)? $/.test(t);
  }
  /* it was only a likely match: the words must at least begin like its name */
  function likely(text) { var W = un(clean(text)).trim().split(' '); for (var n = 3; n > 1; n--) if (W.length >= n && near(W.slice(0, n).join(' '))) return ' ' + W.slice(n).join(' ') + ' '; return null; }
  /* with a TV or people talking, something may only sound like its name: then nothing is shown or said until the words say it too */
  var check = false, noisy = false;
  function loud() { var S = window.TV && TV.get(); return noisy || !!(S && S.ready && S.on && S.app !== 'clock'); }
  /* the last calls, so Settings can say why one was not answered */
  var calls = []; function almost(why) { calls.push(why + ' ' + new Date().toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' })); if (calls.length > 4) calls.shift(); }
  var WHY = { ok: 'Answered', far: 'Not sure it was my name', other: 'Sounded like someone else', tv: 'Could have been the TV', two: 'Answered, Tablet 2 heard you' };
  function lastCalls() { return calls.length ? calls.slice().reverse().map(function (c) { var i = c.indexOf(' '); return c.slice(i + 1) + ' ' + WHY[c.slice(0, i)]; }).join('<br>') : 'None yet'; }
  function named(L) {
    var n = name().toLowerCase().replace(/[^a-z]/g, ''), i, j, m; for (i = 0; i < L.length; i++) {
      if (called(L[i]) !== null) return true; var f = un(clean(L[i])).replace(/[^a-z]/g, ''), R = /h[ea][yi]/g;
      while (m = R.exec(f)) for (j = n.length - 1; j <= n.length + 1; j++) if (same(f.substr(m.index + 3, j), n)) return true;
    } return false;
  }
  function drop() { if (check) almost('tv'); clearTimeout(still); check = tone = doubt = false; tail = null; }
  function trust(L) { if (lvCan()) lvStart(); check = false; almost('ok'); Watch.up(); hearing(true); show('', name() + ' is listening…'); warm(); }
  function woke(trusted, noise) {
    noisy = !!noise;
    /* only a TV or a noisy room is a reason to doubt it; in a quiet room whoever calls is answered */
    if (trusted === false && loud()) {
      if (teach || busy || tail !== null || !$('agent').hidden || PAD.mute || B.classList.contains('talk')) return;
      check = tone = doubt = true; said = ''; tail = ''; calledAt = 0; clearTimeout(still); still = setTimeout(drop, 3000); return;
    }
    if (check) { check = false; drop(); }
    if (teach || busy || !$('agent').hidden || PAD.mute) return; if (B.classList.contains('talk')) { clearTimeout(gone); pending = null; }
    if (tail !== null) return; almost('ok'); tone = true; doubt = !noisy; said = ''; tail = ''; calledAt = 0; clearTimeout(gone); clearTimeout(still); Watch.up(); hearing(true); show('', name() + ' is listening…'); if (lvCan()) lvStart(); else warm(); still = setTimeout(commit, 2600);
  }
  /* its caller stopped: after only the name it answers at once, whatever else the room sounds like */
  function pause(spoke) {
    if (lv) return;
    if (!tone || tail === null || check) return; clearTimeout(still); if (!spoke && !tail.trim()) return commit();
    still = setTimeout(commit, !tail.trim() ? 1300 : whole(tail) ? 120 : 420);
  }
  function silent() { if (!lv && !check && tone && tail !== null && !tail.trim()) { clearTimeout(still); still = setTimeout(commit, said ? 200 : 350); } }
  function heard(L, end) {
    if (lv && lv.up) { var w = null; (L || []).forEach(function (x) { if (w === null) w = called(x); if (w === null) w = after(x || ''); }); if (w && w.trim() && !lv.did) lv.own = w; return; }
    if (teach || !$('agent').hidden || busy && tail === null) return; L = (L || []).filter(Boolean);
    if (check) { said = L[0] || said; if (named(L)) { trust(); tail = ''; if (called(L[0]) === null && !end) { clearTimeout(still); still = setTimeout(commit, 700); return; } } else { if (end) drop(); return; } }
    /* already acted on this sentence before it was finished */
    if (calledAt && Date.now() - calledAt < 3000) { if (end) calledAt = 0; return; }
    var t = null, i; for (i = 0; i < L.length && t === null; i++) t = called(L[i]);
    /* words alone, without the sound of its name: with the TV on they have to be exactly right */
    if (t !== null && !tone && loud() && L.every(function (x) { return clean(x).replace(/ /g, '').indexOf(name().toLowerCase().replace(/[^a-z]/g, '')) < 0; })) t = null;
    if (t !== null) doubt = false;
    if (t === null && PAD.taught && !loud()) for (i = 0; i < L.length && t === null; i++) t = likely(L[i]);
    if (t === null && tone && L[0]) t = after(L[0]);
    if (t === null) { if (tail !== null && end) commit(true); return; } /* not its name: forgotten at once */
    if (tail === null) { doubt = false; clearTimeout(gone); Watch.up(); hearing(true); }
    said = L[0] || said; var changed = tail === null || t !== tail; tail = t; show(t.trim() ? '“' + t.trim() + '”' : '', t.trim() ? '' : name() + ' is listening…');
    if (end) return commit(true); if (changed) { clearTimeout(still); still = setTimeout(commit, !t.trim() ? 900 : whole(t) ? 300 : hanging(t) ? 1300 : 650); }
  }
  /* --- choosing the names, and saying "Hey ..." five times so it knows the sound --- */
  function open() { teach = null; $('agent').hidden = false; $('agform').hidden = false; $('teach').hidden = true; $('aname').value = who.name; $('ame').value = who.me; $('awhy').textContent = ''; }
  function shut() { if (teach) PAD.send({ act: 'teach', step: '' }); teach = null; $('aname').blur(); $('ame').blur(); $('agent').hidden = true; env.closed(); }
  /* teaching: its name five times, then three sentences to know the owner's ordinary voice */
  var READ = ['I have to wake up early tomorrow, so do not stay up too late.', 'Hey, how was your day today? Mine was pretty good.', 'I am going to the store to get some milk and bread.'];
  function ask3(no) {
    var s = teach.n >= 5; $('tt').textContent = s ? 'Now read this: “' + READ[teach.n - 5] + '”' : 'Say “Wake up ' + name() + '”' + (teach.n ? ' again' : '');
    $('th').textContent = (no ? (no === 'loud' ? 'Something else is talking or playing. Turn it off for a minute, then say it again. ' : no === 'odd' ? 'That sounded different from before. Say it once more. ' : no === 'soft' ? 'That was too soft next to the other sounds here. Come closer' + (teach.no > 1 ? ', or turn the fan off for a minute' : '') + '. ' : s ? 'I did not get all of it. Read it once more. ' : 'I only got a part of it. Say it once more. ') : teach.n === 2 ? 'Good. Now step back a few steps. ' : teach.n === 3 || teach.n === 4 ? 'Good. Now from across the room, in your normal voice. ' : teach.n ? 'Good. ' : 'Wait for the count to change before saying it again. ') + (s ? teach.n - 4 + ' of 3' : teach.n + ' of 5');
  }
  function begin() { $('agent').hidden = false; $('agform').hidden = true; $('teach').hidden = false; $('tskip').hidden = false; teach = { n: 0 }; ask3(); if (!PAD.mic) waitName(true); if (PAD.mute) { mute(false); PAD.send({ act: 'mute', on: false }); } PAD.send({ act: 'teach', step: 'name' }); }
  function got(ok, talk, why) {
    if (!teach || talk !== teach.n >= 5) return; if (!ok) { teach.no = (teach.no || 0) + 1; return ask3(why || true); } teach.no = 0;
    if (++teach.n === 5) PAD.send({ act: 'teach', step: 'talk' }); if (teach.n < 8) return ask3();
    $('tt').textContent = 'Learning your voice…'; $('th').textContent = 'This can take up to a minute.'; $('tskip').hidden = true; PAD.send({ act: 'teach', step: 'learn' });
  }
  function learned(ok) {
    if (!teach) { PAD.taught = ok || PAD.taught; return; } if (!ok) { teach = { n: 0 }; $('tskip').hidden = false; ask3(true); return PAD.send({ act: 'teach', step: 'name' }); }
    PAD.taught = true; teach = null; who.on = true; keep(); shut(); waitName(true); sayings(); B.classList.add('talk'); answer('', 'Say “Wake up ' + name() + '” any time.', null, 'Got it' + (who.me ? ', ' + who.me : '') + '. Just say wake up ' + name() + ' whenever you need me.');
  }
  $('agform').onsubmit = function (e) {
    e.preventDefault(); var n = $('aname').value.replace(/[^A-Za-z' -]/g, '').trim(), m = $('ame').value.replace(/[<>&"]/g, '').trim();
    if (n.replace(/[^A-Za-z]/g, '').length < 3) { $('awhy').textContent = 'Use a name with at least 3 English letters.'; return; }
    var other = n.toLowerCase() !== who.name.toLowerCase(); who.name = n; who.me = m; if (other) { who.as = []; PAD.taught = false; PAD.send({ act: 'unlearn' }); } var was = who.on; who.on = other || was; keep();
    if (!other) { shut(); if (was) waitName(false); sayings(); return env.say('Saved.'); }
    $('aname').blur(); $('ame').blur(); waitName(true); begin();
  };
  $('apick').onclick = function () { $('aname').blur(); $('ame').blur(); PAD.send({ act: 'face' }); }; $('aoff').onclick = function () { face(''); }; face();
  $('tskip').onclick = function () { shut(); env.say('Say “Wake up ' + name() + '” any time.'); };
  $('agent').querySelector('.done').onclick = shut;
  function rows(esc) {
    var at = voices.indexOf(using);
    return [['Assistant’s name', esc(name()), open], ['Its brain', PAD.brain ? 'Smart, with Google’s AI' : 'Basic. Tap to make it smarter', openBrain], ['What it calls you', esc(who.me || 'Not set'), open], ['Real voice', lvRow(), function () { if (!PAD.brain) return openBrain(); PAD.live.on = !PAD.live.on; PAD.send({ act: 'liveOn', on: PAD.live.on }); }], lvCan() ? ['Its voice', lvVoice() + ' <small>' + VOICES.filter(function (v) { return v[0] === lvVoice(); })[0][1] + '</small>', function (d) { var i = VOICES.map(function (v) { return v[0]; }).indexOf(lvVoice()); who.lv = VOICES[(i + d + VOICES.length) % VOICES.length][0]; keep(); PAD.send({ act: 'liveSample', voice: who.lv, text: 'Say: Hi' + (who.me ? ' ' + who.me : '') + ', it is ' + name() + '. How do I sound?' }); }] : ['Its voice', at < 0 ? 'Tap to hear it' : 'Voice ' + (at + 1) + ' of ' + voices.length + (/network/.test(using) ? '' : ' <small>works offline</small>'), function (d) { if (voices.length) { who.voice = voices[(at + d + voices.length) % voices.length]; keep(); PAD.send({ act: 'voice', name: who.voice }); sayings(); } PAD.send({ act: 'speak', text: 'Hi' + (who.me ? ' ' + who.me : '') + '. How do I sound?' }); }], ['Teach it your voice', PAD.taught ? 'Done. Tap to do it again' : 'Not done yet', begin], ['Tablet 2', TWO[PAD.two] || TWO.none, function () { if (PAD.two === 'here' || PAD.two === 'away') { if (!who.off2) { who.off2 = Date.now(); return env.say('Tap again to disconnect Tablet 2.'); } var ago = Date.now() - who.off2; who.off2 = 0; if (ago > 6000) { who.off2 = Date.now(); return env.say('Tap again to disconnect Tablet 2.'); } return PAD.send({ act: 'link', do: 'forget' }); } PAD.send({ act: 'link', do: 'meet' }); }], ['How easily it wakes', ['Careful', 'Normal', 'Easy'][PAD.easy === undefined ? 1 : PAD.easy], function (d) { PAD.easy = ((PAD.easy === undefined ? 1 : PAD.easy) + (d || 1) + 3) % 3; PAD.send({ act: 'easy', n: PAD.easy }); }], ['Last times you called', lastCalls(), function () {}], ['Two claps', claps(), function (d) { clapTo(d); }], ['Only your voice', !PAD.mine ? 'Teach it your voice again to use this' : PAD.only ? 'On' : 'Off', function () { if (!PAD.mine) return begin(); PAD.only = !PAD.only; PAD.send({ act: 'only', on: PAD.only }); }]].concat(jobs.map(function (j) { return [esc(title(j)), 'Planned. Tap to remove', function () { var i = jobs.indexOf(j); if (i >= 0) jobs.splice(i, 1); keepJobs(); }]; }), [['Wait for “Wake up ' + esc(name()) + '”', who.on ? 'On' : 'Off', function () { who.on = !who.on; keep(); waitName(true); }]]);
  }
  /* --- two claps for a light --- */
  function clapList() { return ['off'].concat(switches().filter(function (d) { return light(d); }).map(function (d) { return d.name; })); }
  function clapName() { if (who.clap) return who.clap; var L = switches().filter(light), d = L.filter(function (x) { return /^\s*room light/i.test(x.name); })[0] || L[0]; return d ? d.name : 'off'; }
  function claps() { var n = clapName(); return n === 'off' ? 'Off' : String(n).replace(/[&<>]/g, ''); }
  function clapTo(d) { var L = clapList(), i = L.indexOf(clapName()); who.clap = L[(i + (d || 1) + L.length) % L.length]; keep(); PAD.send({ act: 'claps', on: who.clap !== 'off' }); }
  function clap() { var n = clapName(), d = switches().filter(function (x) { return x.name === n; })[0]; if (!d || d.busy || B.classList.contains('talk')) return; var on = !d.on; Watch.up(); env.set(d, on, function (e) { env.say(e ? d.name + ' did not answer.' : d.name + ' is ' + (on ? 'on.' : 'off.')); }); }
  function mute(v) { if (v) close(); PAD.mute = v; B.classList.toggle('mute', v); $('nmute').setAttribute('aria-label', v ? 'Muted. Unmute the microphone' : 'Mute the microphone'); }
  $('nmute').onclick = function () { mute(!PAD.mute); PAD.send({ act: 'mute', on: PAD.mute }); env.say(PAD.mute ? 'Muted. ' + name() + ' cannot hear anything until you unmute.' : 'The microphone is on again.'); };
  mute(!!PAD.mute);
  $('nmic').onclick = function () { if (PAD.mute) return env.say('Muted. Tap the red button to unmute.'); if (busy) return close(); pending = null; if (!PAD.mic) return PAD.send({ act: 'listen', hints: [] }); /* the tablet asks first */ listen(); };
  $('voice').onclick = close;
  /* the same from the owner's phone */
  function set(n, m, p) {
    if (p != null) face(p); if (m != null) { who.me = String(m).replace(/[<>&"]/g, '').trim().slice(0, 40); keep(); sayings(); }
    if (n == null) return 'Saved.'; n = String(n).replace(/[^A-Za-z' -]/g, '').trim().slice(0, 30); if (n.replace(/[^A-Za-z]/g, '').length < 3) return 'Use a name with at least 3 English letters.'; if (n.toLowerCase() === who.name.toLowerCase()) { who.name = n; keep(); return 'Saved.'; }
    who.name = n; who.as = []; PAD.taught = false; PAD.send({ act: 'unlearn' }); who.on = true; keep(); waitName(true); sayings(); return 'Saved. Now teach it how you say “Wake up ' + n + '”.';
  }
  return { who: function () { return { name: who.name || '', me: who.me || '', pic: pic, taught: !!PAD.taught }; }, set: set, learn: function () { if (who.name) begin(); }, start: function (e) { env = e; PAD.send({ act: 'claps', on: clapName() !== 'off' }); setInterval(due, 5000); setTimeout(prepare, 15000); setInterval(prepare, 1200000); PAD.send({ act: 'voice', name: who.voice }); sayings(); if (who.on) { waitName(false); if (!PAD.taught) setTimeout(function () { env.say('New: open Settings and tap “Teach it your voice”, so ' + name() + ' hears you every time.'); }, 6000); } }, voices: function (L, u) { voices = L; using = u; if (!$('settings').hidden) env.closed(); }, hear: hear, heard: heard, woke: woke, silent: silent, got: got, learned: learned, trouble: trouble, rows: rows, open: open, called: called, face: face, allowed: function () { PAD.mic = true; setTimeout(listen, 400); }, close: close, clean: clean,
    ready: function () { if (busy && !pending) show('', name() + ' is listening…'); }, part: partly, clap: clap, live: lvEvent, liveIs: function () { if (!$('settings').hidden) env.closed(); }, lvDo: lvDo, lvSetup: lvSetup, far: farWoke, lend: lend, lendDo: lendDo, two: two, almost: almost, looked: looked, due: due, pause: pause, bit: bit, tell: tell,
    thought: thought, brain: brain,
    spoken: spoken };
})();
