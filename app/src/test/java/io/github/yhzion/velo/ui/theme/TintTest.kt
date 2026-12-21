package io.github.yhzion.velo.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import io.github.yhzion.velo.TerminalPalette
import io.github.yhzion.velo.TerminalRole
import io.github.yhzion.velo.terminalPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

/** WCAG 2.x relative luminance of an opaque sRGB colour. */
private fun luminance(c: Color): Double {
    fun linear(v: Float): Double = if (v <= 0.04045f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    return 0.2126 * linear(c.red) + 0.7152 * linear(c.green) + 0.0722 * linear(c.blue)
}

/** WCAG 2.x contrast ratio, 1 (the same) to 21 (black on white). */
private fun contrast(a: Color, b: Color): Double {
    val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
    return (hi + 0.05) / (lo + 0.05)
}

private fun opaque(rgb: Int) = Color(0xFF000000.toInt() or rgb)

/** How far apart two hues in radians are, the short way round. */
private fun hueGap(a: Double, b: Double): Double = (abs(a - b) % (2 * Math.PI)).let { minOf(it, 2 * Math.PI - it) }

/** Tint with theme (#1115) under the terminal look of the appearance's slot. */
class TintTest {
    private fun look(id: String) = terminalPresets.single { it.id == id }
    private val lightLooks = listOf("linen", "glacier", "petal", "paper").map(::look)
    private val darkLooks = listOf("harbor", "orchard", "ember", "eclipse").map(::look)

    /** Looks a person may save: the text at 4.5 or better on its background, and any other roles at all. */
    private val savedLooks = listOf(
        TerminalPalette("Dusk", roles(foreground = 0x9A9AA6, background = 0x1A1A2E, cursor = 0x30303C)),
        TerminalPalette("Peach", roles(foreground = 0x5A4632, background = 0xFFE8C8, cursor = 0xC8A070)),
        TerminalPalette("Slate", roles(foreground = 0x101418, background = 0x6B7A8A, cursor = 0x2A3A4A)),
        TerminalPalette("Storm", roles(foreground = 0xF4F4F4, background = 0x4A5560, cursor = 0x1A2030)),
    )

    private fun roles(foreground: Int, background: Int, cursor: Int) = List(TerminalRole.entries.size) { 0 }.toMutableList().also {
        it[TerminalRole.Foreground.ordinal] = foreground
        it[TerminalRole.Background.ordinal] = background
        it[TerminalRole.Cursor.ordinal] = cursor
    }

    private val groups = listOf("backdrop", "sidebar", "chrome", "settingsNav", "sheet")
    private val fills = listOf("surface", "selected", "glass", "glassSelected", "raised")

    private fun base(look: TerminalPalette) = if (look.isLight) VeloPalettes.light else VeloPalettes.dark

    private fun group(colors: VeloColors, name: String): SurfaceColors = when (name) {
        "backdrop" -> colors.backdrop
        "sidebar" -> colors.sidebar
        "chrome" -> colors.chrome
        "settingsNav" -> colors.settingsNav
        "sheet" -> colors.sheet
        else -> error("Unknown surface $name")
    }

    private fun SurfaceColors.role(name: String): Color = when (name) {
        "surface" -> surface
        "selected" -> selected
        "glass" -> glass
        "glassSelected" -> glassSelected
        "raised" -> raised
        else -> divider
    }

    /** What the tint promises, by name, for every group: text at 4.5, marks at 3 and dividers at 1.2 on what they are drawn on. */
    private fun failures(colors: VeloColors): List<String> = buildList {
        for (name in groups) {
            val c = group(colors, name)
            fun need(what: String, fg: Color, on: Color, least: Double) {
                val ratio = contrast(fg, on)
                if (ratio < least) add("$name: $what on ${Integer.toHexString(on.toArgb())} is %.2f".format(ratio))
            }
            for (fill in listOf(c.surface, c.selected, c.raised)) {
                need("text", c.text, fill, TintTextFloor)
                need("secondary", c.secondary, fill, TintTextFloor)
                need("dangerText", c.dangerText, fill, TintTextFloor)
                need("divider", c.divider, fill, TintDividerFloor)
            }
            // The backdrop's glass carries glyphs only (L09 rail discs): nothing is asked of text there.
            if (name != "backdrop") {
                need("onGlass", c.onGlass, c.glass, TintTextFloor)
                need("onGlass", c.onGlass, c.glassSelected, TintTextFloor)
                need("secondary", c.secondary, c.glass, TintTextFloor)
                need("placeholder", c.placeholder, c.glass, TintTextFloor)
            }
            need("textOnRaised", c.textOnRaised, c.raised, TintTextFloor)
            need("onAccent", c.onAccent, c.accent, TintTextFloor)
            need("onDanger", c.onDanger, c.danger, TintTextFloor)
            // The activity reason sits in a well of the text colour at 7 % over the row (ActivityRows.kt:227).
            for (row in listOf(c.surface, c.selected)) {
                need("accent in the reason well", c.accent, Color(0xFF000000.toInt() or markOver(c.text.toArgb(), row.toArgb(), 0.07f)), TintTextFloor)
            }
            // An unfilled action's label is text on every surface a button is drawn on, glass included (PaneArea's Reconnect).
            for (fill in listOf(c.surface, c.selected, c.raised) + if (name != "backdrop") listOf(c.glass, c.glassSelected) else emptyList()) {
                need("actionText", c.actionText, fill, TintTextFloor)
            }
            // The pane caption and the activity reason are written in the accent.
            need("accent as text", c.accent, c.surface, TintTextFloor)
            need("accent as text", c.accent, c.selected, TintTextFloor)
            val onGlass = if (name != "backdrop") listOf(c.glass) else emptyList()
            for ((what, mark) in listOf("accent" to c.accent, "ok" to c.ok, "warning" to c.warning, "danger" to c.danger, "focus" to c.focus)) {
                for (fill in listOf(c.surface, c.selected, c.raised) + onGlass) need(what, mark, fill, TintMarkFloor)
            }
            if (name == "sheet") {
                for (fill in listOf(c.surface, c.glass, c.glassSelected)) need("supporting label", c.textOnRaised, fill, TintTextFloor)
                need("error label", c.dangerText, c.glass, TintTextFloor)
                need("error ring", c.danger, c.glassSelected, TintMarkFloor)
                need("focus ring", c.focus, c.glassSelected, TintMarkFloor)
                need("switch thumb", c.switchKnob, c.accent, TintMarkFloor)
            }
            if (name == "sidebar") {
                need("shown tab outline", c.selectedEdge, c.surface, TintMarkFloor)
                need("shown tab outline", c.selectedEdge, c.selected, TintMarkFloor)
            }
            if (name == "chrome") {
                need("active rail outline", c.selectedEdge, c.surface, TintMarkFloor)
                need("active rail outline", c.selectedEdge, c.glassSelected, TintMarkFloor)
            }
        }
        colors.paneFocus.compositeOver(colors.backdrop.surface).let { over ->
            val ratio = contrast(over, colors.backdrop.surface)
            if (ratio < TintMarkFloor) add("paneFocus on the backdrop is %.2f".format(ratio))
        }
    }

    @Test fun oklchCarriesEveryColourThereAndBack() {
        // Every fifth byte of each channel: 140,608 colours, the corners of the cube among them.
        for (r in 0..255 step 5) for (g in 0..255 step 5) for (b in 0..255 step 5) {
            val rgb = r shl 16 or (g shl 8) or b
            val back = rgb.toOklch().argb()
            for (shift in intArrayOf(16, 8, 0)) {
                val was = rgb shr shift and 255
                val now = back shr shift and 255
                assertTrue("%06X came back %06X".format(rgb, back), abs(was - now) <= 1)
            }
        }
        assertEquals(1.0, 0xFFFFFF.toOklch().lightness, 0.0001)
        assertEquals(0.0, 0x000000.toOklch().lightness, 0.0001)
        assertEquals(0xFFFFFF, 0xFFFFFF.toOklch().copy(chroma = 0.2, hue = 0.6).argb() and 0xFFFFFF)
        assertEquals(0x000000, 0x000000.toOklch().copy(chroma = 0.2, hue = 0.6).argb() and 0xFFFFFF)
    }

    @Test fun aGreyStaysGreyAndAWhiteStaysWhite() {
        assertEquals(0x808080, 0x808080.toOklch().argb() and 0xFFFFFF)
        // A chroma sRGB has no room for at that lightness is lowered to the most it has, never past the colour asked for.
        val red = 0xFF0000.toOklch()
        assertEquals(red.chroma, red.argb().let { (it and 0xFFFFFF).toOklch() }.chroma, 0.0006)
    }

    @Test fun everyFillKeepsItsLightnessAndTakesTheLooksHueAndChroma() {
        // A saturated ground too: its hue survives the bytes a screen holds, where a near-grey's wanders by a few degrees.
        val teal = TerminalPalette("Teal", roles(foreground = 0x10302A, background = 0x7FD1C0, cursor = 0x0C5A4C))
        assertTrue(0x7FD1C0.toOklch().chroma > 0.08)
        for (look in lightLooks + darkLooks + listOf(teal)) {
            val ground = look[TerminalRole.Background].toOklch()
            val tinted = base(look).withTint(look)
            for (name in groups) for (fill in fills) {
                val from = group(base(look), name).role(fill).toArgb().toOklch()
                // A white glass cannot keep its lightness and take a tint at once: aWhiteGlassTakesTheLooksTintAboveItsSurface covers it.
                if (fill == "glass" && from.lightness >= WhiteGlassLightness && ground.chroma >= WhiteGlassMinChroma) continue
                val to = group(tinted, name).role(fill).toArgb().toOklch()
                val what = "${look.name} $name.$fill"
                assertEquals("$what keeps its lightness", from.lightness, to.lightness, 0.004)
                // A dark fill holds its chroma coarsely: one byte moves it by a few thousandths.
                val chroma = maxOf(0.003, 0.1 * ground.chroma)
                assertTrue("$what takes no more chroma than the look: ${to.chroma}", to.chroma <= ground.chroma + chroma)
                // A white, black or very light fill may have no room for chroma: it takes what sRGB holds, and nothing else is asked of it.
                if (ground.chroma > 0.01 && from.lightness in 0.02..0.99) {
                    assertEquals("$what hue", 0.0, hueGap(ground.hue, to.hue), maxOf(0.03, 0.005 / ground.chroma))
                    if (from.lightness <= 0.9 || ground.chroma < 0.05) {
                        assertEquals("$what keeps the look's chroma", ground.chroma, to.chroma, chroma)
                    } else assertTrue("$what keeps most of the look's chroma: ${to.chroma}", to.chroma > ground.chroma / 2)
                }
            }
        }
    }

    /**
     * A white glass has no room for chroma at its own lightness. Under a coloured look it lowers only as far as it must to
     * take the look's hue and as much of the chroma as sRGB holds there, staying a visible step above its surface; an
     * achromatic look leaves it white.
     */
    @Test fun aWhiteGlassTakesTheLooksTintAboveItsSurface() {
        val teal = TerminalPalette("Teal", roles(foreground = 0x10302A, background = 0x7FD1C0, cursor = 0x0C5A4C))
        for (look in lightLooks + listOf(teal, savedLooks.single { it.name == "Peach" })) {
            val ground = look[TerminalRole.Background].toOklch()
            val tinted = base(look).withTint(look)
            for (name in groups) {
                val plain = group(base(look), name)
                val from = plain.glass.toArgb().toOklch()
                if (from.lightness < WhiteGlassLightness) continue
                val what = "${look.name} $name.glass"
                if (ground.chroma < WhiteGlassMinChroma) {
                    assertEquals("$what stays white for an achromatic look", Color.White, group(tinted, name).glass)
                    continue
                }
                val to = group(tinted, name).glass.toArgb().toOklch()
                val surface = group(tinted, name).surface.toArgb().toOklch()
                assertTrue("$what takes the look's tint", to.lightness < from.lightness)
                // The lift is WhiteGlassLift (0.010 in Tint.kt); byte rounding takes up to about 0.002 back.
                assertTrue("$what stays above its surface: gap ${to.lightness - surface.lightness}", to.lightness - surface.lightness >= 0.008)
                assertEquals("$what hue", 0.0, hueGap(ground.hue, to.hue), maxOf(0.03, 0.005 / ground.chroma))
                val fits = minOf(ground.chroma, mostChromaAt(to.lightness, ground.hue))
                assertEquals("$what carries the chroma that fits", fits, to.chroma, maxOf(0.004, 0.1 * ground.chroma))
            }
        }
    }

    /** The most chroma sRGB holds at [lightness] and [hue]. */
    private fun mostChromaAt(lightness: Double, hue: Double): Double {
        var low = 0.0
        var high = 0.4
        repeat(30) {
            val mid = (low + high) / 2
            if (Oklch(lightness, mid, hue).fits(mid)) low = mid else high = mid
        }
        return low
    }

    /** A look more saturated than a non-white glass can hold at its lightness leaves that glass where it is, with the chroma that fits. */
    @Test fun aSaturatedLookLeavesANonWhiteGlassAtItsLightness() {
        val scarlet = TerminalPalette("Scarlet", roles(foreground = 0xFFF1F1, background = 0xB00000, cursor = 0xFFD6D6))
        val chroma = scarlet[TerminalRole.Background].toOklch().chroma
        val plain = VeloPalettes.dark
        // The premise: at the glass's lightness the look's red chroma has no room in sRGB.
        assertFalse(scarlet[TerminalRole.Background].toOklch().copy(lightness = plain.chrome.glass.toArgb().toOklch().lightness).fits(chroma))
        val tinted = plain.withTint(scarlet)
        for (name in groups) {
            val from = group(plain, name).glass.toArgb().toOklch()
            val to = group(tinted, name).glass.toArgb().toOklch()
            assertEquals("$name glass keeps its lightness", from.lightness, to.lightness, 0.004)
            assertTrue("$name glass takes no more chroma than the look", to.chroma <= chroma + 0.003)
        }
        // It still takes what sRGB holds there, so the glass is red, not grey.
        val taken = tinted.chrome.glass.toArgb().toOklch().chroma
        assertTrue("chrome glass takes the chroma that fits: $taken", taken > 0.09)
    }

    @Test fun theStepsBetweenTheSurfacesStay() {
        // The backdrop a step below the sidebar, and both below the panes' header, as without a tint.
        for (look in lightLooks + darkLooks) {
            val tinted = base(look).withTint(look)
            fun l(c: Color) = c.toArgb().toOklch().lightness
            assertTrue(look.name, l(tinted.sidebar.surface) > l(tinted.backdrop.surface))
            assertTrue(look.name, l(tinted.chrome.surface) > l(tinted.backdrop.surface))
        }
    }

    @Test fun anAchromaticLookLeavesTheFillsGreyAndTheDarkBackdropBlack() {
        // Paper's background is white: it has no hue or chroma to give, so the fills come out grey at their own lightness.
        val paper = VeloPalettes.light.withTint(look("paper"))
        for (name in groups) for (fill in fills) {
            val argb = group(paper, name).role(fill).toArgb()
            val spread = listOf(16, 8, 0).map { argb shr it and 255 }
            assertTrue("%06X is grey".format(argb), spread.max() - spread.min() <= 2)
        }
        assertEquals(Color.White, paper.chrome.glass)
        // A near-black background has no room for chroma: the backdrop stays the black it is.
        assertEquals(Color.Black, VeloPalettes.dark.withTint(look("eclipse")).backdrop.surface)
        assertEquals(Color.Black, VeloPalettes.dark.withTint(look("harbor")).backdrop.surface)
    }

    @Test fun textIsTheLooksForegroundAndTheAccentIsItsCursorOrItsBlueApartFromTheStateHues() {
        for (look in lightLooks + darkLooks) {
            val tinted = base(look).withTint(look)
            for (name in groups) {
                assertEquals("${look.name} $name text", opaque(look[TerminalRole.Foreground]), group(tinted, name).text)
                val c = group(tinted, name)
                val cursor = opaque(look[TerminalRole.Cursor])
                val blue = opaque(look[TerminalRole.Blue])
                val from = c.accent.toArgb().toOklch()
                // #1188: the accent and the state colours stay apart in hue (for a coloured accent).
                if (from.chroma >= 0.04) for (state in listOf(c.ok, c.warning, c.danger)) {
                    assertTrue("${look.name} $name accent hue ${from.hue} vs state ${state.toArgb().toOklch().hue}",
                        hueGap(from.hue, state.toArgb().toOklch().hue) >= 0.5 - 0.03)
                }
                val cursorHue = cursor.toArgb().toOklch()
                val fromCursor = cursorHue.chroma < 0.02 || hueGap(from.hue, cursorHue.hue) < 0.03
                assertTrue("${look.name} $name accent comes from the Cursor or its ANSI Blue",
                    fromCursor || hueGap(from.hue, blue.toArgb().toOklch().hue) < 0.03)
                val chosen = if (fromCursor) cursor else blue
                val wells = listOf(c.surface, c.selected).map { Color(0xFF000000.toInt() or markOver(c.text.toArgb(), it.toArgb(), 0.07f)) }
                // Moved only where the chosen colour would not read as the text some groups write in the accent.
                if ((listOf(c.surface, c.selected) + wells).all { contrast(chosen, it) >= TintTextFloor }) {
                    assertEquals("${look.name} $name accent", chosen, c.accent)
                } else {
                    assertTrue("${look.name} $name accent moved", chosen != c.accent)
                }
                assertEquals("${look.name} $name focus is the accent", c.accent, c.focus)
                assertEquals(c.accent, c.fieldFocus)
            }
        }
    }

    /** #1188: under every built-in look the working dots (accent) and the waiting dot (warning) stay apart in hue. */
    @Test fun theWorkingDotsAndTheWaitingDotStayApartInHue() {
        for (look in lightLooks + darkLooks) {
            val sidebar = base(look).withTint(look).sidebar
            val accent = sidebar.accent.toArgb().toOklch()
            val warning = sidebar.warning.toArgb().toOklch()
            assertTrue("${look.name}: accent ${accent.hue} vs warning ${warning.hue}",
                accent.chroma < 0.04 || hueGap(accent.hue, warning.hue) >= 0.5 - 0.03)
        }
    }

    @Test fun aColouredCursorKeepsItsHueAndChromaWhenItIsMoved() {
        val look = TerminalPalette("Rose", roles(foreground = 0x1C1418, background = 0xF6E6EC, cursor = 0xB07080))
        assertTrue(contrast(opaque(0xB07080), opaque(0xF6E6EC)) < TintTextFloor)
        val accent = VeloPalettes.light.withTint(look).sidebar.accent
        assertTrue(contrast(accent, VeloPalettes.light.withTint(look).sidebar.surface) >= TintTextFloor)
        val from = 0xB07080.toOklch()
        val to = accent.toArgb().toOklch()
        assertEquals(from.hue, to.hue, 0.012)
        assertEquals(from.chroma, to.chroma, 0.003)
        assertTrue("it went darker: ${to.lightness}", to.lightness < from.lightness)
    }

    @Test fun everyTextMarkAndDividerReadsUnderEveryLook() {
        val looks = lightLooks + darkLooks + savedLooks
        assertEquals(emptyList<String>(), looks.flatMap { base(it).withTint(it).let(::failures) })
    }

    @Test fun aFaintLookIsMovedOnlyAsFarAsItReads() {
        val faint = TerminalPalette("Faint", roles(foreground = 0x767676, background = 0x000000, cursor = 0x403050))
        val plain = VeloPalettes.dark
        val tinted = plain.withTint(faint)
        // 4.5 on the look's own black, the least a look is saved with: less on the sidebar, a step lighter.
        assertTrue(contrast(opaque(0x767676), Color.Black) >= TintTextFloor)
        assertTrue(contrast(opaque(0x767676), plain.sidebar.surface) < TintTextFloor)
        assertTrue(contrast(opaque(0x403050), plain.sidebar.surface) < TintMarkFloor)
        for (name in groups) {
            val c = group(tinted, name)
            fun worst(fg: Color, floors: List<Pair<Color, Double>>) = floors.minOf { (on, least) -> contrast(fg, on) / least }
            // It reads, and only just: one more step of lightness would have been more than it takes.
            val text = worst(c.text, listOf(c.surface, c.selected, c.raised).map { it to TintTextFloor })
            assertTrue("$name text reads $text", text >= 1 && text < 1.06)
            val onGlass = if (name != "backdrop") listOf(c.glass to TintMarkFloor, c.glassSelected to TintMarkFloor) else emptyList()
            val wells = listOf(c.surface, c.selected).map { Color(0xFF000000.toInt() or markOver(c.text.toArgb(), it.toArgb(), 0.07f)) to TintTextFloor }
            val accent = worst(c.accent, listOf(c.surface to TintTextFloor, c.selected to TintTextFloor, c.raised to TintMarkFloor) + wells + onGlass)
            assertTrue("$name accent reads $accent", accent >= 1 && accent < 1.06)
            // Hue and chroma stay: only the lightness moved, toward white under a dark look.
            assertTrue("${c.text}", c.text.toArgb().toOklch().lightness >= 0x767676.toOklch().lightness)
            val moved = c.accent.toArgb().toOklch()
            assertTrue("${c.accent}", moved.lightness > 0x403050.toOklch().lightness)
            assertEquals(hueGap(0x403050.toOklch().hue, moved.hue), 0.0, 0.03)
            assertEquals(0x403050.toOklch().chroma, moved.chroma, 0.003)
        }
    }

    @Test fun theRolesAGroupLeavesToAnotherFollowItHereToo() {
        val tinted = VeloPalettes.light.withTint(look("linen"))
        // The Light chrome takes its action label from the accent, its hint from the secondary and its knob from what
        // sits on the accent; the text on its raised card is a colour of its own, and reads as it is.
        val chrome = tinted.chrome
        // The unfilled action's label is the accent itself only where the accent already reads on the glass it buttons sit on.
        assertEquals(listOf(chrome.glass, chrome.glassSelected).all { contrast(chrome.accent, it) >= TintTextFloor }, chrome.actionText == chrome.accent)
        assertEquals(VeloPalettes.light.chrome.textOnRaised, chrome.textOnRaised)
        assertEquals(chrome.secondary, chrome.placeholder)
        assertEquals(chrome.onAccent, chrome.sliderKnob)
        assertEquals(VeloPalettes.light.chrome.sliderKnobEdge.toArgb().toOklch().lightness, chrome.sliderKnobEdge.toArgb().toOklch().lightness, 0.004)
        // A group that names its own keeps its own.
        val sidebar = tinted.sidebar
        assertEquals(VeloPalettes.light.sidebar.disabled, sidebar.disabled)
        // The hairlines keep their lightness and take the look's hue and chroma, as the fills do.
        assertEquals(VeloPalettes.light.sidebar.glassEdge.toArgb().toOklch().lightness, sidebar.glassEdge.toArgb().toOklch().lightness, 0.004)
        assertEquals(VeloPalettes.light.sidebar.selectedEdge.toArgb().toOklch().lightness, sidebar.selectedEdge.toArgb().toOklch().lightness, 0.004)
        assertTrue(sidebar.glassEdge.toArgb().toOklch().chroma <= 0xFFF7E9.toOklch().chroma + 0.003)
        assertEquals(sidebar.onAccent, sidebar.sliderKnob)
    }

    @Test fun theOverlaysTheSearchAndTheMarksStay() {
        val look = look("harbor")
        val plain = VeloPalettes.dark.withTerminalLook(look)
        val tinted = plain.withTint(look)
        assertEquals(plain.overlay, tinted.overlay)
        assertEquals(plain.overlayAnchor, tinted.overlayAnchor)
        assertEquals(plain.overlayLight, tinted.overlayLight, 0f)
        assertEquals(plain.overlayTint, tinted.overlayTint, 0f)
        assertEquals(plain.scrim, tinted.scrim)
        assertEquals(plain.search, tinted.search)
        assertEquals(plain.markOnTerminal, tinted.markOnTerminal)
        // The backdrop's rail discs carry glyphs only: their ink, and the secondary beside them, stay the palette's own.
        assertEquals(plain.backdrop.onGlass, tinted.backdrop.onGlass)
        assertEquals(plain.backdrop.secondary, tinted.backdrop.secondary)
        assertTrue(tinted.dark)
        assertFalse(plain.sidebar == tinted.sidebar)
    }

    @Test fun theDarkTabTitleReadsOnThePaintedStrip() {
        for (look in darkLooks + savedLooks.filterNot { it.isLight }) {
            val caption = checkNotNull(VeloPalettes.dark.withTint(look).paneCaptionTint) { "${look.name}: no tinted strip" }
            val ratio = contrast(caption.textOnRaised, caption.surface)
            assertTrue("${look.name}: title on the painted strip reads at $ratio", ratio >= TintTextFloor)
        }
    }


    /** The numbers docs/design-tokens.md quotes are the ones the derivation gives, byte for byte. */
    @Test fun theBuiltInLooksMeasureAsDocumented() {
        val linen = VeloPalettes.light.withTint(look("linen"))
        assertEquals(0xFFECE4D6.toInt(), linen.backdrop.surface.toArgb())
        assertEquals(0xFFF3EBDD.toInt(), linen.sidebar.surface.toArgb())
        assertEquals(0xFFF9F1E3.toInt(), linen.chrome.surface.toArgb())
        assertEquals(0xFFFFF7E9.toInt(), linen.chrome.glass.toArgb())
        assertEquals(0xFF392F28.toInt(), linen.chrome.text.toArgb())
        assertEquals(0xFF325B92.toInt(), linen.chrome.accent.toArgb())
        assertEquals(0xFF275086.toInt(), linen.sidebar.accent.toArgb())
        assertEquals(0xFF2E578E.toInt(), linen.chrome.actionText.toArgb())
        val harbor = VeloPalettes.dark.withTint(look("harbor"))
        assertEquals(0xFF000000.toInt(), harbor.backdrop.surface.toArgb())
        assertEquals(0xFF020D1B.toInt(), harbor.sidebar.surface.toArgb())
        assertEquals(0xFF05111F.toInt(), harbor.chrome.surface.toArgb())
        assertEquals(0xFFDCEAF6.toInt(), harbor.chrome.text.toArgb())
        assertEquals(0xFF7DF4DA.toInt(), harbor.chrome.accent.toArgb())
        assertEquals(0xFFECECEC.toInt(), VeloPalettes.light.withTint(look("paper")).sidebar.surface.toArgb())
        assertEquals(0xFFFFF2F6.toInt(), VeloPalettes.light.withTint(look("petal")).chrome.glass.toArgb())
        assertEquals(0xFFFFFFFF.toInt(), VeloPalettes.light.withTint(look("paper")).chrome.glass.toArgb())
    }
    @Test fun serverColorsLeavesThePaletteAsItIs() {
        assertSame(VeloPalettes.light, VeloPalettes.light.withTint(TerminalPalette.Remote))
        assertSame(VeloPalettes.dark, VeloPalettes.dark.withTint(TerminalPalette.Remote))
    }

    @Test fun aLightLookKeepsTheWorkspaceLightAndADarkOneDark() {
        for (look in lightLooks) for (name in groups) assertTrue("${look.name} $name", group(VeloPalettes.light.withTint(look), name).isLight)
        for (look in darkLooks) for (name in groups) assertFalse("${look.name} $name", group(VeloPalettes.dark.withTint(look), name).isLight)
    }

    /** The focused pane's outline takes one of the look's accents; the untinted outlines equal no built-in cursor. */
    @Test fun thePaneFocusOutlineFollowsTheLooksAccent() {
        for (look in lightLooks + darkLooks) {
            val tinted = base(look).withTint(look)
            val outline = tinted.paneFocus.copy(alpha = 1f)
            assertTrue("${look.name} paneFocus", outline == tinted.chrome.accent || outline == tinted.sidebar.accent)
            assertTrue("${look.name} paneFocus alpha ${tinted.paneFocus.alpha}", tinted.paneFocus.alpha >= 0.70f)
            assertTrue("${look.name} moves the outline off the untinted ink", tinted.paneFocus != base(look).paneFocus)
        }
    }
}
