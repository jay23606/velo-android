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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.fakeConnection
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
 * What the Rex Audio page shows of an automatic microphone, and what its buttons do, with and without the person's
 * answer (#1276). Android's answer to the microphone permission comes from a stand-in in place of Android's dialog.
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
        // A stream of each flavor stays open until it is stopped, and no program records or plays.
        ShadowVeloCore.rexHold = { _, request ->
            request.contains("\"action\":\"speaker\"") || request.contains("\"action\":\"microphone\"")
        }
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        panel = RexPanel(conn, "s", "Laptop") { true }
    }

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

    /** One step of the automatic service, with the Rex Audio page covering the workspace. */
    private fun sync(canRecord: Boolean = true) {
        runs.auto.sync(
            makePanel = { panel }, session = "s", shown = true, active = true, canAsk = false,
            question = question, ask = { question = it }, remote = "Laptop",
            canRecord = canRecord, requestRecord = {}, notice = {},
        )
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
    fun theRowFollowsTheAllowanceOfAWaitingMicrophone() {
        runs = RexAudioRuns(conn, context, Phone())
        sync()
        pass(150)
        showPage(AndroidPermission { true })
        compose.onNodeWithText("Send microphone").assertExists()

        // The service lets the waiting stream send. Nothing else about the stream changes: the row follows that.
        runs.microphone.autoAllowed = true
        compose.waitForIdle()

        compose.onNodeWithText("Send microphone").assertDoesNotExist()
        compose.onNodeWithText("Stop microphone").assertExists()
        compose.onNodeWithText("Sends when a program records · Waiting for a remote program").assertExists()
    }

    @Test
    fun aWaitingMicrophoneWithAnAnswerOffersToStopItAndSaysItSendsByItself() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        runs = RexAudioRuns(conn, context, Phone())
        sync()
        pass(150)
        showPage(AndroidPermission { true })
        compose.onNodeWithText("Send microphone").assertIsEnabled()

        // The person's answer arrives while the page is open: the row changes to what that answer means.
        runs.allowAutoMicrophone()
        sync()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Stop microphone").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNodeWithText("Sends when a program records · Waiting for a remote program").assertExists()
        compose.onNodeWithText("Send microphone").assertDoesNotExist()

        // Stopping it there takes the answer back, which is what the question promised.
        compose.onNodeWithText("Stop microphone").performClick()
        awaitStopped(runs.microphone)
        assertFalse(conn.rexAudioMicAllowed())
    }

    @Test
    fun withNoStreamOpenAndAStandingAnswerTheRowOffersToTakeItBack() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        runs = RexAudioRuns(conn, context, Phone())
        sync()
        runs.allowAutoMicrophone()
        sync()
        runs.stopAll()
        awaitStopped(runs.microphone)
        showPage(AndroidPermission { true })

        compose.onNodeWithText("The answer stands. After you switch session, the microphone sends when a program records.").assertExists()
        compose.onNodeWithText("Stop microphone").assertIsEnabled()
        compose.onNodeWithText("Start microphone").assertDoesNotExist()

        compose.onNodeWithText("Stop microphone").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Start microphone").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        assertFalse(conn.rexAudioMicAllowed())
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
        // The word was for that one stream: nothing was kept for the remote.
        assertFalse(conn.rexAudioMicAllowed())
    }

    @Test
    fun withAReplacedScopeAStandingAnswerCanStillBeTakenBack() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        runs = RexAudioRuns(conn, context, Phone())
        sync()
        runs.allowAutoMicrophone()
        sync()
        runs.stopAll()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)

        // The page's scope is replaced on the remote: nothing there can run, but taking an answer back needs no scope.
        ShadowVeloCore.rexScope = 20L
        showPage(AndroidPermission { true })
        compose.onNodeWithText(rexFailure("TargetChanged")).assertExists()

        compose.onNodeWithText("Stop microphone").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertFalse(conn.rexAudioMicAllowed())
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
        assertFalse(conn.rexAudioMicAllowed())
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
    fun refusingAndroidsPermissionOnThePageTakesAStandingAnswerBack() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        runs = RexAudioRuns(conn, context, Phone())
        sync()
        runs.allowAutoMicrophone()
        sync()
        runs.stopAll()
        awaitStopped(runs.microphone)
        awaitStopped(runs.speaker)
        // The next day Android's permission is gone: the automatic microphone waits without the answer, and the page
        // offers to send. That leads to Android's request, which Android refuses.
        runs = RexAudioRuns(conn, context, Phone())
        sync(canRecord = false)
        pass(150)
        sync(canRecord = false)
        assertTrue(conn.rexAudioMicAllowed())
        showPage(AndroidPermission { false })

        compose.onNodeWithText("Send microphone").performClick()
        compose.waitForIdle()

        // The refusal is the person's latest word: the stream stops, and the stored answer goes with it.
        awaitStopped(runs.microphone)
        assertFalse(conn.rexAudioMicAllowed())
        compose.onNodeWithText("Microphone access denied. Nothing was sent.").assertExists()
    }
}
