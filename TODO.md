# Android parity and validation

- Verify installation, launch, sign-in, PIN, connected chrome, Agent Harness socket,
  file upload/download, camera publication, background/resume and sign-out on S24.
- Verify Microsoft's loopback callback and provider polling on a physical phone.
- Verify with the per-user emulator; the available SDK currently has no emulator
  executable or system image, and no running emulator was found.
- Implement screen sharing, notification permission, the chunked media-save bridge
  and the stale-server-build notice. Ordinary uploads use Android's file picker;
  ordinary downloads use Android's Save document picker. Idle PIN locking and live
  camera publication are implemented but require on-device verification.
- Add release signing and a signed APK update/release policy. Current artifacts use
  a local debug key and are development builds.
