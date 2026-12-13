package io.github.yhzion.velo.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.fidelity.HostActivityRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Short choices share one track. Longer choices stay complete in an accessible list. */
@RunWith(RobolectricTestRunner::class)
// Native graphics: the words are measured and laid out as on a phone.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h894dp-420dpi")
class SegmentCellTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private data class Shown(val words: List<String>, val width: Dp, val scale: Float, val stretch: Boolean)

    private var shown by mutableStateOf<Shown?>(null)
    private var composed = false

    /**
     * A segmented control of [words], [width] wide, on the sheet's fill at Medium, with Android's text at [scale]
     * times its size. Draws anew: a test sets its content once, so each call changes what the one content shows.
     */
    private fun show(vararg words: String, width: Dp, scale: Float = 1f, stretch: Boolean = false) {
        shown = Shown(words.toList(), width, scale, stretch)
        if (!composed) compose.setContent {
            val now = shown ?: return@setContent
            key(now) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, now.scale)) {
                    VeloTheme(UiSize.Medium) {
                        VeloSurface(VeloTheme.colors.sheet) {
                            Column(Modifier.fillMaxSize().background(VeloPalettes.dark.sheet.surface).padding(24.dp)) {
                                var pick by remember { mutableStateOf(now.words.first()) }
                                VeloSegmented(now.words, pick, { it }, Modifier.width(now.width).testTag("segmented"),
                                    optionTag = { "cell-${now.words.indexOf(it)}" }, stretch = now.stretch) { pick = it }
                            }
                        }
                    }
                }
            }
        }
        composed = true
        compose.waitForIdle()
    }

    private val control get() = compose.onNodeWithTag("segmented")
    private fun cell(word: String) = compose.onNodeWithTag("cell-${shown?.words?.indexOf(word)}", useUnmergedTree = true)

    /** How high the node is on the screen, in dp. */
    private fun SemanticsNodeInteraction.height(): Float = getBoundsInRoot().let { (it.bottom - it.top).value }

    /** How [words] are laid out in their cell: the lines Compose set them on. */
    private fun lines(words: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(words, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    /** [words] as they are written, on one line: shown to its last letter, and nowhere broken. */
    private fun assertOneWholeLine(words: String) {
        val layout = lines(words)
        assertEquals("$words: one line", 1, layout.lineCount)
        assertFalse("$words is cut off with an ellipsis", layout.isLineEllipsized(0))
        // The paragraph is as wide as the cell and the words are centred in it, so `hasVisualOverflow` is true of any
        // one-line cell. Where the line ends says that all the words are shown.
        assertEquals("$words: shown to its last letter", words.length, layout.getLineEnd(0, visibleEnd = true))
        assertFalse("$words has a line more than the cell shows", layout.multiParagraph.didExceedMaxLines)
    }

    /** Every line of [words] but the last ends at the end of a word, so the line under it does not begin inside one. */
    private fun assertBrokenOnlyBetweenWords(words: String) {
        val layout = lines(words)
        for (line in 1 until layout.lineCount) {
            val at = layout.getLineStart(line)
            assertTrue("$words: line ${line + 1} begins inside a word, at '${words.getOrElse(at) { '?' }}'", at > 0 && words[at - 1] == ' ')
        }
    }

    @Test fun wordsTooLongForOneLineWrapToASecondWhereTheControlIsNarrow() {
        show("On", "Automatic updates", width = 120.dp)
        val words = lines("Automatic updates")
        assertEquals(2, words.lineCount)
        assertFalse("the words end before their second line does", words.hasVisualOverflow)
        val first = cell("On").getBoundsInRoot()
        val second = cell("Automatic updates").getBoundsInRoot()
        assertTrue(second.top >= first.bottom)
        assertEquals(first.left, second.left)
        assertEquals(first.right, second.right)
        cell("On").assertHeightIsAtLeast(MinTouch)
        assertTrue(cell("Automatic updates").height() >= cell("On").height())
    }

    /**
     * Two long choice names on a 393 dp phone at Medium with the text twice as large, in a control 331 wide:
     * too narrow for both names on one line and wide enough for either alone. A cell that does not stretch is placed on a
     * row by its whole width, so each name takes a row of its own. Given its place by its longest word instead, both would
     * share the row, and the second would be broken inside its words. Session on last tab closed's own choices, Keep and
     * Close, fit one line; these names stand for choices that do not.
     */
    @Test fun whereTheCellsDoNotStretchAChoiceThatDoesNotFitTakesTheNextRowWhole() {
        show("Keep the session", "Close the session", width = 331.dp, scale = 2f)
        val keep = cell("Keep the session").getBoundsInRoot()
        val close = cell("Close the session").getBoundsInRoot()
        assertTrue("Close stands under Keep, on a row of its own: Keep ${keep.top}..${keep.bottom}, Close ${close.top}..${close.bottom} dp",
            close.top.value >= keep.bottom.value - 0.01f && close.top.value > keep.top.value)
        for (name in listOf("Keep the session", "Close the session")) {
            assertBrokenOnlyBetweenWords(name)
            assertOneWholeLine(name)
        }
    }

    @Test fun longLabelsShowTheirLastWordEvenOnAThirdLine() {
        val words = "One two three four five six seven eight"
        show("On", words, width = 120.dp)
        val on = cell("On").getBoundsInRoot()
        val long = cell(words).getBoundsInRoot()
        assertTrue("the long label is on the row under the short one: On ${on.top}..${on.bottom}, the other ${long.top}..${long.bottom} dp", long.top.value >= on.bottom.value - 0.01f)
        val layout = lines(words)
        assertTrue(layout.lineCount >= 3)
        assertBrokenOnlyBetweenWords(words)
        assertFalse(layout.hasVisualOverflow)
        assertEquals(words.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        compose.onNodeWithContentDescription(words).performClick().assertIsSelected()
        assertEquals("moving the check leaves the lines in place", long, cell(words).getBoundsInRoot())
        assertFalse(lines(words).hasVisualOverflow)
    }

    @Test fun aCellGrowsToHoldASecondLineOfLargerText() {
        show("On", width = 120.dp, scale = 2f)
        control.assertHeightIsEqualTo(48.dp)
        val oneLine = control.height()
        show("Two rows", width = 120.dp, scale = 2f)
        val words = lines("Two rows")
        assertEquals(2, words.lineCount)
        assertFalse("the words end before their second line does", words.hasVisualOverflow)
        control.assertHeightIsAtLeast(MinTouch)
        val grown = control.getBoundsInRoot()
        val height = (grown.bottom - grown.top).value
        assertTrue("the control grows for the second line: $height dp, from $oneLine dp", height > oneLine)
        val text = compose.onNodeWithText("Two rows", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("the words stay inside the control: ${text.top}..${text.bottom} in ${grown.top}..${grown.bottom}", text.top >= grown.top && text.bottom <= grown.bottom)
    }

    @Test fun stretchSharesSpaceOnlyWhereBothNamesFit() {
        show("On", "Off", width = 180.dp, scale = 1.5f, stretch = true)
        val on = cell("On").getBoundsInRoot()
        val off = cell("Off").getBoundsInRoot()
        assertEquals(on.top, off.top)
        assertEquals(on.bottom, off.bottom)
        assertEquals(on.right, off.left)
        assertEquals((on.right - on.left).value, (off.right - off.left).value, .5f)
        control.assertHeightIsAtLeast(MinTouch)

        show("On", "Two rows", width = 180.dp, scale = 1.5f, stretch = true)
        assertOneWholeLine("On")
        assertOneWholeLine("Two rows")
        val first = cell("On").getBoundsInRoot()
        val second = cell("Two rows").getBoundsInRoot()
        assertTrue(first.bottom <= second.top)
        assertEquals(first.left, second.left)
        assertEquals(first.right, second.right)
        for (word in listOf("On", "Two rows")) cell(word).assertHeightIsAtLeast(MinTouch)
    }
}
