---
name: velo-android-edge-release-publish
description: "Publish and verify a Velo Edge prerelease (vX.Y.Z-edge.N) from merged main, including the notes preparation PR, and install it on Fold8 only when requested"
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-02T16:52:50.456Z
  updated: 2026-12-06T12:51:03.403Z
  sessions:
    - 01a23707-6be8-7421-839a-6a0fda225b2e
    - 01a24a6e-a329-7043-928b-8724a4166833
  projects:
    - /home/feel_so_good/yhzion/velo-android
    - /home/feel_so_good/yhzion/velo-wt/653-text-contrast
---

# Velo Edge channel release

Applies after fix or feature PRs merge to `main`: publish an Edge prerelease `vX.Y.Z-edge.N`. Stable promotion is separate; use `velo-android-direct-stable-release`. The release contract is `docs/releasing.md`.

## 0. Decide the version first

- Check `git show origin/main:VERSION`, `git ls-remote --tags origin 'vX.*'`, and `gh release list --limit 6`.
- If a stable tag `vX.Y.Z` already exists for the current `VERSION`, do not publish more Edge prereleases on that base. Bump to the next minor `X.(Y+1).0` and start at `-edge.1` (HISTORICAL 2026-12-06: after stable 2.29.0, the next release was 2.30.0-edge.1).
- If no stable exists yet, the next Edge is `-edge.(N+1)` on the same `VERSION`. Even then, move `## Unreleased` items into the `## X.Y.Z` section so the release notes carry them.

## 1. Notes preparation PR (#630, #707 convention)

- `git worktree add ~/yhzion/velo-wt/X.Y.Z-edge-notes -b release/X.Y.Z-edge-notes origin/main`.
- New version: set `VERSION` to `X.Y.Z` and insert `## X.Y.Z - YYYY-MM-DD` below `## Unreleased` in `CHANGELOG.md`, leaving an empty `## Unreleased` above (two added changelog lines plus a one-line `VERSION` diff).
- Same version: move the `## Unreleased` items to the top of their subsections in the existing `## X.Y.Z` section, in Keep a Changelog order (`### Added`, `### Changed`, `### Removed`, `### Fixed`, `### Security`). Add a missing subsection between its neighbors; leave `## Unreleased` empty.
- Verify `bash .github/scripts/changelog.sh section X.Y.Z` and `git diff --check`, commit `chore(release): prepare Velo X.Y.Z for the Edge release`, open the PR with title `Prepare Velo X.Y.Z for the Edge release`, wait for CI, then `gh pr merge N --squash --delete-branch --match-head-commit <sha> --subject '... (#N)'`.
- CI runners: the PR checks run on eight self-hosted `velo-ws` runners (`velo-ws`, `velo-ws-2` … `velo-ws-8`), while releases run on the dedicated `velo-ws-release` runner (see `docs/releasing.md` §Release runner). Check runner state with `gh api repos/yhzion/velo-android/actions/runners`; the earlier "single `velo-ws` runner" limit is obsolete.

## 2. Tag and workflow

```sh
git fetch origin main
c=<squash merge commit>; git merge-base --is-ancestor $c origin/main; git show $c:VERSION
git ls-remote --tags origin 'vX.Y.Z-edge.N'   # must be empty
git -c user.name=yhzion -c user.email=15242292+yhzion@users.noreply.github.com tag -a vX.Y.Z-edge.N -m vX.Y.Z-edge.N $c
git push origin refs/tags/vX.Y.Z-edge.N
gh run list --workflow release.yml --limit 3   # "Android release" run id
```

The release runs on `velo-ws-release` (dedicated; it never queues behind PR checks). Build and publish take about 17–25 minutes. The workflow runs the full `:app:testDebugUnitTest`.

## 3. Verify

Run the shared checklist in `velo-android-direct-stable-release` §5 with `TAG=vX.Y.Z-edge.N`; it covers downloading the assets, `sha256sum -c`, `apksigner`, `aapt2`, and `velo-update.json`. Skip the stable-only `releases/latest` comparison lines in that block. Edge-specific expectations:

- `gh release view "$TAG" --repo yhzion/velo-android --json isDraft,isPrerelease,assets` reports `isDraft: false` and `isPrerelease: true`.
- Assets are `velo-vX.Y.Z-edge.N-arm64-v8a.apk`, `velo-vX.Y.Z-edge.N-arm64-v8a.apk.sha256`, and `velo-update.json`.
- `gh api repos/yhzion/velo-android/releases/latest --jq .tag_name` still returns the stable tag: a prerelease does not become Latest, even when it is newest by date, and `releases/latest/download/velo-update.json` remains the stable manifest.

## 4. Fold8 install (only when the user requests it)

- If only "publish" is requested, do not install; report that the APK is ready.
- The device is `z-fold8` (`SM-F971N`) over Tailscale ADB. Its wireless-debugging port is dynamic: on 2026-12-19 it was `100.105.97.3:43911`, while the formerly used fixed port is refused. Do not hardcode a port: discover the live serial from `adb devices -l`, and if the device is missing see the `finding-adb-port-over-tailscale` skill (wireless-debugging port discovery or re-arming via Mac USB). `tailscale status | rg z-fold8` must not show `offline`.

```sh
A="env -u ADB_SERVER_SOCKET -u ANDROID_ADB_SERVER_ADDRESS adb -P 5037"
SERIAL=$($A devices -l | awk '/model:SM_F971N/{print $1; exit}')
$A -s "$SERIAL" shell getprop ro.product.model   # SM-F971N
$A -s "$SERIAL" install -r velo-vX.Y.Z-edge.N-arm64-v8a.apk
$A -s "$SERIAL" shell dumpsys package io.github.yhzion.velo | grep -o 'versionName=[^ ]*'
```

- If the phone holds a debug-signed build, `adb install -r` refuses the release APK (signature mismatch). See `docs/releasing.md` and the `velvet-tailscale-adb-remote-control` skill for preserving data.

## 5. Cleanup

Squash merge means ancestry checks cannot be used. Confirm tree equality with `git diff --quiet <local branch> <merge commit>`, then `git worktree remove`, `git branch -D`, and `git worktree prune`. The remote branch is deleted by `--delete-branch`.

## Tool notes

- Deleting the worktree that is the session cwd makes the bash tool reject every call with `Working directory does not exist`; work around it with eval `subprocess.run([...], cwd=<absolute path>)`.
- `commit.draft(repo=<worktree absolute path>)` works on a linked worktree (`.git` is a file) in this harness. Use `commit.draft` even for a task-only worktree instead of `git add && git commit`; never use `git add`/`git commit` in the shared checkout.
- `gh pr checks --watch` run through an eval subprocess can exceed the timeout while waiting for a runner. Poll `gh pr view --json statusCheckRollup` every 30 seconds instead.
