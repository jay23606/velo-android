package io.github.yhzion.velo.ui.icon

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Approximate SwiftUI's smooth 3 by 3 field. Undo the point displacement twice, then
 * interpolate in extended device RGB. The surrounding ring and inactive points take
 * the mesh background. Five symmetric samples soften the field before final clipping.
 */
internal fun IconGradient.meshBrush(size: Size, neutral: Boolean): Brush {
    val bg = meshBackgroundHex?.let { iconColor(it, meshBackgroundIsDisplayP3, extended = true) }
        ?: if (meshBackgroundIsWhite) Color.White else Color.Black
    val palette = stops.mapIndexed { i, stop ->
        if (meshPoints[i].isActive) iconColor(stop.colorHex, stop.isDisplayP3, extended = true) else bg
    }
    // Evaluate the smooth field on at most 32 × 32 knots. Rasterize to the exact drawing
    // size once. Each output card including its shades and rim is cached by CardTexture.
    val w = size.width.roundToInt().coerceAtLeast(1)
    val h = size.height.roundToInt().coerceAtLeast(1)
    val nx = w.coerceAtMost(32)
    val ny = h.coerceAtMost(32)
    val rgb = FloatArray(3)
    val wx = FloatArray(3)
    val wy = FloatArray(3)
    val factor = scale.toFloat().coerceAtLeast(0.001f)
    fun add(x: Float, y: Float, amount: Float) {
        var u = x
        var v = y
        repeat(2) {
            weights(u, wx)
            weights(v, wy)
            var dx = 0f
            var dy = 0f
            for (i in 0..8) {
                val col = i % 3
                val row = i / 3
                val a = wx[col] * wy[row]
                dx += (meshPoints[i].x.toFloat() - col * 0.5f) * a
                dy += (meshPoints[i].y.toFloat() - row * 0.5f) * a
            }
            u = x - dx
            v = y - dy
        }
        weights(u, wx)
        weights(v, wy)
        val dx = u - u.coerceIn(0f, 1f)
        val dy = v - v.coerceIn(0f, 1f)
        val edge = (3 * sqrt(dx * dx + dy * dy)).coerceAtMost(1f)
        rgb[0] += bg.red * edge * amount
        rgb[1] += bg.green * edge * amount
        rgb[2] += bg.blue * edge * amount
        for (i in 0..8) {
            val p = palette[i]
            val a = wx[i % 3] * wy[i / 3] * (1 - edge) * amount
            rgb[0] += p.red * a
            rgb[1] += p.green * a
            rgb[2] += p.blue * a
        }
    }
    val pixels = IntArray(nx * ny) { i ->
        val u = ((i % nx + 0.5f) / nx - centerX.toFloat()) / factor + 0.5f
        val v = ((i / nx + 0.5f) / ny - centerY.toFloat()) / factor + 0.5f
        rgb.fill(0f)
        add(u, v, 0.5f)
        add(u - 0.13f, v, 0.125f)
        add(u + 0.13f, v, 0.125f)
        add(u, v - 0.13f, 0.125f)
        add(u, v + 0.13f, 0.125f)
        val c = Color(rgb[0].coerceIn(0f, 1f), rgb[1].coerceIn(0f, 1f), rgb[2].coerceIn(0f, 1f))
        (if (neutral) c.neutral() else c).toArgb()
    }
    val knots = Bitmap.createBitmap(pixels, nx, ny, Bitmap.Config.ARGB_8888)
    val texture = Bitmap.createScaledBitmap(knots, w, h, true)
    val shader = BitmapShader(texture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    shader.setLocalMatrix(Matrix().apply { setScale(size.width / w, size.height / h) })
    return ShaderBrush(shader)
}

private fun weights(t: Float, result: FloatArray) {
    val x = 2 * t.coerceIn(0f, 1f)
    var sum = 0f
    for (i in 0..2) {
        val d = abs(x - i).coerceAtMost(1f)
        val w = (1 - d) * 0.45f + (1 - d * d * (3 - 2 * d)) * 0.55f
        result[i] = w
        sum += w
    }
    // Normalization also protects against accumulated error at a cell boundary.
    for (i in 0..2) result[i] /= sum
}
