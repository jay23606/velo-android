---
name: rex-mac-settings-live-census
description: "Compare the installed Rex for Mac Settings sidebar, live searchable catalog and conditional controls against the rolling Mac Settings reference when planning Velo migrations or checking for undocumented preferences."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-16T11:04:18.353Z
  updated: 2026-12-16T11:04:18.353Z
  sessions:
    - 01a27e68-d682-72cd-bdce-587a5719d106
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Rex for Mac Settings: live catalog comparison

Use for a requested inspection of the installed Mac app, not just a release-note review. Re-measure every build. Do not change preferences to reveal hidden options.

## Baseline and scope

- Record the running Rex bundle path and version/build from `Contents/Info.plist` (`CFBundleShortVersionString`, `CFBundleVersion`), macOS version and inspection date. Do not assume a version from the public changelog matches the installed app.
- Read `https://www.superlogical.com/rex/docs/reference/mac-settings` as HTML. In document order, collect `h2[id]` areas, `h3[id]` sections and `span[id^="setting-"][data-entry]` entries. Decode HTML entities. Keep sections without settings (Import Theme, Remote hosts) and settings directly under the area (Developer Mode). Compare the tuple (area, section, label), not labels alone. The Developer root may appear as `Developer › Developer` in search. Documentation anchors are not app URLs.
- Use the harness's desktop tool first. If it cannot reach the Mac because the workstation is a headless VM, use the already authorized Mac bridge as described in `mac-rex-desktop-app-behavior-measurement`. Use macOS accessibility via the running process, not keystrokes directed at the frontmost app. Never grant permissions or enable Developer Mode for an audit.

## Read the real UI

1. Identify the exact Settings window by its `Settings - …` title, `AXSplitGroup`, toolbar and `Settings categories` table. A terminal tab can have a title beginning with Settings. Record original page, selected row, search state, main window and whether Settings was already open. Do not disturb a user query, open sheet, active editor or user navigation. Stop if the user intervenes.
2. Enumerate the **unfiltered** sidebar's `AXRow` → `AXCell` names, preserving separator rows. Do not set `AXSelected` to navigate: on build 2422 it changed the selected row but left the displayed page unchanged. Check the title and actual detail controls after every navigation.
3. Use the `AXTextArea` whose `AXPlaceholderValue` is `Search Settings`, not `Filter Shortcuts` or a preference field. In build 2422 the zero-based window child paths were `0.0.0.0` for search, `0.1.0` for the table and `0.3` for the detail group. Rediscover by role and label each run. For each sidebar name set only the search field's `AXValue` to the name. Wait for the field, `Settings - Search`, and `Settings search results` to agree. Search result buttons expose `Area › Section, Label, Description` or `Area, Section, Description` via title or description.
4. Results are virtualized. Collect unique full button labels before stripping descriptions. Read the reported result count. Find the **results scroll area's** direct vertical `AXScrollBar`, not the sidebar or a slider. Page its settable numeric `AXValue` from 0 to 1 in overlapping increments, re-reading after settling. At 685×1008 points, `ceil(total / 13)` increments sufficed. Require unique count = displayed count for each query or report incomplete coverage. Filter for the originating area only after count reconciliation. `Shortcuts › Shortcuts` may contain hundreds of dynamic action rows: report binding management separately, not as hundreds of preferences. Retain non-action controls such as Configuration menu. Do not publish personal shortcuts, hostnames, accounts, endpoints, or field values.
5. For candidate differences, `AXPress` only a uniquely identified **search result** that navigates to the relevant page. Clear only the query inserted by the audit if still present. Check the actual control, role, heading and adjacent description. The visible page may have a different name (`Tabs`, `Panes`, `Appearance`) than its section in the search index. Record a conditional search result separately from a visible row. Do not press the resulting setting, command, recording button, import, reset or toggle. Inspect page labels for unindexed controls too; absence from search alone is not proof of absence.
6. Compare both directions. Separate new categories, actual preferences, shortcut actions, alternate labels, conditional matches and unverified user observations. Check `https://www.superlogical.com/rex/changelog?platform=mac`, `https://www.superlogical.com/rex/docs/llms-full.txt` and the Mac Actions reference before calling something undocumented outside the Mac Settings reference. Do not report an older build or owner observation as disproved by one build.
7. In cleanup restore the original page through a verified navigation result if necessary, then verify the search field, window title, page controls, sidebar selection and previous main window independently. Clearing search can leave no row selected. Only if the original page is already displayed and the user has not intervened, restore its row selection. Leave pre-existing windows open; never override a user focus change. State any unverified restoration.

## Historical sanity check, not a fixed expectation

Rex 1.0.1 build 2422 on macOS 27.2.1, 2026-12-16: 10 sidebar areas versus 9 in the reference, all 150 documented setting names matched. Additional: Shortcuts (Global and binding editor), Interface › Appearance › Pane material (visible), Interface › Appearance Effects › Reflect highlighted edges (search only under the observed configuration). Developer typing sounds reported by the owner were not reproduced in that build. `Minimum size` on the Panes page labeled horizontal and vertical padding, not an extra setting.
