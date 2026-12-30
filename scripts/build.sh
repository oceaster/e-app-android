#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

# release: the APK on our website, which updates itself. play: the bundle Google Play takes.
mode="${1:-debug}"
if [[ "$mode" != debug && "$mode" != release && "$mode" != play ]]; then
 echo 'Usage: bash scripts/build.sh [debug|release|play]' >&2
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
 ./gradlew -q --no-daemon assembleDebug
 cp app/build/outputs/apk/apk/debug/app-apk-debug.apk build/e-app-debug.apk
 cp app/build/outputs/apk/play/debug/app-play-debug.apk build/e-app-play-debug.apk
 echo "Built build/e-app-debug.apk and build/e-app-play-debug.apk"
 exit 0
fi
: "${EAPP_SIGNING_KEYSTORE:?Set EAPP_SIGNING_KEYSTORE to the Android release keystore}"
: "${EAPP_SIGNING_PASSWORD_FILE:?Set EAPP_SIGNING_PASSWORD_FILE to the keystore password file}"
certificate=c2151f6cd55d784e3885a4d1b5be7e595ef5d5652b9038f43cf110c2d00904c2
if [[ "$mode" == play ]]; then
 ./gradlew -q --no-daemon clean bundlePlayRelease assemblePlayRelease
 # What the bundle must never carry is read from the same edition built as an APK.
 inside=$("$bt/aapt2" dump badging app/build/outputs/apk/play/release/app-play-release.apk)
 if grep -E "INSTALL_PACKAGES|UPDATE_PACKAGES|application-debuggable" <<<"$inside"; then echo 'The Google Play build may not install apps or be debuggable.' >&2; exit 1; fi
 grep -q "targetSdkVersion:'36'" <<<"$inside" || { echo 'The Google Play build must target Android 16 (36).' >&2; exit 1; }
 bundle=app/build/outputs/bundle/playRelease/app-play-release.aab
 signed=$("$JAVA_HOME/bin/keytool" -printcert -jarfile "$bundle" | tr -d ': ' | tr A-F a-f)
 [[ "$signed" == *"$certificate"* ]] || { echo 'The bundle is not signed with the release certificate.' >&2; exit 1; }
 cp "$bundle" build/play/Easter-e-app-Google-Play.aab
 echo "Built build/play/Easter-e-app-Google-Play.aab"
 exit 0
fi
./gradlew -q --no-daemon clean assembleApkRelease
asset=Easter-e-app-Android.apk
work=$(mktemp -d "build/$mode/build.XXXXXX")
trap 'rm -rf -- "$work"' EXIT
cp app/build/outputs/apk/apk/release/app-apk-release.apk "$work/$asset"
verification=$("$bt/apksigner" verify --print-certs "$work/$asset")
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
