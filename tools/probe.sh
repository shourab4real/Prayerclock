# Which part stops the virtual tablet? Each is tried on a fresh start.
fresh() {
  pkill -9 -f qemu-system; sleep 4; emulator -avd tab -no-window -no-audio -no-boot-anim -no-snapshot -gpu ${GPU:-swiftshader_indirect} > /tmp/e.txt 2>&1 &
  timeout 200 adb wait-for-device shell 'while [ -z "$(getprop sys.boot_completed)" ]; do sleep 2; done'; sleep 12
  adb shell am start -W -n home.prayerclock/.MainActivity --es set "$SET" > /dev/null; sleep 15
}
try() { js "$2" 6; if [ "$(adb get-state 2>/dev/null)" = device ] && timeout 10 adb shell true; then note "$1: fine"; shot "3$3-$1"; else note "$1: STOPPED"; fresh; fi; js 'document.body.classList.remove("talk","hearing");1' 2; }
CSS='var s=document.createElement("style");s.id="p";document.getElementById("p")&&document.getElementById("p").remove();document.head.appendChild(s);s.textContent='
note "gpu ${GPU:-swiftshader_indirect}"
try words "$CSS\"#vglow,#vme{display:none!important}\";document.body.classList.add(\"talk\");1" 0
try glow "$CSS\"#vme{display:none!important}\";document.body.classList.add(\"talk\");1" 1
try face "$CSS\"#vglow,#vme u{display:none!important}\";document.body.classList.add(\"talk\");1" 2
try rings "$CSS\"#vglow{display:none!important}\";document.body.classList.add(\"talk\",\"hearing\");1" 3
try all "$CSS\"\";document.body.classList.add(\"talk\",\"hearing\");1" 4
try permission 'PAD.send({act:"listen",hints:[]});1' 5
