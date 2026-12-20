---
name: velo-settings-row-category-move
description: "Move a settings row (switch or group) from one Settings category page to another in velo-android, or restore a page's group structure with the shared GroupHeader: the exhaustive list of code, search catalog, summary, docs and test touch points, plus the measured traps"
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-19T04:49:47.517Z
  updated: 2026-12-19T04:49:47.517Z
  sessions:
    - 01a28bd3-9e83-73ed-8caf-7e6b8f581e63
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Moving a settings row between categories and restoring group structure in velo-android

Measured 2026-12-19 on #1150 / PR #1151. The "Programs may copy to this phone" switch moved from Terminal to Remote Hosts, and the Terminal page went back to the shared `GroupHeader` structure. The proposal stage follows `velo-settings-page-asis-tobe-3lens-redesign`. Use this document when implementing an approved proposal.

## What to change (exhaustive)

First take the census with `git grep -n -E '<row-tag>|<CONST_NAME>|<header-tag>' origin/main -- app/src docs`. #1150 touched the following.

- **Page code**
  - Move the row block together with its wording constants (`REMOTE_PROGRAM_COPY*`) into the page file it is moving to.
  - The receiving file may need `import io.github.yhzion.velo.ui.theme.SwitchRow`.
  - Keep the test tags (`remotes-program-copy`, `remotes-control-*`). Search deep links and session restore are bound to the tags.
- **Search catalog**: `SettingsCatalog` in `SettingsSearch.kt`
  - Move the entry into the new category block and change `category`.
  - Leave the old location name in `sectionWords` as an alias (example: `"권한, Terminal, 터미널"`). Changing the category also changes the default `formerCategory`.
- **Category summary**: `summary` of `SettingsCategory` in `SettingsScreen.kt`. Pre-M1 wording is found with `git show 91ef9b10:…/SettingsScreen.kt`.
- **Tests**
  - `SettingsSearchReachTest`: route expectations and the per-category counts `listOf(12, 14, 20, 20, 18, 9)`.
  - `SettingsSearchTest`: `first("clipboard").route`.
  - `SettingsShellTest`: `jump(..., "<page title>", ...)`, and the header tag that `restoreManualScroll` scrolls to (the first header of the old page). This trap comes up again below.
  - `SettingsSessionTest.aStaleRowCannotRedirect…`: the moved tag is now a row of that page, so change the stale example to a tag from another category.
  - `RemoteControlSettingTest`: the category of the starting route.
  - `RemotesPageTest`: change the "must be absent" assertion into a placement assertion.
  - `AppearancePagesTest.checkPage(...)`: change the last tag and the group list.
  - `SettingsScrollFocusTest`: the reading order in `ordered(...)` and `checkPage("<page>-content", "<last tag>")`. Add the budget check to the new page as well.
  - `SettingsLargeTypeTest`: change which scene runs `assertComplete`.
  - `ReadOnceTest`: when a name refers to the old structure, as the test named "Header link" did, change the name.
- **Docs**
  - `docs/settings-design.md`: the body section, the Preference keys table, the migration table row, the category counts under "Current catalog", and the Placement exceptions entry.
  - `docs/native-core.md`: the link wording.
  - `CHANGELOG.md`: add a `### Changed` item under `## Unreleased` (200 characters or fewer, in user terms).
- **Dead code**: when the structure is restored, delete the components that only that structure used (`PaletteLink`, the `GroupHeader` trailing slot) and the tests that pinned them in the same change.

## Verification scope (measured)

- Affected class bundle: `--tests 'io.github.yhzion.velo.ui.Settings*' 'Remote*' 'Rex*' 'Keyboard*' 'Terminal*' 'Cursor*' 'Font*' 'Appearance*' 'LineHeight*'`. 46 classes, 652 tests, about 2 min 20 s.
- `io.github.yhzion.velo.fidelity.*`. 24 classes, 136 tests, about 1 min 40 s.
- The first run produced 4 failures that grep had not found. All of them were "trap" points in the list above. Always run the affected class bundle once.
- The PR CI unit-test job runs the full suite (14 min 42 s).

## Traps

- **`SettingsShellTest.restoreManualScroll`**: after a search jump it scrolls up with `performScrollToNode(hasTestTag("<old page first header>"))`. After a category change this must become the first header of the new page (`remotes-this-device-header`). Grepping for the row tag does not catch this line.
- **Spacing of a note outside a card**: the semantics bounds of `Text(..., Modifier.padding(top = s8))` include the padding. So `note.top - card.bottom` is 0, not 8. Measure the spacing assertion on the side where the padding is outside, as in `page.bottom - note.bottom == 24`.
- **`DpRect.width`**: without the `androidx.compose.ui.unit.width` extension import you get a GestureScope.width candidate error. When the file imports only `height`, use a left/right comparison instead.
- **Session stale check**: `isSettingOnPage(tag, category, level)` decides by the catalog category. Moving the catalog entry changes restore behavior. Change the test expectations together with it.
- **CHANGELOG version wording**: when the entry says Velo moved the row from X to Y, confirm the first release that shipped it (2.47.0) with `git tag --contains <M1 commit>`.
- **edit tool**: when fixing the same file several times, an anchor on a line outside the range shown in the previous response is rejected. Read that line first.
- **Worktree cleanup**: run the temporary render-harness test in a separate detached evidence worktree (`git apply <branch diff>`). Do not add it to the feature worktree. Remove it afterwards with `git worktree remove --force`.
