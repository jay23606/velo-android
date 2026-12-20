---
name: rex-android-emulator-ab-capture
description: "Capture A/B screenshots on a local emulator for Velo (io.github.yhzion.velo) UI changes: install the baseline APK, capture before, install the modified APK with data preserved, capture after"
---

# Emulator A/B before/after captures for Velo

Compare Velo builds on a local emulator while preserving saved app data. Use a disposable AVD or an approved test AVD with no live user sessions. Never reset an existing installation to make a clean baseline.

## Prerequisites

- Emulator binary: `$HOME/Android/Sdk/emulator/emulator` (not on PATH). KVM is usable on this host (`/dev/kvm` exists, user is in group `kvm`; `emulator -accel-check` reports `KVM (version 12) is installed and usable.`). The `velo-fold` AVD exists under `~/.android/avd`.
- For a shared `velo-fold` use only the lock, service launch and teardown in **Emulator smoke** in `velo-android-release`. Take the lock before launch, keep it through cleanup and release only your label. This does not start a release.
- Prepare the two APKs from their respective revisions with `gradle :app:assembleDebug --console=plain -q` or per `velo-android-local-gates-and-pr`. Preserve both files. Require the same package and signing key.

## Shared emulator evidence

Use only the checks the caller needs. They do not select a different AVD or authorize installation, reset, downgrade, removal or publication. Return to the caller after collecting the requested evidence.

### Target serial

Set `SERIAL` to the emulator serial added to `adb devices` by your launch, or the explicitly assigned serial on a reserved test AVD. Never borrow another session's emulator. Use `-s "$SERIAL"` on every device command.

Require one unambiguous online target, the intended AVD from `adb -s "$SERIAL" emu avd name`, and `1` from `adb -s "$SERIAL" shell getprop sys.boot_completed`. Stop on a mismatch or boot timeout. For shared AVDs require lock ownership throughout. A disposable private AVD keeps its own lifecycle.

### Successful install

Only when installation is in scope, set `APK` to the local file and `PACKAGE` to the expected application ID. Confirm the package, version and ABI with `aapt2 dump badging "$APK"` before installing. Check signer compatibility if the package is already present.

1. Require `adb -s "$SERIAL" install -r "$APK"` to succeed and end in `Success`. A failure can leave the previous build visible.
2. Match `versionName` and `versionCode` in `adb -s "$SERIAL" shell dumpsys package "$PACKAGE"` to that artifact. Check `primaryCpuAbi` when relevant. For exact-build claims, find the installed `base.apk` with `adb -s "$SERIAL" shell pm path "$PACKAGE"` and compare its SHA-256 to the preserved artifact. Version fields alone cannot distinguish same-version builds.
3. Stop on any mismatch. Do not uninstall, clear data, wipe the AVD or add `-d` to work around a refusal.

### Fresh capture

After the state is visible, use a fresh local `OUT` directory and a unique `SHOT` per attempt (letters, digits, hyphens and underscores only). Refuse an existing destination. Capture on the verified serial; `exec-out screencap` has produced corrupt PNGs on `velo-fold`.

```sh
remote="/sdcard/velo-${SHOT:?Set the capture name}"
adb -s "$SERIAL" shell mkdir "$remote" &&
  adb -s "$SERIAL" shell screencap -p "$remote/screen.png" &&
  adb -s "$SERIAL" pull "$remote/screen.png" "${OUT:?Set an output directory}/$SHOT.png"
```

For bounds, capture XML from the same state in the directory just created:

```sh
adb -s "$SERIAL" shell uiautomator dump "$remote/tree.xml" &&
  adb -s "$SERIAL" pull "$remote/tree.xml" "$OUT/$SHOT.xml"
```

Stop on a failed command, missing file, undecodable PNG or invalid XML. Inspect the actual screen and bounds. Retry with a new name, never a previous file. After preserving the evidence, remove only the files and directory you created.

## Procedure

Set `BASELINE` and `MODIFIED` to the two APK paths, `PACKAGE=io.github.yhzion.velo` and `OUT` to a fresh directory. Use the same starting state, interactions and step names on both builds.

1. Apply **Target serial**, then **Successful install** with `APK=$BASELINE`.
2. Launch the app and wait for the first screen:
   ```sh
   adb -s "$SERIAL" shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n io.github.yhzion.velo/.MainActivity
   sleep 4
   ```
3. Use **Fresh capture** with `SHOT=before-initial`.
4. Exercise each state and record `before-<step>.png`. Use fresh XML bounds for `adb -s "$SERIAL" shell input tap X Y`. Return to the same starting state without clearing data.
5. Apply **Successful install** with `APK=$MODIFIED`, preserving data. Force-stop and relaunch the test app:
   ```sh
   adb -s "$SERIAL" shell am force-stop io.github.yhzion.velo
   sleep 1
   adb -s "$SERIAL" shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n io.github.yhzion.velo/.MainActivity
   sleep 4
   ```
6. Replay the sequence and match `after-<step>.png` to `before-<step>.png` by step. Report differences and any state that could not be reproduced. On every exit, stop only your own emulator and release any lock you took.

## Traps

- A debug APK and an official release normally have different signers. They cannot form a preserved-data update pair.
- A black capture is not by itself proof the app is broken: it can be an emulator rendering state. Verify with a second capture or build and restart the emulator. (HISTORICAL, predecessor repo 2026-11: an AVD in the old `emulator-5594` fleet could go black after an IME session and the baseline wrote the same black screen; that `Rex_E2E_*` fleet no longer exists on this host.)
- Use `velo-android-release-apk-on-emulator` for release-only behavior or `velo-android-robolectric-ui-render` to render without a device.
