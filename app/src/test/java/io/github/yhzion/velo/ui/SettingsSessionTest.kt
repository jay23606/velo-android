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
        for (level in listOf(SettingsLevel.Font, SettingsLevel.Cursor)) {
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

    @Test fun onlyPendingRowsSurviveAndTheOriginalSixFieldsStayInPlace() {
        fun save(session: SettingsSession) = with(SettingsSession.Saver) { SaverScope { true }.save(session) }!!
        val host = SettingsRoute(SettingsCategory.Remotes, SettingsLevel.RemoteDetails, remoteId = "lab", setting = "remote-details-host-key")
        for (route in listOf(host, settingRoute("ssh-import-key"), settingRoute("remotes-program-copy"), settingRoute("workspace-minimized"))) {
            val page = SettingsSession(SettingsRoute(), 17).apply {
                query = "검색"
                go(route)
            }
            if (route.level == SettingsLevel.SshKey) page.slot(KeyFormSlot) { KeyForm() }.locked = "private draft"
            val original = arrayListOf(route.category?.name, route.level?.name, null, route.remoteId, page.query, 17)
            assertNull(SettingsSession.Saver.restore(original)!!.shown.tag)
            val pending = save(page)
            assertEquals(original + route.setting, pending)
            val restored = SettingsSession.Saver.restore(pending)!!
            assertEquals(route, SettingsRoute(restored.category, restored.level, remoteId = restored.remoteId, setting = restored.shown.tag))
            assertEquals(17, restored.generation)
            assertEquals(page.query, restored.query)
            restored.shown.shown()
            assertEquals(original, save(restored))
            assertNull(SettingsSession.Saver.restore(save(restored))!!.shown.tag)
        }
    }

    @Test fun aStaleRowCannotRedirectTheSavedPageOrSupplyAMissingRemote() {
        fun restore(level: String?, remote: String?, tag: String) =
            SettingsSession.Saver.restore(arrayListOf("Remotes", level, null, remote, "", 0, tag))!!
        val missing = restore("RemoteDetails", null, "remote-details-host-key")
        assertNull(missing.level)
        assertNull(missing.shown.tag)
        for (tag in listOf("remotes-program-copy", "ssh-import-key", "unknown")) {
            val page = restore("RemoteDetails", "lab", tag)
            assertEquals(SettingsLevel.RemoteDetails, page.level)
            assertEquals("lab", page.remoteId)
            assertNull(page.shown.tag)
        }
        // A row of another category is stale on Remote Hosts; the clipboard switch is Remote Hosts' own row (#1150).
        val list = restore(null, null, "appearance-text-contrast")
        assertEquals(SettingsCategory.Remotes, list.category)
        assertNull(list.shown.tag)
        assertEquals("remotes-program-copy", restore(null, null, "remotes-program-copy").shown.tag)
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
