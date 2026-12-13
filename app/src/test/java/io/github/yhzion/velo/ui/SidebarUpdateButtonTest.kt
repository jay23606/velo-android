package io.github.yhzion.velo.ui

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.theme.Status
import io.github.yhzion.velo.ui.theme.VeloTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config


/**
 * The toolbar's update button ([Sidebar.updateAvailable]): it holds the room the weight spacer
 * keeps for it, so no existing control moves for it, opens the Updates page, and goes once the
 * release is installed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SidebarUpdateButtonTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private var version by mutableStateOf<String?>(null)
    private var opened = 0

    private fun show() {
        compose.setContent {
            CompositionLocalProvider(
                LocalRemoteIconRules provides FakeRemoteIconRules.Plain,
                LocalReorderRules provides FakeReorderRules(),
            ) {
                VeloTheme {
                    Sidebar(DeviceRow("velo-phone", "Running", "Running", TailnetChip("Connected", Status.Ok)), emptyList(),
                        Modifier.fillMaxSize(), actions, updateAvailable = version)
                }
            }
        }
    }

    @Config(qualifiers = "w393dp-h894dp-420dpi")
    @Test fun noButtonWhileTheInstalledBuildIsTheNewest() {
        show()
        compose.onNodeWithTag("update-button").assertDoesNotExist()
    }

    @Config(qualifiers = "w393dp-h894dp-420dpi")
    @Test fun anAvailableUpdateHoldsTheButtonBeforeTheCapsuleWithoutMovingIt() {
        show()
        val capsule = compose.onNodeWithTag("sidebar-actions").getBoundsInRoot()
        val toggle = compose.onNodeWithTag("sidebar-toggle").getBoundsInRoot()
        version = "2.39.1"
        compose.waitForIdle()
        compose.onNodeWithTag("update-button")
            .assertExists()
            .assertContentDescriptionEquals("Update Velo")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Version 2.39.1 available"))
        val button = compose.onNodeWithTag("update-button").getBoundsInRoot()
        assertEquals(capsule, compose.onNodeWithTag("sidebar-actions").getBoundsInRoot())
        // Left of the capsule, in the toolbar's row, clear of the toggle.
        assertTrue(button.right <= capsule.left)
        assertTrue(button.right > capsule.left - 16.dp)
        // The 48 control rides the 52-high capsule's centre, as the toolbar Row centres its children.
        assertEquals(((capsule.top + capsule.bottom) / 2).value, ((button.top + button.bottom) / 2).value, 0.5f)
        assertTrue(button.left > toggle.right)
    }

    @Config(qualifiers = "w393dp-h894dp-420dpi")
    @Test fun aTapOpensTheUpdatesPage() {
        version = "2.39.1"
        show()
        compose.onNodeWithTag("update-button").performClick()
        assertEquals(1, opened)
    }

    @Config(qualifiers = "w393dp-h894dp-420dpi")
    @Test fun theButtonGoesOnceTheReleaseIsInstalled() {
        version = "2.39.1"
        show()
        compose.onNodeWithTag("update-button").assertExists()
        val withButton = compose.onNodeWithTag("sidebar-actions").getBoundsInRoot()
        version = null
        compose.waitForIdle()
        compose.onNodeWithTag("update-button").assertDoesNotExist()
        // And the capsule is where it was while the button was there.
        assertEquals(withButton, compose.onNodeWithTag("sidebar-actions").getBoundsInRoot())
    }

    private val actions = SidebarActions(
        toggleSidebar = {}, openSettings = {}, openUpdates = { opened += 1 }, openPalette = {}, openDevice = {},
        selectRemote = {}, newSession = {}, renameRemote = {}, removeRemote = {}, remoteDetails = {}, addRemote = {},
        found = emptyList(), addFound = {},
        selectSession = { _, _ -> }, newTab = { _, _ -> }, renameSession = { _, _ -> }, closeSession = { _, _ -> },
        selectTab = { _, _ -> }, renameTab = { _, _ -> }, moveTab = { _, _, _ -> }, closeTab = { _, _ -> },
    )
}
