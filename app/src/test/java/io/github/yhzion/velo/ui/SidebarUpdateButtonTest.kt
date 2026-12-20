package io.github.yhzion.velo.ui

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.theme.Status
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloTheme
import io.github.yhzion.velo.ui.theme.veloSizes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h894dp-420dpi")
class SidebarUpdateButtonTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private var version by mutableStateOf<String?>(null)
    private var unseen by mutableStateOf(false)
    private var opened = 0
    private var openedSettings = 0

    private fun show(width: Dp = 393.dp, size: UiSize = UiSize.Medium, docked: Boolean? = null) {
        compose.setContent {
            CompositionLocalProvider(
                LocalRemoteIconRules provides FakeRemoteIconRules.Plain,
                LocalReorderRules provides FakeReorderRules(),
            ) {
                VeloTheme(size) {
                    Sidebar(DeviceRow("velo-phone", "Running", "Running", TailnetChip("Connected", Status.Ok)), emptyList(),
                        Modifier.width(width).fillMaxHeight(), actions, settingsBadge = unseen, updateAvailable = version, docked = docked)
                }
            }
        }
    }

    @Test fun noButtonWhileTheInstalledBuildIsTheNewest() {
        show()
        compose.onNodeWithTag("update-button").assertDoesNotExist()
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).getBoundsInRoot()
    private fun width(tag: String) = bounds(tag).let { it.right - it.left }
    private fun height(tag: String) = bounds(tag).let { it.bottom - it.top }

    private val existing = listOf("sidebar-toggle", "activity-toggle", "command-palette-button", "settings-gear")

    private fun assertUpdateBeforeEye() {
        compose.onNode(hasTestTag("update-button") and hasAnyAncestor(hasTestTag("sidebar-actions"))).assertExists()
        val update = bounds("update-button")
        val eye = bounds("activity-toggle")
        assertEquals(eye.left, update.right)
        assertEquals(eye.top, update.top)
        assertEquals(eye.bottom, update.bottom)
    }

    @Test fun anAvailableUpdateAddsTheFirstCellWithoutMovingTheOtherButtons() {
        show()
        val before = bounds("sidebar-actions")
        val controls = existing.associateWith(::bounds)
        compose.runOnIdle { version = "2.39.1" }
        compose.onNodeWithTag("update-button")
            .assertContentDescriptionEquals("Update Velo")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Version 2.39.1 available"))
        assertUpdateBeforeEye()
        val after = bounds("sidebar-actions")
        val button = bounds("update-button")
        assertEquals(48f, width("update-button").value, 0.5f)
        assertEquals(width("update-button").value, (before.left - after.left).value, 0.5f)
        assertEquals(before.right, after.right)
        assertTrue(button.left > bounds("sidebar-toggle").right)
        assertEquals(controls, existing.associateWith(::bounds))
    }

    @Test fun updateActivityAndSettingsRemainSeparateTouchActions() {
        version = "2.39.1"
        show()
        compose.onNodeWithTag("update-button").performTouchInput { click() }
        assertEquals(1, opened)
        assertEquals(0, openedSettings)
        compose.onNodeWithTag("activity-toggle").performTouchInput { click() }.assertIsSelected()
        compose.onNodeWithTag("settings-gear").performTouchInput { click() }
        assertEquals(1, openedSettings)
        assertEquals(1, opened)
    }

    @Test fun clearingTheUnseenBadgeDoesNotRemoveTheAvailableUpdate() {
        version = "2.39.1"
        unseen = true
        show()
        val dot = compose.onNodeWithTag("update-dot", useUnmergedTree = true)
        dot.assertExists()
        compose.runOnIdle { unseen = false }
        dot.assertDoesNotExist()
        assertUpdateBeforeEye()
    }

    @Test fun installingTheReleaseRemovesOnlyItsCell() {
        version = "2.39.1"
        show()
        assertUpdateBeforeEye()
        val before = bounds("sidebar-actions")
        val buttonWidth = width("update-button").value
        val controls = existing.associateWith(::bounds)
        compose.runOnIdle { version = null }
        compose.onNodeWithTag("update-button").assertDoesNotExist()
        val after = bounds("sidebar-actions")
        assertEquals(buttonWidth, (after.left - before.left).value, 0.5f)
        assertEquals(before.right, after.right)
        assertEquals(controls, existing.associateWith(::bounds))
    }

    @Test fun theSmallDockWrapsTheCapsuleWithoutShrinkingTheButtons() {
        show(veloSizes(UiSize.Small).sidebar, UiSize.Small, docked = true)
        val pin = bounds("sidebar-dock")
        assertEquals(pin.top, bounds("activity-toggle").top)
        compose.runOnIdle { version = "2.39.1" }
        assertUpdateBeforeEye()
        val capsule = bounds("sidebar-actions")
        val toolbar = bounds("sidebar-toolbar")
        assertTrue(capsule.top > pin.bottom)
        assertTrue(capsule.bottom <= toolbar.bottom && capsule.right <= toolbar.right)
        assertEquals(pin, bounds("sidebar-dock"))
        for (tag in existing + listOf("sidebar-dock", "update-button")) {
            assertEquals("$tag width", 48f, width(tag).value, 0.5f)
            assertEquals("$tag height", 48f, height(tag).value, 0.5f)
        }
    }

    @Test fun settingsRemainsReachableWhenTheCapsuleDoesNotFitAcrossTheSidebar() {
        version = "2.39.1"
        show(width = 200.dp)
        assertEquals(48f, width("update-button").value, 0.5f)
        val settings = compose.onNodeWithTag("settings-gear")
        settings.performScrollTo()
        assertEquals(48f, width("settings-gear").value, 0.5f)
        settings.performTouchInput { click() }
        assertEquals(1, openedSettings)
    }

    private val actions = SidebarActions(
        toggleSidebar = {}, openSettings = { openedSettings += 1 }, openUpdates = { opened += 1 }, openPalette = {}, openDevice = {},
        selectRemote = {}, newSession = {}, renameRemote = {}, removeRemote = {}, remoteDetails = {}, addRemote = {},
        found = emptyList(), addFound = {},
        selectSession = { _, _ -> }, newTab = { _, _ -> }, renameSession = { _, _ -> }, closeSession = { _, _ -> },
        selectTab = { _, _ -> }, renameTab = { _, _ -> }, moveTab = { _, _, _ -> }, closeTab = { _, _ -> },
    )
}
