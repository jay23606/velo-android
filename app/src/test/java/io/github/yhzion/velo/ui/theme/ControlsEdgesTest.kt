package io.github.yhzion.velo.ui.theme

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.fidelity.HostActivityRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The settings groups and choices beside the unchanged switch and main list row. */
@RunWith(RobolectricTestRunner::class)
// Native graphics: the edges are drawn as on a phone, and their pixels are read.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h894dp-420dpi")
class ControlsEdgesTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private val sheet = VeloPalettes.dark.sheet

    /** [content] on [surface] over [under]: what a control with no fill of its own lets show. */
    private fun show(under: Color = sheet.surface, surface: SurfaceColors = sheet, content: @Composable () -> Unit) {
        compose.setContent {
            VeloTheme(UiSize.Medium) {
                VeloSurface(surface) {
                    Column(Modifier.fillMaxSize().background(under).padding(24.dp)) { content() }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun pixels(tag: String) = node(tag).captureToImage().toPixelMap()

    @Test fun settingsHaveOneQuietSurfaceWithOnlyAnInsetDivider() {
        show(under = Color.Red) {
            GroupCard(Modifier.fillMaxWidth().testTag("group")) {
                SettingRow("Size", tag = "size") { Text("Medium") }
                GroupDivider(Modifier.testTag("divider"))
                SettingRow("Style", tag = "style") { Text("Comfortable") }
            }
        }
        val group = pixels("group")
        val w = group.width
        val h = group.height
        val fill = VeloPalettes.dark.raised
        for ((x, y) in listOf(0 to h / 2, w - 1 to h / 2, w / 2 to 0, w / 2 to h - 1, 6 to h / 4, 6 to h * 3 / 4)) {
            assertEquals("no contrasting edge at $x, $y", fill, group[x, y])
        }
        val radius = with(compose.density) { veloRadii(UiSize.Medium).group.roundToPx() }
        for ((x, y) in listOf(0 to 0, w - 1 to 0, 0 to h - 1, w - 1 to h - 1, 0 to radius / 2, radius / 2 to 0)) {
            assertEquals("outside the rounded corner at $x, $y", Color.Red, group[x, y])
        }
        assertEquals(fill, group[radius / 2, radius / 2])
        val divider = with(compose.density) { (node("divider").getBoundsInRoot().top - node("group").getBoundsInRoot().top).roundToPx() }
        assertEquals(fill, group[4, divider + 1])
        assertEquals(fill, group[w - 5, divider + 1])
        assertEquals(sheet.divider, group[w / 2, divider + 1])
    }

    @Test fun theSwitchIsStill51By31AndFilledAsItWas() {
        show {
            SwitchRow("Sound", true, {}, tag = "on")
            SwitchRow("Sound", false, {}, tag = "off")
        }
        for (tag in listOf("on", "off")) node("$tag-switch").assertWidthIsEqualTo(51.dp).assertHeightIsEqualTo(31.dp)
        val on = pixels("on-switch")
        val off = pixels("off-switch")
        // On, the track is the accent and the white knob is at its end; off, the selected glass and a grey knob at its start.
        assertEquals(sheet.accent, on[3, on.height / 2])
        assertEquals(Color.White, on[on.width - 20, on.height / 2])
        assertEquals(sheet.glassSelected, off[off.width - 3, off.height / 2])
        assertEquals(VeloPalettes.dark.textOnRaised, off[20, off.height / 2])
    }

    @Test fun aSelectedCellHasACheckAndNoPermanentOutline() {
        show {
            VeloSegmented(listOf("Off", "On"), "On", { it }, Modifier.testTag("segmented"), optionTag = { "cell-$it" }) {}
        }
        val chosen = pixels("cell-On")
        val other = pixels("cell-Off")
        val mid = chosen.height / 2
        assertEquals("the selection reaches the end without an outline", sheet.glassSelected, chosen[1, mid])
        assertEquals("the lighter glass inside the selection", sheet.glassSelected, chosen[8, mid])
        // The leading third of the selected option contains the check, before its label.
        assertTrue((0 until chosen.width / 3).any { x -> (0 until chosen.height).any { y -> chosen[x, y].red > .85f } })
        assertEquals("no ring on a cell that is not chosen", sheet.glass, other[1, other.height / 2])
        assertEquals("the track where the lighter glass is not", sheet.glass, other[8, other.height / 2])
    }

    @Test fun bothEndsFollowTheSameCircleAtEachUiSizeAndFocusDoesNotChangeThePick() {
        var size by mutableStateOf(UiSize.Small)
        var pick by mutableStateOf("Row")
        lateinit var inputMode: InputModeManager
        compose.setContent {
            inputMode = LocalInputModeManager.current
            VeloTheme(size) {
                VeloSurface(VeloTheme.colors.sheet) {
                    Column(Modifier.fillMaxSize().background(sheet.surface).padding(24.dp)) {
                        VeloSegmented(listOf("Row", "Grid"), pick, { it }, Modifier.testTag("options")) { pick = it }
                    }
                }
            }
        }
        val left = compose.onNodeWithContentDescription("Row")
        val right = compose.onNodeWithContentDescription("Grid")
        for (at in UiSize.entries) {
            compose.runOnIdle { size = at; pick = "Row" }
            left.assertIsSelected()
            val bounds = listOf(left, right).map { it.getBoundsInRoot() }
            for (side in listOf(left, right)) {
                // Change the bound value directly to sample idle pixels, clear of the tap ripple.
                compose.runOnIdle { pick = if (side === left) "Row" else "Grid" }
                side.assertIsSelected()
                assertEquals(bounds, listOf(left, right).map { it.getBoundsInRoot() })
                val image = pixels("options")
                val inset = with(compose.density) { veloSizes(at).cellInset.roundToPx() }
                val diameter = with(compose.density) { mediumAt(at, 40.dp).roundToPx() }
                val radius = diameter / 2.0
                val top = (0 until image.height).first { image[image.width / 2, it] == sheet.glass }
                val centre = top + radius
                // Sample in the middle of the gap, and safely to either side of its antialiased edges.
                for (degrees in -75..75 step 15) {
                    val angle = Math.toRadians(degrees.toDouble())
                    fun atRadius(distance: Double): Color {
                        val x = floor(radius - distance * cos(angle)).toInt()
                        val y = floor(centre + distance * sin(angle)).toInt()
                        return image[if (side === left) x else image.width - 1 - x, y]
                    }
                    val what = "$at $pick at $degrees degrees"
                    assertEquals(what, sheet.glass, atRadius(radius - inset / 2.0))
                    assertEquals(what, sheet.glassSelected, atRadius(radius - inset - 2))
                    if (degrees != 0 && radius * (1 - cos(angle)) > 2) {
                        assertEquals(what, sheet.surface, atRadius(radius + 2))
                    }
                }
            }
        }
        left.performClick().assertIsSelected()
        right.performClick().assertIsSelected()
        compose.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        left.performSemanticsAction(SemanticsActions.RequestFocus)
        left.assertIsFocused().assertIsNotSelected()
        right.assertIsSelected()
        val focused = left.captureToImage().toPixelMap()
        assertEquals(sheet.accent, focused[1, focused.height / 2])
    }

    @Test fun aSelectedListRowKeepsItsPillAndIsRingedWithTheSelectedEdge() {
        show {
            ListRow("Chosen", {}, Modifier.testTag("chosen"), selected = true)
            ListRow("Other", {}, Modifier.testTag("other"))
        }
        val chosen = pixels("chosen")
        val other = pixels("other")
        val mid = chosen.height / 2
        assertEquals("the ring around the selected row", sheet.selectedEdge, chosen[1, mid])
        assertEquals("the pill inside the ring", sheet.selected, chosen[8, mid])
        assertEquals("no ring on a row that is not selected", sheet.surface, other[1, other.height / 2])
        assertEquals(sheet.surface, other[8, other.height / 2])
    }

    /** The shown tab must read more clearly than the ordinary filter field rim (#1188). */
    @Test fun aSelectedTabRowKeepsItsPillAndIsRingedWithTheSelectedEdge() {
        show {
            TabListRow("Chosen", {}, Modifier.fillMaxWidth().testTag("chosen"), selected = true, id = "chosen", tile = {})
            TabListRow("Other", {}, Modifier.fillMaxWidth().testTag("other"), id = "other", tile = {})
        }
        val chosen = pixels("chosen")
        val other = pixels("other")
        val mid = chosen.height / 2
        assertEquals("the selected tab's rim goes deeper than a 1 dp rim at 420 dpi", sheet.selectedEdge, chosen[4, mid])
        assertEquals("the pill inside the ring", sheet.selected, chosen[8, mid])
        assertEquals("no ring on a tab row that is not shown", sheet.surface, other[1, other.height / 2])
        assertEquals(sheet.surface, other[8, other.height / 2])
    }

    /** The rail uses chrome, not the settings sheet. */
    @Test fun aSelectedGlassButtonDrawsTheSelectedEdgeRing() {
        val chrome = VeloPalettes.dark.chrome
        show(under = chrome.surface, surface = chrome) {
            GlassIconButton(Icons.Default.MoreHoriz, "Chosen", {}, Modifier.testTag("chosen"), selected = true)
            GlassIconButton(Icons.Default.MoreHoriz, "Other", {}, Modifier.testTag("other"))
        }
        val chosen = pixels("chosen")
        val other = pixels("other")
        val mid = chosen.height / 2
        assertEquals("the active button's rim goes deeper than a 1 dp rim at 420 dpi", chrome.selectedEdge, chosen[4, mid])
        assertEquals("the selected fill inside the ring", chrome.glassSelected, chosen[8, mid])
        assertTrue("no selected ring on an unselected glass button", chrome.selectedEdge != other[1, other.height / 2])
        assertEquals(chrome.glass, other[8, other.height / 2])
    }
}
