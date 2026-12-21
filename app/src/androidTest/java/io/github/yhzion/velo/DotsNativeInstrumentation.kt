package io.github.yhzion.velo

import android.app.Activity
import android.app.Instrumentation
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Bundle
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.max

/**
 * The core's drawing of the live caption's working dots on a real device (#1253): [DotsNative] draws on a surface this
 * test reads back, an `ImageReader`'s, so no screen is touched.
 *
 * On a 32 x 8 px surface the dots' centres are at x 4, 16 and 28, and the gaps between them at x 10 and 22. Each dot is
 * white at an alpha from 0.45 to 1 over opaque blue: a pixel of a dot has blue 255, red equal to green, and red from
 * 115 (white at 45%) to 255; a gap is the backdrop. Over one cycle of the wave each dot is lit and each rests, and a
 * frame has the light on one dot while another rests. Then the colours change under the drawing and it takes them, and
 * after [DotsNative.stop] the surface takes no frame.
 *
 * `adb shell am instrument -w io.github.yhzion.velo.test/io.github.yhzion.velo.DotsNativeInstrumentation`
 */
class DotsNativeInstrumentation : Instrumentation() {

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val report = StringBuilder()
        val result = runCatching { check(report) }
        finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED, Bundle().apply {
            putString("dots", result.exceptionOrNull()?.let { "$it\n$report" } ?: "Dots check passed\n$report")
        })
    }

    private fun check(report: StringBuilder) {
        // A handle of 0 is nothing to the core.
        DotsNative.colours(0L, WHITE, BLUE)
        DotsNative.stop(0L)
        val reader = ImageReader.newInstance(WIDTH, HEIGHT, PixelFormat.RGBA_8888, 4)
        try {
            val handle = DotsNative.start(reader.surface, STEP_MS, INTERVAL_MS, WHITE, BLUE)
            check(handle != 0L) { "the core did not start on the surface" }
            try {
                val frames = frames(reader, 900)
                check(frames.size >= 10) { "${frames.size} frames in 900 ms: the surface took too few to show the wave" }
                val lit = IntArray(3)
                val rest = BooleanArray(3)
                for (frame in frames) {
                    for (gap in 0..1) check(frame[3 + gap] == BLUE) {
                        "the gap at x ${10 + 12 * gap} is ${hex(frame[3 + gap])}, not the backdrop ${
                            hex(
                                BLUE
                            )
                        }"
                    }
                    for (dot in 0..2) {
                        val pixel = frame[dot]
                        val red = red(pixel)
                        check(alpha(pixel) == 255 && blue(pixel) == 255 && abs(red - green(pixel)) <= 1) {
                            "dot $dot is ${hex(pixel)}: not white at some alpha over opaque blue"
                        }
                        check(red in 113..255) { "dot $dot shows $red of 255 of the accent: outside 0.45 to 1" }
                        lit[dot] = max(lit[dot], red)
                        rest[dot] = rest[dot] || red in 114..116
                    }
                }
                for (dot in 0..2) {
                    check(lit[dot] >= 224) { "dot $dot was never lit: its most was ${lit[dot]} of 255" }
                    check(rest[dot]) { "dot $dot never rested at 115 of 255" }
                }
                check(frames.any { frame -> (0..2).count { red(frame[it]) >= 224 } == 1 && (0..2).count { red(frame[it]) in 114..116 } >= 1 }) {
                    "no frame has the light on one dot and another at rest"
                }
                report.append("${frames.size} frames in 900 ms; the most each dot showed, of 255: ${lit.joinToString()}; each rested\n")

                DotsNative.colours(handle, BLACK, GREEN)
                val changed = frames(reader, 450).filter { frame -> frame[3] == GREEN && frame[4] == GREEN }
                check(changed.size >= 3) { "${changed.size} frames with the new backdrop in 450 ms" }
                for (frame in changed) for (dot in 0..2) {
                    val pixel = frame[dot]
                    // Black over green leaves 140 of 255 green at 45% and none at all when lit.
                    check(alpha(pixel) == 255 && red(pixel) == 0 && blue(pixel) == 0 && green(pixel) in 0..141) {
                        "dot $dot is ${hex(pixel)}: not black at some alpha over opaque green"
                    }
                }
                report.append("the colours changed under the drawing: ${changed.size} frames on green\n")
            } finally {
                DotsNative.stop(handle)
            }
            while (reader.acquireLatestImage()?.use { } != null) Unit
            val after = frames(reader, 200)
            check(after.isEmpty()) { "${after.size} frames were drawn after stop" }
            report.append("no frame after stop\n")
        } finally {
            reader.close()
        }
    }

    /** For each frame the reader hands over within [ms]: the pixels at the three dots' centres, then at the two gaps. */
    private fun frames(reader: ImageReader, ms: Long): List<IntArray> {
        val end = SystemClock.uptimeMillis() + ms
        val out = ArrayList<IntArray>()
        while (SystemClock.uptimeMillis() < end) {
            val image = reader.acquireLatestImage()
            if (image == null) {
                SystemClock.sleep(4)
                continue
            }
            image.use {
                val plane = it.planes[0]
                val buffer = plane.buffer
                fun pixel(x: Int): Int {
                    // The bytes are red, green, blue and alpha; the value is as `Color.toArgb()` writes it.
                    val at = 4 * plane.rowStride + x * plane.pixelStride
                    fun channel(byte: Int) = buffer.get(at + byte).toInt() and 0xff
                    return (channel(3) shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
                }
                out += intArrayOf(pixel(4), pixel(16), pixel(28), pixel(10), pixel(22))
            }
        }
        return out
    }

    private companion object {
        const val WIDTH = 32
        const val HEIGHT = 8
        const val STEP_MS = 66
        const val INTERVAL_MS = 220

        /** White, blue, black and green as `Color.toArgb()` writes them. */
        const val WHITE = 0xFFFFFFFF.toInt()
        const val BLUE = 0xFF0000FF.toInt()
        const val BLACK = 0xFF000000.toInt()
        const val GREEN = 0xFF00FF00.toInt()
        fun hex(pixel: Int) = Integer.toHexString(pixel)
        fun red(pixel: Int) = pixel shr 16 and 0xff
        fun green(pixel: Int) = pixel shr 8 and 0xff
        fun blue(pixel: Int) = pixel and 0xff
        fun alpha(pixel: Int) = pixel ushr 24
    }
}
