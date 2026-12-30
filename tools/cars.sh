# The cars, against pretend Dodge and Chevrolet services: signing in, every order, the PIN, and what goes wrong.
taptext() { adb shell uiautomator dump /sdcard/u.xml > /dev/null; set -- $(adb exec-out cat /sdcard/u.xml | tr '>' '\n' | grep -E "text=\"($1)\"" | tail -1 | grep -oE 'bounds="[^"]+"' | grep -oE '[0-9]+'); [ -n "$4" ] && adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)) && echo "TAPPED $1 $2" >> $O/taps.txt; }
python3 tools/cars.py 8033 > $O/cars.txt 2>&1 & sleep 1; at() { curl -s "http://127.0.0.1:8033/$1"; echo; }
begin() { adb shell am force-stop home.prayerclock; sleep 1; adb shell am start -W -n home.prayerclock/.MainActivity "$@" --es from http://10.0.2.2:8000/ --es cars http://10.0.2.2:8033; sleep 14
js '["state","done","step"].forEach(function(k){var f=Cars[k];Cars[k]=function(){var a=[].slice.call(arguments);console.log("CARS "+k+" "+JSON.stringify(a));return f.apply(null,a)}});var s=PAD.send;PAD.send=function(m){if(/speak/.test(m.act))console.log("SAYS "+m.text);s(m)};1'; }
ask() { js "Voice.close();nmic.click();setTimeout(function(){Voice.hear([\"$1\"])},300);1" ${2:-7}; }
adb shell pm grant home.prayerclock android.permission.RECORD_AUDIO; begin --es set "$SET"
js 'console.log("MARK before a PIN");PAD.send({act:"car",do:"dodge",mail:"a@b.c",pass:"good&pass=1",pin:"4321"});1' 4
js 'console.log("MARK signing in");PAD.send({act:"code",make:true,code:"1357",old:""});1' 4
js 'Cars.setup();kmail.value="a@b.c";kpass.value="wrong";kpin.value="4321";kdodge.click();1' 5; js 'kwhy.textContent'; js 'kpass.value="good&pass=1";kdodge.click();1' 6; js 'kwhy.textContent'; shot c1
js 'kgm.click();1' 6; shot c2-page; taptext "Sign in" || taptext "SIGN IN"; sleep 6; js 'kgwhy.textContent'; shot c3
js 'carset.querySelector(".done").click();Faces.to("switch");Cars.open();1' 3; shot c4
js 'console.log("key in page: "+/good|4321|MS|h\./.test(JSON.stringify(localStorage)+JSON.stringify(PAD.cars)));1'
js 'console.log("MARK by voice");1' 1; ask "lock the corvette"; ask "start the charger" 4; js 'Voice.hear(["yes"]);1' 9; shot c5-running
js 'console.log("MARK unlock without a PIN");PAD.send({act:"car",car:"gm",do:"unlock"});PAD.send({act:"code",code:"9999",car:"gm"});1' 5
js 'console.log("MARK unlock with it");1' 1; ask "unlock the charger" 3; shot c6-pin; js '"1357".split("").concat("OK").forEach(function(k){[].filter.call(document.querySelectorAll("#kp b"),function(b){return b.textContent==k})[0].click()});1' 8; shot c7-unlocked
at "set?mode=rel"; js 'console.log("MARK other address");1' 1; ask "lock the corvette" 8; at "set?mode=none"; ask "lock the corvette" 8; js 'Cars.setup();1' 3; shot c7b; js 'kgsaid.textContent'; js 'carset.querySelector(".done").click();1' 1
at "set?mode=refuse"; js 'console.log("MARK refused");1' 1; ask "start the corvette" 4; js 'Voice.hear(["yes"]);1' 9; shot c8-refused
at "set?mode=silent"; js 'console.log("MARK silent");1' 1; ask "lock the charger" 16; at "set?mode=gone"
begin; js 'console.log("MARK after a restart "+JSON.stringify(PAD.cars));1'; at "set?mode="; ask "lock both cars" 9; js 'console.log("MARK off");Cars.setup();kdout.click();kdout.click();1' 3; js 'JSON.stringify(PAD.cars)'; shot c9
at seen >> $O/results.txt; cat $O/taps.txt $O/cars.txt >> $O/results.txt; grep -E "CARS|SAYS|MARK|key in|js \"|car (gm|dodge)" "$L" | cut -c1-420 >> $O/results.txt
note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"
