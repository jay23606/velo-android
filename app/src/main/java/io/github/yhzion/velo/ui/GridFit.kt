package io.github.yhzion.velo.ui

import kotlin.math.ceil
import kotlin.math.floor

/** A terminal grid: columns by rows. */
data class GridFit(val cols: Int, val rows: Int)

/**
 * The grid a pane of [surfaceW] × [surfaceH] px holds at [fontPx], as the core fits it
 * (Pane.zig `cellSizeLocked` and `fitCount`): a cell is ceil(px × 0.6) wide and
 * ceil(px × [lineHeight]) high, and [padPx] is left at both ends. Never less than 1 × 1.
 */
fun gridFit(surfaceW: Int, surfaceH: Int, fontPx: Float, lineHeight: Float, padPx: Float): GridFit {
    val cellW = maxOf(1, ceil(fontPx * 0.6f).toInt())
    val cellH = maxOf(1, ceil(fontPx * lineHeight.coerceIn(1f, 2f)).toInt())
    fun fit(surface: Int, cell: Int): Int {
        val usable = surface - 2 * padPx.coerceIn(0f, 256f)
        return if (usable < cell) 1 else floor(usable / cell).toInt()
    }
    return GridFit(fit(surfaceW, cellW), fit(surfaceH, cellH))
}
