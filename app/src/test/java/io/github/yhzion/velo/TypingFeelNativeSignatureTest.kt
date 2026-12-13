package io.github.yhzion.velo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Each `external fun` of [TypingFeelNative] against its `Java_io_github_yhzion_velo_TypingFeelNative_*` `export fn` in
 * the core (`native/src/jni.zig`), as [KeySoundNativeSignatureTest] does for the key sounds: JNI passes the values by
 * position alone, so Key sounds and the slow output out of place would read each other's value with no error, and no
 * other test crosses this boundary (a JVM test asks a fake's rules). The types come from the compiled class (reading
 * it loads no library), the names from `TypingFeelNative.kt`'s source.
 */
class TypingFeelNativeSignatureTest : NativeSignatureHarness(
    EXPORT_PREFIX = "Java_io_github_yhzion_velo_TypingFeelNative_",
    nativeClass = TypingFeelNative::class.java,
    kotlinFile = "src/main/java/io/github/yhzion/velo/TypingFeelNative.kt",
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
        assertEquals(setOf("group", "tap", "tapMillis"), kotlin.keys)
        // The group's four facts in the core's order, the slow output last.
        assertEquals(listOf("haptics", "keySounds", "ringerMode", "outputSlow"), kotlin.getValue("group").names)
        assertEquals(listOf("jboolean", "jboolean", "jint", "jboolean"), kotlin.getValue("group").types)
        assertEquals(5, kotlin.getValue("tap").params.size)
        val exports = Regex("""export fn ${Regex.escape(EXPORT_PREFIX)}""")
        assertEquals(exports.findAll(zigSource()).count(), zigExports().size)
    }

    @Test fun eachExportHandsItsArgumentsOnInTheOrderTheRulesTakeThem() {
        // The exports are thin: what they pass on is read here, since a JVM test cannot call them.
        val zig = zigSource()
        assertTrue(zig.contains("return typing_feel.groupCodes(haptics != 0, key_sounds != 0, ringer_mode, output_slow != 0);"))
        assertTrue(zig.contains("typing_feel.tapCodes(change, on != 0, haptics != 0, key_sounds != 0, tab_held != 0)"))
        val rules = source("../native/src/input/TypingFeel.zig", "native/src/input/TypingFeel.zig")
        assertTrue(rules.contains("pub fn groupCodes(haptics: bool, key_sounds: bool, ringer_mode: i32, output_slow: bool) i32"))
        assertTrue(rules.contains("pub fn tapCodes(change: i32, on: bool, haptics: bool, key_sounds: bool, tab_held: bool) bool"))
    }
}
