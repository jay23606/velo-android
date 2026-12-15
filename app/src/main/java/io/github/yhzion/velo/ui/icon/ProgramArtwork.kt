package io.github.yhzion.velo.ui.icon

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt

/**
 * Android rounds a drawable's intrinsic dp size, which can change a wide or narrow logo.
 * Fit the complete source viewport at its measured aspect. The key includes physical size
 * and source density. No bitmap owned by Resources or still in use by a painter is recycled.
 */
internal object ProgramArtwork {
    private data class Key(@DrawableRes val id: Int, val dpi: Int, val side: Int, val aspect: Double)
    private val cache = object : LruCache<Key, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: Key, value: Bitmap) = value.allocationByteCount
    }

    fun read(resources: Resources, @DrawableRes id: Int, dpi: Int, side: Int, aspect: Double): Bitmap {
        val key = Key(id, dpi, side, aspect)
        cache.get(key)?.let { return it }
        val w = (side * minOf(1.0, aspect)).roundToInt().coerceAtLeast(1)
        val h = (side / maxOf(1.0, aspect)).roundToInt().coerceAtLeast(1)
        val drawable = checkNotNull(resources.getDrawableForDensity(id, dpi, null)).mutate()
        val bitmap = if (drawable is BitmapDrawable) {
            // A single bilinear sample of a large original loses dots and thin diagonals.
            var source = drawable.bitmap
            while (source.width >= w * 2 && source.height >= h * 2) {
                source = Bitmap.createScaledBitmap(source, (source.width + 1) / 2, (source.height + 1) / 2, true)
            }
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawBitmap(source, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
            }
        } else {
            val scale = if (side < 96) 2 else 1
            val image = Bitmap.createBitmap(w * scale, h * scale, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, image.width, image.height)
            drawable.draw(Canvas(image))
            if (scale == 1) image else Bitmap.createScaledBitmap(image, w, h, true)
        }
        cache.put(key, bitmap)
        return bitmap
    }
}

@Composable
internal fun ProgramMark(placement: PlacedIcon, side: Dp, modifier: Modifier) {
    val id = checkNotNull(placement.resource)
    val resources = LocalContext.current.resources
    val density = LocalDensity.current
    val dpi = (density.density * 160).roundToInt()
    val pixels = with(density) { side.roundToPx() }.coerceAtLeast(1)
    val image = remember(resources, id, dpi, pixels, placement.aspect) {
        ProgramArtwork.read(resources, id, dpi, pixels, placement.aspect).asImageBitmap()
    }
    val appearance = placement.backing?.let { modifier.markBacking(it) } ?: modifier
    val gradient = placement.gradient
    val painted = if (gradient == null) appearance else appearance.graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
    }.drawWithCache {
        val brush = gradient.sourceBrush(size)
        onDrawWithContent {
            drawContent()
            drawRect(brush, blendMode = BlendMode.SrcIn)
        }
    }
    Image(image, null, painted, contentScale = ContentScale.Fit, alpha = placement.opacity,
        colorFilter = placement.tint?.let { ColorFilter.tint(it) })
}

/** Only the permitted foreground mask can take a gradient. Backing geometry belongs to Velo. */
internal fun Modifier.markBacking(backing: MarkBacking) = drawWithCache {
    val s = size.minDimension
    onDrawBehind {
        if (backing.round) drawCircle(backing.color, radius = 0.43f * s)
        else drawRoundRect(backing.color, Offset(0.16f * s, 0.20f * s), Size(0.68f * s, 0.60f * s), CornerRadius(0.17f * s))
    }
}
