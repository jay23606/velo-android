package io.github.yhzion.velo.fidelity

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.yhzion.velo.ui.theme.MinTouch
import io.github.yhzion.velo.TailnetState
import io.github.yhzion.velo.ui.DeviceHeader
import io.github.yhzion.velo.ui.FakeRemoteIconRules
import io.github.yhzion.velo.ui.LocalRemoteIconRules
import io.github.yhzion.velo.ui.deviceRow
import io.github.yhzion.velo.ui.theme.VeloTheme
import io.github.yhzion.velo.ui.theme.UiSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pages keep the shared heading rhythm and the shared touch floor at every Size (#1154, #1155, #1156):
 * the first heading of a page is shorter than the ones after it, and every heading after the first is as tall
 * as on any other page; a row that is itself a control is at least [MinTouch] tall.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsTokenRhythmTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private var shown by mutableStateOf<Pair<String, UiSize>?>(null)

    /** Draws [scene] at [size], one composition for the whole test: a scene and its key change in place. */
    private fun show(scene: String, size: UiSize) {
        if (shown == null) compose.setContent {
            val (name, at) = shown ?: return@setContent
            key(name, at) { CompositionLocalProvider(LocalSettingsSceneSize provides at) { FidelityScenes.getValue(name)() } }
        }
        shown = scene to size
        compose.waitForIdle()
    }

    private fun box(tag: String): DpRect = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun height(tag: String) = box(tag).let { it.bottom - it.top }

    /** The heights of [headers] on [scene], next to Remote Hosts' first and later heading at the same Size. */
    private fun assertSharedRhythm(scene: String, headers: List<String>, size: UiSize) {
        show("settings-remotes", size)
        val first = height("remotes-this-device-header")
        val later = height("remotes-ssh-header")
        assertTrue("$size: a later heading has more room above it", later > first)
        show(scene, size)
        assertEquals("$scene $size ${headers[0]}", first.value, height(headers[0]).value, 0.5f)
        for (tag in headers.drop(1)) assertEquals("$scene $size $tag", later.value, height(tag).value, 0.5f)
    }

    @Config(qualifiers = "w393dp-h852dp-420dpi")
    @Test fun interfaceHeadingsUseTheSharedRhythm() {
        for (size in listOf(UiSize.Small, UiSize.Medium, UiSize.Large)) assertSharedRhythm(
            "settings-interface",
            listOf("appearance-interface-header", "workspace-layout-header", "workspace-panes-header", "workspace-undo-header"), size,
        )
    }

    @Config(qualifiers = "w393dp-h852dp-420dpi")
    @Test fun onlyTheFirstLicenseGroupHasTheFirstHeadingsRoom() {
        for (size in listOf(UiSize.Small, UiSize.Medium)) assertSharedRhythm(
            "settings-licenses",
            listOf("license-group-velo-header", "license-group-terminal-core-header", "license-group-networking-header"), size,
        )
    }

    @Config(qualifiers = "w900dp-h760dp-420dpi")
    @Test fun theTailscaleSwitchesAreFullTouchTargetsInTheSheet() {
        for (size in listOf(UiSize.Small, UiSize.Medium)) {
            show("settings-tailscale", size)
            for (tag in listOf("tailscale-node-row", "tailscale-send-logs-row")) {
                assertTrue("$size $tag is ${height(tag)}", height(tag) >= MinTouch - 0.5.dp)
            }
        }
    }

    @Config(qualifiers = "w393dp-h852dp-420dpi")
    @Test fun theConnectionStepIsCenteredInItsRow() {
        show("settings-tailscale", UiSize.Medium)
        val row = box("tailscale-connection-step")
        val text = box("tailscale-connection-step-text")
        assertEquals("space above and below the step", (text.top - row.top).value, (row.bottom - text.bottom).value, 1f)
    }

    @Config(qualifiers = "w393dp-h852dp-420dpi")
    @Test fun thisDeviceIsAFullTouchTargetAtSmall() {
        compose.setContent {
            CompositionLocalProvider(LocalRemoteIconRules provides FakeRemoteIconRules.Plain) {
                VeloTheme(UiSize.Small) { DeviceHeader(deviceRow(TailnetState.Running("velo", listOf("192.0.2.40")), paused = false, nodeName = "velo"), onClick = {}) }
            }
        }
        assertTrue("This Device is ${height("this-device-row")}", height("this-device-row") >= MinTouch - 0.5.dp)
    }
}
