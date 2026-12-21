package io.github.yhzion.velo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.core.remoteLabel
import io.github.yhzion.velo.core.shellBlock
import io.github.yhzion.velo.ui.theme.ButtonKind
import io.github.yhzion.velo.ui.theme.MenuItem
import io.github.yhzion.velo.ui.theme.VeloButton
import io.github.yhzion.velo.ui.theme.VeloDialog
import io.github.yhzion.velo.ui.theme.VeloTextField
import io.github.yhzion.velo.ui.theme.VeloTheme
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A picker result, permission answer or server reply must never move to another remote or session. */
internal class RexPanel(
    val conn: HostConnection,
    val session: String,
    remote: String,
    private val active: () -> Boolean
) {
    private val link = conn.linkGeneration
    private val scope = conn.rexScope(session)
    private var closed = false
    private val remoteName = remote.takeUnless { it == "Remote" || it.isBlank() } ?: remoteLabel(conn.url)

    /** Read as it is drawn, so a session the remote renamed shows here without reopening the panel. */
    val target
        get() = listOf(
            remoteName,
            conn.steady.sessions.firstOrNull { it.id == session }?.label.orEmpty().ifBlank { session })
            .joinToString(" · ")

    fun current() =
        !closed && active() && conn.connected && link == conn.linkGeneration && conn.steady.session == session

    fun usable() = current() && scope != 0L && conn.rexScope(session) == scope

    /**
     * The native scope this panel was opened on is gone although its session and link are the same: no
     * action may use it, and the person opens the panel again for a fresh one. [current] staying true is
     * what tells this apart from a panel the workspace is already closing.
     */
    fun expired() = !closed && conn.connected && link == conn.linkGeneration && conn.steady.session == session &&
            scope != conn.rexScope(session)

    /** Set once the list or a page found [expired] true, and kept: the scope of a panel never comes back. */
    val replaced = mutableStateOf(false)

    fun close() {
        closed = true
    }

    /** Called as something would act on this panel's scope: an [expired] one is kept as [replaced]. */
    fun foundGone() {
        if (expired()) replaced.value = true
    }

    fun start(request: String, archive: ByteArray?, fd: Int, done: (String?) -> Unit): Long {
        if (!usable()) {
            foundGone()
            return 0
        }
        return conn.runRexBlock(session, scope, request, archive, fd, done)
    }
}

/**
 * Whether the scope of [panel] was replaced, for the list and for each page of it. The native scope a
 * panel was opened on can go while its session and link stay. No timer watches it: it is found when
 * the person returns from a document picker, a permission dialog or the background, by a running
 * action's own watch, and by anything that would act on the scope, which latches [RexPanel.replaced].
 * Covering the app with a picker alone expires nothing: only a scope that is really gone does, and then
 * the page says so before anything else, instead of leaving what it last chose looking as if it could run.
 */
@Composable
internal fun scopeReplaced(panel: RexPanel): Boolean {
    LifecycleResumeEffect(panel) {
        if (panel.expired()) panel.replaced.value = true
        onPauseOrDispose { }
    }
    // The keys leave the page once its scope is replaced: what is typed in it can no longer run.
    val focus = LocalFocusManager.current
    LaunchedEffect(panel.replaced.value) { if (panel.replaced.value) focus.clearFocus() }
    return panel.replaced.value
}

@Serializable
internal data class RexCatalog(
    val shell: Boolean = false, val browser: Boolean = false, val send: Boolean = false, val receive: Boolean = false,
    val guide: Boolean = false, val dial: Boolean = false, val listen: Boolean = false,
    val microphone: Boolean = false, val speaker: Boolean = false,
)

@Serializable
internal data class RexStatus(
    val ready: Boolean = false, val generation: Long = -1, val step: String = "", val active: Boolean = false,
    val connections: Int = 0, val refused: Int = 0,
)

internal val blockJson = Json { ignoreUnknownKeys = true }

internal fun rexFailure(code: String?) = when (code) {
    "TargetChanged", "NotConnected" -> "The connection changed. Open Rex Blocks again."
    "Busy" -> "This service is busy. Wait a moment, or stop it on the client that holds it."
    "NotOwner" -> "Another client took control. Velo stopped."
    "NoDevice", "NoSource", "Starting" -> "The remote audio device isn't ready. Check the audio driver on the remote."
    "Unsupported", "NoHelper" -> "This server doesn't support that action."
    "BadPath", "BadFileName" -> "Check the remote path and file name."
    "FileExists" -> "That name is already in use. Nothing was replaced."
    "TooLarge", "TooManyEntries", "FileTooLarge" -> "Choose up to 256 items and 8 MiB in all."
    "ServerRefused" -> "The server refused the request. Check the path, port or permissions."
    "Canceled" -> "Stopped."
    "Incomplete" -> "The remote sent an incomplete archive. Nothing was saved. Try again."
    "Timeout", "Unconfirmed" -> "The server didn't confirm the result. Check the remote before trying again."
    else -> "Velo couldn't finish. Check the remote before trying again."
}

/** The reasons a stream's worker gives that say more than the phone's own "stream ended": each names the remote. */
internal val remoteReasons = setOf("NotOwner", "Busy", "NoDevice", "NoSource", "Starting")

@Serializable
internal data class RexResult(val status: String? = null, val code: String? = null)

/** One running action. The UI observes changes, not audio samples or tickets. */
internal class RexAction(private val panel: RexPanel) {
    var token by mutableStateOf(0L)
        private set
    val running get() = token != 0L
    var status by mutableStateOf(RexStatus())
        private set
    var message by mutableStateOf<String?>(null)
    private var stopping = false
    private var disposed = false
    private var stopDevice: (() -> Unit)? = null

    fun device(close: (() -> Unit)?) {
        stopDevice = close
    }

    fun start(
        action: String, archive: ByteArray? = null, fd: Int = -1, args: JsonObjectBuilder.() -> Unit = {},
        finished: (String?) -> Unit = {},
    ) {
        if (running || disposed) return
        message = null
        status = RexStatus()
        stopping = false
        fun ended(answer: String?) {
            stopDevice?.invoke()
            token = 0
            status = RexStatus()
            // A reply that reaches a panel whose scope went while its request ran — or whose workspace is
            // no longer current — is not a success, and its caller is told nothing happened: a picker
            // answer, a permission answer or a server reply never moves to another scope.
            val stale = !panel.usable()
            val result = if (disposed || stopping || stale) null else answer
            if (!disposed) {
                val reply = answer?.let { runCatching { blockJson.decodeFromString<RexResult>(it) }.getOrNull() }
                when {
                    // The page says so first from here on, whoever found the scope gone: a watch that
                    // stopped the run latches it there, and a run the core ended on its scope going is told here.
                    stale -> {
                        panel.foundGone()
                        message = rexFailure("TargetChanged")
                    }
                    !stopping && (reply == null || reply.code != null || (action != "catalog" && reply.status !in listOf(
                        "ok",
                        "saved"
                    ))
                    ) -> message = rexFailure(reply?.code)
                    // An audio stream that ended on this phone says so first. The worker that ended the
                    // stream names the remote's reason when it has one, and that is the reason shown:
                    // another client holding its block, or the remote's device that is not there. Any other
                    // answer leaves what was said, and a person's own Stop its own.
                    stopping && reply != null && reply.code in remoteReasons -> message = rexFailure(reply.code)
                }
            }
            // The caller also owns resources (e.g. a download descriptor) after disposal.
            finished(result.takeIf { message == null })
        }

        val request = buildJsonObject { put("action", action); args() }.toString()
        token = panel.start(request, archive, fd, ::ended)
        if (token == 0L) ended(null)
    }

    fun stop(reason: String = "Stopped.") {
        if (!running || stopping) return
        stopping = true
        status = RexStatus()
        message = reason
        panel.conn.stopRexBlock(token)
        stopDevice?.invoke()
    }

    fun dispose() {
        disposed = true
        stop()
    }

    suspend fun observe() {
        val id = token
        while (id != 0L && token == id && !stopping) {
            if (!panel.usable()) {
                panel.foundGone()
                stop(rexFailure("TargetChanged")); return
            }
            panel.conn.rexStatus(id)?.let { text ->
                val next = runCatching { blockJson.decodeFromString<RexStatus>(text) }.getOrNull()
                if (next == null) stop(rexFailure("BadAnswer")) else status = next
            }
            delay(if (status.ready) 200 else 60)
        }
    }
}

internal fun rexActionLifetime(stop: () -> Unit) =
    LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_PAUSE) stop()
    }

// The actions of a dialog page end with the page and when Velo leaves the screen. A Rex speaker is no
// page action: it lives in the connection's [RexAudioRuns] and outlasts the dialog that started it.
@Composable
internal fun rememberRexAction(panel: RexPanel): RexAction {
    val action = remember(panel) { RexAction(panel) }
    DisposableEffect(action) { onDispose(action::dispose) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, action) {
        val observer = rexActionLifetime { action.stop() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(action, action.token) { action.observe() }
    return action
}

@Composable
internal fun BlockNote(text: String) =
    Text(text, style = VeloTheme.type.value, color = VeloTheme.colors.overlay.secondary)

private enum class Page { Blocks, Browser, Send, Receive, Guide, Listen, Audio }

@Composable
internal fun RexBlocks(panel: RexPanel, audio: RexAudioRuns, onClose: () -> Unit, onForward: (String) -> Unit) = key(panel) {
    var page by remember { mutableStateOf(Page.Blocks) }
    var catalog by remember { mutableStateOf<RexCatalog?>(null) }
    val load = rememberRexAction(panel)
    DisposableEffect(panel) { onDispose(panel::close) }
    fun close() {
        panel.close(); onClose()
    }

    fun refresh() {
        catalog = null
        load.start("catalog") { answer ->
            catalog = answer?.let { runCatching { blockJson.decodeFromString<RexCatalog>(it) }.getOrNull() }
        }
    }
    LaunchedEffect(panel) { refresh() }
    val replaced = scopeReplaced(panel)
    val back = { page = Page.Blocks }
    val conn = panel.conn
    val options = catalog
    key(page) {
        when (page) {
            Page.Blocks -> VeloDialog(
                "Rex Blocks", ::close, "Refresh", ::refresh, cancelText = "Close", focusCancel = true,
                text = panel.target, confirmEnabled = !load.running && !replaced, modifier = Modifier.testTag("rex-blocks")
            ) {
                // The scope this dialog was opened on is gone although its session and link are not: no
                // item can act on it, and the person is told to open Rex Blocks again, before any word of
                // a catalog that was refused.
                if (replaced) {
                    BlockNote(rexFailure("TargetChanged"))
                } else if (options == null) {
                    BlockNote(load.message ?: "Checking this server…")
                } else {
                    val pane =
                        conn.steady.focused?.takeIf { conn.steady.shellBlock(it) && conn.steady.blocks[it]?.unavailableReason == null }
                    if (options.shell || options.browser) {
                        BlockNote("Open a tab")
                        Column {
                            if (options.shell) MenuItem("New Shell", {
                                if (panel.usable()) {
                                    conn.op("newWindow", "session" to panel.session)
                                    close()
                                } else if (panel.current()) panel.replaced.value = true
                            })
                            if (options.browser) MenuItem("File Browser…", { page = Page.Browser })
                        }
                    }
                    if (options.send || options.receive || options.guide || options.dial || options.listen || options.microphone || options.speaker) {
                        BlockNote("Session tools")
                        Column {
                            if (options.send) MenuItem(
                                "Send to Remote…",
                                { page = Page.Send },
                                note = "This phone to the remote"
                            )
                            if (options.receive) MenuItem(
                                "Save to This Device…",
                                { page = Page.Receive },
                                note = "Remote to this phone"
                            )
                            if (options.dial) MenuItem(
                                ForwardPortCommand,
                                {
                                    if (pane != null) {
                                        if (panel.usable()) {
                                            close(); onForward(pane)
                                        } else if (panel.current()) panel.replaced.value = true
                                    }
                                },
                                enabled = pane != null,
                                note = if (pane == null) "Select a shell pane first" else "This phone to the remote"
                            )
                            if (options.listen) MenuItem(
                                "Reverse Forward…",
                                { page = Page.Listen },
                                note = "Remote to this phone"
                            )
                            if (options.microphone || options.speaker) MenuItem(
                                "Rex Audio…", { page = Page.Audio },
                                note = listOfNotNull(
                                    "Microphone".takeIf { options.microphone },
                                    "Speaker".takeIf { options.speaker }).joinToString(" · ")
                            )
                            if (options.guide) MenuItem(
                                "Setup Guide…", { page = Page.Guide },
                                note = "Velo's five steps, shared with every viewer"
                            )
                        }
                    } else if (!options.shell && !options.browser) BlockNote("This server didn't list any supported blocks.")
                    // A forward belongs to this phone and this remote, whatever session opened it. The
                    // dialog names one session, so the rows say where the forwards come from.
                    val forwards = conn.steady.forwards.filter { it.callbackHost == null }
                    if (forwards.isNotEmpty()) BlockNote("Forwards to this remote, from any of its sessions")
                    forwards.forEach { forward ->
                        MenuItem(
                            "Stop forwarding port ${forward.port}",
                            {
                                if (panel.usable()) conn.closeForward(forward.block)
                                else if (panel.current()) panel.replaced.value = true
                            },
                            note = forwardDetail(forward),
                            destructive = true,
                            wrapLabel = true
                        )
                    }
                }
            }

            Page.Browser -> BrowserPanel(panel, back, ::close)
            Page.Send -> SendPanel(panel, back)
            Page.Receive -> ReceivePanel(panel, back)
            Page.Guide -> GuidePanel(panel, back)
            Page.Listen -> ReversePanel(panel, back)
            Page.Audio -> AudioPanel(panel, requireNotNull(options), audio, back)
        }
    }
}

/** Why a starting folder is refused, as its field says it in place of its label; null when it may be used (an empty one is the home folder). */
internal fun browserProblem(folder: String): String? {
    if (folder.isEmpty()) return null
    if (!(folder.startsWith('/') || folder == "~" || folder.startsWith("~/"))) return "Start with / or ~/."
    if (folder.any { it.isISOControl() }) return "Remove control characters from the folder path."
    if (folder.toByteArray().size > 4096) return "The folder path is too long."
    if (folder != "/" && folder != "~/" && folder.endsWith('/')) return "Omit the trailing slash."
    return null
}

@Composable
private fun BrowserPanel(panel: RexPanel, back: () -> Unit, close: () -> Unit) {
    var folder by remember { mutableStateOf("") }
    val action = rememberRexAction(panel)
    val valid = folder.isEmpty() || browserProblem(folder) == null
    val replaced = scopeReplaced(panel)
    VeloDialog("File Browser", back, "Open", {
        action.start("browser", args = { put("path", folder) }) { if (it != null) close() }
    }, text = panel.target, confirmEnabled = !replaced && valid && !action.running, cancelText = "Back") {
        if (replaced) BlockNote(rexFailure("TargetChanged"))
        VeloTextField(
            folder, {
                // A refusal named the folder before a change: another folder is another request, which it doesn't name.
                if (!action.running && !replaced) {
                    folder = it
                    action.message = null
                }
            }, label = "Starting folder", placeholder = "Home folder",
            // A refused folder is named by the field, in place of its label. A page whose scope was
            // replaced takes no fix: there the field keeps its name.
            error = if (replaced) null else browserProblem(folder),
            errorAsLabel = true,
            // What is typed on a replaced page could not run: the field takes none.
            enabled = !replaced,
            tagPrefix = "browser-path"
        )
        // The help says what to do. A page whose scope was replaced has nothing left to do on it.
        if (!replaced) BlockNote(
            action.message
                ?: "Browse with the arrow keys and Enter. Enter is on the on-screen keyboard. Open it with the keyboard icon at the bottom of the right rail."
        )
    }
}

internal data class GuidePage(val step: String, val title: String, val text: String)

internal val guidePages = listOf(
    GuidePage(
        "",
        "Choose a look",
        "Open Settings → Interface → Appearance to choose a color scheme. This guide doesn't change settings."
    ),
    GuidePage(
        "tabs",
        "Use your existing session",
        "Select a session in the sidebar to continue your work. New Shell opens another tab on that remote."
    ),
    GuidePage(
        "files",
        "Work with files",
        "Choose File Browser to explore the remote. Use Send or Save in Rex Blocks to copy files between devices."
    ),
    GuidePage(
        "ports",
        "Preview a server",
        "In a shell, run a local web server and choose Forward Port to open it from this phone."
    ),
    GuidePage(
        "audio",
        "Connect audio",
        "Rex Microphone and Rex Speaker are connected for the shown session while Velo is on screen. Choose Rex Audio to stop them or send the microphone by hand."
    ),
)

@Composable
private fun GuidePanel(panel: RexPanel, back: () -> Unit) {
    val action = rememberRexAction(panel)
    LaunchedEffect(action) { action.start("guide") }
    val replaced = scopeReplaced(panel)
    val state = action.status
    val index = guidePages.indexOfFirst { it.step == state.step }
    val page = guidePages.getOrNull(index)
    val last = index == guidePages.lastIndex
    fun move(to: Int) {
        // Moving a step needs the panel's scope: without it nothing is sent, and the guide says so
        // instead of quietly clearing what it last said.
        if (!panel.usable()) {
            panel.foundGone()
            action.message = rexFailure("TargetChanged")
            return
        }
        action.message = if (!panel.conn.rexStep(
                action.token,
                state.generation,
                guidePages[to].step
            )
        ) "The step changed. Try again." else null
    }
    VeloDialog(
        "Setup Guide",
        back,
        if (last) "Done" else if (page == null) "Start over" else "Next",
        { if (last) back() else move(index + 1) },
        // Done only leaves the guide; every step needs the scope it moves in. Leaving is the way back to the
        // list on every page, and the guide's block stays the server's.
        confirmEnabled = state.ready && (last || !replaced),
        cancelText = "Back",
        text = panel.target
    ) {
        if (replaced) BlockNote(rexFailure("TargetChanged"))
        if (state.ready) {
            if (page != null) {
                Text(
                    "${index + 1} of ${guidePages.size} · ${page.title}",
                    style = VeloTheme.type.body,
                    color = VeloTheme.colors.overlay.text
                )
                BlockNote(page.text)
                // The way back is a button of its own, under the page: it must not read as more text.
                if (index > 0) VeloButton(
                    "Previous step",
                    { move(index - 1) },
                    Modifier.fillMaxWidth(),
                    enabled = !replaced,
                    kind = ButtonKind.Secondary
                )
            } else BlockNote("Another client selected a step Velo doesn't recognize. Start over to show Velo's guide.")
            // A page whose scope was replaced can change no step: it does not say what changing one does.
            if (!replaced) BlockNote("Changing steps updates this guide for everyone viewing it.")
        } else if (action.running) BlockNote("Reading the current step…")
        action.message?.takeIf { !replaced }?.let { BlockNote(it) }
    }
}

@Composable
private fun ReversePanel(panel: RexPanel, back: () -> Unit) {
    val action = rememberRexAction(panel)
    val replaced = scopeReplaced(panel)
    var remote by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    val from = typedPort(remote)
    val to = typedPort(phone)
    VeloDialog(
        "Reverse Forward", back, if (action.running) "Stop" else "Start", {
            if (action.running) action.stop() else if (from != null && to != null) {
                action.start("listen", args = { put("remote", from); put("phone", to) })
            }
        }, cancelText = "Back", focusCancel = true, text = panel.target, destructive = action.running,
        confirmEnabled = action.running || (!replaced && from != null && to != null)
    ) {
        if (replaced) BlockNote(rexFailure("TargetChanged"))
        if (!action.running) {
            val keyboard = KeyboardOptions(keyboardType = KeyboardType.Number)
            // Start waits for two ports. The line names every one that is missing, above the fields.
            if (!replaced) when {
                remote.isEmpty() && phone.isEmpty() -> BlockNote("Enter the remote port and the port on this phone.")
                remote.isEmpty() -> BlockNote("Enter the remote port.")
                phone.isEmpty() -> BlockNote("Enter the port on this phone.")
            }
            // A refusal named the ports before a change: another port is another request, which it doesn't name.
            VeloTextField(
                remote,
                { remote = it; action.message = null },
                Modifier.fillMaxWidth(),
                label = "Remote port",
                keyboardOptions = keyboard,
                // A refused port is named by the field, in place of its label. A page whose scope was
                // replaced takes no fix: there the field keeps its name.
                error = if (replaced || remote.isEmpty() || from != null) null else PortRangeText,
                errorAsLabel = true,
                enabled = !replaced,
                tagPrefix = "reverse-remote"
            )
            VeloTextField(
                phone,
                { phone = it; action.message = null },
                Modifier.fillMaxWidth(),
                label = "Port on this phone",
                keyboardOptions = keyboard,
                error = if (replaced || phone.isEmpty() || to != null) null else PortRangeText,
                errorAsLabel = true,
                enabled = !replaced,
                tagPrefix = "reverse-phone"
            )
            BlockNote("Any program on the remote can reach this phone port until you stop or leave this dialog. Only forward a service you trust.")
        } else if (action.status.ready) {
            BlockNote("Forwarding · ${action.status.connections} active · ${action.status.refused} failed")
        } else if (action.message == null) BlockNote("Starting…")
        if (!replaced && from != null && to != null) BlockNote("Remote 127.0.0.1:$from → phone 127.0.0.1:$to")
        action.message?.takeIf { !replaced }?.let { BlockNote(it) }
    }
}
