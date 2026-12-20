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
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
    }

    private fun waitFor(text: String) {
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    /** Opens the Send panel's document picker and answers it with the picked document. */
    private fun answerPicker() {
        waitFor("Choose file…")
        compose.onNodeWithText("Choose file…").performScrollTo().performClick()
        compose.runOnIdle {
            val activity = shadowOf(compose.activity)
            val started = activity.nextStartedActivityForResult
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
        // The session and its link are the same; only the native scope the panel was opened on is gone.
        ShadowVeloCore.rexScope = 20L
        answerPicker()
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
