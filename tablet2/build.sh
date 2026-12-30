#!/bin/bash
# Builds Tablet 2, the switches alone, with only Android's own tools.
#   tablet2/build.sh OUT KEY.p12 [debug]
# Adds PrayerClock-Tablet2.apk, tablet2.zip, tablet2.json and tablet2.sig to OUT. Its versions count only its own changes.
set -euo pipefail
mkdir -p "$1"
OUT=$(realpath "$1"); KEY=$(realpath "$2"); DEBUG=${3:-}
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:?}
T=$(ls -d "$SDK"/build-tools/3[4-9]* | sort -V | tail -1)
P=$(ls -d "$SDK"/platforms/android-3[5-9]* | sort -V | head -1)/android.jar
WEB=${WEB_VERSION:-$(git rev-list --count HEAD -- .)}
APP=${APP_VERSION:-$(git rev-list --count HEAD -- app build.sh ../app/assets/hands)}
W=$(mktemp -d)
mkdir -p "$W"/{res,gen,cls,dex,assets}
cp -r web "$W/assets/web"
cp ../app/assets/ear.bin "$W/assets/"
cp -r ../app/assets/hands "$W/assets/hands"
echo "$WEB" > "$W/assets/web/version.txt"
"$T/aapt2" compile --dir app/res -o "$W/res/r.zip"
"$T/aapt2" link -I "$P" --manifest app/AndroidManifest.xml -A "$W/assets" \
  --version-code "$APP" --version-name "$APP" ${DEBUG:+--debug-mode} --java "$W/gen" -o "$W/a.apk" "$W/res/r.zip"
javac -nowarn -source 17 -target 17 -classpath "$P" -d "$W/cls" $(find app/src "$W/gen" -name '*.java')
"$T/d8" --release --min-api 30 --lib "$P" --output "$W/dex" $(find "$W/cls" -name '*.class')
(cd "$W/dex" && zip -q "$W/a.apk" classes.dex)
"$T/zipalign" -f 4 "$W/a.apk" "$W/b.apk"
"$T/apksigner" sign --ks "$KEY" --ks-type PKCS12 --ks-pass pass:prayerclock --v4-signing-enabled false --out "$OUT/PrayerClock-Tablet2.apk" "$W/b.apk"
(cd "$W/assets/web" && zip -qr -X "$OUT/tablet2.zip" .)
sha() { sha256sum "$1" | cut -d' ' -f1; }
printf '{"for":"tablet2","app":%s,"web":%s,"needs":%s,"apkSha":"%s","webSha":"%s"}' "$APP" "$WEB" "$(cat needs)" \
  "$(sha "$OUT/PrayerClock-Tablet2.apk")" "$(sha "$OUT/tablet2.zip")" > "$OUT/tablet2.json"
openssl pkcs12 -in "$KEY" -passin pass:prayerclock -nocerts -nodes 2>/dev/null | openssl pkey -out "$W/k.pem"
openssl dgst -sha256 -sign "$W/k.pem" -out "$OUT/tablet2.sig" "$OUT/tablet2.json"
echo "Tablet 2: app $APP, screens $WEB"
ls -la "$OUT"
