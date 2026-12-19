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
    - /home/feel_so_good/yhzion/velo-android
---

# Velo session-return stage tracing (LG Velvet)

This skill owns only the session-return stage attribution. Follow `velo-velvet-frame-cost-measurement` for the shared setup: device lock, the same-version release build under a separate application ID, the loopback Rex server, and the dedicated adb reverse port. After installing, check `topResumedActivity` before every input. Overlapping two APK installs can let the later install bring the real app back to the foreground.

1. On the server create Tiny and Long sessions with one tab each. Print numbered lines of the same width — tens of lines and thousands of lines respectively — then leave the process idle. Match text volume with `total` from `rex block call -s SESSION -b BLOCK format '{"format":"text","trim":true,"max_bytes":1}'`; keep this distinct from binary snapshot size.
2. In the measurement copy, wrap `HostConnection.surface`'s `paneScale`, `paneSurface`, and `fit` calls with `android.os.Trace.beginSection/endSection` and include the values in the section names. Record the Rex `size` grid after a pinch and the target tab's restore-time scale. Finish all APK installs and app switches before measuring.
3. Start `adb shell atrace --async_start -b 32768 -a PACKAGE`. In the same device shell run `echo RETURN_TAP > /sys/kernel/tracing/trace_marker; input tap X Y`, then after returning collect `adb exec-out atrace --async_stop -a PACKAGE > trial.trace`. A sidebar session header is an expand action, so tap a tab row inside the session. If a row is covered by the keyboard or a filter, collapse another session and re-read coordinates before selecting.
4. Match `velo-data-XXXX` and `velo-draw-XXXX` by the last 4 bytes of the target block ID. Pair nested B/E events per TID stack and measure `RETURN_TAP -> first DataStream.feed start -> Pane.restoreSnapshot start -> restore end -> first Renderer.present end after restore`. Do not count an empty frame before the restore as a result. The input marker precedes touch delivery, and present end is not the physical screen display time.
5. Compare the short-text control with the same Long tab at 1x and a non-default scale. State whether the network hop used adb reverse. `feed -> restore` is elapsed time, not pure network transit; `fit` call time excludes asynchronous server work. Without interleaved repetitions, do not claim scale rankings or percentiles. Clean up only the test app, synthetic sessions, dedicated port, and lock.
