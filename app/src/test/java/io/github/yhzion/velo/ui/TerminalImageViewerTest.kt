package io.github.yhzion.velo.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.rememberFakeConnection
import io.github.yhzion.velo.ui.theme.VeloTheme
import org.junit.After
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
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The viewer of a pane's images (#1274), over the core's stand-in: it opens on the image that was tapped, third of eight,
 * moves with its arrows and its filmstrip, swipes and double taps as the design says, and closes by its button, by a
 * swipe down, and when there is nothing left to show.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage], qualifiers = "w393dp-h894dp-420dpi")
class TerminalImageViewerTest {
    private val compose = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    /** How many times the viewer asked to close. */
    private var closed = 0

    /** Whether the screen still composes the viewer: as a pane stops showing it once it asked to close. */
    private var showing by mutableStateOf(true)

    @Before
    fun images() {
        ShadowVeloCore.imageList = LIST
        ShadowVeloCore.imagePixels = ::pixels
    }

    @After
    fun clear() {
        ShadowVeloCore.imageList = null
        ShadowVeloCore.imagePixels = null
    }

    /** Eight images, ids 11 to 18, the third (id 13) the one a tap opens. */
    private fun show(start: TerminalImage = image(2)) {
        showing = true
        compose.setContent {
            val conn = rememberFakeConnection(UiState())
            VeloTheme { if (showing) TerminalImageViewer(conn, "a", start) { closed++; showing = false } }
        }
        compose.waitForIdle()
    }

    private fun awaitShown() =
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("image-shown").fetchSemanticsNodes().isNotEmpty() }

    private fun position() =
        compose.onNodeWithTag("image-position").fetchSemanticsNode().config[SemanticsProperties.Text].first().text

    private fun swipeViewport(dx: Float, dy: Float) = compose.onNodeWithTag("image-viewport")
        .performTouchInput {
            swipe(
                start = center - Offset(dx / 2, dy / 2),
                end = center + Offset(dx / 2, dy / 2),
                durationMillis = 300
            )
        }

    @Test
    fun itOpensOnTheTappedImageAndSaysWhereItStands() {
        show()
        awaitShown()
        compose.onNodeWithTag("image-position").assertTextEquals("3 / 8")
        compose.onNodeWithContentDescription("Image 3 of 8").assertExists()
        compose.onNodeWithContentDescription("Image 3, shown").assertExists()
        compose.onNodeWithContentDescription("Close image viewer").assertExists()
        // The image was asked for whole and the thumbnails small.
        assertTrue(ShadowVeloCore.imageSides.contains(ImageViewerMath.MAX_SIDE_PX))
        assertTrue(ImageViewerMath.THUMB_SIDE_PX in ShadowVeloCore.imageSides)
    }

    @Test
    fun theArrowsMoveThroughTheListAndStopAtItsEnds() {
        show()
        awaitShown()
        compose.onNodeWithContentDescription("Next image").performClick()
        compose.waitForIdle()
        assertEquals("4 / 8", position())
        compose.onNodeWithContentDescription("Previous image").performClick()
        compose.onNodeWithContentDescription("Previous image").performClick()
        compose.onNodeWithContentDescription("Previous image").performClick()
        compose.waitForIdle()
        assertEquals("1 / 8", position())
        compose.onNodeWithTag("image-previous").assertIsNotEnabled()
        for (i in 0..8) compose.onNodeWithContentDescription("Next image").performClick()
        compose.waitForIdle()
        assertEquals("8 / 8", position())
        compose.onNodeWithTag("image-next").assertIsNotEnabled()
    }

    @Test
    fun aThumbnailShowsItsImage() {
        show()
        awaitShown()
        compose.onNodeWithTag("image-filmstrip").performScrollToIndex(6)
        compose.onNodeWithTag("image-thumb-6").performClick()
        compose.waitForIdle()
        assertEquals("7 / 8", position())
        compose.onNodeWithTag("image-filmstrip").performScrollToIndex(2)
        compose.onNodeWithTag("image-thumb-2").performClick()
        compose.waitForIdle()
        assertEquals("3 / 8", position())
    }

    @Test
    fun aSwipeDownClosesTheViewerAndAShortOneDoesNot() {
        show()
        awaitShown()
        swipeViewport(0f, 80f)
        compose.waitForIdle()
        assertEquals(0, closed)
        swipeViewport(60f, 500f)
        compose.waitForIdle()
        assertEquals(1, closed)
    }

    @Test
    fun theCloseButtonClosesTheViewer() {
        show()
        awaitShown()
        compose.onNodeWithContentDescription("Close image viewer").performClick()
        compose.waitForIdle()
        assertEquals(1, closed)
        compose.onNodeWithTag("image-viewer").assertDoesNotExist()
    }

    @Test
    fun aSidewaysSwipeAtTheFitSizeChangesTheImageAndStopsAtTheEnds() {
        show()
        awaitShown()
        swipeViewport(-420f, 0f)
        compose.waitForIdle()
        assertEquals("4 / 8", position())
        swipeViewport(420f, 0f)
        compose.waitForIdle()
        assertEquals("3 / 8", position())
        // Too short to be a swipe.
        swipeViewport(-90f, 0f)
        compose.waitForIdle()
        assertEquals("3 / 8", position())
        // To the first image, where a swipe further back changes nothing.
        compose.onNodeWithTag("image-thumb-0").performClick()
        compose.waitForIdle()
        assertEquals("1 / 8", position())
        swipeViewport(420f, 0f)
        compose.waitForIdle()
        assertEquals("1 / 8", position())
    }

    @Test
    fun aDoubleTapZoomsToOneToOneAndBackAndAZoomedImagePansInsteadOfChanging() {
        show()
        awaitShown()
        compose.onNodeWithTag("image-zoom").assertDoesNotExist()
        compose.onNodeWithTag("image-viewport").performTouchInput { doubleClick() }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("image-zoom").fetchSemanticsNodes().isNotEmpty() }
        // A double tap goes all the way to 1:1.
        compose.onNodeWithText("1:1 · ", substring = true).assertExists()
        // A finger on a zoomed image pans it; the image stays.
        swipeViewport(-420f, 0f)
        compose.waitForIdle()
        assertEquals("3 / 8", position())
        compose.onNodeWithTag("image-zoom").assertExists()
        // A second double tap is back to the fit size.
        compose.onNodeWithTag("image-viewport").performTouchInput { doubleClick() }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("image-zoom").fetchSemanticsNodes().isEmpty() }
        swipeViewport(-420f, 0f)
        compose.waitForIdle()
        assertEquals("4 / 8", position())
    }

    @Test
    fun eachImageStartsFittedAgain() {
        show()
        awaitShown()
        compose.onNodeWithTag("image-viewport").performTouchInput { doubleClick() }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("image-zoom").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Next image").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("image-zoom").assertDoesNotExist()
        assertEquals("4 / 8", position())
    }

    @Test
    fun anImageTheTerminalLetGoOfBeforeTheViewerOpenedOpensNothing() {
        ShadowVeloCore.imagePixels = { id -> if (id == 13L) null else pixels(id) }
        show()
        compose.waitUntil(10_000) { closed > 0 }
        compose.waitForIdle()
        compose.onNodeWithTag("image-viewer").assertDoesNotExist()
    }

    @Test
    fun aSwipeToAnImageTheTerminalNoLongerHoldsSkipsItAndShowsTheNextOne() {
        ShadowVeloCore.imagePixels = { id -> if (id == 13L) null else pixels(id) }
        show(start = image(1))
        awaitShown()
        assertEquals("2 / 8", position())
        swipeViewport(-420f, 0f)
        // The image after it stands where the third one did, so it is the third of the seven left.
        compose.waitUntil(10_000) {
            position() == "3 / 7" && compose.onAllNodesWithTag("image-shown").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun theKeyboardZoomsInStepsAndEscapeCloses() {
        show()
        awaitShown()
        compose.onNodeWithTag("image-zoom").assertDoesNotExist()
        // + and - change the size by a quarter, and - takes back what + gave.
        compose.onNodeWithTag("image-viewer").performKeyInput { pressKey(Key.Equals) }
        compose.waitForIdle()
        compose.onNodeWithText("1.3×").assertExists()
        compose.onNodeWithTag("image-viewer").performKeyInput { pressKey(Key.Minus) }
        compose.waitForIdle()
        compose.onNodeWithTag("image-zoom").assertDoesNotExist()
        compose.onNodeWithTag("image-viewer").performKeyInput { pressKey(Key.Plus) }
        compose.waitForIdle()
        compose.onNodeWithText("1.3×").assertExists()
        compose.onNodeWithTag("image-viewer").performKeyInput { pressKey(Key.Plus) }
        compose.waitForIdle()
        // Two steps.
        compose.onNodeWithText("1.6×").assertExists()
        compose.onNodeWithTag("image-viewer").performKeyInput { pressKey(Key.Minus) }
        compose.waitForIdle()
        compose.onNodeWithText("1.3×").assertExists()
        compose.onNodeWithTag("image-viewer").performKeyInput { pressKey(Key.Escape) }
        compose.waitForIdle()
        assertEquals(1, closed)
    }

    @Test
    fun withNothingLeftToShowTheViewerCloses() {
        ShadowVeloCore.imagePixels = { null }
        show()
        compose.waitUntil(10_000) { closed > 0 }
        compose.waitForIdle()
        compose.onNodeWithTag("image-viewer").assertDoesNotExist()
    }

    @Test
    fun anImageTheListDoesNotHoldOpensNoViewer() {
        ShadowVeloCore.imageList = LIST
        show(start = TerminalImage(99L, 1))
        compose.waitUntil(10_000) { closed > 0 }
        compose.waitForIdle()
        compose.onNodeWithTag("image-viewer").assertDoesNotExist()
    }

    @Test
    fun theStateReadsTheListShowsTheImageAndReadsEveryThumbnail() = kotlinx.coroutines.runBlocking {
        assertEquals(LIST, 8, TerminalImageList.parse(LIST).images.size)
        val state = TerminalImageViewerState(
            list = { TerminalImageList.parse(LIST) },
            pixels = { image, _ -> pixels(image.id) },
            io = kotlinx.coroutines.Dispatchers.Unconfined
        )
        assertTrue(state.open(image(2)))
        assertEquals(2, state.index)
        assertTrue(state.show())
        assertEquals(4 to 3, checkNotNull(state.bitmap).let { it.width to it.height })
        state.thumbnails()
        assertEquals(8, state.thumbs.size)
        state.clear()
        assertEquals(0, state.thumbs.size)
        assertEquals(null, state.bitmap)
    }

    companion object {
        private const val GENERATION = 1L

        /** Eight images of 3200 × 1800 px, ids 11 to 18: on a 420 dpi screen each zooms to 1:1 from a third of that. */
        private val LIST =
            """{"generation":4,"images":[${(11..18).joinToString(",") { """{"id":$it,"generation":$GENERATION,"w":3200,"h":1800,"row":${it - 11}}""" }}]}"""

        private fun image(index: Int) = TerminalImage(11L + index, GENERATION)

        /** A 4 × 3 image: the width and the height, then 48 bytes. */
        private fun pixels(id: Long): ByteArray =
            ByteBuffer.allocate(8 + 48).order(ByteOrder.LITTLE_ENDIAN).putInt(4).putInt(3).put((id % 251).toByte())
                .array()
    }
}
