package io.github.yhzion.velo.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import io.github.yhzion.velo.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgramIconPlacementTest {
    private fun mark(id: String, width: Float = 30f, dpi: Int = 420, mono: Boolean = false, dark: Boolean = true) =
        programIcon(id).copy(monochrome = mono).place(
            ProgramIconDefinitions.configuration.forPlace(TabTilePlace.Sidebar, dark), width, 1f, dpi / 160f,
        )

    @Test fun approvedFittingUsesTheEntireViewport() {
        // The Zig caption needs 29 physical pixels at 420 dpi to keep the three paths distinct.
        val sizes = mapOf("browser" to (9.75f to 15.9f), "jupyter" to (12.25f to 20.2f), "neovim" to (10.35f to 16.85f),
            "git" to (10.1f to 16.8f), "php" to (16.7f to 27.6f), "cua" to (13.85f to 22.65f), "zig" to (11.05f to 17.1f))
        for ((glyph, pair) in sizes) {
            assertEquals(pair.first, mark(glyph, 18f).side, 0.001f)
            assertEquals(pair.second, mark(glyph).side, 0.001f)
            assertEquals(pair.second * 2, mark(glyph, 60f).side, 0.001f)
        }
        for (dark in listOf(true, false)) {
            assertEquals(R.drawable.ic_glyph_cua_on_dark, mark("cua", dark = dark).resource)
            assertEquals(R.drawable.ic_glyph_jupyter_on_dark, mark("jupyter", dark = dark).resource)
            assertEquals(R.drawable.ic_glyph_git_mono_on_dark, mark("git", dark = dark).resource)
            assertNull(mark("neovim", dark = dark).tint)
            assertNotNull(mark("neovim", mono = true, dark = dark).tint)
            assertEquals(Color.White, mark("php", dark = dark).tint)
            assertEquals("K", mark("kimi", mono = true, dark = dark).monogram)
            assertEquals(R.drawable.ic_glyph_kimi_on_dark, mark("kimi", dark = dark).resource)
        }
    }

    @Test fun theActualMarkMustFitIncludingTranslucencyAndClearSpace() {
        for (density in listOf(160, 320, 420, 640)) {
            assertEquals("O", mark("opencode", 30f, density).monogram)
            assertEquals("O", mark("opencode", 18f, density).monogram)
        }
        assertNull(mark("nix", dpi = 420).resource)
        assertNotNull(mark("nix", dpi = 480).resource)
        assertNull(mark("tailscale", dpi = 560).resource)
        assertNotNull(mark("tailscale", dpi = 640).resource)
        assertNull(mark("tailscale", 18f, 640).resource)
        assertNull(mark("snowflake", dpi = 160).resource)
        assertNotNull(mark("snowflake", dpi = 240).resource)
        assertNull(mark("dotnet", dpi = 560).resource)
        assertNotNull(mark("dotnet", dpi = 640).resource)
        assertNull(mark("mise", 18f, 160).resource)
        assertNotNull(mark("mise", 18f, 420).resource)
    }

    @Test fun narrowFeaturesNeedEnoughPhysicalPixelsEvenOnALargeCard() {
        // The small Koala loses both ear gaps. Jupyter loses a satellite and PHP its counters.
        for (key in listOf("cua", "jupyter", "php", "zig", "codex")) {
            assertNotNull(key, mark(key, 18f, 160).monogram)
            assertNotNull(key, mark(key, 30f, 420).resource)
        }
        assertNotNull(mark("zig", 18f, 420).resource)
        assertNotNull(mark("cua", 18f, 420).resource)
        assertNotNull(mark("jupyter", 18f, 320).resource)
        assertNotNull(mark("php", 18f, 240).resource)
        assertEquals("K", mark("k9s", 30f, 640).monogram)
        assertNotNull(mark("goose", 30f, 420, mono = true, dark = false).resource)
        assertEquals(R.drawable.ic_glyph_rust, mark("rust", 30f, 420, mono = true).resource)
    }

    @Test fun everyDrawnInkIsPermittedAndEveryNeutralVariantIsAchromatic() {
        val catalog = ProgramIconDefinitions.catalog
        for (id in catalog.glyphIDs) for (side in listOf(18f, 30f)) for (dpi in listOf(160, 240, 320, 420, 480, 560, 640)) {
            for (mono in listOf(false, true)) for (dark in listOf(false, true)) {
                val placed = mark(id, side, dpi, mono, dark)
                val description = "$id $side $dpi mono=$mono dark=$dark"
                assertTrue(description, (placed.resource != null) xor (placed.monogram != null))
                assertTrue(description, placed.side > 0 && placed.side <= side)
                if (mono) {
                    val tint = placed.tint
                    if (tint == null) {
                        assertTrue(description, ProgramIconDefinitions.geometry.getValue(placed.resource!!).neutral)
                    } else {
                        assertEquals(description, tint.red, tint.blue, 0f)
                        assertEquals(description, tint.green, tint.blue, 0f)
                    }
                }
                val art = (catalog.resolve(id).shape as? ProgramIconShape.Upstream)?.artwork ?: continue
                val resource = placed.resource ?: continue
                assertTrue(description, art.fits(resource, placed.side.toDouble(), dpi / 160.0))
                if (art.treatment == IconTreatment.Tintable || (mono && id == "neovim")) continue
                assertEquals(description, art.colorHex, placed.tint?.toArgb()?.and(0xffffff))
            }
        }
    }

    @Test fun missingShapeAndUnknownProgramHaveDifferentFallbacks() {
        val icon = programIcon("claude").copy(shape = ProgramIconShape.Placeholder("C"))
        assertEquals("C", icon.place(TabTileConfiguration(), 30f, 1f, 2f).monogram)
        assertEquals("Claude Code", icon.label)
        assertFalse(programIcon(null).isPlaceholder)
        assertEquals("Terminal", programIcon(null).label)
        assertTrue(programIcon("absent-from-this-build").isPlaceholder)
    }
}
