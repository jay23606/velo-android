# Program icons

Velo builds from committed Kotlin, Zig and Android resources. Only a catalog update needs a
Mac. The Android app has no renderer for SVG, package downloader or sync service.

- [Extract the metadata](extract/README.md) on a clean branch. Keep scratch directories outside
  the repository. Rex contributes program names, command mappings and card settings only.
- [Review artwork](SOURCE_AUDIT.md) and edit [the source map](shapes.json) separately. The
  generator never edits this file, the approval records, Velo drawings or credits.
- [The design contract](../../docs/superpowers/specs/2026-12-15-rex-program-icons-design.md)
  covers source rights, validation, small-size evaluation, command resolution and UI behaviour.

## Generate and verify

Use CPython 3.13 on Linux x86-64 with the pinned wheels. Run the following from
`tools/rex-icons`. The extractor has a separate environment.

```sh
scratch=$(mktemp -d)
uv venv --python 3.13 "$scratch/env"
python="$scratch/env/bin/python"
uv pip install --python "$python" --no-build -r requirements.txt
"$python" -m unittest discover -s schema
"$python" generate.py diff snapshot "$scratch/incoming" > "$scratch/diff.json"
```

Pass two **validated extractor output directories** to `diff`. It reports provenance separately,
retains both sides of possible renames and examines source order, all nested values, missing
decisions and retired rows. It does not transfer a logo to a possible successor. Independently
check the resolved Block values printed by the extractor. The asset-only ID does not contain them.

Review URLs, rights and expected bytes first. Only the explicit fetch command needs a network.
The default cache lives at `~/.cache/velo/rex-icons/v1`. Pass `--cache DIR` before the action
to use a different private directory. No Mac binary, Rex asset archive, image dump or unknown
download belongs in the cache. A failed pin needs investigation, never a new hash inferred
from a failed fetch. For an archive, check both its bytes and its exact member.

```sh
"$python" generate.py fetch
"$python" generate.py credits --pair "$scratch/incoming" > "$scratch/credits.txt"
```

Reconcile the map and integrate the printed block into the Program logos section of the root
NOTICE before installing the candidate. Include the licence texts, corresponding sources and
change disclosures in the same change.
`generated.sha256` lists only the files the generator owns. A missing, stale or edited output
blocks replacement. Publication checks the prior set, installs only changed files, and restores
the old bytes on a write error. Keep the previous pair and generation together until verification.

```sh
"$python" generate.py generate --pair "$scratch/incoming" --report "$scratch/generation.json"
"$python" verify.py --self-test --report "$scratch/verification.json"
"$python" generate.py generate
```

The last command must report zero changed files. Verification runs offline and compares a fresh
temporary publication with the working tree, including files unknown to Git. CI uses the
workstation's previously reviewed digest cache. A new source must be staged there before
its verification run. The application build itself uses none of these tools or caches.

## What needs a decision

* Confirm the program, conditions, variants, source and credit. Prefer the first-party SVG.
  Add a candidate as `unreviewed` or a drawing as `planned`. Both use the title's initial.
  Missing IDs remain visible in the report. Retired rows cannot contribute aliases or resources.
* Check the complete sheet and its published decision before recording a new original.
  `catalog.receipt` hashes the canonical mapping of IDs to approvals for one issue, including
  the sheet, comment and path hashes. Compare those values to the decision before recording
  the batch in `DRAWING_RECORDS`. Review a batch again if it loses a member.
* Check overlaps in definition order. In the original snapshot `tart` is claimed first by
  `shell-container`. A direct ID lookup still returns Tart. New contenders or changed winners
  require a documented decision and test in `catalog.py`.
* Check `placement.py` for binding of ID, variant, digest and restrictions. A permitted mark
  may still need an initial at small size. Measure painted bounds without clear space, including
  translucent pixels. Inspect both the label and the actual local surface under the mark.
* The generation report records file hashes, engine digest, palettes, viewport sizes, density
  renders, vector fallbacks and baseline optical probes at 9, 15, 35 and 60 px. These describe
  unfitted marks against flat black and white. For the complete check use the actual card, each
  visible layer, minimum sizes, named details, all densities, aligned subpixels and decorations.
  `optics.py` supplies the layer, mask and overlap checks. Preserve the control IDs, density
  cohorts and exceptions with the review evidence.
* Compare every compiled drawable against a separate offline browser render of the validated
  publisher artwork. Include enlarged and tile sizes even on a successful vector conversion.
  Check masking, alpha, holes, transforms, gradient direction, colour and density choice.
  Diagnose every difference beyond edge antialiasing. Keep the original source and use the
  pinned lossless renderer if a vector cannot reproduce it. Keep publisher PNGs byte-identical.

## Compiled resource comparison

After importing the candidate, run this optional probe from the repository root for every
sync. The normal unit suite inflates every edition at tile size. The opt-in run below saves
each Android result under `app/build/icon-artwork`. It uses Robolectric native graphics on
API 34. The independent check uses Chromium on the validated publisher edition, with network
requests blocked. It never reads a Rex image. Use only the publisher pins already reviewed.

```sh
uv pip install --python "$python" --no-build numpy==2.5.5 playwright==1.66.0
"$python" -m playwright install chromium
VELO_ICON_PROBE=1 gradle --no-scan :app:testDebugUnitTest \
  --tests '*ProgramIconResourceTest' -x zigCore -x tailscale --rerun
"$python" tools/rex-icons/render_check.py --report "$scratch/comparison.json" \
  --images "$scratch/masters"
```

A preinstalled Chromium can replace the browser installation step. Pass its full path with
`--chromium`. Record the engine version from the report. Keep the render order fixed. Chromium
can reuse scaled rasters when the same source appears at several sizes. Compare identical
filenames under the Android output and `$scratch/masters`. Check every requested density and
each flagged state, including the cases with no fully covered pixel. Record any issue and its
resolution per mark. The comparison reports measured differences. Its exit code alone cannot
establish visual equivalence or approve a particular use of the artwork.

## Check the tiles in Android

The optional `fit` in a shape entry gives the complete viewport's long side at 18 and 30 board
units. Velo interpolates those two sizes, preserves aspect and scales with the interface.
`offsetY` is the optical correction at 30 units. `detailPx` is the minimum physical long side
for identifying details. Test it separately from the publisher's size limits on painted bounds.
A logo too small for either requirement keeps its spoken name and uses its initial. `card` is
a local backing with angle or ellipse and sRGB stops. Only drawings and tintable logos can
specify `ink`. Fixed palettes use the supplied edition on the actual backing. Check the
complete monochrome tile, including its ring, indicator and other layers.

Measure each fitted logo against the card with the same layers beneath it. Set `plainFill` only
after a contrast failure on a fitted colour surface. This keeps the rim, contact shadow and
a narrow edge highlight and removes the second light field. For a definition gradient under
that treatment, a 4% opposite neutral tint separates the ink from its brightest or darkest
patch. Recheck every density. The treatment applies to the card alone. A local `card` takes
the place of any additional glyph backing.

Check the paint separately from those optical corrections. This exports settled glyph-free
cards on the reference surfaces at 4×, including the neutral terminal control.

```sh
VELO_CARD_CAPTURE=full gradle :app:testDebugUnitTest --rerun --tests '*ProgramCardPaintTest'
```

Use the two sizes and the [paint comparison](../../docs/superpowers/specs/2026-12-15-rex-program-icons-design.md#fidelity-checks-for-1025).
The files in `app/build/icon-paint` are Android renders. Keep Mac captures and any masks made
from them outside the tree. Compare RGB after compositing the offscreen replay over the same
surface. Label live windows and offscreen results separately.

For the Velo sidebar design sheet, use `VELO_TILE_PROBE=sidebar VELO_TILE_DPI=480` with
`ProgramIconSheetTest`. The probe checks neutral pixels on a neutral surface before capturing
colour and monochrome tiles on the actual dark sidebar surface. The displayed artwork for
the original Velo IDs is defined in `ClassicTile.kt`. The other IDs use the generated catalog.

Run the ordinary unit tests first. For the full optical comparison, run from the repository root.

```sh
VELO_TILE_PROBE=full gradle :app:testDebugUnitTest --rerun --tests '*ProgramIconSheetTest'
```

`app/build/icon-sheets` contains the face, plate, mask, five-pane unread stack, progress
pie and placement table for every size, surface and colour mode. The default densities are
160, 240, 320, 420, 480, 560 and 640 dpi. Use `VELO_TILE_DPI=160,420` for a quick iteration.
Compare the same cells in the same order. Inspect any change in the logo area of a stack
and measure layered marks against their own backing. A successful export checks geometry
and neutral pixels. Follow the [whole-catalog checks](../../docs/superpowers/specs/2026-12-15-rex-program-icons-design.md#whole-catalog-consistency)
for contrast, surviving details, source fidelity and the disposition of each optical flag.

## Credits and recovery

Keep each credit together as one paragraph in the generated block. The last line,
`Guidance for redistributors`, carries the conditions separately from the changes.
Settings selects both parts by ID and displays them under their own headings. Keep
the separate Tailscale sign-in credit outside that block.

To preview another build use `generate.py credits --pair DIR` before installing it. Confirm the
changes and license texts against [the review](SOURCE_AUDIT.md). `notices.py` binds the text
inventory to the selected license IDs, pins the bundled bytes and checks the actual SVG digests
for corresponding source. The original license material comes from the exact `licenseUrl` in
each shape record. For CC BY-SA 2.0 and 2.5, use the publisher's English legal code, retaining
its list numbering. The other Creative Commons texts use the publisher's plain-text legal code.
Keep the full Apache 2.0 text alongside any additional project notices. The two GPL renders
can also be reproduced offline from the material in `licenses/artwork/sources`.

`generate.py generate --pair DIR` validates that pair, the complete planned output and bundled
credits before publishing. On an output write failure it restores the previous complete pair.
The default invocation uses the existing pair. Neither invocation updates any source decision.
Use the [project skill](../../.agents/skills/rex-icon-sync/SKILL.md) for the full sync.
