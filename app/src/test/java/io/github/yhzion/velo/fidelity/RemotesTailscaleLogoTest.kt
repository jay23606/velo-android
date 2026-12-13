package io.github.yhzion.velo.fidelity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import io.github.yhzion.velo.TailnetState
import io.github.yhzion.velo.ui.SettingsCategory
import io.github.yhzion.velo.ui.SettingsPanel
import io.github.yhzion.velo.ui.SettingsRoute
import io.github.yhzion.velo.ui.theme.OverlayLayer
import io.github.yhzion.velo.ui.theme.OverlayLayerBox
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Remotes page's Tailscale row draws Tailscale's logo whether Velo's node runs or not; the status line tells which. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h894dp-420dpi")
class RemotesTailscaleLogoTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    @Test fun theRowShowsTheSameLogoWhenTheNodeRunsAndWhenItIsOff() {
        var running by mutableStateOf(true)
        compose.setContent {
            val context = LocalContext.current
            val state = if (running) TailnetState.Running("velo-phone", listOf("100.101.12.7")) else TailnetState.Off
            // A new host for each state: the fake's state is a plain field, so the page is drawn afresh.
            val host = remember(running) { FakeSettingsHost(context).apply { tailnetState = state } }
            val layer = remember { OverlayLayer() }
            VeloTheme(UiSize.Medium) {
                OverlayLayerBox(layer, Modifier.fillMaxSize().background(Color.Black)) {
                    SettingsPanel(host, onClose = {}, start = SettingsRoute(SettingsCategory.Remotes))
                }
            }
        }
        val on = logoPixels()
        running = false
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        val off = logoPixels()
        assertEquals(on.width, off.width)
        assertEquals(on.height, off.height)
        // A longer status can wrap. Moving the centred logo changes the rasteriser's dithering
        // by one RGB level. Compare every pixel in place with exact alpha and no spatial tolerance.
        var painted = false
        val channels = intArrayOf(16, 8, 0)
        for (y in 0 until on.height) for (x in 0 until on.width) {
            val a = on[x, y].toArgb()
            val b = off[x, y].toArgb()
            if (a != on[0, 0].toArgb()) painted = true
            assertEquals("alpha at $x,$y", a ushr 24, b ushr 24)
            for (shift in channels) {
                val delta = abs((a ushr shift and 255) - (b ushr shift and 255))
                assertTrue("logo at $x,$y changed by $delta levels", delta <= 1)
            }
        }
        assertTrue("the logo draws nothing", painted)
    }

    private fun logoPixels(): PixelMap =
        compose.onNodeWithTag("remotes-tailscale-logo", useUnmergedTree = true)
            .assertIsDisplayed().captureToImage().toPixelMap()
}
