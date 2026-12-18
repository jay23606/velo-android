package io.github.yhzion.velo.ui

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.view.descendants
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.core.LayoutNode
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.TabInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.core.WindowInfo
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.fakeConnection
import io.github.yhzion.velo.ui.theme.VeloPalettes
import io.github.yhzion.velo.ui.theme.VeloTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** The overview keeps the input pane's fading outline while it turns the shown tab into a preview card. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h894dp-420dpi", shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class OverviewOutlineTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)
    private var conn: HostConnection? = null
    private lateinit var overview: OverviewState
    private lateinit var root: View

    private val layout = LayoutNode(dir = "row", first = LayoutNode(block = "block:a"), second = LayoutNode(block = "block:b"))
    private val window = WindowInfo("w1", label = "w1", layout = layout)
    private val state = UiState(status = "connected", server = "one",
        sessions = listOf(SessionInfo("s", "session", listOf(
            TabInfo("w1", label = "w1", panes = 2, terminalBlocks = listOf("block:a", "block:b"),
                program = "zsh", cwd = "~/src", block = "block:b", active = true, layout = layout)))),
        session = "s", windows = listOf(window), window = "w1", focused = "block:b")

    @Before fun forget() {
        ShadowVeloCore.commands.clear()
    }

    @After fun destroy() {
        conn?.destroy()
        ShadowVeloCore.commands.clear()
    }

    private fun settle(ms: Long = 700) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(ms)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        compose.waitForIdle()
    }

    private fun stage() {
        val c = fakeConnection(ApplicationProvider.getApplicationContext(), state).also { conn = it }
        compose.setContent {
            val context = LocalContext.current
            root = LocalView.current
            val input = remember(context) { TerminalInputView(context) }
            overview = rememberOverviewState(c, remember { OverviewCarry() }) {}
            VeloTheme(colors = VeloPalettes.dark) {
                Box(Modifier.fillMaxSize()) {
                    val now = c.state
                    val selected = shownWindow(now)
                    val strip = remember {
                        StripSource(remotes = { emptyList() }, showElsewhere = { _, _ -> }, rename = { _, _ -> }, close = { _, _ -> })
                    }
                    if (selected != null) TabStage(c, now, selected, overview, now.focused, VeloTheme.sizes.gap, VeloTheme.radii.pane, input,
                        controls = true, haptics = false, handles = null, strip = strip, onFocus = {}, onDismiss = {}, onMoved = { _, _, _ -> },
                        grid = false, fontSize = 13f)
                }
            }
        }
        settle()
    }

    /** Pixels of the stage's picture near [expected] (ARGB). */
    private fun countNear(expected: Int, tolerance: Int = 3): Int {
        val buffer = compose.onNodeWithTag("overview-stage").captureToImage().toPixelMap().buffer
        val r = (expected shr 16) and 0xFF
        val g = (expected shr 8) and 0xFF
        val b = expected and 0xFF
        val a = (expected ushr 24) and 0xFF
        return buffer.count { argb ->
            kotlin.math.abs(((argb shr 16) and 0xFF) - r) <= tolerance &&
                kotlin.math.abs(((argb shr 8) and 0xFF) - g) <= tolerance &&
                kotlin.math.abs((argb and 0xFF) - b) <= tolerance &&
                kotlin.math.abs(((argb ushr 24) and 0xFF) - a) <= tolerance
        }
    }

    @Test fun theInputPaneOutlineFadesWithTheOverviewInsteadOfVanishing() {
        stage()
        val backdrop = VeloPalettes.dark.backdrop.surface
        val focusColor = VeloPalettes.dark.paneFocus.compositeOver(backdrop)
        val full = focusColor.toArgb()
        val half = focusColor.copy(alpha = 0.5f).compositeOver(backdrop).toArgb()
        assertTrue("the workspace shows the input outline", countNear(full) > 100)
        compose.runOnIdle { overview.follow(0.5f) }
        settle()
        assertEquals(0.5f, overview.progress, 0.001f)
        assertTrue("the opening overview keeps the fading outline", countNear(half) > 100)
        compose.runOnIdle { overview.follow(1f) }
        settle()
        assertEquals(1f, overview.progress, 0.001f)
        compose.runOnIdle { overview.follow(0.5f) }
        settle()
        assertTrue("the closing overview keeps the fading outline", countNear(half) > 100)
    }

    /** The fading outline is drawn on the overview's card only: that card never takes input or reads as selected. */
    @Test fun theFadingOutlineNeverMakesTheOverviewCardTakeInput() {
        stage()
        fun surfaces() = compose.runOnIdle {
            (root.rootView as ViewGroup).descendants.filterIsInstance<PaneSurfaceView>().toList()
        }
        val workspace = surfaces()
        assertEquals("block:b", workspace.single { it.inputTarget }.block)
        compose.runOnIdle { overview.follow(0.5f) }
        settle()
        val cards = surfaces()
        assertTrue("the opening overview draws its cards' panes", cards.isNotEmpty())
        compose.runOnIdle {
            for (surface in cards) {
                assertFalse("${surface.block} takes no input in the overview", surface.inputTarget)
                assertFalse("${surface.block} is not selected in the overview", surface.createAccessibilityNodeInfo().isSelected)
            }
        }
    }
}
