package io.github.yhzion.velo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import io.github.yhzion.velo.ui.theme.Capsule
import io.github.yhzion.velo.ui.theme.CategoryIcon
import io.github.yhzion.velo.ui.theme.MinTouch
import io.github.yhzion.velo.ui.theme.VeloTheme
import io.github.yhzion.velo.ui.theme.choiceFocus
import io.github.yhzion.velo.ui.theme.rounded

/**
 * Null means the list and page should take turns. Reserve the widest selected title with
 * its chevron before opening a page, so changing category never moves the divider. Keep
 * enough page width for a switch beside a whole word and a row of four colour targets.
 */
@Composable
internal fun settingsListWidth(width: Dp, height: Dp): Dp? {
    if (isCompact(width.value, height.value)) return null
    val sizes = VeloTheme.sizes
    val space = VeloTheme.space
    val measure = rememberTextMeasurer()
    val style = VeloTheme.type.body.copy(fontWeight = FontWeight.SemiBold)
    return with(LocalDensity.current) {
        // Padding, icons and gaps each round on their own in Row. Sum those pixels before
        // converting back to dp, or a fractional density can wrap the last character.
        val gap = space.s12.roundToPx()
        val title = SettingsCategory.entries.maxOf {
            val word = measure.measure(it.title, style, softWrap = false).size.width
            if (it == SettingsCategory.About) word + sizes.dot.roundToPx() + gap else word
        }
        val margins = space.s8.roundToPx() * 2
        val required = title + margins + gap * 4 + space.s20.roundToPx() + space.s16.roundToPx()
        val list = maxOf(sizes.sheetList, required.toDp())
        val sheet = minOf(width.roundToPx() - margins, sizes.sheetWidth.roundToPx())
        // The divider is part of the column's width. Round their sum only once, as the sheet does.
        val detail = sheet - (list + sizes.edge).roundToPx() - space.s24.roundToPx() * 2 - space.s16.roundToPx() * 2
        val minimum = maxOf(title + sizes.switchWidth.roundToPx() + space.s14.roundToPx(),
            MinTouch.roundToPx() * 4 + space.s8.roundToPx() * 3)
        list.takeIf { detail >= minimum }
    }
}

/** What the categories show: the [selected] one (beside its page), General's line and its update [dot]. */
internal class SettingsNavState(val width: Dp, val selected: SettingsCategory?, val about: String, val dot: Boolean, val onSelect: (SettingsCategory) -> Unit)

/**
 * In the two-pane layout a filled row and an end chevron locate the current page. The other
 * chevrons and the summaries appear only when the list occupies the screen. General's summary
 * already announces its update there, so the dot speaks only beside the page (#979).
 */
@Composable
internal fun CategoryList(nav: SettingsNavState, chevrons: Boolean, modifier: Modifier) {
    val c = if (chevrons) VeloTheme.surface else VeloTheme.colors.sidebar
    val sizes = VeloTheme.sizes
    val type = VeloTheme.type
    val space = VeloTheme.space
    val shape = rounded(VeloTheme.radii.small)
    Column(
        modifier.testTag("settings-nav").then(if (chevrons) Modifier else Modifier.padding(space.s8)),
        verticalArrangement = Arrangement.spacedBy(space.s4),
    ) {
        for (category in SettingsCategory.entries) {
            val id = category.id
            val selected = !chevrons && category == nav.selected
            val ink = if (selected || chevrons) c.text else VeloTheme.colors.textOnRaised
            Row(
                Modifier.testTag("settings-nav-$id").fillMaxWidth()
                    .heightIn(min = (if (chevrons) sizes.row else sizes.tabRow).coerceAtLeast(MinTouch))
                    .clip(shape).background(if (selected) c.selected else Color.Transparent).choiceFocus(shape)
                    .selectable(selected, role = Role.Tab) { nav.onSelect(category) }
                    .padding(horizontal = space.s12, vertical = space.s8),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space.s12),
            ) {
                CategoryIcon(painterResource(category.icon), Modifier.testTag("settings-nav-$id-icon"), ink)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(space.s2)) {
                    Text(category.title, Modifier.fillMaxWidth().testTag("settings-nav-$id-label"), style = type.body,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, color = ink)
                    if (chevrons) Text(if (category == SettingsCategory.About) nav.about else category.summary,
                        Modifier.fillMaxWidth().testTag("settings-nav-$id-summary"), style = type.caption, color = c.secondary)
                }
                if (category == SettingsCategory.About && nav.dot) Box(
                    Modifier.testTag("settings-nav-about-update-dot").size(sizes.dot).background(c.accent, Capsule)
                        .semantics { if (!chevrons) contentDescription = "Update available" },
                )
                if (chevrons || selected) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                    Modifier.size(space.s16).testTag("settings-nav-$id-chevron"), tint = if (selected) c.text else c.secondary)
            }
        }
    }
}
