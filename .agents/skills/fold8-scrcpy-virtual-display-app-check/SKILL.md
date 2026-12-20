---
name: fold8-scrcpy-virtual-display-app-check
description: "Check the Velo app (io.github.yhzion.velo) on a physical Galaxy Z Fold8 without touching the user's real screen, using a scrcpy virtual display for taps and captures"
---

# Checking Velo on a Fold8 scrcpy virtual display

This procedure checks app behavior on the physical Fold8 while the user may be using the real screen: the app runs on a scrcpy virtual display instead of display 0.

## Prerequisites

- Repository: `~/yhzion/velo-android`. Package `io.github.yhzion.velo`, launcher component `io.github.yhzion.velo/.MainActivity`, app label `Velo`.
- Get the current serial `S` from **Select the Fold8** in `rex-fold8-android-live-verification`. Keep every device command on that serial.
- Screen: `2448x1848`, density override `360` (physical 420). Check with `adb -s "$S" shell wm size` and `wm density`.
- scrcpy is not on PATH. Use `~/.cache/scrcpy/scrcpy-linux-x86_64-v5.0.1/scrcpy` (5.0.1).
- A virtual display does not isolate the app's service or stored terminal session. There is no test-session guard or lease timer. Confirm a test session and permission to launch and force-stop the package before starting. If this would disrupt the user, stop.

## Procedure

1. Check that the phone is awake:
   ```sh
   adb -s "$S" shell dumpsys power | grep mWakefulness=
   ```
   Continue only if `Awake`. `Dozing` renders black. Do not wake the phone; ask the user to wake it if needed.
2. For a requested install only, use **Install a private build** in `rex-fold8-android-live-verification`. Otherwise leave the installation untouched. Use **Identify the installed APK** from that skill around the check. Require **Proven** for a specific change; **Unknown** is acceptable only for an installed-app observation.
3. Start the virtual display with scrcpy. Run it as a supervised service (bash tool `name`, `ready.log` matching `Starting app|ERROR|refused`):
   ```sh
   mkdir -p build/captures
   RECORD=build/captures/fold8-check.mkv
   "$HOME/.cache/scrcpy/scrcpy-linux-x86_64-v5.0.1/scrcpy" -s "$S" \
     --new-display=2448x1848/360 --no-window --no-audio --no-power-on --record="$RECORD" \
     --no-vd-system-decorations --start-app=io.github.yhzion.velo
   ```
4. Read the logical display number `N` from the log line `New display: 2448x1848/360 (id=N)`. Verify Velo is on that new display before input. Stop input if the user takes over or the phone sleeps.
5. Send input to the virtual display:
   ```sh
   adb -s "$S" shell input -d "$N" tap X Y
   adb -s "$S" shell input -d "$N" keyevent KEYCODE_BACK
   ```
6. Capture the virtual display. `adb -s "$S" shell dumpsys SurfaceFlinger --display-id` lists each display with a long numeric id and a `displayName`; a scrcpy virtual display is named `scrcpy` (measured 2026-11-19). Use that display's full numeric id:
   ```sh
   adb -s "$S" shell screencap -d "$DISPLAY_ID" -p /sdcard/fold8-check.png
   adb -s "$S" pull /sdcard/fold8-check.png build/captures/fold8-check.png
   ```
   The old `dev/fold8-shot.sh` wrapper (which also made a half-size jpg) no longer exists.
7. Shut down in this order:
   1. If the test still owns the package on the virtual display, prevent task migration with `adb -s "$S" shell am force-stop io.github.yhzion.velo`. If the user took over, do not stop their app.
   2. Stop scrcpy (`proc://<name>/kill` if run as a service).
   3. Delete the recording file.
   Finish this shutdown before starting other long work (builds, waiting on reviews).

## Traps

- scrcpy 5.0.1 rejects `--new-display` when nothing consumes the video (`--no-window --no-playback` alone fails with an error such as `--new-display is incompatible with --no-video`). `--record` is that consumer. Recording keeps growing while it runs (HISTORICAL 2026-11-19: 46 MB over 5.5 hours).
- If the phone sleeps, the virtual display renders black. `input -d N keyevent KEYCODE_WAKEUP` wakes the whole phone, not just the virtual display (HISTORICAL 2026-11-19: the locked cover screen stayed lit for 30 s). Do not send it.
- Closing the virtual display can move its app task to display 0. Follow the shutdown order above, including on failure.
- If the user opens the app from the launcher, its task moves from the virtual display to display 0 and virtual-display captures turn black. Check which display holds it:
  ```sh
  adb -s "$S" shell dumpsys activity activities | grep -E '^Display #|ResumedActivity'
  ```
- Sleep/disconnect behavior (HISTORICAL 2026-11-20 measurement): while the phone slept, the server disconnected after 3 unanswered pings 9–15 minutes later and forgot the client 60 s after that; on wake the client reattached and retook its terminal. Re-measure if this matters.
- If the server shows an odd state (client not attached to a session, terminal without owner, changed size), check whether the user used the phone before filing a defect:
  - Phone: `adb -s "$S" shell dumpsys usagestats | grep io.github.yhzion.velo | grep ACTIVITY_`
  - Server: `journalctl --user -u rex --since '-30min' -o cat | grep -E 'ownership changed|terminal.resize|session.attach'`
  - Current Tailscale nodes (2026-12-19): `<fold8-node>` is the phone's Android Tailscale node at `<fold8-ip>`; `rex-fold` (<rex-fold-ip>) is the app's own node and was offline.
- `uiautomator dump --display-id N` returns node bounds as `[0,0][0,0]` on most nodes. Do not take coordinates from it.
- Get tap coordinates from an emulator at the same resolution (2448x1848) via `uiautomator dump`. Do not reuse old hard-coded coordinates: the values measured on the predecessor app (HISTORICAL 2026-11-19: sidebar button (2362,1728), toolbar (446/536/626, 95)) may not match the current layout.
- A `Could not initialize SDL video` warning with `--no-window` is harmless.
- Real panel touch feel and the on-screen keyboard are not verified by this method; state that limitation in the report. Checks that need the screen keyboard (IME action keys, etc.) belong on an emulator.
- Crash check:
  ```sh
  adb -s "$S" logcat -d -t 3000 -s AndroidRuntime:E | grep -c io.github.yhzion.velo
  ```
