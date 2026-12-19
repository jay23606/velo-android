package io.github.yhzion.velo.fidelity

import io.github.yhzion.velo.ui.FakeTypingFeelRules
import io.github.yhzion.velo.ui.LocalTypingFeelRules
import io.github.yhzion.velo.ui.LocalKeyLayoutRules
import io.github.yhzion.velo.ui.FakeKeyLayoutRules
import androidx.compose.runtime.CompositionLocalProvider
import io.github.yhzion.velo.ui.BoardKeyRules
import io.github.yhzion.velo.ui.LocalKeyLayoutRules
import io.github.yhzion.velo.ui.FakeFloatMoveRules
import io.github.yhzion.velo.ui.FakeFloatResizeRules
import io.github.yhzion.velo.ui.FakeReorderRules
import io.github.yhzion.velo.ui.LocalFloatMoveRules
import io.github.yhzion.velo.ui.LocalFloatResizeRules
import io.github.yhzion.velo.ui.LocalReorderRules
import android.view.View
import androidx.compose.foundation.background
import io.github.yhzion.velo.ui.theme.VeloSegmented
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import io.github.yhzion.velo.core.LayoutNode
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.core.WindowInfo
import io.github.yhzion.velo.ui.AttachControl
import io.github.yhzion.velo.ui.ComposerDialog
import io.github.yhzion.velo.ui.ComposerTarget
import io.github.yhzion.velo.ui.DetailLine
import io.github.yhzion.velo.ui.DetailRow
import io.github.yhzion.velo.ui.NEEDS_ANSWER_NOTE
import io.github.yhzion.velo.ui.NoMotionSensorNote
import io.github.yhzion.velo.ui.PASSWORD_SAVED
import io.github.yhzion.velo.ui.SshDetail
import io.github.yhzion.velo.ui.SshDetailRow
import io.github.yhzion.velo.ui.ComposerAttachment
import io.github.yhzion.velo.ui.ComposerDraft
import io.github.yhzion.velo.ui.FakeRemoteIconRules
import io.github.yhzion.velo.ui.LocalRemoteIconRules
import io.github.yhzion.velo.ui.SettingsCategory
import io.github.yhzion.velo.ui.SettingsLevel
import io.github.yhzion.velo.ui.SettingsPanel
import io.github.yhzion.velo.ui.SettingsRoute
import io.github.yhzion.velo.ui.TapKey
import io.github.yhzion.velo.ui.theme.OverlayLayer
import io.github.yhzion.velo.ui.theme.OverlayLayerBox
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
import org.robolectric.annotation.GraphicsMode

/**
 * Controls whose description sits over visible words say the description alone to a screen
 * reader: the menu buttons (#148), and the alert rows, the key bar's keys, Compose's attachment
 * and the SSH key actions (#149), SSH details' Forget, the sidebar's tab rows (#150), and Compose's
 * draft (#174), the slider rows (#200) and the remote rows' connection (#201). The radio buttons of a segmented
 * control carry their names themselves (#203). Each reads the AccessibilityNodeInfo tree a service gets ([Speech]).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h894dp-420dpi",
    shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class ReadOnceTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)
    private lateinit var view: View

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        view = LocalView.current
        CompositionLocalProvider(
            LocalTypingFeelRules provides FakeTypingFeelRules(), LocalKeyLayoutRules provides BoardKeyRules, LocalRemoteIconRules provides FakeRemoteIconRules.Plain,
            LocalReorderRules provides FakeReorderRules(),
            LocalFloatMoveRules provides FakeFloatMoveRules(),
            LocalFloatResizeRules provides FakeFloatResizeRules(),
            LocalKeyLayoutRules provides FakeKeyLayoutRules(),
        ) {
            content()
        }
    }

    private fun showKeyBar() = show {
        val context = LocalContext.current
        val host = remember {
            FakeSettingsHost(context).apply {
                settings.saveKeyBar(listOf("/", "Ctrl", "Esc", "Tab", "Left", "Down", "Up", "Right", "Enter", "Shift", "Space", "Backspace"))
            }
        }
        VeloTheme(UiSize.Medium) { SettingsPanel(host, onClose = {}, start = SettingsRoute(SettingsCategory.Keyboard, SettingsLevel.KeyBar)) }
    }

    private fun scene(name: String) = show { FidelityScenes.getValue(name)() }

    /** What the node tagged [tag] says, scrolled into view first. */
    private fun said(tag: String): List<String> {
        val node = compose.onNodeWithTag(tag).performScrollTo()
        compose.waitForIdle()
        val id = node.fetchSemanticsNode().id
        return compose.runOnIdle { Speech.saidAt(view, id) }
    }

    /** The node tagged [tag] still takes a tap and keeps its [role] (if it has one) after its words are hidden. */
    private fun assertStillActs(tag: String, role: Role?) {
        val node = compose.onNodeWithTag(tag).let { if (role == null) it else it.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, role)) }
        val info = compose.runOnIdle { Speech.node(view, node.fetchSemanticsNode().id) }
        assertTrue("$tag takes a tap", info.isClickable)
    }

    // #148: each kind of menu.

    @Test fun aTapGestureMenuSaysItsDescriptionOnce() {
        show {
            val context = LocalContext.current
            val host = remember {
                FakeSettingsHost(context).apply {
                    settings.saveTapGestures(true)
                    settings.saveDoubleTapKey(TapKey.Esc)
                    settings.saveTripleTapKey(TapKey.Enter)
                }
            }
            val layer = remember { OverlayLayer() }
            VeloTheme(UiSize.Medium) {
                OverlayLayerBox(layer, Modifier.fillMaxSize().background(Color.Black)) {
                    SettingsPanel(host, onClose = {}, start = SettingsRoute(SettingsCategory.Keyboard, SettingsLevel.TapGestures))
                }
            }
        }
        assertEquals(listOf("Double tap: Escape"), said("keyboard-double-tap-menu"))
        assertEquals(listOf("Triple tap: Enter"), said("keyboard-triple-tap-menu"))
        assertStillActs("keyboard-double-tap-menu", Role.DropdownList)
    }

    @Test fun eachOptionOfATapGestureMenuIsSaidOnce() {
        show {
            val context = LocalContext.current
            val host = remember {
                FakeSettingsHost(context).apply {
                    settings.saveTapGestures(true)
                    settings.saveDoubleTapKey(TapKey.Esc)
                }
            }
            val layer = remember { OverlayLayer() }
            VeloTheme(UiSize.Medium) {
                OverlayLayerBox(layer, Modifier.fillMaxSize().background(Color.Black)) {
                    SettingsPanel(host, onClose = {}, start = SettingsRoute(SettingsCategory.Keyboard, SettingsLevel.TapGestures))
                }
            }
        }
        compose.onNodeWithTag("keyboard-double-tap-menu").performScrollTo().performClick()
        compose.waitForIdle()
        val options = compose.runOnIdle { Speech.focusableNodes(view).map { it.second } }
        // The drawn "Esc" is said as Escape, and never beside it; each option says its state too (#167). The key bar
        // also says Escape and Tab, so no option may say its words twice.
        for (option in listOf(listOf("Selected", "Escape"), listOf("Not selected", "Tab"), listOf("Not selected", "None")))
            assertTrue("$option said once, among $options", option in options)
        assertFalse("No option says a thing twice, among $options", options.any(Speech::saysTwice))
    }

    @Test fun theMinimizedWindowsMenuSaysItsDescriptionOnce() {
        scene("settings-customize-panes")
        assertEquals(listOf("Minimized windows: Bottom left"), said("workspace-minimized-menu"))
        assertStillActs("workspace-minimized-menu", Role.DropdownList)
    }

    @Test fun anAlertsSoundMenuSaysItsDescriptionOnce() {
        scene("settings-alerts")
        assertEquals(listOf("Sound: Attention"), said("alert-needs-response-sound-menu"))
        assertEquals(listOf("Sound: Success"), said("alert-work-completed-sound-menu"))
    }

    // #151: every menu says "<label>: <value>", as the keyboard's and Minimized windows' do.

    @Test fun theUpdatesChannelMenuSaysItsDescriptionOnce() {
        scene("settings-updates")
        assertEquals(listOf("Channel: Stable"), said("updates-channel-menu"))
        assertStillActs("updates-channel-menu", Role.DropdownList)
    }

    // #197: a row whose menu button says "<label>: <value>" says its label once: the label beside the button is no stop.

    @Test fun theChannelRowSaysItsLabelOnce() {
        scene("settings-updates")
        assertMenuRowSaysItsLabelOnce("updates-channel", "Channel: Stable", "Stable")
    }

    @Test fun theBoldColourMenuSaysTheLabelAndChoiceOnce() {
        scene("settings-terminal")
        assertMenuRowSaysItsLabelOnce("appearance-bold-bright", "Bold text uses bright colors: Off", "Off")
    }

    @Test fun theUndoDurationMenuSaysTheLabelAndChoiceOnce() {
        scene("settings-interface")
        assertMenuRowSaysItsLabelOnce("workspace-undo-close", "Undo Close lasts: 1 minute", "1 minute")
    }

    @Test fun theTabIconMenusSayEachLabelAndChoiceOnce() {
        scene("settings-customize-tabs")
        assertEquals(listOf(listOf("Show colored icons: Always")), rowStops("appearance-icon-color"))
        assertEquals(listOf(listOf("Shell icon color: Default artwork")), rowStops("appearance-shell-theme"))
    }

    @Test fun theMinimizedWindowsRowSaysItsLabelOnce() {
        scene("settings-customize-panes")
        assertMenuRowSaysItsLabelOnce("workspace-minimized", "Minimized windows: Bottom left", "Bottom left")
    }

    // #298: the Switch action row in Dynamic, and its menu on a device without a motion sensor.

    @Test fun theSwitchActionMenuSaysItsDescriptionOnce() {
        scene("settings-rail-dynamic")
        assertEquals(listOf("Switch action: Double tap rail. What moves the rail to the other side."), said("workspace-rail-switch-action-menu"))
        assertStillActs("workspace-rail-switch-action-menu", Role.DropdownList)
    }

    @Test fun theSwitchActionRowSaysItsLabelOnce() {
        scene("settings-rail-dynamic")
        assertMenuRowSaysItsLabelOnce("workspace-rail-switch-action", "Switch action: Double tap rail. What moves the rail to the other side.", "Double tap rail")
    }

    @Test fun aDimmedShakeSaysItsNameAndItsNoteOnce() {
        // The board draws the menu open, without a sensor.
        scene("settings-rail-no-sensor")
        val words = said("select-menu-option-shake")
        assertEquals("Shake once, in $words", 1, words.count { it == "Shake" })
        assertEquals("The note once, in $words", 1, words.count { it == NoMotionSensorNote })
        assertFalse("Nothing said twice, in $words", Speech.saysTwice(words))
        val id = compose.onNodeWithTag("select-menu-option-shake").fetchSemanticsNode().id
        assertFalse("Shake cannot be picked", compose.runOnIdle { Speech.node(view, id).isEnabled })
        // The note is the option's: it is no stop of its own.
        val stops = compose.runOnIdle { Speech.focusableNodes(view).map { it.second } }
        assertTrue("The note is no stop of its own, among $stops", stops.none { it == listOf(NoMotionSensorNote) })
    }

    @Test fun theDoubleTapRowSaysItsLabelOnceAndItsMenuOpens() {
        showTapGestureRows()
        assertMenuRowSaysItsLabelOnce("keyboard-double-tap", "Double tap: Tab", "Tab")
    }

    @Test fun theTripleTapRowSaysItsLabelOnceAndItsMenuOpens() {
        showTapGestureRows()
        // Each row in a test of its own: the first menu opened would stay open over the other row.
        assertMenuRowSaysItsLabelOnce("keyboard-triple-tap", "Triple tap: Enter", "Enter")
    }

    /** Keyboard settings with tap gestures on: double tap sends Tab, triple tap Enter. */
    private fun showTapGestureRows() {
        show {
            val context = LocalContext.current
            val host = remember {
                FakeSettingsHost(context).apply {
                    settings.saveTapGestures(true)
                    settings.saveDoubleTapKey(TapKey.Tab)
                    settings.saveTripleTapKey(TapKey.Enter)
                }
            }
            val layer = remember { OverlayLayer() }
            VeloTheme(UiSize.Medium) {
                OverlayLayerBox(layer, Modifier.fillMaxSize().background(Color.Black)) {
                    SettingsPanel(host, onClose = {}, start = SettingsRoute(SettingsCategory.Keyboard, SettingsLevel.TapGestures))
                }
            }
        }
    }

    /** What each focus stop of the row tagged `<tag>-row` says, in order. */
    private fun rowStops(tag: String): List<List<String>> {
        val node = compose.onNodeWithTag("$tag-row").performScrollTo()
        compose.waitForIdle()
        val id = node.fetchSemanticsNode().id
        return compose.runOnIdle { Speech.focusableNodes(view, id).map { it.second } }
    }

    /**
     * The row tagged `<tag>-row` has one stop: its menu button says [said], with any caption after the value. The label is
     * heard once. The button is still a dropdown that a tap opens, on a menu where [value] is the selected choice.
     */
    private fun assertMenuRowSaysItsLabelOnce(tag: String, said: String, value: String) {
        assertEquals(listOf(listOf(said)), rowStops(tag))
        assertStillActs("$tag-menu", Role.DropdownList)
        compose.onNodeWithTag("$tag-menu").performClick()
        compose.waitForIdle()
        val stops = compose.runOnIdle { Speech.focusableNodes(view).map { it.second } }
        assertTrue("$value selected in the open menu, among $stops", listOf("Selected", value) in stops)
    }

    // #203: a radio button keeps its name while a header covers its words. TalkBack said "Selected, radio button, 1 of 2"
    // for a Pane style cell half under the page's header: Compose leaves out a node that a later one covers, and the
    // name was only in the cell's words. The button now carries its name, which Compose gives as a child as big as it.

    @Test fun aSegmentedRadioButtonHalfUnderAHeaderKeepsItsName() {
        var cover by mutableStateOf(0.dp)
        show {
            VeloTheme(UiSize.Medium) {
                Box(Modifier.fillMaxWidth()) {
                    VeloSegmented(listOf("Comfortable", "Compact"), "Comfortable", { it }, Modifier.testTag("styles"), optionTag = { "style-$it" }) {}
                    // The page's header, drawn over the top of the control as a scrolled page draws it.
                    Box(Modifier.fillMaxWidth().height(cover).background(Color.Black).semantics { heading() })
                }
            }
        }
        assertHalfCoveredRadioKeepsItsName("style-Comfortable", "Comfortable") { cover = it }
    }

    /**
     * Covers the words of the radio button whose part is tagged [tag] down to their bottom with a header ([setCover] sets
     * its height), leaving the button's lower part in sight. The button still says [name], once, with its state.
     */
    private fun assertHalfCoveredRadioKeepsItsName(tag: String, name: String, setCover: (androidx.compose.ui.unit.Dp) -> Unit) {
        compose.waitForIdle()
        var radio = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
        while (SemanticsProperties.Role !in radio.config) radio = checkNotNull(radio.parent) { "$tag has no radio button" }
        val words = compose.onNode(hasText(name), useUnmergedTree = true).fetchSemanticsNode()
        val density = compose.density
        val bottom = words.boundsInRoot.bottom
        assertTrue("the button reaches below its words", radio.boundsInRoot.bottom > bottom + 2)
        setCover(with(density) { (bottom + 1).toDp() })
        compose.waitForIdle()
        val said = compose.runOnIdle { Speech.saidAt(view, radio.id) }
        assertEquals("$name said once, among $said", 1, said.count { it == name })
        assertTrue("$tag still says its state, among $said", said.any { it == "Selected" || it == "Not selected" })
    }

    // #200: a slider row says its name and its value on the slider alone: the words beside it are no stops.

    @Test fun theSoundVolumeRowSaysItsValueOnce() {
        scene("settings-notif")
        assertSliderRowSaysItsValueOnce("notifications-volume", "Activity sound volume", listOf("Activity sound volume", "100%"))
    }

    @Test fun theFontSizeRowSaysItsValueOnce() {
        scene("settings-terminal")
        assertSliderRowSaysItsValueOnce("appearance-font-size", "Font size", listOf("Font size", "13"))
    }

    @Test fun theLineHeightRowSaysItsValueOnce() {
        scene("settings-terminal")
        assertSliderRowSaysItsValueOnce("appearance-line-height", "Line height", listOf("Line height", "1.0×"))
    }

    /**
     * The slider tagged `<tag>-slider` says [said], its name and its value, and is still a slider. The row's [label] and
     * its shown value are no stops, so the stop before the slider is something else and the value is heard once.
     */
    private fun assertSliderRowSaysItsValueOnce(tag: String, label: String, said: List<String>) {
        assertEquals(said, said("$tag-slider"))
        val slider = compose.onNodeWithTag("$tag-slider").fetchSemanticsNode().id
        assertTrue("$tag-slider is still a slider", compose.runOnIdle { Speech.node(view, slider).rangeInfo != null })
        val stops = compose.runOnIdle { Speech.focusableNodes(view).map { it.second } }
        val value = said.last()
        assertFalse("$label is no stop of its own, among $stops", listOf(label) in stops)
        assertFalse("$value is no stop of its own, among $stops", listOf(value) in stops)
        assertEquals("$value is said once, among $stops", 1, stops.count { value in it })
    }

    // #167: General's Updates row says the release by its text, and no state says it again.

    @Test fun theUpdatesRowInGeneralSaysTheReleaseOnce() {
        scene("settings-about")
        assertEquals(listOf("Updates", "2.10.1 available"), said("about-updates-row"))
        assertEquals(null, stateOf("about-updates-row"))
        assertStillActs("about-updates-row", Role.Button)
        compose.onNodeWithTag("about-updates-row").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("updates-channel-menu").assertExists()
    }

    // #149: the rows.

    @Test fun anAlertRowSaysItsDescriptionOnce() {
        scene("settings-alerts")
        // Speech.saidAt lists the row's own state first, then the words of its children (#167).
        assertEquals(listOf("On", "Background notification, Needs your response"), said("alert-needs-response-notification-row"))
        // The sound menu in the row is a control of its own, said apart.
        assertEquals(listOf("On", "Activity sound, Work completed"), said("alert-work-completed-sound-row"))
        val id = compose.onNodeWithTag("alert-work-completed-notification-row").fetchSemanticsNode().id
        val info = compose.runOnIdle { Speech.node(view, id) }
        assertTrue("the row is still a switch", info.isCheckable && info.isChecked)
    }

    @Test fun aKeyOfTheKeyBarSPreviewIsNamedOnce() {
        showKeyBar()
        assertEquals(listOf("Escape"), said("key-esc"))
        assertEquals(listOf("Control"), said("key-ctrl"))
        assertEquals(listOf("Slash"), said("key-slash"))
        assertEquals(listOf("Tab"), said("key-tab"))
    }

    @Test fun aKeyOfTheListIsNamedOnceWithItsState() {
        showKeyBar()
        // A key that is on the bar says so first, as a chosen one of any list does.
        assertEquals(listOf("Selected", "Escape"), said("keyboard-chip-esc"))
        assertEquals(listOf("Not selected", "Alt"), said("keyboard-chip-alt"))
    }

    @Test fun theAttachmentSaysItsFileOnce() {
        val draft = ComposerDraft()
        show { VeloTheme(UiSize.Medium) { AttachControl(draft, enabled = true) {} } }
        compose.waitForIdle()
        assertEquals(listOf("Attach…"), compose.runOnIdle { Speech.focusableNodes(view).single().second })
        draft.attach(ComposerAttachment("report.pdf", byteArrayOf(1)))
        compose.waitForIdle()
        // The file's row says it once, its own Remove names it, and "Attach…" stays to add another.
        assertEquals(listOf(listOf("Attachment report.pdf"), listOf("Remove report.pdf"), listOf("Attach…")),
            compose.runOnIdle { Speech.focusableNodes(view).map { it.second } })
    }

    /** Compose's draft is named by its label alone (#174): a description of the same word was said with it. */
    @Test fun theComposeDraftIsNamedOnce() {
        val state = UiState(status = "connected", server = "studio-mac", session = "session:dev", window = "build", focused = "block:build",
            windows = listOf(WindowInfo("build", layout = LayoutNode(block = "block:build"))))
        show {
            val conn = rememberFakeConnection(state)
            val target = remember(conn) { ComposerTarget(conn, "session:dev", "block:build", 1L, "studio-mac · build") }
            val layer = remember { OverlayLayer() }
            VeloTheme(UiSize.Medium) {
                OverlayLayerBox(layer, Modifier.fillMaxSize().background(Color.Black)) {
                    ComposerDialog(target, notificationPending = false, isCurrent = { true }, onClose = {})
                }
            }
        }
        compose.waitForIdle()
        val field = compose.onNode(hasSetTextAction()).fetchSemanticsNode().id
        assertEquals(listOf("Draft"), compose.runOnIdle { Speech.saidAt(view, field) })
    }

    @Test fun eachSshKeyActionIsSaidOnce() {
        scene("settings-ssh")
        assertEquals(listOf("Copy install command for this phone's key"), said("ssh-copy-install-command"))
        assertEquals(listOf("Copy this phone's key"), said("ssh-copy-key"))
        assertEquals(listOf("Share install command for this phone's key"), said("ssh-share-key"))
        assertEquals(listOf("Remove imported key Uf/c48n6"), said("ssh-imported-key-remove-2"))
        assertStillActs("ssh-copy-key", Role.Button)
        // The imported key's menu holds the phone key's buttons as items.
        compose.onNodeWithTag("ssh-imported-key-name-2", useUnmergedTree = true).performScrollTo().performClick()
        compose.waitForIdle()
        val items = compose.runOnIdle { Speech.focusableNodes(view).map { it.second } }
        for (item in listOf("Copy imported key Uf/c48n6", "Copy install command for imported key Uf/c48n6", "Share install command for imported key Uf/c48n6"))
            assertTrue("$item said once, among $items", listOf(item) in items)
    }

    @Test fun sshDetailsForgetIsSaidOnce() {
        val row = SshDetailRow(SshDetail.Password, listOf(DetailLine(PASSWORD_SAVED)), canForget = true)
        show { VeloTheme(UiSize.Medium) { DetailRow(row, remember { FocusRequester() }, takesFocus = false, onFocus = {}, forgetEnabled = true) {} } }
        compose.waitForIdle()
        val said = compose.runOnIdle { Speech.focusableNodes(view).map { it.second } }
        assertTrue("Forget said once, among $said", listOf(SshDetail.Password.forgetDescription) in said)
    }

    @Test fun wheelCardsKeepTheCatalogNameWhenRebuiltFromWindows() {
        scene("workspace-wheel-left")
        fun description(tab: String): List<String> = compose.onNodeWithTag("card-tile-$tab", useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
        assertEquals(listOf("Claude Code"), description("refactor-sync-queue"))
        assertEquals(listOf("Codex, 2 panes: 1 zsh, 1 Codex"), description("port-parser-tests"))
        assertEquals(listOf("Neovim, 2 panes: 1 zsh, 1 Neovim"), description("nvim"))
    }

    // #150: the sidebar's tab rows, beside it and docked.

    @Test fun aTabRowBesideThePanesSaysEachPartOnce() = assertTabRowsSayEachPartOnce("workspace-sidebar")

    @Test fun aDockedTabRowSaysEachPartOnce() = assertTabRowsSayEachPartOnce("workspace-docked")

    /**
     * The tile names the program and the panes, the name follows unless it is the program, and the second line says the
     * state and the folder. The row of the shown tab says it is selected (#167).
     */
    private fun assertTabRowsSayEachPartOnce(name: String) {
        scene(name)
        assertEquals(listOf("Claude Code, Refactor the sync queue, Working · 2s since report · ~/src/api"), said("tab-row-refactor-sync-queue"))
        assertEquals(listOf("Selected", "Codex, 2 panes, Port the parser tests, Working · 12s since report · ~/src/cli"), said("tab-row-port-parser-tests"))
        assertEquals(listOf("zsh, 4 panes, ~/src/web"), said("tab-row-zsh"))
        // The second line says the program works; the tile has no state to add, and the row none either.
        assertEquals(null, stateOf("tab-tile-refactor-sync-queue"))
        assertEquals(null, stateOf("tab-row-refactor-sync-queue"))
        assertStillActs("tab-row-zsh", null)
    }

    // #788: the Connection part of the Tailscale page. Each row is one stop that says its label and its value (#151);
    // the step and its reason are one stop that announces a change; the warning used as the reason is not said twice.

    @Test fun eachConnectionRowOfANodeOnTheTailnetSaysItsLabelAndValueOnce() {
        scene("settings-tailscale")
        assertEquals(listOf("Connected"), said("tailscale-connection-step"))
        assertEquals(listOf("Relay: fra"), said("tailscale-connection-relay"))
        assertEquals(listOf("Devices: 2 visible"), said("tailscale-connection-devices"))
        assertEquals(listOf("UDP: Works"), said("tailscale-connection-udp"))
    }

    @Test fun aNodeThatCantConnectSaysWhyOnceAndListsItsOtherWarnings() {
        scene("settings-tailscale-cant-connect")
        val step = said("tailscale-connection-step")
        assertEquals(listOf("Can't connect", NoRelayWarning), step)
        assertEquals(listOf(UnstableVersionWarning), said("tailscale-connection-warning-1"))
        // The warning given as the reason is not listed among them again.
        compose.onNodeWithTag("tailscale-connection-warning-0", useUnmergedTree = true).assertDoesNotExist()
        assertEquals(listOf("UDP: Not known yet"), said("tailscale-connection-udp"))
        assertEquals("the reason is said once, among $step", 1, step.count { it == NoRelayWarning })
    }

    // #201: a remote row whose note says its connection says it once; the row says the dot's words where no note does (#238).

    @Test fun aRemoteRowSaysItsConnectionOnce() {
        show { VeloTheme(UiSize.Medium) { RemoteStatesSidebar() } }
        compose.waitForIdle()
        assertEquals(listOf("Selected", "Remote, live, Connected"), said("remote-row-live"))
        assertEquals(listOf("Remote, failed, connection failed"), said("remote-row-failed"))
        assertEquals(listOf("Remote, again, reconnecting…"), said("remote-row-again"))
        assertEquals(listOf("Remote, away, offline"), said("remote-row-away"))
        assertEquals(listOf("Remote, dialing, connecting…"), said("remote-row-dialing"))
        // The note asks for the login's answer; the dot still says where the connection is.
        assertEquals(listOf("Remote, asking, $NEEDS_ANSWER_NOTE, Connecting…"), said("remote-row-asking"))
    }

    /** The state a service says for the node tagged [tag], read from its AccessibilityNodeInfo. */
    private fun stateOf(tag: String): String? {
        val id = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().id
        return compose.runOnIdle { Speech.node(view, id).stateDescription?.toString() }
    }

    /**
     * A selected row with an unread report and five or more panes, and a row of a remote that is not
     * connected: the tile's words say the panes as a count and the finish not yet seen as "Unread" since
     * the second line says "Completed", and the offline mark adds nothing to the line's "Disconnected".
     * The row says the tile's words itself (#238), so the tile has none of its own.
     */
    @Test fun anUnreadSelectedRowAndAnOfflineRowSayEachPartOnce() {
        show { VeloTheme(UiSize.Medium) { RowCasesSidebar() } }
        compose.waitForIdle()
        assertEquals(listOf("Selected", "htop, 6 panes, Unread, Build the release, Completed · 26s since report · ~/src/api"), said("tab-row-build"))
        assertEquals(null, stateOf("tab-tile-build"))
        // Compose gives a selected row that is no tab its state as a checked node: "Selected", once.
        assertEquals("Selected", stateOf("tab-row-build"))
        assertEquals(listOf("htop, 5 panes, Watch the logs, Disconnected · ~/var/log"), said("tab-row-watch"))
        assertEquals(null, stateOf("tab-tile-watch"))
    }

    /** A working row with a progress pie (#250): the row's words say the percent (#251), and the working dots give way to the pie. */
    @Test fun aWorkingRowWithProgressSaysThePercentOnceAndDropsTheDots() {
        show { VeloTheme(UiSize.Medium) { ProgressSidebar() } }
        compose.waitForIdle()
        // The percent is said with the second line, which the screen draws without it (#251); the tile has no state to
        // say again at each new percent.
        assertEquals(listOf("Selected", "Claude Code, Index the files, Working · 30% · 4s since report · ~/src/api"), said("tab-row-index"))
        assertEquals(null, stateOf("tab-tile-index"))
        // That the screen draws the line without the percent: TabListRowWordsTest.
        compose.onNodeWithTag("tab-tile-index-pie", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("tab-tile-index-logo", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("tab-working-index", useUnmergedTree = true).assertDoesNotExist()
        // Without a progress, the logo and the dots stay.
        compose.onNodeWithTag("tab-tile-plain-logo", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("tab-working-plain", useUnmergedTree = true).assertExists()
        assertEquals(null, stateOf("tab-tile-plain"))
    }

    /** Unions the focus stops across pages of the palette's look list (T8-14), never trusting one viewport. */
    private fun paletteStops(): List<Pair<Int, List<String>>> {
        val seen = LinkedHashMap<Int, List<String>>()
        fun collect() {
            compose.runOnIdle { Speech.focusableNodes(view) }.forEach { (info, words) ->
                seen[Speech.virtualId(info)] = words
            }
        }
        collect()
        var previous = -1f
        var pages = 0
        while (pages++ < 8) {
            compose.onNodeWithTag("palette-scroller").performTouchInput { swipeUp() }
            compose.waitForIdle()
            collect()
            val value = compose.onNodeWithTag("palette-scroller").fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange].value()
            if (value == previous) break
            previous = value
        }
        return seen.map { it.key to it.value }
    }

    @Test fun theTerminalPalettePageSaysEachChoiceAndSelectionOnce() {
        show {
            val context = LocalContext.current
            val host = remember { FakeSettingsHost(context) }
            VeloTheme(UiSize.Medium) {
                SettingsPanel(host, onClose = {}, start = SettingsRoute(SettingsCategory.Terminal, SettingsLevel.TerminalPalette))
            }
        }
        val remoteId = compose.onNodeWithTag("palette-remote").fetchSemanticsNode().id
        val harborId = compose.onNodeWithTag("palette-harbor").fetchSemanticsNode().id
        compose.runOnIdle {
            assertEquals("Selected", Speech.node(view, remoteId).stateDescription?.toString())
            assertEquals("Not selected", Speech.node(view, harborId).stateDescription?.toString())
            assertTrue(Speech.node(view, harborId).isClickable)
        }
        val initial = paletteStops()
        val allWords = initial.flatMap { it.second }
        // The page lists the shown slot's family only (#1116): Dark, as this composition resolves to.
        for (name in listOf("Server colors", "Harbor", "Orchard", "Ember", "Eclipse")) {
            assertTrue("$name is a stop among $allWords", allWords.any { it.contains(name) })
        }
        for (name in listOf("Linen", "Glacier", "Petal", "Paper")) {
            assertTrue("$name is no stop while Dark is shown, among $allWords", allWords.none { it.contains(name) })
        }
        val remoteWords = initial.first { (id, _) -> id == remoteId }.second
        val harborWords = initial.first { (id, _) -> id == harborId }.second
        assertTrue("$remoteWords", remoteWords.any { it.contains("Server colors") })
        assertTrue("$harborWords", harborWords.any { it.contains("Harbor") })
        assertTrue("No stop says a thing twice, among $allWords", initial.none { Speech.saysTwice(it.second) })

        compose.onNodeWithTag("palette-harbor").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("palette-remote").assertIsNotSelected()
        compose.onNodeWithTag("palette-harbor").assertIsSelected()
        val tryingStops = paletteStops().map { it.second }
        val trying = tryingStops.flatten()
        assertTrue("$trying", trying.any { it.contains("Use this look") })
        assertTrue("No stop says a thing twice, among $trying", tryingStops.none(Speech::saysTwice))

        compose.onNodeWithTag("palette-apply").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("palette-remote").assertIsNotSelected()
        compose.onNodeWithTag("palette-harbor").assertIsSelected()
        val undoId = compose.onNodeWithTag("palette-undo").fetchSemanticsNode().id
        val applyId = compose.onNodeWithTag("palette-apply").fetchSemanticsNode().id
        val (undoWords, applyWords) = compose.runOnIdle {
            Speech.saidAt(view, undoId) to Speech.saidAt(view, applyId)
        }
        val undoText = undoWords.joinToString(" ")
        assertEquals("Undo once: $undoWords", 1, Regex("\\bUndo\\b").findAll(undoText).count())
        assertFalse(Speech.saysTwice(undoWords))
        val applyText = applyWords.joinToString(" ")
        assertTrue("Apply button words: $applyWords", applyText.contains("In use"))
        assertEquals("In use once: $applyWords", 1, Regex("In use").findAll(applyText).count())
        assertFalse(Speech.saysTwice(applyWords))
        val applied = compose.runOnIdle { Speech.focusableNodes(view).map { it.second } }
        assertTrue("No stop says a thing twice, among $applied", applied.none(Speech::saysTwice))
    }

    /** The adjust screen's stops (T8-14 residual): sample parts, chips, strip cells, the hex field and every swatch. */
    @Test fun theTerminalPaletteAdjustScreenSaysEachPartChipAndSwatchOnce() {
        show {
            val context = LocalContext.current
            val host = remember { FakeSettingsHost(context) }
            VeloTheme(UiSize.Medium) {
                SettingsPanel(host, onClose = {}, start = SettingsRoute(SettingsCategory.Terminal, SettingsLevel.TerminalPalette))
            }
        }
        compose.onNodeWithTag("palette-harbor").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("palette-part-red").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("palette-adjust-title").assertExists()
        val seen = LinkedHashMap<Int, List<String>>()
        fun collect() = compose.runOnIdle { Speech.focusableNodes(view) }.forEach { (info, words) ->
            seen[Speech.virtualId(info)] = words
        }
        collect()
        var previous = -1f
        var pages = 0
        while (pages++ < 8) {
            compose.onNodeWithTag("palette-adjust-scroll").performTouchInput { swipeUp() }
            compose.waitForIdle()
            collect()
            val value = compose.onNodeWithTag("palette-adjust-scroll").fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange].value()
            if (value == previous) break
            previous = value
        }
        val stops = seen.values.toList()
        val words = stops.flatten()
        for (expected in listOf(
            "Red, removed lines and errors, #FF8689, selected", "Text, normal text, #DCEAF6", "Cursor, where your typing goes",
            "Gray, comments and dimmed text", "Red hex value", "Red, current, #FF8689, selected", "Orchard’s red, #FA9683",
        )) {
            assertTrue("$expected is a stop among $words", words.any { it.contains(expected) })
        }
        assertTrue("No stop says a thing twice, among $words", stops.none(Speech::saysTwice))
    }

    @Test fun theTerminalPaletteRowSaysItsNameAndValueOnce() {
        scene("settings-terminal")
        val words = said("appearance-terminal-palette-row")
        assertTrue("Palette row words: $words", words.joinToString(" ").contains("Terminal palette"))
        assertTrue("Palette row words: $words", words.joinToString(" ").contains("Server colors"))
        assertFalse("Palette row says a thing twice: $words", Speech.saysTwice(words))
        val id = compose.onNodeWithTag("appearance-terminal-palette-row").fetchSemanticsNode().id
        assertTrue("Palette row is clickable", compose.runOnIdle { Speech.node(view, id).isClickable })
    }
}
