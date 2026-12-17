package io.github.yhzion.velo.ui

import android.graphics.PointF
import android.graphics.RectF
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.HandwritingGesture
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InsertGesture
import android.view.inputmethod.SelectGesture
import android.view.inputmethod.SelectRangeGesture
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.AppController
import io.github.yhzion.velo.FakeKeySoundCore
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.ShadowTailnetNative
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.ui.theme.OverlayLayer
import io.github.yhzion.velo.ui.theme.OverlayLayerBox
import io.github.yhzion.velo.ui.theme.VeloTheme
import io.github.yhzion.velo.ui.theme.paletteRowTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowViewRootImpl

/**
 * A question a Rex action asks the person (#657), in the command palette: a pick shows its items and answers with the
 * one tapped, an input shows a field and answers with its text, a multiple pick answers with the checked items in the
 * question's order, and closing the palette answers that the person closed it. The question comes up uninvited, so it
 * takes no key until it is touched. The core's rules for the question and the reply are tested with `zig build test`
 * (`rex/Prompt.zig`, `test_core.zig`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class ScriptPromptPaletteTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)

    private val answers = mutableListOf<PromptAnswer>()
    private lateinit var view: View

    /** The core's handoffs, as `Prompt.read` words them for the measured `rex.ui.pick` and `rex.ui.input`. */
    private val fruitPick = ScriptPrompt.parse(
        """{"call":"7","action":"p2_pick","kind":"pick","title":"Pick a fruit","confirm":"Use","multiple":false,"allowOther":false,""" +
            """"items":[{"id":"a","title":"Apple","subtitle":"red","icon":"star","detail":"1","selected":false},{"id":"b","title":"Banana","selected":false}]}""",
    )!!
    private val branchInput = ScriptPrompt.parse(
        """{"call":"2","action":"p2_input","kind":"input","title":"Branch name","placeholder":"feature/...","value":"main","confirm":"Create","multiple":false,"allowOther":false,"items":[]}""",
    )!!
    // Exact Prompt.read handoff asserted by the two-client test in test_core.zig.
    private val handoff =
        """{"call":"42","action":"p2_pick","kind":"pick","title":"Fruit","value":"BAN","multiple":false,"allowOther":false,""" +
            """"items":[{"id":"raw","title":"Apple","selected":false},{"id":"visible","title":"Banana","selected":false},{"id":"later","title":"Plantain","subtitle":"banana family","selected":false}]}"""
    private val filtered = ScriptPrompt.parse(handoff)!!

    private var inDialog = false

    private fun show(prompt: ScriptPrompt, remote: String? = null, dialog: Boolean = false, overlay: Modifier = Modifier) {
        inDialog = dialog
        compose.setContent {
            view = LocalView.current
            VeloTheme {
                if (dialog) ScriptPromptPalette(prompt, remote) { answers += it }
                else OverlayLayerBox(remember { OverlayLayer() }, overlay.fillMaxSize()) {
                    ScriptPromptPalette(prompt, remote) { answers += it }
                }
            }
        }
    }

    /** The person taps the palette's field: the question was touched, and the field takes the keys. */
    private fun tapField() {
        // Robolectric attaches dialogs without sending the window focus event that starts a state-based input session.
        if (inDialog) {
            val decor = compose.runOnIdle { ShadowDialog.getLatestDialog().window!!.decorView }
            compose.runOnIdle { Shadow.extract<ShadowViewRootImpl>(decor.parent).callWindowFocusChanged(true) }
            compose.runOnIdle { assertTrue(decor.hasWindowFocus()) }
        }
        compose.onNode(hasSetTextAction()).performClick()
    }

    private fun editorView() = if (inDialog) checkNotNull(ShadowDialog.getLatestDialog().window!!.decorView.findFocus()) else view

    // Semantics actions wait for Compose to settle between edits and Go. An IME need not wait a frame.
    private fun ime(actions: InputConnection.() -> Unit) {
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.runOnIdle {
            checkNotNull(editorView().onCreateInputConnection(EditorInfo())).actions()
        }
    }

    private fun InputConnection.replace(previous: String, text: String) {
        assertTrue(setSelection(0, previous.length))
        assertTrue(commitText(text, 1))
    }

    private fun InputConnection.go() {
        assertTrue(performEditorAction(EditorInfo.IME_ACTION_GO))
    }

    // Deliver DOWN and UP to the same window. Only the filter changes between the two events.
    private fun pressAcrossEdit(dialog: Boolean, typed: Boolean) {
        val initial = if (typed) "Kiwi" else "BAN"
        val before = if (typed) "Use “Kiwi”" else "Banana"
        val after = if (typed) "Use “Pear”" else "Apple"
        show(filtered.copy(value = initial, allowOther = typed), dialog = dialog)
        tapField()
        val row = compose.onNodeWithText(before).assertIsDisplayed()
        val point = row.fetchSemanticsNode().boundsInRoot.center
        row.performTouchInput { down(center) }
        ime { replace(initial, if (typed) "Pear" else "APP") }
        compose.onNodeWithText(before).assertDoesNotExist()
        val replacement = compose.onNodeWithText(after).assertIsDisplayed()
        assertTrue(replacement.fetchSemanticsNode().boundsInRoot.contains(point))
        release()
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        replacement.performTouchInput { click() }
        compose.runOnIdle { assertEquals(if (typed) PromptAnswer.Text("Pear") else PromptAnswer.Ids(listOf("raw")), answers.single()) }
    }

    private fun release() {
        compose.onNodeWithTag("command-palette").performTouchInput { advanceEventTime(48); up() }
    }

    @Test fun dialogPressCannotPickAReplacementItem() = pressAcrossEdit(dialog = true, typed = false)
    @Test fun overlayPressCannotPickAReplacementItem() = pressAcrossEdit(dialog = false, typed = false)
    @Test fun dialogPressCannotUseReplacementText() = pressAcrossEdit(dialog = true, typed = true)
    @Test fun overlayPressCannotUseReplacementText() = pressAcrossEdit(dialog = false, typed = true)

    @Test fun aPressSurvivesAnEditThatKeepsTheSameChoice() {
        show(filtered)
        tapField()
        compose.onNodeWithText("Banana").performTouchInput { down(center) }
        ime { replace("BAN", "bana") }
        compose.onNodeWithText("bana").assertIsDisplayed()
        release()
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test fun duplicateIdsAndAnIdenticalTypedValueHaveSeparateRows() {
        val items = listOf(ScriptPrompt.Item("BAN", "Banana"), ScriptPrompt.Item("BAN", "Bandana"))
        show(filtered.copy(items = items, allowOther = true))
        tapField()
        compose.onNodeWithText("Use “BAN”").assertIsDisplayed()
        compose.onNodeWithText("Banana").performTouchInput { down(center) }
        ime { replace("BAN", "Band") }
        compose.onNodeWithText("Banana").assertDoesNotExist()
        compose.onNodeWithText("Bandana").assertIsDisplayed()
        release()
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        compose.onNodeWithText("Use “Band”").performClick()
        compose.runOnIdle { assertEquals(PromptAnswer.Text("Band"), answers.single()) }
    }

    @Test fun aReplacedCheckboxDoesNotToggleTheNewChoice() {
        show(filtered.copy(multiple = true))
        tapField()
        compose.onNodeWithText("Banana").performTouchInput { down(center) }
        ime { replace("BAN", "APP") }
        compose.onNodeWithText("Apple").assertIsOff()
        release()
        compose.onNodeWithText("Apple").assertIsOff().performClick()
        compose.onNodeWithTag(paletteRowTag("Done")).performClick()
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("raw")), answers.single()) }
    }

    // Keep the Android view and pointer positions fixed in root pixels across frames. In
    // particular, don't inject a MOVE or translate the UP relative to a freshly located row.
    private inner class Touch {
        private val target = compose.runOnIdle { editorView() }
        private var start = 0L

        fun send(action: Int, first: Offset, second: Offset? = null, firstId: Int = 0, elapsedMs: Long? = null) {
            val points = listOfNotNull(first, second)
            compose.runOnIdle {
                val now = elapsedMs?.let { start + it } ?: SystemClock.uptimeMillis()
                if (action == MotionEvent.ACTION_DOWN) start = now
                val event = MotionEvent.obtain(
                    start, now, action, points.size,
                    Array(points.size) { index ->
                        MotionEvent.PointerProperties().apply {
                            id = firstId + index
                            toolType = MotionEvent.TOOL_TYPE_FINGER
                        }
                    },
                    Array(points.size) { index ->
                        MotionEvent.PointerCoords().apply {
                            x = points[index].x
                            y = points[index].y
                            pressure = if (action == MotionEvent.ACTION_UP) 0f else 1f
                            size = 1f
                        }
                    },
                    0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
                )
                try {
                    val handled = target.dispatchTouchEvent(event)
                    if (action == MotionEvent.ACTION_DOWN) assertTrue(handled)
                } finally {
                    event.recycle()
                }
            }
        }

        fun press(at: Offset) = send(MotionEvent.ACTION_DOWN, at)
        fun lift(at: Offset) = send(MotionEvent.ACTION_UP, at)
    }

    private fun bounds(label: String) = compose.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot

    private fun movedChoice(dialog: Boolean, tall: Boolean) {
        val before = if (tall) "B" else ""
        val after = if (tall) "A" else "BAN"
        val earlier = if (tall) listOf(ScriptPrompt.Item("x", "Bob"), ScriptPrompt.Item("y", "Apple", "one\ntwo\nthree\nfour"))
            else List(3) { ScriptPrompt.Item("x$it", "Red$it") }
        show(filtered.copy(value = before, items = earlier + filtered.items[1]), dialog = dialog)
        tapField()
        val touch = Touch()
        val point = bounds("Banana").center
        touch.press(point)
        ime { replace(before, after) }
        assertFalse(point in bounds("Banana"))
        if (tall) assertTrue(point in bounds("Apple")) // Banana is still the second match.
        else assertFalse(point in compose.onNodeWithTag("command-palette").fetchSemanticsNode().boundsInRoot)
        touch.lift(point)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        compose.onNodeWithText("Banana").performTouchInput { click() }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test fun dialogLiftOverTheScrimCannotAnswer() = movedChoice(dialog = true, tall = false)
    @Test fun overlayLiftOverTheScrimCannotAnswer() = movedChoice(dialog = false, tall = false)
    @Test fun dialogNeighborCanMoveTheSameIndex() = movedChoice(dialog = true, tall = true)
    @Test fun overlayNeighborCanMoveTheSameIndex() = movedChoice(dialog = false, tall = true)

    @Test fun aFirstTapCanPickWithoutFocusingTheFilter() {
        show(filtered, dialog = true)
        compose.onNode(hasSetTextAction()).assertIsNotFocused()
        compose.onNodeWithText("Plantain").performTouchInput { click() }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("later")), answers.single()) }
    }

    @Test fun aMovingCheckboxAndDoneBothNeedANewTap() {
        val items = filtered.items.take(2).map { it.copy(selected = it.id == "raw") }
        show(filtered.copy(items = items, multiple = true), dialog = true)
        tapField()
        val touch = Touch()
        val banana = bounds("Banana").center
        touch.press(banana)
        ime { replace("BAN", "") }
        assertTrue(banana in bounds("Apple"))
        touch.lift(banana)
        compose.onNodeWithText("Banana").assertIsOff()
        compose.onNodeWithText("Apple").assertIsOn()
        val done = bounds("Done").center
        touch.press(done)
        ime { replace("", "BAN") }
        assertFalse(done in bounds("Done"))
        touch.lift(done)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        compose.onNodeWithText("Banana").performTouchInput { click() }
        compose.onNodeWithText("Banana").assertIsOn()
        compose.onNodeWithText("Done").performTouchInput { click() }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("raw", "visible")), answers.single()) }
    }

    @Test fun aTallChoiceStillUnderTheFingerCanBePicked() {
        val banana = filtered.items[1].copy(detail = "one\ntwo\nthree\nfour")
        show(filtered.copy(value = "", items = listOf(filtered.items[0], banana)))
        tapField()
        val touch = Touch()
        val before = bounds("Banana")
        val point = before.topCenter + Offset(0f, 4f)
        touch.press(point)
        ime { replace("", "BAN") }
        val after = bounds("Banana")
        assertTrue(after.top < before.top && point in after)
        touch.lift(point + Offset(1f, 1f))
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test fun anUpThatFollowsTheChoiceAcrossRowsIsNotATap() {
        show(filtered)
        tapField()
        val touch = Touch()
        val point = bounds("Banana").center
        touch.press(point)
        ime { replace("BAN", "") }
        val moved = bounds("Banana")
        assertFalse(point in moved)
        touch.lift(moved.center)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        compose.onNodeWithText("Banana").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test fun aPixelAcrossTheBoundaryCannotClickEitherRow() {
        show(filtered, dialog = true)
        tapField()
        val touch = Touch()
        val edge = bounds("Banana").bottomCenter
        val inside = edge - Offset(0f, 1f)
        assertTrue(edge in bounds("Plantain"))
        touch.press(inside)
        touch.lift(edge)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        touch.press(inside)
        touch.lift(inside + Offset(1f, 0f))
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test fun aLiftInsideTheRowButBelowTheViewportCannotAnswer() {
        show(filtered.copy(items = listOf(filtered.items[1].copy(detail = "line\n".repeat(50)))), dialog = true)
        tapField()
        val touch = Touch()
        val row = compose.onNodeWithText("Banana").fetchSemanticsNode()
        val edge = row.boundsInRoot.bottomCenter
        assertTrue(edge.y + 1 < row.positionInRoot.y + row.size.height)
        touch.press(edge - Offset(0f, 1f))
        touch.lift(edge + Offset(0f, 1f))
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        touch.press(edge - Offset(0f, 2f))
        touch.lift(edge - Offset(0f, 1f))
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test fun aTransformedOverlayCannotClickBeyondTheRoot() {
        var shift by mutableStateOf(0f)
        show(branchInput, overlay = Modifier.graphicsLayer { scaleX = 0.8f; translationX = shift })
        tapField()
        val touch = Touch()
        val row = bounds("Create")
        touch.press(row.center)
        compose.runOnIdle { shift = -row.center.x }
        val moved = bounds("Create")
        assertFalse(row.center in moved)
        touch.lift(row.center)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        val at = Offset(1f, moved.center.y)
        assertTrue(at in moved)
        touch.press(at)
        touch.lift(at - Offset(2f, 0f))
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        touch.press(at)
        touch.lift(at)
        compose.runOnIdle { assertEquals(PromptAnswer.Text("main"), answers.single()) }
    }

    @Test fun slopIsMeasuredInWindowPixelsAcrossAScaleChange() {
        var scale by mutableStateOf(1f)
        show(filtered, overlay = Modifier.graphicsLayer { scaleX = scale })
        tapField()
        val touch = Touch()
        val point = bounds("Banana").center
        val slop = compose.onNodeWithText("Banana").fetchSemanticsNode().layoutInfo.viewConfiguration.touchSlop
        touch.press(point)
        compose.runOnIdle { scale = 0.5f }
        val up = point + Offset(slop * 0.75f, 0f)
        assertTrue(up in bounds("Banana"))
        touch.lift(up)
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test fun aRotatedViewportClipsEvenInsideItsBoundingBox() {
        val prompt = filtered.copy(items = listOf(filtered.items[1].copy(detail = "line\n".repeat(50))))
        show(prompt, overlay = Modifier.graphicsLayer { rotationZ = 6f })
        tapField()
        val touch = Touch()
        val list = compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode()
        fun nearEdge(dy: Float) = compose.runOnIdle {
            list.layoutInfo.coordinates.localToRoot(Offset(list.size.width / 2f, list.size.height + dy))
        }
        val inside = nearEdge(-2f)
        val outside = nearEdge(2f)
        assertTrue(outside in bounds("Banana"))
        touch.press(inside)
        touch.lift(outside)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        touch.press(inside)
        touch.lift(inside)
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test fun aUseButtonDoesNotAcceptALiftInTheMargin() {
        show(filtered.copy(allowOther = true))
        tapField()
        val touch = Touch()
        val edge = bounds("Use “BAN”").centerRight
        touch.press(edge - Offset(1f, 0f))
        touch.lift(edge + Offset(1f, 0f))
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        compose.onNodeWithText("Use “BAN”").performTouchInput { click() }
        compose.runOnIdle { assertEquals(PromptAnswer.Text("BAN"), answers.single()) }
    }

    @Test fun cancelAndTwoFingersCannotToggleOrTransferAPress() {
        show(filtered.copy(multiple = true), dialog = true)
        tapField()
        val touch = Touch()
        val first = bounds("Banana").center
        touch.press(first)
        touch.send(MotionEvent.ACTION_CANCEL, first)
        compose.onNodeWithText("Banana").assertIsOff()
        val secondIndex = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        for (second in listOf(first + Offset(8f, 0f), bounds("Plantain").center)) {
            touch.press(first)
            touch.send(MotionEvent.ACTION_POINTER_DOWN or secondIndex, first, second)
            touch.send(MotionEvent.ACTION_POINTER_UP or secondIndex, first, second)
            touch.lift(first)
            compose.onNodeWithText("Banana").assertIsOff()
            compose.onNodeWithText("Plantain").assertIsOff()
            touch.press(first)
            touch.send(MotionEvent.ACTION_POINTER_DOWN or secondIndex, first, second)
            touch.send(MotionEvent.ACTION_POINTER_UP, first, second)
            touch.send(MotionEvent.ACTION_UP, second, firstId = 1)
            compose.onNodeWithText("Banana").assertIsOff()
            compose.onNodeWithText("Plantain").assertIsOff()
        }
        compose.onNodeWithText("Banana").performSemanticsAction(SemanticsActions.OnClick).assertIsOn()
        compose.onNodeWithText("Done").performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test fun aSwipeFromAChoiceScrollsWithoutSelecting() {
        show(filtered.copy(value = "", items = List(40) { ScriptPrompt.Item("$it", "Row $it") }))
        val list = compose.onNode(hasScrollToIndexAction())
        list.performTouchInput { swipeUp() }
        compose.onNodeWithText("Row 0").assertDoesNotExist()
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        list.performScrollToIndex(40) // The question title precedes the 40 choices.
        compose.onNodeWithText("Row 39").performTouchInput { click() }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("39")), answers.single()) }
    }

    private enum class SecondFinger { Still, MovesAndLiftsFirst, MovesAndLiftsLast, ContinuesAlone }

    private fun flingFromChoice(
        dialog: Boolean, multiple: Boolean, secondRow: Int? = null,
        motion: SecondFinger = SecondFinger.Still, releaseGapMs: Long = 8L,
    ) {
        val items = List(40) { ScriptPrompt.Item("$it", "Row $it") }
        show(filtered.copy(value = "", items = items, multiple = multiple), dialog = dialog)
        tapField()
        val touch = Touch()
        val start = bounds("Row 4").center
        val clock = compose.mainClock
        clock.autoAdvance = false
        try {
            touch.press(start)
            val secondIndex = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
            val delta = Offset(0f, 40f)
            var first = start
            var second: Offset? = null
            // Join a drag already owned by the list. Give a moving second finger four samples.
            val joinAt = if (motion == SecondFinger.Still) 7 else 5
            // Give the velocity tracker distinct event times even when Robolectric's uptime stands still.
            for (step in 1..8) {
                clock.advanceTimeByFrame()
                if (step == joinAt && secondRow != null) {
                    val row = bounds("Row $secondRow")
                    second = row.center + Offset(80f, 0f)
                    assertTrue(first in bounds("Row 4"))
                    assertTrue(second in row)
                    touch.send(MotionEvent.ACTION_POINTER_DOWN or secondIndex, first, second, elapsedMs = 16L * step - 8L)
                }
                first -= delta
                if (second != null && motion != SecondFinger.Still) second -= delta
                touch.send(MotionEvent.ACTION_MOVE, first, second, elapsedMs = 16L * step)
            }
            clock.advanceTimeByFrame()
            assertTrue(bounds("Row 4").center.y < start.y)
            var last = first
            var lastId = 0
            var elapsed = 136L
            if (second != null) {
                val originalLiftsFirst = motion == SecondFinger.MovesAndLiftsLast || motion == SecondFinger.ContinuesAlone
                val index = if (originalLiftsFirst) 0 else secondIndex
                touch.send(MotionEvent.ACTION_POINTER_UP or index, first, second, elapsedMs = elapsed)
                if (originalLiftsFirst) {
                    last = second
                    lastId = 1
                }
            }
            // Otherwise lift both fingers without a MOVE between POINTER_UP and UP.
            if (motion == SecondFinger.ContinuesAlone) repeat(3) {
                clock.advanceTimeByFrame()
                last -= delta
                elapsed += 16L
                touch.send(MotionEvent.ACTION_MOVE, last, firstId = lastId, elapsedMs = elapsed)
            }
            touch.send(MotionEvent.ACTION_UP, last, firstId = lastId, elapsedMs = elapsed + releaseGapMs)
            // Let the last drag frame settle before measuring motion due to the fling alone.
            clock.advanceTimeByFrame()
            val released = bounds("Row 4").top
            clock.advanceTimeBy(64)
            val later = bounds("Row 4").top
            assertTrue(answers.isEmpty())
            if (multiple) {
                compose.onNodeWithText("Row 4").assertIsOff()
                if (secondRow != null) compose.onNodeWithText("Row $secondRow").assertIsOff()
            }
            assertTrue("Row stopped after UP ($released -> $later)", later < released - 1f)
        } finally {
            clock.autoAdvance = true
        }
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test @Config(qualifiers = "w393dp-h894dp-420dpi")
    fun dialogChoiceKeepsScrollingAfterRelease() = flingFromChoice(dialog = true, multiple = false)

    @Test @Config(qualifiers = "w393dp-h894dp-420dpi")
    fun overlayCheckboxKeepsScrollingAfterRelease() = flingFromChoice(dialog = false, multiple = true)

    @Test @Config(qualifiers = "w393dp-h894dp-420dpi")
    fun aSecondFingerOnTheDraggedChoiceDoesNotStopTheFling() =
        flingFromChoice(dialog = true, multiple = false, secondRow = 4)

    @Test @Config(qualifiers = "w393dp-h894dp-420dpi")
    fun aSecondFingerOnAnotherCheckboxDoesNotToggleOrStopTheFling() =
        flingFromChoice(dialog = false, multiple = true, secondRow = 5)

    @Test @Config(qualifiers = "w393dp-h894dp-420dpi")
    fun dialogChoiceKeepsFlingWhenTheOriginalFingerLiftsFirstAtTheSameTimestamp() =
        flingFromChoice(dialog = true, multiple = false, secondRow = 4, motion = SecondFinger.MovesAndLiftsLast, releaseGapMs = 0L)

    @Test @Config(qualifiers = "w393dp-h894dp-420dpi")
    fun overlayCheckboxKeepsFlingWhenTheOriginalFingerLiftsFirst() =
        flingFromChoice(dialog = false, multiple = true, secondRow = 4, motion = SecondFinger.MovesAndLiftsLast)

    @Test @Config(qualifiers = "w393dp-h894dp-420dpi")
    fun overlayChoiceKeepsFlingWhenTheSecondMovingFingerLiftsFirst() =
        flingFromChoice(dialog = false, multiple = false, secondRow = 4, motion = SecondFinger.MovesAndLiftsFirst)

    @Test @Config(qualifiers = "w393dp-h894dp-420dpi")
    fun dialogCheckboxKeepsFlingAcrossRowsWhenTheOriginalFingerLiftsFirst() =
        flingFromChoice(dialog = true, multiple = true, secondRow = 5, motion = SecondFinger.MovesAndLiftsLast)

    @Test @Config(qualifiers = "w393dp-h894dp-420dpi")
    fun anotherChoiceCanContinueTheDragWithoutSelecting() =
        flingFromChoice(dialog = true, multiple = false, secondRow = 5, motion = SecondFinger.ContinuesAlone)

    @Test fun aFocusedCheckboxStillTakesHardwareEnter() {
        show(filtered.copy(multiple = true))
        tapField()
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Tab) }
        compose.onNodeWithText("Banana").assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        compose.onNodeWithText("Banana").assertIsOn()
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    // Use the same live editor across turns. Neither a posted callback nor the inner end is a flush.
    private fun nestedGo(dialog: Boolean, edit: String, expected: PromptAnswer?, allowOther: Boolean = false) {
        show(filtered.copy(allowOther = allowOther), dialog = dialog)
        compose.onNode(hasSetTextAction()).assertIsNotFocused()
        tapField()
        lateinit var connection: InputConnection
        ime {
            connection = this
            assertTrue(beginBatchEdit())
            assertTrue(beginBatchEdit())
            replace("BAN", edit)
            go()
            go()
        }
        compose.mainClock.advanceTimeBy(96)
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            assertTrue(connection.endBatchEdit())
        }
        compose.mainClock.advanceTimeBy(96)
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            assertFalse(connection.endBatchEdit())
        }
        compose.runOnIdle { assertEquals(listOfNotNull(expected), answers) }
        if (expected == null) {
            compose.onNodeWithText("No matching item").assertIsDisplayed()
            compose.onNode(hasSetTextAction()).assertIsFocused()
            compose.runOnIdle {
                assertTrue(connection.beginBatchEdit())
                connection.replace(edit, "family")
                connection.endBatchEdit()
                assertTrue(answers.isEmpty())
                connection.go()
            }
            compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("later")), answers.single()) }
        }
    }

    @Test fun nestedDialogGoWaitsForTheLastEnd() = nestedGo(true, "APP", PromptAnswer.Ids(listOf("raw")))
    @Test fun nestedOverlayGoWaitsForTheLastEnd() = nestedGo(false, "APP", PromptAnswer.Ids(listOf("raw")))
    @Test fun nestedDialogGoWithUnchangedText() = nestedGo(true, "BAN", PromptAnswer.Ids(listOf("visible")))
    @Test fun nestedOverlayGoWithUnchangedText() = nestedGo(false, "BAN", PromptAnswer.Ids(listOf("visible")))
    @Test fun nestedGoOnAMissDoesNotCarryOverToTheNextBatch() = nestedGo(true, "BANz", null)
    @Test fun nestedGoCanUseOtherText() = nestedGo(false, " BANz ", PromptAnswer.Text("BANz"), allowOther = true)

    @Test fun anUnmatchedEndCannotBreakTheNextEdit() {
        show(filtered)
        tapField()
        ime {
            assertFalse(endBatchEdit())
            replace("BAN", "APP")
            go()
        }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("raw")), answers.single()) }
    }

    @Test fun closingAnUnfinishedBatchCancelsItsGo() {
        show(filtered, dialog = true)
        tapField()
        ime {
            assertTrue(beginBatchEdit())
            replace("BAN", "APP")
            go()
            closeConnection()
            endBatchEdit()
            performEditorAction(EditorInfo.IME_ACTION_GO)
        }
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun aNewConnectionCannotInheritAPreviousGoOrLateEdit() {
        show(filtered)
        tapField()
        lateinit var old: InputConnection
        ime {
            old = this
            assertTrue(beginBatchEdit())
            replace("BAN", "APP")
            go()
        }
        ime {
            // A restart can deliver Go on a second connection before the first batch closes.
            go()
            assertTrue(answers.isEmpty())
            replace("BAN", "family")
            old.endBatchEdit()
            old.performEditorAction(EditorInfo.IME_ACTION_GO)
        }
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        compose.onNodeWithText("Plantain").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("later")), answers.single()) }
    }

    @Test fun replacingAnEmptyBatchLeavesTheVisibleChoiceReadyForGo() {
        show(filtered, dialog = true)
        tapField()
        lateinit var old: InputConnection
        ime {
            old = this
            assertTrue(beginBatchEdit())
            go()
        }
        lateinit var fresh: InputConnection
        ime {
            fresh = this
            old.endBatchEdit()
            old.performEditorAction(EditorInfo.IME_ACTION_GO)
        }
        compose.onNodeWithText("Banana").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            fresh.go()
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("visible"))), answers) }
    }

    @Test fun replacingASelectionOnlyBatchKeepsTheLastCommittedSelection() {
        show(filtered)
        tapField()
        lateinit var old: InputConnection
        ime {
            old = this
            assertTrue(beginBatchEdit())
            replace("BAN", "family")
            endBatchEdit()
        }
        compose.onNodeWithText("Plantain").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(old.setSelection(1, 4))
            assertTrue(old.beginBatchEdit())
            assertTrue(old.setSelection(0, 6))
        }
        lateinit var fresh: InputConnection
        ime {
            fresh = this
            old.setSelection(0, 6)
            old.commitText("APP", 1)
            old.endBatchEdit()
            old.performEditorAction(EditorInfo.IME_ACTION_GO)
        }
        compose.onNodeWithText("family").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            assertEquals("ami", fresh.getSelectedText(0)?.toString())
            fresh.go()
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("later"))), answers) }
    }

    private fun InputConnection.sendImeKey(code: Int) {
        val start = SystemClock.uptimeMillis()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val key = KeyEvent(start, start + action, action, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE, InputDevice.SOURCE_KEYBOARD)
            assertTrue(sendKeyEvent(key))
        }
    }

    private fun fieldAt(text: String, cursor: Int) {
        val state = compose.onNode(hasSetTextAction()).fetchSemanticsNode().config
        assertEquals(text, state[SemanticsProperties.EditableText].text)
        assertEquals(TextRange(cursor), state[SemanticsProperties.TextSelectionRange])
    }

    // The IME can enqueue each DOWN and UP before Android dispatches the first key.
    private fun InputConnection.postKey(code: Int) {
        val now = SystemClock.uptimeMillis()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            assertTrue(editorView().post {
                assertTrue(sendKeyEvent(KeyEvent(now, now + action, action, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                    KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE, InputDevice.SOURCE_KEYBOARD)))
            })
        }
    }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun aPostedLeftAndLetterCannotSubmitThePreviousMatch() {
        withPromptHost { app, _ ->
            tapField()
            lateinit var connection: InputConnection
            ime { connection = this; replace("BAN", "BAn") }
            fieldAt("BAn", 3)
            compose.onNodeWithText("Banana").assertIsDisplayed()
            compose.runOnIdle {
                connection.postKey(KeyEvent.KEYCODE_DPAD_LEFT)
                connection.postKey(KeyEvent.KEYCODE_N)
            }
            // Appending would spell the same word but leave the cursor one position too far right.
            fieldAt("BAnn", 3)
            compose.runOnIdle { connection.go() }
            fieldAt("BAnn", 3)
            compose.onNodeWithText("No matching item").assertIsDisplayed()
            compose.runOnIdle {
                assertEquals("42", app.scriptPrompt?.prompt?.call)
                assertTrue(ShadowVeloCore.commands.none { "promptAnswered" in it || "promptDeclined" in it })
            }
        }
    }

    private fun leftThenLetter(batch: Boolean, dialog: Boolean = false) {
        show(branchInput, dialog = dialog)
        tapField()
        lateinit var connection: InputConnection
        ime { connection = this; assertTrue(setSelection(4, 4)) }
        compose.runOnIdle {
            if (batch) assertTrue(connection.beginBatchEdit())
            connection.postKey(KeyEvent.KEYCODE_DPAD_LEFT)
            connection.postKey(KeyEvent.KEYCODE_N)
            if (batch) {
                connection.postKey(KeyEvent.KEYCODE_ENTER)
                assertTrue(editorView().post { assertFalse(connection.endBatchEdit()) })
            }
        }
        fieldAt("mainn", 4)
        if (!batch) compose.runOnIdle { assertTrue(answers.isEmpty()); connection.go() }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("mainn")), answers) }
    }

    @Test fun goUsesTheLetterAtTheMovedCursor() = leftThenLetter(batch = false)
    @Test fun batchedEnterUsesTheLetterAtTheMovedCursor() = leftThenLetter(batch = true)
    @Test fun aDialogBatchAlsoTypesAtTheMovedCursor() = leftThenLetter(batch = true, dialog = true)

    @Test fun aCommitImmediatelyAfterLeftUsesTheMovedCursor() {
        show(branchInput)
        tapField()
        ime {
            assertTrue(setSelection(4, 4))
            sendImeKey(KeyEvent.KEYCODE_DPAD_LEFT)
            assertTrue(commitText("!", 1))
            go()
        }
        fieldAt("mai!n", 4)
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("mai!n")), answers) }
    }

    // Robolectric's default layout treats Ctrl+A and Alt+E as ordinary letters.
    private fun InputConnection.postLayoutKey(code: Int, hardware: Boolean, meta: Int = 0, unicode: Int? = null) {
        val now = SystemClock.uptimeMillis()
        val device = if (hardware) 1 else KeyCharacterMap.VIRTUAL_KEYBOARD
        val flags = if (hardware) 0 else KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            assertTrue(editorView().post {
                val key = object : KeyEvent(now, now + action, action, code, 0, meta, device, 0, flags, InputDevice.SOURCE_KEYBOARD) {
                    override fun getUnicodeChar() = unicode ?: super.getUnicodeChar()
                    override fun getUnicodeChar(metaState: Int) = unicode ?: super.getUnicodeChar(metaState)
                }
                if (hardware) editorView().dispatchKeyEvent(key) else assertTrue(sendKeyEvent(key))
            })
        }
    }

    private enum class TabOrder { LateEnd, Refocus, EndFirst, NoBatch, NoTab }

    // Queue each DOWN, UP and batch boundary separately, as they arrive at AndroidComposeView.
    private fun typeAndTab(order: TabOrder) {
        show(filtered.copy(value = ""))
        tapField()
        lateinit var old: InputConnection
        ime { old = this; assertTrue(commitText("BAn", 1)) }
        fieldAt("BAn", 3)
        compose.onNodeWithText("Banana").assertIsDisplayed()
        compose.onNodeWithText("Plantain").assertIsDisplayed()
        val batch = order != TabOrder.NoBatch
        val move = order != TabOrder.NoTab
        compose.runOnIdle {
            if (batch) assertTrue(view.post { assertTrue(old.beginBatchEdit()) })
            old.postLayoutKey(KeyEvent.KEYCODE_N, hardware = true)
            if (order == TabOrder.EndFirst) assertTrue(view.post { assertFalse(old.endBatchEdit()) })
            if (move) old.postLayoutKey(KeyEvent.KEYCODE_TAB, hardware = true)
            if (batch && order != TabOrder.EndFirst) assertTrue(view.post { assertFalse(old.endBatchEdit()) })
        }
        fieldAt("BAnn", 4)
        compose.onNodeWithText("No matching item").assertIsDisplayed()
        if (move) {
            compose.onNode(hasSetTextAction()).assertIsNotFocused()
            compose.runOnIdle {
                assertFalse(old.commitText("a", 1))
                assertFalse(old.performEditorAction(EditorInfo.IME_ACTION_GO))
            }
        }
        when {
            order == TabOrder.Refocus -> {
                // Separate the two taps beyond the double-tap interval.
                compose.mainClock.advanceTimeBy(400)
                tapField()
                ime { go() }
            }
            move -> compose.runOnIdle { old.postLayoutKey(KeyEvent.KEYCODE_ENTER, hardware = true) }
            else -> compose.runOnIdle { old.go() }
        }
        compose.onNodeWithText("No matching item").assertIsDisplayed()
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun tabBeforeBatchEndKeepsTheHardwareLetter() = typeAndTab(TabOrder.LateEnd)
    @Test fun aNewConnectionAfterTabSeesTheMiss() = typeAndTab(TabOrder.Refocus)
    @Test fun tabAfterBatchEndKeepsTheHardwareLetter() = typeAndTab(TabOrder.EndFirst)
    @Test fun tabOutsideABatchKeepsTheHardwareLetter() = typeAndTab(TabOrder.NoBatch)
    @Test fun withoutTabTheSameConnectionSeesTheMiss() = typeAndTab(TabOrder.NoTab)

    @Test fun createAfterTabUsesTheHardwareLetterBeforeTheLateEnd() {
        show(branchInput)
        tapField()
        ime {
            assertTrue(setSelection(4, 4))
            assertTrue(beginBatchEdit())
            postLayoutKey(KeyEvent.KEYCODE_Z, hardware = true)
            postLayoutKey(KeyEvent.KEYCODE_TAB, hardware = true)
            assertTrue(view.post { assertFalse(endBatchEdit()) })
        }
        fieldAt("mainz", 5)
        compose.onNodeWithText("Create").assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("mainz")), answers) }
    }

    @Test fun tabKeepsBothLettersAtTheBatchSelectionButCancelsItsEnterAndGo() {
        show(branchInput, dialog = true)
        tapField()
        lateinit var old: InputConnection
        ime {
            old = this
            assertTrue(beginBatchEdit())
            assertTrue(beginBatchEdit())
            assertTrue(setSelection(1, 3))
            postLayoutKey(KeyEvent.KEYCODE_Z, hardware = true)
            postLayoutKey(KeyEvent.KEYCODE_N, hardware = true)
            postKey(KeyEvent.KEYCODE_ENTER)
            assertTrue(editorView().post { go() })
            postLayoutKey(KeyEvent.KEYCODE_TAB, hardware = true)
        }
        fieldAt("mznn", 3)
        compose.onNodeWithText("Create").assertIsFocused()
        compose.runOnIdle {
            assertFalse(old.endBatchEdit())
            assertFalse(old.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)))
            assertTrue(answers.isEmpty())
        }
        compose.onNodeWithText("Create").performKeyInput { pressKey(Key.Enter) }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("mznn")), answers) }
    }

    @Test fun tabAndEnterBeforeTheNextFrameCannotPickThePreviousRow() {
        show(filtered.copy(value = "BAn"))
        tapField()
        ime {
            assertTrue(setSelection(3, 3))
            assertTrue(beginBatchEdit())
            postLayoutKey(KeyEvent.KEYCODE_N, hardware = true)
            postLayoutKey(KeyEvent.KEYCODE_TAB, hardware = true)
            postLayoutKey(KeyEvent.KEYCODE_ENTER, hardware = true)
        }
        fieldAt("BAnn", 4)
        compose.onNodeWithText("No matching item").assertIsDisplayed()
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun anExplicitClickBeforeTheNextFrameStillChoosesTheDisplayedRow() {
        show(filtered)
        tapField()
        val click = compose.onNodeWithText("Banana").assertIsDisplayed()
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        ime {
            replace("BAN", "APP")
            assertTrue(click())
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("visible"))), answers) }
    }

    @Test fun aFocusRequestAlsoFinishesKeysBeforeLeavingTheField() {
        show(branchInput)
        tapField()
        val focus = compose.onNodeWithText("Create").fetchSemanticsNode().config[SemanticsActions.RequestFocus].action!!
        ime {
            assertTrue(setSelection(4, 4))
            assertTrue(beginBatchEdit())
            postLayoutKey(KeyEvent.KEYCODE_Z, hardware = true)
            assertTrue(view.post { assertTrue(focus()) })
        }
        compose.onNodeWithText("Create").assertIsFocused()
        fieldAt("mainz", 5)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    // Use the window's key map, not an IME key with a hardware-looking device id.
    // Check DOWN acceptance independently of the eventual field and answer.
    private fun postWindowKey(code: Int, meta: Int = 0, host: View = editorView()) {
        val now = SystemClock.uptimeMillis()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            assertTrue(host.post {
                val key = KeyEvent(now, now + action, action, code, 0, meta, 1, 0, 0, InputDevice.SOURCE_KEYBOARD)
                val accepted = host.dispatchKeyEvent(key)
                if (action == KeyEvent.ACTION_DOWN && code in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z) assertTrue(accepted)
            })
        }
    }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun tabAfterDeleteCancelsTheOldGoButLetsCenterChooseTheFocusedRow() {
        withPromptHost { app, _ ->
            tapField()
            ime {
                assertTrue(setSelection(3, 3))
                postKey(KeyEvent.KEYCODE_DEL)
                assertTrue(view.post { go() })
                postWindowKey(KeyEvent.KEYCODE_TAB)
            }
            fieldAt("BA", 2)
            compose.onNodeWithText("Banana").assertIsFocused()
            fun replies() = ShadowVeloCore.commands.filter { "promptAnswered" in it || "promptDeclined" in it }
            compose.runOnIdle {
                assertEquals("42", app.scriptPrompt?.prompt?.call)
                assertTrue(replies().isEmpty())
                postWindowKey(KeyEvent.KEYCODE_DPAD_CENTER)
            }
            compose.runOnIdle {
                assertEquals(listOf("""{"op":"promptAnswered","call":"42","answer":{"ids":["visible"]}}"""), replies())
                assertNull(app.scriptPrompt)
            }
        }
    }

    @Test fun dialogCreateTakesEnterAfterACompletedDeleteBatchAndTab() {
        show(branchInput, dialog = true)
        tapField()
        ime {
            assertTrue(setSelection(4, 4))
            assertTrue(beginBatchEdit())
            postKey(KeyEvent.KEYCODE_DEL)
            assertTrue(editorView().post { assertFalse(endBatchEdit()) })
            postWindowKey(KeyEvent.KEYCODE_TAB)
        }
        fieldAt("mai", 3)
        compose.onNodeWithText("Create").assertIsFocused()
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            postWindowKey(KeyEvent.KEYCODE_ENTER)
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("mai")), answers) }
    }

    @Test fun backspaceAtTheStartLeavesBothCheckboxAndConfirmationUsable() {
        show(fruitPick.copy(multiple = true, value = "BAN"))
        tapField()
        ime {
            assertTrue(setSelection(0, 0))
            postKey(KeyEvent.KEYCODE_DEL)
            postWindowKey(KeyEvent.KEYCODE_TAB)
        }
        fieldAt("BAN", 0)
        val row = compose.onNodeWithText("Banana").assertIsFocused().assertIsOff()
        compose.runOnIdle { postWindowKey(KeyEvent.KEYCODE_SPACE) }
        row.assertIsOn()
        compose.runOnIdle { postWindowKey(KeyEvent.KEYCODE_TAB) }
        compose.onNodeWithText("Use").assertIsFocused()
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            postWindowKey(KeyEvent.KEYCODE_NUMPAD_ENTER)
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("b"))), answers) }
    }

    @Test fun leavingTheFieldAfterAnImeCloseReleasesOnlyTheDeleteHold() {
        show(filtered.copy(value = "kiwi", allowOther = true))
        tapField()
        ime {
            assertTrue(setSelection(4, 4))
            sendImeKey(KeyEvent.KEYCODE_FORWARD_DEL)
            closeConnection()
        }
        fieldAt("kiwi", 4)
        compose.runOnIdle { postWindowKey(KeyEvent.KEYCODE_TAB) }
        compose.onNodeWithText("Use “kiwi”").assertIsFocused()
        compose.runOnIdle { postWindowKey(KeyEvent.KEYCODE_ENTER) }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("kiwi")), answers) }
    }

    @Test fun aDiscardedPreeditAfterDeleteStillBlocksKeyboardActivation() {
        show(branchInput)
        tapField()
        ime {
            assertTrue(setSelection(4, 4))
            sendImeKey(KeyEvent.KEYCODE_DEL)
            assertTrue(beginBatchEdit())
            assertTrue(setComposingText("z", 1))
            closeConnection()
        }
        // Let the delete callback run after the preedit was discarded, before Tab.
        fieldAt("mai", 3)
        compose.runOnIdle { postWindowKey(KeyEvent.KEYCODE_TAB) }
        val create = compose.onNodeWithText("Create").assertIsFocused()
        compose.runOnIdle { postWindowKey(KeyEvent.KEYCODE_ENTER) }
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        create.performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("mai")), answers) }
    }

    private fun batchedTab(delete: Boolean) {
        show(branchInput)
        tapField()
        ime {
            assertTrue(setSelection(4, 4))
            assertTrue(beginBatchEdit())
            if (delete) postKey(KeyEvent.KEYCODE_DEL)
            postKey(KeyEvent.KEYCODE_TAB)
            assertTrue(editorView().post { assertFalse(endBatchEdit()) })
        }
        val text = if (delete) "mai" else "main"
        fieldAt(text, text.length)
        compose.onNodeWithText("Create").assertIsFocused()
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            postWindowKey(KeyEvent.KEYCODE_ENTER)
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text(text)), answers) }
    }

    @Test fun batchedTabUpLeavesCreateReadyForEnter() = batchedTab(delete = false)
    @Test fun batchedTabUpAfterBackspaceLeavesCreateReadyForEnter() = batchedTab(delete = true)

    private fun afterDiscardedPreedit(actions: InputConnection.() -> Unit) {
        show(filtered.copy(value = "BAn"))
        tapField()
        ime {
            assertTrue(setSelection(0, 3))
            assertTrue(beginBatchEdit())
            assertTrue(setComposingText("lost", 1))
        }
        ime(actions)
    }

    @Test fun anArrowCannotAuthorizeGoForALaterCommit() {
        lateinit var next: InputConnection
        afterDiscardedPreedit {
            next = this
            assertTrue(beginBatchEdit())
            sendImeKey(KeyEvent.KEYCODE_DPAD_LEFT)
            go()
            replace("BAn", "APP")
            assertFalse(endBatchEdit())
        }
        fieldAt("APP", 3)
        compose.runOnIdle { assertTrue(answers.isEmpty()); next.go() }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("raw"))), answers) }
    }

    @Test fun anUnchangedCommitCannotAuthorizeGoForALaterEdit() {
        afterDiscardedPreedit {
            assertTrue(beginBatchEdit())
            replace("BAn", "BAn")
            go()
            replace("BAn", "APP")
            assertFalse(endBatchEdit())
        }
        fieldAt("APP", 3)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun aHardwareArrowMovesTheCursorButOnlyAnEditEnablesGo() {
        lateinit var next: InputConnection
        afterDiscardedPreedit {
            next = this
            assertTrue(beginBatchEdit())
            postWindowKey(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertTrue(editorView().post { go(); assertFalse(endBatchEdit()) })
        }
        fieldAt("BAn", 3)
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            assertTrue(next.beginBatchEdit())
            next.sendImeKey(KeyEvent.KEYCODE_DEL)
            next.go()
            assertFalse(next.endBatchEdit())
        }
        fieldAt("BA", 2)
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("visible"))), answers) }
    }

    private fun mixedTab(
        prompt: ScriptPrompt, before: Boolean = false, composing: Boolean = false, endFirst: Boolean = false,
        immediate: Boolean = false, dialog: Boolean = false, spaced: Boolean = false,
    ) {
        val start = if (prompt.input) "main" else "BAn"
        val letter = if (prompt.input) "z" else "n"
        val expected = start + when {
            !endFirst -> letter
            before -> "x$letter"
            else -> "${letter}x"
        }
        show(if (prompt.input) prompt else prompt.copy(value = ""), dialog = dialog)
        tapField()
        // The dialog can have no focused view once its final matching row disappears.
        val host = compose.runOnIdle { editorView() }
        lateinit var old: InputConnection
        ime {
            old = this
            if (!prompt.input) assertTrue(commitText(start, 1))
            assertTrue(setSelection(start.length, start.length))
        }
        fieldAt(start, start.length)
        if (!prompt.input) {
            compose.onNodeWithText("Banana").assertIsDisplayed()
            compose.onNodeWithText("Plantain").assertIsDisplayed()
        }
        fun post(action: InputConnection.() -> Unit) = assertTrue(host.post { old.action() })
        fun edit() = post { assertTrue(if (composing) setComposingText("x", 1) else commitText("x", 1)) }
        fun begin() {
            post { assertTrue(beginBatchEdit()) }
            if (before) edit()
            postWindowKey(if (prompt.input) KeyEvent.KEYCODE_Z else KeyEvent.KEYCODE_N)
        }
        if (spaced) {
            compose.runOnIdle { begin() }
            compose.mainClock.advanceTimeBy(128)
            compose.waitForIdle()
        }
        compose.runOnIdle {
            if (!spaced) begin()
            if (!before) edit()
            if (endFirst) post { assertFalse(endBatchEdit()) }
            postWindowKey(KeyEvent.KEYCODE_TAB)
            if (!endFirst) post { assertFalse(endBatchEdit()) }
            if (immediate) postWindowKey(KeyEvent.KEYCODE_NUMPAD_ENTER)
        }
        if (!immediate) {
            compose.mainClock.advanceTimeBy(128)
            compose.runOnIdle {
                assertTrue(answers.isEmpty())
                postWindowKey(KeyEvent.KEYCODE_ENTER, host = host)
            }
        }
        fieldAt(expected, expected.length)
        if (prompt.input) {
            compose.onNodeWithText("Create").assertIsFocused()
            compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text(expected)), answers) }
        } else {
            compose.onNodeWithText("No matching item").assertIsDisplayed()
            compose.runOnIdle { assertTrue(answers.isEmpty()) }
        }
        compose.runOnIdle {
            assertFalse(old.commitText("late", 1))
            assertFalse(old.performEditorAction(EditorInfo.IME_ACTION_GO))
        }
    }

    @Test fun tabDropsOnlyTheCommitAfterTheHardwareLetter() = mixedTab(filtered)
    @Test fun tabDropsOnlyTheCommitBeforeTheHardwareLetter() = mixedTab(filtered, before = true)
    @Test fun tabDropsOnlyThePreeditAfterTheHardwareLetter() = mixedTab(filtered, composing = true)
    @Test fun tabDropsOnlyThePreeditBeforeTheHardwareLetter() = mixedTab(filtered, before = true, composing = true)
    @Test fun createKeepsTheLetterBeforeAnAbandonedCommit() = mixedTab(branchInput)
    @Test fun createKeepsTheLetterAfterAnAbandonedCommit() = mixedTab(branchInput, before = true)
    @Test fun tabAfterTheOuterEndKeepsTheCommitLast() = mixedTab(filtered, endFirst = true)
    @Test fun tabAfterTheOuterEndKeepsTheCommitFirst() = mixedTab(filtered, before = true, endFirst = true)
    @Test fun createKeepsTheCompletedPreeditAfterTheLetter() = mixedTab(branchInput, composing = true, endFirst = true)
    @Test fun createKeepsTheCompletedPreeditBeforeTheLetter() =
        mixedTab(branchInput, before = true, composing = true, endFirst = true)
    @Test fun immediateNumpadEnterCannotPickTheStaleMatch() = mixedTab(filtered, immediate = true)
    @Test fun immediateNumpadEnterCreatesWithTheAcceptedLetter() = mixedTab(branchInput, immediate = true)
    @Test fun dialogTabAfterAnIdleLetterCannotPickTheOldRow() = mixedTab(filtered, dialog = true, spaced = true)
    @Test fun dialogCreateAfterAnIdleLetterKeepsTheEdit() = mixedTab(branchInput, dialog = true, spaced = true)

    private fun twoSources(complete: Boolean) {
        show(branchInput)
        tapField()
        ime {
            assertTrue(setSelection(1, 3))
            assertTrue(beginBatchEdit())
            assertTrue(setSelection(0, 4))
            assertTrue(commitText("x", 1))
            assertTrue(beginBatchEdit())
            // The source is the API the event arrived through. Both keys carry hardware flags.
            assertTrue(sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A)))
            postWindowKey(KeyEvent.KEYCODE_Z)
            assertTrue(view.post {
                assertTrue(endBatchEdit())
                assertTrue(setComposingText("y", 1))
            })
            postWindowKey(KeyEvent.KEYCODE_N)
            if (complete) assertTrue(view.post { assertFalse(endBatchEdit()) })
            postWindowKey(KeyEvent.KEYCODE_TAB)
            postWindowKey(KeyEvent.KEYCODE_ENTER)
        }
        val expected = if (complete) "xazyn" else "mznn"
        fieldAt(expected, if (complete) 5 else 3)
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text(expected)), answers) }
    }

    @Test fun abandonedEditsKeepOnlyWindowKeysAtThePublishedSelection() = twoSources(complete = false)
    @Test fun completedEditsKeepBothKeySourcesInOrder() = twoSources(complete = true)

    @Test fun cancellingHandwritingCannotPublishTheRestOfTheBatch() {
        show(branchInput)
        tapField()
        val results = mutableListOf<Int>()
        val gesture = InsertGesture.Builder().setInsertionPoint(PointF(-100f, -100f))
            .setTextToInsert("x").setFallbackText("x").build()
        ime {
            assertTrue(setSelection(4, 4))
            assertTrue(beginBatchEdit())
            postWindowKey(KeyEvent.KEYCODE_Z)
            assertTrue(view.post {
                performHandwritingGesture(gesture, Runnable::run) {
                    results.add(it)
                    endBatchEdit()
                }
                assertTrue(commitText("x", 1))
                closeConnection()
            })
        }
        fieldAt("mainz", 5)
        compose.runOnIdle {
            assertEquals(listOf(InputConnection.HANDWRITING_GESTURE_RESULT_CANCELLED), results)
            assertTrue(answers.isEmpty())
        }
    }

    @Test fun explicitCreateWithoutTabUsesAcceptedKeysButNotAbandonedText() {
        show(branchInput)
        tapField()
        val create = compose.onNodeWithText("Create").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        ime {
            assertTrue(setSelection(4, 4))
            assertTrue(beginBatchEdit())
            postWindowKey(KeyEvent.KEYCODE_Z)
            assertTrue(view.post {
                assertTrue(commitText("x", 1))
                assertTrue(create())
            })
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("mainz")), answers) }
    }

    private fun staleActivation(code: Int) {
        show(filtered)
        tapField()
        ime {
            assertTrue(setSelection(3, 3))
            assertTrue(beginBatchEdit())
            postWindowKey(KeyEvent.KEYCODE_N)
            assertTrue(view.post { assertTrue(commitText("x", 1)) })
            postWindowKey(KeyEvent.KEYCODE_TAB)
            postWindowKey(code)
        }
        fieldAt("BANn", 4)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun spaceCannotPickAFilteredOutRow() = staleActivation(KeyEvent.KEYCODE_SPACE)
    @Test fun directionCenterCannotPickAFilteredOutRow() = staleActivation(KeyEvent.KEYCODE_DPAD_CENTER)

    private fun abandonedPreedit(prompt: ScriptPrompt, title: String, answer: PromptAnswer) {
        show(prompt)
        tapField()
        ime {
            assertTrue(beginBatchEdit())
            assertTrue(setComposingText("x", 1))
            postWindowKey(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.META_SHIFT_ON)
            postWindowKey(KeyEvent.KEYCODE_TAB)
        }
        val action = compose.onNodeWithText(title).assertIsFocused()
        compose.runOnIdle { postWindowKey(KeyEvent.KEYCODE_ENTER) }
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        action.performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(listOf(answer), answers) }
    }

    @Test fun aModifierCannotAuthorizeTheOldChoiceButAnExplicitClickCan() =
        abandonedPreedit(filtered, "Banana", PromptAnswer.Ids(listOf("visible")))
    @Test fun anInterruptedCreateNeedsAnEditOrAnExplicitClick() =
        abandonedPreedit(branchInput, "Create", PromptAnswer.Text("main"))
    @Test fun anInterruptedOtherAnswerNeedsAnEditOrAnExplicitClick() =
        abandonedPreedit(filtered.copy(value = "kiwi", allowOther = true), "Use “kiwi”", PromptAnswer.Text("kiwi"))

    @Test fun aCancelledBatchCannotToggleOrConfirmButDirectClicksStillWork() {
        show(fruitPick.copy(multiple = true, value = "BAN"))
        tapField()
        ime {
            assertTrue(beginBatchEdit())
            assertTrue(commitText("x", 1))
            postWindowKey(KeyEvent.KEYCODE_TAB)
            postWindowKey(KeyEvent.KEYCODE_SPACE)
        }
        val choice = compose.onNodeWithText("Banana").assertIsFocused().assertIsOff()
        compose.runOnIdle {
            postWindowKey(KeyEvent.KEYCODE_TAB)
            postWindowKey(KeyEvent.KEYCODE_NUMPAD_ENTER)
        }
        val confirm = compose.onNodeWithText("Use").assertIsFocused()
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        choice.performTouchInput { click() }
        choice.assertIsOn()
        confirm.performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("b"))), answers) }
    }

    @Test fun aStillMatchingChoiceTakesSpaceAfterAMixedBatch() {
        show(filtered)
        tapField()
        ime {
            assertTrue(setSelection(3, 3))
            assertTrue(beginBatchEdit())
            assertTrue(commitText("x", 1))
            postWindowKey(KeyEvent.KEYCODE_A)
            postWindowKey(KeyEvent.KEYCODE_TAB)
            postWindowKey(KeyEvent.KEYCODE_SPACE)
        }
        fieldAt("BANa", 4)
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("visible"))), answers) }
    }

    private fun InputConnection.postUndo(redo: Boolean = false, hardware: Boolean = false, chord: Boolean = false) {
        val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        fun modifier(action: Int, meta: Int) {
            val now = SystemClock.uptimeMillis()
            assertTrue(view.post {
                assertTrue(sendKeyEvent(KeyEvent(now, now, action, KeyEvent.KEYCODE_CTRL_LEFT, 0, meta,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0)))
            })
        }
        if (chord) modifier(KeyEvent.ACTION_DOWN, ctrl)
        // A shortcut has no printable character on Android's virtual keyboard.
        postLayoutKey(KeyEvent.KEYCODE_Z, hardware, if (redo) ctrl or KeyEvent.META_SHIFT_ON else ctrl, unicode = 0)
        if (chord) modifier(KeyEvent.ACTION_UP, 0)
    }

    private enum class MissAction { Enter, Chord, HardwareUndo, Spaced, EnterOnly, UndoOnly, Go }

    private fun undoMiss(action: MissAction, seed: String = "") {
        show(filtered.copy(value = seed))
        tapField()
        lateinit var connection: InputConnection
        ime {
            connection = this
            assertTrue(setSelection(seed.length, seed.length))
            postLayoutKey(KeyEvent.KEYCODE_Z, hardware = true)
        }
        fieldAt(seed + "z", seed.length + 1)
        compose.onNodeWithText("No matching item").assertIsDisplayed()
        if (action == MissAction.Spaced) {
            compose.runOnIdle { connection.postKey(KeyEvent.KEYCODE_ENTER) }
            compose.runOnIdle { assertTrue(answers.isEmpty()) }
        }
        compose.runOnIdle {
            when (action) {
                MissAction.Go -> assertTrue(view.post { connection.go() })
                MissAction.Spaced, MissAction.UndoOnly -> Unit
                else -> connection.postKey(KeyEvent.KEYCODE_ENTER)
            }
            if (action != MissAction.EnterOnly) {
                connection.postUndo(hardware = action == MissAction.HardwareUndo, chord = action == MissAction.Chord)
            }
        }
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        compose.onNode(hasSetTextAction()).assertIsFocused()
        if (action == MissAction.EnterOnly) {
            compose.onNodeWithText("No matching item").assertIsDisplayed()
            return
        }
        fieldAt(seed, seed.length)
        compose.onNodeWithText(if (seed.isEmpty()) "Apple" else "Banana").assertIsDisplayed()
        compose.runOnIdle { connection.go() }
        val expected = if (seed.isEmpty()) "raw" else "visible"
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf(expected))), answers) }
    }

    @Test fun enterOnAMissCannotPickAfterUndo() = undoMiss(MissAction.Enter)
    @Test fun enterOnAMissCannotPickAfterAnUndoChord() = undoMiss(MissAction.Chord)
    @Test fun undoToTwoVisibleOptionsNeedsANewGo() = undoMiss(MissAction.HardwareUndo, "BAN")
    @Test fun undoAfterAnIdleEnterNeedsANewGo() = undoMiss(MissAction.Spaced)
    @Test fun enterAloneLeavesTheMissOpen() = undoMiss(MissAction.EnterOnly)
    @Test fun undoAloneDoesNotPick() = undoMiss(MissAction.UndoOnly)
    @Test fun goOnAMissCannotPickAfterUndo() = undoMiss(MissAction.Go)

    private fun enterAndUndoInOneBatch(enterFirst: Boolean) {
        show(filtered)
        tapField()
        lateinit var connection: InputConnection
        ime { connection = this; assertTrue(setSelection(3, 3)); postLayoutKey(KeyEvent.KEYCODE_Z, hardware = true) }
        fieldAt("BANz", 4)
        compose.runOnIdle {
            assertTrue(connection.beginBatchEdit())
            if (enterFirst) connection.postKey(KeyEvent.KEYCODE_ENTER)
            connection.postUndo()
            if (!enterFirst) connection.postKey(KeyEvent.KEYCODE_ENTER)
        }
        // The Enter callback can return to the window before the outer end.
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            assertFalse(connection.endBatchEdit())
        }
        fieldAt("BAN", 3)
        compose.runOnIdle {
            if (enterFirst) {
                assertTrue(answers.isEmpty())
                connection.go()
            }
            assertEquals(listOf(PromptAnswer.Ids(listOf("visible"))), answers)
        }
    }

    @Test fun batchedEnterBeforeUndoCannotPick() = enterAndUndoInOneBatch(enterFirst = true)
    @Test fun batchedEnterAfterUndoCanPick() = enterAndUndoInOneBatch(enterFirst = false)

    @Test fun aLaterBatchRedoCannotAnswerEitherEnterFromAMiss() {
        show(filtered.copy(value = "z"))
        tapField()
        lateinit var connection: InputConnection
        ime {
            connection = this
            assertTrue(setSelection(0, 1))
            postLayoutKey(KeyEvent.KEYCODE_A, hardware = true)
        }
        fieldAt("a", 1)
        compose.runOnIdle { connection.postUndo() }
        compose.onNodeWithText("No matching item").assertIsDisplayed()
        compose.runOnIdle {
            connection.postKey(KeyEvent.KEYCODE_ENTER)
            connection.postKey(KeyEvent.KEYCODE_NUMPAD_ENTER)
            assertTrue(view.post { assertTrue(connection.beginBatchEdit()) })
            connection.postUndo(redo = true)
            assertTrue(view.post { assertFalse(connection.endBatchEdit()) })
        }
        fieldAt("a", 1)
        compose.onNodeWithText("Apple").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            connection.postKey(KeyEvent.KEYCODE_ENTER)
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("raw"))), answers) }
    }

    @Test fun redoCannotReviveEnterEvenWhenItRestoresTheSameMatchingFilter() {
        show(filtered.copy(value = ""))
        tapField()
        lateinit var connection: InputConnection
        ime { connection = this; postLayoutKey(KeyEvent.KEYCODE_A, hardware = true) }
        fieldAt("a", 1)
        compose.runOnIdle {
            connection.postKey(KeyEvent.KEYCODE_ENTER)
            connection.postUndo()
            assertTrue(view.post { assertEquals("", connection.getTextBeforeCursor(8, 0).toString()) })
            connection.postUndo(redo = true)
        }
        fieldAt("a", 1)
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            connection.postKey(KeyEvent.KEYCODE_ENTER)
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("raw"))), answers) }
    }

    @Test fun enterAfterUndoUsesTheNewFilterOnTheSameConnection() {
        show(filtered)
        tapField()
        lateinit var connection: InputConnection
        ime { connection = this; assertTrue(setSelection(3, 3)); postLayoutKey(KeyEvent.KEYCODE_Z, hardware = true) }
        fieldAt("BANz", 4)
        compose.runOnIdle {
            connection.postKey(KeyEvent.KEYCODE_ENTER)
            connection.postUndo()
            assertTrue(view.post { assertEquals("BAN", connection.getTextBeforeCursor(8, 0).toString()) })
            connection.postKey(KeyEvent.KEYCODE_ENTER)
        }
        fieldAt("BAN", 3)
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("visible"))), answers) }
    }

    @Test fun selectionAndAnEmptyBatchKeepAValidEnter() {
        show(filtered)
        tapField()
        ime {
            sendImeKey(KeyEvent.KEYCODE_ENTER)
            assertTrue(beginBatchEdit())
            assertFalse(endBatchEdit())
            assertTrue(beginBatchEdit())
            assertTrue(setSelection(0, 3))
            assertFalse(endBatchEdit())
            assertTrue(answers.isEmpty())
        }
        val field = compose.onNode(hasSetTextAction()).fetchSemanticsNode().config
        assertEquals(TextRange(0, 3), field[SemanticsProperties.TextSelectionRange])
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("visible"))), answers) }
    }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun aPeerCanEndTheQuestionAfterUndoBeforeTheNewEnterReturns() {
        withPromptHost { app, conn ->
            tapField()
            lateinit var connection: InputConnection
            ime { connection = this; assertTrue(setSelection(3, 3)); postLayoutKey(KeyEvent.KEYCODE_Z, hardware = true) }
            fieldAt("BANz", 4)
            compose.runOnIdle {
                connection.postUndo()
                connection.postKey(KeyEvent.KEYCODE_ENTER)
                assertTrue(view.post {
                    assertEquals("BAN", connection.getTextBeforeCursor(8, 0).toString())
                    conn.receivePrompt(conn, ScriptPrompt("42", ended = true))
                    assertNull(app.scriptPrompt)
                    conn.receivePrompt(conn, filtered.copy(value = "family"))
                })
            }
            compose.onNodeWithText("Plantain").assertIsDisplayed()
            compose.onNode(hasSetTextAction()).assertIsNotFocused()
            compose.runOnIdle {
                assertTrue(ShadowVeloCore.commands.none { "promptAnswered" in it || "promptDeclined" in it })
                assertFalse(connection.performEditorAction(EditorInfo.IME_ACTION_GO))
            }
            tapField()
            ime { sendImeKey(KeyEvent.KEYCODE_ENTER) }
            compose.runOnIdle {
                assertEquals(listOf("""{"op":"promptAnswered","call":"42","answer":{"ids":["later"]}}"""),
                    ShadowVeloCore.commands.filter { "promptAnswered" in it })
            }
        }
    }

    @Test fun aPostedLetterReplacesTheWholeFilterAfterCtrlA() {
        show(filtered)
        tapField()
        lateinit var connection: InputConnection
        ime { connection = this; assertTrue(setSelection(3, 3)) }
        compose.runOnIdle {
            val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
            val now = SystemClock.uptimeMillis()
            fun postCtrl(action: Int) {
                assertTrue(editorView().post {
                    assertTrue(connection.sendKeyEvent(KeyEvent(now, now + action, action, KeyEvent.KEYCODE_CTRL_LEFT, 0,
                        if (action == KeyEvent.ACTION_DOWN) ctrl else 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                        KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE, InputDevice.SOURCE_KEYBOARD)))
                })
            }
            postCtrl(KeyEvent.ACTION_DOWN)
            connection.postLayoutKey(KeyEvent.KEYCODE_A, hardware = false, meta = ctrl, unicode = 0)
            postCtrl(KeyEvent.ACTION_UP)
            connection.postKey(KeyEvent.KEYCODE_Z)
        }
        fieldAt("z", 1)
        compose.runOnIdle { connection.go() }
        compose.onNodeWithText("No matching item").assertIsDisplayed()
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    private fun mixedAccent(hardwareFirst: Boolean) {
        show(branchInput)
        tapField()
        lateinit var connection: InputConnection
        ime { connection = this; assertTrue(setSelection(4, 4)) }
        compose.runOnIdle {
            connection.postLayoutKey(KeyEvent.KEYCODE_E, hardwareFirst, KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON,
                KeyCharacterMap.COMBINING_ACCENT or 0x00b4)
        }
        fieldAt("main", 4)
        compose.runOnIdle { connection.postLayoutKey(KeyEvent.KEYCODE_E, !hardwareFirst) }
        fieldAt("mainé", 5)
        compose.runOnIdle { connection.postLayoutKey(KeyEvent.KEYCODE_A, hardwareFirst) }
        fieldAt("mainéa", 6)
        compose.runOnIdle { connection.go() }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("mainéa")), answers) }
    }

    @Test fun anImeAccentCombinesWithTheNextHardwareLetterOnly() = mixedAccent(hardwareFirst = false)
    @Test fun aHardwareAccentCombinesWithTheNextImeLetterOnly() = mixedAccent(hardwareFirst = true)

    @Test fun aHardwareLetterInsideAnImeBatchFollowsTheImeAccent() {
        show(branchInput, dialog = true)
        tapField()
        lateinit var connection: InputConnection
        ime {
            connection = this
            assertTrue(beginBatchEdit())
            assertTrue(setSelection(1, 3))
            postLayoutKey(KeyEvent.KEYCODE_E, hardware = false, meta = KeyEvent.META_ALT_ON,
                unicode = KeyCharacterMap.COMBINING_ACCENT or 0x00b4)
            postLayoutKey(KeyEvent.KEYCODE_E, hardware = true)
        }
        compose.runOnIdle {
            assertTrue(connection.commitText("!", 1))
            connection.go()
            assertTrue(answers.isEmpty())
            assertFalse(connection.endBatchEdit())
        }
        fieldAt("mé!n", 3)
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("mé!n")), answers) }
    }

    private fun editAfterEnter(meta: Int) {
        show(filtered)
        tapField()
        lateinit var connection: InputConnection
        ime { connection = this; replace("BAN", "BAz") }
        fieldAt("BAz", 3)
        compose.runOnIdle {
            connection.postLayoutKey(KeyEvent.KEYCODE_ENTER, hardware = false, meta = meta)
            assertTrue(editorView().post { assertTrue(connection.deleteSurroundingText(1, 0)) })
        }
        fieldAt("BA", 2)
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            connection.go()
            assertEquals(listOf(PromptAnswer.Ids(listOf("visible"))), answers)
        }
    }

    @Test fun aLaterEditCannotTurnShiftEnterIntoAMatch() = editAfterEnter(KeyEvent.META_SHIFT_ON)
    @Test fun aLaterEditCannotTurnFunctionEnterIntoAMatch() = editAfterEnter(KeyEvent.META_FUNCTION_ON)

    @Test fun aContextMenuCutCannotReachTheNextConnectionsSelection() {
        show(branchInput)
        tapField()
        lateinit var fresh: InputConnection
        ime {
            assertTrue(setSelection(1, 3))
            performContextMenuAction(android.R.id.cut)
            fresh = checkNotNull(editorView().onCreateInputConnection(EditorInfo()))
            fresh.replace("main", "fresh")
            assertTrue(fresh.setSelection(0, 5))
            assertFalse(performContextMenuAction(android.R.id.cut))
        }
        compose.runOnIdle {
            assertEquals("fresh", fresh.getSelectedText(0)?.toString())
            fresh.go()
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("fresh")), answers) }
    }

    @Test fun anImeActionOtherThanGoCannotSubmitTheFilter() {
        show(filtered)
        tapField()
        ime {
            performEditorAction(EditorInfo.IME_ACTION_SEARCH)
            performEditorAction(EditorInfo.IME_ACTION_SEND)
            performEditorAction(EditorInfo.IME_ACTION_DONE)
        }
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        ime { go() }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("visible"))), answers) }
    }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun anImeLetterAndBackspaceCannotTurnAMissIntoAnAnswer() {
        withPromptHost { app, _ ->
            tapField()
            lateinit var connection: InputConnection
            ime { connection = this; replace("BAN", "BAz") }
            fieldAt("BAz", 3)
            compose.onNodeWithText("No matching item").assertIsDisplayed()
            compose.runOnIdle {
                connection.postKey(KeyEvent.KEYCODE_N)
                connection.postKey(KeyEvent.KEYCODE_DEL)
                connection.postKey(KeyEvent.KEYCODE_ENTER)
            }
            fieldAt("BAz", 3)
            compose.onNodeWithText("No matching item").assertIsDisplayed()
            compose.runOnIdle {
                assertEquals("42", app.scriptPrompt?.prompt?.call)
                assertTrue(ShadowVeloCore.commands.none { "promptAnswered" in it || "promptDeclined" in it })
            }
        }
    }

    @Test fun deletingAnImeLetterRestoresTheOriginalInputBeforeGo() {
        show(branchInput)
        tapField()
        lateinit var connection: InputConnection
        ime {
            connection = this
            assertTrue(setSelection(4, 4))
            sendImeKey(KeyEvent.KEYCODE_Z)
            sendImeKey(KeyEvent.KEYCODE_DEL)
        }
        fieldAt("main", 4)
        compose.runOnIdle { connection.go() }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("main")), answers) }
    }

    private fun deleteAndEnterInBatch(dialog: Boolean, enter: Int) {
        show(branchInput, dialog = dialog)
        tapField()
        ime {
            assertTrue(setSelection(4, 4))
            assertTrue(beginBatchEdit())
            postKey(KeyEvent.KEYCODE_DEL)
            postKey(enter)
            assertTrue(editorView().post { assertFalse(endBatchEdit()) })
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("mai")), answers) }
    }

    @Test fun dialogBatchDeliversTheFirstEnter() = deleteAndEnterInBatch(true, KeyEvent.KEYCODE_ENTER)
    @Test fun overlayBatchDeliversTheFirstNumpadEnter() = deleteAndEnterInBatch(false, KeyEvent.KEYCODE_NUMPAD_ENTER)

    @Test fun anEmptyBatchCannotLoseGoWhileTheKeyReturnsToTheWindow() {
        show(branchInput)
        tapField()
        lateinit var connection: InputConnection
        ime {
            connection = this
            assertTrue(setSelection(4, 4))
            sendImeKey(KeyEvent.KEYCODE_DEL)
            go()
            assertTrue(beginBatchEdit())
        }
        fieldAt("mai", 3)
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            assertFalse(connection.endBatchEdit())
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("mai")), answers) }
    }

    @Test fun nestedEditsIncludeRawKeysAndTheFinalCommitBeforeSubmittingOnce() {
        show(branchInput, dialog = true)
        tapField()
        lateinit var connection: InputConnection
        ime {
            connection = this
            assertTrue(beginBatchEdit())
            replace("main", "가")
            assertTrue(beginBatchEdit())
            sendImeKey(KeyEvent.KEYCODE_N)
            assertTrue(commitText("x", 1))
            sendImeKey(KeyEvent.KEYCODE_DEL)
            sendImeKey(KeyEvent.KEYCODE_ENTER)
            go()
            assertTrue(endBatchEdit())
        }
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            assertTrue(connection.commitText("!", 1))
            assertFalse(connection.endBatchEdit())
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("가n!")), answers) }
    }

    @Test fun aRawKeyFinishesPreeditAndPreservesTheNextComposingRange() {
        show(branchInput)
        tapField()
        lateinit var connection: InputConnection
        ime {
            connection = this
            assertTrue(setSelection(1, 3))
            assertTrue(setComposingText("반", 1))
        }
        fieldAt("m반n", 2)
        compose.runOnIdle {
            connection.sendImeKey(KeyEvent.KEYCODE_X)
            assertTrue(connection.setComposingText("ㅇ", 1))
            assertTrue(connection.setComposingText("완", 1))
            assertTrue(connection.finishComposingText())
            connection.sendImeKey(KeyEvent.KEYCODE_ENTER)
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("m반x완n")), answers) }
    }

    @Test fun createReadsTheRawKeyAndCommitBeforeTheNextFrame() {
        show(branchInput)
        tapField()
        val create = compose.onNodeWithText("Create").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        ime {
            assertTrue(setSelection(4, 0))
            sendImeKey(KeyEvent.KEYCODE_Z)
            assertTrue(commitText("!", 1))
            assertTrue(create())
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("z!")), answers) }
    }

    @Test fun rawTextInvalidatesThePreviousUseButton() {
        show(filtered.copy(value = "kiwi", allowOther = true))
        tapField()
        val old = compose.onNodeWithText("Use “kiwi”").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        ime {
            assertTrue(setSelection(4, 4))
            sendImeKey(KeyEvent.KEYCODE_S)
            old()
        }
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        compose.onNodeWithText("Use “kiwis”").performClick()
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("kiwis")), answers) }
    }

    @Test fun replacingAnUnfinishedCommitDiscardsItsRawKeysAndEnter() {
        show(branchInput)
        tapField()
        ime {
            assertTrue(setSelection(4, 4))
            assertTrue(beginBatchEdit())
            sendImeKey(KeyEvent.KEYCODE_N)
            assertTrue(commitText("x", 1))
            sendImeKey(KeyEvent.KEYCODE_ENTER)
            checkNotNull(editorView().onCreateInputConnection(EditorInfo())).go()
        }
        fieldAt("main", 4)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun rawGraphemesUseTheLayoutAndAreDeletedOncePerDown() {
        show(branchInput)
        tapField()
        ime {
            // A keyboard layout can produce an accent or a supplementary code point.
            fun mapped(unicode: Int, meta: Int = 0) {
                assertTrue(sendKeyEvent(object : KeyEvent(1L, 1L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, 0, meta) {
                    override fun getUnicodeChar() = unicode
                }))
            }
            assertTrue(setSelection(0, 4))
            mapped(KeyCharacterMap.COMBINING_ACCENT or 0x00b4)
            mapped('e'.code)
            mapped('A'.code, KeyEvent.META_SHIFT_ON)
            mapped(0x1f600)
            mapped(0x1f601)
            assertEquals("éA😀😁", getTextBeforeCursor(20, 0).toString())
            sendImeKey(KeyEvent.KEYCODE_DEL)
            sendImeKey(KeyEvent.KEYCODE_DEL)
            go()
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("éA")), answers) }
    }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun aPeerCanFinishBeforeTheBatchedEnterArrives() {
        withPromptHost { app, conn ->
            tapField()
            ime {
                assertTrue(setSelection(3, 3))
                assertTrue(beginBatchEdit())
                sendImeKey(KeyEvent.KEYCODE_DEL)
                sendImeKey(KeyEvent.KEYCODE_ENTER)
                assertFalse(endBatchEdit())
                conn.receivePrompt(conn, ScriptPrompt("42", ended = true))
                assertNull(app.scriptPrompt)
            }
            compose.runOnIdle { assertTrue(ShadowVeloCore.commands.none { "promptAnswered" in it }) }
        }
    }

    @Test fun aBatchedLayoutCharacterUsesTheCodePointAtKeyDown() {
        show(branchInput, dialog = true)
        tapField()
        ime {
            assertTrue(beginBatchEdit())
            assertTrue(setSelection(0, 4))
            assertTrue(sendKeyEvent(object : KeyEvent(1L, 1L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, 0, KeyEvent.META_ALT_RIGHT_ON) {
                override fun getUnicodeChar() = 0x1f600
            }))
            assertTrue(commitText("!", 1))
            assertFalse(endBatchEdit())
        }
        fieldAt("😀!", 3)
    }

    @Test fun aPreviousKeyCannotDeliverGoBeforeTheLastKeyIsRetired() {
        show(branchInput)
        tapField()
        ime {
            assertTrue(setSelection(4, 4))
            sendImeKey(KeyEvent.KEYCODE_DEL)
            assertTrue(editorView().post { closeConnection() })
            sendImeKey(KeyEvent.KEYCODE_DEL)
            go()
        }
        fieldAt("ma", 2)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun aRetiredModifiedEnterCannotReachTheReplacement() {
        show(branchInput)
        tapField()
        ime {
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                assertTrue(sendKeyEvent(KeyEvent(1L, 1L, action, KeyEvent.KEYCODE_ENTER, 0, KeyEvent.META_FUNCTION_ON,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD, InputDevice.SOURCE_KEYBOARD)))
            }
            checkNotNull(editorView().onCreateInputConnection(EditorInfo()))
        }
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun anAcceptedCommitAfterBackspaceCanSubmitBeforeClosing() {
        show(branchInput)
        tapField()
        ime {
            assertTrue(setSelection(4, 4))
            sendImeKey(KeyEvent.KEYCODE_DEL)
            assertTrue(commitText("z", 1))
            go()
            closeConnection()
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("maiz")), answers) }
    }

    @Test fun aKeyOnlyBatchFinishesAtItsOwnSelectionOnReplacement() {
        show(branchInput)
        tapField()
        ime {
            assertTrue(beginBatchEdit())
            assertTrue(setSelection(1, 3))
            sendImeKey(KeyEvent.KEYCODE_N)
            sendImeKey(KeyEvent.KEYCODE_DEL)
            sendImeKey(KeyEvent.KEYCODE_ENTER)
            checkNotNull(editorView().onCreateInputConnection(EditorInfo())).go()
        }
        fieldAt("mn", 1)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun aShiftedLetterUsesTheKeyMapAndDoesNotRepeatOnUp() {
        show(branchInput)
        tapField()
        ime {
            assertTrue(setSelection(0, 4))
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                assertTrue(sendKeyEvent(KeyEvent(1L, 1L, action, KeyEvent.KEYCODE_Z, 0, KeyEvent.META_SHIFT_ON,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD, InputDevice.SOURCE_KEYBOARD)))
            }
            assertTrue(commitText("!", 1))
            go()
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("Z!")), answers) }
    }

    private fun deleteThenType(dialog: Boolean, posted: Boolean = false, selected: Boolean = false, batch: Boolean = false) {
        show(filtered, dialog = dialog)
        tapField()
        lateinit var connection: InputConnection
        ime { connection = this; assertTrue(setSelection(if (selected) 0 else 3, 3)) }
        compose.runOnIdle {
            // Already queued IME messages need not wait for the window to dispatch a synthetic key.
            fun deliver(action: InputConnection.() -> Unit) {
                if (posted) assertTrue(editorView().post { connection.action() }) else connection.action()
            }
            if (batch) assertTrue(connection.beginBatchEdit())
            deliver { sendImeKey(KeyEvent.KEYCODE_DEL) }
            deliver { assertTrue(commitText("z", 1)) }
            deliver { go() }
            if (batch) assertFalse(connection.endBatchEdit())
        }
        val expected = if (selected) "z" else "BAz"
        fieldAt(expected, expected.length)
        compose.onNodeWithText("No matching item").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            assertEquals(expected, connection.getTextBeforeCursor(10, 0).toString())
        }
    }

    @Test fun separateImeMessagesKeepTheLetterFollowingDeleteInADialog() = deleteThenType(true, posted = true)
    @Test fun separateImeMessagesKeepTheLetterFollowingDeleteInAnOverlay() = deleteThenType(false, posted = true)
    @Test fun immediateGoUsesTheLetterFollowingDelete() = deleteThenType(true)
    @Test fun deletingASelectionCannotDeleteTheNextLetter() = deleteThenType(false, selected = true)
    @Test fun batchedDeleteAndCommitLeaveTheMissOpen() = deleteThenType(true, batch = true)

    private fun twoDeletes(dialog: Boolean, batch: Boolean, split: Boolean, close: Boolean) {
        show(branchInput, dialog = dialog)
        tapField()
        lateinit var first: InputConnection
        ime { first = this; assertTrue(setSelection(4, 4)) }
        lateinit var next: InputConnection
        compose.runOnIdle {
            if (batch) assertTrue(first.beginBatchEdit())
            first.sendImeKey(KeyEvent.KEYCODE_DEL)
            if (!split) first.sendImeKey(KeyEvent.KEYCODE_DEL)
            if (close) first.closeConnection()
            next = checkNotNull(editorView().onCreateInputConnection(EditorInfo()))
            if (split) {
                next.sendImeKey(KeyEvent.KEYCODE_DEL)
                next.go()
            }
        }
        fieldAt("ma", 2)
        compose.runOnIdle {
            if (!split) {
                assertTrue(answers.isEmpty())
                next.go()
            }
            assertEquals(listOf(PromptAnswer.Text("ma")), answers)
        }
    }

    @Test fun bothDeletesSurviveReplacementInADialog() = twoDeletes(true, batch = false, split = false, close = false)
    @Test fun bothDeletesSurviveCloseInAnOverlay() = twoDeletes(false, batch = true, split = false, close = true)
    @Test fun goIncludesDeletesOnBothConnections() = twoDeletes(false, batch = false, split = true, close = false)
    @Test fun goIncludesTheDeleteTransferredFromAnOpenBatch() = twoDeletes(true, batch = true, split = true, close = true)

    @Test fun aDeleteInsideNestedEditsUsesTheSelectionAtThatPoint() {
        show(branchInput)
        tapField()
        ime {
            assertTrue(beginBatchEdit())
            replace("main", "abcde")
            assertTrue(beginBatchEdit())
            assertTrue(setSelection(4, 1))
            sendImeKey(KeyEvent.KEYCODE_DEL)
            assertTrue(endBatchEdit())
            assertTrue(setComposingText("바", 1))
            assertTrue(commitText("밤", 1))
            go()
            assertTrue(answers.isEmpty())
            assertFalse(endBatchEdit())
        }
        fieldAt("a밤e", 2)
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("a밤e")), answers) }
    }

    @Test fun deletingDuringCompositionFinishesItBeforeTheNextCommit() {
        show(branchInput, dialog = true)
        tapField()
        ime {
            assertTrue(setSelection(2, 2))
            assertTrue(setComposingText("한글", 1))
            sendImeKey(KeyEvent.KEYCODE_DEL)
            assertTrue(commitText("국", 1))
            go()
        }
        fieldAt("ma한국in", 4)
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("ma한국in")), answers) }
    }

    @Test fun repeatedDeleteRemovesWholeGraphemesAndStopsAtTheStart() {
        val prefix = "e\u0301👩‍💻"
        show(branchInput.copy(value = prefix + "end"))
        tapField()
        lateinit var c: InputConnection
        ime {
            c = this
            assertTrue(setSelection(prefix.length, prefix.length))
            sendImeKey(KeyEvent.KEYCODE_DEL)
        }
        fieldAt("e\u0301end", 2)
        compose.runOnIdle {
            c.sendImeKey(KeyEvent.KEYCODE_DEL)
            c.sendImeKey(KeyEvent.KEYCODE_DEL)
            assertTrue(c.commitText("z", 1))
        }
        fieldAt("zend", 1)
    }

    @Test fun forwardDeleteUsesTheNewCursorAndStopsAtTheEnd() {
        show(branchInput.copy(value = "x😀"))
        tapField()
        ime {
            assertTrue(setSelection(1, 1))
            sendImeKey(KeyEvent.KEYCODE_FORWARD_DEL)
            sendImeKey(KeyEvent.KEYCODE_FORWARD_DEL)
            assertTrue(commitText("!", 1))
            go()
        }
        fieldAt("x!", 2)
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("x!")), answers) }
    }

    @Test fun abandoningACommitAfterDeleteCannotReplayEitherEditOrGo() {
        show(filtered)
        tapField()
        ime {
            assertTrue(setSelection(3, 3))
            assertTrue(beginBatchEdit())
            sendImeKey(KeyEvent.KEYCODE_DEL)
            assertTrue(commitText("z", 1))
            go()
            closeConnection()
        }
        ime { go() }
        fieldAt("BAN", 3)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun anImmediateRestartCannotSubmitThePreviousKeysGo() {
        show(branchInput)
        tapField()
        lateinit var next: InputConnection
        ime {
            assertTrue(setSelection(4, 4))
            sendImeKey(KeyEvent.KEYCODE_DEL)
            go()
            next = checkNotNull(editorView().onCreateInputConnection(EditorInfo()))
            next.go()
        }
        fieldAt("mai", 3)
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            next.go()
            assertEquals(listOf(PromptAnswer.Text("mai")), answers)
        }
    }

    @Test fun aNewBatchCanReplaceTextAndDeleteFromItsOwnCommit() {
        show(branchInput, dialog = true)
        tapField()
        ime {
            assertTrue(setSelection(4, 4))
            assertTrue(beginBatchEdit())
            sendImeKey(KeyEvent.KEYCODE_DEL)
            val next = checkNotNull(editorView().onCreateInputConnection(EditorInfo()))
            assertTrue(next.beginBatchEdit())
            next.replace("main", "family")
            next.sendImeKey(KeyEvent.KEYCODE_DEL)
            next.go()
            assertFalse(next.endBatchEdit())
        }
        fieldAt("famil", 5)
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("famil")), answers) }
    }

    @Test fun anAbandonedEditCannotQueueGoBeforeAFutureReplacement() {
        show(branchInput)
        tapField()
        ime {
            assertTrue(beginBatchEdit())
            replace("main", "lost")
            closeConnection()
            val next = checkNotNull(editorView().onCreateInputConnection(EditorInfo()))
            assertTrue(next.beginBatchEdit())
            next.go()
            next.replace("main", "family")
            assertFalse(next.endBatchEdit())
        }
        fieldAt("family", 6)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun anAccessibilityReplacementSupersedesAnOpenDeleteAndGo() {
        show(branchInput)
        tapField()
        val setText = compose.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsActions.SetText].action!!
        ime {
            assertTrue(setSelection(4, 4))
            assertTrue(beginBatchEdit())
            sendImeKey(KeyEvent.KEYCODE_DEL)
            go()
            assertTrue(setText(AnnotatedString("family")))
            assertFalse(endBatchEdit())
        }
        fieldAt("family", 6)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    private fun handwritingAfterDelete(abort: Boolean) {
        show(filtered, dialog = true)
        tapField()
        val gesture = InsertGesture.Builder().setInsertionPoint(PointF(-100f, -100f))
            .setTextToInsert("z").setFallbackText("z").build()
        val results = mutableListOf<Int>()
        ime {
            assertTrue(setSelection(3, 3))
            assertTrue(beginBatchEdit())
            sendImeKey(KeyEvent.KEYCODE_DEL)
            performHandwritingGesture(gesture, Runnable::run) { results.add(it) }
            go()
            if (abort) closeConnection() else assertFalse(endBatchEdit())
        }
        fieldAt(if (abort) "BAN" else "BAz", 3)
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            val status = if (abort) InputConnection.HANDWRITING_GESTURE_RESULT_CANCELLED else InputConnection.HANDWRITING_GESTURE_RESULT_FALLBACK
            assertEquals(listOf(status), results)
        }
    }

    @Test fun handwritingFallbackFollowsDeleteInTheSameBatch() = handwritingAfterDelete(abort = false)
    @Test fun closingTheBatchCancelsTheUndeliveredGesture() = handwritingAfterDelete(abort = true)

    private fun missedSelection(fallback: String?, range: Boolean = false): HandwritingGesture {
        // Miss the letters inside the field so Compose must decide whether to use the fallback.
        val box = compose.onNodeWithTag("palette-input", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val location = IntArray(2)
        compose.runOnIdle { view.getLocationOnScreen(location) }
        val x = location[0] + box.right - 40f
        val y = location[1] + box.center.y
        val area = RectF(x - 10f, y - 10f, x + 10f, y + 10f)
        return if (range) {
            SelectRangeGesture.Builder().setGranularity(HandwritingGesture.GRANULARITY_CHARACTER)
                .setSelectionStartArea(RectF(area).apply { offset(-32f, 0f) }).setSelectionEndArea(area)
                .apply { if (fallback != null) setFallbackText(fallback) }.build()
        } else {
            SelectGesture.Builder().setGranularity(HandwritingGesture.GRANULARITY_CHARACTER).setSelectionArea(area)
                .apply { if (fallback != null) setFallbackText(fallback) }.build()
        }
    }

    private fun selectAfterCopy(fallback: String?, range: Boolean = false, click: Boolean = false, end: Boolean = false) {
        show(branchInput)
        tapField()
        val gesture = missedSelection(fallback, range)
        val results = mutableListOf<Int>()
        lateinit var connection: InputConnection
        ime {
            connection = this
            assertTrue(setSelection(0, 4))
            assertTrue(beginBatchEdit())
            performContextMenuAction(android.R.id.copy)
            performHandwritingGesture(gesture, Runnable::run) { results.add(it) }
        }
        val field = compose.onNode(hasSetTextAction()).fetchSemanticsNode().config
        assertEquals("main", field[SemanticsProperties.EditableText].text)
        assertEquals(TextRange(0, 4), field[SemanticsProperties.TextSelectionRange])
        assertTrue(results.isEmpty())
        assertTrue(answers.isEmpty())
        if (end) {
            compose.runOnIdle { assertFalse(connection.endBatchEdit()) }
            fieldAt("", 0)
        }
        val create = compose.onNodeWithText("Create").assertIsDisplayed()
        if (click) create.performSemanticsAction(SemanticsActions.OnClick) else create.performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(listOf(PromptAnswer.Text(if (end) "" else "main")), answers)
            val result = when {
                end -> InputConnection.HANDWRITING_GESTURE_RESULT_FALLBACK
                fallback == null -> InputConnection.HANDWRITING_GESTURE_RESULT_FAILED
                else -> InputConnection.HANDWRITING_GESTURE_RESULT_CANCELLED
            }
            assertEquals(listOf(result), results)
        }
    }

    @Test fun tappingCreateCancelsAnEmptySelectionFallback() = selectAfterCopy("")
    @Test fun clickingCreateCancelsAnEmptySelectionFallback() = selectAfterCopy("", click = true)
    @Test fun tappingCreateCancelsAnEmptyRangeFallback() = selectAfterCopy("", range = true)
    @Test fun tappingCreateCancelsANonemptySelectionFallback() = selectAfterCopy("x")
    @Test fun aSelectionWithoutFallbackCanFinishOnTap() = selectAfterCopy(null)
    @Test fun endingTheBatchAppliesTheEmptyFallbackBeforeCreate() = selectAfterCopy("", end = true)

    private fun selectAfterTab(range: Boolean, fallback: String? = "", filter: String = "", blocked: Boolean = false) {
        show(fruitPick.copy(value = filter))
        tapField()
        val gesture = missedSelection(fallback, range)
        val results = mutableListOf<Int>()
        ime {
            assertTrue(setSelection(filter.length, filter.length))
            assertTrue(beginBatchEdit())
            sendImeKey(KeyEvent.KEYCODE_TAB)
            performHandwritingGesture(gesture, Runnable::run) { results.add(it) }
            assertTrue(results.isEmpty())
            assertFalse(endBatchEdit())
        }
        if (filter.isEmpty()) {
            compose.onNodeWithText("Apple").assertIsFocused()
            compose.runOnIdle { postWindowKey(KeyEvent.KEYCODE_TAB) }
        }
        val banana = compose.onNodeWithText("Banana").assertIsFocused()
        fieldAt(filter, filter.length)
        compose.runOnIdle {
            assertEquals(listOf(InputConnection.HANDWRITING_GESTURE_RESULT_CANCELLED), results)
            assertTrue(answers.isEmpty())
            postWindowKey(KeyEvent.KEYCODE_ENTER)
        }
        if (blocked) {
            compose.runOnIdle { assertTrue(answers.isEmpty()) }
            banana.performSemanticsAction(SemanticsActions.OnClick)
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("b"))), answers) }
    }

    @Test fun anEmptyFallbackAfterTabLetsEnterChooseTheNextRow() = selectAfterTab(range = false)
    @Test fun anEmptyRangeFallbackAfterTabLetsEnterChooseTheNextRow() = selectAfterTab(range = true)
    @Test fun tabWithACaretAndEmptyFallbackKeepsTheFilteredRowUsable() = selectAfterTab(range = false, filter = "BAn")
    @Test fun tabWithoutFallbackKeepsTheNextRowUsable() = selectAfterTab(range = false, fallback = null)
    @Test fun tabWithDiscardedTextStillBlocksEnter() = selectAfterTab(range = true, fallback = "x", blocked = true)

    private fun cursorBeforeTab(
        cursor: Int, range: Boolean = false, blocked: Boolean = false, lateSelection: Boolean = false,
        expectedText: String = "BAn", prepare: InputConnection.() -> Unit = {}, queue: InputConnection.() -> Unit,
    ) = withPromptHost { app, _ ->
        tapField()
        lateinit var connection: InputConnection
        ime {
            connection = this
            replace("BAN", "BAn")
            prepare()
        }
        val gesture = missedSelection("", range)
        val results = mutableListOf<Int>()
        compose.runOnIdle {
            assertTrue(connection.beginBatchEdit())
            connection.queue()
            connection.postKey(KeyEvent.KEYCODE_TAB)
            assertTrue(view.post {
                connection.performHandwritingGesture(gesture, Runnable::run) { results.add(it) }
                assertTrue(results.isEmpty())
            })
        }
        if (lateSelection) {
            compose.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.SetSelection) {
                assertTrue(it(1, 3, false))
            }
            compose.runOnIdle { assertEquals("An", connection.getSelectedText(0)?.toString()) }
        }
        compose.runOnIdle { assertFalse(connection.endBatchEdit()) }
        fun replies() = ShadowVeloCore.commands.filter { "promptAnswered" in it || "promptDeclined" in it }
        fun held() {
            fieldAt(expectedText, cursor)
            compose.onNodeWithText("Banana").assertIsDisplayed().assertIsFocused()
            compose.runOnIdle {
                assertEquals("42", app.scriptPrompt?.prompt?.call)
                assertTrue(replies().isEmpty())
            }
        }
        held()
        compose.runOnIdle {
            assertEquals(listOf(InputConnection.HANDWRITING_GESTURE_RESULT_CANCELLED), results)
            postWindowKey(KeyEvent.KEYCODE_ENTER)
        }
        if (blocked) {
            held()
            compose.runOnIdle { postWindowKey(KeyEvent.KEYCODE_DPAD_CENTER) }
            held()
            compose.onNodeWithText("Banana").performSemanticsAction(SemanticsActions.OnClick)
        }
        compose.runOnIdle {
            assertEquals(listOf("""{"op":"promptAnswered","call":"42","answer":{"ids":["visible"]}}"""), replies())
            assertNull(app.scriptPrompt)
        }
    }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun movingTheCaretBeforeTheBatchAllowsTheFirstEnter() =
        cursorBeforeTab(1, prepare = { assertTrue(setSelection(1, 1)) }) {}

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun movingTheCaretBeforeTabAllowsTheFirstEnter() = cursorBeforeTab(1) { assertTrue(setSelection(1, 1)) }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun restatingTheCaretBeforeTabAllowsTheFirstEnter() = cursorBeforeTab(3, range = true) { assertTrue(setSelection(3, 3)) }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun finishingWithoutCompositionBeforeTabAllowsTheFirstEnter() = cursorBeforeTab(3) { assertTrue(finishComposingText()) }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun leftBeforeTabAllowsTheFirstEnter() = cursorBeforeTab(2, range = true) { sendImeKey(KeyEvent.KEYCODE_DPAD_LEFT) }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun caretCommandsAfterAKeyAlsoAllowTheFirstEnter() = cursorBeforeTab(2) {
        sendImeKey(KeyEvent.KEYCODE_MOVE_HOME)
        assertTrue(setSelection(1, 1))
        sendImeKey(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(finishComposingText())
    }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun upBeforeTabAllowsTheFirstEnter() = cursorBeforeTab(0) { sendImeKey(KeyEvent.KEYCODE_DPAD_UP) }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun aCaretMoveCannotHideAnActualSelection() =
        cursorBeforeTab(1, blocked = true, prepare = { assertTrue(setSelection(3, 1)) }) { assertTrue(setSelection(1, 1)) }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun finishingAnActiveCompositionKeepsTheGuard() =
        cursorBeforeTab(3, blocked = true, prepare = { assertTrue(setComposingRegion(1, 3)) }) { assertTrue(finishComposingText()) }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun aCaretMoveCannotEraseAnEarlierBatchedRange() = cursorBeforeTab(1, blocked = true) {
        assertTrue(setSelection(1, 3))
        assertTrue(setSelection(1, 1))
    }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun shiftLeftBeforeTabStillGuardsTheSelection() = cursorBeforeTab(3, range = true, blocked = true) {
        postLayoutKey(KeyEvent.KEYCODE_DPAD_LEFT, hardware = false, meta = KeyEvent.META_SHIFT_ON)
    }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun aPriorCommitIsNotACaretMoveEvenWhenTextMatches() = cursorBeforeTab(3, blocked = true) {
        assertTrue(commitText("", 1))
        assertTrue(setSelection(3, 3))
    }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun aPrintableLayoutResultBeforeTabIsStillAnEdit() = cursorBeforeTab(4, blocked = true, expectedText = "BAna") {
        assertTrue(setSelection(3, 3))
        postLayoutKey(KeyEvent.KEYCODE_COPY, hardware = false, unicode = 'a'.code)
    }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun aLateSelectionIsCheckedBeforeTheBatchCollapsesIt() = cursorBeforeTab(0, blocked = true, lateSelection = true) {
        assertTrue(setSelection(0, 0))
    }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun aLateSelectionIsCheckedBeforeLeftCollapsesIt() = cursorBeforeTab(1, blocked = true, lateSelection = true) {
        sendImeKey(KeyEvent.KEYCODE_DPAD_LEFT)
    }

    // Press LEFT outside the batch. Shift can change between DOWN and UP without
    // extending the selection. A repeated DOWN while Shift is held really selects.
    private fun releaseInBatch(tab: Boolean, range: Boolean, repeat: Boolean = false, fallback: String = "") =
        withPromptHost { app, _ ->
            tapField()
            lateinit var connection: InputConnection
            ime { connection = this; replace("BAN", "BAn") }
            val gesture = missedSelection(fallback, range)
            val results = mutableListOf<Int>()
            val shift = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
            fun key(start: Long, code: Int, action: Int, meta: Int, count: Int = 0) {
                val event = KeyEvent(start, SystemClock.uptimeMillis(), action, code, count, meta, 1, 0, 0, InputDevice.SOURCE_KEYBOARD)
                assertEquals(0, event.unicodeChar)
                view.dispatchKeyEvent(event)
            }
            val leftDown = compose.runOnIdle {
                SystemClock.uptimeMillis().also { key(it, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.ACTION_DOWN, 0) }
            }
            fieldAt("BAn", 2)
            val shiftDown = compose.runOnIdle {
                SystemClock.uptimeMillis().also { key(it, KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.ACTION_DOWN, shift) }
            }
            compose.runOnIdle {
                assertTrue(connection.beginBatchEdit())
                if (repeat) key(leftDown, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.ACTION_DOWN, shift, 1)
                key(leftDown, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.ACTION_UP, shift)
            }
            compose.runOnIdle {
                key(shiftDown, KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.ACTION_UP, 0)
                assertTrue(connection.getSelectedText(0).isNullOrEmpty())
                assertEquals("BA", connection.getTextBeforeCursor(8, 0)?.toString())
                assertEquals("n", connection.getTextAfterCursor(8, 0)?.toString())
                if (tab) connection.sendImeKey(KeyEvent.KEYCODE_TAB)
                connection.performHandwritingGesture(gesture, Runnable::run) { results.add(it) }
                assertTrue(results.isEmpty())
            }
            val old = connection
            if (tab) compose.runOnIdle { assertFalse(old.endBatchEdit()) } else ime { connection = this }
            val banana = compose.onNodeWithText("Banana").assertIsDisplayed()
            if (tab) banana.assertIsFocused() else compose.onNode(hasSetTextAction()).assertIsFocused()
            if (!repeat) fieldAt("BAn", 2)
            fun replies() = ShadowVeloCore.commands.filter { "promptAnswered" in it || "promptDeclined" in it }
            compose.runOnIdle {
                assertEquals(listOf(InputConnection.HANDWRITING_GESTURE_RESULT_CANCELLED), results)
                assertFalse(old.performEditorAction(EditorInfo.IME_ACTION_GO))
                if (repeat) assertEquals("A", connection.getSelectedText(0)?.toString())
                assertEquals("42", app.scriptPrompt?.prompt?.call)
                assertTrue(replies().isEmpty())
                if (tab) postWindowKey(KeyEvent.KEYCODE_ENTER) else connection.go()
            }
            if (repeat || fallback.isNotEmpty()) {
                compose.runOnIdle { assertTrue(replies().isEmpty()) }
                banana.performTouchInput { click() }
            }
            compose.runOnIdle {
                assertEquals(listOf("""{"op":"promptAnswered","call":"42","answer":{"ids":["visible"]}}"""), replies())
                assertNull(app.scriptPrompt)
            }
        }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun releasingLeftWithShiftAllowsEnterAfterTab() = releaseInBatch(tab = true, range = false)

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun releasingLeftWithShiftAllowsGoAfterRestart() = releaseInBatch(tab = false, range = true)

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun aShiftedRepeatBeforeReleaseStillSelects() = releaseInBatch(tab = false, range = false, repeat = true)

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun releaseCannotHideANonemptyFallback() = releaseInBatch(tab = true, range = true, fallback = "a")

    private fun directFallbackOnRestart(lateSelection: Boolean) {
        show(filtered)
        tapField()
        val gesture = missedSelection("")
        lateinit var old: InputConnection
        ime {
            old = this
            assertTrue(setSelection(3, 3))
            assertTrue(beginBatchEdit())
            val results = mutableListOf<Int>()
            performHandwritingGesture(gesture, Runnable::run) { results.add(it) }
            assertEquals(listOf(InputConnection.HANDWRITING_GESTURE_RESULT_FALLBACK), results)
        }
        if (lateSelection) compose.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.SetSelection) {
            assertTrue(it(1, 3, false))
        }
        ime {
            assertFalse(old.endBatchEdit())
            if (lateSelection) assertEquals("AN", getSelectedText(0)?.toString())
            go()
        }
        val expected = if (lateSelection) emptyList() else listOf(PromptAnswer.Ids(listOf("visible")))
        compose.runOnIdle { assertEquals(expected, answers) }
    }

    @Test fun aDirectEmptyFallbackAtTheCaretAllowsAFreshGo() = directFallbackOnRestart(lateSelection = false)
    @Test fun aDirectEmptyFallbackCanStillReplaceALateSelection() = directFallbackOnRestart(lateSelection = true)

    private fun supersededBatch(queued: Boolean) {
        show(filtered)
        tapField()
        ime {
            assertTrue(beginBatchEdit())
            if (queued) sendImeKey(KeyEvent.KEYCODE_MOVE_END)
            assertTrue(commitText("z", 1))
            go()
        }
        compose.onNode(hasSetTextAction()).performTextReplacement("APP")
        fieldAt("APP", 3)
        ime {
            assertTrue(answers.isEmpty())
            go()
        }
        val expected = if (queued) listOf(PromptAnswer.Ids(listOf("raw"))) else emptyList()
        compose.runOnIdle { assertEquals(expected, answers) }
    }

    @Test fun replacingTextCancelsTheQueuedWriteAndItsGo() = supersededBatch(queued = true)
    @Test fun replacingTextCannotRetireAnUnpublishedComposeWrite() = supersededBatch(queued = false)

    // SetText supersedes queued edits, but a range sent directly to Compose
    // can still target the new contents when the outer batch ends.
    private fun refillBeforeRestart(composing: Boolean) {
        show(filtered)
        tapField()
        val set = compose.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsActions.SetText].action!!
        val gesture = missedSelection("")
        ime {
            assertTrue(beginBatchEdit())
            if (composing) assertTrue(setComposingRegion(0, 3)) else assertTrue(setSelection(0, 3))
            assertTrue(set(AnnotatedString("")))
            val results = mutableListOf<Int>()
            performHandwritingGesture(gesture, Runnable::run) { results.add(it) }
            assertEquals(listOf(InputConnection.HANDWRITING_GESTURE_RESULT_FALLBACK), results)
            assertTrue(set(AnnotatedString("APP")))
            checkNotNull(view.onCreateInputConnection(EditorInfo())).go()
            assertFalse(endBatchEdit())
        }
        fieldAt("APP", 3)
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun anUnpublishedSelectionCanReplaceRefilledText() = refillBeforeRestart(composing = false)
    @Test fun anUnpublishedCompositionCanReplaceRefilledText() = refillBeforeRestart(composing = true)

    private fun partialFallback(fallback: String?, end: Boolean, queued: Boolean = false) {
        show(branchInput)
        tapField()
        val gesture = missedSelection(fallback, range = true)
        val results = mutableListOf<Int>()
        ime {
            if (queued) assertTrue(setSelection(4, 4)) else assertTrue(setSelection(1, 3))
            assertTrue(beginBatchEdit())
            performContextMenuAction(android.R.id.copy)
            if (queued) assertTrue(setSelection(1, 3))
            // A queued selection is still invisible when the gesture arrives.
            assertEquals(if (queued) "" else "ai", getSelectedText(0)?.toString().orEmpty())
            performHandwritingGesture(gesture, Runnable::run) { results.add(it) }
            if (end) assertFalse(endBatchEdit())
        }
        compose.onNodeWithText("Create").performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle {
            val result = when {
                !end -> InputConnection.HANDWRITING_GESTURE_RESULT_CANCELLED
                fallback == null -> InputConnection.HANDWRITING_GESTURE_RESULT_FAILED
                else -> InputConnection.HANDWRITING_GESTURE_RESULT_FALLBACK
            }
            assertEquals(listOf(result), results)
            assertEquals(listOf(PromptAnswer.Text(if (end && fallback != null) "mn" else "main")), answers)
        }
    }

    @Test fun cancellingAnEmptyRangeFallbackPreservesAPartialSelection() = partialFallback("", end = false)
    @Test fun completingAnEmptyRangeFallbackDeletesOnlyTheSelection() = partialFallback("", end = true)
    @Test fun omittingTheRangeFallbackLeavesTheSelectionIntact() = partialFallback(null, end = true)
    @Test fun createCannotApplyAnUnpublishedSelectionAndEmptyFallback() = partialFallback("", end = false, queued = true)
    @Test fun anEmptyFallbackUsesTheSelectionAtExecution() = partialFallback("", end = true, queued = true)

    private fun restartWithFallback(
        initial: String, blocked: Boolean, prepare: InputConnection.() -> Unit = {}, queue: InputConnection.() -> Unit = {},
    ) {
        show(fruitPick.copy(value = initial))
        tapField()
        val gesture = missedSelection("")
        val results = mutableListOf<Int>()
        ime {
            assertTrue(setSelection(initial.length, initial.length))
            prepare()
            assertTrue(beginBatchEdit())
            queue()
            sendImeKey(KeyEvent.KEYCODE_SHIFT_LEFT)
            performHandwritingGesture(gesture, Runnable::run) { results.add(it) }
            val next = checkNotNull(view.onCreateInputConnection(EditorInfo()))
            assertFalse(endBatchEdit())
            assertEquals(listOf(InputConnection.HANDWRITING_GESTURE_RESULT_CANCELLED), results)
            assertTrue(answers.isEmpty())
            next.go()
        }
        fieldAt(initial, initial.length)
        val expected = if (blocked) emptyList() else listOf(PromptAnswer.Ids(listOf("a")))
        compose.runOnIdle { assertEquals(expected, answers) }
    }

    @Test fun cancellingAnEmptyFallbackOnRestartAllowsAFreshGo() = restartWithFallback("", blocked = false)
    @Test fun aComposingRangeCanStillBeReplacedAtACaret() =
        restartWithFallback("BAN", blocked = true, prepare = { assertTrue(setComposingRegion(0, 3)) })
    @Test fun aQueuedSelectionCanStillBeDeletedByAnEmptyFallback() =
        restartWithFallback("BAN", blocked = true) { assertTrue(setSelection(0, 2)) }
    @Test fun aQueuedSelectAllCanStillBeDeletedByAnEmptyFallback() =
        restartWithFallback("BAN", blocked = true) { performContextMenuAction(android.R.id.selectAll) }
    @Test fun aQueuedCompositionCannotBeDiscardedAsAnEmptyFallback() =
        restartWithFallback("", blocked = true) { assertTrue(setComposingText("BAN", 1)) }
    @Test fun aQueuedLetterCannotBeDiscardedAsAnEmptyFallback() =
        restartWithFallback("", blocked = true) { sendImeKey(KeyEvent.KEYCODE_B) }

    private fun editBeforeTab(edit: InputConnection.() -> Unit) {
        show(branchInput.copy(value = ""))
        tapField()
        val gesture = missedSelection("")
        val results = mutableListOf<Int>()
        ime {
            assertTrue(beginBatchEdit())
            edit()
            sendImeKey(KeyEvent.KEYCODE_TAB)
            performHandwritingGesture(gesture, Runnable::run) { results.add(it) }
            // The edit is still invisible here, but has run by the time Tab retires the connection.
            assertEquals("", getTextBeforeCursor(8, 0)?.toString())
            assertFalse(endBatchEdit())
        }
        val create = compose.onNodeWithText("Create").assertIsFocused()
        fieldAt("b", 1)
        compose.runOnIdle {
            assertEquals(listOf(InputConnection.HANDWRITING_GESTURE_RESULT_CANCELLED), results)
            postWindowKey(KeyEvent.KEYCODE_ENTER)
        }
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        create.performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("b")), answers) }
    }

    @Test fun tabAfterABatchedCommitKeepsTheFallbackGuard() = editBeforeTab { assertTrue(commitText("b", 1)) }
    @Test fun tabAfterAReplayedLetterKeepsTheFallbackGuard() = editBeforeTab { sendImeKey(KeyEvent.KEYCODE_B) }

    @Test fun selectingTextAfterQueueingAnEmptyFallbackStillGuardsRestart() {
        show(branchInput)
        tapField()
        val gesture = missedSelection("")
        val results = mutableListOf<Int>()
        ime {
            assertTrue(setSelection(4, 4))
            assertTrue(beginBatchEdit())
            performContextMenuAction(android.R.id.copy)
            performHandwritingGesture(gesture, Runnable::run) { results.add(it) }
        }
        fieldAt("main", 4)
        compose.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.SetSelection) {
            assertTrue(it(1, 3, false))
        }
        ime {
            assertEquals("ai", getSelectedText(0)?.toString())
            assertEquals(listOf(InputConnection.HANDWRITING_GESTURE_RESULT_CANCELLED), results)
            go()
        }
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    private fun InputConnection.undoNow(hardware: Boolean = false) {
        val now = SystemClock.uptimeMillis()
        val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        val device = if (hardware) 1 else KeyCharacterMap.VIRTUAL_KEYBOARD
        val flags = if (hardware) 0 else KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val key = object : KeyEvent(now, now + action, action, KeyEvent.KEYCODE_Z, 0, ctrl, device, 0, flags, InputDevice.SOURCE_KEYBOARD) {
                override fun getUnicodeChar() = 0
                override fun getUnicodeChar(metaState: Int) = 0
            }
            if (hardware) view.dispatchKeyEvent(key) else assertTrue(sendKeyEvent(key))
        }
    }

    private fun afterDeleteRestart(text: String, cursor: Int, submits: Boolean, actions: InputConnection.() -> Unit) {
        show(branchInput)
        tapField()
        lateinit var next: InputConnection
        ime {
            assertTrue(setSelection(4, 4))
            sendImeKey(KeyEvent.KEYCODE_DEL)
            // Run the new batch before the previous connection's posted delete callback.
            next = checkNotNull(view.onCreateInputConnection(EditorInfo()))
            assertEquals("mai", next.getTextBeforeCursor(8, 0)?.toString())
            assertTrue(next.beginBatchEdit())
            next.actions()
            assertTrue(answers.isEmpty())
            assertFalse(next.endBatchEdit())
        }
        fieldAt(text, cursor)
        compose.runOnIdle {
            if (!submits) {
                assertTrue(answers.isEmpty())
                next.go()
            }
            assertEquals(listOf(PromptAnswer.Text(text)), answers)
        }
    }

    @Test fun firstGoAfterImeUndoUsesRestoredText() = afterDeleteRestart("main", 4, submits = true) {
        undoNow()
        go()
    }

    @Test fun firstGoAfterWindowUndoUsesRestoredText() = afterDeleteRestart("main", 4, submits = true) {
        undoNow(hardware = true)
        go()
    }

    @Test fun firstGoAfterUndoChoosesTheRestoredFilterMatch() {
        // "BA" would choose Bar. Only the restored "BAN" selects Banana.
        show(fruitPick.copy(value = "BAN", items = listOf(ScriptPrompt.Item("a", "Bar"), ScriptPrompt.Item("b", "Banana"))))
        tapField()
        ime {
            assertTrue(setSelection(3, 3))
            sendImeKey(KeyEvent.KEYCODE_DEL)
            val next = checkNotNull(view.onCreateInputConnection(EditorInfo()))
            assertEquals("BA", next.getTextBeforeCursor(8, 0)?.toString())
            assertTrue(next.beginBatchEdit())
            next.undoNow()
            next.go()
            assertFalse(next.endBatchEdit())
            assertEquals("BAN", next.getTextBeforeCursor(8, 0)?.toString())
            assertTrue(answers.isEmpty())
        }
        fieldAt("BAN", 3)
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("b"))), answers) }
    }

    @Test fun aGoBeforeUndoCannotUseTheRestoredText() = afterDeleteRestart("main", 4, submits = false) {
        sendImeKey(KeyEvent.KEYCODE_FORWARD_DEL) // At the end this changes nothing.
        go()
        undoNow()
    }

    @Test fun aGoAfterOnlyAnArrowStillWaitsForANewRequest() = afterDeleteRestart("mai", 2, submits = false) {
        sendImeKey(KeyEvent.KEYCODE_DPAD_LEFT)
        go()
    }

    @Test fun firstGoAfterAnOrdinaryCommitUsesRestoredText() = afterDeleteRestart("main", 4, submits = true) {
        assertTrue(commitText("n", 1))
        go()
    }

    // Keep selection, key acceptance and delivery distinct. A restart can happen in the
    // same UI callback as sendKeyEvent, before the window sees either DOWN or UP.
    private fun interruptedKey(code: Int, close: Boolean, batch: Boolean = true) {
        withPromptHost { app, _ ->
            tapField()
            lateinit var old: InputConnection
            ime { old = this; assertTrue(setSelection(0, 3)) }
            val delete = code == KeyEvent.KEYCODE_DEL
            lateinit var fresh: InputConnection
            fun replies() = ShadowVeloCore.commands.filter { "promptAnswered" in it || "promptDeclined" in it }
            compose.runOnIdle {
                assertEquals("BAN", old.getSelectedText(0)?.toString())
                if (batch) assertTrue(old.beginBatchEdit())
                old.sendImeKey(code)
                assertTrue(replies().isEmpty())
                if (close) old.closeConnection()
                if (!close || delete) fresh = checkNotNull(editorView().onCreateInputConnection(EditorInfo()))
                if (delete) fresh.go()
            }
            compose.runOnIdle {
                assertTrue(replies().isEmpty())
                assertEquals("42", app.scriptPrompt?.prompt?.call)
            }
            val field = compose.onNode(hasSetTextAction()).fetchSemanticsNode()
            assertEquals(if (delete) "" else "BAN", field.config[SemanticsProperties.EditableText].text)
            compose.runOnIdle {
                if (close && !delete) fresh = checkNotNull(editorView().onCreateInputConnection(EditorInfo()))
                fresh.go()
                val expected = if (delete) "raw" else "visible"
                assertEquals(listOf("""{"op":"promptAnswered","call":"42","answer":{"ids":["$expected"]}}"""), replies())
            }
        }
    }

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun closingBeforeImeEnterArrivesCancelsIt() = interruptedKey(KeyEvent.KEYCODE_ENTER, close = true)

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun replacingBeforeImeEnterArrivesCancelsIt() = interruptedKey(KeyEvent.KEYCODE_ENTER, close = false)

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun replacingOutsideABatchAlsoCancelsImeEnter() = interruptedKey(KeyEvent.KEYCODE_ENTER, close = false, batch = false)

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun aNewGoCannotOvertakeAnAcceptedDelete() = interruptedKey(KeyEvent.KEYCODE_DEL, close = false)

    @Test @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun closingAndReopeningCannotSubmitBeforeDelete() = interruptedKey(KeyEvent.KEYCODE_DEL, close = true)

    @Test fun balancedImeEnterUsesTheFinalFilter() {
        show(filtered)
        tapField()
        ime {
            assertTrue(beginBatchEdit())
            replace("BAN", "family")
            sendImeKey(KeyEvent.KEYCODE_ENTER)
            assertTrue(answers.isEmpty())
            assertFalse(endBatchEdit())
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("later"))), answers) }
    }

    @Test fun imeEnterDeliveredInsideANestedBatchWaitsForTheOuterEnd() {
        show(filtered, dialog = true)
        tapField()
        lateinit var connection: InputConnection
        ime {
            connection = this
            assertTrue(beginBatchEdit())
            assertTrue(beginBatchEdit())
            sendImeKey(KeyEvent.KEYCODE_ENTER)
        }
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            assertTrue(connection.endBatchEdit())
            connection.replace("BAN", "APP")
            assertTrue(answers.isEmpty())
            assertFalse(connection.endBatchEdit())
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("raw"))), answers) }
    }

    @Test fun aGoOnTheSameConnectionWaitsForItsOwnDelete() {
        show(filtered, dialog = true)
        tapField()
        lateinit var connection: InputConnection
        ime { connection = this; assertTrue(setSelection(0, 3)) }
        compose.runOnIdle {
            assertTrue(connection.beginBatchEdit())
            connection.sendImeKey(KeyEvent.KEYCODE_DEL)
            connection.go()
            connection.go()
            assertTrue(answers.isEmpty())
            assertFalse(connection.endBatchEdit())
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("raw"))), answers) }
    }

    @Test fun aQueuedDeleteCannotEraseTheNewConnectionsEdit() {
        show(filtered)
        tapField()
        lateinit var old: InputConnection
        ime { old = this; assertTrue(setSelection(0, 3)) }
        compose.runOnIdle {
            assertTrue(old.beginBatchEdit())
            old.sendImeKey(KeyEvent.KEYCODE_DEL)
            val fresh = checkNotNull(editorView().onCreateInputConnection(EditorInfo()))
            fresh.replace("BAN", "family")
            fresh.go()
        }
        compose.onNodeWithText("family").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("later"))), answers) }
    }

    @Test fun ifDeleteLosesItsFieldGoWaitsForAnEdit() {
        show(filtered)
        tapField()
        ime {
            assertTrue(beginBatchEdit())
            sendImeKey(KeyEvent.KEYCODE_DEL)
            closeConnection()
        }
        compose.waitForIdle()
        ime {
            go()
            assertTrue(answers.isEmpty())
            replace("BAN", "APP")
            go()
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("raw"))), answers) }
    }

    @Test fun aQueuedKeyCannotClearAnAbandonedTextEdit() {
        show(filtered)
        tapField()
        lateinit var old: InputConnection
        ime { old = this; assertTrue(setSelection(0, 3)) }
        compose.runOnIdle {
            assertTrue(old.beginBatchEdit())
            old.replace("BAN", "family")
            old.sendImeKey(KeyEvent.KEYCODE_DEL)
            old.sendImeKey(KeyEvent.KEYCODE_ENTER)
            checkNotNull(editorView().onCreateInputConnection(EditorInfo())).go()
        }
        compose.onNodeWithText("BAN").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun composingInlineReplacesOnlyTheUncommittedSyllable() {
        show(branchInput, dialog = true)
        tapField()
        lateinit var connection: InputConnection
        ime {
            connection = this
            assertTrue(setSelection(2, 2))
            assertTrue(setComposingText("바", 1))
        }
        compose.onNodeWithText("ma바in").assertIsDisplayed()
        compose.runOnIdle { assertTrue(connection.setComposingText("반", 1)) }
        compose.onNodeWithText("ma반in").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(connection.commitText("밤", 1))
            connection.go()
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Text("ma밤in")), answers) }
    }

    @Test fun onlyTheCurrentConnectionCanPreviewHandwriting() {
        show(filtered)
        tapField()
        lateinit var old: InputConnection
        ime { old = this }
        val gesture = SelectGesture.Builder().setSelectionArea(RectF(0f, 0f, 1000f, 1500f))
            .setGranularity(HandwritingGesture.GRANULARITY_CHARACTER).build()
        ime {
            assertFalse(old.previewHandwritingGesture(gesture, CancellationSignal()))
            val signal = CancellationSignal()
            assertTrue(previewHandwritingGesture(gesture, signal))
            signal.cancel()
        }
        compose.onNodeWithText("BAN").assertIsDisplayed()
    }

    @Test fun onlyTheCurrentConnectionCanInsertHandwritingFallbackText() {
        show(filtered)
        tapField()
        lateinit var old: InputConnection
        ime { old = this }
        // An insertion outside the field asks Compose to commit the IME's fallback text.
        val gesture = InsertGesture.Builder().setInsertionPoint(PointF(-100f, -100f))
            .setTextToInsert("APP").setFallbackText("APP").build()
        lateinit var fresh: InputConnection
        ime {
            fresh = this
            assertTrue(setSelection(0, 3))
        }
        var result = InputConnection.HANDWRITING_GESTURE_RESULT_UNKNOWN
        compose.runOnIdle { old.performHandwritingGesture(gesture, Runnable::run) { result = it } }
        compose.onNodeWithText("BAN").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            assertEquals("BAN", fresh.getSelectedText(0)?.toString())
            assertEquals(InputConnection.HANDWRITING_GESTURE_RESULT_CANCELLED, result)
            assertTrue(fresh.beginBatchEdit())
            fresh.performHandwritingGesture(gesture, Runnable::run) { result = it }
            assertEquals(InputConnection.HANDWRITING_GESTURE_RESULT_FALLBACK, result)
            fresh.go()
            assertTrue(answers.isEmpty())
            fresh.endBatchEdit()
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("raw"))), answers) }
    }

    @Test fun anEmptyRestartCannotClearAnAbandonedComposingEdit() {
        show(filtered)
        tapField()
        ime {
            assertTrue(beginBatchEdit())
            assertTrue(beginBatchEdit())
            assertTrue(setComposingText("x", 1))
            assertTrue(endBatchEdit())
        }
        ime { assertTrue(beginBatchEdit()) }
        lateinit var fresh: InputConnection
        ime {
            fresh = this
            go()
        }
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            fresh.replace("BAN", "family")
            fresh.go()
        }
        compose.runOnIdle { assertEquals(listOf(PromptAnswer.Ids(listOf("later"))), answers) }
    }

    @Test fun abandoningAttributedEditsOrDeletionsBlocksSubmission() {
        show(filtered)
        tapField()
        // Exercise the wrapper directly. Compose's outer connection can lower newer calls to commitText.
        compose.runOnIdle {
            fun abandon(edit: InputConnection.() -> Boolean) {
                val editor = PromptEditor()
                val old = editor.connect(object : BaseInputConnection(view, true) {
                    override fun beginBatchEdit() = true
                })
                assertTrue(old.beginBatchEdit())
                assertTrue(old.edit())
                editor.connect(BaseInputConnection(view, true))
                assertFalse(editor.ready)
            }
            abandon { commitText("x", 1, null) }
            abandon { setComposingText("x", 1, null) }
            abandon { replaceText(0, 0, "x", 1, null) }
            abandon { deleteSurroundingText(1, 0) }
            abandon { deleteSurroundingTextInCodePoints(0, 1) }
        }
    }

    @Test fun hardwareEnterCannotSubmitAnOutstandingEdit() {
        show(filtered)
        tapField()
        lateinit var connection: InputConnection
        ime {
            connection = this
            assertTrue(beginBatchEdit())
            replace("BAN", "APP")
        }
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            connection.endBatchEdit()
        }
        compose.onNodeWithText("Apple").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("raw")), answers.single()) }
    }

    @Test
    @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun peerFirstAndReusedCallCancelAQueuedGo() {
        withPromptHost { app, conn ->
            tapField()
            lateinit var old: InputConnection
            ime {
                old = this
                assertTrue(beginBatchEdit())
                replace("BAN", "APP")
                go()
            }
            compose.runOnIdle {
                conn.receivePrompt(conn, ScriptPrompt("42", ended = true))
                assertNull(app.scriptPrompt)
                conn.receivePrompt(conn, filtered)
                old.endBatchEdit()
                assertTrue(ShadowVeloCore.commands.none { "promptAnswered" in it })
            }
            compose.onNode(hasSetTextAction()).assertIsNotFocused()
            tapField()
            ime {
                assertTrue(beginBatchEdit())
                replace("BAN", "family")
                go()
                go()
                endBatchEdit()
                go()
            }
            compose.runOnIdle {
                assertEquals(listOf("""{"op":"promptAnswered","call":"42","answer":{"ids":["later"]}}"""),
                    ShadowVeloCore.commands.filter { "promptAnswered" in it })
            }
        }
    }

    @Test fun editsAndGoOnDifferentTurnsUseTheFinalBatchText() {
        show(filtered, dialog = true)
        tapField()
        lateinit var connection: InputConnection
        ime {
            connection = this
            assertTrue(beginBatchEdit())
            assertTrue(setSelection(0, 3))
            assertTrue(setComposingText("fa", 1))
        }
        compose.runOnIdle { assertTrue(connection.commitText("family", 1)) }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { connection.go() }
        compose.mainClock.advanceTimeBy(160)
        compose.runOnIdle {
            assertTrue(answers.isEmpty())
            connection.endBatchEdit()
        }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("later")), answers.single()) }
    }

    @Test fun aBatchWithoutAnEditCanStillSubmit() {
        show(filtered)
        tapField()
        ime {
            assertTrue(beginBatchEdit())
            go()
            assertTrue(answers.isEmpty())
            endBatchEdit()
        }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test fun batchedInputPreservesTheCommittedWhitespace() {
        show(branchInput, dialog = true)
        tapField()
        ime {
            assertTrue(beginBatchEdit())
            replace("main", "  feature/b  ")
            go()
            endBatchEdit()
        }
        compose.runOnIdle { assertEquals(PromptAnswer.Text("  feature/b  "), answers.single()) }
    }

    @Test fun aNewPromptWithTheSameIdAndNewMeaningNeedsANewPress() {
        var prompt by mutableStateOf(filtered)
        compose.setContent {
            VeloTheme {
                OverlayLayerBox(remember { OverlayLayer() }, Modifier.fillMaxSize()) {
                    ScriptPromptPalette(prompt) { answers += it }
                }
            }
        }
        compose.onNodeWithText("Banana").performTouchInput { down(center) }
        compose.runOnIdle { prompt = filtered.copy(items = listOf(ScriptPrompt.Item("visible", "Bandana"))) }
        compose.onNodeWithText("Bandana").assertIsDisplayed()
        release()
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        compose.onNodeWithText("Bandana").performTouchInput { click() }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test fun unsupportedOrContradictoryBatchSignalsCannotDeliverGo() {
        show(filtered)
        tapField()
        ime {
            val editor = PromptEditor()
            // Stand in for editors which cannot tell us when their edits have reached the field.
            var actions = 0
            fun unreliable(begin: () -> Boolean, end: () -> Boolean) = editor.connect(
                object : BaseInputConnection(view, true) {
                    override fun beginBatchEdit() = begin()
                    override fun endBatchEdit() = end()
                    override fun performEditorAction(actionCode: Int): Boolean {
                        actions++
                        return true
                    }
                },
            )
            val rejected = unreliable({ false }, { false })
            assertFalse(rejected.beginBatchEdit())
            assertFalse(rejected.performEditorAction(EditorInfo.IME_ACTION_GO))
            assertFalse(editor.ready)
            for (end in listOf<() -> Boolean>({ throw UnsupportedOperationException() }, { true })) {
                val unfinished = unreliable({ true }, end)
                assertTrue(unfinished.beginBatchEdit())
                unfinished.go()
                unfinished.endBatchEdit()
                assertFalse(editor.ready)
                assertFalse(unfinished.performEditorAction(EditorInfo.IME_ACTION_GO))
            }
            assertEquals(0, actions)
            editor.connect(this).go()
        }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test
    fun readsWhatTheCoreHandsOn() {
        assertEquals("pick", fruitPick.kind)
        assertEquals(listOf("a", "b"), fruitPick.items.map { it.id })
        assertEquals("red", fruitPick.items[0].subtitle)
        assertTrue(branchInput.input)
        assertEquals(ScriptPrompt("9", ended = true), ScriptPrompt.parse("""{"call":"9","ended":true}"""))
        assertNull(ScriptPrompt.parse("{"))
        assertNull(ScriptPrompt.parse("""{"kind":"pick"}"""))
        // What the `promptAnswered` op carries for the core.
        assertEquals("""{"ids":["b"]}""", PromptAnswer.Ids(listOf("b")).json().toString())
        assertEquals("""{"text":"feature/p2"}""", PromptAnswer.Text("feature/p2").json().toString())
        assertEquals("""{"cancelled":true}""", PromptAnswer.Cancelled.json().toString())
    }

    @Test
    fun aPickAnswersWithTheItemTapped() {
        show(fruitPick)
        compose.onNodeWithText("Pick a fruit").assertIsDisplayed()
        compose.onNodeWithText("Apple").assertIsDisplayed()
        compose.onNodeWithText("red · 1").assertIsDisplayed()
        // One item of a single pick is one choice of a group.
        compose.onNodeWithText("Apple").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        compose.onNodeWithText("Banana").performClick()
        compose.runOnIdle { assertEquals(listOf<PromptAnswer>(PromptAnswer.Ids(listOf("b"))), answers) }
    }

    @Test
    fun typingFiltersAPickAndEnterTakesTheFirstMatch() {
        show(fruitPick)
        tapField()
        compose.onNode(hasSetTextAction()).performTextInput("ban")
        compose.onNodeWithText("Apple").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.runOnIdle { assertEquals(listOf<PromptAnswer>(PromptAnswer.Ids(listOf("b"))), answers) }
    }

    @Test fun prefilledPickEnterUsesTheFirstVisibleIdWithoutStealingFocus() {
        show(filtered)
        compose.onNode(hasSetTextAction()).assertIsNotFocused()
        compose.onNodeWithText("BAN").assertIsDisplayed()
        compose.onNodeWithText("Apple").assertDoesNotExist()
        compose.onNodeWithText("Banana").assertIsDisplayed()
        compose.onNodeWithText("Plantain").assertIsDisplayed()
        tapField()
        compose.onNode(hasSetTextAction()).assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        compose.runOnIdle { assertEquals("""{"ids":["visible"]}""", answers.single().json().toString()) }
    }

    @Test fun prefilledFilterCanBeEditedAndClearedAndNoMatchDoesNotSubmit() {
        show(filtered)
        tapField()
        val field = compose.onNode(hasSetTextAction())
        field.performTextReplacement("missing")
        compose.onNodeWithText("No matching item").assertIsDisplayed()
        field.performImeAction()
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        field.performTextReplacement(" FaMiLy ")
        compose.onNodeWithText("Banana").assertDoesNotExist()
        compose.onNodeWithText("Plantain").assertIsDisplayed()
        field.performTextReplacement("")
        compose.onNodeWithText("Apple").assertIsDisplayed()
        field.performImeAction()
        compose.runOnIdle { assertEquals("""{"ids":["raw"]}""", answers.single().json().toString()) }
    }

    @Test fun emptyValueLeavesTheOriginalOrder() {
        show(filtered.copy(value = ""))
        compose.onNodeWithText("Apple").assertIsDisplayed()
        tapField()
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.runOnIdle { assertEquals("""{"ids":["raw"]}""", answers.single().json().toString()) }
    }

    @Test fun whenOtherTextIsAllowedEnterStillPrefersAMatchingItem() {
        show(filtered.copy(allowOther = true))
        compose.onNodeWithTag(paletteRowTag("Use “BAN”")).assertExists()
        tapField()
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.runOnIdle { assertEquals("""{"ids":["visible"]}""", answers.single().json().toString()) }
    }

    @Test fun filteringAMultiplePickKeepsHiddenChecksInQuestionOrder() {
        show(filtered.copy(multiple = true, items = filtered.items.map { it.copy(selected = it.id == "raw") }))
        compose.onNodeWithText("Apple").assertDoesNotExist()
        compose.onNodeWithText("Banana").performClick()
        compose.onNodeWithText("Banana").assertIsOn()
        compose.onNodeWithTag(paletteRowTag("Done")).performClick()
        compose.runOnIdle { assertEquals("""{"ids":["raw","visible"]}""", answers.single().json().toString()) }
    }

    @Test fun immediateGoOnAMissKeepsTheFieldOpenForASubtitleMatch() {
        show(filtered)
        tapField()
        ime { replace("BAN", "BANz"); go() }
        compose.onNodeWithText("No matching item").assertIsDisplayed()
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        ime { replace("BANz", " FaMiLy "); go() }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("later")), answers.single()) }
    }

    @Test fun immediateGoWithNoInitialFilterFindsTheFirstActualMatch() {
        show(filtered.copy(value = null))
        tapField()
        ime { assertTrue(commitText("ban", 1)); go() }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test fun immediateGoPrefersANewMatchOverThePreviousOtherText() {
        show(filtered.copy(value = "kiwi", allowOther = true))
        tapField()
        ime { replace("kiwi", " bAn "); go() }
        compose.runOnIdle { assertEquals(PromptAnswer.Ids(listOf("visible")), answers.single()) }
    }

    @Test fun immediateGoUsesNewTrimmedOtherTextWhenNoItemMatches() {
        show(filtered.copy(allowOther = true))
        tapField()
        ime { replace("BAN", "  포도  "); go() }
        compose.runOnIdle { assertEquals(PromptAnswer.Text("포도"), answers.single()) }
    }

    @Test fun immediateGoCannotSubmitBlankOtherText() {
        show(filtered.copy(value = "kiwi", items = emptyList(), allowOther = true))
        tapField()
        ime { replace("kiwi", "   "); go() }
        compose.onNodeWithText("No matching item").assertIsDisplayed()
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
    }

    @Test fun thePreviousUseRowCannotSubmitAfterAnEditBeforeTheNextFrame() {
        show(filtered.copy(value = "kiwi", allowOther = true))
        tapField()
        val use = compose.onNodeWithTag(paletteRowTag("Use “kiwi”")).assertIsDisplayed()
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        ime {
            replace("kiwi", "  BAN  ")
            // The old row is still on screen when its accessibility action arrives.
            use()
        }
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        compose.onNodeWithText("Banana").assertIsDisplayed()
        compose.onNodeWithTag(paletteRowTag("Use “BAN”")).performClick()
        compose.runOnIdle { assertEquals(PromptAnswer.Text("BAN"), answers.single()) }
    }

    @Test fun immediateGoPreservesWhitespaceForAnInput() {
        show(branchInput)
        tapField()
        ime { replace("main", "  feature/a  "); go() }
        compose.runOnIdle { assertEquals(PromptAnswer.Text("  feature/a  "), answers.single()) }
    }

    @Test
    @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun immediateGoAnswersOnlyTheCurrentQuestionOnceEvenWhenTheCallIsReused() {
        withPromptHost { app, conn ->
            tapField()
            ime {
                replace("BAN", "APP")
                conn.receivePrompt(conn, ScriptPrompt("42", ended = true))
                conn.receivePrompt(conn, filtered)
                go()
                assertTrue(ShadowVeloCore.commands.none { "promptAnswered" in it })
                assertEquals(filtered, app.scriptPrompt?.prompt)
            }
            tapField()
            compose.onNodeWithText("Banana").assertIsDisplayed()
            ime {
                replace("BAN", "APP")
                go()
                go()
            }
            compose.onNode(hasSetTextAction()).assertDoesNotExist()
            compose.runOnIdle {
                assertEquals(listOf("""{"op":"promptAnswered","call":"42","answer":{"ids":["raw"]}}"""),
                    ShadowVeloCore.commands.filter { "promptAnswered" in it })
            }
        }
    }

    private fun withPromptHost(test: (AppController, HostConnection) -> Unit) {
        val app = AppController(ApplicationProvider.getApplicationContext(), FakeRailRules(), FakeRailTapJudges()::make,
            FakeRailShake(), FakeKeySoundCore(), FakeGlobalTabRules(), deviceName = { "Fixture" })
        try {
            // ShadowVeloCore handles the transport. Only this test's synthetic remote opts in.
            app.addRemote("Fixture", "https://fixture.invalid")
            val remote = app.saved.single()
            app.store.saveOpenLinks(remote.id, true)
            app.resumedActivities = 1
            val conn = checkNotNull(app.connectionOf(remote))
            compose.setContent {
                view = LocalView.current
                VeloTheme {
                    OverlayLayerBox(OverlayLayer(), Modifier.fillMaxSize()) { ScriptPromptHost(app) }
                }
            }
            compose.runOnIdle {
                ShadowVeloCore.commands.clear()
                assertTrue(conn.onPrompt(handoff))
            }
            test(app, conn)
        } finally {
            app.destroy()
            ShadowVeloCore.commands.clear()
            ShadowVeloCore.commandsByCore.clear()
        }
    }

    @Test
    @Config(shadows = [ShadowVeloCore::class, ShadowTailnetNative::class])
    fun promptHostSendsTheVisibleIdOnceOrNothingIfAPeerAlreadyAnswered() {
        withPromptHost { app, conn ->
            tapField()
            val enter = compose.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsActions.OnImeAction].action!!
            compose.runOnIdle {
                // Deliver onPrompt's main-thread callback before recomposition removes the field.
                conn.receivePrompt(conn, ScriptPrompt.parse("""{"call":"84","ended":true}""")!!)
                assertEquals("42", app.scriptPrompt?.prompt?.call)
                conn.receivePrompt(conn, ScriptPrompt.parse("""{"call":"42","ended":true}""")!!)
                assertNull(app.scriptPrompt)
                enter()
            }
            compose.onNode(hasSetTextAction()).assertDoesNotExist()
            compose.runOnIdle {
                assertTrue(ShadowVeloCore.commands.none { "promptAnswered" in it || "promptDeclined" in it })
                assertTrue(conn.onPrompt(handoff.replace("\"42\"", "\"43\"")))
            }
            tapField()
            compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
            compose.onNode(hasSetTextAction()).assertDoesNotExist()
            compose.runOnIdle {
                assertEquals(listOf("""{"op":"promptAnswered","call":"43","answer":{"ids":["visible"]}}"""),
                    ShadowVeloCore.commands.filter { "promptAnswered" in it })
            }
        }
    }

    @Test
    fun anInputAnswersWithItsText() {
        show(branchInput)
        compose.onNodeWithText("Branch name").assertIsDisplayed()
        tapField()
        compose.onNode(hasSetTextAction()).performTextReplacement("feature/p2")
        compose.onNodeWithTag(paletteRowTag("Create")).performClick()
        compose.runOnIdle { assertEquals(listOf<PromptAnswer>(PromptAnswer.Text("feature/p2")), answers) }
    }

    @Test
    fun aMultiplePickAnswersWithTheCheckedItemsInTheQuestionsOrder() {
        show(
            ScriptPrompt(
                "3", kind = "pick", title = "Stage files", confirm = "Stage", multiple = true,
                items = listOf(ScriptPrompt.Item("x", "X"), ScriptPrompt.Item("y", "Y"), ScriptPrompt.Item("z", "Z", selected = true)),
            ),
        )
        compose.onNodeWithText("Y").performClick()
        compose.onNodeWithText("X").performClick()
        // A tap on a checked item unchecks it, and one taps it back.
        compose.onNodeWithText("Z").performClick()
        compose.onNodeWithText("Z").performClick()
        compose.runOnIdle { assertTrue(answers.isEmpty()) }
        compose.onNodeWithTag(paletteRowTag("Stage")).performClick()
        compose.runOnIdle { assertEquals(listOf<PromptAnswer>(PromptAnswer.Ids(listOf("x", "y", "z"))), answers) }
    }

    @Test
    fun aPickThatAllowsOtherTextOffersWhatWasTyped() {
        show(ScriptPrompt("5", kind = "pick", title = "Pick or type", allowOther = true, items = listOf(ScriptPrompt.Item("a", "Apple"))))
        tapField()
        compose.onNode(hasSetTextAction()).performTextInput("Cherry")
        compose.onNodeWithTag(paletteRowTag("Use “Cherry”")).performClick()
        compose.runOnIdle { assertEquals(listOf<PromptAnswer>(PromptAnswer.Text("Cherry")), answers) }
    }

    @Test
    fun closingThePaletteCancels() {
        show(fruitPick)
        compose.onNodeWithTag("palette-scrim").performTouchInput { click(Offset(centerX, bottom - 4f)) }
        compose.runOnIdle { assertEquals(listOf<PromptAnswer>(PromptAnswer.Cancelled), answers) }
    }

    @Test
    fun aQuestionTakesNoKeyTypedForTheTerminalUntilItIsTouched() {
        val terminal = FocusRequester()
        var asked by mutableStateOf(false)
        var enters = 0
        compose.setContent {
            VeloTheme {
                OverlayLayerBox(OverlayLayer(), Modifier.fillMaxSize()) {
                    // The terminal, with the hardware keyboard's keys going to it.
                    Box(
                        Modifier.fillMaxSize().testTag("terminal").onKeyEvent {
                            if (it.key == Key.Enter && it.type == KeyEventType.KeyDown) enters++
                            false
                        }.focusRequester(terminal).focusable(),
                    )
                    if (asked) ScriptPromptPalette(branchInput) { answers += it }
                }
            }
        }
        compose.runOnIdle { terminal.requestFocus() }
        compose.runOnIdle { asked = true }
        compose.onNode(hasSetTextAction()).assertIsNotFocused()
        compose.onNodeWithTag("terminal").assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        // The Enter went to the terminal, and the question did not take it as its answer.
        compose.runOnIdle {
            assertEquals(1, enters)
            assertTrue(answers.isEmpty())
        }
        tapField()
        compose.onNode(hasSetTextAction()).assertIsFocused().performImeAction()
        compose.runOnIdle { assertEquals(listOf<PromptAnswer>(PromptAnswer.Text("main")), answers) }
    }

    @Test
    fun aMultiplePicksItemsAreCheckboxes() {
        val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
        show(ScriptPrompt("3", kind = "pick", title = "Stage files", multiple = true, items = listOf(ScriptPrompt.Item("x", "X"), ScriptPrompt.Item("y", "Y", selected = true))))
        compose.onNodeWithText("X").assert(checkbox).assertIsOff().performClick()
        compose.onNodeWithText("X").assertIsOn()
        compose.onNodeWithText("Y").assert(checkbox).assertIsOn()
    }

    @Test
    fun theFirstLineNamesTheRemoteThatAsksWhenOneIsGiven() {
        show(fruitPick, remote = "Mac mini")
        compose.onNodeWithText("Mac mini · Pick a fruit").assertIsDisplayed()
    }
}
