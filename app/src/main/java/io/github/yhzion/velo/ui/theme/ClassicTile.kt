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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import io.github.yhzion.velo.R
import io.github.yhzion.velo.ui.icon.ShellIconTheme
import io.github.yhzion.velo.ui.icon.TabTileConfiguration
import io.github.yhzion.velo.ui.icon.isShell
import kotlin.math.roundToInt

private val ClaudeFill = Brush.verticalGradient(0f to Color(0xFFD59773), 0.6f to Color(0xFFC27649), 1f to Color(0xFFBB7146))
private val CodexFill = Brush.verticalGradient(listOf(Color.White, Color(0xFFE3E3E3)))
/** omp's and pi's fills: the marks the app drew for them before the redesign. */
private val OmpFill = Brush.linearGradient(listOf(Color(0xFFEC5FCD), Color(0xFF696AFF)))
private val PiFill = SolidColor(Color(0xFF30556B))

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
)

private val classicIcons = mapOf(
    "claude" to ClassicIcon(R.drawable.ic_brand_claude, ink = Color.White, fill = ClaudeFill),
    "antigravity" to ClassicIcon(R.drawable.ic_agent_antigravity),
    "codex" to ClassicIcon(R.drawable.ic_agent_openai, ink = Color.Black, fill = CodexFill),
    "omp" to ClassicIcon(R.drawable.ic_agent_omp, ink = Color.White, fill = OmpFill),
    "pi" to ClassicIcon(R.drawable.ic_mark_pi, ink = Color.White, fill = PiFill),
    "gemini" to ClassicIcon(R.drawable.ic_brand_googlegemini, ink = Color(0xFF8E75B2)),
    "opencode" to ClassicIcon(R.drawable.ic_brand_opencode),
    "copilot" to ClassicIcon(R.drawable.ic_mark_copilot),
    "cursor" to ClassicIcon(R.drawable.ic_brand_cursor),
    "kiro" to ClassicIcon(R.drawable.ic_mark_kiro, ink = Color(0xFFB794FF)),
    "amp" to ClassicIcon(R.drawable.ic_mark_amp, ink = Color(0xFFFF906B)),
    "kimi" to ClassicIcon(R.drawable.ic_brand_kimi),
    "bash" to ClassicIcon(R.drawable.ic_mark_bash, ink = Color(0xFF81C76B)),
    "vim" to ClassicIcon(R.drawable.ic_brand_vim, ink = Color(0xFF64B76D)),
    "node" to ClassicIcon(R.drawable.ic_brand_nodedotjs, ink = Color(0xFF78B65F)),
    "github" to ClassicIcon(R.drawable.ic_brand_github),
    "fish" to ClassicIcon(R.drawable.ic_mark_fish, ink = Color(0xFF71C6C2)),
    "bun" to ClassicIcon(R.drawable.ic_brand_bun),
    "pnpm" to ClassicIcon(R.drawable.ic_brand_pnpm, ink = Color(0xFFF69220)),
    "neovim" to ClassicIcon(R.drawable.ic_brand_neovim, ink = Color(0xFF57A143)),
    "docker" to ClassicIcon(R.drawable.ic_brand_docker, ink = Color(0xFF2496ED)),
    "zsh" to ClassicIcon(R.drawable.ic_brand_zsh, ink = Color(0xFFF15A24)),
    "htop" to ClassicIcon(R.drawable.ic_brand_htop, ink = Color(0xFF009020)),
    "python" to ClassicIcon(R.drawable.ic_brand_python, ink = Color(0xFF3776AB)),
    "git" to ClassicIcon(R.drawable.ic_brand_git, ink = Color(0xFFF03C2E)),
    "azure" to ClassicIcon(letter = "A"),
    "heroku" to ClassicIcon(letter = "H"),
    "terminal" to ClassicIcon(letter = ">_", monospace = true),
)

internal fun classicIcon(glyphID: String): ClassicIcon? = classicIcons[glyphID]

private fun corner(size: Float) = (size * 0.27f).roundToInt().toFloat()

@Composable
internal fun ClassicLayer(icon: ClassicIcon, size: Dp, layer: TileLayer, mono: Boolean, modifier: Modifier) {
    val colors = VeloTheme.colors.sheet
    val unit = VeloTheme.sizes.unit.value
    val radius = (corner(size.value / unit) * unit * layer.scale).dp
    val fill = if (mono) SolidColor(Color(0xFF353535)) else icon.fill ?: SolidColor(colors.glass)
    val tint = if (mono || icon.fill != null || icon.monospace) null else (icon.ink ?: colors.text).copy(alpha = ToolLayerTint)
    Box(modifier.drawBehind { drawLayer(fill, tint, radius.toPx(), layer.brightness, 1.dp.toPx() * layer.scale) })
}

internal fun ClassicIcon.side(width: Float): Int = (width * when {
    logo != null -> 0.6f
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
    ClassicPlate(icon, size, mono, config.darkSurface)
    ClassicMark(icon, size, icon.foreground(glyphID, mono, config), tag)
}

@Composable
internal fun ClassicPlate(icon: ClassicIcon, size: Dp, mono: Boolean, dark: Boolean) {
    val colors = VeloTheme.colors.sheet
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
internal fun ClassicMark(icon: ClassicIcon, size: Dp, ink: Color, tag: String? = null) {
    val unit = VeloTheme.sizes.unit.value
    val side = icon.side(size.value / unit) * unit
    fun Modifier.tagged(part: String) = if (tag == null) this else testTag("$tag-$part")
    if (icon.logo != null) {
        Icon(painterResource(icon.logo), null, Modifier.size(side.dp).tagged("logo"), tint = ink)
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
private fun DrawScope.drawFace(fill: Brush, corner: Float, highlight: TopHighlight?, rim: Color) {
    val radius = CornerRadius(corner)
    drawRoundRect(fill, cornerRadius = radius)
    if (highlight != null) {
        clipPath(highlight.outline) { drawPath(highlight.band, FaceHighlight) }
    } else {
        val line = 1.dp.toPx()
        drawRoundRect(rim, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(corner - line / 2), Stroke(line))
    }
}
