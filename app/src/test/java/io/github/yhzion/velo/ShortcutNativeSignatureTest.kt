package io.github.yhzion.velo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Each `external fun` of [ShortcutNative] against its `Java_io_github_yhzion_velo_ShortcutNative_*` `export fn` in the
 * core (`native/src/jni.zig`), as [KeyStrokeNativeSignatureTest] does for the key strokes (#545). JNI passes the values
 * by position alone: a session id where the remote's goes would make every address wrong with no error, and no other
 * JVM test crosses this boundary (a JVM test asks a fake's rules). The types come from the compiled class (reading it
 * loads no library), the names from `ShortcutNative.kt`'s source.
 */
class ShortcutNativeSignatureTest : NativeSignatureHarness(
    EXPORT_PREFIX = "Java_io_github_yhzion_velo_ShortcutNative_",
    nativeClass = ShortcutNative::class.java,
    kotlinFile = "src/main/java/io/github/yhzion/velo/ShortcutNative.kt",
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
        assertEquals(setOf("address", "newTabAddress", "parse", "open", "lateMs"), kotlin.keys)
        assertEquals(listOf("remote", "session", "tab"), kotlin.getValue("address").names)
        assertEquals(listOf("remote", "session"), kotlin.getValue("newTabAddress").names)
        val exports = Regex("""export fn ${Regex.escape(EXPORT_PREFIX)}""")
        assertEquals(exports.findAll(zigSource()).count(), zigExports().size)
    }

    @Test fun eachExportHandsItsArgumentsOnInTheOrderTheRuleTakesThem() {
        // The exports are thin: what they pass on is read here, since a JVM test cannot call them.
        val zig = zigSource()
        assertTrue(zig.contains("shortcut.address(gpa, .{ .remote = r, .session = s, .tab = t })"))
        assertTrue(zig.contains("shortcut.address(gpa, .{ .remote = r, .session = s, .new_tab = true })"))
        assertTrue(zig.contains("const target = shortcut.parse(text) orelse return null;"))
        assertTrue(zig.contains("shortcut.open(gpa, text)"))
        assertTrue(zig.contains("return @intCast(shortcut.late_ms);"))
        val rule = source("../native/src/rex/Shortcut.zig", "native/src/rex/Shortcut.zig")
        // The target the address names crosses with the field names ShortcutTarget reads (#671 adds new_tab).
        val target = Regex("""pub const Target = struct \{(.*?)\n\};""", RegexOption.DOT_MATCHES_ALL).find(rule)!!.groupValues[1]
        assertEquals(listOf("remote: []const u8", "session: ?[]const u8 = null", "tab: ?[]const u8 = null", "new_tab: bool = false"),
            Regex("""^ {4}(\w+: [^\n]*),$""", RegexOption.MULTILINE).findAll(target).map { it.groupValues[1] }.toList())
        // The library exports this class's functions.
        val build = source("../native/build.zig", "native/build.zig")
        assertTrue(build.contains("Java_io_github_yhzion_velo_ShortcutNative_*;"))
    }
}
