package io.github.yhzion.velo.ui.icon

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.ui.bounceLift
import io.github.yhzion.velo.ui.bounceProgress
import io.github.yhzion.velo.ui.bounceSquash
import io.github.yhzion.velo.ui.rippleScale
import io.github.yhzion.velo.ui.theme.TabTile
import io.github.yhzion.velo.ui.theme.TileDot
import io.github.yhzion.velo.ui.theme.VeloTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w420dp-h680dp-320dpi")
class TileMotionTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)
    private val base = ProgramIconDefinitions.configuration.forPlace(TabTilePlace.Sidebar, dark = true)

    @Test fun durationAndSpringAreTakenFromTheConfiguration() {
        val style = base.copy(attentionDuration = 0.4, attentionScaleAmount = 0.12, attentionJumpAmount = 0.25)
        assertEquals(0.5f, bounceProgress(200, style))
        assertEquals(1f, bounceProgress(400, style))
        assertEquals(1f, bounceProgress(3399, style))
        assertEquals(0f, bounceProgress(3400, style))
        assertEquals(0.2155f, bounceLift(0.3f, style), 0.0001f)
        assertEquals(0.12f, bounceSquash(0.6f, style), 0.0001f)
        assertTrue(bounceLift(0.72f, style.copy(attentionDampingAmount = 0.9)) < bounceLift(0.72f, style))
        assertEquals(1f, bounceProgress(200, style.copy(attentionDuration = 0.0)))
        assertEquals(1f, bounceProgress(200, style.copy(attentionAnimation = TileAttention.None)))
        assertEquals(1f, bounceProgress(200, style.copy(animatesTransitions = false)))
        val wave = style.copy(attentionAnimation = TileAttention.Ripple)
        assertEquals(0f, bounceLift(0.3f, wave))
        assertEquals(0f, bounceSquash(0.6f, wave))
        assertEquals(1f, rippleScale(0f, wave))
        assertTrue(rippleScale(0.25f, wave) > rippleScale(0.75f, wave))
        assertTrue(rippleScale(0.75f, wave) > 1f)
        assertEquals(1f, rippleScale(1f, wave))
    }

    @Test fun attentionMovesOneOrAllLayersWithoutLosingTheBadgeOrSpeech() {
        var style by mutableStateOf(base)
        var scale by mutableFloatStateOf(0f)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            VeloTheme {
                Box(Modifier.padding(48.dp)) {
                    TabTile(programIcon("claude"), style, panes = 5, behind = listOf(programIcon("codex")),
                        dot = TileDot.Waiting, tag = "sample", contentDescription = "Claude Code, 5 panes, Unread",
                        attentionScale = scale)
                }
            }
        }
        fun top(part: String) = compose.onNodeWithTag("sample-${part}", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.top
        fun advance(time: Long) {
            compose.mainClock.advanceTimeBy(time)
            compose.waitForIdle()
        }
        advance(48)
        val front = top("face")
        val back = top("layer-2")
        val badge = top("badge")
        val count = top("pane-count")
        compose.runOnIdle { scale = 1f }
        repeat(6) { advance(40) }
        assertTrue(top("face") < front - 4f)
        assertEquals(back, top("layer-2"), 0.1f)
        assertTrue(top("badge") < badge)
        assertTrue(top("pane-count") < count)
        advance(700)
        assertEquals(front, top("face"), 0.1f)
        compose.runOnIdle { style = base.copy(attentionScope = TileAttentionScope.All) }
        repeat(6) { advance(40) }
        assertTrue(top("face") < front - 4f)
        assertTrue(top("layer-2") < back - 4f)
        compose.runOnIdle { scale = 0f }
        repeat(6) { advance(40) }
        assertEquals(front, top("face"), 0.1f)
        assertEquals(back, top("layer-2"), 0.1f)
        assertEquals(badge, top("badge"), 0.1f)
        compose.onNodeWithTag("sample-badge", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("sample").assertContentDescriptionEquals("Claude Code, 5 panes, Unread")
    }
}
