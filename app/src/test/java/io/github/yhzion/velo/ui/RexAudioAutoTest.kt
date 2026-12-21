package io.github.yhzion.velo.ui

import android.app.Application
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
 * question, and the person's answer, refusal, permission or stop is kept for that remote.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class RexAudioAutoTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var conn: HostConnection
    private lateinit var runs: RexAudioRuns
    private lateinit var panel: RexPanel
    private val asked = mutableListOf<LinkQuestion>()
    private var question: LinkQuestion? = null
    private var recordRequests = 0
    private val notices = mutableListOf<String>()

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
        runs = RexAudioRuns(conn, context)
        panel = RexPanel(conn, "s", "Laptop") { true }
    }

    @After
    fun stop() {
        runs.stopAll()
        conn.destroy()
        ShadowVeloCore.resetRex()
    }

    private fun sync(shown: Boolean = true, active: Boolean = true, canAsk: Boolean = true, canRecord: Boolean = true) {
        runs.auto.sync(
            makePanel = { panel }, session = "s", shown = shown, active = active, canAsk = canAsk,
            question = question, ask = { question = it; it?.let(asked::add) }, remote = "Laptop",
            canRecord = canRecord, requestRecord = { recordRequests++ }, notice = { notices += it },
        )
    }

    /** The worker's end reaches the main thread from its own thread: wait for it, as the UI's next frame would. */
    private fun awaitStopped(run: RexAudioRun) {
        val end = System.currentTimeMillis() + 5_000
        while (run.running && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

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
        sync()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        assertFalse(runs.microphone.sending)
        assertTrue(ShadowVeloCore.rexPcm.isEmpty())
        sync()
        assertEquals(1, asked.size)
        // The question is on screen while the program is listening: no capture may start yet.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        assertFalse(runs.microphone.sending)
        assertTrue(ShadowVeloCore.rexPcm.isEmpty())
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
}
