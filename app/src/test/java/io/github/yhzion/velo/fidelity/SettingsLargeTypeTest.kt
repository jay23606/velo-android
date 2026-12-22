package io.github.yhzion.velo.fidelity

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import io.github.yhzion.velo.ui.bounds
import io.github.yhzion.velo.ui.drawn
import io.github.yhzion.velo.ui.textLayout
import io.github.yhzion.velo.ui.theme.UiSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A phone at Large and 200% text. Check the laid-out lines, since semantics keep even the ellipsized text. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h894dp-420dpi", shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class SettingsLargeTypeTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private fun show(page: String) {
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, 2f),
                LocalSettingsSceneSize provides UiSize.Large,
            ) { SettingsScenes.getValue("settings-$page")() }
        }
    }

    private fun assertComplete(tag: String) {
        val text = compose.textLayout(tag)
        val last = text.lineCount - 1
        assertFalse(tag, text.isLineEllipsized(last))
        assertEquals(tag, text.layoutInput.text.length, text.getLineEnd(last))
    }

    @Test fun bothAddressExamplesHaveRoomForTheirLastLine() {
        show("add-remote")
        for (tag in listOf("add-remote-example-https", "add-remote-example-ssh")) {
            val text = compose.textLayout(tag)
            assertFalse(tag, text.didOverflowHeight)
            assertComplete(tag)
        }
    }

    @Test fun theChosenTypefaceShowsTheWholeSample() {
        show("font")
        assertComplete("font-sample-text")
    }

    @Test fun theTerminalPreviewKeepsTwoCompleteLinesAtTheChosenSize() {
        show("terminal")
        val text = compose.textLayout("appearance-font-lines")
        assertEquals(2, text.lineCount)
        for (line in 0 until text.lineCount) assertTrue(text.getLineRight(line) <= text.size.width)
        assertComplete("appearance-font-value")
        assertComplete("appearance-cursor-value")
    }

    @Config(qualifiers = "w600dp-h894dp-420dpi")
    @Test fun largeTextUsesOneColumnBeforeTheCategoriesSqueezeTheEditors() {
        show("home")
        fun page(title: String) {
            compose.drawn("settings-nav-column").assertDoesNotExist()
            compose.drawn("settings-page-title").assertTextEquals(title)
            assertComplete("settings-page-title")
        }
        fun open(tag: String) = compose.drawn(tag).performScrollTo().performClick()
        page("Settings")
        for (category in listOf("workspace", "terminal", "remotes", "about")) {
            assertComplete("settings-nav-$category-label")
            assertComplete("settings-nav-$category-summary")
        }
        open("settings-nav-workspace")
        page("Interface")
        assertComplete("workspace-customize-tabs-label")
        assertComplete("workspace-customize-panes-label")
        open("workspace-customize-tabs-row")
        page("Customize tabs")
        assertComplete("workspace-last-tab-label")
        assertComplete("workspace-last-tab-caption")
        compose.drawn("settings-back").performClick()
        open("workspace-customize-panes-row")
        page("Customize panes")
        assertComplete("workspace-auto-balance-label")
        assertComplete("workspace-auto-balance-caption")
        repeat(2) { compose.drawn("settings-back").performClick() }
        open("settings-nav-terminal")
        page("Terminal")
        assertComplete("appearance-text-contrast-label")
        assertComplete("appearance-terminal-palette-label")
    }

    @Test fun deviceStatusMovesBelowTheTitleAndFullAddressesWrap() {
        show("tailscale")
        assertEquals(1, compose.textLayout("tailscale-title").lineCount)
        assertTrue(compose.bounds("tailscale-state-chip").top >= compose.bounds("tailscale-subtitle").bottom)
        assertComplete("tailscale-address-ipv6-value")
    }

    @Test fun savedHostsKeepTheAddressBesideTheMenu() {
        show("remotes")
        assertComplete("saved-remote-address-studio-mac")
        assertComplete("saved-remote-address-build-server")
        assertComplete("remotes-program-copy-caption")
        assertComplete("remotes-program-sound-caption")
        assertComplete("remotes-program-microphone-caption")
        assertComplete("remotes-program-copy-note")
    }

    @Test fun importedKeyNamesStayReadableAboveTheirActions() {
        show("ssh")
        assertComplete("ssh-imported-key-name-2")
    }

    @Test fun theLicenseBadgeKeepsBothLicenseNames() {
        show("licenses")
        assertComplete("license-badge-simdutf")
        assertComplete("license-name-uucode")
    }

    @Test fun theCheckButtonLeavesRoomForTheWholeTimestamp() {
        show("updates")
        // These two nodes are below the release notes, outside the viewport.
        val status = compose.drawn("updates-check-status").getUnclippedBoundsInRoot()
        val stamp = compose.drawn("updates-last-checked").getUnclippedBoundsInRoot()
        assertTrue(stamp.right - stamp.left > (status.right - status.left) / 2)
        assertComplete("updates-last-checked")
    }
}
