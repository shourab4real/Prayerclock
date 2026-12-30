#!/bin/bash
# Runs Tablet 2 on the virtual tablet.
set -x
O=$PWD/out-test; mkdir -p "$O"; L=$O/log.txt; A=home.prayerclock.two
adb wait-for-device; adb shell input keyevent 82
adb shell settings put secure immersive_mode_confirmations confirmed
shot() { adb exec-out screencap -p > "$O/$1.png"; }
note() { echo "$*" | tee -a "$O/results.txt"; }
js() { adb shell "am start -n $A/.MainActivity --es js '$1'" > /dev/null; sleep ${2:-2}; }
mkdir -p /tmp/up; (cd /tmp/up && python3 -m http.server 8000 > "$O/http.txt" 2>&1) &
SET=$(python3 - <<'P'
import json,base64
N=['Bathroom Fan','Bathroom Light','Ceiling Fan','Ceiling Light','Closet light','LED','Room light','Shelf light','Shower light','Sound system','LED 2','Humidifier']
k=[{'key':n,'dev':n,'name':n,'on':i%3==1,'off':False,'url':'https://use1-wap.tplinkcloud.com/'} for i,n in enumerate(N)]
print(base64.b64encode(json.dumps({'kasa':json.dumps({'id':'i','token':'T','list':k})}).encode()).decode())
P
)
adb logcat -c; adb logcat -v time Tablet2:V AndroidRuntime:E '*:S' > "$L" &
adb install -r out-debug/PrayerClock-Tablet2.apk
adb shell am start -W -n $A/.MainActivity --es set "$SET" --es from http://10.0.2.2:8000/
sleep 12; js 'Kasa.near=Kasa.far=Kasa.sync=function(){};Kasa.set=function(d,on,f){setTimeout(function(){d.on=on;d.off=false;f(null)},300)};Kasa.all().forEach(function(d,i){d.off=false;d.on=i%3==1});Dreo.soon=function(){};PAD.awake();1'; sleep 2; shot 1-switches
if [ -f tools/onlyears ]; then
pip install -q cryptography numpy --break-system-packages 2>&1 | tail -1; which pico2wave ffmpeg || { sudo apt-get -qq update; sudo apt-get install -y -qq ffmpeg libttspico-utils; } > /dev/null 2>&1; python3 tools/quick.py make; python3 tools/peer.py one 47812 > $O/peer.txt 2>&1 & python3 tools/live.py 8011 > $O/live.txt 2>&1 &
for i in $(seq 40); do [ -f /tmp/q3.pcm ] && [ -f /tmp/cues.json ] && break; sleep 2; done; adb shell pm grant $A android.permission.RECORD_AUDIO
for q in q0 q1 q2 q3; do adb push /tmp/$q.pcm /data/local/tmp/$q.pcm; adb shell "run-as $A sh -c 'cat > files/$q.pcm' < /data/local/tmp/$q.pcm"; done
S3=$(python3 -c "
import sys,json,base64
d=json.loads(base64.b64decode(sys.argv[1]));d['ears']=json.dumps({'name':'Noor','voice':'Puck'});d['_link']=base64.b64encode(bytes(range(32))).decode();print(base64.b64encode(json.dumps(d).encode()).decode())" "$SET")
go() { adb shell am force-stop $A; sleep 2; adb shell am start -W -n $A/.MainActivity --es set "$S3" --es from http://10.0.2.2:8000/ --es one 10.0.2.2 --es live ws://10.0.2.2:8011/ws/x --es pcm $1.pcm; }
H='["got","learned","woke","live","fail","two","is"].forEach(function(k){var f=Ears[k];Ears[k]=function(a,b,c){console.log("EARS "+k+" "+JSON.stringify([a,b,c]).slice(0,200));return f(a,b,c)}});1'
go q0; sleep 9; js "$H"; js 'PAD.settings();1'; js 'Ears.rows(String).filter(function(r){return/Teach/.test(r[0])})[0][2]();1' 12; shot e-teach
for i in $(seq 40); do grep -q "EARS learned" "$L" && break; sleep 4; done; sleep 3; shot e-learned
for q in q1 q2 q3; do note "EARS $q"; go $q; sleep 9; js "$H" 1; ( sleep 12; shot e-$q ) & sleep $(python3 tools/quick.py long ${q#q}); done
grep -vE "POS |pong" "$L" | grep -E "EARS|live|called|almost|link|knows|js |E/" | cut -c1-220 | tail -200 >> $O/results.txt; cat $O/peer.txt $O/live.txt >> $O/results.txt; note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"; exit 0; fi
S=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${S%x*}; H=${S#*x}; [ "$W" -lt "$H" ] && { t=$W; W=$H; H=$t; }
xy() { echo "$((W*$1/1000)) $((H*$2/1000))"; }
hold() { adb shell input tap $(xy 844 917); sleep 4; js 'console.log("SHEET settings "+!settings.hidden+" pin "+!lock.hidden);1'; } # the gear
if [ -f tools/onlygear ]; then
  js '["pointerdown","pointerup","pointercancel","touchstart","touchend","click"].forEach(function(t){document.addEventListener(t,function(e){console.log("EV "+t+" "+(e.target.id||e.target.tagName||e.target.nodeName)+" "+Math.round(e.clientX)+","+Math.round(e.clientY))},true)});var r=gear.getBoundingClientRect();"GEAR "+[r.left,r.top,r.width,r.height,innerWidth,innerHeight,devicePixelRatio,navigator.userAgent.match(/Chrome.[0-9]+/)].join(" ")'
  adb shell input tap $(xy 844 917); sleep 2; js 'settings.hidden+" "+PAD.pinned+" "+PAD.code'; shot g1; sleep 3; shot g2; exit 0; fi
a=$(xy 628 150); adb shell input tap $a; sleep 1; shot 2-tapped; js 'Kasa.all().filter(function(d){return d.on}).map(function(d){return d.key}).join()'
b=$(xy 131 150); set -- $a $b
adb shell "input motionevent DOWN $1 $2; sleep 1; input motionevent MOVE $(($1-60)) $2; input motionevent MOVE $((($1+$3)/2)) $((($2+$4)/2)); input motionevent MOVE $3 $4; sleep 1"; shot 3-moving; adb shell input motionevent UP $3 $4; sleep 1; shot 4-traded; js '"SPOTS "+JSON.parse(localStorage.spots).join()'
sudo python3 tools/tv.py > "$O/tv.txt" 2>&1 & sleep 3
tvb() { adb shell input tap $(xy $1 $2); sleep ${3:-4}; js 'console.log("TVROW "+msg.textContent+" lit "+/ on/.test(document.querySelector(".rk.power").className)+" "+JSON.stringify(TV.get()));1'; }
tvb 844 166 14; shot tv-1; tvb 885 795; tvb 803 795; tvb 897 381 2; tvb 844 381 2; tvb 806 600 2; tvb 881 600 8; tvb 844 166 9; shot tv-off; tvb 844 166 14; shot tv-on
adb shell input tap $(xy 628 150); sleep 2; js 'console.log("LEDS "+Kasa.all().filter(function(d){return /LED/.test(d.name)}).map(function(d){return d.name+":"+d.on}).join());1'
tvb 628 812 2; tvb 628 812 9; js 'console.log("AFTER ALL OFF on: "+Kasa.all().filter(function(d){return d.on}).map(function(d){return d.name}).join());1'; shot tv-alloff
grep -oE "(TVROW|LEDS|AFTER ALL OFF) .*" "$L" >> $O/results.txt; cat $O/tv.txt >> $O/results.txt
hold; shot 5-settings; js 'settings.querySelector(".done").click();1'
js 'Lock.make(true);1'; adb shell true; for n in 1 2; do js '[1,2,3,4,"OK"].forEach(function(k){document.querySelector("#kp [data-k=\""+k+"\"]").click()});1' 3; done; sleep 3; shot 6-pin; adb shell input tap 1134 1146; sleep 3; note "pinned: $(adb shell dumpsys activity activities | grep -m1 -i mLockTaskModeState)"
shot 7-pinned; adb shell input keyevent 3; sleep 2; note "after Home while pinned: $(adb shell dumpsys activity activities | grep -m1 -i ResumedActivity)"
hold; shot 8-asks-pin; js 'kc.click();1'
note "light before: $(adb shell dumpsys window windows | grep -A40 "$A/.*MainActivity" | grep -o -m1 'sbrt=[0-9.]*')"; sleep 66; note "light at rest: $(adb shell dumpsys window windows | grep -A40 "$A/.*MainActivity" | grep -o -m1 'sbrt=[0-9.]*')"
adb shell input tap $a; sleep 1; note "light after a touch: $(adb shell dumpsys window windows | grep -A40 "$A/.*MainActivity" | grep -o -m1 'sbrt=[0-9.]*')"
if [ ! -f tools/onlytaps ]; then
running() { adb exec-out run-as $A ls files/web | tr '\r\n' '  '; }
note "screens at first: $(running)"; cp /tmp/up2/* /tmp/up/; sleep 50; note "after an update: $(running)"; shot 9-updated; js 'PAD.version+" "+JSON.parse(localStorage.spots)[0]+" "+document.querySelectorAll(".s").length'
cp /tmp/up4/* /tmp/up/; sleep 40; note "after an update signed by someone else: $(running)"
cp /tmp/up1/* /tmp/up/; sleep 35; note "after Tablet 1's update put in its place: $(running)"
adb shell appops set $A REQUEST_INSTALL_PACKAGES allow; adb shell appops set $A SYSTEM_ALERT_WINDOW allow; cp /tmp/up5/* /tmp/up/; sleep 2; js 'PAD.send({act:"update"})' 75; shot 10-app-update; adb logcat -d | grep -iE "background activity|BAL|Tablet2" | tail -8 >> $O/results.txt; note "app version now: $(adb shell dumpsys package $A | grep versionCode | tr -d '\r')"; note "on screen: $(adb shell dumpsys activity activities | grep -m1 -i ResumedActivity)"
fi
for v in "68 0" "68 1" "9 0"; do set -- $v; adb shell dumpsys battery set level $1; adb shell dumpsys battery set ac $2; adb shell dumpsys battery set usb 0; sleep 3; js 'console.log("BATT "+batt.innerText.trim()+" "+batt.className+" hidden "+batt.hidden+" low "+!low.hidden);1'; shot battery-$1-$2; done; grep -o 'BATT .*' "$L" >> $O/results.txt; adb shell dumpsys battery reset
note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"
exit 0
