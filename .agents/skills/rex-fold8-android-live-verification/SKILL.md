---
name: rex-fold8-android-live-verification
description: "Verify Velo changes on the physical Galaxy Z Fold8 over Tailscale wireless ADB: build, install, APK hash proof, device state, screenshots and terminal input"
---

# Fold8 live verification (Velo)

This skill owns connection, build/install, APK overwrite proof, device state, screen capture and
terminal input. Notification text, Approve/Deny/Answer replies, Galaxy Watch buttons, Lockdown and
background-connection acceptance live in `rex-fold8-notification-reply-live-test`.

Prerequisites: the Fold8 attached over Tailscale wireless ADB (`adb devices -l` shows
`100.105.97.3:43911 ... model:SM_F971N`) and the `rex` CLI on this workstation. The repository
`yhzion/velo-android` has **no** `dev/fold8-adb` or `dev/run-on-fold8.sh` wrapper (`dev/` contains
only `public-secrets-howto.md` and `release-runtime.init.gradle`); use `adb -s <serial>` directly.
The serial can change; confirm it with `adb devices -l`. The app is Velo, package
`io.github.yhzion.velo`, launcher activity `.MainActivity`.

## 1. Connection and build

```sh
S=100.105.97.3:43911
adb -s "$S" shell getprop ro.product.model     # SM-F971N
(cd native && zig build test)                  # when native (Renderer.zig etc.) changed
gradle :app:assembleDebug --console=plain -q
adb -s "$S" install -r app/build/outputs/apk/debug/app-debug.apk
```

Installation takes tens of seconds to about a minute and a half. Sending input right after install
can land on the **old process**. Confirm installation in logcat (`adb -s "$S" logcat -d | grep
PACKAGE_ADDED`) before driving the UI. To start cleanly:
`adb -s "$S" shell am force-stop io.github.yhzion.velo`, then
`adb -s "$S" shell am start -n io.github.yhzion.velo/.MainActivity`, and wait a few seconds for the
first frame before capturing.

## 2. Other sessions overwrite the APK (most common false verdict)

The shared checkout and several worktrees (`.worktrees/*`) install to the same Fold8 frequently.
HISTORICAL: other sessions overwrote it five times in one hour on 2026-11-21.

- **Before and after every test**, compare the device APK hash with your local build. Check this
  first when a result looks wrong.
  ```sh
  S=100.105.97.3:43911
  remote=$(adb -s "$S" shell pm path io.github.yhzion.velo | tr -d '\r' | sed -n 's/^package://p' | head -1)
  adb -s "$S" shell sha256sum "$remote"; sha256sum app/build/outputs/apk/debug/app-debug.apk
  adb -s "$S" shell dumpsys package io.github.yhzion.velo | grep lastUpdateTime
  ```
- The shared checkout's `app/build/outputs/apk/debug/app-debug.apk` is also rebuilt by other
  sessions. Install right after building and check before installing that the dex has the new
  symbol (`unzip -p APK 'classes*.dex' | strings | grep -c <new-function-name>`).
- To find who installed: compare each worktree's APK hash with the device hash
  (`git worktree list --porcelain`).
- Overwrites appear in logs as `am_kill … killDueToPackageUpdate` and
  `notification_cancel_all … ,5,` (package change). Installing kills the app process and background
  service, so ask the user to open Velo once to reconnect.
- If the shared checkout does not build because of another owner's unfinished changes, run
  `git worktree add --detach /tmp/x HEAD`, copy only your files, and copy the gitignored inputs
  `local.properties` and `native/zig-pkg` (both needed to build).

## 3. Check device state first

- Folded/unfolded: `dumpsys display | grep mState=`. When the first line (built-in 2448x1848) is OFF
  the device is folded.
- Front app: `dumpsys activity activities | grep topResumedActivity`.
- Lock: `dumpsys trust | grep -oE 'deviceLocked=[0-9]|strongAuthRequired=0x[0-9a-f]+'`. Turning the
  screen off with the side button does not lock for `lock_screen_lock_after_timeout` (300000 ms on
  this device). To lock immediately, long-press power → **Lockdown**
  (`strongAuthRequired=0x20`); during Lockdown Galaxy Watch does not bridge notifications. See
  `rex-fold8-notification-reply-live-test` for lock/watch acceptance.
- If the user is using the phone (another app is on top), do not bring Velo to the front.

## 4. Screen capture and tap coordinates

Pixel coordinates from `screencap -d <displayId>` match `input -d 0 tap` coordinates exactly
(unfolded landscape 2448x1848).

```sh
S=100.105.97.3:43911
id=$(adb -s "$S" shell dumpsys SurfaceFlinger --display-id | tr -d '\r' \
  | sed -n 's/^Display \([0-9]*\) (HWC display 0).*/\1/p' | head -1)
adb -s "$S" exec-out screencap -p -d "$id" > build/captures/shot.png
```

Read tap coordinates from uiautomator:

```sh
adb -s "$S" shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb -s "$S" shell cat /sdcard/ui.xml | tr -d '\r' \
  | grep -oE '(text|content-desc)="[^"]+"[^>]*bounds="\[[0-9,]+\]\[[0-9,]+\]"'
```

## 5. Typing into the terminal

`adb shell input text` does not enter the Velo terminal. Use the rex CLI:

```sh
timeout 15 rex send -s <session> 'text'; timeout 15 rex send-key -s <session> enter
```

## 6. Notification, reply, watch and background

Go to `rex-fold8-notification-reply-live-test` for notification text and Action reads, the
`PaneReplyService` result checks, OSC 7501 test reports, lock/Lockdown and Galaxy Watch bridge
behavior, and background connection measurements. It uses the same device and package
(`io.github.yhzion.velo`) and the current Velo client labels (`velo*`, journal `node=velo`).

## 7. Pitfalls

- Right after a sidebar toggle or `New Session`, one frame can mix the old and new layout. Capture
  again after 1–2 seconds.
- Commit with eval `commit.draft({ repo: "<path>" })`, or if the shared checkout is behind
  `origin/main`, move your changes as a patch (`git diff --binary HEAD` after `git add -N` for new
  files) into a fresh worktree based on `origin/main` with `git apply --3way`, then merge via PR.
- `build/captures/` is an artifact directory and is not tracked.
