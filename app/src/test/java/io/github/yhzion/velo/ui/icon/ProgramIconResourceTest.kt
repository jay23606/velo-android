package io.github.yhzion.velo.ui.icon

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.TypedValue
import java.io.File
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProgramIconResourceTest {
    private val catalog = ProgramIconDefinitions.catalog

    @Test fun completeImportAndDirectLookup() {
        assertEquals(173, catalog.glyphIDs.size)
        assertEquals(172, catalog.glyphIDs.count { catalog[it] != null })
        val block = catalog.resolve("not-a-program")
        assertEquals("Block", block.label)
        assertEquals(block, catalog.resolve("placeholder"))
        assertTrue(block.shape is ProgramIconShape.Drawn)
        assertEquals("tart", catalog.resolve("tart").glyphID)
        assertEquals("shell-container", catalog.resolve("shell-container").glyphID)
        val shapes = catalog.glyphIDs.map { catalog.resolve(it).shape }
        assertEquals(99, shapes.count { it is ProgramIconShape.Drawn })
        assertEquals(74, shapes.count { it is ProgramIconShape.Upstream })
        assertFalse(shapes.any { it is ProgramIconShape.Placeholder })
        val resources = shapes.filterIsInstance<ProgramIconShape.Upstream>().flatMap {
            with(it.artwork) { listOfNotNull(primary, onDark, mono, monoOnLight, monoOnDark) }
        }
        assertEquals(149, resources.size)
        assertEquals(ProgramIconDefinitions.geometry.keys, resources.toSet())
    }

    @Test fun everyCompiledResourceDraws() {
        val cases = ProgramIconDefinitions.geometry.mapValues { it.value.aspect }.toMutableMap()
        for (key in catalog.glyphIDs) {
            when (val shape = catalog.resolve(key).shape) {
                is ProgramIconShape.Drawn -> cases[shape.drawable] = 1.0
                is ProgramIconShape.Velo -> cases[shape.drawable] = 1.0
                else -> Unit
            }
        }
        val context = RuntimeEnvironment.getApplication()
        val resources = context.resources
        // A sync additionally exports the tile / enlargement matrix for render_check.py.
        val export = System.getenv("VELO_ICON_PROBE") == "1"
        val out = File("build/icon-artwork")
        if (export) out.mkdirs()
        val sizes = if (export) mapOf(
            160 to listOf(9, 15, 64), 240 to listOf(13, 23),
            320 to listOf(18, 30), 420 to listOf(23, 39),
            480 to listOf(26, 45), 560 to listOf(31, 53),
            640 to listOf(35, 60, 256),
        ) else mapOf(320 to listOf(30))
        val rows = StringBuilder()
        for ((id, aspect) in cases) {
            val name = resources.getResourceEntryName(id)
            for ((dpi, sides) in sizes) {
                val selected = TypedValue()
                resources.getValueForDensity(id, dpi, selected, true)
                val drawable = resources.getDrawableForDensity(id, dpi, context.theme)?.mutate()
                assertNotNull(name, drawable)
                for (side in sides) {
                    val w = (side * minOf(1.0, aspect)).roundToInt().coerceAtLeast(1)
                    val h = (side / maxOf(1.0, aspect)).roundToInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    draw(drawable!!, Canvas(bitmap), w, h)
                    assertTrue("$name at $dpi dpi and $side px", (0 until h).any { y ->
                        (0 until w).any { x -> bitmap.getPixel(x, y) ushr 24 > 0 }
                    })
                    if (export) {
                        File(out, "$name-$dpi-$side.png").outputStream().use {
                            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                        }
                        rows.appendLine("$name\t$dpi\t$side\t${selected.density}")
                    }
                    bitmap.recycle()
                }
            }
        }
        if (export) File(out, "actual.tsv").writeText(rows.toString())
    }

    private fun draw(drawable: Drawable, canvas: Canvas, w: Int, h: Int) {
        if (drawable is BitmapDrawable) {
            var source = drawable.bitmap
            while (source.width >= w * 2 && source.height >= h * 2) {
                source = Bitmap.createScaledBitmap(source, (source.width + 1) / 2, (source.height + 1) / 2, true)
            }
            canvas.drawBitmap(source, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas)
        }
    }
}
