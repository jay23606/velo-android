package io.github.yhzion.velo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.github.yhzion.velo.ui.theme.GroupCard
import io.github.yhzion.velo.ui.theme.GroupDivider
import io.github.yhzion.velo.ui.theme.GroupHeader
import io.github.yhzion.velo.ui.theme.SettingMenuRow
import io.github.yhzion.velo.ui.theme.SettingRow
import io.github.yhzion.velo.ui.theme.SwitchRow
import io.github.yhzion.velo.ui.theme.VeloSegmented
import io.github.yhzion.velo.ui.theme.VeloTheme

internal const val OverviewCaption = "Arrange tab previews."
internal const val RailCaption = "Dynamic can switch sides."
internal const val SwitchCaption = "What moves the rail to the other side."
internal const val LastTabCaption = "Keep leaves it open. Close asks first."
internal const val BalanceCaption = "Only for changes on this phone."

/** Keep a workspace setting's explanation with its title in both layouts. */
@Composable
internal fun WorkspaceChoice(label: String, caption: String, tag: String, saidByControl: Boolean = false, control: @Composable () -> Unit) {
    SettingRow(label, tag = tag, saidByControl = saidByControl, caption = caption, control = control)
}

@Composable
internal fun WorkspaceSettings(host: SettingsHost) {
    val s = host.settings
    Column(Modifier.fillMaxWidth().testTag("workspace-content").padding(bottom = VeloTheme.space.s24)) {
        GroupHeader("Layout", Modifier.testTag("workspace-layout-header"), first = true)
        GroupCard {
            OverviewLayoutSetting(s)
            GroupDivider()
            RailPositionSetting(s, host.railRules, host.shakeSensor)
            GroupDivider()
            CapsuleCornerRow(shownCorner(s.capsuleCorner), s::saveCapsuleCorner)
        }
        GroupHeader("Tabs & splits", Modifier.testTag("workspace-tabs-header"))
        GroupCard {
            WorkspaceChoice("Session on last tab closed", LastTabCaption, tag = "workspace-last-tab") {
                VeloSegmented(LastTabClose.entries, s.lastTabClose, { it.label }, Modifier.testTag("workspace-last-tab-options"),
                    optionTag = { "workspace-last-tab-${it.saved}-option" }, onPick = s::saveLastTabClose)
            }
            GroupDivider()
            SettingMenuRow("Undo Close lasts", "workspace-undo-close", UndoCloseLasts.entries, s.undoCloseLasts, { it.label },
                optionTag = { "workspace-undo-close-${it.saved}-option" }) { lasts ->
                s.saveUndoCloseLasts(lasts)
                // Every remote's core hears it: the next close anywhere is held for that time.
                host.pushSetting(UNDO_CLOSE_SETTING, lasts.secs)
            }
            GroupDivider()
            SwitchRow("Balance splits after opening or closing", s.autoBalanceSplits, { on ->
                s.saveAutoBalanceSplits(on)
                // Every remote's core hears it: the core balances after this phone's own split or close.
                host.pushSetting("autoBalanceSplits", on)
            }, subtitle = BalanceCaption, tag = "workspace-auto-balance")
        }
        GroupHeader("Phone", Modifier.testTag("workspace-device-header"))
        GroupCard(Modifier.testTag("workspace-device-group")) {
            SwitchRow("Keep screen on while using Velo", s.keepScreenOn, s::saveKeepScreenOn, tag = "workspace-keep-screen-on")
        }
    }
}
