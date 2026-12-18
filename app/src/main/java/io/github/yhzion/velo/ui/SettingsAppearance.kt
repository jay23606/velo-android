package io.github.yhzion.velo.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import io.github.yhzion.velo.Settings
import io.github.yhzion.velo.ui.theme.SettingRow
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloSegmented
import io.github.yhzion.velo.ui.theme.VeloTheme

private val PaneStyles = listOf("comfortable", "compact")

@Composable
internal fun InterfaceSize(s: Settings) {
    SettingRow("Size", tag = "appearance-size") {
        VeloSegmented(UiSize.entries, s.uiSize, { it.name }, Modifier.testTag("appearance-size-options"),
            optionTag = { "appearance-size-${it.name.lowercase()}" }, onPick = s::saveUiSize)
    }
}

@Composable
internal fun PaneAppearance(host: SettingsHost) {
    val s = host.settings
    SettingRow("Pane style", tag = "appearance-pane-style") {
        VeloSegmented(PaneStyles, s.paneStyle, { it.replaceFirstChar(Char::uppercaseChar) }, Modifier.testTag("appearance-pane-style-options"),
            optionTag = { "appearance-pane-style-$it" }) {
            s.savePaneStyle(it)
            host.pushDisplay()
        }
    }
}

@Composable
internal fun SettingSummary(value: String, tag: String, maxLines: Int = 3) {
    // A font name may come from a file. The title always keeps its own line for a long value.
    Text(value, Modifier.testTag(tag), style = VeloTheme.type.value,
        color = VeloTheme.surface.secondary, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}
