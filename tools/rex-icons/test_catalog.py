"""Small fixtures for source-order resolution, diffs, review identity and output ownership."""

import tempfile
import unittest
from copy import deepcopy
from pathlib import Path
from unittest.mock import patch

import publication
from catalog import (
    DRAWABLE,
    KOTLIN,
    RES,
    ROOT,
    TOOLS,
    ZIG,
    command_index,
    difference,
    drawing_paths,
    header,
    load_map,
    local_shapes,
    normalize,
    receipt,
)
from codegen import kotlin, literal, optical_fit, shape, zig
from credits import credits, verify_credits
from extract.snapshot import read_json
from generate import build, validate_sources
from placement import candidates, choose, fits, reviewed
from publication import MANIFEST, compare, manifest, publish
from verify import hygiene

CATALOG = {
    "definitions": [
        dict(
            glyphID="shell-container",
            isAvailable=True,
            title="Container",
            commands=["tart", "TART"],
        ),
        dict(glyphID="tart", isAvailable=True, title="Tart", commands=[]),
        dict(glyphID="nushell", isAvailable=False, title="Nushell", commands=["nu"]),
        dict(glyphID="bash", isAvailable=False, title="Bash", commands=[]),
        dict(
            glyphID="sample",
            isAvailable=True,
            title='The $shell "A" \\ path',
            commands=["Ü/Tool.exe"],
            backgroundHex=255,
            foregroundGradient=None,
        ),
    ],
    "configuration": dict(glyphScale=1.25, darkAppearance=dict(borderSize=0.005)),
    "assetOnly": [dict(glyphID="placeholder", reason="asset-only")],
}
SHAPES = {
    row["glyphID"]: dict(
        source="drawn:ic_drawn_" + row["glyphID"].replace("-", "_"),
        review="planned",
        extraCommands=[],
    )
    for row in CATALOG["definitions"] + CATALOG["assetOnly"]
}
MAP = dict(schemaVersion=1, simpleIconsVersion="1.2.3", shapes=SHAPES)
SOURCE = dict(build="1")
TITLE = header(SOURCE, MAP)
DRAWN = b"""<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">
    <path android:fillColor="#FFFFFFFF" android:fillType="nonZero" android:pathData="M4 2V20H18Z"/>
</vector>"""


class TestCatalog(unittest.TestCase):
    def test_commands_and_direct_ids_are_independent(self):
        keys, overlaps = command_index(CATALOG, SHAPES)
        self.assertEqual({"tart": ["shell-container", "tart"]}, overlaps)
        self.assertEqual("shell-container", keys["tart"])
        self.assertIn("tart", SHAPES)
        self.assertEqual("bash", keys["bash"])
        self.assertEqual("sample", keys["Ü/tool"])
        self.assertFalse({"placeholder", "nushell", "nu", "curl"} & keys.keys())
        self.assertEqual("delta.app/cli", normalize("Delta.app\\-CLI.Exe"))
        self.assertEqual("./gradlew", normalize("./gradlew"))
        self.assertEqual("vibe cli", normalize("ViBe CLI"))
        self.assertEqual(1, zig(TITLE, keys).count(b'.key = "tart"'))
        self.assertIn(b'"\\xc3\\x9c/tool"', zig(TITLE, keys))

    def test_changed_winner_or_new_overlap_needs_review(self):
        with self.assertRaisesRegex(ValueError, "overlap"):
            command_index(dict(CATALOG, definitions=list(reversed(CATALOG["definitions"]))), SHAPES)
        with self.assertRaisesRegex(ValueError, "overlap"):
            command_index(
                CATALOG, dict(SHAPES, sample=dict(SHAPES["sample"], extraCommands=["BASH"]))
            )
        rows = deepcopy(CATALOG)
        rows["definitions"][0]["commands"] = []
        with self.assertRaisesRegex(ValueError, "precedence"):
            command_index(rows, SHAPES)

    def test_diff_separates_build_identity_and_semantics(self):
        old = (CATALOG, SOURCE)
        after = deepcopy(CATALOG)
        same = difference(old, (after, dict(build="2")), SHAPES)
        self.assertEqual({"build": ["1", "2"]}, same["provenance"])
        self.assertFalse(any(same[k] for k in ("added", "removed", "changed", "configuration")))
        after["definitions"][-1]["backgroundHex"] = 5
        after["definitions"][-1]["commands"].append("a new alias")
        after["configuration"]["darkAppearance"]["borderSize"] = 0.1
        changes = difference(old, (after, SOURCE), SHAPES)
        self.assertEqual({"backgroundHex", "commands"}, set(changes["changed"]["sample"]))
        self.assertEqual({"darkAppearance.borderSize": [0.005, 0.1]}, changes["configuration"])
        row = after["definitions"][-1]
        row["glyphID"] = "new"
        diff = difference(old, (after, SOURCE), SHAPES)
        self.assertEqual([["sample", "new"]], diff["possibleRenames"])
        self.assertIn("new", diff["needsDrawing"])
        self.assertEqual(["sample"], diff["staleShapes"])

    def test_kotlin_quotes_monograms_and_config(self):
        result = kotlin(TITLE, CATALOG, SHAPES, {}, {}).decode()
        self.assertIn('title = "The \\$shell \\"A\\" \\\\ path"', result)
        self.assertIn("backgroundHex = 0x0000FF", result)
        self.assertIn('"placeholder" to ProgramIconShape.Placeholder("B")', result)
        self.assertIn("borderSize = 0.005", result)
        self.assertEqual(5, result.count("add(ProgramIconDefinition("))
        self.assertNotIn("R.drawable.", result)

    def test_duplicate_keys_and_missing_or_retired_sources(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            f = root / "bad.json"
            f.write_text('{"a":0,"a":1}')
            with self.assertRaisesRegex(ValueError, "duplicate"):
                read_json(f)
            decision = dict(
                source="drawn:ic_drawn_retired", review="planned", extraCommands=["old"]
            )
            output, report = build(
                root, (CATALOG, SOURCE), dict(MAP, shapes={"retired": decision}), root / "cache"
            )
            self.assertEqual(["retired"], report["staleShapes"])
            self.assertEqual(sorted(SHAPES), report["needsDrawing"])
            self.assertNotIn(b'"old"', output[ZIG])
            self.assertNotIn(b"ic_drawn_", output[KOTLIN])


class TestPlacement(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.shapes = load_map(ROOT / "shapes.json")["shapes"]

    def test_role_and_exact_artwork_are_bound(self):
        row = deepcopy(self.shapes["kimi"])
        reviewed("kimi", row)
        row["mono"]["artworkSha256"] = row["onDark"]["artworkSha256"]
        with self.assertRaisesRegex(ValueError, "variant"):
            reviewed("kimi", row)
        wrong = dict(MAP, shapes={"other": self.shapes["git"]})
        with self.assertRaisesRegex(ValueError, "product"):
            validate_sources(wrong)

    def test_effective_background_and_restricted_neutral_use(self):
        def get(key, mono, dark, chromatic=False, passes=lambda role: True):
            return choose(
                key,
                self.shapes[key],
                mono=mono,
                dark=dark,
                chromatic=chromatic,
                side=15,
                density=4,
                passes=passes,
            )

        self.assertEqual("mono", get("kimi", False, True, True))
        self.assertEqual("primary", get("kimi", False, False))
        self.assertEqual("onDark", get("kimi", False, True))
        self.assertIsNone(get("kimi", True, True))
        mono_only = dict(self.shapes["git"], treatment="monochrome")
        self.assertIsNone(
            choose("sample", mono_only, mono=False, dark=True, chromatic=False, side=15, density=4, passes=lambda _: True)
        )
        self.assertEqual(
            "primary",
            choose("sample", mono_only, mono=True, dark=False, chromatic=False, side=15, density=4, passes=lambda _: True),
        )
        self.assertEqual("mono", get("node", True, True))
        self.assertIsNone(get("node", True, False))
        self.assertIsNone(get("bash", True, True))
        self.assertIsNone(get("task", True, True))
        self.assertEqual("onDark", get("ollama", False, True))
        self.assertEqual("monoOnLight", get("ollama", True, False))
        self.assertEqual("primary", get("neovim", True, True))
        self.assertEqual("primary", get("uv", True, True))
        self.assertEqual("primary", get("btop", True, True))
        self.assertIsNone(get("jupyter", False, True, passes=lambda _: False))
        self.assertFalse(
            candidates("julia", self.shapes["julia"], mono=True, dark=True, chromatic=False)
        )

    def test_full_painted_area_without_padding(self):
        def ok(k, size, density):
            return fits(k, self.shapes[k], size, density)

        self.assertFalse(ok("nix", 15, 2.625))
        self.assertTrue(ok("nix", 15, 2.75))
        self.assertFalse(ok("tailscale", 15, 3.5))
        self.assertTrue(ok("tailscale", 15, 4))
        self.assertFalse(ok("opencode", 15, 4))
        self.assertTrue(ok("opencode", 20, 1))
        self.assertFalse(ok("snowflake", 20, 1))

    def test_generator_refuses_declarations_removed_from_the_app(self):
        with self.assertRaisesRegex(ValueError, "TileOrientation.Vertical"):
            literal("orientation", "vertical")
        with self.assertRaisesRegex(ValueError, "TileSwap.Motion"):
            literal("swapAnimation", "motion")
        self.assertEqual("TileOrientation.Horizontal", literal("orientation", "horizontal"))
        self.assertEqual("TileSwap.Fade", literal("swapAnimation", "fade"))
        with self.assertRaisesRegex(ValueError, "Velo and SimpleIcons"):
            shape("sample", dict(review="verified", source="simple-icons:sample"), {"primary": "ic_sample"})
        with self.assertRaisesRegex(ValueError, "Velo and SimpleIcons"):
            shape("sample", dict(review="verified", source="velo:ic_mark_amp"), {})
        self.assertEqual(
            "ProgramIconShape.Drawn(R.drawable.ic_drawn_sample)",
            shape("sample", dict(review="verified", source="drawn:ic_drawn_sample"), {}),
        )
        with self.assertRaisesRegex(ValueError, "CardEllipse"):
            optical_fit(
                "sample",
                dict(review="verified", fit=dict(
                    sizes=[14, 20],
                    card=dict(stops=[[0, "#ffffff"], [1, "#000000"]], ellipse=[0.5, 0.5, 1, 1]),
                )),
            )

    def test_credits_come_from_the_matching_record(self):
        row = self.shapes["git"]
        info = {
            "git": {
                p: {"method": "VectorDrawable"} for p in ("primary", "monoOnLight", "monoOnDark")
            }
        }
        text = credits({"git": row}, info)
        self.assertIn(
            "Changes  " + row["changes"] + "\nGuidance for redistributors  " + row["conditions"],
            text,
        )
        for s in (
            row["author"],
            row["licenseUrl"],
            row["monoOnDark"]["artworkUrl"],
            row["changes"],
        ):
            self.assertIn(s, text)
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "NOTICE"
            path.write_text("Velo\nProgram logos\n-------------\n" + text)
            verify_credits(path.parent, self.shapes, info)
            path.write_text(path.read_text().replace(row["author"], "unknown"))
            with self.assertRaisesRegex(ValueError, "credits"):
                verify_credits(path.parent, self.shapes, info)


class TestOwnership(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name).resolve()
        self.cache = self.root / "cache"

    def test_only_the_reviewed_drawing(self):
        path = self.root / DRAWABLE / "ic_drawn_sample.xml"
        path.parent.mkdir(parents=True)
        path.write_bytes(DRAWN)
        approval = dict(
            issue=7,
            pathSha256=drawing_paths(DRAWN),
            sheetSha256="0" * 64,
            commentUrl="https://github.com/yhzion/velo-android/issues/7#issuecomment-6",
        )
        shapes = {"sample": dict(SHAPES["sample"], review="approved", approval=approval)}
        with patch.dict("catalog.DRAWING_RECORDS", {7: receipt({"sample": approval})}):
            local_shapes(self.root, shapes)
            approval["sheetSha256"] = "1" * 64
            with self.assertRaisesRegex(ValueError, "published drawing"):
                local_shapes(self.root, shapes)
        for frag, new in (
            (b"nonZero", b"evenOdd"),
            (b"18Z", b"19Z"),
            (b"24dp", b"25dp"),
            (b"android:fillColor", b'android:strokeWidth="2" android:fillColor'),
        ):
            path.write_bytes(DRAWN.replace(frag, new))
            with self.assertRaises(ValueError):
                local_shapes(self.root, shapes)
        path.write_bytes(DRAWN)
        approval["issue"] = 8
        with self.assertRaisesRegex(ValueError, "issue"):
            local_shapes(self.root, shapes)

    def test_repeat_exact_files_extra_output_and_edit_guard(self):
        out, report = build(self.root, (CATALOG, SOURCE), MAP, self.cache)
        self.assertIn("sample", report["needsDrawing"])
        self.assertEqual(3, len(publish(self.root, out)))
        self.assertEqual([], publish(self.root, out))
        compare(self.root, out)
        extra = self.root / RES / "drawable-night/ic_glyph_stray.xml"
        extra.parent.mkdir(parents=True)
        extra.write_text("unowned")
        for fn in [compare, publish]:
            with self.assertRaises(ValueError):
                fn(self.root, out)
        self.assertEqual("unowned", extra.read_text())
        extra.unlink()
        (self.root / KOTLIN).write_text("manual")
        for fn in [compare, publish]:
            with self.assertRaises(ValueError):
                fn(self.root, out)
        self.assertEqual("manual", (self.root / KOTLIN).read_text())

    def test_rollback_and_stale_removal(self):
        stale = DRAWABLE / "ic_glyph_old.xml"
        old = {stale: b"prior", ZIG: b"prior"}
        old[MANIFEST] = manifest(TITLE, old)
        publish(self.root, old)
        new = {ZIG: b"next", KOTLIN: b"new"}
        new[MANIFEST] = manifest(TITLE, new)
        replace = publication.replace

        def fail(file, body):
            if body == b"next":
                raise OSError("test interruption")
            replace(file, body)

        with patch.object(publication, "replace", fail), self.assertRaises(OSError):
            publish(self.root, new)
        compare(self.root, old)
        publish(self.root, new)
        self.assertFalse((self.root / stale).exists())
        compare(self.root, new)

    def test_no_external_artwork_under_tools_or_rex_assets(self):
        for relative in (
            TOOLS / "example.svg",
            RES / "raw/Assets.car",
            RES / "drawable/block_glyph_any.xml",
        ):
            path = self.root / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("foo")
            with self.assertRaisesRegex(ValueError, "unexpected"):
                hygiene(self.root)
            path.unlink()
