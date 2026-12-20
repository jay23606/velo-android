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
import io.github.yhzion.velo.AppAppearance
import io.github.yhzion.velo.AppColorScheme
import io.github.yhzion.velo.TerminalPalette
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
import io.github.yhzion.velo.ui.theme.rootColors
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

    @Test fun thePaneCaptionPaintsDarkTintWithoutChangingTheWorkspaceBackdrop() {
        val light = AppAppearance(AppColorScheme.Light, isDark = false)
        val dark = AppAppearance(AppColorScheme.Dark, isDark = true)
        val linen = terminalPresets.single { it.id == "linen" }
        val harbor = terminalPresets.single { it.id == "harbor" }
        val tinted = dark.rootColors(harbor, tint = true)
        val cases = listOf(
            Triple("Dark / Harbor", tinted, tinted.chrome),
            Triple("Dark / tint off", dark.rootColors(harbor, tint = false), VeloPalettes.dark.backdrop),
            Triple("Dark / Server colors", dark.rootColors(TerminalPalette.Remote, tint = true), VeloPalettes.dark.backdrop),
            Triple("Light / Linen", light.rootColors(linen, tint = true), light.rootColors(linen, tint = true).backdrop),
            Triple("Light / tint off", light.rootColors(linen, tint = false), VeloPalettes.light.backdrop),
        )
        assertEquals(Color.Black, tinted.backdrop.surface)
        assertNotEquals(tinted.backdrop.surface, tinted.chrome.surface)
        var compact by mutableStateOf(false)
        val tab = TabInfo("w", label = "build", program = "zsh", panes = 1)
        val row = sessionGroups(UiState(status = "connected", sessions = listOf(SessionInfo("s", tabs = listOf(tab)))), false, emptySet(), false, "")
            .single().rows.single()
        compose.setContent {
            VeloTheme(colors = colors) {
                Box(Modifier.width(360.dp).background(colors.backdrop.surface).testTag("caption-slot")) {
                    PaneCaption(row, connected = true, ActivityReadState(), host = "studio", modifier = captionSlot(6.dp), compact = compact)
                }
            }
        }
        for (narrow in listOf(false, true)) for ((label, palette, caption) in cases) {
            compose.runOnIdle { colors = palette; compact = narrow }
            val what = "$label, compact=$narrow"
            val image = compose.onNodeWithTag("pane-caption", useUnmergedTree = true).captureToImage().toPixelMap()
            assertEquals("$what title fill", caption.surface, image[image.width - 2, image.height / 2])
            val slot = compose.onNodeWithTag("caption-slot", useUnmergedTree = true).captureToImage().toPixelMap()
            assertEquals("$what backdrop above the title", palette.backdrop.surface, slot[slot.width / 2, 1])
            assertTrue("$what caption ink", caption.textOnRaised.toArgb() in pixels("pane-caption-title"))
            assertTrue("$what caption contrast", contrast(caption.textOnRaised, caption.surface) >= 4.5f)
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

    /**
     * #1174: the fast pinch's preview outline and a pane move's place on a card that shows its panes take their ink
     * from the root palette under the applied look, read against the look's Background: the outline and the move's
     * accent and outline reach 3:1 as marks, its label 4.5:1 on the look, and its swap glyph 4.5:1 on the accent. On
     * the built-in looks the palette's own inks already read there and come through unchanged; three more looks make
     * the floors bind. Under Server colors the host's terminal background is unknown, so both keep the Dark marks.
     */
    @Test fun theMarksOverPanesReadOnEveryLookAndKeepTheDarkMarksUnderServerColors() {
        val eclipse = terminalPresets.single { it.name == "Eclipse" }
        fun withLook(name: String, background: Int, foreground: Int) = TerminalPalette(name, eclipse.colors.toMutableList().also {
            it[TerminalRole.Background.ordinal] = background
            it[TerminalRole.Foreground.ordinal] = foreground
        })
        // Mid: Dark's outline (2.16) and accent (2.68) miss 3:1, so the outline moves in lightness at opaque.
        val mid = withLook("Mid", 0x595959, 0xE6E6E6)
        // Step: Dark's outline misses 3:1 at 70 % but reaches it opaque, so only its alpha is raised.
        val step = withLook("Step", 0x454545, 0xFFFFFF)
        // Dim (light, 5.03:1): Light's own text reads 4.17 on it, so the label is moved darker.
        val dim = withLook("Dim", 0x7C7C7C, 0x000000)
        val builtIns = terminalPresets.filter { it.colors.size == TerminalRole.entries.size }
        val looks = builtIns + listOf(mid, step, dim)
        val failures = buildList {
            for (tint in listOf(false, true)) for (look in looks) {
                val what = "${look.name} tint=$tint"
                val appearance = AppAppearance(if (look.isLight) AppColorScheme.Light else AppColorScheme.Dark, isDark = !look.isLight)
                val background = Color(look[TerminalRole.Background] or (0xFF shl 24))
                val shown = appearance.rootColors(look, tint)
                if (shown.terminalMarks == null) {
                    add("$what: no marks over the panes")
                    continue
                }
                // Read through the consumers' own entry points: the palette's previewEdge and moveMarks(keepsSurface = true).
                val edge = shown.previewEdge
                val move = moveMarks(shown, keepsSurface = true)
                val preview = contrast(edge.compositeOver(background), background)
                if (preview < 3f) add("$what: preview outline %.2f on the look".format(preview))
                for ((name, ink, least) in listOf(
                    Triple("accent", move.accent, 3f), Triple("outline", move.glassEdge, 3f), Triple("label", move.text, 4.5f),
                )) {
                    val ratio = contrast(ink, background)
                    if (ratio < least) add("$what: move $name %.2f on the look".format(ratio))
                }
                val glyph = contrast(move.onAccent, move.accent)
                if (glyph < 4.5f) add("$what: swap glyph %.2f on its accent".format(glyph))
                if (look in builtIns) {
                    if (edge != shown.paneFocus) add("$what: the outline is not the palette's paneFocus")
                    if (move.accent != shown.backdrop.accent) add("$what: the accent is not the backdrop's")
                    if (move.text != shown.backdrop.text) add("$what: the label is not the backdrop's text")
                }
            }
            // Step: the outline keeps Dark's colour and stops its alpha between 70 % and opaque.
            val stepGround = Color(step[TerminalRole.Background] or (0xFF shl 24))
            val stepped = AppAppearance(AppColorScheme.Dark, isDark = true).rootColors(step, tint = false).previewEdge
            if (stepped.alpha <= 0.70f || stepped.alpha >= 1f) add("the step look's outline alpha %.2f is not between 0.70 and 1".format(stepped.alpha))
            if (stepped.copy(alpha = 1f) != VeloPalettes.dark.paneFocus.copy(alpha = 1f)) add("the step look moved the outline's colour")
            if (contrast(stepped.compositeOver(stepGround), stepGround) < 3f) add("the step look's outline reads under 3")
            // Mid: the premises, then the outline and accent moved off Dark's.
            val midGround = Color(mid[TerminalRole.Background] or (0xFF shl 24))
            val midOutline = contrast(VeloPalettes.dark.paneFocus.compositeOver(midGround), midGround)
            if (midOutline >= 3f) add("the premise: Dark's outline reads %.2f on the mid look".format(midOutline))
            val midAccent = contrast(VeloPalettes.dark.backdrop.accent, midGround)
            if (midAccent >= 3f) add("the premise: Dark's accent reads %.2f on the mid look".format(midAccent))
            // Dim: the premise, then the label moved darker off Light's text.
            val dimGround = Color(dim[TerminalRole.Background] or (0xFF shl 24))
            val dimOriginal = contrast(VeloPalettes.light.backdrop.text, dimGround)
            if (dimOriginal >= 4.5f) add("the premise: Light's text reads %.2f on the dim look".format(dimOriginal))
            val dimColors = AppAppearance(AppColorScheme.Light, isDark = false).rootColors(dim, tint = false)
            if (moveMarks(dimColors, keepsSurface = true).text == VeloPalettes.light.backdrop.text) add("the dim look keeps Light's text")
            // Server colors: the host's terminal background is unknown, so both keep the standard Dark marks.
            for (scheme in listOf(AppColorScheme.Dark, AppColorScheme.Light)) {
                val colors = AppAppearance(scheme, isDark = scheme == AppColorScheme.Dark).rootColors(TerminalPalette.Remote, true)
                if (colors.terminalMarks != null) add("$scheme under Server colors has marks for a look")
                if (colors.previewEdge != VeloPalettes.dark.paneFocus) add("$scheme under Server colors preview is not the Dark outline")
                if (colors.moveOnTerminal !== VeloPalettes.dark.backdrop) add("$scheme under Server colors move is not the Dark backdrop")
            }
            // A light look moves the Light appearance's marks off Dark's: Dark's outline reads under 3 on Paper.
            val paper = terminalPresets.single { it.name == "Paper" }
            val light = AppAppearance(AppColorScheme.Light, isDark = false).rootColors(paper, tint = false)
            val ground = Color(paper[TerminalRole.Background] or (0xFF shl 24))
            val darkOutline = contrast(VeloPalettes.dark.paneFocus.compositeOver(ground), ground)
            if (darkOutline >= 3f) add("the premise: Dark's outline reads %.2f on Paper".format(darkOutline))
            if (light.previewEdge == VeloPalettes.dark.paneFocus) add("Light with Paper keeps Dark's outline")
            if (light.moveOnTerminal === VeloPalettes.dark.backdrop) add("Light with Paper keeps the Dark backdrop")
        }
        assertEquals(emptyList<String>(), failures)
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
