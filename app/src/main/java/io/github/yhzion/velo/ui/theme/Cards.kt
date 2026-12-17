package io.github.yhzion.velo.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// What stands out of a page: the raised card, a warning note and a settings category's line icon
// (the redesign's Tokens and Controls boards). Each keeps the colours of the surface around it.

/**
 * A raised card. On a sheet it follows the same silhouette as groups of settings.
 * A start screen step keeps its divider and card radius. A paragraph in it is
 * [SurfaceColors.textOnRaised]. [padding] and [spacing] are the board's 18 and 14 unless given.
 */
@Composable
fun RaisedCard(modifier: Modifier = Modifier, padding: Dp? = null, spacing: Dp? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = rounded(VeloTheme.radii.card)
    val card = if (VeloTheme.surface === VeloTheme.colors.sheet) Modifier.groupSurface()
        else Modifier.clip(shape).background(VeloTheme.surface.raised).border(VeloTheme.sizes.edge, VeloTheme.surface.divider, shape)
    Column(
        modifier.fillMaxWidth().then(card).padding(padding ?: VeloTheme.space.s18),
        verticalArrangement = Arrangement.spacedBy(spacing ?: VeloTheme.space.s14),
        content = content,
    )
}

/**
 * A warning about what a choice does, on a tint of the warning colour with its triangle
 * (Controls board, sample-warning: Enter sends whatever is typed). It takes no tap.
 */
@Composable
fun WarningNote(text: String, modifier: Modifier = Modifier) {
    val c = VeloTheme.surface
    val size = VeloTheme.medium(14.dp).value.sp
    Row(
        modifier.fillMaxWidth().clip(rounded(VeloTheme.radii.small)).background(c.warning.copy(alpha = 0.10f))
            .padding(horizontal = VeloTheme.space.s12, vertical = VeloTheme.space.s10),
        horizontalArrangement = Arrangement.spacedBy(VeloTheme.space.s10),
    ) {
        Icon(Icons.Outlined.WarningAmber, null, Modifier.size(VeloTheme.sizes.iconInline), tint = c.warning)
        Text(text, style = VeloTheme.type.body.copy(fontSize = size).paragraph(1.45.em), color = c.text)
    }
}

/** An unboxed line icon. The selected row supplies its foreground. */
@Composable
fun CategoryIcon(icon: Painter, modifier: Modifier = Modifier, tint: Color = VeloTheme.surface.textOnRaised) {
    Icon(icon, null, modifier.size(VeloTheme.space.s20), tint = tint)
}
