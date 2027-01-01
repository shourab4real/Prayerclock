# Away mode, all the way: set up on the phone page, a video of a room is the front camera, and a pretend Telegram gets what is sent.
pip install -q cryptography --break-system-packages 2>&1 | tail -1; sudo apt-get -qq install -y ffmpeg > /dev/null 2>&1
pip install -q playwright aiohttp --break-system-packages 2>&1 | tail -1
python3 tools/mailbox.py 8088 > $O/mail.txt 2>&1 &
python3 tools/tgram.py 8046 $O > $O/tg.txt 2>&1 &
K=abcdefghijklmnopqrstuvwx; S6=$(python3 - "$SET" $K <<'P'
import sys,json,base64
d=json.loads(base64.b64decode(sys.argv[1]));d['_phone']=sys.argv[2];print(base64.b64encode(json.dumps(d).encode()).decode())
P
)
adb shell pm grant home.prayerclock android.permission.RECORD_AUDIO; adb shell pm grant home.prayerclock android.permission.CAMERA; adb shell am force-stop home.prayerclock; sleep 1
adb logcat -v epoch PrayerClock:V chromium:I AndroidRuntime:E '*:S' > $O/guard.txt &
go() { adb shell am start -W -n home.prayerclock/.MainActivity --es set "$S6" --es from http://10.0.2.2:8000/ --es tell http://10.0.2.2:8046 --es mail ws://10.0.2.2:8088/peerjs; sleep 18; adb forward tcp:47915 tcp:47815; }
go; U=http://127.0.0.1:47915/$K; post() { curl -s -m 12 -H 'X-Clock: 1' -d "$1" $U/ask; }
g() { python3 -c "import sys,json;print(json.dumps(json.load(sys.stdin)['one']['guard']))"; }
note "before $(post '{"do":"all"}' | g)"
lock() { python3 - "$1" "$2" <<'P'
import sys
from cryptography.hazmat.primitives.asymmetric import rsa,padding
print('%x'%int.from_bytes(rsa.RSAPublicNumbers(65537,int(sys.argv[1],16)).public_key().encrypt(sys.argv[2].encode(),padding.PKCS1v15()),'big'))
P
}
N=$(post '{"do":"key"}' | python3 -c "import sys,json;print(json.load(sys.stdin)['key'])"); note "key ${#N}"
post "{\"do\":\"away\",\"k\":\"token\",\"v\":\"$(lock $N 999999999:AAH-wrongwrongwrongwrongwrongwrongwr)\"}" > /dev/null; sleep 3; note "wrong code $(post '{"do":"all"}' | g)"
post "{\"do\":\"away\",\"k\":\"token\",\"v\":\"$(lock $N 123456789:AAH-abcdefghijklmnopqrstuvwxyz_0123)\"}" > /dev/null; sleep 4; A=$(post '{"do":"all"}' | g); note "right code $A"
curl -s http://127.0.0.1:8046/tap/$(echo "$A" | grep -o 'start=[A-Za-z0-9_-]*' | cut -d= -f2) > /dev/null; sleep 5; note "after Start $(post '{"do":"all"}' | g)"
tap() { curl -s http://127.0.0.1:8046/$1 > /dev/null; }
see() { L2=$(curl -s http://127.0.0.1:8046/link | python3 -c "import sys,json;print(json.load(sys.stdin)['link'])"); timeout 150 python3 tools/watch.py "$L2" "$@" >> $O/results.txt 2>&1; }
cam() { note "$1: camera $(adb shell dumpsys media.camera | grep -A40 'Active Camera Clients' | grep -c 'home.prayerclock') $(grep -ac 'live connected' $O/guard.txt)"; }
if [ -f tools/onlyguardall ]; then
note "== live"; tap stranger/Watch%20live; tap old/Watch%20live; sleep 4; note "after a stranger and an old wish: $(curl -s http://127.0.0.1:8046/link)"
cam "before"; tap "say/Watch%20live"; sleep 5; cam "live asked"; shot l-asked; see $O/l1 12; sleep 8; cam "just after closing"; sleep 60; cam "a minute after closing"
note "== the same link when it is over"; see $O/l2 24
note "== video cannot get through"; tap "say/Watch%20live"; sleep 4; see $O/l3 blocked 60; sleep 12; note "pictures $(curl -s http://127.0.0.1:8046/link)"; tap say/stop; sleep 6; A1=$(curl -s http://127.0.0.1:8046/link); sleep 8; note "stopped: $A1 then $(curl -s http://127.0.0.1:8046/link)"; cam "after stop"
note "== photo now, and a word it does not know"; tap "say/Photo%20now"; sleep 14; tap say/hello; sleep 3
note "== away mode and live together"; post '{"do":"away","k":"on"}' > /dev/null; sleep 12; tap "say/Watch%20live"; sleep 4; see $O/l4 25; sleep 20; note "$(post '{"do":"all"}' | g)"; post '{"do":"away","k":"off"}' > /dev/null; sleep 8; cam "away off"
note "== the service is away"; pkill -f mailbox.py; tap "say/Watch%20live"; sleep 30; note "$(curl -s http://127.0.0.1:8046/link)"; tap say/stop; sleep 3
note "crashes so far: $(grep -c 'FATAL EXCEPTION' "$L")"
post '{"do":"away","k":"test"}' > /dev/null; sleep 14; post '{"do":"away","k":"on"}' > /dev/null; sleep 2; note "on $(post '{"do":"all"}' | g)"; js 'JSON.stringify(Guard.row().slice(0,2))'; shot g-on
sleep 75; shot g-watching; note "watching $(post '{"do":"all"}' | g)"
adb shell svc wifi disable; adb shell svc data disable; sleep 40; adb shell svc wifi enable; adb shell svc data enable; sleep 35; adb forward tcp:47915 tcp:47815; note "after no internet $(post '{"do":"all"}' | g)"
S6=$(python3 -c "import base64;print(base64.b64encode(b'{}').decode())"); adb shell am force-stop home.prayerclock; sleep 2; go; sleep 30; note "after a restart $(post '{"do":"all"}' | g)"
post '{"do":"away","k":"off"}' > /dev/null; sleep 6; note "off $(post '{"do":"all"}' | g)"; adb shell dumpsys media.camera | grep -i "active camera" | head -3 >> $O/results.txt; note "left in the box: $(adb shell run-as home.prayerclock ls files/guard | tr '\r\n' '  ')"
else
a() { note "$1: $(adb shell dumpsys power | grep -m1 mWakefulness= | tr -d ' \r') $(adb shell dumpsys activity activities | grep -m1 -i ResumedActivity | grep -o 'u0 [^ ]*') $(post '{"do":"all"}' | g | cut -c100-)"; }
adb shell appops set home.prayerclock SYSTEM_ALERT_WINDOW allow; note "service: $(adb shell dumpsys activity services home.prayerclock | grep -c 'isForeground=true')"; shot v-0
for x in Watch%20live Photo%20now Away%20off Watch%20live; do tap say/$x; done; sleep 12
adb shell input keyevent 223; sleep 90; a "dark for a while"; tap say/Away%20off; sleep 6; a "still dark"; tap "say/Photo%20now"; sleep 16; a "woken for a photo"; shot v-1
adb shell input keyevent 223; sleep 20; tap "say/Watch%20live"; sleep 9; see $O/l6 10; a "woken for live"
adb shell am start -a android.settings.SETTINGS > /dev/null; sleep 30; a "something else in front"; tap say/Away%20on; sleep 8; a "came back"; shot v-2; sleep 10
adb shell input keyevent 26; sleep 2; a "button pressed while away"; sleep 9; a "back by itself"; sleep 6; tap say/Away%20off; sleep 4
adb shell appops set home.prayerclock SYSTEM_ALERT_WINDOW deny; adb shell input keyevent 223; sleep 15; tap "say/Photo%20now"; sleep 16; a "woken without that permission"; adb shell appops set home.prayerclock SYSTEM_ALERT_WINDOW allow
adb shell settings put secure lockscreen.disabled 0; adb shell locksettings set-pin 1234; adb shell input keyevent 223; sleep 15; tap "say/Photo%20now"; sleep 16; a "woken with the tablet locked"; shot v-3; adb shell locksettings clear --old 1234
adb shell svc wifi disable; adb shell svc data disable; sleep 20; tap say/Update; sleep 125; adb shell svc data enable; adb shell svc wifi enable; sleep 50
adb shell run-as home.prayerclock sh -c "'kill -9 \$(pidof home.prayerclock)'"; sleep 25; a "killed, and back"
fi
cat $O/tg.txt >> $O/results.txt; for f in $(ls $O/tg*.mp4 2>/dev/null); do note "$(basename $f) $(ffprobe -v error -count_frames -select_streams v -show_entries stream=codec_name,width,height,nb_read_frames,duration -of csv=p=0 $f 2>&1)"; ffmpeg -v error -y -ss 4 -i $f -frames:v 1 ${f%.mp4}-frame.png; done
grep -aE "guard|film|E/|Uncaught|Error" $O/guard.txt | cut -c1-240 | head -30 >> $O/results.txt; note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"
