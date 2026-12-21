package io.github.yhzion.velo.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What the app reads of the core's answers about a pane's images (#1274): the image under a tap, the list, and the pixels. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TerminalImagesTest {

    @Test
    fun theImageUnderATapIsReadFromTheCoresJson() {
        assertEquals(TerminalImage(7L, 2), TerminalImage.parse("""{"id":7,"generation":2}"""))
        assertEquals(TerminalImage(2147483647L, 18), TerminalImage.parse("""{"id":2147483647,"generation":18}"""))
        // The terminal numbers an image the program gave no id of its own (chafa, timg) from 2147483647 up: past an Int.
        assertEquals(TerminalImage(2147483650L, 9), TerminalImage.parse("""{"id":2147483650,"generation":9}"""))
        assertEquals(TerminalImage(4294967295L, 1), TerminalImage.parse("""{"id":4294967295,"generation":1}"""))
        assertNull(TerminalImage.parse(null))
        assertNull(TerminalImage.parse(""))
        assertNull(TerminalImage.parse("not json"))
    }

    @Test
    fun theListIsReadInOrderAndFindsAnImageByIdAndGeneration() {
        val list = TerminalImageList.parse(
            """{"generation":9,"images":[
            {"id":7,"generation":1,"w":64,"h":32,"row":2,"later":true},
            {"id":11,"generation":5,"w":64,"h":40,"row":6},
            {"id":2147483650,"generation":3,"w":100,"h":40,"row":7}]}"""
        )
        assertEquals(9L, list.generation)
        assertEquals(listOf(7L, 11L, 2147483650L), list.images.map { it.id })
        assertEquals(64 to 32, list.images[0].w to list.images[0].h)
        assertEquals(2L, list.images[0].row)
        assertEquals(TerminalImage(11L, 5), list.images[1].image)
        assertEquals(2, list.indexOf(TerminalImage(2147483650L, 3)))
        // Another generation is another image, and so is another id.
        assertEquals(-1, list.indexOf(TerminalImage(2147483650L, 4)))
        assertEquals(-1, list.indexOf(TerminalImage(2147483651L, 3)))
    }

    @Test
    fun noAnswerOrOneOfAnotherShapeIsAnEmptyList() {
        assertSame(TerminalImageList.Empty, TerminalImageList.parse(null))
        assertSame(TerminalImageList.Empty, TerminalImageList.parse(""))
        assertSame(TerminalImageList.Empty, TerminalImageList.parse("{"))
        assertSame(
            TerminalImageList.Empty, TerminalImageList.parse(
                """
    { "images":"none" }"""
            )
        )
        assertEquals(-1, TerminalImageList.Empty.indexOf(TerminalImage(1L, 1)))
        // A list that says no more than its images.
        assertEquals(
            0L, TerminalImageList.parse(
                """
    { "images":[] }"""
            ).generation
        )
    }

    @Test
    fun pixelsAreAWidthAHeightAndTheBytesAfterThem() {
        val bytes = ByteBuffer.allocate(8 + 2 * 3 * 4).order(ByteOrder.LITTLE_ENDIAN).putInt(2).putInt(3).array()
        bytes[8] = 200.toByte()
        bytes[8 + 2 * 3 * 4 - 1] = 255.toByte()
        val pixels = TerminalImagePixels.parse(bytes)!!
        assertEquals(2, pixels.w)
        assertEquals(3, pixels.h)
        // The pixels stay where the core put them: a large image is not copied to drop the size in front of it.
        assertSame(bytes, pixels.bytes)
        assertEquals(8, pixels.offset)
        assertEquals(200, pixels.bytes[pixels.offset].toInt() and 255)
        assertEquals(255, pixels.bytes[pixels.offset + 2 * 3 * 4 - 1].toInt() and 255)
    }

    @Test
    fun thePixelsBecomeABitmapWithItsColorsAndAlpha() {
        // Red 10, green 20, blue 30 under alpha 204, four fifths: Android keeps them multiplied with it, 8, 16 and 24,
        // and gives the colors back. Then an opaque pixel.
        val pixels = TerminalImagePixels(2, 1, byteArrayOf(10, 20, 30, 204.toByte(), 40, 50, 60, 255.toByte()), 0)
        val bitmap = pixels.bitmap()
        assertEquals(0xCC0A141E.toInt(), bitmap.getPixel(0, 0))
        assertEquals(0xFF28323C.toInt(), bitmap.getPixel(1, 0))
    }

    @Test
    fun aTallImageBecomesABitmapStripByStripWithEveryRowWhereItWas() {
        // Taller than the rows one strip of colors holds: each pixel's red is its row and its blue its column.
        val w = 1024
        val h = 1030
        val bytes = ByteBuffer.allocate(8 + w * h * 4).order(ByteOrder.LITTLE_ENDIAN).putInt(w).putInt(h).array()
        for (i in 0 until w * h) {
            bytes[8 + i * 4] = (i / w).toByte()
            bytes[8 + i * 4 + 2] = (i % w).toByte()
            bytes[8 + i * 4 + 3] = 255.toByte()
        }
        val bitmap = TerminalImagePixels.parse(bytes)!!.bitmap()
        assertEquals(w, bitmap.width)
        assertEquals(h, bitmap.height)
        for ((x, y) in listOf(
            0 to 0,
            1023 to 0,
            0 to 1023,
            1023 to 1022,
            1023 to 1023,
            5 to 1029,
            100 to 511,
            100 to 512
        )) {
            val color = bitmap.getPixel(x, y)
            assertEquals("the row of the pixel at $x, $y", y and 255, color shr 16 and 255)
            assertEquals("the column of the pixel at $x, $y", x and 255, color and 255)
        }
    }

    @Test
    fun pixelsThatAreNotOneWholeImageAreNone() {
        assertNull(TerminalImagePixels.parse(null))
        assertNull(TerminalImagePixels.parse(ByteArray(7)))
        assertNull(TerminalImagePixels.parse(header(0, 3)))
        assertNull(TerminalImagePixels.parse(header(-1, 3)))
        // A byte short of 2 × 3 pixels, and a byte past them.
        assertNull(TerminalImagePixels.parse(ByteArray(8 + 24 - 1)))
        assertNull(TerminalImagePixels.parse(ByteArray(8 + 24 + 1)))
        // A size no array could hold, which must not overflow into one that could.
        assertNull(TerminalImagePixels.parse(header(70000, 70000)))
    }

    private fun header(w: Int, h: Int): ByteArray =
        ByteBuffer.allocate(8 + 4).order(ByteOrder.LITTLE_ENDIAN).putInt(w).putInt(h).array()
}
