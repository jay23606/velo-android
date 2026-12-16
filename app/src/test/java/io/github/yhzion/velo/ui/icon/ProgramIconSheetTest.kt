package io.github.yhzion.velo.ui.icon

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.theme.ClassicMark
import io.github.yhzion.velo.ui.theme.ClassicPlate
import io.github.yhzion.velo.ui.theme.VeloPalettes
import io.github.yhzion.velo.ui.theme.classicIcon
import io.github.yhzion.velo.ui.theme.foreground
import io.github.yhzion.velo.ui.theme.side
import io.github.yhzion.velo.ui.theme.veloPlate
import io.github.yhzion.velo.ui.theme.TabTile
import io.github.yhzion.velo.ui.theme.ProgramLetter
import io.github.yhzion.velo.ui.theme.TileDot
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.roundToInt

/** The same Compose face that ships, including the count, the ring and Velo's four-layer cap.
 * VELO_TILE_PROBE=full also exports the unmarked plate and actual masks for the optical audit. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w880dp-h1200dp-480dpi")
class ProgramIconSheetTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private enum class View { Face, Stack, Plate, Mask, Pie }
    private data class Panel(
        val dpi: Int, val width: Int, val dark: Boolean, val mono: Boolean, val view: View,
        val sidebar: Boolean = false, val selected: Boolean = false,
    ) {
        val density get() = dpi / 160f
        val surface get() = when {
            selected -> VeloPalettes.dark.sidebar.selected
            sidebar -> VeloPalettes.dark.sidebar.surface
            dark -> Color(0xFF171717)
            else -> Color(0xFFF6F6F6)
        }
        val filename get() = "$dpi-$width-${if (dark) "dark" else "light"}-${if (mono) "mono" else "colour"}"
        val config get() = ProgramIconDefinitions.configuration.forPlace(
            if (width == 18) TabTilePlace.Caption else TabTilePlace.Sidebar, dark,
        ).copy(tabIconColorMode = if (mono) TabIconColorMode.Never else TabIconColorMode.Always, animatesTransitions = false)
    }

    private val output = File("build/icon-sheets")
    private val export = System.getenv("VELO_TILE_PROBE").orEmpty()
    private var panel by mutableStateOf(Panel(420, 18, true, true, View.Face))
    private val controls = listOf("cua", "jupyter", "browser", "neovim", "php", "git", "zig", "kimi", "nix", "terminal", "tailscale", "opencode", "omp")

    @Test fun ordinaryAndSplitTilesKeepNeutralInkAndVisibleFaces() {
        val keys = if (export.isEmpty()) controls else ProgramIconDefinitions.catalog.glyphIDs.sortedBy { (it.hashCode() * 73) }
        val icons = keys.map(::programIcon)
        val groups = icons.chunked(13)
        compose.setContent {
            val current = panel
            val width = current.width.toFloat()
            val configuration = current.config
            val background = if (current.view == View.Mask) Color.Black else current.surface
            val geometry = cardGeometry(width, configuration)
            CompositionLocalProvider(LocalDensity provides Density(current.density)) {
                VeloTheme(size = UiSize.Medium) {
                    Column(Modifier.testTag("icons").background(background)) {
                        for (group in groups) Row {
                            for (icon in group) Box(Modifier.size(48.dp, 56.dp), contentAlignment = Alignment.Center) {
                                val stack = current.view == View.Stack
                                when (current.view) {
                                    View.Plate, View.Mask -> {
                                        val placement = icon.place(configuration, width, 1f, current.density)
                                        Box(Modifier.size(width.dp), contentAlignment = Alignment.Center) {
                                            val classic = classicIcon(icon.glyphID)
                                            if (classic != null) {
                                                if (current.view == View.Mask) ClassicMark(classic, width.dp, Color.White)
                                                else ClassicPlate(classic, width.dp, icon.neutral(configuration), current.dark)
                                            } else if (current.view == View.Plate) {
                                                Box(Modifier.size(geometry.width.dp, geometry.height.dp)
                                                    .veloPlate(placement.plate, geometry.radius.dp, VeloTheme.colors.sheet.glassEdge))
                                                placement.backing?.let {
                                                    Box(Modifier.offset(y = placement.offsetY.dp).size(placement.side.dp).markBacking(it))
                                                }
                                            } else if (placement.resource != null) {
                                                val side = placement.side.dp
                                                ProgramMark(placement.copy(tint = Color.White, gradient = null, backing = null, opacity = 1f), side, Modifier.offset(y = placement.offsetY.dp).size(side))
                                            } else {
                                                ProgramLetter(checkNotNull(placement.monogram), Color.White, width.dp)
                                            }
                                        }
                                    }
                                    else -> TabTile(
                                        icon, configuration, size = width.dp, byFace = true,
                                        panes = if (stack) 5 else 1, dot = if (stack) TileDot.Unread else null,
                                        ring = current.surface, progress = if (current.view == View.Pie) 45 else null,
                                        behind = if (stack) listOf(programIcon("docker"), programIcon("zsh"), programIcon("claude")) else emptyList(),
                                        contentDescription = null,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        val densities = System.getenv("VELO_TILE_DPI").orEmpty().split(',').mapNotNull { it.toIntOrNull() }
            .ifEmpty { if (export == "full") listOf(160, 240, 320, 420, 480, 560, 640) else listOf(420) }
        if (export.isNotEmpty()) output.mkdirs()
        val views = if (export == "full") View.entries else listOf(View.Face, View.Stack)
        for (dpi in densities) for (width in listOf(18, 30)) for (dark in listOf(true, false)) for (mono in listOf(false, true)) {
            if (export.isEmpty() && !mono) continue
            if ((export == "sidebar" || export == "selected") && !dark) continue
            for (view in views) {
                val state = Panel(dpi, width, dark, mono, view)
                compose.runOnIdle { panel = state }
                compose.waitForIdle()
                val bitmap = compose.onNodeWithTag("icons").captureToImage().asAndroidBitmap()
                val w = (48 * state.density).roundToInt()
                val h = (56 * state.density).roundToInt()
                assertEquals(w * 13, bitmap.width)
                assertEquals(h * groups.size, bitmap.height)
                if (mono && view != View.Mask) checkNeutral(bitmap, state)
                if (export.isNotEmpty()) {
                    val displayed = when (export) {
                        "sidebar" -> {
                            compose.runOnIdle { panel = state.copy(sidebar = true) }
                            compose.waitForIdle()
                            compose.onNodeWithTag("icons").captureToImage().asAndroidBitmap()
                        }
                        "selected" -> {
                            compose.runOnIdle { panel = state.copy(selected = true) }
                            compose.waitForIdle()
                            compose.onNodeWithTag("icons").captureToImage().asAndroidBitmap()
                        }
                        else -> bitmap
                    }
                    File(output, "${state.filename}-$view.png").outputStream().use {
                        assertTrue(displayed.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                    if (view == View.Face) metadata(state, icons)
                }
            }
        }
    }

    private fun metadata(state: Panel, icons: List<ProgramIconInfo>) {
        val resources = RuntimeEnvironment.getApplication().resources
        File(output, "${state.filename}.tsv").printWriter().use { out ->
            for (icon in icons) {
                val classic = classicIcon(icon.glyphID)
                if (classic != null) {
                    val ink = classic.foreground(icon.glyphID, icon.neutral(state.config), state.config)
                    out.println(listOf(icon.glyphID, classic.side(state.width.toFloat()), 1.0, 0.0,
                        classic.logo?.let(resources::getResourceEntryName), classic.letter, ink.toArgb(), null).joinToString("\t"))
                    continue
                }
                val p = icon.place(state.config, state.width.toFloat(), 1f, state.density)
                out.println(listOf(icon.glyphID, p.side, p.aspect, p.offsetY, p.resource?.let(resources::getResourceEntryName),
                    p.monogram, p.tint?.toArgb(), p.plate.background.toArgb()).joinToString("\t"))
            }
        }
    }

    private fun checkNeutral(bitmap: Bitmap, state: Panel) {
        val row = IntArray(bitmap.width)
        var varied = false
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
            for ((x, pixel) in row.withIndex()) {
                val r = pixel shr 16 and 255
                val g = pixel shr 8 and 255
                val b = pixel and 255
                check(r == g && g == b) { "$state at ($x,$y) is ${pixel.toUInt().toString(16)}" }
                if (pixel != state.surface.toArgb()) varied = true
            }
        }
        assertTrue("empty: $state", varied)
    }
}
