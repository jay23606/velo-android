package io.github.yhzion.velo.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.luminance
import io.github.yhzion.velo.R
import io.github.yhzion.velo.ui.icon.IconGradient
import io.github.yhzion.velo.ui.icon.IconGradientStop
import io.github.yhzion.velo.ui.icon.IconGradientStyle
import io.github.yhzion.velo.ui.icon.IconMeshPoint
import io.github.yhzion.velo.ui.icon.IconPlate
import io.github.yhzion.velo.ui.icon.ShellIconTheme
import io.github.yhzion.velo.ui.icon.TabTileConfiguration
import io.github.yhzion.velo.ui.icon.brush
import io.github.yhzion.velo.ui.icon.isShell
import io.github.yhzion.velo.ui.icon.sourceBrush
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val ClaudeFill = Brush.verticalGradient(0f to Color(0xFFB55A2E), 0.6f to Color(0xFFA34B22), 1f to Color(0xFF96421B))
private val CodexFill = Brush.verticalGradient(listOf(Color.White, Color(0xFFE3E3E3)))
private val AntigravityFill = Brush.verticalGradient(listOf(Color.White, Color(0xFFEDF2FA)))
/** Original 9-point Google 4-color mesh flow for Antigravity, tuned for >=4.5:1 contrast on a light card. */
private val AntigravityGradient = IconGradient(
    stops = listOf(
        IconGradientStop(0xF5B400, false, 0.0),
        IconGradientStop(0xF45D1A, false, 0.125),
        IconGradientStop(0xEA4335, false, 0.25),
        IconGradientStop(0x22A84B, false, 0.375),
        IconGradientStop(0x2968E8, false, 0.5),
        IconGradientStop(0x4F63E8, false, 0.625),
        IconGradientStop(0x2563EB, false, 0.75),
        IconGradientStop(0x2563EB, false, 0.875),
        IconGradientStop(0x2563EB, false, 1.0),
    ),
    angleDegrees = 0.0,
    style = IconGradientStyle.Mesh,
    centerX = 0.5,
    centerY = 0.5,
    scale = 1.0,
    meshPoints = listOf(
        IconMeshPoint(0.286, 0.072, true),
        IconMeshPoint(0.624, 0.002, true),
        IconMeshPoint(0.816, 0.204, true),
        IconMeshPoint(0.164, 0.424, true),
        IconMeshPoint(0.420, 0.518, true),
        IconMeshPoint(0.936, 0.491, true),
        IconMeshPoint(0.125, 0.635, true),
        IconMeshPoint(0.516, 1.000, true),
        IconMeshPoint(0.969, 0.701, true),
    ),
    meshBackgroundIsWhite = true,
    meshBackgroundHex = 0x2665DE,
    meshBackgroundIsDisplayP3 = false,
    primaryStopIndex = 6,
)
/** omp's and pi's fills: the marks the app drew for them before the redesign. */
private val OmpFill = Brush.linearGradient(listOf(Color(0xFFEC5FCD), Color(0xFF696AFF)))
private val PiFill = SolidColor(Color(0xFF30556B))
private val AzureFill = Brush.verticalGradient(listOf(Color(0xFF0072C6), Color(0xFF005596)))
private val HerokuFill = Brush.verticalGradient(listOf(Color(0xFF6B48B8), Color(0xFF513296)))

/** A filled face's top highlight and a layer's rim (Tile board). */
private val FaceHighlight = Color.White.copy(alpha = 0.25f)
private val LayerRim = Color.White.copy(alpha = 0.18f)

/** How much of a tool's logo colour tints its layer's glass, so a layer behind the face still shows the program. */
private const val ToolLayerTint = 0.55f

/** Velo 2.43 artwork keyed by the resolved catalog ID. Command aliases belong to the core. */
internal class ClassicIcon(
    @DrawableRes val logo: Int? = null,
    val letter: String? = null,
    val ink: Color? = null,
    val fill: Brush? = null,
    val monospace: Boolean = false,
    val scale: Float = 0.6f,
    val tintable: Boolean = true,
    val markGradient: IconGradient? = null,
)

private val classicIcons = mapOf(
    "claude" to ClassicIcon(R.drawable.ic_brand_claude, ink = Color.White, fill = ClaudeFill),
    "antigravity" to ClassicIcon(
        R.drawable.ic_agent_antigravity, ink = Color(0xFF2665DE), fill = AntigravityFill,
        scale = 0.72f, markGradient = AntigravityGradient,
    ),
    "codex" to ClassicIcon(R.drawable.ic_agent_openai, ink = Color.Black, fill = CodexFill),
    "omp" to ClassicIcon(R.drawable.ic_agent_omp, ink = Color.White, fill = OmpFill),
    "pi" to ClassicIcon(R.drawable.ic_mark_pi, ink = Color.White, fill = PiFill, scale = 0.68f),
    "gemini" to ClassicIcon(R.drawable.ic_brand_googlegemini, ink = Color(0xFFA88FE2), scale = 0.74f),
    "opencode" to ClassicIcon(R.drawable.ic_brand_opencode),
    "copilot" to ClassicIcon(R.drawable.ic_mark_copilot),
    "cursor" to ClassicIcon(R.drawable.ic_brand_cursor),
    "kiro" to ClassicIcon(R.drawable.ic_mark_kiro, ink = Color(0xFFB794FF), scale = 0.66f),
    "amp" to ClassicIcon(R.drawable.ic_mark_amp, ink = Color(0xFFFF906B), scale = 0.74f),
    "kimi" to ClassicIcon(R.drawable.ic_brand_kimi),
    "bash" to ClassicIcon(R.drawable.ic_mark_bash, ink = Color(0xFF81C76B), scale = 0.66f),
    "vim" to ClassicIcon(R.drawable.ic_brand_vim, ink = Color(0xFF5FC46B), scale = 0.62f),
    "node" to ClassicIcon(R.drawable.ic_brand_nodedotjs, ink = Color(0xFF78B65F)),
    "github" to ClassicIcon(R.drawable.ic_brand_github, scale = 0.64f),
    "fish" to ClassicIcon(R.drawable.ic_mark_fish, ink = Color(0xFF71C6C2), scale = 0.76f),
    "bun" to ClassicIcon(R.drawable.ic_brand_bun),
    "pnpm" to ClassicIcon(R.drawable.ic_brand_pnpm, ink = Color(0xFFF69220)),
    "neovim" to ClassicIcon(R.drawable.ic_glyph_neovim, ink = Color(0xFF57A143), scale = 0.62f, tintable = false),
    "docker" to ClassicIcon(R.drawable.ic_brand_docker, ink = Color(0xFF2496ED)),
    "zsh" to ClassicIcon(R.drawable.ic_brand_zsh, ink = Color(0xFFFF6E3B), scale = 0.76f),
    "htop" to ClassicIcon(R.drawable.ic_brand_htop, ink = Color(0xFF3CD466), scale = 0.66f),
    "python" to ClassicIcon(R.drawable.ic_brand_python, ink = Color(0xFF5CA8E8)),
    "git" to ClassicIcon(R.drawable.ic_brand_git, ink = Color(0xFFFF594B)),
    "azure" to ClassicIcon(R.drawable.ic_drawn_azure, ink = Color.White, fill = AzureFill, scale = 0.76f),
    "heroku" to ClassicIcon(R.drawable.ic_drawn_heroku, ink = Color.White, fill = HerokuFill, scale = 0.74f),
    "terminal" to ClassicIcon(R.drawable.ic_drawn_terminal, scale = 0.80f),
)

internal fun classicIcon(glyphID: String): ClassicIcon? = classicIcons[glyphID]

private fun corner(size: Float) = (size * 0.27f).roundToInt().toFloat()

@Composable
internal fun ClassicLayer(icon: ClassicIcon, size: Dp, layer: TileLayer, mono: Boolean, modifier: Modifier) {
    val colors = VeloPalettes.dark.sheet
    val unit = VeloTheme.sizes.unit.value
    val radius = (corner(size.value / unit) * unit * layer.scale).dp
    val fill = if (mono) SolidColor(Color(0xFF353535)) else icon.fill ?: SolidColor(colors.glass)
    val tint = if (mono || icon.fill != null || icon.monospace) null else (icon.ink ?: colors.text).copy(alpha = ToolLayerTint)
    Box(modifier.drawBehind { drawLayer(fill, tint, radius.toPx(), layer.brightness, 1.dp.toPx() * layer.scale) })
}

internal fun ClassicIcon.side(width: Float): Int = (width * when {
    logo != null -> scale
    monospace -> 0.4f
    else -> 0.56f
}).roundToInt()

internal fun ClassicIcon.foreground(glyphID: String, mono: Boolean, config: TabTileConfiguration): Color {
    val colors = VeloPalettes.dark.sheet
    return when {
        mono -> if (config.darkSurface) Color.White else Color(0xFF303030)
        config.shellIconTheme == ShellIconTheme.Default || !isShell(glyphID) -> ink ?: colors.text
        config.shellIconTheme == ShellIconTheme.Accent -> (config.shellColors ?: colors).accent
        else -> (config.shellColors ?: colors).text
    }
}

@Composable
internal fun ClassicFace(icon: ClassicIcon, glyphID: String, size: Dp, mono: Boolean, config: TabTileConfiguration, tag: String?) {
    // Classic artwork and its default light ink were drawn together on a dark plate.
    // Only an explicit shell tint follows the surrounding surface.
    val themed = !mono && config.shellIconTheme != ShellIconTheme.Default && isShell(glyphID)
    val plate = if (themed && config.shellColors?.isLight == true) VeloTheme.standardSheet else VeloPalettes.dark.sheet
    ClassicPlate(icon, size, mono, config.darkSurface, plate)
    val ink = if (!icon.tintable && !mono) Color.Unspecified else icon.foreground(glyphID, mono, config)
    ClassicMark(icon, size, ink, tag, useGradient = !mono)
}

@Composable
internal fun ClassicPlate(
    icon: ClassicIcon, size: Dp, mono: Boolean, dark: Boolean, colors: SurfaceColors = VeloPalettes.dark.sheet,
) {
    val unit = VeloTheme.sizes.unit.value
    val radius = (corner(size.value / unit) * unit).dp
    val fill = if (mono) SolidColor(if (dark) Color(0xFF353535) else Color(0xFFDEDEDE)) else icon.fill ?: SolidColor(colors.glass)
    val rim = if (mono) LayerRim else colors.glassEdge
    Box(Modifier.size(size).drawWithCache {
        val r = radius.toPx()
        val highlight = if (icon.fill != null && !mono) topHighlight(this.size, r, 1.dp.toPx()) else null
        onDrawBehind { drawFace(fill, r, highlight, rim) }
    })
}

@Composable
internal fun ClassicMark(icon: ClassicIcon, size: Dp, ink: Color, tag: String? = null, useGradient: Boolean = false) {
    val unit = VeloTheme.sizes.unit.value
    val side = icon.side(size.value / unit) * unit
    fun Modifier.tagged(part: String) = if (tag == null) this else testTag("$tag-$part")
    if (icon.logo != null) {
        val gradient = icon.markGradient.takeIf { useGradient }
        val mod = Modifier.size(side.dp).tagged("logo").let { base ->
            if (gradient == null) base else base.graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }.drawWithCache {
                val brush = gradient.sourceBrush(this.size)
                onDrawWithContent {
                    drawContent()
                    drawRect(brush, blendMode = BlendMode.SrcIn)
                }
            }
        }
        Icon(painterResource(icon.logo), null, mod, tint = if (gradient != null) Color.White else ink)
    } else {
        Text(
            checkNotNull(icon.letter), Modifier.tagged("letter").semantics { hideFromAccessibility() }
                .height(side.dp).wrapContentHeight(unbounded = true),
            color = ink, maxLines = 1, fontSize = side.sp, lineHeight = side.sp,
            fontWeight = FontWeight.Bold, fontFamily = if (icon.monospace) FontFamily.Monospace else null,
        )
    }
}

/**
 * A layer behind the face: the fill with a tool's [tint] over it and a faint rim [line] wide, all
 * dimmed to [brightness], as the board's brightness filter dims the whole layer.
 */
private fun DrawScope.drawLayer(fill: Brush, tint: Color?, corner: Float, brightness: Float, line: Float) {
    val radius = CornerRadius(corner)
    drawRoundRect(fill, cornerRadius = radius)
    if (tint != null) drawRoundRect(tint, cornerRadius = radius)
    drawRoundRect(LayerRim, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(corner - line / 2), Stroke(line))
    drawRoundRect(Color.Black.copy(alpha = 1 - brightness), cornerRadius = radius)
}

/** A filled face's top highlight: the face's [outline] to clip to, and the [band] of it to draw. */
private class TopHighlight(val outline: Path, val band: Path)

/**
 * The top highlight of a face of [size] with corners of [radius]: an inset shadow one [line] down, a light line along
 * the top inside the round corners. Made once per size ([drawWithCache]), as the face is drawn again on every scroll.
 */
private fun topHighlight(size: Size, radius: Float, line: Float): TopHighlight {
    val outline = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius))) }
    val inner = Path().apply { addRoundRect(RoundRect(0f, line, size.width, size.height + line, CornerRadius(radius))) }
    return TopHighlight(outline, Path().apply { op(outline, inner, PathOperation.Difference) })
}

/** The face: the fill, and a filled tile's [highlight] or a glass tile's rim. */
private fun DrawScope.drawFace(fill: Brush, corner: Float, highlight: TopHighlight?, rim: Color, strokeWidth: Float = 1.dp.toPx()) {
    val radius = CornerRadius(corner)
    drawRoundRect(fill, cornerRadius = radius)
    if (highlight != null) {
        clipPath(highlight.outline) { drawPath(highlight.band, FaceHighlight) }
    } else {
        drawRoundRect(rim, Offset(strokeWidth / 2, strokeWidth / 2), Size(size.width - strokeWidth, size.height - strokeWidth), CornerRadius((corner - strokeWidth / 2).coerceAtLeast(0f)), Stroke(strokeWidth))
    }
}

/** Unified Velo square plate matching ClassicPlate's silhouette, corner radius, and quiet finish. */
internal fun Modifier.veloPlate(
    plate: IconPlate,
    radius: Dp,
    glassEdge: Color,
    unit: Dp = 1.dp,
    brightness: Float = 1f,
) = drawWithCache {
    if (size.minDimension <= 0f) return@drawWithCache onDrawBehind {}
    val r = radius.toPx().coerceIn(0f, size.minDimension / 2f)
    val line = unit.toPx()
    val mono = plate.monochrome
    val fill = when {
        mono -> SolidColor(if (plate.darkInkSurface) Color(0xFF353535) else Color(0xFFDEDEDE))
        plate.source != null -> plate.source.sourceBrush(size, neutral = false)
        else -> plate.brush(size)
    }
    val bg = plate.background
    val chroma = max(bg.red, max(bg.green, bg.blue)) - min(bg.red, min(bg.green, bg.blue))
    val darkGlass = !mono && plate.rim == null && bg.luminance() < 0.055f && chroma < 0.12f
    val rim = when {
        mono -> if (plate.darkInkSurface) LayerRim else Color.Black.copy(alpha = 0.14f)
        plate.rim != null -> plate.rim
        else -> glassEdge
    }
    val isBack = brightness < 1f
    val highlight = if (!isBack && !mono && !darkGlass && plate.rim == null) topHighlight(size, r, line) else null
    onDrawBehind {
        if (isBack) {
            drawLayer(fill, null, r, brightness, line)
        } else {
            drawFace(fill, r, highlight, rim, line)
        }
    }
}
