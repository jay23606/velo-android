"""Represent the static, lossless subset of SVG in an Android VectorDrawable."""

import math
import re
from copy import deepcopy

from fontTools.misc.transform import Identity, Transform
from fontTools.pens.boundsPen import BoundsPen
from fontTools.svgLib.path import parse_path
from fontTools.svgLib.path.parser import _tokenize_path
from fontTools.svgLib.path.shapes import PathBuilder
from lxml import etree as ET
from PIL import ImageColor

from catalog import ANDROID, need
from static_svg import LINK, SVG, URL, viewport

AAPT = "{http://schemas.android.com/aapt}"
INHERIT = {
    "fill",
    "fill-opacity",
    "fill-rule",
    "stroke",
    "stroke-width",
    "stroke-opacity",
    "stroke-linecap",
    "stroke-linejoin",
    "stroke-miterlimit",
    "visibility",
}


class RasterRequired(Exception):
    """A valid scene with paint, clipping or geometry outside this vector subset."""


def supported(ok, why):
    if not ok:
        raise RasterRequired(why)


def fmt(x):
    need(math.isfinite(x), "nonfinite SVG coordinate")
    if abs(x) < 1e-12:
        return "0"
    return f"{x:.12g}"


def transform(text):
    matrix = Identity
    while text.strip():
        piece = re.match(r"[\s,]*(matrix|translate|scale|rotate)\s*\(([^)]+)\)", text)
        supported(piece, "non-orthogonal transform")
        a = [float(z) for z in re.split(r"[\s,]+", piece[2].strip())]
        if piece[1] == "matrix":
            need(len(a) == 6, "invalid matrix")
            matrix = matrix.transform(Transform(*a))
        elif piece[1] == "translate":
            need(len(a) in (1, 2), "invalid translation")
            matrix = matrix.translate(*a)
        elif piece[1] == "scale":
            need(len(a) in (1, 2), "invalid scaling")
            matrix = matrix.scale(*a)
        else:
            need(len(a) in (1, 3), "invalid rotation")
            x, y = a[1:] if len(a) == 3 else (0, 0)
            matrix = matrix.translate(x, y).rotate(math.radians(a[0])).translate(-x, -y)
        text = text[piece.end() :]
    return matrix


def group(parent, matrix):
    if matrix == Identity:
        return parent
    a, b, c, d, tx, ty = matrix
    sx = math.hypot(a, b)
    supported(sx and abs(a * c + b * d) < 1e-6 * sx * math.hypot(c, d), "skew")
    sy = (a * d - b * c) / sx
    attrs = {
        "translateX": tx,
        "translateY": ty,
        "rotation": math.degrees(math.atan2(b, a)),
        "scaleX": sx,
        "scaleY": sy,
    }
    return ET.SubElement(
        parent,
        "group",
        {
            ANDROID + k: fmt(v)
            for k, v in attrs.items()
            if abs(v - (1 if k.startswith("scale") else 0)) > 1e-10
        },
    )


def geometry(el):
    if el.tag == SVG + "path":
        raw = el.get("d", "")
    else:
        obj = deepcopy(el)
        obj.attrib.pop("transform", None)
        if obj.tag == SVG + "rect":
            rx, ry = obj.get("rx"), obj.get("ry")
            if rx or ry:
                obj.set("rx", fmt(min(float(rx or ry), float(obj.get("width")) / 2)))
                obj.set("ry", fmt(min(float(ry or rx), float(obj.get("height")) / 2)))
        path = PathBuilder()
        supported(path.add_path_from_element(obj) and len(path.paths) == 1, "non-path object")
        raw = path.paths[0]
    # Preserve every command and parameter, including compact arcs that Android tokenizes differently.
    need(re.fullmatch(r"[0-9AacChHlLMmQqSsTtVvZzeE+.,\s-]+", raw), "invalid path data")
    d = " ".join(_tokenize_path(raw))
    supported(0 < len(d) < 32000, "Android XML string limit")
    return d


def color(value, alpha=1.0):
    match = re.fullmatch(r"rgb\(\s*([0-9.]+)%,\s*([0-9.]+)%,\s*([0-9.]+)%\s*\)", value)
    rgb = (
        [round(float(v) * 255 / 100) for v in match.groups()] if match else ImageColor.getrgb(value)
    )
    need(0 <= alpha <= 1 and len(rgb) == 3, "unexpected colour")
    return "#" + "".join(f"{n:02X}" for n in [round(255 * alpha), *rgb])


def point(defs, field, default):
    val = defs.get(field, default)
    if val.endswith("%"):
        supported(defs.get("gradientUnits") != "userSpaceOnUse", "relative user-space gradient")
        return float(val[:-1]) / 100
    return float(val)


def gradient(node, name, source, ids):
    defs = {}
    stops = []
    kind = source.tag
    supported(kind in (SVG + "linearGradient", SVG + "radialGradient"), "pattern")
    while source is not None:
        supported(source.tag == kind, "mixed gradient references")
        defs = {**source.attrib, **defs}
        if not stops:
            stops = list(source.iterchildren(SVG + "stop"))
        ref = source.get(LINK) or source.get("href")
        source = ids[ref[1:]] if ref else None
    supported(defs.get("spreadMethod", "pad") == "pad", "gradient spread")
    matrix = transform(defs.get("gradientTransform", ""))
    if defs.get("gradientUnits", "objectBoundingBox") == "objectBoundingBox":
        bounds = BoundsPen(None)
        parse_path(node.get(ANDROID + "pathData"), bounds)
        left, top, right, bottom = bounds.bounds
        matrix = Identity.translate(left, top).scale(right - left, bottom - top).transform(matrix)
    a, b, c, d, _, _ = matrix
    if kind == SVG + "linearGradient":
        sx, sy = point(defs, "x1", "0"), point(defs, "y1", "0")
        vx, vy = point(defs, "x2", "1") - sx, point(defs, "y2", "0") - sy
        x, y = matrix.transformPoint((sx, sy))
        # Transform the normal to the colour bands, not the bounding rectangle.
        # This preserves the gradient under non-uniform scaling of its object box.
        nx, ny = d * vx - b * vy, a * vy - c * vx
        supported(nx * nx + ny * ny > 0, "degenerate gradient")
        scale = (a * d - b * c) * (vx * vx + vy * vy) / (nx * nx + ny * ny)
        attrs = dict(
            type="linear",
            startX=fmt(x),
            startY=fmt(y),
            endX=fmt(x + scale * nx),
            endY=fmt(y + scale * ny),
        )
    else:
        supported(
            abs(a * a + b * b - c * c - d * d) < 1e-6 * (a * a + b * b)
            and abs(a * c + b * d) < 1e-6 * (a * a + b * b),
            "elliptical radial gradient",
        )
        supported(
            all(defs.get(f, defs.get(k)) == defs.get(k) for f, k in (("fx", "cx"), ("fy", "cy"))),
            "off-centre radial gradient",
        )
        x, y = matrix.transformPoint((point(defs, "cx", ".5"), point(defs, "cy", ".5")))
        attrs = dict(
            type="radial",
            centerX=fmt(x),
            centerY=fmt(y),
            gradientRadius=fmt(point(defs, "r", ".5") * math.hypot(a, b)),
        )
    attr = ET.SubElement(node, AAPT + "attr", {"name": "android:" + name})
    g = ET.SubElement(attr, "gradient", {ANDROID + k: v for k, v in attrs.items()})
    supported(len(stops) >= 2, "missing gradient colours")
    for stop in stops:
        ink = color(stop.get("stop-color", "black"), float(stop.get("stop-opacity", 1)))
        offset = stop.get("offset", "0")
        if offset.endswith("%"):
            offset = fmt(float(offset[:-1]) / 100)
        ET.SubElement(g, "item", {ANDROID + "offset": offset, ANDROID + "color": ink})


def drawable(root, title):
    box, (w, h) = viewport(root)
    x, y, width, height = box
    if root.get("preserveAspectRatio") != "none":
        scale = min(w / width, h / height)
        x -= (w / scale - width) / 2
        y -= (h / scale - height) / 2
        width, height = w / scale, h / scale
    ids = {e.get("id"): e for e in root.iter() if e.get("id")}
    ns = {"android": ANDROID[1:-1]}
    if any(e.tag in (SVG + "linearGradient", SVG + "radialGradient") for e in root.iter()):
        ns["aapt"] = AAPT[1:-1]
    vector = ET.Element(
        "vector",
        {
            ANDROID + "width": fmt(24 * w / max(w, h)) + "dp",
            ANDROID + "height": fmt(24 * h / max(w, h)) + "dp",
            ANDROID + "viewportWidth": fmt(width),
            ANDROID + "viewportHeight": fmt(height),
        },
        nsmap=ns,
    )

    def emit(el, parent, inherited, matrix):
        tag = ET.QName(el).localname
        if (
            tag
            in (
                "defs",
                "title",
                "desc",
                "description",
                "linearGradient",
                "radialGradient",
                "clipPath",
                "filter",
                "mask",
                "pattern",
                "marker",
            )
            or el.get("display") == "none"
        ):
            return
        supported(
            not any(k in el.attrib for k in ("mask", "filter", "clipPath"))
            and el.get("stroke-dasharray", "none") == "none"
            and el.get("marker", "none") == "none"
            and el.get("mix-blend-mode", "normal") == "normal"
            and el.get("isolation", "auto") == "auto"
            and el.get("color-interpolation", "sRGB") == "sRGB",
            "mask, filter, nonstandard paint or clipping",
        )
        props = {**inherited, **{k: v for k, v in el.attrib.items() if k in INHERIT}}
        opacity = float(el.get("opacity", 1))
        matrix = matrix.transform(transform(el.get("transform", "")))
        if el.get("clip-path"):
            clip = ids[URL.fullmatch(el.get("clip-path"))[1]]
            supported(
                len(clip) == 1
                and clip.tag == SVG + "clipPath"
                and clip.get("clipPathUnits", "userSpaceOnUse") == "userSpaceOnUse"
                and not clip.get("transform")
                and (not clip[0].get("transform") or clip[0].tag == SVG + "rect")
                and not clip[0].get("clip-path"),
                "complex clip",
            )
            parent = group(ET.SubElement(parent, "group"), matrix)
            shape = deepcopy(clip[0])
            if shape.get("transform"):
                tr = transform(shape.get("transform"))
                supported(tr[:4] == Identity[:4], "transformed clipping path")
                for axis, offs in zip(("x", "y"), tr[4:]):
                    shape.set(axis, fmt(float(shape.get(axis, 0)) + offs))
            fill = "evenOdd" if clip[0].get("clip-rule") == "evenodd" else "nonZero"
            ET.SubElement(
                parent,
                "clip-path",
                {ANDROID + "pathData": geometry(shape), ANDROID + "fillType": fill},
            )
            matrix = Identity
        if tag in ("svg", "g"):
            supported(opacity == 1, "group opacity")
            for child in el:
                emit(child, parent, props, matrix)
            return
        if tag == "use":
            supported(
                opacity == 1 and not el.get("width") and not el.get("height"),
                "sized or translucent use",
            )
            ref = (el.get("href") or el.get(LINK))[1:]
            emit(
                ids[ref],
                parent,
                props,
                matrix.translate(float(el.get("x", 0)), float(el.get("y", 0))),
            )
            return
        if props.get("visibility", "visible") != "visible":
            return
        paints = {"fill": props.get("fill", "black"), "stroke": props.get("stroke", "none")}
        if set(paints.values()) == {"none"} or opacity == 0:
            return
        supported(opacity == 1 or "none" in paints.values(), "composite opacity")
        node = ET.SubElement(group(parent, matrix), "path", {ANDROID + "pathData": geometry(el)})
        if props.get("fill-rule", "nonzero") == "evenodd":
            node.set(ANDROID + "fillType", "evenOdd")
        for field, value in paints.items():
            if value == "none":
                continue
            alpha = float(props.get(field + "-opacity", 1)) * opacity
            name = field + "Color"
            if ref := URL.fullmatch(value):
                if alpha != 1:
                    node.set(ANDROID + field + "Alpha", fmt(alpha))
                gradient(node, name, ids[ref[1]], ids)
            else:
                node.set(ANDROID + name, color(value, alpha))
            if field == "stroke":
                a, b, c, d, _, _ = matrix
                supported(
                    abs(a * a + b * b - c * c - d * d) < 1e-6 * (a * a + b * b), "nonuniform stroke"
                )
                node.set(ANDROID + "strokeWidth", props.get("stroke-width", "1").removesuffix("px"))
                for key, dest in [
                    ("linejoin", "LineJoin"),
                    ("linecap", "LineCap"),
                    ("miterlimit", "MiterLimit"),
                ]:
                    if "stroke-" + key in props:
                        node.set(ANDROID + "stroke" + dest, props["stroke-" + key])

    emit(root, vector, {}, Identity.translate(-x, -y))
    need(vector.find(".//path") is not None, "empty Android vector")
    ET.indent(vector, space="    ")
    return ("<!-- " + title + " -->\n").encode() + ET.tostring(vector, encoding="UTF-8") + b"\n"
