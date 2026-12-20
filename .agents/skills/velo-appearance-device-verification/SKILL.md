---
name: velo-appearance-device-verification
description: "Run and validate Velo app-appearance checks (#1107 F5) on Android emulators: F5 harness usage, immersive overlay, display0/wm-size pitfalls, RGB verification, private-data capture hygiene, and API 31–36 status."
x-omp-provenance:
  generator: learn
  created: 2026-12-19T20:27:39.265Z
  updated: 2026-12-19T20:27:39.265Z
  sessions:
    - 01a28e5d-b125-750d-a90c-575e9e2a40c8
  projects:
    - ~/yhzion/velo-android
---

# Velo appearance device verification (#1107)

Use for Velo Color scheme and Tint with theme checks. The following matrix is for test emulators. A physical Fold8 requires separate permission and **Select the Fold8** in `rex-fold8-android-live-verification`; never apply the emulator's display overrides or reset path to the user's phone.

## Harness
- For shared AVDs use the lock and teardown from **Emulator smoke** in `velo-android-release`. Its `velo-fold` launch applies only to that AVD. Record and restore size, density, immersive overlay settings, night mode and app theme on every exit before releasing the lock.
- Use **Target serial** in `rex-android-emulator-ab-capture`. Bind the harness to that `SERIAL` and `PACKAGE=io.github.yhzion.velo.appearance`. Use **Successful install** only for an authorized install and **Fresh capture** for manual evidence outside the harness. Do not substitute the default Velo package.
- The #1107 F5 run used `/tmp/velo-1107/cap/` (`matrix.py`, `pair30.py`, `post-api30.sh`, `post-api37.sh`) and `/tmp/velo-1107/app-appearance.apk` (2.49.3 at `5417e6e6`). Verify availability and inputs before reuse. Pair with a private server, e.g. `HOME=/tmp/velo-1107/srv/home rex --autostart=false server run --listen http://127.0.0.1:18407 --allow-anonymous --state-dir /tmp/velo-1107/srv/state --restore=false` and `adb -s "$SERIAL" reverse --no-rebind tcp:18407 tcp:18407`. Stop only your server and remove only your own mapping.
- API 37 / API 36 with uiautomator bounds problems: use `--face display0` (applies `wm size`/`wm density` override on display 0 so live tree lookup works). Do NOT use virtual displays if bottom-row bounds are clipped to the AVD's physical width (uiautomator reports zero bounds for Settings / Add by QR row).
- On API 36 (`velo-api36`, `android-36/google_apis_playstore/x86_64`), the “Viewing full screen / Got it” overlay can replace the app tree. On an authorized test AVD, save the original value before `adb -s "$SERIAL" shell settings put secure immersive_mode_confirmations confirmed`. The harness's fresh-start path can clear app data. Run it only for an approved disposable test package. `--no-clear` skips pairing too, so use it only for later runs on an already paired copy. Otherwise stop.
- API 36 runs take ~4 min for one posture, 2 modes without IME, ~2.5 min for one mode. The emulator can crash (exit 139) during the IME step; rerun missing modes in a fresh output dir (manifest/log only describe the last run) or skip IME with `--no-ime`.

## Verify, don't trust filenames
- `matrix.py`'s `selected=` field was empty in the F5 run. Measure the rail on each actual PNG (x 94.5–99.5%, y 8–40%) and report the observed means. Historical light RGB ~231/235/239 and dark ~20/24/26 are references, not results for a new build.
- Live switch/restore: `*-live-switch-workspace.png` must show the other appearance; `*-restore-workspace.png` the saved one. Auto: system night no → light, set night yes/dark, restore light; cold dark under night.
- Check screenshot tail/footer content before committing: API 36 captures showed the workstation zsh prompt `<user>%` — do not commit them (#1107 requires no private data). Use a neutral shell session (`PS1='$ '` / zsh-newuser screen) or record text+measurements only.

## Token / capture work in the main repo
- Worktree at latest `origin/main` (fetch first); copy `native/.zig-cache` (6.4 GB) into the worktree to cut the first Gradle run.
- Regenerate TintCaptureTest PNGs: `gradle --offline :app:testDebugUnitTest --tests io.github.yhzion.velo.fidelity.TintCaptureTest -Pvelo.fidelity.out=/tmp/<dir>`.
- `app/theme/dark.toml` is generated into Kotlin at build time; `RedesignTokensTest` pins many Dark values to `app/src/test/resources/redesign/tokens.json`. Before changing a token check contrast floors in `TokensContrastTest` (secondary >=4.5 on selected; danger >=3 on glassSelected). Dark sidebar `selected` tops out at #27282E (1.33:1, secondary 4.53) — fill route still rated moderate by fable; needs an edge. Chrome `glassSelected` can only rise to ~#3D4148 (1.44) before danger #FF453A drops under 3:1.
- Visual QC: dispatch `omp -p --model opencodex/anthropic/claude-fable-5-2 --thinking xhigh --no-session --no-tools --tools read --no-extensions` with image paths; for design choices render candidate rows side-by-side and ask for a ranking in one comparative run rather than iterating one design per QC run.

## Provisioned but untested
- API 31–35 `google_apis/x86_64` images are installed. A `velo-api31` AVD boots to the Start screen but `matrix.py --face display0` fails: uiautomator returns zero bounds for the bottom Settings row. Resolve with coordinate/replay points or scroll handling before claiming Android 12–15.
