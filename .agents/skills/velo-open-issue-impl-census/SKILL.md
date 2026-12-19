---
name: velo-open-issue-impl-census
description: "Census of yhzion/velo-android open issues that are already implemented: deterministic PR/branch classification, then the shared issue-audit protocol (scout pool, 3-lens adversarial validation, controller re-check, evidence-backed close)."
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

Use for questions like "are any open yhzion/velo-android issues already implemented?" or when deciding whether an open issue can be closed as implemented. This skill owns deterministic PR/branch classification and the implemented-feature census; it applies the shared issue-audit protocol in `velo-issue-staleness-audit-3lens` (§1 baseline, §2 scouts, §3 3-lens pass and controller re-verification, §4 close contract) rather than maintaining a separate variant. Stale/KEEP policy, decision artifacts, gradle canary runs, and rebase-conflict handling live in that skill.

## Procedure

1. **Deterministic classification first (no agents).**
   - `gh issue list --state open --limit 200`, and `gh pr list --state open` / `--state merged`; map issue numbers by `headRefName` (branch convention `<type>/NNN-slug`, where type is `feat`, `fix`, `chore`, or `release`).
   - Open PR exists = "implemented, unmerged". Only a local branch exists with no remote/PR = "implemented locally only".
   - Judge local branches with the four evidences (ancestor, `git cherry`, tree equality, shortstat) of the `merged-branch-worktree-census` skill (`/home/feel_so_good/.omp/agent/managed-skills/merged-branch-worktree-census`).
2. **Remaining issues go to a scout pool.** Batch 4-8 issues per area with `workpool("scout", ...)`. Each scout follows the shared read-only scout contract in `velo-issue-staleness-audit-3lens` §2: read the issue body (`issue://N` or `gh`), grep only tracked files at `origin/main`, return `file:symbol` evidence. Census verdict vocabulary: implemented / partially implemented / not implemented / unresolved / needs device verification.
3. **Run the shared 3-lens adversarial pass and close contract** from `velo-issue-staleness-audit-3lens` §3–§4 with these census-specific checks:
   - Evidence revalidation: pick heavy "not implemented" verdicts and confirm the cited `file:symbol` exists.
   - False negatives: search all refs with `git log --all --grep`, `gh pr list --state all` bodies, and synonym/alias sweeps (e.g. bell→OSC 777/9, end-pull→overscroll/rearm) for missed implementations.
   - False positives: check "implemented" verdicts against the issue's Done-when criteria plus a PR diff spot check.
4. **The controller directly re-verifies key claims** (`git grep`, `sed -n`), produces the final table, and closes candidates through the shared close contract.

## Traps

- A PR body without a `closes #N` reference does not close the issue on merge; close manually after merge.
- Parallel sessions share `~/yhzion/velo-wt`: branch tips and worktree dirty state move by the minute. Just before deleting or judging, re-check tip, ancestry, and holders (`/proc/*/cwd`). Preserve worktrees with uncommitted feature work. Full cleanup goes through `velo-wt-merged-residue-cleanup`.
- Substring false positives: `bell` matches `labelled`; a hex SHA matches `63[0-5]`-style regexes. Use `git grep -w` or confirm context.
- Some scout agents have shell/git blocked: instruct them up front to fall back to `grep`/`read` tools and `issue://` URLs.
- Issue-body checklists go stale (features removed after implementation). Judge against current `origin/main`, not the issue's date.
