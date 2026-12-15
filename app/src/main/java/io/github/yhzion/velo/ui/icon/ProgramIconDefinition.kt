package io.github.yhzion.velo.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces

/** The source fields stay in Rex order. An unavailable kind can still identify a running program. */
data class ProgramIconDefinition(
    val glyphID: String,
    val backgroundHex: Int,
    val foregroundHex: Int,
    val backgroundIsDisplayP3: Boolean,
    val foregroundIsDisplayP3: Boolean,
    val isAvailable: Boolean,
    val title: String,
    val backgroundGradient: IconGradient?,
    val foregroundGradient: IconGradient?,
    val glyphBackgroundHex: Int?,
    val glyphBackgroundIsDisplayP3: Boolean,
    val glyphBackgroundOpacity: Double,
    val commands: List<String>,
    val shape: ProgramIconShape = ProgramIconShape.Placeholder(iconMonogram(title, glyphID)),
)

/** Interpret the three bytes in their source gamut before converting to the sRGB drawing surface. */
internal fun iconColor(hex: Int, isDisplayP3: Boolean = false, extended: Boolean = false): Color {
    require(hex in 0..0xFFFFFF)
    if (!isDisplayP3) return Color(hex or 0xFF000000.toInt())
    return Color(
        (hex shr 16) / 255f,
        (hex shr 8 and 255) / 255f,
        (hex and 255) / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    ).convert(if (extended) ColorSpaces.ExtendedSrgb else ColorSpaces.Srgb)
}
