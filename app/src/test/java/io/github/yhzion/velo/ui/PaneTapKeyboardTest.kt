package io.github.yhzion.velo.ui

import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.descendants
import io.github.yhzion.velo.R
import io.github.yhzion.velo.core.BlockInfo
import io.github.yhzion.velo.core.LayoutNode
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.core.WindowInfo
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.rememberFakeConnection
import io.github.yhzion.velo.ui.theme.OverlayLayer
import io.github.yhzion.velo.ui.theme.OverlayLayerBox
import io.github.yhzion.velo.ui.theme.VeloPalettes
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class PaneTapKeyboardTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    @Test fun firstTapSelectsThePaneAndTheNextOpensTheKeyboard() {
        val window = WindowInfo("w", layout = LayoutNode(dir = "row", first = LayoutNode(block = "a"), second = LayoutNode(block = "b")))
        var focused by mutableStateOf("a")
        lateinit var input: TerminalInputView
        compose.setContent {
            val conn = rememberFakeConnection(UiState())
            val context = LocalContext.current
            input = remember { TerminalInputView(context).apply { workspaceAcceptsInput = true } }
            VeloTheme {
                Box {
                    AndroidView({ input }, Modifier.size(1.dp))
                    WindowPanes(conn, window, focused, 4.dp, 4.dp, input, preview = false, controls = true,
                        haptics = false, handles = null, returning = emptySet(), focusMark = { 1f },
                        onFinger = {}, onFocus = { focused = it })
                }
            }
        }
        fun panes() = (input.rootView as ViewGroup).descendants.filterIsInstance<PaneSurfaceView>().toList()
        fun checkPane(block: String, keyboardUp: Boolean) = compose.runOnIdle {
            assertEquals(block, focused)
            val surfaces = panes()
            assertEquals(2, surfaces.size)
            assertEquals(block, surfaces.single { it.inputTarget }.block)
            for (surface in surfaces) {
                val target = surface.block == block
                val node = surface.createAccessibilityNodeInfo()
                assertEquals(target, node.isSelected)
                assertEquals(target, node.contentDescription.contains("input target"))
                assertTrue(node.actionList.any { it.id == R.id.focus_terminal_pane })
                assertEquals(target, keyboardPaneLabel(tabBlocks(window), surface.block, focused, null)!!.contains("(focused)"))
            }
            assertEquals(keyboardUp, shadowOf(input.context.getSystemService(InputMethodManager::class.java)).isSoftInputVisible)
        }
        // Robolectric lays out the SurfaceViews without delivering the native surface callback.
        compose.runOnIdle {
            panes().forEach {
                it.surfaceChanged(it.holder, android.graphics.PixelFormat.OPAQUE, it.width, it.height)
            }
        }
        checkPane("a", false)
        compose.onNodeWithTag("pane-2").performTouchInput { click() }
        checkPane("b", false)
        compose.onNodeWithTag("pane-2").performTouchInput { click() }
        checkPane("b", true)
        compose.onNodeWithTag("pane-1").performTouchInput { click() }
        checkPane("a", true)
        compose.runOnIdle {
            val second = panes().single { it.block == "b" }
            assertTrue(second.performAccessibilityAction(R.id.focus_terminal_pane, null))
        }
        checkPane("b", true)
    }

    @Test fun theKeyboardPickerActivatesTheChosenPaneAndMovesTheInputOutline() {
        val window = WindowInfo("w", layout = LayoutNode(dir = "row", first = LayoutNode(block = "a"), second = LayoutNode(block = "b")))
        var focused by mutableStateOf("a")
        var picking by mutableStateOf(true)
        lateinit var input: TerminalInputView
        var inputMode: InputModeManager? = null
        compose.setContent {
            val conn = rememberFakeConnection(UiState())
            val context = LocalContext.current
            inputMode = LocalInputModeManager.current
            input = remember { TerminalInputView(context).apply { workspaceAcceptsInput = true } }
            VeloTheme(colors = VeloPalettes.dark) {
                val layer = remember { OverlayLayer() }
                OverlayLayerBox(layer, Modifier.size(360.dp, 300.dp)) {
                    AndroidView({ input }, Modifier.size(1.dp))
                    WindowPanes(conn, window, focused, 4.dp, 4.dp, input, preview = false, controls = true,
                        haptics = false, handles = null, returning = emptySet(), focusMark = { 1f },
                        onFinger = {}, onFocus = { focused = it })
                    if (picking) KeyboardPanePicker(
                        listOf("a", "b"), listOf("a", "b"), focused,
                        mapOf("a" to BlockInfo(title = "a"), "b" to BlockInfo(title = "b")),
                        onDismiss = { picking = false }, onPick = { focused = it; picking = false },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { inputMode!!.requestInputMode(InputMode.Keyboard) }
        compose.waitForIdle()
        compose.onNode(hasText("Pane 2 · b")).performSemanticsAction(SemanticsActions.RequestFocus)
        compose.waitForIdle()
        compose.onNode(hasText("Pane 2 · b")).assertIsFocused()
        compose.onNode(hasText("Pane 2 · b")).performKeyInput { pressKey(Key.Enter) }
        compose.waitForIdle()
        compose.onNode(hasText("Pane 2 · b")).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals("b", focused)
            val surfaces = (input.rootView as ViewGroup).descendants.filterIsInstance<PaneSurfaceView>().toList()
            assertEquals(2, surfaces.size)
            assertEquals("b", surfaces.single { it.inputTarget }.block)
            for (surface in surfaces) {
                val target = surface.block == "b"
                val node = surface.createAccessibilityNodeInfo()
                assertEquals(target, node.isSelected)
                assertEquals(target, node.contentDescription.contains("input target"))
                assertEquals(target, keyboardPaneLabel(tabBlocks(window), surface.block, focused, null)!!.contains("(focused)"))
            }
        }
        compose.waitForIdle()
        val backdrop = VeloPalettes.dark.backdrop.surface
        val focus = VeloPalettes.dark.paneFocus.compositeOver(backdrop).toArgb()
        fun buffer(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap().buffer
        assertFalse("pane a has no outline", buffer("pane-1").contains(focus))
        assertTrue("pane b has the outline", buffer("pane-2").contains(focus))
    }

    @Test fun theOutlineIsDrawnOnlyOnTheInputPaneThroughTheRealSplit() {
        val window = WindowInfo("w", layout = LayoutNode(dir = "row", first = LayoutNode(block = "a"), second = LayoutNode(block = "b")))
        var focused by mutableStateOf("a")
        compose.setContent {
            val conn = rememberFakeConnection(UiState())
            val context = LocalContext.current
            val input = remember { TerminalInputView(context).apply { workspaceAcceptsInput = true } }
            VeloTheme(colors = VeloPalettes.dark) {
                Box(Modifier.size(300.dp, 180.dp)) {
                    AndroidView({ input }, Modifier.size(1.dp))
                    WindowPanes(conn, window, focused, 4.dp, 8.dp, input, preview = false, controls = true,
                        haptics = false, handles = null, returning = emptySet(), focusMark = { 1f },
                        onFinger = {}, onFocus = { focused = it })
                }
            }
        }
        compose.waitForIdle()
        val backdrop = VeloPalettes.dark.backdrop.surface
        val focus = VeloPalettes.dark.paneFocus.compositeOver(backdrop).toArgb()
        fun buffer(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap().buffer
        fun check(input: String, other: String) {
            val drawn = buffer("pane-1")
            val plain = buffer("pane-2")
            val (lit, dark) = if (input == "a") drawn to plain else plain to drawn
            assertTrue("pane $input has the outline", lit.contains(focus))
            assertFalse("pane $other has no outline", dark.contains(focus))
        }
        check("a", "b")
        compose.runOnIdle { focused = "b" }
        compose.waitForIdle()
        check("b", "a")
    }

    @Test fun aPreviewPaneHasNoOutlineAndTakesNoInput() {
        val window = WindowInfo("w", layout = LayoutNode(dir = "row", first = LayoutNode(block = "a"), second = LayoutNode(block = "b")))
        var preview by mutableStateOf(false)
        lateinit var input: TerminalInputView
        compose.setContent {
            val conn = rememberFakeConnection(UiState())
            val context = LocalContext.current
            input = remember { TerminalInputView(context).apply { workspaceAcceptsInput = true } }
            VeloTheme(colors = VeloPalettes.dark) {
                Box(Modifier.size(300.dp, 180.dp).testTag("stage").background(VeloPalettes.dark.backdrop.surface)) {
                    AndroidView({ input }, Modifier.size(1.dp))
                    WindowPanes(conn, window, "a", 4.dp, 8.dp, input, preview = preview, controls = true,
                        haptics = false, handles = null, returning = emptySet(), focusMark = { 1f },
                        onFinger = {}, onFocus = {})
                }
            }
        }
        compose.waitForIdle()
        fun panes() = (input.rootView as ViewGroup).descendants.filterIsInstance<PaneSurfaceView>().toList()
        val backdrop = VeloPalettes.dark.backdrop.surface
        val focus = VeloPalettes.dark.paneFocus.compositeOver(backdrop).toArgb()
        fun stage() = compose.onNodeWithTag("stage").captureToImage().toPixelMap().buffer
        compose.runOnIdle {
            val surfaces = panes()
            assertEquals(2, surfaces.size)
            assertEquals("a", surfaces.single { it.inputTarget }.block)
        }
        assertTrue("the input pane draws the outline", stage().contains(focus))
        compose.runOnIdle { preview = true }
        compose.waitForIdle()
        compose.runOnIdle {
            val surfaces = panes()
            assertEquals(2, surfaces.size)
            assertTrue("a preview pane takes no input", surfaces.none { it.inputTarget })
        }
        assertFalse("a preview pane draws no outline", stage().contains(focus))
    }
}
