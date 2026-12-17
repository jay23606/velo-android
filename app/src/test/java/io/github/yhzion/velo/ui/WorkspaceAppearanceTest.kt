package io.github.yhzion.velo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.theme.KeyCapColors
import io.github.yhzion.velo.ui.theme.KeyLiftBoost
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloPalettes
import io.github.yhzion.velo.ui.theme.VeloTheme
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
class WorkspaceAppearanceTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private var colors by mutableStateOf(VeloPalettes.dark)
    private fun pixels(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap().buffer

    @Test fun batterySaverFollowsTheRailWhileTheDarkGaugeKeepsItsYellow() {
        compose.setContent {
            VeloTheme(colors = colors) {
                Box(Modifier.testTag("gauge").background(VeloTheme.surface.surface)) {
                    BatteryGauge(BatteryState(72, charging = false, powerSave = true), DeviceNetwork.Wifi)
                }
            }
        }
        assertTrue(0xFFFFD60A.toInt() in pixels("gauge"))
        compose.runOnIdle { colors = VeloPalettes.light }
        val light = pixels("gauge")
        assertTrue(colors.chrome.surface.toArgb() in light)
        assertTrue("saver arc on light rail", colors.chrome.warning.toArgb() in light)
    }

    @Test fun inactivePanesKeepTheDarkHairlineBesideTheChosenFocus() {
        val chosen = Color(0xFF68CC94)
        compose.setContent {
            VeloTheme(colors = colors, paneHighlight = chosen) {
                assertEquals(chosen, VeloTheme.selectedCardEdge)
                assertEquals(chosen.copy(alpha = colors.paneFocus.alpha), VeloTheme.paneFocus)
                Column(Modifier.background(colors.backdrop.surface)) {
                    for (focused in listOf(true, false)) {
                        Box(Modifier.testTag("frame-$focused").size(140.dp, 80.dp).paneFrame(focused, 12.dp))
                    }
                }
            }
        }
        val focused = pixels("frame-true")
        val inactive = pixels("frame-false")
        assertFalse(focused.contentEquals(inactive))
        compose.runOnIdle { colors = VeloPalettes.light }
        assertArrayEquals(focused, pixels("frame-true"))
        assertArrayEquals(inactive, pixels("frame-false"))
    }

    @Test fun inlineFocusStaysOnTheDarkStrip() = checkFocus(hosted = false)
    @Test fun hostedFocusStaysOnTheDarkStrip() = checkFocus(hosted = true)

    // Exercise the actual cap and, separately, the shadow fed by the hosted content's cell rectangles.
    private fun checkFocus(hosted: Boolean) {
        val sent = mutableListOf<String>()
        val cells = KeyBarCells()
        val focus = ShadowFocus()
        val state = KeyBarSurfaceState().apply {
            keys = listOf("Esc", "Backspace", "Ctrl")
            boost = KeyLiftBoost.None
            this.cells = cells
            latched = { it == "Ctrl" }
        }
        lateinit var input: InputModeManager
        compose.setContent {
            input = LocalInputModeManager.current
            CompositionLocalProvider(LocalKeyLayoutRules provides FakeKeyLayoutRules(groups = BoardKeyGroups)) {
                VeloTheme(UiSize.Medium, colors = colors) {
                    Box(Modifier.testTag("strip").width(360.dp).height(56.dp).background(colors.backdrop.surface)) {
                        if (hosted) {
                            KeyBarSurfaceContent(state)
                            KeyBarShadow(Modifier.matchParentSize(), cells, setOf("Ctrl"), emptySet(), true,
                                ::spokenKeyName, focus) { sent += it }
                        } else {
                            KeyBar(state.keys, setOf("Ctrl"), Modifier) { key, _ -> sent += key }
                        }
                    }
                }
            }
        }
        compose.runOnIdle { input.requestInputMode(InputMode.Keyboard) }
        val target = if (hosted) compose.onNodeWithTag(keyTestTag("Backspace", "surface"), true)
            else compose.onNodeWithTag(keyTestTag("Backspace"), true).onParent()
        target.performSemanticsAction(SemanticsActions.RequestFocus)
        val dark = pixels("strip")
        assertTrue(KeyCapColors.strip.toArgb() in dark)
        assertTrue(VeloPalettes.dark.chrome.focus.toArgb() in dark)
        compose.runOnIdle { colors = VeloPalettes.light; state.colors = colors }
        target.assertIsFocused()
        assertArrayEquals(dark, pixels("strip"))
        target.performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(listOf("Backspace"), sent) }
    }
}
