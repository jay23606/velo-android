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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import io.github.yhzion.velo.ui.theme.VeloDialog
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val permission = Manifest.permission.RECORD_AUDIO
private fun Context.canRecord() = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/**
 * The Rex audio streams of one connection: one microphone and one speaker. A speaker someone starts
 * from the Rex Audio page keeps playing after they leave the page, look at another session or open
 * another dialog, until they stop it, the link ends or Velo leaves the screen. The microphone stops
 * with its page. The workspace holds this beside its connection, so that no dialog owns a stream.
 */
internal class RexAudioRuns(private val conn: HostConnection, context: Context) {
    val microphone = RexAudioRun(conn, context, capture = true)
    val speaker = RexAudioRun(conn, context, capture = false)

    /** Ends both streams on the person's word: each says "Stopped." unless the remote names another reason. */
    fun stopAll() {
        microphone.stop()
        speaker.stop()
    }
}

/** Velo leaving the screen ends the Rex audio streams. A dialog over the page does not: that is how the microphone's permission is asked. */
internal fun rexAudioLifetime(stop: () -> Unit) =
    LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) stop() }

/** The command palette's row for a speaker that plays outside its page, and none while none does. */
internal fun rexAudioCommands(runs: RexAudioRuns, enabled: Boolean): List<PaletteCommand> =
    listOfNotNull(runs.speaker.takeIf { it.running }?.let { PaletteCommand("Stop Rex Speaker", enabled) { it.stop() } })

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
        private set
    var message by mutableStateOf<String?>(null)
        internal set
    private var stopping = false

    /** Another app's sound has the audio focus: the stream goes on, and nothing is played until it returns. */
    var held by mutableStateOf(false)
        private set
    private val main = Handler(Looper.getMainLooper())
    private var device: RexAudioDevice? = null
    private val tick = Runnable { follow() }

    /** Starts the stream on the session [panel] was opened on; only a live scope of that session's dialog may start one. */
    fun start(panel: RexPanel) {
        if (running) return
        message = null
        status = RexStatus()
        stopping = false
        held = false
        val kind = if (capture) "microphone" else "speaker"
        token = panel.start(buildJsonObject { put("action", kind) }.toString(), null, -1, ::ended)
        if (token == 0L) {
            status = RexStatus()
            message = if (panel.usable()) rexFailure(null) else rexFailure("TargetChanged")
        } else main.postDelayed(tick, 60)
    }

    fun stop(reason: String = "Stopped.") {
        if (!running || stopping) return
        stopping = true
        status = RexStatus()
        message = reason
        conn.stopRexBlock(token)
        device?.close()
        device = null
    }

    private fun follow() {
        val id = token
        if (id == 0L || stopping) return
        conn.rexStatus(id)?.let { text ->
            val next = runCatching { blockJson.decodeFromString<RexStatus>(text) }.getOrNull()
            if (next == null) {
                stop(rexFailure("BadAnswer")); return
            }
            status = next
        }
        if (status.ready && device == null && token == id) {
            val next = RexAudioDevice(
                context,
                capture,
                { bytes -> conn.rexPcm(id, bytes, capture) },
                { reason -> if (token == id) stop(reason) },
                held = { now -> if (token == id) held = now },
            )
            device = next
            next.start()
        }
        if (token == id) main.postDelayed(tick, if (status.ready) 200 else 60)
    }

    private fun ended(answer: String?) {
        token = 0L
        status = RexStatus()
        held = false
        device?.close()
        device = null
        main.removeCallbacks(tick)
        val reply = answer?.let { runCatching { blockJson.decodeFromString<RexResult>(it) }.getOrNull() }
        when {
            // Our own stop stays as said, unless the remote's reason is worth more than the phone's word.
            stopping && reply != null && reply.code in remoteReasons -> message = rexFailure(reply.code)
            !stopping && (reply == null || reply.code != null || reply.status !in listOf("ok", "saved")) -> message =
                rexFailure(reply?.code)
        }
    }
}

@Composable
internal fun AudioPanel(panel: RexPanel, options: RexCatalog, audio: RexAudioRuns, back: () -> Unit) {
    val mic = audio.microphone
    val speaker = audio.speaker
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    val replaced = scopeReplaced(panel)
    // Permission only enables the button. Returning from a system dialog never starts capture.
    val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        asking = false
        // The scope can go while Android's question is up: an answer about one that did starts nothing.
        panel.foundGone()
        mic.message =
            if (granted) "Permission granted. Tap Start microphone to send audio." else "Microphone access denied. Nothing was sent."
    }

    // The microphone sends this phone's sound only while this page is open. The speaker belongs to the
    // connection and goes on after the page and the dialog are left.
    DisposableEffect(mic) { onDispose { mic.stop() } }
    VeloDialog(
        "Rex Audio", back, "Stop all", { audio.stopAll() }, cancelText = "Back", text = panel.target,
        confirmEnabled = mic.running || speaker.running, focusCancel = true
    ) {
        if (replaced) BlockNote(rexFailure("TargetChanged"))
        // The warning is about what a person sends from this page. One whose scope was replaced sends
        // nothing, and a server that offers no microphone takes none: there the note says only when
        // audio plays.
        if (!replaced) BlockNote(
            if (options.microphone) "The speaker keeps playing after you leave this page; the microphone stops. Stop the speaker here or from the command palette. Anyone recording from Rex Microphone on the remote can hear what you send."
            else "The speaker keeps playing after you leave this page. Stop it here or from the command palette."
        )
        if (options.microphone) AudioControl(mic, true, replaced, !asking) {
            if (!context.canRecord()) {
                asking = true
                grant.launch(permission)
            } else mic.start(panel)
        }
        if (options.speaker) AudioControl(speaker, false, replaced, true) { speaker.start(panel) }
    }
}

@Composable
private fun AudioControl(
    action: RexAudioRun, capture: Boolean, replaced: Boolean, canStart: Boolean, start: () -> Unit,
) {
    val name = if (capture) "microphone" else "speaker"
    val state = action.status
    // A stream whose scope was replaced has nothing more to say: the dialog's first note says it.
    val note = action.message?.takeIf { !replaced } ?: when {
        !action.running -> if (capture) "Phone microphone → Rex Microphone" else "Rex Speaker → phone audio output"
        !state.ready -> "Connecting to Rex $name…"
        action.held -> "Paused while another app plays sound"
        capture -> if (state.active) "Sending · A remote program is listening" else "Sending · Waiting for a remote program"
        else -> if (state.active) "Playing remote audio" else "Listening · Waiting for remote audio"
    }
    BlockNote(note)
    VeloButton(
        if (action.running) "Stop $name" else "Start $name",
        { if (action.running) action.stop() else start() },
        Modifier.fillMaxWidth(),
        // Stop stays on for a stream the watch has not cut yet; Start needs the scope.
        enabled = action.running || (canStart && !replaced),
        kind = if (action.running) ButtonKind.Destructive else ButtonKind.Secondary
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
