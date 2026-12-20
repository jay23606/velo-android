---
name: velo-issue-staleness-audit-3lens
description: "Audit open issues in yhzion/velo-android: which are already implemented (implementation census), and which are obsolete, superseded or worth keeping (disposition)? Verify against origin/main with three review lenses. Report by default; close only on explicit request."
x-omp-provenance:
  generator: learn
  created: 2026-12-08T02:02:53.257Z
  updated: 2026-12-08T05:29:25.876Z
  sessions:
    - 01a2534f-b32d-73e9-b0f5-e3207844fd28
  projects:
    - ~/yhzion/velo-android
---

# Velo open-issue audit

Choose the question before gathering evidence:

- **Implementation census** (“Which open issues are already implemented?”): report what works on `origin/main` separately from work on branches or in PRs. Stop at the table.
- **Disposition** (“Is this obsolete?” or “Can we close this?”): recommend a verdict. If completion is the premise, run the census first. A recommendation is not permission to act.

Both modes are read-only by default. Do not comment, relabel, close, implement, access a device or clean up just because the audit found work. For a campaign status report alone, use `zcode-velo-epic-status-audit`.

## Baseline

Run `git fetch -q origin` and pin `base=$(git rev-parse origin/main)`. Read tracked code with `git show "$base":path` and `git grep -n -e PATTERN "$base"`, not the shared checkout. List open issues with `gh issue list --state open --limit 200`. For this and PR lists, raise the limit or paginate if truncated. Read each issue's current body, Done-when criteria and comments.

## Implementation census

**Map work before dispatching scouts.** Use `gh pr list --state all --limit 200 --json number,headRefName,state,isDraft,mergedAt,body`, `git branch -a` and `git ls-remote --heads origin`. Match the whole issue number in `<type>/NNN-slug` (`feat`, `fix`, `chore`, `release`); check bodies and diffs for other names or references. Distinguish draft, open/unmerged, closed/unmerged, merged, remote-only and local-only work. A branch name, checked box or merged PR alone proves nothing about current behavior.

For each local branch, pin `tip=$(git rev-parse "refs/heads/$branch")` and apply the four checks from `merged-branch-worktree-census`:

1. `git merge-base --is-ancestor "$tip" "$base"` (0 = yes, 1 = no; other errors are not verdicts).
2. Check `git rev-list --count "$base..$tip"` and `git cherry "$base" "$tip"`. Commits ahead with no `+` patches suggest the changes landed under different SHAs.
3. Look for `git rev-parse "$tip^{tree}"` among the trees in `git log --format='%T' "$base"` to catch squash merges.
4. Check the current difference with `git diff --shortstat "$base" "$tip"`.

Recheck moving tips and dirty worktrees before classifying. After **Shared verification**, report one row per issue: PR/branch state, **implemented / partially implemented / not implemented / unresolved / needs device verification** on the pinned base, supporting `file:symbol` and remaining criteria. Never count a local-only fix as implemented on main.

## Disposition

- `KEEP` overrides a proposed close for an outstanding owner decision, an unmerged draft, a measurement-only stopping point, missing evidence or a gap not covered elsewhere. State what would resolve the hold. Age and labels are not proof.
- `CLOSE_DONE` requires every acceptance criterion to hold on main now.
- `SUPERSEDED` names the open issue that covers the remaining scope. If that replacement is closed, consider `CLOSE_STALE` instead only after proving the old premise no longer applies.
- `CLOSE_STALE` requires evidence that the target behavior or premise is gone, not just a missing keyword.

## Shared verification

1. Assign remaining questions to read-only scouts, one verdict per issue. For a census, group 4–8 issues by area in a scout workpool. Supply the pinned tree or excerpts and `issue://N` if shell access is blocked. Check the latest comments before returning `VERDICT / EVIDENCE / FALSIFIER / ACTION` in the selected mode's vocabulary. Preserve the original evidence and falsifier.
2. **Code facts:** re-derive citations, especially strong negative claims. Search `git log --all --grep=…`, PR bodies in all states and aliases such as bell → OSC 777/9 or end-pull → overscroll/rearm. Check word boundaries and context, not substrings or digits inside SHAs.
3. **Runtime effect:** check positives against every criterion and spot-check the PR diff for partial or reverted work. Cross-check merged PRs or use the canary below when tests are in scope. Mark missing device proof rather than guessing.
4. **Cost and risk:** check repository ownership, pending decisions, consequences of closure and conditions for reopening.
5. **Controller:** before reporting or acting, recheck decisive code and ancestry yourself. Refresh `origin/main` and `gh issue view <n> --json state,body,comments,updatedAt`. If the base, issue or PR changed, re-evaluate affected claims at the new snapshot. Report the final SHA. Keep implementation status and disposition in separate columns if both were requested.

## Authorized closure only

Never close a `KEEP` issue. For an explicitly authorized close, confirm the issue is still open and the verified disposition still holds. Include the baseline SHA, proof of completion or absence (GONE), residue, any replacement and reopen conditions in the comment.

Use `gh issue close <n> --comment "…" --reason completed` for implemented fixes or `--reason "not planned"` for removed, intended or superseded behavior. Verify the resulting state. A merge without a closing reference may leave the issue open; it does not grant permission to close it.

## Canary runs

- There is no `gradlew` in the repo. Run `ANDROID_HOME="$HOME/Android/Sdk" JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 gradle --no-daemon :app:testDebugUnitTest --tests '<FQCN>'`. JDK 25 is required: the host default `JAVA_HOME` is Java 17, and a worktree Gradle daemon on JDK 17 dies with `List.getFirst()` `NoSuchMethodError`; `gate.sh` exports `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64` too.
- Run one class at a time in an isolated worktree at the pinned SHA. Preserve earlier XML and clear only that worktree's `app/build/test-results/testDebugUnitTest` before a fresh run. Never race another Gradle job.
- Record the command's exit code and fresh `TEST-*.xml` counts: require a non-skipped test, no failures or errors and a successful exit. `BUILD SUCCESSFUL` alone is not evidence.
- Retry a transient `processDebugManifest` failure once. For `in-progress-results-generic.bin`, rule out an active writer before clearing stale results.

## Separately requested implementation

- Keep owner decisions open. For a requested decision draft, use `Refs #N` without a closing keyword anywhere in the body. Document the decision and revert command for a proposed workaround. Campaign PRs that must leave an issue open use `Part of #N.` per `open-issues/HANDBOOK.md`.
- For an implementation leaf, use an isolated worktree, a currently available pinned builder and the designated gates. The controller verifies the committed head. Use `velo-android-local-gates-and-pr` for a single PR or `velo-epic-rally-campaign-infra` for a campaign.

### Conflict handling and cleanup

- CHANGELOG: keep both sides, newest first.
- `RuleWrapperOrderTest`: check the real failure before updating `OBJECTS`; call, swap and override expectations are derived dynamically. Re-run the test, the Zig tests and `NativeSignaturesTest`.
- For authorized cleanup after merge, use `velo-wt-merged-residue-cleanup`. Recheck tips, ancestry, holders (`/proc/*/cwd`) and uncommitted work immediately beforehand. Preserve active or dirty worktrees and open PR branches, including drafts.
