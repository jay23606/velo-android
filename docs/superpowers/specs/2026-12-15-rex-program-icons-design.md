# An updatable catalog of Rex program icons

Epic #1011, Wave 0 (#1012). This is the contract for #1019–#1027 and the drawings in #1028–#1031.
It covers program tiles, including Rex block kinds such as `browser`, `aside` and `shell-container`.
The launcher, Dock, menu bar, connection, remote and Settings icons stay separate.

Rex supplies the kinds and the values used to style their cards. Velo chooses the artwork for
each kind. An agent updates the catalog on request in a pull request. The app builds from checked-in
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
Migrate the schema and its readers together before accepting a different format. Run
`python3 -m unittest discover -s tools/rex-icons/schema` with Python's `jsonschema` 4.18 or later
to check the contract independently of a snapshot.

### Snapshot

`catalog.json` has three data fields beside `schemaVersion`.

- `definitions` holds every `BlockIconDefinition` in Rex order. Keep all 13 fields, including
  the exact `glyphID`, `title`, `commands` and `isAvailable`. Keep case, spaces, path components
  and the order of commands. An empty array means Rex supplied no extra commands.
- `assetOnly` records the known exception to a one-to-one match. On both builds 2412 and 2417
  the 173 distinct `block-glyph-*` names consist of **172 definitions and one asset-only ID**.
  The entry is `{"glyphID":"placeholder","reason":"asset-only"}`. Keep the separately resolved
  `BlockIconInfo` fallback out of the definition fields. If Rex supplies a definition for this
  ID later, remove the asset-only entry.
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
duplicate ID or missing `terminal` definition. The four `block-silhouette-*` names add no kinds or
shape inputs. Rex artwork, image overrides, captures and asset archives stay out of the snapshot
and repository.

Validate `provenance.json` against `catalog.schema.json#/$defs/provenance`. Record `rexVersion` and
`build` as bundle strings, `channel` as `installed`, `stable`, `preview` or `snapshot`, `binarySha256`
and `assetsCarSha256` as lowercase SHA-256 digests of the original files, and `extractorRevision`
as the full Git commit ID of the extractor used. Omit timestamps, machine names and local paths.
Validate both files in scratch space before replacing the snapshot. Roll back both on failure.

### Shape map

`simpleIconsVersion` pins an exact release, initially `16.38.1`. `shapes` is keyed by the exact
glyph ID. Each entry contains one `source`, its `review` state and an `extraCommands` array.
Use the publisher's original brand SVG for the same program whenever its terms allow program
identification and redistribution in Velo and its repository, including use with attribution.
When no eligible official SVG is available, consider a permitted publisher PNG or Simple Icons
match and record why the SVG was unavailable in `conditions`. Next check for a suitable existing
Velo drawing. Otherwise plan an original drawing subject to a recorded design decision. A converter limitation
does not make a permitted publisher SVG unavailable. Keep that source through conversion. Never
source artwork from Rex.

| Source | Review and evidence | Resource |
| --- | --- | --- |
| `upstream:<slug>` | The program's official SVG, or a permitted publisher raster fallback, pinned by file URL and digest | `ic_glyph_<id>` |
| `simple-icons:<slug>` | A fallback from the pinned package, verified against the program and the rights for this artwork | `ic_glyph_<id>` |
| `velo:<drawable>` | `verified`, one of the existing Velo drawings enumerated by the schema and credited in NOTICE | Keep `<drawable>.xml` and check its identity. |
| `drawn:ic_drawn_<id>` | `planned` until the drawing has a recorded decision. `approved` requires a matching `approval` record and the reviewed path. | Commit `ic_drawn_<id>.xml` with the approval update. |

In Android resource names only, replace hyphens in the ID with underscores. Check for collisions,
including all variant suffixes. Reject foreign namespaces and paths in resource names. A missing
row, `unreviewed` logo candidate or `planned` drawing is reported and gets a monogram. A missing
verified source, broken approval or hash mismatch stops generation. Report obsolete rows without
indexing them. Review them separately so a rename cannot silently transfer a logo to a new owner.

The first map covers the 173 IDs observed in 2412, including `placeholder`. Derive coverage
by source and review state from the actual inputs on each run. Keep the evidence and any
rejections in the source review for that map revision.

### Official sources and permitted rendering

A candidate has `source`, `programUrl`, `review: "unreviewed"` and `extraCommands` only. Before
setting `review` to `verified`, check the exact product and publisher, the licence covering the
artwork and any separate brand or trademark terms. A package default, a code licence alone or a
matching name is insufficient. For example, the coding agent Amp and the web framework AMP
are different products. For Simple Icons, check its pinned metadata and disclaimer against the
upstream permission and recheck every affected row on a version change.

- Pin the exact SVG or PNG at `artworkUrl` with `artworkSha256` over its unmodified bytes.
  Keep the program's own site in `programUrl`. A versioned source or release URL is preferable.
  If the publisher supplies the SVG only in a ZIP, set `artworkUrl` to that ZIP, `archive.sha256`
  to its digest and `archive.member` to the exact relative SVG name. Read only that regular member.
  Reject duplicate names or unsafe paths. `artworkSha256` still covers the uncompressed SVG.
  Pin each official variant the same way, including its archive when applicable. Reject variants
  unless the author, licence, notices and terms match the primary artwork.
- Record the work's `title`, credited `author`, `license` (an SPDX identifier or a documented
  `LicenseRef-…` for custom terms), `licenseUrl`, `changes` (“None” if unchanged) and `notices`
  (an array, empty when none apply). Record separate brand rules at `termsUrl` when applicable.
  Summarize the permission and restrictions in `conditions`. Include identification, redistribution,
  clear space, minimum size, modifications, attribution and share-alike requirements as applicable.
  Preserve the publisher's original units and their interpretation in `conditions`. Use positive
  `minWidthDp` or `minHeightDp` for logical limits and `minWidthPx` or `minHeightPx` for explicit
  device-pixel limits. Use both when both apply. Do not guess the density behind “px” or apply
  print-only limits to screens. Resolve ambiguous units before relying on the mark.
  Check the fitted visible artwork bounds, excluding outer clear space, for each variant at every
  supported size and density. Compare logical limits in dp and pixel limits against actual device
  pixels. A large card or a 4× diagnostic render cannot satisfy a minimum for a smaller mark.
  Use the full painted geometry after transforms and clipping for these limits. Include
  intentional translucent parts. Exclude shadows, supporting plates and outer padding when
  measuring an inner symbol. Follow the publisher's definition of the mark. Check the result
  against a high-resolution render. Do not reuse the half-alpha mask from the optical test
  or transform a whole bounding rectangle in place of its paths. For example, Tailscale's
  five lighter dots still count towards the full nine-dot square. All three Nix variants
  must measure the same six polygons, including the version with rotated paths.
- CC0, attribution, share-alike and other licences can qualify. Record any adaptation and satisfy
  the applicable distribution and share-alike terms. Keep artwork licences distinct from Velo's
  MIT licence. If rights, display constraints or required notices cannot be established and
  honoured, keep the candidate inactive or choose an eligible alternative.

Use the official [Git](https://git-scm.com/community/logos) and [Neovim](https://neovim.io/)
SVGs. Both publishers credit Jason Long under CC BY 3.0. Apply the terms and attribution of
the exact files selected. The previous Simple Icons Neovim entry in NOTICE describes a different
source. Leave the existing credit in place until that asset is replaced.

The renderer honours `treatment` in every theme and colour mode, including shell overrides.

| `treatment` | Allowed presentation |
| --- | --- |
| `original` | Preserve the primary SVG, proportions and supplied colours. Use verified publisher variants or the explicitly documented licensed neutral treatment below. |
| `monochrome` | Use the publisher's supplied single-colour version as provided in both modes. |
| `tintable` | Apply the card foreground, gradient or theme tint only when the recorded terms permit those changes. |

For `original` only, choose by the effective **local background behind the mark**, including
any gradient, shading or backing. The surrounding app theme alone cannot determine the variant.

- In colour mode use the primary artwork by default. When the publisher supplies an
  `onDark` edition, use it on dark backgrounds and the primary on light backgrounds.
  Either edition can be single-colour or multicolour.
- Independently, supply either `mono`, both `monoOnLight` and `monoOnDark`, or none.
  `monoOnLight` is dark artwork for a light background. `monoOnDark` is light artwork for
  a dark background. A single `mono` file is a candidate only where its own ink contrasts.
  Use a neutral alternate in monochrome. If none fits, use an explicitly permitted neutral
  rendering or a neutral monogram. Never fall back to a coloured mark in monochrome.
- On a colour card where the full-colour mark blends into the background, use an official
  monochrome alternate if permitted. Check the complete composite for contrast in every case.
  If no single variant works over the background, try a permitted backing and recheck.

Check the paints in the file and each resolved theme. A filename cannot establish that a
variant is monochrome. Reject a second ink in a single-ink role. Preserve the publisher's
shading and transparency. Enforce any narrower use conditions before choosing a variant.
Represent such exceptions in tested selection rules keyed to the reviewed ID, variant and
artwork digest. Do not parse free-form credit text at runtime. For example, Kimi’s white
`k-only-color.svg` is for a contrasting coloured background. On a neutral surface select
the matching black or white K with the blue accent in colour mode. In monochrome use a monogram.
Test both choices and reject unreviewed changes to the pinned variant.
Test a white-only alternate on white and a black-only primary on black in both modes.
Neither can be placed directly. A permitted backing must pass the contrast checks,
including at the smaller size. Re-evaluate the mark against the backing itself.

For a single-colour path without an embedded palette, `colorHex` may specify an explicitly permitted
fixed RGB colour in `original` or `monochrome` mode. Never apply arbitrary tint, desaturation,
cropping or path simplification to restricted marks. Prefer an allowed backing and keep clear
space. If a mark cannot be used at tile size, fall back to the monogram and report the reason.

The [approved treatments](../../../tools/rex-icons/SOURCE_AUDIT.md#approved-presentation)
apply to the exact digests in the shape map. Keep the original master. For Neovim replace
only the three path fills in monochrome. For PHP omit the oval and outlines from the display
and render the original letter paths as a tint mask. Log and credit both adaptations.
Neutralize only permitted near-black casts such as Git's supplied monochrome ink.
A restriction that rules out a neutral version requires a monogram in monochrome.
Evaluate channel equality on actual pixels, including the card, backing and mark.

### Offline credits

In the “Program logos” section of `NOTICE`, publish the title, author, primary and all variant
source URLs, licence name and URL, changes, applicable notices and any required credit or
share-alike statement. Include the publisher's conditions and links as required. Keep the trademark
and non-endorsement notice. Bundle additional required texts under `licenses/artwork/` and list them in
`OpenSourceLicenses.kt`. Reuse Settings > About > Open source licenses > Artwork, where
`copyNotices` makes `assets/notices/NOTICE` and `assets/notices/third-party/` available offline.
Keep the section heading discoverable by `noticeSection`. Label the artwork entry accurately
when it includes more than Simple Icons.

Describe technical conversions, including rasterization, in `changes` and the shipped credit.
The source plan can say “None” for unmodified masters. In the import or update PR, record
each chosen conversion and any tinting before shipping. Check the generation report against
these records. Reject “None” for a transformed output.
Where the licence requires corresponding source, provide the precise source revision, any changes
and required build materials by an allowed distribution method. Test source availability for the
released version and include any required offer or instructions. A credit alone cannot discharge
a source obligation. Leave the mark inactive if a required term cannot be met.

Test the shipped source list and credit fields against the map, including Git, Neovim, applicable
modifications and required notices. Extend `BrandIconsTest` and `OpenSourceLicensesTest`. Exercise
the offline path to the artwork text, including any additional licence files. Verify the packaged
bytes with `.github/scripts/verify-apk-notices.py` against the APK's own commit. Ship a resource
and all its required credits together.

## Whole-catalog consistency

Run the #1028 preflight **before drawing**. Freeze a control panel of at least six verified
primary publisher SVGs covering solid, open, curved, angular and wide marks. Record the IDs,
source hashes, fitted glyph viewport, card settings, renderer and mixed grid order for each
review baseline. Keep the controls fixed through revisions. Replace a changed control only in
a new documented baseline. This is a controller check. Originals need the design record below.

1. **Build the contact sheet.** Include every ID exactly once per ordinary state, mixing sources
   in the same order. At Medium, fit each face into its 30 dp sidebar or 18 dp caption slot on light
   and dark surfaces, each in colour and monochrome. That gives eight cells per ID, 1,384 for
   173 IDs. Add selected rows, status badges and mixed split stacks, including the count at five.
   Use the centred geometry in Presentation and the same treatment rules for all sources.
   Honour each logo's permitted variants, proportions, minimum size and clear space. Mark
   pending slots explicitly in the preflight.
2. **Measure the mark alone.** At 4× rasterize the fitted mark on transparent pixels in
   the common square glyph slot (15 dp sidebar, 8.75 dp caption). Exclude backing, card,
   shadows and decorations. Let `A` be slot area in raster pixels, `a` alpha in [0, 1] and
   `w` and `h` the width and height of the ink bounds at `a >= 0.5`. Flag empty masks or bounds.
   Record raw extent `sqrt(w × h / A)` and mass `sqrt(sum(a) / A)`. Multiply each statistic by
   `sqrt(max(w,h) / min(w,h))` before comparison. Adjusted extent is the longest ink axis
   divided by the slot side. Use the same-size median of all controls for adjusted extent.
   Record the unadjusted aspect `max(w,h) / min(w,h)` and fitted short side in dp. Flag an
   aspect outside the frozen controls' range at that size or a short side below `4 / 8.75` of
   the slot. A centred 10:1 mark with median density can pass adjusted extent and mass but
   must flag at 18 dp because its short side is only 0.875 dp against the 4 dp floor.
3. **Compare like densities.** On the first primary mark at 4× sidebar size, assign each ID to
   a density cohort by `sum(a) / (w × h)`, open below 0.35 and dense at or above 0.35.
   Require at least two controls per cohort. Freeze assignments across sizes, variants and
   revisions. Flag a crossing and keep the original comparison group. Compare adjusted mass
   to the same-size control median within that cohort. Apply the checks to the controls too.
   Flag an adjusted extent ratio outside 0.80–1.20, an adjusted mass ratio outside 0.70–1.30
   or an alpha-weighted centroid `sum(a × pixelCentre) / sum(a)` more than 6% of the slot side
   from centre on either axis. Never distort a logo to meet a number.
4. **Check local contrast.** Test each supported display density and a 1× baseline.
   A supersampled reference alone cannot establish runtime contrast. For each solid-interior
   pixel compare the final colour with the same pixel rendered without the tested layer, retaining
   every layer underneath. Exclude antialiased fringes. For a stroke with only partial coverage,
   test the actual composited colour at peak coverage. Require at least 50% coverage and 3:1
   contrast there. A one-unit black stroke in a 24-unit viewport fits to about 0.365 dp in the
   caption. It must fail at 1× on white even if it passes at 4×.
   Test an opaque artwork plate against the card or backing, then the identifying foreground
   against that plate. A whole multicolour mark against the bare card is diagnostic
   only. Test all layers, including transparent cutouts against adjacent painted areas.
   For inseparable artwork require local samples across identifying edges and an explicit
   disposition. With a white card, white on a blue (`#0000FF`) plate must pass and black on a
   black plate must fail even when the plate stands out. Run both fixtures through the
   same rendering, compositing and sampling code used for the real marks. Check all control
   states as well as candidates. Bind any pilot exception to the exact variant, layer, size
   and observation. Derive published values from the measurements. A pilot exception grants
   no shipping approval. Using linearized sRGB luminance, compute
   `(lighter + 0.05) / (darker + 0.05)`. Report the minimum and fraction below 3:1 per ID,
   state, density and layer. Flag any miss or empty sample. Try permitted variants or backings and document
   exceptions. Keep the snapshot intact.
5. **Check identifying details.** Name the distinguishing dots, strokes, counters and gaps per
   ID on a reference rendered at 4× target resolution or higher from the original vector or
   native source. Compare undecorated renders at each target size and density against that
   coverage, including the subpixel alignments used by the layout. Each named feature must
   retain at least one matching pixel with ≥50% feature coverage, or ≥50% exposed underlying
   layer for a hole or gap. Require local contrast of at least 3:1 against its neighbour,
   open gaps and distinct components. A 0.5 dp hole at 1× must fail even with no badge.
   Use a monogram while a distinguishing detail is lost.
6. **Stress every ID.** Check the states each caller can show. Minimized rows and zoomed
   captions force one pane. Unzoomed captions pass through the tab's pane count. Exercise
   `TabTile` with five panes, the unread dot and stacked layers at both sizes, including 18 dp.
   Compare actual masks before and after compositing, including rings and strokes. Require
   zero logo occlusion. Report worst overlap and minimum clearance per ID. Check that strokes
   survive at runtime pixel size. A fixture that hides a distinguishing dot must fail even if
   the lost area is small. Adjust decoration placement to preserve the mark, reserved space,
   readable count, state and semantics. Check the progress pie separately when it replaces the logo.
7. **Inspect at 1×.** Read the mixed grid first without labels, then with IDs and titles.
   Check the visual family of the generic drawings and the full set, confusing pairs, lost
   counters, fused gaps, clipping and overlap with decorations. Use enlarged views for diagnosis
   only. Record each affected ID, state, measurements, reason and correction or justified
   exception. Averages cannot clear a flag.

Fail the complete-set check for missing or unapproved artwork, a wrong source, altered logo
geometry, lost distinguishing details, incorrect counts or states, or unresolved flags. During
preflight list pending work without treating a monogram as a completed mark. Repeat after every
asset, layout or rendering change and every re-sync. Label HTML results as estimates. Repeat
on actual Android renders and record the environment. Check the artwork against its publisher
SVG separately from the Rex card comparisons and tolerances in #1025.

## Original drawings and design decisions

Draw the program's name, an initial or a symbol for what it does. Design it from the meaning
of the kind. Never trace, copy or closely imitate its logo or Rex's glyph. This includes `rex`.
Never use any Rex artwork as a design source or comparison reference.

- Use a 24 × 24 viewport and one or two closed, filled paths with `nonZero` or `evenOdd` fill.
  Use the same Android-compatible path data in SVG and VectorDrawable. Use a single tintable
  mask, no stroke-only paths, transforms, fonts, images, filters, scripts or external resources.
- Check each original in the mixed grid above. Enlarge the same path for inspection.
  Do not make a separate simplified version off the sheet.
- After designing each original, compare it privately with a lawful public brand reference for
  that program when available. Record the reference or “no known comparison”, the decision and
  one concrete reason per ID. Reject a close imitation, including a lightly altered silhouette.
  Keep comparison materials out of the app and repository.

Each drawing leaf sends **one standalone HTML sheet** through the workstation Telegram bot's
default profile with `sendDocument`. Include every original on the sheet with kind ID and title,
coloured and monochrome Rex-style cards at tile size and enlarged, and inline CSS and SVG.
Check the file offline in a browser before sending. #1028 compares four generic and four program
samples with permitted reference logos. Include reused samples again in their full drawing batches.

Keep a sanitized receipt with the message ID and the SHA-256 of the exact HTML bytes. Post it on
the leaf. Keep bot credentials, chat IDs and the HTML outside the repository. The owner
[delegated decisions for the remaining batches](https://github.com/yhzion/velo-android/issues/1011#issuecomment-7747935733)
after approving #1028 sheet 03. The controller records each decision on its issue and proceeds
without waiting for a reply. A changed path requires a new sheet, receipt and decision.
Do not represent a delegated decision as personal owner review.

For each approved resource store an `approval` object with `issue`, `commentUrl` pointing to
the approval record on that issue, `sheetSha256` and `pathSha256`. Link any earlier #1028 sample
approval in the batch record. Compute `pathSha256` on the sheet and compare it to the drawable.
Hash the UTF-8 bytes of compact JSON containing the ordered list of `[fillType,pathData]` pairs
without a trailing newline. Use `nonZero` for SVG `nonzero` or an omitted fill rule and `evenOdd`
for `evenodd`. Keep path whitespace exact. Use only the reviewed paths, viewport and fill rules.
Reject additional geometry or changes under the old receipt. Check the approval issue and sheet
digest against the record during review. The verifier checks the resource digest offline.

## What the app builds

Under `app/src/main/java/io/github/yhzion/velo/ui/icon/`, keep the hand-written types separate
from generated data. Kotlin uses `Int` for RGB, `Double` for source fractions, a nullable type
for each optional, and the schema's field names. Convert to drawing units and `Color` at render time.

| Source | Velo type and file | Contract |
| --- | --- | --- |
| `BlockIconDefinition` | `ProgramIconDefinition.kt` | All 13 fields plus `shape: ProgramIconShape` joined by ID. Keep unavailable definitions, including the shell kinds. |
| `BlockIconGradient`, `BlockIconGradientStop`, `BlockIconMeshPoint` | `IconGradient`, `IconGradientStop`, `IconMeshPoint` and `IconGradientStyle` in `IconGradient.kt` | Preserve coordinates, stop order, flags, opacity where supplied and the primary stop. |
| Shape map | `ProgramIconShape.kt` | `SimpleIcons` and `Upstream` carry a primary drawable ID, treatment, optional fixed colour, size limits and optional official variant IDs. `Velo` and `Drawn` use local drawables. `Placeholder` carries a monogram. |
| `BlockGroupIconConfiguration` | `TabTileConfiguration.kt` | All 66 fields, nested appearance and reorder types, plus presentation settings and place-specific overrides. Apply the selected appearance over the common defaults, then the local overrides. |
| Catalog lookup | `ProgramIconCatalog.kt` | Index definitions by `glyphID`, and index the separate asset-only entries without manufacturing a Rex definition. Lookups are independent of process detection. |
| Resolved `BlockIconInfo` | `ProgramIconInfo.kt` | Instance ID, z-order, glyph ID, label, shape, placeholder flag, foreground and background, gradients, glyph backing, fill opacity, monochrome state, badge and progress. Use Velo resources in place of image overrides. The generated catalog is immutable for the lifetime of the app. |

A known kind awaiting a shape shows the first letter or digit in its title, uppercased with
`Locale.ROOT`, on its own styled card. Fall back to the ID if needed. When Velo cannot identify
a process, retain the `terminal` tile and any useful program hint for speech.

Rex's direct ID lookup has a different fallback. In both builds #1017 resolved a separate
`BlockIconInfo` for `placeholder` and missing IDs. Use the label “Block”, `isPlaceholder = true`,
opaque sRGB `#6B7280`, white foreground and `cardFillOpacity = 1`, with no gradients or glyph
backing. Use the mapped shape once approved and a “B” monogram until then. This fallback adds
no command, definition title or availability flag. Test it separately from process detection.

Retain Velo's existing labels where they differ from the snapshot. The overrides are `pi` → “pi”,
`copilot` → “GitHub Copilot”, `node` → “Node.js”, `github` → “GitHub CLI”, `terminal` → “Terminal”
and `bash`, `fish` and `zsh` → their lowercase IDs. `claude` already has the title “Claude Code”
in both measured builds. Use Rex titles for new entries. A monogram never replaces the spoken name.

### Generated files and freshness

`tools/rex-icons/generate.py` reads the validated pair, shape map, pinned package, verified
upstream files and reviewed drawables. Verify the SHA-256 of each pinned asset before converting
or copying it. Keep downloads and caches outside the repository. The generator writes these outputs.

| Output | Contents |
| --- | --- |
| `app/src/main/java/io/github/yhzion/velo/ui/icon/ProgramIconDefinitions.kt` | Definitions joined to resource IDs or monograms, asset-only shapes and group defaults. Split large initializer methods into bounded groups. |
| `native/src/rex/ProgramGlyphs.zig` | Command and path index with one resolved ID per normalized key. No artwork or UI colours. |
| `app/src/main/res/drawable/ic_glyph_<id>.xml` | Permitted vector conversions, including the unchanged path on a 24 × 24 viewport for Simple Icons. Keep the official proportions, groups and colours. |
| `app/src/main/res/drawable-nodpi/ic_glyph_<id>.png` | Byte-for-byte copies of verified publisher PNGs. Pin binary provenance in the map. |
| `app/src/main/res/drawable-<density>/ic_glyph_<id>.png` | Lossless renders of the pinned SVG when a vector cannot reproduce it. Keep these distinct from publisher PNGs. |

Visit the primary artwork first, then `onDark`, `mono`, `monoOnLight` and `monoOnDark`.
Use resource suffixes `_on_dark`, `_mono`, `_mono_on_light` and `_mono_on_dark` respectively.
Within an ID share a drawable across modes only for identical verified bytes **and** equivalent
resolved rendering. A primary and `monoOnLight` can share a resource. Retain all roles and
source links in the map and credits. Never merge different paint states from one source hash.

#### Static SVG input

Disable network access, external resolution and code execution throughout parsing, conversion
and rendering. Accept only validated static SVG and CSS with bounded resource use and local
fragment references. Reject scripts, event handlers, custom entities, DTDs, external content,
unresolved styles and ambiguous structures. Reject embedded content except for the two Fish
images below. Treat predefined XML text escapes inside inert metadata only as text. Never load
raw active SVG into a preview.

Allow exactly two audited preprocessing cases **before XML parsing**. Verify the whole original
file against its map pin and a separate, fixed list of audited SHA-256 values. Reject changed
pins and test altered headers and payloads. Never fetch a DTD or resolve a declared entity.

- Only for `pnpm` (primary, `onDark`) and `rclone` (primary, `monoOnLight`, `monoOnDark`),
  remove exactly one literal prolog line
  `<!DOCTYPE svg PUBLIC "-//W3C//DTD SVG 1.1//EN" "http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd">`.
  Accept no internal subset, identifiers other than this literal, or second declaration.
- For the pinned Bash Illustrator exports discard the exact inert header bytes, including the
  known namespace aliases. Validate the entire `switch` and remove only the non-rendering PGF
  editor branch and its matching metadata payload. Never interpret the payload. Check the
  rendered fallback against a separately pinned publisher PNG.

Apply the same static checks after preprocessing. No `foreignObject`, DTD or custom entity
reference may reach a parser or renderer.

#### Fish CRT logo

Only **after secure XML parsing**, allow two static PNGs in the verified `fish` source
`Terminal_Logo_CRT_4.svg`. Require the map pin and this exact original SHA-256
`19d4cefc94893d8f49f6eb86f0b67f5b1d548e1c4d57a575d8aa32a1af9397ae`.
Require each case-sensitive `image` ID once. Check decoded file length and SHA-256 before
decompressing either image.

- `image1` inside the mask, 649 bytes, 106 × 360, 8-bit greyscale (`L`),
  `28afc2ff9d6579f946a1079ede32341fec593bd8df5a84eab830cfb890e319b6`.
- `Image` in the artwork, 4,123 bytes, 170 × 76, 8-bit per channel RGBA,
  `2e72c20d79fa9ad782be3aa59426eaeeedcc9e81c4340ac1d36a62ef6437a3f1`.

Accept only the pinned `xlink:href` values with the literal `data:image/png;base64,` prefix,
one space and canonical, length-bounded Base64. Validate PNG signatures, chunk lengths and CRCs,
the expected single frame, dimensions and channel types. Reject trailing data. Limit decoded
pixel buffers to 38,160 and 51,680 bytes respectively. Reject any other image, data URI or
nonlocal reference. Pass only the sanitized scene with validated in-memory pixels to the
offline rasterizer, with no URI loading. Preserve the 600 × 600 viewport, all 47 paths and
both image layers. Test that removing either layer or changing either payload fails.

#### Conversion and equivalence

Preserve the intrinsic viewport, `viewBox` origin, aspect ratio, alignment and intentional
padding. Without a `viewBox` derive the viewport from unambiguous absolute dimensions, respecting
the declared units. Reject unresolved dimensions. Do not crop to ink bounds or force a square.
Resolve inherited styles, variables and paint in each permitted local background context.
For embedded `prefers-color-scheme` generate both static variants from the same pinned SVG.
Select by local background just as for `onDark`. Preserve all seven Netlify paths, its
`#05BDBA` lines and the centre dot (`#014847` on light, white on dark). A converter returned
only the centre path without diagnostics in the #1028 preflight. Test both variants.

Prefer a faithful VectorDrawable. When filters, masks, patterns or other features cannot be
represented, render the **same pinned SVG** offline with a pinned static renderer to deterministic
lossless RGBA PNGs. Preserve transparency. Size each output for the largest fitted viewport
at its target densities. Verify density selection and avoid upscaling on supported devices.
Record input and output SHA-256, source role, resolved paint state, conversion method, viewport,
pixel dimensions, density, tool versions and executable or environment digests with the generation
report. Verify repeatable bytes. Keep downloaded inputs and temporary files out of the repository.

Check every compiled output, including conversions with no warnings. Compare an independent
reference render of the validated publisher source with the actual Android resource at tile sizes
and enlarged, in each paint state on the same transparent viewport. Check aspect ratio, bounds,
alpha-mask overlap, interior colour and opacity, gradients, masks, counters and named details.
Allow only edge antialiasing differences. Missing paths, effects, transforms or styles fail even
if aggregate overlap is high. A compiler preview is diagnostic only. Do not accept a failed
conversion or substitute another source. Velo and approved original files are checked and
indexed only. Keep binary outputs free of generated text headers.

Begin each generated text file with a language-appropriate comment such as
`Generated by tools/rex-icons/generate.py from Rex build 2412 and Simple Icons 16.38.1. DO NOT EDIT.`
Resolve command precedence in source order before sorting output. Order generated definitions
by ID, retain nested list order, escape strings for the target language, use stable number formatting
and LF, and include no run-dependent values. Remove only stale outputs owned by the generator.
Refuse to overwrite a hand-edited file in its namespace.

`tools/rex-icons/verify.py` checks both schemas, provenance, set and reference invariants, normalized
command collisions, identity evidence, source and approval rules, credits, treatment and the
expected vector, rendered PNG or byte copy from each pinned source. Rebuild into a temporary
tree and compare the file set and every byte, including stale and untracked outputs. Accept only resources
linked to verified logos, existing Velo drawings or approved new drawings.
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

Use the existing square face slot of width `W` in Velo board units (1 dp at Medium).
Centre the horizontal Rex card inside it, allowing the rim and shadow to extend past the face.
Keep `tileBox`, touch bounds and semantics. Pass `s = (W − 2) / 1.30` to the layout.
Width is `round(1.30 × s) + 2`, height is `s + 2` and the square glyph slot is
`round(0.56 × s) × glyphScale` (default 1.25).
Clamp `cornerRadiusRatio` to [0, 0.5], multiply by the height and round for the Rex radius.
Round ties away from zero. Draw with `min(roundedRadius, width / 2, height / 2)`. Test that
`W = 30` and ratio 0.5 yield a rounded radius of 12 but an effective radius of about 11.7692.

At Medium and the measured ratio of 0.3, the 18 dp caption fits an 18 × 14.3077 dp face with
radius 4 dp and glyph slot 8.75 dp. The 30 dp sidebar fits a 30 × 23.5385 dp face with radius
7 dp and glyph slot 15 dp. These are the #1017 centred layout checks. Use the base slot for calibration.
Fit the mark uniformly at the documented optical size for its ID. Keep required clear
space, avoid decoration overlap and scale the optical correction with the face. Measure the
native reference card separately from deliberate, documented Velo legibility adjustments.

Offer two searchable preferences under Appearance. `tabIconColorMode` defaults to `always`.
`activePanes` colours the focused pane of the shown tab, `activeTabs` all panes of the shown tab,
and `never` none. Evaluate the pane independently on each layer and promoted face. `shellIconTheme`
uses default artwork colours, theme background and foreground, or theme accents for shell kinds.
Monochrome uses neutral theme tones, `monochromeGlyphOpacity`, `monochromeCardGradient` and
`cardFillOpacity` subject to the artwork's treatment. Test each variant against both local
backgrounds in both modes, including a dark card in a light theme and the reverse. Verify
that selection preserves the publisher's restrictions and does not leak colour into monochrome.
Persist both settings across restart and folding.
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

Check permitted foreground tints and gradient stops against the converted source in unit tests. Compare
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
3. Run the extractor under `tools/rex-icons/extract/` into scratch space. Validate the pair,
   compare asset names and publish only the complete pair. Diff by ID, reporting additions,
   removals, possible renames, titles, availability, commands, both gradients, colours, backing
   and configuration by field.
   Independently extract and verify the resolved `BlockIconInfo` fallback on each new build.
   Explicitly report any change even when the definitions match. Fail if the fallback cannot
   be verified. Update the corresponding display defaults and regression tests with any change.
   Keep possible renames explicit until confirmed. An identical catalog with a new build still
   has a provenance change.
4. For a new kind, propose the publisher's original SVG as `unreviewed` in a separate map edit.
   Verify the source, rights and permitted presentation before promotion. If there is no eligible
   logo or Velo drawing, leave the monogram and list “needs a drawing”. New drawings have
   their own review and pull request.
5. Run `generate.py` and `verify.py`. Include coverage, source changes, missing shapes and all
   resolved collisions in the report. Update NOTICE, licence texts and the offline manifest as
   needed. Add an Unreleased item to CHANGELOG.md when the user sees a difference. Otherwise apply
   `skip-changelog`. Run the affected tool, Android and native tests.
6. Review the diff against the allowed files, commit it and open a pull request with the target
   and baseline versions, hashes, diff report, exceptions and check results. The skill never merges.

On failure, report the failing step and diagnostic. Discard only scratch outputs, restore the
previous complete inputs and generated set if publication started, and never commit a partial
update. Unmount a downloaded image on every exit. Preserve all unrelated changes.

### Example update

Suppose a later build adds a `new-tool` kind with a verified publisher SVG under terms
already bundled and changes one colour on `docker`. The agent records the new
match and reports both changes. Only these files change in the pull request.

- `tools/rex-icons/snapshot/catalog.json` and `tools/rex-icons/snapshot/provenance.json`
- `tools/rex-icons/shapes.json` for the new match
- `app/src/main/java/io/github/yhzion/velo/ui/icon/ProgramIconDefinitions.kt`
- `native/src/rex/ProgramGlyphs.zig`
- `app/src/main/res/drawable/ic_glyph_new_tool.xml` and every previously generated
  `ic_glyph_*.xml` for the build number in its header. Existing path data remains byte-identical.
- `NOTICE` and `CHANGELOG.md`

A new licence requiring additional text would also touch `licenses/artwork/` and
`app/src/main/java/io/github/yhzion/velo/OpenSourceLicenses.kt`. Without a verified match
there is no new drawable or source credit. The new kind still resolves and renders a monogram.
An unchanged build produces no second diff. A clean regeneration must reproduce the whole
committed set before the update is ready.
