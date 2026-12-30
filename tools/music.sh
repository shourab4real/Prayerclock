# Music, against a pretend Google and YouTube: the phone's page, the login, the lists, what plays, what stops it, and the speakers.
python3 tools/music.py 8044 > $O/music.txt 2>&1 & sleep 1; at() { curl -s "http://127.0.0.1:8044/$1"; echo; }
begin() { adb shell am force-stop home.prayerclock; sleep 1; adb shell am start -W -n home.prayerclock/.MainActivity "$@" --es from http://10.0.2.2:8000/ --es music http://10.0.2.2:8044; sleep 14
js '["state","songs","now","sent","speakers","speakerNo"].forEach(function(k){var f=Music[k];Music[k]=function(){console.log("MUSIC "+k+" "+JSON.stringify([].slice.call(arguments)).slice(0,300));return f.apply(null,arguments)}});var bn=0,bf=Music.bars;Music.bars=function(t){if(bn++%40==0||t===null)console.log("BARS "+t);bf(t)};1'; }
adb shell pm grant home.prayerclock android.permission.RECORD_AUDIO; adb forward tcp:47914 tcp:47814
begin --es set "$SET"; js 'console.log("MARK open");Music.open();1' 4; shot m1
sleep 5; shot p1; js 'console.log("MARK sign in");document.querySelector("#mdoor .big").click();1' 12; shot p2; js 'console.log("MARK gym "+document.querySelectorAll("#mlists .it").length);[].filter.call(document.querySelectorAll("#mlists .it"),function(n){return/Gym/.test(n.textContent)})[0].click();document.querySelector("[data-k=pp]").click();1' 9; shot p3; js '"songs "+document.querySelectorAll("#msongs .it").length+" "+document.querySelector("#msongs").textContent.slice(0,60)'
js 'console.log("MARK empty");[].filter.call(document.querySelectorAll("#mlists .it"),function(n){return/Empty/.test(n.textContent)})[0].click();1' 30; shot p4; js 'Music.act({do:"stop"});PAD.send({act:"music",do:"door",on:true});1' 3
KEY_=$(js 'PAD.musicDoor=1;1' 1; grep -o '"door":"[^"]*' "$L" | tail -1 | grep -o '[^/]*$'); note "door key length ${#KEY_}"; P=http://127.0.0.1:47914
curl -s $P/ | tail -c 120 >> $O/results.txt; echo >> $O/results.txt; curl -s $P/$KEY_ > $O/phone.html; note "page $(wc -c < $O/phone.html)"
curl -s --data-urlencode "link=https://youtube.com/playlist?list=PLPRIVATE1234&si=x" $P/$KEY_ | grep -o 'class=s>[^<]*' | head -1 >> $O/results.txt
curl -s --data-urlencode "link=https://youtube.com/playlist?list=PLlinked12345&si=x" $P/$KEY_ | grep -o 'class=s>[^<]*' | head -1 >> $O/results.txt
sleep 2; shot m2; js 'console.log("MARK linked list");[].filter.call(document.querySelectorAll("#mlists .it"),function(n){return/Linked/.test(n.textContent)})[0].click();document.querySelector("[data-k=pp]").click();1' 8; shot m3; js 'JSON.stringify([].map.call(document.querySelectorAll("#msongs .it"),function(n){return n.textContent}))'
js 'console.log("MARK account");1' 1; js 'document.querySelector("[data-l=\"+\"]");PAD.send({act:"music",do:"door",on:true});1' 2; KEY_=$(grep -o '"door":"[^"]*' "$L" | tail -1 | grep -o '[^/]*$')
curl -s --data-urlencode "id=999-zzz.apps.googleusercontent.com" --data-urlencode "secret=GOCSPX-abcdefghijklmnop" $P/$KEY_ | grep -o 'class=s>[^<]*' | head -1 >> $O/results.txt; sleep 3; shot m4
curl -s --data-urlencode "id=123-abc.apps.googleusercontent.com" --data-urlencode "secret=GOCSPX-abcdefghijklmnop" $P/$KEY_ | grep -o 'class=s>[^<]*' | head -1 >> $O/results.txt; sleep 2; note "phone sees $(curl -s $P/$KEY_/now)"; shot m5; sleep 9; note "phone sees $(curl -s $P/$KEY_/now)"; shot m6
js 'console.log("key in page: "+/GOCSPX|"RT"|"AT"/.test(JSON.stringify(localStorage)+JSON.stringify(PAD.music)));1'
js 'console.log("MARK liked");document.querySelector("#mlists .it").click();1' 4; shot m6b
js 'console.log("MARK chill");[].filter.call(document.querySelectorAll("#mlists .it"),function(n){return/Chill/.test(n.textContent)})[0].click();1' 3; js 'document.querySelector("#msongs .it").click();1' 4; shot m7; js 'console.log("MARK runs on, skips the blocked one");1' 12
at "set?extra=2"; js 'console.log("MARK added on YouTube");PAD.send({act:"music",do:"songs",id:"PLchill00001"});1' 3
js 'console.log("MARK clock");Nav.home();1' 3; shot m8; js 'console.log("MARK alarm");PAD.send({act:"ring",time:"7:00",label:"Alarm"});1' 3; shot m9; adb shell input keyevent 4; taptext_ "Stop"; sleep 3
js 'Music.act({do:"resume"});1' 3; js 'console.log("MARK Quran");PAD.send({act:"quran"});1' 5; adb shell input keyevent 4; sleep 4; shot m10
at "set?x=1"; SH=$(grep -o '/play/[A-Za-z0-9_-]*' $O/phone.html | head -1); js 'console.log("MARK from the phone");1' 1
note "share: $(curl -s "$P$SH?v=https://youtu.be/dQw4w9WgXcQ?si=abc&t=42") / $(curl -s "$P$SH?v=https://example.com/watch?v=dQw4w9WgXcQ") / $(curl -s "$P/play/wrong?v=https://youtu.be/dQw4w9WgXcQ" | tail -c 60)"; sleep 5; shot m11
js 'console.log("MARK speakers");Music.open();document.querySelector("[data-k=sp]").click();1' 4; shot m12; adb shell pm grant home.prayerclock android.permission.BLUETOOTH_CONNECT; adb shell pm grant home.prayerclock android.permission.BLUETOOTH_SCAN; adb shell input keyevent 4; sleep 2; js 'PAD.send({act:"music",do:"speakers"});PAD.send({act:"music",do:"find"});1' 5; shot m13
js 'console.log("MARK off");Music.act({do:"stop"});1' 3; at "set?mode=ended"; begin; js 'console.log("MARK login ran out");Music.open();1' 6; shot m14; sleep 8; shot m15; js 'console.log("MARK log out");PAD.send({act:"music",do:"out"});1' 4; at "set?x=2" >> $O/results.txt
grep -E "MUSIC|BARS|MARK|TILE|key in|js \"|bars|music" "$L" | cut -c1-420 >> $O/results.txt; cat $O/music.txt | sort | uniq -c | sort -rn | head -40 >> $O/results.txt
note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"
