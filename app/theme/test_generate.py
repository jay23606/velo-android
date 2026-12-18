"""Exercise the bundled inputs and the same generator Gradle runs."""
from copy import deepcopy
from pathlib import Path
from tempfile import TemporaryDirectory
import shutil
import tomllib
import unittest

import generate


HERE = Path(__file__).resolve().parent


class ThemeConfigTest(unittest.TestCase):
    def setUp(self):
        self.files = {
            name: tomllib.loads((HERE / f"{name}.toml").read_text(encoding="utf-8"))
            for name in ("common", "dark", "light")
        }

    def reject(self, file, path, *bad_values):
        keys = path.split(".")
        for value in bad_values:
            with self.subTest(file=file, path=path, value=value):
                files = deepcopy(self.files)
                block = files[file]
                for key in keys[:-1]:
                    block = block[key]
                if value is None:
                    del block[keys[-1]]
                else:
                    block[keys[-1]] = value
                with self.assertRaisesRegex(ValueError, rf"{file}.*{keys[-1]}"):
                    generate.render(**files)

    def test_schema_is_versioned_and_closed(self):
        for name in self.files:
            self.reject(name, "version", None, True, 1.0, "1", 2)
            for key in ("screens", "search", "paneFocus", "brand", "keyCaps", "uiSize"):
                self.reject(name, key, {})
            self.reject(name, "defaults.acccent", "#112233")
            self.reject(name, "defaults.surface", "#112233")
            self.reject(name, "defaults", None, [])
        self.reject("common", "type.body", 500)
        self.reject("light", "sidebar.unknown", "#ABCDEF")
        self.reject("common", "sidebar", {})
        self.reject("common", "backdrop", {})
        self.reject("light", "sheet.search", {})
        self.reject("dark", "overlay.onGlasss", "#000000")
        self.reject("light", "space", {"groupStart": "s2"})
        self.reject("dark", "sidebar", {})
        self.reject("light", "settingsNav", "sidebar")
        self.reject("dark", "settingsNav", "sheet", {"surface": "#0B0C11"})

    def test_required_roles_cannot_disappear(self):
        self.reject("common", "space.detailInset", None)
        self.reject("common", "overlayTint", None)
        for name in ("dark", "light"):
            self.reject(name, "backdrop", None)
            self.reject(name, "sidebar.ok", None)
            # Self-contained: the mode's defaults name text, and they may not fill it in.
            self.reject(name, "backdrop.text", None)
            self.reject(name, "sidebar.text", None)
            self.reject(name, "overlayAnchor", None)
            self.reject(name, "scrim", None)
            self.reject(name, "settingsNav", None)
            self.reject(name, "chrome.surface", None)
            self.reject(name, "overlay", None, False, [], "#000000")

    def test_missing_after_all_layers_is_an_error(self):
        for name, other in (("dark", "light"), ("light", "dark")):
            files = deepcopy(self.files)
            files[other]["defaults"]["text"] = "#ABCDEF"
            for block in (files["common"]["defaults"], files[name]["defaults"], files[name]["sheet"]):
                block.pop("text", None)
            with self.assertRaisesRegex(ValueError, rf"{name}.*text"):
                generate.render(**files)

    def test_invalid_even_if_a_later_layer_would_mask_it(self):
        self.reject("common", "defaults.text", False, 42, "#abcdef00", "#000", "111111", "#AAA00Z")
        self.reject("light", "sheet.glass", {}, ["#111111"], "#111111\n", "#111111) + Color.Red")
        self.reject("dark", "scrim", "#112233", "#GG000000", 0)
        self.reject("light", "overlayAnchor", "#AA000000")
        self.reject("common", "overlayLight", True, 1, "0.1", -0.1, 1.1, float("nan"), float("inf"))
        self.reject("dark", "overlayTint", "0.5", -1.0)

    def test_layout_values_have_units_and_do_not_override_scale(self):
        self.reject("common", "space.groupStart", "s3", "groupEnd", 16, "16dp", True)
        self.reject("common", "sizes.segmentHeight", 0, -1, 40.5, "40", True)
        self.reject("common", "type.groupHeading", "500", False, 0, 1001)
        self.reject("common", "sizes.minTouch", 12)
        self.reject("common", "type.fontScale", 2)

    def test_surface_then_appearance_then_common_without_sibling_leakage(self):
        common, dark, light = (self.files[name] for name in ("common", "dark", "light"))
        for mode in (dark, light):
            for block in mode.values():
                if isinstance(block, dict):
                    block.pop("sliderKnob", None)
        common["defaults"]["sliderKnob"] = "#123456"
        light["defaults"]["sliderKnob"] = "#345678"
        light["sheet"]["sliderKnob"] = "#56789A"
        inherited = generate.render(**self.files)
        # Compare with explicit values on all seven independent surfaces.
        explicit = deepcopy(self.files)
        del explicit["common"]["defaults"]["sliderKnob"]
        del explicit["light"]["defaults"]["sliderKnob"]
        for key in ("chrome", "sheet", "overlay"):
            explicit["dark"][key]["sliderKnob"] = "#123456"
        for key in ("chrome", "settingsNav", "overlay"):
            explicit["light"][key]["sliderKnob"] = "#345678"
        self.assertEqual(inherited, generate.render(**explicit))
        del light["sheet"]["sliderKnob"]
        self.assertNotEqual(inherited, generate.render(**self.files))
        explicit["light"]["sheet"]["sliderKnob"] = "#345678"
        self.assertEqual(generate.render(**self.files), generate.render(**explicit))

    def test_shared_layout_edits_reach_the_generated_roles(self):
        for group, name, a, b in (
            ("space", "groupStart", "s14", "s16"),
            ("sizes", "segmentHeight", 44, 40),
            ("type", "groupHeading", 700, 500),
        ):
            with self.subTest(role=name):
                files = deepcopy(self.files)
                files["common"][group][name] = a
                first = generate.render(**files)
                files["common"][group][name] = b
                self.assertNotEqual(first, generate.render(**files))

    def test_overlay_coefficients_can_be_overridden_and_inherit_when_omitted(self):
        self.files["dark"].pop("overlayTint", None)
        self.files["common"]["overlayTint"] = 0.45
        original = generate.render(**self.files)
        self.files["dark"]["overlayTint"] = 0.45
        self.assertEqual(original, generate.render(**self.files))
        self.files["dark"]["overlayTint"] = 0.25
        self.assertNotEqual(original, generate.render(**self.files))

    def test_input_order_and_output_directory_do_not_change_bytes(self):
        def reverse(value):
            return {k: reverse(v) for k, v in reversed(value.items())} if isinstance(value, dict) else value

        before = deepcopy(self.files)
        expected = generate.render(**self.files)
        self.assertTrue(expected.strip())
        self.assertEqual(before, self.files)
        self.assertEqual(expected, generate.render(**reverse(self.files)))
        with TemporaryDirectory() as temp:
            for name in ("one", "two"):
                out = Path(temp) / name
                generate.generate(HERE, out)
                self.assertEqual(expected.encode(), (out / "ThemeTokens.kt").read_bytes())

    def test_missing_or_duplicate_input_never_writes_partial_output(self):
        with TemporaryDirectory() as temp:
            folder = Path(temp)
            out = folder / "out"
            for name in self.files:
                shutil.copy(HERE / f"{name}.toml", folder)
            generate.generate(folder, out)
            generated = out / "ThemeTokens.kt"
            original = generated.read_bytes()
            light = folder / "light.toml"
            light.write_text("version = 1\nversion = 1\n", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "light.toml"):
                generate.generate(folder, out)
            self.assertEqual(original, generated.read_bytes())
            light.unlink()
            with self.assertRaises(FileNotFoundError):
                generate.generate(folder, out)
            self.assertEqual(original, generated.read_bytes())


if __name__ == "__main__":
    unittest.main()
