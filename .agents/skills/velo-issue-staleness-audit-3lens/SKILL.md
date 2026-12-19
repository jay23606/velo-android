---
name: velo-issue-staleness-audit-3lens
description: "Shared open-issue audit protocol for yhzion/velo-android (origin/main baseline, scout contract, 3-lens adversarial review, controller re-verification, evidence-backed close) plus stale/KEEP decision policy, JDK 25 gradle canary, and rebase-conflict handling."
x-omp-provenance:
  generator: learn
  created: 2026-12-08T02:02:53.257Z
  updated: 2026-12-08T05:29:25.876Z
  sessions:
    - 01a2534f-b32d-73e9-b0f5-e3207844fd28
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# velo-android issue staleness audit and handling

This skill owns the shared issue-audit protocol: baseline on `origin/main`, scout contract, 3-lens adversarial pass, controller direct re-verification, and evidence-backed close. It also owns the stale/KEEP decision policy, decision artifacts, gradle canary runs, and rebase-conflict handling. For deterministic PR/branch mapping and the "already implemented" feature census, use `velo-open-issue-impl-census`, which applies this protocol.

## 1. Baseline

- Run `git fetch --all --prune -q`, then `git rev-parse origin/main`. Never trust the working tree; read only `git show`/`git grep origin/main`.
- Main can advance during the audit (including release commits). A verdict stands on unchanged code; re-measure when code changed. Report the final main sha.
- List issues with `gh issue list --state open`.

## 2. Scouts (one per issue)

- Fixed return: `VERDICT: CLOSE_DONE|CLOSE_STALE|SUPERSEDED|KEEP / EVIDENCE / FALSIFIER / ACTION`.
- Right before the verdict, re-query `gh issue view <n> --json comments,updatedAt` (a completion comment can land right after registration; measured with #772 on 2026-12-08 — HISTORICAL).
- Some scouts report the `--is-ancestor` return code backwards; re-check the rc directly yourself.

## 3. 3-lens adversarial pass

- A code facts: re-derive every citation from `origin/main`.
- B runtime effect: run the named tests or cross-check merged-PR searches.
- C cost/risk: owner-waiting misclassification, close risk, repository ownership, reopen conditions.
- The lenses judge the whole verdict; paste the original EVIDENCE/FALSIFIER strings into the verdict document.
- Controller direct re-verification: before the final table or close, re-check the key claims with `git grep`/`sed -n` from `origin/main`.

## 4. Verdict vocabulary and close

- Use `CLOSE_STALE` instead of `SUPERSEDED` when the replacement itself is CLOSED.
- An owner decision comment or an unmerged draft PR means KEEP. If only a stop condition is met (measurement only), do not silently close: leave it open as owner-decision-pending and state the reopen conditions in the comment.
- Close contract: baseline sha, GONE proof, residue, reopen conditions. Run `gh issue close <n> --comment …` with `--reason completed` for implemented/fixed or `--reason "not planned"` (with a space) for removed/intended behavior. `velo-open-issue-impl-census` applies the same contract.

## 5. Canary runs

- There is no `gradlew` in the repo. Run `ANDROID_HOME="$HOME/Android/Sdk" JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 gradle --no-daemon :app:testDebugUnitTest --tests '<FQCN>'`. JDK 25 is required: the host default `JAVA_HOME` is Java 17, and a worktree Gradle daemon on JDK 17 dies with `List.getFirst()` `NoSuchMethodError`; `gate.sh` exports `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64` too.
- Daemon reuse can skip the run (measured 0 tests): use `--no-daemon`, run per class, and `rm -rf app/build/test-results` first.
- Evidence is the `TEST-*.xml` tests/failures counts; `BUILD SUCCESSFUL` alone is not a pass. Capture rc as `cmd > log; echo $?`.
- A one-shot `processDebugManifest` failure is rerun once; `in-progress-results-generic.bin` means delete the results directory.

## 6. KEEP issue handling

- Decision-artifact issues awaiting the owner stay open with the decision handed to the owner:
  - HISTORICAL (2026-12-08 run; all examples now closed): #220-style workarounds reversed an existing owner decision ("wait until Compose fixes it") → open a draft PR with `Refs #N` and no closing keyword. #419-style unmeasured-gain improvements are owner decisions; if merged, name the owner decision, revert command, and `Refs` in the body. `Fixes #N` closes the issue, `Fixes part of #N` does not (verified after merge: the issue stayed OPEN). Any form of fixes/closes/resolves beside the number anywhere in the body closes at merge — see `open-issues/HANDBOOK.md` section 6.
  - #303-style true implementation leaves are implemented and merged by a lane.
- Lane common rules: own worktree, an active pinned builder agent (`.omp/agents/bunker-fast-builder.md` or `.omp/agents/velo-ds-builder.md`; the archived `velo-max-implementer` under `~/.omp/agent/agents-archive-20261213/` is NOT active), designated gates, and after the builder commits the controller re-verifies the gate, flushes, and opens the PR.

## 7. Rebase conflict handling

- CHANGELOG: keep both sides, newest first.
- `RuleWrapperOrderTest`: update the `OBJECTS` constant from the real failure message (current value `OBJECTS = 22` at `:420`; call/swap/override expectations are derived dynamically in test methods, not stored as CALLS/SWAPS/OVERRIDES constants). Re-run the test; also re-run the Zig tests and `NativeSignaturesTest`.
- Merged lanes: remove the worktree and local/remote branch (see `velo-wt-merged-residue-cleanup`); keep draft PR branches.
