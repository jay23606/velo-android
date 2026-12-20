#!/usr/bin/env python3
"""Write the terminal fonts Velo ships as subsets of their upstream files, or check the shipped ones (fontTools 4.68.0)."""
import argparse
import hashlib
from io import BytesIO
from pathlib import Path
import sys
from zipfile import ZipFile

try:
    from fontTools import subset
except ModuleNotFoundError:
    sys.exit("Subsetting Velo's fonts requires fontTools: python3 -m pip install 'fonttools==4.68.0'")

# What a shaper enables by itself in horizontal text, and 'calt' and 'liga', the two features GlyphRasterizer.kt
# sets on its paint. An alternate behind another feature, such as one of Iosevka's ss or cv sets, is never chosen.
FEATURES = "abvm,blwm,ccmp,locl,mark,mkmk,rlig,calt,clig,curs,dist,kern,liga,rclt".split(",")

# Family, styles, the release archive and its SHA-256, and the folder the faces are in: PROVENANCE.txt's records.
UPSTREAM = (
    ("Iosevka", "Regular Bold Italic BoldItalic",
     "https://github.com/be5invis/Iosevka/releases/download/v34.9.2/PkgTTF-Iosevka-34.9.2.zip",
     "76620515a293be7f7ea389d2e95c7d88c8ff3bebeb32222a8390867f338ac37a", ""),
    ("JetBrainsMono", "Regular Bold Italic BoldItalic SemiBold",
     "https://github.com/JetBrains/JetBrainsMono/releases/download/v2.304/JetBrainsMono-2.304.zip",
     "6f6376c6ed2960ea8a963cd7387ec9d76e3f629125bc33d1fdcd7eb7012f7bbf", "fonts/ttf"),
    ("OpenMono", "Regular Bold Italic BoldItalic",
     "https://github.com/anomalyco/openmono/releases/download/v1.001/OpenMono-1.001.zip",
     "9432b508cb1e7a839262616e6967c58cdafcf18d1ef6dba46d11ac3695637477", "OpenMono-1.001/ttf"),
    ("OpenMonoNerd", "Regular Bold Italic BoldItalic",
     "https://github.com/anomalyco/openmono/releases/download/v1.001/OpenMonoNerd-1.001.zip",
     "1ce41fc09ec180244ecc1c15d01da2b755fe49128c47964b8a23e7631dc0e667", "OpenMonoNerd-1.001/ttf"),
    ("FiraCode", "Regular Bold",
     "https://github.com/tonsky/FiraCode/releases/download/v6.2/Fira_Code_v6.2.zip",
     "0949915ba8eb24d89fd93d10a7ff623f42830d7c5ffc3ecbf960e4ecad3e3e79", "ttf"),
)
SHIPPED = Path(__file__).resolve().parents[2] / "app/src/main/assets/fonts"


def removal_options():
    """Only what no kept feature reaches goes. Everything else stays as fontTools found it, where its defaults would
    change it: the missing-glyph box, the OS/2 code page and Unicode ranges, the standard name records of every language, and
    the first four glyphs, whose numbers Android relies on (Paint.hasGlyph takes glyph 3 for the space glyph)."""
    options = subset.Options()
    options.layout_features = FEATURES
    options.notdef_outline = True
    options.prune_codepage_ranges = False
    options.prune_unicode_ranges = False
    options.name_IDs = ["*"]
    options.name_languages = ["*"]
    options.name_legacy = True
    options.recommended_glyphs = True
    options.harfbuzz_repacker = False  # the same bytes whether or not uharfbuzz is installed
    return options


def without_unreachable_glyphs(data):
    """[data], a TrueType font, without the glyphs and rules that no kept feature reaches."""
    options = removal_options()
    font = subset.load_font(BytesIO(data), options)
    subsetter = subset.Subsetter(options=options)
    subsetter.populate(unicodes=range(0x110000))
    subsetter.subset(font)
    target = BytesIO()
    subset.save_font(font, target, options)
    return target.getvalue()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archives", type=Path, help="the five archives of UPSTREAM, named as in their URLs")
    parser.add_argument("--check", action="store_true",
                        help="compare the shipped files with fresh subsets instead of writing them")
    args = parser.parse_args()
    lines, differ = [], []
    for family, styles, url, digest, folder in UPSTREAM:
        archive = args.archives / url.rsplit("/", 1)[1]
        data = archive.read_bytes()
        if hashlib.sha256(data).hexdigest() != digest:
            sys.exit(f"{archive} is not the archive PROVENANCE.txt records.")
        with ZipFile(BytesIO(data)) as release:
            for style in styles.split():
                name = f"{family}-{style}.ttf"
                reduced = without_unreachable_glyphs(release.read(f"{folder}/{name}" if folder else name))
                shipped = SHIPPED / name
                if args.check:
                    if shipped.read_bytes() != reduced:
                        differ.append(name)
                else:
                    shipped.write_bytes(reduced)
                lines.append(f"  {hashlib.sha256(reduced).hexdigest()}  {name}")
    print("\n".join(lines))
    if differ:
        sys.exit(f"Shipped files that are not these subsets: {', '.join(differ)}")


if __name__ == "__main__":
    main()
