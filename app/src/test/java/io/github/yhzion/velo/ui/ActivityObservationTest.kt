package io.github.yhzion.velo.ui

import io.github.yhzion.velo.PaneAddress
import io.github.yhzion.velo.SeenReport
import io.github.yhzion.velo.core.BlockInfo
import io.github.yhzion.velo.core.LayoutNode
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.TabInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.core.WindowInfo
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the connection notes for Activity (#961): [observeActivity] reads each tab from its activity-only row
 * ([TabInfo.activityRow]), so the group and the time it records must be the ones Activity draws from the sidebar's
 * full row.
 */
class ActivityObservationTest {
    /** Activity's list of [state], after the connection noted it at [now], as the sidebar draws it. */
    private fun list(state: UiState, read: ActivityReadState, now: Long = 10_000): List<ActivityGroup> {
        observeActivity(state, read, now)
        return activityGroups(listOf(ActivitySource("remote:a", state, active = true, read.entered) {
            read.activity(it, connected = true)
        }), "")
    }

    private fun entry(state: UiState, read: ActivityReadState, tab: String, now: Long = 10_000): ActivityEntry? =
        list(state, read, now).flatMap { it.entries }.singleOrNull { it.row.tab == tab }

    private fun oneTab(tab: TabInfo) = UiState(status = "connected", session = "s1",
        sessions = listOf(SessionInfo("s1", "work", listOf(tab))))

    private val twoPane = TabInfo("w2", "build", block = "p1", terminalBlocks = listOf("p1", "p2"),
        program = "zsh", activity = "idle")

    private fun twoPaneState(window: WindowInfo, blocks: Map<String, BlockInfo>, tab: TabInfo = twoPane) = UiState(
        status = "connected", session = "s1", window = "w2", focused = "p1",
        sessions = listOf(SessionInfo("s1", "work", listOf(tab))),
        windows = listOf(window),
        blocks = blocks,
    )

    private val split = LayoutNode(dir = "row", first = LayoutNode(block = "p1"), second = LayoutNode(block = "p2"))

    @Test
    fun anotherPanesReportPutsTheTabInItsGroupAtThatPanesTime() {
        for ((reported, priority) in listOf(
            "working" to ActivityPriority.Working,
            "blocked" to ActivityPriority.Blocked,
            "error" to ActivityPriority.Failed,
        )) {
            val state = twoPaneState(WindowInfo("w2", layout = split), mapOf(
                "p1" to BlockInfo(program = "zsh", activity = "idle"),
                "p2" to BlockInfo(program = "make", activity = reported, since = 2_000, kind = "question"),
            ))
            val read = ActivityReadState()
            val listed = entry(state, read, "w2")
            assertEquals(reported, priority, listed?.priority)
            assertEquals("the worst pane's report time", 2_000L, listed?.enteredAt)
            assertEquals("the pane the tile draws", "p2", listed?.drawn?.block)
            // The bookkeeping observeActivity keeps is the group and time Activity draws.
            assertEquals(2_000L, read.entered.at("s1", "w2"))
        }
    }

    @Test
    fun aMinimizedPanesReportIsTheTabsGroupToo() {
        val state = twoPaneState(
            WindowInfo("w2", layout = LayoutNode(block = "p1"), minimized = true, minimizedBlocks = listOf("p2")),
            mapOf(
                "p1" to BlockInfo(program = "zsh", activity = "idle"),
                "p2" to BlockInfo(program = "make", activity = "blocked", since = 3_000, kind = "permission"),
            ),
            tab = twoPane.copy(minimized = true),
        )
        val read = ActivityReadState()
        val listed = entry(state, read, "w2")
        assertEquals(ActivityPriority.Blocked, listed?.priority)
        assertEquals("the worst pane's report time", 3_000L, listed?.enteredAt)
        assertEquals(3_000L, read.entered.at("s1", "w2"))
    }

    @Test
    fun aTabRetitledSeveralTimesASecondStaysInItsGroupAtTheSameTime() {
        fun state(title: String) = oneTab(TabInfo("w2", "build", block = "p1", program = "make",
            activity = "working", since = 4_000, title = title))
        val read = ActivityReadState()
        assertEquals(ActivityPriority.Working, entry(state(""), read, "w2")?.priority)
        assertEquals(4_000L, read.entered.at("s1", "w2"))
        for (title in listOf("Compiling the core", "Linking", "Still linking")) {
            val listed = entry(state(title), read, "w2")
            assertEquals(ActivityPriority.Working, listed?.priority)
            assertEquals(4_000L, listed?.enteredAt)
            assertEquals(4_000L, read.entered.at("s1", "w2"))
        }
    }

    @Test
    fun aPanesReportStillMovesTheTabToBlockedAndActivityNamesThatPane() {
        val t = "2026-12-06T10:00:02Z"
        val state = twoPaneState(WindowInfo("w2", layout = split), mapOf(
            "p1" to BlockInfo(program = "zsh", activity = "idle"),
            "p2" to BlockInfo(program = "make"),
        ))
        val read = ActivityReadState()
        read.update(PaneAddress("s1", "w2", "p2"),
            mapOf("r" to SeenReport(state = "blocked", updatedAt = t, kind = "question")))
        val listed = entry(state, read, "w2")
        assertEquals(ActivityPriority.Blocked, listed?.priority)
        assertEquals("the pane that reported", "p2", listed?.drawn?.block)
        assertEquals(Instant.parse(t).toEpochMilli(), read.entered.at("s1", "w2"))
    }

    @Test
    fun aTabWithNoReportLeavesActivityWhileAnIdleReportJoinsDone() {
        val shell = TabInfo("w2", "shell", block = "p1", program = "zsh")
        val rested = TabInfo("w2", "rested", block = "p1", program = "node", reportedIdle = true)
        // A report that moves a tab to another group takes that report's time, else the phone's clock.
        // A tab that was in no group has nothing to move from, so a report without a time leaves it without one.
        val untimed = { tab: TabInfo -> oneTab(tab.copy(activity = "blocked", kind = "question")) }

        val quiet = ActivityReadState()
        assertTrue(list(oneTab(shell), quiet).isEmpty())
        assertNull("no group to keep a time in", quiet.entered.at("s1", "w2"))
        observeActivity(untimed(shell), quiet, 20_000)
        assertNull("never in a group, so no clock to take", quiet.entered.at("s1", "w2"))

        val idle = ActivityReadState()
        val listed = list(oneTab(rested), idle)
        assertEquals(listOf(ActivityPriority.Done), listed.map { it.priority })
        assertEquals(listOf("w2"), listed.flatMap { it.entries }.map { it.row.tab })
        observeActivity(untimed(rested), idle, 20_000)
        assertEquals("it was in Done, so the move takes the phone's clock", 20_000L, idle.entered.at("s1", "w2"))
    }
}
