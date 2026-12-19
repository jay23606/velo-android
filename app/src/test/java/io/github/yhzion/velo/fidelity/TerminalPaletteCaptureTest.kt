package io.github.yhzion.velo.fidelity

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.yhzion.velo.Settings
import io.github.yhzion.velo.TerminalPalette
import io.github.yhzion.velo.TerminalRole
import io.github.yhzion.velo.VeloApplication
import io.github.yhzion.velo.core.LayoutNode
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.core.WindowInfo
import io.github.yhzion.velo.ui.SettingsHost
import io.github.yhzion.velo.ui.SettingsShellFrame
import io.github.yhzion.velo.ui.TerminalInputView
import io.github.yhzion.velo.ui.WindowPanes
import io.github.yhzion.velo.ui.drawn
import io.github.yhzion.velo.ui.rememberSettingsSession
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloTheme
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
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
 * Synthetic screenshots for the terminal palette page: browse, try-on, adjust, blocked, the save
 * sheet, applied with the Undo snackbar, and a two-pane split whose input pane is outlined.
 * Assertions run always; only the PNG write is gated by -Pvelo.fidelity.out=<dir> (T8-09).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = VeloApplication::class, shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class TerminalPaletteCaptureTest(private val device: String, private val width: Int, private val height: Int) {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    /** The input outline's ink over the backdrop, as the split draws it. */
    private var focusInk = 0

    @Composable
    private fun SplitOutline() {
        val context = LocalContext.current
        val window = remember {
            WindowInfo("w", layout = LayoutNode(dir = "row", first = LayoutNode(block = "a"), second = LayoutNode(block = "b")))
        }
        val conn = rememberFakeConnection(UiState())
        val input = remember { TerminalInputView(context).apply { workspaceAcceptsInput = true } }
        VeloTheme(UiSize.Medium) {
            focusInk = VeloTheme.colors.paneFocus.compositeOver(VeloTheme.colors.backdrop.surface).toArgb()
            Box(Modifier.requiredSize(width.dp, height.dp).testTag("split-outline").background(VeloTheme.colors.backdrop.surface)) {
                WindowPanes(conn, window, "b", 4.dp, VeloTheme.radii.pane, input, preview = false, controls = true,
                    haptics = false, handles = null, returning = emptySet(), focusMark = { 1f }, onFinger = {}, onFocus = {})
            }
        }
    }

    private fun ComposeContentTestRule.openPalettes(host: SettingsHost, fake: FakeSettingsHost) {
        setContent { SettingsShellFrame(host, fake, width, rememberSettingsSession(), height = height) }
        drawn("settings-nav-terminal").performScrollTo().assertIsDisplayed().performClick()
        drawn("settings-page-title").assertTextEquals("Terminal")
        drawn("appearance-terminal-palette-row").performScrollTo().assertIsDisplayed().performClick()
        drawn("settings-page-title").assertTextEquals("Terminal palette")
    }

    private fun ComposeContentTestRule.tapReveal(tag: String) {
        var node = drawn(tag).fetchSemanticsNode().parent
        var scrolls = false
        while (node != null) {
            if (SemanticsActions.ScrollBy in node.config) { scrolls = true; break }
            node = node.parent
        }
        if (scrolls) drawn(tag).performScrollTo()
        drawn(tag).assertIsDisplayed().performClick()
        waitForIdle()
    }

    private fun ComposeContentTestRule.hex(value: String) {
        drawn("palette-hex-field").performScrollTo().performTextReplacement(value)
        waitForIdle()
    }

    @Test fun capture() {
        val out = System.getProperty("velo.fidelity.out")?.let { File(it).apply { mkdirs() } }
        RuntimeEnvironment.setQualifiers("w${width}dp-h${height}dp-420dpi")
        val fake = FakeSettingsHost(RuntimeEnvironment.getApplication())
        val prefs = fake.context.getSharedPreferences("fidelity-settings", Context.MODE_PRIVATE)
        val pushes = mutableListOf<Pair<String, Any>>()
        val host = object : SettingsHost by fake {
            override fun pushSetting(key: String, value: Any) { pushes += key to value }
        }
        var split by mutableStateOf(false)
        compose.setContent {
            if (split) SplitOutline() else SettingsShellFrame(host, fake, width, rememberSettingsSession(), height = height)
        }
        fun shot(name: String) {
            out?.let { compose.onRoot().captureRoboImage(File(it, "$name@$device.png").path) }
        }
        fun pixels(tag: String) = compose.drawn(tag).captureToImage().toPixelMap().buffer

        // Navigate through both real rows; the palette starts at Server colors with no Undo.
        compose.drawn("settings-nav-terminal").performScrollTo().assertIsDisplayed().performClick()
        compose.drawn("settings-page-title").assertTextEquals("Terminal")
        compose.drawn("appearance-terminal-palette-row").performScrollTo().assertIsDisplayed().performClick()
        compose.drawn("settings-page-title").assertTextEquals("Terminal palette")
        compose.drawn("palette-remote").assertIsSelected()
            .assertContentDescriptionEquals("Server colors, default, in use")
        compose.drawn("palette-apply").assertIsNotEnabled()
        compose.drawn("palette-adjust").assertIsNotEnabled()
        compose.drawn("palette-status").assertTextEquals("In use. Each pane shows its server’s own colors")
        compose.drawn("palette-example-tag").assertExists()
        compose.waitForIdle()
        shot("terminal-palette-browse")

        // Try on Ember in the pinned sample; panes and stored settings stay untouched.
        compose.drawn("palette-ember").performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.drawn("palette-ember").assertIsSelected()
        compose.drawn("palette-status").assertTextEquals("Trying on. Panes still use Server colors")
        assertTrue("Try-on paints Ember's background", 0xFF271819.toInt() in pixels("palette-preview"))
        assertEquals("Server colors", fake.settings.terminalPalettes.dark.active.name)
        assertEquals("Server colors", Settings(prefs).terminalPalettes.dark.active.name)
        assertTrue(pushes.isEmpty())
        shot("terminal-palette-try-on")

        // Tap the red word in the sample: adjust opens on a copy with Red selected.
        compose.tapReveal("palette-part-red")
        compose.drawn("palette-adjust-title").assertTextEquals("Adjusting a copy of Ember")
        compose.drawn("palette-role-name").assertTextEquals("Red")
        compose.drawn("palette-role-what").assertTextEquals("Removed lines and errors · ANSI 1")
        compose.drawn("palette-hex-field").assertTextContains("#FF897B")
        compose.waitForIdle()
        shot("terminal-palette-adjust")

        // Blocked: Text too close to the background blocks saving.
        compose.tapReveal("palette-chip-foreground")
        compose.hex("#6E5550")
        compose.drawn("palette-role-note").performScrollTo().assertIsDisplayed()
            .assertTextEquals("Too hard to read: 2.5:1. Text needs 4.5:1 to save.")
        compose.drawn("palette-note-block").assertExists()
        compose.drawn("palette-save").assertIsNotEnabled()
        compose.waitForIdle()
        shot("terminal-palette-blocked")

        // Restore Text, then a two-tap change on Red, then the save sheet prefilled "Ember copy".
        compose.tapReveal("palette-chip-foreground")
        compose.hex("#FFE7D1")
        compose.tapReveal("palette-cell-red")
        compose.hex("#FF5C5C")
        compose.drawn("palette-role-note").performScrollTo().assertIsDisplayed()
            .assertTextEquals("Readable on this background: 5.6:1")
        compose.drawn("palette-save").assertIsEnabled().performClick()
        compose.waitForIdle()
        compose.drawn("palette-sheet-title").assertTextEquals("Save look")
        compose.onNode(
            hasSetTextAction() and hasAnyAncestor(hasTestTag("palette-name-field")), useUnmergedTree = true,
        ).assertTextContains("Ember copy")
        compose.waitForIdle()
        shot("terminal-palette-save")
        compose.drawn("palette-sheet-confirm").assertIsEnabled().performClick()
        compose.waitForIdle()
        compose.drawn("palette-sheet-title").assertDoesNotExist()
        val saved = fake.settings.terminalPalettes.custom.single()
        assertEquals("Ember copy", saved.name)
        assertEquals(0xFF5C5C, saved.colors[TerminalRole.Red.ordinal])
        assertEquals(0xFF5C5C, Settings(prefs).terminalPalettes.custom.single().colors[TerminalRole.Red.ordinal])
        compose.drawn("palette-snackbar-message").assertTextEquals(
            "Saved “Ember copy”. Panes keep their colors until you choose Use this look",
        )
        assertEquals("Server colors", fake.settings.terminalPalettes.dark.active.name)
        assertTrue(pushes.isEmpty())

        // Apply Ember: persisted before broadcast, previous look tagged, Undo snackbar shown.
        compose.drawn("palette-ember").performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.tapReveal("palette-apply")
        assertEquals("Ember", fake.settings.terminalPalettes.dark.active.name)
        assertEquals("Ember", Settings(prefs).terminalPalettes.dark.active.name)
        val ember = terminalPresetsForCapture().single { it.name == "Ember" }
        assertEquals(listOf("terminalPalette" to JsonArray(ember.colors.map(::JsonPrimitive))), pushes)
        compose.drawn("palette-snackbar-message").assertTextEquals("Ember is now on every pane")
        compose.drawn("palette-undo").assertIsDisplayed()
        compose.drawn("palette-apply").assertIsNotEnabled()
        compose.waitForIdle()
        shot("terminal-palette-applied")

        // Split outline capture: only the input pane (b, the second) draws the outline.
        compose.runOnIdle { split = true }
        compose.waitForIdle()
        compose.drawn("split-outline").assertExists()
        assertTrue("the input pane has the outline on $device", focusInk in pixels("pane-2"))
        assertFalse("the other pane has none on $device", focusInk in pixels("pane-1"))
        shot("terminal-split-outline")
    }

    private fun terminalPresetsForCapture(): List<TerminalPalette> = io.github.yhzion.velo.terminalPresets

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
