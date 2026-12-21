package io.github.yhzion.velo.ui

import android.app.Application
import android.content.Context
import android.os.Looper
import java.time.Duration
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.fakeConnection
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * What serves the remote's Rex Microphone and Rex Speaker without Rex Blocks (#1276): the shown session's streams
 * are opened by the workspace, the microphone asks once while a program records and the workspace can show a
 * question, the person's answer, refusal, permission or stop is kept for that remote, the speaker opens on the
 * first sound, and a stream that ended is opened again by its rule. The phone's devices are stand-ins that record
 * what was asked of them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class RexAudioAutoTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var conn: HostConnection
    private lateinit var runs: RexAudioRuns
    private lateinit var panel: RexPanel
    private lateinit var phone: FakePhone
    private val asked = mutableListOf<LinkQuestion>()
    private var question: LinkQuestion? = null
    private var recordRequests = 0
    private val notices = mutableListOf<String>()

    /** One audio device the phone was asked for, and whether it records or plays. */
    private class Opened(val output: FakeOutput, val capture: Boolean)

    /** A phone whose audio devices only record: nothing is recorded or played, and a test reads what was asked. */
    private class FakePhone : RexAudioOutputFactory {
        val opened = mutableListOf<Opened>()
        val speakers get() = opened.filter { !it.capture }.map { it.output }
        val microphones get() = opened.filter { it.capture }.map { it.output }

        override fun open(context: Context, capture: Boolean, pcm: (ByteArray) -> Int, stopped: (String) -> Unit, held: (Boolean) -> Unit): RexAudioOutput {
            val output = FakeOutput(pcm, stopped)
            opened += Opened(output, capture)
            return output
        }
    }

    private class FakeOutput(private val pcm: (ByteArray) -> Int, private val stopped: (String) -> Unit) : RexAudioOutput {
        var started = 0
        var closed = 0

        /** The device's thread asks for sound or for the room: a test plays that thread. */
        fun pull(bytes: ByteArray) = pcm(bytes)

        /** The device stopped by itself, as one does when another app holds the audio. */
        fun fail(reason: String) = stopped(reason)

        override fun start() {
            started++
        }

        override fun close() {
            closed++
        }
    }

    @Before
    fun start() {
        conn = fakeConnection(
            context,
            UiState(
                status = "connected",
                sessions = listOf(SessionInfo("s", "Project")),
                session = "s",
                controlApiRevision = 57
            ),
        )
        shadowOf(Looper.getMainLooper()).idle()
        // A stream of each flavor stays open until it is stopped, as a Rex audio block does.
        ShadowVeloCore.rexHold = { _, request ->
            request.contains("\"action\":\"speaker\"") || request.contains("\"action\":\"microphone\"")
        }
        phone = FakePhone()
        runs = RexAudioRuns(conn, context, phone)
        panel = RexPanel(conn, "s", "Laptop") { true }
    }

    @After
    fun stop() {
        runs.stopAll()
        conn.destroy()
        ShadowVeloCore.resetRex()
    }

    private fun sync(
        shown: Boolean = true, active: Boolean = true, canAsk: Boolean = true, canRecord: Boolean = true,
        session: String = "s",
    ) {
        runs.auto.sync(
            makePanel = { if (session == "s") panel else RexPanel(conn, session, "Laptop") { true } },
            session = session, shown = shown, active = active, canAsk = canAsk,
            question = question, ask = { question = it; it?.let(asked::add) }, remote = "Laptop",
            canRecord = canRecord, requestRecord = { recordRequests++ }, notice = { notices += it },
        )
    }

    /** Waits, as the UI's next frames would, until [done] holds. A worker's end reaches the main thread from its own thread. */
    private fun await(done: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!done() && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun awaitStopped(run: RexAudioRun) = await { !run.running }

    /** How many streams of the speaker were opened on the remote, as the worker entered each. */
    private fun speakerStarts() = ShadowVeloCore.rexRuns.count { it.third.contains("\"action\":\"speaker\"") }

    /** The workspace's clock moves [millis] forward, running what falls due as it goes. */
    private fun pass(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    /** As the workspace's dialog does: the question leaves the screen, then its answer runs. */
    private fun confirm(q: LinkQuestion) {
        question = null
        q.open()
    }

    private fun dismiss(q: LinkQuestion) {
        question = null
        q.dismissed()
    }

    @Test
    fun theWorkspaceOpensASpeakerAndAMicrophoneForTheShownSession() {
        sync()
        assertTrue(runs.speaker.running && runs.speaker.automatic)
        assertTrue(runs.microphone.running && runs.microphone.automatic)
        assertEquals("s", runs.speaker.autoSession)
        assertEquals("s", runs.microphone.autoSession)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun theMicrophoneQuestionWaitsForAListeningProgramAndForTheWorkspace() {
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        // A dialog covers the workspace: the question waits, and the stream stays ready.
        sync(canAsk = false)
        assertTrue(asked.isEmpty())
        sync(canAsk = true)
        val q = asked.single()
        assertEquals("Send microphone?", q.title)
        assertEquals("Send microphone", q.confirm)
        assertTrue(q.text.contains("Laptop"))
        // Asked once while it waits, not on every look at the stream.
        sync(canAsk = true)
        assertEquals(1, asked.size)
    }

    @Test
    fun theQuestionWaitsUntilTheWorkspaceIsOnScreen() {
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync(active = false)
        assertTrue(asked.isEmpty())
        sync()
        assertEquals(1, asked.size)
    }

    @Test
    fun theQuestionLeavesWhenTheProgramStopsRecording() {
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        assertEquals(1, asked.size)
        runs.microphone.status = RexStatus(ready = true, active = false)
        sync()
        assertNull(question)
        assertNull(runs.auto.asked)
        // It starts again with no answer given: the question comes back.
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        assertEquals(2, asked.size)
        assertNotNull(question)
    }

    @Test
    fun oneAnswerLetsTheMicrophoneSendWithoutAskingAgain() {
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        confirm(asked.single())
        assertTrue(runs.microphone.autoAllowed)
        assertNull(runs.auto.asked)
        // What the answer lets the phone do: the microphone opens once the stream is looked at.
        pass(150)
        assertEquals(listOf(1), phone.microphones.map { it.started })
        assertTrue(runs.microphone.sending)
        // The program stops and starts again: the choice stands.
        runs.microphone.status = RexStatus(ready = true, active = false)
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        assertEquals(1, asked.size)
        assertEquals(0, recordRequests)
    }

    @Test
    fun noMicrophoneAudioMovesBeforeThePersonAnswers() {
        ShadowVeloCore.rexStatus = { token ->
            if (token == runs.microphone.token) """{"ready":true,"active":true}""" else """{"ready":true}"""
        }
        fun noCaptureMoved() = ShadowVeloCore.rexPcm.none { it.split(' ')[1] == "true" }
        sync()
        pass(300)
        assertFalse(runs.microphone.sending)
        assertTrue(noCaptureMoved())
        sync()
        assertEquals(1, asked.size)
        // The question is on screen while the program is listening: no capture may start yet.
        pass(300)
        assertFalse(runs.microphone.sending)
        assertTrue(noCaptureMoved())
        assertTrue(phone.microphones.isEmpty())
    }

    @Test
    fun decliningTheMicrophoneEndsItsStreamAndAsksNoMore() {
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        dismiss(asked.single())
        assertNull(runs.auto.asked)
        awaitStopped(runs.microphone)
        sync()
        assertFalse(runs.microphone.running)
        assertEquals(1, asked.size)
    }

    @Test
    fun theMicrophonePermissionIsAskedAfterTheQuestionAndADenialIsReported() {
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync(canRecord = false)
        confirm(asked.single())
        assertEquals(1, recordRequests)
        runs.auto.onRecordPermission(false)
        assertEquals(listOf("Microphone access denied. Nothing was sent."), notices)
        awaitStopped(runs.microphone)
        sync()
        assertFalse(runs.microphone.running)
        assertEquals(1, asked.size)
    }

    @Test
    fun stoppingASpeakerByHandKeepsItStoppedForTheSession() {
        sync()
        assertTrue(runs.speaker.running)
        runs.stopSpeakerByUser()
        shadowOf(Looper.getMainLooper()).idle()
        awaitStopped(runs.speaker)
        assertFalse(runs.speaker.running)
        sync()
        assertFalse(runs.speaker.running)
    }

    @Test
    fun aHiddenWorkspaceStopsAutomaticStreamsAndWithdrawsTheQuestion() {
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        assertEquals(1, asked.size)
        sync(shown = false)
        assertNull(question)
        assertNull(runs.auto.asked)
        awaitStopped(runs.speaker)
        awaitStopped(runs.microphone)
        assertFalse(runs.speaker.running)
        assertFalse(runs.microphone.running)
    }

    @Test
    fun anotherClientsBlockIsNotTakenBack() {
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"NotOwner"}""" else null
        }
        sync()
        awaitStopped(runs.speaker)
        assertFalse(runs.speaker.running)
        val before = ShadowVeloCore.rexRuns.count { it.third.contains("\"action\":\"speaker\"") }
        sync()
        assertEquals(before, ShadowVeloCore.rexRuns.count { it.third.contains("\"action\":\"speaker\"") })
    }

    @Test
    fun anUnsupportedServerIsNotRetried() {
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"Unsupported"}""" else null
        }
        sync()
        awaitStopped(runs.speaker)
        val before = ShadowVeloCore.rexRuns.count { it.third.contains("\"action\":\"speaker\"") }
        sync()
        assertEquals(before, ShadowVeloCore.rexRuns.count { it.third.contains("\"action\":\"speaker\"") })
    }

    @Test
    fun aManualMicrophoneStartDoesNotAllowAutomaticSending() {
        runs.manualStarted(capture = true)
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        assertEquals(1, asked.size)
    }

    @Test
    fun theSpeakerOpensOnTheFirstSoundBeforeTheRemoteSaysAProgramPlays() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        // One packet of sound arrives while the remote still says that no program plays.
        var packets = 1
        ShadowVeloCore.rexPcmAnswer = { capture, data -> if (!capture && packets-- > 0) { data.fill(7); 3840 } else 0 }
        sync()
        pass(150)

        val speaker = phone.speakers.single()
        assertEquals(1, speaker.started)
        assertTrue(runs.speaker.sending)
        assertFalse(runs.speaker.status.active)
        // What arrived before the speaker opened is the first thing it plays.
        val bytes = ByteArray(3840)
        assertEquals(3840, speaker.pull(bytes))
        assertTrue(bytes.all { it == 7.toByte() })
        assertEquals(0, speaker.pull(bytes))
        // The microphone is not asked for, and nothing is captured.
        assertTrue(phone.microphones.isEmpty())
        assertTrue(asked.isEmpty())
    }

    @Test(timeout = 20_000)
    fun silenceFromTheRemoteDoesNotOpenTheSpeaker() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        // A sink that runs while nothing plays keeps sending silence.
        var sounding = false
        ShadowVeloCore.rexPcmAnswer = { capture, data -> if (capture) 0 else { data.fill(if (sounding) 5 else 0); 3840 } }
        sync()
        pass(1_000)
        assertTrue(phone.speakers.isEmpty())
        assertFalse(runs.speaker.sending)

        // The first packet of sound opens it, and that packet is the first it plays.
        sounding = true
        pass(150)
        val speaker = phone.speakers.single()
        assertEquals(1, speaker.started)
        val bytes = ByteArray(3840)
        assertEquals(3840, speaker.pull(bytes))
        assertTrue(bytes.any { it == 5.toByte() })
    }

    @Test(timeout = 20_000)
    fun theSpeakerStaysOpenWhileSoundKeepsArrivingAndClosesOnceTheRemoteIsQuiet() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        var arriving = true
        // Sound while [arriving]; silence that keeps flowing otherwise.
        ShadowVeloCore.rexPcmAnswer = { capture, data ->
            when {
                capture -> 0
                arriving -> { data.fill(3); 3840 }
                else -> { data.fill(0); 3840 }
            }
        }
        sync()
        pass(150)
        val speaker = phone.speakers.single()

        // The speaker's thread plays what was kept before it opened, then reads the sound that keeps arriving,
        // while the remote still says that no program plays.
        val bytes = ByteArray(3840)
        arriving = false
        repeat(100) { assertEquals(3840, speaker.pull(bytes)) }
        arriving = true
        repeat(6) {
            assertEquals(3840, speaker.pull(bytes))
            pass(100)
        }
        assertEquals(0, speaker.closed)
        assertTrue(runs.speaker.sending)

        // The sound stops and silence keeps flowing: the speaker waits a moment for the remote, then closes.
        arriving = false
        repeat(8) {
            assertEquals(3840, speaker.pull(bytes))
            assertTrue(bytes.all { it == 0.toByte() })
            pass(100)
        }
        assertEquals(1, speaker.closed)
        assertFalse(runs.speaker.sending)
        assertTrue(runs.speaker.running)

        // The next sound opens it again.
        arriving = true
        pass(150)
        assertEquals(2, phone.speakers.size)
        assertEquals(1, phone.speakers.last().started)
    }

    @Test(timeout = 20_000)
    fun aFailedSpeakerIsNotTriedAgainAtOnceWhileSoundKeepsArriving() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        ShadowVeloCore.rexPcmAnswer = { capture, data -> if (capture) 0 else { data.fill(3); 3840 } }
        sync()
        pass(150)
        val speaker = phone.speakers.single()

        // Another app holds the audio: the stream stays, and the sound that keeps arriving does not reopen it at once.
        speaker.fail("Another app is using audio.")
        assertEquals(1, speaker.closed)
        assertEquals("Another app is using audio.", runs.speaker.deviceFailure)
        assertTrue(runs.speaker.running)
        pass(500)
        assertEquals(1, phone.speakers.size)

        // A second later it is tried again, and the sound that arrives then opens it.
        pass(600)
        assertEquals(2, phone.speakers.size)
        assertEquals(1, phone.speakers.last().started)
        assertNull(runs.speaker.deviceFailure)
    }

    @Test
    fun theAnswerIsKeptWithTheSavedRemoteAndTakenBackByAStopByHand() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        ShadowVeloCore.rexStatus = { token ->
            val microphone = ShadowVeloCore.rexRuns.any { it.first == token && it.third.contains("microphone") }
            if (microphone) """{"ready":true,"active":true}""" else """{"ready":true}"""
        }
        sync()
        pass(150)
        sync()
        assertEquals(1, asked.size)
        confirm(asked.single())
        assertTrue(conn.rexAudioMicAllowed())
        pass(150)
        assertEquals(listOf(1), phone.microphones.map { it.started })

        // The workspace is left and opened again: the microphone serves without a question.
        runs.stopAll()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)
        phone.opened.clear()
        runs = RexAudioRuns(conn, context, phone)
        sync()
        assertEquals(1, asked.size)
        pass(150)
        assertEquals(listOf(1), phone.microphones.map { it.started })

        // The person stops the microphone by hand: the answer goes with it, from this service and from what is kept.
        runs.stopMicrophoneByUser()
        awaitStopped(runs.microphone)
        assertFalse(conn.rexAudioMicAllowed())

        // Another session and back: a program records, and the question comes again.
        sync(session = "t")
        sync()
        repeat(5) {
            pass(150)
            sync()
        }
        assertEquals(2, asked.size)
    }

    @Test
    fun leavingTheAudioPageEndsTheSendingAndKeepsTheAnswer() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        confirm(asked.single())
        runs.allowAutoMicrophone(force = true)

        // The page is left while the microphone sends at its word: the sending ends, and the answer stands.
        runs.pageLeft()
        awaitStopped(runs.microphone)
        assertFalse(runs.microphone.running)
        assertTrue(conn.rexAudioMicAllowed())
        assertEquals(1, asked.size)

        // Another session and back: the microphone is served again, and nothing is asked.
        sync(session = "t")
        sync()
        repeat(5) {
            pass(150)
            sync()
        }
        assertTrue(runs.microphone.running && runs.microphone.automatic && runs.microphone.autoSession == "s")
        assertTrue(runs.microphone.autoAllowed)
        assertEquals(1, asked.size)
    }

    @Test
    fun aStreamEndedByABusyDeviceIsOpenedAgainThreeTimesAndThenLeftAlone() {
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"Busy"}""" else null
        }

        sync()
        awaitStopped(runs.speaker)
        sync()
        assertEquals(1, speakerStarts())
        repeat(2) { tries ->
            // Its pause has not passed: this look opens nothing.
            sync()
            assertEquals(1 + tries, speakerStarts())
            pass(3_100)
            sync()
            awaitStopped(runs.speaker)
            sync()
            assertEquals(2 + tries, speakerStarts())
        }

        // The third end leaves the flavor alone, however long passes, until another session is shown and this one again.
        sync()
        pass(30_000)
        sync()
        assertEquals(3, speakerStarts())
        sync(session = "t")
        sync()
        awaitStopped(runs.speaker)
        assertEquals(4, speakerStarts())
    }

    @Test
    fun aStreamAnotherClientTookIsServedAgainOnceAnotherSessionIsShown() {
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"NotOwner"}""" else null
        }

        sync()
        awaitStopped(runs.speaker)
        sync()
        assertEquals(1, speakerStarts())
        // However long passes, the block is not taken back in this session.
        pass(30_000)
        sync()
        assertEquals(1, speakerStarts())

        // Another session is shown and this one again: the stream is opened again, and its old end counts no more.
        sync(session = "t")
        sync()
        awaitStopped(runs.speaker)
        assertEquals(2, speakerStarts())
    }

    @Test
    fun busyEndsWithinAMinuteAddUpThoughEachStreamWorkedBetweenThem() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"speaker\"") }

        repeat(3) { tries ->
            sync()
            await { speakerStarts() == tries + 1 }
            // Each stream reaches this phone, and works until another client's stream ends it.
            pass(150)
            sync()
            ShadowVeloCore.endRexHolds("""{"code":"Busy"}""")
            awaitStopped(runs.speaker)
            sync()
            assertEquals(1 + tries, speakerStarts())
            if (tries < 2) pass(3_100)
        }

        // The third end within a minute leaves the flavor alone.
        sync()
        assertEquals(3, speakerStarts())
        pass(70_000)
        sync()
        assertEquals(3, speakerStarts())
    }

    @Test
    fun busyEndsFarApartDoNotAddUp() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"speaker\"") }
        /** Opens the speaker stream, lets it reach this phone, and has the remote end it with a busy device. */
        fun endBusy() {
            sync()
            pass(150)
            sync()
            ShadowVeloCore.endRexHolds("""{"code":"Busy"}""")
            awaitStopped(runs.speaker)
            sync()
        }

        endBusy()
        pass(3_100)
        endBusy()
        assertEquals(2, speakerStarts())

        // The next stream works for longer than a minute before it is ended: a new occasion, so it counts alone.
        pass(3_100)
        sync()
        await { speakerStarts() == 3 }
        pass(70_000)
        ShadowVeloCore.endRexHolds("""{"code":"Busy"}""")
        awaitStopped(runs.speaker)
        sync()
        pass(3_100)
        sync()
        await { speakerStarts() == 4 }
        assertEquals(4, speakerStarts())
    }

    @Test
    fun aStreamThatLostItsRaceIsOpenedAgainAtOnce() {
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"TargetChanged"}""" else null
        }

        sync()
        awaitStopped(runs.speaker)
        sync()
        assertEquals(1, speakerStarts())
        // Not in the same look, and before any pause for a failure would have passed.
        sync()
        assertEquals(1, speakerStarts())
        pass(300)
        sync()
        awaitStopped(runs.speaker)
        assertEquals(2, speakerStarts())
    }

    @Test
    fun aStreamThatKeepsFailingWaitsLongerBeforeEachTryAndStartsOverOnceOneWorks() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        var held = true
        ShadowVeloCore.rexHold = { _, request -> held && request.contains("\"action\":\"speaker\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"Internal"}""" else null
        }

        /** Ends the open speaker stream as the remote does, once it has reached this phone, and lets the service read why. */
        fun endOpenStream() {
            pass(150)
            sync()
            ShadowVeloCore.endRexHolds("""{"code":"Internal"}""")
            awaitStopped(runs.speaker)
            sync()
        }

        // A stream that reached this phone ended: the next try waits five seconds, and no less.
        sync()
        endOpenStream()
        assertEquals(1, speakerStarts())
        sync()
        pass(2_000)
        sync()
        assertEquals(1, speakerStarts())
        pass(3_100)
        sync()
        await { speakerStarts() == 2 }

        // The next stream reached this phone too: its end waits five seconds again.
        endOpenStream()
        pass(2_000)
        sync()
        assertEquals(2, speakerStarts())
        pass(3_100)
        sync()
        await { speakerStarts() == 3 }

        // Two ends in a row with no stream reaching this phone between them: the second pause is twice the first.
        endOpenStream()
        held = false
        pass(5_100)
        sync()
        awaitStopped(runs.speaker)
        sync()
        assertEquals(4, speakerStarts())
        pass(5_000)
        sync()
        assertEquals(4, speakerStarts())
        pass(5_100)
        sync()
        awaitStopped(runs.speaker)
        assertEquals(5, speakerStarts())
    }
}
