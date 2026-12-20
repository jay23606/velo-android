package io.github.yhzion.velo

import io.github.yhzion.velo.core.BlockInfo
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.TabInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A terminal of another creator than Rex's is drawn, and listed among a tab's terminal blocks, but reports nothing of
 * its programs (#1220): once the shown view says so of a pane, the pane is not watched. A pane the view does not
 * describe, one of another session, is watched as before.
 */
class PluginPaneWatchTest {
    private val tab = TabInfo(id = "t1", title = "Work", terminalBlocks = listOf("shell", "files"))
    private val shell = PaneAddress("s", "t1", "shell")
    private val files = shell.copy(block = "files")
    private val shown = mapOf("shell" to BlockInfo(title = "zsh"), "files" to BlockInfo(title = "Files", terminalApi = false))

    @Test fun aPluginOfTheShownViewIsNotWatchedNorKeptByASubscription() {
        val store = PaneAlertStore(FakePrefs())
        store.set("id", files, "Files", PaneAlertKind.Blocked, true)
        val targets = PaneAlertTargets("id", store)
        val sessions = listOf(SessionInfo("s", "Work", listOf(tab)))
        // Before the view describes its blocks every listed pane is watched, as it was.
        assertEquals(setOf(shell, files), targets.update(sessions))
        // The same sessions, and now the view's word on its blocks.
        assertEquals(setOf(shell), targets.update(sessions, shown))
        // A new title of a block is no change of what is watched.
        assertNull(targets.update(sessions, shown.mapValues { (_, info) -> info.copy(title = "Building") }))
    }

    @Test fun aPaneTheShownViewDoesNotDescribeStaysWatched() {
        val targets = PaneAlertTargets("id", PaneAlertStore(FakePrefs()))
        val other = SessionInfo("s2", "Other", listOf(TabInfo(id = "t2", terminalBlocks = listOf("unseen"))))
        val sessions = listOf(SessionInfo("s", "Work", listOf(tab)), other)
        assertEquals(setOf(shell, PaneAddress("s2", "t2", "unseen")), targets.update(sessions, shown))
        // While the other session's tabs are unknown, its pane is still watched by its last known address.
        assertEquals(setOf(shell, PaneAddress("s2", "t2", "unseen")), targets.update(listOf(sessions[0], other.copy(tabs = null)), shown))
    }
}
