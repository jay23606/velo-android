package io.github.yhzion.velo.ui

import android.graphics.Bitmap
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * One image a terminal program drew in a pane with the Kitty graphics protocol (#1274), as the core names it
 * ([HostConnection.imageAt], [HostConnection.imageList]): the id the program gave it or the terminal chose, and the
 * generation of its pixels. A deleted and re-sent id has another generation, so it is another image. An id is a Long:
 * the terminal numbers the images a program gave no id (chafa, timg) from 2147483647 up, past what an Int holds.
 */
@Serializable
internal data class TerminalImage(val id: Long, val generation: Long) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String?): TerminalImage? =
            if (text.isNullOrEmpty()) null else runCatching { json.decodeFromString<TerminalImage>(text) }.getOrNull()
    }
}

/** One image of a pane's list: the image, the size of its pixels in px, and the row of the document it sits on. */
@Serializable
internal data class TerminalImageEntry(val id: Long, val generation: Long, val w: Int, val h: Int, val row: Long = 0) {
    val image: TerminalImage get() = TerminalImage(id, generation)
}

/**
 * A pane's images in the viewer's order, with the generation of the terminal's storage: it changes whenever the images
 * may have ([HostConnection.imageList]).
 */
@Serializable
internal data class TerminalImageList(val generation: Long = 0, val images: List<TerminalImageEntry> = emptyList()) {
    /** Where [image] stands in the list; -1 when the list does not hold it. */
    fun indexOf(image: TerminalImage): Int =
        images.indexOfFirst { it.id == image.id && it.generation == image.generation }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        val Empty = TerminalImageList()

        /** The list a core answer names; [Empty] for no answer or one of another shape. */
        fun parse(text: String?): TerminalImageList =
            if (text.isNullOrEmpty()) Empty else runCatching { json.decodeFromString<TerminalImageList>(text) }.getOrDefault(
                Empty
            )
    }
}

/**
 * The pixels of one image as the core gives them ([HostConnection.imagePixels]): [w] × [h] of RGBA from [offset] of
 * [bytes], each color beside its alpha as the program sent it.
 */
internal class TerminalImagePixels(val w: Int, val h: Int, val bytes: ByteArray, val offset: Int) {
    /**
     * The pixels as a new ARGB_8888 bitmap, a strip of rows at a time: the largest image is 32 MB, and the colors it
     * becomes are at most [STRIP_PIXELS] at once, not a second copy of it. Android multiplies each color with its alpha.
     */
    fun bitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val rows = maxOf(1, STRIP_PIXELS / w)
        val colors = IntArray(minOf(rows, h) * w)
        var from = offset
        var y = 0
        while (y < h) {
            val n = minOf(rows, h - y)
            for (at in 0 until n * w) {
                colors[at] = (bytes[from + 3].toInt() and 255 shl 24) or (bytes[from].toInt() and 255 shl 16) or
                        (bytes[from + 1].toInt() and 255 shl 8) or (bytes[from + 2].toInt() and 255)
                from += 4
            }
            bitmap.setPixels(colors, 0, w, 0, y, w, n)
            y += n
        }
        return bitmap
    }

    companion object {
        /** The eight bytes the size takes: the width and the height as little-endian u32. */
        const val HEADER_BYTES = 8

        /** How many pixels are colors at a time as a bitmap is made ([bitmap]): 4 MB, whatever the image's size. */
        const val STRIP_PIXELS = 1 shl 20

        /** What [bytes] hold, or null when they are not one whole image: too short, of no size, or not 4 bytes per pixel. */
        fun parse(bytes: ByteArray?): TerminalImagePixels? {
            if (bytes == null || bytes.size < HEADER_BYTES) return null
            val head = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val w = head.int
            val h = head.int
            if (w <= 0 || h <= 0) return null
            val expected = HEADER_BYTES + w.toLong() * h * 4L
            if (expected != bytes.size.toLong()) return null
            return TerminalImagePixels(w, h, bytes, HEADER_BYTES)
        }
    }
}

/** The viewer's sizes and thresholds, in dp, and the arithmetic of fitting, zooming and swiping; plain, for its tests. */
internal object ImageViewerMath {
    /** The top bar: the image's position and the close button. */
    const val TOP_BAR_DP = 66f

    /** The filmstrip under the image. */
    const val FILMSTRIP_DP = 104f

    /** Free space around a fitted image. */
    const val FIT_PADDING_DP = 14f

    /** A drag at the fit size moves to the previous or the next image from this far, as long as it is mostly sideways. */
    const val SWIPE_DP = 48f

    /** A drag downwards at the fit size closes the viewer from this far, as long as it is mostly vertical. */
    const val CLOSE_SWIPE_DP = 60f

    /** How many times longer a swipe is on its main axis than on the other one. */
    const val SWIPE_RATIO = 1.4f
    const val THUMB_DP = 50
    const val THUMB_GAP_DP = 7

    /** The image shown large is at most this on either side, in px. */
    const val MAX_SIDE_PX = 4096

    /** A thumbnail is at most this on either side, in px. */
    const val THUMB_SIDE_PX = 128

    /** Up to this far over the fit size an image is taken to be at it. */
    const val AT_FIT = 1.03f

    /** How much one press of the keyboard's zoom keys changes an image's size by. */
    const val KEY_ZOOM_STEP = 1.25f

    /** What a drag at the fit size does: nothing, the previous image, the next one, or closing the viewer. */
    enum class Swipe { None, Previous, Next, Close }

    /** How large an image of [srcW] × [srcH] px shows to fit a viewport of [viewportW] × [viewportH] dp: dp per source pixel. */
    fun fitScale(viewportW: Float, viewportH: Float, srcW: Int, srcH: Int): Float {
        if (srcW <= 0 || srcH <= 0 || viewportW <= 0f || viewportH <= 0f) return 0f
        val roomW = max(0f, viewportW - 2 * FIT_PADDING_DP)
        val roomH = max(0f, viewportH - 2 * FIT_PADDING_DP)
        return minOf(roomW / srcW, roomH / srcH)
    }

    /**
     * How many times an image can be zoomed over the size it fits at: until one source pixel is one physical pixel, which
     * is 1 / [density] dp. Never below 1: an image that fits larger than its pixels does not zoom.
     */
    fun maxZoom(fit: Float, density: Float): Float {
        if (fit <= 0f || density <= 0f) return 1f
        return max(1f, 1f / density / fit)
    }

    /** Whether [zoom] is past the fit size. */
    private fun zoomed(zoom: Float, maxZoom: Float): Boolean = zoom > 1f && maxZoom > AT_FIT

    /** What the top bar says of a [zoom]: nothing at the fit size, the factor, and at the most also that it is 1:1. */
    fun zoomLabel(zoom: Float, maxZoom: Float): String? {
        if (!zoomed(zoom, maxZoom)) return null
        val times = String.format(java.util.Locale.ROOT, "%.1f×", zoom)
        return if (zoom >= maxZoom - 0.05f) "1:1 · $times" else times
    }

    /** The pan in px that keeps the point [tapFromCentre] px from the viewport's centre under the finger when [zoom] is left. */
    fun zoomPan(tapFromCentre: Pair<Float, Float>, zoom: Float): Pair<Float, Float> =
        -(tapFromCentre.first * (zoom - 1f)) to -(tapFromCentre.second * (zoom - 1f))

    /**
     * The pan in px that shows all there is of an image: an image as large as the viewport or larger on an axis moves no
     * further than its edges ([limitX] and [limitY], half its overflow), and a smaller one stays centred on that axis.
     */
    fun clampPan(x: Float, y: Float, limitX: Float, limitY: Float): Pair<Float, Float> =
        x.coerceIn(-limitX, limitX) to y.coerceIn(-limitY, limitY)

    /** Half the overflow of an image of [imagePx] over a viewport of [viewportPx] on an axis, 0 when it does not overflow. */
    fun panLimit(imagePx: Float, viewportPx: Float): Float = max(0f, (imagePx - viewportPx) / 2f)

    /** What a drag of ([dx], [dy]) dp does at the fit size. */
    fun swipe(dx: Float, dy: Float): Swipe {
        val sideways = kotlin.math.abs(dx)
        val down = kotlin.math.abs(dy)
        if (sideways >= SWIPE_DP && sideways > down * SWIPE_RATIO) return if (dx < 0f) Swipe.Next else Swipe.Previous
        if (dy >= CLOSE_SWIPE_DP && dy > sideways * SWIPE_RATIO) return Swipe.Close
        return Swipe.None
    }
}
