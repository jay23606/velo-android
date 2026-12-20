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
    private val reach = max(2f * slop, .16f * origins.sumOf { (it - centre).getDistance().toDouble() }.toFloat() / 4f)
    private var lostContact = false
    private var claimed = false
    var defersSwipe = false
        private set
    var clear = false
        private set

    fun cancel() {
        clear = false
        lostContact = true
        defersSwipe = claimed
    }

    fun sample(pressed: List<PointerInputChange>) {
        if (lostContact) {
            if (clear && pressed.any { !it.previousPressed }) cancel()
            return
        }
        if (pressed.size < 4) {
            lostContact = true
            defersSwipe = claimed
            return
        }
        if (pressed.size != 4) return cancel()
        var middle = Offset.Zero
        for (change in pressed) middle += change.position
        middle /= 4f
        val direction = if (enter) 1f else -1f
        var distance = 0f
        var agreeing = 0
        for (i in ids.indices) {
            val position = pressed.firstOrNull { it.id == ids[i] }?.position ?: return cancel()
            val from = origins[i] - centre
            val to = position - middle
            val radius = from.getDistance()
            val radial = if (radius > 0f) ((to.x * from.x + to.y * from.y) / radius - radius) * direction else 0f
            distance += radial
            if (radial >= slop / 2f) agreeing++
        }
        distance /= 4f
        val drift = (middle - centre).getDistance()
        clear = agreeing >= 3 && distance >= reach && distance > drift
        claimed = claimed || clear
        // Give the swipe only the movement the change in span doesn't explain.
        defersSwipe = claimed || drift > 0f && drift <= slop + max(0f, distance) || distance > 0f && drift == 0f
    }
}
