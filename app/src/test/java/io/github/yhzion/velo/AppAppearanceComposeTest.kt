package io.github.yhzion.velo

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.AppColorScheme.Auto
import io.github.yhzion.velo.AppColorScheme.Dark
import io.github.yhzion.velo.AppColorScheme.Light
import io.github.yhzion.velo.fidelity.FakeSettingsHost
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.FoldedWidth
import io.github.yhzion.velo.ui.SettingsCategory
import io.github.yhzion.velo.ui.SettingsRoute
import io.github.yhzion.velo.ui.SettingsSession
import io.github.yhzion.velo.ui.SettingsShellFrame
import io.github.yhzion.velo.ui.UnfoldedWidth
import io.github.yhzion.velo.ui.rememberSettingsSession
import io.github.yhzion.velo.ui.settingRoute
import io.github.yhzion.velo.ui.theme.VeloColors
import io.github.yhzion.velo.ui.theme.VeloPalettes
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The production application and Settings panel in a Compose test activity. Changes use the app API. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = VeloApplication::class, qualifiers = "w900dp-h894dp-notnight-420dpi")
class AppAppearanceComposeTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private val app = ApplicationProvider.getApplicationContext<VeloApplication>()
    private val settings = Settings(app.getSharedPreferences("velo", Context.MODE_PRIVATE))
    private var width by mutableIntStateOf(UnfoldedWidth)
    private lateinit var session: SettingsSession
    private lateinit var observed: AppAppearance
    private lateinit var input: InputModeManager

    private fun show(route: SettingsRoute, scale: Float = 1f) {
        assertTrue(app.selectAppColorScheme(settings, Dark))
        compose.setContent {
            val fake = remember { FakeSettingsHost(app) }
            CompositionLocalProvider(
                LocalAppAppearance provides app.appearance,
                LocalDensity provides Density(LocalDensity.current.density, scale),
            ) {
                val value = LocalAppAppearance.current
                SideEffect { observed = value }
                input = LocalInputModeManager.current
                session = rememberSettingsSession(route)
                SettingsShellFrame(fake, fake, width, session, height = 620)
            }
        }
        compose.waitForIdle()
        assertEquals(AppAppearance(Dark, true), observed)
    }

    private fun change(scheme: AppColorScheme, toWidth: Int) {
        val original = session
        compose.runOnIdle {
            assertTrue(app.selectAppColorScheme(settings, scheme))
            width = toWidth
        }
        compose.waitForIdle()
        assertSame(original, session)
        assertEquals(AppAppearance(scheme, scheme == Dark), observed)
    }

    private fun assertPaint(tag: String, fill: Color, ink: Color, secondary: Color? = null) {
        val pixels = compose.onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap()
        for (color in listOfNotNull(fill, ink, secondary)) assertTrue("$tag missing $color", (0 until pixels.height).any { y ->
            (0 until pixels.width).any { x -> pixels[x, y] == color }
        })
    }

    @Test fun navigationSearchHeaderAndDetailSwitchTogether() {
        show(SettingsRoute(SettingsCategory.Workspace))
        fun panel(colors: VeloColors) {
            val nav = colors.settingsNav
            val sheet = colors.sheet
            assertPaint("settings-sheet-title", sheet.surface, sheet.text)
            assertPaint("settings-search", nav.glass, nav.placeholder)
            assertPaint("settings-nav-workspace", nav.selected, nav.text)
            assertPaint("settings-nav-terminal", nav.surface, nav.textOnRaised)
            assertPaint("settings-page-title", sheet.surface, sheet.text)
            assertPaint("appearance-interface-header", sheet.surface, sheet.textOnRaised)
            assertPaint("appearance-interface-group", sheet.raised, sheet.glassSelected, sheet.onGlass)
        }
        panel(VeloPalettes.dark)
        change(Light, UnfoldedWidth)
        panel(VeloPalettes.light)
        compose.runOnIdle { session.query = "크기" }
        val nav = VeloPalettes.light.settingsNav
        assertPaint("settings-search-hit-size", nav.surface, nav.text, nav.secondary)
        compose.runOnIdle { session.query = "zzzz-no-setting" }
        assertPaint("settings-search-empty", nav.surface, nav.secondary)
        compose.runOnIdle { session.query = "" }
        change(Dark, UnfoldedWidth)
        panel(VeloPalettes.dark)
    }

    @Test fun singleColumnSearchStaysOnTheSheet() {
        width = FoldedWidth
        show(SettingsRoute())
        change(Auto, FoldedWidth)
        val sheet = VeloPalettes.light.sheet
        assertPaint("settings-page-title", sheet.surface, sheet.text)
        assertPaint("settings-search", sheet.glass, sheet.placeholder)
        assertPaint("settings-nav-workspace", sheet.surface, sheet.text, sheet.secondary)
    }

    @Test fun aLiveChangeAndFoldKeepTheEditorDraftAndKeyboardFocus() {
        show(SettingsRoute(SettingsCategory.Remotes))
        compose.onNodeWithTag("remotes-add-remote-row").performScrollTo().performClick()
        val field = compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("add-remote-label-field")))
        compose.runOnIdle { input.requestInputMode(InputMode.Keyboard) }
        field.requestFocus().performTextInput("Studio")
        field.assertIsFocused()
        change(Light, UnfoldedWidth)
        field.assertTextContains("Studio").assertIsFocused()
        change(Dark, FoldedWidth)
        field.assertTextContains("Studio").assertIsFocused()
        change(Auto, UnfoldedWidth)
        field.assertTextContains("Studio").assertIsFocused()
    }

    @Test fun switchingWithASearchJumpPendingKeepsTheQueryAndScroll() {
        show(SettingsRoute(), scale = 2f)
        compose.runOnIdle {
            session.query = "undo"
            session.go(settingRoute("workspace-undo-close"))
            assertEquals("workspace-undo-close", session.shown.pendingTag)
            assertTrue(app.selectAppColorScheme(settings, Light))
            width = FoldedWidth
        }
        compose.waitForIdle()
        assertEquals(AppAppearance(Light, false), observed)
        assertNull(session.shown.pendingTag)
        compose.onNodeWithTag("workspace-undo-close-row", true).assertIsDisplayed()
        val page = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
            and hasAnyDescendant(hasTestTag("workspace-content")))
        fun scroll() = page.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        val before = scroll().value()
        assertTrue(before > 0f)
        change(Dark, FoldedWidth)
        assertEquals(before, scroll().value(), 1f)
        change(Auto, UnfoldedWidth)
        assertEquals("undo", session.query)
        assertEquals(SettingsCategory.Workspace, session.category)
        // A wider page can be shorter. Keep the previous offset up to the new end of the page.
        assertEquals(minOf(before, scroll().maxValue()), scroll().value(), 1f)
        compose.onNodeWithTag("workspace-undo-close-row", true).assertIsDisplayed()
        val expanded = scroll().value()
        change(Dark, FoldedWidth)
        assertEquals(expanded, scroll().value(), 1f)
    }
}
