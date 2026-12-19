---
name: zcode-velo-epic-status-audit
description: "Read-only audit of ZCode (GLM) DWF agent epic status in yhzion/velo-android: cross-checks GitHub sub-issues and PRs, ZCode DB runs and model usage, review artifacts, worktrees, release chain and main CI in parallel lanes and writes a Korean report. The 2026-12-09 epic snapshot is historical."
x-omp-provenance:
  generator: learn
  created: 2026-12-09T00:17:52.881Z
  updated: 2026-12-09T00:17:52.881Z
  sessions:
    - 01a2580d-31dc-70e0-afcb-d9de7c2cc7ba
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# ZCode velo-android epic status audit (read-only)

## When

- Use when the user asks to analyze the current status of epics that the ZCode/GLM agent is or was handling.
- Do not edit code, issues, or PRs. Attach the executed command and output evidence to every verdict.
- Parallel subagents: at most 10. This session stays the coordinator.
- The fixed coordinates below are a reusable map; the original 2026-12-09 epic snapshot is historical (see the end of this file). Always re-read live GitHub and ZCode state before reporting.

## Fixed coordinates

- Repository: `/home/feel_so_good/yhzion/velo-android` (GitHub `yhzion/velo-android`).
- Campaign: `/home/feel_so_good/yhzion/velo-campaign-629` — `LEDGER.md`, `reviews/<n>/`, `open-issues/rex-catchup/bin/{wf_gate,wf_review,wf_ship}.py`, `open-issues/bin/{ship,cleanup-wt}.sh`.
- Review layout: since 2026-12-13, one review is one workpool item (`reviews/REVIEW-WORKPOOL.md`), with prompts built by `reviews/bin/mk-prompt.sh` plus `reviews/bin/rules.md`. There is no queue file, flock, or pgrep mutex; old queue scripts are only under `reviews/bin/legacy-2026-12-13/`. Do not report queue occupancy as a live mechanism.
- Worktrees: `/home/feel_so_good/yhzion/velo-wt/<n>-<slug>`.
- ZCode DB: `/home/feel_so_good/.zcode/cli/db/db.sqlite` — `dwf_run` (status, caps_max_concurrency, spent_tokens), `dwf_event`, `dwf_node`, `model_usage` (status, error_type, tokens, started_at ms), `session`. Logs: `~/.zcode/cli/log/zcode-YYYY-MM-DD.jsonl`. Rollouts: `~/.zcode/cli/rollout/`.
- Workflow scripts: `<repo>/.zcode/workflow-runs/dwfrun-<id>.mjs` — `payload` contains LEAVES, batch, and concurrency constants.

## Lanes (10, dispatch together, all read-only)

1. Epic sub-issues: `gh api repos/yhzion/velo-android/issues/<epic>/sub_issues`; per-leaf state/closedAt, PR/mergeCommit; compare body and comment claims against actual state.
2. PR fleet: head, CI, mergeable, and reviews of open/recently merged PRs; determine actual conflicting files with `git merge-tree`.
3. Workflow runs: latest `dwf_run` status/phase/tokens, active actor sessions (titles), recent `dwf_event`, `model_usage` 30-minute buckets.
4. Reviews: `reviews/<n>/*-review.out|meta`, verdict P0–P3, fix commits per round. The verdict contract is literal `판정: 통과` or `판정: 수정 필요` from `reviews/bin/rules.md`; dispatch follows `reviews/REVIEW-WORKPOOL.md`.
5. Worktrees: `git worktree list`, each worktree's HEAD vs PR head, dirty state, unpushed commits, last activity.
6. Other epics in scope: sub-issue dependencies and blocking/waiting reasons via the GitHub API for whatever epics the user names.
7. Issue campaign: staged work, PR rounds, remaining P1/P2, and CodeRabbit findings for the campaign epic in scope.
8. Releases: `gh api repos/yhzion/velo-android/git/matching-refs/tags`, `gh release list`, release runs, versionCode, batch inclusion, gaps. Release owners: `velo-android-direct-stable-release` (stable), `velo-android-edge-release-publish` (edge), `docs/releasing.md` (contract).
9. Models and quotas: per-provider/model requests and errors, 1302/1308/429 timeline, model switch history, concurrency.
10. main/CI and comments: `origin/main` HEAD (not local `main`), push CI, verification gaps from non-fast-forward merges, duplicate or reversed epic comments.

## Measured pitfalls

- The local shared checkout `main` can lag `origin/main`. Fetch first and judge conflicts/progress against `origin/main`.
- `gh pr view` mergeable flips right after a push; re-read head and mergeable right before the final report.
- The GitHub API has no conflicted-file list. Use `git merge-tree $(git merge-base origin/main <head>) origin/main <head>` and its `+<<<<<<<` markers (works on git 2.53.0; the 3-argument form is the deprecated `--trivial-merge` form).
- A single CHANGELOG anchor conflict is a serial-merge structure issue, not an individual defect.
- A PR body `## Reviews` section is filled at merge; blank before merge is normal. Distinguish it from review files.
- Gates passing does not mean a review ran: reviews are dispatched as workpool items one at a time (`REVIEW-WORKPOOL.md`).
- The workflow board (`dwf_node` report) snapshot can be stale; cross-check against GitHub state.
- Uncommitted native changes in the shared checkout may be a peer's work. Do not build or merge in that tree.
- Use `sqlite3 -readonly` only. No `gh` write commands.

## Final report format (Korean)

- 2–3 sentence conclusion -> epic table (scope/progress/remaining) -> current running/waiting table -> bottleneck/risk table -> next-decision bullets.
- Attach the last-measured timestamp to every number. Mark estimates as `[INFERENCE]`.
- End by naming one decision.

## HISTORICAL snapshot (2026-12-09, re-verified 2026-12-19)

The original audit covered epics #785, #808, #303, #809, #810, and #220. All six were CLOSED on 2026-12-09 (#809 01:50Z, #303/#810/#220 11:05Z, #785 11:59Z, #808 12:55Z). ZCode `dwf_run` last updated 2026-12-09 (`cancelled` 9, `completed` 1), and campaign `LEDGER.md` was last modified 2026-12-09 22:48; the review queue was retired on 2026-12-13 in favor of workpool dispatch. Do not present these epics or ZCode activity as currently running.
