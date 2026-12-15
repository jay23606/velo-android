"""Measure a rendered feature and the exact layers beneath it. No screenshots in the source tree."""

import math
from functools import lru_cache

from PIL import Image, ImageChops

from catalog import need


@lru_cache(maxsize=4096)
def luminance(rgb):
    def linear(c):
        s = c / 255
        return s / 12.92 if s <= 0.04045 else ((s + 0.055) / 1.055) ** 2.4

    return sum(w * linear(c) for w, c in zip((0.2126, 0.7152, 0.0722), rgb))


def ratio(color, under):
    a, b = sorted((luminance(color), luminance(under)))
    return (b + 0.05) / (a + 0.05)


def samples(result, under, coverage):
    """Compare a feature with its omission. For a hole, pass its exposed area as coverage."""
    need(result.size == under.size == coverage.size and coverage.mode == "L", "mismatched layers")
    need(
        all(
            i.mode == "RGBA" and i.getchannel("A").getextrema() == (255, 255)
            for i in (result, under)
        ),
        "composite onto the actual opaque surface first",
    )
    peak = coverage.getextrema()[1]
    threshold = min(peak, 250)
    contrasts = [
        ratio(a[:3], b[:3])
        for a, b, c in zip(
            result.get_flattened_data(), under.get_flattened_data(), coverage.get_flattened_data()
        )
        if c and c >= threshold
    ]
    return {
        "peak": peak / 255,
        "count": len(contrasts),
        "minimum": min(contrasts, default=0),
        "belowThree": sum(c < 3 for c in contrasts) / len(contrasts) if contrasts else 1,
        "legible": peak >= 128 and min(contrasts, default=0) >= 3,
    }


def layer_test(layer, under):
    return samples(Image.alpha_composite(under, layer), under, layer.getchannel("A"))


def weight(mask):
    """Unclipped ink on the common square slot. Density and centroid use all alpha."""
    n, height = mask.size
    need(n == height and mask.mode == "L", "expected a square coverage mask")
    box = mask.point(lambda a: 255 if a >= 128 else 0).getbbox()
    if not box:
        return {"bounds": None, "short": True}
    left, top, right, bottom = box
    w, h = right - left, bottom - top
    pixels = mask.get_flattened_data()
    alpha = sum(pixels)
    x = sum((i % n + 0.5) * a for i, a in enumerate(pixels)) / alpha / n
    y = sum((i // n + 0.5) * a for i, a in enumerate(pixels)) / alpha / n
    aspect = max(w, h) / min(w, h)
    return {
        "bounds": box,
        "aspect": aspect,
        "short": min(w, h) < n * 4 / 8.75,
        "extent": math.sqrt(w * h) / n,
        "adjustedExtent": max(w, h) / n,
        "mass": math.sqrt(alpha / 255) / n,
        "adjustedMass": math.sqrt(aspect * alpha / 255) / n,
        "density": alpha / (255 * w * h),
        "centroid": (x, y),
        "offCentre": max(abs(x - 0.5), abs(y - 0.5)) > 0.06,
    }


def occlusion(ink, decoration):
    need(ink.size == decoration.size and ink.mode == decoration.mode == "L", "bad masks")
    return sum(ImageChops.darker(ink, decoration).get_flattened_data()) / 255


def probe(image, side):
    """Baseline diagnostics before fitting. A multicolour mark also needs internal edge tests."""
    factor = side / max(image.size)
    scaled = image.convert("RGBA").resize(
        tuple(max(1, round(factor * n)) for n in image.size), Image.Resampling.LANCZOS
    )
    slot = Image.new("RGBA", (side, side))
    slot.paste(scaled, ((side - scaled.width) // 2, (side - scaled.height) // 2))
    return {
        "weight": weight(slot.getchannel("A")),
        **{c: layer_test(slot, Image.new("RGBA", slot.size, c)) for c in ("white", "black")},
    }
