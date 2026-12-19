---
name: velo-epic-rally-campaign-infra
description: "Run several leaves of a new yhzion/velo-android epic as an in-session controller over the ~/yhzion/velo-campaign-629 campaign infrastructure (HANDBOOK, worktrees, gate.sh, workpool review dispatch, mk-after-pass.py, ship.sh) from build through gate and review to ship."
x-omp-provenance:
  generator: learn
  created: 2026-12-10T05:39:19.151Z
  updated: 2026-12-10T05:39:19.151Z
  sessions:
    - 01a25db7-56f2-77b9-a27d-b9f557402712
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# velo-android epic rally (campaign infrastructure, in-session controller)

Infrastructure: `~/yhzion/velo-campaign-629`. Builders follow `open-issues/HANDBOOK.md`; the controller runs gates, dispatches reviews, merges, and closes issues. Ledger per epic: `LEDGER-<epic>.md` in the campaign root. This skill owns the shared campaign loop; `velo-followup-rally-review-loop` keeps follow-up-rally specifics and measured traps.

## Preparation

1. Read `open-issues/HANDBOOK.md` and `reviews/REVIEW-WORKPOOL.md`. There is no review queue file: since 2026-12-13 (#954) one review is one workpool item. Legacy queue/runner scripts exist only under `reviews/bin/legacy-2026-12-13/` for reference and must not be used.
2. Create a worktree per leaf: `git worktree add ~/yhzion/velo-wt/<n>-<slug> -b fix/<n>-<slug> origin/main` (the branch type follows the HANDBOOK; `feat/`, `fix/`, `chore/`, and `release/` are all in use).
3. Copy the shared checkout's Zig caches into each new worktree: `cp -a native/.zig-cache native/zig-pkg <wt>/native/`. This cuts the first Zig build from many minutes to seconds. Measured 2026-12: `native/.zig-cache` ~6.4G and `native/zig-pkg` ~165M (about 6.6G total); sizes drift, copy the paths.
4. Pick builder agents from the active project catalog at use time (global AGENTS.md rule) and pin them in `.omp/agents/<name>.md` frontmatter. Active project agents: `bunker-fast-builder`, `bunker-fast-scout`, `velo-bf-reviewer`, `velo-ds-builder`; global: `visual-qc-reviewer`. Archived agents under `~/.omp/agent/agents-archive-20261213/` are NOT active.
5. Write the brief as `reviews/<n>/ask-build-1.md`; template: `reviews/804/ask-build-1.md` — read the HANDBOOK first, the issue is the contract, decisions, tests, worktree, "controller runs gates, review and ship", and the ending JSON.
6. Verify the model pin after dispatch in the session log: in `<parent session directory>/<label>.jsonl`, check assistant `.message.model` and `model_change`'s `resolvedModelIsFallback`.

## Loop for one leaf

1. Handover check: `git status --short` empty; HEAD = remote = PR head; author and committer noreply; PR body first line `Fixes #n.` (or `Part of #n.` when the issue must stay open per the HANDBOOK), with no other closing keyword (`grep -oiE '(fix|clos|resolv)(es|ed|ing)?\s*#[0-9]+'`); `1.diff` line count equals the real diff.
2. Conflict prediction: `git merge-tree --write-tree --name-only <a> <b>` for every pair of PR heads. If only `CHANGELOG.md` overlaps, `bring-main.sh` resolves it itself. If code overlaps, ship one side first, merge main into the other, and gate/review it once on the new head.
3. Gates: `bash ~/yhzion/velo-campaign-629/gate.sh <wt> all` asynchronously. Kotlin gates share three file-lock slots (`gate-0.lock`..`gate-2.lock`) and take several minutes; `gate.sh` exports `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64`.
4. Review (one workpool item at a time; start it as soon as the head is pushed, in parallel with the gates — both read the same head and neither writes):
   - Build the prompt: `bash ~/yhzion/velo-campaign-629/reviews/bin/mk-prompt.sh "$R" <round> "$R/specific-<round>.md"` writes `<round>-review-prompt.md` (specific part + `reviews/bin/rules.md`).
   - Dispatch in eval as a workpool item: `agent(prompt, agent="bunker-fast-scout", label=f"velo-review-{n}")`, where `prompt` tells the reviewer to read `<R>/<round>-review-prompt.md` and return the review as its final message; copy the exact dispatch text from `reviews/REVIEW-WORKPOOL.md`. Reviewer kind is the controller's choice (`bunker-fast-scout` default since 2026-12-10, ~3-4 min).
   - On completion: write the final message unchanged to `<R>/<round>-review.out`; write `<R>/<round>-review.meta` with reviewer kind, target head sha, round, started, finished (from the reviewer item's `<label>.jsonl`), verdict, and P counts. The out file's last line must be exactly `판정: 통과` or `판정: 수정 필요`. Any other ending (e.g. a quota or login notice) is `verdict: none`: keep the out file as evidence, rename it `<round>-review.out.attempt<N>`, and re-dispatch with the fallback kind or after quota reset. Never file a verdict-less review as a round, and never scrape a pane, log, or queue file.
5. Changes requested: write `reviews/<n>/ask-fix-r<r>.md` (template: `reviews/804/ask-fix-r2.md`) quoting the review verbatim; wake an idle builder with `write agent://<builder>`. Each fix round gets a fresh review item on the new head (rounds 1, 2, 3, ...).
6. Passed: `python3 open-issues/rex-catchup/mk-after-pass.py <n> <pr> <round> <epic> "<gate sentence>"` writes `reviews/<n>/ask-after-pass.md`; run the documentation agent; read `body-final.md`, `reviews-lines.md`, `close.md`, and `epic.md` directly before shipping.
7. Ship: `bash open-issues/bin/ship.sh <pr> <wt> <branch> <n> <R>/reviews-lines.md <R>/close.md <epic>:<R>/epic.md`. It writes the PR `## Reviews` section, merges main, waits for CI, fast-forwards into main, closes the issue, comments on the epic, and removes the worktree and branch. Do not use `open-issues/rex-catchup/bin/wf_ship.py` for another epic: it hard-codes `EPIC = 785` (`wf_ship.py:18`).
8. Register P3 items that are real work (device measurements, known holes) as follow-up issues and note their numbers in the docs.

## Traps (HISTORICAL unless stated otherwise; measured 2026-12-10)

- HISTORICAL: running seven zai/glm-5.4 builders plus fix rounds in parallel hit the 5-hour quota (429 code 1308) in about 1h50m; the reset time is in the error message. Split builders across models or run documentation work on another model.
- Ledger times come from `TZ=Asia/Seoul date` or artifact meta; estimates drifted by up to 70 minutes.
- Preserve a red gate's XML under a separate name before re-running; a later `cp`+`mv` overwrote it once.
- A real-time wait test that fails at about 7s (`waitUntil` 5s) twice in the full gate but passes alone is a test defect. Host overload appears as 190-300s stalls. Have the builder bind the test to a test clock rather than extending deadlines.
- HISTORICAL: in the 2026-12-10 Python eval harness, `workpool.push` and `agent().wait()` were synchronous; awaiting them registered the item and then raised, double-dispatching.
- Gradle test workers left behind by a gate job are normal; do not kill them.
