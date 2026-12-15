"""At-scale negative controls, including the small features that area averages conceal."""

import unittest

from PIL import Image, ImageDraw

from optics import layer_test, occlusion, samples, weight


class TestLegibility(unittest.TestCase):
    def test_plate_and_its_own_ink_are_distinct_layers(self):
        white = Image.new("RGBA", (12, 12), "white")
        for paint, ink, passes in [("blue", "white", True), ("black", "black", False)]:
            plate = Image.new("RGBA", white.size, paint)
            mark = Image.new("RGBA", white.size)
            ImageDraw.Draw(mark).rectangle((3, 4, 8, 7), ink)
            self.assertTrue(layer_test(plate, white)["legible"])
            value = layer_test(mark, Image.alpha_composite(white, plate))
            self.assertEqual(passes, value["legible"])
            self.assertEqual(24, value["count"])
            self.assertEqual(0 if passes else 1, value["belowThree"])
        clear = Image.new("RGBA", white.size)
        self.assertFalse(layer_test(clear, white)["legible"])

    def test_one_unit_stroke_cannot_rely_on_the_four_x_reference(self):
        for scale, passes in [(1, False), (4, True)]:
            side = round(8.75 * scale)
            white = Image.new("RGBA", (side, side), "white")
            stroke = Image.new("RGBA", white.size)
            alpha = min(255, round(255 * 8.75 * scale / 24))
            ImageDraw.Draw(stroke).line((3, 1, 3, side - 2), (0, 0, 0, alpha))
            self.assertEqual(passes, layer_test(stroke, white)["legible"])

    def test_half_dp_hole_and_hidden_dot(self):
        black = Image.new("RGBA", (8, 8), "black")
        tiny = Image.new("L", black.size)
        tiny.putpixel((6, 6), 64)  # 0.5 by 0.5 dp, even when inside one pixel
        hole = Image.composite(Image.new("RGBA", tiny.size, "white"), black, tiny)
        self.assertFalse(samples(hole, black, tiny)["legible"])
        dot = Image.new("L", black.size)
        dot.putpixel((2, 2), 255)
        self.assertEqual(0, occlusion(dot, tiny))
        tiny.putpixel((2, 2), 255)
        self.assertEqual(1, occlusion(dot, tiny))

    def test_short_axis_and_centroid_are_independent_of_adjusted_area(self):
        mask = Image.new("L", (80, 80))
        ImageDraw.Draw(mask).rectangle((0, 36, 79, 43), 255)
        metrics = weight(mask)
        self.assertEqual(10, metrics["aspect"])
        self.assertAlmostEqual(1, metrics["adjustedMass"])
        self.assertEqual(1, metrics["adjustedExtent"])
        self.assertTrue(metrics["short"])
        self.assertFalse(metrics["offCentre"])
        mask.paste(0, (0, 0, 80, 80))
        self.assertIsNone(weight(mask)["bounds"])
        ImageDraw.Draw(mask).rectangle((0, 0, 44, 44), 255)
        self.assertTrue(weight(mask)["offCentre"])
