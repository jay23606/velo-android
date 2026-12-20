---
name: velo-font-scale-session-reset-repro
description: "Regression-check pane text-scale persistence on the Velvet test phone with synthetic Rex sessions: measure the server terminal grid across tab and session switches (the #473 reset is fixed)."
x-omp-provenance:
  generator: learn
  created: 2026-12-02T14:16:41.656Z
  updated: 2026-12-02T14:16:41.656Z
  sessions:
    - 01a23707-6be8-7421-839a-6a0fda225b2e
  projects:
    - ~/yhzion/velo-android
---

# Pane text-scale persistence check on Velvet (post-#473 regression)

This procedure creates synthetic sessions on the Velvet (LG LM-F100N, `<velvet-ip>:5555`) to measure whether a pane's pinch text scale survives tab switches and visits to another session's tab. The original symptom — scale reset to the baseline after visiting another session's tab — was fixed by #473. The current expected result is **scale preserved**; a reset back to baseline is a regression.

## Current implementation (verified at HEAD)

- `HostConnection.apply` calls `scales.retain(next)` (`app/src/main/java/io/github/yhzion/velo/HostConnection.kt:1248`), passing the whole `UiState`.
- `PaneScales.retain(state: UiState)` (`app/src/main/java/io/github/yhzion/velo/PaneScales.kt:42-56`) builds `alive` from `state.blocks.keys` plus every session's `tab.terminalBlocks` and `tab.block`, returns early if there is no shown session, sessions are empty, or any session's tabs are unread, then calls `scales.keys.retainAll(alive)` and `live.retainAll(alive)`. A pane of another tab or session keeps its scale for when it is shown again; a closed block or destroyed session drops it.
- Regression test: `app/src/test/java/io/github/yhzion/velo/fidelity/PaneScaleRestoreTest.kt` (`a scale survives another session's tab and comes back to the core with the surface`; `a closed block's scale is dropped and not given back`).
- Global `Settings.fontSize` is not reset by this path.

## 0. Preparation

- Follow only **Velvet lock** in `velo-velvet-frame-cost-measurement` before the first adb or `velvet` command and through cleanup. Use the approved test installation; do not install a performance build.
- Always call adb as `ADB="env -u ADB_SERVER_SOCKET -u ANDROID_ADB_SERVER_ADDRESS adb -P 5037 -s <velvet-ip>:5555"` and use `$ADB` in place of bare `adb`.
- **Find the server the phone is actually connected to.** Read the port from `$ADB reverse --list` (mapping `tcp:P tcp:P`) and confirm with `rex -S http://127.0.0.1:P api call session.list`. It may differ from the local default `rex` server. The test server is disposable; recreate sessions if they vanish.
- If screen changes are authorized, record the original timeout, stay-awake and font settings before testing. To keep the screen awake use `$ADB shell 'settings put system screen_off_timeout 1800000; svc power stayon true'`.

## 1. Synthetic fixture, sessions, and tabs

```
cat > /tmp/velo-font/probe.sh <<'EOF'
#!/usr/bin/env bash
tag="$1"; echo "FONT-PROBE $tag"; for i in $(seq -w 1 40); do printf '%s %03d %s\n' "$tag" "$i" "$(printf 'x%.0s' $(seq 1 60))"; done; exec sleep 100000
EOF
chmod +x /tmp/velo-font/probe.sh
```

Create `font-a`, `font-b`, and `font-c` with `session.create`, each with 3 `initial_windows`; each window layout is `{block:{flavor:"com.superlogical.terminal.shell", label:"a1", options:{command:["/tmp/velo-font/probe.sh","a1"]}}}` (with the matching tag). Window labels are `<session>-<n>`.

## 2. Measurement

- Baseline: set Settings Font size to a middle value in 8..24 (e.g. 14), then **close** Settings.
- Open a base tab (e.g. `font-a-2`) and pinch: `velvet pinch <pane cx> <pane cy> 150 400 500`.
- Read the grid: `rex -S http://127.0.0.1:P api call -s font-a com.superlogical.terminal.size '{"block_id":"block:..."}'` and record `columns`, `rows`, `cell_width_px`, `cell_height_px`, and `desired[].updated_at`.
- Switch tabs through the sidebar icon → tab row. Immediately confirm via the caption and the `n/3` counter that the tab actually changed.
- Visit a tab of another session, return, and repeat the same size call plus a screenshot. **Expected (fixed #473 behavior): the scale stays at the pinned value** (pre-#473 regression: it returns to baseline and `desired.updated_at` changes as the core redraws).
- Control: visit another tab of the same session; the scale must stay as well.

## 3. Traps

- With Settings still open, tapping sidebar coordinates does not switch tabs and instead hits Settings elements. Close Settings before switching, and verify every switch by caption.
- When the keyboard opens, the rail icons' y coordinates change. Close it with `velvet key BACK` and re-read coordinates from `velvet texts`.
- Rotation flips coordinates between 1080x2460 and 2460x1080. Trust the coordinates from `velvet texts` every time.

## 4. Evidence

Keep screenshots (`velvet shot`) at every step, the two size JSONs and a re-check of the Settings value. On every exit restore exactly the values you changed and stop only the synthetic sessions you created. Release the lock as **Velvet lock** in `velo-velvet-frame-cost-measurement` describes.
