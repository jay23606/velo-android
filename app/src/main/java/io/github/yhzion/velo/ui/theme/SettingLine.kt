package io.github.yhzion.velo.ui.theme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import kotlin.math.max

/** How much of a label needs to fit beside the value before the row stacks. */
internal enum class LabelFit { SingleLine, WithCaption, WholeWords }

/**
 * Keep a control or summary beside its label where it fits. Allow a caption to wrap within
 * a row's height and spacing, but never squeeze it into a sliver beside a wide control.
 * Stacked text and choices align with the label. Switches and banner actions stay at the end.
 * A navigation row keeps its trailing chevron outside both.
 */
@Composable
internal fun SettingLine(
    modifier: Modifier, gap: Dp, labelFills: Boolean = true,
    fit: LabelFit = LabelFit.SingleLine, reserveEndPx: Int = 0,
    label: @Composable () -> Unit, value: @Composable () -> Unit,
) {
    val space = VeloTheme.space
    val rowHeight = VeloTheme.sizes.row
    Layout(
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(space.captionGap)) { label() }
            Box { value() }
        }, modifier = modifier,
    ) { children, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val end = children[1].measure(loose)
        val spaceForLabel = constraints.maxWidth - maxOf(end.width, reserveEndPx) - gap.roundToPx()
        val beside = when {
            end.width == 0 -> true
            spaceForLabel <= 0 -> false
            fit == LabelFit.WholeWords -> children[0].minIntrinsicWidth(Constraints.Infinity) <= spaceForLabel
            fit == LabelFit.SingleLine -> children[0].maxIntrinsicWidth(Constraints.Infinity) <= spaceForLabel
            else -> children[0].minIntrinsicWidth(Constraints.Infinity) <= spaceForLabel &&
                children[0].minIntrinsicHeight(spaceForLabel) <= maxOf(rowHeight.roundToPx(), end.height) + 2 * gap.roundToPx()
        }
        val room = if (beside && end.width > 0) spaceForLabel else constraints.maxWidth
        val text = children[0].measure(loose.copy(minWidth = if (labelFills) room else 0, maxWidth = room))
        val separation = if (fit == LabelFit.WithCaption) gap.roundToPx() else gap.roundToPx() / 2
        val content = if (beside) max(text.height, end.height) else text.height + separation + end.height
        val height = constraints.constrainHeight(content)
        layout(constraints.maxWidth, height) {
            if (beside) {
                text.placeRelative(0, (height - text.height) / 2)
                end.placeRelative(constraints.maxWidth - end.width, (height - end.height) / 2)
            } else {
                val top = (height - content) / 2
                text.placeRelative(0, top)
                end.placeRelative(if (fit == LabelFit.WholeWords) constraints.maxWidth - end.width else 0, top + text.height + separation)
            }
        }
    }
}

/** The labelled value above a slider or a set of swatches. The value is read on the control itself. */
@Composable
internal fun SettingReadout(label: String, value: String, tag: String, slider: Boolean = true, widest: String? = null) {
    val space = VeloTheme.space
    // A slider must not move under a finger when the number gains a digit.
    val reserve = if (widest == null) 0 else rememberTextMeasurer().measure(widest, VeloTheme.type.value).size.width
    val row = if (slider) Modifier.shownSetting(tag).padding(top = space.s14) else Modifier.heightIn(min = VeloTheme.sizes.row)
    SettingLine(
        Modifier.groupBleed().testTag("$tag-row").fillMaxWidth().then(row).groupInset().padding(end = space.s4),
        gap = space.s12, reserveEndPx = reserve, label = {
            Text(label, Modifier.testTag("$tag-label").saidElsewhere(label, slider),
                style = VeloTheme.type.body, color = VeloTheme.surface.text)
        }, value = {
            Text(value, Modifier.testTag("$tag-value").saidElsewhere(value), style = VeloTheme.type.value, color = VeloTheme.surface.secondary)
        },
    )
}
