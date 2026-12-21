package io.github.yhzion.velo.ui

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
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
    private val compose = createComposeRule()
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    @Before
    fun reset() {
        ShadowVeloCore.resetRex()
    }

    @After
    fun noStreamsRemain() {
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
}
