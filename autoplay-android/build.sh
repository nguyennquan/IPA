#!/usr/bin/env bash
# Builds an APK without Gradle: javac -> D8 -> aapt2 -> zipalign -> apksigner.
#   ./build.sh           build/autoplay.apk, the app
#   ./build.sh standin   build/standin.apk, the made-up road for trying the app in an emulator
#
#   ANDROID_JAR  android.jar of API 34
#   AAPT2        aapt2 program
#   D8_JAR       jar that holds com.android.tools.r8.D8 (r8.jar, or lib/d8.jar of the build-tools)
#   KEYS         folder for the signing key, outside this repository; made on first use
# zipalign and apksigner must be on the PATH.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_JAR:?}" "${AAPT2:?}" "${D8_JAR:?}"
KEYS="${KEYS:-$HOME/.autoplay-keys}"
case "${1:-app}" in
  app) NAME=autoplay; ROOT=app; SOURCES="$(find core/src app/src -name '*.java')" ;;
  standin) NAME=standin; ROOT=standin; SOURCES="$(find core/src core/test/local/runner/autoplay/sim standin/src -name '*.java' ! -name Png.java)" ;;
  *) echo "app or standin" >&2; exit 2 ;;
esac
OUT="build/$NAME"
rm -rf "$OUT" && mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/res"

[ ! -d "$ROOT/res" ] || "$AAPT2" compile --dir "$ROOT/res" -o "$OUT/res/res.zip"
"$AAPT2" link -I "$ANDROID_JAR" --manifest "$ROOT/AndroidManifest.xml" --java "$OUT/gen" -o "$OUT/plain.apk" $(find "$OUT/res" -name '*.zip')
javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 -cp "$ANDROID_JAR" -d "$OUT/classes" $SOURCES $(find "$OUT/gen" -name '*.java')
java -cp "$D8_JAR" com.android.tools.r8.D8 --release --min-api 24 --lib "$ANDROID_JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
(cd "$OUT/dex" && zip -q -X ../plain.apk classes.dex)
zipalign -f 4 "$OUT/plain.apk" "$OUT/aligned.apk"

if [ ! -f "$KEYS/autoplay.p12" ]; then
  mkdir -p "$KEYS" && chmod 700 "$KEYS"
  (umask 077; head -c 24 /dev/urandom | base64 | tr -d '\n' > "$KEYS/password")
  keytool -genkeypair -keystore "$KEYS/autoplay.p12" -storetype PKCS12 -storepass:file "$KEYS/password" -alias autoplay \
    -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Auto Play" 2>/dev/null
  chmod 600 "$KEYS/autoplay.p12"
fi
apksigner sign --ks "$KEYS/autoplay.p12" --ks-pass "file:$KEYS/password" --min-sdk-version 24 --out "build/$NAME.apk" "$OUT/aligned.apk"
apksigner verify --verbose --min-sdk-version 24 "build/$NAME.apk"
sha256sum "build/$NAME.apk"
