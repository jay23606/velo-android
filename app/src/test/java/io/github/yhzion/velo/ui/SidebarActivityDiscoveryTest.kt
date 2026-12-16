package io.github.yhzion.velo.ui

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.DiscoveredServer
import io.github.yhzion.velo.TailnetState
import io.github.yhzion.velo.core.Remote
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.TabInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.Speech
import io.github.yhzion.velo.notYetRows
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    private val studio = DiscoveredServer("studio", "https://studio.example.ts.net")
    private val lab = DiscoveredServer("lab", "https://lab.example.ts.net")
    private var discovered by mutableStateOf(listOf(studio, lab))
    private var saved by mutableStateOf<List<Remote>>(emptyList())
    private var sidebarOpen by mutableStateOf(true)
    private lateinit var view: View
    private lateinit var inputMode: InputModeManager

    private val heading get() = compose.onNodeWithTag("found-on-tailnet-header")
    private val studioRow get() = compose.onNodeWithTag("found-row-studio")
    private val labRow get() = compose.onNodeWithTag("found-row-lab")
    private val addRemote get() = compose.onNodeWithTag("add-remote-row")

    private fun show(width: Dp = 393.dp, fontScale: Float = 1f) {
        val tab = TabInfo("tab", "Build", program = "make", activity = "done", block = "pane", active = true)
        val state = UiState(status = "connected", session = "session", window = tab.id,
            sessions = listOf(SessionInfo("session", "Work", listOf(tab))))
        val host = SidebarHost(Remote("saved", "saved", "https://saved.example.ts.net"), state,
            ActivityReadState(), active = true, removed = false)
        compose.setContent {
            val density = LocalDensity.current
            view = LocalView.current
            inputMode = LocalInputModeManager.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
                LocalRemoteTapRules provides FakeRemoteTapRules(tap = RemoteTap.Collapse),
                LocalRemoteIconRules provides FakeRemoteIconRules.Plain,
                LocalReorderRules provides FakeReorderRules(),
            ) {
                VeloTheme(UiSize.Medium) {
                    Box(Modifier.width(width).fillMaxHeight()) {
                        if (sidebarOpen) Sidebar(
                            deviceRow(TailnetState.Running("velo-phone.example.ts.net", emptyList()), false, "velo-phone"),
                            listOf(host), Modifier.fillMaxSize(), SidebarActions(
                                toggleSidebar = { sidebarOpen = false }, openSettings = {}, openPalette = {}, openDevice = {},
                                selectRemote = {}, newSession = {}, renameRemote = {}, removeRemote = {}, remoteDetails = {}, addRemote = {},
                                found = notYetRows(discovered, saved), addFound = { saved = saved + Remote(it.url, it.name, it.url) },
                                selectSession = { _, _ -> }, newTab = { _, _ -> }, renameSession = { _, _ -> }, closeSession = { _, _ -> },
                                selectTab = { _, _ -> }, renameTab = { _, _ -> }, moveTab = { _, _, _ -> }, closeTab = { _, _ -> },
                            ),
                        )
                    }
                }
            }
        }
    }

    @Test fun activityHidesDiscoveryAndAddRemoteUntilTheEyeIsTurnedOff() {
        show()
        val eye = compose.onNodeWithTag("activity-toggle")
        heading.performClick()
        studioRow.assertIsDisplayed()
        addRemote.assertIsDisplayed()

        eye.performClick()
        compose.onNodeWithTag("activity-group-Done").assertIsDisplayed()
        addRemote.assertDoesNotExist()
        heading.assertDoesNotExist()
        studioRow.assertDoesNotExist()

        eye.performClick()
        heading.assertIsDisplayed()
        studioRow.assertIsDisplayed()
        addRemote.assertIsDisplayed()
    }

    @Test fun startsCollapsedAndDoesNotSaveTheExpandedChoiceWhenTheSidebarCloses() {
        show()
        heading.assertIsDisplayed()
        studioRow.assertDoesNotExist()
        labRow.assertDoesNotExist()

        heading.performClick()
        studioRow.assertIsDisplayed()
        labRow.assertIsDisplayed()
        heading.performClick()
        studioRow.assertDoesNotExist()
        labRow.assertDoesNotExist()

        heading.performClick()
        studioRow.assertIsDisplayed()
        compose.onNodeWithTag("sidebar-toggle").performClick()
        heading.assertDoesNotExist()
        compose.runOnIdle { sidebarOpen = true }
        heading.assertIsDisplayed()
        studioRow.assertDoesNotExist()
        labRow.assertDoesNotExist()
    }

    @Test fun savingTheLastDiscoveryRemovesTheHeadingAndLeavesNoGap() {
        show()
        heading.performClick()
        studioRow.performClick()
        studioRow.assertDoesNotExist()
        labRow.assertIsDisplayed()
        compose.onNodeWithText("1", useUnmergedTree = true).assertIsDisplayed()
        assertSpoken("Found on tailnet, 1 server", "Expanded")
        labRow.performClick()
        heading.assertDoesNotExist()
        labRow.assertDoesNotExist()
        addRemote.assertIsDisplayed()
        assertEquals(compose.onNodeWithTag("tab-row-tab").getBoundsInRoot().bottom, addRemote.getBoundsInRoot().top)

        compose.runOnIdle { discovered = listOf(DiscoveredServer("new", "https://new.example.ts.net")) }
        assertSpoken("Found on tailnet, 1 server", "Expanded")
        compose.onNodeWithTag("found-row-new").assertIsDisplayed()
    }

    @Test fun oneKeyboardAndSpeechControlKeepsTheCountAndHeadingUncutAtLargeText() {
        discovered = List(128) { DiscoveredServer("host-$it", "https://host-$it.example.ts.net") }
        show(width = 240.dp, fontScale = 2f)
        val bounds = heading.getBoundsInRoot()
        assertTrue(bounds.bottom - bounds.top >= 48.dp)
        heading.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        assertSpoken("Found on tailnet, 128 servers", "Collapsed")
        for (text in listOf("FOUND ON TAILNET", "128")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertFalse("$text is cut vertically", layout.didOverflowHeight)
            assertEquals(text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
            for (line in 0 until layout.lineCount) {
                assertFalse("$text is ellipsized", layout.isLineEllipsized(line))
                assertTrue("$text fits horizontally", layout.getLineRight(line) <= layout.size.width + 1f)
            }
        }
        compose.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        heading.performSemanticsAction(SemanticsActions.RequestFocus)
        heading.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        assertSpoken("Found on tailnet, 128 servers", "Expanded")
        compose.onNodeWithTag("found-row-host-0").assertIsDisplayed()
    }

    private fun assertSpoken(name: String, state: String) {
        val id = heading.fetchSemanticsNode().id
        val words = compose.runOnIdle { Speech.focusableNodes(view, id).single().second }
        assertEquals(listOf(name, state).sorted(), words.sorted())
    }
}
