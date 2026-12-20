---
name: velo-android-local-gates-and-pr
description: "Local unit tests, instrumentation checks, screenshot evidence, changelog gate, and issue-driven PR conventions for yhzion/velo-android"
x-omp-provenance:
  generator: manage_skill
  created: 2026-11-29T06:57:45.076Z
  updated: 2026-12-13T07:53:57.203Z
  sessions:
    - 01a225e9-a575-7704-b3ed-43076612dc59
    - 01a22803-0e3d-702b-a187-2e469d3381ae
    - 01a22820-bd6e-7617-b4b1-c52af019af06
    - 01a23b2a-6bf2-7580-a8a4-c24f503adf30
    - 01a26e25-dc47-76e3-bf34-2921a47d1761
  projects:
    - ~/yhzion/velo-android
---
# Local gates and issue-driven PRs for Velo


Target: `~/yhzion/velo-android` (public repository `yhzion/velo-android`, default branch `main`). The legacy `rex-android-*` skills target a different repository.

This skill is the general local-gates and issue/PR reference. Canonical owners elsewhere: Velo releases → `velo-android-release`; merged-branch/worktree cleanup → `velo-wt-merged-residue-cleanup`; ad-hoc Robolectric renders → `velo-android-robolectric-ui-render`; mutation harness → `velo-android-kotlin-mutation-proofs`; campaign review dispatch → `~/yhzion/velo-campaign-629/reviews/REVIEW-WORKPOOL.md` and `reviews/bin/rules.md`.

## Environment (re-measured 2026-12-19; first measured 2026-11-29)

| Item | Value |
|---|---|
| JDK | `/usr/lib/jvm/java-25-openjdk-amd64`. The shell's `JAVA_HOME` points to 17, so specify 25 explicitly. |
| Android SDK | `$HOME/Android/Sdk`. `ANDROID_HOME` and `ANDROID_SDK_ROOT` are empty; `local.properties` exists (gitignored) with `sdk.dir` set to `$HOME/Android/Sdk`. |
| Gradle | 9.6.0; `gradle` on PATH is `~/.local/share/gradle/gradle-9.6.0/bin/gradle`. |
| Native | Zig 0.17.1 (`~/.local/bin/zig`), Go `/usr/local/go/bin/go` (go1.24.0). |
| Git hooks | none |
| Language server | none configured (`lsp status`). |
| CPU | `nproc` is 1 in the bash tool; builds run serially. |

## Unit tests (Kotlin)

```bash
ANDROID_HOME="$HOME/Android/Sdk" JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 \
  gradle --offline --console=plain :app:testDebugUnitTest --tests 'io.github.yhzion.velo.updates.*' \
  > /tmp/velo-tests.log 2>&1; echo "exit=$?"
grep -E 'BUILD (SUCCESSFUL|FAILED)|FAILED' /tmp/velo-tests.log
```

- Dependencies and the Robolectric SDK 34 jar are cached, so `--offline` works. HISTORICAL (2026-11-29): a warm cache ran in 5–6 seconds.
- The bash tool may fold gradle output; redirect to a file and grep it. Count tests by summing `tests`, `failures`, and `errors` in `app/build/test-results/testDebugUnitTest/*.xml`.
- New Robolectric tests use `@RunWith(RobolectricTestRunner::class)` and `@Config(sdk = [34], application = VeloApplication::class)`. `app/build.gradle.kts` supplies only `robolectricSdk` 34, so another SDK fails with "Unable to locate dependency".
- Compose test `assertExists` and `assertDoesNotExist` are members of `SemanticsNodeInteractionsProvider`, so no import is needed; adding `androidx.compose.ui.test.assertExists` causes "Unresolved reference". `getBoundsInRoot()` returns `DpRect` (compare Dp values; use `.value` for delta comparisons). Copy test imports from existing tests in the same package.

## Unit tests (Zig core)

```bash
cd native && ~/.local/bin/zig build test --summary all > /tmp/velo-zig.log 2>&1; echo "exit=$?"
grep -E 'Build Summary|run test test-|failed|does not end with' /tmp/velo-zig.log
```

- A worktree's `native/.zig-cache` is empty, so the first build is slow. HISTORICAL (2026-11-30): first build over 15 minutes, later builds 50–80 seconds. Run it as a background job while doing other work. `zig-pkg` and `zig-out` are gitignored and appear in the worktree automatically.
- When `expectRequest` fails, it prints the request and expected value. If glyphs look identical, suspect a missing quote in the test constant first.

## Change gate

- For a user-visible change under `app/` or `native/`, add or update a `- ` item under `## Unreleased` in `CHANGELOG.md` using a standard subsection. Keep each item within 200 UTF-16 code units after `- ` (`docs/releasing.md`).
- **After committing, before pushing**, run `bash .github/scripts/changelog.sh pr-check origin/main HEAD` in the change's worktree. It reads Git objects, not working files. Fix failures and repeat on the new commit. Record the checked SHA and rerun if the base or head changes.
- Only for a change with no user-visible effect and a PR that will carry `skip-changelog`, use `bash .github/scripts/changelog.sh pr-check --skip-entry origin/main HEAD` and pass `--label skip-changelog` at PR creation. This waives only the entry requirement. Never bypass a missing required entry.

## Commit and PR conventions

- Commit subject: `type(scope): English declarative sentence`, e.g. `feat(updates): install updates without a second confirmation on Android 12 and later`. Changelogs and docs are in English.
- PR title: an English sentence without a prefix. Describe the change, name the commit or APK for each local verification claim, and say what was not verified.
- Other sessions work in `~/yhzion/velo-wt/<N>-<slug>` worktrees on `feat/<N>-<slug>` branches.

## Issue-driven flow

Use for one issue-driven PR or once per issue in an independent wave. Stop at the requested stage. Opening a PR does not authorize merging it.

1. **Intake:** reuse the issue or, when requested, create one with an English title and `## What`, `## Measured`, `## Cause`, `## To do`. Use `gh issue create --repo yhzion/velo-android --title "..." --label bug --body-file <file>` for a bug, or `enhancement` for an improvement.
2. **Isolation:** create a dedicated worktree, e.g. `git fetch origin main && git worktree add -b feat/<N>-<slug> ~/yhzion/velo-wt/<N>-<slug> origin/main`. Implement and test there. For a parallel wave, return to the coordinator for dispatch and validation before committing.
3. **Commit:** follow **Commit and PR conventions**. From the main checkout, use Python eval `d = await commit.draft(repo="../velo-wt/<N>-<slug>")`, select only this change, inspect `await d.diff()` and run `await d.commit(title, body, fixes=N)` for a complete fix. Omit `fixes` if the issue must stay open.
4. **Check:** apply **Change gate** to the committed head. Stop on failure or if worktree changes are missing from that commit.
5. **Submit:** push the checked branch with `git push -u origin <branch>` from its worktree. Use `gh pr create --repo yhzion/velo-android --base main --head <branch> --title "..." --body-file <absolute-path>` with the label chosen above. Start the body with `Fixes #N.` only for a complete fix; otherwise use `Part of #N.` without closing keywords. Verify the PR head and labels match the gate.

## Shipping from the shared main checkout

The main checkout is shared by several sessions. With uncommitted changes there, follow this order:

1. `git status --short --branch` to confirm only your files are present.
2. `git switch -c feat/<name>` in place; the changes follow.
3. Check the summary with eval `commit.draft()`, then `d.commit(title, ["- body"])`. Blank lines in `CHANGELOG.md` remain unrecorded; include them with `d.take("CHANGELOG.md")`.
4. Run the change gate and tests.
5. `git push -u origin feat/<name>` and `gh pr create --repo yhzion/velo-android --base main --head feat/<name> --title "..." --body-file <file>`.
6. `git switch main` to restore the main checkout.

Never use `git add`, `git commit`, `git stash`, `git reset`, or `git restore` in this flow.

### When returning to main conflicts (HISTORICAL measurement 2026-12-13, PR #975)

When your committed file and a peer's uncommitted WIP touch the same file (such as `CHANGELOG.md`), `git switch main` aborts with "Aborting". Workaround:

1. Try `git switch -m main` (three-way merge switch); most files resolve.
2. Only `CHANGELOG.md` may remain `UU`. Resolve through the editor's `conflict://<N>` with this principle: your committed part leaves the working tree and only the peer's uncommitted items remain. Your block lives on the branch, so write theirs minus your block; do not use `@theirs` verbatim because it restores your block too.
3. `git add CHANGELOG.md` to clear unmerged state, then immediately `git restore --staged CHANGELOG.md` (peer WIP must stay unstaged).
4. Verify `git status` is synchronized with main with only peer files modified, and that your symbol is gone from the working tree (grep).
5. Note: if a peer commits in the shared checkout while you edit, your read snapshot can go stale (edit recovers with "Recovered from a stale file hash"). After committing, check `git log -1 -- <file>` and the diff to ensure your edit and the peer commit did not mix.

## Screenshot evidence without an emulator

Use `velo-android-robolectric-ui-render` for temporary Robolectric render tests and element captures; use `velo-mockup-vs-compose-visual-gap-compare` for `-Pvelo.fidelity.plan`/`-Pvelo.fidelity.screens` fidelity captures. One trap worth repeating: **`captureRoboImage` writes nothing unless `-Pvelo.fidelity.out=<dir>` is supplied**, because `app/build.gradle.kts` sets `roborazzi.test.record=true` only when `fidelityOut` is present. Upload the resulting PNG in a single request to uploads.github.com to embed it in the PR body (see `github-issue-image-attachment`).

## Native core check against a live server (temporary probe)

Method without a phone, first measured 2026-11-30:

1. Copy `native/src/probe.zig` to `native/src/probe_<name>.zig` and duplicate the `probe` step in `build.zig` as a temporary step (only `root_source_file` differs).
2. The probe calls `core.connect(url, null)` and polls the status JSON. Once the desired condition holds, it sends a command such as `core.command("{\"op\":\"newWindow\"}")` and exits after 1–2 seconds.
3. Target is the local VM server (`-- /run/user/1001/rex/server.sock <session label>`; `rex api call server.status` currently reports `api_revision: 52`). Create the probe session with `rex new <label> -c <dir> --json`.
4. Read results from `rex session inspect S --json` (per-window `focused_block_id`) and `rex block call -s S -b B process` (`.foreground.cwd`). `rex window inspect` requires `-s S`.
5. Clean up: `rex kill S`, delete the probe file and the temporary `build.zig` step, and confirm `git diff native/build.zig` is empty.
6. A new session changes the screen of the connected Mac Rex app. Restore it afterward with `rex -C <Mac app client> do session.select session_id=$REX_SESSION`.

## Instrumentation verification and device screenshots

- For a shared AVD, follow only the lock, launch and teardown instructions under **Emulator smoke** in `velo-android-release`. Use the serial of the instance you verified. For paired screenshots use `rex-android-emulator-ab-capture`; for Undroid instrumentation use `undroid16-browser-android-instrumentation`.
- For authorized local instrumentation, install `app/build/outputs/apk/debug/app-debug.apk` and then `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` with `adb -P 5037 -s <serial> install -r -t <apk>`. Require `Success` for both. Stop on a signing mismatch; do not uninstall to resolve it. Run `adb -P 5037 -s <serial> shell am instrument -w io.github.yhzion.velo.test/io.github.yhzion.velo.GlyphRasterizerInstrumentation`.
- `GlyphRasterizerInstrumentation` is an `Instrumentation()`, not JUnit, so it has no runner: the component is `io.github.yhzion.velo.test/io.github.yhzion.velo.GlyphRasterizerInstrumentation`, and `-e class` or `androidx.test.runner.AndroidJUnitRunner` must not be used.
- Emulator fonts may lack U+F120 (Nerd icon). The current `GlyphRasterizerInstrumentation` glyph list includes `\uF120`, so `drawsAsOneThreadWould` can fail with "the reference drew too little" (HISTORICAL: 2.16.2 and the fixed build behaved the same). To reach the remaining checks, temporarily change `glyphs.size - 2` (line 134) to `- 4`, rebuild, and restore it afterward; never commit that change. Some environments pass `sharedSetsKeepNoRasterizer` and stop at `drawsAsOneThreadWould(CASCADIA_CODE)`.
- androidTest compilation cannot read `internal` symbols of the main module (no friend path). Keep test-only code such as wire-format decoders inside the test file, not in main.
- Device screen evidence: start an isolated server with `HOME=<tmp> rex --autostart=false server run --listen http://127.0.0.1:<port> --allow-anonymous --state-dir <tmp>/state --restore=false`, create a test session there, then use `adb -s <serial> reverse --no-rebind tcp:<port> tcp:<port>`. On the test app's first screen choose "Add by QR code or address" → enter the address → Add; dismiss the notification permission dialog with "Not now". In debug builds an unset `debugFencePrefix` defaults to `""` via `.orEmpty()`, so no fence prefix blocks the connection. Remove only your own mapping and stop your fixture afterward.
- Sidebar state can move the panel origin between launches. Derive the crop for each scene from `uiautomator dump` SurfaceView bounds or vertical-edge detection. Share only approved, redacted images in the PR.

## Worktree and tool traps

- Relative paths passed to `edit` and to eval `commit.draft()`'s `only()`/`take()` resolve against the session cwd (the shared main checkout). Always pass absolute paths for worktree files.
- `uiautomator dump /dev/tty` appends junk after the XML; slice from `<?xml` to `</hierarchy>` before parsing, or dump to `/data/local/tmp/ui.xml` and `cat` it.
- To measure heap: `adb shell kill -10 <pid>` forces GC; wait 1 second and read the `Java Heap:` line of `dumpsys meminfo io.github.yhzion.velo`. HISTORICAL (2026-12-03, 2.21.1 build 0846896): switching fonts four times in Settings grew it by 29 MB each time.
- When attaching comparison images, compute the row count from the tile count; overflow tiles disappear silently on a fixed-row canvas.
- Decide font switching by pixels: crop the same panel area and compare with `ImageChops.difference`. Select rows by exact font-name text. The sample caption (`"<current font> · N px in the terminal"`) also contains the current font name, so partial matching hits the wrong node.
- Re-compare evidence images pixel-wise before closing or fixing an issue. HISTORICAL: #492's "still D2Coding" label was a misreading; that tile matched JetBrains Mono's start tile pixel-wise. New checks are proven by mutation (HISTORICAL: #502's `drawsAfterEveryFont` initially missed mutations because its pairs were not consecutive selections).
- Copying `.zig-cache` into a worktree can fail with `failed to spawn configure script ".zig-cache/o/<hash>/configurer": FileNotFound` when the global cache matches but local outputs are missing; copy `native/.zig-cache/o/<hash>/` from another worktree (HISTORICAL 2026-12-03: build took 1m45s after copying).
- The bash tool shell keeps environment variables between calls. After `export HOME=/tmp/...` for an isolated rex CLI, restore the real home directory with `export HOME="$(getent passwd "$(id -u)" | cut -d: -f6)"`; otherwise the next gradle call fails with "SDK location not found".
- Do not trust gradle's `BUILD SUCCESSFUL in 1s`; inspect the artifact and compare the APK's `classes*.dex` against the baseline with `cmp`.
- `.github/scripts/test-release-version.sh` and `test-changelog.sh` run directly in this harness; the old `reject` wrapper is no longer needed.
