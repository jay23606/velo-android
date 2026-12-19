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
    - /home/feel_so_good/yhzion/velo-android
---

# Velo frame cost measurement (LG Velvet)

Measure the cost of one Velo Android frame — RenderThread and main-thread CPU, SurfaceFlinger's share, GPU op counts — on the LG Velvet (`100.70.107.18:5555`, LineageOS Android 16, 60 Hz), and split region costs with ablation builds. This skill owns the shared device-isolation and trace setup also used by `velo-session-return-stage-tracing`. Measurements in section 7 are HISTORICAL (2026-12-02).

## 1. Measurement build

- Build a release variant under a different application ID: pass `-I init.perf.gradle` (contents: `android.buildTypes.release.applicationIdSuffix = '.perf'`, `versionNameSuffix = '-perf'`) to `ANDROID_HOME=$HOME/Android/Sdk gradle --offline --console=plain -I init.perf.gradle :app:assembleRelease`.
- Output is `app/build/outputs/apk/release/app-release-unsigned.apk`, unsigned while the four `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` environment variables are unset (`app/build.gradle.kts` enables release signing only when all four are set). Sign it with `"${ANDROID_HOME:-$HOME/Android/Sdk}/build-tools/36.0.0/apksigner" sign --ks ~/.android/debug.keystore --ks-pass pass:android --ks-key-alias androiddebugkey --out x.apk <apk>`.
- Always read `adb install -r` output. An unsigned APK fails with `INSTALL_PARSE_FAILED_NO_CERTIFICATES`, silently leaving the user's Velo on screen.
- To make dots advance every frame, change `ui/TabMarks.kt` `DotStepMs` (currently `66`) to `1`, build, then revert with `git checkout`.
- After install the perf app data may reset to the start screen; add the remote again.

## 2. Isolated Rex server and scenes

- Server: `rex server run --listen 127.0.0.1:18080 --allow-anonymous --no-fs --restore=false --state-dir <dir>` (the `tcp://` scheme is rejected). Run `adb reverse tcp:18080 tcp:18080`.
- Velo's address must be `http://127.0.0.1:18080`. An address without the scheme connects over TLS and fails with `TlsRecordOverflow`.
- Scene session: `rex -S 127.0.0.1:18080 new scene --shell=none -- <program>`. The program reports `working` via OSC 7501 and prints nothing (so only the dots move). For an idle scene that stops the dots, append an OSC with `state=idle` in the same file.
- Velo reopens the last shown session, so once a scene is open it appears again after `install -r`.

## 3. Velvet guardrails

- Before touching the UI, confirm `adb shell dumpsys activity activities | grep topResumedActivity` is `io.github.yhzion.velo.perf`. `io.github.yhzion.velo` is the repository's release app ID; `io.github.yhzion.velo.dev` is a side-by-side debug install made by `~/yhzion/velo-wt/side-install.gradle` (`debug.applicationIdSuffix = '.dev'`). Neither is the perf build — never drive the UI unless `topResumedActivity` is `io.github.yhzion.velo.perf`. If you added a wrong remote, remove it via sidebar "Menu of remote X" -> "Remove Remote…" -> "Remove".
- If Gboard is in Korean, `input text` turns Latin into Hangul. With the input field open, press `input keyevent 204` to switch to English, and press it again at the end to restore Korean (confirm via the spacebar label).
- Wake the device with `KEYCODE_WAKEUP` then swipe up. Keep the screen on with `svc power stayon true` during measurement and `false` after. At the end uninstall the perf app, `adb reverse --remove`, and `KEYCODE_SLEEP`.

## 4. Frame and CPU measurement

- 20 s window: `dumpsys gfxinfo <pkg> reset` -> sleep -> `dumpsys gfxinfo <pkg>` (frame count, janky frames, median).
- Thread CPU: read `/proc/<pid>/task/*/stat` utime+stime (fields 12+13) before and after the window and subtract. 100 ticks = 1 second. `comm` is truncated to 15 characters, so on Android 16 the main thread shows `hzion.velo.perf` (same in traces).
- Core share = ticks / 100 / seconds. Multiply by 100 for a percentage.
- SurfaceFlinger's share: find `pidof surfaceflinger` and use the same method; compare against idle.
- Numbers vary with thermal and clock state between sessions (the same build measured 9.2 and 8.0 ms/frame). Compare within one session and interleave control builds.

## 5. Region ablations

Remove one region at a time and read the difference. Dots drive frames, so a dots ablation must only empty the drawing.

- No key bar: in `Workspace.kt`, set `val keyBarShown = ...` to `false`.
- No dots: `TabMarks.kt` draws through two paths — the `WorkingDots` Canvas loop calling `forEachWorkingDot(...) { drawCircle(...) }` (plus its `surfaceBackdrop != null` path via `CaptionDotsSurface`), and the live-caption path `CaptionDotsSurface` -> `drawCaptionDots` calling `canvas.drawCircle`. Both go through private `forEachWorkingDot` (which contains the `repeat(3)` loop invoking `draw(...)`). Disable both paths (for example make `forEachWorkingDot` draw nothing, or guard both call sites); there is no `repeat(3) { drawCircle(...) }` in `WorkingDots`.
- No rail: guard the `RailColumn(...)` call in `Rail.kt` with `if (System.nanoTime() < 0L)`.
- Revert each edit with `git checkout`.

## 6. Traces

- `ADB_SERIAL=... VELO_PKG=io.github.yhzion.velo.perf VELO_PERF_OUT=<dir> bash tools/perf/trace.sh <name> 8`.
- `uv run --with perfetto python tools/perf/analyze.py <trace>` (do not add `--offline`; perfetto is not cached locally on this host). It reports the median `RenderThread DrawFrame`, `Choreographer#doFrame`, `traversal`, and running time per thread.
- Manual slice breakdown (trace_processor): RenderThread `Drawing`, `flush commands`, `OpsTask::onExecute`, `dequeueBuffer`/`waitForBufferRelease`, `eglSwapBuffersWithDamageKHR`; divide GPU op counts of `FillRectOp`, `CircleOp`, `CircularRRectOp`, `TextureOp`, `AtlasTextOp`, `TriangulatingPathOp`, and `FillRRectOp` by the frame count.
- Composition: read `dumpsys SurfaceFlinger`'s `HWC layers` table (`DEVICE`/`CLIENT`) and `usesClientComposition`. All `DEVICE` means hardware overlay.

## 7. HISTORICAL measurements (2026-12-02, main `49883eb`)

| State | App | SurfaceFlinger | Total |
|---|---:|---:|---:|
| Idle (no dots) | 0 % | 2 % | 2 % |
| Dots at 15 Hz (shipped state) | 38–39 % | 12 % | 50–51 %, ~29 ms/frame |

At 60 Hz: RenderThread 8.0 ms + main 4.3 ms per frame. Regions: key bar (image cap) 1.2 ms, rail 1.4 ms, dots 0 ms, remainder (swap, export, sync, captions, frame, background) 5.4 ms. Main-thread 4.5–5 ms never dropped in any ablation (Compose traversal 2.5 + sync wait 1.0). Each GPU op recorded and executed in ~130 µs.

Conclusion at the time: frame count is the main lever. SurfaceFlinger's share (~7 ms/frame) is not controllable by the app.

## 8. Repository traps

- A CHANGELOG item must be at most 200 UTF-16 units after `- `. `.github/scripts/changelog.sh pr-check origin/main HEAD` inspects only committed content.
- In the `commit` eval tool, shell/eval writes — including sed/python and Python/Node/Bun programs those commands start — are recorded for text files at most 4 MiB that git does not ignore. Unrecorded are other programs (native formatters, codegen, `git`, `cargo`, `bun install`, other-language scripts) and user edits; for those use `show(path)` to list units then `take(path, units)`. If this session's flow already made the commit, `amend=True` replaces it (otherwise only when the user asks).
