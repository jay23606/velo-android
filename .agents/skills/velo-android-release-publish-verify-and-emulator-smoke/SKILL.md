---
name: velo-android-release-publish-verify-and-emulator-smoke
description: "Retired. Current owners: velo-android-direct-stable-release (stable), velo-android-edge-release-publish (edge), docs/releasing.md (contract). Retains the verified status-board/velotop dashboard procedure."
x-omp-provenance:
  generator: manage_skill
  created: 2026-11-30T00:25:33.376Z
  updated: 2026-12-01T06:23:29.523Z
  sessions:
    - 01a22822-df80-75df-920b-a07331d57d77
    - 01a23032-4e01-711e-91c1-d1d154078024
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Retired: release publish, verify, and emulator smoke (velo-android)

The duplicated release procedure in this skill is retired. Do not follow it. Current owners:

- **Stable release:** `velo-android-direct-stable-release` — preparation PR, independent review in parallel with CI, emulator smoke with the `velo-fold` AVD and lock, fast-forward merge, annotated tag, publish verification.
- **Edge release:** `velo-android-edge-release-publish` — edge channel versioning, notes PR, tag, asset verification, optional Fold8 install.
- **Release contract:** `docs/releasing.md` — VERSION and CHANGELOG rules, `changelog.sh order` and `section X.Y.Z` on the commit about to be tagged, versionCode sequence, runner layout, cutover check. The release workflow runs both `order` and `section` before signing.
- **Release-build ABI/R8 smoke on the x86_64 emulator:** `velo-android-release-apk-on-emulator`.
- **Generic multi-PR merge and cleanup:** `velo-android-sequential-pr-merge`.
- **Worktree/branch residue cleanup:** `velo-wt-merged-residue-cleanup`.

Removed stale content: the dead `~/yhzion/rex-android-client/dev/emulator/launch-linux.sh` launch step (the repo is absent on this host), the obsolete remote release-branch example (list live branches with `git ls-remote --heads origin 'release/*'`), and the old local unit-test timing estimate (HISTORICAL ~2 min; current full local suites take roughly 13–15 min and PR CI about 15 min).

## Status board / velotop dashboard (verified)

The "velotop" dashboard is still useful. Both host wrappers now loop `~/yhzion/velo-board/board.py`, restarting after 3 s when the board ends (the old `velotop.py` is kept beside them):

- **All sessions:** `~/yhzion/velo-android-status-all/run.sh` runs `board.py --all`.
- **Epic (`steps.json`):** `~/yhzion/velo-android-status/run.sh` runs `board.py --dir .`.

Notes:

- `status.env` sets `REX_SESSION=`; it must name a live Rex session for the pane widget to show that session's blocks. If it points at a dead session, edit that one line. `board.py` reads `status.env` (`LEDGER`, `RELEASE_RUN`, `RELEASE_TAG`, `REX_SESSION`, `AGENT_PREFIX`), `steps.json`/`stages.json` for steps, `progress.md` or `LEDGER` for the log, and `watch-block`.
- Show it beside the current window:
  `rex split -s "$REX_SESSION" -b "$REX_BLOCK" --split=right --label velotop --focus=false --json -- bash <absolute run.sh path>`
  Record the new block ID as `WATCH_BLOCK=` in `watch-block`.
- Board keys: `q` quits (the wrapper restarts after 3 s), `r` reloads now, `t` changes the timeline range.
