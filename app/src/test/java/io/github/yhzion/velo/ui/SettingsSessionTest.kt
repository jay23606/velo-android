package io.github.yhzion.velo.ui

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsSessionTest {
    private fun restore(category: String?, level: String? = null, license: String? = null, remote: String? = null): SettingsSession {
        val saved = arrayListOf(category, level, license, remote, "커서 두께", 17)
        return checkNotNull(SettingsSession.Saver.restore(saved)).also {
            assertEquals("커서 두께", it.query)
            assertEquals(17, it.generation)
        }
    }

    @Test fun oldEditorsKeepTheirOwnParentAndCategoryOnlyRoutesStillOpen() {
        for (level in listOf(SettingsLevel.Font, SettingsLevel.Cursor, SettingsLevel.Highlight)) {
            val page = restore("Appearance", level.name)
            assertEquals(level, page.level)
            assertEquals(level.category, page.category)
        }
        assertEquals(SettingsCategory.Workspace, restore("Appearance").category)
        assertEquals(SettingsCategory.Workspace, restore("Workspace").category)
    }

    @Test fun savedTargetsSurviveByIdAndMissingIdsReturnToTheirLists() {
        val host = restore("Remotes", "RemoteDetails", remote = "r1")
        assertEquals(SettingsCategory.Remotes, host.category)
        assertEquals("r1", host.remoteId)
        assertEquals(SettingsLevel.RemoteDetails, host.level)
        assertNull(restore("Remotes", "RemoteDetails").level)
        for (id in listOf("go-modules", "go:golang.org/x/crypto", "artwork:neovim")) {
            val page = restore("About", "License", license = id)
            assertEquals(SettingsCategory.About, page.category)
            assertEquals(SettingsLevel.License, page.level)
            assertEquals(id, page.license)
        }
        assertEquals(SettingsLevel.Licenses, restore("About", "License").level)
    }

    @Test fun unknownNamesFallBackToTheMostSpecificSurvivingDestination() {
        assertNull(restore("Unknown", "Gone").category)
        assertEquals(SettingsCategory.Keyboard, restore("Keyboard", "Gone").category)
        assertEquals(SettingsLevel.Cursor.category, restore("Unknown", "Cursor").category)
        assertNull(restore("Remotes", "Gone", remote = "r1").remoteId)
        assertNull(restore("About", "Gone", license = "go-modules").license)
    }

    @Test fun savedNamesAreIndependentOfLabels() {
        for (level in SettingsLevel.entries) {
            val page = SettingsSession(SettingsRoute(level.category, level, license = "go-modules", remoteId = "r1"), 3)
            val saved = with(SettingsSession.Saver) { SaverScope { true }.save(page) }!!
            val restored = SettingsSession.Saver.restore(saved)!!
            assertEquals(level, restored.level)
            assertEquals(level.category, restored.category)
            assertEquals(3, restored.generation)
        }
    }
}
