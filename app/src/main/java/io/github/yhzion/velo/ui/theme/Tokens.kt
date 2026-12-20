package io.github.yhzion.velo.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import io.github.yhzion.velo.TerminalPalette
import io.github.yhzion.velo.TerminalRole
import io.github.yhzion.velo.terminalContrast
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

// App colour roles and palettes. Sizes, spacing, radii and text styles live in Metrics.kt.
// For the original Rex for iOS values, docs/design-tokens.md gives the image and
// the pixel it was read from. The id after a value (D12, L06, MB2, …) names the image in that
// file. A value no image shows is marked "derived" with what it is derived from. A value the
// redesign canvas sets names its board (Tokens, Controls, Overlays); the redesign keeps the dark
// values read from the images and adds the sheet's group and the raised card.

/**
 * The local contract for [VeloSurface]. Read [VeloTheme.surface] for both the fill and
 * its content, including raised cards, search, selection and focus. Drawing code outside
 * composition accepts this value explicitly. Only palette definitions choose colours.
 */
@Immutable
class SurfaceColors(
    /** The fill of the area itself. */
    val surface: Color,
    /** Body text and the icons that go with it. */
    val text: Color,
    /** Captions, section headers and icons that are not the subject of their row. */
    val secondary: Color,
    /** Text and icons of something that takes no tap. Not held to a contrast ratio. */
    val disabled: Color,
    /** The fill of a glass control (a disc, a capsule, a field) on this surface. */
    val glass: Color,
    /** The light edge of a glass control: one line along its rim. */
    val glassEdge: Color,
    /** The glyph or label inside a glass control. */
    val onGlass: Color,
    /** The cell of a glass capsule that is selected or switched on. */
    val glassSelected: Color,
    /** The pill behind the selected row. */
    val selected: Color,
    /** A hairline between rows or groups. */
    val divider: Color,
    /** A switched-on toggle, an armed key or the working mark. See [actionText] for links. */
    val accent: Color,
    /** Text and glyphs on an [accent] fill. */
    val onAccent: Color,
    /** Connected, running, finished. */
    val ok: Color,
    /** Connecting, starting, waiting for the user. */
    val warning: Color,
    /** Failed or not connected; a destructive action, as a mark, an outline or a fill. */
    val danger: Color,
    /** A destructive action and an error, as text: an outlined button's label, a field's error line, a menu item. */
    val dangerText: Color,
    /** Text on a [danger] fill (a destructive confirm button). */
    val onDanger: Color,
    /** Outline for a selected [ListRow]. Settings use a check or a chevron instead. */
    val selectedEdge: Color = glassEdge,
    /** A raised card and its supporting text. Also used for group titles and inactive labels. */
    val raised: Color = surface,
    val textOnRaised: Color = secondary,
    /** An unfilled action's label. The accent may only clear the 3:1 threshold for marks. */
    val actionText: Color = accent,
    /** Hint and leading icon inside the field, independent of a selected row's caption. */
    val placeholder: Color = secondary,
    /** Keyboard focus on a choice or slider, independent of selection. */
    val focus: Color = accent,
    /** The cursor and field ring. An error replaces the ring with [danger]. */
    val fieldFocus: Color = focus,
    /** The slider knob and its silhouette on an inactive track or card. */
    val sliderKnob: Color = onAccent,
    val sliderKnobEdge: Color = sliderKnob,
    /** The enabled switch's thumb on the accent track. */
    val switchKnob: Color = Color.White,
)

/**
 * Colours for terminal search matches (#911): every visible match draws with [highlight] and
 * [onHighlight], and the active match draws with [active] and [onActive]. Both fills meet 3:1
 * against the theme's terminal backgrounds, [active] meets 3:1 against [highlight], and the
 * glyph on-colours meet 4.5:1 on their fills so matched cells bypass `textContrast`.
 */
@Immutable
class SearchColors(
    val highlight: Color,
    val onHighlight: Color,
    val active: Color,
    val onActive: Color,
)

/**
 * The ink of the marks drawn straight over the panes' terminal surfaces when the appearance's slot holds a terminal
 * look (#1174): a fast pinch's preview outline ([preview]) and the palette a pane move's place and floating panes draw
 * with on a card that shows its panes ([move]). Both start from the root palette's own pane focus and backdrop and are
 * read against the look's Background ([withTerminalMarks]).
 */
@Immutable
class TerminalMarks(val preview: Color, val move: SurfaceColors)

/**
 * Immutable data for one appearance. The owner of a surface provides one group to
 * [VeloSurface]. A Settings panel stays on [sheet] with a nested [settingsNav] for
 * the expanded column. [sidebar] belongs to the workspace outside that panel.
 */
@Immutable
data class VeloColors(
    val dark: Boolean,
    /** What shows between and around the panes, and behind the tab overview. */
    val backdrop: SurfaceColors,
    /** The workspace sidebar and its Filter field. Independent of Settings navigation. */
    val sidebar: SurfaceColors,
    /** Chrome beside the panes: the pane header, the key bar, the rail, the full screens. */
    val chrome: SurfaceColors,
    /** Surfaces that open over the panes: menus, dialogs, popovers, the command palette. */
    val overlay: SurfaceColors,
    /** Settings header, detail, and the single-column home including its search field. */
    val sheet: SurfaceColors,
    /** Expanded Settings navigation, including its search field, hits and empty state. */
    val settingsNav: SurfaceColors = sheet,
    /**
     * What is behind an overlay, as it looks under the scrim, where the overlay is exactly its
     * [SurfaceColors.surface]: the ground the surface colour was measured over.
     */
    val overlayAnchor: Color,
    /** How much of the lightness of what is behind an overlay shows in it: 0 none, 1 all of it. */
    val overlayLight: Float,
    /** How much of the colour of what is behind an overlay shows in it. */
    val overlayTint: Float,
    /** Laid over everything behind an open overlay. */
    val scrim: Color,
    /** The edge of the pane that takes the keys, composited over the backdrop by paneFrame. */
    val paneFocus: Color,
    /** Terminal search payload (#911). App appearance changes must leave this alone. */
    val search: SearchColors,
    /**
     * The ink of the marks drawn straight over a pane's terminal: the handle's pill, the grip's arc and a torn pane's
     * pill (#1153). It carries its own strength. The root gives it the applied terminal look ([withTerminalLook]);
     * without one it is the backdrop's text at [TerminalMarkAlpha], and so it stays under Server colors.
     */
    val markOnTerminal: Color = backdrop.text.copy(alpha = TerminalMarkAlpha),
    /**
     * The marks drawn straight over the panes' terminal surfaces under the terminal look applied to the appearance's
     * slot (#1174). Null while the appearance uses Server colors: the host's terminal background is unknown then, so
     * both marks keep the standard Dark palette (#140, #1113).
     */
    val terminalMarks: TerminalMarks? = null,
    /** The opaque tab title strip in tinted Dark; otherwise the title lies directly on the backdrop. */
    internal val paneCaptionTint: SurfaceColors? = null,
) {
    // Existing sheet callers. A component on another surface reads the local pair instead.
    val raised: Color get() = sheet.raised
    val textOnRaised: Color get() = sheet.textOnRaised

    /** A fast pinch's preview outline over the panes (#140): the look's ([terminalMarks]) or the standard Dark outline. */
    val previewEdge: Color get() = terminalMarks?.preview ?: VeloPalettes.dark.paneFocus

    /** A pane move's palette on a card that shows its panes (#1113): the look's ([terminalMarks]) or the standard Dark backdrop. */
    val moveOnTerminal: SurfaceColors get() = terminalMarks?.move ?: VeloPalettes.dark.backdrop

    /**
     * The material of an overlay as a colour matrix: twelve numbers, for red, green and blue each
     * the weights of the red, green and blue behind the overlay (0 to 1) and a constant. It is
     * applied to the blurred picture of what is behind the overlay, and the result is the
     * overlay's fill: its surface colour, moved by [overlayLight] of the lightness and
     * [overlayTint] of the colour of what is behind it under the scrim.
     */
    fun overlayMaterial(): FloatArray {
        val luma = floatArrayOf(0.2126f, 0.7152f, 0.0722f)
        val dimmed = 1f - scrim.alpha
        val anchor = overlayAnchor.red * luma[0] + overlayAnchor.green * luma[1] + overlayAnchor.blue * luma[2]
        val surface = floatArrayOf(overlay.surface.red, overlay.surface.green, overlay.surface.blue)
        return FloatArray(12) { i ->
            val channel = i / 4
            val from = i % 4
            if (from == 3) surface[channel] - overlayLight * anchor
            else dimmed * ((overlayLight - overlayTint) * luma[from] + if (from == channel) overlayTint else 0f)
        }
    }

    /** The colour an overlay shows where its blur holds [behind]: [overlayMaterial] applied to it. */
    fun overlayOver(behind: Color): Color {
        val m = overlayMaterial()
        fun channel(c: Int) = (m[c * 4] * behind.red + m[c * 4 + 1] * behind.green + m[c * 4 + 2] * behind.blue + m[c * 4 + 3]).coerceIn(0f, 1f)
        return Color(channel(0), channel(1), channel(2))
    }
}

/** Where the strength of a mark over the terminal starts. The built-in looks need no more. */
internal const val TerminalMarkAlpha = 0.55f
/** What a mark over the terminal must reach against the terminal's background, as WCAG 2.x counts contrast. */
internal const val TerminalMarkMinContrast = 3.0
private const val MarkAlphaStep = 0.01f

/**
 * [VeloColors] with its [markOnTerminal][VeloColors.markOnTerminal] drawn from the applied terminal look (#1153). Server
 * colors leaves the palette as it is: its mark stays the appearance's own text.
 */
internal fun VeloColors.withTerminalLook(look: TerminalPalette): VeloColors {
    val mark = terminalMark(look, markOnTerminal)
    return if (mark == markOnTerminal) this else copy(markOnTerminal = mark)
}

/**
 * The ink of the marks over the panes under the terminal look the person applied (#1153): its Foreground at the strength
 * it needs over its Background ([terminalMarkAlpha]). Server colors lets the host choose the terminal's look, which the
 * app cannot read, so there the mark is [fallback].
 */
internal fun terminalMark(look: TerminalPalette, fallback: Color): Color {
    if (look.colors.size != TerminalRole.entries.size) return fallback
    val ink = look[TerminalRole.Foreground]
    return Color(ink or (0xFF shl 24)).copy(alpha = terminalMarkAlpha(ink, look[TerminalRole.Background]))
}

/**
 * The strength a mark of [ink] needs over a terminal [background]: [TerminalMarkAlpha] where the mark reaches
 * [TerminalMarkMinContrast] there, a hundredth more at a time until it does, and never past opaque. The ratio is taken
 * against the byte a screen holds: of the two a channel may round to, the one nearest the background, so that the
 * drawing's own rounding cannot take the mark under the floor.
 */
internal fun terminalMarkAlpha(ink: Int, background: Int): Float {
    var alpha = TerminalMarkAlpha
    while (alpha < 1f && terminalContrast(markOver(ink, background, alpha), background) < TerminalMarkMinContrast) alpha = min(alpha + MarkAlphaStep, 1f)
    return alpha
}

/**
 * The colour a mark of [ink] at [alpha] leaves over [background], as the byte a screen holds it: each channel, of the two
 * bytes it may round to, the one nearest the background.
 */
internal fun markOver(ink: Int, background: Int, alpha: Float): Int {
    fun channel(shift: Int): Int {
        val from = ink shr shift and 255
        val over = from * alpha + (background shr shift and 255) * (1 - alpha)
        return (if (from >= background shr shift and 255) floor(over) else ceil(over)).toInt() shl shift
    }
    return channel(16) or channel(8) or channel(0)
}

object VeloPalettes {
    // The TOML in app/theme supplies the surface roles. Keep the pane outline and the
    // terminal's #911 search payload outside the appearance configuration. The outline is
    // composited over the appearance's backdrop (paneFrame), so each appearance has its own.
    private val darkPaneFocus = Color(0xB37FA6F5) // chrome accent at the existing 70% strength
    // derived (#1113): the light sidebar's accent at Dark's 70 %; Light's #205CC1 reaches only 2.93 over the light backdrop.
    private val lightPaneFocus = Color(0xB31D4B93)
    private val search = SearchColors(
        highlight = Color(0xFF8A6D1F), // #911 design sheet: dark search.highlight
        onHighlight = Color(0xFFF5F8FE), // #911 design sheet: dark search.onHighlight
        active = Color(0xFFFFC24B), // #911 design sheet: dark search.active
        onActive = Color(0xFF0F1015), // #911 design sheet: dark search.onActive
    )

    val dark = bundledDark(darkPaneFocus, search)
    val light = bundledLight(lightPaneFocus, search)
}

/** Historical iOS comparison data for contrast and program icon tests. Keep out of production paths. */
internal object ReferencePalettes {
    private val Backdrop = VeloPalettes.dark.backdrop
    private val OkOnDark = Backdrop.ok
    private val WarningOnDark = Backdrop.warning
    private val DangerOnDark = Backdrop.danger

    private val LightChrome = SurfaceColors(
        raised = Color(0xFFFFFFFF), // derived: a step lighter than chrome
        textOnRaised = Color(0xFF3C3C40), // derived: between chrome's text and secondary
        surface = Color(0xFFF9F9F9), // L06 pane card, L20 key bar strip
        text = Color(0xFF151616), // M01 pane header title
        secondary = Color(0xFF626164), // L01 pane header subtitle
        disabled = Color(0xFFA7A7A7), // derived: the glass rim, the lightest grey the Duo draws on this surface
        glass = Color(0xFFF5F5F5), // L06 rail discs, L01 tab capsule
        glassEdge = Color(0xFFA7A7A7), // M01 back disc rim
        onGlass = Color(0xFF2D2D2F), // L06 rail "…" dots
        glassSelected = Color(0xFFD4D2D3), // L01 tab capsule, selected cell
        selected = Color(0xFFE5E5E5), // derived: halfway from glass to its selected cell
        divider = Color(0xFFC7C7CA), // L06 layout thumbnail, the cell that is not selected
        accent = Color(0xFF336FB1), // L06 layout thumbnail, selected cell
        onAccent = Color(0xFFFFFFFF), // derived
        ok = Color(0xFF248A3D), // derived: the iOS system green of the light appearance, darker variant
        warning = Color(0xFFC93400), // derived: the iOS system orange, darker variant
        danger = Color(0xFFD70015), // derived: the iOS system red, darker variant
        dangerText = Color(0xFFD70015), // derived: as danger
        onDanger = Color(0xFFFFFFFF), // derived
        selectedEdge = Color(0xFF6E6E70), // derived (#917): on light glass the edge is darker than the cell: 4.7 over glass, 3.4 over the selected cell
    )

    val light = VeloColors(
        dark = false,
        backdrop = Backdrop,
        sidebar = SurfaceColors(
            surface = Color(0xFF000000), // L06
            text = Color(0xFFD5DDE4), // L06 row title, host label
            secondary = Color(0xFF8C8F94), // derived: Dark's (MB2); L06's group header #808088 is 4.27 on glass
            disabled = Color(0xFF5F6064), // derived: Dark's
            glass = Color(0xFF1D1D1D), // L06 "Search" capsule, eye and gear capsule
            glassEdge = Color(0xFF434343), // L06 "Search" capsule top rim
            onGlass = Color(0xFFD5DDE4), // derived: text (L06 eye glyph reads #D0D8DD)
            glassSelected = Color(0xFF383838), // derived: Dark's step from glass to its selected cell
            selected = Color(0xFF131313), // L06 selected row pill
            divider = Color(0xFF2B2C30), // derived: Dark's
            accent = Color(0xFF72ACFA), // L06 dot on the eye
            onAccent = Color(0xFF000000), // derived: the surface
            ok = OkOnDark, // derived: the iOS system green of the dark appearance
            warning = WarningOnDark, // derived: the iOS system orange of the dark appearance
            danger = DangerOnDark, // derived: the iOS system red of the dark appearance
            dangerText = DangerOnDark, // derived: as danger
            onDanger = Color(0xFF000000), // derived
            selectedEdge = Color(0xFF9EA2AA), // derived (#917): Dark's; the light sidebar's glass is dark too
        ),
        chrome = LightChrome,
        overlay = SurfaceColors(
            surface = Color(0xFFECEDF1), // MB1 sheet
            text = Color(0xFF18191E), // MB1 body text
            secondary = Color(0xFF555556), // derived: M03 link line #727271, darkened to 4.5 over the darkest the material gets
            disabled = Color(0xFF9A9BA0), // derived: halfway from the surface to secondary
            glass = Color(0xFFF2F1F6), // MB1 inner card
            glassEdge = Color(0xFFAEAFB3), // MB1 back disc rim
            onGlass = Color(0xFF191A1F), // MB1 back chevron
            glassSelected = Color(0xFFC2C3C8), // derived: chrome's step from glass to its selected cell
            selected = Color(0xFFCACBCE), // derived: darker than the material over any backdrop
            divider = Color(0xFFC6C6C8), // derived: chrome's divider on this surface
            accent = Color(0xFF336FB1), // L06, as chrome
            onAccent = Color(0xFFFFFFFF), // derived
            ok = Color(0xFF1E7B34), // derived: chrome's green darkened to 3 on a selected row
            warning = Color(0xFFC93400), // derived: chrome's
            danger = Color(0xFFB80012), // derived: chrome's red darkened to 4.5 as text over the darkest the material gets
            dangerText = Color(0xFFB80012), // derived: as danger
            onDanger = Color(0xFFFFFFFF), // derived
        ),
        sheet = LightChrome, // derived: the redesign draws no light settings
        overlayAnchor = Color(0xFFBDBEC2), // MB1 backdrop behind the sheet
        overlayLight = 0.10f, // derived: Dark's; here too the most at which every text keeps 4.5 over any colour
        overlayTint = 0.45f, // derived: as overlayLight
        scrim = Color(0x3B000000), // M03 against M01: the pane behind the menu is dimmed by black at 23 %
        paneFocus = Color(0xB363A2F6), // derived: the backdrop's accent at 70 %, as Dark's strength; chrome's #336FB1 reads 2.46 on black
        search = SearchColors(
            highlight = Color(0xFFA87A12), // #911 design sheet: daylight search.highlight
            onHighlight = Color(0xFF151616), // #911 design sheet: daylight search.onHighlight
            active = Color(0xFF5C1F06), // #911 design sheet: daylight search.active
            onActive = Color(0xFFFFFFFF), // #911 design sheet: daylight search.onActive
        ),
    )
}

/**
 * The colours of one group of Velo keycaps (Caps board, #381): the face and the skirt around it,
 * each from its top to its bottom, and the legend on the face. [topLight] is the strength of the
 * white line along the top of a face at rest.
 */
@Immutable
class KeyCapTone(
    val faceTop: Color, val faceBottom: Color, val skirtTop: Color, val skirtBottom: Color, val legend: Color,
    val topLight: Float = 0.08f,
)

/**
 * The Velo keycaps of the key bar (Caps board, #381): one look, with no theme and no setting,
 * the same in both appearances. A key's function picks its tone; an armed modifier is [latched].
 */
object KeyCapColors {
    /** Esc: the one signal colour on the bar. */
    val escape = KeyCapTone(Color(0xFFF05A2E), Color(0xFFE9532A), Color(0xFFA93A1A), Color(0xFF8F3015), legend = Color(0xFF1A0B05))
    /** The keys that type or edit: Tab, Enter, the symbols, Space, Paste, Backspace, Delete. */
    val base = KeyCapTone(Color(0xFF303135), Color(0xFF2D2E32), Color(0xFF1D1E21), Color(0xFF18191B), legend = Color(0xFFECECEC))
    /** Ctrl, Alt and Shift while they are not armed. */
    val modifier = KeyCapTone(Color(0xFF5A5C62), Color(0xFF56585E), Color(0xFF3C3D42), Color(0xFF333438), legend = Color(0xFFF4F4F4))
    /** The arrows, Home, End and the pages. The light face takes a stronger top light. */
    val navigation = KeyCapTone(Color(0xFFD4D3CF), Color(0xFFCDCCC8), Color(0xFF9C9B97), Color(0xFF8A8985), legend = Color(0xFF1A1A1C), topLight = 0.35f)
    /** An armed Ctrl, Alt or Shift, held down until the next key uses it. */
    val latched = KeyCapTone(Color(0xFF86ABF6), Color(0xFF7FA6F5), Color(0xFF3F5E9C), Color(0xFF334E84), legend = Color(0xFF0B0C11))

    /**
     * How much of a cap shows while the bar takes no key (the panes' input is paused): the whole cap, its skirt, face
     * and legend, so that every group's legend stays as readable on its face as it is, and the bar reads as paused.
     */
    const val pausedAlpha = 0.4f

    /**
     * The marks the Keyboard settings draw on a key while the bar is arranged (#382; the key bar canvas's Main board,
     * "edit marks"): the outline of a lifted key, the dashes of the place it lands in and of the place it left.
     */
    val mark = Color(0xFF7FA6F5)
}
