package io.github.yhzion.velo.ui

import android.app.Instrumentation
import android.content.Context
import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.AppAppearance
import io.github.yhzion.velo.AppColorScheme
import io.github.yhzion.velo.AppColorScheme.*
import io.github.yhzion.velo.FakePrefs
import io.github.yhzion.velo.LocalAppAppearance
import io.github.yhzion.velo.Settings
import io.github.yhzion.velo.VeloApplication
import io.github.yhzion.velo.fidelity.FakeSettingsHost
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = VeloApplication::class, qualifiers = "w900dp-h894dp-notnight-420dpi")
class InterfaceColorSchemeTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)
    private val app = ApplicationProvider.getApplicationContext<VeloApplication>()
    private val prefs = app.getSharedPreferences("velo", Context.MODE_PRIVATE)
    private val store = Settings(prefs)
    private var width by mutableIntStateOf(FoldedWidth)
    private lateinit var input: InputModeManager
    private lateinit var session: SettingsSession
    private val tag = "appearance-color-scheme"

    private fun show(route: SettingsRoute = SettingsRoute(SettingsCategory.Workspace), scale: Float = 1f, source: Settings = store) {
        assertTrue(app.selectAppColorScheme(store, Dark))
        val fake = FakeSettingsHost(app)
        val host = object : SettingsHost by fake {
            override val settings = source
            override fun pushDisplay() = error("Changed remote display")
            override fun pushFont() = error("Changed remote font")
            override fun pushSetting(key: String, value: Any) = error("Pushed $key to a remote")
        }
        compose.setContent {
            input = LocalInputModeManager.current
            session = rememberSettingsSession(route)
            CompositionLocalProvider(
                LocalAppAppearance provides app.appearance,
                LocalDensity provides Density(LocalDensity.current.density, scale),
            ) {
                SettingsShellFrame(host, fake, width, session, uiSize = source.uiSize)
            }
        }
        compose.waitForIdle()
    }

    private fun option(name: String, group: String = tag) =
        compose.onNode(isSelectable() and hasContentDescription(name) and hasAnyAncestor(hasTestTag("$group-options")), true)

    private fun complete(layout: TextLayoutResult) {
        val last = layout.lineCount - 1
        assertFalse(layout.isLineEllipsized(last))
        assertEquals(layout.layoutInput.text.length, layout.getLineEnd(last))
        assertTrue(layout.getLineRight(last) <= layout.size.width + 1f)
        assertTrue(layout.getLineBottom(last) <= layout.size.height + 1f)
    }

    private fun selected(choice: AppColorScheme) {
        compose.drawn("$tag-label").assertTextEquals("Color scheme").assertIsDisplayed()
        complete(compose.textLayout("$tag-label"))
        for (name in listOf("Auto", "Light", "Dark")) {
            val button = option(name).assertIsDisplayed().assertIsEnabled()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            if (name == choice.name) button.assertIsSelected() else button.assertIsNotSelected()
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(hasText(name) and hasAnyAncestor(hasTestTag("$tag-options")), true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            complete(layouts.single())
        }
    }

    @Test fun eachChoiceReachesTheApplicationAndSurvivesStartupWithoutChangingSizeOrTerminalPreferences() {
        store.saveFontSize(17f)
        store.saveTextContrast(false)
        prefs.edit().putString("paneHighlight", "custom").putString("paneHighlightCustom", "#F2A65A").apply()
        show()
        selected(Dark)
        assertTrue(compose.bounds("appearance-size-row").bottom <= compose.bounds("$tag-row").top)
        assertTrue(compose.bounds("$tag-label").right <= compose.bounds("$tag-options").left)
        option("Small", "appearance-size").performClick()
        compose.waitForIdle()
        assertEquals(UiSize.Small, store.uiSize)
        val before = prefs.all - "appColorScheme"
        for (choice in listOf(Auto, Light, Dark)) {
            // At Small even the corner of the 48dp target, outside the rounded face, takes a tap.
            option(choice.name).performTouchInput {
                click(Offset(center.x - 23.dp.toPx(), center.y - 23.dp.toPx()))
            }
            selected(choice)
            val expected = AppAppearance(choice, isDark = choice == Dark)
            assertEquals(expected, app.appearance)
            assertEquals(choice, Settings(prefs).appColorScheme)
            option("Small", "appearance-size").assertIsSelected()
            // New application on the same Robolectric store, before any controller or activity.
            val restarted = Instrumentation.newApplication(VeloApplication::class.java, app) as VeloApplication
            restarted.onCreate()
            assertEquals(expected, restarted.appearance)
            assertEquals(before, prefs.all - "appColorScheme")
        }
    }

    @Test fun searchAtDoubleTextKeepsKeyboardFocusAndTheSelectedValueAcrossAFoldAndBack() {
        store.saveUiSize(UiSize.Large)
        show(SettingsRoute(), scale = 2f)
        compose.searchInput().performTextInput("색상 모드")
        val hit = compose.onNodeWithTag("settings-search-hit-color-scheme")
        hit.assertIsDisplayed().performClick()
        selected(Dark)
        assertNull(session.shown.pendingTag)
        compose.runOnIdle { input.requestInputMode(InputMode.Keyboard) }
        val light = option("Light").requestFocus().assertIsFocused().assertIsNotSelected()
        light.performKeyPress(hardwareKey(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        light.performKeyPress(hardwareKey(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        selected(Light)
        light.assertIsFocused()
        val original = session
        for (next in listOf(UnfoldedWidth, FoldedWidth)) {
            compose.runOnIdle { width = next }
            selected(Light)
            light.assertIsFocused()
            assertSame(original, session)
            assertEquals("색상 모드", session.query)
            assertEquals(SettingsCategory.Workspace, session.category)
            assertNull(session.level)
            if (next == UnfoldedWidth) hit.assertIsDisplayed() else hit.assertDoesNotExist()
        }
        compose.drawn("settings-back").performClick()
        compose.searchInput().assertTextContains("색상 모드")
        hit.assertIsDisplayed().performClick()
        selected(Light)
        option("Large", "appearance-size").assertIsSelected()
    }

    @Test fun anUnselectedOptionKeepsFocusThroughTheNarrowListAndDoesNotTakeItFromSearch() {
        width = UnfoldedWidth
        store.saveUiSize(UiSize.Large)
        val link = rexLink("rex://settings/interface/appearance/color-scheme") as RexLink.Settings
        show(rexSettingsRoute(link), scale = 2f)
        selected(Dark)
        compose.runOnIdle { input.requestInputMode(InputMode.Keyboard) }
        val auto = option("Auto").requestFocus().assertIsFocused()
        for (next in listOf(320, UnfoldedWidth)) {
            compose.runOnIdle { width = next }
            selected(Dark)
            auto.assertIsFocused().assertIsNotSelected()
        }
        compose.searchInput().requestFocus().performTextInput("dark")
        compose.searchInput().assertIsFocused()
        compose.runOnIdle { assertTrue(app.selectAppColorScheme(store, Light)) }
        selected(Light)
        compose.searchInput().assertIsFocused().assertTextContains("dark")
    }

    @Test fun thePanelCanFoldWhileTheDialogConfigurationStillReportsTheOldWidth() {
        val fake = FakeSettingsHost(app)
        var dialogWidth = 0
        compose.setContent {
            input = LocalInputModeManager.current
            dialogWidth = LocalConfiguration.current.screenWidthDp
            session = rememberSettingsSession(SettingsRoute(SettingsCategory.Workspace))
            VeloTheme(UiSize.Medium) {
                Box(Modifier.requiredSize(width.dp, ShellHeight.dp)) {
                    SettingsPanel(fake, {}, session = session, windowSize = DpSize(width.dp, ShellHeight.dp))
                }
            }
        }
        selected(Dark)
        compose.runOnIdle { input.requestInputMode(InputMode.Keyboard) }
        val auto = option("Auto").requestFocus().assertIsFocused().assertIsNotSelected()
        val original = session
        for (next in listOf(UnfoldedWidth, 320, UnfoldedWidth)) {
            compose.runOnIdle { width = next }
            selected(Dark)
            assertEquals(UnfoldedWidth, dialogWidth)
            assertSame(original, session)
            val nav = compose.drawn("settings-nav-column")
            if (next == UnfoldedWidth) nav.assertIsDisplayed() else nav.assertDoesNotExist()
            auto.assertIsFocused().assertIsNotSelected()
        }
    }

    @Test fun aFailedSaveLeavesThePublishedChoiceSelected() {
        val failed = FakePrefs().apply { commitsFail = true }
        show(source = Settings(failed))
        option("Light").performClick()
        selected(Dark)
        assertEquals(Dark, app.appearance.scheme)
        assertEquals("Couldn’t save color scheme", ShadowToast.getTextOfLatestToast())
    }
}
