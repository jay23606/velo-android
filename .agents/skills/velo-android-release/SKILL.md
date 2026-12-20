---
name: velo-android-release
description: "Use for Velo Android release decisions, version advice, publishing and verification: Edge, promotion of a tested Edge commit, or a stable release with its own preparation PR. Examples: '엣지 릴리즈', '설치했어. 정식 릴리즈 해줘', '정식 릴리즈 해줘', '릴리즈는 새로 안 내도 되는 거죠?'"
---

# Velo Android release

Follow `docs/releasing.md` and `.github/workflows/release.yml` in `yhzion/velo-android` (repository ID `1470994129`). Choose one flow below. All three use the same pre-tag checks (§2), run tracking (§6) and public verification (§7).

## 1. Decide: release or not, which flow, which version

| The owner says | Meaning | Flow |
| --- | --- | --- |
| "엣지 릴리즈", "에지 올려줘", or asks for an Edge release | the next Edge prerelease of what merged to `main` | A |
| "설치했어. 정식 릴리즈 해줘" | promote the Edge build the owner installed | B if every §4 precondition holds; otherwise stop and report |
| "정식 릴리즈 해줘" with no tested Edge build of that scope | a stable with its own preparation | C |
| "릴리즈는 새로 안 내도 되는 거죠?", or asks whether a release is needed | a question: answer it from the preflight | none |

A question is never approval, and neither is a request to prepare: only an explicit publish request for a channel tags anything. Never switch flows on your own: when B's preconditions fail, report what differs and wait; C starts only when the owner asks for that scope.

Run this preflight from your own Velo worktree. A tag can exist without a successful release. Compare `main` to the last publication across channels, not the nearest tag or just Latest. Stop on missing evidence.

```bash
(
set -euo pipefail
R=yhzion/velo-android
git fetch --quiet origin main
last=$(gh api --paginate "repos/$R/releases?per_page=100" | jq -ser '[.[][] | select(.draft == false and .published_at != null)] | max_by(.published_at).tag_name // empty')
stable=$(gh api "repos/$R/releases/latest" --jq .tag_name)
[ -n "$last" ] && [ -n "$stable" ] || { echo "STOP: no published release found"; exit 1; }
since=$(git ls-remote origin "refs/tags/$last^{}" | cut -f1)
[ -n "$since" ] || { echo "STOP: $last has no annotated tag on origin"; exit 1; }
git merge-base --is-ancestor "$since" origin/main
v=$(git show origin/main:VERSION)
echo "main $(git rev-parse origin/main) VERSION $v | last published $last ($since) | Latest stable $stable"
git ls-remote --tags origin "refs/tags/v$v" "refs/tags/v$v-*"
echo "-- commits since $last:"; git log --oneline "$since..origin/main"
echo "-- ## Unreleased:"; git show origin/main:CHANGELOG.md | awk '/^## /{u = ($0 == "## Unreleased"); next} u && NF'
)
```

Record the printed `since` commit, then apply these stop conditions:

- **Nothing changed**: no commit after the last published release and `## Unreleased` is empty. This does not block B, which promotes a commit that is already built.
- **Scope or channel is unclear**: two versions in flight, a patch against a minor, a version the notes do not carry. Ask. An explicit, valid version from the owner overrides the defaults below.
- **The tag exists**: on origin (its `refs/tags/TAG` or `^{}` line), locally, or as a release. Never move or reuse it; read its run (§6).

Version rules. Tags are `vX.Y.Z`, `vX.Y.Z-edge.N` and `vX.Y.Z-preview.N`: lowercase, no leading zeros, `N` from 1; `.github/scripts/release-version.sh` is the authority. The base must be above `2.5.3`. The code is `3,000,035 + run number`, one increasing sequence across channels.

- **Edge**: for a base with no stable tag, use `-edge.1` if there is no Edge tag, otherwise one above the highest numeric Edge suffix, including unpublished tags. Never add Edge to a base with a stable tag. After a stable, default to the next minor `X.(Y+1).0-edge.1`. Inspect the chosen base's remote tags too if it differs from `VERSION`.
- **Stable**: B publishes the tested Edge's base. C uses the prepared base if not yet stable, otherwise the next minor for a feature. For fixes alone agree on a patch `X.Y.(Z+1)` with the owner.
- **Preview**: supported by the workflow, but no precedent in the public releases checked on 2026-12-20. Ask first.

## 2. Rules every flow shares

- **Worktree and identity**: leave the shared checkout alone. Set `V` to the chosen `X.Y.Z` without a suffix. Prepare in a linked worktree `W` under `~/yhzion/velo-wt/`. In eval pass the actual worktree path to `commit.draft(repo=…)`, not a literal shell variable. Check each new commit with `git log -1 --format='%h %an <%ae> / %cn <%ce>'`; the fast-forward scripts require `yhzion <15242292+yhzion@users.noreply.github.com>` as author and committer.
- **Changelog** (`docs/releasing.md`, Write the changelog):
  - One `- ` line per item, a plain sentence a user understands, at most 200 UTF-16 code units after `- ` (counted like Kotlin's `String.length`), under `### Added`, `### Changed`, `### Removed`, `### Fixed`, `### Security` in that order (`changelog.sh order`). A pull request that changes `app/` or `native/` must add or change an item under `## Unreleased` unless it is labelled `skip-changelog`; the length limit runs either way.
  - A preparation moves every `## Unreleased` item under the target `## X.Y.Z - YYYY-MM-DD` (KST), directly below an empty `## Unreleased`. First release of `X.Y.Z`: rename `## Unreleased` and add an empty one above it. Later release of the same `X.Y.Z`: move the items to the **top** of their own subsections in the existing section (never a second section) and add a missing subsection between its neighbours. A prerelease keeps the date; a stable that moves items sets its own day; with nothing to move, the section stays as it is.
  - What's new takes at most 12 items in the order New (Added), Changed, Fixed, Removed, Security. Check what the user will actually see, not just the file order.
  - Before the version's stable, a line may be corrected at the next preparation: merged with an `## Unreleased` item of the **same** subsection only (the merged line goes to the top), or removed with a subsection it leaves empty. From the stable on, that section is never changed.
- **Reconcile after every merge**, even a clean one. Check all incoming changes against the approved scope. Account for each item once in its own subsection under the target version, leave `## Unreleased` empty and keep older stable sections intact. Repeat review and checks on a changed head.
- **One tag, by SHA, alone.** An annotated tag on the exact reviewed commit, pushed as `refs/tags/TAG` and nothing else. Never force, move or delete a tag; never publish a local build (its code would collide with the run sequence).

**Pre-tag gate.** Only for an authorized publication, after A, B or C. Supply `CHANNEL`, `TAG`, the full candidate commit `SHA` and the reviewed and tested `TREE` from that flow. This procedure deliberately requires the fresh `main` tip, stricter than the workflow's ancestry check. On drift stop and follow §9. Use Bash in your own worktree.

```bash
(
set -euo pipefail; unset CHANGELOG    # the scripts must read the tagged commit's own file
: "${CHANNEL:?edge, stable or preview}" "${TAG:?}" "${SHA:?full commit}" "${TREE:?tested tree}"
[[ $SHA =~ ^[0-9a-f]{40}$ && $TREE =~ ^[0-9a-f]{40}$ ]] || { echo "STOP: SHA and TREE must be full ids"; exit 1; }
case $CHANNEL in edge|preview) [[ $TAG == v*-"$CHANNEL".* ]] ;; stable) [[ $TAG != *-* ]] ;; *) false ;; esac || { echo "STOP: $TAG is not a $CHANNEL tag"; exit 1; }
remote='^(https://github\.com/|git@github\.com:)yhzion/velo-android(\.git)?$'
[[ $(git remote get-url origin) =~ $remote && $(git remote get-url --push --all origin) =~ $remote ]] || { echo 'STOP: unexpected origin'; exit 1; }
git fetch --quiet origin main
[ "$(git rev-parse origin/main)" = "$SHA" ] || { echo "STOP: origin/main is not $SHA"; exit 1; }
[ "$(git rev-parse "$SHA^{tree}")" = "$TREE" ] || { echo "STOP: $SHA does not hold the tested tree"; exit 1; }
wt=$(mktemp -d "${TMPDIR:-/tmp}/velo-gate.XXXXXX")
git worktree add --quiet --detach "$wt" "$SHA" || { rmdir "$wt"; exit 1; }
trap 'git worktree remove "$wt" || echo "Inspect retained worktree: $wt" >&2' EXIT
dirty=$(git -C "$wt" status --porcelain --untracked-files=all)
[ -z "$dirty" ] || { echo "STOP: the worktree is not clean"; exit 1; }
v=$(cat "$wt/VERSION")
bash "$wt/.github/scripts/release-version.sh" "$TAG" "$v" 1 yhzion/velo-android >/dev/null    # run 1 checks only the tag's form and base
bash "$wt/.github/scripts/changelog.sh" order
bash "$wt/.github/scripts/changelog.sh" section "$v"
mapfile -t h < <(awk '/^## /{print; if (++n == 2) exit}' "$wt/CHANGELOG.md")
[ "${h[0]-}" = "## Unreleased" ] && [[ ${h[1]-} =~ ^"## $v - "[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]] || { echo "STOP: ## $v - DATE is not directly below ## Unreleased"; exit 1; }
awk '/^## /{u = ($0 == "## Unreleased"); next} u && NF {print "STOP: ## Unreleased holds: " $0; bad = 1} END {exit bad}' "$wt/CHANGELOG.md"
echo "GATE OK $TAG -> $SHA"
)
```

Only after `GATE OK` and a final reading of the notes, perform these steps in order. **Stop on any error or unexpected output**; an unavailable remote does not prove absence.

1. For a prerelease, record the nonempty `LATEST_BEFORE=$(gh api repos/yhzion/velo-android/releases/latest --jq .tag_name)` before pushing. Confirm no other release or rerun is in flight (§9).
2. Fetch `origin main` again. Require `git rev-parse origin/main` to equal `SHA`. Require both `git tag -l "$TAG"` and `git ls-remote --tags origin "refs/tags/$TAG" "refs/tags/v$V"` to succeed with no output. For Edge, repeat the numeric next-tag check in §1. For B, repeat §4 using the confirmed Edge.
3. Create only `git -c user.name=yhzion -c user.email=15242292+yhzion@users.noreply.github.com tag -a "$TAG" -m "$TAG" "$SHA"`. Require `git cat-file -t "refs/tags/$TAG"` to print `tag` and `git rev-parse "refs/tags/$TAG^{}"` to print `SHA`.
4. `git push --no-follow-tags origin "refs/tags/$TAG"`. Compare `git ls-remote origin "refs/tags/$TAG" "refs/tags/$TAG^{}"` to the local tag object ID and `SHA` respectively. On mismatch stop and investigate, never re-push. Otherwise continue at §6.

## 3. Flow A: Edge prerelease `vX.Y.Z-edge.N`

For changes merged to `main` that the owner wants as an Edge build. One pull request per prerelease: branch `release/$V-edge-notes`, worktree `W=~/yhzion/velo-wt/$V-edge-notes`, made from your own worktree with `git fetch --quiet origin && git worktree add "$W" -b "release/$V-edge-notes" origin/main`.

1. **Notes** per §2. For a new base set `VERSION` to `X.Y.Z` (no `v`, one trailing newline). Check `git -C "$W" diff --check`, `bash "$W/.github/scripts/changelog.sh" order` and `bash "$W/.github/scripts/changelog.sh" section "$V"`.
2. **Pull request**: commit `chore(release): prepare Velo X.Y.Z for the Edge release`, push `git -C "$W" push -u origin "release/$V-edge-notes"` and open a PR to `main` titled `Prepare Velo X.Y.Z for the Edge release`. List the notes and record its number as `PR`.
3. **Review and checks** of the latest head (§6). Record that reviewed, CI-passing head as `HEAD_SHA` (`gh pr view "$PR" --repo yhzion/velo-android --json headRefOid --jq .headRefOid`). Any later push needs a new review, new checks and a new `HEAD_SHA`.
4. **Merge** from outside any checkout; it refuses when the head moved: `gh pr merge "$PR" --repo yhzion/velo-android --squash --delete-branch --match-head-commit "$HEAD_SHA" --subject "Prepare Velo $V for the Edge release (#$PR)"`.
5. **Prove what landed**, in your worktree; any command error or mismatch is STOP. A squash makes ancestry useless, so the tree is the proof:
   - `gh pr view "$PR" --repo yhzion/velo-android --json state,mergeCommit` shows `MERGED`; take `m` from `mergeCommit.oid`.
   - `git fetch --quiet origin main`, then `git merge-base --is-ancestor "$m" origin/main`.
   - Record `TREE=$(git rev-parse "$HEAD_SHA^{tree}")`. Require `git rev-parse "$m^{tree}"` to equal `TREE`; then `SHA=$m`. Never accept additional changes just because the merge succeeded.
6. **Gate** (§2) with `CHANNEL=edge`, `TAG=v$V-edge.$N` (the approved number `N` from §1), `SHA` and `TREE`, then the tag steps.
7. **Cleanup** only after proving `MERGED`, equal trees and an unchanged local branch tip `HEAD_SHA`. Move your untracked evidence outside `W`, require a clean worktree and run `git worktree remove "$W"` from outside it. Only then use `git branch -D "release/$V-edge-notes"` (squash does not preserve ancestry). Leave unmerged or uncertain work intact.

## 4. Flow B: stable from the tested Edge commit

Every precondition, or it is not B:

- Set `EDGE_TAG` to the exact owner-confirmed installed and tested build. Never assume which Edge the owner tested. `gh release view "$EDGE_TAG" --repo yhzion/velo-android --json isDraft,isPrerelease` must show a published prerelease, and its Edge workflow must have succeeded.
- `git fetch --quiet origin main`; set `V=$(git show origin/main:VERSION)`. List `git ls-remote --tags --refs origin "refs/tags/v$V-edge.*" | sort -V -k2` with `pipefail`. Require the highest numeric Edge tag on this base to be `refs/tags/$EDGE_TAG`.
- `git ls-remote origin "refs/tags/$EDGE_TAG^{}"` must return one peeled commit equal to `git rev-parse origin/main`. Set `SHA` to that commit and `TREE=$(git rev-parse "$SHA^{tree}")`. Check the dated section for `V` has items and `## Unreleased` is empty.
- No stable tag `v$V` locally or on origin, no corresponding stable release, and no open PR (`gh pr list --repo yhzion/velo-android --state open`).

Use §2 with `CHANNEL=stable` and `TAG=v$V`. Report why there was no new preparation PR, review, `ship.sh` or smoke: the Edge notes were reviewed, the run tested this commit and the owner tested that build. With no new notes the section keeps its date. The stable tag starts a **new build and version code**, not a relabel of the Edge APK. If anything differs, stop rather than promoting another commit.

HISTORICAL: 2026-12-19 v2.49.3 from the `v2.49.3-edge.2` commit `8f3a7d86`, run 117, code 3000152, about 21 minutes; 2026-12-20 v2.50.0 from the `v2.50.0-edge.1` commit `edf8b481`.

## 5. Flow C: stable with its own preparation pull request

When no tested Edge build of the scope exists. `W=~/yhzion/velo-wt/release-$V`, `B=chore/release-$V`, `S=~/yhzion/velo-wt/release-$V-reviews` (scratch outside the worktree: untracked files die with it), `O=~/yhzion/velo-campaign-629/open-issues/bin`. From your own worktree: `git fetch --quiet origin`; `gh pr list --repo yhzion/velo-android --state open` prints nothing; `git worktree add "$W" -b "$B" origin/main`; `mkdir -p "$S"`.

1. **Notes**: set `VERSION` to `V` with one trailing newline. Prepare the section per §2 and run `order` and `section "$V"` as in A.
2. **Pull request**: commit `chore(release): prepare Velo X.Y.Z`, check identity, `git -C "$W" push -u origin "$B"`, then open `Prepare Velo X.Y.Z for the stable release` against `main`. Record its number as `PR` and include an empty `## Reviews` heading for `ship.sh`.
3. **Integrate**: `bash "$O/bring-main.sh" "$W" "$B"` merges and pushes if needed. Its changelog conflict resolution is for leaf PRs, not proof of a release. Keep both sides, `main` first, then reapply §2. Even after a clean merge, compare subsection and item together:

```bash
(
set -euo pipefail; : "${V:?}" "${W:?}"; cd "$W"; git fetch --quiet origin main
git merge-base --is-ancestor origin/main HEAD
pick() { awk -v v="$V" '/^## /{n=$0; sub(/ - .*/, "", n); u=(n=="## Unreleased" || n=="## " v); h=""; next} /^### /{h=$0} u && /^- /{print h "\t" $0}' | LC_ALL=C sort; }
[ "$(cat VERSION)" = "$V" ]
awk '/^## /{u=($0=="## Unreleased"); next} u && NF{exit 1}' CHANGELOG.md
before=$(git show origin/main:CHANGELOG.md | pick); after=$(pick < CHANGELOG.md)
diff <(printf '%s\n' "$before") <(printf '%s\n' "$after")
)
```

   Treat differences as a stop for review. For a permitted §2 correction, explicitly map the exact old and new lines and obtain independent approval of that exception. Resolve every other difference and repeat. Check ordering separately; sorting compares membership, not placement.
4. **Scope**: use `git -C "$W" log --oneline "$since..HEAD"`, with `since` the last published commit printed in §1. Check all intended leaves are included and no other product changes slipped in. Stop on changed scope.
5. **Scoped tests** (the full suite is CI's): `bash ~/yhzion/velo-campaign-629/gate.sh "$W" classes io.github.yhzion.velo.updates.ChangeNotesTest io.github.yhzion.velo.updates.ReleaseFeedTest io.github.yhzion.velo.updates.UpdateStatusTest io.github.yhzion.velo.updates.UpdateManifestTest io.github.yhzion.velo.ui.WhatsNewCollapseTest io.github.yhzion.velo.ui.UpdatesCardOrderTest` (HISTORICAL v2.51.0, #1218: 51 tests).
6. **Independent review in parallel with CI** (§6 for the checks): a read-only reviewer on the exact head, scoped to `VERSION`, heading position, item mapping and date; high effort; resolve the model at runtime with `omp models find` and `ocx models live`; see `rex-minimized-pane-subagent-dispatch`. Its lines go to `$S/reviews-lines.md`.
7. **Emulator smoke** (below) on the same head.
8. **Record `REVIEWED=$(git -C "$W" rev-parse HEAD)` before shipping**. It must equal the pull request's `headRefOid` and the head that steps 3 to 7 checked. If the head changed at any point (a fix, another `bring-main.sh`), repeat steps 3 to 7 on the new head first.
9. **Ship** only with passing checks, review and smoke. Allow at least 300 s for `bash "$O/ship.sh" "$PR" "$W" "$B" - "$S/reviews-lines.md" "$S/close.md"`. Keep `-`: no issue is closed and the last file is unused. Handle any authorized epic closure separately after checking all leaves. On timeout inspect the PR and remote refs before retrying; the fast-forward may already have landed.
10. **Check the merge**: `ship.sh` writes the review, runs `bring-main.sh` again, waits for CI and fast-forwards `main`. Require `gh pr view "$PR" --repo yhzion/velo-android --json state,mergeCommit` to show `MERGED` and `mergeCommit.oid == REVIEWED`. If it integrated another commit after review, **stop even if merged**. After renewed approval, compare the actual merge against the incoming main parent and preparation, account for every note, repeat scope, tests, review, CI and smoke on that exact merge, then set `REVIEWED` to its full SHA. Fixes need another PR. HISTORICAL: #1218 integrated `dbaa5863` as `bed9acdb` for v2.51.0.
11. **Gate** with `CHANNEL=stable`, `TAG=v$V`, `SHA=$REVIEWED` and `TREE=$(git rev-parse "$REVIEWED^{tree}")`, then the tag steps.
12. **Cleanup**: `-` leaves cleanup to you. Move your evidence, including untracked `reviews/` and screenshots, to `$S` before removal. Require a clean worktree, no other user, and both branch tips merged. Run `bash "$O/cleanup-wt.sh" "$W" "$B"` from outside `W`; check that local and remote branches are gone. On refusal, investigate rather than forcing removal.

### Emulator smoke

Flow C, on a **debug** build of the head you will ship. It shows that the head works; it is not the production APK, which only §7 checks.

- **Lock**: `bash ~/yhzion/velo-android-status-378/lock.sh take emulator LABEL` with a unique label. Check `lock.sh mine emulator LABEL` before device operations. If refused, inspect `lock.sh who emulator`; never break someone else's lock. On every exit release only your own label with `lock.sh release emulator LABEL`.
- **Launch as a bash service** (`name:`; `nohup` dies with the session job): `$HOME/Android/Sdk/emulator/emulator -avd velo-fold -no-window -no-snapshot-save -no-audio -no-boot-anim -gpu swiftshader_indirect`, ready on the log line `Boot completed` (keep waiting past the first timeout). Record the serial your launch added to `adb devices` (compare with the list before) as `EMU`, and pass `-s "$EMU"` to every adb call.
- **Build** in the worktree: `ANDROID_HOME=$HOME/Android/Sdk JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 gradle --offline --console=plain --no-daemon :app:testDebugUnitTest --tests io.github.yhzion.velo.updates.UpdateManifestTest :app:assembleDebug -x tailscale` (x86_64 core included; copying `native/.zig-cache` and `native/zig-pkg` from the shared checkout warms `zigCore`), then `adb -s "$EMU" install -r` the APK in `app/build/outputs/apk/debug/`.
- **Dynamic port**: confirm the test Rex server and its host port (often `127.0.0.1:47301`). Extract only the saved remote port from `adb -s "$EMU" shell run-as io.github.yhzion.velo cat shared_prefs/velo.xml`; never log the preferences. Reverse that port with `adb -s "$EMU" reverse --no-rebind tcp:PORT tcp:47301` for that host port. Never replace a peer's rule.
- **Checks**: `adb -s "$EMU" shell dumpsys package io.github.yhzion.velo | grep -E 'versionName|versionCode'` (a debug code is major×1e6 + minor×1e3 + patch); Reconnect shows `No sessions on …`; New Session opens a pane with prompt and key bar; then what the release's own items describe, on a phone when they need real scrollback.
- **Evidence**: `adb -s "$EMU" shell screencap -p /sdcard/x.png`, then `adb -s "$EMU" pull /sdcard/x.png` (`exec-out screencap` writes corrupt files). A terminal round trip is `input text` (ASCII only) and `keyevent 66`, read from screenshots: the terminal body is not in the accessibility tree. `uiautomator dump /data/local/tmp/ui.xml`, then `adb -s "$EMU" shell cat` of that file; tap the centre of bounds.
- **End**: remove your reverse rule with `adb -s "$EMU" reverse --remove tcp:PORT`, then `adb -s "$EMU" emu kill` only for the emulator you launched. Release the lock.

## 6. Watch the release run

One `release.yml` run per tag push. Find it by tag **and** commit, never by the newest run or by title:

```bash
: "${TAG:?}" "${SHA:?full tagged commit}"
gh run list --repo yhzion/velo-android --workflow release.yml --event push --limit 20 \
  --json databaseId,number,headBranch,headSha,status,conclusion,attempt \
  --jq "map(select(.headBranch == \"$TAG\" and .headSha == \"$SHA\"))"
```

- Exactly one run, or stop. `databaseId` is `RUN_ID` for `gh run watch`, `view` and `rerun`; `number` is `RUN_NUMBER`, which makes the code `3,000,035 + number`. A rerun is a new `attempt` of the same run and keeps its number.
- Watch it as a background bash job and `wait` for it: `gh run watch "$RUN_ID" --repo yhzion/velo-android --exit-status`. No sleep-and-check loops.
- §7 starts only when `gh run view "$RUN_ID" --repo yhzion/velo-android --json status,conclusion,number,headSha,attempt` shows `completed`, `success`, the recorded `number` and `SHA`. Failed steps: `gh run view "$RUN_ID" --repo yhzion/velo-android --json jobs --jq '.jobs[] | {name, conclusion, steps: [.steps[] | select(.conclusion == "failure") | .name]}'`, then §9.
- PR checks are separate runs. `changelog` runs on every PR; `CHANGELOG.md` triggers `scripts`, `VERSION` triggers Android `unit-test`, and `native/` triggers `zig-test`. Consult the workflows for other paths. Wait on the latest head with `gh pr checks "$PR" --repo yhzion/velo-android --watch` in the background. A CodeRabbit rate-limit notice is not a gate. A separate `main` push run still in progress does not block tagging if the PR checks passed on that exact SHA.
- HISTORICAL (2026-12-20): Android checks on #1196 and #1218 took about 5 minutes. Release runs 118–120 took 11–12 minutes after #1171 enabled six Gradle forks, down from about 19–22 minutes. Check live run times rather than treating these as deadlines.

## 7. Verify the published release

From a trusted Velo worktree, use `TAG`, `RUN_NUMBER` and the reviewed `SHA` from §6, plus `LATEST_BEFORE` from §2 for prereleases. Use the Android SDK and JDK from §10. If the local verifier differs, use a clean detached worktree at `SHA`. Only metadata uses GitHub authentication; download the assets as a public user.

```bash
(
set -euo pipefail; unset CHANGELOG
: "${TAG:?}" "${RUN_NUMBER:?run number from section 6}" "${SHA:?full reviewed commit}" "${ANDROID_HOME:?}" "${JAVA_HOME:?a JDK for apksigner}"
[[ $SHA =~ ^[0-9a-f]{40}$ && $RUN_NUMBER =~ ^[1-9][0-9]*$ ]] || { echo "STOP: SHA or RUN_NUMBER"; exit 1; }
R=yhzion/velo-android; apk="velo-$TAG-arm64-v8a.apk"; ver=${TAG#v}; ver=${ver%%-*}
case $TAG in *-*) pre=true; : "${LATEST_BEFORE:?Latest tag recorded before the push}" ;; *) pre=false ;; esac
top=$(git rev-parse --show-toplevel)
[[ $(git remote get-url origin) =~ ^(https://github\.com/|git@github\.com:)yhzion/velo-android(\.git)?$ ]] || { echo "STOP: not a Velo clone"; exit 1; }
git -C "$top" diff --quiet "$SHA" -- .github/scripts || { echo "STOP: use the tagged release scripts"; exit 1; }
# 1. The tag on origin peels to the expected commit; code and notes come from that commit's files.
peeled=$(git ls-remote origin "refs/tags/$TAG^{}" | cut -f1)
[ "$peeled" = "$SHA" ] || { echo "STOP: $TAG peels to '${peeled:-nothing}', not $SHA"; exit 1; }
git fetch --quiet origin main; git cat-file -e "$SHA^{commit}"
d=$(mktemp -d "${TMPDIR:-/tmp}/velo-verify.XXXXXX"); trap '[ $? = 0 ] || rm -rf -- "$d"' EXIT; cd "$d"
git -C "$top" show "$SHA:CHANGELOG.md" > CHANGELOG.md
code=$(bash "$top/.github/scripts/release-version.sh" "$TAG" "$(git -C "$top" show "$SHA:VERSION")" "$RUN_NUMBER" "$R" | sed -n 's/^RELEASE_VERSION_CODE=//p')
[ "$code" = "$((3000035 + RUN_NUMBER))" ] || { echo "STOP: code is '$code'"; exit 1; }
notes=$(CHANGELOG="$d/CHANGELOG.md" bash "$top/.github/scripts/changelog.sh" body "$ver" "$code")
# 2. The release: name, flags, exactly three uploaded assets, a body that starts with the marker and change block.
rel=$(gh api "repos/$R/releases/tags/$TAG")
jq -e --arg t "$TAG" --argjson pre "$pre" --arg a "$apk" '.tag_name == $t and .name == $t and .draft == false and .prerelease == $pre
  and (.assets | length) == 3 and ([.assets[] | select(.state == "uploaded" and .size > 0) | .name] | sort) == ([$a, $a + ".sha256", "velo-update.json"] | sort)' <<<"$rel" >/dev/null || { echo "STOP: release fields or assets"; exit 1; }
jq -e --arg n "$notes" '.body | gsub("\r\n"; "\n") | (. == $n or startswith($n + "\n")) and ([scan("<!-- android-version-code:")] | length == 1)' <<<"$rel" >/dev/null
# 3. Anonymous downloads; the checksum file is exactly the one line for these bytes.
for f in "$apk" "$apk.sha256" velo-update.json; do curl -fsSL -o "$f" "https://github.com/$R/releases/download/$TAG/$f"; done
digest=$(sha256sum "$apk" | cut -d' ' -f1)
printf '%s  %s\n' "$digest" "$apk" | cmp - "$apk.sha256" || { echo "STOP: $apk.sha256 is not the line for these bytes"; exit 1; }
sha256sum --check --strict "$apk.sha256"
# 4. The repository verifier pins the original signer, package, code, ABI, libraries, fonts and notices.
bash "$top/.github/scripts/verify-public-apk.sh" "$d/$apk" "$TAG" "$RUN_NUMBER" "$SHA"
pkg=$("$ANDROID_HOME/build-tools/36.0.0/aapt2" dump badging "$apk" | grep '^package: ')
[[ $pkg == "package: name='io.github.yhzion.velo' versionCode='$code' versionName='${TAG#v}'"* ]] || { echo "STOP: $pkg"; exit 1; }
# 5. The manifest and its notes.
jq -e --arg t "$TAG" --argjson c "$code" --arg a "$apk" --arg s "$digest" '.tag == $t and .versionCode == $c and .apk == $a and .sha256 == $s' velo-update.json >/dev/null || { echo "STOP: manifest fields"; exit 1; }
[ "$(jq -r .notes velo-update.json)" = "$notes" ] || { echo "STOP: manifest notes differ from ## $ver of $SHA"; exit 1; }
# 6. A stable is Latest and serves its manifest; an Edge leaves the prior stable there, unchanged.
latest=$(gh api "repos/$R/releases/latest" --jq .tag_name)
curl -fsSL -o latest-update.json "https://github.com/$R/releases/latest/download/velo-update.json"
if $pre; then
  [ "$latest" = "$LATEST_BEFORE" ] || { echo "STOP: Latest is $latest, was $LATEST_BEFORE"; exit 1; }
  curl -fsSL -o prior-update.json "https://github.com/$R/releases/download/$latest/velo-update.json"
  cmp latest-update.json prior-update.json; [ "$(jq -r .tag prior-update.json)" = "$latest" ]
else
  [ "$latest" = "$TAG" ] || { echo "STOP: Latest is $latest, not $TAG"; exit 1; }
  cmp velo-update.json latest-update.json
fi
printf 'OK %s commit=%s run=%s code=%s digest=%s\nD=%s CODE=%s\n' "$TAG" "$SHA" "$RUN_NUMBER" "$code" "$digest" "$d" "$code"
)
```

`verify-public-apk.sh` uses `apksigner` and the original release certificate digest, not just the subject name. On success record the printed `D` and `CODE` for §8; the block deletes its temporary files on failure. If the verified copy is gone, verify a fresh download before installing.

## 8. Report, install on request, clean up

- **Report**: the release link `https://github.com/yhzion/velo-android/releases/tag/TAG` and APK link `https://github.com/yhzion/velo-android/releases/download/TAG/velo-TAG-arm64-v8a.apk`, tag and commit, run ID, number and attempt, version code, what §7 verified, every skipped step with its reason, each device's state (installed and verified, or unverified; production or debug build), and what was cleaned up or kept.
- **Each further action needs its own request**: an install on each device, a Telegram receipt, a voice briefing, closing a tab. None follows from another, a send included.
- **Clean up your own resources only**: emulator and lock (§5), worktrees and branches per flow, the §7 directory removed unless the owner wants it kept. Never another session's worktree or the shared checkout.
- **Fold8**, only on request: the Tailscale wireless debugging port changes. Use `adb devices -l`, never a fixed port. If missing, report it as unverified. Do not scan or reconnect without permission (`finding-adb-port-over-tailscale`). With the verified APK in `D`, select exactly one authorized online device:

```bash
A() { env -u ADB_SERVER_SOCKET -u ANDROID_ADB_SERVER_ADDRESS adb -P 5037 "$@"; }
SERIAL=$(
  set -euo pipefail
  A devices -l | awk '$2 == "device" && /model:SM_F971N( |$)/ {s=$1; n++} END {if (n!=1) exit 1; print s}'
) && [ "$(A -s "$SERIAL" shell getprop ro.product.model | tr -d '\r')" = SM-F971N ] || { unset SERIAL; echo 'STOP: Fold8 unavailable or ambiguous' >&2; }
```

  Stop unless `SERIAL` is set and identifies the requested phone. In that same shell, inspect `A -s "$SERIAL" shell pm path io.github.yhzion.velo`. For an existing installation pull its reported `base.apk` with `A -s "$SERIAL" pull "$BASE_APK" "$D/installed.apk"`; require the §7 signer digest from `apksigner verify --print-certs "$D/installed.apk"`. On error, ambiguous state, downgrade or signature mismatch stop. Never uninstall or erase data. For a confirmed fresh install or compatible update, `A -s "$SERIAL" install -r "$D/velo-$TAG-arm64-v8a.apk"` must succeed. Check `versionCode=$CODE` and `versionName=${TAG#v}` in `A -s "$SERIAL" shell dumpsys package io.github.yhzion.velo`.
- **Telegram receipt** when asked: `telegram-attachment-delivery-receipt-guard` (confirm the recipient while the run is still going, save `TAG.verification.json`, include the release and APK links, send once). Closing the tab afterwards is a separate request. **Voice briefing** when asked: `fold8-voice-briefing`.

## 9. Recovery

Diagnose with `gh run view "$RUN_ID" --repo yhzion/velo-android --log-failed`. Before a new tag or any retry, coordinate a single release at a time. Concurrency in `release.yml` is per tag, not across channels. Inspect `gh run list --repo yhzion/velo-android --workflow release.yml` and the published version-code markers across all channels, paging back to the candidate. If another run is queued, waiting or active, let it settle and check again. Never rerun if the original `3,000,035 + RUN_NUMBER` is at or below any distributed code or evidence is incomplete. A retry keeps its number. Only after the checks below and resolution of a transient cause use `gh run rerun "$RUN_ID" --failed --repo yhzion/velo-android`.

- **Stall or defect** (`velo-android-ci-ui-test-stall-attribution`): `stall-retry.sh` (#849, #852) runs once more a class whose test failed after 60 s or more; its `::warning::` gives a count, not the class, so read the JUnit report (the first run's stays in `app/build/test-results/testDebugUnitTest-first-run`). A test that failed sooner ended the run and is a defect until its report says otherwise; no automatic retry for a defect. HISTORICAL: runs 101 (2026-12-15) and 109 (2026-12-17) failed short and passed on a plain rerun, which proves nothing about a stall.
- **Offline lint cache loss** (#1164): if signing cannot find `lint-gradle` offline, investigate concurrent cache restores before retrying on a quiet host. The fix restores only into an empty host cache. HISTORICAL (2026-12-19): run 115 took four attempts.
- **Cancelled or partially published**: inspect the run, tag and all release records, including drafts (`gh api --paginate repos/yhzion/velo-android/releases`). A complete release needs §7, not another publish. A draft or incomplete release needs owner intervention: `publish` calls `gh release create`, not repair. Never re-push the tag.
- **Duplicate tag**: compare the local tag object and peeled commit with `git ls-remote origin "refs/tags/$TAG" "refs/tags/$TAG^{}"`. Inspect the matching run (§6); stop if missing or inconsistent.
- **`main` advanced after merge**: stop, show the intervening commits and get approval for a new candidate. Do not substitute the new tip or relax §2 to ancestry. B cannot promote untested changes. For A or C prepare and review the new scope, reconciling the notes even if Git reports no conflict.
- **Runner offline** (`Waiting for a runner to pick up this job`): `gh api repos/yhzion/velo-android/actions/runners -q '.runners[] | {name, status, busy, labels: [.labels[].name]}'`; `velo-ws-release` must be `online` with `self-hosted` and `release` (its unit and registration: `docs/releasing.md`, Release runner, whose roster is a dated snapshot: discover runners with this call).

## 10. Host dependencies and traps

- **Tools**: Bash, `gh`, `git`, `jq`, `curl`, `sha256sum`, `cmp`, Python 3, `unzip`, `ANDROID_HOME=$HOME/Android/Sdk` with build-tools 36.0.0, and `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64` on this host. Export both paths. Use `gradle --no-daemon` in worktrees: a JDK 17 daemon can fail with `List.getFirst()` `NoSuchMethodError`. Flow C also needs the `velo-fold` AVD and `adb`.
- **Campaign scripts**, outside the repository: `~/yhzion/velo-campaign-629/gate.sh` (scoped tests; sets `ANDROID_HOME` and `JAVA_HOME`), `~/yhzion/velo-campaign-629/open-issues/bin/` (`bring-main.sh`, `wait-ci.sh`, `ship.sh`, `reviews-section.sh`, `cleanup-wt.sh`) and the emulator lock `~/yhzion/velo-android-status-378/lock.sh`. Pass absolute paths; do not assume any helper's working directory.
- **Dated facts**: every number marked HISTORICAL was measured on an earlier release. Measure again before relying on one.
- Deleting the worktree that is the session's cwd makes the bash tool reject every call (`Working directory does not exist`): work through eval `subprocess.run([...], cwd=absolute_path)`. `commit.draft(repo=…)` works on a linked worktree.
