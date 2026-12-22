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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The workspace itself opens Rex audio for the shown session and asks for this phone's microphone there (#1276). */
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

    @Test
    fun aProgramRecordingOnTheRemoteAsksForThisPhonesMicrophoneInTheWorkspace() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val app = AppController(
            context,
            FakeRailRules(),
            FakeRailTapJudges()::make,
            FakeRailShake(),
            FakeKeySoundCore(),
            FakeGlobalTabRules()
        )
        try {
            app.addRemote("one", "https://one.example.ts.net")
            val remote = app.rows.single()
            val conn = checkNotNull(app.connectionOf(remote))
            app.activate(remote.url)
            conn.publish(
                UiState(
                    status = "connected", server = "one", session = "s", window = "w", focused = "b",
                    sessions = listOf(SessionInfo("s", "build")),
                    windows = listOf(WindowInfo("w", layout = LayoutNode(block = "b"))),
                    blocks = mapOf("b" to BlockInfo(program = "zsh")), controlApiRevision = 57,
                )
            )
            app.resumedActivities = 1
            ShadowVeloCore.rexHold = { _, request ->
                request.contains("\"action\":\"speaker\"") || request.contains("\"action\":\"microphone\"")
            }
            ShadowVeloCore.rexStatus = { token ->
                val microphone = ShadowVeloCore.rexRuns.any { it.first == token && it.third.contains("microphone") }
                if (microphone) """{"ready":true,"active":true}""" else """{"ready":true}"""
            }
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
            compose.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
                compose.onAllNodesWithText("Send microphone?").fetchSemanticsNodes(atLeastOneRootRequired = false)
                    .isNotEmpty()
            }
            compose.onNodeWithText("Send microphone?").assertExists()
            compose.onNodeWithText("Send microphone").assertExists()
        } finally {
            app.destroy()
        }
    }

    @Test
    fun aProgramPlayingOnTheRemoteAsksForThisPhonesSpeakerInTheWorkspace() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val app = AppController(
            context,
            FakeRailRules(),
            FakeRailTapJudges()::make,
            FakeRailShake(),
            FakeKeySoundCore(),
            FakeGlobalTabRules()
        )
        try {
            app.addRemote("one", "https://one.example.ts.net")
            val remote = app.rows.single()
            val conn = checkNotNull(app.connectionOf(remote))
            app.activate(remote.url)
            conn.publish(
                UiState(
                    status = "connected", server = "one", session = "s", window = "w", focused = "b",
                    sessions = listOf(SessionInfo("s", "build")),
                    windows = listOf(WindowInfo("w", layout = LayoutNode(block = "b"))),
                    blocks = mapOf("b" to BlockInfo(program = "zsh")), controlApiRevision = 57,
                )
            )
            app.resumedActivities = 1
            ShadowVeloCore.rexHold = { _, request ->
                request.contains("\"action\":\"speaker\"") || request.contains("\"action\":\"microphone\"")
            }
            // The remote says no program plays: sound arriving is what tells this phone a program is playing.
            ShadowVeloCore.rexStatus = { """{"ready":true}""" }
            ShadowVeloCore.rexPcmAnswer = { capture, data -> if (capture) 0 else { data.fill(7); 3840 } }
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
            compose.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
                compose.onAllNodesWithText("Play sound?").fetchSemanticsNodes(atLeastOneRootRequired = false)
                    .isNotEmpty()
            }
            compose.onNodeWithText("Play sound?").assertExists()
            compose.onNodeWithText("Play sound").assertExists()
            compose.onNodeWithText("Send microphone?").assertDoesNotExist()
        } finally {
            app.destroy()
        }
    }

    @Test
    fun anOlderServerGetsNoAutomaticAudioStreams() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val app = AppController(
            context,
            FakeRailRules(),
            FakeRailTapJudges()::make,
            FakeRailShake(),
            FakeKeySoundCore(),
            FakeGlobalTabRules()
        )
        try {
            app.addRemote("one", "https://one.example.ts.net")
            val remote = app.rows.single()
            val conn = checkNotNull(app.connectionOf(remote))
            app.activate(remote.url)
            conn.publish(
                UiState(
                    status = "connected", server = "one", session = "s", window = "w", focused = "b",
                    sessions = listOf(SessionInfo("s", "build")),
                    windows = listOf(WindowInfo("w", layout = LayoutNode(block = "b"))),
                    blocks = mapOf("b" to BlockInfo(program = "zsh")), controlApiRevision = 39,
                )
            )
            app.resumedActivities = 1
            ShadowVeloCore.rexHold = { _, request ->
                request.contains("\"action\":\"speaker\"") || request.contains("\"action\":\"microphone\"")
            }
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
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
            compose.waitForIdle()
            assertTrue(
                ShadowVeloCore.rexRuns.none {
                    it.third.contains("\"action\":\"speaker\"") || it.third.contains("\"action\":\"microphone\"")
                }
            )
            assertTrue(
                compose.onAllNodesWithText("Send microphone?").fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()
            )
        } finally {
            app.destroy()
        }
    }

    @Test
    fun theServiceRestartsWhenVeloComesBackToItsScreen() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val app = AppController(
            context,
            FakeRailRules(),
            FakeRailTapJudges()::make,
            FakeRailShake(),
            FakeKeySoundCore(),
            FakeGlobalTabRules()
        )
        try {
            app.addRemote("one", "https://one.example.ts.net")
            val remote = app.rows.single()
            val conn = checkNotNull(app.connectionOf(remote))
            app.activate(remote.url)
            conn.publish(
                UiState(
                    status = "connected", server = "one", session = "s", window = "w", focused = "b",
                    sessions = listOf(SessionInfo("s", "build")),
                    windows = listOf(WindowInfo("w", layout = LayoutNode(block = "b"))),
                    blocks = mapOf("b" to BlockInfo(program = "zsh")), controlApiRevision = 57,
                )
            )
            app.resumedActivities = 1
            ShadowVeloCore.rexHold = { _, request ->
                request.contains("\"action\":\"speaker\"") || request.contains("\"action\":\"microphone\"")
            }
            ShadowVeloCore.rexStatus = { token ->
                val microphone = ShadowVeloCore.rexRuns.any { it.first == token && it.third.contains("microphone") }
                if (microphone) """{"ready":true,"active":true}""" else """{"ready":true}"""
            }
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
            fun questionShown() =
                compose.onAllNodesWithText("Send microphone?").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            compose.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
                questionShown()
            }
            val streams = ShadowVeloCore.rexRuns.size
            assertEquals(2, streams)

            // Velo leaves the screen: its streams end, and nothing is opened while it is away.
            app.resumedActivities = 0
            val lifecycle = compose.activity.lifecycle as LifecycleRegistry
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            compose.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
                ShadowVeloCore.rexRunning.isEmpty()
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertEquals(streams, ShadowVeloCore.rexRuns.size)
            // The service's own timer rests as well: nothing of it is left waiting to wake the main thread.
            assertEquals(Duration.ZERO, shadowOf(Looper.getMainLooper()).nextScheduledTaskTime)

            // Velo comes back: the streams open again, and the question with them.
            app.resumedActivities = 1
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            compose.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
                questionShown()
            }
            assertEquals(streams + 2, ShadowVeloCore.rexRuns.size)
        } finally {
            app.destroy()
        }
    }

    @Test
    fun aDeviceAnotherClientHeldIsAskedForAgainWhenVeloComesBack() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val app = AppController(
            context,
            FakeRailRules(),
            FakeRailTapJudges()::make,
            FakeRailShake(),
            FakeKeySoundCore(),
            FakeGlobalTabRules()
        )
        try {
            app.addRemote("one", "https://one.example.ts.net")
            val remote = app.rows.single()
            val conn = checkNotNull(app.connectionOf(remote))
            app.activate(remote.url)
            conn.publish(
                UiState(
                    status = "connected", server = "one", session = "s", window = "w", focused = "b",
                    sessions = listOf(SessionInfo("s", "build")),
                    windows = listOf(WindowInfo("w", layout = LayoutNode(block = "b"))),
                    blocks = mapOf("b" to BlockInfo(program = "zsh")), controlApiRevision = 57,
                )
            )
            app.resumedActivities = 1
            // The remote ends the speaker stream at once: another client holds that block.
            ShadowVeloCore.rexHold = { _, request -> request.contains("\"action\":\"microphone\"") }
            ShadowVeloCore.rexReply = { _, request ->
                if (request.contains("\"action\":\"speaker\"")) """{"code":"NotOwner"}""" else null
            }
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
            fun speakerStarts() = ShadowVeloCore.rexRuns.count { it.third.contains("\"action\":\"speaker\"") }
            compose.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
                speakerStarts() == 1
            }
            // In the same session the block is not taken back, however long passes.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertEquals(1, speakerStarts())

            // Velo leaves the screen and comes back: the speaker is asked for again.
            val lifecycle = compose.activity.lifecycle as LifecycleRegistry
            app.resumedActivities = 0
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            // Away or not, the block is not taken back in this session, and the person was told who holds it.
            assertEquals(1, speakerStarts())
            assertEquals("Another device took over Rex Speaker on one. Velo serves it again when you come back or switch session.", conn.error)
            app.resumedActivities = 1
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            compose.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
                speakerStarts() == 2
            }
            assertEquals(2, speakerStarts())
        } finally {
            app.destroy()
        }
    }
}
