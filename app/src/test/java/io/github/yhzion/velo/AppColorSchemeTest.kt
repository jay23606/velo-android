package io.github.yhzion.velo

import android.content.SharedPreferences
import android.content.res.Configuration
import io.github.yhzion.velo.AppColorScheme.Auto
import io.github.yhzion.velo.AppColorScheme.Dark
import io.github.yhzion.velo.AppColorScheme.Light
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppColorSchemeTest {
    private val day = Configuration.UI_MODE_TYPE_NORMAL or Configuration.UI_MODE_NIGHT_NO
    private val night = Configuration.UI_MODE_TYPE_NORMAL or Configuration.UI_MODE_NIGHT_YES

    @Test fun onlyAutoFollowsTheCurrentSystemAppearance() {
        assertNull(Auto.darkOverride)
        assertEquals(false, Light.darkOverride)
        assertEquals(true, Dark.darkOverride)
        assertEquals(listOf(false, true, false), listOf(day, night, day).map(Auto::isDark))
        for (mode in listOf(day, night, Configuration.UI_MODE_NIGHT_UNDEFINED)) {
            assertFalse(Light.isDark(mode))
            assertTrue(Dark.isDark(mode))
        }
        assertTrue(Auto.isDark(Configuration.UI_MODE_NIGHT_UNDEFINED))
    }

    @Test fun aChoiceSurvivesProcessDeathWithoutChangingOtherSettings() {
        val prefs = FakePrefs()
        prefs.edit().putString("uiSize", "small").putString("tabIconColorMode", "never")
            .putString("paneHighlightCustom", "F2A65A").putString("keyBarSurface", "off")
            .putFloat("fontSize", 17f).putString("boldBright", "light").putBoolean("textContrast", false)
            .putString("cursorStyle", "bar").putString("colorScheme", "light").commit()
        val settings = Settings(prefs)
        val before = prefs.all
        assertEquals(Dark, settings.appColorScheme)
        for ((choice, saved) in listOf(Light to "light", Dark to "dark", Auto to "auto")) {
            assertTrue(settings.saveAppColorScheme(choice))
            assertEquals(choice, settings.appColorScheme)
            prefs.crash()
            assertEquals(choice, Settings(prefs).appColorScheme)
            assertEquals(before + ("appColorScheme" to saved), prefs.all)
        }
    }

    @Test fun anExplicitSaveCannotRelyOnAnUnflushedValue() {
        val prefs = FakePrefs()
        val settings = Settings(prefs)
        prefs.edit().putString("appColorScheme", "light").apply()
        assertTrue(settings.saveAppColorScheme(Light))
        prefs.crash()
        assertEquals(Light, settings.appColorScheme)
    }

    @Test fun aFailedSaveKeepsTheLastChoiceInMemoryAndOnDisk() {
        val prefs = FakePrefs()
        prefs.edit().putString("appColorScheme", "light").commit()
        val settings = Settings(prefs)
        prefs.commitsFail = true
        assertFalse(settings.saveAppColorScheme(Auto))
        assertEquals(Light, settings.appColorScheme)
        assertEquals(Light, Settings(prefs).appColorScheme)
        prefs.crash()
        assertEquals(Light, Settings(prefs).appColorScheme)
    }

    @Test fun rejectedWritesRestoreTheRawValueOrAbsenceEvenIfAnotherEditReachesDisk() {
        val key = "appColorScheme"
        val seeds = listOf<SharedPreferences.Editor.() -> Unit>(
            { remove(key) }, { putString(key, "unknown") }, { putInt(key, 1) }, { putLong(key, 2L) },
            { putFloat(key, 3f) }, { putBoolean(key, true) }, { putStringSet(key, setOf("auto", "light")) },
        )
        for (seed in seeds) {
            val prefs = FakePrefs()
            prefs.edit().apply(seed).putString("colorScheme", "light").commit()
            val settings = Settings(prefs)
            prefs.flush()
            val before = prefs.all
            prefs.commitsFail = true
            repeat(2) {
                assertFalse(settings.saveAppColorScheme(Auto))
                assertEquals(before, prefs.all)
                assertEquals(Dark, settings.appColorScheme)
            }
            prefs.commitsFail = false
            prefs.edit().putBoolean("other", true).commit()
            prefs.crash()
            assertEquals(before + ("other" to true), prefs.all)
            assertTrue(settings.saveAppColorScheme(Light))
            prefs.crash()
            assertEquals(Light, settings.appColorScheme)
        }
    }

    @Test fun missingAndMalformedValuesAreDarkUntilAnExplicitChoice() {
        for (bad in listOf(null, "", "Light", "auto ", "system", 1)) {
            val prefs = FakePrefs()
            if (bad is Int) prefs.edit().putInt("appColorScheme", bad).commit()
            if (bad is String) prefs.edit().putString("appColorScheme", bad).commit()
            val settings = Settings(prefs)
            assertEquals(Dark, settings.appColorScheme)
            assertEquals(bad, prefs.all["appColorScheme"])
            assertTrue(settings.saveAppColorScheme(Auto))
            prefs.crash()
            assertEquals(Auto, Settings(prefs).appColorScheme)
        }
    }

    @Test fun systemChangesDoNotEvenOpenAnEditor() {
        val prefs = FakePrefs()
        prefs.edit().putString("appColorScheme", "auto").commit()
        val store = object : SharedPreferences by prefs {
            var edits = 0
            override fun edit(): SharedPreferences.Editor {
                edits++
                return prefs.edit()
            }
        }
        val settings = Settings(store)
        val before = store.edits
        assertEquals(listOf(true, false, true), listOf(night, day, night).map { settings.appColorScheme.isDark(it) })
        assertEquals(before, store.edits)
        assertEquals("auto", prefs.getString("appColorScheme", null))
    }
}
