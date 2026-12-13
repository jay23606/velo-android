package io.github.yhzion.velo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Each `external fun` of [FloatResizeNative] against its `Java_io_github_yhzion_velo_FloatResizeNative_*` `export fn` in
 * the core (`native/src/jni.zig`), as [FloatMoveNativeSignatureTest] does for the move (#571). JNI passes the
 * values by position alone: a size where the origin goes would resize a floating pane wrongly with no error, and no
 * other JVM test crosses this boundary (a JVM test asks a fake's rules). The types come from the compiled class
 * (reading it loads no library), the names from `FloatResizeNative.kt`'s source.
 */
class FloatResizeNativeSignatureTest : NativeSignatureHarness(
    EXPORT_PREFIX = "Java_io_github_yhzion_velo_FloatResizeNative_",
    nativeClass = FloatResizeNative::class.java,
    kotlinFile = "src/main/java/io/github/yhzion/velo/FloatResizeNative.kt",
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
        assertEquals(setOf("least", "drag", "stop", "step"), kotlin.keys)
        assertEquals(listOf("origin", "size", "travel", "extent", "reach", "went", "least", "mirrored"), kotlin.getValue("drag").names)
        val exports = Regex("""export fn ${Regex.escape(EXPORT_PREFIX)}""")
        assertEquals(exports.findAll(zigSource()).count(), zigExports().size)
    }

    @Test fun eachExportHandsItsArgumentsOnInTheOrderTheRuleTakesThem() {
        // The exports are thin: what they pass on is read here, since a JVM test cannot call them.
        val zig = zigSource()
        assertTrue(zig.contains("float_resize.least(extent, density, down != 0)"))
        assertTrue(zig.contains("float_resize.drag(origin, size, travel, extent, reach, went != 0, least, mirrored != 0)"))
        assertTrue(zig.contains("float_resize.stopAt(origin, size, least) orelse return no_stop;"))
        assertTrue(zig.contains("float_resize.step(origin, size, least, larger != 0)"))
        assertTrue(zig.contains("const no_stop: c.jint = ${FloatResizeNative.NO_STOP};"))
        val rule = ruleSource()
        // The rules take them in the same order, and a stop's code is the one the app tells the stops apart by.
        assertTrue(rule.contains("pub fn least(extent: f64, density: f64, down: bool) f64"))
        assertTrue(rule.contains("pub fn drag(origin: f64, size: f64, travel: f64, extent: f64, reach: f64, went: bool, least_size: f64, mirrored: bool) f64"))
        assertTrue(rule.contains("pub fn stopAt(origin: f64, size: f64, least_size: f64) ?Stop"))
        assertTrue(rule.contains("pub fn step(origin: f64, size: f64, least_size: f64, larger: bool) f64"))
        assertTrue(rule.contains("    middle = 0,"))
        assertTrue(rule.contains("    end = 1,"))
        // The library exports this class's functions, and R8 keeps their names.
        val build = source("../native/build.zig", "native/build.zig")
        assertTrue(build.contains("Java_io_github_yhzion_velo_FloatResizeNative_*;"))
        val keep = source("proguard-rules.pro", "app/proguard-rules.pro")
        assertTrue(keep.contains("class io.github.yhzion.velo.FloatResizeNative {\n    native <methods>;"))
    }

    @Test fun theLeastPaneOfTheRulesKeepsTheHandleAndTheGripApart() {
        // The rules hold the least size in dp; the handle and the grip are the screen's. The grip lies below the
        // handle's strip, and beside the handle's target, which is in the middle of the pane's width.
        val rule = ruleSource()
        fun dp(name: String) = Regex("""pub const $name: f64 = (\d+);""").find(rule)!!.groupValues[1].toFloat()
        val grip = io.github.yhzion.velo.ui.GripTarget.value
        assertTrue(dp("least_height") >= io.github.yhzion.velo.ui.PaneHandleStrip.value + grip)
        assertTrue(dp("least_width") / 2 + HANDLE_TARGET_WIDTH / 2 <= dp("least_width") - grip)
    }

    private fun ruleSource() = source("../native/src/rex/FloatResize.zig", "native/src/rex/FloatResize.zig")

    private companion object {
        /** The width of the handle's touch target in dp (`HandleTarget` in PaneHandle.kt, which keeps it to itself). */
        const val HANDLE_TARGET_WIDTH = 48f
    }
}
