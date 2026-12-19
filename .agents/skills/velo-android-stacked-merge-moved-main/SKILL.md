---
name: velo-android-stacked-merge-moved-main
description: "Use when merging a stacked velo-android leaf chain onto a main that moved: hunk-by-hunk three-way resolution with the common ancestor, one order for the state scalar group, rerere-driven step rebuild proven by tree equality, then fast-forward each PR in order and clean up."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-06T17:51:14.396Z
  updated: 2026-12-06T17:51:14.396Z
  sessions:
    - 01a248db-0ded-716f-8ace-5f923c8873b2
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Rebase a stacked leaf chain onto a moved main (velo-android)

## When to use

Several leaf branches are stacked into one integration chain (a later leaf on top of an earlier leaf's step commits), and `origin/main` moved after the chain was built. Each leaf PR must contain the earlier leaf's steps and must also contain `main`, so it can fast-forward merge.

For plain multi-PR merges and cleanup, see `velo-android-sequential-pr-merge`; for bulk merged-residue cleanup, see `velo-wt-merged-residue-cleanup`.

## Procedure

1. In the integration worktree, `git checkout --detach origin/main` and merge the chain branches. Resolve conflicts using the rules below.
2. Commit, move the chain branch to that merge commit, and run the full gates (all Kotlin tests, `zig build test`, `.github/scripts/changelog.sh pr-check origin/main HEAD`).
3. In a separate worktree, re-merge the leaves in epic order onto `origin/main` to create the PR step commits. git rerere replays recorded resolutions. If a file is unresolved without conflict markers, rerere resolved it; inspect the content and `git add`.
4. **Proof:** the final reconstructed commit's tree must equal the gate-passing tree from step 2 (`git rev-parse HEAD^{tree}`). Stop if they differ.
5. Move each leaf branch to its step commit and push (must be fast-forward). After the four PR checks (`pr-check-android`, `pr-check-changelog`, `pr-check-native`, `pr-check-scripts`) pass, fast-forward merge in epic order. The campaign helper does the same checks when `~/yhzion/velo-campaign-629` exists:
   ```bash
   bash ~/yhzion/velo-campaign-629/p2-prompts/ff-merge-wt.sh <worktree-dir> feat/<slug> <expected-short-sha>
   ```
   It requires fast-forward from `origin/main`, checks every new commit has `yhzion <15242292+yhzion@users.noreply.github.com>` as author and committer, then pushes to `main`. Manual equivalent (with the same ancestry and author checks):
   ```bash
   cd <worktree-dir>
   git fetch origin
   head=$(git rev-parse refs/remotes/origin/feat/<slug>)
   git merge-base --is-ancestor refs/remotes/origin/main "$head"
   git log --format='%h %an <%ae> / %cn <%ce>' "refs/remotes/origin/main..$head"
   git push origin "${head}:refs/heads/main"
   ```
6. After confirming PR `MERGED` and issue `CLOSED`, clean up with `cleanup-merged.sh <slug...>` when available or the manual `git worktree remove` / `git branch -d` / `git push origin --delete` flow from `velo-android-sequential-pr-merge`. Caveat: `~/yhzion/velo-campaign-629/p2-prompts/cleanup-merged.sh` starts with `cd ~/yhzion/velo-wt/p2-wave56-dry 2>/dev/null || cd ~/yhzion/velo-wt/655-fling-rate`; both directories no longer exist, so run it from a valid repository directory (or use the manual commands). Archive any branch not merged into `main` as a commit first with `git bundle create <file> <named-ref>` and record `sha256sum`.

## Conflict resolution rules

- **`CHANGELOG.md`:** three-way merge `## Unreleased` item by item (common ancestor, main, leaf). Leave released sections as main has them. After merging, verify with `sed -n '/^## [0-9]/,$p'` that released sections match `origin/main` via `cmp` (git has put new items at the end of a released section before).
- **`RuleWrapperOrderTest.kt`:** the file no longer has `CALLS`, `SWAPS`, or `OVERRIDES`. It keeps `const val OBJECTS = 22` (count of parsed native-object owners), the `CALL` regex, and the `RENAMED` map. Resolve by union: keep both sides' `RENAMED` entries (dedupe identical keys); after merging, run the test and set `OBJECTS` to the actual parsed `external fun` object count (`everyPlaceThatNamesANativeObjectIsAParsedCallOrADeclaration` fails with `objects of external funs: one was added or removed, so change OBJECTS to the new number` and reports expected vs actual). The `CALL` regex is normally unchanged; if both sides changed it, reconcile by hand.
- **State scalar group:** when two leaves add fields called in the same spot, pick one order and use it everywhere: `UiState` constructor and `scalarMask` (`app/src/main/java/io/github/yhzion/velo/core/UiState.kt`), `native/src/rex/model.zig` fields and `objectField` output order, `native/src/rex/test_model.zig` field list, Kotlin state test fixtures (JSON), and docs. A leaf's test fixture must include the sibling leaf's fields with defaults; missing them fails with `unexpected resync` or `Required value was null`.
- **Duplicate named arguments:** if both sides add different values to the same argument (e.g. `KeyCap`'s `modifier`), the merged code passes the argument twice and fails to compile with `Argument already passed for this parameter`. Chain onto one argument with `.then(...)`.
- **End of `native/src/rex/test_core.zig`:** when both sides append whole test sections at EOF, git interleaves them against the shared boilerplate. Keep the common prefix + main's whole section (from its title line) + blank line + leaf's whole section. Check with `zig ast-check`. On main, `native/src/rex/test_core.zig`, `native/src/rex/model.zig`, and `native/src/jni.zig` already fail `zig fmt --check` (verified 2026-12-19), so `fmt` is not a gate.
- **Other "both sides added" conflicts:** resolve block by block with the script below. For blocks it stops on (`NEEDS A PERSON`), resolve by hand. For paragraph/section additions, put main's block first and the leaf's after, checking that a closing `}` dropped at a common line is placed at main's end.
- Do not: three-way merge the whole file token by token (comments and test blocks misalign and tests duplicate), or compare only two sides (cannot distinguish additions from competing edits).

## Verification

- Before full tests, run `:app:compileDebugKotlin :app:compileDebugUnitTestKotlin` (about 45 s).
- `zig build test --summary all` counts only steps run this time; `run test ... cached` steps are omitted, so compare with the declaration count from `git grep -c '^test "' -- native/src` (1,777 on 2026-12-19) to detect missing tests.
- Do not run two Gradle builds in the same worktree concurrently.

## rerere pitfalls

rerere also records wrong resolutions and replays them (a resolution with duplicate `modifier` arguments was replayed). After reconstruction, always prove tree equality and compilation; keep integration fixes as a separate commit on the chain for the reconstruction script to `cherry-pick`. `git cherry-pick` has no `-q` option.

## Block resolution script

For files with conflict markers, three-way merge block by block against the matching piece of the common ancestor (`git show :1:<path>`). When both sides add at the same place, put HEAD (main) first. Stop on competing edits.

```python
#!/usr/bin/env python3
import difflib, json, re, subprocess, sys
class Competing(Exception): pass
def parse(text):
    segs, cur, state, sides = [], [], 0, [[], []]
    for line in text.split('\n'):
        if line.startswith('<<<<<<< ') and state == 0: segs.append(('same', cur)); cur, state, sides = [], 1, [[], []]
        elif line.startswith('=======') and state == 1: state = 2
        elif line.startswith('>>>>>>> ') and state == 2: segs.append(('hunk', sides)); state = 0
        elif state: sides[state - 1].append(line)
        else: cur.append(line)
    segs.append(('same', cur)); return segs
def ancestor_piece(base, pre, post):
    n = len(base)
    for p in range(len(pre) - 1, n):
        if base[p - len(pre) + 1:p + 1] != pre: continue
        for s in range(p + 1, n - len(post) + 1):
            if base[s:s + len(post)] == post: return base[p + 1:s]
    return None
def toks(text): return re.findall(r'[^,\n]+|,|\n', text)
def merge3(base, ours, theirs):
    bt, ot, tt = (toks(t) for t in (base, ours, theirs)); edits = []
    for side, who in ((ot, 0), (tt, 1)):
        for tag, i1, i2, j1, j2 in difflib.SequenceMatcher(None, bt, side, autojunk=False).get_opcodes():
            if tag != 'equal': edits.append((i1, i2, side[j1:j2], who))
    for a in range(len(edits)):
        for b in range(a + 1, len(edits)):
            (i1, i2, _, wa), (j1, j2, _, wb) = edits[a], edits[b]
            if wa != wb and i1 < j2 and j1 < i2 and not (i1 == i2 and j1 == j2): raise Competing('both sides edit one ancestor piece')
    edits.sort(key=lambda e: (e[0], 0 if e[1] == e[0] else 1, e[3])); out, k = [], 0
    while k < len(bt):
        for e in [e for e in edits if e[0] == k and e[1] == k]: out += e[2]
        rep = [e for e in edits if e[0] == k and e[1] > k]
        if rep: out += rep[0][2]; k = rep[0][1]; continue
        out.append(bt[k]); k += 1
    for e in [e for e in edits if e[0] == len(bt) and e[1] == len(bt)]: out += e[2]
    return ''.join(out)
def lines_of(block): return ''.join(line + '\n' for line in block)
def main():
    overrides = json.load(open(sys.argv[1])) if len(sys.argv) > 1 else {}
    for path in subprocess.run(['git', 'diff', '--name-only', '--diff-filter=U'], capture_output=True, text=True, check=True).stdout.split():
        text = open(path, encoding='utf-8').read()
        base = subprocess.run(['git', 'show', f':1:{path}'], capture_output=True, check=True).stdout.decode()[:-1].split('\n')
        segs = parse(text[:-1]); out, failed = [], False
        for n, (kind, body) in enumerate(segs):
            if kind == 'same': out += body; continue
            ours, theirs = body; no = len([s for s in segs[:n] if s[0] == 'hunk'])
            try:
                if str(no) in overrides.get(path, {}): out += overrides[path][str(no)].split('\n'); continue
                after = next((s[1][:3] for s in segs[n + 1:] if s[0] == 'same'), [])
                if not after and n + 1 < len(segs): raise Competing('touches the next hunk')
                piece = ancestor_piece(base, out[-3:], after)
                if piece is None: raise Competing('place in the ancestor not found')
                out += merge3(lines_of(piece), lines_of(ours), lines_of(theirs)).split('\n')[:-1]
            except Competing as e:
                failed = True; print(f'{path} #{no} NEEDS A PERSON: {e}')
                out += ['<<<<<<< HEAD'] + ours + ['======='] + theirs + ['>>>>>>> manual']
        if not failed: open(path, 'w', encoding='utf-8').write('\n'.join(out) + '\n'); subprocess.run(['git', 'add', path], check=True)
    sys.exit(1 if failed else 0)
if __name__ == '__main__': main()
```

Pass manually written resolutions as a JSON file `{"<path>": {"<block number>": "<text>"}}`. Treat an empty piece as no element so both sides adding at the same spot is not treated as a competing edit.
