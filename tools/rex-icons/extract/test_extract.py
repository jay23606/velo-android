"""Small synthetic fixtures. No Mac, proprietary executable, network or artwork required."""

import argparse
import base64
import hashlib
from pathlib import Path
import struct
import tempfile
import unittest
from unittest.mock import Mock, patch

from jsonschema import ValidationError
from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM

from decode import Catalog, check_layout, check_storage, decode
import extract
from layout import STRUCTS
from machine import check_array
from mac import enclosure, bundle, FEED
from snapshot import ROOT, load_pair, publish, read_json, validate

PROVENANCE = dict(
    schemaVersion=1,
    rexVersion="1",
    build="1",
    channel="installed",
    binarySha256=hashlib.sha256(b"example").hexdigest(),
    assetsCarSha256="b" * 64,
    extractorRevision="c" * 40,
)
INVENTORY = dict(glyphs=["terminal", "placeholder"], silhouettes=[])


def example():
    # Minimal values with the same shape as the declared schema, independent of any actual build.
    schema = read_json(ROOT / "schema/catalog.schema.json")

    def fill(rule):
        if "$ref" in rule:
            return fill(schema["$defs"][rule["$ref"].split("/")[-1]])
        if "enum" in rule:
            return rule["enum"][0]
        if "anyOf" in rule:
            return None
        kind = rule["type"]
        if kind == "object":
            return {name: fill(v) for name, v in rule["properties"].items()}
        if isinstance(kind, list):
            return None
        return {
            "boolean": False,
            "integer": 0,
            "number": 0.0,
            "string": "terminal",
            "array": [],
        }[kind]

    return extract.catalog_from(
        [fill(schema["$defs"]["definition"])],
        fill(schema["$defs"]["configuration"]),
        INVENTORY,
    )


class DecoderTest(unittest.TestCase):
    def test_array_length_and_allocation_are_independent_checks(self):
        self.assertEqual(48192, check_array(172, 344, 280, 48192, True))
        for count, flags, size in [
            (172, 345, 48192),
            (171, 344, 48192),
            (172, 344, 48191),
            (172, 344, 48193),
            (4097, 8194, 32 + 4097 * 280),
        ]:
            with self.assertRaises(ValueError):
                check_array(count, flags, 280, size, True)

    def test_layout_includes_names_types_offsets_and_stride(self):
        name = "BlockIconGradient"
        size, stride, fields = STRUCTS[name]
        check_layout(name, size, stride, fields)
        for bad in [
            fields[:-1],
            fields + [("extra", "Sb", size)],
            fields[:2] + [("style", "Sb", 16)] + fields[3:],
            [
                ("meshBackgroundIsDisplayP3", "Sb", 16)
                if k == "meshBackgroundIsDisplayP3"
                else (k, t, o)
                for k, t, o in fields
            ],
        ]:
            with self.assertRaises(ValueError):
                check_layout(name, size, stride, bad)
        with self.assertRaises(ValueError):
            check_layout(name, stride, size, fields)
        with self.assertRaises(ValueError):
            check_storage(bytes(1008), bytes(1007) + b"x")

    def test_instruction_limit_and_invalid_abi_values(self):
        m = Catalog.__new__(Catalog)
        m.uc = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
        m.reg, m.write = m.uc.reg_read, m.uc.reg_write
        m.uc.mem_map(0x10000, 4096)
        m.uc.mem_write(0x10000, struct.pack("<I", 0x14000000))  # branch to self
        with self.assertRaisesRegex(ValueError, "incomplete"):
            m.run(0x10000, limit=4)
        m.uc.mem_write(0x10000, bytes([3]))
        for kind in ("Sb", "BlockIconGradientStyle", "newField"):
            with self.assertRaises(ValueError):
                m.value(kind, 0x10000)
        m.file_ranges = [(0x10000, 0x10004, 20)]
        with self.assertRaises(ValueError):
            m.offset(0x10003, 2)
        self.assertEqual(21, m.offset(0x10001, 2))

    def test_style_and_gamut_are_distinct_even_with_mesh_points(self):
        m = Catalog.__new__(Catalog)
        m.uc = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
        m.uc.mem_map(0x10000, 4096)
        m.array = Mock(return_value=[{}] * 9)
        m.uc.mem_write(0x10010, b"\x02")
        grad = m.value("BlockIconGradient", 0x10000)
        self.assertEqual("mesh", grad["style"])
        self.assertFalse(grad["meshBackgroundIsDisplayP3"])
        m.uc.mem_write(0x10010, b"\0")
        m.uc.mem_write(0x10000 + 73, b"\x01")
        grad = m.value("BlockIconGradient", 0x10000)
        self.assertEqual("linear", grad["style"])
        self.assertTrue(grad["meshBackgroundIsDisplayP3"])

    def test_two_runs_must_agree(self):
        with patch("decode.Catalog") as emulator:
            emulator.return_value.read_catalog.side_effect = [(1, 2), (1, 3)]
            with self.assertRaisesRegex(ValueError, "inconsistent"):
                decode(Path("unused"))

    def test_asset_inventory(self):
        catalog = example()
        defs, config = catalog["definitions"], catalog["configuration"]
        for names in [
            ["terminal", "oops", "placeholder"],
            ["terminal"],
            ["placeholder"],
            ["terminal", "terminal", "placeholder"],
        ]:
            with self.assertRaises(ValueError):
                extract.catalog_from(defs, config, dict(INVENTORY, glyphs=names))
        with self.assertRaises(ValueError):
            extract.catalog_from(defs * 2, config, INVENTORY)
        with self.assertRaises(ValueError):
            extract.catalog_from(
                defs, config, dict(INVENTORY, silhouettes=["terminal"])
            )
        explicit = extract.catalog_from(
            defs + [dict(defs[0], glyphID="placeholder")], config, INVENTORY
        )
        self.assertEqual([], explicit["assetOnly"])
        validate(explicit, PROVENANCE)

    def test_no_artwork_under_tools(self):
        for path in ROOT.rglob("*"):
            if not path.is_file() or "__pycache__" in path.parts:
                continue
            self.assertNotIn(
                path.suffix.lower(),
                {
                    ".png",
                    ".svg",
                    ".car",
                    ".pdf",
                    ".jpg",
                    ".jpeg",
                    ".webp",
                    ".icns",
                    ".ico",
                    ".gif",
                    ".avif",
                    ".heic",
                    ".svgz",
                    ".dmg",
                    ".zip",
                },
            )
            head = path.read_bytes()[:4096].lstrip()
            self.assertFalse(
                head.startswith(
                    (b"\x89PNG", b"\xff\xd8\xff", b"%PDF", b"GIF8", b"RIFF", b"icns")
                ),
                str(path),
            )
            if head.startswith(b"<"):
                self.assertFalse(b"<svg" in head or b"<vector" in head, str(path))


class SnapshotTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.out = Path(temp.name) / "snapshot"
        publish(self.out, example(), PROVENANCE)
        self.args = argparse.Namespace(
            app="/Applications/Rex.app",
            channel=None,
            out=self.out,
            compare=None,
            host="test",
        )
        self.before = self.files()

    def files(self):
        return {
            p.name: (p.read_bytes(), p.stat().st_mtime_ns) for p in self.out.iterdir()
        }

    def test_atomic_pair_and_rollback(self):
        after = dict(PROVENANCE, build="2")
        with (
            patch("snapshot.exchange", side_effect=OSError("mock disk failure")),
            self.assertRaises(OSError),
        ):
            publish(self.out, example(), after)
        self.assertEqual(self.before, self.files())
        publish(self.out, example(), after)
        self.assertEqual((example(), after), load_pair(self.out))

    def test_changed_and_unknown_fields_stop_before_publication(self):
        for change in [dict(extra=0), dict(foregroundHex=-1), dict(glyphID="other")]:
            bad = example()
            bad["definitions"][0].update(change)
            with self.assertRaises((ValidationError, ValueError)):
                publish(self.out, bad, PROVENANCE)
        with self.assertRaises(ValidationError):
            publish(self.out, example(), dict(PROVENANCE, build="bad"))
        self.assertEqual(self.before, self.files())

    def test_duplicate_keys_and_unrelated_files(self):
        extra = self.out / "other"
        extra.write_text('{"id":1,"id":2}')
        with self.assertRaisesRegex(ValueError, "duplicate"):
            read_json(extra)
        with self.assertRaises(ValueError):
            publish(self.out, example(), PROVENANCE)
        self.assertTrue(extra.is_file())

    def test_noop_requires_valid_snapshot_build_and_both_hashes(self):
        source = {
            k: v
            for k, v in PROVENANCE.items()
            if k not in ("schemaVersion", "extractorRevision")
        }
        with (
            patch("extract.revision", return_value="d" * 40),
            patch("extract.acquire") as remote,
            patch("decode.decode") as emu,
        ):
            remote.return_value = (dict(provenance=source), b"")
            extract.run(self.args)
            emu.assert_not_called()
            for field in extract.IDENTITY:
                changed = dict(source, **{field: "2" if field == "build" else "f" * 64})
                remote.return_value = (dict(provenance=changed), b"wrong")
                with self.assertRaisesRegex(ValueError, "digest mismatch"):
                    extract.run(self.args)
            remote.return_value = (
                dict(INVENTORY, provenance=dict(source, build="2")),
                b"example",
            )
            emu.side_effect = ValueError("incomplete")
            with self.assertRaisesRegex(ValueError, "incomplete"):
                extract.run(self.args)
            self.assertEqual(self.before, self.files())
            (self.out / "catalog.json").write_text("{}")
            remote.reset_mock()
            with self.assertRaises(ValidationError):
                extract.run(self.args)
            remote.assert_not_called()


class BundleTest(unittest.TestCase):
    def setUp(self):
        signature = base64.b64encode(bytes(64)).decode()
        self.url = FEED.format("snapshot") + "Rex-1-99.dmg"
        self.feed = f"""<rss xmlns:sparkle="http://www.andymatuschak.org/xml-namespaces/sparkle"><channel>
            <item><sparkle:version>3</sparkle:version></item>
            <item><sparkle:version>99</sparkle:version><sparkle:shortVersionString>1</sparkle:shortVersionString>
            <enclosure url="{self.url}" length="1" sparkle:edSignature="{signature}"/>
            <sparkle:deltas><enclosure url="unsupported"/></sparkle:deltas></item></channel></rss>""".encode()

    def test_signed_full_enclosure_on_expected_origin(self):
        self.assertEqual(self.url, enclosure("snapshot", self.feed)[0])
        for data in [
            self.feed.replace(b"blob.", b"other."),
            self.feed.replace(b'length="1"', b'length="0"'),
            b"<!DOCTYPE x>" + self.feed,
            self.feed.replace(b".dmg", b".delta"),
        ]:
            with self.assertRaises(ValueError):
                enclosure("snapshot", data)

    def test_detach_even_when_bundle_inspection_fails(self):
        with (
            patch("mac.download", side_effect=[self.feed, b"x"]),
            patch("mac.checked") as cmd,
        ):
            with self.assertRaisesRegex(ValueError, "bundle failure"):
                with bundle(dict(channel="snapshot")):
                    raise ValueError("bundle failure")
            self.assertEqual(
                ["-", "attach", "detach"], [c.args[1] for c in cmd.call_args_list]
            )


if __name__ == "__main__":
    unittest.main()
