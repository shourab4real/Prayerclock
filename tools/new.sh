# Speaking, alarms and the PIN. Used by test.sh.
taptext() { adb shell uiautomator dump /sdcard/u.xml > /dev/null; set -- $(adb exec-out cat /sdcard/u.xml | tr '>' '\n' | grep -iE "text=\"($1)\"" | tail -1 | grep -oE 'bounds="[^"]+"' | grep -oE '[0-9]+'); [ -n "$4" ] && adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
top() { note "$1: $(adb shell dumpsys activity activities | grep -m1 -i topResumedActivity) $(adb shell dumpsys activity activities | grep -m1 mLockTaskModeState)"; }
js 'nmic.click();1' 4; shot 30-mic; adb get-state || { sudo dmesg | tail -20; note "the virtual tablet stopped"; exit 0; }; top "microphone"; taptext 'While using the app'; sleep 5; shot 31-listening; sleep 9; shot 32-quiet; js 'va.textContent'
js 'Voice.close();nmic.click();Voice.hear(["when is Maghrib"]);1' 2; shot 33-answer; sleep 8; js 'document.body.className'
js 'Voice.close();Voice.open();aname.value="Noor";ame.value="Sho";agform.requestSubmit();1' 5; shot 38-teach; js 'localStorage.agent+" "+msg.textContent'; js 'Voice.heard(["hey noor"],true);Voice.heard(["hey nor"],true);tskip.click();Voice.heard(["hey noor when is asr"],true);1' 2; shot 39-named; js 'Voice.close();Voice.open();apick.click();1' 5; shot 49-pictures; top "picture chooser"; adb shell input keyevent 4; sleep 2; js 'agent.querySelector(".done").click();1' 1
js 'var d=new Date(Date.now()+60000);Alarms.add(d.getHours(),d.getMinutes(),[]);Voice.close();PAD.send({act:"youtube",q:"quran recitation"});1' 10; shot 34-search; sleep 55; shot 35-ringing; note "sound: $(adb shell dumpsys audio | grep -m1 'USAGE_ALARM' | cut -c1-160)"; note "alarm set: $(adb shell dumpsys alarm | grep -c home.prayerclock)"
taptext 'Snooze 10 min'; sleep 3; shot 36-snoozed; js 'localStorage.alarms'; js 'Alarms.off();Nav.home();1'; adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 2
adb shell appops set home.prayerclock SYSTEM_ALERT_WINDOW allow
js 'var d=new Date(Date.now()+60000);Alarms.add(d.getHours(),d.getMinutes(),[]);1' 1; adb shell input keyevent 3; sleep 3; top "left the clock"; sleep 63; top "alarm brought it back"; shot 37-ringing-back; taptext 'Stop'; sleep 2; js 'localStorage.alarms'
js 'PAD.send({act:"pin"})' 3; shot 40-choose; js 'Lock.answer(false,0);kc.click();PAD.send({act:"code",make:true,code:"1234",old:"",pin:true});1' 4; shot 41-pinned; sleep 3; taptext 'Got it'; sleep 6; top "pinned"
js 'Faces.to("switch")' 3; adb shell input swipe $((W/2)) $((H-2)) $((W/2)) $((H/2)) 150; sleep .1; shot 42-swiped-up; sleep 2; shot 43-after; adb shell input swipe $((W/2)) 1 $((W/2)) $((H/2)) 150; sleep 2; shot 44-swiped-down; adb shell input keyevent 4
adb shell input keyevent 3; adb shell input keyevent 187; sleep 2; top "after Home and Recents"
js 'PAD.send({act:"settings",all:true});PAD.send({act:"home"});PAD.send({act:"open",name:"maps",apps:[]});1' 3; top "asked for other screens"
js 'Nav.home();Faces.settings();1' 2; shot 45-asks; js 'PAD.send({act:"code",code:"9999"});1' 4; js 'kw.textContent'; js 'PAD.send({act:"code",code:"1234"});1' 5; shot 46-settings; js 'PAD.send({act:"settings",all:true});1' 4; top "owner opened tablet settings"
adb shell input keyevent 4; sleep 5; shot 47-back; taptext 'Got it'; sleep 6; top "pinned again"
js 'Nav.home();Faces.settings();PAD.send({act:"code",code:"1234"});1' 5; js 'PAD.send({act:"pin"});1' 4; top "unpinned"; note "crashes: $(grep -c 'FATAL EXCEPTION' "$L")"
js 'Nav.home();1' 1
