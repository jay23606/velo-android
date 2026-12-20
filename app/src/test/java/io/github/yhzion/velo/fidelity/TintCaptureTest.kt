package io.github.yhzion.velo.fidelity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.yhzion.velo.AppAppearance
import io.github.yhzion.velo.AppColorScheme
import io.github.yhzion.velo.DarkAppearance
import io.github.yhzion.velo.LocalAppAppearance
import io.github.yhzion.velo.PaletteSlot
import io.github.yhzion.velo.TerminalPalette
import io.github.yhzion.velo.VeloApplication
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.core.WindowInfo
import io.github.yhzion.velo.terminalPresets
import io.github.yhzion.velo.ui.FakeRemoteIconRules
import io.github.yhzion.velo.ui.FakeReorderRules
import io.github.yhzion.velo.ui.FakeTypingFeelRules
import io.github.yhzion.velo.ui.LocalKeyLayoutRules
import io.github.yhzion.velo.ui.LocalReorderRules
import io.github.yhzion.velo.ui.LocalRemoteIconRules
import io.github.yhzion.velo.ui.LocalTypingFeelRules
import io.github.yhzion.velo.ui.PaneCaption
import io.github.yhzion.velo.ui.RailPage
import io.github.yhzion.velo.ui.SettingsCategory
import io.github.yhzion.velo.ui.SettingsPanel
import io.github.yhzion.velo.ui.SettingsRoute
import io.github.yhzion.velo.ui.SidebarPlace
import io.github.yhzion.velo.ui.TintCaption
import io.github.yhzion.velo.ui.TintServerColorsNote
import io.github.yhzion.velo.ui.drawn
import io.github.yhzion.velo.ui.tabOf
import io.github.yhzion.velo.ui.theme.OverlayLayer
import io.github.yhzion.velo.ui.theme.OverlayLayerBox
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloColors
import io.github.yhzion.velo.ui.theme.VeloPalettes
import io.github.yhzion.velo.ui.theme.VeloTheme
import io.github.yhzion.velo.ui.theme.rootColors
import io.github.yhzion.velo.ui.theme.veloSizes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Tint with theme (#1115) in both appearances: the workspace with the sidebar open beside two panes, and Settings ›
 * Interface, whose row switches it. The backdrop and the sidebar are read where only they paint, as the app's root
 * palette has them and, the switch off, as the standard palettes do. Assertions run always, at every device; only the
 * PNG write is gated by -Pvelo.fidelity.out=<dir>, as [TerminalPaletteCaptureTest]'s is.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = VeloApplication::class, shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class TintCaptureTest(private val device: String, private val width: Int, private val height: Int) {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private lateinit var fake: FakeSettingsHost

    /** The screen composed. One composition stays while the appearance, the look and the switch change under it. */
    private enum class Page { Workspace, Interface }

    /**
     * The app's root under [appearance], as MainActivity makes it: the palette of the look in the appearance's slot with
     * the tint as the switch says, and the appearance itself for the page that asks which slot is in use.
     */
    @Composable
    private fun AppRoot(appearance: AppAppearance, content: @Composable () -> Unit) {
        val settings = fake.settings
        val look = settings.terminalPalettes.activeFor(appearance)
        val tint = settings.tintWithTheme
        val colors = remember(appearance, look, tint) { appearance.rootColors(settings) }
        CompositionLocalProvider(LocalAppAppearance provides appearance) {
            VeloTheme(UiSize.Medium, colors = colors) { content() }
        }
    }

    /** The docked board's screen, as WorkspaceScenes.kt draws it at every size: the sidebar open beside two panes. */
    @Composable
    private fun TintedWorkspace(appearance: AppAppearance) = SceneLayer {
        AppRoot(appearance) {
            val basis = rememberSceneBasis(sidebar = SidebarPlace.Beside, twoPanes = true)
            val panes = remember(basis) { withPanes(basis.state, basis.count) }
            val conn = rememberFakeConnection(panes)
            WorkspaceFrame(
                basis, SidebarPlace.Beside, panes, conn, down = false, paneMenu = false, overviewOpen = false,
                page = RailPage(1, 4), railOnLeft = RightRail.onLeft,
                paneArea = { ScenePanes(basis.shape, basis.threePanes, docked = true, inks = terminalInks(fake.settings.terminalPalettes.activeFor(appearance))) },
                caption = { modifier ->
                    PaneCaption(tabOf(basis.state, Agents, basis.shown), connected = true, basis.readState,
                        host = basis.state.server, modifier = modifier)
                },
                strip = { Spacer(Modifier.weight(1f)) },
            )
        }
    }

    /**
     * Settings › Interface under the app's root. [SettingsShellFrame] keeps the standard palette, under which the
     * navigation column never takes the look's colors; the app composes its settings under the root's.
     */
    @Composable
    private fun TintedInterface(appearance: AppAppearance) {
        val route = SettingsRoute(SettingsCategory.Workspace)
        AppRoot(appearance) {
            CompositionLocalProvider(
                LocalRemoteIconRules provides FakeRemoteIconRules.Plain, LocalTypingFeelRules provides FakeTypingFeelRules(),
                LocalKeyLayoutRules provides fake.keyLayoutRules, LocalReorderRules provides FakeReorderRules(),
            ) {
                OverlayLayerBox(remember { OverlayLayer() }, Modifier.fillMaxSize().background(Color.Black)) {
                    SettingsPanel(fake, onClose = {}, start = route)
                }
            }
        }
    }

    /** The shown tab as the core publishes it, its first pane focused (WorkspaceScenes.kt keeps its own private). */
    private fun withPanes(state: UiState, count: Int): UiState {
        val shown = checkNotNull(state.window)
        val blocks = blocksOf(shown, count)
        val row = tabOf(state, Agents, shown)
        val window = WindowInfo(shown, label = row?.name.orEmpty(), layout = layoutOf(blocks), glyph = row?.glyph)
        return state.copy(windows = listOf(window), focused = blocks.first())
    }

    /** The pixels of the node tagged [tag] as the screen shows it: its capture starts where its shown bounds do, clipped as they are. */
    private fun pixels(tag: String): PixelMap = compose.drawn(tag).captureToImage().toPixelMap()

    /**
     * The backdrop where only it paints: the middle of the band the frame leaves above the row and the rail
     * ([WorkspaceFrame] pads by the gap). The centre of the workspace is the sidebar's or a pane's at every size.
     */
    private fun backdropPixel(): Int {
        val band = with(compose.density) { veloSizes(UiSize.Medium).gap.roundToPx() }
        return pixels("screen-workspace").let { it[it.width / 2, band / 2].toArgb() }
    }

    /** The sidebar's fill where only it paints: the middle of its toolbar's own 6dp padding, under the buttons. */
    private fun sidebarPixel(): Int {
        val under = with(compose.density) { 3.dp.roundToPx() }
        return pixels("sidebar-toolbar").let { it[it.width / 2, it.height - 1 - under].toArgb() }
    }

    /** The backdrop and the sidebar as [colors] has them, once compose is idle. */
    private fun assertSurfaces(colors: VeloColors, what: String) {
        compose.waitForIdle()
        assertEquals("$what: the backdrop on $device", colors.backdrop.surface.toArgb(), backdropPixel())
        assertEquals("$what: the sidebar on $device", colors.sidebar.surface.toArgb(), sidebarPixel())
    }

    /** The Tint with theme row on Interface, in view and said as [caption]; disabled and showing off while Server colors applies (#1188). */
    private fun assertInterface(caption: String, enabled: Boolean = true) {
        val row = compose.drawn("appearance-tint-with-theme-row").performScrollTo().assertIsDisplayed()
        if (enabled) row.assertIsOn().assertIsEnabled() else row.assertIsOff().assertIsNotEnabled()
        compose.drawn("appearance-tint-with-theme-label").assertTextEquals("Tint with theme")
        compose.drawn("appearance-tint-with-theme-caption").assertIsDisplayed().assertTextEquals(caption)
        compose.drawn("appearance-tint-with-theme-switch").assertIsDisplayed()
        assertTrue(fake.settings.tintWithTheme)
        compose.waitForIdle()
    }

    @Test fun capture() {
        val out = System.getProperty("velo.fidelity.out")?.let { File(it).apply { mkdirs() } }
        RuntimeEnvironment.setQualifiers("w${width}dp-h${height}dp-420dpi")
        fake = FakeSettingsHost(RuntimeEnvironment.getApplication())
        val settings = fake.settings
        fun look(id: String) = terminalPresets.single { it.id == id }
        // A fresh store has Server colors in both slots and the switch off. Linen goes in the Light slot, the switch goes on.
        assertEquals(TerminalPalette.Remote, settings.terminalPalettes.activeFor(PaletteSlot.Light))
        assertEquals(TerminalPalette.Remote, settings.terminalPalettes.activeFor(PaletteSlot.Dark))
        assertFalse(settings.tintWithTheme)
        assertTrue(settings.applyTerminalPalette(PaletteSlot.Light, look("linen")))
        settings.saveTintWithTheme(true)
        var page by mutableStateOf(Page.Workspace)
        var appearance by mutableStateOf(AppAppearance(AppColorScheme.Light, isDark = false))
        compose.setContent {
            when (page) {
                Page.Workspace -> TintedWorkspace(appearance)
                Page.Interface -> TintedInterface(appearance)
            }
        }
        fun shot(name: String) {
            out?.let { compose.onRoot().captureRoboImage(File(it, "$name@$device.png").path) }
        }

        // Linen's colors on the light workspace; with the switch off, the same pixels are the standard Light palette's.
        val light = AppAppearance(AppColorScheme.Light, isDark = false).rootColors(settings)
        assertSurfaces(light, "Linen, tint on")
        assertTrue("Linen's tint changes the light backdrop on $device", light.backdrop.surface != VeloPalettes.light.backdrop.surface)
        assertTrue("Linen's tint changes the light sidebar on $device", light.sidebar.surface != VeloPalettes.light.sidebar.surface)
        shot("tint-light-workspace")
        compose.runOnIdle { settings.saveTintWithTheme(false) }
        assertSurfaces(VeloPalettes.light, "Linen, tint off")

        // The row says what takes the look's colors while the appearance's slot has a look.
        compose.runOnIdle { settings.saveTintWithTheme(true); page = Page.Interface }
        assertInterface(TintCaption)
        shot("tint-light-interface")

        // Dark still has Server colors in its slot, as a fresh store does: it has no colors to give.
        compose.runOnIdle { appearance = DarkAppearance }
        assertEquals(TerminalPalette.Remote, settings.terminalPalettes.activeFor(PaletteSlot.Dark))
        assertInterface(TintServerColorsNote, enabled = false)
        shot("tint-dark-interface")

        // Harbor's colors on the dark workspace. Its background is near black, which has no room for chroma: the backdrop
        // stays the black it is without a tint, and the sidebar takes the harbor blue.
        compose.runOnIdle {
            assertTrue(settings.applyTerminalPalette(PaletteSlot.Dark, look("harbor")))
            page = Page.Workspace
        }
        val dark = DarkAppearance.rootColors(settings)
        assertSurfaces(dark, "Harbor, tint on")
        assertTrue("Harbor's tint changes the dark sidebar on $device", dark.sidebar.surface != VeloPalettes.dark.sidebar.surface)
        shot("tint-dark-workspace")
        compose.runOnIdle { settings.saveTintWithTheme(false) }
        assertSurfaces(VeloPalettes.dark, "Harbor, tint off")
        shot("tint-off-dark-workspace")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}x{2}dp")
        fun windows(): List<Array<Any>> = listOf(
            "fold8-cover" to Devices.getValue("closed"),
            "fold8-inner" to Devices.getValue("open"),
            "velvet" to Devices.getValue("bar"),
            "s22" to (360 to 780),
        ).flatMap { (device, size) ->
            val (w, h) = size
            listOf(arrayOf<Any>("$device-portrait", w, h), arrayOf<Any>("$device-landscape", h, w))
        }
    }
}
