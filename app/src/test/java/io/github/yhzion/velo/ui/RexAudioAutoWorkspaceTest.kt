package io.github.yhzion.velo.ui

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.AppController
import io.github.yhzion.velo.FakeKeySoundCore
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.PaneNotificationLaunches
import io.github.yhzion.velo.core.BlockInfo
import io.github.yhzion.velo.core.LayoutNode
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.core.WindowInfo
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.fidelity.publish
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloTheme
import java.time.Duration
import org.junit.Before
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The workspace itself opens Rex audio for the shown session and asks for this phone's microphone there (#1276), for a
 * person who turned the switches on (#1289).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h894dp-420dpi", shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class RexAudioAutoWorkspaceTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    @Before
    fun reset() {
        ShadowVeloCore.resetRex()
    }

    @After
    fun noStreamsRemain() {
        // A worker of this test that has not entered its block yet would enter it in the next test's stand-ins.
        val end = System.currentTimeMillis() + 15_000
        while (!ShadowVeloCore.settled() && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        ShadowVeloCore.commands.clear()
    }

    /**
     * Runs [test] with the workspace of a connected remote on screen, whose server has the control API [revision]. Both
     * switches are on, or with [switchesOn] false the settings are untouched, as on a fresh install.
     */
    private fun inWorkspace(
        revision: Long = 57,
        switchesOn: Boolean = true,
        test: (AppController, HostConnection) -> Unit
    ) {
        val app = AppController(
            ApplicationProvider.getApplicationContext<Application>(),
            FakeRailRules(),
            FakeRailTapJudges()::make,
            FakeRailShake(),
            FakeKeySoundCore(),
            FakeGlobalTabRules()
        )
        try {
            if (switchesOn) {
                app.settings.saveOfferSpeaker(true)
                app.settings.saveOfferMicrophone(true)
            }
            app.addRemote("one", "https://one.example.ts.net")
            val remote = app.rows.single()
            val conn = checkNotNull(app.connectionOf(remote))
            app.activate(remote.url)
            conn.publish(
                UiState(
                    status = "connected", server = "one", session = "s", window = "w", focused = "b",
                    sessions = listOf(SessionInfo("s", "build")),
                    windows = listOf(WindowInfo("w", layout = LayoutNode(block = "b"))),
                    blocks = mapOf("b" to BlockInfo(program = "zsh")), controlApiRevision = revision,
                )
            )
            app.resumedActivities = 1
            compose.setContent {
                val ctx = LocalContext.current
                CompositionLocalProvider(
                    LocalRemoteIconRules provides FakeRemoteIconRules.Plain,
                    LocalRemoteTapRules provides FakeRemoteTapRules(),
                    LocalReorderRules provides FakeReorderRules(),
                    LocalKeyLayoutRules provides UneditedKeyLayoutRules(),
                ) {
                    VeloTheme(UiSize.Medium) {
                        Workspace(
                            app,
                            conn,
                            remember { TerminalInputView(ctx) },
                            FoldInfo(),
                            null,
                            remember { PaneNotificationLaunches() },
                            settingsOpen = false,
                            onSettings = {},
                            onTailscale = {})
                    }
                }
            }
            test(app, conn)
        } finally {
            app.destroy()
        }
    }

    /** The remote keeps each audio stream open until this phone ends it. */
    private fun holdStreams() {
        ShadowVeloCore.rexHold = { _, request ->
            request.contains("\"action\":\"speaker\"") || request.contains("\"action\":\"microphone\"")
        }
    }

    /** A program on the remote records from Rex Microphone, and none plays. */
    private fun recordOnRemote() {
        ShadowVeloCore.rexStatus = { token ->
            val microphone = ShadowVeloCore.rexRuns.any { it.first == token && it.third.contains("microphone") }
            if (microphone) """{"ready":true,"active":true}""" else """{"ready":true}"""
        }
    }

    /** Sound arrives from the remote. */
    private fun soundFromRemote() {
        ShadowVeloCore.rexPcmAnswer = { capture, data -> if (capture) 0 else { data.fill(7); 3840 } }
    }

    private fun pass(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(10_000) {
        pass(200)
        condition()
    }

    private fun shown(text: String) =
        compose.onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

    /** How many streams of [device], "speaker" or "microphone", this phone opened. */
    private fun starts(device: String) = ShadowVeloCore.rexRuns.count { it.third.contains("\"action\":\"$device\"") }

    /** When the main thread is woken next: zero with no timer left. */
    private fun nextWake(): Duration = shadowOf(Looper.getMainLooper()).nextScheduledTaskTime

    /** Whether the audio service's own timer waits to run. Velo has other timers while it is on screen, such as the key sounds'. */
    private fun audioTimerWaits(): Boolean {
        var waits = false
        Looper.getMainLooper().dump({ line -> if ("rexAudioTick" in line) waits = true }, "")
        return waits
    }

    @Test
    fun aProgramRecordingOnTheRemoteAsksForThisPhonesMicrophoneInTheWorkspace() {
        holdStreams()
        recordOnRemote()
        inWorkspace { _, _ ->
            waitFor { shown("Send microphone?") }
            compose.onNodeWithText("Send microphone?").assertExists()
            compose.onNodeWithText("Send microphone").assertExists()
        }
    }

    @Test
    fun aProgramPlayingOnTheRemoteAsksForThisPhonesSpeakerInTheWorkspace() {
        holdStreams()
        // The remote says no program plays: sound arriving is what tells this phone a program is playing.
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        soundFromRemote()
        inWorkspace { _, _ ->
            waitFor { shown("Play sound?") }
            compose.onNodeWithText("Play sound?").assertExists()
            compose.onNodeWithText("Play sound").assertExists()
            compose.onNodeWithText("Send microphone?").assertDoesNotExist()
        }
    }

    @Test
    fun aFreshInstallServesNoAudioAndAsksNothing() {
        holdStreams()
        // Programs on the remote record and play sound at once.
        ShadowVeloCore.rexStatus = { """{"ready":true,"active":true}""" }
        soundFromRemote()
        inWorkspace(switchesOn = false) { _, _ ->
            compose.waitForIdle()
            pass(2_000)
            // With nothing to serve, the service's timer does not wake the main thread.
            assertFalse(audioTimerWaits())
            assertEquals(0, ShadowVeloCore.rexRuns.size)
            assertFalse(shown("Play sound?"))
            assertFalse(shown("Send microphone?"))
        }
    }

    @Test
    fun aSwitchOpensTheStreamOfItsOwnDeviceOnScreenAndEndsItWhenTurnedOff() {
        holdStreams()
        ShadowVeloCore.rexStatus = { """{"ready":true}""" }
        inWorkspace(switchesOn = false) { app, _ ->
            compose.waitForIdle()
            pass(2_000)
            assertEquals(0, ShadowVeloCore.rexRuns.size)
            val switches = listOf<Pair<String, (Boolean) -> Unit>>(
                "speaker" to { on -> app.settings.saveOfferSpeaker(on) },
                "microphone" to { on -> app.settings.saveOfferMicrophone(on) },
            )
            for ((device, turn) in switches) {
                val before = ShadowVeloCore.rexRuns.size
                turn(true)
                compose.waitForIdle()
                waitFor { starts(device) == 1 }
                pass(2_000)
                // The other device's switch is off: this stream is the only one opened.
                assertEquals(before + 1, ShadowVeloCore.rexRuns.size)
                assertEquals(1, ShadowVeloCore.rexRunning.size)
                assertTrue(audioTimerWaits())

                turn(false)
                waitFor { ShadowVeloCore.rexRunning.isEmpty() }
                // Once the stream's end is read, the timer rests again and opens no other.
                waitFor { !audioTimerWaits() }
                assertEquals(before + 1, ShadowVeloCore.rexRuns.size)
            }
        }
    }

    @Test
    fun anOlderServerGetsNoAutomaticAudioStreams() {
        holdStreams()
        inWorkspace(revision = 39) { _, _ ->
            pass(600)
            compose.waitForIdle()
            assertEquals(0, starts("speaker"))
            assertEquals(0, starts("microphone"))
            assertFalse(shown("Send microphone?"))
        }
    }

    @Test
    fun theServiceRestartsWhenVeloComesBackToItsScreen() {
        holdStreams()
        recordOnRemote()
        inWorkspace { app, _ ->
            waitFor { shown("Send microphone?") }
            val streams = ShadowVeloCore.rexRuns.size
            assertEquals(2, streams)

            // Velo leaves the screen: its streams end, and nothing is opened while it is away.
            app.resumedActivities = 0
            val lifecycle = compose.activity.lifecycle as LifecycleRegistry
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            waitFor { ShadowVeloCore.rexRunning.isEmpty() }
            pass(2_000)
            assertEquals(streams, ShadowVeloCore.rexRuns.size)
            // The service's own timer rests as well: nothing of it is left waiting to wake the main thread.
            assertEquals(Duration.ZERO, nextWake())

            // Velo comes back: the streams open again, and the question with them.
            app.resumedActivities = 1
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            waitFor { shown("Send microphone?") }
            assertEquals(streams + 2, ShadowVeloCore.rexRuns.size)
        }
    }

    @Test
    fun aDeviceAnotherClientHeldIsAskedForAgainWhenVeloComesBack() {
        // The remote ends the speaker stream at once: another client holds that block.
        ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
        ShadowVeloCore.rexReply = { _, request ->
            if (request.contains("\"action\":\"speaker\"")) """{"code":"NotOwner"}""" else null
        }
        inWorkspace { app, conn ->
            waitFor { starts("speaker") == 1 }
            // In the same session the block is not taken back, however long passes.
            pass(2_000)
            assertEquals(1, starts("speaker"))

            // Velo leaves the screen and comes back: the speaker is asked for again.
            val lifecycle = compose.activity.lifecycle as LifecycleRegistry
            app.resumedActivities = 0
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            pass(1_000)
            // Away or not, the block is not taken back in this session, and the person was told who holds it.
            assertEquals(1, starts("speaker"))
            assertEquals("Another device took over Rex Speaker on one. Velo serves it again when you come back or switch session.", conn.error)
            app.resumedActivities = 1
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            waitFor { starts("speaker") == 2 }
            assertEquals(2, starts("speaker"))
        }
    }
}
