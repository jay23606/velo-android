package io.github.yhzion.velo.ui.icon

import androidx.compose.ui.graphics.Color
import io.github.yhzion.velo.ui.theme.TileDot

/** One pane's presentation. Repeated instances of the same program can have different states. */
data class ProgramIconInfo(
    val glyphID: String,
    val label: String,
    val shape: ProgramIconShape,
    val background: Color,
    val foreground: Color,
    val instanceID: String = glyphID,
    val zOrder: Int = 0,
    val isPlaceholder: Boolean = false,
    val backgroundGradient: IconGradient? = null,
    val foregroundGradient: IconGradient? = null,
    val glyphBackground: Color? = null,
    val glyphBackgroundOpacity: Double = 1.0,
    val cardFillOpacity: Double = 1.0,
    val monochrome: Boolean = false,
    val monochromeGlyphOpacity: Double = 1.0,
    val monochromeCardGradient: IconGradient? = null,
    val badge: TileDot? = null,
    val progress: Int? = null,
    val activeTab: Boolean = false,
    val activePane: Boolean = false,
)
