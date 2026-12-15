package io.github.yhzion.velo.ui.icon

import android.graphics.Matrix
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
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
        return ellipseGradient(Offset(x, y), rx, ry, stops.toTypedArray())
    }
    val angle = Math.toRadians(gradient.angleDegrees)
    val dx = sin(angle).toFloat()
    val dy = -cos(angle).toFloat()
    val center = Offset(size.width / 2, size.height / 2)
    val half = Offset(dx, dy) * ((abs(dx) * size.width + abs(dy) * size.height) / 2)
    return Brush.linearGradient(*stops.toTypedArray(), start = center - half, end = center + half)
}

internal fun ellipseGradient(center: Offset, rx: Float, ry: Float, stops: Array<Pair<Float, Color>>): Brush {
    val x = center.x
    val y = center.y
    val shader = RadialGradient(x, y, rx, IntArray(stops.size) { stops[it].second.toArgb() },
        FloatArray(stops.size) { stops[it].first }, Shader.TileMode.CLAMP)
    shader.setLocalMatrix(Matrix().apply { setScale(1f, ry / rx, x, y) })
    return ShaderBrush(shader)
}

internal fun Color.neutral(): Color {
    val value = (red * 0.2126f + green * 0.7152f + blue * 0.0722f).coerceIn(0f, 1f)
    return Color(value, value, value, alpha)
}

/** The source uses 0° downwards, in contrast to a CSS sheet. Angles use the projected
 * half-extent of the whole rectangle. A radial source uses half its longer side. */
internal fun IconGradient.sourceBrush(size: Size, neutral: Boolean = false): Brush {
    if (style == IconGradientStyle.Mesh) return meshBrush(size, neutral)
    val stops = samples().map { stop ->
        val color = iconColor(stop.colorHex, stop.isDisplayP3)
        stop.location.toFloat() to if (neutral) color.neutral() else color
    }.toTypedArray()
    val center = Offset(size.width * centerX.toFloat(), size.height * centerY.toFloat())
    val factor = scale.toFloat().coerceAtLeast(0.001f)
    if (style == IconGradientStyle.Radial) return Brush.radialGradient(*stops, center = center,
        radius = (max(size.width, size.height) * factor / 2).coerceAtLeast(0.01f))
    val angle = Math.toRadians(angleDegrees)
    val axis = Offset(sin(angle).toFloat(), cos(angle).toFloat())
    val half = axis * ((abs(axis.x) * size.width + abs(axis.y) * size.height) * factor / 2)
    return Brush.linearGradient(*stops, start = center - half, end = center + half)
}
