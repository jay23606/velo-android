package io.github.yhzion.velo.ui

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.descendants
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.R
import io.github.yhzion.velo.VeloApplication
import io.github.yhzion.velo.core.BlockInfo
import io.github.yhzion.velo.core.LayoutNode
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.TabInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.core.WindowInfo
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.fakeConnection
import io.github.yhzion.velo.fidelity.publish
import io.github.yhzion.velo.ui.theme.VeloTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The pane menu of a terminal from another Rex creator, as the workspace draws it (#1220), beside a shell of Rex's own
 * terminal in the same tab and over the same connection: the plugin's menu has none of what works through Rex's
 * terminal alone, and a paste asked about before its plugin stopped is not sent after.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = VeloApplication::class, shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class PluginPaneMenuRenderTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private val shell = "block:shell"
    private val plugin = "block:files"
    private val window = WindowInfo("tab", layout = LayoutNode(dir = "row", first = LayoutNode(block = shell), second = LayoutNode(block = plugin)))

    /** A connected server new enough for tunnels, so that a shell's menu lists Forward Port…. */
    private fun state(pluginInfo: BlockInfo) = UiState(status = "connected", server = "rex", session = "s", window = window.id, focused = plugin,
        controlApiRevision = 47, windows = listOf(window),
        sessions = listOf(SessionInfo("s", tabs = listOf(TabInfo(window.id, terminalBlocks = listOf(shell, plugin))))),
        blocks = mapOf(shell to BlockInfo(title = "zsh"), plugin to pluginInfo))

    private val available = BlockInfo(title = "Files", terminalApi = false)
    private val stopped = available.copy(unavailableReason = "The Files plugin stopped.")

    @Test fun aPluginsMenuHasNoShellItemsWhereAShellsMenuHasThem() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val conn = fakeConnection(context, state(available))
        var target by mutableStateOf(plugin)
        try {
            compose.setContent {
                VeloTheme {
                    Box {
                        PaneMenu(window, target, {}, conn, onCopyMode = {}, onAutoSplit = {}, onFind = {}, onNotifications = {}, onClose = {},
                            onCloseOthers = { _, _ -> }, onCompose = { _, _ -> }, showing = { it }, keyboard = true, onMoveToNewTab = {},
                            onForwardPort = {}, onRename = {})
                    }
                }
            }
            compose.waitForIdle()
            for (item in listOf("Compose…", ForwardPortCommand, "Pane notifications…")) compose.onNodeWithText(item).assertDoesNotExist()
            for (item in listOf("Copy mode", "Find in Pane…", "Paste", RenamePaneCommand, "Copy", "Close Pane")) compose.onNodeWithText(item).assertIsEnabled()

            target = shell
            compose.waitForIdle()
            // Listed for the shell beside it; Compose… is greyed out there only because the plugin has the focus.
            for (item in listOf("Compose…", ForwardPortCommand, "Pane notifications…")) compose.onNodeWithText(item).assertExists()
            for (item in listOf(ForwardPortCommand, "Pane notifications…", "Copy mode", "Paste")) compose.onNodeWithText(item).assertIsEnabled()
        } finally {
            conn.destroy()
        }
    }

    @Test fun aPasteAskedAboutBeforeThePluginStoppedIsNotSentAfter() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val conn = fakeConnection(context, state(available))
        var open by mutableStateOf(true)
        ShadowVeloCore.texts.clear()
        try {
            copyToClipboard(context, "one\ntwo")
            compose.setContent {
                VeloTheme {
                    Box {
                        PaneMenu(window, plugin, { open = false }, conn, onCopyMode = {}, onAutoSplit = {}, onFind = {}, onNotifications = {},
                            onClose = {}, onCloseOthers = { _, _ -> }, onCompose = { _, _ -> }, showing = { it }, keyboard = true,
                            expanded = open, onMoveToNewTab = {}, onForwardPort = {})
                    }
                }
            }
            compose.waitForIdle()
            // While the plugin runs, the lines are asked about and go once confirmed.
            compose.onNodeWithText("Paste").performScrollTo().performClick()
            compose.waitForIdle()
            compose.onNodeWithText("Paste").performClick()
            compose.waitForIdle()
            assertEquals(listOf(plugin to "one\ntwo"), ShadowVeloCore.texts.toList())

            open = true
            compose.waitForIdle()
            compose.onNodeWithText("Paste").performScrollTo().performClick()
            compose.waitForIdle()
            // The question is up, and the plugin stops before it is answered.
            conn.publish(state(stopped))
            compose.waitForIdle()
            compose.onNodeWithText("Paste").assertIsNotEnabled().performClick()
            compose.waitForIdle()
            assertEquals(listOf(plugin to "one\ntwo"), ShadowVeloCore.texts.toList())

            // The menu opened on the stopped plugin offers no Paste to take.
            open = false
            compose.waitForIdle()
            open = true
            compose.waitForIdle()
            compose.onNodeWithText("Paste").performScrollTo().assertIsNotEnabled()
            compose.onNodeWithText("Copy").performScrollTo().assertIsEnabled()
        } finally {
            ShadowVeloCore.texts.clear()
            conn.destroy()
        }
    }

    /** The last gate of every paste that waited for its question ([TerminalInputView.sendPanePaste]): read at the send. */
    @Test fun aKeyboardPasteAnsweredAfterThePluginStoppedIsNotSent() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val conn = fakeConnection(context, state(stopped))
        ShadowVeloCore.texts.clear()
        try {
            shadowOf(Looper.getMainLooper()).idle()
            val input = TerminalInputView(context)
            input.sendPanePaste(conn, plugin, "one\ntwo", confirmed = true)
            input.sendPanePaste(conn, shell, "one\ntwo", confirmed = true)
            assertEquals(listOf(shell to "one\ntwo"), ShadowVeloCore.texts.toList())
        } finally {
            ShadowVeloCore.texts.clear()
            conn.destroy()
        }
    }

    @Test fun anUnavailablePaneIsNotAnInputOrAccessibilityTargetAndShowsTheServersWords() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val conn = fakeConnection(context, state(stopped))
        var input: TerminalInputView? = null
        try {
            compose.setContent {
                val ctx = LocalContext.current
                val entry = remember { TerminalInputView(ctx).apply { workspaceAcceptsInput = true } }
                input = entry
                VeloTheme {
                    Box {
                        AndroidView({ entry }, Modifier.size(1.dp))
                        WindowPanes(conn, window, plugin, 4.dp, 4.dp, entry, preview = false, controls = true,
                            haptics = false, handles = null, returning = emptySet(), focusMark = { 1f },
                            onFinger = {}, onFocus = {})
                    }
                }
            }
            compose.waitForIdle()
            compose.onNodeWithText("The Files plugin stopped.").assertExists()
            val pane = compose.runOnIdle {
                (input!!.rootView as ViewGroup).descendants.filterIsInstance<PaneSurfaceView>().single { it.block == plugin }
            }
            val node = compose.runOnIdle { pane.createAccessibilityNodeInfo() }
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, pane.importantForAccessibility)
            assertTrue(pane.unavailable)
            assertFalse(pane.inputTarget)
            assertFalse(node.isSelected)
            assertFalse(node.isClickable)
            assertFalse(node.actionList.any { it.id == R.id.focus_terminal_pane })
            assertFalse(compose.runOnIdle { pane.performAccessibilityAction(R.id.focus_terminal_pane, null) })
            assertFalse(compose.runOnIdle { pane.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null) })
        } finally {
            conn.destroy()
        }
    }

    @Test fun anUnavailableMinimizedPaneShowsItsMessageWithoutOpeningAPreviewStream() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val minimizedWindow = WindowInfo(window.id, layout = LayoutNode(block = shell), minimized = true,
            minimizedBlocks = listOf(plugin), minimizedLayers = listOf(listOf(plugin)))
        val minimizedState = UiState(status = "connected", server = "rex", session = "s", window = minimizedWindow.id, focused = shell,
            controlApiRevision = 47, windows = listOf(minimizedWindow),
            sessions = listOf(SessionInfo("s", tabs = listOf(TabInfo(minimizedWindow.id, terminalBlocks = listOf(shell, plugin), minimized = true)))),
            blocks = mapOf(shell to BlockInfo(title = "zsh"), plugin to stopped))
        val conn = fakeConnection(context, minimizedState)
        ShadowVeloCore.previews.clear()
        try {
            compose.setContent {
                VeloTheme {
                    MinimizedTerminalView(conn, plugin, "Files", onClose = {}, onRestore = {})
                }
            }
            compose.waitForIdle()
            compose.onNodeWithText("The Files plugin stopped.").assertExists()
            compose.onNodeWithTag("minimized-unavailable").assertExists()
            assertTrue(ShadowVeloCore.previews.isEmpty())
        } finally {
            ShadowVeloCore.previews.clear()
            conn.destroy()
        }
    }
}
