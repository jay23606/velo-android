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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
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

    @Test fun keyFeelTitleReadsOnTheActualBackdropBand() =
        previewText(SettingsLevel.KeyFeel, "keyboard-try-title")

    @Test fun lastTwoRowWidthReadsOnTheActualBackdropBand() =
        previewText(SettingsLevel.KeyBar, "keyboard-grid-width-note")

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
