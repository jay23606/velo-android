package io.github.yhzion.velo

import android.app.Instrumentation
import android.app.UiModeManager
import android.app.UiModeManager.MODE_NIGHT_AUTO
import android.app.UiModeManager.MODE_NIGHT_NO
import android.app.UiModeManager.MODE_NIGHT_YES
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.AppColorScheme.Auto
import io.github.yhzion.velo.AppColorScheme.Dark
import io.github.yhzion.velo.AppColorScheme.Light
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowUIModeManager
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [AppAppearanceTest.Modes::class])
class AppAppearanceTest {
    @Implements(UiModeManager::class)
    class Modes : ShadowUIModeManager() {
        val requests = mutableListOf<Int>()

        @Implementation override fun setApplicationNightMode(mode: Int) {
            requests += mode
            super.setApplicationNightMode(mode)
        }

        @Implementation override fun setNightMode(mode: Int) { error("Changed the device mode to $mode") }
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = context.getSharedPreferences("velo", Context.MODE_PRIVATE)
    private val manager = context.getSystemService(UiModeManager::class.java)!!
    private val appMode get() = shadowOf(manager).applicationNightMode

    // Run the actual application entry point after installing the fixture, before there is an activity.
    private fun start(base: Context = context) =
        (Instrumentation.newApplication(VeloApplication::class.java, base) as VeloApplication).apply { onCreate() }

    private fun installed(updated: Long) {
        shadowOf(context.packageManager).installPackage(PackageInfo().apply {
            packageName = context.packageName
            firstInstallTime = 100
            lastUpdateTime = updated
        })
    }

    @Test fun firstLaunchChoosesAutoBeforeTheControllerCanMigrateTailnet() {
        installed(100)
        assertTrue(prefs.all.isEmpty())
        start()
        assertEquals(mapOf("appColorScheme" to "auto", TINT_WITH_THEME to true), prefs.all)
        val settings = Settings(prefs, Tailnet.controlSettings(prefs), TerminalFont::bundledFor)
        assertTrue(prefs.contains("tailnetControlLocked"))
        assertEquals(Auto, settings.appColorScheme)
        assertEquals(MODE_NIGHT_AUTO, appMode)
    }

    private fun startWith(prefs: SharedPreferences) = start(object : ContextWrapper(context) {
        override fun getSharedPreferences(name: String, mode: Int) =
            if (name == "velo") prefs else super.getSharedPreferences(name, mode)
    })

    @Test fun aFirstWriteFailureStillRecoversAutoAfterTheStartupMigration() {
        installed(100)
        val local = FakePrefs().apply { commitsFail = true }
        val app = startWith(local)
        assertEquals(Dark, app.appearance.scheme)
        assertEquals(MODE_NIGHT_YES, appMode)
        val settings = Settings(local)
        assertTrue(local.contains("tailnetControlLocked"))
        assertFalse(local.contains("appColorScheme"))
        assertFalse(app.selectAppColorScheme(settings, Light))
        assertEquals(Dark, settings.appColorScheme)
        local.commitsFail = false
        local.flush() // The migration reaches disk before the next process starts.
        local.crash()
        installed(200)
        assertEquals(Auto, startWith(local).appearance.scheme)
        assertEquals(MODE_NIGHT_AUTO, appMode)
        local.crash()
        // The retry is this installation's own fresh start: Tint with theme comes with it (#1115).
        assertEquals(mapOf("tailnetControlLocked" to false, "appColorScheme" to "auto", TINT_WITH_THEME to true), local.all)
    }

    @Test fun choosingTheFallbackExplicitlyMustSaveItBeforeReportingSuccess() {
        installed(100)
        val local = FakePrefs().apply { commitsFail = true }
        val app = startWith(local)
        val settings = Settings(local)
        assertFalse(app.selectAppColorScheme(settings, Dark))
        assertFalse(local.contains("appColorScheme"))
        local.commitsFail = false
        repeat(2) { assertTrue(app.selectAppColorScheme(settings, Dark)) }
        local.crash()
        assertEquals(mapOf("tailnetControlLocked" to false, "appColorScheme" to "dark"), local.all)
        assertEquals(Dark, startWith(local).appearance.scheme)
    }

    @Test fun anUntouchedUpgradeKeepsDarkAndReplacesEvenAnOldLightOverride() {
        installed(200)
        manager.setApplicationNightMode(MODE_NIGHT_NO)
        start()
        assertEquals(mapOf("appColorScheme" to "dark"), prefs.all)
        assertEquals(MODE_NIGHT_YES, appMode)
        assertEquals(Dark, Settings(prefs).appColorScheme)
    }

    @Test fun startupReconcilesThePackageModeEvenIfKilledBetweenSavingAndApplying() {
        val settings = Settings(prefs)
        for ((choice, expected) in listOf(Auto to MODE_NIGHT_AUTO, Light to MODE_NIGHT_NO, Dark to MODE_NIGHT_YES)) {
            manager.setApplicationNightMode(if (choice == Dark) MODE_NIGHT_NO else MODE_NIGHT_YES)
            assertTrue(settings.saveAppColorScheme(choice))
            val before = prefs.all
            for (night in listOf(false, true)) {
                RuntimeEnvironment.setQualifiers(if (night) "+night" else "+notnight")
                val app = start()
                assertEquals(expected, appMode)
                assertEquals(AppAppearance(choice, choice == Dark || (choice == Auto && night)), app.appearance)
                assertEquals(before, prefs.all)
            }
        }
    }

    @Test fun autoResamplesSystemResourcesWhenApplicationAndCallbackAreStillOverridden() {
        RuntimeEnvironment.setQualifiers("+notnight")
        val forced = context.createConfigurationContext(Configuration().apply { uiMode = Configuration.UI_MODE_NIGHT_YES })
        manager.setApplicationNightMode(MODE_NIGHT_YES)
        installed(200)
        val upgrade = start(forced)
        assertEquals(AppAppearance(Dark, true), upgrade.appearance)
        assertTrue(upgrade.selectAppColorScheme(Settings(prefs), Auto))
        assertEquals(AppAppearance(Auto, false), upgrade.appearance)
        assertEquals(MODE_NIGHT_AUTO, appMode)

        // A cold start must also recover from a stale persisted package override.
        manager.setApplicationNightMode(MODE_NIGHT_YES)
        val app = start(forced)
        assertTrue(app.resources.configuration.isNightModeActive)
        assertFalse(Resources.getSystem().configuration.isNightModeActive)
        assertEquals(AppAppearance(Auto, false), app.appearance)
        assertEquals(MODE_NIGHT_AUTO, appMode)

        for (night in listOf(true, false, true)) {
            RuntimeEnvironment.setQualifiers(if (night) "+night" else "+notnight")
            app.onConfigurationChanged(forced.resources.configuration)
            assertEquals(AppAppearance(Auto, night), app.appearance)
        }
    }

    // Only the Android 14 framework jar is bundled. Exercise both sides of the real SDK guard
    // on that framework, restoring the field even on a failed assertion.
    @Test fun api30UsesOnlyTheResolvedState() = switchAt(30)

    @Test fun api31ReleasesM1EvenOnADarkDevice() = switchAt(31)

    @Test fun currentSdkReleasesM1EvenOnADarkDevice() = switchAt(Build.VERSION.SDK_INT)

    private fun switchAt(sdk: Int) {
        val original = Build.VERSION.SDK_INT
        val store = object : SharedPreferences by prefs {
            var edits = 0
            override fun edit(): SharedPreferences.Editor {
                edits++
                return prefs.edit()
            }
        }
        val base = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int) =
                if (name == "velo") store else super.getSharedPreferences(name, mode)
        }
        prefs.edit().putString("uiSize", "small").putString("boldBright", "light")
            .putFloat("fontSize", 17f).putString("colorScheme", "light").commit()
        RuntimeEnvironment.setQualifiers("+night")
        if (sdk >= 31) manager.setApplicationNightMode(MODE_NIGHT_YES)
        val requests = (shadowOf(manager) as Modes).requests
        requests.clear()
        try {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk)
            val app = start(base)
            assertEquals(AppAppearance(Dark, true), app.appearance)
            val settings = Settings(store)
            val before = store.all - "appColorScheme"
            val initialEdits = store.edits
            val expected = mutableListOf<Int>()
            if (sdk >= 31) expected += MODE_NIGHT_YES
            assertEquals(expected, requests)
            val switches = listOf(Auto to MODE_NIGHT_AUTO, Light to MODE_NIGHT_NO, Dark to MODE_NIGHT_YES,
                Light to MODE_NIGHT_NO, Auto to MODE_NIGHT_AUTO)
            for ((index, pair) in switches.withIndex()) {
                val (choice, mode) = pair
                if (sdk >= 31) expected += mode
                repeat(2) { assertTrue(app.selectAppColorScheme(settings, choice)) }
                assertEquals(expected, requests)
                assertEquals(AppAppearance(choice, choice != Light), app.appearance)
                for (night in listOf(false, true)) {
                    RuntimeEnvironment.setQualifiers(if (night) "+night" else "+notnight")
                    repeat(3) {
                        app.onConfigurationChanged(context.resources.configuration)
                        app.refreshAppearance()
                    }
                    assertEquals(AppAppearance(choice, choice == Dark || (choice == Auto && night)), app.appearance)
                    assertEquals(choice, settings.appColorScheme)
                    assertEquals(before, store.all - "appColorScheme")
                    assertEquals(initialEdits + index + 1, store.edits)
                    assertEquals(expected, requests)
                }
            }
            // Start again in daylight with the saved Auto choice. Even without a callback, a
            // warm activity must pick up a change which happened while it was away.
            RuntimeEnvironment.setQualifiers("+notnight")
            val restarted = start(base)
            if (sdk >= 31) expected += MODE_NIGHT_AUTO
            assertEquals(AppAppearance(Auto, false), restarted.appearance)
            RuntimeEnvironment.setQualifiers("+night")
            restarted.refreshAppearance()
            assertEquals(AppAppearance(Auto, true), restarted.appearance)
            assertEquals(initialEdits + switches.size, store.edits)
            assertEquals(expected, requests)
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", original)
        }
    }

    @Test fun aRejectedSelectionChangesNeitherThePublishedStateNorTheOverride() {
        val disk = FakePrefs()
        val settings = Settings(disk)
        assertTrue(settings.saveAppColorScheme(Light))
        val app = startWith(disk)
        disk.commitsFail = true
        assertFalse(app.selectAppColorScheme(settings, Auto))
        assertEquals(Light, settings.appColorScheme)
        assertEquals(AppAppearance(Light, false), app.appearance)
        assertEquals(listOf(MODE_NIGHT_NO), (shadowOf(manager) as Modes).requests)
    }
}
