package io.github.yhzion.velo.ui

import io.github.yhzion.velo.PaneAddress
import io.github.yhzion.velo.SeenReport
import io.github.yhzion.velo.core.ScalarFixtures
import io.github.yhzion.velo.core.StateAccumulator
import io.github.yhzion.velo.core.UiState
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgramIconStateTest {
    private val remote = """[{"id":"other","tabs":[{"id":"t","block":"b","panes":4,
        "icon":"nvim","glyph":"neovim","terminalBlocks":["d","b","a","hidden"],
        "layout":{"first":{"block":"a"},"second":{"first":{"block":"b"},"second":{"block":"c"}}},
        "floating":[{"block":"d","x":0.1,"y":0.1,"w":0.5,"h":0.4}],
        "others":["gh",null,"docker-compose"],"otherGlyphs":["github",null,"docker"]}]}]"""
    private val selected = """{
        "status":"connected","session":"s","window":"t","focused":"b",
        "windows":[{"id":"t","icon":"nvim","glyph":"neovim",
        "layout":{"first":{"block":"a"},"second":{"first":{"block":"b"},"second":{"block":"c"}}},
        "minimized":true,"minimizedBlocks":["d"],"minimizedLayers":[["d"]]}],
        "blocks":{"a":{"program":"node","glyph":"pi"},"b":{"program":"nvim","glyph":"neovim"},
        "c":{"program":"agent","glyph":"cursor","activity":"working","progress":37},
        "d":{"program":"node","glyph":"copilot","activity":"blocked","kind":"permission"}}}"""

    @Test fun fullAndPatchedGroupsPreservePositionsAndAllowOlderSnapshots() {
        val acc = StateAccumulator { error("unexpected resync") }
        val full = ScalarFixtures.state(mapOf(
            "sessions" to Json.parseToJsonElement(remote),
            "windows" to Json.parseToJsonElement("""[{"id":"t","glyph":"neovim"}]"""),
            "blocks" to Json.parseToJsonElement("""{"b":{"icon":"node","glyph":"pi"}}"""),
        ))
        val first = checkNotNull(acc.accept(1, true, full))
        assertEquals("neovim", first.steady.windows.single().glyph)
        assertEquals("pi", first.steady.blocks.getValue("b").glyph)
        fun ids(state: UiState): List<String> {
            val row = sessionGroups(state, false, emptySet(), false, "").single().rows.single()
            val tile = tabTile(row, ActivityReadState().activity(row, true))
            assertEquals("neovim", tile.icon.glyphID)
            return tile.behind.map { it.glyphID }
        }
        assertEquals(listOf("github", "terminal", "docker"), ids(first.steady))
        val shorter = remote.replace("""["github",null,"docker"]""", """["github"]""")
        val next = checkNotNull(acc.accept(2, false, """{"sessions":$shorter}""")).state
        assertEquals(listOf("github", "terminal", "terminal"), ids(next))
        assertEquals("pi", next.blocks.getValue("b").glyph)
        val patch = checkNotNull(acc.accept(3, false, """{"blocks":{"b":{"icon":"node","glyph":"copilot"}}}"""))
        assertEquals("copilot", patch.steady.blocks.getValue("b").glyph)
        val legacy = UiState.decode("""{"sessions":[{"id":"s","tabs":[{"id":"t","icon":"nvim","panes":2,"others":["gh"]}]}]}""")
        val row = sessionGroups(legacy, false, emptySet(), false, "").single().rows.single()
        val tile = tabTile(row, ActivityReadState().activity(row, true))
        assertEquals("terminal", tile.icon.glyphID)
        assertEquals("terminal", tile.behind.single().glyphID)
        assertEquals("nvim", tileProgram(tile, row.icon))
    }

    @Test fun aPromotedPaneMovesItsProgramAndLeavesTheLeadInLayoutOrder() {
        val state = UiState.decode(selected)
        val window = state.windows.single()
        val row = window.row(state, "s", shown = true)
        val reads = ActivityReadState()
        val waiting = tabTile(row, reads.activity(row, true))
        assertEquals("copilot", waiting.icon.glyphID)
        assertFalse(waiting.icon.activePane)
        assertEquals(3, waiting.panes)
        assertEquals("b", row.block)
        val working = state.copy(blocks = state.blocks - "d")
        val active = window.row(working, "s", shown = true)
        val tile = tabTile(active, reads.activity(active, true))
        assertEquals("cursor", tile.icon.glyphID)
        assertEquals(37, tile.progress)
        assertNull(TabAgent.from("agent"))
        assertEquals(listOf("pi", "neovim"), tile.behind.map { it.glyphID })
        assertEquals(listOf(false, true), tile.behind.map { it.activePane })
        assertTrue(tile.behind.all { it.activeTab })
        assertEquals("cursor", wheelWindows(working, reads, true).single().program?.glyphID)
        val capsule = capsules(state, window, reads, true).single()
        assertEquals("copilot", capsule.tile.icon.glyphID)
        assertTrue(capsule.tile.icon.activeTab)
        assertFalse(capsule.tile.icon.activePane)
    }

    @Test fun followedTabsUseTheLayoutAndNeverZipAgainstTerminalBlocks() {
        val state = UiState.decode("""{"sessions":$remote}""")
        val row = sessionGroups(state, false, emptySet(), false, "").single().rows.single()
        val reads = ActivityReadState()
        reads.update(PaneAddress("other", "t", "d"), mapOf("task" to SeenReport("error", "2026-12-14T07:00:00Z")))
        val tile = tabTile(row, reads.activity(row, true))
        assertEquals("docker", tile.icon.glyphID)
        assertEquals(listOf("github", "neovim", "terminal"), tile.behind.map { it.glyphID })
        assertEquals("b", row.block)
    }
}
