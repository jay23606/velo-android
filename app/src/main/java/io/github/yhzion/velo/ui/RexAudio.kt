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
import io.github.yhzion.velo.ui.theme.ButtonKind
import io.github.yhzion.velo.ui.theme.VeloButton
import io.github.yhzion.velo.ui.theme.VeloDialog
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private const val permission = Manifest.permission.RECORD_AUDIO
private fun Context.canRecord() = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

@Composable
internal fun AudioPanel(panel: RexPanel, options: RexCatalog, back: () -> Unit) {
    val mic = rememberRexAction(panel)
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    // Read the flag at pause time: the permission dialog can preempt recomposition.
    val speaker = rememberRexAction(panel) { asking }
    val replaced = scopeReplaced(panel)
    // Permission only enables the button. Returning from a system dialog never starts capture.
    val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        asking = false
        // The scope can go while Android's question is up: an answer about one that did starts nothing.
        panel.foundGone()
        mic.message =
            if (granted) "Permission granted. Tap Start microphone to send audio." else "Microphone access denied. Nothing was sent."
    }

    fun leave() {
        mic.stop(); speaker.stop(); back()
    }
    VeloDialog(
        "Rex Audio", ::leave, "Stop all", { mic.stop(); speaker.stop() }, cancelText = "Back", text = panel.target,
        confirmEnabled = mic.running || speaker.running, focusCancel = true
    ) {
        if (replaced) BlockNote(rexFailure("TargetChanged"))
        // The warning is about what a person sends from this page. One whose scope was replaced sends
        // nothing, and a server that offers no microphone takes none: there the note says only when
        // audio plays.
        if (!replaced) BlockNote(
            if (options.microphone) "Audio runs only while this dialog is open. Anyone recording from Rex Microphone on the remote can hear what you send."
            else "Audio plays only while this dialog is open."
        )
        if (options.microphone) AudioControl(panel, mic, true, replaced, !asking) {
            if (!context.canRecord()) {
                asking = true
                grant.launch(permission)
            } else mic.start("microphone")
        }
        if (options.speaker) AudioControl(panel, speaker, false, replaced, true) { speaker.start("speaker") }
    }
}

@Composable
private fun AudioControl(
    panel: RexPanel, action: RexAction, capture: Boolean, replaced: Boolean, canStart: Boolean, start: () -> Unit,
) {
    val app = LocalContext.current.applicationContext
    val id = action.token
    val name = if (capture) "microphone" else "speaker"
    val state = action.status
    if (state.ready) DisposableEffect(action, id) {
        val device = RexAudioDevice(
            app, capture, { bytes -> panel.conn.rexPcm(id, bytes, capture) },
            { reason -> if (action.token == id) action.stop(reason) },
        )
        action.device(device::close)
        if (panel.usable()) device.start() else action.stop()
        onDispose { device.close(); action.device(null) }
    }
    // A stream whose scope was replaced has nothing more to say: the dialog's first note says it.
    val note = action.message?.takeIf { !replaced } ?: when {
        !action.running -> if (capture) "Phone microphone → Rex Microphone" else "Rex Speaker → phone audio output"
        !state.ready -> "Connecting to Rex $name…"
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
internal class RexAudioRules(private val stopped: (String) -> Unit) {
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

    /** Audio focus ruling: any loss ends playback for good, and a later gain never revives
     * a stopped stream. */
    fun focus(change: Int): Boolean {
        if (change >= 0 || !running) return false
        fail("Another app needs audio. Playback stopped.")
        return true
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
    private val stopped: (String) -> Unit,
    private val spawn: RexAudioSpawn = audioThread,
) {
    private val main = Handler(Looper.getMainLooper())
    private val rules = RexAudioRules { message -> main.post { stopped(message) } }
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
