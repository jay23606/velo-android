package io.github.yhzion.velo.ui

import io.github.yhzion.velo.ContrastIssue
import io.github.yhzion.velo.ContrastLevel
import io.github.yhzion.velo.PaletteSlot
import io.github.yhzion.velo.TEXT_MIN_CONTRAST
import io.github.yhzion.velo.TerminalPalette
import io.github.yhzion.velo.TerminalPalettes
import io.github.yhzion.velo.TerminalRole
import io.github.yhzion.velo.WARN_MIN_CONTRAST
import io.github.yhzion.velo.terminalContrast
import io.github.yhzion.velo.terminalLuminance
import io.github.yhzion.velo.terminalPresets
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The generic example shown for Server colors (Tango), labelled as an example in the sample. */
internal val serverSampleColors = listOf(
    0xD3D7CF, 0x000000, 0xFFFFFF, 0x3465A4,
    0x2E3436, 0xCC0000, 0x4E9A06, 0xC4A000, 0x3465A4, 0x75507B, 0x06989A, 0xD3D7CF,
    0x555753, 0xEF2929, 0x8AE234, 0xFCE94F, 0x729FCF, 0xAD7FA8, 0x34E2E2, 0xEEEEEC,
)

internal fun isServerLook(palette: TerminalPalette) =
    palette.id == TerminalPalette.Remote.id && palette.colors.isEmpty()

internal fun sampleColors(palette: TerminalPalette) =
    if (isServerLook(palette)) serverSampleColors else palette.colors

/** Keys shared with the mockup's data-role hooks and test tags. */
internal val TerminalRole.key: String get() = when (this) {
    TerminalRole.Foreground -> "foreground"
    TerminalRole.Background -> "background"
    TerminalRole.Cursor -> "cursor"
    TerminalRole.Selection -> "selection"
    TerminalRole.Black -> "black"
    TerminalRole.Red -> "red"
    TerminalRole.Green -> "green"
    TerminalRole.Yellow -> "yellow"
    TerminalRole.Blue -> "blue"
    TerminalRole.Magenta -> "magenta"
    TerminalRole.Cyan -> "cyan"
    TerminalRole.White -> "white"
    TerminalRole.BrightBlack -> "bright-black"
    TerminalRole.BrightRed -> "bright-red"
    TerminalRole.BrightGreen -> "bright-green"
    TerminalRole.BrightYellow -> "bright-yellow"
    TerminalRole.BrightBlue -> "bright-blue"
    TerminalRole.BrightMagenta -> "bright-magenta"
    TerminalRole.BrightCyan -> "bright-cyan"
    TerminalRole.BrightWhite -> "bright-white"
}

internal val TerminalRole.plainName: String get() = when (this) {
    TerminalRole.Foreground -> "Text"
    TerminalRole.Background -> "Background"
    TerminalRole.Cursor -> "Cursor"
    TerminalRole.Selection -> "Selection"
    TerminalRole.Black -> "Black"
    TerminalRole.Red -> "Red"
    TerminalRole.Green -> "Green"
    TerminalRole.Yellow -> "Yellow"
    TerminalRole.Blue -> "Blue"
    TerminalRole.Magenta -> "Magenta"
    TerminalRole.Cyan -> "Cyan"
    TerminalRole.White -> "White"
    TerminalRole.BrightBlack -> "Gray"
    TerminalRole.BrightRed -> "Bright red"
    TerminalRole.BrightGreen -> "Bright green"
    TerminalRole.BrightYellow -> "Bright yellow"
    TerminalRole.BrightBlue -> "Bright blue"
    TerminalRole.BrightMagenta -> "Bright magenta"
    TerminalRole.BrightCyan -> "Bright cyan"
    TerminalRole.BrightWhite -> "Bright white"
}

internal val TerminalRole.what: String get() = when (this) {
    TerminalRole.Foreground -> "Normal text"
    TerminalRole.Background -> "Behind all text"
    TerminalRole.Cursor -> "Where your typing goes"
    TerminalRole.Selection -> "Text you highlight"
    TerminalRole.Black -> "Dark accents and shadows"
    TerminalRole.Red -> "Removed lines and errors"
    TerminalRole.Green -> "Added lines and success"
    TerminalRole.Yellow -> "Warnings"
    TerminalRole.Blue -> "Folders and paths"
    TerminalRole.Magenta -> "Branches and keywords"
    TerminalRole.Cyan -> "Prompts and links"
    TerminalRole.White -> "Light text"
    TerminalRole.BrightBlack -> "Comments and dimmed text"
    TerminalRole.BrightRed -> "Bold errors"
    TerminalRole.BrightGreen -> "Bold success"
    TerminalRole.BrightYellow -> "Bold warnings"
    TerminalRole.BrightBlue -> "Bold paths"
    TerminalRole.BrightMagenta -> "Bold keywords"
    TerminalRole.BrightCyan -> "Bold links"
    TerminalRole.BrightWhite -> "Brightest text"
}

internal val TerminalRole.techName: String get() = when (ordinal) {
    TerminalRole.Foreground.ordinal -> "Foreground"
    TerminalRole.Background.ordinal -> "Background"
    TerminalRole.Cursor.ordinal -> "Cursor"
    TerminalRole.Selection.ordinal -> "Selection background"
    TerminalRole.BrightBlack.ordinal -> "ANSI 8, bright black"
    else -> "ANSI ${ordinal - TerminalRole.Black.ordinal}"
}

/** As TalkBack reads a color role: "Red, removed lines and errors, #FF897B, selected". */
internal fun roleLabel(role: TerminalRole, colors: List<Int>, selected: Boolean, issue: ContrastIssue? = null): String {
    val why = when (issue?.level) {
        ContrastLevel.Block -> ", too hard to read"
        ContrastLevel.Warn -> ", hard to see"
        null -> ""
    }
    val hex = colors.getOrNull(role.ordinal)?.let(::hexOf) ?: ""
    return "${role.plainName}, ${role.what.lowercase()}, $hex$why${if (selected) ", selected" else ""}"
}

internal fun ratioText(ratio: Double): String =
    String.format(Locale.US, "%.1f:1", floor(ratio * 10.0) / 10.0)

internal fun inkOn(rgb: Int): Int = if (terminalLuminance(rgb) > .18) 0x000000 else 0xFFFFFF

internal data class Hsl(val h: Double, val s: Double, val l: Double)

internal fun toHsl(rgb: Int): Hsl {
    val r = (rgb shr 16 and 255) / 255.0
    val g = (rgb shr 8 and 255) / 255.0
    val b = (rgb and 255) / 255.0
    val mx = maxOf(r, g, b)
    val mn = minOf(r, g, b)
    val l = (mx + mn) / 2
    var h = 0.0
    var s = 0.0
    if (mx != mn) {
        val d = mx - mn
        s = if (l > .5) d / (2 - mx - mn) else d / (mx + mn)
        h = 60 * (when (mx) {
            r -> (g - b) / d + (if (g < b) 6 else 0)
            g -> (b - r) / d + 2
            else -> (r - g) / d + 4
        })
    }
    return Hsl(h, s, l)
}

internal fun fromHsl(h: Double, s: Double, l: Double): Int {
    val a = s * min(l, 1.0 - l)
    fun f(n: Double): Int {
        val k = ((n + h / 30) % 12.0 + 12.0) % 12.0
        val coal = maxOf(-1.0, minOf(k - 3.0, 9.0 - k, 1.0))
        return Math.round(255 * (l - a * coal)).toInt()
    }
    return (f(0.0) shl 16) or (f(8.0) shl 8) or f(4.0)
}

internal val paletteShadeSteps = doubleArrayOf(-.27, -.18, -.09, 0.0, .09, .18, .27)

/** Original color in the middle with three darker and three lighter shades of the same hue. */
internal fun paletteShades(rgb: Int): List<Int> {
    val (h, s, l) = toHsl(rgb)
    return paletteShadeSteps.map { step ->
        if (step == 0.0) rgb else fromHsl(h, s, min(.97, max(.03, l + step)))
    }
}

/**
 * Nearest color of the same hue that reaches the target against the background. For a palette's role it is guidance,
 * never applied silently; the key bar's focus ring takes it as it is (`keyRing`, #1157).
 */
internal fun readablePaletteColor(rgb: Int, background: Int, target: Double): Int {
    val (h, s, l) = toHsl(rgb)
    val dir = if (terminalLuminance(background) < .18) .01 else -.01
    var step = l
    while (step >= 0.0 && step <= 1.0) {
        val color = fromHsl(h, s, step)
        if (terminalContrast(color, background) >= target + .05) return color
        step += dir
    }
    return if (dir > 0) 0xFFFFFF else 0x000000
}

/** All names a saved look must differ from, ignoring case: Server colors, built-ins and saved looks. */
internal fun lookNames(palettes: TerminalPalettes): List<String> =
    listOf(TerminalPalette.Remote.name) + terminalPresets.map { it.name } + palettes.custom.map { it.name }

internal fun freeLookName(base: String, names: List<String>): String {
    var name = "$base copy"
    var number = 2
    while (names.any { it.equals(name, true) }) name = "$base copy ${number++}"
    return name
}

internal fun lookKind(palette: TerminalPalette, saved: Boolean): String = when {
    isServerLook(palette) -> "default"
    saved -> "saved look"
    palette.isLight -> "light look"
    else -> "dark look"
}

internal fun lookCardLabel(
    palette: TerminalPalette, saved: Boolean, inUse: Boolean, earlier: Boolean, previous: Boolean, tried: Boolean,
): String {
    val kind = lookKind(palette, saved)
    val inUsePart = when {
        inUse && earlier -> ", in use in an earlier version"
        inUse -> ", in use"
        else -> ""
    }
    val prevPart = if (previous && !inUse) ", previous look" else ""
    val triedPart = if (tried && !inUse) ", trying on" else ""
    return "${palette.name}, $kind$inUsePart$prevPart$triedPart"
}

/** The look as it is now: a saved look's saved entry or a built-in's current preset; [look] itself when it has neither. */
internal fun currentVersion(look: TerminalPalette, palettes: TerminalPalettes): TerminalPalette = when {
    isServerLook(look) -> look
    look.id != null -> terminalPresets.firstOrNull { it.id == look.id } ?: look
    else -> palettes.custom.firstOrNull { it.name.equals(look.name, true) } ?: look
}

/**
 * Whether panes use an earlier version of [active], the look applied in [slot]: a saved look saved again since it was
 * applied, or a built-in a later release retuned. "Use this look" then applies [currentVersion]. A current version of
 * the other family is not offered: the slot keeps what it has (#1116).
 */
internal fun earlierVersionInUse(slot: PaletteSlot, active: TerminalPalette, palettes: TerminalPalettes): Boolean {
    val current = currentVersion(active, palettes)
    return current != active && slot.accepts(current)
}

internal fun roleIssueEffect(role: TerminalRole, candidate: Int, colors: List<Int>): ContrastLevel? {
    val background = colors[TerminalRole.Background.ordinal]
    return when {
        role == TerminalRole.Background -> {
            val ratio = terminalContrast(colors[TerminalRole.Foreground.ordinal], candidate)
            if (ratio < TEXT_MIN_CONTRAST) ContrastLevel.Block else null
        }
        role == TerminalRole.Foreground -> {
            val ratio = terminalContrast(candidate, background)
            if (ratio < TEXT_MIN_CONTRAST) ContrastLevel.Block else null
        }
        else -> {
            val ratio = terminalContrast(candidate, background)
            if (ratio < WARN_MIN_CONTRAST) ContrastLevel.Warn else null
        }
    }
}

internal fun shadeLabel(role: TerminalRole, step: Double): String {
    if (step == 0.0) return "${role.plainName}, current"
    val count = (abs(step) / .09).roundToInt()
    return "${role.plainName}, ${if (step < 0) "darker" else "lighter"} $count"
}

internal fun suggestionDescription(
    label: String, color: Int, effect: ContrastLevel?, role: TerminalRole, selected: Boolean,
): String {
    val why = when (effect) {
        ContrastLevel.Warn -> ", hard to see"
        ContrastLevel.Block -> if (role == TerminalRole.Background) ", text too hard to read" else ", too hard to read"
        null -> ""
    }
    return "$label, ${hexOf(color)}$why${if (selected) ", selected" else ""}"
}
