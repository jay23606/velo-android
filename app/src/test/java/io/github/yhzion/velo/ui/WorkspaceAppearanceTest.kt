package io.github.yhzion.velo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.math.abs
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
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
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.TerminalRole
import io.github.yhzion.velo.terminalPresets
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.TabInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.fakeConnection
import io.github.yhzion.velo.ui.theme.KeyLiftBoost
import io.github.yhzion.velo.ui.theme.SurfaceColors
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloColors
import io.github.yhzion.velo.ui.theme.VeloPalettes
import io.github.yhzion.velo.ui.theme.VeloTheme
import io.github.yhzion.velo.ui.theme.keyRing
import io.github.yhzion.velo.ui.theme.withTerminalLook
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

    @Test fun theOutlineMovesWithInputAndStaysVisibleOnLightDarkAndMatchingTerminalFills() {
        var target by mutableStateOf(1)
        var fill by mutableStateOf(Color.Black)
        compose.setContent {
            VeloTheme(colors = colors) {
                Column(Modifier.background(colors.backdrop.surface)) {
                    for (pane in 1..2) {
                        Box(Modifier.testTag("frame-$pane").size(140.dp, 80.dp).paneFrame(pane == target, 12.dp).background(fill))
                    }
                }
            }
        }
        fun contrast(a: Color, b: Color): Float {
            val x = a.luminance() + 0.05f
            val y = b.luminance() + 0.05f
            return maxOf(x, y) / minOf(x, y)
        }
        for (theme in listOf(VeloPalettes.dark, VeloPalettes.light)) {
            val backdrop = theme.backdrop.surface
            val edge = theme.paneFocus.compositeOver(backdrop)
            for (terminal in listOf(Color.Black, Color.White, edge)) {
                for (block in listOf(1, 2, 0)) {
                    compose.runOnIdle { colors = theme; fill = terminal; target = block }
                    for (pane in 1..2) {
                        val image = compose.onNodeWithTag("frame-$pane").captureToImage().toPixelMap()
                        val y = image.height / 2
                        val outer = image[1, y]
                        val inner = image[with(compose.density) { 2.5.dp.toPx().toInt() }, y]
                        if (pane == block) {
                            assertEquals(edge, outer)
                            assertEquals(backdrop, inner)
                            assertTrue(contrast(outer, inner) >= 3f)
                            assertTrue(maxOf(contrast(outer, terminal), contrast(inner, terminal)) >= 3f)
                        } else {
                            assertEquals(terminal, outer)
                            assertEquals(terminal, inner)
                        }
                        assertEquals(terminal, image[image.width / 2, y])
                    }
                }
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance() + 0.05f
        val y = b.luminance() + 0.05f
        return maxOf(x, y) / minOf(x, y)
    }

    /** #1113: the session chips over the overview are chrome's glass of the appearance, under the backdrop's ink. */
    @Test @Config(shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
    fun aSessionChipReadsOnItsGlassInBothAppearances() {
        val conn = fakeConnection(ApplicationProvider.getApplicationContext(), UiState(status = "connected"))
        try {
            lateinit var overview: OverviewState
            val remote = StripRemote("r", "mac", active = true, connected = true, icon = "", chips = listOf(
                SessionChip("s1", "work", 2, 0, current = true, attention = false),
                SessionChip("s2", "play", 1, 0, current = false, attention = false),
            ))
            val strip = StripSource(remotes = { listOf(remote) }, showElsewhere = { _, _ -> }, rename = { _, _ -> }, close = { _, _ -> })
            compose.setContent {
                overview = rememberOverviewState(conn, remember { OverviewCarry() }) {}
                VeloTheme(colors = colors) {
                    Box(Modifier.fillMaxWidth().background(colors.backdrop.surface)) { SessionStrip(strip, overview, Modifier) }
                }
            }
            compose.runOnIdle { overview.follow(1f) }
            compose.mainClock.advanceTimeBy(700)
            compose.waitForIdle()
            for (palette in listOf(VeloPalettes.dark, VeloPalettes.light)) {
                compose.runOnIdle { colors = palette }
                for ((chip, fill, ink) in listOf(
                    Triple("s1", palette.chrome.glassSelected, palette.backdrop.text),
                    Triple("s2", palette.chrome.glass, palette.backdrop.secondary),
                )) {
                    val drawn = pixels("strip-chip-$chip")
                    assertTrue("${palette.dark} $chip fill", fill.toArgb() in drawn)
                    assertTrue("${palette.dark} $chip label", ink.toArgb() in drawn)
                    assertTrue("${palette.dark} $chip label on its fill", contrast(ink, fill) >= 4.5f)
                }
            }
        } finally {
            conn.destroy()
        }
    }

    /** #1113: the caption under the panes lies on the backdrop, so its ink is the appearance's, not Dark's. */
    @Test fun thePaneCaptionReadsOnTheBackdropInBothAppearances() {
        val tab = TabInfo("w", label = "build", program = "zsh", panes = 1)
        val row = sessionGroups(UiState(status = "connected", sessions = listOf(SessionInfo("s", tabs = listOf(tab)))), false, emptySet(), false, "")
            .single().rows.single()
        compose.setContent {
            VeloTheme(colors = colors) {
                Box(Modifier.width(360.dp).background(colors.backdrop.surface)) {
                    PaneCaption(row, connected = true, ActivityReadState(), host = "studio")
                }
            }
        }
        for (palette in listOf(VeloPalettes.dark, VeloPalettes.light)) {
            compose.runOnIdle { colors = palette }
            val drawn = pixels("pane-caption-title")
            assertTrue("${palette.dark} caption ink", palette.textOnRaised.toArgb() in drawn)
            assertTrue("${palette.dark} caption on the backdrop", contrast(palette.textOnRaised, palette.backdrop.surface) >= 4.5f)
        }
    }

    /** #1153: the handle's pill and the grip's arc take their ink from the applied terminal look, so they read over a light look in Light as over a dark one in Dark. */
    @Test fun thePaneHandleAndGripReadOverALightAndADarkTerminalLook() {
        var terminal by mutableStateOf(Color.Black)
        compose.setContent {
            VeloTheme(colors = colors) {
                Column {
                    Box(Modifier.testTag("handle").size(120.dp, 60.dp).background(terminal)) { HandleMark() }
                    Box(Modifier.size(120.dp).background(terminal)) {
                        PaneGrip("Pane 1", 12.dp, PaneGripResize({}, {}, {}, { false }, { "" }, mutableIntStateOf(0)))
                    }
                }
            }
        }
        for ((appearance, name) in listOf(VeloPalettes.light to "Paper", VeloPalettes.dark to "Eclipse")) {
            val look = terminalPresets.single { it.name == name }
            val background = Color(look[TerminalRole.Background] or (0xFF shl 24))
            compose.runOnIdle { colors = appearance.withTerminalLook(look); terminal = background }
            for (tag in listOf("handle", "pane-grip")) {
                val drawn = strongest(tag, background)
                assertTrue("$tag over $name reads %.2f".format(contrast(drawn, background)), contrast(drawn, background) >= 3f)
                // The look's text at the strength the role gives it, not the opaque text.
                val ink = colors.markOnTerminal.compositeOver(background)
                assertTrue("$tag over $name draws the role", abs(drawn.red - ink.red) + abs(drawn.green - ink.green) + abs(drawn.blue - ink.blue) < 0.05f)
            }
        }
    }

    /** The pixel of [tag] furthest from [background]: the mark at its full strength, inside the softness of its edge. */
    private fun strongest(tag: String, background: Color): Color {
        fun apart(argb: Int) = Color(argb).let { abs(it.red - background.red) + abs(it.green - background.green) + abs(it.blue - background.blue) }
        return Color(pixels(tag).maxByOrNull(::apart)!!)
    }

    /** #1157: the strip is the chrome surface and the ring around the focused key reads on it, in Dark, in Light, and with an accent too faint for the strip. */
    @Test fun inlineFocusRingReadsOnTheStripOfEitherAppearance() = checkFocus(hosted = false)
    @Test fun hostedFocusRingReadsOnTheStripOfEitherAppearance() = checkFocus(hosted = true)

    /**
     * Light with Dark's accent on its chrome: the ring the bar used to force on a light strip, where it reads 2.2. The
     * strip is the group's `surface` and the ring its `accent`, so the rest of the group is Light's, unchanged.
     */
    private fun lightWithAFaintAccent(): VeloColors {
        val l = VeloPalettes.light
        val c = l.chrome
        val chrome = SurfaceColors(
            surface = c.surface, text = c.text, secondary = c.secondary, disabled = c.disabled,
            glass = c.glass, glassEdge = c.glassEdge, onGlass = c.onGlass, glassSelected = c.glassSelected,
            selected = c.selected, divider = c.divider, accent = VeloPalettes.dark.chrome.accent, onAccent = c.onAccent,
            ok = c.ok, warning = c.warning, danger = c.danger, dangerText = c.dangerText, onDanger = c.onDanger,
            selectedEdge = c.selectedEdge, raised = c.raised, textOnRaised = c.textOnRaised, actionText = c.actionText,
            placeholder = c.placeholder, focus = c.focus, fieldFocus = c.fieldFocus, sliderKnob = c.sliderKnob, sliderKnobEdge = c.sliderKnobEdge,
        )
        return VeloColors(
            dark = l.dark, backdrop = l.backdrop, sidebar = l.sidebar, chrome = chrome, overlay = l.overlay, sheet = l.sheet,
            settingsNav = l.settingsNav, overlayAnchor = l.overlayAnchor, overlayLight = l.overlayLight, overlayTint = l.overlayTint,
            scrim = l.scrim, paneFocus = l.paneFocus, search = l.search,
        )
    }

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
        val faint = lightWithAFaintAccent()
        for (palette in listOf(VeloPalettes.dark, VeloPalettes.light, faint)) {
            compose.runOnIdle { colors = palette; state.colors = palette }
            target.assertIsFocused()
            val strip = palette.chrome
            val ring = strip.keyRing()
            val what = if (palette === faint) "a faint accent" else "dark ${palette.dark}"
            val image = compose.onNodeWithTag("strip", useUnmergedTree = true).captureToImage().toPixelMap()
            // The fill between the strip's left edge and the first cap, at the middle of the strip's height: clear of the hairline, of the shadow inside its top and of every cap.
            assertEquals("$what: the strip", strip.surface, image[Math.round(3.5f * compose.density.density), image.height / 2])
            assertTrue("$what: the ring ${contrast(ring, strip.surface)} on the strip", contrast(ring, strip.surface) >= 3f)
            val key = target.captureToImage().toPixelMap().buffer
            assertTrue("$what: the ring on the key", ring.toArgb() in key)
            if (palette === faint) assertTrue("a faint accent: the ring is the accent corrected, not the accent", strip.accent.toArgb() !in key)
            target.performSemanticsAction(SemanticsActions.OnClick)
            compose.runOnIdle { assertEquals("Backspace", sent.last()) }
        }
    }
}
