#!/usr/bin/env python3
"""Compare the app's compiled resources to their static masters with a second renderer."""

import argparse
from base64 import b64decode, b64encode
from collections import defaultdict
from pathlib import Path

import numpy as np
from lxml import etree as ET
from playwright.sync_api import sync_playwright

from artwork import presentation
from catalog import ANDROID, DRAWABLE, PROJECT, digest, load_map, need, roles
from generate import report_file
from sources import CACHE, original
from static_svg import PNG, parse, png
from verify import verify

SIZES = {
    160: (9, 15, 64),
    240: (13, 23),
    320: (18, 30),
    420: (23, 39),
    480: (26, 45),
    560: (31, 53),
    640: (35, 60, 256),
}
SELECTED = {160: 160, 240: 240, 320: 320, 420: 480, 480: 480, 560: 640, 640: 640}


def masters(project, cache, shapes, report):
    """Validate before giving any data to Chromium. Share no Android conversion code."""
    for key, editions in report["logos"].items():
        row = shapes[key]
        emitted = set()
        for role, data in roles(row):
            record = editions[role]
            name = record["drawable"]
            if name in emitted:
                continue
            emitted.add(name)
            raw = original(cache, data)
            w, h = record["size"]
            if not raw.startswith(PNG):
                root = presentation(key, row, parse(key, role, raw, digest(raw)))
                root.set("width", str(1024 * w / max(w, h)))
                root.set("height", str(1024 * h / max(w, h)))
                raw = ET.tostring(root, encoding="UTF-8")
            yield name, key, record["method"], w / h, raw
    for key in report["drawings"]:
        name = shapes[key]["source"].split(":")[1]
        vector = ET.parse(project / DRAWABLE / f"{name}.xml").getroot()
        svg = ET.Element("svg", xmlns="http://www.w3.org/2000/svg", viewBox="0 0 24 24")
        for node in vector:
            ET.SubElement(
                svg,
                "path",
                fill="white",
                d=node.get(ANDROID + "pathData"),
                attrib={"fill-rule": node.get(ANDROID + "fillType").lower()},
            )
        yield name, key, "drawing", 1.0, ET.tostring(svg, encoding="UTF-8")


def references(page, data, aspect):
    mime = "png" if data.startswith(PNG) else "svg+xml"
    source = f"data:image/{mime};base64," + b64encode(data).decode()
    # Chromium can reuse scaled image data. Keep the same enlargement order as the baseline.
    sides = list(dict.fromkeys(n for values in SIZES.values() for n in values))
    encoded = page.evaluate(
        """async ([url, aspect, sizes]) => {
        const im = new Image()
        im.src = url
        await im.decode()
        return sizes.map(side => {
            const c = document.createElement('canvas')
            c.width = Math.max(1, Math.round(side * Math.min(1, aspect)))
            c.height = Math.max(1, Math.round(side / Math.max(1, aspect)))
            const g = c.getContext('2d', {willReadFrequently:true})
            g.imageSmoothingQuality = 'high'
            g.drawImage(im, 0, 0, c.width, c.height)
            return c.toDataURL('image/png').split(',')[1]
        })
    }""",
        [source, aspect, sides],
    )
    return {
        side: b64decode(value, validate=True) for side, value in zip(sides, encoded, strict=True)
    }


def bounds(alpha):
    rows, cols = np.where(alpha >= 0.5)
    return (
        [int(cols.min()), int(rows.min()), int(cols.max() + 1), int(rows.max() + 1)]
        if len(rows)
        else None
    )


def measures(actual, expected):
    def pixels(data):
        return np.asarray(png(data).convert("RGBA"), dtype=np.float32) / 255

    a, b = pixels(actual), pixels(expected)
    need(a.shape == b.shape, "Android and publisher viewports differ")
    x, y = a[:, :, 3], b[:, :, 3]
    both, either = np.minimum(x, y), np.maximum(x, y)
    need(float(x.sum()) > 0 and float(y.sum()) > 0, "empty artwork")
    interior = np.max(np.abs(a[:, :, :3] - b[:, :, :3]), axis=2)[both >= 0.975]
    premul = np.abs(a[:, :, :3] * x[:, :, None] - b[:, :, :3] * y[:, :, None])
    return {
        "actual": digest(actual),
        "reference": digest(expected),
        "androidBounds": bounds(x),
        "referenceBounds": bounds(y),
        "alphaOverlap": float(both.sum() / either.sum()),
        "halfAlphaOverlap": float((both >= 0.5).sum() / max(1, (either >= 0.5).sum())),
        "alphaMassRatio": float(x.sum() / y.sum()),
        "solidPixels": int(interior.size),
        "meanSolidError": float(interior.mean()) if interior.size else None,
        "solidErrorAbove0.025": float((interior > 0.025).mean()) if interior.size else None,
        "meanPremultipliedError": float(premul.max(axis=2).mean()),
    }


def evaluate(project, cache, report, actual, executable=None, images=None):
    index = defaultdict(dict)
    for line in (actual / "actual.tsv").read_text().splitlines():
        name, dpi, side, selected = line.split("\t")
        pair = int(dpi), int(side)
        need(pair not in index[name], f"duplicate frame for {name} {pair}")
        index[name][pair] = int(selected)
    matrix = {(d, s) for d, sides in SIZES.items() for s in sides}
    shapes = load_map(project / "tools/rex-icons/shapes.json")["shapes"]
    results = {}
    blocked = []
    if images:
        need(not images.resolve().is_relative_to(project), "keep frames outside the checkout")
        images.mkdir(parents=True, exist_ok=False)
    with sync_playwright() as pw:
        browser = pw.chromium.launch(
            executable_path=executable,
            channel="chromium",
            headless=True,
            args=[
                "--use-angle=gl-egl",
                "--ignore-gpu-blocklist",
                "--enable-gpu-rasterization",
                "--force-color-profile=srgb",
            ],
        )
        try:
            page = browser.new_page()
            page.route("**/*", lambda route: (blocked.append(route.request.url), route.abort()))
            page.set_content(
                """<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:">"""
            )
            engine = browser.version
            renderer = page.evaluate("""() => {
                const gl = document.createElement('canvas').getContext('webgl2')
                const info = gl?.getExtension('WEBGL_debug_renderer_info')
                return info ? gl.getParameter(info.UNMASKED_RENDERER_WEBGL) : null
            }""")
            for name, key, method, aspect, raw in masters(project, cache, shapes, report):
                need(
                    name not in results and index[name].keys() == matrix,
                    f"bad frame set for {name}",
                )
                frames = []
                refs = references(page, raw, aspect)
                for (dpi, side), selected in sorted(index[name].items()):
                    if method == "rendered PNG":
                        need(
                            selected == SELECTED[dpi], f"wrong Android density for {name} at {dpi}"
                        )
                    file = actual / f"{name}-{dpi}-{side}.png"
                    metrics = measures(file.read_bytes(), refs[side])
                    frames.append(dict(dpi=dpi, side=side, selectedDpi=selected, **metrics))
                    if images:
                        (images / file.name).write_bytes(refs[side])
                results[name] = dict(glyphID=key, method=method, frames=frames)
        finally:
            browser.close()
    need(not blocked, "unexpected request during reference rendering")
    need(results.keys() == index.keys(), "stale or missing entries in Android export")
    return dict(source=report["provenance"], engine=engine, renderer=renderer, results=results)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--chromium", type=Path)
    parser.add_argument("--cache", type=Path, default=CACHE)
    parser.add_argument("--report", type=Path, required=True)
    parser.add_argument(
        "--images", type=Path, help="New private directory for the reference images."
    )
    args = parser.parse_args()
    report = verify(PROJECT, args.cache)
    result = evaluate(
        PROJECT, args.cache, report, PROJECT / "app/build/icon-artwork", args.chromium, args.images
    )
    report_file(args.report, result)
    print(result["engine"], result["renderer"])
    print(
        "Compared",
        len(result["results"]),
        "resources. Inspect the per-frame differences before shipping.",
    )


if __name__ == "__main__":
    main()
