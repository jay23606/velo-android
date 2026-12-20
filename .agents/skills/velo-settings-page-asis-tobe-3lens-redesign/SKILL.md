---
name: velo-settings-page-asis-tobe-3lens-redesign
description: "Rebuild a velo-android settings page when the design is broken or a fix changed nothing: attribute the cause at the structure level, render As-Is and To-Be with the same Robolectric harness, run a pinned-model three-lens adversarial review to convergence, and present the final As-Is/To-Be proposal as a single HTML page"
x-omp-provenance:
  generator: learn
  created: 2026-12-19T04:11:37.659Z
  updated: 2026-12-19T04:11:37.659Z
  sessions:
    - 01a28bd3-9e83-73ed-8caf-7e6b8f581e63
  projects:
    - ~/yhzion/velo-android
---

# Velo settings page As-Is/To-Be rebuild (real renders + three-lens convergence + HTML proposal)

Measured 2026-12-19 on Settings › Terminal. In round 1 As-Is failed all three lenses (14 blocking findings). In round 2 proposal A got 2 PASS (conditional) and 1 FAIL. In round 3 proposal B passed all three lenses.

## When to use
- The user says "I fixed it but nothing seems to have changed", asks to restructure a settings page "consistently with the existing Settings structure", or asks for a "3 lens adversarial review" or an "As-Is To-Be html final proposal".
- A full audit of another page (such as #1120) uses the same harness and measurement table.

## 1. Attribute "the fix did not take"
- If authorized device captures already exist, compare text bounds from their `uiautomator dump` files before and after the fix (dp = px × 160 / measured dpi). A delta of only a few dp suggests a token change; verify against the source. A design request alone grants no device access or implementation approval.
- Find the commit that introduced the structure with `git log -S'<composable>'` and `git show <sha> -- <page>.kt`. Find the tests that enforce that structure with `rg '720\.dp|600\.dp' app/src/test`. The page height budget is often what causes the token violation (Terminal: `bd6b255a` + AppearancePagesTest 720 dp).

## 2. Render harness (temporary, never commit)
Create the worktree with `git worktree add --detach ~/yhzion/velo-wt/ux-<page>-review origin/main`. One temporary test renders several scenes in sequence.

Use **Temporary render** and **Run the capture** in `velo-android-robolectric-ui-render` for the test lifecycle and Gradle invocation. Supply the settings-specific harness and matrix below. Keep the same test until all paired captures are complete; the proposal does not authorize landing a product change.

```kotlin
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1100dp-h1700dp-420dpi")   // a root larger than any scene
class TmpUxShotTest {
  compose = createComposeRule(); rules = RuleChain.outerRule(HostActivityRule()).around(compose)
  fake = FakeSettingsHost(ApplicationProvider.getApplicationContext())
  // scene: route, width, height, UiSize, fontScale, light, zoom → mutableStateOf + key(scene)
  // host = object : SettingsHost by fake { override fun focusedPaneText() = PaneText(px*zoom, IntSize(840,1230)) }
  // CompositionLocalProvider(LocalDensity provides Density(d, fontScale), LocalAppAppearance provides AppAppearance(AppColorScheme.Light|Dark, isDark))
  //   { SettingsShellFrame(host, fake, width, rememberSettingsSession(route), height = h, uiSize = ui) }
  // per scene: captureToImage → crop to width×height (px = dp×2.625) → PNG
  //   semantics(TestTag|Text) → JSON {tag,text,heading,l,t,r,b in dp}
  //   heights.txt: heights of *-content and settings-detail from getUnclippedBoundsInRoot (boundsInRoot is clipped)
}
```
- Set `UXSHOT_OUT` to a fresh absolute directory for each variant, select the fully qualified `TmpUxShotTest` and add `-x zigCore -x tailscale --rerun -i` to the shared invocation.
- Scene matrix:
  - Folded 393 renders both the real height 894 and a tall 1500 (the whole page). Read the viewport from the real-height scene.
  - Unfolded 821×1088, landscape 1088×821.
  - Small/Large, fontScale 1.3, Dark, no focused pane (zoom=null), zoom 2×.
  - Render the peer pages (Keyboard, Notifications, Interface, Remote Hosts, General) as well.
- Render As-Is first. For a prototype, use a second disposable worktree at the same SHA with the same test and matrix. Save only the prototype delta with `git diff --binary -- app/src/main > "$PATCH"` to a new path outside the worktree. Never stash changes across worktrees.
- For an alternative, apply the saved patch in a fresh worktree at that SHA, make only the proposed differences there and render again. Label each image with its source revision, variant and qualifiers.
- Peer baselines (2026-12-19, folded Medium, content height in dp): Keyboard 549, Notifications 562, Interface 580, Remote Hosts 370, General 669. Header heights are 35 for the first header and 43 after that. The standard is `GroupHeader(text, modifier, first)` (top medium 12/20, bottom s8).

## 3. Review packet
- Put the following in `BRIEF.md`:
  - Context, what the latest fix changed (diff file paths), and a source map (file:line)
  - The measurement table (title → first card, header heights, group spacing, content height and viewport)
  - Output rules: first line `VERDICT:`, blocking / non-blocking / refutation attempts, a cap of 14 tool calls and 4 images
- Give the lens files clause IDs:
  - L1: visuals, tokens, hierarchy, scale, light/dark
  - L2: touch, TalkBack, search deep link (`shownSetting`), value truncation, state, wording
  - L3: information architecture, subpage rules, height budget, postures, the To-Be height formula
- The lens tools are read and grep only. Put `git show` output into the packet as diff files. Bundle images into scene comparison sheets (at most 4 per lens).

## 4. Dispatch the lenses (external pinned models)
- Follow the `pinned-model-external-worker` skill:
  - Use an overlay yml (pin `modelRoles.default/task/smol/slow`, set `retry.modelFallback/usageAwareFallback/waitForUsageReset: false`).
  - Run the 8-token probe first.
  - Launch: `PI_CONFIG_FILES=… setsid nohup timeout 1500 omp -p --cwd <worktree> --model <sel> --thinking <lvl> --no-prewalk --no-title --no-skills --no-extensions --no-context-files --tools read,grep --session-dir … --max-time 22m "$(cat prompt)" </dev/null > lensN.md 2> lensN.err & disown`. Start it without a bash tool timeout.
- When they finish, audit the session JSONL: a single assistant `message.model`, and `model_change.resolvedModelIsFallback == false`.
- Availability on 2026-12-19 (probe again every time):
  - Failed: `opencodex/gpt-6.3-astra` and `gpt-6.2-sol` were rate-limited (retry-after about 105 hours). `opencode-console/gpt-6.3-astra` returned 402 (no quota). `datamaker/bunker-flash-h100x8` was disabled in ocx.
  - Used: L1 `opencodex/zai/glm-5.4` max (about 16 minutes), L2 `opencodex/hydra-gw/claude-opus-5-5` high (about 4 minutes), L3 `opencodex/datamaker/bunker-flash` max (about 11 minutes).

## 5. Convergence rounds
- The round-2 delta brief holds a one-paragraph To-Be description, the patch path, the As-Is/To-Be measurement table, the known contract costs (tests and spec lines that break), and the paths of the three round-1 lens reports. It asks for three things:
  1. A verdict for each blocking finding: resolved, unresolved or partial
  2. Newly introduced problems
  3. For each contested constraint (keep the budget or revise it), one choice only
- When the lenses disagree, render the alternative the opposing lens asked for and judge it again in a round-3 delta (8 tool calls, 2 images, 10 minutes). Restoring content positions passed all three lenses, where raising the budget cap did not.
- Move the lenses' "must ship before release" items (search catalog category, category summary wording, docs, flipped test assertions, dead component removal) onto a checklist in the proposal page.

## 6. HTML final proposal
- Build a single file `~/www/<name>/index.html`. Embed images as webp data URIs, cropped to the bottom of `settings-detail`/`*-content` in the JSON.
- Attach numbered markers (As-Is red, To-Be green) at the change points, converting the dp bounds from the JSON into % coordinates.
- Layout: changed-points cards → As-Is | To-Be per posture → numbers table → review history table → implementation checklist → As-Is device capture.
- Verify with node playwright (`~/.nvm/versions/node/*/lib/node_modules/playwright`, `executablePath: ~/.cache/ms-playwright/chromium-1255/chrome-linux64/chrome`) at widths 1280 and 412: zero failed image loads and `scrollWidth == innerWidth`. Wrap tables in an `overflow-x:auto` wrapper.
- Open it on the Mac with `ego-open <file>`. Put `<iframe src="<file>">` in the final answer.
- Keep the prototype patch with the proposal. Remove only your temporary tests and verified scratch changes, then remove your clean, unused worktrees. Preserve any unexpected work.

## Traps
- **Coordinate taps on the Fold8 main screen**: before tapping, confirm that `dumpsys activity activities | grep topResumedActivity` names Velo. On 2026-12-19 Velo had gone to the background, so the tap hit a home-screen shortcut and Samsung Internet came to the front. Re-check after every batch of taps. Use the virtual display skill when possible.
- **Multi-display capture**: `screencap -p` prints a warning before the PNG on stdout. Use `-d <physical ID>` (Fold8 inner screen 4630947004648141459).
- **eval `browser.open`**: on this VM the CDP 9222 wait timed out. Verify directly with a node playwright script.
- **live-server hash**: the live-server of `ego-open` injects a reload script, so the sha256 of the served body differs from the file. Confirm with `cmp` that the only difference is the trailing `<!-- Code injected by live-server -->` block.
- **Lens line numbers**: lines the lenses cite are off by 1–2 lines. Open and check every key claim yourself. A confirmed example: `KeyboardPagesTest` ≤600 budget, and the "must be absent" assertion at `RemotesPageTest` L356.
- **Missing import**: moving a `SwitchRow` block to another file needs `import io.github.yhzion.velo.ui.theme.SwitchRow`.
- **Medium-only budget**: the height budget tests pin Medium and fontScale 1 only. As-Is already exceeded the budget at Large and 1.3×, so do not accept the budget as justification for the token violation.
