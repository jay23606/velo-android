package io.github.yhzion.velo.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import io.github.yhzion.velo.ui.theme.MenuItem
import io.github.yhzion.velo.ui.theme.VeloButton
import io.github.yhzion.velo.ui.theme.VeloDialog
import io.github.yhzion.velo.ui.theme.VeloTheme
import io.github.yhzion.velo.ui.theme.VeloTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.put
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

private const val limits = "One file or folder, up to 256 items and 8 MiB including archive headers."

private val answerJson = Json { ignoreUnknownKeys = true }

@Serializable
private data class RexSent(val path: String? = null)

/** The folder a sent item is reported in: the one the server's answer confirms, else the folder as typed. */
internal fun sentFolder(answer: String, typed: String): String {
    // The core confirms an absolute path. Anything else is no confirmation.
    val path = runCatching { answerJson.decodeFromString<RexSent>(answer).path }.getOrNull()
        ?.takeIf { it.startsWith('/') } ?: return typed
    return path.substringBeforeLast('/').ifEmpty { "/" }
}

@Composable
internal fun SendPanel(panel: RexPanel, back: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val action = rememberRexAction(panel)
    var archive by remember { mutableStateOf<ShellArchive?>(null) }
    var reading by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf(false) }
    val safe = panel.conn.steady.canUploadToShellFolder
    // A picker's answer belongs to the screen and the session it was opened for.
    val disposed = remember { java.util.concurrent.atomic.AtomicBoolean() }
    DisposableEffect(panel) {
        onDispose { disposed.set(true) }
    }
    fun pick(uri: Uri?, tree: Boolean) {
        if (uri == null || disposed.get()) return
        // The answer belongs to the scope its picker was opened on. A scope that was replaced, or a
        // session that went away meanwhile, is named and nothing of the item is read for it: a picker's
        // own pause changes no scope, so an answer that comes back to the same one is delivered.
        if (!panel.usable()) {
            action.message = rexFailure("TargetChanged"); return
        }
        if (reading || action.running) return
        archive = null
        reading = true
        replace = false
        action.message = null
        scope.launch {
            try {
                val picked = withContext(Dispatchers.IO) {
                    val (name, root) = resolver.uploadRoot(uri, tree)
                    archiveUpload(name, root) { ensureActive() }
                }
                // A read can outlast the scope it was chosen in: that scope gets the failure, not the item.
                if (panel.usable()) archive = picked else action.message = rexFailure("TargetChanged")
            } catch (e: CancellationException) {
                // The panel going away, not a failure to name.
                throw e
            } catch (_: IOException) {
                action.message = "Velo couldn't read that item. Check its name and size."
            } catch (_: SecurityException) {
                action.message = "Velo can't access that item. Choose it again."
            } catch (_: RuntimeException) {
                // The item's provider stopped while it was asked for the item.
                action.message = "Velo couldn't read that item: its document provider stopped. Choose it again."
            } finally {
                reading = false
            }
        }
    }

    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pick(it, false) }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { pick(it, true) }
    val item = archive
    val valid = folder.startsWith('/') && remotePath(folder)
    VeloDialog(
        "Send to Remote", back, if (action.running) "Stop" else if (replace) "Replace" else "Send", {
            if (action.running) action.stop("Stopped. Check the remote before trying again.")
            else if (item != null && valid && (safe || replace)) {
                action.start("send", item.bytes, args = {
                    put("path", folder); put("name", item.name); put("entries", item.entries); put(
                    "size",
                    item.size
                ); put("replace", replace)
                }) { answer ->
                    if (answer != null) {
                        // The path as typed can be a link that points elsewhere by now: the answer names
                        // the folder the item was confirmed in.
                        action.message = "Sent ${item.name} to ${sentFolder(answer, folder)}."
                        archive = null
                        replace = false
                    }
                }
            }
        }, text = panel.target, cancelText = "Back", focusCancel = true, destructive = replace || action.running,
        confirmEnabled = action.running || (item != null && valid && !reading && (safe || replace))
    ) {
        if (!action.running) {
            // The two choices are buttons: they are the step a person takes first, and Send waits for it. Side by
            // side where both names keep one line, one under the other on a narrower dialog. Side by side, both
            // stay in view above the field while the keyboard is open on the cover display in landscape.
            BoxWithConstraints {
                val choices =
                    listOf("Choose file…" to { file.launch(arrayOf("*/*")) }, "Choose folder…" to { tree.launch(null) })
                // Both names are measured in the font the phone shows, as a button's words are drawn. Side by side
                // takes each button's side padding twice and the gap. A width in dp alone read the Fold8 in landscape
                // as too narrow for side by side.
                val style = VeloTheme.type.body.copy(fontWeight = FontWeight.Medium)
                val measurer = rememberTextMeasurer()
                val widest =
                    remember(measurer, style) { choices.maxOf { measurer.measure(it.first, style).size.width } }
                val needed =
                    with(LocalDensity.current) { widest.toDp() } * 2 + VeloTheme.space.s20 * 4 + VeloTheme.sizes.gap
                if (maxWidth >= needed) Row(horizontalArrangement = Arrangement.spacedBy(VeloTheme.sizes.gap)) {
                    for ((label, open) in choices) VeloButton(label, open, Modifier.weight(1f), enabled = !reading)
                } else Column(verticalArrangement = Arrangement.spacedBy(VeloTheme.sizes.gap)) {
                    for ((label, open) in choices) VeloButton(label, open, Modifier.fillMaxWidth(), enabled = !reading)
                }
            }
            if (reading) BlockNote("Reading…")
            if (item != null) BlockNote("${item.name} · ${item.entries} items · ${item.size} bytes")
            // Send waits for an item and a folder. The line names what is missing, both when both are, above the
            // field: with the keyboard open, that is the part of the dialog that stays in view.
            if (!reading) when {
                item == null && folder.isEmpty() -> BlockNote("Choose a file or folder, then enter the remote folder.")
                item == null -> BlockNote("Choose a file or folder to send.")
                folder.isEmpty() -> BlockNote("Enter the remote folder to send to.")
            }
            // The field shows no example path: on the phone it read as a value already typed, beside a disabled Send.
            VeloTextField(
                folder,
                { folder = it; replace = false; action.message = null },
                label = "Remote folder",
                error = if (folder.isNotEmpty() && !valid) "Enter an absolute folder path." else null
            )
            if (item != null && valid) {
                BlockNote("Destination: ${folder.trimEnd('/')}/${item.name}")
                if (!safe) BlockNote("This server can't guarantee a new name. Only continue if it may replace existing files.")
                MenuItem(
                    if (replace) "Don't replace files" else "Allow replacement…",
                    { replace = !replace },
                    destructive = !replace,
                    note = if (replace) "Matching files will be replaced." else "Existing files are protected."
                )
            }
            BlockNote(limits)
        } else BlockNote("Sending ${item?.name} to $folder…")
        action.message?.let { BlockNote(it) }
    }
}

/** One remote path, as a receive names it: from the root or home, no pattern, no `.` or `..` step
 * the server would resolve somewhere else, and a usable name at its end. */
internal fun receivePath(path: String) = remotePath(path) && path !in setOf("/", "~", "~/") &&
        path.none { it in "*?[\\" } && path.split('/').none { it == "." || it == ".." } &&
        usableAttachmentName(path.substringAfterLast('/'))

/** What one pass of a save hands the provider at a time. */
private const val saveChunk = 32 * 1024

/**
 * Writes the archive [file] into the document at [uri], truncating what the document held, in
 * one pass. [interrupted] is asked between chunks: an interruption, and any provider failure,
 * takes the half-written document back when its provider allows it, then rethrows for the panel
 * to name — a partial save is a failed save, and the archive is kept for another try. A document
 * that was never opened keeps whatever it had.
 */
internal fun saveArchive(resolver: ContentResolver, uri: Uri, file: File, interrupted: () -> Unit) {
    var opened = false
    try {
        val output = resolver.openOutputStream(uri, "wt") ?: throw IOException()
        opened = true
        output.use {
            file.inputStream().use { input ->
                val chunk = ByteArray(saveChunk)
                while (true) {
                    interrupted()
                    val read = input.read(chunk)
                    if (read < 0) break
                    output.write(chunk, 0, read)
                }
            }
        }
    } catch (e: Exception) {
        if (opened) runCatching { DocumentsContract.deleteDocument(resolver, uri) }
        throw e
    }
}

/** Save the archive as data, never extract a server-supplied entry on Android. The
 * provider sees no bytes until the stream ended normally and the user chose Save. */
@Composable
internal fun ReceivePanel(panel: RexPanel, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val action = rememberRexAction(panel)
    var path by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<File?>(null) }
    var saving by remember { mutableStateOf(false) }
    val disposed = remember { java.util.concurrent.atomic.AtomicBoolean() }
    DisposableEffect(panel) {
        onDispose {
            // A receive still in flight, or an archive still waiting to be saved, leaves nothing behind.
            disposed.set(true)
            pending?.delete()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-tar")) { uri ->
        val file = pending
        if (uri?.scheme == ContentResolver.SCHEME_CONTENT && file != null && !disposed.get() && !panel.usable()) {
            // The answer belongs to the scope its picker was opened on: another one, or a session that
            // went away meanwhile, is told so and saves nothing; the archive stays until the panel does.
            action.message = rexFailure("TargetChanged")
        } else if (uri?.scheme == ContentResolver.SCHEME_CONTENT && file != null && !disposed.get()) {
            saving = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { saveArchive(context.contentResolver, uri, file) { ensureActive() } }
                    action.message = "Saved the archive."
                    pending = null
                    file.delete()
                } catch (e: Exception) {
                    // Cancellation is the panel going away, not a failure to name.
                    if (e is CancellationException) throw e
                    action.message = when (e) {
                        is SecurityException -> "Velo can't write to this destination."
                        else -> "Save failed. The destination may be incomplete."
                    }
                } finally {
                    saving = false
                }
            }
        }
    }
    val valid = receivePath(path)
    val label = when {
        action.running -> "Stop"
        saving -> "Saving…"
        pending != null -> "Save as…"
        else -> "Receive"
    }
    VeloDialog(
        "Save to This Device", back, label, {
            if (action.running) action.stop() else if (!panel.usable()) {
                // A scope that was replaced, or a session that went away, starts no receive and opens no
                // picker: it is named, as its picker's answer is.
                action.message = rexFailure("TargetChanged")
            } else if (pending != null) {
                val name = path.substringAfterLast('/').takeIf { it.length <= 100 } ?: "download"
                picker.launch("$name.tar")
            } else if (valid) {
                try {
                    val file = File.createTempFile("rex-", ".tar", context.cacheDir)
                    val descriptor = try {
                        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_WRITE_ONLY)
                    } catch (e: IOException) {
                        file.delete(); throw e
                    }
                    // The archive is pending from the start: an answer that never comes, or a screen
                    // that goes away first, still has the dispose above take it back.
                    pending = file
                    action.start("receive", fd = descriptor.fd, args = { put("path", path) }) { result ->
                        runCatching { descriptor.close() }
                        if (result == null || disposed.get()) {
                            pending = null; file.delete()
                        } else {
                            action.message = "Received ${file.length()} bytes. Choose where to save."
                        }
                    }
                } catch (_: IOException) {
                    action.message = "Velo couldn't create a temporary archive."
                }
            }
        }, text = panel.target, confirmEnabled = !saving && valid, cancelText = "Back", cancelEnabled = !saving,
        closesOnBack = !saving, closesOnTapOutside = !saving, focusCancel = true
    ) {
        if (pending == null && !action.running) {
            // Receive waits for one remote path. The line names what is missing, above the field, as Send to Remote does.
            if (path.isEmpty()) BlockNote("Enter the remote file or folder to receive.")
            VeloTextField(
                path, { path = it; action.message = null }, label = "Remote file or folder",
                error = if (path.isNotEmpty() && !valid) "Enter one path starting with / or ~/. No patterns." else null
            )
        } else BlockNote(path)
        BlockNote("Rex sends a .tar archive, even for a single file. Velo won't unpack it. $limits")
        action.message?.let { BlockNote(it) }
    }
}
