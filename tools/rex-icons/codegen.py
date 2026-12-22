"""Deterministic Kotlin constructors and Zig data. No executable templates from input files."""

import json
from textwrap import indent

from catalog import need
from notices import bundled
from placement import visible


def quoted(value):
    return (
        json.dumps(value, ensure_ascii=False)
        .replace("$", "\\$")
        .replace("\u2028", "\\u2028")
        .replace("\u2029", "\\u2029")
    )


def zig_string(value):
    # Emit the exact UTF-8 bytes, including any control characters.
    return (
        '"'
        + "".join(
            chr(n) if 32 <= n <= 126 and n not in (34, 92) else f"\\x{n:02x}"
            for n in value.encode()
        )
        + '"'
    )


def zig(title, commands):
    rows = "\n".join(
        "    .{ .key = " + zig_string(key) + ", .glyph = " + zig_string(glyph) + " },"
        for key, glyph in sorted(commands.items())
    )
    return f"""// {title}

pub const Entry = struct {{ key: []const u8, glyph: []const u8 }};
pub const max_key_len = {max(len(key.encode()) for key in commands)};

// Sorted by ASCII-folded key. Path separators are always '/'.
pub const entries = [_]Entry{{
{rows}
}};
""".encode()


ENUMS = {
    "style": "IconGradientStyle",
    "orientation": "TileOrientation",
    "swapAnimation": "TileSwap",
    "attentionAnimation": "TileAttention",
    "attentionScope": "TileAttentionScope",
    "gradientStyle": "TileGradientStyle",
    "innerBorderWidthMode": "TileBorderWidthMode",
    "treatment": "IconTreatment",
}
REMOVED_ENUMS = {
    ("orientation", "vertical"): "TileOrientation.Vertical",
    ("swapAnimation", "motion"): "TileSwap.Motion",
}
STRUCTS = {
    "backgroundGradient": "IconGradient",
    "foregroundGradient": "IconGradient",
    "lightAppearance": "TabTileAppearance",
    "darkAppearance": "TabTileAppearance",
    "reorderAnimation": "TileReorderAnimation",
}
LIMITS = ("colorHex", "minWidthDp", "minHeightDp", "minWidthPx", "minHeightPx")


def literal(key, value):
    if value is None:
        return "null"
    if isinstance(value, bool):
        return "true" if value else "false"
    if key.endswith("Hex"):
        return f"0x{value:06X}"
    if key in ("maxIcons", "reserve", "primaryStopIndex"):
        return str(value)
    if isinstance(value, (int, float)):
        return repr(float(value))
    if key in ("title", "glyphID"):
        return quoted(value)
    if key == "commands":
        return "listOf(" + ", ".join(map(quoted, value)) + ")"
    if key in ("meshPoints", "stops"):
        if not value:
            return "emptyList()"
        typ, fields = (
            ("IconMeshPoint", ("x", "y", "isActive"))
            if key == "meshPoints"
            else ("IconGradientStop", ("colorHex", "isDisplayP3", "location"))
        )
        return (
            "listOf(\n"
            + "".join(
                "    " + typ + "(" + ", ".join(literal(k, item[k]) for k in fields) + "),\n"
                for item in value
            )
            + ")"
        )
    if key in STRUCTS:
        return constructor(STRUCTS[key], value)
    if (key, value) in REMOVED_ENUMS:
        need(False, f"{REMOVED_ENUMS[(key, value)]} was removed from the app: {key}={value!r}")
    cls = "IconBlendMode" if key.endswith("BlendMode") else ENUMS[key]
    return cls + "." + value[0].upper() + value[1:]


def constructor(typ, row, extra=None):
    fields = {k: literal(k, v) for k, v in row.items()}
    fields.update(extra or {})
    return typ + "(\n" + indent("".join(f"{k} = {v},\n" for k, v in fields.items()), "    ") + ")"


def shape(glyph, row, names):
    if row["review"] in ("planned", "unreviewed"):
        # A definition defaults to the title-based iconMonogram. Block has no definition.
        return 'ProgramIconShape.Placeholder("B")' if glyph == "placeholder" else None
    kind, name = row["source"].split(":", 1)
    need(kind in ("drawn", "upstream"), f"ProgramIconShape has no shape for {kind!r} sources ({glyph}): Velo and SimpleIcons were removed")
    if kind == "drawn":
        return f"ProgramIconShape.Drawn(R.drawable.{name})"
    typ = "Upstream"
    attrs = {k: row[k] for k in ("treatment", *LIMITS) if k in row}
    need("primary" in names, f"missing primary for {glyph}")
    art = constructor("ProgramIconArtwork", attrs, {k: f"R.drawable.{v}" for k, v in names.items()})
    return f"ProgramIconShape.{typ}(\n" + indent(art + ",\n", "    ") + ")"


def geometry(art):
    """Keep exact source aspect ratios even after aapt rounds intrinsic dp sizes."""
    data = {}
    for key, editions in art.items():
        for role, row in editions.items():
            width, height = row["size"]
            x, y = visible(key)
            value = (float(width / height), x, y, row["neutral"])
            need(data.setdefault(row["drawable"], value) == value, f"ambiguous metrics for {key}")
    entries = "".join(
        f"        R.drawable.{name} to ArtworkGeometry({aspect}, {x}, {y}, {str(neutral).lower()}),\n"
        for name, (aspect, x, y, neutral) in sorted(data.items())
    )
    return f"""    // Width and height of restricted marks exclude clear space, per unit of longest side.
    data class ArtworkGeometry(
        val aspect: Double,
        val visibleWidth: Double,
        val visibleHeight: Double,
        val neutral: Boolean,
    )

    val geometry: Map<Int, ArtworkGeometry> = mapOf(
{entries}    )

"""


def optical_fit(key, row):
    fit = row["fit"]
    caption, sidebar = fit["sizes"]
    need(caption <= sidebar, f"decreasing fitted size for {key}")
    args = [repr(float(caption)), repr(float(sidebar))]
    if "offsetY" in fit:
        args.append(f"offsetY = {float(fit['offsetY'])}")
    if "detailPx" in fit:
        args.append(f"detailPx = {fit['detailPx']}")
    if fit.get("plainFill"):
        args.append("plainFill = true")
    if "ink" in fit:
        need(
            row["review"] == "approved" or row.get("treatment") == "tintable",
            f"unsupported ink override for {key}",
        )
        args.append("inkHex = 0x" + fit["ink"][1:].upper())
    if card := fit.get("card"):
        stops = card["stops"]
        need(
            all(a[0] < b[0] for a, b in zip(stops, stops[1:])),
            f"unordered card stops for {key}",
        )
        colors = ", ".join(
            f"IconGradientStop(0x{rgb[1:].upper()}, false, {float(pos)})"
            for pos, rgb in stops
        )
        need("ellipse" not in card, f"CardEllipse was removed; the card of {key} needs an angle")
        shape = f"angleDegrees = {float(card['angle'])}"
        args.append(f"card = CardPaint(listOf({colors}), {shape})")
    return "IconFit(" + ", ".join(args) + ")"


def optical_table(shapes):
    rows = [
        f"        {quoted(k)} to {optical_fit(k, row)},\n"
        for k, row in sorted(shapes.items())
        if row.get("fit")
    ]
    return "    val fits: Map<String, IconFit> = mapOf(\n" + "".join(rows) + "    )\n\n"


def kotlin(title, catalog, shapes, resources, art):
    def resource(key):
        return shape(key, shapes[key], resources.get(key, {}))

    functions = []
    items = sorted(catalog["definitions"], key=lambda r: r["glyphID"])
    for start in range(0, len(items), 8):
        lines = []
        for row in items[start : start + 8]:
            value = resource(row["glyphID"])
            extra = {"shape": value} if value else None
            lines.append("add(" + constructor("ProgramIconDefinition", row, extra) + ")\n")
        name = f"addGroup{len(functions)}"
        functions.append(
            f"private fun MutableList<ProgramIconDefinition>.{name}() {{\n"
            + indent("".join(lines), "    ")
            + "}\n"
        )
    groups = "\n".join(f"            addGroup{i}()" for i in range(len(functions)))
    assets = "".join(
        f"    {quoted(k)} to {resource(k)},\n"
        for k in sorted(r["glyphID"] for r in catalog["assetOnly"])
    )
    config = constructor("TabTileConfiguration", catalog["configuration"])
    body = f"""// {title}
package io.github.yhzion.velo.ui.icon

import io.github.yhzion.velo.LicenseComponent
import io.github.yhzion.velo.R
import io.github.yhzion.velo.programLogo

internal object ProgramIconDefinitions {{
    val catalog = ProgramIconCatalog(
        definitions = buildList({len(items)}) {{
{groups}
        }},
        assetOnly = mapOf(
{indent(assets, "        ")}        ),
    )

"""
    return (
        body
        + geometry(art)
        + optical_table(shapes)
        + indent("val configuration = " + config + "\n\n" + "\n".join(functions), "    ")
        + "}\n"
        + parts(shapes, art)
    ).encode()


def parts(shapes, art):
    """The credits index is a separate function. Resolving an icon never reads its notices."""
    rows = []
    for key in sorted(art):
        row = shapes[key]
        fields = [key, row["title"], row["license"], row["programUrl"], *bundled(key, row)]
        rows.append("    programLogo(" + ", ".join(quoted(s) for s in fields) + "),")
    return (
        "\ninternal fun programLogoCredits(): List<LicenseComponent> = listOf(\n"
        + "\n".join(rows)
        + "\n)\n"
    )
