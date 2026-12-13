package io.github.yhzion.velo

import io.github.yhzion.velo.core.VeloCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SSH question poll's functions of [VeloCore] against their `Java_io_github_yhzion_velo_core_VeloCore_*` `export fn`
 * in the core (`native/src/jni.zig`), and the values [SshPollWire] writes against the ones the rule reads
 * (`SshQuestionPoll.wire` in `native/src/rex/SshQuestionPoll.zig`, #580). JNI passes the values by position alone, and
 * a bit the two sides read apart would make the poll wrong with no error; no other JVM test crosses this boundary
 * (a JVM test asks [io.github.yhzion.velo.fidelity.ShadowVeloCore]). The types come from the compiled class (reading
 * it loads no library), the names from the sources.
 */
class SshQuestionPollSignatureTest : NativeSignatureHarness(
    EXPORT_PREFIX = "Java_io_github_yhzion_velo_core_VeloCore_",
    nativeClass = VeloCore::class.java,
    kotlinFile = "src/main/java/io/github/yhzion/velo/core/VeloCore.kt",
    zigFiles = listOf("../native/src/jni.zig"),
    only = RULES,
) {

    @Test fun eachExternalFunTakesAndGivesWhatItsExportedZigFunctionDoes() {
        val zig = zigExports()
        val kotlin = kotlinExternals()
        assertEquals("the same functions on both sides", RULES.sorted(), zig.keys.sorted())
        assertEquals(RULES.sorted(), kotlin.keys.sorted())
        for ((name, k) in kotlin) {
            val z = zig.getValue(name)
            assertEquals("$name: the parameter types in order", z.types, k.types)
            assertEquals("$name: the return type", z.returns, k.returns)
            assertEquals("$name: the parameter names in order", z.names, k.names.map(::snakeCase))
        }
    }

    @Test fun eachExportHandsItsArgumentsOnInTheOrderTheRuleTakesThem() {
        // The exports are thin: what they pass on is read here, since a JVM test cannot call them.
        val zig = zigSource()
        // The piecewise read of the arrays is the rule's (`wire.pollOver`, tested in `zig build test`); the export hands
        // it both arrays' lengths and a reader of their regions.
        assertTrue(zig.contains("return ssh_poll.wire.pollOver(arrays, n_remotes, n_since, asking != 0, now);"))
        assertTrue(zig.contains("const arrays: SshPollArrays = .{ .env = env, .remotes = remotes, .since = reconnecting_since };"))
        assertTrue(zig.contains("ssh_poll.firstDialWaits(ssh_login != 0, node_starting != 0, ssh_ready != 0)"))
        assertTrue(zig.contains("ssh_poll.dialsWhenSshReady(ssh_login != 0, node_starting != 0)"))
        assertTrue(zig.contains("ssh_poll.wire.timeCode(ssh_poll.reconnectingSince(ssh_poll.wire.time(previous), ssh_poll.wire.status(status), now))"))
        // Each remote of the arrays is read, the bits from the first and the time from the second.
        assertTrue(zig.contains("a.env.*.*.GetIntArrayRegion.?(a.env, a.remotes, @intCast(at), @intCast(out.len), out.ptr);"))
        assertTrue(zig.contains("a.env.*.*.GetLongArrayRegion.?(a.env, a.since, @intCast(at), @intCast(out.len), out.ptr);"))
        // The library exports VeloCore's functions, and R8 keeps them.
        assertTrue(source("../native/build.zig", "native/build.zig").contains("Java_io_github_yhzion_velo_core_VeloCore_*;"))
        assertTrue(source("proguard-rules.pro", "app/proguard-rules.pro")
            .contains("-keepclasseswithmembernames,includedescriptorclasses class io.github.yhzion.velo.core.VeloCore {\n    native <methods>;\n}"))
    }

    @Test fun eachExportsCommentNamesTheParametersAsKotlinDoes() {
        // jni.zig writes each export's Kotlin declaration in the comment above it; a name there that Kotlin does not use
        // misleads the next reader of the boundary.
        val comments = Regex("""^/// (\w+)\(([^)]*)\): (\w+)$""", RegexOption.MULTILINE).findAll(sshBlock())
            .filter { it.groupValues[1] in RULES }.associate { it.groupValues[1] to "(${it.groupValues[2]}): ${it.groupValues[3]}" }
        val declared = Regex("""external fun (\w+)(\([^)]*\): \w+)""").findAll(veloCoreSource())
            .filter { it.groupValues[1] in RULES }.associate { it.groupValues[1] to it.groupValues[2] }
        assertEquals(RULES.sorted(), comments.keys.sorted())
        assertEquals(declared, comments)
    }

    @Test fun aRemoteCrossesWithTheBitsTheRuleReads() {
        val rule = ruleSource()
        val bits = Regex("""pub const (\w+)_bit: i32 = 1 << (\d+);""").findAll(rule).associate { it.groupValues[1] to (1 shl it.groupValues[2].toInt()) }
        assertEquals(mapOf("ssh" to SshPollWire.SSH, "stopped" to SshPollWire.STOPPED, "waiting" to SshPollWire.WAITING), bits)
        assertTrue(rule.contains("pub const status_bits: i32 = 0b111;"))
        assertEquals(0, SshPollWire.SSH and 0b111)
        assertTrue(rule.contains("pub const no_time: i64 = ${SshPollWire.NO_TIME};"))
        assertTrue(rule.contains("pub const no_poll: i64 = ${SshPollWire.NO_POLL};"))
    }

    @Test fun eachStatusCrossesAsTheCodeTheRuleReads() {
        val body = ruleSource().substringAfter("pub const Status = enum(u3) {").substringBefore("};")
        val codes = Regex("""^\s*(\w+) = (\d+),""", RegexOption.MULTILINE).findAll(body).associate { it.groupValues[1] to it.groupValues[2].toInt() }
        assertEquals(setOf("other", "idle", "connecting", "connected", "reconnecting"), codes.keys)
        for ((name, code) in codes) if (name != "other") assertEquals(name, code, SshPollWire.status(name))
        // The core's "error", and any status the rule does not name, read as other.
        val other = codes.getValue("other")
        assertEquals(other, SshPollWire.status("error"))
        assertEquals(other, SshPollWire.status("parked"))
        assertEquals(other, SshPollWire.status(""))
    }

    /** jni.zig's block of the SSH question poll's exports. */
    private fun sshBlock() = zigSource().substringAfter("// ---- io.github.yhzion.velo.core.VeloCore: when the SSH pool's questions are read")
        .substringBefore("\n// ---- ")

    private fun veloCoreSource() =
        source("src/main/java/io/github/yhzion/velo/core/VeloCore.kt", "app/src/main/java/io/github/yhzion/velo/core/VeloCore.kt")

    private fun ruleSource() = source("../native/src/rex/SshQuestionPoll.zig", "native/src/rex/SshQuestionPoll.zig")
}

private val RULES = setOf("questionPollMs", "firstDialWaits", "dialsWhenSshReady", "reconnectingSince")
