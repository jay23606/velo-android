package io.github.yhzion.velo.ui.icon

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.yhzion.velo.ui.theme.VeloPalettes
import io.github.yhzion.velo.ui.theme.VeloTheme
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Optical corrections belong to a reviewed shape. A new definition works with just the base slot. */
internal data class IconFit(
    val caption: Double, val sidebar: Double,
    val offsetY: Double = 0.0,
    val detailPx: Int = 0,
    val plainFill: Boolean = false,
    val inkHex: Int? = null,
    val card: CardPaint? = null,
) {
    fun side(width: Float): Float = when {
        width <= 18 -> caption * width / 18
        width >= 30 -> sidebar * width / 30
        else -> caption + (sidebar - caption) * (width - 18) / 12
    }.toFloat()
}

internal data class CardPaint(val stops: List<IconGradientStop>, val angleDegrees: Double = 0.0, val ellipse: CardEllipse? = null)
internal data class CardEllipse(val x: Double, val y: Double, val radiusX: Double, val radiusY: Double)

internal data class CardGeometry(
    val width: Float, val height: Float, val roundedRadius: Float, val radius: Float, val slot: Float,
)

/** Measured in board units, before the user's interface size and the display density are applied. */
internal fun cardGeometry(width: Float, config: TabTileConfiguration): CardGeometry {
    val s = (width - 2f).coerceAtLeast(0f) / 1.30f
    val long = (s * 1.30f).roundToInt() + 2f
    val short = s + 2f
    val radius = (short * config.cornerRadiusRatio.coerceIn(0.0, 0.5)).roundToInt().toFloat()
    val card = CardGeometry(long, short, radius, min(radius, min(long, short) / 2),
        ((s * 0.56f).roundToInt() * config.glyphScale).toFloat())
    return if (config.orientation == TileOrientation.Horizontal) card else card.copy(width = short, height = long)
}

internal val LocalTabIconColorMode = compositionLocalOf { TabIconColorMode.Always }
internal val LocalShellIconTheme = compositionLocalOf { ShellIconTheme.Default }

@Composable
internal fun tileConfiguration(place: TabTilePlace): TabTileConfiguration {
    val surface = VeloTheme.surface
    val dark = surface.surface.luminance() < 0.35f
    val colors = LocalTabIconColorMode.current
    val shells = LocalShellIconTheme.current
    return remember(place, surface, colors, shells) {
        ProgramIconDefinitions.configuration.forPlace(place, dark).copy(
            tabIconColorMode = colors, shellIconTheme = shells, shellColors = surface,
        )
    }
}

internal data class IconPlate(
    val background: Color, val ink: Color, val paint: CardPaint?, val monochrome: Boolean,
    val source: IconGradient? = null, val fillOpacity: Float = 1f, val plainFill: Boolean = false,
    val rim: Color? = null,
) {
    val darkInkSurface get() = background.luminance() < 0.35f
}

internal data class MarkBacking(val color: Color, val round: Boolean)

internal data class PlacedIcon(
    val plate: IconPlate,
    val side: Float, val aspect: Double, val offsetY: Float,
    @DrawableRes val resource: Int?, val tint: Color?, val monogram: String?,
    val gradient: IconGradient? = null, val backing: MarkBacking? = null, val opacity: Float = 1f,
)

private val lightMono = IconPlate(iconColor(0xDEDEDE), iconColor(0x303030), null, true)
private val darkMono = IconPlate(iconColor(0x353535), Color.White, null, true)

internal fun ProgramIconInfo.neutral(config: TabTileConfiguration) = monochrome || when (config.tabIconColorMode) {
    TabIconColorMode.Always -> false
    TabIconColorMode.ActivePanes -> !activePane
    TabIconColorMode.ActiveTabs -> !activeTab
    TabIconColorMode.Never -> true
}

private fun monoPlate(dark: Boolean) = if (dark) darkMono else lightMono

/** Card styling is independent of the artwork. A reviewed local backing takes priority over
 * the definition when the unchanged logo would disappear on its original surface. */
internal fun ProgramIconInfo.plate(
    config: TabTileConfiguration, fit: IconFit? = ProgramIconDefinitions.fits[glyphID],
): IconPlate {
    val opacity = cardFillOpacity.toFloat().coerceIn(0f, 1f)
    if (neutral(config)) {
        val dark = when (glyphID) {
            "goose" -> true // complete white application badge
            "rust" -> false // keep the solid gear instead of the outlined alternate
            else -> config.darkSurface
        }
        return monoPlate(dark).copy(source = monochromeCardGradient, fillOpacity = opacity)
    }
    val paint = fit?.card
    val mid = paint?.stops?.get(paint.stops.size / 2)
    val base = mid?.let { iconColor(it.colorHex, it.isDisplayP3) } ?: background
    val plate = IconPlate(base, fit?.inkHex?.let { iconColor(it) } ?: foreground, paint, false,
        backgroundGradient.takeIf { paint == null }, opacity, fit?.plainFill == true)
    if (config.shellIconTheme == ShellIconTheme.Default || !isShell(glyphID)) return plate
    val theme = config.shellColors ?: VeloPalettes.dark.chrome
    val ink = if (config.shellIconTheme == ShellIconTheme.Accent) theme.accent else theme.text
    // Fixed editions keep their tested local surface and all publisher colours. The rim
    // can follow the preference without entering the original artwork's drawing area.
    return if (shape is ProgramIconShape.Drawn || shape is ProgramIconShape.Velo) {
        IconPlate(theme.surface, ink, null, false, fillOpacity = opacity, plainFill = true)
    } else plate.copy(rim = ink)
}

/** Source titles identify the shell group before Velo shortens its spoken labels.
 * Command aliases and the user-supplied pane title play no part in this decision. */
internal fun isShell(glyphID: String): Boolean {
    val title = ProgramIconDefinitions.catalog[glyphID]?.title ?: return false
    return title == "Shell" || title.startsWith("Shell - ")
}

/** Publisher minima apply to visible geometry in the final dp and pixel sizes, never to a master. */
internal fun ProgramIconArtwork.fits(id: Int, dp: Double, density: Double): Boolean {
    val bounds = ProgramIconDefinitions.geometry.getValue(id)
    val width = dp * bounds.visibleWidth
    val height = dp * bounds.visibleHeight
    return width >= (minWidthDp ?: 0.0) && height >= (minHeightDp ?: 0.0) &&
        width * density >= (minWidthPx ?: 0.0) && height * density >= (minHeightPx ?: 0.0)
}

private fun ProgramIconArtwork.variant(glyph: String, monoCard: Boolean, dark: Boolean, chromatic: Boolean): Int? {
    if (glyph == "kimi") return when {
        monoCard -> null
        dark && chromatic -> mono
        dark -> onDark
        else -> primary
    }
    if (treatment == IconTreatment.Tintable || (glyph == "neovim" && monoCard)) return primary
    if (monoCard && glyph == "goose") return primary.takeIf { ProgramIconDefinitions.geometry.getValue(it).neutral }
    if (treatment == IconTreatment.Monochrome) return primary.takeUnless { dark }
    val pair = if (dark) monoOnDark else monoOnLight
    val single = mono?.takeIf { when (glyph) {
        "bash", "task" -> !dark
        "node" -> dark
        else -> true
    } }
    if (monoCard) {
        // Only use the edition made for this actual backing. Named alternates can be warm greys.
        val candidate = pair ?: single ?: if (dark) onDark else primary
        return candidate?.takeIf { ProgramIconDefinitions.geometry.getValue(it).neutral }
    }
    // Keep the publisher's single-ink alternate when its primary would blend into the plate.
    if (glyph == "git" || glyph == "gradle" || glyph == "node" && dark) return pair ?: single
    return if (dark) onDark ?: primary else primary
}

internal fun ProgramIconInfo.place(
    config: TabTileConfiguration, width: Float, unit: Float, density: Float,
): PlacedIcon {
    val fit = ProgramIconDefinitions.fits[glyphID]
    val slot = cardGeometry(width, config).slot
    val side = fit?.let { it.side(width) * (config.glyphScale / 1.25).toFloat() } ?: slot
    val shift = (fit?.offsetY ?: 0.0).toFloat() * width / 30
    val dp = side.toDouble() * unit
    var plate = plate(config)
    fun letter(value: String = iconMonogram(label, glyphID)): PlacedIcon {
        val ink = if (plate.background.luminance() > 0.36f) iconColor(0x303030, false) else Color.White
        return PlacedIcon(plate, slot, 1.0, 0f, null, ink, value)
    }
    fun mark(id: Int, aspect: Double, tint: Color?, flexible: Boolean): PlacedIcon {
        val plain = plate.monochrome
        val gradient = foregroundGradient.takeIf { !plain && flexible && fit?.inkHex == null }
        val behind = glyphBackground?.takeIf { !plain && flexible && fit?.card == null }?.let {
            // Use Velo's simple geometric backing. Fixed publisher artwork keeps its own plate.
            MarkBacking(it.copy(alpha = glyphBackgroundOpacity.toFloat().coerceIn(0f, 1f)), round = glyphID == "moon")
        }
        val opacity = if (plain && flexible) monochromeGlyphOpacity.toFloat().coerceIn(0f, 1f) else 1f
        return PlacedIcon(plate, side, aspect, shift, id, tint, null, gradient, behind, opacity)
    }
    fun local(id: Int) = mark(id, 1.0, plate.ink, true)
    val art = when (val source = shape) {
        is ProgramIconShape.Drawn -> return local(source.drawable)
        is ProgramIconShape.Velo -> return local(source.drawable)
        is ProgramIconShape.Placeholder -> return letter(source.monogram)
        is ProgramIconShape.Upstream -> source.artwork
        is ProgramIconShape.SimpleIcons -> source.artwork
    }
    if (dp * density < (fit?.detailPx ?: 0)) return letter()
    fun candidate(): Int? {
        val base = plate.background
        val dark = base.luminance() < 0.35f
        val chromatic = max(base.red, max(base.green, base.blue)) - min(base.red, min(base.green, base.blue)) > 0.04f
        return art.variant(glyphID, plate.monochrome, dark, chromatic)
    }
    val tintable = art.treatment == IconTreatment.Tintable || (plate.monochrome && glyphID == "neovim")
    var id = candidate()
    if (id == null && plate.monochrome) {
        // An unchanged white mark on a dark neutral card also works inside a light interface, and vice versa.
        val previous = plate
        plate = monoPlate(!plate.darkInkSurface).copy(source = monochromeCardGradient, fillOpacity = plate.fillOpacity)
        id = candidate()
        if (id == null) plate = previous
    }
    if (id == null || !art.fits(id, dp, density.toDouble())) return letter()
    val geometry = ProgramIconDefinitions.geometry.getValue(id)
    val tint = if (tintable) plate.ink else art.colorHex?.let { iconColor(it, false) }
    return mark(id, geometry.aspect, tint, tintable)
}
