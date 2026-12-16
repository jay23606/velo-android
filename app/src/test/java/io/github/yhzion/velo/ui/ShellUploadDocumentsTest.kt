package io.github.yhzion.velo.ui

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.CursorWrapper
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.IOException
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowContentResolver

/**
 * What a picker returned, read through the document provider's contract (#1057): a tree is asked
 * for its root by the document URI built on it, its children are listed from the tree, a listing
 * is read no further than one archive can hold, and what is not a regular file or a folder is refused.
 */
@RunWith(RobolectricTestRunner::class)
class ShellUploadDocumentsTest {
    /** A document provider over documents of an id, a name, a kind and children. */
    private class Docs : ContentProvider() {
        private class Doc(val name: String, val directory: Boolean, val virtual: Boolean)
        private val docs = HashMap<String, Doc>()
        private val children = HashMap<String, MutableList<String>>()
        /** Every URI asked of it. */
        val asked = mutableListOf<Uri>()
        /** How far its listings were read. */
        var rowsRead = 0

        fun put(id: String, parent: String? = null, name: String, directory: Boolean = false, virtual: Boolean = false) {
            docs[id] = Doc(name, directory, virtual)
            if (parent != null) children.getOrPut(parent) { mutableListOf() }.add(id)
        }

        override fun onCreate() = true

        override fun getType(uri: Uri) = if (docs[uri.lastPathSegment]?.directory == true) DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream"

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
            asked += uri
            val ids = if (uri.lastPathSegment == "children") children[uri.pathSegments[uri.pathSegments.size - 2]].orEmpty() else listOf(uri.lastPathSegment)
            val cursor = MatrixCursor(projection!!).apply {
                for (id in ids) if (id != null && docs.containsKey(id)) addRow(projection.map { column(it, id) }.toTypedArray())
            }
            return object : CursorWrapper(cursor) {
                override fun moveToNext(): Boolean = super.moveToNext().also { if (it) rowsRead++ }
            }
        }

        private fun column(column: String, id: String): Any? {
            val doc = docs.getValue(id)
            return when (column) {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID -> id
                OpenableColumns.DISPLAY_NAME -> doc.name
                DocumentsContract.Document.COLUMN_MIME_TYPE -> if (doc.directory) DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream"
                DocumentsContract.Document.COLUMN_FLAGS -> if (doc.virtual) DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT else 0
                else -> null
            }
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private val resolver get() = RuntimeEnvironment.getApplication().contentResolver
    private lateinit var docs: Docs
    private val tree = Uri.parse("content://test.docs/tree/root")
    private fun document(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)
    private fun at(path: String) = Uri.parse("content://test.docs/$path")

    @Before fun register() {
        docs = Docs()
        ShadowContentResolver.registerProviderInternal("test.docs", docs)
    }

    /** Every entry's path of an archive, as its headers say them. */
    private fun paths(archive: ShellArchive): List<String> {
        val out = mutableListOf<String>()
        var at = 0
        fun field(start: Int, len: Int) = String(archive.bytes, start, len, Charsets.UTF_8).substringBefore('\u0000')
        while (archive.bytes.copyOfRange(at, at + 512).any { it != 0.toByte() }) {
            val size = field(at + 124, 12).toInt(8)
            out += field(at + 345, 155).let { if (it.isEmpty()) "" else "$it/" } + field(at, 100)
            at += 512 + (size + 511) / 512 * 512
        }
        return out
    }

    private fun failure(block: () -> Unit): String? = assertThrows(IOException::class.java) { block() }.message

    @Test fun aTreeIsAskedForItsRootByItsDocumentUriAndItsChildrenFromTheTree() {
        docs.put("root", name = "Projects", directory = true)
        docs.put("a", "root", "notes.txt")
        docs.put("b", "root", "sub", directory = true)
        docs.put("c", "b", "한.jpg")
        shadowOf(resolver).registerInputStream(document("a"), byteArrayOf(1, 2, 3).inputStream())
        shadowOf(resolver).registerInputStream(document("c"), byteArrayOf(9, 9).inputStream())
        val (name, node) = resolver.uploadRoot(tree, folder = true)
        val archive = archiveUpload(name, node)
        assertEquals("Projects", archive.name)
        assertEquals(4, archive.entries)
        assertEquals(5, archive.size)
        assertEquals(listOf("Projects/", "Projects/notes.txt", "Projects/sub/", "Projects/sub/한.jpg"), paths(archive))
        // The tree URI alone names no document: the root is asked for by the document URI built on it.
        assertEquals(listOf(document("root"), DocumentsContract.buildChildDocumentsUriUsingTree(tree, "root"),
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, "b")), docs.asked)
    }

    @Test fun aListingTooLargeForOneArchiveStopsBeingReadWhereTheArchiveWouldOverflow() {
        docs.put("root", name = "Huge", directory = true)
        repeat(5_000) { docs.put("f$it", "root", "file$it") }
        val (name, node) = resolver.uploadRoot(tree, folder = true)
        assertEquals(UPLOAD_TOO_MANY, failure { archiveUpload(name, node) })
        // The root and exactly enough children to prove it cannot fit were read.
        assertEquals(UPLOAD_MAX_ENTRIES + 1, docs.rowsRead)
    }

    @Test fun whatIsNeitherARegularFileNorAFolderIsRefusedWithItsReason() {
        docs.put("root", name = "Projects", directory = true)
        docs.put("v", "root", "link", virtual = true)
        val (rootName, rootNode) = resolver.uploadRoot(tree, folder = true)
        assertEquals(UPLOAD_NOT_REGULAR, failure { archiveUpload(rootName, rootNode) })
        docs.put("folder", "root", "folder.txt", directory = true)
        assertEquals(UPLOAD_NOT_A_FILE, failure { resolver.uploadRoot(at("document/folder"), folder = false) })
        // A URI that is no tree names no folder.
        assertEquals(UPLOAD_FOLDER_UNREADABLE, failure { resolver.uploadRoot(at("document/folder"), folder = true) })
        assertEquals(UPLOAD_NO_NAME, failure { resolver.uploadRoot(at("tree/nowhere"), folder = true) })
        // A file is read by its own URI and named as its provider names it.
        docs.put("photo", name = "사진.png")
        shadowOf(resolver).registerInputStream(at("document/photo"), byteArrayOf(1).inputStream())
        val (fileName, fileNode) = resolver.uploadRoot(at("document/photo"), folder = false)
        val archive = archiveUpload(fileName, fileNode)
        assertEquals("사진.png", archive.name)
        assertEquals(1, archive.size)
    }
}
