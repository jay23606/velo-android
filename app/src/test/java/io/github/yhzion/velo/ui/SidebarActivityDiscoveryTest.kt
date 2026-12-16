package io.github.yhzion.velo.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import io.github.yhzion.velo.DiscoveredServer
import io.github.yhzion.velo.TailnetState
import io.github.yhzion.velo.core.Remote
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.TabInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.theme.VeloTheme
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h894dp-420dpi")
class SidebarActivityDiscoveryTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    @Test fun activityHidesDiscoveryUntilTheEyeIsTurnedOff() {
        val tab = TabInfo("tab", "Build", program = "make", activity = "done", block = "pane", active = true)
        val state = UiState(status = "connected", session = "session", window = tab.id,
            sessions = listOf(SessionInfo("session", "Work", listOf(tab))))
        val host = SidebarHost(Remote("saved", "saved", "https://saved.example.ts.net"), state,
            ActivityReadState(), active = true, removed = false)
        val actions = SidebarActions(
            toggleSidebar = {}, openSettings = {}, openPalette = {}, openDevice = {},
            selectRemote = {}, newSession = {}, renameRemote = {}, removeRemote = {}, remoteDetails = {}, addRemote = {},
            found = listOf(DiscoveredServer("studio", "https://studio.example.ts.net")), addFound = {},
            selectSession = { _, _ -> }, newTab = { _, _ -> }, renameSession = { _, _ -> }, closeSession = { _, _ -> },
            selectTab = { _, _ -> }, renameTab = { _, _ -> }, moveTab = { _, _, _ -> }, closeTab = { _, _ -> },
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalRemoteTapRules provides FakeRemoteTapRules(tap = RemoteTap.Collapse),
                LocalRemoteIconRules provides FakeRemoteIconRules.Plain,
                LocalReorderRules provides FakeReorderRules(),
            ) {
                VeloTheme {
                    Sidebar(deviceRow(TailnetState.Running("velo-phone.example.ts.net", emptyList()), false, "velo-phone"),
                        listOf(host), Modifier.fillMaxSize(), actions)
                }
            }
        }

        val eye = compose.onNodeWithTag("activity-toggle")
        val heading = compose.onNodeWithTag("found-on-tailnet-header")
        val server = compose.onNodeWithTag("found-row-studio")
        heading.assertIsDisplayed()
        server.assertIsDisplayed()

        eye.performClick()
        compose.onNodeWithTag("activity-group-Done").assertIsDisplayed()
        compose.onNodeWithTag("add-remote-row").assertIsDisplayed()
        heading.assertDoesNotExist()
        server.assertDoesNotExist()

        eye.performClick()
        heading.assertIsDisplayed()
        server.assertIsDisplayed()
    }
}
