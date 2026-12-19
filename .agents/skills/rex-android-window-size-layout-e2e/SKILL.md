---
name: rex-android-window-size-layout-e2e
description: Measure Velo screen reachability and clipping across bar types, Fold8 postures and split-window sizes with wm size and the debug LayoutProbe
---

# Velo window-size layout e2e

Use this to prove that a screen keeps every control reachable and unclipped at any window ratio in
`yhzion/velo-android` (app package `io.github.yhzion.velo`).

HISTORICAL: first measured 2026-11-21 on the old first-run epic #164 (issue numbers from before
the public repository rewrite do not map to current issues).

## Core facts

- **uiautomator dump bounds are only the visible part.** A button clipped by a scroll area or the
  window edge reports its bound as that edge, and its visible height can exceed 48 dp. A dump alone
  cannot prove clipping.
- The app therefore reports its own layout through the debug-only `LayoutProbe`
  (`app/src/debug/java/io/github/yhzion/velo/debug/LayoutProbe.kt`; manifest
  `app/src/debug/AndroidManifest.xml`).
  - Invoke: `adb shell am broadcast -a io.github.yhzion.velo.debug.PROBE -p io.github.yhzion.velo -e id <unique-id>`
  - The result is logged under logcat tag `VeloLayoutProbe` as `<id> window W H DPI`,
    `<id> control L T R B l t r b NAME`, `<id> end`.
  - The first four control values are the whole bounds (`positionInWindow + size`); the next four
    are the shown bounds (`boundsInWindow`). A control scrolled out of view has zeros for the shown
    bounds.
  - It measures the resumed activity in front at its current scroll position and changes nothing.
- IDs must be unique per run (time-based plus a sequence number). logcat keeps responses with the
  same ID from earlier runs.
- Window size comes from the activity's own `configuration.screenWidthDp/HeightDp`. Do not use
  `mGlobalConfig` from `dumpsys`; it is the system-wide value.
- Density prefers `Override density` from `wm density` and falls back to Physical only when absent.
- The KDoc in `LayoutProbe.kt` still names `dev/emulator/e2e_windows.py` as a caller, but that
  script is not present in this repository.

## Debug preview screens

- Start card states without a node or a connection:
  `app/src/debug/java/io/github/yhzion/velo/ui/StartPreviewActivity.kt`
  ```sh
  adb shell am start -n io.github.yhzion.velo/.ui.StartPreviewActivity \
    -e state login|waiting|starting|failed|looking|found|nothingfound|opening \
    -e size small|medium|large
  ```
- The debug manifest also defines `io.github.yhzion.velo/.ui.theme.GalleryActivity` and
  `io.github.yhzion.velo/.ui.KeyBarPreviewActivity`; their intent extras are documented in
  `app/src/debug/AndroidManifest.xml`.
- No e2e wrapper scripts exist in the repository (`dev/` contains only
  `public-secrets-howto.md` and `release-runtime.init.gradle`). Drive the probe and previews with
  adb directly. For device-free rendering use `velo-android-robolectric-ui-render`; for an
  isolated virtual display on the Fold8 use `fold8-scrcpy-virtual-display-app-check`.

## Resize and restore

Record the current `wm size` and `wm density` output before changing anything. Set a test window
with `adb shell wm size <W>x<H>` (and `wm density <dpi>` if needed), and restore the exact previous
override when done rather than blindly running `wm size reset`.

## reach() decision order (reusable)

1. The label must map to exactly **one** enabled clickable target. Zero means it is not visible
   yet; two or more, disabled, or non-clickable is a failure.
2. If not visible, scroll each scrollable area until its dump stops changing. Do not cap the scroll
   count artificially.
3. Once visible, scroll half a screen toward the clipped side of the control's scrollable ancestor
   until the control fits fully inside it vertically.
4. Call the probe at that position. The window size must be within ±1 dp of the request. Clipping
   on left or right is a failure; vertical clipping means scroll further in that direction. Measure
   height from the **whole** bounds.
5. Relaunch the app fresh for each label to start at the top. Restore the `Override size` recorded
   before the test when finished.

## Pitfalls

- The app preferences file is `shared_prefs/velo.xml` (`PREFS = "velo"` in `AppController.kt`).
  Reset it after manual captures when you need clean state:
  `run-as io.github.yhzion.velo rm -f shared_prefs/velo.xml`.
- On a physical Fold8 with `mWakefulness=Dozing`, do not wake the device. Check whether another
  session is using the app on the live screen through `dumpsys package ... lastUpdateTime` and
  `topResumedActivity`. Do installation and SHA checks only; leave captures for user confirmation
  (`status:device-check`).
- HISTORICAL: on 2026-11-21 this e2e found that a wrapping fixed Footer in the Narrow layout shrank
  the card to 5 px at 320×220 with the Large size. The fix moved the Footer into the scroll area and
  used `BoxWithConstraints + heightIn(min = maxHeight) + SpaceBetween` so it sits at the bottom only
  when space allows.
