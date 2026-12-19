package io.github.yhzion.velo

import android.content.SharedPreferences
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.pow

internal const val TERMINAL_PALETTE_SETTING = "terminalPalette"
/** Each slot's look, Light then Dark: what a core reads a block's colors against as this phone's own (#1158). */
internal const val TERMINAL_LOOKS_SETTING = "terminalLooks"
private const val STORE = "terminalPalettesV1"
internal const val OLD_REMOTE_NAME = "Remote default"
internal const val LIGHT_REPRESENTATIVE_ID = "paper"
internal const val DARK_REPRESENTATIVE_ID = "eclipse"

/** Text (Foreground) must reach this contrast against the background to be saved. */
internal const val TEXT_MIN_CONTRAST = 4.5
/** Other roles below this contrast warn, but may still be saved. */
internal const val WARN_MIN_CONTRAST = 3.0

internal enum class ContrastLevel { Block, Warn }
internal data class ContrastIssue(val level: ContrastLevel, val ratio: Double)

/** Order shared with the local core. The background also supplies the ink on a selection or block cursor. */
internal enum class TerminalRole(val label: String) {
    Foreground("Foreground"), Background("Background"), Cursor("Cursor"), Selection("Selection"),
    Black("Black"), Red("Red"), Green("Green"), Yellow("Yellow"), Blue("Blue"), Magenta("Magenta"), Cyan("Cyan"), White("White"),
    BrightBlack("Bright black"), BrightRed("Bright red"), BrightGreen("Bright green"), BrightYellow("Bright yellow"),
    BrightBlue("Bright blue"), BrightMagenta("Bright magenta"), BrightCyan("Bright cyan"), BrightWhite("Bright white"),
}

/** RGB only. Never send names, custom entries or the undo history to a terminal. */
@Serializable
internal data class TerminalPalette(val name: String, val colors: List<Int>, val id: String? = null) {
    companion object {
        val Remote = TerminalPalette("Server colors", emptyList(), id = "remote")
    }

    operator fun get(role: TerminalRole) = colors[role.ordinal]
    val isLight get() = luminance(this[TerminalRole.Background]) > luminance(this[TerminalRole.Foreground])
    fun wire() = JsonArray(colors.map { JsonPrimitive(it) })

    /** Text below 4.5:1 against the background blocks saving; other roles only warn. */
    fun valid() = validName(name) && colors.size == TerminalRole.entries.size &&
        colors.all { it in 0..0xFFFFFF } &&
        terminalContrast(this[TerminalRole.Foreground], this[TerminalRole.Background]) >= TEXT_MIN_CONTRAST

    /** Contrast warnings for the adjust screen. Background is not a role that can be "hard to read" itself. */
    fun issues(): Map<TerminalRole, ContrastIssue> {
        if (colors.size != TerminalRole.entries.size) return emptyMap()
        val background = this[TerminalRole.Background]
        return TerminalRole.entries.mapNotNull { role ->
            if (role == TerminalRole.Background) return@mapNotNull null
            val ratio = terminalContrast(this[role], background)
            val level = when {
                role == TerminalRole.Foreground && ratio < TEXT_MIN_CONTRAST -> ContrastLevel.Block
                role != TerminalRole.Foreground && ratio < WARN_MIN_CONTRAST -> ContrastLevel.Warn
                else -> null
            }
            level?.let { role to ContrastIssue(it, ratio) }
        }.toMap()
    }
}


/** A curated preset's stable identity; its name and colours may change in later releases. */
private fun preset(id: String, name: String, colors: List<Int>) = TerminalPalette(name, colors, id)
// Original Velo palettes. Each has four terminal roles, eight ANSI colors and their bright variants.
internal val terminalPresets = listOf(
    preset("harbor", "Harbor", listOf(
        0xDCEAF6, 0x0D1B2A, 0x7DF4DA, 0x80BDF1,
        0x8896A6, 0xFF8689, 0x70D19F, 0xF4CB72, 0x82B5F7, 0xD59DEE, 0x59C9D9, 0xC3D2E2,
        0xA1B0C3, 0xFFB5AC, 0x98F4BB, 0xFFE4A2, 0xA4D4FF, 0xF4B9FF, 0x90EBEC, 0xF3FBFF,
    )),
    preset("orchard", "Orchard", listOf(
        0xE2F5DD, 0x11201B, 0xDBFF92, 0x99DAAA,
        0x879D8E, 0xFA9683, 0xB4D573, 0xE7CB8D, 0x8AAFEA, 0xF6A7BD, 0x68C8AD, 0xC5D1B2,
        0xA4BDA5, 0xFFBBA1, 0xDBF792, 0xFFE0AA, 0xB3D5FF, 0xFFD4DF, 0x84EBCD, 0xF0FFF0,
    )),
    preset("ember", "Ember", listOf(
        0xFFE7D1, 0x271819, 0xFFB779, 0xE5A6A2,
        0xAC9090, 0xFF897B, 0xBCCE84, 0xF7BC6C, 0x97BAF0, 0xE6A4EF, 0x8ECAC3, 0xE6C6AF,
        0xC4A79D, 0xFFADA2, 0xE0F3AE, 0xFFDA95, 0xBDD5FF, 0xF1C2FF, 0xAAEEEB, 0xFFF7EB,
    )),
    preset("eclipse", "Eclipse", listOf(
        0xFFFFFF, 0x030409, 0xFEF178, 0x9FABFF,
        0x858995, 0xFF637C, 0x4AE896, 0xFACC40, 0x7399FF, 0xDC83FF, 0x33DAF5, 0xDADCE7,
        0xB6BDCC, 0xFF96AC, 0x92FFB9, 0xFFF899, 0xA8BDFF, 0xF6AEFF, 0x94F8FF, 0xF6F9FF,
    )),
    preset("linen", "Linen", listOf(
        0x392F28, 0xFFF7E9, 0x8D4324, 0x74583C,
        0x302923, 0xA33030, 0x3B692B, 0x875116, 0x325B92, 0x854178, 0x1E696A, 0x6D6155,
        0x53473A, 0x842323, 0x244C24, 0x654009, 0x143F76, 0x64275D, 0x154A4B, 0x514C48,
    )),
    preset("glacier", "Glacier", listOf(
        0x183040, 0xEDF7FF, 0x265198, 0x165671,
        0x162B38, 0x973446, 0x1C6049, 0x78511B, 0x2E5699, 0x753A86, 0x126171, 0x5B666E,
        0x354E60, 0x801838, 0x164435, 0x5F3A04, 0x14386B, 0x572463, 0x13454D, 0x485762,
    )),
    preset("petal", "Petal", listOf(
        0x43273B, 0xFFF2F6, 0xA12C69, 0x714069,
        0x31232A, 0xB12051, 0x356040, 0x825022, 0x434F99, 0x873C7D, 0x1F6469, 0x735A68,
        0x593844, 0x8D1A39, 0x244831, 0x663816, 0x2E376C, 0x621958, 0x124549, 0x594751,
    )),
    preset("paper", "Paper", listOf(
        0x181818, 0xFFFFFF, 0x0C2C68, 0x394560,
        0x121212, 0xA31F22, 0x205926, 0x705005, 0x183FA4, 0x702179, 0x10565A, 0x626262,
        0x343434, 0x771619, 0x0E3E15, 0x493607, 0x0F2862, 0x49174F, 0x123738, 0x494949,
    )),
)

internal fun terminalLuminance(rgb: Int): Double {
    fun channel(shift: Int): Double {
        val n = (rgb shr shift and 255) / 255.0
        return if (n <= .04045) n / 12.92 else ((n + .055) / 1.055).pow(2.4)
    }
    return .2126 * channel(16) + .7152 * channel(8) + .0722 * channel(0)
}

private fun luminance(rgb: Int) = terminalLuminance(rgb)

internal fun terminalContrast(first: Int, second: Int): Double {
    val a = luminance(first)
    val b = luminance(second)
    return (maxOf(a, b) + .05) / (minOf(a, b) + .05)
}

private fun validName(name: String) = name.isNotBlank() && name == name.trim() && name.length <= 32 &&
    name.none { it.isISOControl() || it.category == CharCategory.FORMAT || it == '\u2028' || it == '\u2029' }

/** Appearance slot for a terminal palette (#1116). */
internal enum class PaletteSlot {
    Light, Dark;

    /** Server colors fits either slot; any concrete look must be valid and match this slot's family (#1116). */
    fun accepts(palette: TerminalPalette): Boolean =
        palette == TerminalPalette.Remote || (palette.valid() && palette.isLight == (this == Light))

    /** The built-in representative paired into this slot during legacy migration (#1116). */
    val representative: TerminalPalette
        get() = terminalPresets.single { it.id == if (this == Light) LIGHT_REPRESENTATIVE_ID else DARK_REPRESENTATIVE_ID }

    val other: PaletteSlot
        get() = if (this == Light) Dark else Light

    companion object {
        fun forDark(isDark: Boolean): PaletteSlot = if (isDark) Dark else Light
        fun forAppearance(appearance: AppAppearance): PaletteSlot = forDark(appearance.isDark)
        fun of(palette: TerminalPalette): PaletteSlot = if (palette.isLight) Light else Dark
    }
}

/** One appearance slot's applied and previous palette snapshots (#1116). */
@Serializable
internal data class TerminalPaletteSlot(
    val active: TerminalPalette = TerminalPalette.Remote,
    val previous: TerminalPalette? = null,
) {
    internal fun mapSnapshots(transform: (TerminalPalette) -> TerminalPalette) =
        copy(active = transform(active), previous = previous?.let(transform))
}

/**
 * Applied and previous colors are snapshots per appearance slot (#1116). Saving over a named palette cannot
 * recolor a pane, even after a restart, and Undo can still restore the exact earlier version for that slot.
 */
@Serializable
internal data class TerminalPalettes(
    val light: TerminalPaletteSlot = TerminalPaletteSlot(),
    val dark: TerminalPaletteSlot = TerminalPaletteSlot(),
    val custom: List<TerminalPalette> = emptyList(),
) {
    /** Returns the slot state for [slot] (#1116). */
    fun slot(slot: PaletteSlot): TerminalPaletteSlot = when (slot) {
        PaletteSlot.Light -> light
        PaletteSlot.Dark -> dark
    }

    /** Returns the slot state for the resolved [appearance] (#1116). */
    fun slot(appearance: AppAppearance): TerminalPaletteSlot = slot(PaletteSlot.forAppearance(appearance))

    /** Returns the slot state for the resolved dark flag (#1116). */
    fun slot(isDark: Boolean): TerminalPaletteSlot = slot(PaletteSlot.forDark(isDark))

    /** Returns the active palette for [slot] (#1116). */
    fun activeFor(slot: PaletteSlot): TerminalPalette = slot(slot).active

    /** Returns the active palette for the resolved [appearance] (#1116). */
    fun activeFor(appearance: AppAppearance): TerminalPalette = slot(appearance).active

    /** Returns the active palette for the resolved dark flag (#1116). */
    fun activeFor(isDark: Boolean): TerminalPalette = slot(isDark).active

    /** The value of [TERMINAL_LOOKS_SETTING]: each slot's look as [TerminalPalette.wire] has it, Light then Dark (#1158). */
    fun looksWire() = JsonArray(listOf(light.active.wire(), dark.active.wire()))

    fun nameError(name: String, editing: TerminalPalette?): String? = when {
        name.isEmpty() -> "Enter a name"
        name != name.trim() -> "Remove the spaces at the start or end"
        name.length > 32 -> "Use 32 characters or fewer (${name.length} now)"
        !validName(name) -> "Enter a name with 1 to 32 characters."
        (reserved(name) && !(editing != null && editing.name.equals(name, true))) ||
            custom.any { it != editing && it.name.equals(name, true) } -> "“$name” is already a look"
        else -> null
    }

    /**
     * Keeping the name of the look being adjusted replaces it in place. Another name adds a new look
     * and keeps the original. References to the old name (active/previous snapshots in both slots) follow a case change (#1116).
     */
    fun saving(palette: TerminalPalette, editing: TerminalPalette?): TerminalPalettes? {
        val saved = palette.copy(id = null)
        if (!saved.valid() || nameError(saved.name, editing) != null) return null
        if (editing == null) return copy(custom = custom + saved)
        val index = custom.indexOf(editing)
        if (index < 0) return null
        if (saved.name.equals(editing.name, true)) {
            fun named(p: TerminalPalette) =
                if (p.id == null && p.name.equals(editing.name, true)) p.copy(name = saved.name) else p
            return copy(
                light = light.mapSnapshots(::named),
                dark = dark.mapSnapshots(::named),
                custom = custom.toMutableList().apply { set(index, saved) },
            )
        }
        return copy(custom = custom + saved)
    }

    /** Renames a saved look and any active/previous snapshots in both slots that carry its name (#1116). */
    fun renaming(palette: TerminalPalette, name: String): TerminalPalettes? {
        val index = custom.indexOf(palette).takeIf { it >= 0 }
            ?: custom.indexOfFirst { it.name.equals(palette.name, true) }
        if (index < 0) return null
        val old = custom[index]
        if (nameError(name, old) != null) return null
        val renamed = old.copy(name = name, id = null)
        fun named(p: TerminalPalette) =
            if (p.id == null && p.name.equals(old.name, true)) p.copy(name = name) else p
        return copy(
            light = light.mapSnapshots(::named),
            dark = dark.mapSnapshots(::named),
            custom = custom.toMutableList().apply { set(index, renamed) },
        )
    }

    /** Removes a saved look; active and previous snapshots in both slots continue to carry what panes use (#1116). */
    fun deleting(palette: TerminalPalette): TerminalPalettes? {
        val index = custom.indexOf(palette).takeIf { it >= 0 }
            ?: custom.indexOfFirst { it.name.equals(palette.name, true) }
        if (index < 0) return null
        return copy(custom = custom.toMutableList().apply { removeAt(index) })
    }

    /**
     * Puts a deleted saved look back where it was, if no saved look took its name meanwhile. Only saved looks count:
     * a saved look named like a built-in a later release added is kept on read, so its Undo must restore it too.
     */
    fun restoring(palette: TerminalPalette, index: Int): TerminalPalettes? {
        val restored = palette.copy(id = null)
        if (!restored.valid() || custom.any { it.name.equals(restored.name, true) }) return null
        return copy(custom = custom.toMutableList().apply { add(index.coerceIn(0, size), restored) })
    }

    /** Applies [palette] to [slot], refusing unchanged, unknown, or wrong-family palettes (#1116). */
    fun applying(slot: PaletteSlot, palette: TerminalPalette): TerminalPalettes? {
        val current = slot(slot)
        if (palette == current.active) return null
        if (palette != TerminalPalette.Remote && palette !in terminalPresets && palette !in custom) return null
        if (!slot.accepts(palette)) return null
        return withSlot(slot, TerminalPaletteSlot(active = palette, previous = current.active))
    }

    /** Restores [slot]'s previous snapshot without changing the other slot (#1116). */
    fun undoing(slot: PaletteSlot): TerminalPalettes? =
        slot(slot).previous?.let { withSlot(slot, TerminalPaletteSlot(active = it, previous = null)) }

    private fun withSlot(slot: PaletteSlot, value: TerminalPaletteSlot) = when (slot) {
        PaletteSlot.Light -> copy(light = value)
        PaletteSlot.Dark -> copy(dark = value)
    }

    fun write(prefs: SharedPreferences): Boolean {
        val before = prefs.all[STORE]
        if (prefs.edit().putString(STORE, json.encodeToString(this)).commit()) return true
        // Android updates the in-memory map even on failed commits. Roll that change back, too.
        // A wrong-type value is replaced like an absent one, so a bad entry never blocks saving forever.
        prefs.edit().putStored(STORE, before).apply()
        return false
    }

    companion object {
        @OptIn(ExperimentalSerializationApi::class)
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }

        private fun reserved(name: String) = TerminalPalette.Remote.name.equals(name, true) ||
            terminalPresets.any { it.name.equals(name, true) }

        private fun known(p: TerminalPalette): TerminalPalette {
            if (p.id == TerminalPalette.Remote.id && p.colors.isEmpty()) return TerminalPalette.Remote
            if (p.colors.isEmpty() && (p.name == TerminalPalette.Remote.name || p.name == OLD_REMOTE_NAME)) {
                return TerminalPalette.Remote
            }
            if (p.id != null) return p
            val preset = terminalPresets.firstOrNull { it.name == p.name && it.colors == p.colors }
            return if (preset != null) p.copy(id = preset.id) else p
        }

        fun read(prefs: SharedPreferences): TerminalPalettes {
            val raw = prefs.all[STORE] as? String ?: return TerminalPalettes()
            val saved = try {
                json.decodeFromString<StoredTerminalPalettes>(raw)
            } catch (_: IllegalArgumentException) {
                return TerminalPalettes()
            }
            fun safe(p: TerminalPalette) = p == TerminalPalette.Remote || p.valid()
            val seen = sortedSetOf(String.CASE_INSENSITIVE_ORDER)
            val custom = saved.custom.map { it.copy(id = null) }.filter { it.valid() && seen.add(it.name) }

            if (saved.light != null || saved.dark != null) {
                fun cleanSlot(rawSlot: TerminalPaletteSlot?, slot: PaletteSlot): TerminalPaletteSlot {
                    if (rawSlot == null) return TerminalPaletteSlot()
                    val active = known(rawSlot.active).takeIf(slot::accepts) ?: TerminalPalette.Remote
                    val previous = rawSlot.previous?.let(::known)?.takeIf(slot::accepts)
                    return TerminalPaletteSlot(active, previous)
                }
                return TerminalPalettes(
                    light = cleanSlot(saved.light, PaletteSlot.Light),
                    dark = cleanSlot(saved.dark, PaletteSlot.Dark),
                    custom = custom,
                )
            }

            // Migrate single-slot storage (#1116): a concrete active look goes to its family slot and pairs
            // the other slot with its built-in representative; Server colors (or absent/invalid) keeps both Remote.
            val legacyActive = saved.active?.let(::known)?.takeIf(::safe) ?: TerminalPalette.Remote
            if (legacyActive == TerminalPalette.Remote) {
                return TerminalPalettes(custom = custom)
            }
            val target = PaletteSlot.of(legacyActive)
            val legacyPrevious = saved.previous?.let(::known)?.takeIf(target::accepts)
            val migrated = TerminalPaletteSlot(active = legacyActive, previous = legacyPrevious)
            val paired = TerminalPaletteSlot(active = target.other.representative, previous = null)
            return when (target) {
                PaletteSlot.Light -> TerminalPalettes(light = migrated, dark = paired, custom = custom)
                PaletteSlot.Dark -> TerminalPalettes(light = paired, dark = migrated, custom = custom)
            }
        }
    }
}

/** Storage envelope that decodes both two-slot JSON and legacy single-slot JSON for migration (#1116). */
@Serializable
private data class StoredTerminalPalettes(
    val light: TerminalPaletteSlot? = null,
    val dark: TerminalPaletteSlot? = null,
    val active: TerminalPalette? = null,
    val previous: TerminalPalette? = null,
    val custom: List<TerminalPalette> = emptyList(),
)

/** Restores a raw preference entry of any type SharedPreferences stores. */
private fun SharedPreferences.Editor.putStored(key: String, value: Any?) = apply {
    when (value) {
        null -> remove(key)
        is String -> putString(key, value)
        is Boolean -> putBoolean(key, value)
        is Int -> putInt(key, value)
        is Long -> putLong(key, value)
        is Float -> putFloat(key, value)
        is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
        else -> remove(key)
    }
}
