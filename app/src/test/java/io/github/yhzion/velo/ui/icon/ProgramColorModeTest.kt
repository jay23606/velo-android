package io.github.yhzion.velo.ui.icon

import android.graphics.Bitmap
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.PaneProgram
import io.github.yhzion.velo.ui.PanePrograms
import io.github.yhzion.velo.ui.TabActivity
import io.github.yhzion.velo.ui.TabIndicator
import io.github.yhzion.velo.ui.TabRow
import io.github.yhzion.velo.ui.tabTile
import io.github.yhzion.velo.ui.theme.TileDot
import io.github.yhzion.velo.ui.theme.TabTile
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloPalettes
import io.github.yhzion.velo.ui.theme.VeloSurface
import io.github.yhzion.velo.ui.theme.VeloTheme
import kotlin.math.roundToInt
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w720dp-h900dp-420dpi")
class ProgramColorModeTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)
    private val active = TabRow("s", "t", "Split", "", "browser", "browser", 2, false, "idle", "",
        shown = true, glyph = "browser", block = "a", programs = PanePrograms(listOf(PaneProgram("b", "crush", "crush"))))

    private fun save(image: Bitmap, name: String) {
        if (System.getenv("VELO_TILE_PROBE") != "full") return
        val dir = File("build/icon-modes").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    // Every neutral pixel must have equal channels, even on a ring or an antialiased edge.
    private fun Bitmap.colored(column: Int, row: Int): Boolean {
        for (y in row * 192 until (row + 1) * 192) for (x in column * 192 until (column + 1) * 192) {
            val p = getPixel(x, y)
            if ((p shr 16 and 255) != (p and 255) || (p shr 8 and 255) != (p and 255)) return true
        }
        return false
    }

    @Test fun anUnreadSiblingCanComeForwardWithoutTakingTheFocusedPanesColor() {
        val face = TabActivity("browser", null, null, null, block = "a")
        val waiting = TabActivity("browser", TabIndicator.Waiting, TabIndicator.Waiting, null, block = "b")
        val cases = listOf(tabTile(active, face), tabTile(active, waiting), tabTile(active, waiting, shown = false))
        var mode by mutableStateOf(TabIconColorMode.Always)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(4f), LocalTabIconColorMode provides mode) {
                VeloTheme(UiSize.Medium) {
                    val style = tileConfiguration(TabTilePlace.Sidebar)
                    Column(Modifier.testTag("states").background(Color(0xFF171717))) {
                        for (tile in cases) Row {
                            val rear = tile.behind.single()
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                TabTile(tile.icon, style, panes = 2, behind = tile.behind)
                            }
                            for (icon in listOf(tile.icon, rear)) {
                                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { TabTile(icon, style) }
                            }
                        }
                    }
                }
            }
        }
        for (next in TabIconColorMode.entries) {
            compose.runOnIdle { mode = next }
            val image = compose.onNodeWithTag("states").captureToImage().asAndroidBitmap()
            save(image, next.saved)
            val expected = when (next) {
                TabIconColorMode.Always -> listOf("111", "111", "111")
                TabIconColorMode.ActivePanes -> listOf("110", "101", "000")
                TabIconColorMode.ActiveTabs -> listOf("111", "111", "000")
                TabIconColorMode.Never -> listOf("000", "000", "000")
            }
            for ((row, mask) in expected.withIndex()) for (column in 0..2) {
                assertEquals("$next row $row tile $column", mask[column] == '1', image.colored(column, row))
            }
        }
    }

    @Test fun themesRespectTheWholeShellGroupAndThePermittedArtworkEditions() {
        val flexible = setOf("terminal", "top", "log", "sleep", "caffeinate", "shell-manual", "shell-container", "shell-curl", "nushell")
        val fixed = setOf("bash", "fish", "zsh")
        assertEquals(flexible + fixed, ProgramIconDefinitions.catalog.glyphIDs.filter(::isShell).toSet())
        for (palette in listOf(VeloPalettes.dark, VeloPalettes.light)) for (style in ShellIconTheme.entries) {
            val original = TabTileConfiguration(darkSurface = palette.dark, shellColors = palette.chrome)
            val config = original.copy(shellIconTheme = style)
            val mono = config.copy(tabIconColorMode = TabIconColorMode.Never)
            fun mark(key: String, c: TabTileConfiguration) = programIcon(key).place(c, 30f, 1f, 4f)
            for (key in flexible + fixed) {
                val base = mark(key, original)
                val current = mark(key, config)
                val plain = mark(key, mono)
                assertTrue(plain.plate.monochrome)
                assertNull(plain.plate.rim)
                assertNull(plain.gradient)
                assertEquals(mark(key, original.copy(tabIconColorMode = TabIconColorMode.Never)), plain)
                if (style == ShellIconTheme.Default) continue
                val ink = if (style == ShellIconTheme.Accent) palette.chrome.accent else palette.chrome.text
                if (key in flexible) {
                    assertEquals(palette.chrome.surface, current.plate.background)
                    assertEquals(ink, current.tint)
                    val a = ink.luminance()
                    val b = current.plate.background.luminance()
                    assertTrue("$key $style", (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f) >= 3f)
                    assertNull(current.plate.paint)
                } else {
                    assertEquals(base, current.copy(plate = current.plate.copy(rim = null)))
                    assertEquals(ink, current.plate.rim)
                }
            }
            assertEquals(mark("browser", original), mark("browser", config))
            for (key in listOf("neovim", "php")) {
                val neutral = mark(key, mono)
                assertNotNull(neutral.resource)
                val tint = checkNotNull(neutral.tint)
                assertEquals(tint.red, tint.green)
                assertEquals(tint.red, tint.blue)
                val contrast = (maxOf(tint.luminance(), neutral.plate.background.luminance()) + 0.05f) /
                    (minOf(tint.luminance(), neutral.plate.background.luminance()) + 0.05f)
                assertTrue("$key neutral contrast $contrast", contrast >= 4.5f)
            }
            assertNull(mark("kimi", mono).resource)
            assertEquals("K", mark("kimi", mono).monogram)
        }
    }

    @Test fun allShellSettingsRenderOnLightAndDarkSurfacesAndNeverOverridesThem() {
        val ids = listOf("terminal", "top", "sleep", "log", "caffeinate", "shell-container", "shell-curl",
            "shell-manual", "zsh", "bash", "fish", "nushell")
        var theme by mutableStateOf(ShellIconTheme.Default)
        var dark by mutableStateOf(true)
        var mode by mutableStateOf(TabIconColorMode.Always)
        compose.setContent {
            val surface = if (dark) VeloPalettes.dark.chrome else VeloPalettes.light.chrome
            CompositionLocalProvider(LocalDensity provides Density(4f), LocalShellIconTheme provides theme,
                LocalTabIconColorMode provides mode) {
                VeloTheme(UiSize.Medium) {
                    VeloSurface(surface) {
                        val config = tileConfiguration(TabTilePlace.Sidebar)
                        val background = if (dark) Color(0xFF171717) else Color(0xFFF6F6F6)
                        Column(Modifier.testTag("shells").background(background)) {
                            for (row in ids.chunked(4)) Row {
                                for (id in row) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                    TabTile(programIcon(id), config)
                                }
                            }
                        }
                    }
                }
            }
        }
        for (night in listOf(true, false)) {
            var baseline: Bitmap? = null
            var neutral: Bitmap? = null
            for (shell in ShellIconTheme.entries) for (color in listOf(TabIconColorMode.Always, TabIconColorMode.Never)) {
                compose.runOnIdle { dark = night; theme = shell; mode = color }
                val bitmap = compose.onNodeWithTag("shells").captureToImage().asAndroidBitmap()
                val label = "shell-${if (night) "dark" else "light"}-${shell.saved}-${color.saved}"
                save(bitmap, label)
                if (color == TabIconColorMode.Never) {
                    for (i in ids.indices) assertFalse("$label ${ids[i]}", bitmap.colored(i % 4, i / 4))
                    neutral?.let { assertTrue(label, it.sameAs(bitmap)) }
                    neutral = bitmap
                } else {
                    baseline?.let { assertFalse(label, it.sameAs(bitmap)) }
                    baseline = bitmap
                }
            }
        }
    }
    @Test fun aNeutralBadgeStaysVisibleOnLightAndDarkSurfaces() {
        var dark by mutableStateOf(true)
        compose.setContent {
            val surface = if (dark) VeloPalettes.dark.chrome else VeloPalettes.light.chrome
            CompositionLocalProvider(LocalDensity provides Density(4f), LocalTabIconColorMode provides TabIconColorMode.Never,
                LocalShellIconTheme provides ShellIconTheme.Default) {
                VeloTheme(UiSize.Medium) {
                    VeloSurface(surface) {
                        val config = tileConfiguration(TabTilePlace.Sidebar)
                        val background = if (dark) Color(0xFF171717) else Color(0xFFF6F6F6)
                        Box(Modifier.size(48.dp).background(background).testTag("badge-tile"), contentAlignment = Alignment.Center) {
                            TabTile(programIcon("browser"), config, dot = TileDot.Unread, tag = "neutral")
                        }
                    }
                }
            }
        }
        for (night in listOf(true, false)) {
            compose.runOnIdle { dark = night }
            val tileBounds = compose.onNodeWithTag("badge-tile").fetchSemanticsNode().boundsInRoot
            val badgeBounds = compose.onNodeWithTag("neutral-badge").fetchSemanticsNode().boundsInRoot
            val bitmap = compose.onNodeWithTag("badge-tile").captureToImage().asAndroidBitmap()
            val left = (badgeBounds.left - tileBounds.left).roundToInt()
            val top = (badgeBounds.top - tileBounds.top).roundToInt()
            val width = badgeBounds.width.roundToInt()
            val height = badgeBounds.height.roundToInt()
            val dot = bitmap.getPixel(left + width / 2, top + height / 2)
            val ringWidth = width * 0.19f
            val ring = bitmap.getPixel((left - ringWidth / 2f).roundToInt(), top + height / 2)
            val contrast = (maxOf(Color(dot).luminance(), Color(ring).luminance()) + 0.05f) /
                (minOf(Color(dot).luminance(), Color(ring).luminance()) + 0.05f)
            assertTrue("neutral badge contrast $contrast on ${if (night) "dark" else "light"}", contrast >= 3f)
        }
    }
}
