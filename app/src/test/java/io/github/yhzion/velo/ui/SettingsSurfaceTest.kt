package io.github.yhzion.velo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.*
import io.github.yhzion.velo.core.Remote
import io.github.yhzion.velo.fidelity.FakeSettingsHost
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.theme.*
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
