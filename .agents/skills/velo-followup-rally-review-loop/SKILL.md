---
name: velo-followup-rally-review-loop
description: "Run follow-up issue rallies on the shared velo campaign infrastructure: follow-up ledger, scoped gates, measured traps, and the release hand-off pointer."
x-omp-provenance:
  generator: learn
  created: 2026-12-10T15:28:29.229Z
  updated: 2026-12-11T01:43:18.524Z
  sessions:
    - 01a25db7-56f2-77b9-a27d-b9f557402712
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# velo-android follow-up rally loop

Use when one or more yhzion/velo-android follow-up issues must go from brief to merged and closed in one session. The shared campaign setup, one-leaf loop, review dispatch, and ship contract are owned by `velo-epic-rally-campaign-infra`; read that skill and `reviews/REVIEW-WORKPOOL.md` first and apply them here. Release hand-off is owned by `velo-android-direct-stable-release` (stable) and `velo-android-edge-release-publish` (edge), with `docs/releasing.md` as the release contract.

## Follow-up conventions

- Ledger: `~/yhzion/velo-campaign-629/LEDGER-followups.md`. Gate, ship, brief, and review paths are hard-coded to `~/yhzion/velo-campaign-629`; reuse them rather than copying the infrastructure.
- Worktrees and per-leaf briefs follow `velo-epic-rally-campaign-infra`: `reviews/<n>/ask-build-1.md` with every open design point decided by the controller; builders read `open-issues/HANDBOOK.md` and end with the PR plus `1-pr.md`, `1.diff`, `specific-1.md`.
- Run builders in parallel only when their files do not overlap. Resolve builder/reviewer models at runtime (`omp models find`, `ocx models live`); active project agents in `.omp/agents/` are `bunker-fast-builder`, `velo-ds-builder`, `bunker-fast-scout`, `velo-bf-reviewer`.
- Scoped gates for fix rounds: `bash ~/yhzion/velo-campaign-629/gate.sh <wt> classes <Class>…`; Zig: `bash ~/yhzion/velo-campaign-629/gate.sh <wt> zig`. `gate.sh` hard-codes `~/yhzion/velo-campaign-629` and exports `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64`.
- `ship.sh` runs bring-main, CI wait, and ff-merge; use a timeout of 300 s or more. Worktree cleanup for anything `ship.sh` did not remove goes through `velo-wt-merged-residue-cleanup`.

## Measured traps

- `open-issues/bin/reviews-section.sh` requires the PR body to already carry a `## Reviews` heading (`s.index("\n## Reviews")`); add it before ship or ship stops with a ValueError.
- bring-main conflicts after main moves: resolve CHANGELOG as a union (each leaf's line under one subsection, newest first) and scalar fixtures (`serverHostId`, `balanceNoticeId`, `test_model.zig`) as a union in the writer's order; resolve by script, run the affected classes and the Zig suite, push the merge, then ship again. `bring-main.sh` reports `main is in $b already: head …` when main is already an ancestor.
- `gate.sh <wt> classes` needs the class names; its XML summary prints `GATE kotlin classes: exit=… tests=… failures=… errors=… skipped=…`. Trust the XML counts, not just exit 0.
- CI `zig-test` red on an unrelated `test_pane` render-thread timing test: rerun the job once; if green and the same test passes 3× locally, attribute a shared-runner flake — do not weaken the test.
- Fix-round reviews: the reviewer checks the mutation logs' restore lines; missing `r2-zig-mutations.log` summaries are a suspect-class note, not a blocker. The generic mutation harness is `velo-android-kotlin-mutation-proofs`.
- HISTORICAL (2026-12-10 rally): version codes were `3000122`/`3000123`/`3000124` and updates classes counted 22 tests. Current versionCode is `3000035 + run number` (`.github/scripts/release-version.sh`) and `VERSION` moves on. Full history lives in `LEDGER-followups.md`.

## Release hand-off

Do not repeat the release procedure here. Follow `velo-android-direct-stable-release` for a stable release (or `velo-android-edge-release-publish` for an edge channel); the contract is `docs/releasing.md`. Note for the emulator smoke owned there: the saved remote port in `shared_prefs/velo.xml` changes per run (measured v2.37.0 = `8680`, v2.40.0 = `18300`); read it from prefs and run `adb -s emulator-5554 reverse tcp:<measured-port> tcp:47301` — never hard-code `8680`.
