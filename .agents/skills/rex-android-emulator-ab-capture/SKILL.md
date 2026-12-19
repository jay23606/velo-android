---
name: rex-android-emulator-ab-capture
description: "Capture A/B screenshots on a local emulator for Velo (io.github.yhzion.velo) UI changes: install the baseline APK, capture before, install the modified APK with data preserved, capture after"
---

# Emulator A/B before/after captures for Velo

Use a local emulator to compare a baseline build with a modified build of Velo (`io.github.yhzion.velo`, launcher component `io.github.yhzion.velo/.MainActivity`) while preserving the app's saved data between installs. Prefer a clean emulator; the target must not hold live user sessions.

## Prerequisites

- Emulator binary: `$HOME/Android/Sdk/emulator/emulator` (not on PATH). KVM is usable on this host (`/dev/kvm` exists, user is in group `kvm`; `emulator -accel-check` reports `KVM (version 12) is installed and usable.`). The `velo-fold` AVD exists under `~/.android/avd`.
- Start a headless AVD and wait for boot (the release smoke flow uses the same form):
  ```sh
  "$HOME/Android/Sdk/emulator/emulator" -avd velo-fold -no-window -no-snapshot-save -no-audio -no-boot-anim -gpu swiftshader_indirect
  ```
  When more than one device is attached (for example the Fold8 over Tailscale ADB), always pass `-s "$SERIAL"` (the AVD is typically `emulator-5554`). Wait until `adb -s "$SERIAL" shell getprop sys.boot_completed` returns `1`.
- Baseline and modified APKs: build them with `gradle :app:assembleDebug --console=plain -q` (or per `velo-android-local-gates-and-pr`). Both `install -r` steps below assume the same signing key.

## Procedure

```sh
BASELINE=<baseline-apk>
MODIFIED=<modified-apk>
SERIAL=<emulator-serial>
OUT=build/captures/ab-<name>
mkdir -p "$OUT"
```

1. Install the baseline and confirm the install output ends with `Success`:
   ```sh
   adb -s "$SERIAL" install -r "$BASELINE"
   ```
2. Launch the app and wait for the first screen:
   ```sh
   adb -s "$SERIAL" shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n io.github.yhzion.velo/.MainActivity
   sleep 4
   ```
3. Capture the baseline screen:
   ```sh
   adb -s "$SERIAL" shell screencap -p /sdcard/ab-shot.png
   adb -s "$SERIAL" pull /sdcard/ab-shot.png "$OUT/before-initial.png"
   ```
   Prefer `screencap` plus `pull` over `exec-out screencap`, which has returned corrupt PNGs on the `velo-fold` emulator.
4. Interact with the app (settings page, sidebar, dialog, etc.) and capture each state as `before-<step>.png`. Tap elements with:
   ```sh
   adb -s "$SERIAL" shell input tap <x> <y>
   ```
   To find real bounds, dump the UI and pull it to the host before grepping:
   ```sh
   adb -s "$SERIAL" shell uiautomator dump /sdcard/w.xml
   adb -s "$SERIAL" pull /sdcard/w.xml "$OUT/w.xml"
   grep 'text="..."' "$OUT/w.xml"
   ```
5. Install the modified APK with data preserved (`-r`), confirm `Success`, force-stop and relaunch:
   ```sh
   adb -s "$SERIAL" install -r "$MODIFIED"
   adb -s "$SERIAL" shell am force-stop io.github.yhzion.velo
   sleep 1
   adb -s "$SERIAL" shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n io.github.yhzion.velo/.MainActivity
   sleep 4
   ```
6. Repeat the same interaction sequence and capture each state as `after-<step>.png`, using the same `<step>` names as the baseline (for example `before-initial.png` / `after-initial.png`, `before-settings.png` / `after-settings.png`).

## Traps

- If baseline and modified use different signing keys (debug vs release), `install -r` fails. Use two builds with the same key; uninstalling to switch keys erases app data and breaks the preserved-data comparison.
- Always read the install output. A failed install leaves the previous build on screen and makes the comparison meaningless.
- A black capture is not by itself proof the app is broken: it can be an emulator rendering state. Verify with a second capture or build and restart the emulator. (HISTORICAL, predecessor repo 2026-11: an AVD in the old `emulator-5594` fleet could go black after an IME session and the baseline wrote the same black screen; that `Rex_E2E_*` fleet no longer exists on this host.)
- Related skills: `velo-android-release-apk-on-emulator` (release/R8/arm64-to-x86_64 verification), `velo-android-local-gates-and-pr` (local unit/changelog/PR gates), `velo-android-robolectric-ui-render` (render Compose UI without an emulator).
