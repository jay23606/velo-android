package io.github.yhzion.velo.ui.icon

import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** An isolated sRGB layer for the card. Its rim and shadows can spill outside the face.
 * The cache stores only the static paint, never the badge, text, animation or changing progress. */
private data class TextureKey(
    val plate: IconPlate, val style: TabTileConfiguration, val size: Size,
    val radius: Float, val unit: Float,
)

private object Textures : LruCache<TextureKey, ImageBitmap>(4 * 1024 * 1024) {
    override fun sizeOf(key: TextureKey, value: ImageBitmap) = value.asAndroidBitmap().allocationByteCount
}

internal fun Modifier.tileCard(
    plate: IconPlate, radius: Dp, configuration: TabTileConfiguration,
    unit: Dp = 1.dp, brightness: Float = 1f,
) = drawWithCache {
    if (size.minDimension <= 0f) return@drawWithCache onDrawBehind {}
    val r = radius.toPx().coerceIn(0f, size.minDimension / 2)
    val pixels = unit.toPx()
    val key = TextureKey(plate, configuration, size, r, pixels)
    val c = configuration
    val margin = ceil(pixels * maxOf(c.outerRimWidth, 2 * c.outerShadowRadius + abs(c.outerShadowOffsetY))).toInt().coerceAtLeast(1)
    val texture = Textures.get(key) ?: key.paint(margin).also { Textures.put(key, it) }
    onDrawBehind {
        // Apply opacity to the composited image once. An opaque border would otherwise
        // show through the middle of a translucent fill.
        val opacity = plate.fillOpacity
        drawImage(texture, Offset(-margin.toFloat(), -margin.toFloat()), alpha = opacity)
        if (brightness < 1f) {
            drawRoundRect(Color.Black.copy(alpha = (1 - brightness) * opacity), cornerRadius = CornerRadius(r))
        }
    }
}

private fun TextureKey.paint(margin: Int): ImageBitmap {
    val bitmap = ImageBitmap(size.width.roundToInt() + 2 * margin, size.height.roundToInt() + 2 * margin)
    // On fitted marks with a measured contrast conflict, keep reflection at the rim.
    // Do not run a second light field through an approved brand's foreground.
    val appearance = if (!plate.plainFill) style else style.copy(
        gradientStrength = 0.0,
        highlightOffsetY = 0.0,
        highlightSize = min(style.highlightSize, 1.0),
        borderSize = min(style.borderSize, 0.01),
        innerShadowSize = min(style.innerShadowSize, 0.5),
    )
    CanvasDrawScope().draw(Density(unit), LayoutDirection.Ltr, Canvas(bitmap), Size(bitmap.width.toFloat(), bitmap.height.toFloat())) {
        inset(margin.toFloat()) { paintCard(plate, appearance, radius, unit) }
    }
    return bitmap
}

internal fun IconBlendMode.blend(): BlendMode = when (this) {
    IconBlendMode.Normal -> BlendMode.SrcOver
    IconBlendMode.SoftLight -> BlendMode.Softlight
    IconBlendMode.Overlay -> BlendMode.Overlay
    IconBlendMode.PlusLighter -> BlendMode.Plus
}

private fun DrawScope.paintCard(plate: IconPlate, c: TabTileConfiguration, radius: Float, unit: Float) {
    fun paint(hex: Int, opacity: Double): Color {
        val rgb = iconColor(hex)
        val ink = if (plate.monochrome) rgb.neutral() else rgb
        return ink.copy(alpha = opacity.toFloat().coerceIn(0f, 1f))
    }
    val mono = plate.monochrome
    val night = plate.darkInkSurface
    fun shadow(scale: Double, amount: Double) {
        val alpha = c.outerShadowOpacity * c.outerShadowStrength * amount
        if (!c.isOuterShadowEnabled || alpha <= 0) return
        val offset = (unit * c.outerShadowOffsetY * scale).toFloat()
        val blur = (unit * c.outerShadowRadius * scale * 0.5).toFloat()
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paint(c.outerShadowColorHex, alpha).toArgb()
            if (blur > 0f) maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
        }
        drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, offset, size.width, size.height + offset, radius, radius, ink) }
    }
    shadow(1.0, 1.0)
    shadow(c.outerShadowContactRadiusScale, c.outerShadowContactOpacityScale)
    val rim = (unit * c.outerRimWidth).toFloat().coerceAtLeast(0f)
    if (rim > 0f && c.outerRimOpacity > 0) {
        val tint = plate.rim?.copy(alpha = 0.8f) ?: paint(c.outerRimColorHex, c.outerRimOpacity)
        drawRoundRect(tint, Offset(-rim, -rim),
            Size(size.width + 2 * rim, size.height + 2 * rim), CornerRadius(radius + rim))
    }
    val border = (size.minDimension * c.borderSize).toFloat().coerceIn(0f, size.minDimension * 0.49f)
    val neutralSurface = if (night) Color(0xFF171717) else Color(0xFFF6F6F6)
    if (mono) drawRoundRect(neutralSurface, cornerRadius = CornerRadius(radius))
    if (border > 0f) {
        val opacity = if (!mono) c.borderOpacity else c.borderOpacity * if (night) 0.25 else 0.60
        drawRoundRect(paint(c.borderColorHex, opacity), cornerRadius = CornerRadius(radius), blendMode = c.borderBlendMode.blend())
    }
    val r = (radius - border).coerceAtLeast(0f)
    inset(border) {
        val corner = CornerRadius(r)
        // The original neutral gradient is translucent. Composite it on a neutral surface so
        // neither the accent nor a coloured layer underneath can leak into the actual bitmap.
        if (mono) drawRoundRect(neutralSurface, cornerRadius = corner)
        val source = plate.source
        when {
            source != null -> drawRoundRect(source.sourceBrush(size, mono), cornerRadius = corner)
            mono -> {
                val ink = if (night) Color.White else Color.Black
                val a = if (night) 0.22f else 0.08f
                val b = if (night) 0.08f else 0.22f
                drawRoundRect(Brush.verticalGradient(listOf(ink.copy(alpha = a), ink.copy(alpha = b))),
                    cornerRadius = corner)
            }
            else -> drawRoundRect(plate.brush(size), cornerRadius = corner)
        }
        // A bright mesh can still touch the ink after suppressing the group light.
        // Keep its hues and lower that peak without tinting the identifying mark.
        if (plate.plainFill && source != null) {
            val opposite = if (plate.ink.luminance() > 0.5f) Color.Black else Color.White
            drawRoundRect(opposite, cornerRadius = corner, alpha = 0.04f)
        }
        if (!mono && c.gradientStrength > 0.0) {
            drawRoundRect(c.lightField(size), cornerRadius = corner, blendMode = c.gradientBlendMode.blend())
        }
        if (c.highlightSize > 0 && c.highlightOpacity > 0) {
            val opacity = (c.highlightOpacity * 1.8).coerceAtMost(1.0)
            highlight(c, r, unit, paint(c.highlightColorHex, opacity))
        }
        fun line(width: Float, ink: Color, blend: IconBlendMode, gap: Float = 0f) {
            if (width <= 0f || gap + width / 2 >= size.minDimension / 2) return
            val pad = gap + width / 2
            drawRoundRect(ink, Offset(pad, pad), Size(size.width - pad * 2, size.height - pad * 2),
                CornerRadius((r - pad).coerceAtLeast(0f)), style = Stroke(width), blendMode = blend.blend())
        }
        val shade = (c.innerShadowSize * unit).toFloat()
        line(shade, paint(c.innerShadowColorHex, c.innerShadowOpacity), c.innerShadowBlendMode)
        val width = when (c.innerBorderWidthMode) {
            TileBorderWidthMode.Absolute -> unit
            TileBorderWidthMode.Relative -> size.minDimension
        } * c.innerBorderWidth
        c.innerStrokeColorHex?.let {
            line(width.toFloat(), paint(it, c.innerStrokeOpacity), c.innerStrokeBlendMode, shade.coerceAtLeast(0f))
        }
    }
}

/** Sinusoidal falloff between the corner insets, followed by a narrow vertical fade. */
private fun DrawScope.highlight(c: TabTileConfiguration, radius: Float, unit: Float, tint: Color) {
    val h = (c.highlightSize * unit / 2).toFloat().coerceAtMost(size.height)
    val y = (c.highlightOffsetY * unit).toFloat()
    val pad = (radius / 4).coerceAtMost(size.width * 0.49f)
    val w = size.width - pad * 2
    if (h <= 0 || w <= 0) return
    val band = min(h, 1f)
    val wave = List(25) { sin(it * PI / 24).toFloat().coerceIn(0f, 1f) }
    val fade = Brush.horizontalGradient(wave.map { tint.copy(alpha = tint.alpha * it) }, pad, pad + w)
    // Sample a short soft-light mask closer to the middle of each pixel. Taking its
    // leading edge overexposes the thin band, especially at the caption size.
    val center = if (c.highlightBlendMode == IconBlendMode.SoftLight) {
        ((1 - size.height / (20 * unit)) * 1.5f).coerceIn(0f, 0.5f)
    } else 0f
    for (i in 0 until ceil(h).toInt()) {
        val dy = y + i
        if (dy >= size.height || dy < 0f) continue
        val dyEdge = min(dy + 0.5f, size.height - dy - 0.5f).coerceIn(0f, radius)
        val x = radius - kotlin.math.sqrt((radius * radius - (radius - dyEdge) * (radius - dyEdge)).coerceAtLeast(0f))
        if (size.width > 2 * x) drawRect(fade, Offset(x, dy), Size(size.width - 2 * x, min(band, h - i)),
            alpha = (1 - (i + center * band) / h).coerceAtLeast(0f), blendMode = c.highlightBlendMode.blend())
    }
}

/** The design sheets' individually fitted radial cards, kept here for the fidelity painter. */
private fun ellipseGradient(center: Offset, rx: Float, ry: Float, stops: Array<Pair<Float, Color>>): Brush {
    val x = center.x
    val y = center.y
    val shader = RadialGradient(x, y, rx, IntArray(stops.size) { stops[it].second.toArgb() },
        FloatArray(stops.size) { stops[it].first }, Shader.TileMode.CLAMP)
    shader.setLocalMatrix(Matrix().apply { setScale(1f, ry / rx, x, y) })
    return ShaderBrush(shader)
}

/** Two smoothstep ramps meet at 58% with no white or black contribution. */
private fun TabTileConfiguration.lightField(size: Size): Brush {
    val center = Offset(size.width * (0.5 + gradientOffsetX).toFloat(), size.height * (0.5 + gradientOffsetY).toFloat())
    val rx = (size.width * gradientSizeX * 0.5).toFloat().coerceAtLeast(0.01f)
    val ry = (size.height * gradientSizeY * 0.5).toFloat().coerceAtLeast(0.01f)
    val stops = Array(50) { index ->
        val first = index < 25
        val t = if (first) index / 24.0 else (index - 25) / 24.0
        val ease = t * t * t * (10 + t * (-15 + 6 * t))
        val location = if (first) 0.58 * t else 0.58 + 0.42 * t
        val a = gradientStrength * if (first) 0.24 * (1 - ease) else 0.08 * ease
        val color = if (first) Color.White else Color.Black
        location.toFloat() to color.copy(alpha = a.toFloat().coerceIn(0f, 1f))
    }
    if (gradientStyle == TileGradientStyle.Radial) return ellipseGradient(center, rx, ry, stops)
    val angle = Math.toRadians(gradientAngleDegrees)
    val axis = Offset(rx * sin(angle).toFloat(), ry * cos(angle).toFloat())
    return Brush.linearGradient(*stops, start = center - axis, end = center + axis)
}
