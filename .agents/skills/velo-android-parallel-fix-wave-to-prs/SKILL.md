---
name: velo-android-parallel-fix-wave-to-prs
description: Parallel wave of small Velo fixes: dispatch isolated-worktree implementers, validate each PR, and open PRs. Covers shared-checkout contamination, inverted conditions, concurrent Gradle, and Zig cache traps.
x-omp-provenance:
  generator: learn
  created: 2026-11-29T23:27:26.129Z
  updated: 2026-11-29T23:27:26.129Z
  sessions:
    - 01a22822-df80-75df-920b-a07331d57d77
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Parallel fix wave to PRs (velo-android)

Scope: a small batch of independent fixes in `yhzion/velo-android` (package `io.github.yhzion.velo`, app label `Velo`). This skill owns only the parallel-wave delta. Base conventions — issue template and labels, `~/yhzion/velo-wt/<N>-<slug>` worktree and `feat/<N>-<slug>` branch, unit-test and changelog gates, commit and PR body conventions — are owned by `velo-android-local-gates-and-pr`. For campaign-driven multi-leaf work (`~/yhzion/velo-campaign-629`), use the campaign infrastructure instead; this is for small ad-hoc waves.

## Procedure

1. Register issues in order following `velo-android-local-gates-and-pr` (title in English, body `## What`·`## Measured`·`## Cause`·`## To do`, label `enhancement`). If there is no device measurement, write `Not measured on a device` and state that it is a code-reading inference.
2. Create one worktree per issue using the convention from `velo-android-local-gates-and-pr`: `git fetch origin main && git worktree add ~/yhzion/velo-wt/<N>-<slug> -b feat/<N>-<slug> origin/main`.
3. Dispatch implementers in parallel. Each brief must state:
   - the absolute worktree path;
   - do not modify the shared main checkout or other worktrees;
   - do not commit, push, or open a PR;
   - run only your own test class(es);
   - pass one `--tests` per class (repeat the flag).
4. When implementers have stopped, validate each worktree yourself: full unit tests (`gradle --offline :app:testDebugUnitTest -x zigCore -x tailscale`; sum `tests`, `failures`, `errors` from `app/build/test-results/testDebugUnitTest/*.xml`), read the diff body directly, and run `bash .github/scripts/changelog.sh pr-check --skip-entry origin/main HEAD`.
5. Commit each worktree with the eval flow from `velo-android-local-gates-and-pr`: `commit.draft(repo="../velo-wt/<N>-<slug>")` → `take("**")` (lines written by the shell show as Unrecorded) → inspect `diff()` → `commit(subject, body, fixes=N)`.
6. Push and open the PR following `velo-android-local-gates-and-pr`. For non-user-visible changes use `gh pr create --label skip-changelog --body-file <absolute path>`; the first line of the body is `Fixes #N.`.
7. Watch CI with `gh pr checks <PR> --watch`. For branches touching the same file, preflight conflicts with `git merge-tree --write-tree --name-only <a> <b>`.

## Parallel-wave pitfalls

- **Absolute paths:** during the HISTORICAL 2026-11-30 wave, 2 of 9 subagents wrote their first edit into the shared main checkout via relative paths and reverted it themselves. Enforce absolute paths in every brief, and after each wave check `cd ~/yhzion/velo-android && git status --short` yourself.
- **Inverted call-site conditions:** in that wave, one implementation whose pure-function tests passed had its call-site condition reversed (`if (!same(...)) return`). Gates passed. Compare the call-site condition and negation side by side with the original code.
- **Concurrent Gradle in one worktree:** running the full gate in a worktree while an implementer was still running tests failed with `NoSuchFileException …/binary/in-progress-results-generic.bin`. Wait until implementers have stopped.
- **`--tests` spacing:** `--tests 'A B'` (one space-separated argument) fails with `No tests found`; repeat `--tests` for each class.
- **Zig cache:** the first Zig build in a fresh worktree takes over 15 minutes. Copy the main checkout's `native/.zig-cache` and `native/zig-pkg` with `cp -a` (6.4 GB and 165 MB on 2026-12-19); then `zig build test` takes about 60 s and `:app:zigCore_x86_64` about 105 s.
- **`native/src/jni.zig` coverage:** issue #305 is fixed (#748). `pr-check-native.yml` installs NDK 30.0.16248370 and runs `zig build test`, which includes the `check-jni` step analysing `src/jni.zig` (`native/build.zig`). Manual `gradle --offline :app:zigCore_x86_64` plus `nm -D --defined-only app/build/zig/jniLibs/x86_64/libvelocore.so | grep <export>` remains useful for x86_64 emulator artifacts and export checks.
- **Test oracles:** do not write tests that copy the old implementation or compare raw bits. Compare with relative tolerance (`abs(a-e) <= 1e-6f * max(1f, abs(e))`); `Math.cos` and `Math.pow` differ in the last bit across platforms.
- **`gh pr create --body-file`:** a relative path fails after a script `cd`s; resolve it with `realpath` before `cd`.
- **CI duration:** recent `pr-check-android.yml` runs take about 15 minutes each (observed 2026-12-19). HISTORICAL: an earlier version of this skill estimated about 5 minutes for a parallel batch; do not rely on that.
