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

Build with the Android SDK (platform and build-tools 36) and Java:

```sh
bash scripts/fetch-deps.sh
ANDROID_SDK_ROOT=/path/to/android-sdk bash scripts/build.sh
adb -s DEVICE_SERIAL install -r build/e-app-debug.apk
adb -s DEVICE_SERIAL shell am start -n company.easter.android/.MainActivity
```

Since 0.1.25 `scripts/build.sh` drives Gradle (the pinned wrapper, Gradle 8.11.1, checks the
distribution's SHA-256) on Java 21, because Firebase Cloud Messaging is an AAR tree the old
aapt/ECJ/d8 line could not link. It needs `app/google-services.json` from the Firebase project
`easter-company-accounts`; that file stays out of Git. Debug builds are still signed with the
ignored `build/debug.keystore`, so a debug install keeps updating.

## Calls to a closed phone

When signed in, the app keeps its Firebase push address in e-cloud (`PUT /v2/accounts/phones`)
and then tells its servers `EasterPush/1`, which lets a server show its person as reachable on
mobile for a week. A call to them makes the server ask e-cloud to ring; the data-only push names
only the server and the call. `Push.java` shows "Incoming call" (full screen once the person allows
it; Android 14 asks once), and Answer opens that server, where the call is still ringing. A push
from a server this phone has never opened is refused. Signing out deletes the address.

## Two editions

One app, one package name, one signing key and one version number, built two ways
(Gradle flavors, Owen, 2026-12-29):

- **`apk`** (`app/src/apk`): the download on our website. It updates itself. Its create, plan and
  card buttons open the account page on easter.company; nothing is paid for inside the app.
- **`play`** (`app/src/play`): Google Play's. Google Play updates it, so it holds no updater and no
  permission to install apps. Google's payments policy forbids leading people to another way to
  pay, so it has no such buttons, no prices, and will not open Stripe or our account pages. It adds
  `EasterStore/play` to its User-Agent, and an e-server (0.64.52 or later) leaves Billing out for it.
  This goes by the edition and never by the account: Google's reviewers see what everybody sees.
  It targets Android 16 (API 36), which Google Play requires.

`bash scripts/build.sh release` always builds both from one commit and `scripts/check-editions.sh`
checks the finished files; every push checks the debug builds of both on GitHub. Before a release,
`build/release/Easter-e-app-Google-Play-check.apk` is tried on staging as the Google Play tester.
Keep `build/release/Easter-e-app-Google-Play.aab` for the Play Console, whether or not it is uploaded.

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

## Self-update

e-app updates itself from this repository's latest GitHub release (`app/src/apk/.../Updater.java`), because
it holds no data of its own: the session and everything else live on the e-server.

- **When:** it checks on start, whenever it comes to the front, every five minutes while open, and
  every fifteen minutes from a background job. A newer release is downloaded straight away.
- **Verified first:** the `SHA256SUMS` line, the same package, a higher version code, and the
  installed app's own signing certificate.
- **Installed when left:** the install runs after the app is left, not while it is open, because an
  install ends the app. The next open starts the new version, and the server chosen under On Startup reconnects.
- **Never cut short:** a file being chosen or saved, or a sign-in out in the browser.
- **The first time:** Android asks once to allow installs from e-app. It may also ask the person to
  confirm the first update, if e-app was installed from a browser. That confirmation appears the
  next time e-app is open. After that, updates are silent on Android 12 and later.
- **Never silent:** while a newer release waits, the first screen says so with a button that installs
  it at once (the line desktop e-app shows). It asks for the install permission if that is missing,
  and a refusal by the phone is shown.
- **Bootstrapping:** 0.1.8 and earlier have no updater. Install the first release with it by hand.
- **Testing:** in debuggable builds only, a folder at `files/update-feed` (holding `latest`, plus
  `vX.Y.Z/Easter-e-app-Android.apk` and `SHA256SUMS`) replaces GitHub, so two debug builds can update
  each other on an emulator.

## Shared UI

`npm test` starts with `python3 scripts/sync-ui.py --check`, which fails and names the files when
this app's screens are not the ones in the desktop checkout.

Synchronize from a reviewed desktop checkout with `python3 scripts/sync-ui.py /path/to/e-app`.
UPSTREAM.txt records its commit. Shared assets are copied, never fetched at runtime.
Browser fixture tests use Playwright: `node tests/ui.mjs` (PLAYWRIGHT_MODULE can
select a local installation). They validate UI behavior, not Android native behavior.

Private e-servers still require the phone's own network/VPN reachability. Debugging
over USB does not add the phone to the server's private network.
