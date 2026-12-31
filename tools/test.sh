#!/bin/bash
# Runs the test build on a virtual tablet with pretend cameras and pretend updates.
set -x
O=$PWD/out-test; mkdir -p "$O"; L=$O/log.txt
adb wait-for-device; adb shell settings put global window_animation_scale 0; adb shell input keyevent 82
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell cmd uimode night yes
shot() { adb exec-out screencap -p > "$O/$1.png"; }
note() { echo "$*" | tee -a "$O/results.txt"; }
curl -sSL https://github.com/bluenviron/mediamtx/releases/download/v1.9.3/mediamtx_v1.9.3_linux_amd64.tar.gz | tar xz -C /tmp mediamtx
cat > /tmp/m.yml <<'Y'
rtspAuthMethods: [digest]
rtspAddress: :8654
rtpAddress: :8700
rtcpAddress: :8701
rtmp: no
hls: no
webrtc: no
srt: no
authInternalUsers:
- {user: any, permissions: [{action: publish}]}
- {user: cam, pass: pw12345, permissions: [{action: read, path: live0}, {action: read, path: live2}, {action: read, path: live5}]}
- {user: cam2, pass: pw67890, permissions: [{action: read, path: live1}]}
paths: {all_others: {}}
Y
/tmp/mediamtx /tmp/m.yml > "$O/mtx.txt" 2>&1 &
clip() { ffmpeg -loglevel error -re -f lavfi -i testsrc2=s=1280x720:r=15 -t $2 -c:v $3 -preset ultrafast -g 15 -pix_fmt yuv420p -f rtsp -rtsp_transport tcp rtsp://127.0.0.1:8654/live$1; }
mkdir -p /tmp/up; (cd /tmp/up && python3 -m http.server 8000 > "$O/http.txt" 2>&1) &
SET=$(python3 - <<'P'
import json,base64
k=[{'key':n,'dev':n,'name':n,'on':i%4==0,'off':False,'url':'https://use1-wap.tplinkcloud.com/'} for i,n in enumerate(['Room light','LED','Ceiling Fan','Shelf light','Closet light','Bathroom Light','Sound system','Shower light','Bathroom Fan'])]
cs=[{'name':n,'url':'rtsp://10.0.2.2:8654/live%d'%i} for i,n in enumerate(['Driveway','Backyard','Side'])];cs[1].update(user='cam2',**{'pass':'pw67890'});c={'list':cs,'user':'cam','pass':'pw12345','pop':'always','hide':{},'seen':{}}
print(base64.b64encode(json.dumps({'cams':json.dumps(c),'watch':json.dumps({'night':'off'}),'kasa':json.dumps({'id':'i','token':'T','list':k})}).encode()).decode())
P
)
adb logcat -c; adb logcat -v time PrayerClock:V AndroidRuntime:E '*:S' > "$L" &
adb install -r out-debug/PrayerClock.apk
if [ -f tools/onlyeye ]; then
  python3 -m pip install -q --break-system-packages cryptography || pip install -q cryptography; mkdir -p /tmp/box/k
  ffmpeg -loglevel error -f lavfi -i smptebars=s=1280x720:r=15 -vf "drawtext=text='FULL %{n}':fontsize=120:x=80:y=80:fontcolor=white" -t 20 -c:v libx264 -preset ultrafast -bf 0 -g 30 -pix_fmt yuv420p /tmp/box/full.264 || ffmpeg -loglevel error -f lavfi -i smptebars=s=1280x720:r=15 -t 20 -c:v libx264 -preset ultrafast -bf 0 -g 30 -pix_fmt yuv420p /tmp/box/full.264
  sed -i 's/^rtspAuth.*/&/' /tmp/m.yml
  (while :; do python3 tools/box.py rsa 0; sleep .2; done) > "$O/box.txt" 2>&1 &
  python3 tools/cloud.py code > "$O/cloud.txt" 2>&1 & sleep 3; ls -la /tmp/box /tmp/box/k
  EYE="--es eufy http://10.0.2.2:8777 --es half $(cat /tmp/box/k/static)"
fi
adb shell am start -W -n home.prayerclock/.MainActivity --es set "$SET" --es from http://10.0.2.2:8000/ $EYE
sleep 25; shot 1-clock
S=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${S%x*}; H=${S#*x}
if [ "$W" -lt "$H" ]; then t=$W; W=$H; H=$t; fi
sw() { adb shell input swipe $((W*$1/100)) $((H*$2/100)) $((W*$3/100)) $((H*$4/100)) ${5:-250}; sleep 3; }
js() { adb shell "am start -n home.prayerclock/.MainActivity --es js '$1'" > /dev/null; sleep ${2:-2}; }
if [ -f tools/onlytv ]; then
  sudo python3 tools/tv.py > "$O/tv.txt" 2>&1 & sleep 4; tv() { curl -s "http://127.0.0.1:8001/test?$1" > /dev/null; echo "TV --- the owner: $1" | sudo tee -a "$O/tv.txt" > /dev/null; }
  adb shell pm grant home.prayerclock android.permission.RECORD_AUDIO; adb shell am force-stop home.prayerclock; sleep 1
  adb shell am start -W -n home.prayerclock/.MainActivity --es set "$SET" --es from http://10.0.2.2:8000/ --es tvfast 1; sleep 14
  js '["state","done","found"].forEach(function(k){var f=TV[k];TV[k]=function(a,b){console.log("TV."+k+" "+JSON.stringify(a)+" "+JSON.stringify(b));return f(a,b)}});var s=PAD.send;PAD.send=function(m){if(/speak/.test(m.act))console.log("SAYS "+m.text);s(m)};1'
  row() { js "[].filter.call(document.querySelectorAll(\"#rows .r\"),function(r){return /$1/.test(r.textContent)})[0].querySelector(\"b\").click();1" ${2:-2}; }
  js 'Faces.settings();1'; tv allow=no; row "Samsung TV" 34; shot t1-refused; tv allow=yes; row "Samsung TV" 32; js 'document.querySelectorAll("#rows .r").forEach(function(r){if(/TV/.test(r.textContent))console.log("ROW "+r.textContent)});[].filter.call(document.querySelectorAll("#rows .r"),function(r){return /Samsung TV/.test(r.textContent)})[0].scrollIntoView();1'; shot t2-connected; sleep 12
  js 'settings.querySelector(".done").click();"key in page: "+/12345678/.test(JSON.stringify(localStorage)+JSON.stringify(PAD.tv))'
  ask() { js "Voice.close();nmic.click();setTimeout(function(){Voice.hear([\"$1\"])},300);1" ${2:-6}; }
  ask "is the tv on"; ask "turn the tv up"; shot t3; ask "turn off the tv" 8; ask "turn on the tv" 30; ask "open youtube on the tv" 8; shot t4; tv app=home; sleep 60; tv app=home; sleep 70
  ask "turn off the tv" 8; tv deep=1; adb shell am force-stop home.prayerclock; sleep 1; adb shell am start -W -n home.prayerclock/.MainActivity; sleep 14; js '"after a restart "+JSON.stringify(TV.get())'; ask "open netflix on the tv" 30
  tv "deep=0&tells=0&linger=8"; ask "turn off the tv" 8; ask "turn on the tv" 18; ask "turn off the tv" 25; ask "turn on the tv" 22; tv "deep=1&deaf=1"; ask "turn off the tv" 10; ask "turn on the tv" 45; shot t5
  sudo pkill -f tools/tv.py; sleep 2; ask "turn off the tv" 20; js '"at the end "+JSON.stringify(TV.get())'
  grep -E "TV\.|SAYS|ROW|key in page|after a restart|at the end|tv " "$L" | cut -c1-420 >> $O/results.txt; cat $O/tv.txt >> $O/results.txt
  note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"; exit 0; fi
if [ -f tools/onlycars ]; then . tools/cars.sh; exit 0; fi
if [ -f tools/onlymusic ]; then taptext_() { adb shell uiautomator dump /sdcard/u.xml > /dev/null; set -- $(adb exec-out cat /sdcard/u.xml | tr ">" "\n" | grep -E "text=\"$1\"" | tail -1 | grep -oE "bounds=\"[^\"]+\"" | grep -oE "[0-9]+"); [ -n "$4" ] && adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }; . tools/music.sh; exit 0; fi
if [ -f tools/onlyphone ]; then . tools/phone.sh; exit 0; fi
if [ -f tools/onlyhand ]; then . tools/hand.sh; exit 0; fi
if [ -f tools/onlyguard ]; then . tools/guard.sh; exit 0; fi
if [ -f tools/onlyquick ]; then . tools/quick.sh; exit 0; fi
if [ -f tools/onlybrain ]; then
  python3 tools/brain.py > "$O/brain.txt" 2>&1 & sleep 1; adb shell pm grant home.prayerclock android.permission.RECORD_AUDIO; adb shell am force-stop home.prayerclock; sleep 1
  adb shell am start -W -n home.prayerclock/.MainActivity --es set "$SET" --es from http://10.0.2.2:8000/ --es brain http://10.0.2.2:8778/models/; sleep 14
  js 'console.log("BRAIN at first "+PAD.brain);["brain","thought"].forEach(function(k){var f=Voice[k];Voice[k]=function(a,b){console.log(k+" "+JSON.stringify(a)+" "+JSON.stringify(b));return f(a,b)}});var s=PAD.send;PAD.send=function(m){if(/speak|listen/.test(m.act))console.log("SEND "+JSON.stringify(m).slice(0,150));s(m)};Kasa.near=Kasa.far=Kasa.sync=function(){};Kasa.all().forEach(function(d){d.off=false;d.on=false});Kasa.set=function(d,on,f){console.log("SWITCH "+d.name+" "+on);d.on=on;f(null)};1'
  js 'Faces.settings();[].filter.call(document.querySelectorAll(".r"),function(r){return /Its brain/.test(r.textContent)})[0].querySelector("b").click();1' 3; shot b1
  js 'bkey.value="BAD-key-0123456789abcdef";bsave.click();1' 5; js 'bwhy.textContent'; js 'bkey.value="GOOD-key-0123456789abcdef";bsave.click();1' 5; js 'bwhy.textContent'; shot b2
  js 'brainset.querySelector(".done").click();settings.querySelector(".done").click();localStorage.length+" key in page: "+/GOOD/.test(JSON.stringify(localStorage))'
  ask() { js "Voice.close();nmic.click();setTimeout(function(){Voice.hear([\"$1\"])},300);1" ${2:-12}; }
  ask "why is the sky blue"; shot b3; ask "who was the first man on the moon"; ask "its getting dark in here"
  js 'PAD.send({act:"brainOff"});1' 3; js 'console.log("BRAIN after off "+PAD.brain);1'; js 'PAD.send({act:"brainKey",key:"GOOD-key-0123456789abcdef"});1' 4
  adb shell am force-stop home.prayerclock; sleep 1; adb shell am start -W -n home.prayerclock/.MainActivity; sleep 12; js 'console.log("BRAIN after a restart "+PAD.brain);1'
  note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"; exit 0; fi
if [ -f tools/onlylook ]; then for f in clock dial mod prayer switch weather cal; do js "Faces.to(\"$f\");1" 4; shot 9-$f; done; js 'Faces.to("switch");1' 3; adb shell input tap $((W/2)) $((H/2)); sleep 2; shot 9-tapped; adb shell input swipe $((W/2)) $((H/2)) $((W*7/10)) $((H*6/10)) 900; sleep 1; shot 9-dragged; js 'Faces.settings();1' 2; shot 9-settings; note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"; note "errors: $(grep -ciE 'uncaught|broken' "$L")"; exit 0; fi
F='document.body.dataset.face+" "+faces.style.transform+" "+innerWidth+"x"+innerHeight'
sw 80 10 20 10 1500; js "$F"; sw 80 85 20 85 400; js "$F"; js 'fire.pause();document.body.classList.add("plain");1'; sw 80 10 20 10 1500; js "$F"; sw 80 85 20 85 300; js "$F"; js 'fire.play();document.body.classList.remove("plain");var t=[],q=performance.now();window.gaps=t;requestAnimationFrame(function f(x){t.push(Math.round(x-q));q=x;if(t.length<400)requestAnimationFrame(f)});1' 1; for i in 1 2 3; do adb shell input swipe $((W*80/100)) $((H/10)) $((W*20/100)) $((H/10)) 200; adb shell input swipe $((W*20/100)) $((H/10)) $((W*80/100)) $((H/10)) 200; done; js 'gaps.join(" ")'
if [ -f tools/onlyeye ]; then
  words() { js 'localStorage.cams' 1; }
  js 'Faces.settings();rows.scrollIntoView(false);1' 2; js '[].filter.call(document.querySelectorAll(".r"),function(r){return /eufy|camera/i.test(r.textContent)}).map(function(r){return r.textContent}).join(" / ")'; js '[].filter.call(document.querySelectorAll(".r"),function(r){return /Full live/.test(r.textContent)})[0].scrollIntoView({block:"center"});1'; shot 80-settings
  js 'Cams.lines()[0][2]();email.value="me@x.com";epass.value="nope";1' 2; shot 81-signin; js 'esave.click();1' 6; js 'ewhy.textContent'
  js 'epass.value="secret1";esave.click();1' 7; shot 82-code; js 'ecode.value="123456";esave.click();1' 9; shot 83-first; js 'msg.textContent+" | "+JSON.parse(localStorage.cams).list.map(function(c){return c.name+"="+c.eye}).join(", ")'
  sleep 2; adb shell input tap 960 600; sleep 3; js 'settings.querySelector(".done").click();1'; sleep 12; shot 84-closed
  clip 0 3 libx264 & sleep 5; shot 85-motion; sleep 5; shot 86-stays; sleep 12; shot 87-gone; sleep 12; shot 88-gone; js 'PAD.send({act:"camOpen",i:0})' 5; shot 89-tapped; adb shell input tap 960 600; sleep 3
  note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"; exit 0; fi
if [ -f tools/onlycams ]; then js 'localStorage.cams'; for n in 0 1; do clip $n 16 libx264 & sleep 11; shot 7$n-clip; js 'Cams.list().map(function(d){return d.name+":"+d.word}).join(", ")'; sleep 9; done; sleep 25; clip 0 3 libx264 & sleep 6; shot 72-short; sleep 9; shot 73-stays; sleep 9; shot 74-stays; sleep 22; shot 75-gone; js 'JSON.parse(localStorage.cams).list.map(function(c){return c.url.split("/").pop()}).join(" ")+" | "+msg.textContent'; js 'Cams.open();1' 2; shot 77-form; js 'camset.querySelector(".done").click();PAD.send({act:"camOpen",i:1})' 9; shot 78-says; js 'Cams.open();cu1.value="";cn0.focus();cn0.select();document.execCommand("copy");document.activeElement.blur();1' 3
  js 'var r=cu1.getBoundingClientRect(),q=devicePixelRatio;"PASTE "+Math.round((r.left+r.width/2)*q)+" "+Math.round((r.top+r.height/2)*q)' 2
  XY=$(grep -o 'PASTE [0-9]* [0-9]*' "$L" | tail -1 | cut -d' ' -f2-); set -- $XY
  adb shell input tap $1 $2; sleep 2; js 'var r=cu1.getBoundingClientRect(),q=devicePixelRatio;"PASTE "+Math.round((r.left+r.width/2)*q)+" "+Math.round((r.top+r.height/2)*q)' 2
  XY=$(grep -o 'PASTE [0-9]* [0-9]*' "$L" | tail -1 | cut -d' ' -f2-); set -- $XY; adb shell input swipe $1 $2 $1 $2 1200; sleep 2; shot 79-paste; note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"; exit 0; fi
if [ -f tools/onlyvoice ]; then js 'batt.textContent+" "+batt.className'; js 'Faces.to("dial")' 3; shot 60-battery; clip 0 14 libx264 & sleep 9; shot 61-camera-pops; sleep 14; js 'PAD.send({act:"camOpen",i:1})' 9; shot 62-camera-says; adb shell input keyevent 4; sleep 2; . tools/voice.sh; exit 0; fi
if [ -f tools/onlyathan ]; then . tools/new.sh; touch tools/onlyupdate; fi
if [ -f tools/onlynew ]; then . tools/new.sh; clip 0 12 libx264 & sleep 7; shot 48-camera; sleep 9; touch tools/onlyupdate; fi
if [ ! -f tools/onlyupdate ]; then
js 'Faces.to("mod")' 4; shot 2-modular; js 'Faces.to("switch")' 4; shot 3-switches
adb shell input tap $((W/2)) $((H/2)); sleep 3; shot 4-tapped; js "$F"
js 'var t=[],n=0,q=performance.now();requestAnimationFrame(function f(x){t.push(x-q);q=x;if(++n<120)requestAnimationFrame(f);else window.fps=t.slice(5).reduce(function(a,b){return a+b})/115});1' 12; js 'window.fps'
js 'Nav.home();1' 3; adb shell input keyevent 4; sleep 1
js 'Faces.to("weather")' 3; js 'Faces.to("switch")' 3; shot 19-nav; js 'nback.click();1' 3; js 'document.body.dataset.face'; js 'Faces.settings();1' 1; shot 20-nav-settings; js 'nback.click();1' 1; js 'settings.hidden+" "+document.body.dataset.face'; js 'nhome.click();1' 3; js 'document.body.dataset.face'
js 'PAD.send({act:"youtube"})' 12; shot 21-nav-youtube; adb shell input tap $((W*13/100)) $((H*87/100)); sleep 3; shot 22-nav-home
clip 0 14 libx264 & sleep 7; shot 23-nav-camera; adb shell input tap $((W*4/100)) $((H*94/100)); sleep 3; shot 24-camera-closed; sleep 8

sudo iptables -t nat -A OUTPUT -p tcp -d 127.0.0.1 --dport 554 -j REDIRECT --to-ports 8654
js 'Cams.open();cfind.click();1' 16; js 'cl0.value+" | "+cwhy.textContent'; shot 18-find; js 'camset.querySelector(".done").click();1'

js 'PAD.send({act:"youtube"})' 12
tube() { adb shell "am start -n home.prayerclock/.MainActivity --es tube '$1'" > /dev/null; sleep ${2:-2}; }
V='(function(){var v=document.querySelector("video");return location.pathname+" "+(v?v.currentTime+" paused "+v.paused+" "+v.videoWidth:"no video")+" "+document.title})()'
tube 'location.href="/watch?v=aqz-KE-bpKQ"' 25; tube "$V"; shot 13-youtube
tube 'var v=document.querySelector("video");v&&(v.muted=true,v.play());1' 10; tube "$V"
clip 0 9 libx264 & sleep 6; shot 14-camera-over-youtube; tube "$V"; sleep 9; tube "$V"; shot 15-youtube-again
js 'Nav.home();1' 1; adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 2
. tools/new.sh
clip 0 9 libx264 & sleep 6; shot 5-camera; sleep 9; shot 6-after
clip 1 10 libx265 & clip 2 10 libx264 & sleep 8; shot 7-two; sleep 10
running() { adb exec-out run-as home.prayerclock ls files/web | tr '\r\n' '  '; }
note "screens at first: $(running)"
cp /tmp/up2/* /tmp/up/; sleep 50; note "after an update: $(running)"; shot 8-updated
cp /tmp/up3/* /tmp/up/; sleep 60; note "after a broken update: $(running) $(adb exec-out run-as home.prayerclock cat shared_prefs/updates.xml | tr -d '\n ')"; shot 9-after-broken
cp /tmp/up4/* /tmp/up/; sleep 45; note "after an update signed by someone else: $(running)"
fi
adb shell appops set home.prayerclock SYSTEM_ALERT_WINDOW allow
cp /tmp/up5/* /tmp/up/; note "may install: $(adb shell appops get home.prayerclock REQUEST_INSTALL_PACKAGES | tr -d '\r\n')"; sleep 3
js 'PAD.send({act:"update"})' 12; shot 25-allow; note "asking: $(adb shell dumpsys activity activities | grep -m1 -i ResumedActivity)"
adb shell input tap $((W*967/1000)) $((H*467/1000)); sleep 3; shot 26-allowed; adb shell input keyevent 4; sleep 6; js 'PAD.send({act:"update"})' 1; shot 27-going; sleep 75; note "app version now: $(adb shell dumpsys package home.prayerclock | grep versionCode | tr -d '\r')"; shot 10-app-update
note "on screen: $(adb shell dumpsys activity activities | grep -m1 -i ResumedActivity)"
[ -f tools/onlyupdate ] && { note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"; exit 0; }
adb shell am start -W -n home.prayerclock/.MainActivity; sleep 8; sw 50 4 50 60; shot 11-panel; sw 50 60 50 10
adb shell appops write-settings; adb shell reboot; sleep 5; timeout 200 adb wait-for-device shell 'while [ -z "$(getprop sys.boot_completed)" ]; do sleep 2; done'; sleep 120; adb logcat -d -v time | grep -iE 'PrayerClock|background activity' | tail -20 > $O/boot.txt; shot 12-after-restart; note "after a restart: $(adb shell dumpsys activity activities | grep -m1 -i ResumedActivity)"
note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"
adb shell dumpsys gfxinfo home.prayerclock | head -30 > "$O/gfx.txt"
exit 0
