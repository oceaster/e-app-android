# Android parity and validation

- Verify installation, launch, sign-in, PIN, connected chrome, Agent Harness socket,
  file upload/download, camera publication, background/resume and sign-out on S24.
- Verify a long press on a phone: a link and an image copy their address (LongPress.java),
  and a field in the chat box still gets Chromium's own select/cut/copy/paste — that
  listener returns false for every other hit type on purpose, and on-device measurement is
  what proves it did not take the gesture away.
- Verify Microsoft's loopback callback and provider polling on a physical phone.
- Verify with the per-user emulator; the available SDK currently has no emulator
  executable or system image, and no running emulator was found.
- Implement screen sharing, notification permission, the chunked media-save bridge
  and the stale-server-build notice. Ordinary uploads use Android's file picker;
  ordinary downloads use Android's Save document picker. Idle PIN locking and live
  camera publication are implemented but require on-device verification.
