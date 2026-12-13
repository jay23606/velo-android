package io.github.yhzion.velo

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Each `external fun` of [RailNative] against its `Java_io_github_yhzion_velo_RailNative_*` `export fn` in the core
 * (`native/src/jni_rail.zig`, `native/src/jni.zig`). JNI passes the values by position alone, so a parameter out of
 * place on either side reads another's value with no error. The types come from the compiled class (reading it loads no
 * library: the class is not initialised), the names from `RailNative.kt`'s source. `zig build test` checks the Zig
 * function reads each argument from its own place; this test checks the Kotlin declaration puts it there.
 */
class RailNativeSignatureTest : NativeSignatureHarness(
    EXPORT_PREFIX = "Java_io_github_yhzion_velo_RailNative_",
    nativeClass = RailNative::class.java,
    kotlinFile = "src/main/java/io/github/yhzion/velo/RailNative.kt",
    zigFiles = listOf("../native/src/jni_rail.zig", "../native/src/jni.zig"),
    references = mapOf(io.github.yhzion.velo.ui.RailShakeListener::class.java to "jobject"),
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
        // The parsers below find all of them, the 13 values of tapStep among them, and miss none of either file.
        val kotlin = kotlinExternals()
        assertEquals(14, kotlin.size)
        assertEquals(13, kotlin.getValue("tapStep").params.size)
        val exports = Regex("""export fn ${Regex.escape(EXPORT_PREFIX)}""")
        assertEquals(exports.findAll(zigSource()).count(), zigExports().size)
    }
}
