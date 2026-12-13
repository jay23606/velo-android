package io.github.yhzion.velo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Each `external fun` of [KeyStrokeNative] against its `Java_io_github_yhzion_velo_KeyStrokeNative_*` `export fn` in the
 * core (`native/src/jni.zig`), as [KeySoundNativeSignatureTest] does for the key sounds. JNI passes the values by
 * position alone: a moment's time and its frame's out of place would plan every press wrong with no error, and no other
 * test crosses this boundary (a JVM test asks a fake's rules). The types come from the compiled class (reading it loads
 * no library), the names from `KeyStrokeNative.kt`'s source.
 */
class KeyStrokeNativeSignatureTest : NativeSignatureHarness(
    EXPORT_PREFIX = "Java_io_github_yhzion_velo_KeyStrokeNative_",
    nativeClass = KeyStrokeNative::class.java,
    kotlinFile = "src/main/java/io/github/yhzion/velo/KeyStrokeNative.kt",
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
        assertEquals(setOf("step", "aligns", "onset"), kotlin.keys)
        assertEquals(listOf("device", "barSurface", "shown", "now", "at", "repeatIndex", "framePeriod"), kotlin.getValue("onset").names)
        assertEquals(listOf("jstring", "jboolean", "jint", "jlong", "jlong", "jint", "jlong"), kotlin.getValue("onset").types)
        assertEquals("jlongArray", kotlin.getValue("onset").returns)
        val exports = Regex("""export fn ${Regex.escape(EXPORT_PREFIX)}""")
        assertEquals(exports.findAll(zigSource()).count(), zigExports().size)
    }

    @Test fun eachExportHandsItsArgumentsOnInTheOrderTheRuleTakesThem() {
        // The exports are thin: what they pass on is read here, since a JVM test cannot call them.
        val zig = zigSource()
        assertTrue(zig.contains("key_onset.planCodes(text, bar_surface != 0, shown, now, at, repeat_index, frame_period)"))
        assertTrue(zig.contains("key_onset.delaysOf(text) != null"))
        val rule = source("../native/src/input/KeyOnset.zig", "native/src/input/KeyOnset.zig")
        assertTrue(rule.contains("pub fn planCodes(device: []const u8, bar_surface: bool, shown: i32, now: i64, at: i64, repeat_index: i32, frame_period: i64) ?[plan_len]i64"))
        // KeyShown's codes are the core's Shown's.
        val shown = Regex("""pub const Shown = enum\(u8\) \{(.*?)\n\};""", RegexOption.DOT_MATCHES_ALL).find(rule)!!.groupValues[1]
        val codes = Regex("""^\s*(\w+) = (\d+),""", RegexOption.MULTILINE).findAll(shown).associate { it.groupValues[1] to it.groupValues[2].toInt() }
        assertEquals(io.github.yhzion.velo.ui.KeyShown.entries.associate { it.name.lowercase() to it.code }, codes)
        // The plan crosses as three numbers in the order KeyOnset.unpack reads them.
        assertTrue(rule.contains("return .{ p.onset, p.haptic, p.sound };"))
        assertTrue(rule.contains("pub const plan_len = 3;"))
    }
}
