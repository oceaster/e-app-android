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
 ./gradlew -q --no-daemon assembleDebug
 cp app/build/outputs/apk/debug/app-debug.apk build/e-app-debug.apk
 echo "Built build/e-app-debug.apk"
 exit 0
fi
: "${EAPP_SIGNING_KEYSTORE:?Set EAPP_SIGNING_KEYSTORE to the Android release keystore}"
: "${EAPP_SIGNING_PASSWORD_FILE:?Set EAPP_SIGNING_PASSWORD_FILE to the keystore password file}"
./gradlew -q --no-daemon clean assembleRelease
asset=Easter-e-app-Android.apk
work=$(mktemp -d "build/$mode/build.XXXXXX")
trap 'rm -rf -- "$work"' EXIT
cp app/build/outputs/apk/release/app-release.apk "$work/$asset"
verification=$("$bt/apksigner" verify --print-certs "$work/$asset")
certificate=c2151f6cd55d784e3885a4d1b5be7e595ef5d5652b9038f43cf110c2d00904c2
if [[ "$verification" != *"Signer #1 certificate SHA-256 digest: $certificate"* ]]; then
 echo 'APK signing certificate does not match the published release certificate.' >&2
 exit 1
fi
if "$bt/aapt" dump badging "$work/$asset" | grep '^application-debuggable' >/dev/null; then
 echo 'The release APK is debuggable.' >&2
 exit 1
fi
(cd "$work" && sha256sum "$asset" > SHA256SUMS)
mv "$work/$asset" "$work/SHA256SUMS" build/release/
echo "Built build/release/$asset"
