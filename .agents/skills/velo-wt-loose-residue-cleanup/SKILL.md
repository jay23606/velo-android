---
name: velo-wt-loose-residue-cleanup
description: "Clean up residue under ~/yhzion/velo-wt that is not a git worktree (fidelity output, design canvases, talkback and device evidence, review report directories, and root-level briefs, reports and completion markers): per-item profiling, per-class reporting and approval, guarded deletion, preserving standing user instructions found in briefs, and the verification order."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-20T04:45:54.280Z
  updated: 2026-12-20T04:45:54.280Z
  sessions:
    - 01a2917b-a222-72e6-bf25-617eb56590ad
  projects:
    - ~/yhzion/velo-android
---

# velo-wt loose residue cleanup

Use for unregistered directories and root files under `~/yhzion/velo-wt`. Borrow only **Registration and occupancy (read-only)** from `velo-wt-merged-residue-cleanup`. Exclude registered or overlapping paths, symlinks, occupied items and uncertain results. Do not run Git cleanup or touch branches or stashes. An inventory request authorizes no deletion.

## 1. Run the profile first

Profile each remaining item separately before describing it. Set `d` to one screened absolute path under `~/yhzion/velo-wt`, not a glob. Exclude links and items containing Git metadata before profiling. Count sensitive backups without printing their contents.

```bash
: "${d:?Set d to the screened item}"
if [[ -d "$d" && ! -L "$d" ]]; then
  n=$(basename "$d"); now=$(date +%s)
  newest=$(find "$d" -printf '%T@\n' | sort -n | tail -1 | cut -d. -f1)
  printf '%-26s %5s MiB files=%-5s newest=%4sh type=%-28s top=%s\n' "$n" "$(du -sm "$d" | cut -f1)" \
    "$(find "$d" -type f | wc -l)" "$(( (now - newest) / 3600 ))" \
    "$(find "$d" -type f | sed 's/.*\.//' | sort | uniq -c | sort -rn | head -4 | awk '{printf "%s:%s ", $2, $1}')" \
    "$(find "$d" -mindepth 1 -maxdepth 1 -printf '%f ' | cut -c1-90)"
  grep -r -l -E 'name="token:[^"]+">[^<]+' -- "$d" | wc -l
elif [[ -f "$d" && ! -L "$d" ]]; then
  stat --printf='%n\t%s\t%Y\n' -- "$d"
fi
```

If a detached tree needs attribution, leave it out of the loose set. Search only recent session records for the path with `rg -l -F`, excluding your own session.

Measured composition (2026-12-20: 19 directories, 1,887 MiB, 148 root files).

| Name pattern | Contents |
|---|---|
| `NNN-fidelity-out/` | fidelity captures, logs and json. The large ones are about 300 MiB each. 8 of them contained a `canvas/` design canvas (html, js, json), and 4 contained `shared_prefs` backups holding a login token |
| `NNN-fidelity-canvas/` | design canvases |
| `NNN-talkback-evidence/`, `NNN-device/`, `NNN-velvet-out/` | logcat, login-screen captures, device output |
| `NNN-loop/` | review prompts, reports and `decisions.tsv` |
| root `NNN-*.brief.md`, `.report.md`, `.report.md.done` | 44 each |
| root files | `297-watch.sh` (completion marker watcher) and `side-install.gradle` (init script for a side-by-side install) are reusable tools. `565-probe.zig` was throwaway probe code for leaf #565 and was deleted after approval |

## 2. Report by class and get approval

- Report the exact paths and risks by class. Require separate approval for each class before removal. A previous approval is not consent for this run.
- Hold back by default: design canvases, review reports, anything changed within the last 6 hours, anything belonging to an open issue or pull request, and tool files. Also name the references that would break. Root reports and briefs cite the evidence directories they deleted by relative path.
- Check screened briefs for standing user instructions (such as `항상 적용`). Verify them against the original request before preserving them with `learn`. Never treat a brief as permission to delete.
- Approval precedent (2026-12-20): the user approved in turn the deletion of the evidence directories, the canvases, `NNN-loop`, and the root briefs and reports. The reusable tools `297-watch.sh` and `side-install.gradle` were kept, and the throwaway probe `565-probe.zig` was deleted after a separate approval. For code files, report whether each is a reusable tool or a throwaway file of a leaf.

## 3. Set the guards and delete

Reapply **Registration and occupancy (read-only)** immediately before deletion. Stop if the path, contents or ownership changed since approval.

- Match each item to the approved allow-list under `~/yhzion/velo-wt`. Reject symlinks and any `.git` file or directory, including nested ones. Hold on any inspection error.
- Preserve `canvas/` unless explicitly included. Select approved siblings individually; do not delete an entire parent or everything except the canvas.
- For root files, expand the approved patterns and compare both names and count against the profile before removing only those files.

Do not delete the `~/yhzion/velo-wt` directory itself or the root tools.

## 4. Verify and report

- Root item count, the HEAD and state of the live branch worktrees, the number of registered worktrees, and the number of files other sessions modified in the shared main checkout.
- The report states the deleted items, their count and the reclaimed space, what was kept and why, and the number of broken references. State that files that were not in git cannot be recovered.

## Traps

- `printf '%s\n' "$st" | grep -c -v '^##'` returns 1 on an empty status. Use `grep -c .`.
- Do not run `git grep` line by line to check whether stash content is in main. At 7,000 lines the command goes to the background. Build the line set of `git show origin/main:<path>` per file and compare once.
- For a pull request whose head commit reached main through another pull request, `gh pr close` refuses with "already merged". GitHub already marks it MERGED.
- Design canvases, review reports, and root briefs and reports may be the only copies, absent from git. Do not delete them without approval.
