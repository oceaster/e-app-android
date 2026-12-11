# e-app Android

Android counterpart of [oceaster/e-app](https://github.com/oceaster/e-app). Uses the
desktop app's actual sign-in UI, account dialogs, theme sheets, server list and
instance-management contracts. Android owns the device integrations. See
TODO.md for remaining parity work and device validation.

Company credentials are held by the native host, encrypted with an Android Keystore
AES-GCM key, excluded from backups, and replaced with an opaque handle in the setup
renderer. Server pages receive no Java interface. The Company token is sent only
to the account API and the selected server's existing account-handoff endpoint.
HTTPS certificate validation is enabled. External links open in the system browser.
The server retains authority over the PIN, membership, roles and instance access.

Build with the Android SDK (platform/build-tools 34) and Java:

```sh
bash scripts/fetch-deps.sh
ANDROID_SDK_ROOT=/path/to/android-sdk bash scripts/build.sh
adb -s DEVICE_SERIAL install -r build/e-app-debug.apk
adb -s DEVICE_SERIAL shell am start -n company.easter.android/.MainActivity
```

The fallback build uses checksum-pinned ECJ when javac is absent. Debug signing keys
stay in ignored build/. Keep that key locally to update an existing debug install.
Android Studio can open the included Gradle project with JDK 17 and Gradle 8.9.
The command-line SDK build is the build verified in this workspace.

## Direct APK releases

The website links to [the latest signed APK](https://github.com/oceaster/e-app-android/releases/latest/download/Easter-e-app-Android.apk).
Android accepts updates over an existing release when the package and signing
certificate match and the new version code increases. Debug installations use a
different key. Android requires uninstalling the debug app before installing the
first signed release, which removes its local data.

Release from a clean, pushed checkout. Increase both version fields in
`app/src/main/AndroidManifest.xml` for each release and tag the commit with the
version name prefixed by `v`. Run the usual tests before signing:

```sh
bash scripts/fetch-deps.sh
EAPP_SIGNING_KEYSTORE=/secure/path/signing.p12 \
EAPP_SIGNING_PASSWORD_FILE=/secure/path/signing.pass bash scripts/build.sh release
(cd build/release && sha256sum -c SHA256SUMS)
```

The builder checks the production signing certificate and writes the APK and
checksum to `build/release/`. Create a GitHub draft against the reviewed commit,
attach `Easter-e-app-Android.apk` and `SHA256SUMS`, verify the uploaded files, and
publish it as the latest full release. Keep the APK filename stable. The release
key and its password belong in private storage with a protected recovery copy.
Use the same app signing certificate when enrolling in the stores to support
updates across distribution channels.

## Shared UI

Synchronize from a reviewed desktop checkout with `python3 scripts/sync-ui.py /path/to/e-app`.
UPSTREAM.txt records its commit. Shared assets are copied, never fetched at runtime.
Browser fixture tests use Playwright: `node tests/ui.mjs` (PLAYWRIGHT_MODULE can
select a local installation). They validate UI behavior, not Android native behavior.

Private e-servers still require the phone's own network/VPN reachability. Debugging
over USB does not add the phone to the server's private network.
