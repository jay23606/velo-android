package io.github.yhzion.velo.ui.theme

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cover fractional densities and the single pixel where the last option no longer fits. */
class SegmentGeometryTest {
    @Test fun bothDiametersUseTheSameRoundedInsetAtEverySize() {
        for (size in UiSize.entries) for (scale in listOf(1f, 1.5f, 1.75f, 2.625f, 3f, 3.5f)) with(Density(scale)) {
            val inset = veloSizes(size).cellInset.roundToPx()
            val touch = MinTouch.roundToPx()
            val preferred = mediumAt(size, 40.dp).roundToPx()
            val space = veloSpace(size)
            val pad = space.s8.roundToPx()
            val clearance = space.s4.roundToPx()
            for (line in listOf(space.s16.roundToPx(), touch, touch + 1)) {
                val labels = listOf(12.dp.roundToPx(), 43.dp.roundToPx(), 84.dp.roundToPx())
                fun row(room: Int, stretch: Boolean) =
                    segmentRow(labels, line, room, stretch, preferred, inset, pad, clearance, touch)
                val fit = checkNotNull(row(1200, false))
                val width = fit.widths.sum() + 2 * inset
                assertEquals(maxOf(preferred, line + 2 * (clearance + inset)), fit.track)
                assertEquals(fit.track - 2 * inset, fit.cell)
                assertEquals(maxOf(fit.track, touch), fit.touch)
                assertTrue(fit.cell >= line + 2 * clearance)
                for (stretch in listOf(false, true)) {
                    assertNull(row(width - 1, stretch))
                    for (room in listOf(width, width + 1, width + 7, 1601)) {
                        val result = checkNotNull(row(room, stretch))
                        assertEquals(if (stretch) room else width, result.widths.sum() + 2 * inset)
                        for ((i, w) in result.widths.withIndex()) {
                            assertTrue(w >= maxOf(touch, result.cell, labels[i] + 2 * pad))
                        }
                        if (stretch && room == 1601) assertTrue(result.widths.max() - result.widths.min() <= 1)
                    }
                }
            }
        }
    }
}
