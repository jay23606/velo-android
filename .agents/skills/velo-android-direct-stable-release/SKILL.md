---
name: velo-android-direct-stable-release
description: "Publish a stable Velo release straight from main without an Edge channel: release preparation PR, independent review in parallel with CI, emulator smoke, fast-forward merge, tag, and shared release verification"
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-11T22:26:54.952Z
  updated: 2026-12-13T10:35:52.781Z
  sessions:
    - 01a26445-f9e1-7733-bfea-462f67b6fded
    - 26d0073f-753e-4add-a2e7-45bc0bbce6fb
    - 01a26843-5b30-7628-aa88-fe6925f69edf
    - 01a26e2f-8322-7685-9dd4-2f8bff61952c
  projects:
    - /tmp/velo-rally-1212/reviews/rel
    - /home/feel_so_good/yhzion/velo-android
---

# Velo stable release (straight to stable, no Edge)

Use this after all epics and leaves are merged to `main`, to publish a stable version without going through the Edge channel. The release contract is `docs/releasing.md`; Edge-only publication lives in `velo-android-edge-release-publish`. This skill also owns the shared post-publish verification checklist (§5) that the Edge skill reuses.

HISTORICAL: first measured at v2.35.0 and repeated at v2.37.0 on 2026-12-12, and at v2.40.0 on 2026-12-13.

## 1. Preconditions

- `git fetch origin`; confirm every leaf is in `main` and `gh pr list --state open` is empty. Close the epic with `gh issue close <epic>` (sub-issues do not close automatically).
- Do not use the shared checkout (it carries peer WIP). Create a release worktree: `git worktree add ~/yhzion/velo-wt/release-<ver> -b chore/release-<ver> origin/main`, then `cp -a native/.zig-cache native/zig-pkg <wt>/native/` (speeds up `zigCore` during `assembleDebug`).
- Compare `VERSION` with the latest release tags to choose the next version (a feature bumps minor: 2.36.0 → 2.37.0).

## 2. Preparation PR

1. Set `VERSION` to `X.Y.Z` (no leading `v`, one trailing newline).
2. In `CHANGELOG.md`, insert `## X.Y.Z - YYYY-MM-DD` (KST date) directly below `## Unreleased`, move the items under it, and leave an empty `## Unreleased` above. For a later release of an existing `X.Y.Z`, follow `docs/releasing.md`: move items to the top of their subsections in Keep a Changelog order (`### Added`, `### Changed`, `### Removed`, `### Fixed`, `### Security`). HISTORICAL: the v2.36.0 preparation commit `f7333844` has the exact first-release shape.
3. Confirm `bash .github/scripts/changelog.sh order` and `bash .github/scripts/changelog.sh section X.Y.Z` both exit 0. Both run directly in this harness; the old `reject` builtin workaround is obsolete.
4. Run the update-related classes through the campaign gate (not on `PATH`, so use the full path):
   `bash ~/yhzion/velo-campaign-629/gate.sh <wt> classes io.github.yhzion.velo.updates.ChangeNotesTest io.github.yhzion.velo.updates.ReleaseFeedTest io.github.yhzion.velo.updates.UpdateStatusTest io.github.yhzion.velo.updates.UpdateManifestTest io.github.yhzion.velo.ui.WhatsNewCollapseTest io.github.yhzion.velo.ui.UpdatesCardOrderTest`.
   `gate.sh` sets `ANDROID_HOME` and `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64`. You may combine tests and `:app:assembleDebug` in one gradle run (`-x tailscale`; `assembleDebug` triggers `zigCore`). In worktrees always run `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 gradle --no-daemon`; a worktree daemon started under JDK 17 fails with `List.getFirst()` `NoSuchMethodError`. HISTORICAL: v2.37.0 ran 48 tests in these classes.
5. Commit with eval `commit.draft(repo="<wt path>")` → `d.commit("chore(release): prepare Velo X.Y.Z", ["- VERSION is X.Y.Z and the Unreleased items are its section, dated the release day. Unreleased is empty again above it."])`. After committing, verify the identity: `git log --format='%h %an <%ae> / %cn <%ce>' -1` must show the noreply address.
6. `git push` and `gh pr create --base main`; put an empty `## Reviews` section in the PR body (`ship.sh` requires it).
7. Independent review: spawn a minimized `rex-subagent` panel with `--model <selector>` (resolve the model at runtime with `omp models find` and `ocx models live`; use high effort). The brief states the diff scope, expectations (VERSION, heading position, item mapping, date, no other changes), the report file and the `.done` contract. Run review in parallel with CI.
8. After review passes, write `reviews-lines.md` and merge with `ship.sh` (§4).

## 3. Emulator smoke (debug build of the preparation head)

- Launch as a bash service (`name:`):
  `$HOME/Android/Sdk/emulator/emulator -avd velo-fold -no-window -no-snapshot-save -no-audio -no-boot-anim -gpu swiftshader_indirect`, with `ready.log: "Boot completed"`. Boot takes around 80 seconds; keep waiting if the first ready timeout expires. Do not launch with `nohup` — the emulator dies with the session job.
- Lock: `bash ~/yhzion/velo-android-status-378/lock.sh take emulator <label>`. Release requires the exact label; on `"not yours"` run `who` and remove `~/yhzion/velo-wt/.emulator-5600-lock` only if the label is yours. Release with `lock.sh release emulator <label>`.
- If a phone (for example Fold8 over Tailscale ADB) is attached at the same time, pass `-s emulator-5554` to every adb command to avoid "more than one device".
- Build: `ANDROID_HOME=~/Android/Sdk JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 gradle --offline --console=plain :app:testDebugUnitTest --tests ... :app:assembleDebug -x tailscale` (includes the x86_64 core; about 8 minutes with a warm cache).
- A test Rex server often already listens on `127.0.0.1:47301`. Read the saved remote URL from `adb shell run-as io.github.yhzion.velo cat shared_prefs/velo.xml` — **the port changes every session** (HISTORICAL: 8680 in v2.37.0, 18300 in v2.40.0). Always reverse the measured port: `adb -s emulator-5554 reverse tcp:<port> tcp:47301`; `adb reverse` takes one pair per call.
- Capture: `adb shell screencap -p /sdcard/x.png` then `adb pull`. `exec-out screencap` produces corrupt files on this emulator.
- Check: `dumpsys package io.github.yhzion.velo | grep -E 'versionName|versionCode'` (debug `versionCode` = major×1e6 + minor×1e3 + patch), then Reconnect → `"No sessions on …"` and New Session, then a pane with prompt and key bar.
- Search UI check (HISTORICAL: v2.37.0, 2026-12-12): open the pane menu (top-right Pane menu tab), swipe up in the menu to find `"Find in Pane…"`, and tap it to open the overlay bar. Tapping the tune button expands the Case/Regex/Word chip row (`"Search options, N on, expanded"`); collapsing shows an `"N on"` count badge. With Regex on and `e.r` typed, the state reads `"Invalid"`. **An empty session (no scrollback) has no terminal text to match, so a real match highlight cannot be seen there** — confirm on a phone. The pane caption (`Relay · user@host`) is app UI, not terminal text, and is not searchable.
- Terminal round trip (HISTORICAL: v2.40.0): `input text` (ASCII only) plus `keyevent 66` runs a command; the server's response, exit code, and time render on screen. The terminal body is not in the accessibility tree, so confirm with screenshots.
- Copy smoke screenshots to `/tmp` immediately; do not leave them in the worktree's `reviews/`. Untracked worktree data disappears when `ff-merge-wt.sh` removes the worktree (HISTORICAL: v2.37.0 lost the review shots).
- UI automation: `adb shell uiautomator dump /data/local/tmp/ui.xml` then `adb shell cat`; do not read `/dev/tty` (junk is appended). Tap the center of bounds. `adb -s <serial> shell input text` accepts ASCII only, not Korean.

## 4. Merge and tag

- `bash ~/yhzion/velo-campaign-629/open-issues/bin/ship.sh <pr> <wt> <branch> - <reviews-lines.md> <close.md>` — an issue of `-` skips closing the issue. **Use a timeout of at least 300 seconds**: a 120-second timeout cut off right after the fast-forward in v2.40.0 and required another bring-main and retry. After the fast-forward, GitHub marks the PR `MERGED`. When the issue argument is `-`, `ship.sh` exits before `cleanup-wt.sh`; remove the worktree and branches manually after copying untracked `reviews/` to `/tmp`: `git worktree remove --force`, `git branch -D`, `git push origin --delete`.
- If `main` moved and the PR is `CONFLICTING`, run `bash ~/yhzion/velo-campaign-629/open-issues/bin/bring-main.sh <wt> <branch>` (on a CHANGELOG-only conflict keep both sides, `main` first) and retry. If movement invalidates the preparation PR's CI, rerun CI on the new head.
- Tag by SHA without a checkout: `git -c user.name=yhzion -c user.email=15242292+yhzion@users.noreply.github.com tag -a vX.Y.Z <main-sha> -m vX.Y.Z && git push origin refs/tags/vX.Y.Z`. Run `changelog.sh order` once more on that commit before tagging. On "tag already exists", inspect `git tag -l v* --format='%(taggername) %(subject) -> %(*objectname:short=8)'` and check `git ls-remote` for remote agreement.
- If `main` CI is still `in_progress` but the preparation PR's CI passed on the same head, merging and tagging may proceed; `main`'s push run starts separately after the merge.

## 5. Verification (shared checklist for stable and Edge)

Each workflow is a separate run: `changelog`, `scripts`, and `unit-test` have different run IDs. `gh run watch <changelog-run>` only watches the roughly 11-second changelog check; pick the `"Pull request check (Android)"` run ID from `gh run list --workflow pr-check-android.yml` and watch it. HISTORICAL: v2.40.0 unit-test took 13m10s–13m34s.

Release run: `gh run list --workflow release.yml`, then `gh run watch <id> --exit-status`. There is one run per tag; the version code is `3,000,035 + run number` and increases every time (HISTORICAL: v2.37.0 = 3000129, v2.40.0 = 3000133). A release takes about 22–25 minutes.

Download and verify (`TAG` is the stable tag `vX.Y.Z`; the Edge skill uses its Edge tag here and skips the stable-only lines):

```sh
TAG=vX.Y.Z
d=$(mktemp -d); cd "$d"
gh release view "$TAG" --repo yhzion/velo-android --json isDraft,isPrerelease,assets
gh release download "$TAG" --repo yhzion/velo-android -p '*.apk' -p '*.sha256' -p velo-update.json
sha256sum -c "velo-${TAG}-arm64-v8a.apk.sha256"
BT=$(ls -d "$HOME/Android/Sdk/build-tools/"* | sort -V | tail -1)
"$BT/apksigner" verify --print-certs "velo-${TAG}-arm64-v8a.apk" | grep SHA-256
"$BT/aapt2" dump badging "velo-${TAG}-arm64-v8a.apk" | grep -o "versionCode='[0-9]*' versionName='[^']*'"
jq -c '{tag,versionCode,apk,sha256}' velo-update.json; jq -r .notes velo-update.json
# Stable only: an Edge tag is not Latest, so skip the next three lines for Edge.
gh api repos/yhzion/velo-android/releases/latest --jq .tag_name
curl -fsSL https://github.com/yhzion/velo-android/releases/latest/download/velo-update.json -o latest-update.json
cmp velo-update.json latest-update.json
```

- `apksigner` must report `CN=Rex Release, O=rexdesk` and certificate SHA-256 `b2523892cca139fe7617832288bf0bfe04d5f98de56a2fd238a048fd9c2ba772` (several Restricted-method WARNINGs may appear; the result line is still produced).
- `aapt2` must show the expected versionName and versionCode. `velo-update.json` must carry matching `tag`, `versionCode`, `apk`, and `sha256`, and its `notes` first line must be `<!-- android-version-code: N -->`.
- Stable only: the `releases/latest/download/velo-update.json` must be byte-identical to the tag's manifest, and `gh api …/releases/latest --jq .tag_name` must equal the tag. `gh release view --json` has no `isLatest` field.
- Stable expectations: `isDraft: false`, `isPrerelease: false`; assets are `velo-${TAG}-arm64-v8a.apk`, `velo-${TAG}-arm64-v8a.apk.sha256`, and `velo-update.json`.
- Cleanup: `adb -s emulator-5554 emu kill`; release the emulator lock with the exact label; remove temporary worktree, branch, and `/tmp` outputs such as latest-check.

## 6. Notes and traps (HISTORICAL 2026-12-13, v2.40.0)

- Changelog gate: every `## Unreleased` item must be at most 200 characters after `- `. A PR touching `app/` or `native/` must add or change an Unreleased item; issue references alone do not satisfy it (PR #983 was blocked). `skip-changelog` skips the entry requirement but the 200-character check still runs.
- The three PR checks are separate runs; pick the run ID by workflow name.
- Worktree gradle daemons on JDK 17 produce `List.getFirst()` `NoSuchMethodError` in unrelated tests; use `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64` and `--no-daemon`. An existing daemon in the shared checkout is unaffected.
- The emulator's saved remote port is not fixed; read `shared_prefs/velo.xml` and reverse the measured port.
- `ship.sh` needs a 300-second-or-longer timeout; if killed, the fast-forward may have completed without the push. Check `git log -1` and continue from there.
