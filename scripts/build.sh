#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

# debug: both editions, for testing. release: both editions, signed, from one commit: the APK on our
# website, which updates itself, and the bundle Google Play takes. They are never released apart.
mode="${1:-debug}"
if [[ "$mode" != debug && "$mode" != release ]]; then
 echo 'Usage: bash scripts/build.sh [debug|release]' >&2
 exit 2
fi

sdk="${ANDROID_SDK_ROOT:-/root/android-sdk}"
bt="$sdk/build-tools/36.0.0"
# Gradle builds the app since 0.1.25: Firebase Cloud Messaging (ringing a closed phone) is an
# AAR tree the old aapt/ECJ/d8 line could not link. Java 21 and Gradle are pinned: the wrapper
# checks the distribution's SHA-256, and JAVA_HOME defaults to the toolchain installed for it.
export JAVA_HOME="${JAVA_HOME_21:-/root/.local/toolchains/jdk-21.0.13.1+2}"
[[ -f app/google-services.json ]] || { echo 'app/google-services.json is missing (Firebase project easter-company-accounts).' >&2; exit 1; }
[[ -f local.properties ]] || echo "sdk.dir=$sdk" > local.properties
mkdir -p "build/$mode"
if [[ "$mode" == debug ]]; then
 if [[ ! -f build/debug.keystore ]]; then
  keytool -genkeypair -keystore build/debug.keystore -storepass android -keypass android -alias androiddebugkey -dname 'CN=Android Debug' -keyalg RSA -validity 10000 >/dev/null 2>&1
 fi
 ./gradlew -q --no-daemon testApkDebugUnitTest assembleDebug
 cp app/build/outputs/apk/apk/debug/app-apk-debug.apk build/e-app-debug.apk
 cp app/build/outputs/apk/play/debug/app-play-debug.apk build/e-app-play-debug.apk
 bash scripts/check-editions.sh build/e-app-debug.apk build/e-app-play-debug.apk
 echo "Built build/e-app-debug.apk and build/e-app-play-debug.apk"
 exit 0
fi
: "${EAPP_SIGNING_KEYSTORE:?Set EAPP_SIGNING_KEYSTORE to the Android release keystore}"
: "${EAPP_SIGNING_PASSWORD_FILE:?Set EAPP_SIGNING_PASSWORD_FILE to the keystore password file}"
certificate=c2151f6cd55d784e3885a4d1b5be7e595ef5d5652b9038f43cf110c2d00904c2
[[ -z "$(git status --porcelain)" ]] || { echo 'A release is built from a clean checkout.' >&2; exit 1; }
./gradlew -q --no-daemon clean testApkReleaseUnitTest assembleApkRelease bundlePlayRelease assemblePlayRelease
out=app/build/outputs
site="$out/apk/apk/release/app-apk-release.apk" play="$out/apk/play/release/app-play-release.apk" bundle="$out/bundle/playRelease/app-play-release.aab"
bash scripts/check-editions.sh "$site" "$play"
for apk in "$site" "$play"; do
 "$bt/apksigner" verify --print-certs "$apk" | grep -q "Signer #1 certificate SHA-256 digest: $certificate" || { echo "$apk is not signed with the release certificate." >&2; exit 1; }
 if "$bt/aapt2" dump badging "$apk" | grep '^application-debuggable' >/dev/null; then echo "$apk is debuggable." >&2; exit 1; fi
done
signed=$("$JAVA_HOME/bin/keytool" -printcert -jarfile "$bundle" | tr -d ': ' | tr A-F a-f)
[[ "$signed" == *"$certificate"* ]] || { echo 'The bundle is not signed with the release certificate.' >&2; exit 1; }
rm -rf build/release; mkdir -p build/release
cp "$site" build/release/Easter-e-app-Android.apk
cp "$bundle" build/release/Easter-e-app-Google-Play.aab
cp "$play" build/release/Easter-e-app-Google-Play-check.apk   # the same edition, installable, for the staging check
(cd build/release && sha256sum Easter-e-app-Android.apk > SHA256SUMS)
echo "Built both editions from $(git rev-parse --short=10 HEAD) in build/release"
