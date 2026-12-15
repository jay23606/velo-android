package io.github.yhzion.velo.ui.icon

import android.graphics.Matrix
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** CSS angles and ellipse radii of the individually fitted cards on the design sheets. */
internal fun IconPlate.brush(size: Size): Brush {
    val gradient = paint ?: return SolidColor(background)
    val stops = gradient.stops.map { it.location.toFloat() to iconColor(it.colorHex, it.isDisplayP3) }
    val ellipse = gradient.ellipse
    if (ellipse != null) {
        val x = size.width * ellipse.x.toFloat()
        val y = size.height * ellipse.y.toFloat()
        val rx = size.width * ellipse.radiusX.toFloat()
        val ry = size.height * ellipse.radiusY.toFloat()
        val shader = RadialGradient(x, y, rx, stops.map { it.second.toArgb() }.toIntArray(),
            stops.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP)
        shader.setLocalMatrix(Matrix().apply { setScale(1f, ry / rx, x, y) })
        return ShaderBrush(shader)
    }
    val angle = Math.toRadians(gradient.angleDegrees)
    val dx = sin(angle).toFloat()
    val dy = -cos(angle).toFloat()
    val center = Offset(size.width / 2, size.height / 2)
    val half = Offset(dx, dy) * ((abs(dx) * size.width + abs(dy) * size.height) / 2)
    return Brush.linearGradient(*stops.toTypedArray(), start = center - half, end = center + half)
}
