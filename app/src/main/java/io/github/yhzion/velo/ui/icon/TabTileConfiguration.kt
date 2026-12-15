package io.github.yhzion.velo.ui.icon

import io.github.yhzion.velo.ui.theme.SurfaceColors

enum class TileOrientation { Horizontal, Vertical }
enum class TileSwap { Motion, Fade }
enum class TileAttention { None, Bounce, Ripple }
enum class TileAttentionScope { Single, All }
enum class TileGradientStyle { Linear, Radial }
enum class TileBorderWidthMode { Absolute, Relative }
enum class IconBlendMode { Normal, SoftLight, Overlay, PlusLighter }

enum class TabIconColorMode(val saved: String, val label: String) {
    Always("always", "Always"), ActivePanes("activePanes", "For active panes"),
    ActiveTabs("activeTabs", "For active tabs"), Never("never", "Never");

    companion object {
        fun parse(value: String?) = entries.firstOrNull { it.saved == value } ?: Always
    }
}

enum class ShellIconTheme(val saved: String, val label: String) {
    Default("default", "Default artwork"), Theme("theme", "Theme colors"), Accent("accent", "Theme accent");

    companion object {
        fun parse(value: String?) = entries.firstOrNull { it.saved == value } ?: Default
    }
}

enum class TabTilePlace { Sidebar, Activity, Overview, Caption, Wheel, Stash, Minimized, Gallery }

data class TileReorderAnimation(
    val isEnabled: Boolean = true,
    val duration: Double = 0.32,
    val jumpAmount: Double = 0.29,
    val scaleAmount: Double = 0.18,
)

/** Only these 32 fields can vary with the appearance in a Rex configuration. */
data class TabTileAppearance(
    val gradientStrength: Double = 1.0,
    val gradientStyle: TileGradientStyle = TileGradientStyle.Radial,
    val gradientBlendMode: IconBlendMode = IconBlendMode.Normal,
    val gradientAngleDegrees: Double = 0.0,
    val gradientOffsetX: Double = 0.0,
    val gradientOffsetY: Double = -0.5,
    val gradientSizeX: Double = 3.0,
    val gradientSizeY: Double = 2.5,
    val highlightColorHex: Int = 0xFFFFFF,
    val highlightOpacity: Double = 1.0,
    val highlightBlendMode: IconBlendMode = IconBlendMode.SoftLight,
    val highlightOffsetY: Double = 1.0,
    val highlightSize: Double = 2.0,
    val borderColorHex: Int = 0xFFFFFF,
    val borderOpacity: Double = 1.0,
    val borderBlendMode: IconBlendMode = IconBlendMode.Normal,
    val borderSize: Double = 0.05,
    val innerShadowColorHex: Int = 0x000000,
    val innerShadowOpacity: Double = 0.1,
    val innerShadowBlendMode: IconBlendMode = IconBlendMode.Normal,
    val innerShadowSize: Double = 1.0,
    val outerShadowStrength: Double = 1.0,
    val isOuterShadowEnabled: Boolean = true,
    val outerShadowColorHex: Int = 0x000000,
    val outerShadowOpacity: Double = 0.05,
    val outerShadowRadius: Double = 2.0,
    val outerShadowOffsetY: Double = 1.0,
    val outerShadowContactRadiusScale: Double = 0.75,
    val outerShadowContactOpacityScale: Double = 0.1,
    val outerRimColorHex: Int = 0x000000,
    val outerRimOpacity: Double = 0.15,
    val outerRimWidth: Double = 0.75,
)

/**
 * Constructor defaults are the measured 2412 values. The generated catalog supplies its own
 * complete configuration. A Velo place applies its overrides after the appearance is selected.
 */
data class TabTileConfiguration(
    val orientation: TileOrientation = TileOrientation.Horizontal,
    val glyphScale: Double = 1.25,
    val glyphOffsetAmount: Double = 0.3,
    val cardScaleAmount: Double = 0.15,
    val cardRotationAmountDegrees: Double = 5.0,
    val cardYOffsetStep: Double = 0.0,
    val cardXOffsetStep: Double = 0.0,
    val maxIcons: Int = 10,
    val reserve: Int = 0,
    val gap: Double? = null,
    val animatesTransitions: Boolean = true,
    val animationDuration: Double = 0.15000000000000002,
    val springAmount: Double = 0.12,
    val dampingAmount: Double = 0.72,
    val scaleAmount: Double = 0.08,
    val animatesRotation: Boolean = true,
    val swapAnimation: TileSwap = TileSwap.Fade,
    val reorderAnimation: TileReorderAnimation = TileReorderAnimation(),
    val attentionAnimation: TileAttention = TileAttention.Bounce,
    val showsAttentionBadge: Boolean = true,
    val attentionScope: TileAttentionScope = TileAttentionScope.Single,
    val attentionDuration: Double = 0.7,
    val attentionSpringAmount: Double = 0.12,
    val attentionDampingAmount: Double = 0.72,
    val attentionJumpAmount: Double = 0.5,
    val attentionScaleAmount: Double = 0.05,
    val gradientStrength: Double = 1.0,
    val gradientStyle: TileGradientStyle = TileGradientStyle.Radial,
    val gradientBlendMode: IconBlendMode = IconBlendMode.Normal,
    val gradientAngleDegrees: Double = 0.0,
    val gradientOffsetX: Double = 0.0,
    val gradientOffsetY: Double = -0.5,
    val gradientSizeX: Double = 3.0,
    val gradientSizeY: Double = 2.5,
    val highlightColorHex: Int = 0xFFFFFF,
    val highlightOpacity: Double = 1.0,
    val highlightBlendMode: IconBlendMode = IconBlendMode.SoftLight,
    val highlightOffsetY: Double = 1.0,
    val highlightSize: Double = 2.0,
    val borderColorHex: Int = 0xFFFFFF,
    val borderOpacity: Double = 1.0,
    val borderBlendMode: IconBlendMode = IconBlendMode.Normal,
    val borderSize: Double = 0.05,
    val innerShadowColorHex: Int = 0x000000,
    val innerShadowOpacity: Double = 0.1,
    val innerShadowBlendMode: IconBlendMode = IconBlendMode.Normal,
    val innerShadowSize: Double = 1.0,
    val innerBorderWidth: Double = 0.0,
    val innerBorderWidthMode: TileBorderWidthMode = TileBorderWidthMode.Absolute,
    val innerStrokeColorHex: Int? = null,
    val innerStrokeOpacity: Double = 0.2,
    val innerStrokeBlendMode: IconBlendMode = IconBlendMode.Normal,
    val outerShadowStrength: Double = 1.0,
    val isOuterShadowEnabled: Boolean = true,
    val outerShadowColorHex: Int = 0x000000,
    val outerShadowOpacity: Double = 0.05,
    val outerShadowRadius: Double = 2.0,
    val outerShadowOffsetY: Double = 1.0,
    val outerShadowContactRadiusScale: Double = 0.75,
    val outerShadowContactOpacityScale: Double = 0.1,
    val outerRimColorHex: Int = 0x000000,
    val outerRimOpacity: Double = 0.15,
    val outerRimWidth: Double = 0.75,
    val cornerRadiusRatio: Double = 0.3,
    val lightAppearance: TabTileAppearance? = TabTileAppearance(),
    val darkAppearance: TabTileAppearance? = TabTileAppearance(
        gradientStrength = 0.9,
        gradientSizeX = 2.8000000000000003,
        gradientSizeY = 2.2,
        highlightOpacity = 0.2,
        highlightBlendMode = IconBlendMode.Normal,
        highlightOffsetY = 0.0,
        borderColorHex = 0x000000,
        borderSize = 0.005,
        innerShadowColorHex = 0xFFFFFF,
        outerShadowOpacity = 0.16,
        outerShadowContactRadiusScale = 0.35000000000000003,
        outerShadowContactOpacityScale = 0.75,
        outerRimOpacity = 0.4,
        outerRimWidth = 0.5,
    ),
    val place: TabTilePlace? = null,
    val darkSurface: Boolean = false,
    val tabIconColorMode: TabIconColorMode = TabIconColorMode.Always,
    val shellIconTheme: ShellIconTheme = ShellIconTheme.Default,
    val shellColors: SurfaceColors? = null,
) {
    fun forPlace(place: TabTilePlace, dark: Boolean): TabTileConfiguration {
        val appearance = if (dark) darkAppearance else lightAppearance
        val themed = if (appearance == null) this else copy(
            gradientStrength = appearance.gradientStrength,
            gradientStyle = appearance.gradientStyle,
            gradientBlendMode = appearance.gradientBlendMode,
            gradientAngleDegrees = appearance.gradientAngleDegrees,
            gradientOffsetX = appearance.gradientOffsetX,
            gradientOffsetY = appearance.gradientOffsetY,
            gradientSizeX = appearance.gradientSizeX,
            gradientSizeY = appearance.gradientSizeY,
            highlightColorHex = appearance.highlightColorHex,
            highlightOpacity = appearance.highlightOpacity,
            highlightBlendMode = appearance.highlightBlendMode,
            highlightOffsetY = appearance.highlightOffsetY,
            highlightSize = appearance.highlightSize,
            borderColorHex = appearance.borderColorHex,
            borderOpacity = appearance.borderOpacity,
            borderBlendMode = appearance.borderBlendMode,
            borderSize = appearance.borderSize,
            innerShadowColorHex = appearance.innerShadowColorHex,
            innerShadowOpacity = appearance.innerShadowOpacity,
            innerShadowBlendMode = appearance.innerShadowBlendMode,
            innerShadowSize = appearance.innerShadowSize,
            outerShadowStrength = appearance.outerShadowStrength,
            isOuterShadowEnabled = appearance.isOuterShadowEnabled,
            outerShadowColorHex = appearance.outerShadowColorHex,
            outerShadowOpacity = appearance.outerShadowOpacity,
            outerShadowRadius = appearance.outerShadowRadius,
            outerShadowOffsetY = appearance.outerShadowOffsetY,
            outerShadowContactRadiusScale = appearance.outerShadowContactRadiusScale,
            outerShadowContactOpacityScale = appearance.outerShadowContactOpacityScale,
            outerRimColorHex = appearance.outerRimColorHex,
            outerRimOpacity = appearance.outerRimOpacity,
            outerRimWidth = appearance.outerRimWidth,
        )
        // Velo reserves the fifth pane for the count. Keep the source's ten in the catalog.
        return themed.copy(place = place, darkSurface = dark, maxIcons = 4)
    }
}
