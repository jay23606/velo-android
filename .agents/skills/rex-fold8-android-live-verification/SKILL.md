---
name: rex-fold8-android-live-verification
description: "Verify Velo changes on the physical Galaxy Z Fold8 over Tailscale wireless ADB: build, install, APK hash proof, device state, screenshots and terminal input"
---

# Fold8 live verification (Velo)

Use **Select the Fold8** and **Identify the installed APK** for a read-only build check. Stop there unless the request separately covers installation or interaction. Neither step grants permission to launch, stop or replace the app, send input or read notifications.

For an isolated display use `fold8-scrcpy-virtual-display-app-check`. For notification actions, watch replies, lock behavior or background acceptance use `rex-fold8-notification-reply-live-test`.

## Select the Fold8

With permission to access the device, use `adb devices -l` to identify the intended Fold8 in state `device`. Set `S` to its current serial; wireless debugging ports change. Confirm `adb -s "$S" shell getprop ro.product.model` returns `SM-F971N`. Use `adb -s "$S"` for every device command, including the shell snippets below. There is no `dev/fold8-adb` wrapper.

If missing, offline, unauthorized, ambiguous or the wrong model, stop and ask for the target. Do not scan for a port, reconfigure debugging or substitute another device.

## Identify the installed APK

Use the verified `S`. If testing specific bytes, set `APK` to the preserved local artifact of known provenance (source revision and build variant). Never use a mutable shared build output. For the already-installed app alone, leave `APK` unset.

```sh
paths=$(adb -s "$S" shell pm path io.github.yhzion.velo)
remote=$(printf '%s\n' "$paths" | tr -d '\r' | sed -n 's/^package://p')
```

Require one `package:` line with a readable path ending in `/base.apk`. Stop on an absent package, multiple paths (split installation) or a failed read. Record the time, hash, version and update time:

```sh
adb -s "$S" shell sha256sum "$remote"
adb -s "$S" shell dumpsys package io.github.yhzion.velo | grep -E 'lastUpdateTime|versionName'
if [ -n "${APK:-}" ]; then sha256sum "$APK"; fi
```

- **Proven:** the two SHA-256 values match. Version alone is not proof.
- **Unknown:** no reference APK. Report the installed hash and version without attributing them to a change. This suffices only for an installed-app check.
- **Mismatch:** stop. The installed bytes are not the expected build. Compare candidate worktree hashes before attributing a replacement. Log clues include `am_kill … killDueToPackageUpdate` and `notification_cancel_all … ,5,`.

Repeat after installation, before and after each test, and when a result looks wrong. Discard results if the hash or update time changed. Never install merely to resolve missing proof. HISTORICAL (2026-11-21): five overwrites in one hour.

## Install a private build

Only when the user requests installation. Confirm `S` again and explain that an update replaces the installed build and stops the app and its background service across displays. Do not interrupt a live session.

1. Build in an isolated worktree containing the intended change. If needed, use `git worktree add --detach <new-path> <target-sha>` and supply the ignored `local.properties` and `native/zig-pkg`. Run `(cd native && zig build test)` for native changes, then `gradle :app:assembleDebug --console=plain -q` there.
2. Copy `app/build/outputs/apk/debug/app-debug.apk` to a private path as `APK`. Record its source revision, variant and checksum. The shared checkout's copy was overwritten within 13 seconds in one historical run. To verify a changed symbol inspect `classes*.dex` or use `javap -p` on compiled classes. A `strings` search for `PaneReplyService` missed a descriptor; `grep -aF 'NotificationCompat$WearableExtender'` can check the wearable reference.
3. Check the package and signing certificate first. Default debug and official builds share `io.github.yhzion.velo`, not the signing key. Stop on incompatible signers or `INSTALL_FAILED_UPDATE_INCOMPATIBLE`; never uninstall or clear user data.
4. Run `adb -s "$S" install -r "$APK"`. Require `Success`, check for a fresh package update in logcat (`PACKAGE_ADDED` for Velo), then repeat **Identify the installed APK**. Do not interact with the old process. Continue only on **Proven** and within the caller's scope.

## Check device state first

Read-only. Run before any launch, capture, tap or typing on the real screen (display 0). Those take
over the user's screen: do them only when the request asks for a check on the real screen.

- Awake: `dumpsys power | grep mWakefulness=`. `Asleep` or `Dozing`: do not wake the phone and do
  not send input; ask the user to wake it or use an emulator (`KEYCODE_WAKEUP` lights the lock
  screen; see the trap in `fold8-scrcpy-virtual-display-app-check`).
- Folded/unfolded: `dumpsys display | grep mState=`. When the first line (built-in 2448x1848) is OFF
  the device is folded.
- Front app: `dumpsys activity activities | grep topResumedActivity`.
- Lock: `dumpsys trust | grep -oE 'deviceLocked=[0-9]|strongAuthRequired=0x[0-9a-f]+'`. Do not change lock state. See `rex-fold8-notification-reply-live-test` for lock and watch acceptance.
- If the user is using the phone (another app is on top), do not bring Velo to the front.

## Screen capture and tap coordinates

Pixel coordinates from `screencap -d <displayId>` match `input -d 0 tap` coordinates exactly
(unfolded landscape 2448x1848).

Only for a requested clean restart of an idle test session, run `adb -s "$S" shell am force-stop io.github.yhzion.velo`, then `adb -s "$S" shell am start -n io.github.yhzion.velo/.MainActivity`. Wait for the first frame and verify the foreground app before any authorized input.

```sh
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

## Typing into the terminal

`adb shell input text` does not enter the Velo terminal. Use the rex CLI:

```sh
timeout 15 rex send -s <session> 'text'; timeout 15 rex send-key -s <session> enter
```

## Pitfalls

- Right after a sidebar toggle or `New Session`, one frame can mix the old and new layout. Capture
  again after 1–2 seconds.
- Verification ends with the evidence. For a separately requested PR, follow `velo-android-local-gates-and-pr`.
- `build/captures/` is an artifact directory and is not tracked.
