package io.github.yhzion.velo.ui

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

/** What the Rex Audio page shows of an automatic microphone that waits for the remote, with and without the person's answer (#1276). */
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
    private fun sync() {
        runs.auto.sync(
            makePanel = { panel }, session = "s", shown = true, active = true, canAsk = false,
            question = question, ask = { question = it }, remote = "Laptop",
            canRecord = true, requestRecord = {}, notice = {},
        )
    }

    /** The workspace's clock moves [millis] forward, running what falls due as it goes. */
    private fun pass(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun showPage() {
        compose.setContent { VeloTheme { AudioPanel(panel, RexCatalog(microphone = true, speaker = true), runs) {} } }
    }

    @Test
    fun aWaitingMicrophoneWithoutAnAnswerOffersToSendOnce() {
        runs = RexAudioRuns(conn, context)
        sync()
        pass(150)
        showPage()

        compose.onNodeWithText("Send microphone").assertIsEnabled()
        compose.onNodeWithText("Stop microphone").assertDoesNotExist()
        compose.onNodeWithText("Waiting for a remote program").assertExists()
    }

    @Test
    fun aWaitingMicrophoneWithAnAnswerOffersToStopItAndSaysItSendsByItself() {
        assertNotNull(conn.store.saveRemote("Laptop", conn.url))
        runs = RexAudioRuns(conn, context)
        sync()
        pass(150)
        showPage()
        compose.onNodeWithText("Send microphone").assertIsEnabled()

        // The person's answer arrives while the page is open: the row changes to what that answer means.
        runs.allowAutoMicrophone()
        sync()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Stop microphone").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNodeWithText("Sends when a program records · Waiting for a remote program").assertExists()
        compose.onNodeWithText("Stop microphone").assertIsEnabled()
        compose.onNodeWithText("Send microphone").assertDoesNotExist()

        // Stopping it there takes the answer back, which is what the question promised.
        compose.onNodeWithText("Stop microphone").performClick()
        val end = System.currentTimeMillis() + 15_000
        while (runs.microphone.running && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertFalse(runs.microphone.running)
        assertFalse(conn.rexAudioMicAllowed())
    }
}
