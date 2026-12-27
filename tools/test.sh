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
- {user: cam, pass: pw12345, permissions: [{action: read}]}
paths: {all_others: {}}
Y
/tmp/mediamtx /tmp/m.yml > "$O/mtx.txt" 2>&1 &
clip() { ffmpeg -loglevel error -re -f lavfi -i testsrc2=s=1280x720:r=15 -t $2 -c:v $3 -preset ultrafast -g 15 -pix_fmt yuv420p -f rtsp -rtsp_transport tcp rtsp://127.0.0.1:8654/live$1; }
mkdir -p /tmp/up; (cd /tmp/up && python3 -m http.server 8000 > "$O/http.txt" 2>&1) &
SET=$(python3 - <<'P'
import json,base64
k=[{'key':n,'dev':n,'name':n,'on':i%4==0,'off':False,'url':'https://use1-wap.tplinkcloud.com/'} for i,n in enumerate(['Room light','LED','Ceiling Fan','Shelf light','Closet light','Bathroom Light','Sound system','Shower light','Bathroom Fan'])]
c={'list':[{'name':n,'url':'rtsp://10.0.2.2:8654/live%d'%i} for i,n in enumerate(['Driveway','Backyard','Side'])],'user':'cam','pass':'pw12345','pop':'always','hide':{},'seen':{}}
print(base64.b64encode(json.dumps({'cams':json.dumps(c),'watch':json.dumps({'night':'off'}),'kasa':json.dumps({'id':'i','token':'T','list':k})}).encode()).decode())
P
)
adb logcat -c; adb logcat -v time PrayerClock:V AndroidRuntime:E '*:S' > "$L" &
adb install -r out-debug/PrayerClock.apk
adb shell am start -W -n home.prayerclock/.MainActivity --es set "$SET" --es from http://10.0.2.2:8000/
sleep 25; shot 1-clock
S=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${S%x*}; H=${S#*x}
if [ "$W" -lt "$H" ]; then t=$W; W=$H; H=$t; fi
sw() { adb shell input swipe $((W*$1/100)) $((H*$2/100)) $((W*$3/100)) $((H*$4/100)) ${5:-250}; sleep 3; }
js() { adb shell "am start -n home.prayerclock/.MainActivity --es js '$1'" > /dev/null; sleep ${2:-2}; }
F='document.body.dataset.face+" "+faces.scrollLeft+" "+innerWidth+"x"+innerHeight+" "+(window.log||"")'
js 'window.log="";faces.addEventListener("scroll",function(){log+=Math.round(faces.scrollLeft)+" "});["touchstart","touchend","touchcancel"].forEach(function(t){document.addEventListener(t,function(e){log+=t.slice(5)+Math.round(performance.now()%1e5)+" "},{capture:true,passive:true})});var o=faces.scrollTo.bind(faces);faces.scrollTo=function(x){log+="TO"+x.left+x.behavior+" ";o(x)};1'
sw 80 10 20 10 1500; js "$F"; sw 80 85 20 85 400; js "$F"; js 'fire.pause();document.body.classList.add("plain");1'; sw 80 10 20 10 1500; js "$F"; sw 80 85 20 85 300; js "$F"; js 'JSON.stringify([getComputedStyle(faces).scrollSnapType,faces.scrollWidth,faces.clientWidth,navigator.userAgent])'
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
js 'PAD.send({act:"pin"})' 4; shot 16-pin; adb shell uiautomator dump /sdcard/u.xml > /dev/null; adb exec-out cat /sdcard/u.xml | tr '>' '\n' | grep -oE 'text="[^"]+"|bounds="[^"]+"' | tail -12
adb shell input tap 1133 1145; sleep 3
note "pinned: $(adb shell dumpsys activity activities | grep -m1 mLockTaskModeState)"
adb shell input keyevent 3; adb shell input keyevent 187; sleep 3; note "after pressing Home: $(adb shell dumpsys activity activities | grep -m1 -i ResumedActivity)"; shot 17-pinned

js 'PAD.send({act:"pin"})' 3; adb shell input keyevent 4; sleep 2; adb shell input keyevent 4; sleep 2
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
adb shell uiautomator dump /sdcard/u.xml > /dev/null; B=$(adb exec-out cat /sdcard/u.xml | tr '>' '\n' | grep 'class="android.widget.Switch"' | grep -oE 'bounds="[^"]+"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' '); set -- $B
adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 3; shot 26-allowed; adb shell input keyevent 4; sleep 6; js 'PAD.send({act:"update"})' 1; shot 27-going; sleep 75; note "app version now: $(adb shell dumpsys package home.prayerclock | grep versionCode | tr -d '\r')"; shot 10-app-update
note "on screen: $(adb shell dumpsys activity activities | grep -m1 -i ResumedActivity)"
adb shell am start -W -n home.prayerclock/.MainActivity; sleep 8; sw 50 4 50 60; shot 11-panel; sw 50 60 50 10
adb shell appops write-settings; adb shell reboot; sleep 5; timeout 200 adb wait-for-device shell 'while [ -z "$(getprop sys.boot_completed)" ]; do sleep 2; done'; sleep 120; adb logcat -d -v time | grep -iE 'PrayerClock|background activity' | tail -20 > $O/boot.txt; shot 12-after-restart; note "after a restart: $(adb shell dumpsys activity activities | grep -m1 -i ResumedActivity)"
note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"
adb shell dumpsys gfxinfo home.prayerclock | head -30 > "$O/gfx.txt"
exit 0
