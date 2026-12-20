---
name: velo-wt-merged-residue-cleanup
description: "Use when cleaning up merged or retired worktrees, branches and velo-wt residue in yhzion/velo-android after 3-lens adversarial verification. Covers holding open PR head branches, preserving closed-PR commits via refs/pull, uncommitted-change decisions, token exposure and reusable scripts."
x-omp-provenance:
  generator: manage_skill
  created: 2026-11-29T15:14:38.061Z
  updated: 2026-12-08T06:28:17.435Z
  sessions:
    - 01a227b1-81b2-7104-b33e-bbf31d6e28f8
    - 01a25450-2c26-71f0-aa16-cd09d23e915c
  projects:
    - ~/yhzion/velo-android
---

# Cleaning up velo-android worktrees, branches and velo-wt residue

## Scope

Use when asked to "clean up merged worktrees/branches (local and remote)", "measure whether it is safe to clean", or "clean up velo-wt" in `~/yhzion/velo-android`. Base is `origin/main`. Sessions in this repository usually delete their own worktree right after merging, so references are often already empty; what remains is under `~/yhzion/velo-wt/` (worktrees, briefs, evidence, probes, APKs). This skill owns Velo-specific cleanup traps; generic multi-repository policy lives in the global `merged-branch-worktree-census-cleanup` and `yhzion-worktree-stale-3lens-audit` skills.

## Registration and occupancy (read-only)

For each candidate path under `~/yhzion/velo-wt`, report its registration, current holders and signs of recent use. This check does not decide what to delete.

1. From the Velo repository, read `git worktree list --porcelain -z`. Match complete absolute paths from the NUL-delimited `worktree ` fields (including spaces). Record HEAD, branch or detached state and locks. Flag ancestors and descendants of registered paths too; an overlapping path is not loose residue.
2. Check `/proc/<pid>/cwd` targets and NUL-separated `/proc/<pid>/cmdline` arguments for the path or its children. Report PIDs, not command lines or secrets. Check active leases such as `.velvet-lock` and recent `.gradle/*/fileChanges/last-build.bin` activity. Do not remove locks.
3. Hold occupied, locked or ambiguous items. Repeat immediately before removal; stop on changed identity, new activity or incomplete evidence. Return to the caller. A request for inventory or a safety assessment ends with a report.

## Step 1 — Exhaustive reference census

1. Use **Registration and occupancy (read-only)**. For the full Git census, check `git branch -vv`, `git branch -r`, `git ls-remote --heads origin`, `git stash list`, `git rev-parse --git-common-dir` and `git worktree prune --dry-run -v`. Refresh refs before a merge decision; do not prune as part of inventory.
2. In each registered worktree run `git status --porcelain=v1 -b --untracked-files=all --ignored=matching`. Inspect ignored output directories for unique APKs, evidence bundles, canvases and nested repositories. Clean tracked files do not make these disposable.

## Step 2 — Per-item merge decision

- Do not rely on ancestry alone: `git merge-base --is-ancestor <ref> origin/main`.
- Use `git log --oneline origin/main..<ref>` for unmerged commits and `git show --stat <ref>` for changed files.
- Check added lines against main with `git grep -F -c -- '<line>' origin/main` and count ABSENT lines. A file existing on main is not enough if its content differs (`git diff --stat origin/main <ref> -- <path>`).
- Check PR state with `gh pr list --state all --head <branch>` and `gh pr view <n> --json state,mergedAt,isDraft`. CLOSED with `mergedAt:null` is a closed-unmerged PR.

## Step 3 — 3-lens adversarial verification

Dispatch three read-only lenses in parallel: (1) code facts — refute "unmerged" by comparing equivalent implementations and test-name sets on main; (2) runtime effects — uncommitted changes, artifacts, ref preservation; (3) cost/risk — occupancy, PR state, reusable files, stash. When verdicts split, the controller reads the key lines directly to re-verify.

## Step 4 — Deletion scope decision

| Item | Action |
|---|---|
| PR MERGED | Consider cleanup only after verifying the tip, evidence and occupancy. |
| PR CLOSED without merging | Preserve unless retirement is authorized and the exact commits are retained elsewhere. |
| PR OPEN or DRAFT | Keep the worktree and branch. |
| Dirty, occupied or unique evidence | Hold. Preserve the work and resolve ownership first. |
| Unregistered residue | Classify separately with `velo-wt-loose-residue-cleanup`. Git cleanup approval does not cover loose files. |

- Deleting an open PR's head branch prevents merging until it is restored, so the order is "PR merge -> cleanup".
- For authorized cleanup only, verify the exact tip against `git ls-remote origin 'refs/pull/<n>/head'` and the current branch refs. Do not assume the PR ref includes later local work. Recheck the registration and occupancy, PR state, HEAD and worktree contents just before acting.
- Remove only the confirmed clean, unused worktree with `git worktree remove <path>`. Do not force removal. Delete a branch only when no worktree or open PR needs it and its tip is unchanged. Use `git branch -d <branch>` for a merged local branch and `git push origin --delete <branch>` for an authorized remote deletion. Hold unexpected refusals for review. Stashes need separate consideration.

## Traps

- Never delete the `~/yhzion/velo-wt` directory itself; repository plan docs reference `~/yhzion/velo-wt/.velvet-lock` (the lock file is session-scoped and absent when idle).
- Keep root tools such as `297-watch.sh` and `side-install.gradle`. Distinguish regenerable caches from saved artifacts even under `build/`, `.gradle/`, `.kotlin/`, `native/.zig-cache/` or `native/zig-pkg/`.
- Evidence directories contain `shared_prefs` backups (such as `velvet/orig/velo.xml`) with a plaintext Rex remote login token. Verify directly with `grep -c -E 'name="token:[^"]+">[^<]+' <file>`; an agent's "no secrets" keyword search misses it.
- logcat captures contain account emails and Wi-Fi identifiers.
- Design canvases (`*-canvas/`, `*/canvas/`) are external inputs for `tools/fidelity` and may be the only local copy; preserve them whole.
- Reports cite evidence files by relative path; deleting evidence breaks report images.
- Review reports and unverified lists are the only copies not on GitHub; notify the user before deleting all of them.
- Stash is independent of worktree deletion. Even for a stash whose branch is gone, check line-by-line whether its added lines exist on main before deciding separately to drop it.

## Step 5 — Verification and report

1. Confirm `git worktree list`, `git branch -vv`, `git branch -r`, and `git status -sb` match intent, and `.git/worktrees` has no residue.
2. For each deleted PR, confirm `refs/pull/<n>/head` remains on the remote with the preserved commit OID.
3. Report deletion count, reclaimed size, what was kept, hold reasons, and verification results in a table.
