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
    - /home/feel_so_good/yhzion/velo-android
---

# Velo appearance device verification (#1107)

Use this for Velo Color scheme / Tint with theme device verification on emulators and the Fold8.

## Harness
- F5 lane scripts: `/tmp/velo-1107/cap/` (`matrix.py`, `pair30.py`, `post-api30.sh`, `post-api37.sh`). Test app is `/tmp/velo-1107/app-appearance.apk` (`io.github.yhzion.velo.appearance`, 2.49.3 at 5417e6e6) paired to a local Rex server on `127.0.0.1:18407` (requires `adb reverse tcp:18407 tcp:18407` and `rex --autostart=false server run --listen http://127.0.0.1:18407 --allow-anonymous --state-dir /tmp/velo-1107/srv/state` with `HOME=/tmp/velo-1107/srv/home`).
- API 37 / API 36 with uiautomator bounds problems: use `--face display0` (applies `wm size`/`wm density` override on display 0 so live tree lookup works). Do NOT use virtual displays if bottom-row bounds are clipped to the AVD's physical width (uiautomator reports zero bounds for Settings / Add by QR row).
- API 36 (Android 16, AVD `velo-api36` from installed `android-36/google_apis_playstore/x86_64`): set `adb -s <serial> shell settings put secure immersive_mode_confirmations confirmed` first; otherwise Android's 'Viewing full screen / Got it' dialog replaces the app tree and the Settings lookup fails. On a fresh app run do NOT pass `--no-clear`: matrix.py skips the whole fresh-start block including `pair(app)` under `--no-clear`. Use `--no-clear` only for later mode runs against an already-paired app.
- API 36 runs take ~4 min for one posture, 2 modes without IME, ~2.5 min for one mode. The emulator can crash (exit 139) during the IME step; rerun missing modes in a fresh output dir (manifest/log only describe the last run) or skip IME with `--no-ime`.

## Verify, don't trust filenames
- `matrix.py`'s `selected=` shot field is empty on every capture; after a run measure appearance from the PNG itself. Rail region crop x 94.5–99.5%, y 8–40%: light rail mean RGB ~231/235/239, dark ~20/24/26. Use these numbers as evidence.
- Live switch/restore: `*-live-switch-workspace.png` must show the other appearance; `*-restore-workspace.png` the saved one. Auto: system night no → light, set night yes/dark, restore light; cold dark under night.
- Check screenshot tail/footer content before committing: API 36 captures showed the workstation zsh prompt `youngho%` — do not commit them (#1107 requires no private data). Use a neutral shell session (`PS1='$ '` / zsh-newuser screen) or record text+measurements only.

## Token / capture work in the main repo
- Worktree at latest `origin/main` (fetch first); copy `native/.zig-cache` (6.4 GB) into the worktree to cut the first Gradle run.
- Regenerate TintCaptureTest PNGs: `gradle --offline :app:testDebugUnitTest --tests io.github.yhzion.velo.fidelity.TintCaptureTest -Pvelo.fidelity.out=/tmp/<dir>`.
- `app/theme/dark.toml` is generated into Kotlin at build time; `RedesignTokensTest` pins many Dark values to `app/src/test/resources/redesign/tokens.json`. Before changing a token check contrast floors in `TokensContrastTest` (secondary >=4.5 on selected; danger >=3 on glassSelected). Dark sidebar `selected` tops out at #27282E (1.33:1, secondary 4.53) — fill route still rated moderate by fable; needs an edge. Chrome `glassSelected` can only rise to ~#3D4148 (1.44) before danger #FF453A drops under 3:1.
- Visual QC: dispatch `omp -p --model opencodex/anthropic/claude-fable-5-2 --thinking xhigh --no-session --no-tools --tools read --no-extensions` with image paths; for design choices render candidate rows side-by-side and ask for a ranking in one comparative run rather than iterating one design per QC run.

## Provisioned but untested
- API 31–35 `google_apis/x86_64` images are installed. A `velo-api31` AVD boots to the Start screen but `matrix.py --face display0` fails: uiautomator returns zero bounds for the bottom Settings row. Resolve with coordinate/replay points or scroll handling before claiming Android 12–15.
