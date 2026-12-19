package io.github.yhzion.velo.ui.theme

import androidx.compose.ui.unit.em
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.floor
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import io.github.yhzion.velo.ui.LocalPageScroll
import kotlinx.coroutines.delay

// The controls of a settings sheet, as the redesign's Controls board draws them: a group and its
// rows, a switch, a slider, a segmented control, a menu button and a key that is chosen or not.
// Each reads the colours of the surface it is on; a number in a comment is the board's, at Medium.

/** The knob of a switch that is on: white (Controls board). */
private val Knob = Color.White

/** The shade under a knob, so that it stands off a light track (Controls board: 0 1px 2px black at 40 %). */
private val KnobShade = Color(0x40000000)

/** The surface between a slider's knob and the ring of its keyboard focus, and that ring's line (#917). */
private val SliderFocusGap = 2.dp

/** The end padding of the group a row is in. */
private val LocalGroupEnd = staticCompositionLocalOf { 0.dp }

/** The start padding of the group a row is in, which a row reaches past to the group's border. */
private val LocalGroupStart = staticCompositionLocalOf { 0.dp }

/**
 * A row of a [GroupCard] reaches the group's borders ([groupInset] puts its content back at the
 * group's inset): its tap, its pill and its test bounds span the group, as the boards' rows do.
 * Outside a group it changes nothing.
 */
@Composable
fun Modifier.groupBleed(): Modifier {
    val start = LocalGroupStart.current
    val end = LocalGroupEnd.current
    if (start == 0.dp && end == 0.dp) return this
    return layout { measurable, constraints ->
        if (!constraints.hasBoundedWidth) {
            val placeable = measurable.measure(constraints)
            return@layout layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
        }
        val s = start.roundToPx()
        val e = end.roundToPx()
        val placeable = measurable.measure(constraints.copy(minWidth = constraints.minWidth + s + e, maxWidth = constraints.maxWidth + s + e))
        layout(maxOf(constraints.minWidth, placeable.width - s - e), placeable.height) { placeable.placeRelative(-s, 0) }
    }
}

/** The content of a row that [groupBleed]s: back at the group's inset. */
@Composable
fun Modifier.groupInset(): Modifier {
    val start = LocalGroupStart.current
    val end = LocalGroupEnd.current
    return if (start == 0.dp && end == 0.dp) this else padding(start = start, end = end)
}

/**
 * The heading above a [GroupCard]: the caption's size at Medium weight, secondary (Controls
 * board, a settings group: 13, 500). [first] is the first heading of its page, which has less above it.
 */
@Composable
fun GroupHeader(text: String, modifier: Modifier = Modifier, first: Boolean = false) {
    GroupHeader(text, modifier, top = VeloTheme.medium(if (first) 12.dp else 20.dp), bottom = VeloTheme.space.s8)
}

@Composable
internal fun GroupHeader(text: String, modifier: Modifier, top: Dp, bottom: Dp, trailing: (@Composable RowScope.() -> Unit)? = null) {
    val heading: @Composable (Modifier, Dp, Dp) -> Unit = { m, topPad, bottomPad ->
        Text(
            text,
            m.padding(start = VeloTheme.space.groupStart, end = VeloTheme.space.groupEnd, top = topPad, bottom = bottomPad)
                .lineBoxOrTaller(VeloTheme.type.groupHeading).semantics { heading() },
            style = VeloTheme.type.groupHeading, color = VeloTheme.surface.textOnRaised,
        )
    }
    if (trailing == null) heading(modifier.fillMaxWidth(), top, bottom)
    else Row(Modifier.fillMaxWidth().heightIn(min = MinTouch), verticalAlignment = Alignment.CenterVertically) {
        // The row centres the heading with its trailing control; an even split of the vertical tokens keeps the
        // heading on the same centre line while its bounds keep the header's full height.
        val shared = (top + bottom) / 2f
        heading(modifier, shared, shared)
        trailing()
    }
}

/** Lazy lists use the same surface as a group, rounding only the ends of the first and last chunks. */
@Composable
internal fun Modifier.groupSurface(first: Boolean = true, last: Boolean = true): Modifier {
    val radius = VeloTheme.radii.group
    val top = if (first) radius else 0.dp
    val bottom = if (last) radius else 0.dp
    return clip(RoundedCornerShape(top, top, bottom, bottom)).background(VeloTheme.surface.raised)
}

/** Headings and space separate settings groups. The inset divider separates the rows inside them. */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val start = VeloTheme.space.groupStart
    val end = VeloTheme.space.groupEnd
    CompositionLocalProvider(LocalGroupEnd provides end, LocalGroupStart provides start) {
        Column(modifier.fillMaxWidth().groupSurface().padding(start = start, end = end), content = content)
    }
}

/** The hairline follows the text and control insets. Saved remotes can use the full row. */
@Composable
fun GroupDivider(modifier: Modifier = Modifier, full: Boolean = false) {
    Spacer(
        modifier.then(if (full) Modifier.groupBleed() else Modifier)
            .fillMaxWidth().height(hairline()).background(VeloTheme.surface.divider),
    )
}

/**
 * The [VeloSizes.edge] of a group's border and dividers, on whole device pixels and rounded down,
 * as the browser paints a 1 px border (2 device pixels at 420 dpi, not 3). Rounded up, a page of
 * rows would grow a seventh of a dp a line.
 */
@Composable
internal fun hairline(): Dp {
    val density = LocalDensity.current
    return with(density) { floor(VeloTheme.sizes.edge.toPx()).coerceAtLeast(1f).toDp() }
}

/** The test tag `<tag>-<part>` of a row's part, as the redesign's boards name them: `-row`, `-label`, `-switch`. */
internal fun tagged(tag: String?, part: String): Modifier = if (tag != null) Modifier.testTag("$tag-$part") else Modifier

/**
 * One ask to show a setting on its page ([SettingsRoute.setting]): the tag of its row, until the row showed it. Each
 * jump is a new ask, so the same row asked for again is brought into view and marked again, even while it still is.
 */
@Stable
internal class ShownSetting(val initial: String?) {
    var tag by mutableStateOf(initial)
        private set
    // Layout changes above a pending row can interrupt its first scroll.
    var pageOffset by mutableIntStateOf(0)

    // A different row can take over a live mark (Control server after login). Reattaching
    // the same row never repeats the jump, and a transfer never re-arms the saved request.
    private var reachedRow by mutableStateOf<String?>(null)
    val pendingTag get() = if (reachedRow == null) tag else null

    fun needsReveal(row: String) = tag != null && reachedRow != row

    // Transferring the mark does not restart its deadline.
    private val mark by lazy { Animatable(1f) }
    val alpha get() = mark.value

    @Composable
    fun FadeEffect() {
        if (reachedRow != null && tag != null) LaunchedEffect(this) {
            delay(2_000)
            mark.animateTo(0f, tween(1_000))
            shown()
        }
    }

    // Compose also reports bringIntoView as nested user input. After a layout change
    // the next reveal can start before the cancelled one's finally block runs.
    private var revealsInFlight = 0
    suspend fun reveal(requester: BringIntoViewRequester, row: String) {
        if (!needsReveal(row)) return
        revealsInFlight++
        try {
            requester.bringIntoView()
            reachedRow = row
        } finally {
            revealsInFlight--
        }
    }

    fun cancelOnScroll() {
        if (revealsInFlight == 0) shown()
    }

    /** The row is in view and was marked: coming back to the page scrolls nowhere. */
    fun shown() { tag = null }
}

/** The setting its page was opened at, for the rows drawn under it ([Modifier.shownSetting]); null on a page opened at no setting. */
internal val LocalShownSetting = staticCompositionLocalOf<ShownSetting?> { null }

/**
 * The row [tag] names on a page opened at that setting ([SettingsRoute.setting]: a `rex://settings/…` link named a
 * setting Velo has): as the page is drawn it scrolls the row into view, and the row is marked for a moment, as a
 * search result's is. A new ask for the same row starts both again. Any other row, a row without a tag, and every
 * row of a page opened elsewhere keep the modifier they were given.
 */
@Composable
internal fun Modifier.shownSetting(tag: String?, standIn: String? = null): Modifier {
    if (tag == null) return this
    val shown = LocalShownSetting.current ?: return this
    if (tag != shown.initial) return this
    // Only a scrollable settings page can follow a stand-in and yield to manual scrolling.
    val row = if (standIn != null && LocalPageScroll.current != null) standIn else tag
    // A live mark can transfer to the setting's own row as well as to a stand-in.
    // Keep only that transfer attached if the mark fades before the scroll finishes.
    var transferring by remember(shown, row) { mutableStateOf(false) }
    val marked = shown.tag == tag
    if (!marked && !transferring) return this
    val mark = if (marked) Modifier.background(VeloTheme.surface.selected.copy(alpha = shown.alpha)) else Modifier
    if (marked && !shown.needsReveal(row)) return then(mark)
    // Asked once the row has its place: a request before the first layout has no rectangle to bring into view.
    val requester = remember { BringIntoViewRequester() }
    var placed by remember { mutableStateOf(false) }
    if (placed) LaunchedEffect(shown, shown.pageOffset, row) {
        transferring = shown.pendingTag == null
        try {
            shown.reveal(requester, row)
        } finally {
            transferring = false
        }
    }
    return this.onGloballyPositioned { if (!placed) placed = true }
        .bringIntoViewRequester(requester).then(mark)
}

/**
 * A row of a [GroupCard]: [label], and its control at the end. [tag] names its parts for tests
 * (`<tag>-row`, `<tag>-label`). The label takes the room the control leaves, as Appearance's
 * labels do, or with [labelFills] false only its words' width, as Keyboard's. A control that does not fit
 * beside the label (a long segmented control on the folded screen, or at large text) goes
 * under it, at the start. With [saidByControl] the control says the label itself, as a [MenuButton]'s
 * "<label>: <value>" does (#151), so a screen reader skips the label's text and hears the label once (#197).
 * A row that is not [enabled] writes its label in the disabled grey; its control dims itself.
 */
@Composable
fun SettingRow(
    label: String, modifier: Modifier = Modifier, tag: String? = null, labelFills: Boolean = true, saidByControl: Boolean = false,
    enabled: Boolean = true, caption: String? = null,
    control: @Composable () -> Unit,
) {
    val space = VeloTheme.space
    SettingLine(
        modifier.groupBleed().shownSetting(tag).then(tagged(tag, "row")).fillMaxWidth()
            .heightIn(min = VeloTheme.sizes.row.coerceAtLeast(MinTouch)).groupInset()
            .padding(vertical = if (caption == null) space.s6 else space.s4),
        gap = if (caption == null) space.labelControlGap else space.s8, labelFills = labelFills,
        fit = if (caption == null) LabelFit.SingleLine else LabelFit.WithCaption,
        label = {
            Text(label, tagged(tag, "label").saidElsewhere(label, saidByControl), style = VeloTheme.type.body,
                color = if (enabled) VeloTheme.surface.text else VeloTheme.surface.disabled)
            if (caption != null) Text(caption, tagged(tag, "caption").saidElsewhere(caption, saidByControl),
                style = VeloTheme.type.caption, color = VeloTheme.surface.secondary)
        },
        value = control,
    )
}

/**
 * A row that is a switch: [label], an optional [subtitle] under it, and the switch at the end.
 * The whole row takes the tap and says the state, so the switch is found by what it says
 * (Controls board: 60 high, 64 with a second line).
 */
@Composable
fun SwitchRow(
    label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier,
    subtitle: String? = null, enabled: Boolean = true,
    /** Names the parts for tests: `<tag>-row`, `-label`, `-caption` (the subtitle) and `-switch`. */
    tag: String? = null,
    /** A subtitle of more than a line: set at 1.4 of its size, 12 above and below the row's words (Notifications' Stay connected). */
    paragraph: Boolean = false,
    /** The line of a subtitle that may wrap on a narrow phone, where a board sets one (the key bar canvas's SetTyping: 18 at 13); the row keeps its paddings. */
    subtitleLine: TextUnit = TextUnit.Unspecified,
) {
    val c = VeloTheme.surface
    val type = VeloTheme.type
    val padding = when {
        subtitle == null -> 6.dp
        paragraph -> 12.dp
        else -> 10.dp
    }
    val height = if (subtitle != null && !paragraph) VeloTheme.medium(64.dp) else VeloTheme.sizes.row
    SettingLine(
        modifier.groupBleed().shownSetting(tag).then(tagged(tag, "row")).fillMaxWidth().heightIn(min = height.coerceAtLeast(MinTouch))
            .choiceFocus(rounded(VeloTheme.radii.small))
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange).groupInset()
            .padding(vertical = VeloTheme.medium(padding)).padding(end = VeloTheme.space.s4),
        gap = VeloTheme.space.labelControlGap, fit = LabelFit.WholeWords, labelFills = false,
        label = {
            Column(verticalArrangement = Arrangement.spacedBy(VeloTheme.medium(3.dp))) {
                Text(label, tagged(tag, "label"), style = type.body, color = if (enabled) c.text else c.disabled)
                if (subtitle != null) Text(subtitle, tagged(tag, "caption"),
                    style = if (paragraph) type.caption.paragraph(1.4.em) else if (subtitleLine != TextUnit.Unspecified) type.caption.paragraph(subtitleLine) else type.caption,
                    color = if (enabled) c.secondary else c.disabled)
            }
        },
        value = { VeloSwitch(checked, tagged(tag, "switch"), enabled = enabled) },
    )
}

/**
 * A row that opens a page: [title], its current [value] in the secondary colour, anything in
 * [trailing] (a state, a dot), and a chevron (Controls board, sample-row-navigation).
 */
@Composable
fun NavigationRow(
    title: String, onClick: () -> Unit, modifier: Modifier = Modifier, value: String? = null, subtitle: String? = null,
    enabled: Boolean = true,
    /** Names the parts for tests: `<tag>-row`, `-label` and `-value`. */
    tag: String? = null,
    /** Between the parts: 12, or 10 where a row has more to show (About). */
    spacing: Dp = VeloTheme.space.s12,
    /** At the end: the chevron, or [Icons.AutoMirrored.Filled.OpenInNew] for a row that leaves the app. */
    icon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    /** What a screen reader says in place of [title], such as "Edit <macro>"; the title is then not said too (#443). */
    contentDescription: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = VeloTheme.surface
    val type = VeloTheme.type
    Row(
        modifier.groupBleed().shownSetting(tag).then(tagged(tag, "row")).fillMaxWidth().heightIn(min = VeloTheme.sizes.row.coerceAtLeast(MinTouch))
            .choiceFocus(rounded(VeloTheme.radii.small)).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)
            .groupInset().padding(vertical = VeloTheme.space.s6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
        SettingLine(Modifier.weight(1f), gap = spacing, label = {
            Text(title, Modifier.fillMaxWidth().then(tagged(tag, "label")).saidBy(contentDescription),
                style = type.body, color = if (enabled) c.text else c.disabled)
            if (subtitle != null) Text(subtitle, style = type.caption, color = c.secondary)
        }, value = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing)) {
                if (value != null) Text(value, tagged(tag, "value"), style = type.value, color = c.secondary)
                if (trailing != null) trailing()
            }
        })
        Icon(icon, null, Modifier.size(VeloTheme.space.s16), tint = c.secondary)
    }
}

/**
 * A row that does something rather than open a page: an icon and words in the accent (Controls board, sample-row-action: Add Remote…).
 * A page opened at it ([Modifier.shownSetting]) brings it into view and marks it, as it does a setting's row.
 */
@Composable
fun ActionRow(
    text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    /** The row's test tag; it spans the group, as the row does. Its words are `<tag>-label`. */
    tag: String? = null,
) {
    val c = VeloTheme.surface
    val color = if (enabled) c.accent else c.disabled
    Row(
        modifier.groupBleed().shownSetting(tag).then(if (tag != null) Modifier.testTag(tag) else Modifier).fillMaxWidth()
            .heightIn(min = VeloTheme.medium(56.dp).coerceAtLeast(MinTouch))
            .choiceFocus(rounded(VeloTheme.radii.small)).clickable(enabled = enabled, role = Role.Button, onClick = onClick).groupInset(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(VeloTheme.space.s14),
    ) {
        Icon(icon, null, Modifier.size(VeloTheme.medium(22.dp)), tint = color)
        Text(text, tagged(tag, "label"), style = VeloTheme.type.bodyStrong, color = color)
    }
}

/**
 * A switch, drawn only: the row it is in takes the tap and says the state ([SwitchRow]). On,
 * its track is the accent and its knob white; off, the selected glass and a grey knob; when it
 * cannot be used, plain glass and the disabled grey (Controls board).
 */
@Composable
fun VeloSwitch(checked: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = VeloTheme.surface
    val s = VeloTheme.sizes
    val offKnob = c.textOnRaised
    val on by animateFloatAsState(if (checked) 1f else 0f, tween(SwitchMillis), label = "Switch")
    Box(
        modifier.size(s.switchWidth, s.switchHeight).drawBehind {
            val round = CornerRadius(size.height / 2)
            drawRoundRect(if (enabled) lerp(c.glassSelected, c.accent, on) else c.glass, cornerRadius = round)
            val radius = size.height / 2 - s.switchInset.toPx()
            val centre = Offset(size.height / 2 + on * (size.width - size.height), size.height / 2)
            if (enabled) drawCircle(KnobShade, radius, centre.copy(y = centre.y + density))
            drawCircle(if (enabled) lerp(offKnob, Knob, on) else c.disabled, radius, centre)
        },
    )
}

private const val SwitchMillis = 120

/** The share of a slider's travel at [x] of a track [width] wide, whose knob stays [inset] inside each end. */
fun sliderFraction(x: Float, width: Float, inset: Float): Float {
    val travel = width - 2 * inset
    return if (travel <= 0f) 0f else ((x - inset) / travel).coerceIn(0f, 1f)
}

/**
 * The value at [fraction] of [range], moved to the nearest stop: the two ends and [steps]
 * values evenly between them. Without steps every value of the range is one.
 */
fun sliderValue(fraction: Float, range: ClosedFloatingPointRange<Float>, steps: Int): Float {
    val f = fraction.coerceIn(0f, 1f)
    val stops = steps + 1
    val at = if (steps > 0) (f * stops).roundToInt() / stops.toFloat() else f
    return range.start + at * (range.endInclusive - range.start)
}

/** A slider with [steps] ticks when a finger moves it [from] one stop [to] another; without steps there is no stop to feel. */
fun sliderTicks(steps: Int, from: Float, to: Float): Boolean = steps > 0 && from != to

/**
 * A slider: a glass track, filled with the accent up to a white knob. A tap or a drag along
 * it sets the value; the left and right keys and a screen reader's own actions move it one
 * stop. [onValueChangeFinished] is called when a tap, a drag or such a step is over.
 * With [steps], a finger feels each stop it moves the knob to ([sliderTicks]).
 * While it has the keyboard's focus, a ring of the accent stands 2 off the knob (#917).
 */
@Composable
fun VeloSlider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int = 0, onValueChangeFinished: (() -> Unit)? = null,
    /** A track that shows the range itself (the custom colour's hue): these colours from the knob's first stop to its last, thicker, with no filled part. */
    trackColors: List<Color>? = null,
    /** A colour in the knob, inside its white rim: what the value stands for. */
    knobColor: Color? = null,
) {
    val c = VeloTheme.surface
    val s = VeloTheme.sizes
    val span = valueRange.endInclusive - valueRange.start
    val fraction = if (span > 0f) ((value - valueRange.start) / span).coerceIn(0f, 1f) else 0f
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    val current by rememberUpdatedState(value)
    val feel = rememberFeel()
    // Read where the ring is drawn, so a focus that comes or goes redraws the slider and composes nothing.
    var focused by remember { mutableStateOf(false) }
    // One stop, or a twentieth of the range where there are none: what a key or a screen reader moves by.
    val step = if (steps > 0) span / (steps + 1) else span / 20
    fun moveTo(target: Float): Boolean {
        val next = sliderValue(if (span > 0f) (target - valueRange.start) / span else 0f, valueRange, steps)
        if (next == current) return false
        change(next)
        finished?.invoke()
        return true
    }
    Box(
        modifier.height(s.control)
            // Before the focus target further along this chain: this node is told when the target takes and loses the focus.
            .onFocusChanged { focused = it.isFocused }
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(valueRange), valueRange, steps)
                setProgress { moveTo(it) }
            }
            // The keys are read around the focus target: placed before it, this node is its parent.
            .onKeyEvent {
                if (it.type != KeyEventType.KeyDown) false
                else when (it.key) {
                    Key.DirectionLeft -> moveTo(current - step)
                    Key.DirectionRight -> moveTo(current + step)
                    else -> false
                }
            }
            .focusable()
            .pointerInput(valueRange, steps, s.sliderKnob) {
                val inset = s.sliderKnob.toPx() / 2
                detectTapGestures { at ->
                    val next = sliderValue(sliderFraction(at.x, size.width.toFloat(), inset), valueRange, steps)
                    if (sliderTicks(steps, current, next)) feel(Feel.Step)
                    change(next)
                    finished?.invoke()
                }
            }
            .pointerInput(valueRange, steps, s.sliderKnob) {
                val inset = s.sliderKnob.toPx() / 2
                // The stop last felt: a drag's moves come faster than the value comes back as [current].
                var felt = current
                fun dragTo(x: Float) {
                    val next = sliderValue(sliderFraction(x, size.width.toFloat(), inset), valueRange, steps)
                    if (sliderTicks(steps, felt, next)) feel(Feel.Step)
                    felt = next
                    change(next)
                }
                // A drag along the track only: one across it stays the list's own scroll.
                detectHorizontalDragGestures(
                    onDragStart = { at -> felt = current; dragTo(at.x) },
                    onDragEnd = { finished?.invoke() },
                    onDragCancel = { finished?.invoke() },
                ) { pointer, _ ->
                    pointer.consume()
                    dragTo(pointer.position.x)
                }
            }
            .drawBehind {
                val knob = s.sliderKnob.toPx()
                val track = s.sliderTrack.toPx() * (if (trackColors != null) 3 else 1)
                val y = size.height / 2
                val start = knob / 2
                val travel = max(0f, size.width - knob)
                val round = CornerRadius(track / 2)
                // The colours span the knob's travel, so the colour under the knob is the one it stands for.
                if (trackColors != null) drawRoundRect(Brush.horizontalGradient(trackColors, start, start + travel), Offset(start, y - track / 2), Size(travel, track), round)
                else {
                    drawRoundRect(c.glassSelected, Offset(start, y - track / 2), Size(travel, track), round)
                    drawRoundRect(c.accent, Offset(start, y - track / 2), Size(travel * fraction, track), round)
                }
                val centre = Offset(start + travel * fraction, y)
                drawCircle(KnobShade, knob / 2, centre.copy(y = y + density))
                drawCircle(c.sliderKnob, knob / 2, centre)
                if (c.sliderKnobEdge != c.sliderKnob) {
                    val edge = s.edge.toPx()
                    drawCircle(c.sliderKnobEdge, knob / 2 - edge / 2, centre, style = Stroke(edge))
                }
                if (knobColor != null) drawCircle(knobColor, knob / 2 - s.switchInset.toPx() * 2, centre)
                // The ring stands off the knob on the surface between them, so it is read against the surface and not against the knob's white.
                if (focused) drawCircle(c.focus, radius = knob / 2 + (SliderFocusGap + s.focusRing / 2).toPx(), center = centre, style = Stroke(s.focusRing.toPx()))
            },
    )
}


/** How much of a control with a fill of its own is drawn while it cannot be used (the key bar canvas's SetTyping: 40%, as a paused key bar). */
const val DimmedControlAlpha = 0.4f

/**
 * Hides visible words from a screen reader when [description], set on the control around them, says
 * them already: Compose gives a merging control's description as a child beside its texts, so a
 * service would say both (#134, #148). The words stay in the semantics tree for tests. Use only
 * inside a focusable or merging control; for words beside a separate control use [saidElsewhere] (#336).
 */
fun Modifier.saidBy(description: String?): Modifier = if (description == null) this else semantics { hideFromAccessibility() }

/**
 * Visible words kept on a [saidElsewhere] node for fidelity capture while hidden from a screen
 * reader: Compose does not export custom semantics keys to `AccessibilityNodeInfo`, so TalkBack
 * still sees no text (#336).
 */
val ShownText = SemanticsPropertyKey<String>("ShownText")

/**
 * Hides standalone visible words from a screen reader when another control beside them says the same
 * words (#197, #200, #230). Unlike [saidBy], this clears the node's text semantics too: Compose
 * keeps `text` on a `hideFromAccessibility()` node, and TalkBack's `hasNonActionableSpeakingChildren`
 * falls back to invisible non-actionable children with text, turning an enclosing `ScrollView` child
 * into an out-of-order focus stop that scrolls the page to the bottom (#336). [words] stays on the
 * node under [ShownText] for fidelity capture. Place after any `testTag` so the tag stays on the node.
 */
fun Modifier.saidElsewhere(words: String, hidden: Boolean = true): Modifier =
    if (!hidden) this else clearAndSetSemantics {
        hideFromAccessibility()
        this[ShownText] = words
    }

/** A setting whose choices are too many or too long to scan side by side. */
@Composable
internal fun <T> SettingMenuRow(
    title: String, tag: String, options: List<T>, selected: T, label: (T) -> String,
    optionTag: ((T) -> String)? = null, enabled: Boolean = true, onPick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    SettingRow(title, tag = tag, saidByControl = true, enabled = enabled) {
        Box {
            val value = label(selected)
            MenuButton(value, { open = true }, enabled = enabled, contentDescription = "$title: $value", tag = "$tag-menu")
            SelectMenu(open, { open = false }, options, selected, label, onPick,
                modifier = Modifier.testTag("$tag-options"), optionTag = optionTag, spoken = label)
        }
    }
}

/**
 * An inline value and a down chevron open [SelectMenu]. A sideways chevron navigates.
 * The chevron keeps its place even when a large value needs another line.
 */
@Composable
fun MenuButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, contentDescription: String? = null,
    tag: String? = null, small: Boolean = false,
) {
    val c = VeloTheme.surface
    val shape = rounded(VeloTheme.radii.small)
    Row(
        modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .widthIn(min = MinTouch).heightIn(min = MinTouch).clip(shape).choiceFocus(shape)
            .clickable(enabled = enabled, role = Role.DropdownList, onClick = onClick)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)
            .padding(horizontal = VeloTheme.space.s4, vertical = VeloTheme.space.s6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (small) VeloTheme.space.s4 else VeloTheme.space.s6, Alignment.End),
    ) {
        Text(text, Modifier.weight(1f, fill = false).saidBy(contentDescription),
            style = if (small) textAt(14f) else VeloTheme.type.value, color = if (enabled) c.text else c.disabled)
        Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(if (small) VeloTheme.space.s14 else VeloTheme.space.s16),
            tint = if (enabled) c.secondary else c.disabled)
    }
}

/**
 * The round button that closes a sheet: glass with a light line along its top (the redesign's
 * settings header, 48). [small] is the plain glass disc of a page's header, 44 (the settings
 * sheet's and a page's header); a touch still finds it 48 wide, as Compose widens a small target.
 * A [rim] answers 0–1, and the disc draws an arc of that share of its rim, beside the light line:
 * what the button's notice stands for draining (#879), which adds nothing to the row around it.
 * The disc asks for it as it draws, so a rim that moves with the clock redraws the ring alone
 * (#997). The arc is 4 wide at 90 % of the ink: at 2 and 60 % it read as a hairline on the rim.
 */
@Composable
fun CloseButton(onClick: () -> Unit, modifier: Modifier = Modifier, contentDescription: String = "Close", small: Boolean = false,
    rim: (() -> Float)? = null) {
    val c = VeloTheme.surface
    val s = VeloTheme.sizes
    Box(
        modifier.size(if (small) VeloTheme.sizes.controlHeight.coerceAtLeast(MinKey) else s.control).clip(Capsule)
            .drawBehind {
                // A line along the top: the rim, with the fill drawn over it one line lower.
                if (!small) drawCircle(c.glassEdge)
                drawCircle(c.glass, center = if (small) center else center.copy(y = center.y + s.edge.toPx()))
                if (rim != null) {
                    val inset = 2.dp.toPx()
                    drawArc(c.onGlass.copy(alpha = 0.9f), startAngle = -90f, sweepAngle = 360f * rim().coerceIn(0f, 1f),
                        useCenter = false,
                        topLeft = Offset(inset, inset), size = Size(size.width - inset * 2, size.height - inset * 2),
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Default.Close, contentDescription, Modifier.size(if (small) VeloTheme.sizes.iconInline else VeloTheme.space.s20), tint = c.onGlass) }
}

