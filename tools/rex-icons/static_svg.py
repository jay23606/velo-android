"""A small, fail-closed SVG profile for pinned, static publisher artwork only."""

import base64
import io
import math
import re
import struct
import zlib
from collections import defaultdict

from lxml import etree as ET
from PIL import Image

from catalog import digest, need

SVG = "{http://www.w3.org/2000/svg}"
LINK = "{http://www.w3.org/1999/xlink}href"
SODI = "{http://sodipodi.sourceforge.net/DTD/sodipodi-0.dtd}"
PUBLIC = '<!DOCTYPE svg PUBLIC "-//W3C//DTD SVG 1.1//EN" "http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd">'
PROLOGS = {
    ("pnpm", "primary"): "94a665893839b1e13325df98ceb40fd5193b6c56ba695abd415677f493e9fb5c",
    ("pnpm", "onDark"): "803a44f9ad010770ee3de60a629852b5aecebb7a9657a95bf777351d0f38f8eb",
    ("rclone", "primary"): "bfc8f1b25ada3a31cf3c25eb818d46c11c78717c0ca0d3d42c00f25af69b3eb5",
    ("rclone", "monoOnLight"): "aebfc2896970f26040120faba0535634857ee5df76f6f94d4dfa5f86e9d990e7",
    ("rclone", "monoOnDark"): "1f79798f28126cf1a0f6833a9739f774bfd131223023fa886ee922cc6bb9fc9b",
}
BASH = "b12d8eb31ae09f9ddfa5f91d276ff8f9160136016fbf703d3e494f9af832d869"
FISH = "19d4cefc94893d8f49f6eb86f0b67f5b1d548e1c4d57a575d8aa32a1af9397ae"
FISH_IMAGES = {
    "image1": (
        649,
        "28afc2ff9d6579f946a1079ede32341fec593bd8df5a84eab830cfb890e319b6",
        (106, 360),
        "L",
        38160,
    ),
    "Image": (
        4123,
        "2e72c20d79fa9ad782be3aa59426eaeeedcc9e81c4340ac1d36a62ef6437a3f1",
        (170, 76),
        "RGBA",
        51680,
    ),
}
TAGS = set(
    """svg defs style rect g title desc description path polyline line polygon circle ellipse
    use stop clipPath pattern linearGradient radialGradient mask filter marker feGaussianBlur
    feOffset feColorMatrix feBlend feComposite feFlood feMerge feMergeNode image""".split()
)
PAINT = set(
    """color fill fill-opacity fill-rule clip-rule clip-path mask mask-type stroke stroke-width
    stroke-linecap stroke-linejoin stroke-opacity stroke-miterlimit stroke-dasharray stroke-dashoffset
    opacity stop-color stop-opacity display visibility filter overflow isolation mix-blend-mode
    color-interpolation color-interpolation-filters color-rendering image-rendering shape-rendering
    enable-background marker""".split()
)
# The profile can't draw text. Remove editor defaults instead of passing font names to a backend.
INERT = set(
    """font-style font-weight font-size line-height font-family letter-spacing word-spacing
    font-variant font-stretch -inkscape-font-specification text-rendering solid-color solid-opacity""".split()
)
ATTRS = PAINT | set(
    """viewBox preserveAspectRatio width height d x y x1 x2 y1 y2 rx ry r cx cy
    fx fy transform points gradientTransform gradientUnits offset spreadMethod clipPathUnits
    maskUnits maskContentUnits filterUnits primitiveUnits in in2 result stdDeviation flood-opacity
    flood-color dx dy type operator k2 k3 values mode refX refY orient patternUnits clipPath""".split()
)
FRAGMENT = r"[\w.-]+"
URL = re.compile(r"url\(#(" + FRAGMENT + r")\)")
PNG = b"\x89PNG\r\n\x1a\n"


def png(data):
    need(data.startswith(PNG), "invalid PNG signature")
    pos = 8
    chunks = []
    while pos < len(data):
        need(pos + 12 <= len(data), "truncated PNG")
        n, tag = struct.unpack_from(">I4s", data, pos)
        end = pos + 8 + n
        need(
            end + 4 <= len(data)
            and tag not in (b"acTL", b"fcTL", b"fdAT")
            and zlib.crc32(data[pos + 4 : end]) == struct.unpack_from(">I", data, end)[0],
            "invalid or animated PNG",
        )
        chunks.append(tag)
        pos = end + 4
        if tag == b"IEND":
            need(n == 0 and pos == len(data), "trailing PNG payload")
            break
    need(
        chunks
        and chunks[0] == b"IHDR"
        and chunks[-1] == b"IEND"
        and chunks.count(b"IHDR") == 1
        and b"IDAT" in chunks,
        "invalid PNG chunks",
    )
    im = Image.open(io.BytesIO(data), formats=["PNG"])
    need(im.width * im.height <= 16 * 1024**2 and not im.is_animated, "unsupported publisher PNG")
    im.load()
    return im


def fish_layer(node):
    ident = node.get("id")
    need(ident in FISH_IMAGES and "href" not in node.attrib, "unknown Fish image")
    length, sha, size, mode, count = FISH_IMAGES[ident]
    encoded = re.fullmatch(
        r"data:image/png;base64, ([a-zA-Z0-9+/]{2,5500}={0,2})", node.get(LINK, "")
    )
    need(encoded, f"invalid encoding for {ident}")
    data = base64.b64decode(encoded[1], validate=True)
    need(
        len(data) == length
        and digest(data) == sha
        and base64.b64encode(data).decode() == encoded[1],
        f"changed Fish layer {ident}",
    )
    im = png(data)
    need(
        im.size == size and im.mode == mode and data[24] == 8 and len(im.tobytes()) == count,
        f"unexpected Fish pixels {ident}",
    )
    # Supply the renderer a fresh in-memory pixel container, without source metadata or filenames.
    clean = io.BytesIO()
    Image.frombytes(mode, size, im.tobytes()).save(clean, format="PNG")
    node.set(LINK, "data:image/png;base64," + base64.b64encode(clean.getvalue()).decode())


def bash_fallback(svg):
    head, body = svg.replace("\r\n", "\n").split('<style type="text/css">')
    need(
        head.count("<!DOCTYPE") == 1
        and head.count("<!ENTITY") == 8
        and head.count('viewBox="0 0 128 128"') == 1,
        "unexpected Bash prolog",
    )
    style, rest = body.split("</style>")
    hidden, drawable = rest.split('<g i:extraneous="self">')
    need(
        re.fullmatch(
            r'\s*<switch>\s*<foreignObject requiredExtensions="&ns_ai;" x="0" y="0" width="1" height="1">'
            r'\s*<i:pgfRef\s+xlink:href="#adobe_illustrator_pgf">\s*</i:pgfRef>\s*</foreignObject>\s*',
            hidden,
        ),
        "unexpected Bash switch",
    )
    visible, tail = drawable.split("</switch>")
    need(
        re.fullmatch(
            r'\s*<i:pgf  id="adobe_illustrator_pgf">'
            r"(?:\s*<!\[CDATA\[[A-Za-z0-9+/=\s]+\]\]>){142}\s*</i:pgf>\s*</svg>\s*",
            tail,
        ),
        "unexpected Bash editor metadata",
    )
    return (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 128 128">'
        '<style type="text/css">' + style + "</style><g>" + visible + "</svg>"
    )


def declarations(text):
    result = {}
    for item in text.split(";"):
        if not item.strip():
            continue
        key, sep, value = item.partition(":")
        key, value = key.strip(), value.strip()
        need(
            sep and key in PAINT | INERT and value and not re.search(r"[\\@!{}:/]", value),
            f"unsupported style property {key!r}",
        )
        if key in PAINT:
            result[key] = value
    return result


def styles(root, dark):
    """Resolve ordered class rules followed by inline declarations. There is no CSS loader."""
    result = []
    for node in list(root.iter(SVG + "style")):
        need(
            not len(node)
            and node.get("type", "text/css") == "text/css"
            and set(node.attrib) <= {"type"},
            "unsupported stylesheet",
        )
        css = node.text or ""
        light, sep, override = css.partition("@media (prefers-color-scheme: dark)")
        if sep:
            override = override.strip()
            need(override.startswith("{") and override.endswith("}"), "unsupported media rule")
            override = override[1:-1]
        for text, apply in ((light, True), (override, dark)):
            while text.strip():
                rule = re.match(r"\s*([.\w,\s-]+)\{([^{}]*)\}", text)
                need(rule, "unsupported CSS rule")
                names = [name.strip() for name in rule[1].split(",")]
                need(all(re.fullmatch(r"\.[\w-]+", n) for n in names), "unsupported CSS selector")
                props = declarations(rule[2])
                if apply:
                    result.append(({n[1:] for n in names}, props))
                text = text[rule.end() :]
        node.getparent().remove(node)
    return result


def dimension(text):
    found = re.fullmatch(r"([0-9.]+)(px|pt|mm)?", text or "")
    need(found, f"unresolved absolute SVG dimension {text!r}")
    value = float(found[1]) * {"mm": 96 / 25.4, "pt": 96 / 72}.get(found[2], 1)
    need(0 < value <= 65536, "invalid SVG dimension")
    return value


def viewport(root):
    if "viewBox" not in root.attrib:
        w, h = dimension(root.get("width")), dimension(root.get("height"))
        root.set("viewBox", f"0 0 {w} {h}")
    box = [float(x) for x in re.split(r"[,\s]+", root.get("viewBox").strip())]
    need(
        len(box) == 4
        and all(math.isfinite(x) and abs(x) <= 65536 for x in box)
        and min(box[2:]) > 0,
        "invalid SVG viewport",
    )
    wh = (root.get("width"), root.get("height"))
    if wh in ((None, None), ("100%", "100%")):
        size = box[2:]
    else:
        size = [dimension(v) for v in wh]
    need(
        root.get("preserveAspectRatio", "xMidYMid") in ("none", "xMidYMid", "xMidYMid meet"),
        "unsupported alignment",
    )
    return box, size


def safe_value(key, value):
    need(key in ATTRS, f"unsupported SVG attribute {key!r}")
    if key == "fill":
        # The Elixir Figma export supplies a concrete fallback. No variables are defined here.
        var = re.fullmatch(r"var\(--fill-0, (#[0-9A-F]{6}|white|black)\)", value)
        if var:
            value = var[1]
    if URL.fullmatch(value):
        return value
    need(
        not re.search(r"[\\:;/@!{}]|(?i:url|var|expression|src|image-set)\s*\(", value)
        and not re.search(
            r"(?!matrix|translate|scale|rotate|skewX|skewY|rgb)\b[a-zA-Z-]+\s*\(", value
        ),
        f"unsupported SVG value on {key}",
    )
    return value


def references(root, ids, edges):
    # Repeated unused editor group labels occur in Jupyter. Only unambiguous targets survive.
    targets = {s for refs in edges.values() for s in refs}
    need(all(len(ids[name]) == 1 for name in targets), "ambiguous or unresolved fragment")
    for name, items in ids.items():
        if name not in targets and not any(el.tag == SVG + "image" for el in items):
            for el in items:
                el.attrib.pop("id")
    count = 0

    def visit(el, stack):
        nonlocal count
        count += 1
        need(count < 50000 and len(stack) < 96 and el not in stack, "recursive or large SVG")
        for child in el:
            visit(child, stack + [el])
        for target in edges.get(el, []):
            visit(ids[target][0], stack + [el])

    visit(root, [])


def parse(key, role, data, sha):
    need(len(data) <= 2 << 20 and digest(data) == sha, "unverified publisher SVG")
    text = data.decode("utf-8-sig")
    if sha == BASH and (key, role) == ("bash", "primary"):
        text = bash_fallback(text)
    elif "<!DOCTYPE" in text:
        need(sha == PROLOGS.get((key, role)) and text.count(PUBLIC) == 1, "unreviewed prolog")
        text = text.replace(PUBLIC, "")
    need(
        not re.search(
            r"<!DOCTYPE|<!ENTITY|<\?(?!xml\s)|<script|<foreignObject|\bon\w+\s*=", text, re.I
        )
        and "\0" not in text,
        "active content in SVG",
    )
    root = ET.fromstring(
        text.encode(),
        ET.XMLParser(
            encoding="UTF-8",
            no_network=True,
            resolve_entities=False,
            load_dtd=False,
            remove_comments=True,
            huge_tree=False,
        ),
    )
    need(
        root.tag == SVG + "svg" and len(root.findall(".//" + SVG + "svg")) == 0,
        "unexpected SVG root",
    )
    for el in list(root.iter(SVG + "metadata", SODI + "namedview")):
        el.getparent().remove(el)
    rules = styles(root, role == "onDark")
    ids, edges = defaultdict(list), defaultdict(list)
    fish = (key, role, sha) == ("fish", "primary", FISH)
    images = []
    for i, el in enumerate(root.iter()):
        tag = ET.QName(el).localname
        need(i < 10000 and el.tag == SVG + tag and tag in TAGS, f"unsupported SVG element {tag}")
        if el.get("id"):
            ids[el.get("id")].append(el)
        if tag == "image":
            need(fish, "unreviewed embedded image")
            fish_layer(el)
            images.append(el.get("id"))
        if tag in ("title", "desc", "description"):
            need(not len(el), "non-text SVG description")
        else:
            need(not (el.text or "").strip(), f"unexpected content in {tag}")
        classes = set(el.attrib.pop("class", "").split())
        for selectors, props in rules:
            if selectors & classes:
                el.attrib.update(props)
        el.attrib.update(declarations(el.attrib.pop("style", "")))
        for attr, value in list(el.attrib.items()):
            name = ET.QName(attr).localname
            need(
                not name.lower().startswith("on") and name not in ("src", "base"),
                "active SVG attribute",
            )
            if name == "href":
                need(
                    attr in (LINK, "href") and not ("href" in el.attrib and LINK in el.attrib),
                    "ambiguous href",
                )
                if tag != "image":
                    need(
                        tag in ("use", "linearGradient", "radialGradient", "pattern")
                        and re.fullmatch("#" + FRAGMENT, value),
                        "external href",
                    )
                    edges[el].append(value[1:])
            elif attr == "id":
                continue
            elif attr.startswith("{") or attr in (
                "version",
                "role",
                "aria-label",
                "aria-labelledby",
                "data-name",
            ):
                del el.attrib[attr]
            else:
                value = safe_value(attr, value)
                el.set(attr, value)
                if match := URL.fullmatch(value):
                    edges[el].append(match[1])
    if fish:
        need(
            sorted(images) == ["Image", "image1"] and len(root.findall(".//" + SVG + "path")) == 47,
            "incomplete Fish scene",
        )
    references(root, ids, edges)
    # Android has no currentColor. Resolve the static cascade after class and inline CSS.
    # When a use-site can change it, require an explicit review instead of guessing.
    for el in root.iter():
        for prop in ("fill", "stroke", "stop-color", "flood-color"):
            if el.get(prop) != "currentColor":
                continue
            need(root.find(".//" + SVG + "use") is None, "context-dependent currentColor")
            inherited = (n.get("color") for n in [el, *el.iterancestors()])
            ink = next((v for v in inherited if v and v != "currentColor"), "#000000")
            need(not ink.startswith("url("), "unresolved currentColor")
            el.set(prop, ink)
    viewport(root)
    return root
