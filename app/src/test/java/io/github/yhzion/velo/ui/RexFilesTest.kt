package io.github.yhzion.velo.ui

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.rememberFakeConnection
import io.github.yhzion.velo.ui.theme.VeloTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver

/**
 * The documents of the Rex file transfer (#1244): which remote path one receive may name, what a
 * save writes and what it takes back when its provider dies or the save is interrupted, and what
 * the panels keep of a picker's answer, a replacement approval, or a receive whose screen went
 * away before its answer came.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class RexFilesTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    /** A documents provider: it names the one document a picker returns, records what is deleted
     * of it, and offers no output stream of its own (a save's stream is registered on the resolver). */
    private class Docs(private val name: String) : ContentProvider() {
        val deleted = mutableListOf<Uri>()
        override fun onCreate() = true
        override fun getType(uri: Uri) = "application/octet-stream"
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor =
            MatrixCursor(projection!!).apply {
                addRow(projection.map { if (it == OpenableColumns.DISPLAY_NAME) name else null }.toTypedArray())
            }

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        /** A storage provider refuses a plain delete: a document goes only by its provider's own call. */
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
            throw UnsupportedOperationException("a document is deleted by its provider's own call")

        /** That call, as `DocumentsContract.deleteDocument` makes it. */
        @Suppress("DEPRECATION")
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
            check(method == "android:deleteDocument") { method }
            deleted += extras?.getParcelable<Uri>("uri") ?: return null
            return Bundle().apply { putBoolean("result", true) }
        }

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?
        ): Int = 0

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? =
            throw FileNotFoundException("no files of mine")
    }

    /** What the provider took of the archive, until [dieAfter] bytes, when its process dies. */
    private class ProviderOutput(private val dieAfter: Int = Int.MAX_VALUE) : OutputStream() {
        val taken = ByteArrayOutputStream()
        override fun write(b: Int) = write(byteArrayOf(b.toByte()))
        override fun write(b: ByteArray, off: Int, len: Int) {
            if (taken.size() >= dieAfter) throw RuntimeException("the provider's process died")
            taken.write(b, off, len)
        }
    }

    /** A document that reads nothing until [release], then gives [bytes]. */
    private class Held(
        private val bytes: ByteArray,
        private val entered: CountDownLatch,
        private val release: CountDownLatch
    ) : InputStream() {
        private var at = 0
        override fun read(): Int {
            entered.countDown()
            release.await()
            return if (at < bytes.size) bytes[at++].toInt() and 0xff else -1
        }
    }

    /** A document whose provider dies at its first byte. */
    private object Dead : InputStream() {
        override fun read(): Int = throw IllegalStateException("the provider's process died")
    }

    private val context get() = RuntimeEnvironment.getApplication()
    private val resolver get() = context.contentResolver
    private val picked = Uri.parse("content://test.docs/notes.txt")
    private val saved = Uri.parse("content://test.docs/out")
    private val temps = mutableListOf<File>()
    private var active = true

    /** Whether the panels are composed: a test stops showing them as the workspace does. */
    private val shown = mutableStateOf(true)
    private lateinit var docs: Docs

    @Before
    fun register() {
        docs = Docs("notes.txt")
        docs.attachInfo(context, android.content.pm.ProviderInfo().apply { authority = "test.docs" })
        ShadowContentResolver.registerProviderInternal("test.docs", docs)
    }

    @After
    fun reset() {
        ShadowVeloCore.resetRex()
        temps.forEach { it.delete() }
    }

    /** An archive of [size] bytes, as a receive would leave it in the cache. */
    private fun archive(size: Int = 70_000): File = File.createTempFile("rex-", ".tar").apply {
        temps += this
        outputStream().use { it.write(ByteArray(size) { (it % 251).toByte() }) }
    }

    @Test
    fun aReceivePathWhoseStepsResolveSomewhereElseIsRefusedHoweverSafeItsNameIs() {
        for (path in listOf(
            "/dir/../file.txt", "/dir/./file.txt", "/a/./b/c", "/a/b/../c", "/..", "/./x", "~/a/../b", "~/./x",
            "/dir/*/file.txt", "/dir?\n/file.txt"
        )) {
            assertFalse(path, receivePath(path))
        }
        assertTrue(receivePath("/reports/2026.txt"))
        assertTrue(receivePath("~/.config/notes"))
    }

    @Test
    fun aSaveWritesTheWholeArchiveAndAsksNothingElseOfTheProvider() {
        val file = archive()
        val out = ProviderOutput()
        shadowOf(resolver).registerOutputStream(saved, out)
        var checks = 0
        saveArchive(resolver, saved, file) { checks++ }
        assertArrayEquals(file.readBytes(), out.taken.toByteArray())
        assertTrue("interruption is asked between chunks", checks >= 2)
        assertTrue(docs.deleted.isEmpty())
    }

    @Test
    fun aProviderThatDiesMidWriteHasItsPartialDocumentTakenBackAndTheErrorNamed() {
        val file = archive()
        val out = ProviderOutput(dieAfter = 10_000)
        shadowOf(resolver).registerOutputStream(saved, out)
        assertThrows(RuntimeException::class.java) { saveArchive(resolver, saved, file) {} }
        assertTrue("the write had begun", out.taken.size() > 0)
        assertEquals(listOf(saved), docs.deleted)
    }

    @Test
    fun anInterruptedSaveHasItsPartialDocumentTakenBackAndStaysInterrupted() {
        val file = archive()
        val out = ProviderOutput()
        shadowOf(resolver).registerOutputStream(saved, out)
        var checks = 0
        assertThrows(CancellationException::class.java) {
            saveArchive(resolver, saved, file) { if (++checks == 2) throw CancellationException("the panel went away") }
        }
        assertTrue("the write had begun", out.taken.size() > 0)
        assertEquals(listOf(saved), docs.deleted)
    }

    @Test
    fun aDocumentThatWasNeverOpenedKeepsWhateverItHeld() {
        val file = archive()
        assertThrows(IOException::class.java) { saveArchive(resolver, saved, file) {} }
        assertTrue(docs.deleted.isEmpty())
    }

    private fun open(catalog: String, safeFolder: Boolean = false, reply: String = """{"code":"ServerRefused"}""") {
        val state = UiState(
            status = "connected", session = "s", sessions = listOf(SessionInfo("s", "Project")),
            canUploadToShellFolder = safeFolder
        )
        ShadowVeloCore.rexReply = { _, request -> if (request.contains("catalog")) catalog else reply }
        compose.setContent {
            val conn = rememberFakeConnection(state)
            VeloTheme {
                if (conn.connected && shown.value) {
                    val panel = remember(conn) { RexPanel(conn, "s", "Laptop") { active } }
                    RexBlocks(panel, {}, {})
                }
            }
        }
        waitFor("Laptop · Project")
        // The list appears only after the catalog answer is read: wait for it so a test that replaces
        // rexReply next cannot refuse a catalog request still in flight.
        if ("\"send\":true" in catalog) waitFor("Send to Remote…")
        if ("\"receive\":true" in catalog) waitFor("Save to This Device…")
    }

    private fun waitFor(text: String) {
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    private fun labelLayout(label: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(label, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    /** Opens the Send panel's document picker and answers it with the picked document, once [beforeResult] has run. */
    private fun answerPicker(beforeResult: () -> Unit = {}) {
        waitFor("Choose file…")
        compose.onNodeWithText("Choose file…").performScrollTo().performClick()
        compose.runOnIdle {
            val activity = shadowOf(compose.activity)
            val started = activity.nextStartedActivityForResult
            beforeResult()
            activity.receiveResult(started.intent, Activity.RESULT_OK, Intent().setData(picked))
        }
    }

    /** Opens one of the transfer panels once the menu lists it. */
    private fun openPanel(menu: String) {
        waitFor(menu)
        compose.onNodeWithText(menu).performScrollTo().performClick()
    }

    /** Picks the document into the Send panel and waits for it to be read as one item. */
    private fun pickFile(content: InputStream) {
        shadowOf(resolver).registerInputStream(picked, content)
        answerPicker()
        waitFor("notes.txt · 1 items")
    }

    @Test
    fun aSendToAServerThatCannotPromiseANewNameWaitsForApprovalForEachDestination() {
        open("""{"send":true}""")
        openPanel("Send to Remote…")
        pickFile("notes".byteInputStream())
        compose.onNode(hasSetTextAction()).performTextInput("/tmp")
        waitFor("Destination: /tmp/notes.txt")
        compose.onNodeWithText("Send").assertIsNotEnabled()
        waitFor("guarantee a new name")
        compose.onNodeWithText("Allow replacement…").performScrollTo().performClick()
        compose.onNodeWithText("Replace").assertIsEnabled()
        // A new destination is a new decision: the approval does not carry over.
        compose.onNode(hasSetTextAction()).performTextReplacement("/var")
        waitFor("Destination: /var/notes.txt")
        compose.onNodeWithText("Send").assertIsNotEnabled()
    }

    @Test
    fun aServerThatPromisesANewNameNeedsNoApprovalOfAReplacement() {
        open("""{"send":true}""", safeFolder = true)
        openPanel("Send to Remote…")
        pickFile("notes".byteInputStream())
        compose.onNode(hasSetTextAction()).performTextInput("/tmp")
        waitFor("Destination: /tmp/notes.txt")
        compose.onNodeWithText("Send").assertIsEnabled()
        compose.onNodeWithText("guarantee a new name", substring = true).assertDoesNotExist()
    }

    @Test
    fun aSentItemIsReportedInTheFolderTheServerConfirmedNotAsTyped() {
        open("""{"send":true}""", safeFolder = true, reply = """{"status":"saved","path":"/real/dir/notes.txt"}""")
        openPanel("Send to Remote…")
        pickFile("notes".byteInputStream())
        compose.onNode(hasSetTextAction()).performTextInput("/tmp/link")
        waitFor("Destination: /tmp/link/notes.txt")
        compose.onNodeWithText("Send").performClick()
        waitFor("Sent notes.txt to /real/dir.")
    }

    @Test
    fun aSentItemIsReportedInTheTypedFolderWhenTheAnswerNamesNoOther() {
        assertEquals("/tmp/link", sentFolder("""{"status":"ok"}""", "/tmp/link"))
        assertEquals("/tmp/link", sentFolder("not an answer", "/tmp/link"))
        assertEquals("/", sentFolder("""{"status":"saved","path":"/notes.txt"}""", "/tmp/link"))
        assertEquals("/tmp/link", sentFolder("""{"status":"saved","path":"notes.txt"}""", "/tmp/link"))
        assertEquals("/tmp/link", sentFolder("""{"status":"saved","path":""}""", "/tmp/link"))
    }

    @Test
    fun aSendWithAFolderAndNoItemSaysWhatIsMissing() {
        open("""{"send":true}""", safeFolder = true)
        openPanel("Send to Remote…")
        waitFor("Choose a file or folder, then enter the remote folder.")
        compose.onNodeWithText("Send").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("/tmp")
        waitFor("Choose a file or folder to send.")
        compose.onNodeWithText("Send").assertIsNotEnabled()
        pickFile("notes".byteInputStream())
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithText("Choose a file or folder to send.")
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isEmpty()
        }
        compose.onNodeWithText("Send").assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "w876dp-h555dp-360dpi")
    fun theTwoChoicesOfASendSitSideBySideWhereBothNamesKeepOneLine() {
        open("""{"send":true}""")
        openPanel("Send to Remote…")
        val file = compose.onNodeWithText("Choose file…").getBoundsInRoot()
        val folder = compose.onNodeWithText("Choose folder…").getBoundsInRoot()
        assertEquals(file.top.value, folder.top.value, 1f)
        assertEquals((file.bottom - file.top).value, (folder.bottom - folder.top).value, 1f)
        assertTrue("the two choices do not touch", file.right < folder.left)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-420dpi")
    fun theTwoChoicesOfASendSitOneUnderTheOtherWhereBothNamesWouldNotFit() {
        open("""{"send":true}""")
        openPanel("Send to Remote…")
        val file = compose.onNodeWithText("Choose file…").getBoundsInRoot()
        val folder = compose.onNodeWithText("Choose folder…").getBoundsInRoot()
        assertTrue("one under the other", file.bottom <= folder.top)
        assertEquals(file.left.value, folder.left.value, 1f)
        assertEquals((file.right - file.left).value, (folder.right - folder.left).value, 1f)
    }

    @Test
    fun aSendWithAnItemAndNoFolderSaysWhatIsMissing() {
        open("""{"send":true}""", safeFolder = true)
        openPanel("Send to Remote…")
        pickFile("notes".byteInputStream())
        waitFor("Enter the remote folder to send to.")
        compose.onNodeWithText("Send").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("/tmp")
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithText("Enter the remote folder to send to.")
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isEmpty()
        }
        compose.onNodeWithText("Send").assertIsEnabled()
    }

    @Test
    fun aSendFolderThatIsNotAllowedSaysWhyOnceUnderTheField() {
        open("""{"send":true}""", safeFolder = true)
        openPanel("Send to Remote…")
        pickFile("notes".byteInputStream())
        compose.onNode(hasSetTextAction()).performTextInput("/tmp/")
        waitFor("Omit the trailing slash.")
        compose.onNodeWithText("Send").assertIsNotEnabled()
        // Once, under the field: said above it as well, a short screen with the keyboard open shows the copy
        // and hides the field's.
        compose.onAllNodesWithText("Omit the trailing slash.").assertCountEquals(1)
        assertTrue(
            "the reason is under the field",
            compose.onNodeWithText("Omit the trailing slash.").getBoundsInRoot().top >
                    compose.onNode(hasSetTextAction()).getBoundsInRoot().bottom
        )
        compose.onNode(hasSetTextAction()).performTextReplacement("/tmp")
        waitFor("Destination: /tmp/notes.txt")
        compose.onNodeWithText("Send").assertIsEnabled()
    }

    @Test
    fun aSendThatWaitsForApprovalNamesItAboveTheField() {
        open("""{"send":true}""")
        openPanel("Send to Remote…")
        pickFile("notes".byteInputStream())
        compose.onNode(hasSetTextAction()).performTextInput("/tmp")
        waitFor("Destination: /tmp/notes.txt")
        compose.onNodeWithText("Send").assertIsNotEnabled()
        waitFor("Allow replacement before you send.")
        compose.onNodeWithText("Allow replacement…").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithText("Allow replacement before you send.")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()
        }
        compose.onNodeWithText("Replace").assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "w393dp-h800dp-420dpi")
    fun theTwoChoicesKeepTheirNamesOnOneLineJustAboveAndBelowTheWidthTheyNeed() {
        val width = mutableIntStateOf(0)
        val needed = mutableIntStateOf(0)
        compose.setContent {
            VeloTheme {
                val density = LocalDensity.current
                val style = VeloTheme.type.body.copy(fontWeight = FontWeight.Medium)
                val measurer = rememberTextMeasurer()
                val widest = remember(measurer, style) {
                    listOf("Choose file…", "Choose folder…").maxOf { measurer.measure(it, style).size.width }
                }
                val pad = with(density) { VeloTheme.space.s20.roundToPx() }
                val gap = with(density) { VeloTheme.sizes.gap.roundToPx() }
                val need = widest * 2 + pad * 4 + gap
                SideEffect { needed.value = need }
                if (width.value > 0) Box(Modifier.width(with(density) { width.value.toDp() })) {
                    SendChoices(enabled = true, onFile = {}, onFolder = {}, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        compose.waitForIdle()
        assertTrue("the threshold was measured", needed.value > 0)
        for ((w, sideBySide) in listOf(needed.value - 1 to false, needed.value + 1 to true)) {
            compose.runOnIdle { width.value = w }
            compose.waitForIdle()
            val file = compose.onNodeWithText("Choose file…").getBoundsInRoot()
            val folder = compose.onNodeWithText("Choose folder…").getBoundsInRoot()
            if (sideBySide) {
                assertEquals(file.top.value, folder.top.value, 1f)
                assertTrue("the two choices do not touch", file.right < folder.left)
            } else {
                assertTrue("one under the other", file.bottom <= folder.top)
                assertEquals(file.left.value, folder.left.value, 1f)
            }
            for (label in listOf("Choose file…", "Choose folder…")) {
                val layout = labelLayout(label)
                assertEquals("$label at $w px", 1, layout.lineCount)
                assertFalse("$label is cut at $w px", layout.isLineEllipsized(0))
            }
        }
    }

    @Test
    fun aSendPickerThatCannotOpenIsNamedAndLeavesTheItemAndFolder() {
        open("""{"send":true}""", safeFolder = true)
        openPanel("Send to Remote…")
        pickFile("notes".byteInputStream())
        compose.onNode(hasSetTextAction()).performTextInput("/tmp")
        waitFor("Destination: /tmp/notes.txt")
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)
        compose.onNodeWithText("Choose folder…").performScrollTo().performClick()
        waitFor("No document picker is available.")
        compose.onNodeWithText("notes.txt · 1 items", substring = true).assertExists()
        compose.onNodeWithText("Send").assertIsEnabled()
        compose.onNodeWithText("Choose file…").performScrollTo().performClick()
        compose.waitForIdle()
        waitFor("No document picker is available.")
        compose.onNodeWithText("notes.txt · 1 items", substring = true).assertExists()
        compose.onNodeWithText("Send").assertIsEnabled()
    }

    @Test
    fun aReplacedScopeDropsTheSendItemAndApprovalAndTypingKeepsItsMessage() {
        open("""{"send":true}""")
        openPanel("Send to Remote…")
        pickFile("notes".byteInputStream())
        compose.onNode(hasSetTextAction()).performTextInput("/tmp")
        waitFor("Destination: /tmp/notes.txt")
        compose.onNodeWithText("Allow replacement…").performScrollTo().performClick()
        waitFor("Replace")
        ShadowVeloCore.rexScope = 20L
        compose.onNodeWithText("Replace").performClick()
        waitFor("connection changed")
        assertEquals(
            0,
            compose.onAllNodesWithText("notes.txt", substring = true)
                .fetchSemanticsNodes(atLeastOneRootRequired = false).size
        )
        assertEquals(
            0,
            compose.onAllNodesWithText("Matching files will be replaced.")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).size
        )
        compose.onNodeWithText("Send").assertIsNotEnabled()
        compose.onNodeWithText("Back").assertIsEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("x")
        compose.waitForIdle()
        waitFor("connection changed")
    }

    @Test
    fun aReceiveWithNoPathSaysWhatIsMissing() {
        open("""{"receive":true}""")
        openPanel("Save to This Device…")
        waitFor("Enter the remote file or folder to receive.")
        compose.onNodeWithText("Receive").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("~/reports")
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithText("Enter the remote file or folder to receive.")
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isEmpty()
        }
        compose.onNodeWithText("Receive").assertIsEnabled()
    }

    @Test
    fun aReceivePathThatIsNotAllowedSaysItsTrueReasonOnceUnderTheField() {
        open("""{"receive":true}""")
        openPanel("Save to This Device…")
        val field = compose.onNode(hasSetTextAction())
        val cases = listOf(
            "/" to "Choose a file or folder inside /.",
            "~" to "Choose a file or folder inside your home.",
            "~/" to "Choose a file or folder inside your home.",
            "/dir/../a" to "Remove the . or .. steps from the path.",
            "/reports/" to "Omit the trailing slash.",
            "/dir/*/file.txt" to "Remove * ? [ or \\ from the path.",
            "relative/file" to "Enter one path starting with / or ~."
        )
        for ((path, reason) in cases) {
            field.performTextReplacement(path)
            waitFor(reason)
            compose.onNodeWithText("Receive").assertIsNotEnabled()
            compose.onAllNodesWithText(reason).assertCountEquals(1)
            assertTrue(
                path,
                compose.onNodeWithText(reason).getBoundsInRoot().top > field.getBoundsInRoot().bottom
            )
        }
    }

    @Test
    fun aSavePickerThatCannotOpenIsNamedAndKeepsTheArchivePending() {
        val release = CountDownLatch(1)
        startReceive(release)
        compose.waitUntil(5_000) { shadowOf(Looper.getMainLooper()).idle(); archives() == 1 }
        release.countDown()
        waitFor("Choose where to save")
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)
        compose.onNodeWithText("Save as…").performClick()
        waitFor("No document picker is available.")
        compose.onNodeWithText("Save as…").assertIsEnabled()
        assertEquals("the archive stays pending for another try", 1, archives())
    }

    @Test
    fun aReplacedScopeDisablesSaveAsAndKeepsTheArchiveUntilThePanelGoes() {
        val release = CountDownLatch(1)
        startReceive(release)
        compose.waitUntil(5_000) { shadowOf(Looper.getMainLooper()).idle(); archives() == 1 }
        release.countDown()
        waitFor("Choose where to save")
        ShadowVeloCore.rexScope = 20L
        compose.onNodeWithText("Save as…").performClick()
        waitFor("connection changed")
        compose.onNodeWithText("Save as…").assertIsNotEnabled()
        compose.onNodeWithText("Back").assertIsEnabled()
        assertEquals("the archive goes only when the panel does", 1, archives())
    }

    @Test
    fun aReceiveFieldTypedAfterItsScopeWasReplacedKeepsTheMessage() {
        open("""{"receive":true}""")
        openPanel("Save to This Device…")
        compose.onNode(hasSetTextAction()).performTextInput("~/notes.txt")
        ShadowVeloCore.rexScope = 20L
        compose.onNodeWithText("Receive").performClick()
        waitFor("connection changed")
        compose.onNode(hasSetTextAction()).performTextInput("x")
        compose.waitForIdle()
        waitFor("connection changed")
        compose.onNodeWithText("Receive").assertIsNotEnabled()
    }

    @Test
    fun aMessageFromTheStepBeforeIsClearedWhenTheNextSaveStarts() {
        val release = CountDownLatch(1)
        startReceive(release)
        compose.waitUntil(5_000) { shadowOf(Looper.getMainLooper()).idle(); archives() == 1 }
        context.cacheDir.listFiles { _, name -> name.startsWith("rex-") }!!.single()
            .writeBytes(ByteArray(70_000) { (it % 251).toByte() })
        release.countDown()
        waitFor("Choose where to save")
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        shadowOf(resolver).registerOutputStream(saved, object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) {
                entered.countDown()
                finish.await()
            }
        })
        try {
            answerSave()
            compose.waitUntil(5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                entered.count == 0L
            }
            compose.waitForIdle()
            assertEquals(
                "the received message is gone while the save runs",
                0,
                compose.onAllNodesWithText("Choose where to save", substring = true)
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).size
            )
        } finally {
            finish.countDown()
        }
        waitFor("Saved the archive.")
    }

    @Test
    fun aPickThatEndsAfterItsSessionWentAwayNamesTheChangeAndKeepsNoItem() {
        open("""{"send":true}""")
        openPanel("Send to Remote…")
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        shadowOf(resolver).registerInputStream(picked, Held("notes".toByteArray(), entered, release))
        answerPicker()
        try {
            assertTrue("the read began", entered.await(5, TimeUnit.SECONDS))
            active = false
            release.countDown()
            waitFor("connection changed")
            compose.runOnIdle { }
            assertEquals(
                0, compose.onAllNodesWithText("notes.txt", substring = true)
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).size
            )
        } finally {
            release.countDown()
        }
    }

    private fun archives() = context.cacheDir.listFiles { _, name -> name.startsWith("rex-") }?.size ?: 0

    @Test
    fun aReceiveStillUnderWayLeavesNoArchiveWhenItsPanelGoesAway() {
        open("""{"receive":true}""")
        val started = CountDownLatch(1)
        val hold = CountDownLatch(1)
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("receive")) {
                started.countDown(); hold.await(); """{"status":"ok"}"""
            } else """{"code":"ServerRefused"}"""
        }
        openPanel("Save to This Device…")
        compose.onNode(hasSetTextAction()).performTextInput("~/notes.txt")
        compose.onNodeWithText("Receive").performClick()
        assertTrue("the receive reached its worker", started.await(5, TimeUnit.SECONDS))
        assertEquals(1, archives())
        try {
            compose.runOnUiThread { shown.value = false }
            compose.runOnIdle { }
            assertEquals(0, archives())
        } finally {
            hold.countDown()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    /** Opens the Receive panel and starts a receive whose worker answers once [release] is counted down. */
    private fun startReceive(release: CountDownLatch) {
        open("""{"receive":true}""")
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("receive")) {
                release.await(); """{"status":"ok"}"""
            } else """{"code":"ServerRefused"}"""
        }
        openPanel("Save to This Device…")
        compose.onNode(hasSetTextAction()).performTextInput("~/notes.txt")
        compose.onNodeWithText("Receive").performClick()
    }

    /** Answers the Receive panel's document picker with the document to save to. */
    private fun answerSave(beforeResult: () -> Unit = {}) {
        compose.onNodeWithText("Save as…").performClick()
        compose.runOnIdle {
            val activity = shadowOf(compose.activity)
            val started = activity.nextStartedActivityForResult
            beforeResult()
            activity.receiveResult(started.intent, Activity.RESULT_OK, Intent().setData(saved))
        }
    }

    @Test
    fun aPickAnsweredAfterItsScopeWasReplacedNamesTheChangeAndIsNotRead() {
        open("""{"send":true}""")
        openPanel("Send to Remote…")
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        shadowOf(resolver).registerInputStream(picked, Held("notes".toByteArray(), entered, release))
        // The scope is replaced while the picker is up: the session and its link are the same, and only the
        // native scope the panel was opened on is gone.
        answerPicker(beforeResult = { ShadowVeloCore.rexScope = 20L })
        try {
            waitFor("connection changed")
            compose.runOnIdle { }
            assertEquals(
                0,
                compose.onAllNodesWithText("notes.txt", substring = true)
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).size
            )
            assertFalse("the stale answer is not read", entered.await(300, TimeUnit.MILLISECONDS))
        } finally {
            release.countDown()
        }
    }

    @Test
    fun aReadThatEndsAfterItsScopeWasReplacedNamesTheChangeAndKeepsNoItem() {
        open("""{"send":true}""")
        openPanel("Send to Remote…")
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        shadowOf(resolver).registerInputStream(picked, Held("notes".toByteArray(), entered, release))
        answerPicker()
        try {
            assertTrue("the read began", entered.await(5, TimeUnit.SECONDS))
            ShadowVeloCore.rexScope = 20L
            release.countDown()
            waitFor("connection changed")
            compose.runOnIdle { }
            assertEquals(
                0,
                compose.onAllNodesWithText("notes.txt", substring = true)
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).size
            )
        } finally {
            release.countDown()
        }
    }

    @Test
    fun aProviderThatDiesWhileAnItemIsReadIsNamedAndKeepsNoItem() {
        open("""{"send":true}""")
        openPanel("Send to Remote…")
        shadowOf(resolver).registerInputStream(picked, Dead)
        answerPicker()
        waitFor("document provider stopped")
        compose.onNodeWithText("Reading…").assertDoesNotExist()
        assertEquals(
            0,
            compose.onAllNodesWithText("notes.txt", substring = true)
                .fetchSemanticsNodes(atLeastOneRootRequired = false).size
        )
    }

    @Test
    fun aReplacedScopeAtTheSameSessionStartsNoReceiveAndNamesTheChange() {
        open("""{"receive":true}""")
        openPanel("Save to This Device…")
        compose.onNode(hasSetTextAction()).performTextInput("~/notes.txt")
        ShadowVeloCore.rexScope = 20L
        compose.onNodeWithText("Receive").performClick()
        waitFor("connection changed")
        compose.runOnIdle { }
        assertTrue(ShadowVeloCore.rexRuns.none { "receive" in it.third })
        assertEquals(0, archives())
    }

    @Test
    fun aSaveAnsweredAfterItsScopeWasReplacedNamesTheChangeAndWritesNothing() {
        val release = CountDownLatch(1)
        startReceive(release)
        context.cacheDir.listFiles { _, name -> name.startsWith("rex-") }!!.single().writeText("pending")
        release.countDown()
        waitFor("Choose where to save")
        val out = ProviderOutput()
        shadowOf(resolver).registerOutputStream(saved, out)
        answerSave { ShadowVeloCore.rexScope = 20L }
        waitFor("connection changed")
        compose.runOnIdle { }
        assertEquals(0, out.taken.size())
        assertEquals("the archive goes only when the panel does", 1, archives())
    }

    @Test
    fun aSaveAnsweredByTheSameScopeWritesTheWholeArchiveAndLeavesNoTempFile() {
        val release = CountDownLatch(1)
        startReceive(release)
        compose.waitUntil(5_000) { shadowOf(Looper.getMainLooper()).idle(); archives() == 1 }
        val bytes = ByteArray(70_000) { (it % 251).toByte() }
        context.cacheDir.listFiles { _, name -> name.startsWith("rex-") }!!.single().writeBytes(bytes)
        release.countDown()
        waitFor("Choose where to save")
        val out = ProviderOutput()
        shadowOf(resolver).registerOutputStream(saved, out)
        answerSave()
        waitFor("Saved the archive.")
        assertEquals(0, archives())
        assertArrayEquals(bytes, out.taken.toByteArray())
        assertTrue(docs.deleted.isEmpty())
    }
}
