package io.github.yhzion.velo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.theme.CloseButton
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The ring a close button draws for its notice (#997): 4dp wide at 90 % of the ink along the disc's rim, and asked
 * for as the disc draws, so a share that moves with the clock redraws the ring alone. The lone disc is drawn at a
 * density of 8, where 4dp is 32 px; the notice draws the disc at the phone's own density.
 *
 * The ring leaves twelve o'clock clockwise and what is left of the hold is its length, so a quarter gone is the
 * quarter from nine to twelve. Half past ten sits in that quarter, clear of the rounding at both ends of the arc.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h894dp-420dpi")
class NoticeRingTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)
    private var glass = Color.Unspecified
    private var ink = Color.Unspecified

    /** The ring over the disc: the ink at 90 % over the glass it draws on. */
    private val ring get() = lerp(glass, ink, 0.9f)

    private fun near(a: Color, b: Color) =
        Math.abs(a.red - b.red) <= 3f / 255f && Math.abs(a.green - b.green) <= 3f / 255f && Math.abs(a.blue - b.blue) <= 3f / 255f

    /** A lone small close button whose ring answers [share], at a density of 8. */
    private fun disc(share: () -> Float) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(8f, 1f)) {
                VeloTheme(UiSize.Medium) {
                    glass = VeloTheme.surface.glass
                    ink = VeloTheme.surface.onGlass
                    Box(Modifier.background(Color.Magenta)) {
                        CloseButton({}, Modifier.testTag("close"), contentDescription = DismissNotice, small = true, rim = share)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun discPixels() = compose.onNodeWithTag("close").captureToImage().toPixelMap()

    @Test fun theRingIsFourDpWideAtNineTenthsOfTheInk() {
        disc { 1f }
        val pixels = discPixels()
        val cy = pixels.height / 2
        // Along the disc's middle row, from its right edge inward: the ring's pixels, then the disc's glass.
        val row = (pixels.width - 1 downTo pixels.width / 2).map { pixels[it, cy] }
        val edge = row.indexOfFirst { near(it, ring) }
        assertTrue("the disc's right edge draws the ring, ${row.take(4)}", edge in 0..2)
        val wide = row.drop(edge).takeWhile { near(it, ring) }.size
        assertEquals("the ring's width in px at a density of 8, where 4dp is 32", 32f, wide.toFloat(), 2f)
        assertTrue("inward of the ring is the disc's glass, ${row[edge + wide + 1]}", near(row[edge + wide + 1], glass))
    }

    @Test fun theDiscAsksForItsRingAsItDraws() {
        val share = mutableStateOf(1f)
        disc { share.value }
        val full = discPixels()
        val cx = full.width / 2
        val cy = full.height / 2
        // The ring's own path: 20dp from the disc's middle, 160 px here.
        val path = (20 * 8f).roundToInt()
        val diag = (path / sqrt(2.0)).roundToInt()
        assertTrue("half past ten, the ring whole: ${full[cx - diag, cy - diag]}", near(full[cx - diag, cy - diag], ring))
        // The share moved and the ring followed: the disc asks for it as the ring draws (theme/Controls.kt), so the
        // disc alone redraws. These pixels measure the follow; the redraw scope is the draw-time read in the code.
        share.value = 0.75f
        compose.waitForIdle()
        val drained = discPixels()
        assertTrue("three o'clock still ringed: ${drained[cx + path, cy]}", near(drained[cx + path, cy], ring))
        assertTrue("a quarter gone, half past ten is the disc's glass: ${drained[cx - diag, cy - diag]}",
            near(drained[cx - diag, cy - diag], glass))
    }

    @Test fun aNoticeHandsItsRingToTheCloseDisc() {
        val share = mutableStateOf(1f)
        var px = 1f
        compose.setContent {
            px = LocalDensity.current.density
            VeloTheme(UiSize.Medium) {
                glass = VeloTheme.surface.glass
                ink = VeloTheme.surface.onGlass
                Box(Modifier.background(Color.Magenta)) {
                    NoticeRow(Modifier.testTag("notice"), "Closed notes", "Undo Close", live = false, onDismiss = {}, ring = { share.value }) {}
                }
            }
        }
        compose.waitForIdle()
        val notice = compose.onNodeWithTag("notice")
        val disc = compose.onNodeWithContentDescription(DismissNotice).fetchSemanticsNode()
        val at = notice.fetchSemanticsNode()
        val cx = (disc.positionInRoot.x - at.positionInRoot.x + disc.size.width / 2f).roundToInt()
        val cy = (disc.positionInRoot.y - at.positionInRoot.y + disc.size.height / 2f).roundToInt()
        val path = (20 * px).roundToInt()
        val diag = (path / sqrt(2.0)).roundToInt()
        val full = notice.captureToImage().toPixelMap()
        assertTrue("half past ten, the ring whole: ${full[cx - diag, cy - diag]}", near(full[cx - diag, cy - diag], ring))
        assertTrue("three o'clock, the ring whole: ${full[cx + path, cy]}", near(full[cx + path, cy], ring))
        share.value = 0.75f
        compose.waitForIdle()
        val drained = notice.captureToImage().toPixelMap()
        assertTrue("three o'clock still ringed: ${drained[cx + path, cy]}", near(drained[cx + path, cy], ring))
        assertTrue("a quarter gone, half past ten is the capsule's glass: ${drained[cx - diag, cy - diag]}",
            near(drained[cx - diag, cy - diag], glass))
    }
}
