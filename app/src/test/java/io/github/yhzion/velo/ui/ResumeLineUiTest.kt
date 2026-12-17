package io.github.yhzion.velo.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import io.github.yhzion.velo.core.BlockInfo
import io.github.yhzion.velo.core.ScalarFixtures
import io.github.yhzion.velo.core.StateAccumulator
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.theme.OverlayLayer
import io.github.yhzion.velo.ui.theme.OverlayLayerBox
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloTheme
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The hardware keys' pane switcher lists the panes of the shown tab: a pane whose terminal has a resume record says under
 * its name that its program is a resume candidate, and a pane without one has no such line (#800).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h894dp-420dpi")
class ResumeLineUiTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private fun switcher(blocks: Map<String, BlockInfo>, minimized: List<String> = emptyList()) =
        switcher(minimized) { blocks }

    private fun switcher(minimized: List<String>, blocks: () -> Map<String, BlockInfo>) = compose.setContent {
        VeloTheme(UiSize.Medium) {
            // The menu opens over the content, as it does over the workspace, for the test to see it.
            val layer = remember { OverlayLayer() }
            OverlayLayerBox(layer, Modifier.fillMaxSize()) {
                KeyboardPanePicker(listOf("a", "b"), listOf("a", "b"), focused = "b", blocks = blocks(),
                    minimized = minimized, onDismiss = {}, onPick = {})
            }
        }
    }

    @Test fun losingTheResumeReadRemovesBothLinesFromTheOpenSwitcher() {
        val state = StateAccumulator { error("Unexpected resync") }
        val start = Json.parseToJsonElement(
            """{"a":{"title":"A","resume":"demo","resumeEligible":true},"b":{"title":"B"},"m":{"title":"M","resume":"tool","resumeEligible":false}}""",
        )
        val blocks = mutableStateOf(state.accept(1, true, ScalarFixtures.state(mapOf("blocks" to start)))!!.state.blocks)
        switcher(listOf("m")) { blocks.value }
        compose.onNode(hasText("Pane 1 · A") and hasText("demo is eligible for automatic resume")).assertExists()
        compose.onNode(hasText("View on This Device: M") and hasText("tool is a resume candidate")).assertExists()
        // After an error or timeout the core omits both fields in the replacement blocks.
        compose.runOnIdle {
            val patch = """{"blocks":{"a":{"title":"A"},"b":{"title":"B"},"m":{"title":"M"}}}"""
            blocks.value = state.accept(2, false, patch)!!.state.blocks
        }
        compose.onNode(hasText("Pane 1 · A")).assertExists()
        compose.onNode(hasText("View on This Device: M")).assertExists()
        compose.onAllNodesWithText("resume", substring = true).assertCountEquals(0)
    }

    @Test fun theSwitchersLabelsDistinguishEligibilityFromAReportedCandidate() {
        val blocks = Json.parseToJsonElement(
            """{"a":{"title":"A","resume":"demo","resumeEligible":true},"b":{"title":"B","resume":"demo","resumeEligible":false}}""",
        )
        val state = StateAccumulator { error("Unexpected resync") }
        switcher(state.accept(1, true, ScalarFixtures.state(mapOf("blocks" to blocks)))!!.state.blocks)
        compose.onNode(hasText("Pane 1 · A") and hasText("demo is eligible for automatic resume")).assertExists()
        compose.onNode(hasText("Pane 2 (focused) · B") and hasText("demo is a resume candidate")).assertExists()
    }

    @Test fun anOlderStateWithOnlyAProgramNameDoesNotClaimEligibility() {
        val blocks = Json.parseToJsonElement("""{"a":{"title":"A","resume":"demo"},"b":{"title":"B"}}""")
        val state = StateAccumulator { error("Unexpected resync") }
        switcher(state.accept(1, true, ScalarFixtures.state(mapOf("blocks" to blocks)))!!.state.blocks)
        compose.onNode(hasText("Pane 1 · A") and hasText("demo is a resume candidate")).assertExists()
        compose.onNode(hasText("Pane 2 (focused) · B") and hasText("resume", substring = true).not()).assertExists()
    }

    @Test fun aPaneWithACandidateSaysSoUnderItsName() {
        switcher(mapOf("a" to BlockInfo(title = "claude", resume = "claude"), "b" to BlockInfo(title = "build")))
        // The line is the row's own, under its name, as a menu item's note is.
        compose.onNode(hasText("Pane 1 · claude") and hasText("claude is a resume candidate")).assertExists()
        compose.onNode(hasText("Pane 2 (focused) · build") and hasText("resume", substring = true).not()).assertExists()
        compose.onAllNodesWithText("resume", substring = true).assertCountEquals(1)
    }

    @Test fun aPaneWithoutAResumeRecordHasNoLineUnderItsName() {
        switcher(mapOf("a" to BlockInfo(title = "claude"), "b" to BlockInfo(title = "build", resume = "")))
        compose.onNode(hasText("Pane 1 · claude")).assertExists()
        compose.onNode(hasText("Pane 2 (focused) · build")).assertExists()
        compose.onAllNodesWithText("resume", substring = true).assertCountEquals(0)
    }

    @Test fun aMinimizedPanesViewRowShowsEligibilityToo() {
        // A minimized pane's capsule cannot hold the line, so the switcher's row under it says it (#800).
        switcher(mapOf("a" to BlockInfo(title = "claude"), "b" to BlockInfo(title = "build"),
            "m" to BlockInfo(title = "claude", resume = "claude", resumeEligible = true)), minimized = listOf("m"))
        compose.onNode(hasText("View on This Device: claude") and hasText("claude is eligible for automatic resume")).assertExists()
    }
}
