package io.github.yhzion.velo.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgramIconCatalogTest {
    private fun shell(id: String = "terminal", name: String = "Shell") = ProgramIconDefinition(
        glyphID = id, title = name, isAvailable = false, commands = emptyList(),
        backgroundHex = 0x123456, foregroundHex = 0xC08040,
        backgroundIsDisplayP3 = false, foregroundIsDisplayP3 = true,
        backgroundGradient = null, foregroundGradient = null,
        glyphBackgroundHex = 0xC08040, glyphBackgroundIsDisplayP3 = true, glyphBackgroundOpacity = 0.5,
    )

    private val stops = listOf(IconGradientStop(0, false, 0.0), IconGradientStop(0xFFFFFF, true, 1.0))
    private val gradient = IconGradient(
        stops, 45.0, IconGradientStyle.Radial, 0.5, -0.5, 2.5, List(9) { IconMeshPoint(0.0, 0.0, false) },
        meshBackgroundIsWhite = false, meshBackgroundHex = null, meshBackgroundIsDisplayP3 = false,
        primaryStopIndex = 1,
    )

    @Test fun sourceGamutIsRespectedBeforeClipping() {
        assertEquals(0xFFC08040.toInt(), iconColor(0xC08040).toArgb())
        val converted = iconColor(0xC08040, isDisplayP3 = true)
        assertEquals(ColorSpaces.Srgb, converted.colorSpace)
        // D65 Display P3 to linear sRGB, then the sRGB transfer function. Allow half-float rounding.
        for ((shift, expected) in listOf(16 to 203, 8 to 124, 0 to 47)) {
            assertEquals(expected.toDouble(), (converted.toArgb() shr shift and 255).toDouble(), 1.0)
        }
        assertEquals(Color.Red, iconColor(0xFF0000, isDisplayP3 = true))
        assertThrows(IllegalArgumentException::class.java) { iconColor(0x1000000) }
    }

    @Test fun preservesSourceOrderAndPrimaryStopIncludingHardEdges() {
        assertEquals(-0.5, gradient.centerY, 0.0)
        val hardEdge = gradient.copy(stops = stops + stops.last().copy(colorHex = 0))
        assertEquals(0xFFFFFF, hardEdge.stops[hardEdge.primaryStopIndex!!].colorHex)
        assertThrows(IllegalArgumentException::class.java) { gradient.copy(stops = stops.reversed()) }
        assertThrows(IllegalArgumentException::class.java) { gradient.copy(primaryStopIndex = 2) }
        assertThrows(IllegalArgumentException::class.java) { gradient.copy(style = IconGradientStyle.Mesh) }
        assertThrows(IllegalArgumentException::class.java) { stops.first().copy(location = Double.NaN) }
    }

    @Test fun knownKindWithoutArtworkKeepsItsOwnNameAndPaint() {
        val source = shell("fish", "Shell - fish").copy(backgroundGradient = gradient)
        val catalog = ProgramIconCatalog(listOf(source))
        assertEquals(source, catalog["fish"])
        assertFalse(catalog["fish"]!!.isAvailable)
        val icon = catalog.resolve("fish")
        assertFalse(icon.isPlaceholder)
        assertEquals("fish", icon.label)
        assertEquals(ProgramIconShape.Placeholder("S"), icon.shape)
        assertEquals(iconColor(0x123456), icon.background)
        assertEquals(iconColor(0xC08040, true), icon.foreground)
        assertEquals(icon.foreground, icon.glyphBackground)
        assertEquals(gradient, icon.backgroundGradient)
        assertEquals(0.5, icon.glyphBackgroundOpacity, 0.0)
        assertEquals(ProgramIconShape.Placeholder("9"), shell("9tool", "...").shape)
        assertEquals(ProgramIconShape.Placeholder("I"), shell("it", "(it)").shape)
    }

    @Test fun assetOnlyDoesNotAcquireACommandOrDefinition() {
        val resource = ProgramIconShape.Drawn(android.R.drawable.ic_menu_add)
        val catalog = ProgramIconCatalog(listOf(shell()), mapOf("placeholder" to resource))
        assertEquals(setOf("terminal", "placeholder"), catalog.glyphIDs)
        assertNull(catalog["placeholder"])
        assertNull(catalog["missing"])
        val block = catalog.resolve("missing")
        assertEquals(catalog.resolve("placeholder"), block)
        assertTrue(block.isPlaceholder)
        assertEquals("Block", block.label)
        assertEquals(resource, block.shape)
        assertEquals(iconColor(0x6B7280), block.background)
        assertEquals(Color.White, block.foreground)
        assertEquals(1.0, block.cardFillOpacity, 0.0)
        assertNull(block.glyphBackground)
        assertNull(block.foregroundGradient)
        assertNull(block.backgroundGradient)
        assertEquals("Terminal", catalog.resolve("terminal").label)
        assertEquals(ProgramIconShape.Placeholder("B"), ProgramIconCatalog(emptyList()).resolve("missing").shape)
        assertThrows(IllegalArgumentException::class.java) { ProgramIconCatalog(listOf(shell(), shell())) }
        assertThrows(IllegalArgumentException::class.java) {
            ProgramIconCatalog(listOf(shell("placeholder")), mapOf("placeholder" to resource))
        }
    }

    @Test fun appearancePrecedesVeloStackOverrideAndDoesNotAlterTheSource() {
        val base = TabTileConfiguration()
        val light = base.forPlace(TabTilePlace.Sidebar, dark = false)
        val dark = base.forPlace(TabTilePlace.Caption, dark = true)
        assertEquals(10, base.maxIcons)
        assertEquals(4, light.maxIcons)
        assertEquals(4, dark.maxIcons)
        assertEquals(1.25, dark.glyphScale, 0.0)
        assertEquals(0.3, dark.cornerRadiusRatio, 0.0)
        assertEquals(IconBlendMode.SoftLight, light.highlightBlendMode)
        assertEquals(IconBlendMode.Normal, dark.highlightBlendMode)
        assertEquals(0.16, dark.outerShadowOpacity, 0.0)
        assertEquals(0.05, light.outerShadowOpacity, 0.0)
        assertEquals(0.05, base.copy(darkAppearance = null).forPlace(TabTilePlace.Wheel, true).outerShadowOpacity, 0.0)
        assertEquals(0.32, base.reorderAnimation.duration, 0.0)
        assertEquals(TabIconColorMode.Always, dark.tabIconColorMode)
        assertEquals(ShellIconTheme.Default, dark.shellIconTheme)
    }
}
