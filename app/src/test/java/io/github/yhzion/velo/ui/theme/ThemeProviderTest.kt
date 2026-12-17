package io.github.yhzion.velo.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.AppAppearance
import io.github.yhzion.velo.AppColorScheme
import io.github.yhzion.velo.LocalAppAppearance
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.icon.TabTilePlace
import io.github.yhzion.velo.ui.icon.programIcon
import io.github.yhzion.velo.ui.icon.tileConfiguration
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h894dp-420dpi")
class ThemeProviderTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    @Composable
    private fun checkSurface(palette: VeloColors, surface: SurfaceColors) {
        assertSame(palette, VeloTheme.colors)
        assertSame(surface, VeloTheme.surface)
        assertEquals(surface.text, LocalContentColor.current)
        val material = MaterialTheme.colorScheme
        assertEquals(surface.surface, material.surface)
        assertEquals(surface.text, material.onSurface)
        assertEquals(surface.accent, material.primary)
        assertEquals(surface.glassSelected, material.primaryContainer)
        assertEquals(surface.onGlass, material.onPrimaryContainer)
        assertEquals(surface.danger, material.error)
        assertEquals(palette.scrim.copy(alpha = 1f), material.scrim)
        val selection = LocalTextSelectionColors.current
        assertEquals(surface.accent, selection.handleColor)
        assertEquals(surface.accent.copy(alpha = 0.4f), selection.backgroundColor)
    }

    private fun contains(tag: String, color: Color) {
        val pixels = compose.onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap()
        assertTrue("$tag missing $color", (0 until pixels.height).any { y ->
            (0 until pixels.width).any { x -> pixels[x, y] == color }
        })
    }

    @Test fun theStartCardAndBrandKeepTheirDarkBackingAndInk() {
        val light = VeloPalettes.light
        compose.setContent {
            VeloTheme(colors = light) {
                VeloSurface(light.sidebar) {
                    Column(Modifier.background(VeloTheme.surface.surface)) {
                        AppMark(Modifier.testTag("mark").size(136.dp, 96.dp))
                        RaisedCard(Modifier.testTag("card")) { }
                    }
                }
            }
        }
        contains("card", light.sidebar.raised)
        contains("mark", VeloPalettes.dark.chrome.accent)
    }

    @Test fun switchingTheAppKeepsTheDarkSidebarTileArtwork() {
        var colors by mutableStateOf(VeloPalettes.dark)
        compose.setContent {
            VeloTheme(colors = colors) {
                VeloSurface(colors.sidebar) {
                    Column(Modifier.testTag("icons").background(VeloTheme.surface.surface)) {
                        val config = tileConfiguration(TabTilePlace.Sidebar)
                        for (id in listOf("terminal", "github", "bash")) TabTile(programIcon(id), config)
                    }
                }
            }
        }
        fun pixels() = compose.onNodeWithTag("icons").captureToImage().toPixelMap().buffer
        val before = pixels()
        compose.runOnIdle { colors = VeloPalettes.light }
        assertArrayEquals(before, pixels())
    }

    @Test fun lightStatesUseReadableLabelsAndAnOutlinedSliderKnob() {
        val sheet = VeloPalettes.light.sheet
        compose.setContent {
            VeloTheme(colors = VeloPalettes.light) {
                VeloSurface(sheet) {
                    Column(Modifier.background(sheet.raised)) {
                        for (status in Status.entries) StateChip("Connected", status, Modifier.testTag(status.name))
                        VeloSlider(0f, {}, Modifier.width(200.dp).testTag("slider"))
                    }
                }
            }
        }
        for (status in Status.entries) contains(status.name, sheet.text)
        contains("slider", sheet.sliderKnobEdge)
    }

    @Test fun autoChangesOnlyItsOwnRootAndKeepsSizeAndCustomEdges() {
        var night by mutableStateOf(true)
        val custom = Color(0xFF2EA869)
        val dark = VeloPalettes.dark
        var applied: VeloColors? = null
        compose.setContent {
            CompositionLocalProvider(LocalAppAppearance provides AppAppearance(AppColorScheme.Auto, night)) {
                VeloTheme(UiSize.Small, paneHighlight = custom) {
                    val expected = if (night) dark else VeloPalettes.light
                    checkSurface(expected, expected.chrome)
                    assertEquals(UiSize.Small, VeloTheme.uiSize)
                    assertEquals(custom.copy(alpha = dark.paneFocus.alpha), VeloTheme.paneFocus)
                    assertEquals(custom, VeloTheme.selectedCardEdge)
                    for (group in listOf(expected.sheet, expected.settingsNav, expected.overlay, expected.sidebar, expected.backdrop)) {
                        VeloSurface(group) { checkSurface(expected, group) }
                    }
                    checkSurface(expected, expected.chrome)
                    val current = VeloTheme.colors
                    SideEffect { applied = current }
                }
            }
            VeloTheme {
                assertEquals(UiSize.Large, VeloTheme.uiSize)
                assertEquals(dark.paneFocus, VeloTheme.paneFocus)
                assertEquals(dark.backdrop.accent, VeloTheme.selectedCardEdge)
                checkSurface(dark, dark.chrome)
            }
        }
        compose.runOnIdle { assertSame(dark, applied); night = false }
        compose.runOnIdle { assertSame(VeloPalettes.light, applied); night = true }
        compose.runOnIdle { assertSame(dark, applied) }
    }
}
