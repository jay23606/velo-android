package io.github.yhzion.velo

import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.view.ViewGroup
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.ui.FakeRailRules
import io.github.yhzion.velo.ui.FakeRailShake
import io.github.yhzion.velo.ui.FakeRailTapJudges
import io.github.yhzion.velo.ui.SplashSeen
import io.github.yhzion.velo.ui.theme.VeloPalettes
import io.github.yhzion.velo.updates.UpdateSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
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

    @Before fun lightOnANightDevice() {
        UpdateSettings.setAutomatic(app, false)
        host = AppController(app, FakeRailRules(), FakeRailTapJudges()::make, FakeRailShake(), FakeKeySoundCore())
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
}
