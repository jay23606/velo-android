package io.github.yhzion.velo.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import kotlin.math.max

/** A fixed group of four contacts. A Swipe that has already started never offers this group. */
internal class FullScreenSpread(
    changes: List<PointerInputChange>, private val enter: Boolean, private val slop: Float,
) {
    private val origins = changes.map { it.position }
    private val ids = changes.map { it.id }
    private val centre = origins.reduce(Offset::plus) / 4f
    private val span = origins.sumOf { (it - centre).getDistance().toDouble() }.toFloat() / 4f
    private var lostContact = false
    var claimed = false
        private set
    var clear = false
        private set

    fun cancel() { clear = false; lostContact = true }

    fun sample(pressed: List<PointerInputChange>, translating: Boolean) {
        if (pressed.size < 4) {
            lostContact = true
            return
        }
        if (lostContact || pressed.size != 4) return cancel()
        val now = ids.map { id -> pressed.firstOrNull { it.id == id }?.position ?: return cancel() }
        val middle = now.reduce(Offset::plus) / 4f
        val direction = if (enter) 1f else -1f
        var distance = 0f
        var agreeing = 0
        for (i in now.indices) {
            val from = origins[i] - centre
            val to = now[i] - middle
            val radius = from.getDistance()
            val radial = if (radius > 0f) ((to.x * from.x + to.y * from.y) / radius - radius) * direction else 0f
            distance += radial
            if (radial >= slop / 2f) agreeing++
        }
        distance /= 4f
        clear = agreeing >= 3 && distance >= max(2f * slop, .16f * span) &&
            distance > 2.5f * (middle - centre).getDistance() && (claimed || !translating)
        claimed = claimed || clear
    }
}
