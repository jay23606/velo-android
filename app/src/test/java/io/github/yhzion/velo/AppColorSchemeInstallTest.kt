package io.github.yhzion.velo

import android.app.UiModeManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageInfo
import android.content.res.Configuration
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.AppColorScheme.Auto
import io.github.yhzion.velo.AppColorScheme.Dark
import io.github.yhzion.velo.AppColorScheme.Light
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.core.ConnectionEnds
import io.github.yhzion.velo.ui.FakeRailRules
import io.github.yhzion.velo.ui.FakeRailShake
import io.github.yhzion.velo.ui.FakeRailTapJudges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
class AppColorSchemeInstallTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs by lazy { context.getSharedPreferences("velo", Context.MODE_PRIVATE) }

    private fun profileWith(local: FakePrefs) = object : ContextWrapper(context) {
        override fun getSharedPreferences(name: String, mode: Int) =
            if (name == "velo") local else super.getSharedPreferences(name, mode)
    }

    private fun installed(first: Long, updated: Long) {
        shadowOf(context.packageManager).installPackage(PackageInfo().apply {
            packageName = context.packageName
            firstInstallTime = first
            lastUpdateTime = updated
        })
    }

    @Test fun aNewInstallKeepsAutoThroughSettingsStartupAndAnInPlaceUpdate() {
        installed(100, 100)
        assertTrue(prefs.all.isEmpty())
        assertEquals(Auto, AppColorScheme.initialize(context))
        assertEquals(mapOf("appColorScheme" to "auto", TINT_WITH_THEME to true), prefs.all)
        assertTrue(Settings(prefs).tintWithTheme)
        assertEquals(Auto, Settings(prefs).appColorScheme)
        // Constructing Settings already writes this key, even if the user never changes anything.
        assertTrue(prefs.contains("tailnetControlLocked"))
        val afterStartup = prefs.all
        installed(100, 200)
        repeat(2) {
            assertEquals(Auto, AppColorScheme.initialize(context))
            assertEquals(Auto, Settings(prefs).appColorScheme)
            assertEquals(afterStartup, prefs.all)
        }
    }

    /** #1115: an upgrade writes nothing for Tint with theme, so it reads off until the person turns it on, and a start never changes that. */
    @Test fun anUpgradeLeavesTintWithThemeOffUntilThePersonTurnsItOn() {
        installed(100, 200)
        prefs.edit().putString("uiSize", "large").commit()
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertEquals(mapOf("uiSize" to "large", "appColorScheme" to "dark"), prefs.all)
        assertFalse(Settings(prefs).tintWithTheme)
        Settings(prefs).saveTintWithTheme(true)
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertTrue(Settings(prefs).tintWithTheme)
        Settings(prefs).saveTintWithTheme(false)
        assertFalse(Settings(prefs).tintWithTheme)
    }

    /** #1115: a tint the person turned off while the first write was pending is not turned back on by the retry. */
    @Test fun anExplicitTintOffSurvivesTheFreshInstallRetry() {
        installed(100, 100)
        val local = FakePrefs().apply { commitsFail = true }
        val profile = profileWith(local)
        assertEquals(Dark, AppColorScheme.initialize(profile))
        local.commitsFail = false
        Settings(local).saveTintWithTheme(false)
        assertEquals(Auto, AppColorScheme.initialize(profile))
        local.crash()
        assertFalse(Settings(local).tintWithTheme)
    }

    @Test fun aNewProfileInstalledAfterThePackageUpdateKeepsAutoOnRestart() {
        installed(200, 100)
        val local = FakePrefs()
        val profile = profileWith(local)
        assertEquals(Auto, AppColorScheme.initialize(profile))
        local.crash()
        assertEquals("auto", local.getString("appColorScheme", null))
        installed(200, 300)
        assertEquals(Auto, AppColorScheme.initialize(profile))
        assertEquals(Auto, Settings(local).appColorScheme)
    }

    @Test fun aLaterProfileInstallDoesNotReplaceRestoredPreferencesOrAnExplicitChoice() {
        installed(200, 100)
        prefs.edit().putString("uiSize", "large").commit()
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertEquals(mapOf("uiSize" to "large", "appColorScheme" to "dark"), prefs.all)
        for (choice in listOf(Light, Auto, Dark)) {
            assertTrue(AppColorScheme.save(prefs, choice))
            val before = prefs.all
            assertEquals(choice, AppColorScheme.initialize(context))
            assertEquals(before, prefs.all)
        }
    }

    @Test fun aLaterProfileInstallWithOnlyRestoredFilesStaysDark() {
        installed(200, 100)
        val restored = context.filesDir.resolve("terminal-fonts")
        assertTrue(restored.mkdir())
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertEquals("dark", prefs.getString("appColorScheme", null))
        assertTrue(restored.isDirectory)
    }

    @Test fun aLaterProfileInstallWithOnlyAnotherStoreStaysDark() {
        installed(200, 100)
        val other = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
        other.edit().putBoolean("automatic", false).commit()
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertEquals(mapOf("automatic" to false), other.all)
    }

    @Test fun aMissingPackageUpdateTimeCannotProveAFreshProfile() {
        installed(200, 0)
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertEquals("dark", prefs.getString("appColorScheme", null))
    }

    @Test fun anUntouchedOlderInstallCanHaveNoPreferencesAtAll() {
        installed(100, 200)
        val manager = context.getSystemService(UiModeManager::class.java)!!
        manager.setApplicationNightMode(UiModeManager.MODE_NIGHT_NO)
        assertTrue(prefs.all.isEmpty())
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertEquals(mapOf("appColorScheme" to "dark"), prefs.all)
        assertEquals(Dark, Settings(prefs).appColorScheme)
        assertEquals(UiModeManager.MODE_NIGHT_NO, shadowOf(manager).applicationNightMode)
    }

    @Test fun restoredSettingsOutweighMatchingInstallTimesAndAnExplicitChoiceSurvivesUpdates() {
        installed(200, 200)
        prefs.edit().putString("colorScheme", "light").putString("uiSize", "large")
            .putString("boldBright", "dark").putFloat("fontSize", 16f).commit()
        val before = prefs.all
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertEquals(before + ("appColorScheme" to "dark"), prefs.all)
        val settings = Settings(prefs)
        assertTrue(settings.saveAppColorScheme(Light))
        installed(200, 300)
        assertEquals(Light, AppColorScheme.initialize(context))
        assertEquals(Light, Settings(prefs).appColorScheme)
    }

    @Test fun aRestoreMayLeaveOnlyAnotherVeloStore() {
        installed(200, 200)
        val updates = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
        updates.edit().putBoolean("automatic", false).commit()
        assertTrue(prefs.all.isEmpty())
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertEquals(mapOf("automatic" to false), updates.all)
    }

    @Test fun restoredFilesCanOutliveThePreferences() {
        installed(200, 200)
        val fonts = context.filesDir.resolve("terminal-fonts")
        assertTrue(fonts.mkdir())
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertTrue(fonts.isDirectory)
    }

    @Test fun aClearedPreferenceFileIsStillEvidenceOfAPriorInstall() {
        installed(200, 200)
        prefs.edit().putString("uiSize", "large").commit()
        prefs.edit().clear().commit()
        assertTrue(prefs.all.isEmpty())
        assertEquals(Dark, AppColorScheme.initialize(context))
    }

    @Test fun initializingCannotReplaceAnUnreadableStoreWithJustTheScheme() {
        installed(200, 200)
        val xml = context.dataDir.resolve("shared_prefs/velo.xml")
        xml.parentFile!!.mkdirs()
        val truncated = """<map><string name="uiSize">small</string><string name="appColorScheme">"""
        xml.writeText(truncated)
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertEquals(truncated, xml.readText())
    }

    @Test fun aCorruptLegacyBackupCannotBeReplacedWithAStartupDefault() {
        installed(100, 100)
        val backup = context.dataDir.resolve("shared_prefs/velo.xml.bak")
        backup.parentFile!!.mkdirs()
        val truncated = """<map><string name="colorScheme">light"""
        backup.writeText(truncated)
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertTrue(prefs.all.isEmpty())
        // Android may move the backup back to the primary path when loading it.
        assertEquals(truncated, listOf(backup, backup.resolveSibling("velo.xml")).single { it.exists() }.readText())
    }

    @Test fun theMigrationAloneIsNeverProofOfAFreshInstall() {
        installed(100, 100)
        prefs.edit().putBoolean("tailnetControlLocked", false).commit()
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertEquals(mapOf("tailnetControlLocked" to false, "appColorScheme" to "dark"), prefs.all)
    }

    @Test fun missingPackageInformationCannotProveAFreshInstall() {
        val unknown = object : ContextWrapper(context) {
            override fun getPackageName() = "missing.package"
        }
        assertEquals(Dark, AppColorScheme.initialize(unknown))
        assertEquals("dark", prefs.getString("appColorScheme", null))
    }

    @Test fun twoUnsetTimestampsAreNotEvidenceOfANewInstall() {
        installed(0, 0)
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertEquals("dark", prefs.getString("appColorScheme", null))
    }

    @Test fun deniedPackageInformationDoesNotOverrideAnExplicitChoice() {
        val denied = object : ContextWrapper(context) {
            override fun getPackageName(): String = throw SecurityException()
        }
        assertEquals(Dark, AppColorScheme.initialize(denied))
        assertTrue(Settings(prefs).saveAppColorScheme(Auto))
        assertEquals(Auto, AppColorScheme.initialize(denied))
    }

    @Test fun theMigrationPreservesTheFirstDecisionOnlyForTheSameInstall() {
        retryAfterMigration(first = 100, expected = Auto)
        retryAfterMigration(first = 300, expected = Dark)
    }

    private fun retryAfterMigration(first: Long, expected: AppColorScheme) {
        installed(100, 100)
        val local = FakePrefs().apply { commitsFail = true }
        val profile = profileWith(local)
        assertEquals(Dark, AppColorScheme.initialize(profile))
        Settings(local)
        local.commitsFail = false
        local.flush()
        local.crash()
        installed(first, first)
        assertEquals(expected, AppColorScheme.initialize(profile))
        local.crash()
        assertEquals(mapOf("tailnetControlLocked" to false, "appColorScheme" to expected.name.lowercase()) +
            if (expected == Auto) mapOf(TINT_WITH_THEME to true) else emptyMap(), local.all)
    }

    @Test fun anInitialWriteFailureFallsBackToDarkAndCanBeRetried() {
        installed(100, 100)
        val local = FakePrefs().apply { commitsFail = true }
        val full = profileWith(local)
        assertEquals(Dark, AppColorScheme.initialize(full))
        assertFalse(local.contains("appColorScheme"))
        local.crash()
        assertTrue(local.all.isEmpty())
        local.commitsFail = false
        assertEquals(Auto, AppColorScheme.initialize(full))
        local.crash()
        assertEquals(Auto, Settings(local).appColorScheme)
    }

    @Test fun evenWithFreshTimestampsAnInvalidChoiceIsSafeAndLeftAlone() {
        installed(100, 100)
        prefs.edit().putInt("appColorScheme", 1).commit()
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertEquals(Dark, Settings(prefs).appColorScheme)
        assertEquals(1, prefs.getInt("appColorScheme", 0))
        prefs.edit().putString("appColorScheme", "unknown").commit()
        assertEquals(Dark, AppColorScheme.initialize(context))
        assertEquals("unknown", prefs.getString("appColorScheme", null))
    }

    @Test fun switchingFromForcedDarkToAutoRequiresClearingTheOverrideEvenOnADarkDevice() {
        installed(100, 200)
        val manager = context.getSystemService(UiModeManager::class.java)!!
        manager.setApplicationNightMode(UiModeManager.MODE_NIGHT_YES)
        RuntimeEnvironment.setQualifiers("+night")
        assertEquals(Dark, AppColorScheme.initialize(context))
        val settings = Settings(prefs)
        assertEquals(true, settings.appColorScheme.darkOverride)
        assertTrue(settings.saveAppColorScheme(Auto))
        val choice = settings.appColorScheme
        assertNull(choice.darkOverride)
        assertTrue(choice.isDark(Resources.getSystem().configuration.uiMode))

        // Model a stale activity configuration separately: the shadow records the override only.
        RuntimeEnvironment.setQualifiers("+notnight")
        val stale = context.createConfigurationContext(Configuration().apply {
            uiMode = Configuration.UI_MODE_NIGHT_YES
        })
        assertTrue(stale.resources.configuration.isNightModeActive)
        assertFalse(choice.isDark(Resources.getSystem().configuration.uiMode))
        RuntimeEnvironment.setQualifiers("+night")
        assertTrue(choice.isDark(Resources.getSystem().configuration.uiMode))
        assertEquals(Auto, AppColorScheme.initialize(context))
        // F2 owns actually changing the override. Reading and saving a choice cannot do it.
        assertEquals(UiModeManager.MODE_NIGHT_YES, shadowOf(manager).applicationNightMode)
    }

    @Test
    @Config(shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
    fun aRestartedCoreGetsOnlyTheAppliedColorsRegardlessOfShellMode() {
        val selection = terminalPresets.first()
        assertTrue(Settings(prefs).applyTerminalPalette(PaletteSlot.Dark, selection))
        val settings = Settings(prefs)
        val env = CoreEnv(emptyArray(), 1f, 1f, GlyphRasterizer(context.assets), settings, HostStore(prefs))
        val commands = ShadowVeloCore.commands
        commands.clear()
        val connection = HostConnection("https://test.invalid", env, initiallyParked = false, waitForNode = true,
            onConnectivityChanged = {})
        try {
            val setting = """{"op":"setting","key":"terminalPalette","value":${selection.wire()}}"""
            assertEquals(listOf(setting), commands.filter { "terminalPalette" in it })
            for (choice in AppColorScheme.entries) {
                commands.clear()
                assertTrue(settings.saveAppColorScheme(choice))
                assertTrue(commands.isEmpty())
                connection.pushSettings()
                assertEquals(listOf(setting), commands.filter { "terminalPalette" in it })
            }
            // Returning to the remote default sends the empty clear even after a local palette was applied.
            assertTrue(settings.applyTerminalPalette(PaletteSlot.Dark, TerminalPalette.Remote))
            commands.clear()
            connection.pushSettings()
            assertEquals(listOf("""{"op":"setting","key":"terminalPalette","value":[]}"""),
                commands.filter { "terminalPalette" in it })
            // Each slot's look goes to a core of the appearance that resolves to it (#1116).
            val paper = terminalPresets.single { it.name == "Paper" }
            assertTrue(settings.applyTerminalPalette(PaletteSlot.Light, paper))
            assertTrue(settings.applyTerminalPalette(PaletteSlot.Dark, selection))
            commands.clear()
            env.isDark = false
            connection.pushTerminalPalette()
            assertEquals(listOf("""{"op":"setting","key":"terminalPalette","value":${paper.wire()}}"""),
                commands.filter { "terminalPalette" in it })
            // Both slots' looks go first, Light then Dark: a block may hold the other one from before (#1158).
            assertEquals("""{"op":"setting","key":"terminalLooks","value":[${paper.wire()},${selection.wire()}]}""",
                commands.first())
            commands.clear()
            env.isDark = true
            connection.pushSettings()
            assertEquals(listOf(setting), commands.filter { "terminalPalette" in it })
        } finally {
            connection.destroy()
            commands.clear()
        }
    }

    @Test
    @Config(shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
    fun savingAChoiceSendsNothingAndLeavesTheTerminalSettingsIdentical() {
        prefs.edit().putString("boldBright", "light").putString("cursorStyle", "bar").commit()
        val settings = Settings(prefs)
        val env = CoreEnv(emptyArray(), 1f, 1f, GlyphRasterizer(context.assets), settings, HostStore(prefs))
        val commands = ShadowVeloCore.commands
        commands.clear()
        val connection = HostConnection("https://test.invalid", env, initiallyParked = false, waitForNode = true,
            onConnectivityChanged = {})
        try {
            val initial = commands.toList()
            assertTrue(initial.any { "boldBright" in it })
            assertTrue(initial.none { "appColorScheme" in it })
            for (choice in listOf(Light, Dark, Auto)) {
                commands.clear()
                assertTrue(settings.saveAppColorScheme(choice))
                assertTrue(commands.isEmpty())
                connection.pushSettings()
                assertEquals(initial, commands)
            }
        } finally {
            connection.destroy()
            commands.clear()
        }
    }

    @Test
    @Config(shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
    fun applyingAndUndoingTheTerminalPaletteReachesEveryConnectedCore() {
        val app = AppController(context, FakeRailRules(), FakeRailTapJudges()::make, FakeRailShake(), FakeKeySoundCore())
        try {
            app.addRemote("one", "https://palette-one.example.ts.net")
            app.addRemote("two", "https://palette-two.example.ts.net")
            val cores = ShadowVeloCore.starts.toList().takeLast(2)
            assertEquals(2, cores.distinct().size)
            val selection = terminalPresets.first()
            assertTrue(app.settings.applyTerminalPalette(PaletteSlot.Dark, selection))
            ShadowVeloCore.commandsByCore.clear()
            app.setting(TERMINAL_PALETTE_SETTING, app.settings.terminalPalettes.dark.active.wire())
            val applied = """{"op":"setting","key":"terminalPalette","value":${selection.wire()}}"""
            for (core in cores) {
                assertEquals(applied, ShadowVeloCore.commandsByCore[core].orEmpty().single { "terminalPalette" in it })
            }
            assertTrue(app.settings.undoTerminalPalette(PaletteSlot.Dark))
            ShadowVeloCore.commandsByCore.clear()
            app.setting(TERMINAL_PALETTE_SETTING, app.settings.terminalPalettes.dark.active.wire())
            for (core in cores) {
                assertEquals("""{"op":"setting","key":"terminalPalette","value":[]}""",
                    ShadowVeloCore.commandsByCore[core].orEmpty().single { "terminalPalette" in it })
            }
        } finally {
            app.destroy()
            ShadowVeloCore.commandsByCore.clear()
            ConnectionEnds.forget("https://palette-one.example.ts.net")
            ConnectionEnds.forget("https://palette-two.example.ts.net")
        }
    }

    @Test
    @Config(application = VeloApplication::class, shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
    fun switchingTheResolvedAppearanceTellsEveryCoreTheLookOfTheAppearancesSlot() {
        val app = ApplicationProvider.getApplicationContext<VeloApplication>()
        // What the application's own controller is, with the test's stand-ins for the core's rules, told the app's appearance.
        val controller = AppController(app, FakeRailRules(), FakeRailTapJudges()::make, FakeRailShake(), FakeKeySoundCore(),
            appIsDark = app.appearance.isDark)
        ReflectionHelpers.setField(app.controller, "value", controller)
        app.controller.acquire(this)
        try {
            val harbor = terminalPresets.single { it.name == "Harbor" }
            val paper = terminalPresets.single { it.name == "Paper" }
            assertTrue(controller.settings.applyTerminalPalette(PaletteSlot.Light, paper))
            assertTrue(controller.settings.applyTerminalPalette(PaletteSlot.Dark, harbor))
            controller.addRemote("one", "https://palette-one.example.ts.net")
            controller.addRemote("two", "https://palette-two.example.ts.net")
            val cores = ShadowVeloCore.starts.toList().takeLast(2)
            assertEquals(2, cores.distinct().size)
            fun palettes(): Map<Long, List<String>> {
                val sent = ShadowVeloCore.commandsByCore
                return cores.associateWith { core -> sent[core].orEmpty().filter { "terminalPalette" in it } }
            }
            val dark = """{"op":"setting","key":"terminalPalette","value":${harbor.wire()}}"""
            val light = """{"op":"setting","key":"terminalPalette","value":${paper.wire()}}"""
            val none = cores.associateWith { emptyList<String>() }
            // Each core connects under the appearance the app resolves to at start.
            val startLook = if (app.appearance.isDark) dark else light
            assertEquals(cores.associateWith { listOf(startLook) }, palettes())
            ShadowVeloCore.commandsByCore.clear()
            assertTrue(app.selectAppColorScheme(controller.settings, AppColorScheme.Dark))
            // Auto follows the system: light by day.
            assertTrue(app.selectAppColorScheme(controller.settings, AppColorScheme.Auto))
            assertEquals(cores.associateWith { listOf(light) }, palettes())
            // A refresh that resolves to the same appearance sends nothing; night is a configuration change.
            ShadowVeloCore.commandsByCore.clear()
            app.refreshAppearance()
            assertEquals(none, palettes())
            RuntimeEnvironment.setQualifiers("+night")
            app.refreshAppearance()
            assertEquals(cores.associateWith { listOf(dark) }, palettes())
            ShadowVeloCore.commandsByCore.clear()
            assertTrue(app.selectAppColorScheme(controller.settings, AppColorScheme.Dark))
            assertEquals(none, palettes())
            assertTrue(app.selectAppColorScheme(controller.settings, AppColorScheme.Light))
            assertEquals(cores.associateWith { listOf(light) }, palettes())
            // The choice in use resolves to the same appearance and sends nothing.
            ShadowVeloCore.commandsByCore.clear()
            assertTrue(app.selectAppColorScheme(controller.settings, AppColorScheme.Light))
            assertEquals(none, palettes())
            // A core that connects after a change is given the current appearance's look with its other settings.
            controller.addRemote("three", "https://palette-three.example.ts.net")
            assertEquals(listOf(light), ShadowVeloCore.commandsByCore[ShadowVeloCore.starts.last()].orEmpty().filter { "terminalPalette" in it })
        } finally {
            app.controller.release(this, forGood = true)
            ShadowVeloCore.commandsByCore.clear()
            ConnectionEnds.forget("https://palette-one.example.ts.net")
            ConnectionEnds.forget("https://palette-two.example.ts.net")
            ConnectionEnds.forget("https://palette-three.example.ts.net")
        }
    }
}
