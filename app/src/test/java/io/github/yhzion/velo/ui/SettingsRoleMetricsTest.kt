package io.github.yhzion.velo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.fidelity.FakeSettingsHost
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.theme.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** Change only the resolved roles. Their defaults match the old literals and spacing step. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w900dp-h894dp-420dpi", shadows = [
    SettingsRoleMetricsTest.Space::class, SettingsRoleMetricsTest.Sizes::class, SettingsRoleMetricsTest.Type::class,
])
class SettingsRoleMetricsTest {
    @Implements(VeloSpace::class)
    class Space {
        @Implementation fun getCaptionGap() = 8.dp
    }

    @Implements(VeloSizes::class)
    class Sizes {
        @Implementation fun getSegmentHeight() = 56.dp
    }

    @Implements(VeloType::class)
    class Type {
        @RealObject lateinit var type: VeloType
        @Implementation fun getSegmentLabel() = type.control.copy(fontWeight = FontWeight.Bold)
    }

    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private fun gap(title: String, caption: String) {
        val label = compose.drawn(title).fetchSemanticsNode().boundsInRoot
        val note = compose.drawn(caption).fetchSemanticsNode().boundsInRoot
        assertEquals(with(compose.density) { 8.dp.roundToPx() }, (note.top - label.bottom).toInt())
    }

    @Test fun categorySummaryFollowsTheCaptionGap() {
        compose.setContent {
            VeloTheme(UiSize.Medium) {
                CategoryList(SettingsNavState(0.dp, null, "", false) {}, chevrons = true, Modifier)
            }
        }
        gap("settings-nav-workspace-label", "settings-nav-workspace-summary")
    }

    @Test fun settingRowFollowsTheCaptionGap() {
        compose.setContent {
            VeloTheme(UiSize.Medium) {
                GroupCard { SettingRow("Name", caption = "Explanation", tag = "choice") {} }
            }
        }
        gap("choice-label", "choice-caption")
    }

    private fun showChoices() {
        compose.setContent {
            val context = LocalContext.current
            val host = remember { FakeSettingsHost(context) }
            VeloTheme(UiSize.Medium) {
                Column { InterfaceSettings(host, rememberSettingsSession(SettingsRoute(SettingsCategory.Workspace))) }
            }
        }
    }

    @Test fun sizeAndSchemeMeasureTheTrackAndInsetFaceFromTheSameRole() {
        showChoices()
        val height = with(compose.density) { 56.dp.roundToPx() }
        val face = height - 2 * with(compose.density) { 3.dp.roundToPx() }
        for ((id, choice) in listOf("size" to "medium", "color-scheme" to "dark")) {
            assertEquals(id, height, compose.drawn("appearance-$id-options").fetchSemanticsNode().size.height)
            assertEquals(id, face, compose.drawn("appearance-$id-$choice").fetchSemanticsNode().size.height)
        }
    }

    @Test fun bothControlsDrawTheSegmentLabelInsteadOfTheDefaultWeight() {
        showChoices()
        for ((id, name) in listOf("size" to "Medium", "color-scheme" to "Light")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(hasText(name) and hasAnyAncestor(hasTestTag("appearance-$id-options")), true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(name, FontWeight.Bold, layout.layoutInput.style.fontWeight)
            // With no stretch, measurement must reserve the displayed label plus check, gap and padding.
            val extra = with(compose.density) { 16.dp.roundToPx() + 4.dp.roundToPx() + 2 * 8.dp.roundToPx() }
            val face = compose.drawn("appearance-$id-${name.lowercase()}").fetchSemanticsNode()
            assertEquals(name, layout.size.width + extra, face.size.width)
        }
    }
}
