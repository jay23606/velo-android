---
name: velo-epic-rally-campaign-infra
description: "Plan or run a Velo Android epic or follow-up rally, or show the velotop status board. Select the ledger, assign leaves, verify gates and dispatch independent reviews. Stop at the requested stage; shipping requires explicit authorization."
x-omp-provenance:
  generator: learn
  created: 2026-12-10T05:39:19.151Z
  updated: 2026-12-10T05:39:19.151Z
  sessions:
    - 01a25db7-56f2-77b9-a27d-b9f557402712
  projects:
    - ~/yhzion/velo-android
---

# Velo campaign controller

Use the existing campaign at `~/yhzion/velo-campaign-629`. Paths below are relative to that root unless noted. The helpers depend on this location; do not copy them into a worktree.

## Choose the mode and stopping point

| Request | Ledger | Parent reporting |
| --- | --- | --- |
| New epic with numbered leaves | `LEDGER-<epic>.md` | Use the confirmed epic number and its comment file. |
| Follow-up rally for one or more outstanding issues | `LEDGER-followups.md` | No epic by default. Never borrow a parent from an earlier rally. |

**Plan only:** return the ledger name, leaves, dependencies, file ownership, gates and stopping point. Do not write the ledger, create worktrees, dispatch agents, open PRs or ship. Clarify an ambiguous target or permission before acting.

**Execution:** identify the last authorized stage for each leaf. A local build stops before push. A PR-only request stops at handover. A review-only request ends with the verdict, not a fix dispatch. Write those limits into each brief. Only the controller can ship, and only with explicit permission covering the merge, issue closure, comments and cleanup. A passing review does not grant it. Device access and publication require separate requests.

For independent PRs outside a campaign use `velo-android-parallel-fix-wave-to-prs`. For a status report use `zcode-velo-epic-status-audit`. To show the dashboard, use only **Velotop status board** below. Independent review and builder fixes remain separate roles: `velo-campaign-leaf-readonly-review` and `velo-campaign-review-fix-round`.

## Prepare the leaves

1. Read `open-issues/HANDBOOK.md` and `reviews/REVIEW-WORKPOOL.md`. The issue is the contract. Decide design questions within scope; return owner decisions to the owner. Run builders in parallel only on disjoint files.
2. From the Velo checkout, fetch `origin/main` and create one worktree per leaf, e.g. `git worktree add -b fix/<n>-<slug> ~/yhzion/velo-wt/<n>-<slug> origin/main`. Choose the branch type per the handbook. To warm Zig, copy existing caches with `cp -a native/.zig-cache native/zig-pkg <wt>/native/` if space permits.
3. Choose pinned builders and reviewers from the active agent catalog, not archived agents. Resolve their models at runtime (`omp models find`, `ocx models live`). After dispatch check `.message.model` and `resolvedModelIsFallback` in the item's `<label>.jsonl`.
4. Set `R` to the absolute `reviews/<n>` directory. Write `ask-build-1.md` there using `reviews/804/ask-build-1.md` as a template. Include the handbook, decisions, worktree, file boundaries, tests, permitted actions, controller responsibilities and final JSON. Record actual times from artifact metadata or `TZ=Asia/Seoul date` in the selected ledger.

## Verify each PR head

1. **Handover:** require a clean worktree, local HEAD = remote branch = PR head, and noreply author and committer. Check `1-pr.md`, `1.diff` against the actual diff at its recorded base, and `specific-1.md`. The body starts `Fixes #n.` for a complete fix or `Part of #n.` for an issue that must stay open. Reject unexpected closing keywords anywhere in the body. Require `## Reviews` as the final heading: `open-issues/bin/reviews-section.sh` replaces everything from that heading onward.
2. **Overlap:** run `git merge-tree --write-tree --name-only <a> <b>` for each pair of heads. Serialize conflicting leaves. When main moves, `open-issues/bin/bring-main.sh` can merge and push main into the branch, resolving a changelog-only conflict. Check both entries remain under Unreleased, newest first. For code conflicts, preserve both changes in writer order (e.g. `serverHostId` and `balanceNoticeId` in `test_model.zig`), run affected classes and Zig, then push the resolution. Rebuild the review inputs and repeat gates and review on a changed head.
3. **Gates:** run `bash gate.sh <wt> all` on the pushed head in parallel with review. The helper sets JDK 25 and shares three Kotlin lock slots. For scoped fix rounds use `bash gate.sh <wt> classes <Class> [<Class> ...]` with actual class names and `bash gate.sh <wt> zig` for Zig. Record scope, exit status and XML counts (`tests > skipped`, zero failures and errors). Keep the failing XML before any rerun. Distinguish a cached Zig build summary from a fresh test count.
4. **Review:** build the prompt with `bash reviews/bin/mk-prompt.sh "$R" <round> "$R/specific-<round>.md"` (includes `reviews/bin/rules.md`). Dispatch one independent, read-only workpool item at a time with the exact brief in `reviews/REVIEW-WORKPOOL.md`. Never use the legacy queue. The reviewer checks mutation failures and restore lines; use `velo-android-kotlin-mutation-proofs` for the Kotlin harness. A missing Zig summary alone is not proof of a missing restore.
5. Save the item's final message unchanged as `<round>-review.out` in `R`. Record reviewer kind, head SHA, round, start/end times, verdict and priority counts in `<round>-review.meta`. The last line must be exactly `판정: 통과` or `판정: 수정 필요`. Otherwise record `verdict: none`, preserve any output as `<round>-review.out.attempt<N>` and redispatch the same round per the contract. Never infer a verdict from a pane or log.
6. **Changes requested:** if fixes are in scope, quote the review verbatim in `ask-fix-r<r>.md` (template `reviews/804/ask-fix-r2.md`) and send it to the builder. Wait for a clean handover and start a fresh round on the new head. After a pass, stop here unless shipping is authorized.

## Authorized shipping and recovery

1. Confirm gates and review passed for the same current PR head. Stop for a draft, `Part of` PR or any issue that must stay open: the standard documentation brief assumes `Fixes` and `ship.sh` closes the named issue.
2. Run `python3 open-issues/rex-catchup/mk-after-pass.py <n> <pr> <round> <epic-or-dash> "<gate sentence>"`. Use `-` without a parent. Check `ask-after-pass.md` before dispatch: the documentation agent edits the live PR body. Inspect `body-final.md`, `reviews-lines.md`, `close.md` and, only for a parent, `epic.md`. Check the live body and closing references again.
3. Recheck the base, head, clean worktree and permissions. If the head changed, repeat gates and review. `ship.sh` can incorporate a newer main without pausing for review. Use the combined helper only if that behavior is authorized. For an exact-SHA approval, stop before the helper and hand off the reviewed SHA and evidence.
4. For authorized campaign shipping, `bash open-issues/bin/ship.sh <pr> <wt> <branch> <n> "$R/reviews-lines.md" "$R/close.md"` writes Reviews, brings in main, waits for CI, fast-forwards main, closes the issue and cleans up. Append `"<epic>:$R/epic.md"` only for an authorized parent comment. Allow at least 300 seconds. Never reuse `open-issues/rex-catchup/bin/wf_ship.py` for other epics; it hard-codes epic 785.
5. On drift, conflict, timeout or partial failure, fetch and compare main, branch and PR heads before retrying. Verify what landed, CI, issue state, comments and cleanup even after `DONE`. Never repeat a completed merge or comment. For remaining authorized cleanup use `velo-wt-merged-residue-cleanup`.
6. Record real P3 gaps such as pending measurements in the ledger. File follow-up issues and record their numbers only if requested.

## Release handoff

Shipping a leaf is not a release. For an explicitly requested Edge release, promotion or direct stable release, use `velo-android-release` and `docs/releasing.md`. Its **Emulator smoke** section owns saved-port discovery and ADB reversal; never reuse a historical port.

## Velotop status board

Open a board only on request. This does not start a campaign, change a ledger or authorize shipping. Choose the wrapper for the requested scope:

- All sessions: `~/yhzion/velo-android-status-all/run.sh` runs `~/yhzion/velo-board/board.py --all`.
- One epic: `~/yhzion/velo-android-status/run.sh` runs the same board with `--dir .` in its status directory.

Verify the wrapper and its status directory first. The board reads `status.env` (`LEDGER`, `RELEASE_RUN`, `RELEASE_TAG`, `REX_SESSION`, `AGENT_PREFIX`), `steps.json` or `stages.json` for steps, and `progress.md` or the ledger for the log. The pane widget needs a live `REX_SESSION`. Do not repoint another session's board.

Set `RUN` to the wrapper's absolute path. Confirm the intended Rex session and anchor block, then open a pane without taking focus:

```sh
rex split -s "$REX_SESSION" -b "$REX_BLOCK" --split=right --label velotop --focus=false --json -- bash "$RUN"
```

Record the returned block ID as `WATCH_BLOCK=<id>` in the board's `watch-block` file. `r` refreshes the board, `t` changes the timeline range and `q` quits the current process. Both wrappers restart it after three seconds.

## Campaign pitfalls

- HISTORICAL (2026-12-10): seven concurrent builders plus fix rounds hit a provider quota. Check the reported reset time and current model availability before redispatching.
- For a repeatable short `waitUntil` failure under load, investigate the test clock rather than extending deadlines. Distinguish it from a host stall.
- For an unrelated `test_pane` render-thread timing failure in CI `zig-test`, check one rerun and three local runs before attributing a shared-runner flake. Do not weaken the test.
- HISTORICAL: in the 2026-12-10 Python eval harness, `workpool.push` and `agent().wait()` were synchronous; awaiting them registered the item and then raised, double-dispatching.
- Gradle test workers left behind by a gate job are normal; do not kill them.
