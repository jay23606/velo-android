package io.github.yhzion.velo.ui

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.core.BlockInfo
import io.github.yhzion.velo.core.ForwardInfo
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.rememberFakeConnection
import io.github.yhzion.velo.ui.theme.VeloTheme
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
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class RexBlocksTest {
    private val compose = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)
    private val asks = CopyOnWriteArrayList<String>()
    private var active = true
    private var closed = 0
    private val forwarded = CopyOnWriteArrayList<String>()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun start() = reset()

    @After
    fun reset() {
        active = true
        closed = 0
        asks.clear()
        forwarded.clear()
        ShadowVeloCore.commands.clear()
        ShadowVeloCore.resetRex()
    }

    private fun uiState(focused: String? = null, blocks: Map<String, BlockInfo> = emptyMap()) = UiState(
        status = "connected",
        session = "s",
        sessions = listOf(SessionInfo("s", "Project")),
        focused = focused,
        blocks = blocks,
    )

    private fun open(
        catalog: String,
        shown: UiState = uiState(),
        hold: ((String, String) -> Boolean)? = null,
    ) {
        ShadowVeloCore.rexReply = { session, request ->
            asks += "$session:$request"
            if (request.contains("catalog")) catalog else """{"code":"ServerRefused"}"""
        }
        if (hold != null) {
            ShadowVeloCore.rexHold = { session: String, request: String ->
                val held = hold(session, request)
                if (held) asks += "$session:$request"
                held
            }
        } else ShadowVeloCore.rexHold = null
        compose.setContent {
            activity = LocalContext.current.activity()
            val conn = rememberFakeConnection(shown)
            VeloTheme {
                if (conn.connected) {
                    val panel = remember(conn) { RexPanel(conn, "s", "Laptop") { active } }
                    val audio = remember(conn) { RexAudioRuns(conn, activity.applicationContext) }
                    RexBlocks(panel, audio, { closed++ }, { forwarded += it })
                }
            }
        }
        waitFor("Laptop · Project")
        // The catalog is answered on a worker thread: the dialog says it is checking until the reply is drawn, and
        // no test demands an item's label before then.
        compose.waitUntil(10000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithText("Checking this server…").fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isEmpty()
        }
    }

    private fun waitFor(text: String) {
        compose.waitUntil(10000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    @Test
    fun aSpeakerOnlyHostOffersNoCaptureAndStartSpeakerSendsTheServerRequestRatherThanPlayback() {
        open("""{"speaker":true,"foreign":true}""")
        waitFor("Rex Audio…")
        compose.onNodeWithText("File Browser…").assertDoesNotExist()
        compose.onNodeWithText("Rex Audio…").performScrollTo().performClick()
        compose.onNodeWithText("Start microphone").assertDoesNotExist()
        compose.onNodeWithText("Start speaker").assertIsEnabled()
        assertEquals(1, asks.size)
        compose.onNodeWithText("Start speaker").performScrollTo().performClick()
        // A server that offers no microphone takes nothing from this phone, so nobody is warned of what it may hear.
        compose.onAllNodesWithText("Anyone recording", substring = true).assertCountEquals(0)
        compose.onNodeWithText("The speaker keeps playing after you leave this page. Stop it here or from the command palette.")
            .assertExists()
        waitFor("server refused")
        assertEquals("s:{\"action\":\"speaker\"}", asks.last())
        assertEquals(emptyList<String>(), ShadowVeloCore.rexPcm)
    }

    @Test
    fun aSpeakerStoppedWhileItConnectsReleasesItsWorkerAndLeavingThePageKeepsItRunning() {
        open("""{"speaker":true}""", hold = { _, request -> "\"action\":\"speaker\"" in request })
        // Speaker only and never ready: no device opens, so no PCM moves and nothing asks for the microphone.
        ShadowVeloCore.rexStatus = { _ -> """{"ready":false}""" }
        waitFor("Rex Audio…")
        compose.onNodeWithText("Rex Audio…").performScrollTo().performClick()
        compose.onNodeWithText("Start microphone").assertDoesNotExist()
        // An explicit start: the fake host holds the worker as a service while the status stays not ready.
        fun startSpeaker(runs: Int) {
            compose.onNodeWithText("Start speaker").performScrollTo().performClick()
            waitFor("Connecting to Rex speaker…")
            compose.waitUntil(5000) { shadowOf(Looper.getMainLooper()).idle(); ShadowVeloCore.rexRuns.size == runs }
            assertEquals(1, ShadowVeloCore.rexRunning.size)
            compose.onNodeWithText("Stop speaker").assertIsEnabled()
            compose.onNodeWithText("Stop all").assertIsEnabled()
        }

        // The native worker returned (rexRunning), not only given up its token: nothing starts again by itself.
        fun released(runs: Int) {
            compose.waitUntil(5000) {
                shadowOf(Looper.getMainLooper()).idle()
                ShadowVeloCore.rexRuns.size == runs && ShadowVeloCore.rexRunning.isEmpty()
            }
        }

        fun quiet() {
            compose.waitForIdle()
            compose.onNodeWithText("Connecting to Rex speaker…").assertDoesNotExist()
            compose.onNodeWithText("Stop all").assertIsNotEnabled()
            assertEquals(emptyList<String>(), ShadowVeloCore.rexPcm)
        }
        startSpeaker(2)
        compose.onNodeWithText("Stop speaker").performScrollTo().performClick()
        released(2)
        waitFor("Start speaker")
        quiet()
        assertEquals(2, ShadowVeloCore.rexRuns.size)
        startSpeaker(3)
        // Leaving the page leaves the stream running: it belongs to the connection, not to the dialog.
        compose.onNodeWithText("Back").performClick()
        waitFor("Rex Blocks")
        compose.waitForIdle()
        assertEquals(1, ShadowVeloCore.rexRunning.size)
        compose.onNodeWithText("Rex Audio…").performScrollTo().performClick()
        waitFor("Stop speaker")
        compose.onNodeWithText("Stop all").assertIsEnabled()
        compose.onNodeWithText("Stop speaker").performScrollTo().performClick()
        released(3)
        waitFor("Start speaker")
        compose.onNodeWithText("Stopped.").assertExists()
        quiet()
        assertEquals(3, ShadowVeloCore.rexRuns.size)
        assertEquals(listOf("s:{\"action\":\"speaker\"}", "s:{\"action\":\"speaker\"}"), asks.drop(1))
        assertEquals(3, asks.size)
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun leavingThePageStopsTheMicrophoneAndKeepsTheSpeaker() {
        open(
            """{"microphone":true,"speaker":true}""",
            hold = { _, request -> "\"action\":\"microphone\"" in request || "\"action\":\"speaker\"" in request },
        )
        // Never ready: no device opens, so nothing is recorded or played.
        ShadowVeloCore.rexStatus = { _ -> """{"ready":false}""" }
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        waitFor("Rex Audio…")
        compose.onNodeWithText("Rex Audio…").performScrollTo().performClick()
        compose.onNodeWithText("Start microphone").performScrollTo().performClick()
        waitFor("Connecting to Rex microphone…")
        compose.onNodeWithText("Start speaker").performScrollTo().performClick()
        waitFor("Connecting to Rex speaker…")
        compose.waitUntil(5000) { shadowOf(Looper.getMainLooper()).idle(); ShadowVeloCore.rexRunning.size == 2 }
        // The page goes: the microphone stops with it, the speaker goes on.
        compose.onNodeWithText("Back").performClick()
        waitFor("Rex Blocks")
        compose.waitUntil(5000) { shadowOf(Looper.getMainLooper()).idle(); ShadowVeloCore.rexRunning.size == 1 }
        compose.onNodeWithText("Rex Audio…").performScrollTo().performClick()
        waitFor("Stop speaker")
        compose.onNodeWithText("Start microphone").assertIsEnabled()
        compose.onNodeWithText("Stop speaker").performScrollTo().performClick()
        compose.waitUntil(5000) { shadowOf(Looper.getMainLooper()).idle(); ShadowVeloCore.rexRunning.isEmpty() }
        assertEquals(3, ShadowVeloCore.rexRuns.size)
    }

    @Test
    fun aBrowserCannotOpenOnAReplacementConnection() {
        open("""{"browser":true}""")
        waitFor("File Browser…")
        compose.onNodeWithText("File Browser…").performScrollTo().performClick()
        compose.onNodeWithText("Open").assertIsEnabled()
        // A live page says how to browse, and where Enter is.
        compose.onNodeWithText(
            "Browse with the arrow keys and Enter. Enter is on the on-screen keyboard. Open it with the keyboard icon at the bottom of the right rail."
        ).assertExists()
        active = false
        compose.onNodeWithText("Open").performClick()
        waitFor("connection changed")
        assertEquals(1, asks.size)
    }

    @Test
    fun anAudioBlockWithNoSourceIsToldOfTheDevice() {
        assertEquals(
            "The remote audio device isn't ready. Check the audio driver on the remote.",
            rexFailure("NoDevice")
        )
        assertEquals(
            "The remote audio device isn't ready. Check the audio driver on the remote.",
            rexFailure("NoSource")
        )
    }

    @Test
    fun anIncompleteArchiveIsSaidInWordsThatTellWhatWasSaved() {
        assertEquals("The remote sent an incomplete archive. Nothing was saved. Try again.", rexFailure("Incomplete"))
        assertEquals("Choose up to 256 items and 8 MiB in all.", rexFailure("TooLarge"))
    }

    @Test
    fun aBusyServiceIsNotBlamedOnAnotherClient() {
        // Busy is also what the core answers while this phone's own run closes its block, or while another of its
        // uploads uses the connection: the sentence has to be true of both.
        assertEquals("This service is busy. Wait a moment, or stop it on the client that holds it.", rexFailure("Busy"))
    }

    @Test
    fun reverseNeedsTwoLocalPortNumbersAndDoesNotAcceptAnAddress() {
        open("""{"listen":true}""")
        waitFor("Reverse Forward…")
        compose.onNodeWithText("Reverse Forward…").performScrollTo().performClick()
        val ports = compose.onAllNodes(hasSetTextAction())
        ports[0].performTextInput("8080")
        ports[1].performTextInput("localhost:22")
        compose.onNodeWithText("Start").assertIsNotEnabled()
        ports[1].performTextReplacement("65536")
        compose.onNodeWithText("Start").assertIsNotEnabled()
        ports[1].performTextReplacement("9090")
        compose.onNodeWithText("Start").assertIsEnabled()
        compose.onNodeWithText("Remote 127.0.0.1:8080 → phone 127.0.0.1:9090").assertExists()
        assertEquals(1, asks.size)
    }

    @Test
    fun aReverseForwardWithNoPortsSaysWhatIsMissing() {
        open("""{"listen":true}""")
        waitFor("Reverse Forward…")
        compose.onNodeWithText("Reverse Forward…").performScrollTo().performClick()
        waitFor("Enter the remote port and the port on this phone.")
        compose.onNodeWithText("Start").assertIsNotEnabled()
        val ports = compose.onAllNodes(hasSetTextAction())
        ports[1].performTextInput("9090")
        waitFor("Enter the remote port.")
        compose.onNodeWithText("Start").assertIsNotEnabled()
        ports[1].performTextReplacement("")
        waitFor("Enter the remote port and the port on this phone.")
        ports[0].performTextInput("8080")
        waitFor("Enter the port on this phone.")
        compose.onNodeWithText("Start").assertIsNotEnabled()
        ports[1].performTextInput("9090")
        compose.onAllNodesWithText("Enter the port on this phone.").assertCountEquals(0)
        compose.onAllNodesWithText("Enter the remote port.").assertCountEquals(0)
        compose.onNodeWithText("Start").assertIsEnabled()
    }

    @Test
    fun aSingleDownloadNeverExpandsAGlobOrNamesTheRoot() {
        for (path in listOf(
            "/",
            "~/",
            "~",
            "relative/file",
            "/folder/*",
            "~/a?",
            "/a[b]",
            "/dir/..",
            "/dir/.",
            "/dir/\nfile",
            "/dir/a\\b"
        )) {
            assertFalse(path, receivePath(path))
        }
        assertTrue(receivePath("~/a b/notes.txt"))
        assertTrue(receivePath("/reports"))
    }

    @Test
    fun newShellUsesTheExistingNewWindowOperationAndClosesThePanel() {
        open("""{"shell":true}""")
        waitFor("New Shell")
        compose.onNodeWithText("New Shell").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(
            listOf("""{"op":"newWindow","session":"s"}"""),
            ShadowVeloCore.commands.filter { "\"op\":\"newWindow\"" in it }
        )
        assertTrue(ShadowVeloCore.commands.none { "\"op\":\"newSession\"" in it })
        assertEquals(1, closed)
        assertEquals(1, asks.size)
    }

    @Test
    fun forwardPortForwardsOnlyTheFocusedAvailableShell() {
        val shell = "block:shell"
        val browser = "block:browser"
        open(
            """{"dial":true}""",
            shown = uiState(
                focused = shell,
                blocks = mapOf(shell to BlockInfo(), browser to BlockInfo(terminalApi = false))
            )
        )
        waitFor(ForwardPortCommand)
        compose.onNodeWithText(ForwardPortCommand).performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(listOf(shell), forwarded)
        assertEquals(1, closed)
        assertEquals(1, asks.size)
    }

    @Test
    fun forwardPortIsDisabledForAFocusedBrowserAndTakesNoAction() {
        val browser = "block:browser"
        val shell = "block:shell"
        open(
            """{"dial":true}""",
            shown = uiState(
                focused = browser,
                blocks = mapOf(browser to BlockInfo(terminalApi = false), shell to BlockInfo())
            )
        )
        waitFor(ForwardPortCommand)
        compose.onNodeWithText("Select a shell pane first", useUnmergedTree = true).assertExists()
        compose.onNodeWithText(ForwardPortCommand).performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText(ForwardPortCommand).performScrollTo().performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), forwarded)
        assertEquals(0, closed)
        assertEquals(1, asks.size)
    }

    @Test
    fun forwardPortIsDisabledForAnUnavailableShell() {
        val shell = "block:shell"
        open(
            """{"dial":true}""",
            shown = uiState(
                focused = shell,
                blocks = mapOf(shell to BlockInfo(unavailableReason = "The shell plugin stopped."))
            )
        )
        waitFor(ForwardPortCommand)
        compose.onNodeWithText(ForwardPortCommand).performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText(ForwardPortCommand).performScrollTo().performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), forwarded)
        assertEquals(0, closed)
    }

    @Test
    fun aShellOnlyServerOffersOnlyTheNewShellAction() {
        open("""{"shell":true}""")
        waitFor("New Shell")
        compose.onNodeWithText("New Shell").assertExists()
        compose.onNodeWithText("Open a tab").assertExists()
        for (label in listOf(
            "File Browser…",
            "Send to Remote…",
            "Save to This Device…",
            ForwardPortCommand,
            "Reverse Forward…",
            "Rex Audio…",
            "Setup Guide…"
        )) {
            compose.onNodeWithText(label).assertDoesNotExist()
        }
        compose.onNodeWithText("Session tools").assertDoesNotExist()
        compose.onNodeWithText("This server didn't list any supported blocks.").assertDoesNotExist()
    }

    @Test
    fun everyToolNamesItsWayAndTheGuideNamesItsSteps() {
        val shell = "block:shell"
        open(
            """{"shell":true,"browser":true,"send":true,"receive":true,"dial":true,"listen":true,"microphone":true,"speaker":true,"guide":true}""",
            shown = uiState(focused = shell, blocks = mapOf(shell to BlockInfo()))
        )
        waitFor("Setup Guide…")
        // A send and a forward each say which way things go, in the same words. A guide opens a dialog,
        // as every item that opens one does, and says what it is.
        compose.onAllNodesWithText("This phone to the remote", useUnmergedTree = true).assertCountEquals(2)
        compose.onAllNodesWithText("Remote to this phone", useUnmergedTree = true).assertCountEquals(2)
        compose.onNodeWithText("Velo's five steps, shared with every viewer", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Setup Guide", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun aServerWithoutBlocksSaysSo() {
        open("""{}""")
        waitFor("This server didn't list any supported blocks.")
        for (label in listOf(
            "New Shell",
            "File Browser…",
            ForwardPortCommand,
            "Reverse Forward…",
            "Rex Audio…",
            "Setup Guide…"
        )) {
            compose.onNodeWithText(label).assertDoesNotExist()
        }
    }

    @Test
    fun aReplacedScopeAtTheSameSessionExpiresThePanelAndSendsNothing() {
        val shell = "block:shell"
        open("""{"shell":true,"dial":true}""", shown = uiState(focused = shell, blocks = mapOf(shell to BlockInfo())))
        waitFor("New Shell")
        assertEquals(1, asks.size)
        ShadowVeloCore.rexScope = 20L
        compose.onNodeWithText("New Shell").performScrollTo().performClick()
        waitFor("connection changed")
        compose.waitForIdle()
        assertTrue(ShadowVeloCore.commands.none { "\"op\":\"newWindow\"" in it })
        assertEquals(emptyList<String>(), forwarded)
        assertEquals(0, closed)
        assertEquals(1, asks.size)
        compose.onNodeWithText(ForwardPortCommand).assertDoesNotExist()
        // Nothing can act on the old blocks: the list is not asked for again either.
        compose.onNodeWithText("Refresh").assertIsNotEnabled()
        compose.onNodeWithText("Refresh").performClick()
        waitFor("connection changed")
        assertEquals(1, asks.size)
        assertEquals(1, ShadowVeloCore.rexRuns.size)
    }

    @Test
    fun aReplacedScopeAtTheSameSessionExpiresForwardPortWithoutForwarding() {
        val shell = "block:shell"
        open("""{"shell":true,"dial":true}""", shown = uiState(focused = shell, blocks = mapOf(shell to BlockInfo())))
        waitFor(ForwardPortCommand)
        ShadowVeloCore.rexScope = 20L
        compose.onNodeWithText(ForwardPortCommand).performScrollTo().performClick()
        waitFor("connection changed")
        compose.waitForIdle()
        assertEquals(emptyList<String>(), forwarded)
        assertEquals(0, closed)
        assertEquals(1, asks.size)
        compose.onNodeWithText("New Shell").assertDoesNotExist()
        assertEquals(1, ShadowVeloCore.rexRuns.size)
    }

    @Test
    fun anInactivePanelSendsNothing() {
        val shell = "block:shell"
        open("""{"shell":true,"dial":true}""", shown = uiState(focused = shell, blocks = mapOf(shell to BlockInfo())))
        waitFor("New Shell")
        active = false
        compose.onNodeWithText("New Shell").performScrollTo().performClick()
        compose.onNodeWithText(ForwardPortCommand).performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(ShadowVeloCore.commands.none { "\"op\":\"newWindow\"" in it })
        assertEquals(emptyList<String>(), forwarded)
        assertEquals(0, closed)
        assertEquals(1, asks.size)
    }

    @Test
    fun forwardPortIsDisabledWithoutAFocusedPane() {
        open("""{"dial":true}""")
        waitFor(ForwardPortCommand)
        compose.onNodeWithText(ForwardPortCommand).performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText(ForwardPortCommand).performScrollTo().performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), forwarded)
        assertEquals(0, closed)
        assertEquals(1, asks.size)
    }

    @Test
    fun guideWithAnUnknownStepOffersStartOverAndSendsTheFirstStep() {
        open("""{"guide":true}""", hold = { _, request -> "\"action\":\"guide\"" in request })
        waitFor("Setup Guide")
        ShadowVeloCore.rexStatus = { _ -> """{"ready":true,"generation":7,"step":"mystery"}""" }
        compose.onNodeWithText("Setup Guide…").performScrollTo().performClick()
        waitFor("Another client selected a step Velo doesn't recognize")
        compose.waitUntil(5000) {
            shadowOf(Looper.getMainLooper()).idle()
            asks.any { "\"action\":\"guide\"" in it } && ShadowVeloCore.rexRuns.any { "\"action\":\"guide\"" in it.third }
        }
        val token = ShadowVeloCore.rexRuns.single { "\"action\":\"guide\"" in it.third }.first
        assertEquals("s:{\"action\":\"guide\"}", asks.last())
        compose.onNodeWithText("Start over").assertIsEnabled()
        compose.onNodeWithText("Next").assertDoesNotExist()
        compose.onNodeWithText("Done").assertDoesNotExist()
        compose.onNodeWithText("Start over").performClick()
        compose.waitForIdle()
        assertEquals(listOf(Triple(token, 7L, "")), ShadowVeloCore.rexSteps)
        compose.onNodeWithText("Back").performClick()
        compose.waitUntil(5000) {
            shadowOf(Looper.getMainLooper()).idle()
            ShadowVeloCore.rexRuns.size == 2 && ShadowVeloCore.rexRunning.isEmpty()
        }
    }

    @Test
    fun aReplacedScopeStopsTheGuideFromChangingItsStep() {
        open("""{"guide":true}""", hold = { _, request -> "\"action\":\"guide\"" in request })
        waitFor("Setup Guide")
        ShadowVeloCore.rexStatus = { _ -> """{"ready":true,"generation":4,"step":"tabs"}""" }
        compose.onNodeWithText("Setup Guide…").performScrollTo().performClick()
        waitFor("2 of 5 · Use your existing session")
        compose.waitUntil(5000) {
            shadowOf(Looper.getMainLooper()).idle()
            ShadowVeloCore.rexRuns.size == 2
        }
        ShadowVeloCore.rexScope = 20L
        compose.onNodeWithText("Next").performClick()
        waitFor("connection changed")
        compose.waitForIdle()
        assertTrue(ShadowVeloCore.rexSteps.isEmpty())
        // Leaving is the way back to the list, as on the other pages, and no step can be changed from here.
        assertSaidFirst(rexFailure("TargetChanged"), "Back")
        compose.onNodeWithText("Close").assertDoesNotExist()
        compose.onAllNodesWithText("Changing steps updates this guide for everyone viewing it.").assertCountEquals(0)
        compose.onNodeWithText("Back").performClick()
        compose.waitUntil(5000) {
            shadowOf(Looper.getMainLooper()).idle()
            ShadowVeloCore.rexRuns.size == 2 && ShadowVeloCore.rexRunning.isEmpty()
        }
    }

    @Test
    fun theWayBackInTheGuideSendsThePreviousStep() {
        open("""{"guide":true}""", hold = { _, request -> "\"action\":\"guide\"" in request })
        waitFor("Setup Guide")
        ShadowVeloCore.rexStatus = { _ -> """{"ready":true,"generation":4,"step":"tabs"}""" }
        compose.onNodeWithText("Setup Guide…").performScrollTo().performClick()
        waitFor("2 of 5 · Use your existing session")
        compose.waitUntil(5000) {
            shadowOf(Looper.getMainLooper()).idle()
            ShadowVeloCore.rexRuns.size == 2
        }
        compose.onNodeWithText("Previous step").performScrollTo().performClick()
        compose.waitForIdle()
        val token = ShadowVeloCore.rexRuns.last { "\"action\":\"guide\"" in it.third }.first
        assertEquals(listOf(Triple(token, 4L, "")), ShadowVeloCore.rexSteps)
    }

    @Test
    fun aForwardIsNamedAsTheRemotesAboveItsRow() {
        open("""{"shell":true}""", uiState().copy(forwards = listOf(ForwardInfo("block:t", "127.0.0.1", 3000, 3000))))
        waitFor("Forwards to this remote, from any of its sessions")
        compose.onNodeWithText("Stop forwarding port 3000").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aRefusedForwardIsNoLongerMentionedOnceAPortIsCorrected() {
        open("""{"listen":true}""")
        waitFor("Reverse Forward…")
        compose.onNodeWithText("Reverse Forward…").performScrollTo().performClick()
        val ports = compose.onAllNodes(hasSetTextAction())
        ports[0].performTextInput("8080")
        ports[1].performTextInput("9090")
        compose.onNodeWithText("Start").performClick()
        waitFor("server refused")
        // The refusal was of these two ports. A corrected one is another request, which the old refusal doesn't name.
        compose.onAllNodes(hasSetTextAction())[1].performTextReplacement("9091")
        compose.onAllNodesWithText("The server refused the request. Check the path, port or permissions.")
            .assertCountEquals(0)
        compose.onNodeWithText("Start").assertIsEnabled()
        // The remote port is corrected the same way: a second refusal of the first pair is not left under it.
        compose.onNodeWithText("Start").performClick()
        waitFor("server refused")
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("8081")
        compose.onAllNodesWithText("The server refused the request. Check the path, port or permissions.")
            .assertCountEquals(0)
        compose.onNodeWithText("Start").assertIsEnabled()
    }

    @Test
    fun aStartTappedOnAReplacedScopeDisablesStartAndSaysSoFirst() {
        open("""{"listen":true}""")
        waitFor("Reverse Forward…")
        compose.onNodeWithText("Reverse Forward…").performScrollTo().performClick()
        val ports = compose.onAllNodes(hasSetTextAction())
        ports[0].performTextInput("8080")
        ports[1].performTextInput("9090")
        compose.onNodeWithText("Start").assertIsEnabled()
        // The remote replaced its blocks while the ports stood here, and nothing has redrawn the page.
        ShadowVeloCore.rexScope = 20L
        compose.onNodeWithText("Start").performClick()
        waitFor("connection changed")
        // The ports are still there to read, but the fields take nothing more and Start could not run them.
        compose.onNodeWithText("Start").assertIsNotEnabled()
        fieldOff("reverse-remote").assertCountEquals(1)
        fieldOff("reverse-phone").assertCountEquals(1)
        compose.onAllNodesWithText("Remote 127.0.0.1:8080 → phone 127.0.0.1:9090").assertCountEquals(0)
        assertSaidFirst(
            rexFailure("TargetChanged"),
            "Any program on the remote can reach this phone port until you stop or leave this dialog. Only forward a service you trust."
        )
        assertEquals(1, asks.size)
    }

    @Test
    fun aForwardCutByAReplacedScopeCannotBeStartedAgainFromThisDialog() {
        open("""{"listen":true}""", hold = { _, request -> "\"action\":\"listen\"" in request })
        ShadowVeloCore.rexStatus = { _ -> """{"ready":true}""" }
        waitFor("Reverse Forward…")
        compose.onNodeWithText("Reverse Forward…").performScrollTo().performClick()
        val ports = compose.onAllNodes(hasSetTextAction())
        ports[0].performTextInput("8080")
        ports[1].performTextInput("9090")
        compose.onNodeWithText("Start").performClick()
        waitFor("Forwarding · 0 active · 0 failed")
        // The forward's run stays held over the scope going, as one whose worker is slow to return is: the
        // action's own watch is the first to find the scope gone.
        ShadowVeloCore.rexScopeEndsHeld = false
        ShadowVeloCore.rexScope = 20L
        waitFor("connection changed")
        compose.onNodeWithText("Start").assertIsNotEnabled()
        compose.onAllNodesWithText("Remote 127.0.0.1:8080 → phone 127.0.0.1:9090").assertCountEquals(0)
        compose.onNodeWithText("Back").performClick()
        waitFor("Rex Blocks")
        compose.waitUntil(5000) {
            shadowOf(Looper.getMainLooper()).idle()
            ShadowVeloCore.rexRunning.isEmpty()
        }
        assertEquals(listOf("s:{\"action\":\"listen\",\"remote\":8080,\"phone\":9090}"), asks.drop(1))
    }

    @Test
    fun aBrowserOnAReplacedScopeSaysSoAndDisablesOpen() {
        open("""{"browser":true}""")
        waitFor("File Browser…")
        compose.onNodeWithText("File Browser…").performScrollTo().performClick()
        compose.onNodeWithText("Open").assertIsEnabled()
        fieldOff("browser-path").assertCountEquals(0)
        // The remote replaced its blocks while the page was open, and nothing has redrawn it.
        ShadowVeloCore.rexScope = 20L
        compose.onNodeWithText("Open").performClick()
        waitFor("connection changed")
        compose.onNodeWithText("Open").assertIsNotEnabled()
        // What is typed here could not open anything: the field takes none.
        fieldOff("browser-path").assertCountEquals(1)
        // The page says so first, and no longer explains a step that cannot be started on it.
        assertTrue(
            "said first",
            compose.onNodeWithText(rexFailure("TargetChanged")).getBoundsInRoot().bottom <=
                    compose.onNodeWithTag("browser-path-input", useUnmergedTree = true).getBoundsInRoot().top
        )
        assertSaidFirst(rexFailure("TargetChanged"), "Open")
        // The field keeps its name: a page that can open nothing is told to fix nothing.
        compose.onNodeWithTag("browser-path-caption:Starting folder", useUnmergedTree = true).assertExists()
        compose.onAllNodesWithText(
            "Browse with the arrow keys and Enter. Enter is on the on-screen keyboard. Open it with the keyboard icon at the bottom of the right rail."
        ).assertCountEquals(0)
        assertEquals(1, asks.size)
    }

    @Test
    fun aReverseForwardOnAReplacedScopeSaysOnlyThat() {
        open("""{"listen":true}""")
        waitFor("Reverse Forward…")
        compose.onNodeWithText("Reverse Forward…").performScrollTo().performClick()
        compose.onAllNodesWithText("Enter the remote port and the port on this phone.")[0].assertExists()
        ShadowVeloCore.rexScope = 20L
        compose.onNodeWithText("Back").performClick()
        waitFor("Rex Blocks")
        compose.onNodeWithText("Reverse Forward…").performScrollTo().performClick()
        waitFor("connection changed")
        // What is missing no longer matters: nothing can be started on this page.
        compose.onAllNodesWithText("Enter the remote port and the port on this phone.").assertCountEquals(0)
        compose.onNodeWithText("Start").assertIsNotEnabled()
        compose.onNodeWithText("Back").assertIsEnabled()
        fieldOff("reverse-remote").assertCountEquals(1)
        fieldOff("reverse-phone").assertCountEquals(1)
        // The page says so first, and its fields keep their names.
        assertSaidFirst(rexFailure("TargetChanged"), "Start")
        compose.onNodeWithTag("reverse-remote-caption:Remote port", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("reverse-phone-caption:Port on this phone", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aGuideOnAReplacedScopeDisablesItsStepsBeforeItsWatchNotices() {
        var looks = 0
        open("""{"guide":true}""", hold = { _, request -> "\"action\":\"guide\"" in request })
        waitFor("Setup Guide")
        ShadowVeloCore.rexStatus = { _ -> looks++; """{"ready":true,"generation":4,"step":"tabs"}""" }
        // The guide's run stays held over the scope going, as one whose worker is slow to return is: nothing
        // has told the page yet, and a tap is the first to find the scope gone.
        ShadowVeloCore.rexScopeEndsHeld = false
        compose.onNodeWithText("Setup Guide…").performScrollTo().performClick()
        waitFor("2 of 5 · Use your existing session")
        compose.waitUntil(5000) {
            shadowOf(Looper.getMainLooper()).idle()
            ShadowVeloCore.rexRuns.size == 2
        }
        // A running action's watch looks every 200 ms. The clock is held from just after a look, so the scope
        // can go and a tap find it gone before the next.
        compose.mainClock.autoAdvance = false
        try {
            val looked = looks
            repeat(40) { if (looks == looked) compose.mainClock.advanceTimeByFrame() }
            assertTrue("the guide's watch looked again", looks > looked)
            ShadowVeloCore.rexScope = 20L
            compose.onNodeWithText("Next").performSemanticsAction(SemanticsActions.OnClick)
            // The tap's word and the scope's end are drawn as the next frames come: in one, or in the one after,
            // when the look's own answer is still on its way to the main thread. Ten frames stay short of the
            // watch's next look, which is checked below.
            val lookedAtTap = looks
            for (frame in 0 until 10) {
                compose.mainClock.advanceTimeByFrame()
                shadowOf(Looper.getMainLooper()).idle()
                if (compose.onNodeWithText("Next")
                        .fetchSemanticsNode().config.contains(SemanticsProperties.Disabled)
                ) break
            }
            assertTrue("the watch looked again before the tap's word was drawn", looks == lookedAtTap)
            compose.onNodeWithText("Next").assertIsNotEnabled()
            compose.onNodeWithText("Previous step").assertIsNotEnabled()
            assertSaidFirst(rexFailure("TargetChanged"), "2 of 5 · Use your existing session")
            assertTrue(ShadowVeloCore.rexSteps.isEmpty())
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithText("Close").assertDoesNotExist()
        compose.onAllNodesWithText("Changing steps updates this guide for everyone viewing it.").assertCountEquals(0)
        compose.onNodeWithText("Back").performClick()
        compose.waitUntil(5000) {
            shadowOf(Looper.getMainLooper()).idle()
            ShadowVeloCore.rexRuns.size == 2 && ShadowVeloCore.rexRunning.isEmpty()
        }
    }

    @Test
    fun aPermissionAnswerForAReplacedScopeStartsNoMicrophone() {
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        open("""{"microphone":true}""")
        waitFor("Rex Audio…")
        compose.onNodeWithText("Rex Audio…").performScrollTo().performClick()
        compose.onNodeWithText("Start microphone").performScrollTo().performClick()
        // Android's question is up, and the remote replaced its blocks behind it.
        ShadowVeloCore.rexScope = 20L
        compose.runOnIdle {
            val host = shadowOf(activity)
            val question = host.nextStartedActivityForResult
            assertEquals("android.content.pm.action.REQUEST_PERMISSIONS", question.intent.action)
            host.receiveResult(question.intent, Activity.RESULT_OK, null)
        }
        // Granted, and worth nothing on this scope: it is said to be replaced first, and Start stays off.
        compose.onNodeWithText("Start microphone").assertIsNotEnabled()
        compose.onAllNodesWithText("Permission granted", substring = true).assertCountEquals(0)
        // Nothing is sent from this page, so the warning about what is sent is not made here.
        compose.onAllNodesWithText("The speaker keeps playing after you leave this page", substring = true)
            .assertCountEquals(0)
        assertSaidFirst(
            rexFailure("TargetChanged"), "Start microphone"
        )
        assertEquals(1, asks.size)
    }

    @Test
    fun aSpeakerKeepsPlayingOnAScopeThatWentAndItsPageStopsItOnTheWord() {
        open("""{"speaker":true}""", hold = { _, request -> "\"action\":\"speaker\"" in request })
        // Speaker only and never ready: no device opens.
        ShadowVeloCore.rexStatus = { _ -> """{"ready":false}""" }
        waitFor("Rex Audio…")
        compose.onNodeWithText("Rex Audio…").performScrollTo().performClick()
        compose.onNodeWithText("Start speaker").performScrollTo().performClick()
        waitFor("Connecting to Rex speaker…")
        compose.waitUntil(5000) {
            shadowOf(Looper.getMainLooper()).idle()
            ShadowVeloCore.rexRuns.size == 2
        }
        // Another session is shown: the dialog's scope is replaced, and the core keeps a running audio stream.
        ShadowVeloCore.rexScope = 20L
        compose.waitForIdle()
        compose.onNodeWithText("Stop speaker").assertIsEnabled()
        assertEquals(1, ShadowVeloCore.rexRunning.size)
        compose.onNodeWithText("Stop speaker").performScrollTo().performClick()
        compose.waitUntil(5000) {
            shadowOf(Looper.getMainLooper()).idle()
            ShadowVeloCore.rexRunning.isEmpty()
        }
        waitFor("Start speaker")
        // The replaced scope starts nothing more from this dialog, and says why first.
        compose.onNodeWithText("Start speaker").performScrollTo().performClick()
        waitFor("connection changed")
        compose.onNodeWithText("Start speaker").assertIsNotEnabled()
        compose.onAllNodesWithText("The speaker keeps playing after you leave this page", substring = true)
            .assertCountEquals(0)
        assertSaidFirst(rexFailure("TargetChanged"), "Start speaker")
        assertEquals(listOf("s:{\"action\":\"speaker\"}"), asks.drop(1))
    }

    @Test
    fun aStartingFolderIsRefusedForItsOwnReason() {
        // What may be opened: from the root or from home, with no trailing slash but the home folder's own.
        for (allowed in listOf("", "~", "~/", "/", "~/project", "/var/log")) assertNull(
            allowed,
            browserProblem(allowed)
        )
        for ((folder, reason) in listOf(
            "project" to "Start with / or ~/.",
            "./project" to "Start with / or ~/.",
            "~user/project" to "Start with / or ~/.",
            "/project/" to "Omit the trailing slash.",
            "/var/\u0001log" to "Remove control characters from the folder path.",
            "/" + "a".repeat(4096) to "The folder path is too long."
        )) assertEquals(folder, reason, browserProblem(folder))
    }

    @Test
    fun aRefusedFolderIsNamedOnceInPlaceOfItsLabelAndAGivenRefusalGoesWhenTheFolderIsChanged() {
        open("""{"browser":true}""")
        waitFor("File Browser…")
        compose.onNodeWithText("File Browser…").performScrollTo().performClick()
        val field = compose.onAllNodes(hasSetTextAction())[0]
        field.performTextInput("/tmp/")
        // The reason stands where the label stood, in the field's own red, and nowhere else.
        compose.onNodeWithTag("browser-path-caption:Omit the trailing slash.", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("browser-path-caption:Starting folder", useUnmergedTree = true).assertDoesNotExist()
        compose.onAllNodesWithText("Omit the trailing slash.").assertCountEquals(0)
        field.assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, "Omit the trailing slash."))
        compose.onNodeWithText("Open").assertIsNotEnabled()
        field.performTextReplacement("/tmp")
        compose.onNodeWithTag("browser-path-caption:Starting folder", useUnmergedTree = true).assertExists()
        // A folder the server refuses is said once. Another folder is another request, which that refusal
        // does not name: the help stands again.
        compose.onNodeWithText("Open").performClick()
        waitFor("server refused")
        compose.onAllNodesWithText("The server refused the request. Check the path, port or permissions.")[0].assertExists()
        field.performTextReplacement("/var")
        compose.onAllNodesWithText("The server refused the request", substring = true).assertCountEquals(0)
    }

    @Test
    fun aRefusedPortIsNamedOnceInPlaceOfItsLabel() {
        open("""{"listen":true}""")
        waitFor("Reverse Forward…")
        compose.onNodeWithText("Reverse Forward…").performScrollTo().performClick()
        val remote = compose.onAllNodes(hasSetTextAction())[0]
        remote.performTextInput("99999")
        compose.onNodeWithTag("reverse-remote-caption:Enter a port from 1 to 65535.", useUnmergedTree = true)
            .assertExists()
        compose.onNodeWithTag("reverse-remote-caption:Remote port", useUnmergedTree = true).assertDoesNotExist()
        compose.onAllNodesWithText(PortRangeText).assertCountEquals(0)
        remote.assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, PortRangeText))
        compose.onNodeWithText("Start").assertIsNotEnabled()
        // Another port is another request: the field keeps its name again.
        remote.performTextReplacement("8080")
        compose.onNodeWithTag("reverse-remote-caption:Remote port", useUnmergedTree = true).assertExists()
        remote.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Error))
    }

    /**
     * Holds the clock from just after the running action's watch looked. The watch waits in frames, 200 ms
     * of them for a ready stream, so the clock is moved a frame at a time until it looked: its next look
     * is a dozen frames away.
     */
    private fun holdAfterALook(looks: () -> Int) {
        compose.mainClock.autoAdvance = false
        val seen = looks()
        repeat(60) { if (looks() == seen) compose.mainClock.advanceTimeByFrame() }
        assertTrue("the watch looked again", looks() > seen)
    }

    /**
     * Gives the main thread its turn and a frame, until the page shows that the run the core ended has
     * ended: at most [frames] frames, fewer than the watch's wait from the look the test holds after. The
     * worker posts its answer to the main thread once it has returned.
     */
    private fun drawEnded(frames: Int, ended: () -> Boolean) {
        repeat(frames) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.mainClock.advanceTimeByFrame()
            if (ended()) return
        }
        fail("the ended run's answer did not reach the page")
    }

    @Test
    fun aReverseForwardTheCoreEndedOnAReplacedScopeMakesItsPageSaySoWithoutATapOrAWatch() {
        var looks = 0
        open("""{"listen":true}""", hold = { _, request -> "\"action\":\"listen\"" in request })
        ShadowVeloCore.rexStatus = { _ -> looks++; """{"ready":true}""" }
        waitFor("Reverse Forward…")
        compose.onNodeWithText("Reverse Forward…").performScrollTo().performClick()
        val ports = compose.onAllNodes(hasSetTextAction())
        ports[0].performTextInput("8080")
        ports[1].performTextInput("9090")
        compose.onNodeWithText("Start").performClick()
        waitFor("Forwarding · 0 active · 0 failed")
        // The core ends a run on its scope going. Its answer is what reaches the page: no tap is made, and
        // the watch has not looked again.
        holdAfterALook { looks }
        val seen = looks
        try {
            ShadowVeloCore.rexScope = 20L
            compose.waitUntil(5000) { shadowOf(Looper.getMainLooper()).idle(); ShadowVeloCore.rexRunning.isEmpty() }
            drawEnded(8) {
                compose.onAllNodesWithText("Stop").fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()
            }
            // The watch never looked between the scope going and the page saying so.
            assertEquals(seen, looks)
            compose.onNodeWithText("Start").assertIsNotEnabled()
            compose.onAllNodesWithText("Remote 127.0.0.1:8080 → phone 127.0.0.1:9090").assertCountEquals(0)
            assertSaidFirst(
                rexFailure("TargetChanged"),
                "Any program on the remote can reach this phone port until you stop or leave this dialog. Only forward a service you trust."
            )
            fieldOff("reverse-remote").assertCountEquals(1)
            fieldOff("reverse-phone").assertCountEquals(1)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithText("Back").performClick()
        waitFor("Rex Blocks")
    }

    @Test
    fun aSpeakerTheRemoteTookOverSaysSoAndItsPageCanStartAgain() {
        open("""{"speaker":true}""", hold = { _, request -> "\"action\":\"speaker\"" in request })
        // Never ready: no device opens.
        ShadowVeloCore.rexStatus = { _ -> """{"ready":false}""" }
        waitFor("Rex Audio…")
        compose.onNodeWithText("Rex Audio…").performScrollTo().performClick()
        compose.onNodeWithText("Start speaker").performScrollTo().performClick()
        waitFor("Connecting to Rex speaker…")
        compose.waitUntil(5000) { shadowOf(Looper.getMainLooper()).idle(); ShadowVeloCore.rexRuns.size == 2 }
        // The worker answers NotOwner by itself: another client took the block.
        ShadowVeloCore.endRexHolds("""{"code":"NotOwner"}""")
        waitFor("took control")
        compose.waitForIdle()
        compose.onNodeWithText("Stop speaker").assertDoesNotExist()
        compose.onNodeWithText("Start speaker").assertIsEnabled()
        compose.onAllNodesWithText("The speaker keeps playing after you leave this page", substring = true)
            .assertCountEquals(1)
        assertEquals(listOf("s:{\"action\":\"speaker\"}"), asks.drop(1))
    }

    /** The compose rule's host, where Android's answer to a permission question is delivered. */
    private lateinit var activity: Activity
    private tailrec fun Context.activity(): Activity =
        this as? Activity ?: (this as ContextWrapper).baseContext.activity()

    /** The parts of the field whose tag prefix [tag] is given that are switched off, so that they take no input. */
    private fun fieldOff(tag: String) = compose.onAllNodes(
        hasAnyAncestor(hasTestTag("$tag-field")) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Disabled),
        useUnmergedTree = true,
    )

    /** The words that are drawn, in the order a reader meets them from the top. */
    private fun words() =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
            .map { it.config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString() }

    /** That [note] is drawn before each of [later]: a page whose scope was replaced says so before anything else. */
    private fun assertSaidFirst(note: String, vararg later: String) {
        val order = words()
        fun place(text: String) = order.indexOfFirst { it.startsWith(text) }
        for (text in later) assertTrue(
            "'$note' before '$text', in $order",
            place(note) in 0 until place(text)
        )
    }
}
