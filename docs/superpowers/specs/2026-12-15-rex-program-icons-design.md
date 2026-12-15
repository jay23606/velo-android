# An updatable catalog of Rex program icons

Epic #1011, Wave 0 (#1012). This is the contract for #1019–#1027 and the drawings in #1028–#1031.
It covers program tiles, including Rex block kinds such as `browser`, `aside` and `shell-container`.
The launcher, Dock, menu bar, connection, remote and Settings icons stay separate.

Rex supplies the kinds and the values used to style their cards. Velo chooses the paths drawn on
them. An agent updates the catalog on request in a pull request. The app builds from checked-in
files and never needs a Mac, a catalog service or a scheduled sync.

## Two inputs

| Input | Writer | What a sync can change |
| --- | --- | --- |
| `tools/rex-icons/snapshot/catalog.json`, `provenance.json` beside it | The extractor only | A complete, validated pair from one build |
| `tools/rex-icons/shapes.json` and the Velo drawables it names | People and agents reviewing sources | An explicit map edit for a new kind or a separate drawing or source review. Extraction and generation never rewrite the map or a hand-drawn resource. |

The versioned [catalog schema](../../../tools/rex-icons/schema/catalog.schema.json) and
[shape schema](../../../tools/rex-icons/schema/shapes.schema.json) use JSON Schema Draft 2020-12.
Read UTF-8, reject duplicate keys and non-finite numbers before validation, require `schemaVersion`
1 and reject unknown fields. A changed layout or unknown enum stops extraction for investigation.
Migrate the schema and its readers together before accepting a different format.

### Snapshot

`catalog.json` has three data fields beside `schemaVersion`.

- `definitions` holds every `BlockIconDefinition` in Rex order. Keep all 13 fields, including
  the exact `glyphID`, `title`, `commands` and `isAvailable`. Keep case, spaces, path components
  and the order of commands. An empty array means Rex supplied no extra commands.
- `assetOnly` records the known exception to a one-to-one match. On both builds 2412 and 2417
  the 173 distinct `block-glyph-*` names consist of **172 definitions and one asset-only ID**.
  The entry is `{"glyphID":"placeholder","reason":"asset-only"}`. It has no extracted title,
  commands, availability or colour values. If Rex supplies its definition later, the list is empty.
- `configuration` is the 66-field `BlockGroupIconConfiguration`, including the four fields of
  `reorderAnimation` and the two optional 32-field `lightAppearance` and `darkAppearance` records.
  Keep values at their original precision. Write every Swift optional explicitly, using `null` for nil.

A colour is an integer `0x000000` through `0xFFFFFF` written as a decimal JSON number. Keep its
Display P3 flag and any opacity separate. A gradient keeps all 11 fields, including every stop
and mesh point in source order. Check that stop locations are nondecreasing, that a non-null
`primaryStopIndex` indexes a stop and that mesh gradients have nine corresponding points and
stops. Read `style` to distinguish `linear`, `radial` and `mesh`. Even linear gradients in 2412
have mesh points. Do not clamp the centre to the card. Rex's own radial gradient has a negative
`centerY`. The group gradient supports `linear` and `radial` only.

Extract the set of glyph names from asset metadata. Check uniqueness, disjointness and exact set
equality with `definitions` plus `assetOnly`. Reject any other missing definition, extra definition,
duplicate ID or missing `terminal` fallback. The four `block-silhouette-*` names add no kinds or
shape inputs. Rex artwork, image overrides, captures and asset archives stay out of the snapshot and repository.

Validate `provenance.json` against `catalog.schema.json#/$defs/provenance`. Record `rexVersion` and
`build` as bundle strings, `channel` as `installed`, `stable`, `preview` or `snapshot`, `binarySha256`
and `assetsCarSha256` as lowercase SHA-256 digests of the original files, and `extractorRevision`
as the full Git commit ID of the extractor used. Omit timestamps, machine names and local paths.
Validate both files in scratch space before replacing the snapshot. Roll back both on failure.

### Shape map

`simpleIconsVersion` pins an exact release, initially `16.38.1`. `shapes` is keyed by the exact
glyph ID. Each entry contains one `source`, its `review` state and an `extraCommands` array.
For example, the existing Velo drawing for pi has this entry.

```json
{
  "source": "velo:ic_mark_pi",
  "review": "verified",
  "extraCommands": ["pi-coding-agent"]
}
```

| Source | Review and evidence | Resource under `app/src/main/res/drawable/` |
| --- | --- | --- |
| `simple-icons:<slug>` | `programUrl` points to the program's own site. A proposed match is `unreviewed` until identity and source checks make it `verified`. | Generate `ic_glyph_<id>.xml` only for a verified match. |
| `velo:<drawable>` | `verified`, one of the nine existing Velo drawings enumerated by the schema and credited in NOTICE | Keep the original `<drawable>.xml` and check that it belongs to the program. |
| `drawn:ic_drawn_<id>` | `planned` until the owner approves the drawing. `approved` requires a matching `approval` record and the reviewed path. | Commit `ic_drawn_<id>.xml` with the approval update. |

In resource filenames only, substitute underscores for hyphens in the ID. Check the resulting
name against the source and reject duplicates. Reject resource paths, foreign namespaces and
references to unverified files. A missing map entry, unreviewed candidate or planned drawing
is reported and gets a monogram. A missing **verified** resource, broken approval or source
mismatch is an error. Keep and report obsolete map rows without indexing them. Review them
separately so a disappearance or rename cannot silently transfer a drawing to another program.

Check the pinned Simple Icons package's `LICENSE.md`, `DISCLAIMER.md` and per-icon metadata.
Distinguish an explicit CC0-1.0 entry from the package's CC0 default. Missing metadata does
not establish the underlying brand's licence. Before marking a match verified, record evidence
from the program's site and the upstream source that it is the same product and that no
contrary source restriction was found. A restriction overrides the package default. Exclude
unresolved candidates and non-CC0 sources, including CC BY, CC BY-SA, MIT, Apache-2.0
(including Material Icons) and GPL. Recheck all matches when changing the pin.
A matching name alone would confuse the coding agent Amp with the web framework AMP or Rex's
Delta with the Zed editor. Retain the trademark notice. Git and Neovim get original Velo drawings.

The first map covers the 173 IDs observed in 2412, including `placeholder`. Derive coverage
by source and review state from the actual inputs on each run. Keep the evidence and any
rejections in the source review for that map revision.

## Original drawings and owner review

Draw the program's name, an initial or a symbol for what it does. Design it from the meaning
of the kind. Never trace, copy or closely imitate its logo or Rex's glyph. This includes `rex`.
Keep Rex captures out of the drawing process.

- Use a 24 × 24 viewport and one or two closed, filled paths with `nonZero` or `evenOdd` fill.
  Use the same Android-compatible path data in SVG and VectorDrawable. Use a single tintable
  mask, no stroke-only paths, transforms, fonts, images, filters, scripts or external resources.
- Centre by eye and compare weight and occupied area with several verified CC0 neighbours.
  Check that gaps and counters survive at the 30 dp sidebar face and 18 dp caption face at Medium.
  Enlarge the same path for inspection. Do not make a separate simplified version off the sheet.
- Check contrast in both modes against the composited fill, including a glyph background when
  present. Target at least 3:1 relative luminance contrast across the solid interior of the mark,
  excluding antialiasing. Sample across gradients. Flag a miss on the sheet. If necessary show a
  local light or dark backing under the mask to recover contrast and document the deviation from
  Rex. Keep the snapshot colours intact.

Each drawing leaf sends **one standalone HTML sheet** through the workstation Telegram bot's
default profile with `sendDocument`. Include every original on the sheet with kind ID and title,
coloured and monochrome Rex-style cards at tile size and enlarged, and inline CSS and SVG.
Check the file offline in a browser before sending. #1028 compares four generic and four program
samples with CC0 references. Include reused samples again in their full drawing batches.

Keep a sanitized receipt with the message ID and the SHA-256 of the exact HTML bytes. Post it on
the leaf. Keep bot credentials, chat IDs and the HTML outside the repository. Wait for the owner's
explicit approval before opening or merging a pull request with those shapes, using them or
starting the next drawing step. Record the approval on the issue. A change request requires a
revised sheet, receipt and approval. The controller handles all non-drawing decisions.

For each approved resource store an `approval` object with `issue`, `commentUrl` pointing to
the approval record on that issue, `sheetSha256` and `pathSha256`. Link any earlier #1028 sample approval in the batch
record. Compute `pathSha256` on the sheet and compare it to the drawable. Hash the UTF-8 bytes
of compact JSON containing the ordered list of `[fillType,pathData]` pairs, no trailing newline,
using `nonZero` for SVG `nonzero` or an omitted fill rule and `evenOdd` for `evenodd`. Keep path
whitespace exact. Use only the reviewed paths, viewport and fill rules. Reject additional geometry
or changes under the old receipt. Check the approval issue and sheet digest against the record
during review. The verifier checks the resource digest offline.

## What the app builds

Under `app/src/main/java/io/github/yhzion/velo/ui/icon/`, keep the hand-written types separate
from generated data. Kotlin uses `Int` for RGB, `Double` for source fractions, a nullable type
for each optional, and the schema's field names. Convert to drawing units and `Color` at render time.

| Source | Velo type and file | Contract |
| --- | --- | --- |
| `BlockIconDefinition` | `ProgramIconDefinition.kt` | All 13 fields plus `shape: ProgramIconShape` joined by ID. Keep unavailable definitions, including the shell kinds. |
| `BlockIconGradient`, `BlockIconGradientStop`, `BlockIconMeshPoint` | `IconGradient`, `IconGradientStop`, `IconMeshPoint` and `IconGradientStyle` in `IconGradient.kt` | Preserve coordinates, stop order, flags, opacity where supplied and the primary stop. |
| Shape map | `ProgramIconShape.kt` | `SimpleIcons`, `Velo` and `Drawn` carry a drawable ID. `Placeholder` carries a monogram and needs no drawable. |
| `BlockGroupIconConfiguration` | `TabTileConfiguration.kt` | All 66 fields, nested appearance and reorder types, plus presentation settings and place-specific overrides. Apply the selected appearance over the common defaults, then the local overrides. |
| Catalog lookup | `ProgramIconCatalog.kt` | Index definitions by `glyphID`, and index the separate asset-only entries without manufacturing a Rex definition. Lookups are independent of process detection. |
| Resolved `BlockIconInfo` | `ProgramIconInfo.kt` | Instance ID, z-order, glyph ID, label, shape, placeholder flag, foreground and background, gradients, glyph backing, fill opacity, monochrome state, badge and progress. Use Velo resources in place of image overrides. The generated catalog is immutable for the lifetime of the app. |

A known kind awaiting a shape shows the first letter or digit in its title, uppercased with
`Locale.ROOT`, on its own styled card. Fall back to the ID if needed. The asset-only ID
`placeholder` uses the Velo label “Placeholder”, its own mapped shape when approved and the
`terminal` card style. It adds no command. An unknown or absent glyph uses the `terminal` tile
and keeps any useful program hint for speech. These cases do not create synthetic snapshot rows.

Retain Velo's existing labels where they differ from the snapshot. The overrides are `pi` → “pi”,
`copilot` → “GitHub Copilot”, `node` → “Node.js”, `github` → “GitHub CLI”, `terminal` → “Terminal”
and `bash`, `fish` and `zsh` → their lowercase IDs. `claude` already has the title “Claude Code”
in both measured builds. Use Rex titles for new entries. A monogram never replaces the spoken name.

### Generated files and freshness

`tools/rex-icons/generate.py` reads the validated pair, shape map, pinned package and reviewed
drawables. It writes only these outputs.

| Output | Contents |
| --- | --- |
| `app/src/main/java/io/github/yhzion/velo/ui/icon/ProgramIconDefinitions.kt` | Definitions joined to resource IDs or monograms, asset-only shapes and group defaults. Split large initializer methods into bounded groups. |
| `native/src/rex/ProgramGlyphs.zig` | Command and path index with one resolved ID per normalized key. No artwork or UI colours. |
| `app/src/main/res/drawable/ic_glyph_<id>.xml` | Each verified Simple Icons path, unchanged on a 24 × 24 viewport. Velo and approved original files are checked and indexed only. |

Begin each generated file with a language-appropriate comment such as
`Generated by tools/rex-icons/generate.py from Rex build 2412 and Simple Icons 16.38.1. DO NOT EDIT.`
Resolve command precedence in source order before sorting output. Order generated definitions
by ID, retain nested list order, escape strings for the target language, use stable number formatting
and LF, and include no run-dependent values. Remove stale
outputs only when owned by the generator. Refuse to overwrite a hand-edited file in its namespace.

`tools/rex-icons/verify.py` checks both schemas, provenance, set and reference invariants, normalized
command collisions, program identity evidence, source and approval rules, and the exact path for
each generated logo. Rebuild into a temporary tree and compare the file set and every byte,
including stale and untracked outputs. Only approved source categories can supply drawable paths.
Reject unexpected asset files under `tools/rex-icons/`. Test each failure with a broken fixture.
Run the verifier and its self-tests in pull request CI when its inputs, code or outputs change.

## From a pane to a tile

The [native layer split](../../native-architecture.md#split-of-responsibilities) applies here.
Zig resolves a program once. Kotlin renders the result. The catalog is independent of the Rex
Server version and adds no request to the server.

### Resolution and the wire

Keep `iconHint`, `TabMetadata.agent`, `TabAgent` and the reply rules intact. Match process data
while `invoked_path`, `argv0`, `name`, `path` and `script` are available. Retain the resulting
glyph ID without logging paths, command lines or arguments. Resolve the same program whose
report, window hint or foreground process the tile represents. A specific Node entry script
wins over the interpreter. Velo normalizes login-shell `-`, the `.exe` suffix and Windows path
separators. Keep spaces in names and path components. Test `copilot/npm-loader.js`,
`Delta.app/Contents/MacOS/delta`, `./gradlew`, `-zsh`, `NODE.EXE` and a non-matching near suffix.

Build the command index in the order recovered in #1017.

1. Visit available definitions in source order. Insert each `glyphID` first, then its `commands`
   in order. Fold only ASCII A–Z. Match the longest complete slash-delimited suffix, including
   a match of the whole input. Reversing UTF-8 bytes for a trie is an implementation choice.
2. Keep the first insertion on an equal key. Collapse duplicates for the same kind. In 2412 and
   2417 `shell-container` claims the command `tart` before the `tart` definition. Pin that result
   in a test. A direct glyph lookup of `tart` still returns Tart. Report the overlap and fail on
   a new cross-kind collision or a change of winner until reviewed.
3. Add the Velo aliases below and retain the existing `bash`, `fish` and `zsh` name matches as a
   Velo fallback for those unavailable shells. Apply the same collision checks. All five
   unavailable definitions remain addressable by ID. Do not implicitly index `nu` or `curl`.
   A display match such as `agent` for `cursor` must never authorize a reply, classify a process
   as an agent or change notification policy.

| Kind | Velo `extraCommands` |
| --- | --- |
| `codex` | `codex-cli`, `openai-codex` |
| `copilot` | `github-copilot` |
| `docker` | `docker-compose` |
| `gemini` | `gemini-cli` |
| `kimi` | `kimi-cli` |
| `kiro` | `kiro-cli-chat` |
| `node` | `nodejs` |
| `omp` | `oh-my-pi` |
| `pi` | `pi-coding-agent` (the bare alias as well as Rex's two script paths) |
| `python` | `ipython` |

In `onState` add `glyph` beside `icon` to session tabs, selected windows and blocks, including
minimized blocks. The value is an exact glyph ID or `null` for no match. Keep `icon`'s value,
source priority and omission rules. A tab with `"icon":"nvim"` gets `"glyph":"neovim"`.
The existing `others` array contains strings and nulls. Preserve it and add a parallel
`otherGlyphs` array to carry a glyph for each other pane. The following tab has three other panes.

```json
{
  "icon": "nvim",
  "glyph": "neovim",
  "others": ["gh", null, "docker-compose"],
  "otherGlyphs": ["github", null, "docker"]
}
```

Emit both arrays in the same traversal, with equal length, preserving unknown slots and layout
order and excluding the lead. Omit both for single panes and selected sessions where `windows`
and `blocks` supply those panes. Read missing fields as unknown in Kotlin, tolerate older fixtures
and never shift a later pane into an unmatched slot. Exercise full snapshots and patches, parked
cores, selected and other sessions, minimized panes and changes of focus. Check every pre-migration
`tileBrand()` alias against the generated resolver.

### Presentation

`TabTileLook` carries `ProgramIconInfo` for the face and each layer. Pass `TabTileConfiguration`
to `TabTile` in the sidebar, activity rows, overview, captions, wheel, stash, minimized panes and
gallery. When a different pane's report is promoted, use that pane's glyph as well as its activity.
Keep the order, pane count, progress pie, unread state, semantics, `byFace` layout and
`tab-tile-*` tags, including `-face`, `-logo`, `-letter`, `-layer-N`, `-badge`, `-pane-count` and
`-pie`. Preserve the four-layer limit and count from five in Velo's stack override. Rex's group
default of ten stays in the snapshot. Remove `TileBrand`, `tileBrand()` and the hard-coded fills
when the last caller switches.

Offer two searchable preferences under Appearance. `tabIconColorMode` defaults to `always`.
`activePanes` colours the focused pane of the shown tab, `activeTabs` all panes of the shown tab,
and `never` none. Evaluate the pane independently on each layer and promoted face. `shellIconTheme`
uses default artwork colours, theme background and foreground, or theme accents for shell kinds.
Monochrome takes precedence and uses theme colours, `monochromeGlyphOpacity`,
`monochromeCardGradient` and `cardFillOpacity`. Persist both settings across restart and folding.
Leave `tabIconTintMode` and `tabIconPalette` to the existing theme, `storedTabIconCount` to
Velo's fixed layout and `bouncesTabIcons` to motion preferences. `showsNotificationProgramIcons`
belongs to OS notifications, outside this tile renderer.

### Fidelity checks for #1025

Apply the captured fill and foreground gradients, glyph backing and opacity. Draw the configured
group gradient, highlight, border, inner stroke and shadow, outer and contact shadows and rim.
Preserve the source values. Document the following Android approximations in the comparison.

- Convert Display P3 to sRGB in one colour function, clipping only at the output gamut.
- For a mesh, interpolate the active coloured points over the specified background in a cached
  raster at the drawing resolution. Record the interpolation used. For a glyph backing, use
  Velo's own mask. Never use an upstream silhouette.
- Composite `softLight`, `overlay` and `plusLighter` in an isolated layer using Compose
  `Softlight`, `Overlay` and `Plus` where supported. Compare the composited result, including
  any backend fallback. Keep `normal` as source-over.
- Approximate bounce and ripple with the source duration, scale, damping and attention scope.
  Respect reduced motion and keep the accessible status and badge even with motion disabled.

Capture a settled Rex tile and a Robolectric tile at a recorded face size, backing scale, surface,
appearance, mode and state. Use at least ten kinds, including `claude`, `codex`, `omp`, `terminal`,
`docker`, `rex` (radial), `crush` (mesh), `gemini` (foreground mesh), `moon` (glyph backing)
and `podman`. Include monochrome, a split stack and the smaller caption size. Convert both
captures to sRGB and compare at a common density with known face bounds. Keep Mac captures
and any derived masks outside the repository. Report numbers per pair.

| Measurement | Acceptance per pair |
| --- | --- |
| Card edges, corner radius, layer offsets and glyph viewport centre | Within 1 logical pixel after normalizing scale. Compare placement, excluding the different contours of the two drawings. |
| Interior card colours | Exclude the union of glyphs, decorations and a one-pixel antialias band. Per pixel take the largest absolute RGB channel difference on a 0–255 scale. Median ≤ 8 and 95th percentile ≤ 20. For mesh fills use ≤ 16 and ≤ 36 respectively. |
| Rim, highlight, shadow and glyph backing | Compare exposed samples on matching edges or backing interiors. Peak positions within 1 logical pixel and channel differences ≤ 24. Record missing samples and add a suitable pair. |

Check foreground tints and gradient stops against the converted source in unit tests. Compare
motion separately from static renders. List observed exceptions and their causes. Keep the
thresholds fixed across runs. Velo's own reference gallery may contain only approved resources.

## Updating the catalog

Version the on-demand skill at `.agents/skills/rex-icon-sync/SKILL.md`. Include “sync Rex icons”
in its description. `.omp/` is ignored. The skill invokes the tools and opens a pull request.
The controller reviews and integrates it separately.

1. Start an isolated worktree from `origin/main`. Default to an installed `/Applications/Rex.app`
   on a Mac over SSH. Alternatively select `stable`, `preview` or `snapshot` and read the arm64
   DMG enclosure from `https://blob.superlogical.com/public/rex-app/<channel>-arm64/appcast.xml`.
   Check the downloaded build and its identity before extraction. Keep the DMG and bundle off-tree.
2. Compare the target build and both file digests with provenance. If the snapshot is valid and
   they match, report no change and stop without writing or opening a pull request.
3. Run the extractor under `tools/rex-icons/extract/` into scratch space. Validate the pair, compare asset names and
   publish only the complete pair. Diff by ID, reporting additions, removals, possible renames,
   titles, availability, commands, both gradients, colours, backing and configuration by field.
   Keep possible renames explicit until confirmed. An identical catalog with a new build still
   has a provenance change.
4. For a new kind, propose a same-program CC0 candidate as `unreviewed` in a separate map edit.
   Verify its source before promotion. If none qualifies, leave the monogram and list “needs a
   drawing”. Drawings have their own review and pull request.
5. Run `generate.py` and `verify.py`. Include coverage, source changes, missing shapes and all
   resolved collisions in the report. Update NOTICE for changes to distributed sources and add
   an Unreleased item to CHANGELOG.md when the user sees a difference. Otherwise apply
   `skip-changelog`. Run the affected tool, Android and native tests.
6. Review the diff against the allowed files, commit it and open a pull request with the target
   and baseline versions, hashes, diff report, exceptions and check results. The skill never merges.

On failure, report the failing step and diagnostic. Discard only scratch outputs, restore the
previous complete inputs and generated set if publication started, and never commit a partial
update. Unmount a downloaded image on every exit. Preserve all unrelated changes.

### Example update

Suppose a later build adds a `new-tool` kind with a verified CC0 match and changes one colour
on `docker`. The agent records the new match and reports both changes. Only these files change
in the pull request.

- `tools/rex-icons/snapshot/catalog.json` and `tools/rex-icons/snapshot/provenance.json`
- `tools/rex-icons/shapes.json` for the new match
- `app/src/main/java/io/github/yhzion/velo/ui/icon/ProgramIconDefinitions.kt`
- `native/src/rex/ProgramGlyphs.zig`
- `app/src/main/res/drawable/ic_glyph_new_tool.xml` and every previously generated
  `ic_glyph_*.xml` for the build number in its header. Existing path data remains byte-identical.
- `NOTICE` and `CHANGELOG.md`

Without a verified match there is no new drawable or source credit. The new kind still resolves
and renders a monogram. An unchanged build produces no second diff. A clean regeneration must
reproduce the whole committed set before the update is ready.
