package io.github.yhzion.velo.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class GridFitTest {
    @Test fun gridFitMatchesTheCoreRule() {
        // Pane.zig: cell = ceil(px × 0.6) by ceil(px × line height); cells that fit less the padding at both ends.
        assertEquals(GridFit(100, 30), gridFit(600, 360, fontPx = 10f, lineHeight = 1.2f, padPx = 0f))
        assertEquals(GridFit(96, 28), gridFit(600, 360, fontPx = 10f, lineHeight = 1.2f, padPx = 10f))
        assertEquals(95, gridFit(596, 360, fontPx = 10f, lineHeight = 1.2f, padPx = 10.5f).cols)
        assertEquals(GridFit(100, 24), gridFit(600, 360, fontPx = 10f, lineHeight = 1.5f, padPx = 0f))
        assertEquals(GridFit(1, 1), gridFit(0, 0, fontPx = 10f, lineHeight = 1.2f, padPx = 0f))
    }
}
