---
name: velo-android-robolectric-ui-render
description: "Render Velo Compose UI without an emulator or device using a temporary Robolectric test: capture real render PNGs to check layout, clipping, and width budget, including isolated composable cropping and state-trigger recipes."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-09T15:30:57.215Z
  updated: 2026-12-14T15:11:24.285Z
  sessions:
    - 01a25b23-89da-7280-8454-8be169c98f0c
    - ea4b6ee3-7728-47c3-b258-1e48788c0996
    - 01a27515-fb82-7144-be01-dd66e78ded8f
  projects:
    - ~/yhzion/velo-wt/928-search-options
    - ~/yhzion/velo-android
---

# Render Velo Compose screens with Robolectric

Applies to `~/yhzion/velo-android`: after changing Compose UI, verify the actual rendered shape and width budget without an emulator or device. This is the canonical owner for ad-hoc Robolectric renders (the short recipe in `velo-android-local-gates-and-pr` points here). For comparing an external HTML mockup against Compose output, use `velo-mockup-vs-compose-visual-gap-compare`.

HISTORICAL origin: measured 2026-12-10 (#845, PR #847), extended 2026-12-12 (#928), isolated element capture (close pill) added 2026-12-15.

## Temporary render

Use an isolated worktree at the requested revision. Record the initial status, revision, qualifiers and screen state. This procedure permits only a temporary test, not product edits, device access or publication.

1. Pick an unused test path (e.g. `app/src/test/java/io/github/yhzion/velo/ui/TmpXShotTest.kt`) and fresh PNG and log paths outside the checkout. Do not commit the test.
2. Copy the skeleton from an existing workspace test that already draws the screen (`UndoCloseOffWorkspaceTest`, `SidebarTabSwipeTest`). Annotations:
   ```kotlin
   @RunWith(RobolectricTestRunner::class)
   @GraphicsMode(GraphicsMode.Mode.NATIVE)
   @Config(sdk = [34], application = Application::class, qualifiers = "w393dp-h894dp-420dpi",
       shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
   ```
3. Drive the screen into the desired state, then capture:
   ```kotlin
   val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
   File("/tmp/<name>.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
   ```
4. Use **Run the capture** below. Require a successful test and a fresh image, then open and judge it. For a matrix, repeat with the same harness and distinct output paths. On every exit remove only your temporary test and confirm the original worktree status, preserving any unrelated changes.

## Run the capture

Set `LOG` to the run's log path. Substitute your test class and supply any scene-specific environment variables. At 420 dpi, px = dp × 2.625.

```bash
ANDROID_HOME="$HOME/Android/Sdk" JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 \
  gradle --offline --console=plain :app:testDebugUnitTest --tests 'io.github.yhzion.velo.ui.TmpXShotTest' \
  > "${LOG:?Set the log path}" 2>&1; echo "exit=$?"
```

With a warm cache it takes about 10 s, under 2 minutes even with an import mistake. If the bash tool backgrounds a run over 60 s, collect it with `wait`. Glass blur effects do not render, but layout, size, and clipping are accurate.

## Isolated element capture (crop one composable)

To crop an element alongside the full screen, use the union of node bounds plus padding:

```kotlin
val text = compose.onNodeWithText("Closed notes").fetchSemanticsNode().boundsInRoot
val undo = compose.onNodeWithText("Undo Close").fetchSemanticsNode().boundsInRoot
val x    = compose.onAllNodesWithContentDescription("Dismiss").fetchSemanticsNodes()
    .map { it.boundsInRoot }.first { it.center.y in text.top..text.bottom }  // same row only
val pill = Rect(text.left, minOf(text.top, undo.top, x.top),
                maxOf(text.right, undo.right, x.right), maxOf(text.bottom, undo.bottom, x.bottom))
    .inflate(28f)  // shadow/ring margin
val full = compose.onRoot().captureToImage().asAndroidBitmap()
val crop = Bitmap.createBitmap(full, pill.left.toInt().coerceIn(0, full.width - 1),
    pill.top.toInt().coerceIn(0, full.height - 1), /* w,h clamp */)
```

Convert px to dp for reporting by dividing by density 2.625.

## State-trigger recipe (close pill example)

Copy `UndoCloseOffWorkspaceTest.workspace(lasts: UndoCloseLasts)` (returns `io.github.yhzion.velo.HostConnection` and opens the sidebar) as-is, then close a window using that test's `state`, `rowActions`, `settle`, and connection `c`:

```kotlin
ShadowVeloCore.receipt = { json -> if ("closeWindow" in json) 42 else 0 }
compose.runOnIdle { rowActions("w2").first { it.label == "Close" }.action() }
settle()
c.publish(state.copy(undoCloseAvailable = true, undoCloseId = 42, settledCloseId = 42, confirmedCloseId = 42))
settle()
```

Sidebar open/closed layouts (#662 move) toggle by clicking `onNodeWithTag("rail-sidebar")`; the same pill appears in both positions.

## Measured traps

- **Imports/API caught by the capture test (2026-12-15):** `fetchSemanticsNode` and `fetchSemanticsNodes` are methods — importing `androidx.compose.ui.test.fetchSemanticsNode` is unresolved. `captureToImage().asAndroidBitmap()` needs `androidx.compose.ui.graphics.asAndroidBitmap`. Compose `Rect` has no `expand(Float)`; use `inflate(Float)` (otherwise later `.toInt()` calls surface as misleading errors such as Boolean receiver).
- **Test fake packages:** in `io.github.yhzion.velo.ui`: `FakeRailRules`, `FakeRailShake`, `FakeRailTapJudges`, `FakeGlobalTabRules`, `FakeRemoteIconRules`, `FakeRemoteTapRules`, `FakeReorderRules`, `UneditedKeyLayoutRules`, `UndoCloseLasts`. In `io.github.yhzion.velo`: `FakeKeySoundCore`, `FakePaneMoveRules`, `PaneNotificationLaunches`, `AppController`, and `HostConnection` (UI tests import `io.github.yhzion.velo.HostConnection`; `UndoCloseOffWorkspaceTest` fully qualifies it). `publish` is the `io.github.yhzion.velo.fidelity.publish` extension.
- The sidebar opens/closes by clicking the `rail-sidebar` tag. The `sidebar-scrim` tag does not exist in this layout.
- Clipping (ellipsis) is not caught by `onNodeWithText(...).assertExists()`; semantic text stays the full original. Read `TextLayoutResult` and test `isLineEllipsized(0) || multiParagraph.maxIntrinsicWidth > layoutInput.constraints.maxWidth`. `hasVisualOverflow` is a false positive on center-aligned single-line Text even with slack (HISTORICAL #928 measurement, 2026-12-12).
- When adding an argument to a function with a trailing lambda (`NoticeRow`'s `onClick`), keep `onClick` last.
- The sidebar on a 393dp-wide phone is the narrowest spot. The notification capsule is about 284dp, so one more 48dp control clipped the text (HISTORICAL #845 measurement, 2026-12-10).
- **Narrow width budget (240dp, HISTORICAL #928 measurement, 2026-12-12):** a `weight(1f)` input sharing a row with fixed status text lets a long status push the input to 0 width. Add a `testTag` to the input viewport Box and measure with `getUnclippedBoundsInRoot()`. For `BasicTextField`, `GetTextLayoutResult`'s `maxWidth` constraint is `Int.MAX_VALUE` and cannot prove viewport width; use only `lineCount` and `size.width`.
- To compare widths and palettes, vary the test's qualifiers and theme providers. Do not add parameters to production composables for a temporary render.

## First build in a worktree

- The first gradle run in a new worktree builds the Zig core. Copying the main checkout's `native/.zig-cache` (6.4 GB on 2026-12-19) with `cp -a` brings the first run to about 24 s, with the build finishing in 1–2 minutes.
- PR and release CI run the full unit-test suite (4,881 `@Test` annotations counted on 2026-12-19) in about 13–20 minutes. HISTORICAL (2026-12-09 observation): `PaneNotificationGateOpenTest.aPaneThatClosesWhileItOpensEndsUnavailable` occasionally fails on shared runners; retry with `gh run rerun <id> --failed`.
