---
name: velo-android-sequential-pr-merge
description: Merge several Velo PRs whose changelogs overlap sequentially with merge commits, then verify and clean up worktrees and branches. Includes detecting and restoring Unreleased items silently lost by conflict-free merges.
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-01T14:10:07.864Z
  updated: 2026-12-13T08:09:12.379Z
  sessions:
    - 01a230e8-a7a9-7697-a1a3-04dfdcc2469e
    - 01a26e25-dc47-76e3-bf34-2921a47d1761
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Merge multiple PRs sequentially and clean up (velo-android)

Premise: each PR already went through issue → worktree (`~/yhzion/velo-wt/<number>-<slug>`, branch `feat/<number>-<slug>`) → PR (`velo-android-local-gates-and-pr`) and passed CI. Merge only when the user says the agent should merge (default convention: the user merges). This skill owns the plain multi-PR merge and post-merge cleanup loop. For stacked leaf chains use `velo-android-stacked-merge-moved-main`; for full residue census before bulk deletion use `velo-wt-merged-residue-cleanup`.

## 1. Check the real state before merging

- Read actual state with `gh pr view N --json state,mergedAt,mergeable` and `git fetch origin main`. Even if the user says "merged", an OPEN PR on GitHub is not merged (HISTORICAL 2026-12-01 observation: three PRs OPEN, zero merge events).
- Each PR's changelog entry lands in the same spot directly under `## Unreleased` in `CHANGELOG.md`, so after the first PR merges, the remaining PRs become conflicting on GitHub.

## 2. Merge in numeric order (one loop per PR)

For the first PR, if conflict-free:

```bash
gh pr merge N --repo yhzion/velo-android --merge --delete-branch
```

From the second PR on, merge main into the worktree, resolve only the changelog conflict, push, wait for GitHub to show MERGEABLE, then merge:

```bash
cd ~/yhzion/velo-wt/<slug>
git fetch origin main
git merge --no-edit origin/main            # conflict in CHANGELOG.md
git diff --name-only --diff-filter=U       # must be CHANGELOG.md only; stop otherwise
```

Resolution rule: keep both sides' lines, but put **main (theirs) first**. Headings (`### Changed`, etc.) and lines appear once each. Then `git add CHANGELOG.md && git commit --no-edit` (while a merge is in progress the `commit` tool refuses; use plain git commit).

```bash
bash .github/scripts/changelog.sh pr-check origin/main HEAD   # must pass
git push origin HEAD:$(git branch --show-current)
for i in $(seq 1 18); do m=$(gh pr view N --repo yhzion/velo-android --json mergeable --jq .mergeable); [[ $m == MERGEABLE ]] && break; sleep 5; done
gh pr merge N --repo yhzion/velo-android --merge --delete-branch
sleep 3; gh pr view N --repo yhzion/velo-android --json state --jq .state   # MERGED check
```

## 3. Pitfalls (HISTORICAL 2026-12-01 observations)

- Running `gh pr merge` immediately after push fails with `GraphQL: Pull Request has merge conflicts` because GitHub's verdict is stale. Wait for `mergeable` to become MERGEABLE (usually 10–30 s). `mergeStateStatus=UNSTABLE` means CI is running on the new head and does not block merging (no branch protection rules).
- CI re-runs on the head with main merged, but the merge did not wait for it. This is acceptable only when the only code overlap is `CHANGELOG.md`. If consecutive PRs touch the same file (e.g. different areas of `TerminalViews.kt`), verify again on main after merging.
- `--delete-branch` deletes the remote branch, but the local branch and worktree remain.

## 4. A conflict-free merge can silently drop a peer's Unreleased items (HISTORICAL 2026-12-13, #975/#978)

- When a branch was cut from an old main and another session committed directly to main in between (e.g. `727d76af`), GitHub can merge as `MERGEABLE/CLEAN` **without conflict** while dropping that session's `## Unreleased` items (1 Changed, 2 Fixed) entirely. GitHub's three-way merge follows the branch's changelog shape, so with no conflict the merge alone never reveals the loss.
- The loss surfaced only in the next PR's conflict block: the `<<<<<<< HEAD` side (old branch) still had the peer items, while the `>>>>>>> origin/main` side did not.
- **Verify after every merge:** compare `git show origin/main:CHANGELOG.md | sed -n '5,20p'` against every main commit since the branch cut (`git show <sha>:CHANGELOG.md | sed -n '5,20p'`).
- Recovery was a direct push to main (no branch protection; commit `40947567`): in a temp worktree `git worktree add --detach /tmp/wt origin/main` → reinsert the lost items verbatim → `bash .github/scripts/changelog.sh pr-check origin/main HEAD` (changelog-only changes pass: no changes under `app/` or `native/`) → commit → `git push origin HEAD:main`.
- Prevention: when a feature branch will wait before merging, check `git log <branch-cut>..origin/main --oneline -- CHANGELOG.md` beforehand; if commits touched CHANGELOG, list their items and verify them after merging.

## 5. Post-merge verification and cleanup

- Detach one worktree to `git checkout --detach origin/main` and run `:app:testDebugUnitTest -x zigCore -x tailscale` (HISTORICAL 2026-12-13 measurement: 4,158 tests, 13m37s) and `zig build test --summary all --cache-dir /tmp/<separate cache>` (HISTORICAL 2026-12-13: 797/811, 14 skipped). Test counts grow with merged PRs (4,881 `@Test` annotations on 2026-12-19).
- For each branch, check that `git merge-base --is-ancestor <branch> origin/main` is true and `git cherry origin/main <branch>` has zero `+` lines, then run `git worktree remove`, `git branch -d`, `git worktree prune` in that order.
- Do not pull the shared main checkout (shared with other sessions; leave it behind and report). For a full residue audit before bulk deletion, use `velo-wt-merged-residue-cleanup`.
- Verify the merged items under `## Unreleased` in `CHANGELOG.md` appear in order under one heading: `git show origin/main:CHANGELOG.md | sed -n '5,16p'`.
