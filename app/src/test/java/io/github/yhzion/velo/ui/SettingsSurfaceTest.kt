package io.github.yhzion.velo.ui

import android.view.Window
import android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import io.github.yhzion.velo.*
import io.github.yhzion.velo.core.Remote
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.FakeSettingsHost
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.rememberFakeConnection
import io.github.yhzion.velo.ui.theme.*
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
import org.robolectric.shadows.ShadowDialog

/** Exercise the consumers, including the surface outside the composable that opens a popover. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w900dp-h894dp-420dpi")
class SettingsSurfaceTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)
    private val remote = Remote("sample", "Lab", "https://lab.example", disconnected = true)
    private var colors by mutableStateOf(VeloPalettes.light)

    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

    private fun SemanticsNodeInteraction.hasPaint(first: Color, second: Color? = null) {
        val pixels = captureToImage().toPixelMap()
        val node = fetchSemanticsNode()
        val name = node.config.getOrNull(SemanticsProperties.TestTag) ?: node.config.getOrNull(SemanticsProperties.Text)
        for (color in listOfNotNull(first, second)) {
            assertTrue("$name missing $color", (0 until pixels.height).any { y ->
                (0 until pixels.width).any { x -> pixels[x, y] == color }
            })
        }
    }

    private fun settings(route: SettingsRoute, prepare: (Settings) -> Unit = {}): FakeSettingsHost {
        val host = FakeSettingsHost(RuntimeEnvironment.getApplication())
        prepare(host.settings)
        compose.setContent {
            val scheme = if (colors.dark) AppColorScheme.Dark else AppColorScheme.Light
            CompositionLocalProvider(LocalAppAppearance provides AppAppearance(scheme, colors.dark)) {
                SettingsShellFrame(host, host, UnfoldedWidth, rememberSettingsSession(route), start = route)
            }
        }
        return host
    }

    private fun contrast(first: Color, second: Color): Float {
        val a = first.luminance() + 0.05f
        val b = second.luminance() + 0.05f
        return maxOf(a, b) / minOf(a, b)
    }

    private fun previewText(level: SettingsLevel, tag: String) {
        settings(SettingsRoute(SettingsCategory.Keyboard, level, open = SettingsOpen(keyBarLayout = KeyBarLayout.TwoRows))) {
            it.saveTwoRowWidth(320f)
        }
        for (palette in listOf(VeloPalettes.dark, VeloPalettes.light)) {
            compose.runOnIdle { colors = palette }
            val label = node(tag).performScrollTo().assertIsDisplayed()
            val band = palette.backdrop
            label.hasPaint(band.surface, band.secondary)
            assertTrue(contrast(band.secondary, band.surface) >= 4.5f)
        }
    }

    @Test fun keyFeelTitleReadsOnTheActualBlackBand() =
        previewText(SettingsLevel.KeyFeel, "keyboard-try-title")

    @Test fun lastTwoRowWidthReadsOnTheActualBlackBand() =
        previewText(SettingsLevel.KeyBar, "keyboard-grid-width-note")

    @Test fun textPresetKeepsItsFillAndOnlyNeedsAContrastingRimOnTheLightCard() {
        val host = settings(SettingsRoute(SettingsCategory.Workspace, SettingsLevel.Highlight))
        val swatch = node("appearance-highlight-text")
        val fill = opaque(HighlightPreset.Text.rgb)
        val radius = with(compose.density) { 20.dp.roundToPx() }
        val y = with(compose.density) { 4.dp.roundToPx() } + radius
        for (palette in listOf(VeloPalettes.dark, VeloPalettes.light)) {
            compose.runOnIdle { colors = palette }
            val pixels = swatch.assertIsNotSelected().captureToImage().toPixelMap()
            val x = pixels.width / 2
            val card = pixels[x - radius - 6, y]
            assertEquals(palette.sheet.raised, card)
            assertEquals(fill, pixels[x, y])
            val rim = (x - radius - 2..x - radius + 2).map { pixels[it, y] }
            if (palette.dark) {
                // Keep the old translucent white edge, with no dark outline on the bright disc.
                val hairline = Color.White.copy(alpha = 0.18f).compositeOver(card)
                assertTrue("Dark rim: $rim", rim.any { contrast(it, hairline) < 1.02f })
            } else {
                assertTrue("Text needs a visible outline: $rim", rim.any { contrast(it, card) >= 3f })
            }
        }
        // The touch ripple can still tint the check and fill after Compose goes idle.
        // Select through the same action without a press, then test touch separately below.
        swatch.performSemanticsAction(SemanticsActions.OnClick).assertIsSelected()
        assertEquals(HighlightPreset.Text, host.settings.paneHighlight.preset)
        for (palette in listOf(VeloPalettes.light, VeloPalettes.dark)) {
            compose.runOnIdle { colors = palette }
            val pixels = swatch.captureToImage().toPixelMap()
            val x = pixels.width / 2
            val ring = radius + with(compose.density) { 4.dp.roundToPx() }
            assertEquals(palette.sheet.text, pixels[x - ring, y])
            assertEquals(fill, pixels[x - 12, y])
            assertTrue(contrast(VeloPalettes.dark.sheet.onAccent, fill) >= 3f)
            assertTrue("check on Text, dark=${palette.dark}", (x - 12..x + 12).any { pixels[it, y] == VeloPalettes.dark.sheet.onAccent })
        }
        // Blue already has a legible light check. Keep that preset even though Custom
        // would pick dark ink for the same RGB.
        val blue = node("appearance-highlight-blue").performSemanticsAction(SemanticsActions.OnClick).assertIsSelected()
        val pixels = blue.captureToImage().toPixelMap()
        val x = pixels.width / 2
        assertEquals(opaque(HighlightPreset.Blue.rgb), pixels[x - 12, y])
        assertTrue("check on Blue", (x - 12..x + 12).any { pixels[it, y] == VeloPalettes.dark.sheet.text })
        swatch.performClick().assertIsSelected()
        assertEquals(HighlightPreset.Text, host.settings.paneHighlight.preset)
    }

    @Test fun customCheckUsesTheMoreLegibleInkWithoutChangingTheChosenFill() {
        val host = settings(SettingsRoute(SettingsCategory.Workspace, SettingsLevel.Highlight))
        val swatch = node("appearance-highlight-custom")
        val y = with(compose.density) { 4.dp.roundToPx() + 20.dp.roundToPx() }
        val inks = listOf(VeloPalettes.dark.sheet.text, VeloPalettes.dark.sheet.onAccent)
        for (palette in listOf(VeloPalettes.light, VeloPalettes.dark)) {
            for (rgb in listOf(0x949494, 0x959595, 0x747474, 0x757575, 0x767676, 0x777777, HighlightPreset.Blue.rgb, 0x0000FF, 0x00FF00, 0, 0xFFFFFF)) {
                compose.runOnIdle {
                    colors = palette
                    host.settings.savePaneHighlight(PaneHighlight(null, rgb))
                }
                val fill = opaque(rgb)
                val expected = inks.maxBy { contrast(it, fill) }
                val pixels = swatch.assertIsSelected().captureToImage().toPixelMap()
                val x = pixels.width / 2
                assertEquals(fill, pixels[x - 18, y])
                val middle = (x - 12..x + 12).map { pixels[it, y] }
                assertTrue("check on ${hexOf(rgb)} needs $expected: $middle", expected in middle)
                assertTrue(contrast(expected, fill) >= 3f)
            }
        }
    }

    @Test
    @Config(shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
    fun shellUploadUsesOverlayInkForThePaneHintAndStoppedNotice() {
        var current by mutableStateOf(true)
        compose.setContent {
            val conn = rememberFakeConnection(UiState())
            val target = remember(conn) { ShellUploadTarget(conn, "s", "p", 1L, "Shell pane") }
            VeloTheme(UiSize.Medium, colors = colors) {
                OverlayLayerBox(remember { OverlayLayer() }, Modifier.fillMaxSize()) {
                    ShellUploadDialog(target, isCurrent = { current }, onClose = {})
                }
            }
        }
        compose.onNodeWithText(UPLOAD_STOPPED).assertDoesNotExist()
        compose.runOnIdle { current = false }
        for (palette in listOf(VeloPalettes.light, VeloPalettes.dark)) {
            compose.runOnIdle { colors = palette }
            val overlay = palette.overlay
            fun check(label: String, ink: Color) {
                compose.onNodeWithText(label).hasPaint(overlay.surface, ink)
                for (background in listOf(overlay.surface, palette.overlayOver(Color.Black), palette.overlayOver(Color.White))) {
                    assertTrue("$label on $background", contrast(ink, background) >= 4.5f)
                }
            }
            check(UploadToShellFolderTitle, overlay.text)
            check("Shell pane", overlay.secondary)
            check(UPLOAD_HINT, overlay.secondary)
            check(UPLOAD_STOPPED, overlay.dangerText)
        }
    }

    @Test fun customSummaryKeepsTheExactColourAndOutlinesOnlyLowContrastFills() {
        val host = settings(SettingsRoute(SettingsCategory.Workspace))
        val row = node("appearance-highlight-row")
        for (palette in listOf(VeloPalettes.light, VeloPalettes.dark)) {
            for (rgb in listOf(0xFFFFFF, 0x000000, 0x949494, 0x959595)) {
                compose.runOnIdle {
                    colors = palette
                    host.settings.savePaneHighlight(PaneHighlight(null, rgb))
                }
                val value = node("appearance-highlight-value").assertTextEquals("Custom ${hexOf(rgb)}")
                val pixels = row.captureToImage().toPixelMap()
                // The 12dp sample follows the summary after a 12dp gap.
                val right = value.fetchSemanticsNode().boundsInRoot.right - row.fetchSemanticsNode().boundsInRoot.left
                val start = right.toInt() + with(compose.density) { 12.dp.roundToPx() }
                val x = start + with(compose.density) { 6.dp.roundToPx() }
                val y = pixels.height / 2
                val card = pixels[start - 4, y]
                val fill = opaque(rgb)
                assertEquals(palette.sheet.raised, card)
                assertEquals(fill, pixels[x, y])
                val edge = (start..start + 3).map { pixels[it, y] }
                if (contrast(fill, card) < 3f) {
                    assertTrue("outline on $card: $edge", edge.any { contrast(it, card) >= 3f })
                } else {
                    assertTrue("no outline needed: $edge", edge.drop(1).all { it == fill })
                }
            }
        }
    }

    @Test fun aMenuWithoutTheActivityProviderInheritsEachBarAndKeepsTheImeTarget() {
        lateinit var host: Window
        var open by mutableStateOf(false)
        compose.setContent {
            host = LocalActivity.current!!.window
            VeloTheme(colors = colors) {
                VeloMenu(open, { open = false }, keepImeTarget = true) { MenuItem("Close", { open = false }) }
            }
        }
        for (status in listOf(true, false)) {
            compose.runOnIdle {
                val bars = WindowCompat.getInsetsController(host, host.decorView)
                bars.isAppearanceLightStatusBars = status
                bars.isAppearanceLightNavigationBars = !status
                open = true
            }
            compose.onNodeWithText("Close").assertExists()
            compose.runOnIdle {
                val dialog = ShadowDialog.getLatestDialog().window!!
                val bars = WindowCompat.getInsetsController(dialog, dialog.decorView)
                assertEquals(status, bars.isAppearanceLightStatusBars)
                assertEquals(!status, bars.isAppearanceLightNavigationBars)
                assertEquals(FLAG_ALT_FOCUSABLE_IM, dialog.attributes.flags and FLAG_ALT_FOCUSABLE_IM)
            }
            compose.onNodeWithText("Close").performClick()
            compose.onNodeWithText("Close").assertDoesNotExist()
        }
    }

    @Test fun disconnectedDetailsStillOpenAndKeepReadableInkWhileTheMenuIsUp() {
        compose.setContent {
            val context = LocalContext.current
            val fake = remember { FakeSettingsHost(context).apply { saved = listOf(remote) } }
            val host = remember { object : SettingsHost by fake {
                override fun sameServerAs(remote: Remote) = true
            } }
            val session = rememberSettingsSession(SettingsRoute(SettingsCategory.Remotes))
            val scheme = if (colors.dark) AppColorScheme.Dark else AppColorScheme.Light
            CompositionLocalProvider(LocalAppAppearance provides AppAppearance(scheme, colors.dark)) {
                SettingsShellFrame(host, fake, UnfoldedWidth, session)
            }
        }
        compose.onNodeWithContentDescription("Open details of Lab").assertHasClickAction()
        fun row(fill: Color) {
            for (part in listOf("name", "address", "icon", "same-server")) {
                node("saved-remote-$part-Lab").hasPaint(fill, colors.sheet.secondary)
            }
        }
        row(colors.sheet.raised)
        node("saved-remote-menu-Lab").performClick()
        for (palette in listOf(VeloPalettes.light, VeloPalettes.dark)) {
            compose.runOnIdle { colors = palette }
            row(palette.sheet.selected)
            node("remote-menu-move-up").assertIsNotEnabled().hasPaint(palette.overlay.disabled)
            node("remote-menu-remove").hasPaint(palette.overlay.dangerText)
            node("settings-page-title").hasPaint(palette.sheet.surface, palette.sheet.text)
        }
    }

    @Test fun detailsPopoverReadsItsTitleAndAddressInsideTheOverlay() {
        compose.setContent {
            val context = LocalContext.current
            val fake = remember { FakeSettingsHost(context) }
            VeloTheme(UiSize.Medium, colors = colors) {
                OverlayLayerBox(remember { OverlayLayer() }, Modifier.fillMaxSize()) {
                    VeloSurface(colors.sidebar) { fake.RemoteDetails(remote) {} }
                }
            }
        }
        for (palette in listOf(VeloPalettes.light, VeloPalettes.dark)) {
            compose.runOnIdle { colors = palette }
            val c = palette.overlay
            compose.onNodeWithText(REMOTE_DETAILS).hasPaint(c.surface, c.text)
            compose.onNodeWithText("Lab · ${remote.url}").hasPaint(c.surface, c.secondary)
        }
    }

    @Test fun unfilledActionUsesTheOverlayTextRole() {
        compose.setContent {
            VeloTheme(UiSize.Medium, colors = colors) {
                PopoverSurface(Modifier.width(360.dp)) {
                    VeloButton("Edit", {}, kind = ButtonKind.Text, tag = "edit")
                }
            }
        }
        for (palette in listOf(VeloPalettes.light, VeloPalettes.dark)) {
            compose.runOnIdle { colors = palette }
            node("edit").hasPaint(palette.overlay.surface, palette.overlay.actionText)
        }
    }

    @Test fun updateLinkIsReadableOnOverlayGlass() {
        val stable = StableRex("1.0.1")
        val older = RemoteServer(ServerSeen("1.0.0"), true, stable, ServerMark.Older)
        compose.setContent {
            VeloTheme(UiSize.Medium, colors = colors) {
                PopoverSurface(Modifier.width(360.dp)) {
                    ServerDiagnostics(older, stable)
                }
            }
        }
        for (palette in listOf(VeloPalettes.light, VeloPalettes.dark)) {
            compose.runOnIdle { colors = palette }
            val c = palette.overlay
            node("server-older-mark").hasPaint(c.warning)
            node("server-update-note").hasPaint(c.glass, c.actionText)
        }
    }

    @Test fun aLicenseThatOpensHasAnEnabledChevron() {
        val credit = LicenseComponent("sample", "Sample", "", "", LicenseGroup.Velo, null, emptyList())
        compose.setContent {
            VeloTheme(UiSize.Medium, colors = colors) {
                SettingsPanelSurface(Modifier.width(360.dp)) {
                    Column { OpenSourceLicenseList(listOf(credit), {}) }
                }
            }
        }
        for (palette in listOf(VeloPalettes.dark, VeloPalettes.light)) {
            compose.runOnIdle { colors = palette }
            // With no version or badge the only supporting ink is the arrow.
            node("license-row-sample").assertHasClickAction().hasPaint(palette.sheet.raised, palette.sheet.secondary)
        }
    }
}
