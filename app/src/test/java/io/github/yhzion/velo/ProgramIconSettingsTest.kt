package io.github.yhzion.velo

import io.github.yhzion.velo.ui.icon.ShellIconTheme
import io.github.yhzion.velo.ui.icon.TabIconColorMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ProgramIconSettingsTest {
    @Test fun defaultsIgnoreUnknownValues() {
        val prefs = FakePrefs()
        repeat(2) {
            val settings = Settings(prefs)
            assertEquals(TabIconColorMode.Always, settings.tabIconColorMode)
            assertEquals(ShellIconTheme.Default, settings.shellIconTheme)
            prefs.edit().putString("tabIconColorMode", "future").putString("shellIconTheme", "future").apply()
        }
    }

    @Test fun everyPairSurvivesARecreatedSettingsInstance() {
        val prefs = FakePrefs()
        assertEquals(listOf("always", "activePanes", "activeTabs", "never"), TabIconColorMode.entries.map { it.saved })
        assertEquals(listOf("default", "theme", "accent"), ShellIconTheme.entries.map { it.saved })
        for (mode in TabIconColorMode.entries) for (shell in ShellIconTheme.entries) {
            Settings(prefs).saveTabIconColorMode(mode)
            Settings(prefs).saveShellIconTheme(shell)
            val restored = Settings(prefs)
            assertEquals(mode, restored.tabIconColorMode)
            assertEquals(shell, restored.shellIconTheme)
            assertEquals(mode.saved, prefs.getString("tabIconColorMode", null))
            assertEquals(shell.saved, prefs.getString("shellIconTheme", null))
        }
    }
}
