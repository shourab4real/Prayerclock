#!/bin/bash
# Builds the clock with only Android's own tools: no Gradle and no libraries.
#   tools/build.sh OUT KEY.p12 [debug]
# OUT gets PrayerClock.apk, web.zip, manifest.json and manifest.sig. OUT must be a new folder.
set -euo pipefail
mkdir "$1"
OUT=$(realpath "$1"); KEY=$(realpath "$2"); DEBUG=${3:-}
cd "$(dirname "$0")/.."
SDK=${ANDROID_HOME:?}
T=$(ls -d "$SDK"/build-tools/3[4-9]* | sort -V | tail -1)
P=$(ls -d "$SDK"/platforms/android-3[5-9]* | sort -V | head -1)/android.jar
WEB=${WEB_VERSION:-$(git rev-list --count HEAD)}
APP=${APP_VERSION:-$(git rev-list --count HEAD -- app tools/build.sh web/fire.mp4)}
W=$(mktemp -d)
mkdir -p "$W"/{res,gen,cls,dex,assets}
cp -r web "$W/assets/web"
cp -r app/assets/* "$W/assets/"
echo "$WEB" > "$W/assets/web/version.txt"
"$T/aapt2" compile --dir app/res -o "$W/res/r.zip"
"$T/aapt2" link -I "$P" --manifest app/AndroidManifest.xml -A "$W/assets" -0 mp4 -0 ogg \
  --version-code "$APP" --version-name "$APP" ${DEBUG:+--debug-mode} --java "$W/gen" -o "$W/a.apk" "$W/res/r.zip"
javac -nowarn -source 17 -target 17 -classpath "$P" -d "$W/cls" $(find app/src "$W/gen" -name '*.java')
"$T/d8" --release --min-api 30 --lib "$P" --output "$W/dex" $(find "$W/cls" -name '*.class')
(cd "$W/dex" && zip -q "$W/a.apk" classes.dex)
"$T/zipalign" -f 4 "$W/a.apk" "$W/b.apk"
"$T/apksigner" sign --ks "$KEY" --ks-type PKCS12 --ks-pass pass:prayerclock --v4-signing-enabled false --out "$OUT/PrayerClock.apk" "$W/b.apk"
# the screens alone, without the big film, which only comes with the app
(cd "$W/assets/web" && zip -qr -X "$OUT/web.zip" . -x fire.mp4)
sha() { sha256sum "$1" | cut -d' ' -f1; }
printf '{"app":%s,"web":%s,"needs":%s,"apkSha":"%s","webSha":"%s"}' "$APP" "$WEB" "$(cat tools/needs)" \
  "$(sha "$OUT/PrayerClock.apk")" "$(sha "$OUT/web.zip")" > "$OUT/manifest.json"
openssl pkcs12 -in "$KEY" -passin pass:prayerclock -nocerts -nodes 2>/dev/null | openssl pkey -out "$W/k.pem"
openssl dgst -sha256 -sign "$W/k.pem" -out "$OUT/manifest.sig" "$OUT/manifest.json"
echo "app $APP, screens $WEB"
ls -la "$OUT"
