package io.github.yhzion.velo.ui.icon

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.theme.TabTile
import io.github.yhzion.velo.ui.theme.TileDot
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloTheme
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** At the same 4× backing scale as the macOS replay. Do not apply the shape map's optical
 * corrections to this comparison. ProgramIconSheetTest measures the actual fitted artwork. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w880dp-h1200dp-480dpi")
class ProgramCardPaintTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private data class Panel(val width: Int, val dark: Boolean, val keys: List<String>, val mono: Boolean = false) {
        val surface get() = if (dark) Color(0xFF171717) else Color(0xFFF6F6F6)
        val config get() = ProgramIconDefinitions.configuration.forPlace(
            if (width == 18) TabTilePlace.Caption else TabTilePlace.Sidebar, dark,
        ).copy(tabIconColorMode = if (mono) TabIconColorMode.Never else TabIconColorMode.Always)
    }

    // sRGB samples from glyph-free Apple replays. Order: 18 dark, 18 light, 30 dark, 30 light.
    private val centers = mapOf(
        "claude" to listOf(0xE66A40, 0xE76E45, 0xE66A40, 0xE76E45),
        "codex" to listOf(0xF8F8F8, 0xF8F8F8, 0xF8F8F8, 0xF8F8F8),
        "omp" to listOf(0xC444FA, 0xC649FB, 0xC545FA, 0xC648FA),
        "terminal" to listOf(0x2E3034, 0x333539, 0x2E3034, 0x333539),
        "docker" to listOf(0x6075FF, 0x6378FF, 0x6075FF, 0x6378FF),
        "rex" to listOf(0xFA609E, 0xFC6399, 0xFC6098, 0xFD6494),
        "crush" to listOf(0x7355FE, 0x7759FE, 0x7554FE, 0x7858FE),
        "gemini" to listOf(0xF9F9F9, 0xF9F9F9, 0xF9F9F9, 0xF9F9F9),
        "moon" to listOf(0x062C4C, 0x0C3150, 0x062C4C, 0x0C3150),
        "podman" to listOf(0xD0BEDE, 0xD1C0DE, 0xD0BEDE, 0xD1C0DE),
        "pack" to listOf(0x713E9A, 0x75439C, 0x703F9A, 0x74439C),
        "minimal" to listOf(0xF8E7E0, 0xF8E8DF, 0xF8E7DF, 0xF8E8DF),
        "homey" to listOf(0xB5DF3A, 0xB7DF3F, 0xB7DF37, 0xB9DF3C),
        "charm" to listOf(0x7454FE, 0x7858FE, 0x7554FE, 0x7858FE),
        "julia" to listOf(0xA95AB2, 0xAC5EB4, 0xA95AB1, 0xAA5EB3),
        "placeholder" to listOf(0x6D7482, 0x717885, 0x6D7482, 0x717885),
        "mono" to listOf(0x3A3A3A, 0xD0D0D0, 0x3A3A3A, 0xD1D1D1),
    )
    private val controls = centers.keys.toList() - "mono"
    private var state by mutableStateOf(Panel(30, true, controls))

    @Test fun settledCardPaint() {
        val export = System.getenv("VELO_CARD_CAPTURE") == "full"
        val output = File("build/icon-paint")
        if (export) output.mkdirs()
        val keys = if (export) ProgramIconDefinitions.catalog.glyphIDs.sorted() else controls
        compose.setContent {
            val panel = state
            val config = panel.config
            // Apple replay reference samples use the 1.30:1 horizontal card geometry.
            val s = (panel.width - 2f) / 1.30f
            val cardW = panel.width.toFloat()
            val cardH = s + 2f
            val radius = (cardH * config.cornerRadiusRatio).toInt().toFloat()
            CompositionLocalProvider(LocalDensity provides Density(4f)) {
                Column(Modifier.testTag("cards").background(panel.surface)) {
                    for (group in panel.keys.chunked(9)) Row {
                        for (key in group) Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                            val base = programIcon(key).plate(config, fit = null)
                            Box(Modifier.size(cardW.dp, cardH.dp)
                                .tileCard(base, radius.dp, config))
                        }
                    }
                }
            }
        }
        for (width in listOf(18, 30)) for (dark in listOf(true, false)) {
            val theme = if (dark) "dark" else "light"
            for (panel in keys.chunked(90).map { Panel(width, dark, it) } + Panel(width, dark, listOf("terminal"), true)) {
                compose.runOnIdle { state = panel }
                compose.waitForIdle()
                val image = compose.onNodeWithTag("cards").captureToImage().asAndroidBitmap()
                for ((i, key) in panel.keys.withIndex()) {
                    val name = "${if (panel.mono) "mono" else key}-$width-$theme"
                    val x = i % 9 * 256
                    val y = i / 9 * 256
                    val center = image.getPixel(x + 128, y + 128)
                    assertEquals(name, 255, center ushr 24)
                    centers[if (panel.mono) "mono" else key]?.let { colors ->
                        val index = (if (width == 18) 0 else 2) + (if (dark) 0 else 1)
                        val mesh = programIcon(key).backgroundGradient?.style == IconGradientStyle.Mesh
                        for (shift in listOf(16, 8, 0)) {
                            val delta = abs((center shr shift and 255) - (colors[index] shr shift and 255))
                            assertTrue("$name at $shift deviated by $delta", delta <= if (mesh) 16 else 8)
                        }
                    }
                    if (panel.mono) {
                        assertEquals(name, center shr 16 and 255, center and 255)
                        assertEquals(name, center shr 8 and 255, center and 255)
                    }
                    if (export) {
                        val sample = android.graphics.Bitmap.createBitmap(image, x, y, 256, 256)
                        File(output, "$name.png").outputStream().use {
                            check(sample.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                        }
                    }
                }
            }
        }
    }

    @Test fun theSplitFacesAndBackLayersUseTheMeasuredSlotsAtBothSizes() {
        val faces = listOf("claude", "btop")
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(4f)) {
                VeloTheme(size = UiSize.Medium) {
                    Column {
                        for (id in faces) {
                            Row {
                                for (width in listOf(18, 30)) for (dark in listOf(true, false)) {
                                    val config = Panel(width, dark, controls).config
                                    val key = "stack-$id-$width-$dark"
                                    Box(Modifier.size(64.dp).testTag("box-$key"), contentAlignment = Alignment.Center) {
                                        TabTile(programIcon(id), config, size = width.dp, panes = 5,
                                            behind = listOf("codex", "terminal", "docker").map(::programIcon),
                                            dot = TileDot.Unread, byFace = true, tag = key)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        for (id in faces) for (width in listOf(18, 30)) for (dark in listOf(true, false)) {
            val key = "stack-$id-$width-$dark"
            val origin = bounds("box-$key").center
            val geometry = cardGeometry(width.toFloat(), Panel(width, dark, controls).config)
            val step = if (width == 18) 2.5f else 3.45f
            assertEquals(width.toFloat(), geometry.height, 0.0001f)
            val height = width.toFloat()
            if (id == "claude") {
                val side = if (width == 18) 11f else 18f
                assertEquals(side * 4, bounds("$key-logo").width, 1f)
                assertEquals(side * 4, bounds("$key-logo").height, 1f)
            }
            assertEquals(if (width == 18) 5f else 8f, geometry.radius)
            assertEquals(if (width == 18) 11.25f else 18.75f, geometry.slot)
            for (part in listOf("face", "logo")) {
                val center = bounds("$key-$part").center
                assertEquals("$key $part x", origin.x, center.x, 1f)
                assertEquals("$key $part y", origin.y, center.y, 1f)
            }
            for (layer in 1..3) {
                val box = bounds("$key-layer-${layer + 1}")
                val factor = 1 - layer * 0.12f
                assertEquals(origin.x, box.center.x, 1f)
                assertEquals(origin.y - 4 * (height / 2 + layer * step), box.top, 1f)
                assertEquals(width * 4 * factor, box.width, 1f)
                assertEquals(height * 4 * factor, box.height, 1f)
            }
        }
    }

    @Test fun partialCardAlphaCompositesOnceAndTheBackingFillsItsOwnMask() {
        val config = Panel(30, true, controls).config
        val base = programIcon("claude").plate(config, fit = null)
        val backing = MarkBacking(Color(0xFF1639D1), round = true)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(4f)) {
                Row(Modifier.testTag("samples").background(Color.Black)) {
                    for (opacity in listOf(1f, 0.5f, 0f)) {
                        Box(Modifier.size(32.dp).tileCard(base.copy(fillOpacity = opacity), 7.dp, config))
                    }
                    Box(Modifier.size(32.dp).markBacking(backing))
                }
            }
        }
        val image = compose.onNodeWithTag("samples").captureToImage().asAndroidBitmap()
        val full = image.getPixel(64, 64)
        val half = image.getPixel(192, 64)
        assertEquals(0xFF000000.toInt(), image.getPixel(320, 64))
        val blue = image.getPixel(448, 64)
        for (bit in listOf(0, 8, 16)) {
            fun value(x: Int) = x shr bit and 255
            assertTrue(abs(value(half) - value(full) / 2) <= 1)
            assertTrue(abs(value(blue) - value(0x1639D1)) <= 1)
        }
        assertEquals(0xFF000000.toInt(), image.getPixel(387, 3))
    }

    @Test fun isolatedBlendModesApplyToTheCardAndSupportBothStrokeUnits() {
        // Put the strongest white stop (24%) in the centre. Every sample is opaque.
        val base = IconPlate(Color(0xFF4080C0), Color.White, null, false)
        val config = TabTileConfiguration(gradientStyle = TileGradientStyle.Linear,
            gradientOffsetY = 0.5, gradientSizeY = 1.0, borderSize = 0.0, innerShadowSize = 0.0,
            highlightOpacity = 0.0, innerStrokeOpacity = 1.0, innerStrokeColorHex = 0x00FF00)
        val expected = mapOf(
            IconBlendMode.Normal to listOf(110, 158, 207),
            IconBlendMode.SoftLight to listOf(79, 141, 199),
            IconBlendMode.Overlay to listOf(79, 158, 207),
            IconBlendMode.PlusLighter to listOf(125, 189, 253),
        )
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(4f)) {
                Row(Modifier.testTag("blends").background(Color.Red)) {
                    for (mode in expected.keys) for (unit in TileBorderWidthMode.entries) {
                        val width = if (unit == TileBorderWidthMode.Absolute) 1.0 else 1.0 / 24
                        val style = config.copy(gradientBlendMode = mode, innerBorderWidthMode = unit, innerBorderWidth = width)
                        Box(Modifier.size(24.dp).tileCard(base, 6.dp, style))
                    }
                }
            }
        }
        val image = compose.onNodeWithTag("blends").captureToImage().asAndroidBitmap()
        for ((i, mode) in expected.keys.withIndex()) for (j in 0..1) {
            val left = (i * 2 + j) * 96
            val rgb = image.getPixel(left + 48, 48)
            for ((channel, shift) in listOf(16, 8, 0).withIndex()) {
                val delta = abs((rgb shr shift and 255) - expected.getValue(mode)[channel])
                assertTrue("$mode $channel delta $delta", delta <= 2)
            }
            assertEquals(0xFF00FF00.toInt(), image.getPixel(left + 1, 48))
            assertTrue(0xFF00FF00.toInt() != image.getPixel(left + 5, 48))
        }
    }
}
