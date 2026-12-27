#!/bin/bash
# Runs the test build on a virtual tablet with pretend cameras and pretend updates.
set -x
O=$PWD/out-test; mkdir -p "$O"; L=$O/log.txt
adb wait-for-device; adb shell settings put global window_animation_scale 0; adb shell input keyevent 82
shot() { adb exec-out screencap -p > "$O/$1.png"; }
note() { echo "$*" | tee -a "$O/results.txt"; }
curl -sSL https://github.com/bluenviron/mediamtx/releases/download/v1.9.3/mediamtx_v1.9.3_linux_amd64.tar.gz | tar xz -C /tmp mediamtx
cat > /tmp/m.yml <<'Y'
rtspAuthMethods: [digest]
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
clip() { ffmpeg -loglevel error -re -f lavfi -i testsrc2=s=1280x720:r=15 -t $2 -c:v $3 -preset ultrafast -g 15 -pix_fmt yuv420p -f rtsp -rtsp_transport tcp rtsp://127.0.0.1:8554/live$1; }
mkdir -p /tmp/up; (cd /tmp/up && python3 -m http.server 8000 > "$O/http.txt" 2>&1) &
SET=$(python3 - <<'P'
import json,base64
k=[{'key':n,'dev':n,'name':n,'on':i%4==0,'off':False,'url':'https://use1-wap.tplinkcloud.com/'} for i,n in enumerate(['Room light','LED','Ceiling Fan','Shelf light','Closet light','Bathroom Light','Sound system','Shower light','Bathroom Fan'])]
c={'list':[{'name':n,'url':'rtsp://10.0.2.2:8554/live%d'%i} for i,n in enumerate(['Driveway','Backyard','Side'])],'user':'cam','pass':'pw12345','pop':'always','hide':{},'seen':{}}
print(base64.b64encode(json.dumps({'cams':json.dumps(c),'watch':json.dumps({'night':'off'}),'kasa':json.dumps({'id':'i','token':'T','list':k})}).encode()).decode())
P
)
adb logcat -c; adb logcat -v time PrayerClock:V AndroidRuntime:E '*:S' > "$L" &
adb install -r out-debug/PrayerClock.apk
adb shell am start -W -n home.prayerclock/.MainActivity --es set "$SET" --es from http://10.0.2.2:8000/
sleep 25; shot 1-clock
S=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${S%x*}; H=${S#*x}
if [ "$W" -lt "$H" ]; then t=$W; W=$H; H=$t; fi
sw() { adb shell input swipe $((W*$1/100)) $((H*$2/100)) $((W*$3/100)) $((H*$4/100)) 250; sleep 2; }
sw 95 15 40 15; sw 95 15 40 15; shot 2-modular; sw 95 15 40 15; sw 95 15 40 15; shot 3-switches
adb shell input tap $((W/2)) $((H/2)); sleep 2; shot 4-tapped
clip 0 9 libx264 & sleep 6; shot 5-camera; sleep 9; shot 6-after
clip 1 10 libx265 & clip 2 10 libx264 & sleep 8; shot 7-two; sleep 10
running() { adb exec-out run-as home.prayerclock ls files/web | tr '\r\n' '  '; }
note "screens at first: $(running)"
cp /tmp/up2/* /tmp/up/; sleep 215; note "after an update: $(running)"; shot 8-updated
cp /tmp/up3/* /tmp/up/; sleep 230; note "after a broken update: $(running) $(adb exec-out run-as home.prayerclock cat shared_prefs/updates.xml | tr -d '\n ')"; shot 9-after-broken
cp /tmp/up4/* /tmp/up/; sleep 200; note "after an update signed by someone else: $(running)"
adb shell appops set home.prayerclock REQUEST_INSTALL_PACKAGES allow
adb shell cmd role add-role-holder android.app.role.HOME home.prayerclock
cp /tmp/up5/* /tmp/up/; sleep 240; note "app version now: $(adb shell dumpsys package home.prayerclock | grep versionCode | tr -d '\r')"; shot 10-app-update
note "on screen: $(adb shell dumpsys activity activities | grep -m1 -i ResumedActivity)"
note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"
adb shell dumpsys gfxinfo home.prayerclock | head -30 > "$O/gfx.txt"
exit 0
