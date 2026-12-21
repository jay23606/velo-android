package io.github.yhzion.velo.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRouting
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.ui.theme.ButtonKind
import io.github.yhzion.velo.ui.theme.VeloButton
import io.github.yhzion.velo.ui.theme.StateChip
import io.github.yhzion.velo.ui.theme.Status
import io.github.yhzion.velo.ui.theme.VeloDialog
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The first control API revision whose servers can offer Rex audio blocks (`audio_revision` in the native core). */
internal const val AUDIO_API_REVISION = 40L

private const val permission = Manifest.permission.RECORD_AUDIO
internal fun Context.canRecord() = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/**
 * The Rex audio streams of one connection: one microphone and one speaker. A speaker someone starts
 * from the Rex Audio page keeps playing after they leave the page, look at another session or open
 * another dialog, until they stop it, the link ends or Velo leaves the screen. The microphone stops
 * with its page. The workspace holds this beside its connection, so that no dialog owns a stream.
 */
internal class RexAudioRuns(private val conn: HostConnection, context: Context) {
    val microphone = RexAudioRun(conn, context, capture = true)
    val speaker = RexAudioRun(conn, context, capture = false)

    /** What serves the remote's Rex Microphone and Rex Speaker without the person opening Rex Blocks (#1276). */
    val auto = RexAudioAuto(this)

    /** Ends both streams when Velo leaves its screen, its workspace or its link. */
    fun stopAll() {
        microphone.stopInternal()
        speaker.stopInternal()
    }

    /** Ends both streams on the person's word: each says "Stopped." unless the remote names another reason. */
    fun stopAllByUser() {
        auto.stoppedByUser(capture = true)
        auto.stoppedByUser(capture = false)
        microphone.stopInternal()
        speaker.stopInternal()
    }

    internal fun stopMicrophoneByUser() {
        auto.stoppedByUser(capture = true)
        microphone.stopInternal()
    }

    internal fun stopSpeakerByUser() {
        auto.stoppedByUser(capture = false)
        speaker.stopInternal()
    }

    /** Lets an automatically opened microphone send: the person's answer to its question, or their "Send microphone" on the page. */
    internal fun allowAutoMicrophone(force: Boolean = false) = auto.allowMicrophone(force)

    /** The audio page started a stream by hand: that choice replaces what the automatic service remembers. */
    internal fun manualStarted(capture: Boolean) = auto.manualStarted(capture)
}

/** Velo leaving the screen ends the Rex audio streams. A dialog over the page does not: that is how the microphone's permission is asked. */
internal fun rexAudioLifetime(stop: () -> Unit) =
    LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) stop() }

/** The command palette's rows for streams that work outside their page, and none while none does. */
internal fun rexAudioCommands(runs: RexAudioRuns, enabled: Boolean): List<PaletteCommand> = listOfNotNull(
    runs.microphone.takeIf { it.running && (!it.automatic || it.sending || it.autoForce) }?.let {
        PaletteCommand("Stop Rex Microphone", enabled) { runs.stopMicrophoneByUser() }
    },
    runs.speaker.takeIf { it.running && (!it.automatic || it.sending || it.status.active) }?.let {
        PaletteCommand("Stop Rex Speaker", enabled) { runs.stopSpeakerByUser() }
    },
)

/**
 * Serves the remote's Rex Microphone and Rex Speaker without the person opening Rex Blocks (#1276).
 *
 * The remote's devices exist only while a stream of this phone is open, so this keeps one stream of
 * each flavor for the shown session. The phone's audio stays off until the remote says a program
 * uses a device: the speaker then plays at once, and the microphone asks once for this remote
 * before it sends what the phone hears. A stream that ends is opened again after a pause.
 */
internal class RexAudioAuto(
    private val runs: RexAudioRuns,
    private val now: () -> Long = SystemClock::uptimeMillis,
) {
    /** The microphone question this service put on screen, while it waits for the person. */
    var asked: LinkQuestion? = null
        private set

    private var micAllowed = false
    private var micDenied = false
    private var micStopped = false
    private var speakerStopped = false
    private var pendingRecord = false
    private var micUnsupported = false
    private var speakerUnsupported = false
    private var micRetryAt = 0L
    private var speakerRetryAt = 0L
    private var speakerBusy = 0
    private var micBusy = 0
    private var speakerError = 0
    private var micError = 0
    private var lastMicFailure: String? = null
    private var lastSpeakerFailure: String? = null
    private var lastMicDevice: String? = null
    private var session: String? = null
    private var notify: ((String) -> Unit)? = null

    private companion object {
        const val RaceRetry = 250L
        const val BusyRetry = 3_000L
        const val ErrorRetry = 5_000L
    }

    /** The person stopped a stream by hand: the service leaves that flavor alone for this session. */
    fun stoppedByUser(capture: Boolean) {
        if (capture) {
            micStopped = true
            pendingRecord = false
        } else speakerStopped = true
    }

    /** A stream started from the audio page is the person's own: its choice replaces what was remembered. */
    fun manualStarted(capture: Boolean) {
        if (capture) {
            micDenied = false
            micStopped = false
            pendingRecord = false
        } else speakerStopped = false
    }

    /** The person let this remote use the phone's microphone. With [force], it sends now rather than when a program records. */
    fun allowMicrophone(force: Boolean = false) {
        micAllowed = true
        micDenied = false
        micStopped = false
        pendingRecord = false
        runs.microphone.autoAllowed = true
        if (force) runs.microphone.autoForce = true
    }

    /** Android's answer to the microphone permission the question led to. */
    fun onRecordPermission(granted: Boolean) {
        if (!pendingRecord) return
        pendingRecord = false
        if (granted) {
            allowMicrophone()
            return
        }
        micDenied = true
        micStopped = true
        val said = "Microphone access denied. Nothing was sent."
        runs.microphone.stopInternal(said)
        runs.microphone.message = said
        notify?.invoke(said)
    }

    /**
     * One step, taken on the main thread while the workspace is composed: [makePanel] is the shown
     * session's scope, [shown] says its workspace is the one drawn and [active] that Velo is resumed, and [canAsk] that no dialog covers
     * it. [question] is the link question on screen and [ask] shows or clears it.
     */
    fun sync(
        makePanel: () -> RexPanel?, session: String?, shown: Boolean, active: Boolean, canAsk: Boolean,
        question: LinkQuestion?, ask: (LinkQuestion?) -> Unit, remote: String,
        canRecord: Boolean, requestRecord: () -> Unit, notice: (String) -> Unit,
    ) {
        notify = notice
        select(session)
        // The person answered, or another question took the screen: nothing waits here any more.
        if (asked != null && question !== asked) asked = null
        if (session == null || !shown) {
            runs.microphone.stopIfAuto()
            runs.speaker.stopIfAuto()
            withdraw(question, ask)
            return
        }
        if (!active) {
            withdraw(question, ask)
            return
        }
        val panel = makePanel()
        if (panel == null || !panel.usable()) {
            withdraw(question, ask)
            return
        }
        val time = now()

        val speaker = runs.speaker
        if (speaker.running && speaker.automatic && speaker.autoSession != session) speaker.stopInternal()
        if (speaker.running && speaker.status.ready) {
            speakerBusy = 0
            speakerError = 0
        }
        lastSpeakerFailure = watch(speaker, lastSpeakerFailure) { code ->
            when (code) {
                "Unsupported", "NoHelper" -> speakerUnsupported = true
                "NotOwner" -> speakerStopped = true
                "TargetChanged", "NotConnected" -> speakerRetryAt = time + RaceRetry
                "Busy" -> {
                    speakerBusy++
                    if (speakerBusy >= 3) speakerStopped = true else speakerRetryAt = time + BusyRetry
                }
                else -> {
                    speakerError++
                    speakerRetryAt = time + minOf(ErrorRetry shl minOf(speakerError - 1, 4), 60_000L)
                }
            }
        }
        if (!speaker.running && !speakerStopped && !speakerUnsupported && time >= speakerRetryAt) {
            lastSpeakerFailure = null
            speaker.startAuto(panel, allowed = false)
        }

        val mic = runs.microphone
        if (mic.running && mic.automatic && mic.autoSession != session) mic.stopInternal()
        if (mic.running && mic.status.ready) {
            micBusy = 0
            micError = 0
        }
        lastMicFailure = watch(mic, lastMicFailure) { code ->
            when (code) {
                "Unsupported", "NoHelper" -> micUnsupported = true
                "NotOwner" -> micStopped = true
                "TargetChanged", "NotConnected" -> micRetryAt = time + RaceRetry
                "Busy" -> {
                    micBusy++
                    if (micBusy >= 3) micStopped = true else micRetryAt = time + BusyRetry
                }
                else -> {
                    micError++
                    micRetryAt = time + minOf(ErrorRetry shl minOf(micError - 1, 4), 60_000L)
                }
            }
        }
        if (mic.running && mic.automatic) {
            mic.autoAllowed = micAllowed
            val failed = mic.deviceFailure
            if (failed != null) {
                // Capture stopped on the phone, such as when its permission was revoked: nothing is sent, and the
                // stream that made the remote's device is ended so a program there does not record silence.
                if (failed != lastMicDevice) {
                    lastMicDevice = failed
                    micStopped = true
                    mic.stopInternal(failed)
                    notice(failed)
                }
            } else if (mic.status.ready && mic.status.active) {
                if (micAllowed) {
                    if (asked != null) withdraw(question, ask)
                } else if (!micDenied && !micStopped && !pendingRecord && asked == null && canAsk && question == null) {
                    lateinit var q: LinkQuestion
                    q = LinkQuestion(
                        "Send microphone?",
                        "A program on $remote is recording from Rex Microphone.\n\n" +
                                "Send this phone's microphone to $remote while it records? You can stop it in Rex Blocks.",
                        confirm = "Send microphone",
                        dismissed = {
                            if (asked === q) asked = null
                            pendingRecord = false
                            micDenied = true
                            mic.stopInternal()
                        },
                        open = {
                            if (asked === q) asked = null
                            if (canRecord) allowMicrophone()
                            else {
                                pendingRecord = true
                                requestRecord()
                            }
                        },
                    )
                    asked = q
                    ask(q)
                }
            } else {
                lastMicDevice = null
                withdraw(question, ask)
            }
        } else {
            lastMicDevice = null
            withdraw(question, ask)
        }
        if (!mic.running && !micStopped && !micDenied && !micUnsupported && time >= micRetryAt) {
            lastMicFailure = null
            mic.startAuto(panel, allowed = micAllowed)
        }
    }

    /** What a stream that ended says, once per code; the caller sets its next try from it. */
    private fun watch(run: RexAudioRun, last: String?, onNew: (String) -> Unit): String? {
        if (run.running) return null
        val code = run.failureCode ?: return null
        if (code != last) onNew(code)
        return code
    }

    private fun select(next: String?) {
        if (next == session) return
        session = next
        speakerStopped = false
        micStopped = false
        micRetryAt = 0
        speakerRetryAt = 0
        speakerBusy = 0
        micBusy = 0
        speakerError = 0
        micError = 0
        lastMicFailure = null
        lastSpeakerFailure = null
        lastMicDevice = null
        pendingRecord = false
        runs.microphone.stopIfAuto()
        runs.speaker.stopIfAuto()
    }

    private fun withdraw(question: LinkQuestion?, ask: (LinkQuestion?) -> Unit) {
        val q = asked ?: return
        asked = null
        if (question === q) ask(null)
    }
}

/**
 * One audio stream of [RexAudioRuns]: its token, what the remote last said of it, and the phone's
 * audio device while the remote says it is ready. It follows its run to the end, wherever the person
 * goes meanwhile, so its lifetime is not the page's that started it.
 */
internal class RexAudioRun internal constructor(
    private val conn: HostConnection, private val context: Context, val capture: Boolean,
) {
    var token by mutableStateOf(0L)
        private set
    val running get() = token != 0L
    var status by mutableStateOf(RexStatus())
        internal set
    var message by mutableStateOf<String?>(null)
        internal set

    /** The automatic service opened this stream, rather than a tap on the audio page. */
    var automatic by mutableStateOf(false)
        private set

    /** The session an automatic stream serves, to follow the one shown. */
    var autoSession by mutableStateOf<String?>(null)
        private set

    /** Whether the automatic microphone may send, and whether the page asked it to send before a program records. */
    var autoAllowed = false
    var autoForce by mutableStateOf(false)

    /** The phone's audio device is open: the microphone sends or the speaker plays. */
    var sending by mutableStateOf(false)
        private set

    /** The device stopped while the stream stays open, such as another app's sound; it waits for the program to stop. */
    var deviceFailure by mutableStateOf<String?>(null)
        private set

    /** The code the last run ended with, for the automatic service to decide whether to try again. */
    var failureCode by mutableStateOf<String?>(null)
        private set

    private var stopping = false
    private var deviceGeneration = 0

    /** Another app's sound has the audio focus: the stream goes on, and nothing is played until it returns. */
    var held by mutableStateOf(false)
        private set
    private val main = Handler(Looper.getMainLooper())
    private var device: RexAudioDevice? = null
    private val tick = Runnable { follow() }

    /** Starts the stream on the session [panel] was opened on; only a live scope of that session's dialog may start one. */
    fun start(panel: RexPanel) = start(panel, automatic = false, allowed = false)

    internal fun startAuto(panel: RexPanel, allowed: Boolean) = start(panel, automatic = true, allowed = allowed)

    private fun start(panel: RexPanel, automatic: Boolean, allowed: Boolean) {
        if (running) return
        message = null
        status = RexStatus()
        stopping = false
        held = false
        deviceFailure = null
        failureCode = null
        autoForce = false
        sending = false
        this.automatic = automatic
        autoSession = if (automatic) panel.session else null
        autoAllowed = automatic && capture && allowed
        val kind = if (capture) "microphone" else "speaker"
        token = panel.start(buildJsonObject { put("action", kind) }.toString(), null, -1, ::ended)
        if (token == 0L) {
            status = RexStatus()
            failureCode = if (panel.usable()) "BadAnswer" else "TargetChanged"
            message = if (panel.usable()) rexFailure(null) else rexFailure("TargetChanged")
        } else main.postDelayed(tick, 60)
    }

    internal fun stopInternal(reason: String = "Stopped.", failed: Boolean = false) {
        if (!running || stopping) return
        stopping = true
        status = RexStatus()
        message = reason
        failureCode = if (failed) "Device" else null
        conn.stopRexBlock(token)
        closeDevice()
    }

    /** Ends this stream when the automatic service opened it, and nothing else. */
    internal fun stopIfAuto() {
        if (running && automatic) stopInternal()
    }

    private fun follow() {
        val id = token
        if (id == 0L || stopping) return
        conn.rexStatus(id)?.let { text ->
            val next = runCatching { blockJson.decodeFromString<RexStatus>(text) }.getOrNull()
            if (next == null) {
                stopInternal(rexFailure("BadAnswer"), failed = true); return
            }
            status = next
        }
        // A failure of the phone's device belongs to one use of the remote's device: the next one tries again.
        if (automatic && !status.active) deviceFailure = null
        val want = when {
            !status.ready -> false
            !automatic -> true
            capture -> autoAllowed && (autoForce || status.active)
            else -> status.active
        }
        if (want && device == null && deviceFailure == null && token == id) {
            val generation = ++deviceGeneration
            var opened: RexAudioDevice? = null
            opened = RexAudioDevice(
                context,
                capture,
                { bytes -> conn.rexPcm(id, bytes, capture) },
                { reason -> if (token == id && deviceGeneration == generation) deviceStopped(reason) },
                held = { now -> if (token == id && deviceGeneration == generation) held = now },
            )
            device = opened
            sending = true
            opened?.start()
        } else if (!want && device != null) {
            // What arrived for a program that stopped is not kept for the next one.
            closeDevice(drain = automatic && !capture)
        }
        if (token == id) main.postDelayed(tick, if (status.ready) 200 else 60)
    }

    private fun deviceStopped(reason: String) {
        if (automatic) {
            closeDevice()
            deviceFailure = reason
        } else stopInternal(reason, failed = true)
    }

    private fun closeDevice(drain: Boolean = false) {
        deviceGeneration++
        device?.close()
        device = null
        sending = false
        held = false
        if (drain && token != 0L) {
            val bytes = ByteArray(3840)
            for (i in 0 until 6) if (conn.rexPcm(token, bytes, false) <= 0) break
        }
    }

    private fun ended(answer: String?) {
        token = 0L
        status = RexStatus()
        held = false
        closeDevice()
        deviceFailure = null
        main.removeCallbacks(tick)
        val reply = answer?.let { runCatching { blockJson.decodeFromString<RexResult>(it) }.getOrNull() }
        when {
            // Our own stop stays as said, unless the remote's reason is worth more than the phone's word.
            stopping && reply != null && reply.code in remoteReasons -> {
                message = rexFailure(reply.code)
                failureCode = reply.code
            }

            !stopping && (reply == null || reply.code != null || reply.status !in listOf("ok", "saved")) -> {
                failureCode = reply?.code ?: "BadAnswer"
                message = rexFailure(reply?.code)
            }
        }
    }
}

@Composable
internal fun AudioPanel(panel: RexPanel, options: RexCatalog, audio: RexAudioRuns, back: () -> Unit) {
    val mic = audio.microphone
    val speaker = audio.speaker
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    var sendAfterPermission by remember { mutableStateOf(false) }
    val replaced = scopeReplaced(panel)
    // Permission only enables the button. Returning from a system dialog never starts capture.
    val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        asking = false
        // The scope can go while Android's question is up: an answer about one that did starts nothing.
        panel.foundGone()
        if (sendAfterPermission) {
            sendAfterPermission = false
            if (granted) audio.allowAutoMicrophone(force = true)
            else {
                audio.stopMicrophoneByUser()
                mic.message = "Microphone access denied. Nothing was sent."
            }
        } else {
            mic.message =
                if (granted) "Permission granted. Tap Start microphone to send audio." else "Microphone access denied. Nothing was sent."
        }
    }

    // A microphone the page started by hand, or one it sent from standby, stops with the page. One the automatic
    // service opened waits there for the remote: leaving the page does not end it. The speaker belongs to the
    // connection and goes on after the page and the dialog are left.
    DisposableEffect(mic) {
        onDispose {
            if (mic.running && (!mic.automatic || mic.autoForce)) audio.stopMicrophoneByUser()
        }
    }
    VeloDialog(
        "Rex Audio", back, "Stop all", { audio.stopAllByUser() }, cancelText = "Back", text = panel.target,
        confirmEnabled = mic.running || speaker.running, focusCancel = true
    ) {
        if (replaced) BlockNote(rexFailure("TargetChanged"))
        // The warning is about what a person sends from this page. One whose scope was replaced sends
        // nothing, and a server that offers no microphone takes none: there the note says only when
        // audio plays.
        if (!replaced) BlockNote(
            when {
                mic.running && mic.automatic && !mic.autoForce ->
                    "The speaker keeps playing after you leave this page; the microphone waits for the remote. Stop them here or from the command palette. Anyone recording from Rex Microphone on the remote can hear what you send."

                options.microphone ->
                    "The speaker keeps playing after you leave this page; the microphone stops. Stop the speaker here or from the command palette. Anyone recording from Rex Microphone on the remote can hear what you send."

                else -> "The speaker keeps playing after you leave this page. Stop it here or from the command palette."
            }
        )
        if (options.microphone) AudioControl(
            mic, true, replaced, !asking,
            start = {
                if (!context.canRecord()) {
                    asking = true
                    grant.launch(permission)
                } else {
                    mic.start(panel)
                    if (mic.running) audio.manualStarted(capture = true)
                }
            },
            send = {
                if (!context.canRecord()) {
                    asking = true
                    sendAfterPermission = true
                    grant.launch(permission)
                } else audio.allowAutoMicrophone(force = true)
            },
            stop = { audio.stopMicrophoneByUser() },
        )
        if (options.speaker) AudioControl(
            speaker, false, replaced, true,
            start = {
                audio.manualStarted(capture = false)
                speaker.start(panel)
            },
            send = {},
            stop = { audio.stopSpeakerByUser() },
        )
        if ((mic.running && mic.automatic) || (speaker.running && speaker.automatic)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            StateChip("Connected automatically", Status.Active)
        }
    }
}

@Composable
private fun AudioControl(
    action: RexAudioRun, capture: Boolean, replaced: Boolean, canStart: Boolean,
    start: () -> Unit, send: () -> Unit, stop: () -> Unit,
) {
    val name = if (capture) "microphone" else "speaker"
    val state = action.status
    // An automatic microphone waits for the remote without sending. The page can send by hand, or stop it.
    val awaiting = capture && action.running && action.automatic && state.ready && !action.sending && !action.autoForce
    // A stream whose scope was replaced has nothing more to say: the dialog's first note says it.
    val note = action.deviceFailure?.takeIf { !replaced } ?: action.message?.takeIf { !replaced } ?: when {
        !action.running -> if (capture) "Phone microphone → Rex Microphone" else "Rex Speaker → phone audio output"
        !state.ready -> "Connecting to Rex $name…"
        action.held -> "Paused while another app plays sound"
        awaiting -> if (state.active) "A remote program is listening" else "Waiting for a remote program"
        capture -> if (state.active) "Sending · A remote program is listening" else "Sending · Waiting for a remote program"
        else -> if (state.active) "Playing remote audio" else "Listening · Waiting for remote audio"
    }
    BlockNote(note)
    VeloButton(
        when {
            awaiting -> "Send microphone"
            action.running -> "Stop $name"
            else -> "Start $name"
        },
        {
            when {
                awaiting -> send()
                action.running -> stop()
                else -> start()
            }
        },
        Modifier.fillMaxWidth(),
        // Stop stays on for a stream the watch has not cut yet; Start needs the scope.
        enabled = action.running || (canStart && !replaced),
        kind = if (action.running && !awaiting) ButtonKind.Destructive else ButtonKind.Secondary
    )
}

/** Every stop-or-continue decision for one audio stream: capture consent, the startup route
 * baseline versus a later migration or loss, audio focus, and the one-way closed latch that
 * keeps a stopped or denied stream from delivering PCM or resuming on its own. No
 * android.media object is touched here, so the production rules run deterministically in
 * tests; RexAudioDevice only supplies events and I/O. */
internal class RexAudioRules(private val stopped: (String) -> Unit, private val holding: (Boolean) -> Unit = {}) {
    private val heldFlag = AtomicBoolean()
    private val closed = AtomicBoolean()
    private val opened = AtomicBoolean()
    private val route = AtomicInteger(noRoute)

    private companion object {
        const val noRoute = Int.MIN_VALUE
        const val routeChanged = "The audio output or input changed. Start again to use the new device."
    }

    /** True while the stream may open a device, move PCM or act on a callback. */
    val running get() = !closed.get()

    /** Owner stop (Stop button, leaving the dialog, disposal): silent and final. */
    fun close() {
        closed.set(true)
    }

    /** Device or transport failure: latches the stream closed and notifies the owner once. */
    fun fail(message: String) {
        if (closed.compareAndSet(false, true)) stopped(message)
    }

    /** The device is running now and this is its route, read right after startRecording()
     * or play() and before the first PCM byte. Only the first selection counts: a routing
     * callback that already delivered the initial selection wins, so a late baseline can
     * never overwrite it and hide a real route migration. A device that already differs from
     * that selection ends the stream at once, before a byte moves on one no one chose. */
    fun started(device: Int?) {
        opened.set(true)
        if (device == null || route.compareAndSet(noRoute, device) || route.get() == device) return
        fail(routeChanged)
    }

    /** Routing callback ruling: the first route after startup is the initial selection;
     * any later different or vanished route stops the stream. Inert once closed. */
    fun rerouted(device: Int?): Boolean {
        if (!running) return false
        val next = device ?: noRoute
        if (route.compareAndSet(noRoute, next) || next == route.get()) return false
        fail(routeChanged)
        return true
    }

    /** Capture consent, checked before the device opens and again before every packet:
     * refusal before start, revocation afterwards. Consent granted later never reopens a
     * stopped stream; only an explicit tap starts a new one. */
    fun consent(granted: Boolean): Boolean {
        if (granted) return running
        fail(if (opened.get()) "Microphone access was revoked." else "Allow microphone access first.")
        return false
    }

    /** True while another app's sound has the audio focus: the stream goes on, and what arrives is not played. */
    val held get() = heldFlag.get()

    /** Audio focus ruling, answering whether the stream was ended. A permanent loss ends playback for good,
     * and a later gain never revives it. A transient one, or one that would have this duck, holds playback
     * until the focus comes back: the stream goes on and what arrives meanwhile is dropped, so a short sound
     * from another app does not end a stream the person started. */
    fun focus(change: Int): Boolean {
        if (!running) return false
        return when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                fail("Another app needs audio. Playback stopped.")
                true
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> hold(true)
            AudioManager.AUDIOFOCUS_GAIN -> hold(false)
            else -> false
        }
    }

    private fun hold(now: Boolean): Boolean {
        if (heldFlag.getAndSet(now) != now) holding(now)
        return false
    }
}

/** Starts the thread a device runs on. A test supplies one that cannot. */
internal fun interface RexAudioSpawn {
    fun start(work: () -> Unit)
}

private val audioThread = RexAudioSpawn { work -> Thread(work, "rex-audio").start() }

/** One foreground device per stream. Nonblocking I/O bounds the time to release on Stop,
 * including when no remote program is playing and the audio route is disappearing. */
internal class RexAudioDevice(
    private val context: Context, private val capture: Boolean, private val pcm: (ByteArray) -> Int,
    private val stopped: (String) -> Unit, private val held: (Boolean) -> Unit = {},
    private val spawn: RexAudioSpawn = audioThread,
) {
    private val main = Handler(Looper.getMainLooper())
    private val rules = RexAudioRules({ message -> main.post { stopped(message) } }, { now -> main.post { held(now) } })
    private val routing = AudioRouting.OnRoutingChangedListener { changed ->
        // The latch is checked before the device is read: after Stop the device may be released.
        if (rules.running) rules.rerouted(changed.routedDevice?.id)
    }

    fun start() {
        try {
            spawn.start {
                try {
                    if (capture) record() else play()
                } catch (_: SecurityException) {
                    rules.fail("Microphone access was revoked.")
                } catch (_: RuntimeException) {
                    rules.fail("Velo couldn't use this audio device.")
                }
            }
        } catch (_: OutOfMemoryError) {
            // No thread to be had. The stream is closed and its owner told, as for any device failure.
            rules.fail("Velo couldn't start audio. Try again.")
        }
    }

    fun close() {
        rules.close()
    }

    private fun record() {
        if (!rules.running || !rules.consent(context.canRecord())) return
        val channel = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val min = AudioRecord.getMinBufferSize(16000, channel, encoding)
        check(min > 0)
        val input = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, channel, encoding, maxOf(min, 3200))
        val packet = ByteArray(640)
        try {
            if (!rules.running) return
            input.addOnRoutingChangedListener(routing, main)
            input.startRecording()
            check(input.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            rules.started(input.routedDevice?.id)
            var offset = 0
            while (rules.running) {
                if (!rules.consent(context.canRecord())) return
                val n = input.read(packet, offset, packet.size - offset, AudioRecord.READ_NON_BLOCKING)
                check(n >= 0)
                if (n == 0) {
                    Thread.sleep(5); continue
                }
                offset += n
                if (offset == packet.size) {
                    if (!rules.running || !rules.consent(context.canRecord()) || pcm(packet) != packet.size) return rules.fail(
                        "Microphone stream ended."
                    )
                    offset = 0
                }
            }
        } finally {
            packet.fill(0)
            input.removeOnRoutingChangedListener(routing)
            input.release()
        }
    }

    private fun play() {
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes)
            .setWillPauseWhenDucked(true).setOnAudioFocusChangeListener({ change -> rules.focus(change) }, main).build()
        val audio = context.getSystemService(AudioManager::class.java) ?: return rules.fail("Audio isn't available.")
        if (!rules.running) return
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return rules.fail("Another app is using audio.")
        try {
            val channel = AudioFormat.CHANNEL_OUT_STEREO
            val encoding = AudioFormat.ENCODING_PCM_16BIT
            val min = AudioTrack.getMinBufferSize(48000, channel, encoding)
            check(min > 0)
            val output = AudioTrack.Builder().setAudioAttributes(attributes).setTransferMode(AudioTrack.MODE_STREAM)
                .setAudioFormat(
                    AudioFormat.Builder().setSampleRate(48000).setChannelMask(channel).setEncoding(encoding).build()
                )
                .setBufferSizeInBytes(maxOf(min, 11520)).build()
            val packet = ByteArray(3840)
            try {
                if (!rules.running) return
                output.addOnRoutingChangedListener(routing, main)
                output.play()
                rules.started(output.routedDevice?.id)
                while (rules.running) {
                    val count = pcm(packet)
                    if (count < 0) return rules.fail("Speaker stream ended.")
                    if (count == 0) {
                        Thread.sleep(5); continue
                    }
                    // Another app's sound has the focus: what arrives meanwhile is dropped, so playback returns to live.
                    if (rules.held) continue
                    var offset = 0
                    while (offset < count && rules.running) {
                        val n = output.write(packet, offset, count - offset, AudioTrack.WRITE_NON_BLOCKING)
                        check(n >= 0)
                        if (n == 0) Thread.sleep(5) else offset += n
                    }
                }
            } finally {
                packet.fill(0)
                output.removeOnRoutingChangedListener(routing)
                output.release()
            }
        } finally {
            audio.abandonAudioFocusRequest(focus)
        }
    }
}
