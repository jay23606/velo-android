package io.github.yhzion.velo.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** `canUploadToShellFolder`, the state's word on whether an archive can go into a shell's working directory (#1057). It travels with the other scalars. */
class ShellUploadStateTest {
    /** What the fixtures here give the scalars; every other one takes the default of its type. */
    private val given = mapOf("status" to "connected", "server" to "rex", "account" to "me", "session" to "s", "window" to "w", "focused" to "b")
    private val scalars = ScalarFixtures.scalars(given)
    private val full = ScalarFixtures.state(given + mapOf(
        "sessions" to Json.parseToJsonElement("""[{"id":"s","tabs":[{"id":"w"}]}]"""),
        "windows" to Json.parseToJsonElement("""[{"id":"w"}]"""),
        "blocks" to Json.parseToJsonElement("""{"b":{"title":"old"}}"""),
    ))
    private val offered = ScalarFixtures.scalars(given + ("canUploadToShellFolder" to true))

    @Test fun itTravelsIndependentlyOfTheOtherTerminalFlags() {
        val stream = StateAccumulator { error("unexpected resync") }
        checkNotNull(stream.accept(1, true, full))
        val resetOnly = ScalarFixtures.scalars(given + ("canResetTerminal" to true))
        val state = checkNotNull(stream.accept(2, false, resetOnly)).state
        assertEquals(true, state.canResetTerminal)
        assertEquals(false, state.canUploadToShellFolder)
        assertEquals(false, checkNotNull(stream.accept(3, false, """{"blocks":{}}""")).steady.canUploadToShellFolder)
        assertEquals(false, checkNotNull(stream.accept(4, false, offered)).state.canResetTerminal)
    }

    @Test fun theFlagTravelsWithTheScalarsAndStaysThroughPatchesOfOtherGroups() {
        val stream = StateAccumulator { error("unexpected resync") }
        assertEquals(false, checkNotNull(stream.accept(1, true, full)).state.canUploadToShellFolder)
        // The server's creator list names the fs creator, and its platform is a Linux one.
        assertEquals(true, checkNotNull(stream.accept(2, false, offered)).state.canUploadToShellFolder)
        // A patch of another group keeps what the scalars said, and so does the steady copy.
        assertEquals(true, checkNotNull(stream.accept(3, false, """{"blocks":{}}""")).state.canUploadToShellFolder)
        assertEquals(true, checkNotNull(stream.accept(4, false, """{"blocks":{}}""")).steady.canUploadToShellFolder)
        // A server started with --no-fs, one on another system, or a link that ended.
        assertEquals(false, checkNotNull(stream.accept(5, false, scalars)).state.canUploadToShellFolder)
    }

    /** The scalars travel together: a group that leaves the key out cannot say whether an upload can go, so none of it is kept. */
    @Test fun scalarsWithoutTheKeyAreNotACompleteGroup() {
        var requests = 0
        val stream = StateAccumulator { requests++ }
        checkNotNull(stream.accept(1, true, full))
        assertEquals(true, checkNotNull(stream.accept(2, false, offered)).state.canUploadToShellFolder)
        // Refused as incomplete, with the patch after it; one full state is asked for.
        val older = ScalarFixtures.scalars(given, without = "canUploadToShellFolder")
        assertNull(stream.accept(3, false, older))
        assertNull(stream.accept(4, false, """{"blocks":{}}"""))
        assertEquals(1, requests)
        assertEquals(false, checkNotNull(stream.accept(3, true, full)).state.canUploadToShellFolder)
    }
}
