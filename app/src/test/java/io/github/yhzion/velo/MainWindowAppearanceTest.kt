package io.github.yhzion.velo

import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentDialog
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.descendants
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.ui.FakeGlobalTabRules
import io.github.yhzion.velo.ui.FakeRailRules
import io.github.yhzion.velo.ui.FakeRailShake
import io.github.yhzion.velo.ui.FakeRailTapJudges
import io.github.yhzion.velo.ui.FakeRemoteIconRules
import io.github.yhzion.velo.ui.NativeRemoteIconRules
import io.github.yhzion.velo.ui.SplashSeen
import io.github.yhzion.velo.ui.theme.VeloPalettes
import io.github.yhzion.velo.updates.UpdateSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers

/** Transparent bars look onto the current screen. The IME resize fill stays on app chrome. */
@RunWith(RobolectricTestRunner::class)
@Config(application = VeloApplication::class, qualifiers = "w393dp-h894dp-night-420dpi",
    shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class MainWindowAppearanceTest {
    // MainActivity owns the window. Let the rule drive its recompositions even when a previous
    // Robolectric test left the shared Compose dispatcher waiting for a callback.
    @get:Rule val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<VeloApplication>()
    private val seen = SplashSeen.inProcess
    private lateinit var host: AppController

    @Before fun startInLight() {
        UpdateSettings.setAutomatic(app, false)
        host = AppController(app, FakeRailRules(), FakeRailTapJudges()::make, FakeRailShake(), FakeKeySoundCore(), FakeGlobalTabRules())
        assertTrue(host.saved.isEmpty())
        ReflectionHelpers.setField(app.controller, "value", host)
        app.controller.acquire(this)
        assertTrue(app.selectAppColorScheme(host.settings, AppColorScheme.Light))
    }

    @After fun release() {
        SplashSeen.inProcess = seen
        app.controller.release(this, forGood = true)
    }

    private fun MainActivity.checkWindow(lightBars: Boolean, dark: Boolean = false) {
        val root = findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val fill = (if (dark) VeloPalettes.dark else VeloPalettes.light).chrome.surface.toArgb()
        assertEquals(fill, (root.background as ColorDrawable).color)
        assertEquals(fill, (window.decorView.background as ColorDrawable).color)
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        assertEquals(lightBars, bars.isAppearanceLightStatusBars)
        assertEquals(lightBars, bars.isAppearanceLightNavigationBars)
    }

    @Test fun coldLaunchPreparesBrightIconsForTheBrandedSplashBeforeComposition() {
        SplashSeen.inProcess = false
        val activity = Robolectric.buildActivity(MainActivity::class.java).create()
        try {
            activity.get().checkWindow(lightBars = false)
        } finally {
            activity.destroy()
        }
    }

    @Test fun startAndLaunchNoticeSwitchIconContrastWithoutChangingTheAppMode() {
        SplashSeen.inProcess = true
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        fun check(lightBars: Boolean, dark: Boolean = false) {
            compose.runOnIdle {
                assertEquals(if (dark) AppColorScheme.Dark else AppColorScheme.Light, app.appearance.scheme)
                activity.get().checkWindow(lightBars, dark)
            }
        }
        try {
            compose.onNodeWithTag("start-intro").assertExists()
            check(lightBars = false)
            // With no saved host the missing pane's notice covers Start on the chrome surface.
            activity.newIntent(Intent("io.github.yhzion.velo.OPEN_PANE_NOTIFICATION", Uri.parse("velo-pane://open/missing")))
            compose.onNodeWithText("The original pane is unavailable.").assertExists()
            check(lightBars = true)
            assertTrue(app.selectAppColorScheme(host.settings, AppColorScheme.Dark))
            check(lightBars = false, dark = true)
            assertTrue(app.selectAppColorScheme(host.settings, AppColorScheme.Light))
            check(lightBars = true)
            activity.get().onBackPressedDispatcher.onBackPressed()
            compose.onNodeWithTag("start-intro").assertExists()
            check(lightBars = false)
        } finally {
            activity.pause().stop().destroy()
        }
    }

    private fun MainActivity.checkOverlay(lightBars: Boolean, dark: Boolean = false): Window = compose.runOnIdle {
        checkWindow(lightBars, dark)
        val dialog = ShadowDialog.getLatestDialog()
        assertTrue(dialog.isShowing)
        val decor = dialog.window!!.decorView as ViewGroup
        val overlay = decor.descendants.filterIsInstance<DialogWindowProvider>().single().window
        assertSame(dialog.window, overlay)
        assertNotSame(window, overlay)
        val bars = WindowCompat.getInsetsController(overlay, decor)
        assertEquals("dialog status and navigation", listOf(lightBars, lightBars),
            listOf(bars.isAppearanceLightStatusBars, bars.isAppearanceLightNavigationBars))
        overlay
    }

    private fun dismissOverlay() {
        val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
        compose.runOnIdle { dialog.onBackPressedDispatcher.onBackPressed() }
        compose.runOnIdle { assertFalse(dialog.isShowing) }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w900dp-h894dp-notnight-420dpi")
    fun expandedSettingsAndItsMenuKeepTheDarkStartEdgesInDaytimeAuto() {
        SplashSeen.inProcess = true
        assertTrue(app.selectAppColorScheme(host.settings, AppColorScheme.Auto))
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val main = activity.get()
            compose.onNodeWithTag("start-settings-link").performClick()
            compose.onNodeWithTag("settings-nav-column").assertExists()
            assertEquals(AppAppearance(AppColorScheme.Auto, false), app.appearance)
            val sheet = main.checkOverlay(lightBars = false)
            compose.onNodeWithTag("workspace-undo-close-menu").performScrollTo().performClick()
            val menu = main.checkOverlay(lightBars = false)
            assertNotSame(sheet, menu)
            dismissOverlay()
            compose.onNodeWithTag("settings-close").performClick()
            compose.onNodeWithTag("screen-settings").assertDoesNotExist()
            compose.onNodeWithTag("start-intro").assertExists()
            compose.runOnIdle { main.checkWindow(lightBars = false) }
        } finally {
            activity.pause().stop().destroy()
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun anSshPromptFollowsTheHostEdgesAndKeepsBothIconsAcrossImeChanges() {
        SplashSeen.inProcess = true
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val main = activity.get()
            compose.onNodeWithTag("start-intro").assertExists()
            host.sshQuestions.handle(listOf(SshQuestion(1, "prompt", "ssh://user@example.invalid", "Test prompt")))
            compose.onNodeWithText("Test prompt").assertExists()
            val prompt = main.checkOverlay(lightBars = false)
            assertEquals(0, prompt.attributes.flags and FLAG_ALT_FOCUSABLE_IM)
            val ime = main.getSystemService(InputMethodManager::class.java)!!
            assertFalse(shadowOf(ime).isSoftInputVisible)
            compose.onNode(hasSetTextAction()).performTouchInput { click() }.assertIsFocused()
            compose.runOnIdle {
                ime.showSoftInput(prompt.currentFocus!!, 0)
                assertTrue(shadowOf(ime).isSoftInputVisible)
            }
            assertSame(prompt, main.checkOverlay(lightBars = false))
            compose.runOnIdle {
                ime.hideSoftInputFromWindow(prompt.decorView.windowToken, 0)
                assertFalse(shadowOf(ime).isSoftInputVisible)
            }
            assertSame(prompt, main.checkOverlay(lightBars = false))
            host.sshQuestions.handle(emptyList())
            compose.onNodeWithText("Test prompt").assertDoesNotExist()
            compose.runOnIdle { main.checkWindow(lightBars = false) }

            activity.newIntent(Intent("io.github.yhzion.velo.OPEN_PANE_NOTIFICATION", Uri.parse("velo-pane://open/missing")))
            compose.onNodeWithText("The original pane is unavailable.").assertExists()
            host.sshQuestions.handle(listOf(SshQuestion(2, "prompt", "ssh://user@example.invalid", "Another prompt")))
            compose.onNodeWithText("Another prompt").assertExists()
            val next = main.checkOverlay(lightBars = true)
            assertTrue(app.selectAppColorScheme(host.settings, AppColorScheme.Dark))
            assertSame(next, main.checkOverlay(lightBars = false, dark = true))
            assertTrue(app.selectAppColorScheme(host.settings, AppColorScheme.Light))
            assertSame(next, main.checkOverlay(lightBars = true))
            host.sshQuestions.handle(emptyList())
            compose.onNodeWithText("Another prompt").assertDoesNotExist()
            compose.runOnIdle { main.checkWindow(lightBars = true) }
        } finally {
            activity.pause().stop().destroy()
        }
    }

    @Implements(NativeRemoteIconRules::class)
    class RemoteIcons {
        @Implementation fun parse(value: String, forDevice: Boolean) = FakeRemoteIconRules.Plain.parse(value, forDevice)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(shadows = [RemoteIcons::class])
    fun theConnectionPopoverKeepsTheDarkWorkspaceEdgesInLight() {
        SplashSeen.inProcess = true
        host.addRemote("Workspace", "https://workspace.example.invalid")
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val main = activity.get()
            compose.onNodeWithTag("screen-workspace").assertExists()
            compose.onNodeWithTag("rail-connection").performClick()
            main.checkOverlay(lightBars = false)
            dismissOverlay()
            compose.runOnIdle { main.checkWindow(lightBars = false) }
        } finally {
            activity.pause().stop().destroy()
        }
    }
}
