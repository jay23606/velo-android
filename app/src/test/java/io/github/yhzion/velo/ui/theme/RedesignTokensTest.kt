package io.github.yhzion.velo.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.lang.reflect.Modifier
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tokens against the redesign's Tokens board (`redesign/tokens.json`, copied from the board).
 * The board gives every size at the Medium size, so sizes are compared at [UiSize.Medium].
 */
class RedesignTokensTest {
    private val board: JsonObject = Json.parseToJsonElement(
        RedesignTokensTest::class.java.classLoader!!.getResource("redesign/tokens.json")!!.readText(),
    ).jsonObject

    private val colors = VeloPalettes.dark
    private val type = veloType(UiSize.Medium)
    private val radii = veloRadii(UiSize.Medium)
    private val sizes = veloSizes(UiSize.Medium)
    private val space = veloSpace(UiSize.Medium)

    /** A board colour: `#RRGGBB` or `rgba(r,g,b,a)`. */
    private fun parse(value: String): Color {
        if (value.startsWith("#")) return Color(0xFF000000 or value.substring(1).toLong(16))
        val parts = value.removePrefix("rgba(").removeSuffix(")").split(",").map { it.trim() }
        return Color(parts[0].toInt(), parts[1].toInt(), parts[2].toInt(), (parts[3].toFloat() * 255).let { Math.round(it) })
    }

    private fun boardColor(name: String) = parse(board.getValue("colors").jsonObject.getValue(name).jsonPrimitive.content)

    /** Two colours that are the same to a channel's 1/255 (an alpha of .45 is no whole step). */
    private fun assertSame(what: String, expected: Color, actual: Color) {
        val apart = listOf(expected.red - actual.red, expected.green - actual.green, expected.blue - actual.blue, expected.alpha - actual.alpha)
            .maxOf { kotlin.math.abs(it) }
        assertTrue("$what: board $expected, app $actual", apart <= 1f / 255f)
    }

    @Test fun everyColourOfTheBoardIsAToken() {
        val app: Map<String, List<Color>> = mapOf(
            "background" to listOf(colors.backdrop.surface),
            "sidebar" to listOf(colors.sidebar.surface),
            "chrome" to listOf(colors.chrome.surface, colors.sheet.surface),
            "raised" to listOf(colors.raised),
            "selected" to listOf(colors.sheet.selected, colors.chrome.selected),
            "divider" to listOf(colors.sheet.divider, colors.sidebar.divider, colors.chrome.divider),
            "glass" to listOf(colors.sheet.glass, colors.sidebar.glass),
            "glassEdge" to listOf(colors.sheet.glassEdge, colors.sidebar.glassEdge),
            "glassSelected" to listOf(colors.sheet.glassSelected, colors.sidebar.glassSelected, colors.chrome.glassSelected),
            "text" to listOf(colors.sheet.text, colors.sheet.onGlass, colors.sidebar.text),
            "secondary" to listOf(colors.sheet.secondary, colors.sidebar.secondary, colors.chrome.secondary),
            "disabled" to listOf(colors.sheet.disabled, colors.sidebar.disabled),
            "textOnRaised" to listOf(colors.textOnRaised, colors.overlay.secondary),
            "accent" to listOf(colors.sheet.accent, colors.sidebar.accent),
            "chromeAccent" to listOf(colors.chrome.accent, colors.overlay.accent),
            "paneFocus" to listOf(colors.paneFocus),
            "onAccent" to listOf(colors.sheet.onAccent, colors.chrome.onAccent, colors.overlay.onAccent),
            "ok" to listOf(colors.sheet.ok, colors.overlay.ok),
            "warning" to listOf(colors.sheet.warning, colors.overlay.warning),
            // A destructive dialog's confirm is filled with the sheet's red; the overlay's own red is lighter, to be read as a mark.
            "danger" to listOf(colors.sheet.danger, colors.sidebar.danger, colors.chrome.danger),
            "dangerOnOverlay" to listOf(colors.overlay.dangerText, colors.overlay.danger),
            "overlay" to listOf(colors.overlay.surface),
            "overlayGlass" to listOf(colors.overlay.glass),
            "overlayDivider" to listOf(colors.overlay.divider),
            "overlayText" to listOf(colors.overlay.text, colors.overlay.onGlass),
            "scrim" to listOf(colors.scrim),
        )
        val names = board.getValue("colors").jsonObject.keys
        assertEquals("every board colour is mapped", names, app.keys)
        for (name in names) for (value in app.getValue(name)) assertSame(name, boardColor(name), value)
    }

    @Test fun textStylesAreTheBoardsAtMedium() {
        val app: Map<String, TextStyle> = mapOf(
            "screen-title" to type.screenTitle,
            "page-title" to type.pageTitle,
            "dialog-title" to type.overlayTitle,
            "header-title" to type.title,
            "body" to type.body,
            "value" to type.value,
            "caption" to type.caption,
            "eyebrow" to type.eyebrow,
        )
        for ((name, spec) in board.getValue("type").jsonObject) {
            if (spec.jsonObject["mono"] != null) continue // the terminal's own Font size setting, not a style here
            val style = app[name] ?: error("no style for $name")
            assertEquals(name, spec.jsonObject.getValue("size").jsonPrimitive.float, style.fontSize.value, 0.01f)
            assertEquals(name, FontWeight(spec.jsonObject.getValue("weight").jsonPrimitive.int), style.fontWeight)
            spec.jsonObject["tracking"]?.jsonPrimitive?.floatOrNull?.let { assertEquals(name, it, style.letterSpacing.value, 0.001f) }
        }
        // A value and a cell of a segmented control are one size.
        assertEquals(type.value.fontSize.value, type.control.fontSize.value, 0.01f)
    }

    @Test fun radiiAreTheBoardsAtMedium() {
        val app: Map<String, Dp> = mapOf(
            "tile" to radii.tile, "badge" to radii.badge, "group" to radii.group, "card" to radii.card,
            "sheet" to radii.sheet, "pill" to radii.pill, "dialog" to radii.overlay,
        )
        // The old category pill has been replaced by the same small corners as search results.
        for ((name, value) in board.getValue("radii").jsonObject - "nav") {
            assertEquals(name, value.jsonPrimitive.float, app.getValue(name).value, 0.01f)
        }
        // The terminal pane is a card.
        assertEquals(radii.card.value, radii.pane.value, 0.01f)
    }

    @Test fun spacingIsTheBoardsAtMedium() {
        val spacing = board.getValue("spacing").jsonObject
        val steps = spacing.getValue("steps").jsonArray.map { it.jsonPrimitive.float }
        assertEquals(steps, listOf(space.s4, space.s8, space.s12, space.s16, space.s20, space.s24).map { Math.round(it.value * 100) / 100f })
        assertEquals(spacing.getValue("settingRow").jsonPrimitive.float, sizes.row.value, 0.01f)
        assertEquals(spacing.getValue("button").jsonPrimitive.float, sizes.control.value, 0.01f)
        assertEquals(spacing.getValue("touch").jsonPrimitive.float, MinTouch.value, 0.01f)
        assertEquals(spacing.getValue("gap").jsonPrimitive.float, sizes.gap.value, 0.01f)
    }

    @Test fun aSpacingStepIsExactlyItsLengthAtMediumAndScalesWithTheOthers() {
        val steps = { s: VeloSpace -> listOf(s.s2, s.s4, s.s6, s.s8, s.s10, s.s12, s.s14, s.s16, s.s18, s.s20, s.s24) }
        val lengths = listOf(2, 4, 6, 8, 10, 12, 14, 16, 18, 20, 24)
        // Bit-exact, not a millionth over: rounded up to whole pixels at 3x, 14 dp is 42 px, not 43 (#972).
        assertEquals(lengths.map { it.toFloat() }, steps(space).map { it.value })
        assertEquals(42f, kotlin.math.ceil(space.s14.value * 3f), 0f)
        for (size in UiSize.entries) for ((n, step) in lengths.zip(steps(veloSpace(size))))
            assertEquals(n * size.factor / UiSize.Medium.factor, step.value, 0.0001f)
    }

    @Test fun aMediumLengthIsTheSameAtMediumAndScalesWithTheOthers() {
        assertEquals(14f, mediumAt(UiSize.Medium, Dp(14f)).value, 0.001f)
        assertEquals(14f / 0.85f, mediumAt(UiSize.Large, Dp(14f)).value, 0.001f)
        assertEquals(14f * 0.72f / 0.85f, mediumAt(UiSize.Small, Dp(14f)).value, 0.001f)
    }

    @Test fun settingsUseTheSameModeAndTheSmallerRowCornersAtEverySize() {
        for (palette in listOf(colors, VeloPalettes.light)) {
            assertEquals(palette.sheet.text, palette.settingsNav.text)
            // RaisedCard distinguishes these by identity, including on a stand-alone screen.
            assertNotSame(palette.sheet, palette.chrome)
            assertEquals(palette.sheet.raised, palette.raised)
            assertEquals(palette.sheet.textOnRaised, palette.textOnRaised)
        }
        for (size in UiSize.entries) {
            assertEquals(veloSpace(size).s10.value, veloRadii(size).small.value, .01f)
            assertTrue(veloSizes(size).tabRow >= MinTouch)
        }
    }

    @Test fun theLightProposalUsesTheRevisedModalAndKeepsTheTerminalIndependent() {
        val light = VeloPalettes.light
        assertTrue(colors.dark && !light.dark)
        assertNotSame(ReferencePalettes.light, light)
        // Dark's sidebar is its Settings navigation; Light's has the same colours, every role, in a group of its own (#1113).
        assertNotSame(light.sidebar, light.settingsNav)
        val roles = listOf(
            SurfaceColors::surface, SurfaceColors::text, SurfaceColors::secondary, SurfaceColors::disabled, SurfaceColors::glass,
            SurfaceColors::glassEdge, SurfaceColors::onGlass, SurfaceColors::glassSelected, SurfaceColors::selected,
            SurfaceColors::divider, SurfaceColors::accent, SurfaceColors::onAccent, SurfaceColors::ok, SurfaceColors::warning,
            SurfaceColors::danger, SurfaceColors::dangerText, SurfaceColors::onDanger, SurfaceColors::selectedEdge,
            SurfaceColors::raised, SurfaceColors::textOnRaised, SurfaceColors::actionText, SurfaceColors::placeholder,
            SurfaceColors::focus, SurfaceColors::fieldFocus, SurfaceColors::sliderKnob, SurfaceColors::sliderKnobEdge,
        )
        for (role in roles) assertEquals(role.name, role(light.settingsNav), role(light.sidebar))
        assertSame(colors.search, light.search)
        with(light.sheet) {
            assertEquals(Color(0xFFF0F2F6), surface)
            assertEquals(Color(0xFF171C26), text)
            assertEquals(Color(0xFF586272), secondary)
            assertEquals(Color.White, raised)
            assertEquals(Color(0xFF394354), textOnRaised)
            assertEquals(Color(0xFFDFE5EF), glass)
            assertEquals(Color(0xFFC2CDDF), glassSelected)
            assertEquals(Color(0xFF205CC1), focus)
            assertEquals(Color(0xFFB42332), dangerText)
        }
        with(light.settingsNav) {
            assertEquals(Color(0xFFE7ECF4), surface)
            assertEquals(Color.White, glass)
            assertEquals(light.sheet.secondary, placeholder)
            assertEquals(light.sheet.glassSelected, selected)
            assertEquals(light.sheet.focus, focus)
            assertEquals(light.sheet.textOnRaised, textOnRaised)
        }
        assertEquals(Color.White, light.chrome.glass)
        assertEquals(Color.Black, ReferencePalettes.light.sidebar.surface)
        assertEquals(Color(0xFFF9F9F9), ReferencePalettes.light.sheet.surface)
    }

    @Test fun darkRolesKeepTheOriginalBoardAndFieldValues() {
        assertSame(colors.sidebar, colors.settingsNav)
        assertEquals(colors.sheet.accent, colors.sheet.focus)
        assertEquals(colors.chrome.accent, colors.sheet.fieldFocus)
        assertEquals(colors.sheet.secondary, colors.settingsNav.placeholder)
        assertEquals(colors.sheet.danger, colors.settingsNav.danger)
        assertEquals(Color(0xFFFF6B61), colors.sheet.dangerText)
        assertEquals(Color.White, colors.sheet.sliderKnob)
        assertEquals(colors.sheet.sliderKnob, colors.sheet.sliderKnobEdge)
    }

    @Test fun palettesAndMetricsHaveNoMutableState() {
        val models = listOf(
            VeloPalettes::class.java, VeloColors::class.java, SurfaceColors::class.java, SearchColors::class.java,
            VeloSpace::class.java, VeloSizes::class.java, VeloType::class.java, VeloRadii::class.java,
        )
        for (model in models) for (field in model.declaredFields) {
            assertTrue("mutable token $field", Modifier.isFinal(field.modifiers))
        }
        for (palette in listOf(colors, VeloPalettes.light)) {
            val matrix = palette.overlayMaterial()
            val original = matrix.copyOf()
            matrix.fill(0f)
            assertArrayEquals(original, palette.overlayMaterial(), 0f)
        }
    }

    @Test fun layoutRolesUseTheExistingSizeStepsAndKeepTheTouchFloor() {
        for (size in UiSize.entries) {
            with(veloSpace(size)) {
                assertEquals(s16, groupStart)
                assertEquals(s12, groupEnd)
                assertEquals(s2, captionGap)
                assertEquals(s14, labelControlGap)
                assertEquals(s8, navigationInset)
                assertEquals(s24, detailInset)
            }
            with(veloSizes(size)) {
                assertEquals(2.dp, focusRing)
                assertEquals(mediumAt(size, 40.dp), segmentHeight)
                assertEquals(maxOf(MinTouch, mediumAt(size, 52.dp)), searchFieldHeight)
            }
        }
    }

    @Test fun textRolesInheritTheResolvedFamilyAndLineBox() {
        for (size in UiSize.entries) for (scale in listOf(1f, 2f)) for (dpi in listOf(1f, 2.625f, 3f)) {
            with(veloType(size).onPixels(Density(dpi, scale))) {
                assertEquals(caption.copy(fontWeight = FontWeight.Medium), groupHeading)
                assertEquals(body.copy(fontWeight = FontWeight.SemiBold), selectedNavigation)
                assertEquals(control.copy(fontWeight = FontWeight.Medium), segmentLabel)
            }
        }
    }
}
