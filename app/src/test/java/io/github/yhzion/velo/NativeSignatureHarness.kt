package io.github.yhzion.velo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.io.File
import java.lang.reflect.Modifier

/**
 * The Kotlin↔Zig signature harness the `*NativeSignatureTest`s share (#957): one `external fun` of a `*Native` object
 * against the `Java_…_<Object>_*` `export fn` that serves it, as text. JNI passes values by position alone, so a name,
 * a type or an order the two sides read apart crosses with no error, and no other JVM test crosses this boundary (a JVM
 * test asks a fake's rules). The types come from the compiled class (reading it loads no library), the names from the
 * Kotlin source.
 *
 * A test names its object's [EXPORT_PREFIX], the [nativeClass] whose `external fun`s it holds, the [kotlinFile] that
 * declares them and the [zigFiles] that export them, each spelled as Gradle's working directory (`app/`) sees it:
 * (`../native/src/jni.zig`). [only] narrows a class that declares more functions than the rule
 * a test reads (VeloCore), and [references] names a parameter type the core takes as a plain `jobject`, so [jniType]
 * can stay closed over jni.h's own names and still fail loudly on a type nobody has thought about yet.
 */
abstract class NativeSignatureHarness(
    protected val EXPORT_PREFIX: String,
    private val nativeClass: Class<*>,
    private val kotlinFile: String,
    private val zigFiles: List<String>,
    private val only: Set<String> = emptySet(),
    private val references: Map<Class<*>, String> = emptyMap(),
) {
    /** One side's parameters, in order, and what it gives back. */
    protected data class Signature(val params: List<Pair<String, String>>, val returns: String) {
        val types get() = params.map { it.second }
        val names get() = params.map { it.first }
    }

    /** The object's native methods: JNI types from the compiled class, names from the Kotlin source, by function name. */
    protected fun kotlinExternals(): Map<String, Signature> {
        val text = source(kotlinFile, "app/$kotlinFile")
        val names = Regex("""external fun (\w+)\(([^)]*)\)""").findAll(text).filter { reads(it.groupValues[1]) }.associate { m ->
            m.groupValues[1] to m.groupValues[2].split(',').map(String::trim).filter(String::isNotEmpty).map { it.substringBefore(':').trim() }
        }
        val methods = nativeClass.declaredMethods.filter { Modifier.isNative(it.modifiers) && reads(it.name) }
        assertEquals("each native method is declared once in the source", methods.map { it.name }.sorted(), names.keys.sorted())
        return methods.associate { m ->
            val paramNames = names.getValue(m.name)
            assertEquals("${m.name}: the source's parameters", m.parameterTypes.size, paramNames.size)
            m.name to Signature(paramNames.zip(m.parameterTypes.map(::jniType)), jniType(m.returnType))
        }
    }

    /** The core's exported functions of this object, past the two JNI parameters (`JNIEnv*`, `jclass`), by function name. */
    protected fun zigExports(): Map<String, Signature> =
        Regex("""export fn ${Regex.escape(EXPORT_PREFIX)}(\w+)\(([^)]*)\)\s*callconv\(\.c\)\s*([\w.]+)""").findAll(zigSource())
            .filter { reads(it.groupValues[1]) }.associate { m ->
                val params = m.groupValues[2].split(',').map(String::trim).filter(String::isNotEmpty).map {
                    it.substringBefore(':').trim() to it.substringAfter(':').trim().removePrefix("c.")
                }
                assertTrue("${m.groupValues[1]} takes the JNIEnv and the class first", params.size >= 2)
                m.groupValues[1] to Signature(params.drop(2), m.groupValues[3].removePrefix("c."))
            }

    private fun reads(name: String) = only.isEmpty() || name in only

    /** The JNI type a JVM type crosses as, spelled as jni.h spells it. */
    private fun jniType(type: Class<*>) = when (type) {
        Int::class.javaPrimitiveType -> "jint"
        Long::class.javaPrimitiveType -> "jlong"
        Float::class.javaPrimitiveType -> "jfloat"
        Boolean::class.javaPrimitiveType -> "jboolean"
        Void.TYPE -> "void"
        IntArray::class.java -> "jintArray"
        LongArray::class.java -> "jlongArray"
        String::class.java -> "jstring"
        Array<String>::class.java -> "jobjectArray"
        else -> references[type] ?: "unexpected ${type.name}"
    }

    /** The Zig files that export the object's functions, read as one text. */
    protected fun zigSource(): String = zigFiles.joinToString("\n") { File(it).readText() }

    /** A file from the app module's directory (Gradle's) or the repository's. */
    protected fun source(vararg paths: String) = paths.map(::File).first { it.isFile }.readText()
}

/** A Kotlin parameter's name as the core spells it: `doubleTapSlopPx` is `double_tap_slop_px`. */
internal fun snakeCase(name: String) = name.replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), "_").lowercase()
