package io.github.yhzion.velo.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

/** Keyboard focus is independent of the value. A touch selection never needs a permanent outline. */
@Composable
internal fun Modifier.choiceFocus(shape: Shape): Modifier {
    var focused by remember { mutableStateOf(false) }
    return onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(2.dp, VeloTheme.surface.accent, shape) else Modifier)
}

/** All distances are device pixels. A null result calls for a list of whole choices. */
internal class SegmentRow(val widths: List<Int>, val track: Int, val cell: Int, val touch: Int)

/**
 * [contents] includes the space for a check even before it is picked. The outer and inner
 * capsules are centred on one line and their diameters differ by twice the same rounded
 * [inset] as at the ends. The touch floor never stretches just one of the two shapes.
 */
internal fun segmentRow(
    contents: List<Int>, lineHeight: Int, room: Int, stretch: Boolean,
    preferredHeight: Int, inset: Int, padding: Int, clearance: Int, minTouch: Int,
): SegmentRow? {
    if (contents.isEmpty()) return null
    val track = maxOf(preferredHeight, lineHeight + 2 * (inset + clearance))
    val cell = track - 2 * inset
    // A narrow cell would round on its width, breaking the shared centre at large font scales.
    val minimums = contents.map { maxOf(minTouch, cell, it + 2 * padding) }
    val available = room - 2 * inset
    val free = available - minimums.sum()
    if (free < 0) return null
    val widths = if (!stretch) minimums else {
        // Equal sections where they fit. Otherwise give the longer labels the space they need.
        val equal = minimums.max() <= available / minimums.size
        val extra = if (equal) available else free
        minimums.mapIndexed { index, min ->
            (if (equal) 0 else min) + extra / minimums.size + if (index < extra % minimums.size) 1 else 0
        }
    }
    return SegmentRow(widths, track, cell, maxOf(minTouch, track))
}

/**
 * A single choice among short labels. The whole row takes taps, even when the visible track
 * is smaller. At narrow widths or large font scales all options stay directly reachable in
 * a checked list. The layout that the key bar actually uses has a separate [marked] dot.
 */
@Composable
fun <T> VeloSegmented(
    options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, optionTag: ((T) -> String)? = null,
    stretch: Boolean = false, marked: (T) -> Boolean = { false }, enabled: Boolean = true, onPick: (T) -> Unit,
) {
    if (options.isEmpty()) return
    val c = VeloTheme.surface
    val s = VeloTheme.sizes
    val space = VeloTheme.space
    val density = LocalDensity.current
    val style = VeloTheme.type.control.copy(fontWeight = FontWeight.Medium)
    val measurer = rememberTextMeasurer()
    val height = VeloTheme.medium(40.dp)
    val names = options.map(label)
    val marks = options.map(marked)
    val measured = names.map { measurer.measure(it, style, softWrap = false, maxLines = 1).size }
    val check = space.s16
    BoxWithConstraints(modifier.then(if (enabled) Modifier else Modifier.alpha(DimmedControlAlpha)).selectableGroup()) {
        val row = with(density) {
            val checkRoom = check.roundToPx() + space.s4.roundToPx()
            val dotRoom = SegmentMark.roundToPx() + space.s4.roundToPx()
            segmentRow(
                measured.mapIndexed { i, size -> size.width + checkRoom + if (marks[i]) dotRoom else 0 },
                maxOf(check.roundToPx(), measured.maxOf { it.height }), constraints.maxWidth,
                stretch && constraints.hasBoundedWidth, height.roundToPx(), s.cellInset.roundToPx(),
                space.s8.roundToPx(), space.s4.roundToPx(), MinTouch.roundToPx(),
            )
        }
        @Composable
        fun choice(i: Int, bounds: Modifier) {
            val option = options[i]
            val current = option == selected
            val text = names[i]
            val shape = if (row != null) Capsule else rounded(VeloTheme.radii.small)
            val tag = optionTag?.let { Modifier.testTag(it(option)) } ?: Modifier
            val color = if (current) c.onGlass else VeloTheme.colors.textOnRaised
            // Listen on the full touch target. Draw the ripple only on the smaller rounded face.
            val interactions = remember { MutableInteractionSource() }
            Box(
                bounds.choiceFocus(shape)
                    .selectable(current, interactionSource = interactions, indication = null,
                        enabled = enabled, role = Role.RadioButton) { onPick(option) }
                    .semantics { contentDescription = text },
                contentAlignment = Alignment.Center,
            ) {
                val face = if (row != null) Modifier.height(with(density) { row.cell.toDp() })
                    else Modifier.heightIn(min = MinTouch)
                Row(
                    Modifier.fillMaxWidth().then(face).then(tag).clip(shape)
                        .background(if (current) c.glassSelected else Color.Transparent)
                        .indication(interactions, LocalIndication.current)
                        .then(if (row == null) Modifier.padding(horizontal = space.s12, vertical = space.s8) else Modifier),
                    horizontalArrangement = Arrangement.spacedBy(space.s4, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (current && row != null) Icon(Icons.Default.Check, null, Modifier.size(check), tint = color)
                    // The selectable above owns the name even if a header covers part of the label (#203).
                    Text(text, Modifier.then(if (row == null) Modifier.weight(1f) else Modifier).saidBy(text),
                        style = style, color = color)
                    if (marks[i]) Box(Modifier.testTag(SegmentMarkTag).size(SegmentMark).background(c.accent, Capsule))
                    if (row == null) {
                        // Reserve the same space on every line so picking an item cannot reflow it.
                        if (current) Icon(Icons.Default.Check, null, Modifier.size(check), tint = color)
                        else Spacer(Modifier.size(check))
                    }
                }
            }
        }
        if (row == null) {
            Column(Modifier.fillMaxWidth()) {
                for (i in options.indices) choice(i, Modifier.fillMaxWidth())
            }
        } else {
            Box(contentAlignment = Alignment.Center) {
                Spacer(Modifier.matchParentSize().wrapContentHeight().height(with(density) { row.track.toDp() })
                    .background(c.glass, Capsule))
                Row(Modifier.padding(horizontal = s.cellInset)) {
                    for (i in options.indices) {
                        choice(i, Modifier.width(with(density) { row.widths[i].toDp() }).height(with(density) { row.touch.toDp() }))
                    }
                }
            }
        }
    }
}

/** The dot identifies the layout in use, independently of which layout is being edited. */
internal val SegmentMark = 6.dp
internal const val SegmentMarkTag = "segment-mark"
