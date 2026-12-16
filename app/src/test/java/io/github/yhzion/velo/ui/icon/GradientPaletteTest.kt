package io.github.yhzion.velo.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GradientPaletteTest {
    @Test fun rampsMatchTheRecordedMidpointsInDisplayP3BeforeClipping() {
        for ((key, expected) in mapOf(
            "rex" to listOf(0xFFBB46, 0xE567A5, 0x8FB4FF), "omp" to listOf(0xC74AE5, 0x63A5FF),
            "fm" to listOf(0x06CCC1), "turborepo" to listOf(0xAB4BE9),
        )) {
            val source = checkNotNull(programIcon(key).backgroundGradient)
            val samples = source.samples()
            assertEquals(key, expected.size * 32 + 1, samples.size)
            for ((i, stop) in source.stops.withIndex()) assertEquals(key, stop, samples[32 * i])
            for ((i, color) in expected.withIndex()) {
                val actual = samples[i * 32 + 16]
                assertTrue(actual.isDisplayP3)
                for (shift in listOf(16, 8, 0)) {
                    val delta = abs((color shr shift and 255) - (actual.colorHex shr shift and 255))
                    assertTrue("$key $i ${actual.colorHex.toString(16)}", delta <= 1)
                }
            }
        }
    }

    @Test fun configuredMonochromeAndOpacityAreAppliedWithoutRecolouringFixedArtwork() {
        val config = TabTileConfiguration(darkSurface = true)
        val gradient = checkNotNull(programIcon("omp").backgroundGradient)
        val custom = programIcon("claude").copy(cardFillOpacity = 0.65, monochrome = true,
            monochromeGlyphOpacity = 0.45, monochromeCardGradient = gradient)
        val placed = custom.place(config, 30f, 1f, 3f)
        assertEquals(0.65f, placed.plate.fillOpacity)
        assertEquals(0.45f, placed.opacity)
        assertEquals(gradient, placed.plate.source)
        assertEquals(Color.White.toArgb(), placed.tint!!.toArgb())
        val fixed = programIcon("kotlin").copy(monochrome = true, monochromeGlyphOpacity = 0.2).place(config, 30f, 1f, 3f)
        assertEquals(1f, fixed.opacity)
        assertEquals(null, fixed.gradient)
        assertEquals(null, fixed.backing)
    }

    @Test fun theTintableForegroundStopsConvertFromDisplayP3WithoutTintingFixedMarks() {
        val config = TabTileConfiguration()
        fun place(key: String) = programIcon(key).place(config, 30f, 1f, 4f)
        fun unfitted(key: String) = programIcon(key).copy(glyphID = "unfitted-$key").place(config, 30f, 1f, 4f)
        for ((key, ends) in mapOf(
            "moon" to listOf(0x68D3E8, 0xFB6BFA), "proto" to listOf(0x9A72FF, 0xFE71FF),
            "caddy" to listOf(0x00F857, 0x00C9DD),
        )) {
            val placed = if (key == "proto") place(key) else unfitted(key)
            val ramp = checkNotNull(placed.gradient).samples()
            for ((stop, color) in listOf(ramp.first(), ramp.last()).zip(ends)) {
                val rgb = iconColor(stop.colorHex, stop.isDisplayP3).toArgb()
                for (shift in listOf(16, 8, 0)) {
                    assertTrue(key, abs((rgb shr shift and 255) - (color shr shift and 255)) <= 1)
                }
            }
        }
        assertEquals(null, place("moon").backing)
        assertEquals(null, place("modal").backing)
        assertEquals(null, place("porter").backing)
        assertEquals(null, place("podman").backing)
        assertEquals(null, place("kotlin").gradient)
        assertEquals(null, place("gemini").gradient)
        assertTrue(place("jupyter").plate.plainFill)
        assertEquals(IconGradientStyle.Mesh, unfitted("pack").plate.source?.style)
        assertEquals(IconGradientStyle.Linear, unfitted("maki").plate.source?.style)
        assertEquals(0x345CC5, place("gemini").tint!!.toArgb() and 0xFFFFFF)
    }
}
