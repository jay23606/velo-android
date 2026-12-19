package io.github.yhzion.velo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsOverviewVisibilityTest {
    @Test fun bothTogglesDefaultOff() {
        val s = Settings(FakePrefs())
        assertFalse(s.overviewNewTabCard)
        assertFalse(s.overviewNewSessionChip)
    }

    @Test fun eachTogglePersistsAndReloadsIndependently() {
        val prefs = FakePrefs()
        val s = Settings(prefs)
        s.saveOverviewNewTabCard(true)
        assertTrue(s.overviewNewTabCard)
        assertFalse(s.overviewNewSessionChip)
        assertTrue(Settings(prefs).overviewNewTabCard)
        assertFalse(Settings(prefs).overviewNewSessionChip)

        s.saveOverviewNewTabCard(false)
        s.saveOverviewNewSessionChip(true)
        assertFalse(s.overviewNewTabCard)
        assertTrue(s.overviewNewSessionChip)
        assertFalse(Settings(prefs).overviewNewTabCard)
        assertTrue(Settings(prefs).overviewNewSessionChip)
        assertEquals(true, prefs.getBoolean("overviewNewSessionChip", false))
        assertEquals(false, prefs.getBoolean("overviewNewTabCard", true))
    }
}
