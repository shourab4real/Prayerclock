# How long it takes to answer: real speech in a quiet room and with a TV playing, timed against the recording.
taptext() { adb shell uiautomator dump /sdcard/u.xml > /dev/null; set -- $(adb exec-out cat /sdcard/u.xml | tr '>' '\n' | grep -iE "text=\"($1)\"" | tail -1 | grep -oE 'bounds="[^"]+"' | grep -oE '[0-9]+'); [ -n "$4" ] && adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
adb shell pm grant home.prayerclock android.permission.RECORD_AUDIO
python3 tools/brain.py > "$O/brain.txt" 2>&1 &
python3 tools/quick.py make
S2=$(python3 - "$SET" <<'P'
import sys,json,base64
d=json.loads(base64.b64decode(sys.argv[1]));d['agent']=json.dumps({'name':'Noor','me':'Sho','on':True,'as':[],'voice':''});d['_brain']='GOOD-key-0123456789abcdef';d['_link']=base64.b64encode(bytes(range(32))).decode();print(base64.b64encode(json.dumps(d).encode()).decode())
P
)
put() { adb push /tmp/$1.pcm /data/local/tmp/$1.pcm; adb shell "run-as home.prayerclock sh -c 'cat > files/$1.pcm' < /data/local/tmp/$1.pcm"; }
put q0; put q1; put q2; put q3; put q4
go() { adb shell am force-stop home.prayerclock; sleep 2; adb shell am start -W -n home.prayerclock/.MainActivity --es set "$S2" --es from http://10.0.2.2:8000/ --es brain http://10.0.2.2:8778/models/ --es live ${LIVE:-ws://10.0.2.2:9/x} --es pcm $1.pcm; }
go q0; sleep 12
js 'PAD.send({act:"waitName",on:true,ask:true,names:["Wake up Noor"]});1' 20; for i in $(seq 14); do taptext 'Download' && break; sleep 3; done; sleep 90; shot q-downloaded
hook='["heard","hear","trouble","woke","silent","pause","part","bit","thought","spoken","got","learned","clap","looked"].forEach(function(k){var f=Voice[k];Voice[k]=function(a,b){console.log("IN "+k+" "+JSON.stringify(a||null).slice(0,150)+" "+(b===undefined?"":JSON.stringify(b).slice(0,160)));return f(a,b)}});var s=PAD.send;PAD.send=function(m){if(/speak|more|think|enough|listen|lookup/.test(m.act))console.log("SEND "+m.act+" "+JSON.stringify(m.text||m.list||"").slice(0,200));s(m)};var K=["Shelf light","LED","Bathroom Light","Room light"].map(function(n){return{key:n,name:n,on:false,off:false}});Kasa.list=function(){return K};Kasa.ready=function(){return true};Kasa.near=Kasa.far=Kasa.sync=function(){};Kasa.set=function(d,on,done){console.log("SWITCH "+d.name+" "+on);d.on=on;setTimeout(function(){done(null)},200)};PAD.mic=true;1'
go q0; sleep 12; js "$hook"; js 'Voice.rows(String).filter(function(r){return/Teach/.test(r[0])})[0][2]();1' 60
for i in $(seq 40); do grep -q "IN learned true" "$L" && break; sleep 4; done; shot q-learned; sleep 6
python3 tools/live.py 8011 gemini-3.8-live > $O/live.txt 2>&1 &
TURNS="1 2 3 4"; [ -f tools/onlylive ] && TURNS="1"; [ -f tools/onlyfar ] && TURNS=""
for n in $TURNS; do go q$n; sleep 9; js "$hook" 1; note "MARK $n"; adb logcat -d | tail -1; sleep $(python3 tools/quick.py long $n); done
python3 tools/quick.py read "$L" >> $O/results.txt; cat $O/brain.txt >> $O/results.txt
LIVE=ws://10.0.2.2:8011/ws/x
for n in $([ -f tools/onlyfar ] || echo 1 2 3); do go q$n; sleep 9; js "$hook" 1; js 'console.log("LIVE "+JSON.stringify(PAD.live));var f=Voice.live;Voice.live=function(a,b){console.log("LIVE "+a+" "+JSON.stringify(b||null).slice(0,220));return f(a,b)};1' 1; note "LIVE $n"; ( sleep 9; shot live-$n ) & sleep $(python3 tools/quick.py long $n); done
pip install -q cryptography --break-system-packages 2>&1 | tail -1
# music plays here: with Tablet 2 there, this microphone stays closed and nothing called there starts a talk here; without Tablet 2 it listens again
note "HANDS OVER"; go q1; adb forward tcp:47912 tcp:47812; sleep 7; js "$hook" 1; js 'console.log("HO start");1' 0; python3 tools/peer.py two 47912 /tmp/q1.pcm 0 > $O/ho.txt 2>&1 & sleep 9; adb shell am start -n home.prayerclock/.MainActivity --es tunes on > /dev/null; js 'console.log("HO music on");1' 24; js 'console.log("HO Tablet 2 gone");1' 45; js 'console.log("HO end");1' 1
sed -n '/HO start/,/HO end/p' "$L" | grep -E "HO |POS |IN woke|link|music:|LIVE" | awk '/POS/{n=$NF;next}{print n" "$0}' | cut -c1-160 >> $O/results.txt; cat $O/ho.txt >> $O/results.txt; [ -f tools/onlyover ] && exit 0
note "FAR"; go q3; adb forward tcp:47912 tcp:47812; sleep 8; js "$hook" 1; js 'var f=Voice.live;Voice.live=function(a,b){console.log("LIVE "+a+" "+JSON.stringify(b||null).slice(0,220));return f(a,b)};1' 1
python3 tools/peer.py two 47912 /tmp/q1.pcm $(python3 -c "import json;print(max(0,json.load(open('/tmp/cues.json'))['1']['c'][0][1]*.02-1.6))") 2>&1 | tee -a $O/results.txt; shot far
grep -E "LIVE |live |SWITCH|IN woke|SEND speak|audiofx|AudioTrack" "$L" | cut -c1-260 | tail -230 > $O/lives.txt; cat $O/live.txt >> $O/results.txt
grep -vE "POS " "$L" | cut -c1-330 > $O/short.txt
note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"
