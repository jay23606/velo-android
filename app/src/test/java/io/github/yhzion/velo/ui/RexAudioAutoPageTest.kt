package io.github.yhzion.velo.ui

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.CoreEnv
import io.github.yhzion.velo.GlyphRasterizer
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.HostStore
import io.github.yhzion.velo.Settings
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.fakeConnection
import io.github.yhzion.velo.fidelity.publish
import io.github.yhzion.velo.ui.theme.VeloTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What the Rex Audio page shows of an automatic microphone, and what its buttons do while the microphone waits, sends
 * and stops (#1276): the page sends by hand or ends the stream. Android's answer to the microphone permission comes
 * from a stand-in in place of Android's dialog. A speaker the person starts there is their own, and takes back the no
 * they gave in the session.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h894dp-420dpi", shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class RexAudioAutoPageTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var conn: HostConnection
    private lateinit var runs: RexAudioRuns
    private lateinit var panel: RexPanel
    private var question: LinkQuestion? = null
    private lateinit var permission: AndroidPermission

    /** The phone's audio devices: they only count what was asked of them. */
    private class Phone : RexAudioOutputFactory {
        var microphones = 0
        var speakers = 0

        override fun open(context: Context, capture: Boolean, pcm: (ByteArray) -> Int, stopped: (String) -> Unit, held: (Boolean) -> Unit): RexAudioOutput {
            if (capture) microphones++ else speakers++
            return object : RexAudioOutput {
                override fun start() {}
                override fun close() {}
            }
        }
    }

    /**
     * Answers the page's request of Android's microphone permission as a test says, in place of Android's dialog.
     * The answer reaches the page's contract as a phone's does: `ComponentActivity.onRequestPermissionsResult` gives
     * the registry `RESULT_OK` and the permission's state, on a refusal as on a grant.
     */
    private class AndroidPermission(private val granted: () -> Boolean) : ActivityResultRegistryOwner {
        private val main = Handler(Looper.getMainLooper())

        /** How many times the page asked Android for the permission. */
        var asked = 0

        override val activityResultRegistry: ActivityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                check(contract is ActivityResultContracts.RequestPermission && input == Manifest.permission.RECORD_AUDIO) {
                    "The page asked for $input through $contract"
                }
                asked++
                // Android answers a moment after it was asked, never inside the request itself.
                main.post {
                    val answer = Intent().putExtra(
                        "androidx.activity.result.contract.extra.PERMISSION_GRANT_RESULTS",
                        intArrayOf(if (granted()) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED),
                    )
                    dispatchResult(requestCode, Activity.RESULT_OK, answer)
                }
            }
        }
    }

    /**
     * A connection on a phone that has no thread left for the next Rex stream, once a test says so: that start fails at
     * once, while its session, its link and its scope stay as good as they were.
     */
    private class ShortOfThreads(context: Context) : HostConnection(
        "https://laptop.example.ts.net",
        CoreEnv(
            emptyArray(), 1f, context.resources.displayMetrics.density, GlyphRasterizer(context.assets),
            Settings(context.getSharedPreferences("rex-audio-page", Context.MODE_PRIVATE)),
            HostStore(context.getSharedPreferences("rex-audio-page", Context.MODE_PRIVATE)),
        ),
        initiallyParked = false, onConnectivityChanged = {},
    ) {
        var refuseNext = false

        override fun startWorker(name: String, body: () -> Unit) {
            if (refuseNext && name == "rex-block") {
                refuseNext = false
                throw OutOfMemoryError("no thread for $name")
            }
            super.startWorker(name, body)
        }
    }

    @Before
    fun start() {
        conn = fakeConnection(context, showing("s"))
        shadowOf(Looper.getMainLooper()).idle()
        // A stream of each flavor stays open until it is stopped, and no program records or plays.
        ShadowVeloCore.rexHold = { _, request ->
            request.contains("\"action\":\"speaker\"") || request.contains("\"action\":\"microphone\"")
        }
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        panel = RexPanel(conn, "s", "Laptop") { true }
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
        val end = System.currentTimeMillis() + 15_000
        while (!ShadowVeloCore.settled() && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        conn.destroy()
        ShadowVeloCore.resetRex()
    }

    /** One step of the automatic service. The Rex Audio page covers the workspace, unless [canAsk] says that nothing does. */
    private fun sync(
        canRecord: Boolean = true, speakerOn: Boolean = true, microphoneOn: Boolean = true,
        canAsk: Boolean = false, session: String = "s",
    ) {
        runs.auto.sync(
            makePanel = { if (session == "s") panel else RexPanel(conn, session, "Laptop") { true } },
            session = session, shown = true, active = true, canAsk = canAsk,
            speakerOn = speakerOn, microphoneOn = microphoneOn,
            question = question, ask = { question = it }, remote = "Laptop",
            canRecord = canRecord, requestRecord = {}, notice = {},
        )
    }

    /** The person opens [session], the streams of the session before it end, and the workspace looks again. */
    private fun openAndServe(session: String) {
        conn.publish(showing(session))
        shadowOf(Looper.getMainLooper()).idle()
        sync(session = session)
        await("the streams of the session before to end") {
            listOf(runs.speaker, runs.microphone).all { !it.running || it.autoSession == session }
        }
        sync(session = session)
    }

    /**
     * A program on the remote plays sound from here on, and the person says no to the workspace's question about it:
     * the automatic speaker ends, and the service opens none again in this session.
     */
    private fun declineSpeaker() {
        ShadowVeloCore.rexStatus = { token ->
            if (token == runs.speaker.token) """{"ready":true,"active":true}""" else """{"ready":true}"""
        }
        ShadowVeloCore.rexPcmAnswer = { capture, data -> if (capture) 0 else { data.fill(7); 3840 } }
        sync()
        pass(150)
        sync(canAsk = true)
        val asked = checkNotNull(question) { "The person was not asked about the sound." }
        assertEquals("Play sound?", asked.title)
        // As the workspace's dialog does: the question leaves the screen, then its answer runs.
        question = null
        asked.dismissed()
        awaitStopped(runs.speaker)
        sync()
        assertFalse(runs.speaker.running)
    }

    /** Waits, as the UI's next frames would, until the stream has ended. */
    private fun awaitStopped(run: RexAudioRun) {
        val end = System.currentTimeMillis() + 15_000
        while (run.running && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        check(!run.running) { "Gave up waiting for the stream to end." }
    }

    /** Waits, as the UI's next frames would, until [done] holds. A worker enters its stream from its own thread. */
    private fun await(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!done() && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        check(done()) { "Gave up waiting for $what." }
    }

    /** The workspace's clock moves [millis] forward, running what falls due as it goes. */
    private fun pass(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun showPage(android: AndroidPermission) {
        permission = android
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides android) {
                VeloTheme { AudioPanel(panel, RexCatalog(microphone = true, speaker = true), runs) {} }
            }
        }
    }

    @Test
    fun aWaitingMicrophoneWithoutAnAnswerOffersToSendOnce() {
        runs = RexAudioRuns(conn, context, Phone())
        sync()
        pass(150)
        showPage(AndroidPermission { true })

        compose.onNodeWithText("Send microphone").assertIsEnabled()
        compose.onNodeWithText("Stop microphone").assertDoesNotExist()
        compose.onNodeWithText("Waiting for a remote program").assertExists()
    }

    @Test
    fun theRowFollowsTheAllowanceWhileAProgramRecords() {
        runs = RexAudioRuns(conn, context, Phone())
        ShadowVeloCore.rexStatus = { token ->
            if (token == runs.microphone.token) """{"ready":true,"active":true}""" else """{"ready":true}"""
        }
        sync()
        pass(150)
        showPage(AndroidPermission { true })
        compose.onNodeWithText("Send microphone").assertExists()

        // The person's answer lets the stream send while the program records. Nothing else changes: the row follows.
        runs.microphone.autoAllowed = true
        compose.waitForIdle()

        compose.onNodeWithText("Send microphone").assertDoesNotExist()
        compose.onNodeWithText("Stop microphone").assertExists()
        compose.onNodeWithText("Sending · A remote program is listening").assertExists()
    }

    @Test
    fun aWaitingMicrophoneWithThePersonsYesSendsWhileTheProgramRecords() {
        runs = RexAudioRuns(conn, context, Phone())
        sync()
        pass(150)
        showPage(AndroidPermission { true })
        compose.onNodeWithText("Send microphone").assertIsEnabled()
        compose.onNodeWithText("Waiting for a remote program").assertExists()

        // A program on the remote starts recording, and the person says yes through the workspace's question.
        ShadowVeloCore.rexStatus = { token ->
            if (token == runs.microphone.token) """{"ready":true,"active":true}""" else """{"ready":true}"""
        }
        pass(150)
        runs.auto.allowMicrophone()
        sync()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Stop microphone").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNodeWithText("Sending · A remote program is listening").assertExists()
        compose.onNodeWithText("Send microphone").assertDoesNotExist()

        // Stopping it there ends the stream, and the page offers to start one.
        compose.onNodeWithText("Stop microphone").performClick()
        awaitStopped(runs.microphone)
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Start microphone").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    @Test
    fun stoppingTheMicrophoneFromThePageEndsItAndOffersToStart() {
        runs = RexAudioRuns(conn, context, Phone())
        ShadowVeloCore.rexStatus = { token ->
            if (token == runs.microphone.token) """{"ready":true,"active":true}""" else """{"ready":true}"""
        }
        sync()
        pass(150)
        showPage(AndroidPermission { true })
        runs.auto.allowMicrophone()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Stop microphone").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNodeWithText("Stop microphone").performClick()
        awaitStopped(runs.microphone)

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Start microphone").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNodeWithText("Start microphone").assertIsEnabled()
        compose.onNodeWithText("Stop microphone").assertDoesNotExist()
    }

    @Test
    fun theSpeakerRowSaysWhenAProgramPlaysAndWhetherThePersonAllowedIt() {
        runs = RexAudioRuns(conn, context, Phone())
        ShadowVeloCore.rexStatus = { token ->
            if (token == runs.speaker.token) """{"ready":true,"active":true}""" else """{"ready":true}"""
        }
        // The program holds the speaker open and plays only silence, as a muted browser does.
        var sounding = false
        ShadowVeloCore.rexPcmAnswer = { capture, data ->
            if (capture) 0 else { data.fill(if (sounding) 7 else 0); 3840 }
        }
        sync()
        pass(150)
        showPage(AndroidPermission { true })
        compose.waitForIdle()
        assertTrue(runs.speaker.status.active)
        compose.onNodeWithText("Listening · Waiting for remote audio").assertExists()
        compose.onNodeWithText("A remote program is playing sound").assertDoesNotExist()

        // Sound arrives: the page says that a program plays before the person answered.
        sounding = true
        pass(150)
        compose.waitForIdle()
        compose.onNodeWithText("A remote program is playing sound").assertExists()
        compose.onNodeWithText("Playing remote audio").assertDoesNotExist()

        // The person allows it: the row follows the stream the service allowed.
        runs.speaker.autoAllowed = true
        pass(150)
        compose.waitForIdle()
        compose.onNodeWithText("Playing remote audio").assertExists()
        compose.onNodeWithText("A remote program is playing sound").assertDoesNotExist()
    }

    @Test
    fun aSpeakerStartedByHandSaysItPlaysOnlyWhileAProgramPlays() {
        runs = RexAudioRuns(conn, context, Phone())
        var playing = true
        ShadowVeloCore.rexStatus = { """{"ready":true,"active":$playing}""" }
        showPage(AndroidPermission { true })
        compose.onNodeWithText("Start speaker").performScrollTo().performClick()
        pass(300)
        compose.waitForIdle()
        assertTrue(runs.speaker.running && !runs.speaker.automatic)
        assertTrue(runs.speaker.status.ready && runs.speaker.status.active)
        compose.onNodeWithText("Playing remote audio").assertExists()
        compose.onNodeWithText("Listening · Waiting for remote audio").assertDoesNotExist()

        // The program stops: the stream stays ready, and the row waits for the next one.
        playing = false
        pass(300)
        compose.waitForIdle()
        assertTrue(runs.speaker.running && !runs.speaker.automatic)
        assertTrue(runs.speaker.status.ready && !runs.speaker.status.active)
        compose.onNodeWithText("Listening · Waiting for remote audio").assertExists()
        compose.onNodeWithText("Playing remote audio").assertDoesNotExist()
    }

    @Test
    fun startingTheSpeakerByHandOnThePageTakesBackTheNoOfTheSession() {
        runs = RexAudioRuns(conn, context, Phone())
        declineSpeaker()
        // The no holds for this session alone, and a look at another one does not take it back.
        openAndServe("t")
        assertTrue(runs.speaker.running && runs.speaker.automatic)
        openAndServe("s")
        assertFalse(runs.speaker.running)

        // The person starts the speaker on the page: a stream of their own.
        showPage(AndroidPermission { true })
        compose.onNodeWithText("Start speaker").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(runs.speaker.running && !runs.speaker.automatic)

        // They stop it there, and the service leaves the speaker alone while this session is shown.
        compose.onNodeWithText("Stop speaker").performScrollTo().performClick()
        awaitStopped(runs.speaker)
        sync()
        assertFalse(runs.speaker.running)

        // Another session and this one again: the stop is over, and so is the no.
        openAndServe("t")
        openAndServe("s")
        assertTrue(runs.speaker.running && runs.speaker.automatic)
        assertEquals("s", runs.speaker.autoSession)
    }

    @Test
    fun aSpeakerStartThatFailsOnThePageLeavesTheNoOfTheSession() {
        // This test's phone can run out of threads, so its connection takes the place of the one every test gets.
        conn.destroy()
        val short = ShortOfThreads(context)
        conn = short
        conn.publish(showing("s"))
        shadowOf(Looper.getMainLooper()).idle()
        panel = RexPanel(conn, "s", "Laptop") { true }
        runs = RexAudioRuns(conn, context, Phone())
        declineSpeaker()

        showPage(AndroidPermission { true })
        val reserved = ShadowVeloCore.nextToken()
        short.refuseNext = true
        compose.onNodeWithText("Start speaker").performScrollTo().performClick()
        compose.waitForIdle()
        // The start came as far as its thread and failed there. The page's scope is good, and the page says no other.
        assertFalse(short.refuseNext)
        assertEquals(reserved + 1, ShadowVeloCore.nextToken())
        assertFalse(runs.speaker.running)
        assertFalse(runs.speaker.automatic)
        assertTrue(panel.usable())
        compose.onNodeWithText(rexFailure(null)).assertExists()
        // The stand-in counts the reservation until a worker enters with it, and the end of the test waits for that.
        ShadowVeloCore.runBlock(0L, reserved, "s", "{}", null, -1)
        // The service reads the failure here, so that the pause it asks for ends with this session's turn.
        sync()

        // Nothing was started, so nothing took back the no: the speaker is served in the other session and not here.
        openAndServe("t")
        assertTrue(runs.speaker.running && runs.speaker.automatic)
        openAndServe("s")
        repeat(3) {
            pass(150)
            sync()
        }
        assertFalse(runs.speaker.running)
        assertTrue(runs.microphone.running && runs.microphone.automatic)
    }

    @Test
    fun sendMicrophoneOnThePageSendsForOneStreamOnceAndroidSaysYes() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        val phone = Phone()
        runs = RexAudioRuns(conn, context, phone)
        sync()
        pass(150)
        // This test's phone has no microphone permission, so the page asks Android first, and Android says yes.
        showPage(AndroidPermission { true })

        compose.onNodeWithText("Send microphone").performClick()
        compose.waitForIdle()

        assertEquals(1, permission.asked)
        assertTrue(runs.microphone.autoForce && runs.microphone.autoAllowed)
        pass(150)
        assertEquals(1, phone.microphones)
    }

    @Test
    fun withAReplacedScopeThePageOffersNoStart() {
        runs = RexAudioRuns(conn, context, Phone())
        sync()
        runs.stopAll()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)

        // The page's scope is replaced on the remote: nothing there can run.
        ShadowVeloCore.rexScope = 20L
        showPage(AndroidPermission { true })
        compose.onNodeWithText(rexFailure("TargetChanged")).assertExists()
        compose.onNodeWithText("Start microphone").assertIsNotEnabled()
    }

    @Test
    fun sendMicrophoneOnThePageSendsAtOnceWhenAndroidAlreadySaidYes() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        val phone = Phone()
        runs = RexAudioRuns(conn, context, phone)
        shadowOf(context).grantPermissions(Manifest.permission.RECORD_AUDIO)
        sync()
        pass(150)
        // This test's phone has the microphone permission already, so Android is not asked.
        showPage(AndroidPermission { true })

        compose.onNodeWithText("Send microphone").performClick()
        compose.waitForIdle()

        assertEquals(0, permission.asked)
        assertTrue(runs.microphone.autoForce && runs.microphone.autoAllowed)
        pass(150)
        assertEquals(1, phone.microphones)
    }

    @Test
    fun startingTheMicrophoneByHandOnThePageStartsAStreamThatIsNotAutomatic() {
        runs = RexAudioRuns(conn, context, Phone())
        sync()
        // The person stopped both flavors before: the service leaves them alone until they start one by hand.
        runs.stopAllByUser()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)
        showPage(AndroidPermission { true })

        // Start microphone asks Android for the permission first. Android's grant only enables the button, as before:
        // nothing starts until the person taps again, and then a stream of their own starts.
        compose.onNodeWithText("Start microphone").performClick()
        compose.waitForIdle()
        // The tap asked Android once and opened nothing.
        assertEquals(1, permission.asked)
        assertFalse(runs.microphone.running)

        // Android has granted the permission by now, as the stand-in said it would.
        shadowOf(context).grantPermissions(Manifest.permission.RECORD_AUDIO)
        compose.onNodeWithText("Start microphone").performClick()
        compose.waitForIdle()

        assertEquals(1, permission.asked)
        assertTrue(runs.microphone.running && !runs.microphone.automatic)

        // The remote ends that stream without an answer. The start by hand replaced the stop, so the service serves the
        // microphone again once the pause of five seconds that such an end gets has passed.
        await("the remote to hold the microphone's stream") { ShadowVeloCore.holds(runs.microphone.token) }
        ShadowVeloCore.endRexHolds()
        awaitStopped(runs.microphone)
        sync()
        pass(5_100)
        sync()
        assertTrue(runs.microphone.running && runs.microphone.automatic)
    }

    @Test
    fun refusingAndroidsPermissionOnThePageEndsTheMicrophoneAndSaysNothingWasSent() {
        runs = RexAudioRuns(conn, context, Phone())
        sync()
        pass(150)
        showPage(AndroidPermission { false })

        compose.onNodeWithText("Send microphone").performClick()
        compose.waitForIdle()

        // Android's refusal is the latest word: the stream stops and says nothing was sent.
        awaitStopped(runs.microphone)
        compose.onNodeWithText("Microphone access denied. Nothing was sent.").assertExists()
        compose.onNodeWithText("Start microphone").assertExists()
    }
}
