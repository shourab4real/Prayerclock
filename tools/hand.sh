# The finger, all the way: a video of a finger is Tablet 2's front camera, Tablet 2's real app looks at it, and Tablet 1's real app turns its music.
python3 tools/music.py 8044 > $O/music.txt 2>&1 & sleep 1
SET=$(python3 -c "import sys,json,base64;d=json.loads(base64.b64decode(sys.argv[1]));d['_link']=base64.b64encode(bytes(range(32))).decode();print(base64.b64encode(json.dumps(d).encode()).decode())" "$SET")
S5=$(python3 -c "
import json,base64
print(base64.b64encode(json.dumps({'kasa':json.dumps({'id':'i','token':'T','list':[]}),'_link':base64.b64encode(bytes(range(32))).decode()}).encode()).decode())")
adb shell settings put global cached_apps_freezer disabled; adb shell cmd deviceidle disable all > /dev/null
note "host $(date +%s.%N) tablet $(adb shell date +%s.%N)"; adb shell dumpsys media.camera | grep -iE "facing|orientation" | head -8 >> $O/results.txt
adb shell pm grant home.prayerclock android.permission.RECORD_AUDIO; adb shell am force-stop home.prayerclock; sleep 1
adb shell am start -W -n home.prayerclock/.MainActivity --es set "$SET" --es from http://10.0.2.2:8000/ --es music http://10.0.2.2:8044; sleep 14
js 'Music.open();1' 4; js 'document.querySelector("#mdoor .big").click();1' 12; js 'document.querySelector("#mlists .it").click();1' 4; js 'document.querySelector("#msongs .it").click();1' 6; shot h0
T2=home.prayerclock.two; adb install -r out-debug/PrayerClock-Tablet2.apk; for p in CAMERA RECORD_AUDIO; do adb shell pm grant $T2 android.permission.$p; done; adb logcat -v epoch Tablet2:V chromium:I AndroidRuntime:E '*:S' > $O/two.txt &
adb logcat -v epoch PrayerClock:V '*:S' > $O/one.txt & sleep 1
adb shell am start -W -n $T2/.MainActivity --es set "$S5" --es from http://10.0.2.2:8000/ --es one 127.0.0.1; sleep 30
(while true; do echo "$(date +%s.%N) $(adb shell cmd media_session volume --stream 3 --get | grep -o 'is [0-9]*')"; sleep .4; done) > $O/vol.txt &
t2() { adb shell "am start -n $T2/.MainActivity --es js '$1'" > /dev/null; }
t2 "Signs2.more()[0][2]();document.getElementById(\"lgo\").click();1"; for i in $(seq 1 14); do sleep 20; shot v$i; done; t2 "JSON.stringify(Signs2.more().map(function(r){return r.slice(0,2)}))"; sleep 2
adb shell "am start -n $T2/.MainActivity --es js 'JSON.stringify(Signs2.row().slice(0,2))'" > /dev/null; sleep 2
grep -aE "hands|js |E/|Error|VIDEO speed|SIGN" $O/two.txt | cut -c1-240 >> $O/results.txt; grep -a VOL $O/one.txt | tail -3 >> $O/results.txt
note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"
