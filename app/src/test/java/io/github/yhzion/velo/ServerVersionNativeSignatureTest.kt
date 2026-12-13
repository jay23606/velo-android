package io.github.yhzion.velo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Each `external fun` of [ServerVersionNative] against its `Java_io_github_yhzion_velo_ServerVersionNative_*` `export fn` in the
 * core (`native/src/jni.zig`), as [ShortcutNativeSignatureTest] does for the shortcuts (#620). JNI passes the values by
 * position alone: Stable's version where the server's goes would turn every mark around with no error, and no other
 * JVM test crosses this boundary (a JVM test asks a fake's rules). The types come from the compiled class (reading it
 * loads no library), the names from `ServerVersionNative.kt`'s source.
 */
class ServerVersionNativeSignatureTest : NativeSignatureHarness(
    EXPORT_PREFIX = "Java_io_github_yhzion_velo_ServerVersionNative_",
    nativeClass = ServerVersionNative::class.java,
    kotlinFile = "src/main/java/io/github/yhzion/velo/ServerVersionNative.kt",
    zigFiles = listOf("../native/src/jni.zig"),
) {

    @Test fun eachExternalFunTakesAndGivesWhatItsExportedZigFunctionDoes() {
        val zig = zigExports()
        val kotlin = kotlinExternals()
        assertEquals("the same functions on both sides", zig.keys.sorted(), kotlin.keys.sorted())
        for ((name, k) in kotlin) {
            val z = zig.getValue(name)
            assertEquals("$name: the parameter types in order", z.types, k.types)
            assertEquals("$name: the return type", z.returns, k.returns)
            assertEquals("$name: the parameter names in order", z.names, k.names.map(::snakeCase))
        }
    }

    @Test fun everyFunctionIsRead() {
        val kotlin = kotlinExternals()
        assertEquals(setOf("stable", "verdict"), kotlin.keys)
        assertEquals(listOf("serverVersion", "serverCommit", "stableVersion", "stableCommit"), kotlin.getValue("verdict").names)
        val exports = Regex("""export fn ${Regex.escape(EXPORT_PREFIX)}""")
        assertEquals(exports.findAll(zigSource()).count(), zigExports().size)
    }

    @Test fun eachExportHandsItsArgumentsOnInTheOrderTheRuleTakesThem() {
        // The exports are thin: what they pass on is read here, since a JVM test cannot call them.
        val zig = zigSource()
        assertTrue(zig.contains("server_version_rules.verdict(sv, sc, lv, lc)"))
        assertTrue(zig.contains("server_version_rules.stable(gpa, list)"))
        val rule = source("../native/src/rex/ServerVersion.zig", "native/src/rex/ServerVersion.zig")
        assertTrue(rule.contains("pub fn verdict(server_version: []const u8, server_commit: []const u8, stable_version: []const u8, stable_commit: []const u8) Verdict"))
        // The numbers ServerVersionVerdict reads.
        assertTrue(rule.contains("    unknown = 0,"))
        assertTrue(rule.contains("    current = 1,"))
        assertTrue(rule.contains("    older = 2,"))
        // The Stable crosses with the field names StableRex reads.
        assertTrue(rule.contains(".{ .version = list.version, .commit = commit }"))
        // The library exports this class's functions.
        val build = source("../native/build.zig", "native/build.zig")
        assertTrue(build.contains("Java_io_github_yhzion_velo_ServerVersionNative_*;"))
    }
}
