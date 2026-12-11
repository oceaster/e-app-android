# e-app Android

Read README.md, PROJECT.md and TODO.md before changing this app. This repository
owns the Android host. Shared UI and account contracts come from oceaster/e-app;
`scripts/sync-ui.py` records the exact revision. Never edit the source e-app as a
side effect of synchronization. Keep Company credentials in the native host and
Android Keystore. Remote server pages must never receive the setup Java interface.
Use isolated fixture accounts for automated tests. Do not reuse a person's browser
or desktop credentials. Verify actual Android behavior before claiming parity.
