"""Fixture failures and the separately pinned publisher exceptions. No HTTP in this suite."""

import io
import stat
import tempfile
import unittest
import warnings
from pathlib import Path
from zipfile import ZipFile, ZipInfo

from lxml import etree as ET

from artwork import compile_role, palette, render, simple_path
from catalog import ANDROID, ROOT, digest, load_map
from sources import CACHE, archive_member, original
from static_svg import (
    FISH,
    LINK,
    PROLOGS,
    PUBLIC,
    SVG,
    fish_layer,
    parse,
    png,
    viewport,
)
from vector import RasterRequired, drawable


def svg(content, attrs='viewBox="0 0 24 24"'):
    return f'<svg xmlns="http://www.w3.org/2000/svg" {attrs}>{content}</svg>'.encode()


def fixture(data):
    return parse("sample", "primary", data, digest(data))


def archive(*entries):
    stream = io.BytesIO()
    with ZipFile(stream, "w") as z, warnings.catch_warnings():
        warnings.simplefilter("ignore", UserWarning)
        for entry in entries:
            z.writestr(entry, b"icon")
    return stream.getvalue()


class TestSources(unittest.TestCase):
    def test_exact_regular_member_only(self):
        self.assertEqual(b"icon", archive_member(archive("a/", "a/icon.svg"), "a/icon.svg"))
        link = ZipInfo("i.svg")
        link.external_attr = (stat.S_IFLNK | 0o777) << 16
        for entries in (
            ["i.svg", "../x"],
            ["i.svg", "/x"],
            ["i.svg", "i.svg"],
            ["i.svg", "a\\b"],
            [link],
            ["x.svg"],
        ):
            with self.subTest(entries=entries), self.assertRaises(ValueError):
                archive_member(archive(*entries), "i.svg")

    def test_archive_and_file_have_independent_hashes(self):
        with tempfile.TemporaryDirectory() as tmp:
            cache = Path(tmp)
            data = archive("logo.svg")
            sha = digest(data)
            (cache / sha).write_bytes(data)
            item = dict(archive=dict(member="logo.svg", sha256=sha), artworkSha256=digest(b"icon"))
            self.assertEqual(b"icon", original(cache, item))
            with self.assertRaisesRegex(ValueError, "member digest"):
                original(cache, dict(item, artworkSha256="0" * 64))
            (cache / sha).write_bytes(data + b"changed")
            with self.assertRaisesRegex(ValueError, "cache digest"):
                original(cache, item)

    def test_active_or_ambiguous_svg_fails_closed(self):
        for content in (
            "<script/>",
            "<foreignObject/>",
            "<set/>",
            '<image href="#a"/>',
            '<rect onLoad=""/>',
            '<rect onclick=""/>',
            '<style>@import "x";</style>',
            "<style>.a{fill:url(https://invalid.invalid/)}</style>",
            '<g style="fill:var(--brand)"/>',
            "<style>img {fill:red}</style>",
            '<g fill="url(#no-target)"/>',
            '<path fill="url(https://invalid.invalid/paint)"/>',
            '<path fill="url(&#x68;ttps://invalid.invalid/paint)"/>',
            '<use href="file:///a"/>',
            '<use href="#r" id="r"/>',
            '<g id="x"/><g id="x"/><use href="#x"/>',
            '<g><use href="data:image/png;base64,Zm9v"/></g>',
            '<?xml-stylesheet type="text/css" href="a"?>',
        ):
            with self.subTest(content=content), self.assertRaises(ValueError):
                fixture(svg(content))
        for prefix in (PUBLIC, '<!DOCTYPE svg [<!ENTITY name "x">]>'):
            with self.assertRaises(ValueError):
                fixture(prefix.encode() + svg(""))
        self.assertEqual("A & B", fixture(svg("<title>A &amp; B</title>"))[0].text)

    def test_current_color_follows_the_winning_static_declaration(self):
        root = fixture(
            svg(
                '<style>.base { color: blue }</style><g class="base" color="red" style="color:white">'
                '<path fill="currentColor" d="M0 0V8H9Z"/></g>'
            )
        )
        self.assertEqual(["#FFFFFFFF"], palette(root))
        with self.assertRaisesRegex(ValueError, "context-dependent"):
            fixture(svg('<path id="mark" fill="currentColor" d="M0 0V8H9Z"/><use href="#mark"/>'))

    def test_dimensions_and_alignment(self):
        plain = fixture(svg('<rect width="1" height="1"/>', 'width="18pt" height="12px"'))
        self.assertEqual(([0, 0, 24, 12], [24, 12]), viewport(plain))
        shifted = fixture(
            svg('<path d="M4 2H9V5Z"/>', 'viewBox="3 2 8 4" width="100%" height="100%"')
        )
        xml = ET.fromstring(drawable(shifted, "fixture"))
        self.assertEqual("12dp", xml.get(ANDROID + "height"))
        self.assertEqual("-3", xml.find("group").get(ANDROID + "translateX"))
        for attrs in ('width="100%" height="100%"', 'viewBox="0 0 0 5"', 'width="5em" height="20"'):
            with self.assertRaises(ValueError):
                fixture(svg("", attrs))

    def test_simple_icons_requires_the_original_grid_and_path(self):
        mark = '<path d="M1 0V8H9Z"/>'
        self.assertEqual("M1 0V8H9Z", simple_path(fixture(svg(mark))))
        for bad in (svg(mark + mark), svg(mark, 'viewBox="0 0 23 24"'), svg("<g>" + mark + "</g>")):
            with self.assertRaisesRegex(ValueError, "Simple Icons"):
                simple_path(fixture(bad))

    def test_mask_falls_back_to_deterministic_rgba(self):
        root = fixture(
            svg(
                '<mask id="a"><rect width="24" height="12" fill="white"/></mask>'
                '<rect width="24" height="24" fill="#ff0000" mask="url(#a)"/>'
            )
        )
        with self.assertRaises(RasterRequired):
            drawable(root, "fixture")
        raw, image = render(root, 64)
        self.assertEqual((255, 0, 0, 255), image.getpixel((20, 10)))
        self.assertEqual(0, image.getpixel((20, 50))[3])
        self.assertEqual(raw, render(root, 64)[0])
        for variant in (raw + b"x", raw[:-8], raw[:50] + b"x" + raw[51:]):
            with self.assertRaises(ValueError):
                png(variant)

    def test_second_ink_even_in_a_nested_group_is_rejected(self):
        raw = svg('<g fill="white"><path d="M1 1H10V8Z"/><circle fill="#222" r="2"/></g>')
        data = dict(artworkSha256=digest(raw))
        with tempfile.TemporaryDirectory() as tmp:
            cache = Path(tmp)
            (cache / digest(raw)).write_bytes(raw)
            with self.assertRaisesRegex(ValueError, "second ink"):
                compile_role(cache, "fixture", "sample", dict(treatment="original"), "mono", data)


class TestAuditedFiles(unittest.TestCase):
    cache = CACHE

    @classmethod
    def setUpClass(cls):
        cls.shapes = load_map(ROOT / "shapes.json")["shapes"]

    def data(self, key, role):
        row = self.shapes[key]
        return row if role == "primary" else row[role]

    def test_no_exception_survives_a_repin_or_role_change(self):
        for key, role in [*PROLOGS, ("bash", "primary")]:
            data = self.data(key, role)
            raw = original(self.cache, data)
            parse(key, role, raw, data["artworkSha256"])
            for new in (
                raw + b"\n",
                raw.replace(b"DOCTYPE", b"DOCTYPE ", 1),
                raw.replace(b"<svg", b"<svg ", 1),
            ):
                with self.assertRaises(ValueError):
                    parse(key, role, new, digest(new))
            with self.assertRaises(ValueError):
                parse(key, "other", raw, digest(raw))

    def test_bash_fallback_matches_the_separate_publisher_png(self):
        row = self.shapes["bash"]
        files, _ = compile_role(self.cache, "probe", "bash", row, "primary", row)
        self.assertEqual(4, files[("drawable", "xml")].count(b"<path "))

    def test_fish_requires_both_exact_in_memory_layers(self):
        data = original(self.cache, self.shapes["fish"])
        root = parse("fish", "primary", data, FISH)
        self.assertEqual(47, len(root.findall(".//" + SVG + "path")))
        self.assertEqual(2, len(root.findall(".//" + SVG + "image")))
        for el in ET.fromstring(data).findall(".//" + SVG + "image"):
            encoded = el.get(LINK)
            fish_layer(el)
            for changed in (
                encoded[:-8],
                encoded.replace("base64, ", "base64,"),
                encoded[:90] + ("A" if encoded[90] != "A" else "B") + encoded[91:],
            ):
                el.set(LINK, changed)
                with self.assertRaises(ValueError):
                    fish_layer(el)
            updated = data.replace(encoded.encode(), b"")
            with self.assertRaises(ValueError):
                parse("fish", "primary", updated, digest(updated))

    def test_netlify_has_seven_paths_in_each_static_state(self):
        row = self.shapes["netlify"]
        for role, ink in (("primary", b"#FF014847"), ("onDark", b"#FFFFFFFF")):
            files, meta = compile_role(
                self.cache, "probe", "netlify", row, role, self.data("netlify", role)
            )
            xml = files[("drawable", "xml")]
            self.assertEqual(7, xml.count(b"<path "))
            self.assertEqual(6, xml.count(b"#FF05BDBA"))
            self.assertEqual(1, xml.count(ink))

    def test_mask_colours_do_not_become_inks(self):
        for key in ("vite", "vite-plus"):
            data = self.data(key, "monoOnDark")
            root = parse(key, "monoOnDark", original(self.cache, data), data["artworkSha256"])
            self.assertEqual(["#FFFFFFFF"], palette(root))
