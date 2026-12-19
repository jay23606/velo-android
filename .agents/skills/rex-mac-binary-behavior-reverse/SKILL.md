---
name: rex-mac-binary-behavior-reverse
description: "Reverse-engineer Rex for Mac desktop behavior, state, strings, and icon data from its binary to port equivalent behavior to Velo Android."
x-omp-provenance:
  generator: learn
  updated: 2026-12-15T13:46:42.195Z
  sessions:
    - 01a279a4-1dae-7523-a565-9f3c8e5ec71f
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Reverse-engineering Rex for Mac behavior for Velo Android

This procedure was first recorded on 2026-11-21 while porting the Activity (eye) button in the earlier repo lineage. The old `rex-android-client/research/mac-activity-button.md` document and its PR #156 reference do not map to `yhzion/velo-android` (current PR #156 is an unrelated overview gesture change). Use this skill for behavior research only; program icon implementation is owned by `rex-icon-sync`.

## Materials

- Binary: Mac `/Applications/Rex.app/Contents/MacOS/Rex`. Current audit measurement (2026-12-19): 1.0.2 build 2456, SHA-256 `080f2057f330a1fbb38d893f57383f017a384b1ba78342f23235c78ca796a426`. HISTORICAL measurement (2026-12-15): 1.0.1 build 2412, SHA-256 `d4ecbda9…6319b2`. The old cache `~/.cache/rex-desktop/Rex` (build 2077) may differ; copy a new build from the Mac with `scp`.
- Channel builds: `curl -sSL https://blob.superlogical.com/public/rex-app/<stable|preview|snapshot>-arm64/appcast.xml` (`-L` is required for the 307 redirect). HISTORICAL (2026-12-15, not re-fetched): stable 1.0.0 (2275), preview 1.0.1 (2338), snapshot 1.0.1 (2417).
- Ghidra/Kuna DB: in eval use `dsm.get("995a39b6242faa2c-Rex")` (old build) or `rea analyze <binary>`. `rea function` accepts only a procedure entry found by Kuna.
- Official docs: `https://www.superlogical.com/rex/docs/reference/mac-settings`.

## Procedure

1. Use `strings -n 4 Rex > /tmp/rexstr.txt` to find long strings and Swift source paths (for example `RexMacOS/ActivityButton.swift`).
2. **Layout and field names**: parse `__swift5_fieldmd`. Record = mangledName relative pointer (+0), superclass (+4), kind u16 (+8), recordSize u16 (+10), numFields u32 (+12), then fields (flags, type rel, name rel; 12 bytes each). The name relative pointer is based at field record+8. After the 0x01 byte of the mangled name, the 4-byte relative pointer is the context descriptor (name = desc+8 relative). Enum case order is often the UI order.
3. **Short strings (≤15 bytes) are not in `__cstring`.** They are Swift small strings built from movz/movk immediates (word1 top byte `0xE0|len`). Handle both x and w registers to recover 4-byte strings.
4. Function boundaries come from `LC_FUNCTION_STARTS` (0x26) ULEB deltas. Find string xrefs by computing all ADRP+ADD pairs over `__text` with numpy.
5. Static `[String]` arrays live in `__DATA_CONST,__const` as (isa, refcount, count, capacity<<1, string 16 bytes × n). For long strings, word1 is a chained-fixup rebase, so low 36 bits + 0x100000000 + 0x20 is the `__cstring` address.
6. Drawing constants: read the double at the `DAT_` address with `read_bytes`.
7. Record results together with their addresses.

## Tab program icons (SuperBlockIcons) — HISTORICAL build 2412 measurements

- Glyphs: `Contents/Resources/SuperBlockIcons_SuperBlockIcons.bundle/Contents/Resources/Assets.car` (12,023,752 B). `assetutil --info` lists 173 `block-glyph-<id>` plus 4 `block-silhouette-*` (`modal`, `moon`, `podman`, `porter`). A copy of the glyph IDs was `/tmp/rex-glyph-ids.txt` (ephemeral).
- **SVG source recovery**: On the Mac, use python ctypes with `/usr/lib/libcompression.dylib` `compression_decode_buffer` (LZFSE=0x801) to decompress `bvx2..bvx$` blocks; 177 SVGs come out unchanged (1,148,469 B, varying viewBox, 163 colored). By Velo epic #1011 decision, **Rex artwork must not be used or committed** (research only). Current icon work follows `rex-icon-sync`.
- Types: `BlockIconDefinition` has 13 fields (`glyphID, backgroundHex, foregroundHex, backgroundIsDisplayP3, foregroundIsDisplayP3, isAvailable, title, backgroundGradient, foregroundGradient, glyphBackgroundHex, glyphBackgroundIsDisplayP3, glyphBackgroundOpacity, commands`); `BlockIconGradient` 11, `GradientStop` 3, `MeshPoint` 3, resolved icon 17 fields, `BlockGroupIconConfiguration` 66, `BlockGroupIconAppearanceConfiguration` 32, `BlockIconCommandIndex` (trie). Tab icon color mode enum: `always, activePanes, activeTabs, never`. Settings keys: `tabIconColorMode, tabIconTintMode, tabIconPalette, shellIconTheme, storedTabIconCount, bouncesTabIcons, showsNotificationProgramIcons`.
- **Definitions are code**: catalog init function `0x1015ae660`-`0x1015b7780` (37,152 B; `Shell - container` xref `0x1015b60c0`). Glyph IDs recover as immediates for only 38/173; colors and gradients are built at runtime. Full extraction needs Unicorn emulation or an ad-hoc re-signed copy + LLDB dump (hardened runtime, SIP on, so injection into the original is not possible).
- **Command aliases are static data**: `[String]` arrays at `0x10200f870`-`0x102012080`, 76 arrays, 140 strings (`["claude code","claude"]`, path pattern `copilot/npm-loader.js`, etc.). Result copy was `/tmp/rex-2412-command-arrays.json` (ephemeral).
- Rex Server (Linux `~/.local/bin/rex`) has no catalog (`block-glyph`, `glyphID`, `backgroundHex`: 0 matches, re-verified 2026-12-19). The client must carry the catalog.

### Current Velo counterparts

- Program icon code lives in `app/src/main/java/io/github/yhzion/velo/ui/icon/` (`ProgramIconDefinitions.kt`, `ProgramIconCatalog.kt`, `ProgramArtwork.kt`). `TileBrand`, `tileBrand()` and the hard-coded tile fills were removed (design spec `docs/superpowers/specs/2026-12-15-rex-program-icons-design.md:544`).
- Tile geometry: `tileBox` at `app/src/main/java/io/github/yhzion/velo/ui/theme/Tile.kt:61`; `ProgramMark(placement: PlacedIcon, side: Dp, modifier: Modifier)` at `app/src/main/java/io/github/yhzion/velo/ui/icon/ProgramArtwork.kt:69`. Width is `round(1.30 × s) + 2`, height `s + 2`, and the square glyph slot is `round(0.56 × s) × glyphScale` (default 1.25) (design spec lines 549-551).
- Alias sources:
  - `app/src/main/java/io/github/yhzion/velo/ui/SidebarModel.kt:109-127` (`enum class TabAgent` and `from()`)
  - `native/src/rex/TabMetadata.zig:5-21` (`pub fn agent`)
  - `native/src/rex/ProgramGlyph.zig:88` and `native/src/rex/ProgramGlyphs.zig:46-47`
  - `app/src/main/java/io/github/yhzion/velo/ui/icon/ProgramIconDefinitions.kt:1054` (`commands = listOf("claude-code")`)
- Simple Icons comparison: HISTORICAL (2026-12-15, `npm pack simple-icons@16.38.1` → `package/data/simple-icons.json`): 94 name-match candidates, 5 same-name other products (`amp=AMP`, `bat=BAT`, `hermes=parcel delivery`, `nano=cryptocurrency`, `terraform→OpenTofu`), 13 non-CC0. Matching must always be confirmed by a human or agent. Current source review lives under `tools/rex-icons/` (`shapes.json`, `snapshot/`, `SOURCE_AUDIT.md`).

## Icon scope managed by Rex for Mac (reference)

Besides tab/block program icons above, the Mac app keeps app icons, Dock, menu bar (`AppIcon*`, `MenubarIcon*`, `RexDockTile` plugin), program status icons (`ProgramActivityStatusIcon`), remote host icons (`RemoteHostIcon` 7 kinds), connection icons (`ConnectIcon*`), and settings/onboarding icons in the main `Assets.car` and `RexMacOS` source. Theme tokens are in `SuperUI_SuperDesignTokens.bundle/.../themes.json` (41 themes, HISTORICAL build-2412 measurement; no icon shapes).

## Android traps

- Decide display visibility and group classification in **one function**. Splitting them produces mismatches such as a completed tab staying in Done (Astra P1).
- An unread dot on a tab row is `ActivityReadState.activity(row, connected).badge != null` (`app/src/main/java/io/github/yhzion/velo/ui/ActivityReadState.kt:161`); `working` has no badge.
- UiAutomator exports a Compose `selected` toggle as `checked="true"`; do not read `selected` in e2e tests.
- To verify toggle state separately from a badge, count badge-region pixels (accent-color condition) in before and after captures at the same toggle state.
- If the user is using the Fold8 app, verify on an emulator instead of the device and report that. Current `tailscale status`: the Fold8 test device is `z-fold8` (`100.105.97.3`, android, active); `fold8-rex` is a linux peer; the legacy `rex-fold` and `rex-fold-1..4` peers are offline.
- If an emulator instance reports "Existing app preferences differ" or "Boot did not complete", do not wipe it; move to another empty instance.
