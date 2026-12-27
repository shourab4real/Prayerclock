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
js 'PAD.send({act:"waitName",on:true,ask:true,names:["Hey Noor"]});1' 22; shot 50-words
for i in $(seq 14); do taptext 'Download' && break; sleep 3; done; sleep 100; shot 51-downloaded
adb shell am force-stop home.prayerclock; sleep 2
adb shell am start -W -n home.prayerclock/.MainActivity --es set "$S2" --es from http://10.0.2.2:8000/ --es pcm talk.pcm; sleep 14
js 'var K=["Shelf light","LED","Bathroom Light"].map(function(n){return{key:n,name:n,on:false,off:false}});Kasa.list=function(){return K};Kasa.ready=function(){return true};Kasa.set=function(d,on,done){console.log("SWITCH "+d.name+" "+on);d.on=on;setTimeout(function(){done(null)},300)};["heard","hear","part","spoken","trouble","voices"].forEach(function(k){var f=Voice[k];Voice[k]=function(a,b){console.log(k+" "+JSON.stringify(a)+" "+b);return f(a,b)}});var s=PAD.send;PAD.send=function(m){if(/speak|listen|alarmAt|hush/.test(m.act))console.log("SEND "+JSON.stringify(m).slice(0,120));s(m)};1' 1
sleep 12; shot 52-a; sleep 14; shot 53-b; sleep 100; shot 54-c; M='nmute.click();1'; js "$M" 3; shot 56-muted; note "microphone while muted: $(adb shell dumpsys activity services | grep -c RecognitionService) $(adb exec-out run-as home.prayerclock cat shared_prefs/clock-voice.xml | tr -d '\n')"; js 'nmic.click();document.body.className' 1; js "$M" 1; js 'localStorage.alarms'; adb shell run-as home.prayerclock ls -la cache/said; sleep 15; shot 55-end; js 'document.body.className'
note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"
