package io.github.yhzion.velo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsAppearanceTest {
    @Test fun retiredColorSchemeIsNotReadWhenRestoringOtherSettings() {
        val prefs = FakePrefs()
        // Even a non-string at the retired key must not affect startup.
        prefs.edit().putInt("colorScheme", 1).putBoolean("keepScreenOn", true).apply()
        assertTrue(Settings(prefs).keepScreenOn)
    }

    @Test fun retiredPaneColorsStayUntouchedAcrossSettingsChangesAndRestart() {
        val prefs = FakePrefs()
        prefs.edit().putString("paneHighlight", "custom").putString("paneHighlightCustom", "#f2A65a").commit()
        val settings = Settings(prefs)
        val saved = prefs.all
        settings.saveTextContrast(false)
        prefs.flush()
        prefs.crash()
        assertFalse(Settings(prefs).textContrast)
        assertEquals(saved, prefs.all - "textContrast")

        // A key of the wrong type would throw if startup still tried to read the retired string.
        prefs.edit().putInt("paneHighlight", 3).putInt("paneHighlightCustom", 4).commit()
        val untouched = prefs.all
        assertFalse(Settings(prefs).textContrast)
        assertEquals(untouched, prefs.all)
    }

    @Test fun improveTextContrastIsOnByDefaultAndStaysAsThePersonLeftIt() {
        // On, as in Rex, until the person turns it off.
        assertTrue(Settings(FakePrefs()).textContrast)
        val prefs = FakePrefs()
        Settings(prefs).saveTextContrast(false)
        assertFalse(Settings(prefs).textContrast)
        Settings(prefs).saveTextContrast(true)
        assertTrue(Settings(prefs).textContrast)
    }
}
