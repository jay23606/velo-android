---
name: velo-debug-apk-on-velvet
description: "Verify velo-android changes on the physical LG Velvet: debug APK appId/signature trap, temporary .dev applicationIdSuffix build and install, in-place install of a published release APK, no-login connection by remote address, and the close-flow measurement that leaves the user's tabs untouched."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-11T03:14:28.109Z
  updated: 2026-12-11T08:42:05.080Z
  sessions:
    - 01a262c8-1969-70fd-8b9a-3038426153e9
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Verifying Velo changes on the Velvet

Use this to verify velo changes on the physical LG Velvet (Tailscale adb `100.70.107.18:5555`). HISTORICAL origin: measured 2026-12-11 on #880 (.dev build) and official 2.34.1 APK. All adb commands below use `ADB="env -u ADB_SERVER_SOCKET -u ANDROID_ADB_SERVER_ADDRESS adb -P 5037 -s 100.70.107.18:5555"`.

## A. Install a published official release

The official app `io.github.yhzion.velo` is signed with the CI release key. Published APKs update in place with `install -r`, preserving data.

1. Download with `gh release download vX.Y.Z -R yhzion/velo-android -p 'velo-vX.Y.Z-arm64-v8a.apk*'`.
2. Verify integrity with `sha256sum -c *.sha256`.
3. Install with `$ADB install -r <apk>` (about 10 seconds for 60 MB).
4. Confirm the version with `$ADB shell dumpsys package io.github.yhzion.velo | grep -m1 versionName`.

## B. Debug build without publishing

- The debug build type has no `applicationIdSuffix`, so the debug APK shares the official appId but has a different signature; `install -r` fails.
- Before building, temporarily add `applicationIdSuffix = ".dev"` to the debug block of `app/build.gradle.kts`. Revert it when done and do not commit it.
- `io.github.yhzion.velo.dev` matches this workstation's debug key (`~/.android/debug.keystore` exists).
- If `.dev` app data is empty, onboarding appears: tap "Add by QR code or address" and enter the server's ts.net address. The phone's system Tailscale routes the connection.
- The first character of `input text` can be eaten by field focus. Check the field value in a screenshot after typing.

## adb and velvet CLI

- adb invocation: `ADB="env -u ADB_SERVER_SOCKET -u ANDROID_ADB_SERVER_ADDRESS adb -P 5037 -s 100.70.107.18:5555"`; use `$ADB` in place of bare `adb`. Other devices are often attached (`adb devices -l` shows Fold8 and others), so always specify the Velvet serial.
- `velvet help` lists the current verbs: `up|down`, `tap X Y`, `key NAME|CODE`, `longtap X Y [MS]`, `swipe X1 Y1 X2 Y2 [MS]`, `pinch CX CY R1 R2 [MS]`, `text "..."`, `ctx [--all]`, `texts`, `apps`, `start PKG|PKG/COMP`, `shot [NAME]`, `state`, `wake`, `lock`, `unlock`. Captures are saved to `/tmp/velvet/NAME.png`; passing a path as `NAME` fails.
- If `velvet unlock` raises `BrokenPipeError`, restart the daemon with `velvet down; velvet up` and retry.
- Before interaction, in the device shell: `$ADB shell 'settings put system screen_off_timeout 1800000; svc power stayon true'`.
- After interaction, in the device shell: `$ADB shell 'settings put system screen_off_timeout 60000; svc power stayon false'`, then `velvet lock`, `velvet down`.

## Close-flow measurement (protect the user's tabs)

The phone is attached to the user's real remote sessions (omp tabs and others). Never close the user's tabs.

1. Create a temporary tab from the sidebar's session row `New Tab in <session>`.
2. Find the new window ID with `rex window ls -s <session> --json`; find that window's blocks with `rex block ls -s <session> --json`.
3. Send `printf 'sleep 600' | rex send -s S -b B`, then execute with `rex send-key -s S -b B enter`. Putting a newline inside `send` does not execute it.
4. The app does not switch to the new tab automatically. In `rex client ls --json`, send `rex -C <client> window focus -s S W` to the clients named Velo to show the temporary tab. Confirm the bottom tab name (`velvet texts` shows `rex · ...`).
5. In landscape, the sidebar list is vertically short (only a few rows, no swipe scroll). Open the command palette (top ⌘ icon), search with `velvet text "Close Tab"`, and tap the result.
6. Confirm the dialog text contains the temporary tab name (`Close sleep 600? ...`), then press `Close Tab`.
7. Capture the notification with `velvet shot`, wait 20–30 seconds, and capture again to compare the shrinking ring. Read the accessibility text with `texts` (for example `Closed sleep 600. Undo Close for 60 seconds`).
8. Dismiss the notification with `Dismiss`. Confirm the server's window count returned to the original with `rex window ls`.
9. Save evidence in `dev/undo-close-evidence/` (untracked folder).
