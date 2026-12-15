"""Contract checks independent of any Rex build, package download or reviewed artwork."""

from itertools import product
import json
from pathlib import Path
import unittest

from jsonschema import Draft202012Validator


def schema(name):
    data = json.loads(Path(__file__).with_name(f"{name}.schema.json").read_text(encoding="utf-8"))
    Draft202012Validator.check_schema(data)
    return Draft202012Validator(data)


CATALOG = schema("catalog")
SHAPES = schema("shapes")
URL = "https://example.org/"
DIGEST = "a" * 64
CANDIDATE = dict(source="upstream:sample", review="unreviewed", programUrl=URL, extraCommands=[])
LOGO = dict(
    CANDIDATE, review="verified", artworkUrl=URL + "logo.svg", artworkSha256=DIGEST,
    title="Sample logo", author="Example", license="CC-BY-SA-3.0", licenseUrl=URL + "terms",
    changes="None", notices=["Copyright Example"], conditions="Use as supplied.", treatment="original",
)
DRAWING = dict(
    source="drawn:ic_drawn_sample", review="approved", extraCommands=[],
    approval=dict(issue=1, sheetSha256=DIGEST, pathSha256=DIGEST,
                  commentUrl="https://github.com/yhzion/velo-android/issues/1#issuecomment-2"),
)


def shape_map(entry, key="sample"):
    return dict(schemaVersion=1, simpleIconsVersion="16.38.1", shapes={key: entry})


class SchemaTest(unittest.TestCase):
    def test_fit_never_grants_a_tint_or_changes_a_source(self):
        style = dict(
            sizes=[9.6, 16.3],
            card=dict(angle=154, stops=[[0, "#112233"], [1, "#334455"]]),
        )
        SHAPES.validate(shape_map(dict(LOGO, fit=style)))
        painted = dict(style, ink="#ffffff")
        SHAPES.validate(shape_map(dict(DRAWING, fit=painted)))
        self.assertFalse(SHAPES.is_valid(shape_map(dict(LOGO, fit=painted))))
        for broken in (
            dict(sizes=[9]),
            dict(sizes=[-1, 16]),
            dict(sizes=[19, 20]),
            dict(style, card=dict(style["card"], ellipse=[0, 0, 1, 1])),
            dict(style, ink="#112233\n"),
            dict(style, crop=True),
            dict(style, detailPx=0),
        ):
            self.assertFalse(SHAPES.is_valid(shape_map(dict(DRAWING, fit=broken))))

    def test_catalog_rejects_trailing_line_breaks(self):
        fields = CATALOG.schema["$defs"]
        provenance = fields["provenance"]["properties"]
        for name, field, value in (
            ("glyphID", fields["definition"]["properties"]["glyphID"], "shell-container"),
            ("build", provenance["build"], "123"),
            ("binarySha256", provenance["binarySha256"], DIGEST),
            ("assetsCarSha256", provenance["assetsCarSha256"], DIGEST),
            ("extractorRevision", provenance["extractorRevision"], "b" * 40),
        ):
            with self.subTest(name=name):
                validator = CATALOG.evolve(schema=field)
                validator.validate(value)
                # Python's $ can match before a final LF.
                self.assertFalse(validator.is_valid(value + "\n"))

    def test_shape_map_rejects_trailing_line_breaks(self):
        SHAPES.validate(shape_map(LOGO))
        SHAPES.validate(shape_map(DRAWING))
        self.assertFalse(SHAPES.is_valid(shape_map(LOGO, "sample\n")))
        self.assertFalse(SHAPES.is_valid(dict(shape_map(LOGO), simpleIconsVersion="16.38.1\n")))
        for row in (LOGO, dict(LOGO, source="simple-icons:sample"), DRAWING):
            for key, value in row.items():
                if isinstance(value, str):
                    with self.subTest(source=row["source"], field=key):
                        self.assertFalse(SHAPES.is_valid(shape_map(dict(row, **{key: value + "\n"}))))
        for key in ("sheetSha256", "pathSha256", "commentUrl"):
            with self.subTest(field=key):
                evidence = DRAWING["approval"]
                broken = dict(evidence, **{key: evidence[key] + "\n"})
                self.assertFalse(SHAPES.is_valid(shape_map(dict(DRAWING, approval=broken))))

    def test_verified_logos_require_the_source_and_credits(self):
        SHAPES.validate(shape_map(CANDIDATE))
        SHAPES.validate(shape_map(dict(LOGO, source="simple-icons:sample", license="CC-BY-3.0")))
        SHAPES.validate(shape_map(dict(LOGO, license="LicenseRef-Example", termsUrl=URL + "brand")))
        for key in LOGO:
            with self.subTest(missing=key):
                entry = LOGO.copy()
                del entry[key]
                self.assertFalse(SHAPES.is_valid(shape_map(entry)))
        for entry in (dict(CANDIDATE, review="verified"), dict(LOGO, source="rex:sample"),
                      dict(LOGO, artworkSha256="bad"), dict(LOGO, conditions=" "),
                      dict(LOGO, licenseUrl="file:///local"), dict(LOGO, review="unreviewed")):
            with self.subTest(entry=entry):
                self.assertFalse(SHAPES.is_valid(shape_map(entry)))

    def test_official_zip_binds_the_archive_and_the_svg(self):
        archive = dict(sha256="b" * 64, member="Brand kit/mark.svg")
        logo = dict(LOGO, artworkUrl=URL + "brand.zip", archive=archive)
        SHAPES.validate(shape_map(logo))
        for member in ("../mark.svg", "/mark.svg", "a/../mark.svg", "a//mark.svg",
                       "a\\mark.svg", "mark.svg\n", "mark.png"):
            with self.subTest(member=member):
                self.assertFalse(SHAPES.is_valid(shape_map(dict(logo, archive=dict(archive, member=member)))))
        for entry in (dict(logo, archive={"member": archive["member"]}),
                      dict(logo, source="simple-icons:sample"), dict(logo, artworkSha256="bad")):
            with self.subTest(entry=entry):
                self.assertFalse(SHAPES.is_valid(shape_map(entry)))

    def test_rendering_preserves_the_reviewed_variants(self):
        mono = dict(artworkUrl=URL + "mono.png", artworkSha256="b" * 64)
        SHAPES.validate(shape_map(dict(LOGO, mono=mono)))
        SHAPES.validate(shape_map(dict(LOGO, treatment="monochrome", colorHex=0)))
        SHAPES.validate(shape_map(dict(LOGO, treatment="tintable")))
        for entry in (dict(LOGO, mono={"artworkUrl": URL}), dict(LOGO, colorHex=0x1000000),
                      dict(LOGO, treatment="tintable", mono=mono),
                      dict(LOGO, treatment="tintable", colorHex=0), dict(LOGO, treatment="unknown")):
            with self.subTest(entry=entry):
                self.assertFalse(SHAPES.is_valid(shape_map(entry)))

    def test_original_logos_allow_independent_dark_and_complete_mono_variants(self):
        # A primary SVG may also be the dark artwork for light backgrounds.
        variants = {
            "onDark": dict(artworkUrl=URL + "dark.svg", artworkSha256="b" * 64),
            "mono": dict(artworkUrl=URL + "mono.svg", artworkSha256="c" * 64),
            "monoOnLight": dict(artworkUrl=LOGO["artworkUrl"], artworkSha256=DIGEST),
            "monoOnDark": dict(artworkUrl=URL + "brand.zip", artworkSha256="d" * 64,
                               archive=dict(member="Brand kit/white.svg", sha256="e" * 64)),
        }
        for treatment in ("original", "tintable", "monochrome"):
            for flags in product((False, True), repeat=len(variants)):
                selected = {key: variants[key] for key, enabled in zip(variants, flags) if enabled}
                _, single, light, dark = flags
                valid_mono = (single, light, dark) in (
                    (False, False, False), (True, False, False), (False, True, True),
                )
                allowed = not selected or (treatment == "original" and valid_mono)
                with self.subTest(treatment=treatment, fields=list(selected)):
                    row = dict(LOGO, treatment=treatment, **selected)
                    self.assertEqual(SHAPES.is_valid(shape_map(row)), allowed)

    def test_each_variant_requires_its_own_pin_and_uses_the_primary_terms(self):
        pin = dict(artworkUrl=URL + "variant.svg", artworkSha256=DIGEST)
        for name in ("onDark", "mono", "monoOnLight", "monoOnDark"):
            base = dict(LOGO, monoOnLight=pin, monoOnDark=pin) if name.startswith("monoOn") else LOGO
            for value in ({"artworkUrl": URL}, {"artworkSha256": DIGEST},
                          dict(pin, artworkSha256=DIGEST + "\n"), dict(pin, artworkUrl="file:///svg"),
                          dict(pin, archive={"member": "white.svg"}), dict(pin, author="Other"),
                          dict(pin, license="MIT")):
                with self.subTest(field=name, value=value):
                    self.assertFalse(SHAPES.is_valid(shape_map(dict(base, **{name: value}))))

    def test_size_minimums_are_positive_and_only_apply_to_verified_logos(self):
        SHAPES.validate(shape_map(dict(LOGO, minWidthDp=8.75, minHeightDp=5,
                                       minWidthPx=16, minHeightPx=24)))
        velo = dict(source="velo:ic_agent_omp", review="verified", extraCommands=[])
        for key in ("minWidthDp", "minHeightDp", "minWidthPx", "minHeightPx"):
            with self.subTest(field=key):
                SHAPES.validate(shape_map(dict(LOGO, **{key: 0.5})))
                for value in (0, -1, "8", True, None):
                    self.assertFalse(SHAPES.is_valid(shape_map(dict(LOGO, **{key: value}))))
                for entry in (CANDIDATE, DRAWING, velo):
                    self.assertFalse(SHAPES.is_valid(shape_map(dict(entry, **{key: 8}))))

    def test_only_approved_drawings_carry_an_approval(self):
        planned = dict(source=DRAWING["source"], review="planned", extraCommands=[])
        SHAPES.validate(shape_map(planned))
        SHAPES.validate(shape_map(DRAWING))
        self.assertFalse(SHAPES.is_valid(shape_map(dict(planned, review="approved"))))
        self.assertFalse(SHAPES.is_valid(shape_map(dict(DRAWING, review="planned"))))
        self.assertFalse(SHAPES.is_valid(shape_map(dict(LOGO, approval=DRAWING["approval"]))))


if __name__ == "__main__":
    unittest.main()
