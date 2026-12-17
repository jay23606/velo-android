package io.github.yhzion.velo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.github.yhzion.velo.Settings
import io.github.yhzion.velo.ui.icon.ShellIconTheme
import io.github.yhzion.velo.ui.icon.TabIconColorMode
import io.github.yhzion.velo.ui.theme.NavigationRow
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

/**
 * The core setting that carries how long a close is held for Undo Close (#793): the seconds of
 * [UndoCloseLasts], 0 for Off.
 */
internal const val UNDO_CLOSE_SETTING = "undoCloseSecs"

@Composable
internal fun InterfaceSettings(host: SettingsHost, session: SettingsSession) {
    val s = host.settings
    Column(Modifier.fillMaxWidth().testTag("workspace-content").padding(bottom = VeloTheme.space.s24)) {
        GroupHeader("Appearance", Modifier.testTag("appearance-interface-header"), first = true)
        GroupCard(Modifier.testTag("appearance-interface-group")) { InterfaceSize(s) }
        GroupHeader("Toolbar", Modifier.testTag("workspace-layout-header"))
        GroupCard(Modifier.testTag("workspace-layout-group")) {
            RailPositionSetting(s, host.railRules, host.shakeSensor)
            GroupDivider()
            NavigationRow(SettingsLevel.CustomizeTabs.title, { session.openLevel(SettingsLevel.CustomizeTabs) },
                tag = "workspace-customize-tabs")
        }
        GroupHeader("Panes", Modifier.testTag("workspace-panes-header"))
        GroupCard(Modifier.testTag("workspace-panes-group")) {
            PaneAppearance(host, session)
            GroupDivider()
            NavigationRow(SettingsLevel.CustomizePanes.title, { session.openLevel(SettingsLevel.CustomizePanes) },
                tag = "workspace-customize-panes")
        }
        GroupHeader("Undo Close", Modifier.testTag("workspace-undo-header"))
        GroupCard(Modifier.testTag("workspace-undo-group")) {
            SettingMenuRow("Undo Close lasts", "workspace-undo-close", UndoCloseLasts.entries, s.undoCloseLasts, { it.label },
                optionTag = { "workspace-undo-close-${it.saved}-option" }) { lasts ->
                s.saveUndoCloseLasts(lasts)
                // Every remote's core hears it: the next close anywhere is held for that time.
                host.pushSetting(UNDO_CLOSE_SETTING, lasts.secs)
            }
        }
    }
}

@Composable
internal fun CustomizeTabs(s: Settings) {
    Column(Modifier.fillMaxWidth().testTag("customize-tabs-content").padding(bottom = VeloTheme.space.s24)) {
        GroupHeader("Tab icons", Modifier.testTag("appearance-icons-header"), first = true)
        GroupCard(Modifier.testTag("appearance-icons-group")) {
            SettingMenuRow("Show colored icons", "appearance-icon-color", TabIconColorMode.entries, s.tabIconColorMode,
                { it.label }, optionTag = { "appearance-icon-color-${it.saved}" }, onPick = s::saveTabIconColorMode)
            GroupDivider()
            SettingMenuRow("Shell icon color", "appearance-shell-theme", ShellIconTheme.entries, s.shellIconTheme,
                { it.label }, optionTag = { "appearance-shell-theme-${it.saved}" }, onPick = s::saveShellIconTheme)
        }
        GroupHeader("Tab behavior", Modifier.testTag("workspace-tabs-header"))
        GroupCard { OverviewLayoutSetting(s) }
        GroupHeader("Closing tabs", Modifier.testTag("workspace-closing-header"))
        GroupCard {
            WorkspaceChoice("Session on last tab closed", LastTabCaption, tag = "workspace-last-tab") {
                VeloSegmented(LastTabClose.entries, s.lastTabClose, { it.label }, Modifier.testTag("workspace-last-tab-options"),
                    optionTag = { "workspace-last-tab-${it.saved}-option" }, onPick = s::saveLastTabClose)
            }
        }
    }
}

@Composable
internal fun CustomizePanes(host: SettingsHost) {
    val s = host.settings
    Column(Modifier.fillMaxWidth().testTag("customize-panes-content").padding(bottom = VeloTheme.space.s24)) {
        GroupHeader("Splits & focus", Modifier.testTag("workspace-splits-header"), first = true)
        GroupCard {
            SwitchRow("Balance splits after opening or closing", s.autoBalanceSplits, { on ->
                s.saveAutoBalanceSplits(on)
                // Every remote's core hears it: the core balances after this phone's own split or close.
                host.pushSetting("autoBalanceSplits", on)
            }, subtitle = BalanceCaption, tag = "workspace-auto-balance")
        }
        GroupHeader("Floating windows", Modifier.testTag("workspace-floating-header"))
        GroupCard { CapsuleCornerRow(shownCorner(s.capsuleCorner), s::saveCapsuleCorner) }
    }
}
