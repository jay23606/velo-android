---
name: velo-session-return-stage-tracing
description: "Split a long Velo terminal session-return delay on the LG Velvet into receive, restore, first-frame and text-scale-apply stages using ATrace sections, Rex block text metrics and thread-name correlation."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-03T11:03:47.673Z
  updated: 2026-12-03T11:03:47.673Z
  sessions:
    - 01a23b84-6700-7325-983b-6699ba5455a6
  projects:
    - ~/yhzion/velo-android
---

# Velo session-return stage tracing (LG Velvet)

Use **Velvet lock** and **Isolated performance setup** in `velo-velvet-frame-cost-measurement`. Apply the trace instrumentation below before building the measurement APK. Obtain separate consent for installation; never replace the production app. Use the resulting `ADB`, `PACKAGE` and `SERVER` variables and follow **Device guardrails** before every input. This test uses ATrace, not the frame-cost ablations or Perfetto analysis.

1. In the measurement copy, wrap `HostConnection.surface`'s `paneScale`, `paneSurface` and `fit` calls with `android.os.Trace.beginSection/endSection` and include the values in the section names. Complete the shared setup with this build. Finish all installs and app switches before measuring.
2. On the private server create Tiny and Long sessions with one tab each. Print numbered lines of the same width (tens vs thousands of lines), then leave the process idle. Match text volume with `total` from `rex -S "$SERVER" block call -s SESSION -b BLOCK format '{"format":"text","trim":true,"max_bytes":1}'`, distinct from binary snapshot size. Record the Rex `size` grid after a pinch and the target tab's restore-time scale.
3. Start `$ADB shell atrace --async_start -b 32768 -a "$PACKAGE"`. Insert the marker and tap in one shell: `$ADB shell 'echo RETURN_TAP > /sys/kernel/tracing/trace_marker && input tap X Y'`. After return, collect `$ADB exec-out atrace --async_stop -a "$PACKAGE" > trial.trace`. Tap a tab row, not a session header (expand). If the keyboard or a filter covers the row, collapse another session and re-read coordinates first.
4. Match `velo-data-XXXX` and `velo-draw-XXXX` by the last 4 bytes of the target block ID. Pair nested B/E events per TID stack and measure `RETURN_TAP -> first DataStream.feed start -> Pane.restoreSnapshot start -> restore end -> first Renderer.present end after restore`. Do not count an empty frame before the restore as a result. The input marker precedes touch delivery, and present end is not the physical screen display time.
5. Compare the short-text control with the same Long tab at 1x and a non-default scale. State whether the network hop used adb reverse. `feed -> restore` is elapsed time, not pure network transit; `fit` excludes asynchronous server work. Without interleaved repetitions, do not claim scale rankings or percentiles. On every exit follow **Teardown** in `velo-velvet-frame-cost-measurement`, including lock release.
