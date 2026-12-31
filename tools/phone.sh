# The owner's phone: the real door of Tablet 1, and Tablet 2 asked over the locked line.
pip install -q cryptography --break-system-packages 2>&1 | tail -1
K=abcdefghijklmnopqrstuvwx; LK=$(python3 -c "import base64;print(base64.b64encode(bytes(range(32))).decode())")
S6=$(python3 - "$SET" $K $LK <<'P'
import sys,json,base64
d=json.loads(base64.b64decode(sys.argv[1]));d['_phone']=sys.argv[2];d['_link']=sys.argv[3];d['agent']=json.dumps({'name':'Noor','me':'Sho','on':False,'as':[],'voice':''});print(base64.b64encode(json.dumps(d).encode()).decode())
P
)
adb shell am force-stop home.prayerclock; sleep 1; adb shell am start -W -n home.prayerclock/.MainActivity --es set "$S6" --es from http://10.0.2.2:8000/; sleep 18; adb forward tcp:47915 tcp:47815; U=http://127.0.0.1:47915/$K
post() { curl -s -m 12 -H 'X-Clock: 1' -d "$1" $U/ask; }
note "page $(curl -s -m 9 -o /tmp/p.html -w '%{http_code} %{size_download} %{content_type}' $U/) same $(cmp /tmp/p.html web/phone.html && echo yes)"
note "icon $(curl -s -m 9 -o /dev/null -w '%{http_code} %{size_download}' $U/phone-icon.png) font $(curl -s -m 9 -o /dev/null -w '%{http_code} %{size_download}' $U/mulish-700.woff2)"
note "wrong code $(curl -s -m 9 -o /dev/null -w '%{http_code}' http://127.0.0.1:47915/wrong/) other file $(curl -s -m 9 -o /dev/null -w '%{http_code}' $U/../shared_prefs/x.xml) index $(curl -s -m 9 -o /dev/null -w '%{http_code}' $U/index.html)"
note "from a web site $(curl -s -m 9 -o /dev/null -w '%{http_code}' -d '{"do":"all"}' $U/ask) by another name $(curl -s -m 9 -o /dev/null -w '%{http_code}' -H 'Host: evil.example:47815' $U/)"
note "all $(post '{"do":"all"}' | cut -c1-330)"
note "name $(post '{"do":"agent","tab":1,"name":"Layla","me":"Sho"}' | grep -o '"said":"[^"]*"\|"name":"[^"]*"' | tr '\n' ' ')"
python3 - <<'P' > /tmp/pic.json
import base64,json,os
print(json.dumps({'do':'agent','tab':1,'pic':'data:image/jpeg;base64,'+base64.b64encode(os.urandom(45000)).decode()}))
P
note "picture $(curl -s -m 12 -H 'X-Clock: 1' --data-binary @/tmp/pic.json $U/ask | grep -o '"said":"[^"]*"')"
note "pin refused $(post '{"do":"tap","tab":1,"i":1,"a":"Pin the clock, so nothing else opens","d":1}' | grep -o '"said":"[^"]*"')"
js 'PAD.send({act:"phone",do:"code"});1' 4; shot ph-code; js 'document.querySelectorAll("#phonecode button")[1].click();document.querySelectorAll("#phonecode button")[1].click();1' 4; K2=$(adb exec-out run-as home.prayerclock ls files | tr "\r\n" "  "); note "after a new code $(curl -s -m 9 -o /dev/null -w '%{http_code}' $U/)"
# Tablet 2, asked by a pretend Tablet 1
T2=home.prayerclock.two; adb shell am force-stop home.prayerclock; adb install -r out-debug/PrayerClock-Tablet2.apk; python3 tools/peer.py one 47812 phone > $O/ph2.txt 2>&1 &
sleep 1; S7=$(python3 -c "
import json,base64,sys
print(base64.b64encode(json.dumps({'kasa':json.dumps({'id':'i','token':'T','list':[{'key':'Shelf light','dev':'a','name':'Shelf light','on':False,'off':False,'url':'https://use1-wap.tplinkcloud.com/'}]}),'ears':json.dumps({'name':'Jarvis','voice':'Puck'}),'_link':sys.argv[1]}).encode()).decode())" $LK)
adb shell am start -W -n $T2/.MainActivity --es set "$S7" --es from http://10.0.2.2:8000/ --es one 10.0.2.2; sleep 30; shot ph-two; cut -c1-420 $O/ph2.txt >> $O/results.txt; note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"
