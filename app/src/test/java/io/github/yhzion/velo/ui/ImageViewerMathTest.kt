package io.github.yhzion.velo.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The viewer's arithmetic: how an image fits and how far it zooms, where a zoomed image may sit, and what a drag does (#1274). */
class ImageViewerMathTest {

    @Test fun anImageFitsTheSideItHasLessRoomOn() {
        // A landscape image on a narrow screen: its width is the limit.
        assertEquals(0.2075f, ImageViewerMath.fitScale(360f, 600f, 1600, 900), 0.0001f)
        // A portrait one in a short viewport: its height is.
        assertEquals(0.17f, ImageViewerMath.fitScale(360f, 300f, 900, 1600), 0.0001f)
        assertEquals(0f, ImageViewerMath.fitScale(360f, 600f, 0, 900), 0f)
        assertEquals(0f, ImageViewerMath.fitScale(0f, 600f, 100, 100), 0f)
        assertEquals(0f, ImageViewerMath.fitScale(10f, 10f, 100, 100), 0f)
    }

    @Test fun anImageZoomsUntilOneOfItsPixelsIsOneOfTheScreensAndNoFurther() {
        // 0.2075 dp per pixel on a 420 dpi screen (2.625 px per dp): 0.380952 / 0.2075 times.
        assertEquals(1.8359f, ImageViewerMath.maxZoom(0.2075f, 2.625f), 0.0005f)
        // One that already shows larger than its pixels does not zoom.
        assertEquals(1f, ImageViewerMath.maxZoom(0.5f, 2.625f), 0f)
        assertEquals(1f, ImageViewerMath.maxZoom(0.381f, 2.625f), 0.001f)
        assertEquals(1f, ImageViewerMath.maxZoom(0f, 2.625f), 0f)
        assertEquals(1f, ImageViewerMath.maxZoom(0.2f, 0f), 0f)
    }

    @Test fun theTopBarNamesTheZoomOnlyPastTheFitSize() {
        assertNull(ImageViewerMath.zoomLabel(1f, 1.8f))
        assertNull(ImageViewerMath.zoomLabel(1f, 1.02f))
        assertEquals("1.5×", ImageViewerMath.zoomLabel(1.5f, 1.8354f))
        assertEquals("1:1 · 1.8×", ImageViewerMath.zoomLabel(1.8354f, 1.8354f))
        assertEquals("1.2×", ImageViewerMath.zoomLabel(1.2f, 1.8354f))
    }

    @Test fun aDoubleTapKeepsTheTappedPointUnderTheFinger() {
        // A point 100 px right of the centre and 50 px below it, at three times the size: 200 and 100 px out.
        assertEquals(-200f to -100f, ImageViewerMath.zoomPan(100f to 50f, 3f))
        assertEquals(-0f to -0f, ImageViewerMath.zoomPan(100f to 50f, 1f))
    }

    @Test fun aZoomedImageMovesNoFurtherThanItsEdgesAndASmallerOneStaysCentred() {
        assertEquals(300f, ImageViewerMath.panLimit(1000f, 400f), 0f)
        assertEquals(0f, ImageViewerMath.panLimit(100f, 400f), 0f)
        // (A limit of 0 on an axis leaves the pan at -0.0 there, which is 0.)
        ImageViewerMath.clampPan(500f, -500f, 100f, 0f).let { assertEquals(100f, it.first, 0f); assertEquals(0f, it.second, 0f) }
        ImageViewerMath.clampPan(-500f, 500f, 100f, 0f).let { assertEquals(-100f, it.first, 0f); assertEquals(0f, it.second, 0f) }
        assertEquals(-5f to 5f, ImageViewerMath.clampPan(-5f, 5f, 100f, 10f))
    }

    @Test fun aDragChangesTheImageOnlyWhenItIsLongAndMostlySideways() {
        assertEquals(ImageViewerMath.Swipe.Next, ImageViewerMath.swipe(-60f, 5f))
        assertEquals(ImageViewerMath.Swipe.Previous, ImageViewerMath.swipe(60f, 5f))
        // Short of 48 dp.
        assertEquals(ImageViewerMath.Swipe.None, ImageViewerMath.swipe(-47.9f, 0f))
        // Long enough, but as much down as sideways.
        assertEquals(ImageViewerMath.Swipe.None, ImageViewerMath.swipe(-60f, 50f))
        assertEquals(ImageViewerMath.Swipe.Next, ImageViewerMath.swipe(-48f, 30f))
        assertEquals(ImageViewerMath.Swipe.None, ImageViewerMath.swipe(-48f, 34.4f))
    }

    @Test fun aDragDownClosesOnlyWhenItIsLongAndMostlyDown() {
        assertEquals(ImageViewerMath.Swipe.Close, ImageViewerMath.swipe(0f, 60f))
        assertEquals(ImageViewerMath.Swipe.None, ImageViewerMath.swipe(0f, 59.9f))
        assertEquals(ImageViewerMath.Swipe.Close, ImageViewerMath.swipe(30f, 80f))
        assertEquals(ImageViewerMath.Swipe.None, ImageViewerMath.swipe(60f, 70f))
        // Upwards is nothing.
        assertEquals(ImageViewerMath.Swipe.None, ImageViewerMath.swipe(0f, -200f))
    }
}
