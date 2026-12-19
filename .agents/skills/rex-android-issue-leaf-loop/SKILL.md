---
name: rex-android-issue-leaf-loop
description: "RETIRED redirect: the predecessor-repo issue-to-PR loop is replaced by velo-android-local-gates-and-pr, the Velo campaign skills, and the workpool review contract"
---

# Retired: predecessor-repo issue loop

This skill is retired. It described a single-issue workflow for the predecessor repository `~/yhzion/rex-android-client` (renamed `yhzion/rex-fan-vibed`); that checkout does not exist locally and both GitHub names return 404. Its references (`dev/emulator/*`, `dev/fold8-adb`, `e2e-local.py`, VoiceCheck, package `io.rexdesk.fold`, agent `astra-code-reviewer`, label `status:device-check`, old issue numbers, and `3,000,000 + run` version codes) do not apply to the current repository.

Current repository: `~/yhzion/velo-android` (public `yhzion/velo-android`), package `io.github.yhzion.velo`, app label `Velo`, `VERSION` 2.49.2.

## Current owners

- Issue intake, worktrees, local unit and Zig gates, changelog gate, commits and pull-request conventions: `velo-android-local-gates-and-pr`.
- Wave/leaf campaign orchestration, controller dispatch, gates, reviews and shipping: `velo-followup-rally-review-loop` and `velo-epic-rally-campaign-infra`, following `~/yhzion/velo-campaign-629/open-issues/HANDBOOK.md`.
- Review dispatch (since 2026-12-13): the controller dispatches one review as one workpool item per `~/yhzion/velo-campaign-629/reviews/REVIEW-WORKPOOL.md`; `reviews/bin/mk-prompt.sh` and `reviews/bin/rules.md` build the prompt. The review's last line must be exactly `판정: 통과` or `판정: 수정 필요`. Default reviewer kind: `bunker-fast-scout`; pinned PR-round reviewer: `velo-bf-reviewer`. Active project agents live in `.omp/agents/` (`bunker-fast-builder`, `bunker-fast-scout`, `velo-bf-reviewer`, `velo-ds-builder`); global `visual-qc-reviewer` lives in `~/.omp/agent/agents/visual-qc-reviewer.md`. `astra-code-reviewer` is archived under `~/.omp/agent/agents-archive-20261213/` and is not active.
- Parallel small-fix waves: `velo-android-parallel-fix-wave-to-prs`.
- Mutation evidence for new or changed tests: `velo-android-kotlin-mutation-proofs`.
- Fold8 build/install/capture checks: `rex-fold8-android-live-verification`; notification, reply and watch checks: `rex-fold8-notification-reply-live-test`.
- Releases: `velo-android-direct-stable-release` (stable) and `velo-android-edge-release-publish` (edge/preview); release contract `docs/releasing.md`. The public versionCode sequence is `3,000,035 + GITHUB_RUN_NUMBER` (not `3,000,000 +`).

## Current repo facts

- Issue/workflow labels in `yhzion/velo-android`: `status:backlog`, `status:ready`, `status:in-progress`, `status:blocked`, `status:done`, plus `leaf`, `epic`, `wave`, `skip-changelog`, `accessibility`, `security`. There is no `status:device-check` label.
- `TerminalEditor` is JVM-testable under Robolectric: `app/src/test/java/io/github/yhzion/velo/ui/TerminalEditorStreamTest.kt` and `TerminalCompositionTest.kt` run in the JVM unit tests.
- `dev/` holds only `public-secrets-howto.md` and `release-runtime.init.gradle`; there is no `dev/emulator`, `dev/fold8-adb`, or `dev/fold8-*.sh`.
