"""Exercise the subsetter on a font built here: what it must keep and what it may drop."""
from io import BytesIO
import unittest

from fontTools.feaLib.builder import addOpenTypeFeaturesFromString
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont
from fontTools.ttLib.tables import ttProgram

import subset

HINT = bytes([0xB0, 0x01, 0x2F, 0x02])


def box(x0, y0, x1, y1):
    pen = TTGlyphPen(None)
    pen.moveTo((x0, y0))
    pen.lineTo((x1, y0))
    pen.lineTo((x1, y1))
    pen.lineTo((x0, y1))
    pen.closePath()
    return pen.glyph()


def upstream():
    """'A' and 'B' with a ligature, an ss01 alternate of 'A' the ligature never uses, and a hint on 'A'."""
    names = [".notdef", ".null", "nonmarkingreturn", "space", "A", "B", "A_B", "A.one"]
    glyphs = {name: TTGlyphPen(None).glyph() for name in names}
    glyphs[".notdef"] = box(0, 0, 500, 700)
    glyphs["A"] = box(40, 0, 560, 700)
    glyphs["B"] = box(60, 0, 580, 650)
    glyphs["A.one"] = box(50, 10, 550, 690)
    glyphs["A"].program = ttProgram.Program()
    glyphs["A"].program.fromBytecode(HINT)
    pen = TTGlyphPen(glyphs)
    pen.addComponent("A", (1, 0, 0, 1, 0, 0))
    pen.addComponent("B", (1, 0, 0, 1, 600, 0))
    glyphs["A_B"] = pen.glyph()
    builder = FontBuilder(1000, isTTF=True)
    builder.setupGlyphOrder(names)
    builder.setupGlyf(glyphs)
    builder.setupCharacterMap({0x0D: "nonmarkingreturn", 0x20: "space", 0x41: "A", 0x42: "B"})
    builder.setupHorizontalMetrics({name: (600, 40) for name in names})
    builder.setupHorizontalHeader(ascent=800, descent=-200)
    builder.setupNameTable({"familyName": "Velo Test", "styleName": "Regular", "psName": "VeloTest-Regular"})
    builder.font["name"].setName("Velo Test", 1, 3, 1, 0x407)
    builder.setupOS2()
    builder.setupPost()
    addOpenTypeFeaturesFromString(builder.font, "languagesystem DFLT dflt;\nfeature liga { sub A B by A_B; } liga;\n"
                                                 "feature ss01 { sub A by A.one; } ss01;\n")
    target = BytesIO()
    builder.save(target)
    return target.getvalue()


def font(data):
    return TTFont(BytesIO(data))


def contours(data):
    """Each glyph drawn with its own contours, in glyph order: its name and compiled bytes. A ligature only names others."""
    glyphs = font(data)["glyf"]
    return [(name, glyphs[name].compile(glyphs)) for name in glyphs.glyphOrder if not glyphs[name].isComposite()]


def name_records(data):
    return {(n.nameID, n.platformID, n.platEncID, n.langID): n.toUnicode() for n in font(data)["name"].names}


class SubsetTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.upstream = upstream()
        cls.shipped = subset.without_unreachable_glyphs(cls.upstream)

    def test_keeps_every_code_point(self):
        self.assertEqual(sorted(font(self.upstream).getBestCmap()), sorted(font(self.shipped).getBestCmap()))

    def test_keeps_the_rules_of_the_features_a_shaper_can_reach(self):
        shipped = font(self.shipped)
        table = shipped["GSUB"].table
        self.assertEqual({"liga"}, {record.FeatureTag for record in table.FeatureList.FeatureRecord})
        rules = [sub for lookup in table.LookupList.Lookup for sub in lookup.SubTable]
        self.assertEqual([["B"]], [lig.Component for rule in rules for ligatures in rule.ligatures.values() for lig in ligatures])
        ligature = shipped.getGlyphID([lig.LigGlyph for rule in rules for ligatures in rule.ligatures.values()
                                       for lig in ligatures][0])
        glyphs = shipped["glyf"]
        glyphs[shipped.getGlyphOrder()[ligature]].expand(glyphs)
        components = [(glyphs.getGlyphID(component.glyphName), component.x, component.y)
                      for component in glyphs[shipped.getGlyphOrder()[ligature]].components]
        self.assertEqual([(4, 0, 0), (5, 600, 0)], components)

    def test_keeps_each_contour_glyph_byte_for_byte(self):
        # Dropped: 'A.one', which only ss01 chose. '.null' stays: nothing names it, but its number is one of the
        # first four.
        self.assertEqual([glyph for name, glyph in contours(self.upstream) if name != "A.one"],
                         [glyph for _, glyph in contours(self.shipped)])

    def test_keeps_the_first_four_glyph_numbers(self):
        shipped = font(self.shipped)
        self.assertEqual(7, shipped["maxp"].numGlyphs)
        self.assertEqual(3, shipped.getGlyphID(shipped.getBestCmap()[0x20]))

    def test_keeps_hints(self):
        self.assertIn(HINT, dict(contours(self.upstream))["A"])
        self.assertIn(HINT, dict(contours(self.shipped))["A"])

    def test_keeps_name_records_of_both_platforms_and_every_language(self):
        self.assertEqual(name_records(self.upstream), name_records(self.shipped))


if __name__ == "__main__":
    unittest.main()
