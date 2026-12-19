package io.github.yhzion.velo.ui.theme

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import io.github.yhzion.velo.ui.KeyCapGroup
import io.github.yhzion.velo.ui.toHsl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Velo keycaps' tokens against the Caps board's table and list (#381). */
class KeyCapTokensTest {
    private fun hex(c: Color) = "#%02X%02X%02X".format(Math.round(c.red * 255), Math.round(c.green * 255), Math.round(c.blue * 255))

    private fun row(tone: KeyCapTone) = listOf(tone.faceTop, tone.faceBottom, tone.skirtTop, tone.skirtBottom, tone.legend).map(::hex)

    private fun contrast(a: Color, b: Color) = (maxOf(a.luminance(), b.luminance()) + 0.05) / (minOf(a.luminance(), b.luminance()) + 0.05)

    /** A surface group of which only the fill and the accent matter. */
    private fun group(surface: Color, accent: Color) = SurfaceColors(
        surface, surface, surface, surface, surface, surface, surface, surface, surface, surface, accent, surface, surface, surface, surface, surface, surface,
    )

    @Test fun eachGroupHasTheBoardsColours() {
        // Face top and bottom, skirt top and bottom, legend.
        assertEquals(listOf("#F05A2E", "#E9532A", "#A93A1A", "#8F3015", "#1A0B05"), row(KeyCapColors.escape))
        assertEquals(listOf("#303135", "#2D2E32", "#1D1E21", "#18191B", "#ECECEC"), row(KeyCapColors.base))
        assertEquals(listOf("#5A5C62", "#56585E", "#3C3D42", "#333438", "#F4F4F4"), row(KeyCapColors.modifier))
        assertEquals(listOf("#D4D3CF", "#CDCCC8", "#9C9B97", "#8A8985", "#1A1A1C"), row(KeyCapColors.navigation))
        assertEquals(listOf("#86ABF6", "#7FA6F5", "#3F5E9C", "#334E84", "#0B0C11"), row(KeyCapColors.latched))
    }

    /** #1157: the caps keep their one look on the light strip, where each group's skirt still stands off the chrome surface. */
    @Test fun everySkirtStandsOffTheLightStrip() {
        // 7.2, 15.7, 11.1, 3.1 and 7.3 on Light's chrome; the pale navigation key's skirt is the nearest.
        val strip = VeloPalettes.light.chrome.surface
        for (tone in listOf(KeyCapColors.escape, KeyCapColors.base, KeyCapColors.modifier, KeyCapColors.navigation, KeyCapColors.latched)) {
            assertTrue("${hex(tone.skirtBottom)} on ${hex(strip)}: ${contrast(tone.skirtBottom, strip)}", contrast(tone.skirtBottom, strip) >= 3.0)
        }
    }

    /** #1157: the focus ring is the chrome accent, moved in its lightness alone until it reads on the strip. */
    @Test fun theFocusRingIsTheAccentMovedInLightnessUntilItReadsOnTheStrip() {
        for (strip in listOf(VeloPalettes.dark.chrome, VeloPalettes.light.chrome)) {
            assertTrue("${hex(strip.accent)} on ${hex(strip.surface)}", contrast(strip.accent, strip.surface) >= 3.0)
            assertEquals("the accent reads as it is", strip.accent, strip.keyRing())
        }
        // Dark's accent on Light's strip reads 2.2: the ring is that accent darkened to 3, its hue and saturation kept.
        val faint = group(VeloPalettes.light.chrome.surface, VeloPalettes.dark.chrome.accent)
        assertTrue(contrast(faint.accent, faint.surface) < 3.0)
        val ring = faint.keyRing()
        assertTrue("${hex(ring)} on ${hex(faint.surface)}: ${contrast(ring, faint.surface)}", contrast(ring, faint.surface) >= 3.0)
        // Hue and saturation kept: within what rounding the ring to 8 bits moves them, a degree at most.
        val (hue, saturation, _) = toHsl(faint.accent.toArgb())
        val (ringHue, ringSaturation, _) = toHsl(ring.toArgb())
        assertEquals(hue, ringHue, 1.0)
        assertEquals(saturation, ringSaturation, 0.02)
        assertTrue("the ring is darker than the accent", ring.luminance() < faint.accent.luminance())
    }

    @Test fun aGroupPicksItsToneAndOnlyNavigationTakesTheStrongerLight() {
        assertEquals(KeyCapColors.escape, KeyCapColors.of(KeyCapGroup.Escape))
        assertEquals(KeyCapColors.base, KeyCapColors.of(KeyCapGroup.Base))
        assertEquals(KeyCapColors.modifier, KeyCapColors.of(KeyCapGroup.Modifier))
        assertEquals(KeyCapColors.navigation, KeyCapColors.of(KeyCapGroup.Navigation))
        for (tone in listOf(KeyCapColors.escape, KeyCapColors.base, KeyCapColors.modifier, KeyCapColors.latched)) assertEquals(0.08f, tone.topLight, 0f)
        assertEquals(0.35f, KeyCapColors.navigation.topLight, 0f)
    }

    @Test fun everyLegendReadsOnItsFaceAndAFaceIsMatte() {
        fun contrast(a: Color, b: Color) = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)
        // The board gives 5.7, 11.5, 6.3, 11.0 and 8.0; each face keeps its legend well over the 4.5 of body text at both its ends.
        val least = mapOf(KeyCapColors.escape to 5f, KeyCapColors.base to 10.5f, KeyCapColors.modifier to 6f, KeyCapColors.navigation to 10.5f, KeyCapColors.latched to 7.5f)
        for ((tone, ratio) in least) {
            assertTrue("${hex(tone.faceTop)}: ${contrast(tone.legend, tone.faceTop)}", contrast(tone.legend, tone.faceTop) >= ratio)
            assertTrue("${hex(tone.faceBottom)}: ${contrast(tone.legend, tone.faceBottom)}", contrast(tone.legend, tone.faceBottom) >= ratio)
            // Matte: from its top to its bottom a face darkens by a step no eye takes for a curve.
            fun value(c: Color) = maxOf(c.red, c.green, c.blue)
            assertTrue(hex(tone.faceTop), value(tone.faceTop) - value(tone.faceBottom) in 0f..0.03f)
        }
    }

    @Test fun theFaceStandsInTheSkirtAsTheBoardDrawsIt() {
        // At Medium on a screen of one pixel a dp: a cap of 36 by 44.
        val size = Size(36f, 44f)
        val rest = keyCapFace(size, 0f, 1f)
        assertEquals(listOf(2f, 1f, 34f, 40f), listOf(rest.left, rest.top, rest.right, rest.bottom))
        val down = keyCapFace(size, 1f, 1f)
        assertEquals(listOf(2f, 3f, 34f, 43f), listOf(down.left, down.top, down.right, down.bottom))
        // The front wall: 3 at rest, 1 held or armed, with the skirt's last dp under it either way.
        assertEquals(4f, keyFaceBottom(0f, 1f), 0f)
        assertEquals(1f, keyFaceBottom(1f, 1f), 0f)
        // A legend stands in the middle of its face, on a whole pixel at rest and down: at 420 dpi, 4 px over the cap's middle and 3 under it.
        assertEquals(-4f, keyLegendShift(0f, 2.625f), 0f)
        assertEquals(3f, keyLegendShift(1f, 2.625f), 0f)
        assertEquals(-0.5f, keyLegendShift(0.5f, 2.625f), 0f)
        assertEquals(6f, KeyCapShape.skirtRadius.value, 0f)
        assertEquals(4f, KeyCapShape.faceRadius.value, 0f)
        // On a phone's pixels the face's edges are whole ones, at rest and down.
        for (depth in listOf(0f, 1f)) keyCapFace(Size(95f, 116f), depth, 2.625f).let { for (edge in listOf(it.left, it.top, it.right, it.bottom)) assertEquals(Math.round(edge).toFloat(), edge, 0f) }
    }

    @Test fun aKeysWordIsElevenSemiBoldAndItsIconEighteen() {
        val key = veloType(UiSize.Medium).key
        assertEquals(11f, key.fontSize.value, 0.01f)
        assertEquals(androidx.compose.ui.text.font.FontWeight.SemiBold, key.fontWeight)
        assertEquals(0.02f, key.letterSpacing.value, 0.0001f)
        assertEquals(18f, veloSizes(UiSize.Medium).iconInline.value, 0.01f)
        assertEquals(44f, veloSizes(UiSize.Medium).keyCap.value, 0.01f)
        assertEquals(36f, veloSizes(UiSize.Medium).key.value, 0.01f)
    }
}
