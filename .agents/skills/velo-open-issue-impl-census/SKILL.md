---
name: velo-open-issue-impl-census
description: "Census of yhzion/velo-android open issues that are already implemented: deterministic PR/branch mapping first, scout pool against origin/main, 3-lens adversarial validation, controller direct re-check, then close with evidence and reason."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-06T14:11:28.460Z
  updated: 2026-12-06T14:11:28.460Z
  sessions:
    - 01a24ba3-67b5-75e0-bfb3-c3a85cc7da4e
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# velo-android open-issue implementation census

## When to use

Use for questions like "are any open yhzion/velo-android issues already implemented?" or when deciding whether an open issue can be closed as implemented. This skill owns deterministic PR/branch classification and the implemented-feature census. For stale/KEEP decision policy, decision artifacts, gradle canary runs, and rebase-conflict handling, see `velo-issue-staleness-audit-3lens`. Both share one spine: `origin/main` fixed, per-issue scouts, a 3-lens adversarial pass, controller direct re-verification, and evidence-backed close — do not invent a separate variant.

## Procedure

1. **Deterministic classification first (no agents).**
   - `gh issue list --state open --limit 200`, and `gh pr list --state open` / `--state merged`; map issue numbers by `headRefName` (branch convention `<type>/NNN-slug`, where type is `feat`, `fix`, `chore`, or `release`).
   - Open PR exists = "implemented, unmerged". Only a local branch exists with no remote/PR = "implemented locally only".
   - Judge local branches with the four evidences (ancestor, `git cherry`, tree equality, shortstat) of the `merged-branch-worktree-census` skill (`/home/feel_so_good/.omp/agent/managed-skills/merged-branch-worktree-census`).
2. **Remaining issues go to a scout pool.** Batch 4-8 issues per area with `workpool("scout", ...)`. Each scout reads the issue body (`issue://N` or `gh`) and greps only tracked files at `origin/main`. Verdict vocabulary: implemented / partially implemented / not implemented / unresolved / needs device verification. Evidence is `file:symbol`. Read-only fence.
3. **Adversarial 3-lens pool attacks the drafts.**
   - Lens 1 (evidence revalidation): pick heavy "not implemented" verdicts and confirm the cited `file:symbol` exists.
   - Lens 2 (false negatives): search all refs with `git log --all --grep`, `gh pr list --state all` bodies, and synonym/alias sweeps (e.g. bell→OSC 777/9, end-pull→overscroll/rearm) for missed implementations.
   - Lens 3 (false positives): check "implemented" verdicts against the issue's Done-when criteria plus a PR diff spot check.
4. **The controller directly re-verifies key claims** (`git grep`, `sed -n`) and then produces the final table.
5. **Close candidates with an evidence comment.** Implemented/fixed → `--reason completed`; removed/intended behavior → `--reason "not planned"`.

## Traps

- A PR body without a `closes #N` reference does not close the issue on merge; close manually after merge.
- `gh issue close --reason` takes `"not planned"` (with a space), not `not_planned`.
- Parallel sessions share `~/yhzion/velo-wt`: branch tips and worktree dirty state move by the minute. Just before deleting or judging, re-check tip, ancestry, and holders (`/proc/*/cwd`). Preserve worktrees with uncommitted feature work. Full cleanup goes through `velo-wt-merged-residue-cleanup`.
- Substring false positives: `bell` matches `labelled`; a hex SHA matches `63[0-5]`-style regexes. Use `git grep -w` or confirm context.
- Some scout agents have shell/git blocked: instruct them up front to fall back to `grep`/`read` tools and `issue://` URLs.
- Issue-body checklists go stale (features removed after implementation). Judge against current `origin/main`, not the issue's date.
