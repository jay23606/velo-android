package io.github.yhzion.velo.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import io.github.yhzion.velo.TerminalPalette
import io.github.yhzion.velo.TerminalRole
import io.github.yhzion.velo.terminalContrast
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// Tint with theme (#1115): the workspace surfaces under the applied terminal look. docs/design-tokens.md, "Tint with theme".

/** A colour in OKLCH: lightness from 0 (black) to 1 (white), chroma, and hue in radians. */
internal data class Oklch(val lightness: Double, val chroma: Double, val hue: Double) {
    private fun linear(chroma: Double): DoubleArray {
        val a = cos(hue) * chroma
        val b = sin(hue) * chroma
        fun cube(v: Double) = v * v * v
        val l = cube(lightness + 0.3963377774 * a + 0.2158037573 * b)
        val m = cube(lightness - 0.1055613458 * a - 0.0638541728 * b)
        val s = cube(lightness - 0.0894841775 * a - 1.2914855480 * b)
        return doubleArrayOf(
            4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
        )
    }

    fun fits(chroma: Double) = linear(chroma).all { it in 0.0..1.0 }

    /**
     * The colour as the byte a screen holds it: an opaque `0xAARRGGBB`. A chroma sRGB has no room for at this lightness
     * and hue is lowered, by halves, to the most it has.
     */
    fun argb(): Int {
        fun channel(v: Double): Int {
            val c = v.coerceIn(0.0, 1.0)
            val encoded = if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1.0 / 2.4) - 0.055
            return (encoded * 255).roundToInt().coerceIn(0, 255)
        }
        fun packed(c: Double): Int {
            val (r, g, b) = linear(c)
            return Opaque or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
        }
        if (fits(chroma)) return packed(chroma)
        var low = 0.0
        var high = chroma
        repeat(GamutSteps) {
            val half = (low + high) / 2
            if (fits(half)) low = half else high = half
        }
        return packed(low)
    }
}

/** [this], a colour as an `0xRRGGBB` or `0xAARRGGBB` int, in OKLCH. */
internal fun Int.toOklch(): Oklch {
    fun linear(shift: Int): Double {
        val v = (this shr shift and 255) / 255.0
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }
    val r = linear(16)
    val g = linear(8)
    val b = linear(0)
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    val a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
    val y = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
    return Oklch(0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s, hypot(a, y), atan2(y, a))
}

private const val Opaque = 0xFF000000.toInt()
/** How finely lightness is searched: two thousandths at a time, a step no eye tells apart. */
private const val LightnessStep = 0.002
/** A glass at or above this OKLCH lightness is white: sRGB holds no chroma for it at that lightness. */
internal const val WhiteGlassLightness = 0.999
/** A look whose Background has less chroma than this gives no hue to a white glass, which stays white. */
internal const val WhiteGlassMinChroma = 0.001
/** How far, in OKLCH lightness, a tinted white glass stays above the surface it lies on at the least. */
private const val WhiteGlassLift = 0.010
private const val GamutSteps = 16
/** What text must reach on what it is drawn on, and what a mark that carries meaning must reach, as WCAG 2.x counts contrast. */
internal const val TintTextFloor = 4.5
internal const val TintMarkFloor = 3.0
/** A hairline between rows or groups against each of the surfaces on its two sides. */
internal const val TintDividerFloor = 1.2

/** A colour on a ground, and the least contrast it must keep there. */
private class Floor(val ground: Int, val least: Double)

private fun reads(argb: Int, floors: List<Floor>) = floors.all { terminalContrast(argb, it.ground) >= it.least }
private fun textFloors(grounds: List<Int>) = grounds.map { Floor(it, TintTextFloor) }
private fun markFloors(grounds: List<Int>) = grounds.map { Floor(it, TintMarkFloor) }

/** A colour moved in lightness until it reads: where it stopped and whether that is far enough. */
private class Reading(val argb: Int, val lightness: Double, val reads: Boolean)

/**
 * [color] where it already reads on every [floor]; else the same hue and chroma at the nearest lightness on the [side]
 * of it (-1 darker, 1 lighter) where it does, as far as black or white. The ratio is taken on the byte a screen holds,
 * after sRGB has taken what chroma it had no room for.
 */
private fun reading(color: Oklch, side: Int, floors: List<Floor>): Reading {
    var at = color.lightness
    var argb = color.argb()
    while (!reads(argb, floors) && at > 0.0 && at < 1.0) {
        at = (at + side * LightnessStep).coerceIn(0.0, 1.0)
        argb = color.copy(lightness = at).argb()
    }
    return Reading(argb, at, reads(argb, floors))
}

/**
 * [color] as it is where it reads; else on whichever side of its lightness it reads at the smaller change; where neither
 * side gets there, the one that comes nearer, by its worst ratio against its floors.
 */
private fun nearest(color: Oklch, floors: List<Floor>): Reading {
    val asIs = color.argb()
    if (reads(asIs, floors)) return Reading(asIs, color.lightness, reads = true)
    fun worst(argb: Int) = floors.minOf { terminalContrast(argb, it.ground) / it.least }
    val darker = reading(color, -1, floors)
    val lighter = reading(color, 1, floors)
    return when {
        darker.reads && lighter.reads ->
            if (color.lightness - darker.lightness <= lighter.lightness - color.lightness) darker else lighter
        darker.reads -> darker
        lighter.reads -> lighter
        else -> if (worst(darker.argb) >= worst(lighter.argb)) darker else lighter
    }
}

/** The way [color] must move to leave the lightness of [fill]: away from it. */
private fun away(color: Oklch, fill: Int) = if (color.lightness < fill.toOklch().lightness) -1 else 1

/** Least OKLCH hue angle between the tint's accent and a state colour so a working dot and a waiting dot are told apart by hue (#1188). */
private const val AccentStateHueGap = 0.5
/** Below this chroma a colour reads as a grey and has no hue to clash with a state colour. */
private const val ReadableAccentChroma = 0.04
private const val TwoPi = 2 * Math.PI

private fun hueGap(a: Double, b: Double): Double = abs(a - b).let { min(it % TwoPi, TwoPi - it % TwoPi) }

/**
 * Tint with theme under one terminal look (#1115). A look has no accent of its own, so its Cursor is taken for it: the
 * one colour besides the ANSI set that every look names as its own highlight. Where the Cursor's hue sits within
 * [AccentStateHueGap] of a state colour's — Linen's brown by the warning orange, Ember's peach by it too — the working
 * dots and a waiting dot would share a hue (#1188), so the look's ANSI Blue is taken when it is a colour of its own
 * that stays apart as well; a look without one keeps its Cursor.
 */
private class Tint(look: TerminalPalette) {
    /** The look's Background: where every fill takes its hue and chroma. */
    private val ground = look[TerminalRole.Background].toOklch()
    private val ink = look[TerminalRole.Foreground].toOklch()
    private val cursor = look[TerminalRole.Cursor].toOklch()
    private val blue = look[TerminalRole.Blue].toOklch()
    private val foreground = look[TerminalRole.Foreground] or Opaque
    private val background = look[TerminalRole.Background] or Opaque
    /** The way text moves to read: toward black under a light look and toward white under a dark one, as the look's own text is. */
    private val inkSide = if (ink.lightness < ground.lightness) -1 else 1

    /** The accent for [base]'s state colours: the look's Cursor, or its ANSI Blue where the Cursor shares a state hue (#1188). */
    private fun accentFor(base: SurfaceColors): Oklch {
        val states = listOf(base.ok, base.warning, base.danger).map { it.toArgb().toOklch().hue }
        fun apart(c: Oklch) = c.chroma < ReadableAccentChroma || states.all { hueGap(c.hue, it) >= AccentStateHueGap }
        if (apart(cursor)) return cursor
        return if (blue.chroma >= ReadableAccentChroma && apart(blue)) blue else cursor
    }
    /** [base] with its own lightness and the look's hue and chroma. */
    private fun fill(base: Color) = filled(base.toArgb()).argb()

    /**
     * A white glass has no room in sRGB for any chroma at its own lightness, so its lightness is lowered only as far
     * as it needs to hold the look's chroma, and never closer than [WhiteGlassLift] above the surface it lies on. Where
     * the surface's step comes first, the glass keeps the chroma that sRGB holds there.
     */
    private fun glassFill(glass: Color, surface: Color): Int {
        val base = glass.toArgb().toOklch()
        if (base.lightness < WhiteGlassLightness || ground.chroma < WhiteGlassMinChroma) return fill(glass)
        val surfaceLightness = surface.toArgb().toOklch().lightness
        val floor = min(1.0, surfaceLightness + WhiteGlassLift)
        var at = base.lightness
        while (at > floor && !ground.copy(lightness = at).fits(ground.chroma)) at = maxOf(floor, at - LightnessStep)
        return ground.copy(lightness = at).argb()
    }

    private fun filled(argb: Int) = ground.copy(lightness = argb.toOklch().lightness)

    /** The pane focus outline: the accent at [PaneFocusAlpha] over the backdrop, strengthened to read there. */
    fun paneFocus(behind: Int, accents: List<Int>): Color {
        var best = accents.first()
        var bestAlpha = 1f
        var bestRatio = -1.0
        for (candidate in accents) {
            var alpha = PaneFocusAlpha
            while (alpha < 1f && terminalContrast(markOver(candidate, behind, alpha), behind) < TintMarkFloor) alpha = min(alpha + 0.01f, 1f)
            val ratio = terminalContrast(markOver(candidate, behind, alpha), behind)
            if (ratio > bestRatio) {
                best = candidate
                bestAlpha = alpha
                bestRatio = ratio
            }
        }
        return Color(best).copy(alpha = bestAlpha)
    }

    /** [base] in OKLCH: an ink keeps its own colour and is moved in lightness only. */
    private fun own(color: Color) = color.toArgb().toOklch()

    /**
     * [base] under the look. [glassText] says whether the group writes text on its glass controls; the backdrop's discs
     * carry glyphs only, so there nothing is asked of them.
     * [settingsControls] covers the sheet's unselected labels on glass and its switch thumb on the accent.
     */
    fun group(base: SurfaceColors, glassText: Boolean = true, settingsControls: Boolean = false): SurfaceColors {
        val accent = accentFor(base)
        val surface = fill(base.surface)
        val selected = fill(base.selected)
        val raised = if (base.raised == base.surface) surface else fill(base.raised)
        val glass = glassFill(base.glass, base.surface)
        val glassSelected = fill(base.glassSelected)
        val onGlassGrounds = if (glassText) listOf(glass, glassSelected) else emptyList()
        val behind = listOf(surface, selected, raised) + if (glassText) listOf(glass) else emptyList()
        val controlGrounds = if (settingsControls) behind + glassSelected else behind
        val divider = nearest(filled(base.divider.toArgb()), listOf(surface, selected, raised).map { Floor(it, TintDividerFloor) }).argb
        val text = reading(ink, inkSide, textFloors(listOf(surface, selected, raised))).argb
        val onGlass = if (glassText) reading(ink, inkSide, textFloors(onGlassGrounds)).argb else base.onGlass.toArgb()
        val secondary = reading(own(base.secondary), inkSide, textFloors(behind)).argb
        // The activity reason sits in a well of the text colour at 7 % over the row (ActivityRows): the accent reads there too.
        val wells = listOf(markOver(text, surface, ActivityWellAlpha), markOver(text, selected, ActivityWellAlpha))
        // Read as text too where a group writes in it: the zoom label on the backdrop, the activity reason on the sidebar.
        val accentFloors = textFloors(listOf(surface, selected) + wells) + markFloors(listOf(raised) + onGlassGrounds)
        // The look's own text or ground sits on the accent: the one that lets the accent stay nearest its own lightness
        // while it reads there, as the thumb of a toggle or the glyph of a segment that is on must.
        var accentFit: Reading? = null
        var onAccentInk = foreground
        for (on in listOf(foreground, background)) {
            val candidate = nearest(accent, accentFloors + Floor(on, TintTextFloor))
            val best = accentFit
            fun nearer() = abs(candidate.lightness - accent.lightness) < abs(best!!.lightness - accent.lightness)
            if (best == null || (candidate.reads && !best.reads) || (candidate.reads == best.reads && nearer())) {
                accentFit = candidate
                onAccentInk = on
            }
        }
        val accentRgb = accentFit!!.argb
        val onAccent = reading(onAccentInk.toOklch(), away(onAccentInk.toOklch(), accentRgb), textFloors(listOf(accentRgb))).argb
        // The state colours keep their own hue: a danger stays red and an ok stays green.
        fun state(color: Color) = reading(own(color), inkSide, markFloors(controlGrounds)).argb
        val ok = state(base.ok)
        val warning = state(base.warning)
        val danger = state(base.danger)
        val onDanger = reading(own(base.onDanger), away(own(base.onDanger), danger), textFloors(listOf(danger))).argb
        val dangerText = reading(own(base.dangerText), inkSide, textFloors(if (settingsControls) behind else listOf(surface, selected, raised))).argb
        // An unfilled action's label sits on every surface a button can be drawn on, glass included (PaneArea's Reconnect),
        // so it is the accent moved in lightness until it reads as text there, where the accent itself only clears marks.
        val buttonGrounds = textFloors(listOf(surface, selected, raised) + onGlassGrounds)
        val knob = if (base.sliderKnob == base.onAccent) Color(onAccent) else base.sliderKnob
        return SurfaceColors(
            surface = Color(surface),
            text = Color(text),
            secondary = Color(secondary),
            disabled = base.disabled,
            glass = Color(glass),
            glassEdge = Color(fill(base.glassEdge)),
            onGlass = Color(onGlass),
            glassSelected = Color(glassSelected),
            selected = Color(selected),
            divider = Color(divider),
            accent = Color(accentRgb),
            onAccent = Color(onAccent),
            ok = Color(ok),
            warning = Color(warning),
            danger = Color(danger),
            dangerText = Color(dangerText),
            onDanger = Color(onDanger),
            selectedEdge = Color(fill(base.selectedEdge)),
            raised = Color(raised),
            textOnRaised = when {
                settingsControls -> Color(reading(own(base.textOnRaised), inkSide, textFloors(controlGrounds)).argb)
                base.textOnRaised == base.secondary -> Color(secondary)
                else -> Color(reading(own(base.textOnRaised), inkSide, textFloors(listOf(raised))).argb)
            },
            actionText = if (base.actionText == base.accent) Color(reading(accentRgb.toOklch(), inkSide, buttonGrounds).argb)
                else Color(reading(own(base.actionText), inkSide, buttonGrounds).argb),
            placeholder = if (base.placeholder == base.secondary) Color(secondary)
                else Color(reading(own(base.placeholder), inkSide, if (glassText) textFloors(listOf(glass)) else emptyList()).argb),
            focus = Color(accentRgb),
            fieldFocus = Color(accentRgb),
            sliderKnob = knob,
            sliderKnobEdge = if (base.sliderKnobEdge == base.sliderKnob) knob else Color(fill(base.sliderKnobEdge)),
            switchKnob = if (settingsControls) Color(onAccent) else base.switchKnob,
        )
    }
}

private const val PaneFocusAlpha = 0.70f
/** The strength of the text colour in the well behind an activity row's reason (ActivityRows). */
private const val ActivityWellAlpha = 0.07f

/**
 * [VeloColors] under the terminal look of the appearance's slot (#1115). The workspace, Settings sheet and its
 * navigation column keep their fill lightness steps and take the look's Background hue and chroma. Text takes the
 * look's Foreground and the accent follows [Tint]; the other inks keep their colour. Lightness is adjusted for
 * contrast. Overlays, terminal search and [VeloColors.markOnTerminal] keep their own colours. Server colors has no
 * look to take, so the palette stays as it is.
 */
internal fun VeloColors.withTint(look: TerminalPalette): VeloColors {
    if (look.colors.size != TerminalRole.entries.size) return this
    val tint = Tint(look)
    val sidebar = tint.group(sidebar)
    val chrome = tint.group(chrome)
    val backdrop = tint.group(backdrop, glassText = false)
    val sheet = tint.group(sheet, settingsControls = true)
    return copy(
        backdrop = backdrop,
        sidebar = sidebar,
        chrome = chrome,
        // Black cannot take a hue without lifting the whole backdrop. Color just the caption with chrome's tint.
        paneCaptionTint = chrome.takeIf { dark },
        sheet = sheet,
        settingsNav = when {
            settingsNav === this.sidebar -> sidebar
            settingsNav === this.sheet -> sheet
            else -> tint.group(settingsNav)
        },
        paneFocus = tint.paneFocus(backdrop.surface.toArgb(), listOf(chrome.accent.toArgb(), sidebar.accent.toArgb())),
    )
}

/**
 * [VeloColors] with the marks drawn straight over the panes' terminal surfaces under the terminal look of the
 * appearance's slot (#1174): the fast pinch's preview outline ([TerminalMarks.preview]) and a pane move's palette on a
 * card that shows its panes ([TerminalMarks.move]). Both start from this palette's own [VeloColors.paneFocus] and
 * [VeloColors.backdrop] and are read against the look's Background: the outline and the move's accent and outline
 * reach [TintMarkFloor] there, the move's label [TintTextFloor] and its swap glyph [TintTextFloor] on that accent.
 * Server colors leaves the palette as it is: [VeloColors.terminalMarks] stays null and the marks keep the standard Dark palette.
 */
internal fun VeloColors.withTerminalMarks(look: TerminalPalette): VeloColors {
    if (look.colors.size != TerminalRole.entries.size) return this
    val ground = look[TerminalRole.Background] or Opaque
    val layer = backdrop
    fun atGround(argb: Int, floors: List<Floor>) = argb.toOklch().let { reading(it, away(it, ground), floors).argb }
    val accent = atGround(layer.accent.toArgb(), markFloors(listOf(ground)))
    val text = atGround(layer.text.toArgb(), textFloors(listOf(ground)))
    val edge = atGround(layer.glassEdge.toArgb(), markFloors(listOf(ground)))
    val onAccent = layer.onAccent.toArgb().toOklch().let { reading(it, away(it, accent), textFloors(listOf(accent))).argb }
    val move = SurfaceColors(
        surface = layer.surface,
        text = Color(text),
        secondary = layer.secondary,
        disabled = layer.disabled,
        glass = layer.glass,
        glassEdge = Color(edge),
        onGlass = layer.onGlass,
        glassSelected = layer.glassSelected,
        selected = layer.selected,
        divider = layer.divider,
        accent = Color(accent),
        onAccent = Color(onAccent),
        ok = layer.ok,
        warning = layer.warning,
        danger = layer.danger,
        dangerText = layer.dangerText,
        onDanger = layer.onDanger,
        selectedEdge = layer.selectedEdge,
        raised = layer.raised,
        textOnRaised = layer.textOnRaised,
        actionText = layer.actionText,
        placeholder = layer.placeholder,
        focus = layer.focus,
        fieldFocus = layer.fieldFocus,
        sliderKnob = layer.sliderKnob,
        sliderKnobEdge = layer.sliderKnobEdge,
    )
    return copy(terminalMarks = TerminalMarks(preview = outlineOver(paneFocus, ground), move = move))
}

/**
 * The pane outline drawn over the terminal ([VeloColors.previewEdge]): [ink] at its own alpha, strengthened a hundredth
 * at a time until it reaches [TintMarkFloor] over [ground], and where opaque does not reach it, the same hue and
 * chroma moved in lightness until it does.
 */
private fun outlineOver(ink: Color, ground: Int): Color {
    val rgb = ink.toArgb()
    fun ratio(alpha: Float) = terminalContrast(markOver(rgb, ground, alpha), ground)
    var alpha = ink.alpha
    while (alpha < 1f && ratio(alpha) < TintMarkFloor) alpha = min(alpha + OutlineAlphaStep, 1f)
    if (ratio(alpha) >= TintMarkFloor) return ink.copy(alpha = alpha)
    val opaque = rgb or Opaque
    val moved = reading(opaque.toOklch(), away(opaque.toOklch(), ground), markFloors(listOf(ground)))
    return Color(moved.argb)
}

private const val OutlineAlphaStep = 0.01f
