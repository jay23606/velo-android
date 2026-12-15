package io.github.yhzion.velo.ui.icon

import androidx.annotation.DrawableRes
import java.util.Locale

/** Only Tintable permits the renderer to supply arbitrary foreground colours. */
enum class IconTreatment { Original, Monochrome, Tintable }

/** A role describes the background behind the ink, independently of Android's night mode. */
data class ProgramIconArtwork(
    @DrawableRes val primary: Int,
    val treatment: IconTreatment,
    @DrawableRes val onDark: Int? = null,
    @DrawableRes val mono: Int? = null,
    @DrawableRes val monoOnLight: Int? = null,
    @DrawableRes val monoOnDark: Int? = null,
    val colorHex: Int? = null,
    val minWidthDp: Double? = null,
    val minHeightDp: Double? = null,
    val minWidthPx: Double? = null,
    val minHeightPx: Double? = null,
) {
    init {
        require((monoOnDark == null) == (monoOnLight == null))
        require(mono == null || monoOnLight == null)
    }
}

sealed interface ProgramIconShape {
    data class SimpleIcons(val artwork: ProgramIconArtwork) : ProgramIconShape
    data class Upstream(val artwork: ProgramIconArtwork) : ProgramIconShape
    data class Velo(@DrawableRes val drawable: Int) : ProgramIconShape
    data class Drawn(@DrawableRes val drawable: Int) : ProgramIconShape
    data class Placeholder(val monogram: String) : ProgramIconShape
}

internal fun iconMonogram(title: String, glyphID: String): String =
    (title.firstOrNull(Char::isLetterOrDigit) ?: glyphID.first(Char::isLetterOrDigit))
        .toString().uppercase(Locale.ROOT)
