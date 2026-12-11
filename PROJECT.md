# e-app Android

Android mirror of oceaster/e-app, package `company.easter.android`, Android 9+.
The desktop sign-in, account dialogs, server list, instance management and themes
are vendored into app/src/main/assets. MainActivity owns Keystore storage, native
HTTP, file selection, runtime media permissions, deep links and connected WebViews.
MicrosoftSignIn mirrors the desktop public-client PKCE and loopback flow.
android-controller.mjs adapts the shared transports to Android IPC.
android-remote.js adapts server documents to marked HTTP and WebSocket transport.
The connected server's own desktop chrome supplies its bar and navigation.

Production e-server and the owner's desktop configuration are separate projects.
Neither is modified by this repository's build or installation.
