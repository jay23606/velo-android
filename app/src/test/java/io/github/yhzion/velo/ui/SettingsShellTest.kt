package io.github.yhzion.velo.ui

import androidx.compose.foundation.clickable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import io.github.yhzion.velo.TerminalFont
import io.github.yhzion.velo.core.Remote
import io.github.yhzion.velo.fidelity.FakeSettingsHost
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.theme.NavigationRow
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloPalettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The settings' shell (#918): one page kept as the screen folds and unfolds, the six categories in both layouts (G2,
 * G3, G4), links that come while the settings are open, a license that is gone, and search results that go to their row.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w900dp-h894dp-420dpi")
class SettingsShellTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private val lab = Remote("r1", "Lab", "ssh://me@lab.example")
    private lateinit var session: SettingsSession
    private var width by mutableStateOf(FoldedWidth)
    private var start by mutableStateOf(SettingsRoute())
    private var generation by mutableIntStateOf(0)
    private var made = 0
    private var gone = 0

    /** The fake's settings, with details for a saved remote that remember taps and count how often they were made. */
    private fun probing(fake: FakeSettingsHost) = object : SettingsHost by fake {
        @Composable override fun RemoteDetails(remote: Remote, onDismiss: () -> Unit) {
            var taps by remember { mutableIntStateOf(0) }
            DisposableEffect(Unit) {
                made++
                onDispose { gone++ }
            }
            Text("taps $taps", Modifier.testTag("probe").clickable { taps++ })
            NavigationRow("Advanced", {}, tag = "remote-details-advanced")
        }
    }

    private fun show(
        at: Int, route: SettingsRoute, remotes: List<Remote> = listOf(lab), fontList: List<TerminalFont>? = null,
        scale: Float = 1f, height: Int = ShellHeight, size: UiSize = UiSize.Medium,
    ) {
        width = at
        start = route
        compose.setContent {
            val context = LocalContext.current
            val fake = remember { FakeSettingsHost(context).apply { saved = remotes; fontList?.let { fonts = it } } }
            val host = remember { probing(fake) }
            session = rememberSettingsSession(start, generation)
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                SettingsShellFrame(host, fake, width, session, start = start, generation = generation, height = height, uiSize = size)
            }
        }
        compose.waitForIdle()
    }

    /** The text field of a dialog's part named [prefix] (`<prefix>-field`). */
    private fun field(prefix: String) = compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("$prefix-field")))

    /** The scroll of the open page that holds the row [tag]. */
    private fun scrollOf(tag: String) = compose.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyDescendant(hasTestTag(tag)),
    )

    /** The colour at the top of the node [tag], three quarters across: its backdrop, which a row's mark fills. */
    private fun backdrop(tag: String): Color {
        val image = compose.onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap()
        return image[image.width * 3 / 4, 2]
    }

    private fun title() = compose.onNodeWithTag("settings-page-title")
    private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot().let {
        Rect(it.left.value, it.top.value, it.right.value, it.bottom.value)
    }
    private fun pageScroll() = compose.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyDescendant(hasTestTag(if (session.level == SettingsLevel.CustomizeTabs) "customize-tabs-content" else "workspace-content")),
    )
    private fun scrolled() = pageScroll().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    @Test fun foldingAndUnfoldingKeepsTheOpenPageWhatItRemembersAndTheSearch() {
        show(FoldedWidth, SettingsRoute(SettingsCategory.Remotes, SettingsLevel.RemoteDetails, remoteId = "r1"))
        title().assertTextEquals("Lab")
        repeat(3) { compose.onNodeWithTag("probe").performClick() }
        compose.onNodeWithTag("probe").assertTextEquals("taps 3")

        width = UnfoldedWidth
        compose.waitForIdle()
        compose.onNodeWithTag("settings-sheet").assertExists()
        compose.onNodeWithTag("settings-back").assertTextContains("Remote Hosts")
        compose.onNodeWithTag("probe").assertTextEquals("taps 3")
        compose.searchInput().performTextInput("proxy")
        compose.waitForIdle()
        compose.onNodeWithTag("settings-search-hit-proxy@r1").assertIsDisplayed()

        width = FoldedWidth
        compose.waitForIdle()
        compose.onNodeWithTag("settings-sheet").assertDoesNotExist()
        title().assertTextEquals("Lab")
        compose.onNodeWithTag("probe").assertTextEquals("taps 3")
        assertEquals("made once, never disposed", 1 to 0, made to gone)

        compose.onNodeWithTag("settings-back").performClick()
        compose.onNodeWithTag("settings-back").performClick()
        compose.waitForIdle()
        title().assertTextEquals("Settings")
        compose.onNodeWithTag("settings-search-hit-proxy@r1").assertIsDisplayed()
    }

    @Test fun largeTextKeepsEachCategoryWholeAndMovesToOneColumnBeforeItSqueezesThePage() {
        show(821, SettingsRoute(SettingsCategory.Notifications), scale = 2f, size = UiSize.Large)
        val divider = bounds("settings-nav-column").right
        for (category in SettingsCategory.entries) {
            val tag = "settings-nav-${category.id}"
            compose.onNodeWithTag(tag).performScrollTo().performClick().assertIsSelected()
            val text = compose.textLayout("$tag-label")
            assertEquals(category.id, 1, text.lineCount)
            assertFalse(category.id, text.isLineEllipsized(0))
            assertEquals(divider, bounds("settings-nav-column").right, .01f)
        }
        width = 600
        compose.waitForIdle()
        compose.onNodeWithTag("settings-sheet").assertDoesNotExist()
        title().assertTextEquals("General")
        compose.onNodeWithTag("about-licenses-row").performScrollTo().performClick()
        title().assertTextEquals("Open source licenses")
        width = 320
        compose.waitForIdle()
        val text = compose.textLayout("settings-page-title")
        assertTrue(text.lineCount > 1)
        assertFalse(text.isLineEllipsized(text.lineCount - 1))
        assertTrue(bounds("settings-header").bottom >= bounds("settings-page-title").bottom)
        width = 821
        compose.waitForIdle()
        compose.onNodeWithTag("settings-nav-about").assertIsSelected()
        title().assertTextEquals("Open source licenses")
    }

    @Test fun shortWindowLeavesAScrollableRowBelowALongRemoteName() {
        val remote = Remote("r1", "workstation".repeat(12), "https://lab.example")
        show(320, SettingsRoute(SettingsCategory.Remotes, SettingsLevel.RemoteDetails, remoteId = remote.id),
            remotes = listOf(remote), scale = 2f, height = 150, size = UiSize.Large)
        title().assertTextEquals(remote.label)
        val body = bounds("screen-settings").bottom - bounds("settings-header").bottom
        assertTrue("body height in dp = $body", body >= 48f - .5f)
        assertTrue(bounds("settings-page-title").bottom <= bounds("settings-header").bottom)
        compose.onNodeWithTag("probe").assertIsDisplayed().performClick().assertTextEquals("taps 1")
        compose.onNodeWithTag("remote-details-advanced-row").performScrollTo().assertIsDisplayed()
    }

    @Test fun narrowLargePrintKeepsTheWholeTitleAndVolumeAboveTheSlider() {
        show(320, SettingsRoute(SettingsCategory.Notifications), scale = 2f, size = UiSize.Large)
        title().assertTextEquals("Notifications")
        val title = compose.textLayout("settings-page-title")
        assertEquals(1, title.lineCount)
        assertFalse(title.isLineEllipsized(0))
        assertTrue(bounds("settings-page-title").top >= bounds("settings-close").bottom)
        val label = bounds("notifications-volume-label")
        val value = bounds("notifications-volume-value")
        assertTrue(value.top >= label.bottom)
        assertEquals(label.left, value.left, .01f)
        assertTrue(value.bottom <= bounds("notifications-volume-slider").top)
    }

    @Test fun foldingKeepsWhereThePageIsScrolledAndThePageItShowed() {
        // A short window forces a real scroll even when every menu is collapsed.
        show(UnfoldedWidth, SettingsRoute(), scale = 2f, height = 620)
        pageScroll().performScrollToNode(hasTestTag("workspace-undo-close-row"))
        compose.waitForIdle()
        val unfolded = scrolled()
        assertTrue(unfolded > 0f)

        width = FoldedWidth
        compose.waitForIdle()
        // Unfolded, Interface was shown though none was chosen: folded, it goes on being shown, where it was.
        title().assertTextEquals("Interface")
        assertEquals(unfolded, scrolled(), 1f)
        width = UnfoldedWidth
        compose.waitForIdle()
        assertEquals(unfolded, scrolled(), 1f)
    }

    @Test fun restoringOnTheCoverKeepsTheUnchosenInterfaceButNotAfterBackToHome() {
        val restoration = StateRestorationTester(compose)
        // Read the new width only in the new composition. The old session never sees a live fold.
        var launchWidth = UnfoldedWidth
        restoration.setContent {
            val context = LocalContext.current
            val fake = remember { FakeSettingsHost(context) }
            session = rememberSettingsSession()
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                SettingsShellFrame(fake, fake, remember { launchWidth }, session, height = 620)
            }
        }
        title().assertTextEquals("Interface")
        pageScroll().performScrollToNode(hasTestTag("workspace-undo-close-row"))
        val before = scrolled()
        assertTrue(before > 0f)
        launchWidth = FoldedWidth
        restoration.emulateSavedInstanceStateRestore()
        title().assertTextEquals("Interface")
        assertEquals(before, scrolled(), 1f)
        compose.onNodeWithTag("settings-back").performClick()
        title().assertTextEquals("Settings")
        restoration.emulateSavedInstanceStateRestore()
        title().assertTextEquals("Settings")
        assertNull(session.category)
    }

    @Test fun aLinkThatComesWhileTheSettingsAreOpenGoesToItsPageAndTheSameLinkAgainToo() {
        show(UnfoldedWidth, SettingsRoute(SettingsCategory.Workspace))
        start = rexSettingsRoute(RexLink.Settings(listOf("keyboard", "key-bar")))
        generation = 1
        compose.waitForIdle()
        title().assertTextEquals("Key bar")
        compose.onNodeWithTag("settings-back").performClick()
        compose.waitForIdle()
        title().assertTextEquals("Keyboard")

        generation = 2
        compose.waitForIdle()
        title().assertTextEquals("Key bar")
    }

    @Test fun backFromAnOfflineCreditReturnsThroughItsCollectionAndTheListToGeneral() {
        show(FoldedWidth, SettingsRoute(SettingsCategory.About, SettingsLevel.License, license = "artwork:neovim"))
        compose.onNodeWithTag("license-detail-text", useUnmergedTree = true).assertExists()
        width = UnfoldedWidth
        for (name in listOf("Program and Tailscale logos", "Open source licenses", "General")) {
            compose.onNodeWithTag("settings-back").performClick()
            title().assertTextEquals(name)
        }
        compose.onNodeWithTag("settings-nav-about").assertIsSelected()
    }

    @Test fun aLicenseNoLongerListedFallsBackToTheListUnderItsOwnName() {
        show(FoldedWidth, SettingsRoute(SettingsCategory.About, SettingsLevel.License, license = "gone"))
        title().assertTextEquals("Open source licenses")
        compose.onNodeWithTag("settings-back").performClick()
        compose.waitForIdle()
        title().assertTextEquals("General")
    }

    @Test fun aSavedRemoteThatIsGoneFallsBackToTheRemotes() {
        show(FoldedWidth, SettingsRoute(SettingsCategory.Remotes, SettingsLevel.RemoteDetails, remoteId = "nobody"))
        title().assertTextEquals("Remote Hosts")
        compose.onNodeWithTag("probe").assertDoesNotExist()
    }

    @Test fun theFoldedCategoriesAreSixRowsUnderTheSearch() {
        show(FoldedWidth, SettingsRoute())
        val ids = SettingsCategory.entries.map { it.id }
        assertEquals(listOf("workspace", "terminal", "keyboard", "notifications", "remotes", "about"), ids)
        assertEquals(listOf("Interface", "Terminal", "Keyboard", "Notifications", "Remote Hosts", "General"),
            SettingsCategory.entries.map { it.title })
        val cards = ids.map { bounds("settings-nav-$it") }
        assertTrue(bounds("settings-search").bottom <= cards.first().top)
        for ((upper, lower) in cards.zipWithNext()) assertEquals(4f, lower.top - upper.bottom, 0.5f)
        for (id in ids) {
            assertTrue(bounds("settings-nav-$id").height >= 48f)
            compose.onNodeWithTag("settings-nav-$id-chevron", useUnmergedTree = true).assertExists()
        }
        compose.onNodeWithTag("settings-nav-workspace-summary", useUnmergedTree = true).assertTextEquals("Size, toolbar, tabs, panes, Undo Close")
    }

    @Test fun theUnfoldedSidebarKeepsItsWidthOneLineRowsTheSearchOnTopAndTheBreadcrumb() {
        show(UnfoldedWidth, SettingsRoute())
        val column = bounds("settings-nav-column")
        assertEquals(236f, column.width, 1.01f)
        val rows = SettingsCategory.entries.map { bounds("settings-nav-${it.id}") }
        val heights = rows.map { it.height }
        assertTrue("one line each: $heights", heights.max() - heights.min() < 0.5f)
        compose.onNodeWithTag("settings-nav-workspace-summary", useUnmergedTree = true).assertDoesNotExist()
        val search = bounds("settings-search")
        assertTrue(search.left >= column.left && search.right <= column.right && search.bottom <= rows.first().top)

        compose.onNodeWithTag("settings-nav-terminal").performClick()
        compose.onNodeWithTag("appearance-font-row").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("settings-back").assertTextContains("Terminal")
        assertTrue(bounds("settings-back").bottom <= bounds("settings-page-title").top)
    }

    @Test fun theOpenCategoryHasTheSidebarFillAndTheOnlyEndChevron() {
        show(UnfoldedWidth, SettingsRoute(SettingsCategory.Workspace))
        val sidebar = VeloPalettes.dark.sidebar
        for (id in SettingsCategory.entries.map { it.id }) {
            val row = compose.onNodeWithTag("settings-nav-$id")
            val current = id == "workspace"
            val end = compose.onNodeWithTag("settings-nav-$id-chevron", useUnmergedTree = true)
            if (current) {
                row.assertIsSelected()
                end.assertIsDisplayed()
            } else {
                row.assertIsNotSelected()
                end.assertDoesNotExist()
            }
            val pixels = row.captureToImage().toPixelMap()
            val fill = if (current) sidebar.selected else sidebar.surface
            // A permanent rim or the old accent bar would cross the start of this line.
            for (x in 0 until (pixels.width * .045f).toInt()) assertEquals("$id at $x", fill, pixels[x, pixels.height / 2])
            val icon = compose.onNodeWithTag("settings-nav-$id-icon", useUnmergedTree = true).captureToImage().toPixelMap()
            for (x in 0 until icon.width) for (y in 0 until icon.height) {
                val color = icon[x, y]
                val chroma = maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue)
                assertTrue("$id uses the sidebar's neutral tones", chroma < .08f)
            }
            assertEquals("$id leaves the corner clear", fill, icon[0, 0])
            assertTrue("$id has a visible glyph", (0 until icon.width).any { x ->
                (0 until icon.height).any { y -> icon[x, y].red > .5f }
            })
        }
        compose.onNodeWithTag("settings-nav-keyboard").performClick().assertIsSelected()
        compose.onNodeWithTag("settings-nav-workspace-chevron", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("settings-nav-keyboard-chevron", useUnmergedTree = true).assertExists()
    }

    /** Searches [word] on the folded categories, picks the first find, and proves its row was brought into view and marked. */
    private fun jump(word: String, page: String, row: String, setting: String = row.removeSuffix("-row")) {
        compose.runOnIdle {
            session.toCategories()
            session.query = ""
        }
        compose.searchInput().performTextInput(word)
        compose.waitForIdle()
        compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("settings-search-results")))[0].performClick()
        // Before the row's mark has faded: the page is open and the setting is still being shown.
        title().assertTextEquals(page)
        assertEquals(word, setting, session.shown.tag)
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(3_500)
        compose.onNodeWithTag(row, useUnmergedTree = true).assertIsDisplayed()
        // Only the row's own showing disarms the setting: it was drawn, brought into view and marked.
        assertNull(word, session.shown.tag)
        compose.mainClock.autoAdvance = true
    }

    @Test fun eachSearchResultGoesToItsPageAndShowsItsRow() {
        show(FoldedWidth, SettingsRoute())
        jump("undo", "Interface", "workspace-undo-close-row")
        jump("joystick", "Key bar", "keyboard-joystick-delay-row")
        jump("clipboard", "Remote Hosts", "remotes-program-copy-row")
        jump("클립보드", "Remote Hosts", "remotes-program-copy-row")
        jump("키 소리", "Key feel & sounds", "keyboard-key-sounds-row")
        jump("마지막 탭 닫기", "Customize tabs", "workspace-last-tab-row")
        jump("capsule", "Customize panes", "workspace-minimized-row")
        jump("cursor", "Cursor", "appearance-cursor-style-row")
        jump("proxy", "Lab", "remote-details-advanced-row")
        jump("send logs", "Tailscale", "tailscale-send-logs-row")
        // Before the node logs in, the control server is a field under Advanced: that row stands for it.
        jump("headscale", "Tailscale", "tailscale-advanced-row", setting = CONTROL_SERVER)
        // The same setting found again is shown again.
        jump("undo", "Interface", "workspace-undo-close-row")
    }

    @Test fun aRemotesSettingWithNoSshRemoteGoesToAddRemoteBelowALongList() {
        show(FoldedWidth, SettingsRoute(SettingsCategory.Remotes), remotes = (1..30).map { Remote("w$it", "Web $it", "https://web$it.example") })
        // The list is long enough that Add Remote is below what the page shows from its top.
        compose.onNodeWithTag("remotes-add-remote-row", useUnmergedTree = true).assertIsNotDisplayed()
        jump("proxy", "Remote Hosts", "remotes-add-remote-row", setting = "remotes-add-remote-row")
    }

    @Test fun aCopyCommandFoundMarksItsOwnRowAndAboutOpenedAtItsTopMarksNone() {
        show(FoldedWidth, SettingsRoute(SettingsCategory.About))
        val plain = backdrop("about-source-row")
        assertEquals(plain, backdrop("about-copy-version"))
        assertEquals(plain, backdrop("about-copy-debug"))

        compose.runOnIdle { session.toCategories() }
        compose.searchInput().performTextInput("copy debug")
        compose.waitForIdle()
        compose.onNodeWithTag("settings-search-hit-copy-debug-info").performClick()
        title().assertTextEquals("General")
        // While the mark is full: the debug row has it, the version row not.
        assertNotEquals(plain, backdrop("about-copy-debug"))
        assertEquals(plain, backdrop("about-copy-version"))
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(3_500)
        assertEquals(plain, backdrop("about-copy-debug"))
        compose.mainClock.autoAdvance = true
    }

    @Test fun theSameFindPickedAgainWhileItsRowIsStillMarkedBringsItBackIntoView() {
        show(UnfoldedWidth, SettingsRoute())
        compose.searchInput().performTextInput("joystick")
        compose.waitForIdle()
        val row = compose.onNodeWithTag("keyboard-joystick-delay-row", useUnmergedTree = true)
        compose.onNodeWithTag("settings-search-hit-joystick").performClick()
        title().assertTextEquals("Key bar")
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(1_500)
        compose.mainClock.autoAdvance = true
        // Scrolled away by hand while the row is still marked.
        scrollOf("keyboard-joystick-delay-row").performScrollToNode(hasTestTag("keyboard-layout-row"))
        row.assertIsNotDisplayed()
        val first = session.shown

        compose.onNodeWithTag("settings-search-hit-joystick").performClick()
        assertTrue("a new ask", first !== session.shown)
        compose.mainClock.autoAdvance = false
        // Past the moment the first ask would have ended: the second is still showing the row, in view again.
        compose.mainClock.advanceTimeBy(1_700)
        row.assertIsDisplayed()
        assertEquals("keyboard-joystick-delay", session.shown.tag)
        compose.mainClock.advanceTimeBy(2_000)
        assertNull(session.shown.tag)
        compose.mainClock.autoAdvance = true
    }

    @Test fun restoringDuringTheHighlightKeepsTheManualScrollInsteadOfRepeatingTheJump() =
        restoreManualScroll(interrupt = false)

    @Test fun draggingBackDuringTheJumpStopsItBeingRestored() = restoreManualScroll(interrupt = true)

    private fun restoreManualScroll(interrupt: Boolean) {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            val context = LocalContext.current
            val host = remember { FakeSettingsHost(context) }
            session = rememberSettingsSession()
            SettingsShellFrame(host, host, FoldedWidth, session, height = 420)
        }
        compose.searchInput().performTextInput("클립보드")
        val hit = compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("settings-search-results")))[0]
        hit.assertIsDisplayed()
        compose.mainClock.autoAdvance = !interrupt
        hit.performClick()
        val tag = "remotes-program-copy"
        val row = compose.onNodeWithTag("$tag-row", true)
        val scroll = scrollOf("$tag-row")
        if (interrupt) {
            // Stop on the first frame that has moved. Until the drag, this jump still needs restoring.
            fun offset() = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            for (frame in 1..12) {
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
                if (compose.onAllNodes(hasTestTag("$tag-row")).fetchSemanticsNodes().isNotEmpty() && offset() > 0f) break
            }
            assertTrue("jump has started", offset() > 0f)
            row.assertIsNotDisplayed()
            val saved = with(SettingsSession.Saver) { SaverScope { true }.save(session) }!!
            assertEquals(tag, SettingsSession.Saver.restore(saved)!!.shown.tag)
            scroll.performTouchInput { swipeDown() }
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            assertEquals(0f, offset(), 1f)
        } else {
            compose.mainClock.advanceTimeBy(500)
            row.assertIsDisplayed()
            scroll.performScrollToNode(hasTestTag("remotes-this-device-header"))
            assertEquals(tag, session.shown.tag)
        }
        row.assertIsNotDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        assertNull(session.shown.tag)
        compose.mainClock.advanceTimeBy(3_500)
        row.assertIsNotDisplayed()
        compose.onNodeWithTag("remotes-this-device-header", true).assertIsDisplayed()
    }

    @Test fun aPageFoundBySearchOpensAtItsTopWhileMovingByHandKeepsWhereItWas() {
        show(UnfoldedWidth, SettingsRoute(), scale = 2f)
        compose.searchInput().performTextInput("Terminal palette")
        compose.waitForIdle()
        val hit = compose.onNodeWithTag("settings-search-hit-terminal-palette")
        hit.performClick()
        title().assertTextEquals("Terminal palette")
        val paletteScroll = compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
                hasAnyDescendant(hasTestTag("palette-remote")),
        )
        fun scrolled() = paletteScroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        paletteScroll.performScrollToNode(hasTestTag("palette-eclipse"))
        compose.waitForIdle()
        val down = scrolled()
        assertTrue(down > 0f)

        compose.runOnIdle { session.select(SettingsCategory.Keyboard) }
        compose.runOnIdle { session.openLevel(SettingsLevel.TerminalPalette) }
        compose.waitForIdle()
        assertEquals("opened by hand: where it was", down, scrolled(), 1f)
        hit.performClick()
        compose.waitForIdle()
        assertEquals("found again while open: its top", 0f, scrolled(), 0.5f)

        paletteScroll.performScrollToNode(hasTestTag("palette-eclipse"))
        compose.runOnIdle { session.select(SettingsCategory.Keyboard) }
        hit.performClick()
        compose.waitForIdle()
        assertEquals("found from another page: its top", 0f, scrolled(), 0.5f)
    }

    @Test fun theFontPageFoundBySearchOpensAtTheTopOfItsList() {
        show(UnfoldedWidth, SettingsRoute(SettingsCategory.Terminal, SettingsLevel.Font))
        val list = compose.onNodeWithTag("font-picker-content")
        fun scrolledList() = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        repeat(3) { list.performTouchInput { swipeUp() } }
        compose.waitForIdle()
        assertTrue("the list scrolls", scrolledList() > 0f)
        compose.searchInput().performTextInput("font")
        compose.waitForIdle()
        compose.onNodeWithTag("settings-search-hit-font").performClick()
        compose.waitForIdle()
        assertEquals(0f, scrolledList(), 0.5f)
    }

    @Test fun textStyleFoundWhileTheFontListIsScrolledPastItsMenuBringsTheMenuBackAndMarksIt() {
        // Enough fonts that the list scrolls its first item, which holds the menu, out of what it composes.
        show(UnfoldedWidth, SettingsRoute(SettingsCategory.Terminal, SettingsLevel.Font),
            fontList = TerminalFont.bundled + (1..40).map { TerminalFont("test-mono-$it", "Test Mono $it", true) })
        val list = compose.onNodeWithTag("font-picker-content")
        repeat(8) { list.performTouchInput { swipeUp() } }
        compose.waitForIdle()
        // The list's first item, which holds the menu, is no longer composed.
        compose.onNodeWithTag("font-slot-menu").assertDoesNotExist()
        compose.searchInput().performTextInput("text style")
        compose.waitForIdle()
        compose.onNodeWithTag("settings-search-hit-text-style").performClick()
        compose.waitForIdle()
        assertEquals("font-slot", session.shown.tag)
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(3_500)
        compose.mainClock.autoAdvance = true
        compose.onNodeWithTag("font-slot-menu").assertIsDisplayed()
        // Only the menu's own showing disarms the ask: it was drawn, brought into view and marked.
        assertNull(session.shown.tag)
    }

    @Test fun aSavedRemoteFoundAgainWhileItIsOpenKeepsWhatItsPageHolds() {
        show(UnfoldedWidth, SettingsRoute(SettingsCategory.Remotes, SettingsLevel.RemoteDetails, remoteId = "r1"))
        repeat(3) { compose.onNodeWithTag("probe").performClick() }
        compose.searchInput().performTextInput("lab")
        compose.waitForIdle()
        compose.onNodeWithTag("settings-search-hit-remote@r1").performClick()
        compose.waitForIdle()
        assertNull("the top was shown", session.top)
        compose.onNodeWithTag("probe").assertTextEquals("taps 3")
        assertEquals("made once, never disposed", 1 to 0, made to gone)
    }

    @Test fun aLinkWaitsWhileADialogIsOpenAndLeavesWhatIsWrittenInIt() = linkOverDraft(FoldedWidth)

    @Test fun aLinkBesideTheCategoriesAlsoWaitsForTheDraft() = linkOverDraft(UnfoldedWidth)

    private fun linkOverDraft(at: Int) {
        show(at, SettingsRoute(SettingsCategory.Remotes))
        compose.onNodeWithTag("remotes-add-remote-row").performScrollTo().performClick()
        field("add-remote-label").performTextInput("Studio")
        field("add-remote-address").performTextInput("https://studio.example")

        start = settingsStart("interface/closing-last-tab", null, 1)
        generation = 1
        compose.waitForIdle()
        title().assertTextEquals("Remote Hosts")
        field("add-remote-label").assert(hasText("Studio"))
        field("add-remote-address").assert(hasText("https://studio.example"))

        // What was written is not dropped by Cancel alone: it asks first, and the link still waits for that question too.
        compose.onNodeWithTag("add-remote-cancel").performClick()
        compose.waitForIdle()
        title().assertTextEquals("Remote Hosts")
        compose.onNodeWithTag("add-remote-discard-confirm").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("add-remote-dialog").assertDoesNotExist()
        title().assertTextEquals("Customize tabs")
        compose.onNodeWithTag("workspace-last-tab-row", true).assertIsDisplayed()
        compose.onNodeWithTag("settings-back").performClick()
        title().assertTextEquals("Interface")
    }

    @Test fun aLinkThatWaitedForADialogGoesOnceWhatWasWrittenIsAdded() {
        show(FoldedWidth, SettingsRoute(SettingsCategory.Remotes))
        compose.onNodeWithTag("remotes-add-remote-row").performScrollTo().performClick()
        field("add-remote-address").performTextInput("https://studio.example")
        start = rexSettingsRoute(RexLink.Settings(listOf("keyboard", "key-bar")))
        generation = 1
        compose.waitForIdle()
        title().assertTextEquals("Remote Hosts")

        compose.onNodeWithTag("add-remote-confirm").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("add-remote-dialog").assertDoesNotExist()
        title().assertTextEquals("Key bar")
        assertEquals(1, session.generation)
    }
}
