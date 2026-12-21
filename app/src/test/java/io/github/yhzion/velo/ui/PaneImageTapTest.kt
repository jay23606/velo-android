package io.github.yhzion.velo.ui

import android.os.Looper
import android.os.SystemClock
import android.view.ActionMode
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.descendants
import io.github.yhzion.velo.R
import io.github.yhzion.velo.core.CoreListener
import io.github.yhzion.velo.core.LayoutNode
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.core.VeloCore
import io.github.yhzion.velo.core.WindowInfo
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.rememberFakeConnection
import io.github.yhzion.velo.ui.theme.VeloTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration

/**
 * An image a terminal program drew opens the viewer when it is tapped or clicked (#1274): with a finger, and with a
 * mouse in a pane whose program takes the mouse, which then gets no click. A long press and a secondary click on one
 * offer `View image` in the text tools and select no word. Beside an image every gesture is as before. The core is
 * [ShadowImageCore], whose pane has one image over (20, 20) to (120, 80).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(shadows = [ShadowImageCore::class], instrumentedPackages = [CorePackage])
class PaneImageTapTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private var focused by mutableStateOf("")
    private lateinit var input: TerminalInputView

    @Before fun reset() = ShadowImageCore.reset()

    /** One pane, `a`, taking no key at first; its view. */
    private fun pane(): PaneSurfaceView {
        val window = WindowInfo("w", layout = LayoutNode(block = "a"))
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
        return compose.runOnIdle {
            val view = (input.rootView as android.view.ViewGroup).descendants.filterIsInstance<PaneSurfaceView>().single()
            // Robolectric lays out the SurfaceView without delivering the native surface callback.
            view.surfaceChanged(view.holder, android.graphics.PixelFormat.OPAQUE, view.width, view.height)
            view
        }
    }

    /** A pointer's [action] at ([x], [y]) at [at] ms after [since]: a finger's, or a mouse's with [buttons] (none on its up). */
    private fun event(
        action: Int, x: Float, y: Float, since: Long, at: Long, buttons: Int = MotionEvent.BUTTON_PRIMARY,
        tool: Int = MotionEvent.TOOL_TYPE_FINGER, source: Int = InputDevice.SOURCE_TOUCHSCREEN,
    ): MotionEvent {
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = tool }
        val coords = MotionEvent.PointerCoords().apply { this.x = x; this.y = y }
        val pressed = if (action == MotionEvent.ACTION_UP || tool == MotionEvent.TOOL_TYPE_FINGER) 0 else buttons
        return MotionEvent.obtain(since, since + at, action, 1, arrayOf(props), arrayOf(coords), 0, pressed, 1f, 1f, 1, 0, source, 0)
    }

    /** A finger's tap at ([x], [y]). */
    private fun tap(view: PaneSurfaceView, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        view.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, x, y, t, 0))
        view.dispatchTouchEvent(event(MotionEvent.ACTION_UP, x, y, t, 40))
    }

    /** A mouse click with [buttons] at ([x], [y]). */
    private fun click(view: PaneSurfaceView, x: Float, y: Float, buttons: Int = MotionEvent.BUTTON_PRIMARY) {
        val t = SystemClock.uptimeMillis()
        val mouse = MotionEvent.TOOL_TYPE_MOUSE
        val source = InputDevice.SOURCE_MOUSE
        view.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, x, y, t, 0, buttons, mouse, source))
        view.dispatchTouchEvent(event(MotionEvent.ACTION_UP, x, y, t, 20, buttons, mouse, source))
    }

    /** A finger goes down at ([x], [y]) and is let go [held] ms later. What the hold did is seen meanwhile in [meanwhile]. */
    private fun hold(view: PaneSurfaceView, x: Float, y: Float, held: Long, meanwhile: () -> Unit = {}) {
        val t = SystemClock.uptimeMillis()
        view.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, x, y, t, 0))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(held))
        meanwhile()
        view.dispatchTouchEvent(event(MotionEvent.ACTION_UP, x, y, t, held))
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** A finger drags from ([x0], [y0]) to ([x1], [y1]). */
    private fun drag(view: PaneSurfaceView, x0: Float, y0: Float, x1: Float, y1: Float) {
        val t = SystemClock.uptimeMillis()
        view.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, x0, y0, t, 0))
        for (i in 1..4) view.dispatchTouchEvent(event(MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 4, y0 + (y1 - y0) * i / 4, t, 10L * i))
        view.dispatchTouchEvent(event(MotionEvent.ACTION_UP, x1, y1, t, 60))
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** The text tools the pane's view opened: Android's floating ActionMode, kept by the window's decor view. */
    private fun tools(): ActionMode? {
        val decor = input.rootView
        val field = decor.javaClass.getDeclaredField("mFloatingActionMode").apply { isAccessible = true }
        return field.get(decor) as ActionMode?
    }

    private fun viewerIsOpen() = compose.onAllNodesWithTag("image-viewer").fetchSemanticsNodes().isNotEmpty()

    private fun awaitViewer() = compose.waitUntil(10_000) { viewerIsOpen() }

    /** Lets what a touch started arrive, then sees that no viewer opened. */
    private fun remainsClosed() {
        compose.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ViewConfiguration.getLongPressTimeout() + 200L))
        compose.waitForIdle()
        assertFalse("no viewer opens", viewerIsOpen())
    }

    @Test fun aFingerTapOnAnImageOpensTheViewerAndTakesNoFocusClickOrWord() {
        val view = pane()
        compose.runOnIdle { tap(view, 60f, 50f) }
        awaitViewer()
        assertEquals("", focused)
        assertEquals(emptyList<String>(), ShadowImageCore.clicks)
        assertEquals(emptyList<String>(), ShadowImageCore.words)
    }

    @Test fun aTapBesideAnImageIsThePanesOwn() {
        val view = pane()
        compose.runOnIdle { tap(view, 200f, 150f) }
        remainsClosed()
        assertEquals(listOf("a 200.0 150.0"), ShadowImageCore.clicks)
    }

    @Test fun aMouseClickOnAnImageOpensTheViewerAndTheProgramGetsNoClick() {
        val view = pane()
        compose.runOnIdle { click(view, 60f, 50f) }
        awaitViewer()
        assertEquals(emptyList<String>(), ShadowImageCore.clicks)
        assertEquals(emptyList<String>(), ShadowImageCore.words)
    }

    @Test fun aMouseClickBesideAnImageIsStillTheProgramsClick() {
        val view = pane()
        compose.runOnIdle { click(view, 200f, 150f) }
        remainsClosed()
        assertEquals(listOf("a 200.0 150.0"), ShadowImageCore.clicks)
    }

    @Test fun aDragThatStartsOnAnImageMovesThePaneAndOpensNoViewer() {
        val view = pane()
        compose.runOnIdle { drag(view, 60f, 50f, 60f, 130f) }
        remainsClosed()
        assertTrue("the drag pans the pane", ShadowImageCore.pans.isNotEmpty())
        assertEquals(emptyList<String>(), ShadowImageCore.clicks)
    }

    @Test fun aLongPressOnAnImageOffersViewImageAndSelectsNoWord() {
        val view = pane()
        val held = ViewConfiguration.getLongPressTimeout() + 100L
        compose.runOnIdle {
            hold(view, 60f, 50f, held) {
                val tools = checkNotNull(tools()) { "a long press on an image opens the text tools" }
                val item = checkNotNull(tools.menu.findItem(R.id.view_terminal_image)) { "the tools offer View image" }
                assertEquals("View image", item.title.toString())
                assertTrue("View image is the tools' first item", tools.menu.getItem(0).itemId == R.id.view_terminal_image)
                assertEquals(emptyList<String>(), ShadowImageCore.words)
            }
            // The finger left without a choice: the tools stay, and their View image opens the viewer.
            assertTrue(checkNotNull(tools()) { "the tools stay after the finger leaves" }.menu.performIdentifierAction(R.id.view_terminal_image, 0))
        }
        awaitViewer()
        assertEquals(emptyList<String>(), ShadowImageCore.words)
    }

    @Test fun aLongPressBesideAnImageSelectsTheWordAsBefore() {
        val view = pane()
        val held = ViewConfiguration.getLongPressTimeout() + 100L
        compose.runOnIdle {
            hold(view, 200f, 150f, held) {
                // The tools of a word offer no image.
                assertTrue(tools()?.menu?.findItem(R.id.view_terminal_image) == null)
            }
        }
        compose.waitForIdle()
        assertEquals(listOf("a 200.0 150.0"), ShadowImageCore.words)
        assertFalse(viewerIsOpen())
    }

    @Test fun aSecondaryClickOnAnImageOffersViewImageAndSelectsNothing() {
        val view = pane()
        compose.runOnIdle {
            click(view, 60f, 50f, MotionEvent.BUTTON_SECONDARY)
            val tools = checkNotNull(tools()) { "a secondary click opens the text tools" }
            assertTrue("View image", tools.menu.findItem(R.id.view_terminal_image).isVisible)
            assertEquals(emptyList<String>(), ShadowImageCore.words + ShadowImageCore.clicks)
            assertTrue(tools.menu.performIdentifierAction(R.id.view_terminal_image, 0))
        }
        awaitViewer()
    }
}

/**
 * The native core for [PaneImageTapTest]: as [ShadowVeloCore] where the connection needs it, and a pane that holds eight
 * images, the third (id 7) over (20, 20) to (120, 80) of its surface. A click, a word a long press selects and a pan
 * are kept; a pointer's step makes no selection.
 */
@Implements(VeloCore::class)
class ShadowImageCore {
    companion object {
        private const val IMAGE = """{"id":7,"generation":2}"""
        private const val LIST = """{"generation":3,"images":[{"id":5,"generation":1,"w":160,"h":90,"row":0},{"id":6,"generation":1,"w":160,"h":90,"row":4},""" +
            """{"id":7,"generation":2,"w":160,"h":90,"row":8},{"id":8,"generation":1,"w":160,"h":90,"row":12}]}"""

        val clicks = mutableListOf<String>()
        val words = mutableListOf<String>()
        val pans = mutableListOf<String>()

        fun reset() {
            clicks.clear()
            words.clear()
            pans.clear()
        }

        private fun over(x: Float, y: Float) = x >= 20f && x <= 120f && y >= 20f && y <= 80f

        @JvmStatic @Implementation fun __staticInitializer__() {}
        @JvmStatic @Implementation fun start(listener: CoreListener, caDirs: Array<String>, fontScaleDp: Float): Long = 1L
        @JvmStatic @Implementation fun questionPollMs(remotes: IntArray, reconnectingSince: LongArray, asking: Boolean, now: Long): Long =
            ShadowVeloCore.questionPollMs(remotes, reconnectingSince, asking, now)
        @JvmStatic @Implementation fun firstDialWaits(sshLogin: Boolean, nodeStarting: Boolean, sshReady: Boolean): Boolean =
            ShadowVeloCore.firstDialWaits(sshLogin, nodeStarting, sshReady)
        @JvmStatic @Implementation fun dialsWhenSshReady(sshLogin: Boolean, nodeStarting: Boolean): Boolean =
            ShadowVeloCore.dialsWhenSshReady(sshLogin, nodeStarting)
        @JvmStatic @Implementation fun reconnectingSince(previous: Long, status: Int, now: Long): Long =
            ShadowVeloCore.reconnectingSince(previous, status, now)

        @JvmStatic @Implementation fun panePointerSelect(core: Long, block: String, step: Int, x: Float, y: Float, clicks: Int, extend: Boolean): Int = 0
        @JvmStatic @Implementation fun paneHasSelection(core: Long, block: String): Boolean = false
        @JvmStatic @Implementation fun paneSelectionBounds(core: Long, block: String): IntArray? = null
        @JvmStatic @Implementation fun paneSelectedText(core: Long, block: String): String = ""
        @JvmStatic @Implementation fun paneClearSelection(core: Long, block: String) {}
        @JvmStatic @Implementation fun paneSelectWord(core: Long, block: String, x: Float, y: Float) {
            words += "$block $x $y"
        }
        @JvmStatic @Implementation fun paneClick(core: Long, block: String, x: Float, y: Float): Boolean {
            clicks += "$block $x $y"
            return true
        }
        @JvmStatic @Implementation fun panePan(core: Long, block: String, dxPx: Float, dyPx: Float, xPx: Float, yPx: Float) {
            pans += "$block $xPx $yPx"
        }

        @JvmStatic @Implementation fun paneImageAt(core: Long, block: String, x: Float, y: Float): String? = if (over(x, y)) IMAGE else null
        @JvmStatic @Implementation fun paneImageList(core: Long, block: String): String = LIST
        /** A 4 × 3 image for any image asked for: the width and the height, then 48 bytes. */
        @JvmStatic @Implementation fun paneImagePixels(core: Long, block: String, id: Long, generation: Long, maxSide: Int): ByteArray =
            ByteBuffer.allocate(8 + 48).order(ByteOrder.LITTLE_ENDIAN).putInt(4).putInt(3).put((id % 251).toByte()).array()
    }
}
