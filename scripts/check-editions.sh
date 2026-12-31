#!/usr/bin/env bash
# The two editions, checked as built files: one version, and each only what it may be.
# Usage: check-editions.sh APK_EDITION.apk PLAY_EDITION.apk
set -euo pipefail
sdk="${ANDROID_SDK_ROOT:-/root/android-sdk}"
aapt2="$sdk/build-tools/36.0.0/aapt2"
site="$1"; play="$2"
fail() { echo "FAIL: $1" >&2; exit 1; }
badge() { "$aapt2" dump badging "$1"; }
code() { unzip -p "$1" 'classes*.dex' | strings -n 6; }
a=$(badge "$site"); b=$(badge "$play"); ac=$(code "$site"); bc=$(code "$play")
name() { sed -n "s/^package: name='\([^']*\)' versionCode='\([^']*\)' versionName='\([^']*\)'.*/\1 \2 \3/p" <<<"$1"; }
[[ -n "$(name "$a")" && "$(name "$a")" == "$(name "$b")" ]] || fail "the editions differ: $(name "$a") and $(name "$b")"
grep -q 'REQUEST_INSTALL_PACKAGES' <<<"$a" || fail 'the website edition cannot install its own updates'
grep -q 'e-app-android/releases/' <<<"$ac" || fail 'the website edition does not know where its updates are'
! grep -q 'EasterStore/play' <<<"$ac" || fail 'the website edition calls itself Google Play'
! grep -Eq 'INSTALL_PACKAGES|UPDATE_PACKAGES' <<<"$b" || fail 'the Google Play edition may install apps'
! grep -q 'e-app-android/releases/' <<<"$bc" || fail 'the Google Play edition holds the updater'
grep -q 'EasterStore/play' <<<"$bc" || fail 'the Google Play edition does not say what it is, so servers would show it billing'
grep -Eq "targetSdkVersion:'36'" <<<"$b" || fail 'the Google Play edition must target Android 16 (36)'
echo "PASS: both editions are $(name "$a"), and each holds only what it may"
