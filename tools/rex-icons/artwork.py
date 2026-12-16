"""Compile audited SVG editions, preserving publisher PNGs byte for byte."""

import io
from copy import deepcopy
from importlib import metadata
from pathlib import Path

import resvg_py
from lxml import etree as ET
from PIL import Image, ImageChops

from catalog import RES, ROLES, basename, digest, need, roles
from optics import probe
from placement import BOUNDS, reviewed, visible
from sources import BASH_REFERENCE, original
from static_svg import LINK, PNG, SVG, parse, png, viewport
from vector import RasterRequired, color, drawable, fmt

# The largest 30 dp Medium face scales to 35.3 dp. Oversample even at density boundaries.
DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
RASTER_DP = 64
PNG_ORIGINALS = {"clang"}


def versions():
    engine = Path(resvg_py.resvg_py.__file__)
    return {
        "packages": {
            name: metadata.version(name)
            for name in ("fonttools", "jsonschema", "lxml", "pillow", "resvg-py")
        },
        "resvg": resvg_py.__resvg_version__,
        "resvgBinarySha256": digest(engine.read_bytes()),
    }


def render(root, side):
    _, size = viewport(root)
    node = deepcopy(root)
    for name, n in zip(("width", "height"), size):
        node.set(name, fmt(side * n / max(size)))
    raw = resvg_py.svg_to_bytes(
        svg_string=ET.tostring(node, encoding="unicode"), skip_system_fonts=True, dpi=96
    )
    im = png(raw)
    need(im.mode == "RGBA" and max(im.size) == side and im.getbbox(), "empty or unexpected raster")
    return raw, im


def palette(root):
    """Only paints that can reach the artwork. A mask colour isn't an ink."""
    ids = {e.get("id"): e for e in root.iter() if e.get("id")}
    result = set()

    def visit(el, fill, stroke):
        tag = ET.QName(el).localname
        if (
            tag in ("defs", "mask", "filter", "clipPath", "marker", "pattern")
            or el.get("display") == "none"
        ):
            return
        fill, stroke = el.get("fill", fill), el.get("stroke", stroke)
        if tag == "use":
            visit(ids[(el.get("href") or el.get(LINK))[1:]], fill, stroke)
            return
        if tag in ("path", "circle", "ellipse", "polygon", "polyline", "rect", "line"):
            for v in (fill, stroke):
                if v != "none":
                    result.add(v if v.startswith("url") else color(v))
        for child in el:
            visit(child, fill, stroke)

    visit(root, "black", "none")
    return sorted(result)


def _svg_canvas(box, size):
    x, y, w, h = box
    return ET.Element(
        SVG + "svg",
        viewBox=f"{fmt(x)} {fmt(y)} {fmt(w)} {fmt(h)}",
        width=fmt(size[0]),
        height=fmt(size[1]),
    )


def _lift_clang_png(raw):
    im = png(raw).convert("RGBA")
    lifted = Image.new("RGBA", im.size)
    pixels = [
        (
            min(255, int(92 + r * 0.64)),
            min(255, int(156 + g * 0.39)),
            min(255, int(186 + b * 0.27)),
            a,
        )
        if a
        else (0, 0, 0, 0)
        for r, g, b, a in im.getdata()
    ]
    lifted.putdata(pixels)
    buf = io.BytesIO()
    lifted.save(buf, format="PNG")
    return buf.getvalue(), lifted


def presentation(key, row, root, role="primary"):
    if key == "php":
        paths = root.findall(".//" + SVG + "path")
        selected = [node for node in paths if node.get("fill") == "#000000"]
        need(len(selected) == 3 and len(paths) == 11, "unexpected PHP letter set")
        for node in paths:
            if node.get("fill") is not None and node not in selected:
                node.set("fill", "none")
    elif key == "goose":
        rects = root.findall(".//" + SVG + "rect")
        groups = root.findall(SVG + "g")
        need(len(rects) == 1 and len(groups) == 1, "unexpected Goose structure")
        canvas = _svg_canvas((454, 416, 1160, 1158), (1160, 1158))
        group = deepcopy(groups[0])
        for p in group.findall(".//" + SVG + "path"):
            p.set("fill", "#000000")
        canvas.append(group)
        root = canvas
    elif key == "sanity":
        paths = root.findall(".//" + SVG + "path")
        need(len(paths) == 1, "unexpected Sanity path set")
        canvas = _svg_canvas((66, 98, 378, 314), (378, 314))
        p = deepcopy(paths[0])
        p.set("fill", "#000000")
        canvas.append(p)
        root = canvas
    elif key == "mastra":
        groups = root.findall(SVG + "g")
        need(len(groups) == 1 and len(root.findall(SVG + "path")) == 1, "unexpected Mastra structure")
        canvas = _svg_canvas((38, 98, 324, 204), (324, 204))
        group = deepcopy(groups[0])
        for p in group.findall(".//" + SVG + "path"):
            p.set("fill", "#000000")
        canvas.append(group)
        root = canvas
    elif key == "micro":
        paths = root.findall(".//" + SVG + "path")
        need(len(paths) == 2 and paths[1].get("fill") == "#ffffff", "unexpected Micro path set")
        canvas = _svg_canvas((27, 26, 50.5, 61.5), (50.5, 61.5))
        p = deepcopy(paths[1])
        p.set("fill", "#000000")
        p.attrib.pop("stroke-width", None)
        canvas.append(p)
        root = canvas
    elif key == "tilt":
        paths = root.findall(".//" + SVG + "path")
        need(len(paths) == 2 and paths[1].get("fill") == "white", "unexpected Tilt path set")
        canvas = _svg_canvas((5.6, 5.6, 12.8, 12.8), (12.8, 12.8))
        p = deepcopy(paths[1])
        p.set("fill", "#000000")
        canvas.append(p)
        root = canvas
    elif key == "emacs":
        paths = root.findall(".//" + SVG + "path")
        need(len(paths) == 4 and paths[3].get("fill") == "#ffffff", "unexpected Emacs path set")
        canvas = _svg_canvas((99, 80, 292, 344), (292, 344))
        p = deepcopy(paths[3])
        p.set("fill", "#000000")
        p.attrib.pop("fill-opacity", None)
        canvas.append(p)
        root = canvas
    elif key == "btop":
        paths = root.findall(".//" + SVG + "path")
        need(
            len(paths) == 3 and paths[2].get("fill") == "url(#red-stripes)",
            "unexpected btop path set",
        )
        canvas = _svg_canvas((0, 0, 49, 80), (49, 80))
        defs = ET.SubElement(canvas, SVG + "defs")
        grad = ET.SubElement(
            defs, SVG + "linearGradient", id="btop-red", x1="0", y1="0", x2="0", y2="1"
        )
        for offset, stop_color in (
            ("0", "#FF6E63"),
            ("0.25", "#FF554A"),
            ("0.5", "#F53E32"),
            ("0.75", "#E02E24"),
            ("1", "#CC241C"),
        ):
            ET.SubElement(grad, SVG + "stop", {"offset": offset, "stop-color": stop_color})
        p = deepcopy(paths[2])
        p.set("fill", "url(#btop-red)")
        canvas.append(p)
        root = canvas
    elif key == "d2":
        paths = root.findall(".//" + SVG + "path")
        need(len(paths) == 8, "unexpected D2 path set")
        canvas = _svg_canvas((17.4, 22.6, 46, 45.6), (46, 45.6))
        for src, tint in zip(paths[5:8], ("#5E83FA", "#9DB2FF", "#3C63EB")):
            p = deepcopy(src)
            p.set("fill", tint)
            canvas.append(p)
        root = canvas
    elif key == "hermes":
        strokes = [p for p in root.findall(".//" + SVG + "path") if p.get("stroke-width") == "2.5"]
        need(len(strokes) == 2, "unexpected Hermes serpent strokes")
        for p in strokes:
            p.set("stroke-width", "3.8")
        for el in root.iter():
            if isinstance(el.tag, str) and el.get("opacity"):
                el.set("opacity", "1")
        root.set("viewBox", "9 5 46 52")
        root.set("width", "46")
        root.set("height", "52")
    elif key == "hunk":
        paths = root.findall(".//" + SVG + "path")
        need(
            len(paths) == 1
            and paths[0].get("d") == "M0 0h100v99H0zM6 5H46V28H94V93H54V70H46V93H6z",
            "unexpected Hunk path",
        )
        paths[0].set("d", "M0 0h100v99H0zM10 10H45V32H90V89H55V67H45V89H10z")
        if role == "monoOnLight":
            paths[0].set("fill", "#000000")
        elif role == "monoOnDark":
            paths[0].set("fill", "#FFFFFF")
        root.set("viewBox", "0 0 100 99")
        root.set("width", "100")
        root.set("height", "99")
    if "colorHex" in row:
        need(palette(root) == ["#FF000000"], "expected an uncoloured mask")
        root.set("fill", f"#{row['colorHex']:06X}")
        need(palette(root) == [f"#FF{row['colorHex']:06X}"], "unresolved fixed mask colour")
    return root


def compare_bash(cache, root):
    _, im = render(root, 128)
    publisher = png(original(cache, BASH_REFERENCE)).convert("RGBA")
    a, b = [i.getchannel("A").point(lambda x: 255 if x >= 128 else 0) for i in (im, publisher)]
    common = ImageChops.darker(a, b).histogram()[255]
    union = ImageChops.lighter(a, b).histogram()[255]
    need(common / union > 0.98, "Bash fallback mask differs from the publisher PNG")
    ident = [
        max(abs(x - y) for x, y in zip(one[:3], two[:3]))
        for one, two in zip(im.get_flattened_data(), publisher.get_flattened_data())
        if one[3] == two[3] == 255
    ]
    need(ident and sum(d <= 3 for d in ident) > 0.87 * len(ident), "Bash publisher colours differ")


def check_bounds(key, role, root):
    if key not in BOUNDS:
        return
    _, im = render(root, 2048)
    left, top, right, bottom = im.getbbox()
    measured = (right - left, bottom - top)
    need(
        all(abs(w - 2048 * v) <= 2.1 for w, v in zip(measured, visible(key, role))),
        f"unreviewed painted bounds for {key}/{role}: {measured}",
    )


def neutral(im):
    r, g, b, a = im.convert("RGBA").split()
    return not any(ImageChops.darker(ImageChops.difference(x, g), a).getbbox() for x in (r, b))


def simple_path(root):
    paths = root.findall(SVG + "path")
    box, size = viewport(root)
    need(
        box == [0, 0, 24, 24]
        and size[0] == size[1]
        and len(paths) == 1
        and set(paths[0].attrib) == {"d"}
        and all(child.tag in (SVG + "path", SVG + "title") for child in root)
        and not set(root.attrib) - {"viewBox", "role", "width", "height", "fill"},
        "expected one untransformed Simple Icons path on the 24-unit grid",
    )
    return paths[0].get("d")


def compile_role(cache, title, key, row, role, data):
    raw = original(cache, data)
    meta = {"source": data["artworkSha256"], "role": role}
    files = {}
    if raw.startswith(PNG):
        need(key in PNG_ORIGINALS and role == "primary", f"unreviewed PNG for {key}")
        if key == "clang":
            out_bytes, image = _lift_clang_png(raw)
            meta.update(method="adapted PNG", size=list(image.size))
            files[("drawable-nodpi", "png")] = out_bytes
        else:
            image = png(raw)
            meta.update(method="publisher PNG", size=list(image.size))
            files[("drawable-nodpi", "png")] = raw
    else:
        need(key not in PNG_ORIGINALS, "unexpected replacement for a publisher PNG")
        root = presentation(key, row, parse(key, role, raw, data["artworkSha256"]), role)
        box, size = viewport(root)
        if row.get("source", "").startswith("simple-icons:"):
            simple_path(root)
        paint = palette(root)
        meta.update(viewBox=box, size=size, paint=paint)
        if role.startswith("mono") or row["treatment"] in ("monochrome", "tintable"):
            need(len(paint) == 1 and paint[0].startswith("#"), f"second ink for {key}/{role}")
        if key == "netlify":
            need(
                len(root.findall(".//" + SVG + "path")) == 7
                and set(paint) == {"#FF05BDBA", "#FFFFFFFF" if role == "onDark" else "#FF014847"},
                f"missing Netlify path or paint: {role}",
            )
        if key == "bash" and role == "primary":
            compare_bash(cache, root)
        check_bounds(key, role, root)
        _, image = render(root, 256)
        try:
            files[("drawable", "xml")] = drawable(root, title)
            meta.update(method="VectorDrawable")
        except RasterRequired as why:
            meta.update(method="rendered PNG", reason=str(why), dimensions={})
            for density, scale in DENSITIES.items():
                output, im = render(root, int(scale * RASTER_DP))
                meta["dimensions"][density] = list(im.size)
                files[("drawable-" + density, "png")] = output
    meta.update(
        neutral=neutral(image),
        baseline={str(n): probe(image, n) for n in (9, 15, 35, 60)},
    )
    return files, meta


def resources(cache, title, shapes):
    outputs, names, report = {}, {}, {}
    for key, row in sorted(shapes.items()):
        if row["review"] != "verified" or "artworkUrl" not in row:
            continue
        reviewed(key, row)
        names[key], report[key], shared = {}, {}, {}
        for role, data in roles(row):
            try:
                files, meta = compile_role(cache, title, key, row, role, data)
            except Exception as exc:
                raise ValueError(f"artwork for {key}/{role}: {exc}") from exc
            # Equal raw files can resolve differently (Netlify). Different IDs never share names.
            state = (meta["source"], tuple((target, digest(b)) for target, b in files.items()))
            name = shared.setdefault(state, "ic_glyph_" + basename(key) + ROLES[role])
            names[key][role] = name
            report[key][role] = dict(meta, drawable=name)
            for (folder, ext), body in files.items():
                path = RES / folder / f"{name}.{ext}"
                need(path not in outputs or outputs[path] == body, f"resource clash for {path}")
                outputs[path] = body
    return outputs, names, report
