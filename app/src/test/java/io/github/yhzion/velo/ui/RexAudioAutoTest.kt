package io.github.yhzion.velo.ui

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.time.Duration
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.Settings
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.fakeConnection
import io.github.yhzion.velo.fidelity.publish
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
 * are opened by the workspace, each while its switch in Settings is on (#1289). Each program that plays sound or
 * records is asked about at the moment it asks through the workspace's question: a yes lasts while it goes on, and a
 * no holds for the session. The phone's devices open only after the person's yes. A stream that ended is opened again
 * by its rule, and the service rests while Velo is off screen. The phone's devices are stand-ins that record what was
 * asked of them.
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
    private val settings = Settings(context.getSharedPreferences("rex-audio-auto", Context.MODE_PRIVATE))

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
        private val main = Handler(Looper.getMainLooper())
        var started = 0
        var closed = 0

        /** The device's thread asks for sound or for the room: a test plays that thread. A closed device is asked for nothing. */
        fun pull(bytes: ByteArray): Int {
            check(closed == 0) { "The device's thread asked for sound after the device was closed." }
            return pcm(bytes)
        }

        /** The device stopped by itself, as one does when another app holds the audio. The real device says so on the main thread. */
        fun fail(reason: String) {
            main.post { stopped(reason) }
        }

        override fun start() {
            started++
        }

        override fun close() {
            closed++
        }
    }

    @Before
    fun start() {
        conn = fakeConnection(context, showing("s"))
        shadowOf(Looper.getMainLooper()).idle()
        // A stream of each flavor stays open until it is stopped, as a Rex audio block does.
        ShadowVeloCore.rexHold = { _, request ->
            request.contains("\"action\":\"speaker\"") || request.contains("\"action\":\"microphone\"")
        }
        phone = FakePhone()
        buildWorkspace()
        panel = RexPanel(conn, "s", "Laptop") { true }
    }

    /** The workspace of the connection is built, as it is again when the person comes back from another remote: only Settings outlives it. */
    private fun buildWorkspace() {
        runs = RexAudioRuns(conn, context, phone, settings.speakerDeclined, settings.microphoneDeclined)
    }

    /** What the remote says while it shows [session]. */
    private fun showing(session: String) = UiState(
        status = "connected",
        sessions = listOf(SessionInfo("s", "Project"), SessionInfo("t", "Other")),
        session = session,
        controlApiRevision = 57,
    )

    @After
    fun stop() {
        runs.stopAll()
        // A worker that has not entered its block yet would enter it in the next test's stand-ins, and be counted there.
        awaitQuietly { ShadowVeloCore.settled() }
        conn.destroy()
        ShadowVeloCore.resetRex()
    }

    private fun sync(
        shown: Boolean = true, active: Boolean = true, canAsk: Boolean = true, canRecord: Boolean = true,
        session: String = "s", speakerOn: Boolean = true, microphoneOn: Boolean = true,
    ) {
        runs.auto.sync(
            makePanel = { if (session == "s") panel else RexPanel(conn, session, "Laptop") { true } },
            session = session, shown = shown, active = active, canAsk = canAsk,
            speakerOn = speakerOn, microphoneOn = microphoneOn,
            question = question, ask = { question = it; it?.let(asked::add) }, remote = "Laptop",
            canRecord = canRecord, requestRecord = { recordRequests++ }, notice = { notices += it },
        )
    }

    /** The person opens [session] on the remote, and the workspace looks at it. */
    private fun open(session: String) {
        conn.publish(showing(session))
        shadowOf(Looper.getMainLooper()).idle()
        sync(session = session)
    }

    /** The person opens [session], the streams of the session before it end, and the workspace looks again. */
    private fun openAndServe(session: String) {
        open(session)
        await("the streams of the session before to end") {
            listOf(runs.speaker, runs.microphone).all { !it.running || it.autoSession == session }
        }
        sync(session = session)
    }

    /**
     * Waits, as the UI's next frames would, until [done] holds. A worker's end or start reaches the main thread from
     * its own thread. A wait that runs out fails the test where it is, so nothing goes on from a step that never happened.
     */
    private fun await(what: String, done: () -> Boolean) {
        awaitQuietly(done)
        check(done()) { "Gave up waiting for $what." }
    }

    /** Waits up to fifteen seconds for [done], as the UI's next frames would, and gives up without failing. */
    private fun awaitQuietly(done: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!done() && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun awaitStopped(run: RexAudioRun) =
        await("the ${if (run.capture) "microphone" else "speaker"} stream to end") { !run.running }

    private fun awaitSpeakerStarts(count: Int) = await("speaker stream number $count to be opened on the remote") {
        speakerStarts() == count
    }

    /** How many streams of the speaker were opened on the remote, as the worker entered each. */
    private fun speakerStarts() = ShadowVeloCore.rexRuns.count { it.third.contains("\"action\":\"speaker\"") }

    /**
     * What the remote says of a stream: a program records from the microphone, and nothing plays on the speaker.
     * It reads the service's own token of the microphone, so it never depends on when a worker enters a stream.
     */
    private fun microphoneListens() {
        ShadowVeloCore.rexStatus = { token ->
            if (token == runs.microphone.token) """{"ready":true,"active":true}""" else """{"ready":true}"""
        }
    }

    /** What the remote says of a stream: a program holds the speaker open, whatever it plays, and nothing records. */
    private fun speakerIsHeldOpen() {
        ShadowVeloCore.rexStatus = { token ->
            if (token == runs.speaker.token) """{"ready":true,"active":true}""" else """{"ready":true}"""
        }
    }

    /** One program on the remote plays sound and another records, for as long as a stream is open to hear of it. */
    private fun programsPlayAndRecord() {
        ShadowVeloCore.rexStatus = { """{"ready":true,"active":true}""" }
        ShadowVeloCore.rexPcmAnswer = endless { data -> data.fill(3); 3840 }
    }

    /** The person says no to the speaker's question in [session] and to the microphone's, which is asked next, and both streams end. */
    private fun declineBoth(session: String = "s") {
        sync(session = session)
        pass(150)
        sync(session = session)
        assertEquals("Play sound?", question?.title)
        dismiss(checkNotNull(question))
        sync(session = session)
        assertEquals("Send microphone?", question?.title)
        dismiss(checkNotNull(question))
        awaitStopped(runs.speaker)
        awaitStopped(runs.microphone)
    }

    /**
     * A program holds the speaker open and sounds while [sounding] says so, and the person said yes to it. Returns the
     * phone's speaker, which has just played the sound kept before it opened.
     */
    private fun allowedSpeaker(sounding: () -> Boolean): FakeOutput {
        speakerIsHeldOpen()
        ShadowVeloCore.rexPcmAnswer = endless { data -> data.fill(if (sounding()) 5 else 0); 3840 }
        sync()
        pass(150)
        sync()
        confirm(asked.single())
        pass(150)
        val speaker = phone.speakers.single()
        repeat(SpeakerLookReads) { assertEquals(3840, speaker.pull(ByteArray(3840))) }
        return speaker
    }

    /** [millis] go by while [speaker] plays what arrives, as long as it is open, and the workspace goes on looking. */
    private fun play(speaker: FakeOutput, millis: Long) = repeat((millis / 200).toInt()) {
        if (speaker.closed == 0) assertEquals(3840, speaker.pull(ByteArray(3840)))
        pass(200)
        sync()
    }

    /**
     * Sound or silence for as long as a test says. A look that read without end would hang the main thread, so once
     * more packets were read than any whole test reads, it fails the test instead.
     */
    private fun endless(answer: (ByteArray) -> Int): (Boolean, ByteArray) -> Int {
        var reads = 0
        return { capture, data ->
            if (capture) 0
            else {
                check(++reads < 2_000) { "The speaker read $reads packets: a look on the main thread did not stop." }
                answer(data)
            }
        }
    }

    /**
     * Ends the speaker stream the remote is holding, with [answer]. It waits until the remote holds the stream and
     * the stream has reached this phone, and lets the service read why it ended.
     */
    private fun endOpenSpeaker(answer: String) {
        await("the remote to hold the speaker's stream") { ShadowVeloCore.holds(runs.speaker.token) }
        pass(150)
        sync()
        ShadowVeloCore.endRexHolds(answer)
        awaitStopped(runs.speaker)
        sync()
    }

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
    fun eachProgramThatRecordsIsAskedAgain() {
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
        assertEquals(0, recordRequests)
        // The program stops recording: the phone stops sending, and the microphone waits for the next program.
        runs.microphone.status = RexStatus(ready = true, active = false)
        sync()
        pass(150)
        assertFalse(runs.microphone.sending)
        assertEquals(listOf(1), phone.microphones.map { it.closed })
        assertTrue(runs.microphone.running)

        // It records again: the yes ended with the program it was given to, so the person is asked about the new one.
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        assertEquals(2, asked.size)
        pass(150)
        assertEquals(1, phone.microphones.size)
        confirm(asked.last())
        pass(150)
        assertEquals(listOf(1, 1), phone.microphones.map { it.started })
    }

    @Test
    fun theMicrophoneGrantEndsWhenTheProgramStopsEvenBeforeTheWorkspaceLooks() {
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        confirm(asked.single())
        pass(300)
        assertEquals(listOf(1), phone.microphones.map { it.started })
        assertTrue(runs.microphone.autoAllowed)

        // The program stops recording: the stream's own look ends the grant, with no workspace step in between.
        runs.microphone.status = RexStatus(ready = true, active = false)
        pass(400)
        assertFalse(runs.microphone.requesting)
        assertFalse(runs.microphone.autoAllowed)
        assertFalse(runs.microphone.sending)
        assertEquals(listOf(1), phone.microphones.map { it.closed })

        // It records again with no workspace step: the phone stays closed and nothing is asked yet.
        runs.microphone.status = RexStatus(ready = true, active = true)
        pass(400)
        assertTrue(runs.microphone.requesting)
        assertFalse(runs.microphone.autoAllowed)
        assertEquals(1, phone.microphones.size)

        // The workspace looks: the person is asked about the new program.
        sync()
        assertEquals(2, asked.size)
    }

    @Test
    fun aNoToTheMicrophoneEndsItsStreamAndHoldsForTheSession() {
        microphoneListens()
        sync()
        pass(150)
        sync()
        dismiss(asked.single())
        assertNull(runs.auto.asked)
        // The stream ends, so that no program there records silence. The speaker was not asked about and goes on.
        awaitStopped(runs.microphone)
        repeat(3) {
            pass(150)
            sync()
        }
        assertFalse(runs.microphone.running)
        assertEquals(1, asked.size)
        assertTrue(runs.speaker.running && runs.speaker.automatic)

        // The other session had no answer: its microphone is opened, and the program there is asked about.
        open("t")
        pass(150)
        sync(session = "t")
        assertEquals("t", runs.microphone.autoSession)
        assertEquals(2, asked.size)

        // The first session is shown again, and Velo comes back to its screen there: the no still holds.
        open("s")
        assertNull(question)
        awaitStopped(runs.microphone)
        runs.auto.resumed()
        repeat(3) {
            pass(150)
            sync()
        }
        assertFalse(runs.microphone.running)
        assertEquals(2, asked.size)
        assertTrue(phone.microphones.isEmpty())
    }

    @Test
    fun noMicrophoneAudioMovesBeforeThePersonAnswers() {
        microphoneListens()
        sync()
        pass(300)
        assertFalse(runs.microphone.sending)
        assertTrue(phone.microphones.isEmpty())
        sync()
        assertEquals(1, asked.size)
        // The question is on screen while the program is listening: no capture may start yet.
        pass(300)
        assertFalse(runs.microphone.sending)
        assertTrue(phone.microphones.isEmpty())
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

        // For this session: another one is shown, and this one again, and the speaker is served again.
        sync(session = "t")
        sync()
        awaitSpeakerStarts(2)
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
        val before = speakerStarts()
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(before, speakerStarts())
    }

    @Test
    fun anUnsupportedServerIsNotRetried() {
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"Unsupported"}""" else null
        }
        sync()
        awaitStopped(runs.speaker)
        val before = speakerStarts()
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(before, speakerStarts())
    }

    @Test
    fun aManualMicrophoneStartDoesNotAllowAutomaticSending() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        microphoneListens()
        sync()
        // The person stops the automatic microphone and starts one by hand from the page. It sends until the page is left.
        runs.stopAllByUser()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)
        runs.microphone.start(panel)
        runs.manualStarted(capture = true)
        assertTrue(runs.microphone.running && !runs.microphone.automatic)
        runs.pageLeft()
        awaitStopped(runs.microphone)

        // Another session: the automatic microphone opens, and a program recording is asked, not served.
        sync(session = "t")
        sync()
        repeat(5) {
            pass(150)
            sync()
        }
        assertEquals(1, asked.size)
        assertTrue(phone.microphones.isEmpty())
    }

    @Test
    fun soundFromTheRemoteAsksBeforeThePhonePlaysIt() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        // Sound arrives while the remote still says that no program plays.
        ShadowVeloCore.rexPcmAnswer = endless { data -> data.fill(7); 3840 }
        sync()
        pass(150)
        sync()
        // Sound that is not silence is a program's: the person is asked before the phone plays it.
        val q = asked.single()
        assertEquals("Play sound?", q.title)
        assertEquals("Play sound", q.confirm)
        assertTrue(q.text.contains("Laptop"))
        assertTrue(phone.speakers.isEmpty())
        assertFalse(runs.speaker.sending)

        // While the question is on screen nothing is played, and what arrives is let go.
        pass(300)
        assertTrue(phone.speakers.isEmpty())
        assertFalse(runs.speaker.sending)

        // The person says yes: the sound that comes next opens the speaker and is what it plays.
        confirm(q)
        pass(150)
        val speaker = phone.speakers.single()
        assertEquals(1, speaker.started)
        assertTrue(runs.speaker.sending)
        val bytes = ByteArray(3840)
        assertEquals(3840, speaker.pull(bytes))
        assertTrue(bytes.all { it == 7.toByte() })
        // The same program keeps playing: it is not asked about again.
        sync()
        assertEquals(1, asked.size)
        // The microphone is not asked for, and nothing is captured.
        assertTrue(phone.microphones.isEmpty())
    }

    @Test
    fun theSpeakersQuestionLeavesWhenTheProgramStopsPlaying() {
        var playing = true
        ShadowVeloCore.rexStatus = { token ->
            if (playing && token == runs.speaker.token) """{"ready":true,"active":true}""" else """{"ready":true}"""
        }
        ShadowVeloCore.rexPcmAnswer = endless { data -> data.fill(5); if (playing) 3840 else 0 }
        sync()
        pass(150)
        sync()
        assertEquals("Play sound?", question?.title)
        assertSame(question, runs.auto.askedSpeaker)
        val stream = runs.speaker.token

        // Nobody answers and the program stops. The stream's own look knows it first, and the question is still up.
        playing = false
        pass(800)
        assertFalse(runs.speaker.requesting)
        assertNotNull(question)

        // The workspace looks: there is nothing left to answer. That is no answer, so the stream goes on waiting.
        sync()
        assertNull(question)
        assertNull(runs.auto.askedSpeaker)
        assertEquals(1, asked.size)
        assertTrue(phone.speakers.isEmpty())
        assertTrue(runs.speaker.running && runs.speaker.automatic)
        assertEquals(stream, runs.speaker.token)

        // The next sound is asked about, and is not played before the answer.
        playing = true
        pass(150)
        sync()
        assertEquals(2, asked.size)
        assertEquals("Play sound?", question?.title)
        assertTrue(phone.speakers.isEmpty())
    }

    @Test
    fun theSpeakersQuestionWaitsUntilNoDialogCoversTheWorkspace() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        ShadowVeloCore.rexPcmAnswer = endless { data -> data.fill(5); 3840 }
        sync(canAsk = false)
        repeat(3) {
            pass(150)
            sync(canAsk = false)
            // The program does ask for the speaker: only the dialog keeps the question back.
            assertTrue(runs.speaker.requesting)
            assertTrue(asked.isEmpty())
            assertNull(runs.auto.askedSpeaker)
        }

        // The dialog is closed: the sound that goes on is asked about, and nothing was played meanwhile.
        sync(canAsk = true)
        assertEquals("Play sound?", asked.single().title)
        assertSame(question, runs.auto.askedSpeaker)
        assertTrue(phone.speakers.isEmpty())
    }

    @Test
    fun silenceFromTheRemoteDoesNotOpenTheSpeaker() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        // A sink that runs while nothing plays keeps sending silence.
        var sounding = false
        ShadowVeloCore.rexPcmAnswer = endless { data -> data.fill(if (sounding) 5 else 0); 3840 }
        sync()
        // One look reads a bounded number of packets and leaves the rest to the next look.
        pass(100)
        assertEquals(SpeakerLookReads, ShadowVeloCore.rexPcm.count { it.split(' ')[1] == "false" })
        // Two fills of the core's ring, which holds five packets: a look never reads further than the sound just played.
        assertTrue(SpeakerLookReads in 1..20)
        pass(1_000)
        assertTrue(phone.speakers.isEmpty())
        assertFalse(runs.speaker.sending)
        // Silence is no program: nobody is asked.
        sync()
        assertTrue(asked.isEmpty())

        // The first packet of sound asks the person, and a yes opens the speaker on the sound that follows.
        sounding = true
        pass(150)
        sync()
        assertEquals(1, asked.size)
        assertTrue(phone.speakers.isEmpty())
        confirm(asked.single())
        pass(150)
        val speaker = phone.speakers.single()
        assertEquals(1, speaker.started)
        val bytes = ByteArray(3840)
        assertEquals(3840, speaker.pull(bytes))
        assertTrue(bytes.any { it == 5.toByte() })
    }

    @Test
    fun theSpeakerStaysOpenWhileSoundKeepsArrivingAndClosesOnceTheRemoteIsQuiet() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        var arriving = true
        // Sound while [arriving]; silence that keeps flowing otherwise.
        ShadowVeloCore.rexPcmAnswer = endless { data ->
            data.fill(if (arriving) 3 else 0)
            3840
        }
        sync()
        pass(150)
        sync()
        confirm(asked.single())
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
            if (speaker.closed == 0) {
                assertEquals(3840, speaker.pull(bytes))
                assertTrue(bytes.all { it == 0.toByte() })
            }
            pass(100)
        }
        assertEquals(1, speaker.closed)
        assertFalse(runs.speaker.sending)
        assertTrue(runs.speaker.running)

        // The workspace looking while nothing plays ends that program's word: the next sound is asked about again.
        sync()
        arriving = true
        pass(150)
        sync()
        assertEquals(2, asked.size)
        confirm(asked.last())
        pass(150)
        assertEquals(2, phone.speakers.size)
        assertEquals(1, phone.speakers.last().started)
    }

    @Test
    fun theSpeakerGrantEndsWhenTheProgramStopsEvenBeforeTheWorkspaceLooks() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        var arriving = true
        ShadowVeloCore.rexPcmAnswer = endless { data -> data.fill(if (arriving) 3 else 0); 3840 }
        sync()
        pass(150)
        sync()
        confirm(asked.single())
        pass(200)
        val speaker = phone.speakers.single()

        // The program stops playing: with no workspace step the stream ends its grant and closes the speaker.
        arriving = false
        pass(800)
        assertEquals(1, speaker.closed)
        assertFalse(runs.speaker.autoAllowed)
        assertFalse(runs.speaker.requesting)

        // Sound comes back with no workspace step: the phone stays silent and nothing is asked yet.
        arriving = true
        pass(300)
        assertTrue(runs.speaker.requesting)
        assertFalse(runs.speaker.autoAllowed)
        assertEquals(1, phone.speakers.size)

        // The workspace looks: the person is asked about the new sound.
        sync()
        assertEquals(2, asked.size)
    }

    @Test
    fun aNoToTheSpeakerEndsItsStreamAndHoldsForTheSession() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        ShadowVeloCore.rexPcmAnswer = endless { data -> data.fill(3); 3840 }
        sync()
        pass(150)
        sync()
        dismiss(asked.single())
        assertNull(runs.auto.askedSpeaker)
        // The stream ends, so that the remote plays on its own device again. The microphone goes on waiting.
        awaitStopped(runs.speaker)
        repeat(3) {
            pass(150)
            sync()
        }
        assertFalse(runs.speaker.running)
        assertEquals(1, asked.size)
        assertTrue(runs.microphone.running && runs.microphone.automatic)

        // The other session had no answer: its speaker is opened, and the sound there is asked about.
        open("t")
        pass(150)
        sync(session = "t")
        assertEquals("t", runs.speaker.autoSession)
        assertEquals(2, asked.size)

        // The first session is shown again, and Velo comes back to its screen there: the no still holds.
        open("s")
        assertNull(question)
        awaitStopped(runs.speaker)
        runs.auto.resumed()
        repeat(3) {
            pass(150)
            sync()
        }
        assertFalse(runs.speaker.running)
        assertEquals(2, asked.size)
        assertTrue(phone.speakers.isEmpty())
    }

    @Test
    fun startingADeviceByHandEndsTheNoOfThatSession() {
        programsPlayAndRecord()
        declineBoth()

        // The person starts both from the audio page and stops them there.
        runs.speaker.start(panel)
        runs.manualStarted(capture = false)
        runs.microphone.start(panel)
        runs.manualStarted(capture = true)
        runs.stopAllByUser()
        awaitStopped(runs.speaker)
        awaitStopped(runs.microphone)

        // Their stop holds until another session was shown. After that both are served and asked about again.
        sync(session = "t")
        sync()
        assertTrue(runs.speaker.running && runs.speaker.automatic)
        assertTrue(runs.microphone.running && runs.microphone.automatic)
        pass(150)
        sync()
        assertEquals("Play sound?", question?.title)
        confirm(checkNotNull(question))
        sync()
        assertEquals("Send microphone?", question?.title)
    }

    @Test
    fun aNoHoldsInAWorkspaceThatIsBuiltAgain() {
        programsPlayAndRecord()
        declineBoth()

        // The person looks at another remote and comes back.
        buildWorkspace()
        repeat(3) {
            sync()
            pass(150)
        }
        assertFalse(runs.speaker.running)
        assertFalse(runs.microphone.running)
        assertEquals(2, asked.size)

        // The other session had no answer: both devices are served there.
        openAndServe("t")
        assertTrue(runs.speaker.running && runs.speaker.automatic)
        assertTrue(runs.microphone.running && runs.microphone.automatic)
    }

    @Test
    fun turningTheSwitchesOffAndOnForgetsEachNo() {
        settings.saveOfferSpeaker(true)
        settings.saveOfferMicrophone(true)
        programsPlayAndRecord()
        declineBoth()
        open("t")
        declineBoth("t")
        assertEquals(setOf("s", "t"), settings.speakerDeclined)
        assertEquals(setOf("s", "t"), settings.microphoneDeclined)

        // The workspace takes no step while the switch is off, as when none is on screen: Settings forgets the no of the
        // shown session and of the other one itself. The microphone's switch was not touched, so its no holds in both.
        settings.saveOfferSpeaker(false)
        settings.saveOfferSpeaker(true)
        for (session in listOf("t", "s")) {
            openAndServe(session)
            assertTrue(session, runs.speaker.running && runs.speaker.automatic)
            assertFalse(session, runs.microphone.running)
        }

        settings.saveOfferMicrophone(false)
        settings.saveOfferMicrophone(true)
        for (session in listOf("s", "t")) {
            openAndServe(session)
            assertTrue(session, runs.microphone.running && runs.microphone.automatic)
        }

        // Both are asked about again.
        pass(150)
        sync(session = "t")
        assertEquals("Play sound?", question?.title)
        confirm(checkNotNull(question))
        sync(session = "t")
        assertEquals("Send microphone?", question?.title)
    }

    @Test
    fun aProgramThatPlaysOnlySilenceIsNotAskedAboutUntilItSounds() {
        // A muted browser holds the speaker open: the remote calls it active, and what arrives is silence.
        speakerIsHeldOpen()
        var sounding = false
        ShadowVeloCore.rexPcmAnswer = endless { data -> data.fill(if (sounding) 5 else 0); 3840 }
        sync()
        repeat(5) {
            pass(150)
            sync()
        }
        assertTrue(runs.speaker.status.active)
        assertFalse(runs.speaker.requesting)
        assertTrue(asked.isEmpty())
        assertTrue(phone.speakers.isEmpty())
        // Nothing is played, so the palette has nothing to stop.
        assertEquals(emptyList<String>(), rexAudioCommands(runs, true).map { it.title })

        // Its first sound is asked about.
        sounding = true
        pass(150)
        sync()
        assertEquals("Play sound?", asked.single().title)
        assertTrue(phone.speakers.isEmpty())
        assertEquals(listOf("Stop Rex Speaker"), rexAudioCommands(runs, true).map { it.title })
    }

    @Test
    fun aSilentPauseDoesNotEndTheSpeakerGrantWhileTheProgramGoesOn() {
        speakerIsHeldOpen()
        var sounding = true
        ShadowVeloCore.rexPcmAnswer = endless { data -> data.fill(if (sounding) 5 else 0); 3840 }
        sync()
        pass(150)
        sync()
        confirm(asked.single())
        pass(150)
        val speaker = phone.speakers.single()

        // The sound kept before the speaker opened is played, then the speech pauses for a second: only silence arrives.
        val bytes = ByteArray(3840)
        sounding = false
        repeat(SpeakerLookReads) { assertEquals(3840, speaker.pull(bytes)) }
        repeat(5) {
            assertEquals(3840, speaker.pull(bytes))
            assertTrue(bytes.all { it == 0.toByte() })
            pass(200)
            sync()
        }
        assertEquals(0, speaker.closed)
        assertTrue(runs.speaker.autoAllowed && runs.speaker.sending)

        // The speech goes on and is played on the same yes.
        sounding = true
        assertEquals(3840, speaker.pull(bytes))
        assertTrue(bytes.all { it == 5.toByte() })
        sync()
        assertEquals(1, asked.size)

        // The program lets go of the speaker: the yes ends with it.
        sounding = false
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        pass(800)
        assertEquals(1, speaker.closed)
        assertFalse(runs.speaker.autoAllowed)
    }

    @Test
    fun aLongSilenceEndsTheSpeakerGrantThoughTheRemoteStillSaysAProgramPlays() {
        var sounding = true
        val speaker = allowedSpeaker { sounding }

        // Five seconds of silence are a pause: the yes holds, and the next sound is played on it.
        sounding = false
        play(speaker, 5_000)
        assertEquals(0, speaker.closed)
        assertTrue(runs.speaker.autoAllowed && runs.speaker.sending)
        sounding = true
        assertEquals(3840, speaker.pull(ByteArray(3840)))

        // The program is gone and a muted one holds the speaker open: ten seconds after the last sound the yes ends, and
        // the phone's speaker closes. The stream stays, and nobody is asked about silence.
        sounding = false
        play(speaker, 9_600)
        assertEquals(0, speaker.closed)
        assertTrue(runs.speaker.autoAllowed)
        play(speaker, 800)
        assertTrue(runs.speaker.running && runs.speaker.status.active)
        assertFalse(runs.speaker.requesting)
        assertFalse(runs.speaker.autoAllowed)
        assertFalse(runs.speaker.sending)
        assertEquals(1, speaker.closed)
        assertEquals(1, asked.size)

        // The next sound is asked about, and is played only after another yes.
        sounding = true
        pass(150)
        sync()
        assertEquals(2, asked.size)
        assertEquals("Play sound?", question?.title)
        assertEquals(1, phone.speakers.size)
        confirm(checkNotNull(question))
        pass(150)
        assertEquals(2, phone.speakers.size)
    }

    @Test
    fun soundRightAfterALongSilenceIsAskedAboutAndItsRequestEndsTheSameWay() {
        var sounding = true
        val speaker = allowedSpeaker { sounding }

        // The workspace's step ends the yes, and before the stream looks again its open speaker reads one more sound.
        sounding = false
        play(speaker, 10_000)
        assertFalse(runs.speaker.autoAllowed)
        assertEquals(0, speaker.closed)
        sounding = true
        assertEquals(3840, speaker.pull(ByteArray(3840)))
        sounding = false
        pass(200)
        sync()
        assertEquals(1, speaker.closed)
        assertEquals("Play sound?", question?.title)

        // Nobody answers and nothing more arrives, though a program still holds the speaker open: the question leaves.
        ShadowVeloCore.rexPcmAnswer = { _, _ -> 0 }
        play(speaker, 10_000)
        assertTrue(runs.speaker.status.active)
        assertNull(question)
        assertFalse(runs.speaker.requesting)
    }

    @Test
    fun withBothSwitchesOffNothingIsOpenedOrAsked() {
        programsPlayAndRecord()
        repeat(5) {
            sync(speakerOn = false, microphoneOn = false)
            assertFalse(runs.running)
            pass(150)
        }
        assertTrue(ShadowVeloCore.rexRuns.isEmpty())
        assertTrue(asked.isEmpty())
    }

    @Test
    fun eachSwitchOpensItsOwnDeviceOnly() {
        sync(microphoneOn = false)
        assertTrue(runs.speaker.running && runs.speaker.automatic)
        assertFalse(runs.microphone.running)

        // The other way around: the speaker's stream ends and stays closed, and the microphone's opens.
        sync(speakerOn = false)
        assertTrue(runs.microphone.running && runs.microphone.automatic)
        awaitStopped(runs.speaker)
        sync(speakerOn = false)
        assertFalse(runs.speaker.running)
    }

    @Test
    fun turningASwitchOffEndsItsStreamAndTakesItsQuestionBack() {
        programsPlayAndRecord()
        sync()
        pass(150)
        sync()
        assertEquals("Play sound?", question?.title)

        // The speaker's question makes room for the microphone's, which waited behind it.
        sync(speakerOn = false)
        assertNull(runs.auto.askedSpeaker)
        assertEquals("Send microphone?", question?.title)
        awaitStopped(runs.speaker)
        assertTrue(runs.microphone.running)

        sync(speakerOn = false, microphoneOn = false)
        assertNull(runs.auto.asked)
        assertNull(question)
        awaitStopped(runs.microphone)
        assertEquals(2, asked.size)
    }

    @Test
    fun turningTheMicrophonesSwitchOffAndOnForgetsAndroidsRefusal() {
        microphoneListens()
        sync(canRecord = false)
        pass(150)
        sync(canRecord = false)
        assertEquals("Send microphone?", asked.single().title)
        confirm(asked.single())
        assertEquals(1, recordRequests)
        runs.auto.onRecordPermission(false)
        assertEquals(listOf("Microphone access denied. Nothing was sent."), notices)
        awaitStopped(runs.microphone)

        // A look at another session forgets a stop by hand, but not Android's refusal: the microphone stays closed.
        sync(session = "t", canRecord = false)
        repeat(3) {
            sync(canRecord = false)
            assertFalse(runs.microphone.running)
            pass(150)
        }
        assertEquals(1, asked.size)

        // The switch is off for one step and on again: the microphone is served as if it had never been refused.
        sync(microphoneOn = false, canRecord = false)
        assertFalse(runs.microphone.running)
        sync(canRecord = false)
        assertTrue(runs.microphone.running && runs.microphone.automatic)
        pass(150)
        sync(canRecord = false)
        assertEquals(2, asked.size)
        assertEquals("Send microphone?", question?.title)
        assertTrue(phone.microphones.isEmpty())
    }

    @Test
    fun aStreamStartedByHandGoesOnWithItsSwitchOff() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        sync(speakerOn = false, microphoneOn = false)
        runs.speaker.start(panel)
        runs.manualStarted(capture = false)
        runs.microphone.start(panel)
        runs.manualStarted(capture = true)
        repeat(3) {
            pass(150)
            sync(speakerOn = false, microphoneOn = false)
        }
        assertTrue(runs.speaker.running && !runs.speaker.automatic)
        assertTrue(runs.microphone.running && !runs.microphone.automatic)
        assertEquals(listOf(0), phone.speakers.map { it.closed })
        assertEquals(listOf(0), phone.microphones.map { it.closed })

        // Another client takes both over: each end is told once, and nothing says that Velo takes a device back.
        await("the remote to hold both streams") {
            ShadowVeloCore.holds(runs.speaker.token) && ShadowVeloCore.holds(runs.microphone.token)
        }
        ShadowVeloCore.endRexHolds("""{"code":"NotOwner"}""")
        awaitStopped(runs.speaker)
        awaitStopped(runs.microphone)
        repeat(3) {
            sync(speakerOn = false, microphoneOn = false)
            pass(150)
        }
        assertEquals(
            listOf("Another device took over Rex Speaker on Laptop.", "Another device took over Rex Microphone on Laptop."),
            notices,
        )
        assertFalse(runs.running)
    }

    @Test
    fun aTakeoverReadWithTheSwitchesOffDoesNotKeepTheDevicesClosedOnceTheyAreOn() {
        sync(speakerOn = false, microphoneOn = false)
        runs.speaker.start(panel)
        runs.manualStarted(capture = false)
        runs.microphone.start(panel)
        runs.manualStarted(capture = true)
        await("the remote to hold both streams") {
            ShadowVeloCore.holds(runs.speaker.token) && ShadowVeloCore.holds(runs.microphone.token)
        }
        ShadowVeloCore.endRexHolds("""{"code":"NotOwner"}""")
        awaitStopped(runs.speaker)
        awaitStopped(runs.microphone)

        // The workspace's timer takes one step after the last stream ended, and rests: nothing is left to serve.
        sync(speakerOn = false, microphoneOn = false)
        val told = listOf("Another device took over Rex Speaker on Laptop.", "Another device took over Rex Microphone on Laptop.")
        assertEquals(told, notices)

        // The person turns both switches on: the devices are served, and the old takeover is not told of again.
        sync()
        assertTrue(runs.speaker.running && runs.speaker.automatic)
        assertTrue(runs.microphone.running && runs.microphone.automatic)
        assertEquals(told, notices)
    }

    @Test
    fun aFailedSpeakerIsNotTriedAgainAtOnceWhileSoundKeepsArriving() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        ShadowVeloCore.rexPcmAnswer = endless { data -> data.fill(3); 3840 }
        sync()
        pass(150)
        sync()
        confirm(asked.single())
        pass(150)
        val speaker = phone.speakers.single()

        // Another app holds the audio: the stream stays, and the sound that keeps arriving does not reopen it at once.
        speaker.fail("Another app is using audio.")
        shadowOf(Looper.getMainLooper()).idle()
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
    fun aSpeakerThatFailedForLongAsksAgainBeforeItPlays() {
        // A program holds the remote's speaker open all the while, so the failed device is not tried again.
        var active = true
        ShadowVeloCore.rexStatus = { """{"ready":true,"active":$active}""" }
        ShadowVeloCore.rexPcmAnswer = endless { data -> data.fill(3); 3840 }
        sync()
        pass(150)
        sync()
        confirm(asked.single())
        pass(150)
        phone.speakers.single().fail("Another app is using audio.")
        shadowOf(Looper.getMainLooper()).idle()
        pass(5_000)
        assertEquals("Another app is using audio.", runs.speaker.deviceFailure)
        assertTrue(runs.speaker.autoAllowed)

        // Ten seconds after the last sound the yes is over, though the failure still stands.
        pass(6_000)
        assertEquals("Another app is using audio.", runs.speaker.deviceFailure)
        assertFalse(runs.speaker.autoAllowed)

        // The remote's speaker is let go, and the sound that comes then is asked about before the phone plays it.
        active = false
        pass(300)
        assertNull(runs.speaker.deviceFailure)
        assertEquals(1, phone.speakers.size)
        sync()
        assertEquals(2, asked.size)
    }

    @Test
    fun aNewRunAsksAgainAndThePhonesPermissionIsNeeded() {
        microphoneListens()
        sync()
        pass(150)
        sync()
        confirm(asked.single())
        runs.stopAll()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)

        // The workspace is opened again over the same remote: a program recording is asked about again.
        phone.opened.clear()
        runs = RexAudioRuns(conn, context, phone)
        sync(canRecord = false)
        pass(150)
        sync(canRecord = false)
        assertEquals(2, asked.size)
        assertTrue(phone.microphones.isEmpty())

        // Android's permission is gone, as when it was given for one time only: the answer leads to Android's
        // request, and nothing is captured before Android says yes.
        confirm(asked.last())
        assertEquals(1, recordRequests)
        pass(150)
        assertTrue(phone.microphones.isEmpty())
        runs.auto.onRecordPermission(true)
        pass(150)
        assertEquals(listOf(1), phone.microphones.map { it.started })
    }

    @Test
    fun thePagesSendButtonSendsOnceAndIsNotKept() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        microphoneListens()
        // The Rex Audio page covers the workspace, so the question waits there. The page offers to send instead.
        sync(canAsk = false)
        pass(150)
        sync(canAsk = false)
        assertTrue(asked.isEmpty())
        runs.sendMicrophoneFromPage()
        sync(canAsk = false)
        assertTrue(runs.microphone.autoAllowed && runs.microphone.autoForce)
        pass(150)
        assertEquals(listOf(1), phone.microphones.map { it.started })

        // The page is left: the sending ends, and the next program that records is asked.
        runs.pageLeft()
        awaitStopped(runs.microphone)
        assertFalse(runs.microphone.running)
        sync(session = "t")
        sync()
        repeat(5) {
            pass(150)
            sync()
        }
        assertEquals(1, asked.size)
        assertEquals(listOf(1), phone.microphones.map { it.started })
    }

    @Test
    fun thePagesWordEndsWithTheStreamItWasGivenTo() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        microphoneListens()
        sync(canAsk = false)
        pass(150)
        sync(canAsk = false)
        runs.sendMicrophoneFromPage()
        pass(150)
        assertTrue(runs.microphone.sending)

        // The link reconnects and the remote ends the stream. The service opens it again; the page's word went with
        // the old one, so the new stream waits like one the page never spoke for.
        await("the remote to hold the microphone's stream") { ShadowVeloCore.holds(runs.microphone.token) }
        ShadowVeloCore.endRexHolds("""{"code":"NotConnected"}""")
        awaitStopped(runs.microphone)
        sync(canAsk = false)
        pass(300)
        sync(canAsk = false)
        assertTrue(runs.microphone.running && runs.microphone.automatic)
        assertFalse(runs.microphone.autoForce)
        runs.pageLeft()
        repeat(3) {
            pass(150)
            sync(canAsk = false)
        }
        assertEquals(listOf(1), phone.microphones.map { it.started })

        // A program records: the person is asked.
        sync()
        assertEquals(1, asked.size)
    }

    @Test
    fun thePagesWordDoesNotReachAStreamThatReusesItsToken() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        microphoneListens()
        // The tokens the core hands out are counted from here, reservation by reservation.
        val countedFrom = ShadowVeloCore.nextToken()
        sync(canAsk = false)
        pass(150)
        sync(canAsk = false)
        runs.sendMicrophoneFromPage()
        val token = runs.microphone.token
        await("the remote to hold both streams") { ShadowVeloCore.holds(token) && ShadowVeloCore.holds(runs.speaker.token) }
        // The link reconnects: both streams end, and a new core counts its tokens from the start again.
        ShadowVeloCore.endRexHolds("""{"code":"NotConnected"}""")
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)
        ShadowVeloCore.reuseToken(countedFrom)
        sync(canAsk = false)
        pass(300)
        sync(canAsk = false)
        await("the microphone stream to open again with the same token") { runs.microphone.running && runs.microphone.token == token }
        // The service reads a stream's allowance at its first step after the stream runs.
        sync(canAsk = false)

        // The page's word went with the old stream: the new one, though it carries the same token, waits for an answer.
        assertFalse(runs.microphone.autoAllowed)
        pass(150)
        assertTrue(phone.microphones.isEmpty())
    }

    @Test
    fun leavingTheAudioPageKeepsAMicrophoneThePersonAllowed() {
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        confirm(asked.single())
        pass(150)
        assertTrue(runs.microphone.sending)

        // The audio page is opened and left: a microphone the person allowed is not the page's to stop.
        runs.pageLeft()
        assertTrue(runs.microphone.running && runs.microphone.automatic)
        assertTrue(runs.microphone.sending)

        // The program stops recording: the phone stops sending, and the next program is asked about again.
        runs.microphone.status = RexStatus(ready = true, active = false)
        sync()
        pass(150)
        assertFalse(runs.microphone.sending)
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        assertEquals(2, asked.size)
    }

    @Test
    fun stopAllByUserStopsTheMicrophoneAndTheNextProgramIsAskedAgain() {
        microphoneListens()
        sync()
        pass(150)
        sync()
        confirm(asked.single())
        pass(150)
        assertTrue(runs.microphone.sending)
        // While the phone sends, the palette offers to stop the microphone.
        assertEquals(listOf("Stop Rex Microphone"), rexAudioCommands(runs, true).map { it.title })

        runs.stopAllByUser()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)
        assertEquals(emptyList<String>(), rexAudioCommands(runs, true).map { it.title })

        // Another session and back: the streams open again, and a program recording is asked about again.
        sync(session = "t")
        sync()
        pass(150)
        sync()
        assertEquals(2, asked.size)
    }

    @Test
    fun losingThePhonesPermissionStopsTheSending() {
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        confirm(asked.single())
        pass(150)
        assertTrue(runs.microphone.sending)

        // Android takes the permission away, as it does when it was given for one time only: the microphone fails.
        phone.microphones.single().fail("Microphone access was revoked.")
        shadowOf(Looper.getMainLooper()).idle()
        sync(canRecord = false)

        awaitStopped(runs.microphone)
        assertEquals(listOf(1), phone.microphones.map { it.closed })
        assertEquals(listOf("Microphone access was revoked."), notices)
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
        assertFalse(runs.speaker.running)
        assertEquals(1, speakerStarts())
        repeat(2) { tries ->
            // Its pause has not passed: this look opens nothing.
            sync()
            assertFalse(runs.speaker.running)
            assertEquals(1 + tries, speakerStarts())
            pass(3_100)
            sync()
            awaitStopped(runs.speaker)
            sync()
            assertFalse(runs.speaker.running)
            assertEquals(2 + tries, speakerStarts())
        }

        // The third end leaves the flavor alone, however long passes, until another session is shown and this one again.
        sync()
        pass(30_000)
        sync()
        assertFalse(runs.speaker.running)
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
        assertFalse(runs.speaker.running)
        assertEquals(1, speakerStarts())
        // However long passes, the block is not taken back in this session.
        pass(30_000)
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(1, speakerStarts())

        // Another session is shown and this one again: the stream is opened again, and its old end counts no more.
        sync(session = "t")
        sync()
        awaitStopped(runs.speaker)
        assertEquals(2, speakerStarts())
    }

    @Test
    fun aDeviceAnotherClientHeldIsAskedForAgainWhenVeloComesBack() {
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"NotOwner"}""" else null
        }

        sync()
        awaitStopped(runs.speaker)
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(1, speakerStarts())
        assertEquals(
            listOf("Another device took over Rex Speaker on Laptop. Velo serves it again when you come back or switch session."),
            notices,
        )
        // However long passes in this session, the block is not taken back.
        pass(30_000)
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(1, speakerStarts())

        // Velo comes back to its screen: the speaker is asked for again.
        runs.auto.resumed()
        sync()
        awaitStopped(runs.speaker)
        assertEquals(2, speakerStarts())

        // The other client still holds it after the person came back: they are told again, since the first notice said
        // that Velo serves the speaker again on return.
        sync()
        assertEquals(listOf(notices.first(), notices.first()), notices)
    }

    @Test
    fun aMicrophoneAnotherClientTookIsToldOfOnce() {
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"speaker\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"microphone\"")) """{"code":"NotOwner"}""" else null
        }

        sync()
        awaitStopped(runs.microphone)
        sync()
        assertFalse(runs.microphone.running)
        assertEquals(
            listOf("Another device took over Rex Microphone on Laptop. Velo serves it again when you come back or switch session."),
            notices,
        )
        // However long passes in this session, the block is neither taken back nor told of again.
        pass(30_000)
        sync()
        assertFalse(runs.microphone.running)
        assertEquals(1, notices.size)
    }

    @Test
    fun onlyTheEndThatGivesADeviceToAnotherClientIsATakeover() {
        val retry = RexAudioRetry()
        assertTrue(retry.ended("NotOwner", 0L))

        // A start that fails while another client holds the device ends with its own reason: it is no second takeover,
        // and the device stays that client's.
        assertFalse(retry.ended("BadAnswer", 150L))
        assertFalse(retry.ended("TargetChanged", 300L))
        // Nor is the same reason again while that client holds it: no stream can have opened in between.
        assertFalse(retry.ended("NotOwner", 450L))
        assertFalse(retry.mayOpen(60_000L))
    }

    @Test
    fun aTakeoverAfterThePersonsYesIsToldOfAgain() {
        var openings = 0
        ShadowVeloCore.rexHold = { _, request ->
            request.contains("\"action\":\"speaker\"") || (request.contains("\"action\":\"microphone\"") && ++openings == 2)
        }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"microphone\"")) """{"code":"NotOwner"}""" else null
        }

        sync()
        awaitStopped(runs.microphone)
        sync()
        assertEquals(1, notices.size)

        // The person gives their answer again: the microphone is opened, and another client takes it over once more.
        runs.auto.allowMicrophone()
        sync()
        await("the remote to hold the microphone's stream") { ShadowVeloCore.holds(runs.microphone.token) }
        ShadowVeloCore.endRexHolds("""{"code":"NotOwner"}""")
        awaitStopped(runs.microphone)
        sync()
        // The remote's answer ended the speaker's stream the same way; only the microphone's notices are counted.
        assertEquals(listOf(notices.first(), notices.first()), notices.filter { it.contains("Rex Microphone") })
    }

    @Test
    fun aTakeoverThatLandedWhileVeloWasAwayIsOldNewsWhenItComesBack() {
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"NotOwner"}""" else null
        }

        sync()
        // The other client takes the block while Velo is away, and the service has not read that end yet.
        awaitStopped(runs.speaker)
        runs.auto.resumed()
        sync()
        awaitStopped(runs.speaker)
        assertEquals(2, speakerStarts())
        assertTrue(notices.isEmpty())
    }

    @Test
    fun theEndOfAStreamStartedByHandIsNewsWhateverEndedBeforeIt() {
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"NotOwner"}""" else null
        }

        sync()
        awaitStopped(runs.speaker)
        sync()
        assertEquals(1, speakerStarts())
        // The person stops the speaker by hand and comes back to Velo: the old end is no news.
        runs.stopSpeakerByUser()
        runs.auto.resumed()

        // They start the speaker by hand, and the remote ends that stream the same way: a new takeover.
        runs.speaker.start(panel)
        runs.manualStarted(capture = false)
        awaitStopped(runs.speaker)
        sync()
        assertEquals(2, speakerStarts())
        assertFalse(runs.speaker.running)
        assertEquals(2, notices.size)
    }

    @Test
    fun aHandStartServesAFlavorAnotherClientHeld() {
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"NotOwner"}""" else null
        }

        sync()
        awaitStopped(runs.speaker)
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(1, speakerStarts())

        // The person starts the speaker by hand from the page, and that stream ends: the service serves again.
        runs.manualStarted(capture = false)
        sync()
        awaitStopped(runs.speaker)
        assertEquals(2, speakerStarts())
    }

    @Test
    fun aStreamTheRemoteKeepsClosingIsLeftToItUntilVeloComesBack() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"speaker\"") }

        repeat(3) { tries ->
            // Each closed stream is opened again after the pause a failure gets.
            if (tries > 0) pass(5_100)
            sync()
            awaitSpeakerStarts(tries + 1)
            endOpenSpeaker("""{"status":"ok"}""")
        }
        // Three closed streams within a minute: the flavor is left alone, and the person is told.
        pass(30_000)
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(3, speakerStarts())
        assertEquals(
            listOf("Another device on Laptop keeps closing the Rex Speaker stream. Velo serves it again when you come back or switch session."),
            notices,
        )

        runs.auto.resumed()
        sync()
        awaitSpeakerStarts(4)
    }

    @Test
    fun busyEndsWithinAMinuteAddUpThoughEachStreamWorkedBetweenThem() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"speaker\"") }
        repeat(3) { tries ->
            sync()
            awaitSpeakerStarts(tries + 1)
            // Each stream reaches this phone, and works until another client's stream ends it.
            endOpenSpeaker("""{"code":"Busy"}""")
            assertEquals(1 + tries, speakerStarts())
            if (tries < 2) pass(3_100)
        }

        // The third end within a minute leaves the flavor alone.
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(3, speakerStarts())
        pass(30_000)
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(3, speakerStarts())
    }

    @Test
    fun busyEndsFarApartDoNotAddUp() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"speaker\"") }

        sync()
        awaitSpeakerStarts(1)
        endOpenSpeaker("""{"code":"Busy"}""")
        pass(3_100)
        sync()
        awaitSpeakerStarts(2)
        endOpenSpeaker("""{"code":"Busy"}""")
        assertEquals(2, speakerStarts())

        // The next stream works for longer than a minute before it is ended: a new occasion, so it counts alone.
        pass(3_100)
        sync()
        awaitSpeakerStarts(3)
        pass(70_000)
        sync()
        endOpenSpeaker("""{"code":"Busy"}""")
        assertEquals(3, speakerStarts())

        // It is the first of a new count: the flavor is tried again after its pause.
        pass(3_100)
        sync()
        awaitSpeakerStarts(4)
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
        assertFalse(runs.speaker.running)
        assertEquals(1, speakerStarts())
        // Not in the same look, and before any pause for a failure would have passed.
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(1, speakerStarts())
        pass(300)
        sync()
        awaitStopped(runs.speaker)
        assertEquals(2, speakerStarts())
    }

    @Test
    fun aStreamThatKeepsLosingItsRaceWaitsLikeAFailureAfterTenTries() {
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"TargetChanged"}""" else null
        }

        sync()
        awaitStopped(runs.speaker)
        sync()
        repeat(10) {
            pass(300)
            sync()
            awaitStopped(runs.speaker)
            sync()
        }
        assertEquals(11, speakerStarts())

        // The eleventh end in a row waits five seconds, as a failure does.
        pass(300)
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(11, speakerStarts())
        pass(5_100)
        sync()
        awaitStopped(runs.speaker)
        assertEquals(12, speakerStarts())
    }

    @Test
    fun aStreamTheRemoteEndsWithoutAReasonWaitsBeforeItIsOpenedAgain() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        ShadowVeloCore.rexHold = { _, request ->
            request.contains("\"action\":\"microphone\"") || request.contains("\"action\":\"speaker\"")
        }
        sync()
        awaitSpeakerStarts(1)
        endOpenSpeaker("""{"status":"ok"}""")
        assertEquals(1, speakerStarts())

        sync()
        assertFalse(runs.speaker.running)
        assertEquals(1, speakerStarts())
        pass(2_000)
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(1, speakerStarts())
        pass(3_100)
        sync()
        awaitSpeakerStarts(2)
        assertEquals(2, speakerStarts())
    }

    @Test
    fun aHandStartClearsAServerThatHadNoStream() {
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"Unsupported"}""" else null
        }
        sync()
        awaitStopped(runs.speaker)
        sync()
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(1, speakerStarts())

        // The person starts the speaker by hand from the page: the server may serve it by now.
        runs.manualStarted(capture = false)
        sync()
        awaitStopped(runs.speaker)
        assertEquals(2, speakerStarts())

        // It still has none: the flavor is left alone again.
        sync()
        pass(1_000)
        sync()
        assertFalse(runs.speaker.running)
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

        // A stream that reached this phone ended: the next try waits five seconds, and no less.
        sync()
        awaitSpeakerStarts(1)
        endOpenSpeaker("""{"code":"Internal"}""")
        sync()
        pass(2_000)
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(1, speakerStarts())
        pass(3_100)
        sync()
        awaitSpeakerStarts(2)

        // The next stream reached this phone too: its end waits five seconds again.
        endOpenSpeaker("""{"code":"Internal"}""")
        pass(2_000)
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(2, speakerStarts())
        pass(3_100)
        sync()
        awaitSpeakerStarts(3)

        // Two ends in a row with no stream reaching this phone between them: the second pause is twice the first.
        endOpenSpeaker("""{"code":"Internal"}""")
        held = false
        pass(5_100)
        sync()
        awaitStopped(runs.speaker)
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(4, speakerStarts())
        pass(5_000)
        sync()
        assertFalse(runs.speaker.running)
        assertEquals(4, speakerStarts())
        pass(5_100)
        sync()
        awaitStopped(runs.speaker)
        assertEquals(5, speakerStarts())
    }
}
