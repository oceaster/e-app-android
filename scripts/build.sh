#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
sdk="${ANDROID_SDK_ROOT:-/root/android-sdk}"
bt="$sdk/build-tools/34.0.0"
jar="$sdk/platforms/android-34/android.jar"
deps="build/websocket.jar:build/slf4j.jar"
mkdir -p build/classes build/dex
sed 's/<application /<application android:debuggable="true" /' app/src/main/AndroidManifest.xml > build/AndroidManifest.xml
"$bt/aapt" package -f -M build/AndroidManifest.xml -I "$jar" -S app/src/main/res -A app/src/main/assets -F build/resources.apk
if command -v javac >/dev/null; then
 javac --release 8 -classpath "$jar:$deps" -d build/classes app/src/main/java/company/easter/android/*.java
else
 java -jar build/ecj.jar -8 -proc:none -bootclasspath "$jar:$bt/core-lambda-stubs.jar" -classpath "$deps" -d build/classes app/src/main/java/company/easter/android/*.java
fi
find build/classes -name '*.class' -print0 | xargs -0 "$bt/d8" --lib "$jar" --min-api 28 --output build/dex build/websocket.jar build/slf4j.jar
cp build/resources.apk build/e-app-unsigned.apk
(cd build/dex && zip -q ../e-app-unsigned.apk classes.dex)
"$bt/zipalign" -f 4 build/e-app-unsigned.apk build/e-app-aligned.apk
if [ ! -f build/debug.keystore ]; then
 keytool -genkeypair -keystore build/debug.keystore -storepass android -keypass android -alias androiddebugkey -dname 'CN=Android Debug' -keyalg RSA -validity 10000 >/dev/null 2>&1
fi
"$bt/apksigner" sign --ks build/debug.keystore --ks-pass pass:android --out build/e-app-debug.apk build/e-app-aligned.apk
"$bt/apksigner" verify build/e-app-debug.apk
echo 'Built build/e-app-debug.apk'
