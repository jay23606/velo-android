# Extracting Rex program icon data

Wave 0 spike for #1017, measured on 2026-12-15. Use the arm64 initializers in
an offline emulator for #1020. Recovering the definitions and defaults required
no running app or debugger. The Mac supplied bundle metadata and asset names.
The extractor never needs the images.

## Result

Both Rex 1.0.1 builds have **172 definitions and one asset-only name**. The
173 `block-glyph-*` names include `placeholder`. The initializer allocates
48,192 bytes, writes a count of 172 and fills 172 distinct records. The size
is exactly 32 bytes of array header plus 172 × 280 bytes. The only name absent
from the resulting array is `placeholder`. In build 2412 the image getter at
`0x1015be874` constructs that literal at `0x1015be8a4` for a nil glyph ID and
at `0x1015be8e0` when the first lookup returns nil. Both paths feed the image
loader at `0x1015c128c`. This accounts for the 173rd name.

Keep all 13 fields of each record in source order. Put
`{"glyphID":"placeholder","reason":"asset-only"}` in `assetOnly`. Keep the
separate display fallback below out of the definition array. Fail on any
other difference between the asset inventory and the definitions. A later
build that defines `placeholder` no longer needs that exception.

| Observation | Build 2412, installed | Build 2417, snapshot |
| --- | --- | --- |
| Binary SHA-256 | `d4ecbda99e118a959cbf0bd4f7162c749f5853f609898ad5ac1caa958c6319b2` | `63aca2a73767ebabd5e386e7472edaf47a5a2b0cc552584dc25bff7c4f87e86e` |
| Definition initializer, exclusive end | `0x1015ae660..0x1015b7780` | `0x1015ae654..0x1015b7774` |
| Definition array pointer slot | `0x10226b908` | `0x10226b8e8` |
| Array count and `_capacityAndFlags` constant | `0x101a7eef0` | `0x101a7ed90` |
| Defaults getter | `0x1015820f4` | `0x1015820e8` |
| Defaults once initializer | `0x101581d54` | `0x101581d48` |
| Configuration storage | `0x10226b518` | `0x10226b4f8` |
| Fallback getter | `0x1015bf42c` | `0x1015bf420` |
| Fallback once initializer | `0x1015bf23c` | `0x1015bf230` |
| Fallback storage | `0x10226b910` | `0x10226b8f0` |

The two `Assets.car` files have SHA-256
`b37785a526e0c397b0343c0cfa277d0a7fdb62a15c950504a2e8c526902dbea5`.
The decoded catalogs are byte-identical across the two runs. The spike's
UTF-8 JSON, indented by two spaces with a final newline, has SHA-256
`cc6efb637234a33b3137455a1868c634d7ad3ea8a4562a2a6fd3212d5778360d`.
This digest describes the spike's serialization. It excludes provenance.
Both catalogs and both separate provenance records passed Draft 2020-12
validation against the v1 schema. For #1020, record the committed extractor
revision in provenance and keep build information out of the catalog.

| Data in both builds | Measured value |
| --- | --- |
| `isAvailable == false` | 5 kinds, `nushell`, `bash`, `zsh`, `fish`, `shell-curl` |
| Explicit commands | 75 nonempty arrays, 138 strings, 97 empty arrays |
| Gradients | 37 kinds, 29 background and 10 foreground gradients, including two kinds with both |
| Gradient styles | 28 linear, 1 radial, 10 mesh (6 backgrounds and 4 foregrounds on 10 kinds) |
| Stored `meshPoints` | Nine per record for all 28 linear, 1 radial and 10 mesh gradients. Only `style == "mesh"` selects mesh rendering. |
| Any Display P3 flag set | 148 kinds including nested gradients, 147 considering only top-level flags |
| Glyph backing | 4 kinds, `modal`, `moon`, `podman`, `porter`, each with opacity 1 |
| Group defaults | All 66 fields, including two populated 32-field appearances and the four-field reorder configuration |

## Check the inputs

Use a scratch directory outside the checkout. Set `app` to the installed
bundle or the bundle on a read-only mounted channel DMG. Record the original
hashes before applying any fixups in memory. These commands run on the Mac.

```sh
app=/Applications/Rex.app
bin="$app/Contents/MacOS/Rex"
car="$app/Contents/Resources/SuperBlockIcons_SuperBlockIcons.bundle/Contents/Resources/Assets.car"
plutil -extract CFBundleShortVersionString raw "$app/Contents/Info.plist"
plutil -extract CFBundleVersion raw "$app/Contents/Info.plist"
shasum -a 256 "$bin" "$car"
assetutil --info "$car" > asset-info.json
python3 - <<'PY'
import json
with open("asset-info.json") as stream:
    names = {row.get("Name", "") for row in json.load(stream)}
for prefix in ("block-glyph-", "block-silhouette-"):
    ids = sorted(name[len(prefix):] for name in names if name.startswith(prefix))
    print(prefix, len(ids), *ids)
PY
```

The spike used CPython 3.12.12, LIEF 1.0.0, Unicorn 2.1.4, jsonschema 4.26.0
and LLVM 21.1.8 on Linux. In a fresh Linux scratch directory, put the copied
executable at `./Rex` alongside the metadata needed for offline analysis.
Check its hash against the table above. The disassembly range is for 2412.

```sh
bin="$PWD/Rex"
sha256sum "$bin"
llvm-objdump-21 --macho --section-headers "$bin"
llvm-objdump-21 --macho --function-starts "$bin" > starts
llvm-objdump-21 --macho --indirect-symbols "$bin" > imports
llvm-objdump-21 --macho --chained-fixups "$bin" > fixups
llvm-objdump-21 --disassemble --no-show-raw-insn \
  --start-address=0x1015ae660 --stop-address=0x1015b7780 "$bin" > definitions.s
```

The independent check below reads the header constant, the allocation size
loaded into `w1` before `swift_allocObject` and the Swift layouts directly from
either measured file. It also checks a gradient, whose size differs from its
stride. These **file offsets** are specific to the two hashes above. The
production tool must locate descriptors and map virtual addresses through
the Mach-O segments.

```sh
python3 - "$bin" <<'PY'
from pathlib import Path
from struct import unpack_from
import hashlib, sys
data = Path(sys.argv[1]).read_bytes()
header, allocation, text_end = {
    "d4ecbda99e118a959cbf0bd4f7162c749f5853f609898ad5ac1caa958c6319b2":
        (0x1a7eef0, 0x15ae6f0, 0x197f50c),
    "63aca2a73767ebabd5e386e7472edaf47a5a2b0cc552584dc25bff7c4f87e86e":
        (0x1a7ed90, 0x15ae6e4, 0x197f3a4),
}[hashlib.sha256(data).hexdigest()]

def rebase(offset):
    word, = unpack_from("<Q", data, offset)
    assert word >> 63 == 0
    return word & ((1 << 36) - 1)

def layout(metadata, expected_fields, expected_size, expected_stride):
    table = rebase(metadata - 8)
    descriptor = rebase(metadata + 8)
    last_function = rebase(table + 56)
    assert 0x2828 <= last_function < text_end and last_function % 4 == 0
    size, stride = unpack_from("<QQ", data, table + 64)
    assert (size, stride) == (expected_size, expected_stride)
    fields, vector = unpack_from("<II", data, descriptor + 20)
    assert fields == expected_fields
    offsets = unpack_from(f"<{fields}I", data, metadata + 8 * vector)
    if metadata == 0x2012148:
        def relative(p):
            return p + unpack_from("<i", data, p)[0]

        field_descriptor = relative(descriptor + 16)
        width, count = unpack_from("<HI", data, field_descriptor + 10)
        assert (width, count) == (12, fields)

        def named_offset(i):
            p = relative(field_descriptor + 16 + i * width + 8)
            return data[p:data.index(0, p)].decode(), offsets[i]

        assert named_offset(2) == ("style", 16)
        assert named_offset(3) == ("centerX", 24)
        assert named_offset(9) == ("meshBackgroundIsDisplayP3", 73)
    print(hex(last_function), size, stride, fields, offsets)
    return stride

definition_stride = layout(0x200f9e0, 13, 280, 280)
layout(0x200e8a8, 66, 1008, 1008)
layout(0x2012148, 11, 89, 96)

count, capacity_and_flags = unpack_from("<QQ", data, header)
capacity, flag = capacity_and_flags >> 1, capacity_and_flags & 1
assert (count, capacity_and_flags, capacity, flag) == (172, 344, 172, 0)
instruction, = unpack_from("<I", data, allocation)
assert instruction & 0xffe0001f == 0x52800001  # MOVZ W1, #imm16
requested_bytes = (instruction >> 5) & 0xffff
assert requested_bytes == 32 + capacity * definition_stride == 48192
print(count, capacity_and_flags, capacity, flag, requested_bytes)
PY
```

## Emulate and decode

Addresses in the table are unslid virtual addresses. They serve as checks
for these builds. Use independent anchors when locating the next one.

1. Read `LC_FUNCTION_STARTS`, `__swift5_types` and `__swift5_fieldmd`. Each signed
   relative pointer is based at its own address. In each nominal descriptor the
   name, metadata accessor and field descriptor are at +8, +12 and +16.
   The field count and offset-vector word index for a struct are at +20 and +24.
   Read the record size and count from the field descriptor, then the type and
   name references at +4 and +8 of each record. Follow Swift symbolic references
   inside array and optional types as well as at the start of a type.
2. Map file-backed segments by virtual address and zero-fill their tails.
   Apply chained rebases in emulator memory (`DYLD_CHAINED_PTR_64_OFFSET` here).
   Resolve imported symbols by name. Provide a separate stack, bounded heap,
   shared empty Swift array and return sentinel. Stop on unexpected memory
   access, unrecognized calls, an instruction limit or a missing return.
3. Run each struct metadata accessor. Check the descriptor pointer at
   `metadata + 8`. The field offsets are 32-bit entries beginning at
   `metadata + 8 * vector`. Follow the value witness table pointer at
   `metadata - 8`. The [Swift value witness layout](https://github.com/swiftlang/swift/blob/main/include/swift/ABI/ValueWitness.def#L89-L184)
   starts with eight function pointers. On these arm64 builds the pointer
   at +56 is `storeEnumTagSinglePayload`, followed by size at +64 and
   stride at +72. Check names, types and layouts before decoding a changed
   build.
4. Find the definition initializer immediately after the `BlockIconDefinition`
   metadata accessor. Independently search function boundaries for repeated
   `mov w2, #0x118` at copies of the struct. Exactly one candidate in each build
   has 95 such instructions and agrees with the accessor. Check the actual
   allocation size, count and final pointer store. Do not infer array length
   from the number of copies. Many rows are initialized in place.
5. Find the getter immediately before the `BlockGroupIconDefaults` metadata
   accessor. Set `x8` to the result buffer. Run the `swift_once` callback and
   let the getter copy the initialized 1,008 bytes. Verify that storage and
   the return buffer agree. Decode both appearance records and
   `reorderAnimation` by their own metadata. Enum tags index the case names
   in the corresponding no-payload enum descriptor. Reject unknown cases.
6. Decode the definition array after the initializer returns. The header
   stores the count at +16 and Swift's [`_capacityAndFlags`](https://github.com/swiftlang/swift/blob/main/stdlib/public/core/ArrayBody.swift#L57-L80)
   at +24. In both builds, the raw value 344 encodes capacity
   `344 >> 1 = 172` with the low bit clear. The low bit records whether
   elements bridge verbatim to Objective-C. The emulator read these words
   from the array returned by `swift_allocObject` and checked its requested
   size against `32 + capacity * stride = 48,192` bytes. Elements start at
   +32. Read array pointers from each definition, including empty arrays.
   Validate the catalog and provenance against the v1 schema in
   `tools/rex-icons/schema/catalog.schema.json` from [PR #1032](https://github.com/yhzion/velo-android/pull/1032).
   Verify the asset-name set before exposing a result.

### Runtime calls used by the spike

The initializers and Rex's own gradient and colour calculations execute
in Unicorn. The emulator supplies only the runtime services reached by
these builds.

| Call or binding | Behaviour |
| --- | --- |
| `___chkstk_darwin`, `__swiftEmptyArrayStorage` | Return from the stack probe on a pre-mapped stack. Bind empty storage to a zero-count, zero-capacity header. |
| Swift metadata cache helper, first direct call of the initializer | Return an opaque metadata token. Check the target and uses before accepting a new build. |
| `swift_allocObject`, `malloc_size` | Allocate the requested `x1` bytes at 16-byte alignment, retain the metadata token and remember the size. |
| `swift_isUniquelyReferenced_nonNull_native`, release calls | Only scratch allocations can be unique. Keep all allocations live until the run ends. |
| `swift_once` | Use the zeroed token in `x0`, invoke the initializer in `x1` once and return to the original caller. |
| `memcpy`, `memmove` | Copy `x2` bytes from `x1` to `x0`, handling overlap. |
| Swift `_minimumMergeRunLength` | All observed inputs are below 64. Return the count for those inputs only. |
| `pow`, `fmod` | Use double precision with `d0` and `d1`, returning the result in `d0`. |

Each build ran a second time with nonzero scratch stack and heap bytes and
every uniqueness test forced false. Allocations increased from 203 to 298.
The resulting catalog, field layouts and command references were unchanged.
This tests dependence on scratch initialization and array copy decisions.
It does not execute a running macOS application.

### Layout checks

The offsets below are bytes in Swift field order. Derive them again on each
build. The difference between size and stride matters for arrays and optionals.

| Struct | Size / stride | Field offsets or checks |
| --- | --- | --- |
| `BlockIconDefinition` | 280 / 280 | 0, 16, 24, 32, 33, 34, 40, 56, 152, 248, 257, 264, 272 |
| `BlockIconGradient` | 89 / 96 | 0, 8, 16, 24, 32, 40, 48, 56, 64, 73, 80 |
| `BlockIconGradientStop` | 24 / 24 | 0, 8, 16 |
| `BlockIconMeshPoint` | 17 / 24 | 0, 8, 16 |
| `BlockGroupIconConfiguration` | 1,008 / 1,008 | `reorderAnimation` 128, `cornerRadiusRatio` 504, `lightAppearance` 512, `darkAppearance` 760 |
| `BlockGroupReorderAnimationConfiguration` | 32 / 32 | 0, 8, 16, 24 |
| `BlockGroupIconAppearanceConfiguration` | 248 / 248 | `gradientStrength` 0, `highlightOpacity` 64, `outerRimWidth` 240 |

In these arrays a Swift small string has byte 15 bit `0x20` set and its low
nibble gives the UTF-8 length. For a static large string, the low 48 bits of
the first word give the length. Clear the top nibble of the rebased second
word and add 32 for the bytes. Check bounds and UTF-8. The optional integer
and double fields have a tag at +8, with 1 indicating nil. A missing gradient
has a null stops pointer. Both group appearances are present here. Treat a
new unsupported representation as an extraction error.

## Cross-checks

- Reconstruct consecutive AArch64 `MOVZ`/`MOVK` values, retaining the little-endian
  bytes after each step. The substring scan finds 38 asset IDs in both builds.
  All 38 occur in the decoded definitions. Only 34 match a complete padded
  register value. `droid`, `git`, `proto` and `vim` also match inside `Android`,
  `github`, `proton-p` and `Neovim`. This scan is too weak to recover the catalog.
- A scan assuming 16-byte string elements from `0x10200f870` through
  `0x102012080` finds 76 candidate arrays and 140 apparent strings.
  All 75 nonempty definition references match the scanned addresses and
  strings exactly. The `claude` record points to `["claude-code"]` at
  `0x10200fad0`. The loader metadata `["Contents.json", "silhouette.svg"]`
  at `0x102012b78` sits beyond that range.
- The remaining candidate at `0x10200f870` holds two **32-byte pairs**.
  In 2412, `0x1015a9e40` tests for the `terminal` ID and calls
  `0x1015aadf8` with a second string. That helper trims whitespace and
  searches first for `claude code`, then for `btop` with Foundation's
  case-insensitive range search. The matching branches at `0x1015ab03c`
  and `0x1015ab048` select the pair at `0x10200f890` or `0x10200f8b0`.
  Loading the second string at +16 yields `claude` or `btop`. Keep this
  terminal-specific behaviour separate from the definition commands.
- In 2412 the index builder at `0x1015abe74` uses an availability filter at
  `0x1015aa474` and considers each available glyph ID before its commands
  (`0x1015abfc8..0x1015abff0`). Insertion at `0x1015ac714` preserves the
  first occupied node. Thus the command `tart` for `shell-container` at
  zero-based index 138 precedes the ID `tart` at 153. Keep both records.
  Key preparation at `0x1015ac1c4` reverses UTF-8 bytes and folds ASCII A–Z.
  Lookup at `0x1015ac388` remembers the longest suffix ending at a slash
  boundary or the start of the input. This describes the index alone.
  Individual callers can select a glyph directly or preprocess a command.
  `tart` is the only verbatim collision between IDs and explicit command
  strings in the catalog.
- `BlockIconGradientStyle` includes `mesh`. `BlockGroupGradientStyle` only
  includes `linear` and `radial`. The common `BlockIconGradient` struct stores
  the point array at +48 for every style. Preserve that array even for
  linear and radial gradients. Join the 11 field names to the offset vector
  in declaration order. Field 2 (zero based) is the one-byte style tag at +16.
  Seven bytes of padding precede `centerX` at +24. Field 9 at +73 is
  `meshBackgroundIsDisplayP3`. Reading that Boolean as a style would misclassify
  11 of 39 gradients and lose all ten meshes in either build.
- In an isolated emulator copy of `crush`, the style and background gamut
  bytes were 2 and 1. Changing only the gamut to 0 kept the 5 × 5 mesh
  and selected sRGB. Changing only the style to 1 selected a radial gradient.
  Restoring the two bytes reproduced the original paint calls.
- For 36 gradients with a primary stop, the initializer converts the stop's
  Display P3 value to the stored sRGB solid colour. Preserve both results
  without converting that solid colour again.

### The resolved fallback

A separate 344-byte `BlockIconInfo` supplies the display fallback. Run the
getter in the address table with a result buffer in `x8`. Compare the typed
fields to storage, skipping alignment padding after single-byte tags.
Both builds yielded `glyphID = "placeholder"`, `label = "Block"`,
`isPlaceholder = true` and `cardFillOpacity = 1`. The background is opaque
sRGB `#6B7280` and the foreground is white. Neither gradient nor the glyph
backing is present. These resolved values do not supply a definition title,
availability flag or command list.

For the direct ID lookup at `0x1015a9e40` in 2412, pass two Swift strings in
`x0…x3` and the result buffer in `x8`. The first string is the ID. The second
was empty for this test. On exhaustion the code at `0x1015aa0c4…0x1015aa0e4`
copies the fallback. With ASCII string equality emulated, the empty ID,
`placeholder`, `unknown-example` and `CLAUDE` all returned those fallback
fields on both builds. The IDs `claude`, `tart` and even the unavailable
`bash` resolved directly to their own records. This exact-ID lookup and
the availability-filtered command index serve distinct purposes.

## Checking the card renderer

A second Unicorn run exercised the drawing code with the original binary as
the only data input. The addresses below are for 2412. These function starts
move down by 12 bytes on 2417. Resolve each again for a new build.

1. Run the definition initializer and defaults getter. Pass the address of a
   definition in `x0` and a 344-byte result buffer in `x8` to `0x1015aa394`.
   Its helper at `0x1015ab268` constructs `BlockIconInfo`. Record the colour
   space and four double arguments to the two `NSColor` constructors. Keep
   these colours separate from the final shaded pixels.
2. Read `BlockGroupIconView` ivar offsets through the Objective-C class
   metadata. Start with zeroed view storage, an empty highlight cache and no
   overrides. Pass the view as Swift `self` in `x20` and the address of the
   selected light or dark appearance in `x0` to `0x10158f1c4`.
3. Use `0x1015a5484` for layout. Pass the composition in `x0`, the index in
   `x1`, viewport width and height in `d0` and `d1`, and the output buffer
   in `x8`. For one horizontal card and the tested integer icon sizes
   12, 16, 18, 20, 24, 32, 48, 64 and 96, the returned width is
   `round(1.30 * size) + 2`, height is `size + 2` and glyph size is
   `round(0.56 * size) * glyphScale` with default scale 1.25. Rotation and
   glyph offset are zero. The draw path clamps `cornerRadiusRatio` to
   0 through 0.5 at `0x101599038`, multiplies by height at `0x1015990fc`
   and rounds to nearest with ties away from zero at `0x10159919c`.
   At size 24 the card is 33 × 26, glyph size 16.25 and radius 8.
   Use that draw-time radius even though composition result offset 40 holds 7.
4. Call `0x10159c1ec` with `x20` pointing to the view, `x0` to the icon info,
   `w1 = 0` to omit the glyph, and `x2` to a stand-in drawing context.
   Pass the rectangle, radius, glyph size and two glyph offsets in `d0…d7`.
   Intercept Core Graphics calls and retain their order, colour spaces,
   gradient stops, transforms, blend modes, continuous corner style, clip
   bounds and the programmatically generated highlight mask. The face
   routine at `0x10159d3f4` takes the context in `x1` and uses `d0…d4`.
   Its trace must match the suffix after the two shadows and outer rim.
   For a mesh, retain the SwiftUI `MeshGradient` arguments and modifiers
   before the external `ImageRenderer` call. The 3 × 3 input becomes a
   5 × 5 grid including an outer ring in the mesh background colour.
5. Separately test foreground dispatch with `w1 = 1`. Replace image loads
   at `0x1015c128c` and `0x10156bcdc` with opaque tokens of a known size.
   Record requests and drawing operations without loading or drawing assets.

On each build the separate `BlockIconInfo` pass matched all 172 IDs and titles,
172 background colours, 172 foreground colours and four backing colours
against the serialized catalog. The comparison included colour space, RGB
components and opacity. The solid-colour accessors at `0x1015be7b8` and
`0x1015beaa8` agreed, including all 36 primary-stop conversions.

Both builds produced identical card operations for ten controls in both
appearances at icon size 24, a 64 × 64 viewport and 4× device scale.
The five below test the solid colour inputs. The other face controls were
`rex` (radial), `crush` (mesh), `gemini`, `moon` and `podman`. The `omp`
face paints a Display P3 linear gradient over its base colour. Its three
source stops become 65 samples, followed by a separate 50-sample radial
shading layer.

The separate foreground probe covered all 172 definitions on both builds.
Exactly `modal`, `moon`, `podman` and `porter` requested the second mask.
In colour mode, `0x10159cd98` checks `glyphBackground` at offset 264 of
`BlockIconInfo` and calls the silhouette resolver at `0x1015be920`. Rex
draws the silhouette at `0x10159ce50`, selects source-in compositing
and fills it with the backing colour at `0x10159cef0`. It then draws the
foreground mask at `0x10159cfac` in the same rectangle. These four assets
supply the area behind the foreground. They do not add program kinds.

### Offscreen colour checks

On macOS 27.2.1, a Swift 6.4.2 replay mapped the recorded calls to Core
Graphics and SwiftUI. It used a transparent 8-bit sRGB bitmap, 256 × 256
pixels, with a 4× transform and an upward-pointing y-axis. Each trace
contained 66 or 70 operations, including two shadow passes, continuous
contours and transparency layers. The spike's local
`Paint.swift` had SHA-256
`50df17aa5d0c6702c5d1761bbaf5ce26f4733aecc26b8fc77526c298529ca331`.
No trace, screenshot or replay image belongs in the catalog.

The first two colour columns are constructor inputs. The last two are
sRGB pixels sampled at (128, 128) of the glyph-free Apple replay. This
distinction matters for gradients, colour conversion and shading.

| ID | Background | Foreground | Light centre | Dark centre |
| --- | --- | --- | --- | --- |
| `claude` | sRGB `#E6683D` | sRGB `#FFFFFF` | `#E76F45` | `#E66A40` |
| `codex` | sRGB `#F8F8F8` | sRGB `#000000` | `#F8F8F8` | `#F8F8F8` |
| `omp` | sRGB `#FF35C4` | Display P3 `#FFFFFF` | `#C64AFB` | `#C444FA` |
| `terminal` | sRGB `#2B2D31` | sRGB `#7EE787` | `#34363A` | `#2E3034` |
| `docker` | Display P3 `#6172FF` | Display P3 `#101010` | `#6479FF` | `#6075FF` |

All 20 Apple replays had opaque interiors. A separate Cairo replay covered
the 18 cases without a mesh face, approximating the continuous corners and
shadow blur. For each pixel at least two logical points inside the rounded
rectangle, take the largest absolute difference among its three 8-bit RGB
channels. The median for each image was at most 1 level and the 95th
percentile at most 3. At (128, 128) the maximum was 1 across the 18 images.
Both renderers used the same captured paint arguments.

### Fitting the Velo face

For a preflight comparison, treat the existing square face width `W` as the
available width. Pass `(W - 2) / 1.30` to the Rex layout routine and centre
the returned rectangle within that square. Allow the rim and shadow to extend
outside the face. This is a Velo sizing choice. Using `W` directly as Rex's
icon size would give widths of 25 and 41 respectively.

| Square width | Rex icon size | Face dimensions | Radius | Glyph size |
| --- | --- | --- | --- | --- |
| 18 | 12.3077 | 18 × 14.3077 | 4 | 8.75 |
| 30 | 21.5385 | 30 × 23.5385 | 7 | 15 |

All 40 additional Apple replays, ten controls in two appearances at each
width, used the same 64 × 64 viewport and 4× transform. Each had an opaque
centre and a transparent corner. The two-build comparison above used the
original size-24 traces. The centred sizing experiments used build 2412.
The separate fallback also passed the same layout check on both builds.
All four of its centred paint traces agreed across builds, with the same
face dimensions, radii and glyph sizes as the two rows above.

Screen capture of the installed Rex window was unavailable in this session.
These checks establish the paint arguments and offscreen replay results.
Live-window and Android pixel comparisons remain unverified.
