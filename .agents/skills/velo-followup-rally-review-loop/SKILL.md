---
name: velo-followup-rally-review-loop
description: "Drive yhzion/velo-android follow-up issues as a parallel rally over the campaign tooling: worktrees, runtime-resolved builders, scoped gates in parallel with workpool reviews, fix rounds, ship.sh fast-forward merges, CI flake attribution, and a pointer to the stable-release owner."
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

Use when one or more yhzion/velo-android follow-up issues must go from brief to merged and closed in one session. The shared campaign setup, one-leaf loop, review dispatch, and ship contract live in `velo-epic-rally-campaign-infra`; read that skill first and apply it here. Release hand-off is owned by `velo-android-direct-stable-release` (stable) and `velo-android-edge-release-publish` (edge), with `docs/releasing.md` as the release contract.

## Setup

1. Worktrees from `origin/main` per leaf (split by file ownership): `git worktree add ~/yhzion/velo-wt/<n>-<slug> -b <type>/<n>-<slug> origin/main`.
2. Ledger: `~/yhzion/velo-campaign-629/LEDGER-followups.md`. All gate, ship, brief, and review paths are hard-coded to `~/yhzion/velo-campaign-629`; reuse them rather than copying the infrastructure.
3. Each leaf: brief `reviews/<n>/ask-build-1.md` where the controller decides every open design point; builders read `open-issues/HANDBOOK.md` and end with PR + `1-pr.md`, `1.diff`, `specific-1.md`.

## Lanes

- Run builders in parallel when their files do not overlap. Resolve builder and reviewer models at runtime (`omp models find`, `ocx models live`): frontier models are slower but more autonomous; cheap on-prem models are faster for fix rounds. Active project agents in `.omp/agents/`: `bunker-fast-builder`, `velo-ds-builder`, `bunker-fast-scout`, `velo-bf-reviewer`.
- **Review ‖ gate**: start the review workpool item the moment the head is pushed and run the gate at the same time (see `reviews/REVIEW-WORKPOOL.md` and `velo-epic-rally-campaign-infra`). There is no queue file, flock, or `review-queue.sh` in current use; the legacy scripts under `reviews/bin/legacy-2026-12-13/` are reference only. The controller chooses the reviewer kind (`bunker-fast-scout` default).
- Scoped gates for fix rounds: `bash ~/yhzion/velo-campaign-629/gate.sh <wt> classes <Class>…`; Zig: `bash ~/yhzion/velo-campaign-629/gate.sh <wt> zig`. `gate.sh` hard-codes `~/yhzion/velo-campaign-629` and exports `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64`.
- Fix rounds: `reviews/<n>/ask-fix-r2.md` etc. quoting the review verbatim; after each round a fresh review item on the new head (rounds 1, 2, 3, ...).
- Ship: `bash ~/yhzion/velo-campaign-629/open-issues/bin/ship.sh <pr> <wt> <branch> <issue> <reviews-lines.md> <close.md> [<epic>:<epic.md>]` — writes the `## Reviews` section, merges main, waits for CI, fast-forwards, closes the issue, and removes the worktree and branch. Use a timeout of 300 s or more (`ship.sh` runs bring-main, CI wait, and ff-merge).
- Worktree cleanup for anything `ship.sh` did not remove: `velo-wt-merged-residue-cleanup`.

## Measured traps

- `open-issues/bin/reviews-section.sh` requires the PR body to already carry a `## Reviews` heading (`s.index("\n## Reviews")`); add it before ship or ship stops with a ValueError.
- bring-main conflicts after main moves: resolve CHANGELOG as a union (each leaf's line under one subsection, newest first) and scalar fixtures (`serverHostId`, `balanceNoticeId`, `test_model.zig`) as a union in the writer's order; resolve by script, run the affected classes and the Zig suite, push the merge, then ship again. `bring-main.sh` reports `main is in $b already: head …` when main is already an ancestor.
- `gate.sh <wt> classes` needs the class names; its XML summary prints `GATE kotlin classes: exit=… tests=… failures=… errors=… skipped=…`. Trust the XML counts, not just exit 0.
- CI `zig-test` red on an unrelated `test_pane` render-thread timing test: rerun the job once; if green and the same test passes 3× locally, attribute a shared-runner flake — do not weaken the test.
- Fix-round reviews: the reviewer checks the mutation logs' restore lines; missing `r2-zig-mutations.log` summaries are a suspect-class note, not a blocker. The generic mutation harness is `velo-android-kotlin-mutation-proofs`.
- HISTORICAL (2026-12-10 rally): version codes were `3000122`/`3000123`/`3000124` and updates classes counted 22 tests. Current versionCode is `3000035 + run number` (`.github/scripts/release-version.sh`) and `VERSION` moves on. Full history lives in `LEDGER-followups.md`.

## Release hand-off

Do not repeat the release procedure here. Follow `velo-android-direct-stable-release` for a stable release (or `velo-android-edge-release-publish` for an edge channel); the contract is `docs/releasing.md`. Note for the emulator smoke owned there: the saved remote port in `shared_prefs/velo.xml` changes per run (measured v2.37.0 = `8680`, v2.40.0 = `18300`); read it from prefs and run `adb -s emulator-5554 reverse tcp:<measured-port> tcp:47301` — never hard-code `8680`.
