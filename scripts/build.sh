#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

mode="${1:-debug}"
if [[ "$mode" != debug && "$mode" != release ]]; then
 echo 'Usage: bash scripts/build.sh [debug|release]' >&2
 exit 2
fi

sdk="${ANDROID_SDK_ROOT:-/root/android-sdk}"
bt="$sdk/build-tools/34.0.0"
jar="$sdk/platforms/android-34/android.jar"
deps="build/websocket.jar:build/slf4j.jar"
manifest=app/src/main/AndroidManifest.xml
mkdir -p "build/$mode"
work=$(mktemp -d "build/$mode/build.XXXXXX")
trap 'rm -rf -- "$work"' EXIT
mkdir "$work/classes" "$work/dex"

if [[ "$mode" == debug ]]; then
 sed 's/<application /<application android:debuggable="true" /' "$manifest" > "$work/AndroidManifest.xml"
 manifest="$work/AndroidManifest.xml"
 if [[ ! -f build/debug.keystore ]]; then
  keytool -genkeypair -keystore build/debug.keystore -storepass android -keypass android -alias androiddebugkey -dname 'CN=Android Debug' -keyalg RSA -validity 10000 >/dev/null 2>&1
 fi
 signing=(--ks build/debug.keystore --ks-pass pass:android --ks-key-alias androiddebugkey)
 asset=e-app-debug.apk
else
 : "${EAPP_SIGNING_KEYSTORE:?Set EAPP_SIGNING_KEYSTORE to the Android release keystore}"
 : "${EAPP_SIGNING_PASSWORD_FILE:?Set EAPP_SIGNING_PASSWORD_FILE to the keystore password file}"
 signing=(--ks "$EAPP_SIGNING_KEYSTORE" --ks-pass "file:$EAPP_SIGNING_PASSWORD_FILE" --ks-key-alias e-app-release)
 asset=Easter-e-app-Android.apk
fi

"$bt/aapt" package -f -M "$manifest" -I "$jar" -S app/src/main/res -A app/src/main/assets -F "$work/unsigned.apk"
if command -v javac >/dev/null; then
 javac --release 8 -classpath "$jar:$deps" -d "$work/classes" app/src/main/java/company/easter/android/*.java
else
 java -jar build/ecj.jar -8 -proc:none -bootclasspath "$jar:$bt/core-lambda-stubs.jar" -classpath "$deps" -d "$work/classes" app/src/main/java/company/easter/android/*.java
fi
find "$work/classes" -name '*.class' -print0 | xargs -0 "$bt/d8" --lib "$jar" --min-api 28 --output "$work/dex" build/websocket.jar build/slf4j.jar
(cd "$work/dex" && zip -q ../unsigned.apk classes.dex)
"$bt/zipalign" -f 4 "$work/unsigned.apk" "$work/aligned.apk"
"$bt/apksigner" sign "${signing[@]}" --v4-signing-enabled false --out "$work/$asset" "$work/aligned.apk"
verification=$("$bt/apksigner" verify --print-certs "$work/$asset")
if [[ "$mode" == release ]]; then
 certificate=c2151f6cd55d784e3885a4d1b5be7e595ef5d5652b9038f43cf110c2d00904c2
 if [[ "$verification" != *"Signer #1 certificate SHA-256 digest: $certificate"* ]]; then
  echo 'APK signing certificate does not match the published release certificate.' >&2
  exit 1
 fi
 if "$bt/aapt" dump badging "$work/$asset" | grep '^application-debuggable' >/dev/null; then
  echo 'The release APK is debuggable.' >&2
  exit 1
 fi
 (
  cd "$work"
  sha256sum "$asset" > SHA256SUMS
 )
 mv "$work/$asset" "$work/SHA256SUMS" build/release/
 echo "Built build/release/$asset"
else
 mv "$work/$asset" build/
 echo "Built build/$asset"
fi
