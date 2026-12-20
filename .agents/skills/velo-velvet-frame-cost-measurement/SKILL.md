---
name: velo-velvet-frame-cost-measurement
description: "Measure where a Velo Android frame's cost goes on the LG Velvet (RenderThread and main-thread CPU per frame, SurfaceFlinger's share, GPU op counts, region ablation builds) with an isolated Rex server and a release build under another application id; not for emulator smoke tests or releases."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-01T16:10:05.315Z
  updated: 2026-12-01T23:27:17.972Z
  sessions:
    - 01a230e8-a7a9-7697-a1a3-04dfdcc2469e
  projects:
    - ~/yhzion/velo-android
---

# Velo frame cost measurement (LG Velvet)

Measure frame cost on the LG Velvet (LineageOS Android 16, 60 Hz): thread CPU, SurfaceFlinger, GPU operations and region ablations. Session-return tracing uses the same isolated setup; install and pinch checks share only the lock.

## Velvet lock

Before any phone command, set `LOCK=~/yhzion/velo-android-status-378/lock.sh` and choose a unique `LABEL` containing only letters, digits and hyphens. This is a session lock, not the `velvet lock` command that puts the screen to sleep.

1. Run `bash "$LOCK" take velvet "$LABEL"`. If the helper is missing or the claim fails, stop. Use `bash "$LOCK" who velvet` to identify a holder; never edit or remove `.velvet-lock` yourself.
2. Require `bash "$LOCK" mine velvet "$LABEL"` before device operations, including installs, input and cleanup. Stop if ownership changes. The lock does not grant permission to install, replace, uninstall or change settings.
3. On every exit, including failure, restore only your own changes while still holding the lock, then `bash "$LOCK" release velvet "$LABEL"`. Report any state you could not restore. Lock-only callers return to their own procedures; skip the performance setup.

## Isolated performance setup

Use only for frame cost and session-return tracing. Agree on device access and installation of a separate measurement copy **before** taking the lock. A request to measure is not permission to install. Never modify or replace the production app.

With **Velvet lock** held, export `ADB_SERIAL` with the confirmed Velvet serial and set `ADB=tools/perf/adb.sh` from the checkout root. This wrapper ignores forwarded adb server variables. Require a nonempty serial and verify `$ADB shell getprop ro.product.model` against the intended phone. Use the same serial for the performance scripts. Set `PACKAGE=io.github.yhzion.velo.perf`.

### Build and install the measurement app

1. In an isolated worktree at the selected revision, use a temporary Gradle init script to set `applicationIdSuffix = '.perf'` and `versionNameSuffix = '-perf'` on the app's release build type. Add the caller's instrumentation before building. With all four `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` unset, run `gradle --offline --console=plain -I init.perf.gradle :app:assembleRelease`.
2. Set `BT="${ANDROID_HOME:-$HOME/Android/Sdk}/build-tools/36.0.0"`. Sign the unsigned APK locally: `"$BT/apksigner" sign --ks ~/.android/debug.keystore --ks-pass pass:android --ks-key-alias androiddebugkey --out x.apk app/build/outputs/apk/release/app-release-unsigned.apk`. An unsigned APK fails with `INSTALL_PARSE_FAILED_NO_CERTIFICATES`.
3. Check the `package:` line of `"$BT/aapt" dump badging x.apk`. Require exactly `io.github.yhzion.velo.perf`. Stop if another installation of that package exists unless its reuse is explicitly approved and the signer matches.
4. Require `Success` from `$ADB install -r x.apk`. A failure leaves the previous app on screen. Launch the measurement copy only, verify its foreground identity, then pair it with the private server below.

### Isolated Rex server

- Reserve a free port on both sides (example: 18080). Use a private HOME and state directory with `rex --autostart=false server run --listen http://127.0.0.1:18080 --allow-anonymous --no-fs --restore=false --state-dir <dir>`. Set `SERVER=http://127.0.0.1:18080` and use `rex -S "$SERVER"` for every fixture command. Keep anonymous access on loopback only.
- Use `$ADB reverse --no-rebind tcp:18080 tcp:18080` and stop on conflict. Pair with the full HTTP URL; omitting the scheme causes TLS negotiation and `TlsRecordOverflow`. Return the verified app, server URL and reverse mapping to the caller.

### Device guardrails

- Before every input, require `$ADB shell dumpsys activity activities | grep topResumedActivity` to name exactly `io.github.yhzion.velo.perf`, not the production or `.dev` app. Recheck after every install and app switch. Stop on a mismatch.
- If Gboard is in Korean, `input text` turns Latin into Hangul. With the input field open, press `$ADB shell input keyevent 204` to switch to English, and press it again at the end to restore Korean (confirm via the spacebar label).
- Coordinate wake and unlock with the user. If authorized to keep the screen awake, record `settings get global stay_on_while_plugged_in` in the device shell before `$ADB shell svc power stayon true`.

### Teardown

- On every exit, while still the owner, restore the recorded input, power and screen state. Stop only your fixture sessions and server. Remove only the mapping you added (e.g. `$ADB reverse --remove tcp:18080`). Uninstall with `$ADB uninstall "$PACKAGE"` only if this run created the verified `.perf` installation and its removal is authorized. Preserve pre-existing installs. Finish **Velvet lock** even on failure.

## 1. Scenes

- For a dedicated stress build only, set `DotStepMs` in `ui/TabMarks.kt` to `1` before building to advance dots every frame. Keep this temporary edit out of the control and session-return builds.
- Scene session: `rex -S "$SERVER" new scene --shell=none -- <program>`. The program reports `working` via OSC 7501 and prints nothing (so only the dots move). For an idle scene that stops the dots, append an OSC with `state=idle` in the same file.
- Velo reopens the last shown session, so once a scene is open it appears again after `install -r`.

## 2. Frame and CPU measurement

- 20 s window: `$ADB shell dumpsys gfxinfo <pkg> reset` -> sleep -> `$ADB shell dumpsys gfxinfo <pkg>` (frame count, janky frames, median).
- Thread CPU: read `/proc/<pid>/task/*/stat` before and after the window. After stripping the PID and parenthesized `comm`, sum fields 12 and 13 of the remainder (`utime` and `stime`, full fields 14 and 15). Match the same TID; `comm` is truncated to 15 characters, e.g. `hzion.velo.perf`.
- Core share = delta ticks / device ticks per second / elapsed seconds. Verify the tick rate (`getconf CLK_TCK` on the device; historically 100). Multiply by 100 for a percentage.
- SurfaceFlinger's share: find the pid with `$ADB shell pidof surfaceflinger` and use the same method; compare against idle.
- Numbers vary with thermal and clock state between sessions (the same build measured 9.2 and 8.0 ms/frame). Compare within one session and interleave control builds.

## 3. Region ablations

Remove one region at a time and read the difference. Dots drive frames, so a dots ablation must only empty the drawing.

- No key bar: in `Workspace.kt`, set `val keyBarShown = ...` to `false`.
- No dots: `TabMarks.kt` draws through two paths — the `WorkingDots` Canvas loop calling `forEachWorkingDot(...) { drawCircle(...) }` (plus its `surfaceBackdrop != null` path via `CaptionDotsSurface`), and the live-caption path `CaptionDotsSurface` -> `drawCaptionDots` calling `canvas.drawCircle`. Both go through private `forEachWorkingDot` (which contains the `repeat(3)` loop invoking `draw(...)`). Disable both paths (for example make `forEachWorkingDot` draw nothing, or guard both call sites); there is no `repeat(3) { drawCircle(...) }` in `WorkingDots`.
- No rail: guard the `RailColumn(...)` call in `Rail.kt` with `if (System.nanoTime() < 0L)`.
- Start each ablation from the same control. Undo only your own measurement edits in the isolated worktree.

## 4. Traces

- With the verified `ADB_SERIAL` exported, run `VELO_PKG="$PACKAGE" VELO_PERF_OUT=<dir> bash tools/perf/trace.sh <name> 8`.
- `uv run --with perfetto python tools/perf/analyze.py <trace>` (do not add `--offline`; perfetto is not cached locally on this host). It reports the median `RenderThread DrawFrame`, `Choreographer#doFrame`, `traversal`, and running time per thread.
- Manual slice breakdown (trace_processor): RenderThread `Drawing`, `flush commands`, `OpsTask::onExecute`, `dequeueBuffer`/`waitForBufferRelease`, `eglSwapBuffersWithDamageKHR`; divide GPU op counts of `FillRectOp`, `CircleOp`, `CircularRRectOp`, `TextureOp`, `AtlasTextOp`, `TriangulatingPathOp`, and `FillRRectOp` by the frame count.
- Composition: read `$ADB shell dumpsys SurfaceFlinger`'s `HWC layers` table (`DEVICE`/`CLIENT`) and `usesClientComposition`. All `DEVICE` means hardware overlay.

## 5. HISTORICAL measurements (2026-12-02, main `49883eb`)

| State | App | SurfaceFlinger | Total |
|---|---:|---:|---:|
| Idle (no dots) | 0 % | 2 % | 2 % |
| Dots at 15 Hz (shipped state) | 38–39 % | 12 % | 50–51 %, ~29 ms/frame |

At 60 Hz: RenderThread 8.0 ms + main 4.3 ms per frame. Regions: key bar (image cap) 1.2 ms, rail 1.4 ms, dots 0 ms, remainder (swap, export, sync, captions, frame, background) 5.4 ms. Main-thread 4.5–5 ms never dropped in any ablation (Compose traversal 2.5 + sync wait 1.0). Each GPU op recorded and executed in ~130 µs.

Conclusion at the time: frame count is the main lever. SurfaceFlinger's share (~7 ms/frame) is not controllable by the app.

## 6. Repository traps

- A CHANGELOG item must be at most 200 UTF-16 units after `- `. `.github/scripts/changelog.sh pr-check origin/main HEAD` inspects only committed content.
- In the `commit` eval tool, shell/eval writes — including sed/python and Python/Node/Bun programs those commands start — are recorded for text files at most 4 MiB that git does not ignore. Unrecorded are other programs (native formatters, codegen, `git`, `cargo`, `bun install`, other-language scripts) and user edits; for those use `show(path)` to list units then `take(path, units)`. If this session's flow already made the commit, `amend=True` replaces it (otherwise only when the user asks).
