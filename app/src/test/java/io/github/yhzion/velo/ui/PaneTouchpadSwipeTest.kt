package io.github.yhzion.velo.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.descendants
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.core.LayoutNode
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.core.WindowInfo
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.rememberFakeConnection
import io.github.yhzion.velo.ui.theme.VeloTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A two-finger scroll on a keyboard cover reaches a pane as a synthetic single-pointer swipe, not as a
 * finger: the source is a mouse, the pointer is a finger, no button is held, the event is flagged as a
 * generated gesture and classified as a two-finger swipe, and the gesture-scroll axes carry the movement.
 * Such a swipe must scroll the pane, as a finger's drag with the same geometry does. Today the mouse
 * source traps it in pointer selection, so the first test below is the reproduction: it fails until the
 * swipe is routed to a pan. The second test is the control, a plain finger, and passes already.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class PaneTouchpadSwipeTest {
    private val compose = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private var focused by mutableStateOf("a")
    private var preview by mutableStateOf(false)
    private lateinit var input: TerminalInputView
    private lateinit var conn: HostConnection

    @Before
    fun clear() {
        ShadowVeloCore.pans.clear()
        ShadowVeloCore.pointerScrolls.clear()
        ShadowVeloCore.commands.clear()
    }

    /** A tab split in two, `a` beside `b`, with `a` taking the keys; the panes' views in that order. */
    private fun panes(): List<PaneSurfaceView> {
        val window = WindowInfo(
            "w",
            layout = LayoutNode(dir = "row", first = LayoutNode(block = "a"), second = LayoutNode(block = "b"))
        )
        compose.setContent {
            conn = rememberFakeConnection(UiState())
            val context = LocalContext.current
            input = remember { TerminalInputView(context).apply { workspaceAcceptsInput = true } }
            VeloTheme {
                Box {
                    AndroidView({ input }, Modifier.size(1.dp))
                    WindowPanes(
                        conn, window, focused, 4.dp, 4.dp, input, preview = preview, controls = true,
                        haptics = false, handles = null, returning = emptySet(), focusMark = { 1f },
                        onFinger = {}, onFocus = { focused = it })
                }
            }
        }
        return compose.runOnIdle {
            val views =
                (input.rootView as ViewGroup).descendants.filterIsInstance<PaneSurfaceView>().sortedBy { it.block }
                    .toList()
            // Robolectric lays out the SurfaceViews without delivering the native surface callback.
            views.forEach { it.surfaceChanged(it.holder, android.graphics.PixelFormat.OPAQUE, it.width, it.height) }
            ShadowVeloCore.commands.clear()
            views
        }
    }

    /**
     * One pointer of [action] at (30, [y]) of a view, [at] ms after [since], through the
     * classification-bearing [MotionEvent.obtain] overload: a finger with no button held, from [source],
     * with [flags] and [classification]; when [gestureAxes], the gesture-scroll axes carry the move
     * ([gestureY] of the step, in the y direction only).
     */
    private fun swipeEvent(
        action: Int, y: Float, since: Long, at: Long, source: Int, flags: Int, classification: Int,
        gestureAxes: Boolean, gestureY: Float,
    ): MotionEvent {
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val coords = MotionEvent.PointerCoords().apply {
            this.x = 30f
            this.y = y
            if (gestureAxes) {
                setAxisValue(MotionEvent.AXIS_GESTURE_SCROLL_X_DISTANCE, 0f)
                setAxisValue(MotionEvent.AXIS_GESTURE_SCROLL_Y_DISTANCE, gestureY)
            }
        }
        return MotionEvent.obtain(
            since,
            since + at,
            action,
            1,
            arrayOf(props),
            arrayOf(coords),
            0,
            0,
            1f,
            1f,
            1,
            0,
            source,
            0,
            flags,
            classification
        )!!
    }

    /**
     * A single-pointer swipe over [view] from y = 40 to y = 280 in five moves 16 ms apart, then let go,
     * as a [source] pointer with the given [flags] and [classification] and, when [gestureAxes], the
     * gesture-scroll axes set to each step's 48 px move.
     */
    private fun swipe(view: PaneSurfaceView, source: Int, classification: Int, flags: Int, gestureAxes: Boolean) {
        val t = SystemClock.uptimeMillis()
        view.dispatchTouchEvent(
            swipeEvent(
                MotionEvent.ACTION_DOWN,
                40f,
                t,
                0,
                source,
                flags,
                classification,
                gestureAxes,
                0f
            )
        )
        for (i in 1..5) {
            view.dispatchTouchEvent(
                swipeEvent(
                    MotionEvent.ACTION_MOVE,
                    40f + 48f * i,
                    t,
                    16L * i,
                    source,
                    flags,
                    classification,
                    gestureAxes,
                    if (gestureAxes) 48f else 0f
                )
            )
        }
        view.dispatchTouchEvent(
            swipeEvent(
                MotionEvent.ACTION_UP,
                280f,
                t,
                96,
                source,
                flags,
                classification,
                gestureAxes,
                0f
            )
        )
    }

    @Test
    fun aTwoFingerSwipeReportedAsAMousePansThePane() {
        val (_, b) = panes()
        compose.runOnIdle {
            swipe(
                b,
                InputDevice.SOURCE_MOUSE,
                MotionEvent.CLASSIFICATION_TWO_FINGER_SWIPE,
                // MotionEvent.FLAG_IS_GENERATED_GESTURE is @hide; android.os.MotionEventFlag.IS_GENERATED_GESTURE = 0x8.
                0x8,
                gestureAxes = true
            )
            assertTrue(
                "a two-finger swipe pans the pane, as a pointer scroll or a finger pan",
                (ShadowVeloCore.pans + ShadowVeloCore.pointerScrolls).isNotEmpty()
            )
        }
    }

    @Test
    fun aFingerDragWithTheSameGeometryPansAndIsNoPointerScroll() {
        val (_, b) = panes()
        compose.runOnIdle {
            swipe(b, InputDevice.SOURCE_TOUCHSCREEN, MotionEvent.CLASSIFICATION_NONE, 0, gestureAxes = false)
            assertTrue("the same drag as a finger pans", ShadowVeloCore.pans.isNotEmpty())
            assertEquals(emptyList<String>(), ShadowVeloCore.pointerScrolls)
        }
    }
}
