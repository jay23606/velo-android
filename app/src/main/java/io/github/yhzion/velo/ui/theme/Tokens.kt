package io.github.yhzion.velo.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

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
 * Immutable data for one appearance. The owner of a surface provides one group to
 * [VeloSurface]. A Settings panel stays on [sheet] with a nested [settingsNav] for
 * the expanded column. [sidebar] belongs to the workspace outside that panel.
 */
@Immutable
class VeloColors(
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
    /** The edge of the pane that takes the keys. Appearance → Active pane can replace its colour, not its strength ([VeloTheme.paneFocus]). */
    val paneFocus: Color,
    /** Terminal search payload (#911). App appearance changes must leave this alone. */
    val search: SearchColors,
) {
    // Existing sheet callers. A component on another surface reads the local pair instead.
    val raised: Color get() = sheet.raised
    val textOnRaised: Color get() = sheet.textOnRaised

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

object VeloPalettes {
    // States, on a dark surface. No image shows a state colour: these are the iOS system green,
    // orange and red of the dark appearance, which the app uses today.
    private val OkOnDark = Color(0xFF30D158)
    private val WarningOnDark = Color(0xFFFF9F0A)
    private val DangerOnDark = Color(0xFFFF453A)
    /** Destructive text on a dark surface. Redesign: the Controls board's outlined button and field error. */
    private val DangerTextOnDark = Color(0xFFFF6B61)
    private val RaisedOnDark = Color(0xFF15171D) // Tokens board "raised"
    private val TextOnRaisedDark = Color(0xFFC2C3C9) // Tokens board "textOnRaised"
    private val ChromeAccent = Color(0xFF7FA6F5) // CM, also the field cursor and ring

    /** The overview backdrop and the gutters between panes: the same in both appearances. */
    private val Backdrop = SurfaceColors(
        surface = Color(0xFF000000), // L09 overview backdrop; L20 gutters
        text = Color(0xFFFFFFFF), // L09 status clock in the overview
        secondary = Color(0xFF8C8F94), // derived: the sidebar's secondary (MB2); the overview shows no secondary text
        disabled = Color(0xFF5F6064), // derived: the sidebar's
        glass = Color(0xFF777777), // L09 rail discs in the overview
        glassEdge = Color(0xFF7A7A7A), // L09 rail discs in the overview, their first rows
        onGlass = Color(0xFF2E2E2E), // L09 glyph of a rail disc in the overview
        glassSelected = Color(0xFF9A9A9A), // derived: the disc a step lighter, the step of chrome's selected cell
        selected = Color(0xFF131313), // derived: the pill of the sidebar on black (L06)
        divider = Color(0xFF2B2C30), // derived: the sidebar's
        accent = Color(0xFF63A2F6), // MB2 activity dot
        onAccent = Color(0xFF000000), // derived: the surface under the accent
        ok = OkOnDark, // derived: the iOS system green of the dark appearance
        warning = WarningOnDark, // derived: the iOS system orange of the dark appearance
        danger = DangerOnDark, // derived: the iOS system red of the dark appearance
        dangerText = DangerTextOnDark, // derived: the sheet's
        onDanger = Color(0xFF000000), // derived: as onAccent
    )

    private val WorkspaceSidebar = SurfaceColors(
        surface = Color(0xFF0B0C11), // D12
        text = Color(0xFFF3F4F9), // MB2 row title (D12 reads #E8ECF0 through thin video strokes)
        secondary = Color(0xFF8C8F94), // MB2 group header
        disabled = Color(0xFF5F6064), // MB2 row age
        glass = Color(0xFF24262B), // D12 "Search" capsule, eye and gear capsule
        glassEdge = Color(0xFF383C42), // D12 eye and gear capsule top rim
        onGlass = Color(0xFFF3F4F9), // derived: text (D12 eye glyph reads #E1E6EC)
        glassSelected = Color(0xFF3A3D44), // derived: chrome's selected cell (D12 tab capsule)
        selected = Color(0xFF191A1F), // D12 selected row pill
        divider = Color(0xFF2B2C30), // derived: the list card of MB2, the next step above the surface
        accent = Color(0xFF63A2F6), // MB2 activity dot (D12 reads #5C9EF3)
        onAccent = Color(0xFF0B0C11), // derived: the surface
        ok = OkOnDark, // derived: the iOS system green of the dark appearance
        warning = WarningOnDark, // derived: the iOS system orange of the dark appearance
        danger = DangerOnDark, // derived: the iOS system red of the dark appearance
        dangerText = DangerTextOnDark, // derived: the sheet's
        onDanger = Color(0xFF0B0C11), // derived: the surface
        selectedEdge = Color(0xFF9EA2AA), // derived (#917): the sheet's, as its glass and its selected cell are
        raised = RaisedOnDark,
        textOnRaised = TextOnRaisedDark,
        fieldFocus = ChromeAccent,
        sliderKnob = Color.White,
    )

    val dark = VeloColors(
        dark = true,
        backdrop = Backdrop, // derived: the redesign with gutters and overview is shown in Light only (L09, L20)
        sidebar = WorkspaceSidebar,
        settingsNav = WorkspaceSidebar,
        chrome = SurfaceColors(
            surface = Color(0xFF0F1015), // D12 pane, key bar and rail
            text = Color(0xFFF5F8FE), // PK pane header title
            secondary = Color(0xFF8C8F94), // derived: MB2 group header; PK's subtitle #85888D is 4.15 on glass
            disabled = Color(0xFF5F6064), // derived: the sidebar's
            glass = Color(0xFF25282F), // D12 command disc, keyboard capsule, tab capsule
            glassEdge = Color(0xFF424348), // D12 command disc top rim
            onGlass = Color(0xFFF5F8FE), // derived: text (PK key bar glyph reads #F0F3F8)
            glassSelected = Color(0xFF3A3D44), // D12 tab capsule, selected cell
            selected = Color(0xFF1D1E23), // derived: the sidebar's pill step (#0B0C11 to #191A1F) on this surface
            divider = Color(0xFF2B2C30), // derived: the sidebar's
            accent = ChromeAccent, // CM layout thumbnail, selected cell
            onAccent = Color(0xFF0B0C11), // derived: the darkest surface
            ok = OkOnDark, // derived: the iOS system green of the dark appearance
            warning = WarningOnDark, // derived: the iOS system orange of the dark appearance
            danger = DangerOnDark, // derived: the iOS system red of the dark appearance
            dangerText = DangerTextOnDark, // derived: the sheet's, on the same fill
            onDanger = Color(0xFF0B0C11), // derived
            raised = RaisedOnDark,
            textOnRaised = TextOnRaisedDark,
            sliderKnob = Color.White,
        ),
        overlay = SurfaceColors(
            surface = Color(0xFF2E323E), // AK sheet
            text = Color(0xFFFCFEFF), // AK row text
            secondary = TextOnRaisedDark, // derived: AK row chevron #A8AAB1, lightened to 4.5 over the lightest the material gets
            disabled = Color(0xFF8B8E98), // derived: halfway from the surface to secondary
            glass = Color(0xFF393D49), // AK field and grouped card
            glassEdge = Color(0xFF727588), // AK close disc top rim. The Overlays board rims a field with glassSelected, #4A4D5C: 1.248 over a bright terminal
            onGlass = Color(0xFFFCFEFF), // derived: text
            glassSelected = Color(0xFF4A4D5C), // AK close disc, the lighter control on the sheet
            selected = Color(0xFF4A4E59), // derived: lighter than the material over any backdrop
            divider = Color(0xFF444854), // AK hairline between rows
            accent = ChromeAccent, // CM, as chrome
            actionText = Color(0xFF9FC0FF), // M2 proposal, 4.54 on selected. Accent falls to 4.20 over the blur.
            onAccent = Color(0xFF0B0C11), // derived
            ok = OkOnDark, // derived: the iOS system green of the dark appearance
            warning = WarningOnDark, // derived: the iOS system orange of the dark appearance
            danger = Color(0xFFFF9994), // derived: the dark red lightened to 4.5 as text over the lightest the material gets (Tokens board "dangerOnOverlay"); #FF453A is 2.98 as a mark over a bright terminal
            dangerText = Color(0xFFFF9994), // Tokens board "dangerOnOverlay": the Overlays board's destructive menu item
            onDanger = Color(0xFF0B0C11), // derived
            sliderKnob = Color.White,
            selectedEdge = Color(0xFF9EA2AA), // derived (#917): the sheet's, 4.23 over glass and 3.27 over the selected cell, where the glass's own edge is 2.38 and 1.84 on a segmented control in a popover
        ),
        sheet = SurfaceColors(
            surface = Color(0xFF0F1015), // Tokens board "chrome": the settings' fill, as chrome's
            text = Color(0xFFF3F4F9), // Tokens board "text", as the sidebar's
            secondary = Color(0xFF8C8F94), // Tokens board "secondary"
            disabled = Color(0xFF5F6064), // Tokens board "disabled"
            glass = Color(0xFF24262B), // Tokens board "glass": buttons, fields, the segmented track
            glassEdge = Color(0xFF383C42), // Tokens board "glassEdge"
            onGlass = Color(0xFFF3F4F9), // Controls board: the label of a secondary button and of the selected cell
            glassSelected = Color(0xFF3A3D44), // Tokens board "glassSelected": the selected cell, a switch that is off
            selected = Color(0xFF1D1E23), // Tokens board "selected": the selected row, a disabled button
            divider = Color(0xFF2B2C30), // Tokens board "divider": the hairlines between rows
            accent = Color(0xFF63A2F6), // Tokens board "accent": links, a switch that is on, the primary button
            onAccent = Color(0xFF0B0C11), // Tokens board "onAccent"
            ok = OkOnDark, // Tokens board "ok"
            warning = WarningOnDark, // Tokens board "warning"
            danger = DangerOnDark, // Tokens board "danger": a field's error ring, an outlined button's rim at 50 %, a destructive dialog's confirm
            dangerText = DangerTextOnDark, // Controls board: the outlined destructive button and a field's error line
            onDanger = Color(0xFF0B0C11), // derived: the Overlays board writes white on the red, 3.4; dark text reaches 5.7
            selectedEdge = Color(0xFF9EA2AA), // derived (#917): 5.9 over glass and 4.2 over the selected cell, whose fill alone is 1.4
            raised = RaisedOnDark,
            textOnRaised = TextOnRaisedDark,
            fieldFocus = ChromeAccent,
            sliderKnob = Color.White,
        ),
        overlayAnchor = Color(0xFF15161B), // AK the screen above the sheet
        overlayLight = 0.10f, // derived: no image shows an overlay over a bright picture; the most, with overlayTint, at which every text keeps 4.5 over any colour
        overlayTint = 0.45f, // derived: as overlayLight
        scrim = Color.Black.copy(alpha = 0.45f), // Tokens and Overlays boards: black at 45 % (AK against PK read 40 %)
        paneFocus = Color(0xB37FA6F5), // derived: chrome's accent at 70 %, the strength the app uses today
        search = SearchColors(
            highlight = Color(0xFF8A6D1F), // #911 design sheet: dark search.highlight
            onHighlight = Color(0xFFF5F8FE), // #911 design sheet: dark search.onHighlight
            active = Color(0xFFFFC24B), // #911 design sheet: dark search.active
            onActive = Color(0xFF0F1015), // #911 design sheet: dark search.onActive
        ),
    )

    // M2 colour-mode design sheet, revision 2. These are design proposals.
    // The sheet specifies panel through error. Stronger action/error text, state
    // marks, disabled ink and boundaries below are derived for the tested pairings.
    private val Panel = Color(0xFFF0F2F6)
    private val Ink = Color(0xFF171C26)
    private val Muted = Color(0xFF586272)
    private val Supporting = Color(0xFF394354)
    private val Track = Color(0xFFDFE5EF)
    private val Chosen = Color(0xFFC2CDDF)
    private val Rim = Color(0xFFBDC6D4)
    private val Line = Color(0xFFD3D9E2)
    private val Focus = Color(0xFF205CC1)
    private val Error = Color(0xFFB42332)
    private val StrongAccent = Color(0xFF1D4B93)
    private val StrongError = Color(0xFF992131)

    // The board shows the track and selected cell. Rows with secondary text use a
    // lighter fill. The navigation and overlay use stronger ink on their deeper rows.
    private fun lightSurface(
        surface: Color, glass: Color, divider: Color, selected: Color = Track,
        secondary: Color = Muted, accent: Color = Focus, dangerText: Color = Error,
    ) = SurfaceColors(
        surface = surface, text = Ink, secondary = secondary, disabled = Color(0xFF8993A4), // proposal, 1.93 even on Chosen
        glass = glass, glassEdge = Rim, onGlass = Ink, glassSelected = Chosen,
        selected = selected, selectedEdge = Muted, divider = divider,
        accent = accent, onAccent = Color.White,
        ok = Color(0xFF226B37), warning = Color(0xFF954500),
        danger = Error, dangerText = dangerText, onDanger = Color.White,
        raised = Color.White, textOnRaised = Supporting, placeholder = Muted,
        focus = Focus, sliderKnobEdge = Focus,
    )

    /** Production Light. The workspace sidebar, pane gutters and terminal are independent. */
    val light = VeloColors(
        dark = false,
        backdrop = Backdrop,
        sidebar = WorkspaceSidebar,
        chrome = lightSurface(surface = Panel, glass = Color.White, divider = Line),
        sheet = lightSurface(surface = Panel, glass = Track, divider = Line),
        settingsNav = lightSurface(
            surface = Color(0xFFE7ECF4), glass = Color.White, divider = Rim, selected = Chosen,
            secondary = Supporting, accent = StrongAccent, dangerText = StrongError,
        ),
        overlay = lightSurface(
            surface = Color(0xFFECEDF1), glass = Color.White, divider = Line, selected = Chosen,
            secondary = Supporting, accent = StrongAccent, dangerText = StrongError,
        ),
        // MB1/M03 material and scrim. The sheet itself is opaque.
        overlayAnchor = Color(0xFFBDBEC2),
        overlayLight = 0.10f,
        overlayTint = 0.45f,
        scrim = Color(0x3B000000),
        paneFocus = dark.paneFocus,
        search = dark.search,
    )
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

    /** The strip the caps stand on. */
    val strip = Color(0xFF111214)
    /** The hairline around the strip. */
    val stripEdge = Color(0xFF26272B)
}
