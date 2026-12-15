package io.github.yhzion.velo.ui.icon

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Interpolate in OKLCH along the shorter hue arc. The recorded gradients take 32 steps per
 * interval. Compress chroma at constant lightness and hue to fit the source gamut. Converting
 * P3 endpoints to sRGB before interpolation loses the saturated middle of several ramps.
 */
internal fun IconGradient.samples(): List<IconGradientStop> {
    val p3 = stops.any { it.isDisplayP3 }
    val colors = stops.map { it.perceptual() }
    return buildList((stops.size - 1) * Steps + 1) {
        for (i in 0 until stops.lastIndex) {
            val start = stops[i]
            val end = stops[i + 1]
            add(start)
            if (start.location == end.location) continue
            val a = colors[i]
            val b = colors[i + 1]
            val h0 = if (a.chroma < 0.0001) b.hue else a.hue
            val h1 = if (b.chroma < 0.0001) h0 else b.hue
            val arc = (h1 - h0 + 3 * PI) % (2 * PI) - PI
            for (j in 1 until Steps) {
                val t = j.toDouble() / Steps
                val light = a.light + (b.light - a.light) * t
                val chroma = a.chroma + (b.chroma - a.chroma) * t
                val color = Hue(light, chroma, h0 + arc * t).inGamut(p3)
                add(IconGradientStop(color, p3, start.location + (end.location - start.location) * t))
            }
        }
        add(stops.last())
    }
}

private const val Steps = 32

private data class Linear(val r: Double, val g: Double, val b: Double) {
    val fits get() = r in 0.0..1.0 && g in 0.0..1.0 && b in 0.0..1.0

    fun packed(): Int {
        fun byte(v: Double): Int {
            val encoded = if (v <= 0.0031308) 12.92 * v else 1.055 * v.pow(1.0 / 2.4) - 0.055
            return (encoded * 255).roundToInt().coerceIn(0, 255)
        }
        return (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
    }

    // D65 linear RGB to D65 linear RGB. No clipping at the intermediate sRGB boundary.
    fun fromP3() = Linear(
        1.224940176 * r - 0.224940176 * g,
        -0.042056955 * r + 1.042056955 * g,
        -0.019637555 * r - 0.078636046 * g + 1.098273601 * b,
    )

    fun toP3() = Linear(
        0.822461969 * r + 0.177538031 * g,
        0.033194199 * r + 0.966805801 * g,
        0.017082631 * r + 0.072397441 * g + 0.910519928 * b,
    )
}

private fun IconGradientStop.perceptual(): Hue {
    fun channel(shift: Int): Double {
        val v = (colorHex shr shift and 255) / 255.0
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }
    val rgb = Linear(channel(16), channel(8), channel(0))
    val (r, g, b) = if (isDisplayP3) rgb.fromP3() else rgb
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    val a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
    val y = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
    return Hue(0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s, hypot(a, y), atan2(y, a))
}

private data class Hue(val light: Double, val chroma: Double, val hue: Double) {
    fun inGamut(p3: Boolean): Int {
        val x = cos(hue)
        val y = sin(hue)
        fun color(c: Double): Linear {
            val a = x * c
            val b = y * c
            fun cube(t: Double) = t * t * t
            val l = cube(light + 0.3963377774 * a + 0.2158037573 * b)
            val m = cube(light - 0.1055613458 * a - 0.0638541728 * b)
            val s = cube(light - 0.0894841775 * a - 1.2914855480 * b)
            val rgb = Linear(
                4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
                -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
                -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
            )
            return if (p3) rgb.toP3() else rgb
        }
        val full = color(chroma)
        if (full.fits) return full.packed()
        var low = 0.0
        var high = chroma
        repeat(14) {
            val test = (low + high) / 2
            if (color(test).fits) low = test else high = test
        }
        return color(low).packed()
    }
}
