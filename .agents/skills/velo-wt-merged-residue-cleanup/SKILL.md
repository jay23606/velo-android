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
    - /home/feel_so_good/yhzion/velo-android
---

# Cleaning up velo-android worktrees, branches and velo-wt residue

## Scope

Use when asked to "clean up merged worktrees/branches (local and remote)", "measure whether it is safe to clean", or "clean up velo-wt" in `~/yhzion/velo-android`. Base is `origin/main`. Sessions in this repository usually delete their own worktree right after merging, so references are often already empty; what remains is under `~/yhzion/velo-wt/` (worktrees, briefs, evidence, probes, APKs). This skill owns Velo-specific cleanup traps; generic multi-repository policy lives in the global `merged-branch-worktree-census-cleanup` and `yhzion-worktree-stale-3lens-audit` skills.

## Step 1 — Exhaustive reference census

1. `git fetch --all --prune`; `git worktree list --porcelain`; `git branch -vv`; `git branch -r`; `git ls-remote --heads origin`; `git stash list`; `ls .git/worktrees`; `git worktree prune --dry-run -v`.
2. In each worktree run `git status --porcelain=v1 -b --untracked-files=all` — only a branch header means clean.
3. Check occupancy and recent activity with `ls -l /proc/*/cwd | grep velo-wt`, presence of `.velvet-lock`, and the mtime of `.gradle/*/fileChanges/last-build.bin`.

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
| PR CLOSED (unmerged, owner closed it) | Delete worktree + local and remote branch |
| PR OPEN or DRAFT | Hold; remove the worktree only and keep the branch |
| Worktree with uncommitted changes | Hold or guide to commit |
| velo-wt residue without `.git` | Ask the user for scope |

- Deleting an open PR's head branch prevents merging until it is restored, so the order is "PR merge -> cleanup".
- Closed PR commits remain in `refs/pull/<n>/head`, so deleting the branch does not lose them. Verify with `git ls-remote origin 'refs/pull/<n>/head'` before deleting.
- Delete `refs/heads/<branch>` with `git branch -D`, and the remote with `git push origin --delete <branch>`.
- Remove a worktree with `git worktree remove <path>` only when clean (use `--force` when dirty), then run `git worktree prune -v`.

## Traps

- Never delete the `~/yhzion/velo-wt` directory itself; repository plan docs reference `~/yhzion/velo-wt/.velvet-lock` (the lock file is session-scoped and absent when idle).
- `297-watch.sh` and `side-install.gradle` (a Gradle init script not in main) live in the velo-wt root and are not removed by worktree deletion. Only check them separately if you use `rm -rf velo-wt`.
- What deletion reclaims is regenerable cache: `.gradle/ .kotlin/ app/build/ build/ native/.zig-cache/ native/zig-pkg/` — about 1G per tree.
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
