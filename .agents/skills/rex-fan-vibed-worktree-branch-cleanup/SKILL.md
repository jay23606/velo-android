---
name: rex-fan-vibed-worktree-branch-cleanup
description: Retired note; merged worktree and branch cleanup for Velo now belongs to velo-wt-merged-residue-cleanup
---

# Redirect: Velo worktree and branch cleanup

This skill is retired. It targeted the legacy `v-rex` (`rex-fan-vibed`) and `rex-android-client`
repositories, which no longer exist under `yhzion` or on this host. The current repository is
`yhzion/velo-android` (package `io.github.yhzion.velo`, app label `Velo`), and current session
transcripts live under `~/.omp/agent/sessions/-yhzion-velo-android` (the old
`-yhzion-rex-android-client` directory is legacy history only).

Use **`velo-wt-merged-residue-cleanup`** instead. It owns the current procedure for merged
worktrees, local and remote branches and `~/yhzion/velo-wt/` residue: reference census, per-worktree
status and occupancy, merge/content/PR verification, the 3-lens adversarial review, PR-state
deletion rules, `refs/pull/<n>/head` preservation, credential checks in evidence files, and
verification after deletion.

The legacy skill's ignored-cache allowlist (`node_modules`, `.gradle`, `/build/`, `.zig-cache`,
`zig-pkg`, `.kotlin`) and its `keybar-243` incident (unique release WebP files hiding among ignored
files) are HISTORICAL examples only; apply the current owner's preservation rules.
