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
    - /home/feel_so_good/yhzion/velo-android
---

# velo-wt loose residue cleanup

The procedure for deleting what is not a git worktree under `~/yhzion/velo-wt`. The targets are the unregistered directories and the root-level files. Merged worktrees and branches, and stashes, belong to the project skill `velo-wt-merged-residue-cleanup`. Verified 2026-12-20 on velo-android.

## 1. Run the profile first

Run it per item before describing the bundle to the user. Skipping this step makes you report things of different natures as one class.

```bash
V=~/yhzion/velo-wt
reg=$(git -C ~/yhzion/velo-android worktree list --porcelain | awk '/^worktree /{print $2}')
for d in "$V"/*/; do d=${d%/}; echo "$reg" | grep -q -x "$d" && continue
  n=$(basename "$d"); now=$(date +%s)
  printf '%-26s %5s MiB files=%-5s git=%-3s newest=%4sh type=%-28s top=%s\n' "$n" "$(du -sm "$d" | cut -f1)" \
    "$(find "$d" -type f | wc -l)" "$([ -e "$d/.git" ] && echo YES || echo no)" \
    "$(( (now - $(find "$d" -type f -printf '%T@\n' | sort -n | tail -1 | cut -d. -f1)) / 3600 ))" \
    "$(find "$d" -type f | sed 's/.*\.//' | sort | uniq -c | sort -rn | head -4 | awk '{printf "%s:%s ", $2, $1}')" \
    "$(find "$d" -mindepth 1 -maxdepth 1 -printf '%f ' | cut -c1-90)"
done
find "$V" -maxdepth 1 -type f -printf '%f\t%s\t%T@\n' | sort      # root files
{ ls -l /proc/*/cwd 2>/dev/null | awk '{print $NF}'; cat /proc/*/cmdline 2>/dev/null | tr '\0' '\n'; } | grep -c -F "$V/"
grep -r -l -E 'name="token:[^"]+">[^<]+' "$V" 2>/dev/null | wc -l     # shared_prefs backups holding a login token
```

Find the owner of a detached tree under `/tmp` in the session records. It is enough to `rg -l -F <path>` over only the session JSONL files changed today. Your own session matches too, so exclude it when reading.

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

- Hold back by default: design canvases, review reports, anything changed within the last 6 hours, anything belonging to an open issue or pull request, and tool files. Also name the references that would break. Root reports and briefs cite the evidence directories they deleted by relative path.
- When a brief contains a standing user instruction marked "always apply" (written `항상 적용` in Korean briefs), move it with `learn` before deleting. Find them with `grep -l -E '사용자 지시|항상 적용' "$V"/*.md`.
- Approval precedent (2026-12-20): the user approved in turn the deletion of the evidence directories, the canvases, `NNN-loop`, and the root briefs and reports. The reusable tools `297-watch.sh` and `side-install.gradle` were kept, and the throwaway probe `565-probe.zig` was deleted after a separate approval. For code files, report whether each is a reusable tool or a throwaway file of a leaf.

## 3. Set the guards and delete

Confirm all of the following for each item before deleting it.

- It is not in the registered worktree list.
- It has no `.git` (file or directory) and is not a symbolic link.
- 0 processes have that path in their cwd or cmdline.
- To keep a canvas: `find "$d" -mindepth 1 -maxdepth 1 ! -name canvas -exec rm -rf -- {} +`.
- For root files, pick them with an allow-list of name patterns, confirm that the count matches the profile, and then delete.

Do not delete the `~/yhzion/velo-wt` directory itself or the root tools.

## 4. Verify and report

- Root item count, the HEAD and state of the live branch worktrees, the number of registered worktrees, and the number of files other sessions modified in the shared main checkout.
- The report states the deleted items, their count and the reclaimed space, what was kept and why, and the number of broken references. State that files that were not in git cannot be recovered.

## Traps

- `printf '%s\n' "$st" | grep -c -v '^##'` returns 1 on an empty status. Use `grep -c .`.
- Do not run `git grep` line by line to check whether stash content is in main. At 7,000 lines the command goes to the background. Build the line set of `git show origin/main:<path>` per file and compare once.
- For a pull request whose head commit reached main through another pull request, `gh pr close` refuses with "already merged". GitHub already marks it MERGED.
- Design canvases, review reports, and root briefs and reports may be the only copies, absent from git. Do not delete them without approval.
