# Real speech, made on the test computer, is played to the clock in place of the microphone.
taptext() { adb shell uiautomator dump /sdcard/u.xml > /dev/null; set -- $(adb exec-out cat /sdcard/u.xml | tr '>' '\n' | grep -iE "text=\"($1)\"" | tail -1 | grep -oE 'bounds="[^"]+"' | grep -oE '[0-9]+'); [ -n "$4" ] && adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
adb shell pm grant home.prayerclock android.permission.RECORD_AUDIO
say() { pico2wave -l en-US -w /tmp/s.wav "$1"; ffmpeg -loglevel error -y -i /tmp/s.wav -af "volume=2,apad=pad_dur=$2" -ar 16000 -ac 1 -f s16le /tmp/s.pcm; cat /tmp/s.pcm >> /tmp/talk.pcm; }
head -c 800000 /dev/zero > /tmp/talk.pcm
say "Hey Noor. Turn on the shelf light." 8; say "Hey Noor." 5; say "When is Maghrib?" 9; say "I think we should make dinner and turn off the lights." 6; say "Hey nurse, are you there?" 5; say "Hey Noor, set an alarm for six thirty A M." 8; say "Hey Noor." 5; say "Turn off all the lights." 14
adb push /tmp/talk.pcm /data/local/tmp/talk.pcm; adb shell "run-as home.prayerclock sh -c 'cat > files/talk.pcm' < /data/local/tmp/talk.pcm"
S2=$(python3 - "$SET" <<'P'
import sys,json,base64
d=json.loads(base64.b64decode(sys.argv[1]));d['agent']=json.dumps({'name':'Noor','me':'Sho','on':True,'as':[],'voice':''});print(base64.b64encode(json.dumps(d).encode()).decode())
P
)
adb shell am force-stop home.prayerclock; sleep 2
adb shell am start -W -n home.prayerclock/.MainActivity --es set "$S2" --es from http://10.0.2.2:8000/ --es pcm talk.pcm; sleep 12
js 'PAD.send({act:"waitName",on:true,ask:true,names:["Wake up Noor"]});1' 22; shot 50-words
for i in $(seq 14); do taptext 'Download' && break; sleep 3; done; sleep 100; shot 51-downloaded
adb shell am force-stop home.prayerclock; sleep 2
# say <text> <seconds after> <speed> <filter>
say2() { pico2wave -l en-US -w /tmp/s.wav "$1"; ffmpeg -loglevel error -y -i /tmp/s.wav -af "aresample=16000,atempo=$3,$4,apad=pad_dur=$2" -ar 16000 -ac 1 -f s16le /tmp/s.pcm; cat /tmp/s.pcm >> /tmp/talk2.raw; }
FAR="aecho=0.8:0.9:23|47|81|130:0.45|0.35|0.3|0.2,volume=0.06"; NEAR="volume=0.6"
head -c 640000 /dev/zero > /tmp/talk2.raw
for v in 1 0.93 1.08 1.03 0.96; do say2 "Hey Noor." 3 $v "$NEAR"; done
say2 "Hey, how was your day today?" 3 1 "$NEAR"; say2 "Hey everyone, who wants some dinner?" 3 1 "$NEAR"; say2 "I am going to the store to get some milk and bread." 12 1 "$NEAR"
say2 "Hey Noor. Turn on the shelf light." 7 1 "$FAR"; say2 "Hey Noor." 4 1.1 "$FAR"; say2 "When is Maghrib?" 8 1 "$FAR"
say2 "I think we should make dinner and turn off the lights." 5 1 "$FAR"; say2 "Hey guys, what do you want to eat tonight?" 5 1 "$FAR"; say2 "Hey nurse, are you there?" 5 1 "$FAR"; say2 "They normally come home at six." 5 1 "$FAR"
say2 "Hey Noor, set an alarm for six thirty A M." 7 0.9 "$FAR"; say2 "Hey Noor." 4 0.95 "$FAR"; say2 "Turn off all the lights." 8 1 "$FAR"; say2 "Hey Noor, what is the weather tomorrow?" 9 1.05 "$FAR"
ffmpeg -loglevel error -y -f s16le -ar 16000 -ac 1 -i /tmp/talk2.raw -f lavfi -i "aevalsrc='0.0002*(random(0)-0.5)+0.0012*(random(1)-0.5)*lt(mod(t\,3.7)\,0.12)':s=16000" -filter_complex "[0][1]amix=inputs=2:duration=first:normalize=0" -ar 16000 -ac 1 -f s16le /tmp/talk2.pcm
adb push /tmp/talk2.pcm /data/local/tmp/talk2.pcm; adb shell "run-as home.prayerclock sh -c 'cat > files/talk2.pcm' < /data/local/tmp/talk2.pcm"
adb shell am start -W -n home.prayerclock/.MainActivity --es set "$SET" --es from http://10.0.2.2:8000/ --es pcm talk2.pcm; sleep 14
js 'var K=["Shelf light","LED","Bathroom Light"].map(function(n){return{key:n,name:n,on:false,off:false}});Kasa.list=function(){return K};Kasa.ready=function(){return true};Kasa.set=function(d,on,done){console.log("SWITCH "+d.name+" "+on);d.on=on;setTimeout(function(){done(null)},300)};["heard","hear","trouble","woke","silent","got","learned"].forEach(function(k){var f=Voice[k];Voice[k]=function(a,b){if(k!="heard"||b)console.log(k+" "+JSON.stringify(a)+" "+b);return f(a,b)}});var s=PAD.send;PAD.send=function(m){if(/speak|teach/.test(m.act))console.log("SEND "+JSON.stringify(m).slice(0,140));s(m)};PAD.mic=true;Voice.rows(String).filter(function(r){return/Teach/.test(r[0])})[0][2]();1' 8
shot 50-teach; sleep 30; shot 51-read; sleep 30; shot 52-learning
for i in $(seq 30); do grep -q "learned true" "$L" && break; sleep 4; done; sleep 20; shot 53-a; sleep 110; shot 54-b
adb shell top -b -n 1 -m 6 | tail -7
M='nmute.click();1'; js "$M" 3; shot 56-muted; note "$(adb shell dumpsys audio | grep -c 'home.prayerclock.*recording')"; js "$M" 1; js 'localStorage.alarms' 1; adb shell run-as home.prayerclock ls -la files
note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"
js 'Faces.to("dial");PAD.send({act:"code",make:true,code:"1234",old:"",pin:true});1' 6; taptext 'Got it'; sleep 4
nav() { adb shell dumpsys window | grep -E "type=navigationBars.*visible=" | grep -o "visible=[a-z]*" | sort | uniq -c | tr '\n' ' '; }
note "pinned, bars: $(nav)"; adb shell input swipe $((W/2)) $((H-2)) $((W/2)) $((H/2)) 150; sleep .3; shot 63-swiped; sleep 4; note "after a swipe, bars: $(nav)"; shot 64-after; note "crashes at the end: $(grep -c 'FATAL EXCEPTION' "$L")"
