package io.github.yhzion.velo.ui

import android.app.Application
import android.content.Context
import android.os.Handler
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
 * question, the person's answer is kept for the remote and taken back by a stop by hand, the speaker opens on the
 * first sound, a stream that ended is opened again by its rule, and the service rests while Velo is off screen.
 * The phone's devices are stand-ins that record what was asked of them.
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
        // A worker that has not entered its block yet would enter it in the next test's stand-ins, and be counted there.
        awaitQuietly { ShadowVeloCore.settled() }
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

    /** The remote is saved, and the person answered its question with yes. The microphone stream is open and waits. */
    private fun answeredOnce() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        sync()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        confirm(asked.single())
        runs.microphone.status = RexStatus(ready = true, active = false)
        sync()
        assertTrue(conn.rexAudioMicAllowed())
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
        assertFalse(conn.rexAudioMicAllowed())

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

        // The first packet of sound opens it, and that packet is the first it plays.
        sounding = true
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

        // The next sound opens it again.
        arriving = true
        pass(150)
        assertEquals(2, phone.speakers.size)
        assertEquals(1, phone.speakers.last().started)
    }

    @Test
    fun aFailedSpeakerIsNotTriedAgainAtOnceWhileSoundKeepsArriving() {
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        ShadowVeloCore.rexPcmAnswer = endless { data -> data.fill(3); 3840 }
        sync()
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
    fun theAnswerIsKeptWithTheSavedRemoteAndTakenBackByAStopByHand() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        microphoneListens()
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
    fun aKeptAnswerNeedsThePhonesPermissionEachTime() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        microphoneListens()
        sync()
        pass(150)
        sync()
        confirm(asked.single())
        runs.stopAll()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)

        // The next day, with Android's permission still there: the kept answer is read, and nothing is asked.
        phone.opened.clear()
        runs = RexAudioRuns(conn, context, phone)
        sync()
        pass(150)
        sync()
        assertEquals(1, asked.size)
        assertEquals(listOf(1), phone.microphones.map { it.started })

        // Then Android's permission is gone, as it is when it was given for one time only: the question comes again, and
        // with it Android's request. Nothing is captured before both say yes.
        runs.stopAll()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)
        phone.opened.clear()
        runs = RexAudioRuns(conn, context, phone)
        sync(canRecord = false)
        assertEquals(1, asked.size)
        pass(150)
        sync(canRecord = false)
        assertTrue(phone.microphones.isEmpty())

        assertEquals(2, asked.size)
        confirm(asked.last())
        assertEquals(1, recordRequests)
        assertTrue(phone.microphones.isEmpty())
        runs.auto.onRecordPermission(true)
        pass(150)
        assertEquals(listOf(1), phone.microphones.map { it.started })
    }

    /** The remote is saved, its question answered with yes, and by the next day Android's microphone permission is gone. */
    private fun keptAnswerWithoutPermission() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        microphoneListens()
        sync()
        pass(150)
        sync()
        confirm(asked.single())
        assertTrue(conn.rexAudioMicAllowed())
        runs.stopAll()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)
        runs = RexAudioRuns(conn, context, phone)
        sync(canRecord = false)
        pass(150)
        sync(canRecord = false)
        // The question comes again, and with it Android's request.
        assertEquals(2, asked.size)
    }

    @Test
    fun decliningTheQuestionAgainTakesBackTheKeptAnswer() {
        keptAnswerWithoutPermission()

        dismiss(asked.last())

        // The person's latest word is no: the stored yes goes, so nothing sends on it once the permission is back.
        assertFalse(conn.rexAudioMicAllowed())
        awaitStopped(runs.microphone)
        assertTrue(phone.microphones.isEmpty())
    }

    @Test
    fun refusingAndroidsPermissionAgainTakesBackTheKeptAnswer() {
        keptAnswerWithoutPermission()
        confirm(asked.last())
        assertEquals(1, recordRequests)

        runs.auto.onRecordPermission(false)

        assertFalse(conn.rexAudioMicAllowed())
        assertEquals(1, recordRequests)
        awaitStopped(runs.microphone)
        assertTrue(phone.microphones.isEmpty())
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
        // Nothing was kept for this remote.
        assertFalse(conn.rexAudioMicAllowed())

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
    fun leavingTheAudioPageEndsTheSendingAndKeepsTheAnswer() {
        answeredOnce()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        runs.sendMicrophoneFromPage()

        // The page is left while the microphone sends at the page's word: the sending ends, and the answer stands.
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
    fun stopAllTakesTheAnswerBackWhileTheMicrophoneWaits() {
        answeredOnce()
        assertTrue(runs.microphone.running && runs.microphone.automatic)
        assertFalse(runs.microphone.sending)
        // While the answer stands, the palette offers to stop the waiting microphone, which takes the answer back.
        assertEquals(listOf("Stop Rex Microphone"), rexAudioCommands(runs, true).map { it.title })

        // Stop all stops the automatic microphone, and with it the answer: left standing, it would have no way back
        // until another session was shown.
        runs.stopAllByUser()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)
        assertFalse(conn.rexAudioMicAllowed())
        assertEquals(emptyList<String>(), rexAudioCommands(runs, true).map { it.title })
    }

    @Test
    fun losingThePhonesPermissionTakesBackTheAnswer() {
        answeredOnce()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        pass(150)
        assertTrue(runs.microphone.sending)

        // Android takes the permission away, as it does when it was given for one time only: the microphone fails.
        phone.microphones.single().fail("Microphone access was revoked.")
        shadowOf(Looper.getMainLooper()).idle()
        sync(canRecord = false)

        assertFalse(conn.rexAudioMicAllowed())
        awaitStopped(runs.microphone)
        assertEquals(listOf(1), phone.microphones.map { it.closed })
    }

    @Test
    fun leavingThePageAfterAPageForcedSendLetsAStandingAnswerServeAgain() {
        answeredOnce()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        runs.sendMicrophoneFromPage()
        runs.pageLeft()
        awaitStopped(runs.microphone)

        // No session changes: the answer says the microphone may send when a program records, so it is served again.
        repeat(5) {
            pass(150)
            sync()
        }
        assertTrue(runs.microphone.running && runs.microphone.automatic)
        assertTrue(runs.microphone.autoAllowed)
        assertEquals(1, asked.size)
    }

    @Test
    fun stoppingTheMicrophoneBeforeAnyStreamOpenedTakesAStandingAnswerBack() {
        answeredOnce()
        runs.stopAll()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)

        // The workspace is opened again over the same remote: no microphone stream was opened in it yet, and the
        // answer stands. The palette offers to stop it, and that takes the answer back.
        runs = RexAudioRuns(conn, context, phone)
        assertTrue(runs.answered)
        assertEquals(listOf("Stop Rex Microphone"), rexAudioCommands(runs, true).map { it.title })
        runs.stopMicrophoneByUser()

        assertFalse(conn.rexAudioMicAllowed())
        assertEquals(emptyList<String>(), rexAudioCommands(runs, true).map { it.title })
    }

    @Test
    fun stopAllTakesAStandingAnswerBackAfterAMicrophoneStartedByHand() {
        answeredOnce()
        runs.stopAll()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)
        // A microphone started by hand says nothing about the answer when it is stopped.
        runs.microphone.start(panel)
        runs.manualStarted(capture = true)
        // The token says the start was not refused: a refused one is no start by hand.
        assertTrue(runs.microphone.running)
        runs.stopMicrophoneByUser()
        awaitStopped(runs.microphone)
        assertTrue(conn.rexAudioMicAllowed())

        runs.stopAllByUser()

        assertFalse(conn.rexAudioMicAllowed())
    }

    @Test
    fun stopAllTakesTheAnswerBackWhileTheMicrophoneSends() {
        answeredOnce()
        runs.microphone.status = RexStatus(ready = true, active = true)
        sync()
        pass(150)
        assertTrue(runs.microphone.sending)

        runs.stopAllByUser()
        awaitStopped(runs.microphone)
        assertFalse(conn.rexAudioMicAllowed())
    }

    @Test
    fun stoppingAMicrophoneStartedByHandKeepsTheAnswer() {
        answeredOnce()
        runs.stopAll()
        awaitStopped(runs.microphone)
        // The person starts the microphone by hand from the page, to send before a program records.
        runs.microphone.start(panel)
        runs.manualStarted(capture = true)
        assertTrue(runs.microphone.running && !runs.microphone.automatic)

        runs.stopMicrophoneByUser()
        awaitStopped(runs.microphone)
        assertTrue(conn.rexAudioMicAllowed())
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
        runs.allowAutoMicrophone()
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
