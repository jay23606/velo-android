package io.github.yhzion.velo

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Each `external fun` of [KeyLayoutNative] against its `Java_io_github_yhzion_velo_KeyLayoutNative_*` `export fn` in the
 * core (`native/src/jni.zig`), as [RailNativeSignatureTest] does for the rail: JNI passes the values by position alone,
 * so a row and a column out of place would read each other's value with no error. The types come from the compiled
 * class (reading it loads no library), the names from `KeyLayoutNative.kt`'s source.
 */
class KeyLayoutNativeSignatureTest : NativeSignatureHarness(
    EXPORT_PREFIX = "Java_io_github_yhzion_velo_KeyLayoutNative_",
    nativeClass = KeyLayoutNative::class.java,
    kotlinFile = "src/main/java/io/github/yhzion/velo/KeyLayoutNative.kt",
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
        assertEquals(15, kotlin.size)
        assertEquals(11, kotlin.getValue("dropTarget").params.size)
        val exports = Regex("""export fn ${Regex.escape(EXPORT_PREFIX)}""")
        assertEquals(exports.findAll(zigSource()).count(), zigExports().size)
    }
}
