package io.github.yhzion.velo

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentDialog
import androidx.compose.ui.graphics.Color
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
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.descendants
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.core.LayoutNode
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.TabInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.core.WindowInfo
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.publish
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

    /** Inspect this window alone, including alpha where the window underneath shows through. */
    private fun Window.checkEdges(top: Color, status: Boolean, bottom: Color = top, navigation: Boolean = status) {
        compose.runOnIdle {
            val view = decorView
            assertTrue("window still attached", view.isAttachedToWindow)
            val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(image))
                assertEquals("top pixel", top.toArgb(), image.getPixel(view.width / 2, 0))
                assertEquals("bottom pixel", bottom.toArgb(), image.getPixel(view.width / 2, view.height - 1))
            } finally {
                image.recycle()
            }
            val bars = WindowCompat.getInsetsController(this, view)
            assertEquals("status and navigation", listOf(status, navigation),
                listOf(bars.isAppearanceLightStatusBars, bars.isAppearanceLightNavigationBars))
        }
    }

    private fun Window.insets(top: Int = 0, bottom: Int = 0, ime: Int = 0) {
        compose.runOnIdle {
            val root = (decorView as ViewGroup).descendants.filterIsInstance<DialogWindowProvider>().single()
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, top, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, bottom))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, ime))
                .setVisible(WindowInsetsCompat.Type.ime(), ime > 0)
                .build()
            // Changing the icon flags can request another dispatch from the window. Keep
            // supplying these insets until the next change, upstream of Compose's listener.
            val container = (root as ViewGroup).parent as ViewGroup
            ViewCompat.setOnApplyWindowInsetsListener(container) { _, _ -> insets }
            ViewCompat.dispatchApplyWindowInsets(container, insets)
        }
    }

    private fun latest() = compose.runOnIdle {
        ShadowDialog.getLatestDialog().also { assertTrue(it.isShowing) }.window!!
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactSettingsAndItsMenuCoverStartUntilDismissed() {
        SplashSeen.inProcess = true
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        val light = VeloPalettes.light
        try {
            val main = activity.get()
            compose.onNodeWithTag("start-settings-link").performClick()
            compose.onNodeWithTag("settings-nav-workspace").assertExists()
            val sheet = latest()
            main.window.checkEdges(light.sidebar.surface, false)
            sheet.checkEdges(light.sheet.surface, true)
            compose.onNodeWithTag("settings-nav-workspace").performClick()
            sheet.checkEdges(light.sheet.surface, true)
            compose.onNodeWithTag("workspace-undo-close-menu").performScrollTo().performClick()
            val menu = latest()
            assertNotSame(sheet, menu)
            menu.checkEdges(Color.Transparent, true)
            assertTrue(app.selectAppColorScheme(host.settings, AppColorScheme.Dark))
            sheet.checkEdges(VeloPalettes.dark.sheet.surface, false)
            menu.checkEdges(Color.Transparent, false)
            assertTrue(app.selectAppColorScheme(host.settings, AppColorScheme.Light))
            menu.checkEdges(Color.Transparent, true)
            val openMenu = ShadowDialog.getLatestDialog() as ComponentDialog
            host.sshQuestions.handle(listOf(SshQuestion(1, "prompt", "ssh://user@example.invalid", "Over menu")))
            compose.onNodeWithText("Over menu").assertExists()
            val question = latest()
            assertNotSame(menu, question)
            question.checkEdges(light.scrim, true)
            host.sshQuestions.handle(emptyList())
            compose.onNodeWithText("Over menu").assertDoesNotExist()
            menu.checkEdges(Color.Transparent, true)
            dismissOverlay(openMenu)
            sheet.checkEdges(light.sheet.surface, true)
            compose.onNodeWithTag("settings-close").performClick()
            compose.onNodeWithTag("screen-settings").assertDoesNotExist()
            main.window.checkEdges(light.sidebar.surface, false)
            host.sshQuestions.handle(listOf(SshQuestion(2, "prompt", "ssh://user@example.invalid", "Over Start")))
            compose.onNodeWithText("Over Start").assertExists()
            main.checkOverlay(lightBars = false).checkEdges(light.scrim, false)
        } finally {
            host.sshQuestions.handle(emptyList())
            activity.pause().stop().destroy()
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w393dp-h894dp-notnight-420dpi", shadows = [RemoteIcons::class])
    fun compactSettingsOverWorkspaceExposesEachPaddedEdgeToTheMenu() {
        SplashSeen.inProcess = true
        host.addRemote("Workspace", "https://workspace.example.invalid")
        assertTrue(app.selectAppColorScheme(host.settings, AppColorScheme.Auto))
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        val light = VeloPalettes.light
        try {
            val main = activity.get()
            compose.onNodeWithTag("screen-workspace").assertExists()
            activity.newIntent(Intent(Intent.ACTION_VIEW, Uri.parse("rex://settings/workspace")))
            compose.onNodeWithTag("workspace-undo-close-menu").performScrollTo()
            assertEquals(AppAppearance(AppColorScheme.Auto, false), app.appearance)
            val sheet = latest()
            sheet.insets(top = 70)
            sheet.checkEdges(light.scrim, false, light.sheet.surface, true)
            compose.onNodeWithTag("workspace-undo-close-menu").performClick()
            val menu = latest()
            assertNotSame(sheet, menu)
            menu.checkEdges(Color.Transparent, false, Color.Transparent, true)
            sheet.insets(bottom = 90)
            sheet.checkEdges(light.sheet.surface, true, light.scrim, false)
            menu.checkEdges(Color.Transparent, true, Color.Transparent, false)
            sheet.insets(top = 70, bottom = 90)
            sheet.checkEdges(light.scrim, false)
            menu.checkEdges(Color.Transparent, false)
            sheet.insets(ime = 650)
            sheet.checkEdges(light.sheet.surface, true, light.scrim, false)
            menu.checkEdges(Color.Transparent, true, Color.Transparent, false)
            dismissOverlay()
            sheet.insets()
            sheet.checkEdges(light.sheet.surface, true)
            compose.onNodeWithTag("settings-close").performClick()
            compose.onNodeWithTag("screen-settings").assertDoesNotExist()
            main.window.checkEdges(light.backdrop.surface, false)
        } finally {
            activity.pause().stop().destroy()
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun sshAboveSettingsTracksTheSheetEdgesThroughImeAndRestoresTheSheet() {
        SplashSeen.inProcess = true
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        val light = VeloPalettes.light
        try {
            compose.onNodeWithTag("start-settings-link").performClick()
            compose.onNodeWithTag("settings-nav-workspace").performClick()
            val sheet = latest()
            host.sshQuestions.handle(listOf(SshQuestion(1, "prompt", "ssh://user@example.invalid", "Over Settings")))
            compose.onNodeWithText("Over Settings").assertExists()
            val prompt = latest()
            assertNotSame(sheet, prompt)
            assertEquals(0, prompt.attributes.flags and FLAG_ALT_FOCUSABLE_IM)
            prompt.checkEdges(light.scrim, true)
            val field = compose.onNode(hasSetTextAction()).performTouchInput { click() }.assertIsFocused()
            val y = field.fetchSemanticsNode().boundsInRoot.top
            prompt.insets(ime = 650)
            assertTrue(field.assertIsFocused().fetchSemanticsNode().boundsInRoot.top < y)
            prompt.checkEdges(light.scrim, true)
            sheet.insets(bottom = 90)
            sheet.checkEdges(light.sheet.surface, true, light.scrim, false)
            prompt.checkEdges(light.scrim, true, light.scrim, false)
            prompt.insets()
            assertEquals(y, field.assertIsFocused().fetchSemanticsNode().boundsInRoot.top)
            assertSame(prompt, latest())
            prompt.checkEdges(light.scrim, true, light.scrim, false)
            host.sshQuestions.handle(emptyList())
            compose.onNodeWithText("Over Settings").assertDoesNotExist()
            sheet.checkEdges(light.sheet.surface, true, light.scrim, false)
            sheet.insets()
            sheet.checkEdges(light.sheet.surface, true)
            activity.get().window.checkEdges(light.sidebar.surface, false)
        } finally {
            activity.pause().stop().destroy()
        }
    }

    @Implements(NativePaneOpenRules::class)
    internal class PaneOpening {
        @Implementation fun open(input: PaneOpenInput) = StandInPaneOpenRules().open(input)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(shadows = [RemoteIcons::class, PaneOpening::class])
    fun losingAnOpenedNotificationPaneChangesTheEdgesWithTheWorkspaceNotice() {
        SplashSeen.inProcess = true
        host.settings.saveBackgroundAsked()
        host.settings.saveKeyBar(emptyList()) // No native key layout in the test process.
        host.addRemote("Workspace", "https://workspace.example.invalid")
        val remote = host.saved.single()
        val conn = checkNotNull(host.connectionOf(remote))
        awaitFirstDial(conn)
        val target = PaneAddress("s", "w", "p")
        val ready = UiState(status = "connected", session = "s", window = "w", focused = "p",
            sessions = listOf(SessionInfo("s", "Work", listOf(TabInfo("w", "shell", block = "p", terminalBlocks = listOf("p"))))),
            windows = listOf(WindowInfo("w", layout = LayoutNode(block = "p"))))
        compose.runOnIdle { conn.publish(ready) }
        compose.runOnIdle { host.setPaneAlert(remote, target, "shell", PaneAlertKind.Done, true) }
        val token = checkNotNull(host.paneAlerts.find(remote.id, target)).token
        val intent = Intent("io.github.yhzion.velo.OPEN_PANE_NOTIFICATION", Uri.parse("velo-pane://open/$token"))
        val activity = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        val light = VeloPalettes.light
        try {
            val main = activity.get()
            val notice = compose.onNodeWithText("The original pane is unavailable.")
            compose.onNodeWithTag("screen-workspace").assertExists()
            assertTrue(target.isOpen(conn.state))
            main.window.checkEdges(light.backdrop.surface, false)
            for (missing in listOf(ready.copy(status = "disconnected"), ready.copy(windows = emptyList()))) {
                compose.runOnIdle { conn.publish(missing) }
                notice.assertExists()
                compose.onNodeWithTag("screen-workspace").assertDoesNotExist()
                assertSame(conn, host.active)
                assertFalse(target.isOpen(conn.state))
                main.window.checkEdges(light.chrome.surface, true)
                compose.runOnIdle { conn.publish(ready) }
                compose.onNodeWithTag("screen-workspace").assertExists()
                notice.assertDoesNotExist()
                main.window.checkEdges(light.backdrop.surface, false)
            }
        } finally {
            activity.pause().stop().destroy()
        }
    }

    private fun dismissOverlay(dialog: ComponentDialog = ShadowDialog.getLatestDialog() as ComponentDialog) {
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
            sheet.checkEdges(VeloPalettes.light.scrim, false)
            compose.onNodeWithTag("workspace-undo-close-menu").performScrollTo().performClick()
            val menu = main.checkOverlay(lightBars = false)
            menu.checkEdges(Color.Transparent, false)
            assertNotSame(sheet, menu)
            dismissOverlay()
            host.sshQuestions.handle(listOf(SshQuestion(1, "prompt", "ssh://user@example.invalid", "Over expanded Settings")))
            compose.onNodeWithText("Over expanded Settings").assertExists()
            main.checkOverlay(lightBars = false).checkEdges(VeloPalettes.light.scrim, false)
            host.sshQuestions.handle(emptyList())
            compose.onNodeWithText("Over expanded Settings").assertDoesNotExist()
            sheet.checkEdges(VeloPalettes.light.scrim, false)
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
