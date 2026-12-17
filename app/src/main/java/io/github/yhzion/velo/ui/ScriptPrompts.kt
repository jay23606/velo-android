package io.github.yhzion.velo.ui

import android.os.Build
import android.os.CancellationSignal
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.HandwritingGesture
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.PreviewableHandwritingGesture
import android.view.inputmethod.SelectGesture
import android.view.inputmethod.SelectRangeGesture
import android.view.inputmethod.TextAttribute
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import io.github.yhzion.velo.AppController
import io.github.yhzion.velo.ui.theme.OverlayHost
import io.github.yhzion.velo.ui.theme.PaletteRow
import io.github.yhzion.velo.ui.theme.PaletteSurface
import io.github.yhzion.velo.ui.theme.SelectMenuItem
import io.github.yhzion.velo.ui.theme.VeloTheme
import java.util.concurrent.Executor
import java.util.function.IntConsumer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A question a Rex action asks the person on the phone (#657): an action in the server's configuration file that
 * calls `rex.ui.input` (a line of text) or `rex.ui.pick` (a choice from [items]). The core hands it on once its
 * rules let it through (`Prompt.read` in `rex/Prompt.zig`): Links and questions from Rex is on for this remote and
 * Velo was on the phone's screen. [ended] is the core saying that the question [call] ended without this phone's answer, as when another
 * device answered it first or the server stopped waiting for it: the app closes it.
 */
@Serializable
internal data class ScriptPrompt(
    val call: String,
    val ended: Boolean = false,
    val action: String? = null,
    val kind: String = "",
    val title: String = "",
    val placeholder: String? = null,
    val value: String? = null,
    val confirm: String? = null,
    val multiple: Boolean = false,
    val allowOther: Boolean = false,
    val items: List<Item> = emptyList(),
) {
    @Serializable
    data class Item(
        val id: String, val title: String, val subtitle: String? = null, val icon: String? = null, val detail: String? = null,
        val selected: Boolean = false,
    )

    /** A line of text, not a choice. */
    val input: Boolean get() = kind == "input"

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String?): ScriptPrompt? = text?.let { runCatching { json.decodeFromString<ScriptPrompt>(it) }.getOrNull() }
    }
}

/** The person's answer, as the `promptAnswered` op carries it: the core checks it against the question (`Prompt.reply`). */
internal sealed interface PromptAnswer {
    data class Text(val text: String) : PromptAnswer
    data class Ids(val ids: List<String>) : PromptAnswer
    data object Cancelled : PromptAnswer

    fun json(): JsonObject = JsonObject(
        when (this) {
            is Text -> mapOf("text" to JsonPrimitive(text))
            is Ids -> mapOf("ids" to JsonArray(ids.map(::JsonPrimitive)))
            Cancelled -> mapOf("cancelled" to JsonPrimitive(true))
        },
    )
}

/** The remote a question came from: [io.github.yhzion.velo.HostConnection.promptLink] in the app. */
internal interface PromptLink {
    /** The remote is still there to answer. */
    val live: Boolean
    fun answered(call: String, answer: PromptAnswer)
    /**
     * This phone does not show the question: the core answers it `not_supported`, and the other devices keep it.
     * [busy]: another remote's question is on the phone, and a new one does not replace it.
     */
    fun declined(call: String, busy: Boolean = false)
}

/** A question on the phone, with the remote that asked it and that remote's name ([remote]). */
internal class HeldPrompt(val link: PromptLink, val prompt: ScriptPrompt, val remote: String)

/** What the app does with a question, or the end of one, from a remote ([promptStep]). */
internal enum class PromptStep {
    /** Shows it: the phone shows no other remote's question. */
    Show,
    /** Declines it: the switch is off, Velo is not on the phone's screen, or no workspace there shows questions. */
    Decline,
    /** Declines it as busy: another remote's question is on the phone, where the person may be about to answer it. */
    Busy,
    /** Closes the question on the phone: it ended. */
    Close,
    /** Nothing: the end of a question the phone does not show. */
    Ignore,
}

/**
 * What the app does with [prompt] from [link] ([io.github.yhzion.velo.AppController.receivePrompt]), as
 * [urlOpenStop] decides for a link. [enabled] is the person's switch, [resumed] that Velo is on the phone's screen,
 * [hosts] the workspaces there that show questions, and [held] the question on the phone now. A question is never
 * swapped for another remote's while the person may be about to answer it, as [UrlOpens] keeps a link question;
 * one remote asks one question at a time, so its newer one takes the place of its older one.
 */
internal fun promptStep(prompt: ScriptPrompt, link: PromptLink, held: HeldPrompt?, enabled: Boolean, resumed: Boolean, hosts: Int): PromptStep =
    when {
        prompt.ended -> if (held?.link === link && held.prompt.call == prompt.call) PromptStep.Close else PromptStep.Ignore
        !enabled || !resumed || hosts == 0 -> PromptStep.Decline
        held != null && held.link !== link && held.link.live -> PromptStep.Busy
        else -> PromptStep.Show
    }

/**
 * Shows the question a Rex action asks ([AppController.scriptPrompt]) over the workspace on screen, in the command
 * palette. While no workspace is on screen the app declines a question ([AppController.promptHosts]), and one this
 * workspace held is declined when it leaves the screen: it would not be seen. The core closes a question whose time
 * is over. With more than one remote connected, the palette names the remote that asks.
 */
@Composable
internal fun ScriptPromptHost(app: AppController) {
    DisposableEffect(app) {
        app.promptHosts++
        onDispose {
            app.promptHosts--
            if (app.promptHosts == 0) app.scriptPrompt?.let { held ->
                app.scriptPrompt = null
                held.link.declined(held.prompt.call)
            }
        }
    }
    val held = app.scriptPrompt ?: return
    if (!held.link.live) return
    val remote = held.remote.ifBlank { null }?.takeIf { app.connectedRemotes > 1 }
    key(held) {
        ScriptPromptPalette(held.prompt, remote) { answer ->
            // A peer may have answered while this key was queued, before the field leaves composition.
            if (app.scriptPrompt !== held || !held.link.live) return@ScriptPromptPalette
            app.scriptPrompt = null
            held.link.answered(held.prompt.call, answer)
        }
    }
}

/**
 * Compose's string field applies a batch synchronously at the outermost endBatchEdit, but delivers
 * editor actions immediately. Keep one Go on that connection until its edits have reached the field.
 * Never infer completion from a frame, a timeout or a change of text (a commit can leave it unchanged).
 */
internal class PromptEditor(private val view: View? = null) {
    private var current: Connection? = null
    private var deleting: Connection? = null
    private var interrupted = false

    // Hardware Enter reaches the field's keyboard action without calling performEditorAction.
    val ready: Boolean get() = !interrupted && deleting == null && current?.ready != false

    fun textChanged() {
        // A new edit supersedes any outstanding deletion from a retired connection.
        if (deleting !== current) deleting = null
        interrupted = false
    }

    fun connect(target: InputConnection): InputConnection {
        current?.closeConnection()
        return Connection(target).also { current = it }
    }

    private inner class Connection(target: InputConnection) : InputConnectionWrapper(target, false) {
        private var depth = 0
        private var pendingText = false
        private var pendingGo = false
        private var pendingDeletes = 0
        private var supported = true
        val ready: Boolean get() = supported && depth == 0

        // Compose also batches selection and composing ranges. Losing just those commands
        // leaves the visible query authoritative. Track accepted text edits until the outer end.
        private inline fun edit(changesText: Boolean = true, send: () -> Boolean): Boolean {
            if (current !== this || !send()) return false
            if (depth > 0 && changesText) pendingText = true
            return true
        }

        override fun commitText(text: CharSequence, newCursorPosition: Int) =
            edit { super.commitText(text, newCursorPosition) }
        override fun setComposingText(text: CharSequence, newCursorPosition: Int) =
            edit { super.setComposingText(text, newCursorPosition) }
        override fun deleteSurroundingText(before: Int, after: Int) =
            edit(before != 0 || after != 0) { super.deleteSurroundingText(before, after) }
        override fun deleteSurroundingTextInCodePoints(before: Int, after: Int) =
            edit(before != 0 || after != 0) { super.deleteSurroundingTextInCodePoints(before, after) }

        // InputConnectionWrapper forwards these directly to the target, bypassing the methods above.
        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        override fun commitText(text: CharSequence, newCursorPosition: Int, textAttribute: TextAttribute?) =
            edit { super.commitText(text, newCursorPosition, textAttribute) }
        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        override fun setComposingText(text: CharSequence, newCursorPosition: Int, textAttribute: TextAttribute?) =
            edit { super.setComposingText(text, newCursorPosition, textAttribute) }
        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        override fun replaceText(start: Int, end: Int, text: CharSequence, newCursorPosition: Int, textAttribute: TextAttribute?) =
            edit { super.replaceText(start, end, text, newCursorPosition, textAttribute) }

        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        override fun performHandwritingGesture(gesture: HandwritingGesture, executor: Executor?, consumer: IntConsumer?) {
            fun report(result: Int) {
                if (consumer == null) return
                if (executor == null) consumer.accept(result) else executor.execute { consumer.accept(result) }
            }
            // RecordingInputConnection accepts handwriting even after closeConnection().
            if (current !== this) return report(InputConnection.HANDWRITING_GESTURE_RESULT_CANCELLED)
            if (depth == 0) return super.performHandwritingGesture(gesture, executor, consumer)
            // Observe Compose's synchronous result before dispatching it on the IME's executor.
            super.performHandwritingGesture(gesture, Runnable::run) { result ->
                val selection = gesture is SelectGesture || gesture is SelectRangeGesture
                if (result == InputConnection.HANDWRITING_GESTURE_RESULT_FALLBACK ||
                    (result == InputConnection.HANDWRITING_GESTURE_RESULT_SUCCESS && !selection)
                ) pendingText = true
                report(result)
            }
        }

        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        override fun previewHandwritingGesture(gesture: PreviewableHandwritingGesture, cancellationSignal: CancellationSignal?) =
            current === this && super.previewHandwritingGesture(gesture, cancellationSignal)

        // Compose forwards IME keys to the window queue, where the originating connection
        // is lost. Keep Enter on this connection. A delete belongs to the field, so a restart
        // can still finish it unless another edit has already replaced its text.
        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (current !== this) return false
            val delete = when (event.keyCode) {
                KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL -> true
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> false
                else -> return super.sendKeyEvent(event)
            }
            val host = view ?: return false
            val key = KeyEvent(event)
            if (!delete || key.action != KeyEvent.ACTION_DOWN) {
                return host.post {
                    if (current !== this) return@post
                    // IME Enter can arrive before the outer end. Share its one pending Go.
                    if (depth > 0 && key.action == KeyEvent.ACTION_DOWN && key.hasNoModifiers()) {
                        performEditorAction(EditorInfo.IME_ACTION_GO)
                    } else host.dispatchKeyEvent(key)
                }
            }
            val posted = host.post {
                if (deleting !== this) return@post
                // If the field has gone away, treat the lost key like a dropped text edit.
                when {
                    current == null -> interrupted = true
                    current === this || !interrupted -> host.dispatchKeyEvent(key)
                }
                if (--pendingDeletes == 0) {
                    deleting = null
                    finishGo()
                }
            }
            if (posted) {
                deleting = this
                pendingDeletes++
            }
            return posted
        }

        override fun beginBatchEdit(): Boolean {
            if (current !== this || !supported) return false
            if (ifSupported { super.beginBatchEdit() } != true) {
                supported = false
                return false
            }
            depth++
            return true
        }

        override fun endBatchEdit(): Boolean {
            // An extra end would underflow Compose's counter and strand even the next ordinary edit.
            if (current !== this || depth == 0) return false
            val nested = ifSupported { super.endBatchEdit() }
            depth--
            // Android returns true while inside a batch and false on the last end.
            if (nested != (depth > 0)) supported = false
            if (ready) pendingText = false
            finishGo()
            return nested == true
        }

        private fun finishGo() {
            if (depth == 0 && pendingDeletes == 0 && pendingGo) {
                pendingGo = false
                if (current === this && supported) super.performEditorAction(EditorInfo.IME_ACTION_GO)
            }
        }

        override fun performEditorAction(actionCode: Int): Boolean {
            if (current !== this) return false
            if (actionCode == EditorInfo.IME_ACTION_GO) {
                if (!supported) return false
                // A new connection cannot queue a submission against an older one's edit.
                if (deleting != null && deleting !== this) return true
                if (depth > 0 || pendingDeletes > 0) {
                    pendingGo = true
                    return true
                }
            }
            return super.performEditorAction(actionCode)
        }

        override fun closeConnection() {
            if (current !== this) return
            // A restart can deliver Go to a new connection after dropping the old one's edits.
            // Wait for an observable edit. Explicit choices on screen remain available.
            if (pendingText) interrupted = true
            current = null
            pendingGo = false
            // BaseInputConnection may itself finish a batch as part of close.
            ifSupported { super.closeConnection() }
        }

        // An editor without a reliable batch boundary cannot safely submit until it is replaced.
        private inline fun <T> ifSupported(call: () -> T): T? = try {
            call()
        } catch (_: UnsupportedOperationException) {
            null
        } catch (_: AbstractMethodError) {
            null
        }
    }
}

@Composable
private fun PromptWindow(
    query: String, onQueryChange: (String) -> Unit, onGo: () -> Unit, onDismissRequest: () -> Unit,
    modifier: Modifier, placeholder: String, keyFocus: () -> Boolean, content: LazyListScope.() -> Unit,
) {
    // Install inside the window: OverlayLayerBox composes its entries outside the caller's locals.
    OverlayHost(onDismissRequest, scrimTag = "palette-scrim") {
        val view = LocalView.current
        val editor = remember(view) { PromptEditor(view) }
        val interceptor = remember(editor) {
            PlatformTextInputInterceptor { request, session ->
                session.startInputMethod { info -> editor.connect(request.createInputConnection(info)) }
            }
        }
        InterceptPlatformTextInput(interceptor) {
            PaletteSurface(
                query, { editor.textChanged(); onQueryChange(it) }, onGo = { if (editor.ready) onGo() },
                modifier = modifier.align(Alignment.TopCenter).padding(VeloTheme.sizes.overlayMargin),
                placeholder = placeholder, keyFocus = keyFocus, content = content,
            )
        }
    }
}

// A keyed row keeps its DOWN when filtering moves it. With no MOVE, clickable can accept
// the UP without checking its position. Check the press before clickable's Main pass.
private data object PromptRowTouch : ModifierNodeElement<PromptRowTouchNode>() {
    override fun create() = PromptRowTouchNode()
    override fun update(node: PromptRowTouchNode) = Unit
}

private class PromptRowTouchNode : Modifier.Node(), PointerInputModifierNode, CompositionLocalConsumerModifierNode {
    private var press: PointerId? = null
    private var multiTouch = false
    private var down = Offset.Zero

    override fun onCancelPointerInput() {
        press = null
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        // A consumed move cancels clickable. Leave every later UP to LazyColumn, even if
        // the finger that started the drag lifts first and its successor never moves again.
        if (pass == PointerEventPass.Final) {
            if (pointerEvent.changes.any { it.previousPressed && it.pressed && it.isConsumed && it.positionChangedIgnoreConsumed() }) {
                press = null
            }
            return
        }
        if (pass != PointerEventPass.Initial) return
        // A second finger invalidates the original press, even on another hit path.
        // Block its own DOWN so it cannot start a fresh click on that other row.
        val single = pointerEvent.changes.size == 1 && pointerEvent.motionEvent?.pointerCount == 1
        if (!single) multiTouch = true
        for (change in pointerEvent.changes) {
            if (change.changedToDown()) {
                if (!single) {
                    change.consume()
                    continue
                }
                press = change.id
                multiTouch = false
                down = requireLayoutCoordinates().localToWindow(change.position)
            } else if (change.changedToUp() && change.id == press) {
                if (multiTouch || !validRelease(change.position, bounds)) change.consume()
                press = null
            }
        }
    }

    private fun validRelease(position: Offset, bounds: IntSize): Boolean {
        // These rows are direct LazyColumn children. Test both rectangles in their own
        // coordinates: a rotated viewport's bounding box includes clipped parts of a row.
        val row = requireLayoutCoordinates()
        val viewport = row.parentLayoutCoordinates ?: return false
        if (position !in bounds.toSize().toRect() ||
            viewport.localPositionOf(row, position) !in viewport.size.toSize().toRect()) return false
        // Clip to the window root too. Measure finger travel independently of row motion.
        val up = row.localToWindow(position)
        return up in row.boundsInWindow() && (up - down).getDistance() <= currentValueOf(LocalViewConfiguration).touchSlop
    }
}

private class PickFilter(prompt: ScriptPrompt, query: String) {
    private val typed = query.trim()
    val matches = prompt.items.withIndex().filter { (_, item) ->
        typed.isEmpty() || item.title.contains(typed, true) || item.subtitle?.contains(typed, true) == true
    }
    val other = typed.takeIf { prompt.allowOther && it.isNotEmpty() }

    fun firstAnswer(): PromptAnswer? = matches.firstOrNull()?.value?.let { PromptAnswer.Ids(listOf(it.id)) }
        ?: other?.let { PromptAnswer.Text(it) }
}

/**
 * A question in the command palette: its title first, after the name of the [remote] that asks when the phone has
 * more than one, with the action that asks it, then the field, which takes the text of an input question and filters
 * the items of a pick. A single pick answers with the item tapped (or the first one Enter finds); a pick that allows
 * other text offers the typed text as well; a multiple pick checks items and answers with [ScriptPrompt.confirm].
 * Closing the palette answers that the person closed the question.
 *
 * The question comes up uninvited, maybe while the person types into the terminal on a hardware keyboard: as the SSH
 * pool's questions ([UninvitedKeys]), nothing in it is focused and no keyboard comes up until the person touches it,
 * so keys typed for the terminal neither fill its field nor answer it. With an accessibility service on, its controls
 * take focus at once.
 */
@Composable
internal fun ScriptPromptPalette(prompt: ScriptPrompt, remote: String? = null, onAnswer: (PromptAnswer) -> Unit) = key(prompt) {
    val keys = rememberUninvitedKeys()
    val gate = Modifier.keyFocusAfterTouch(keys.canFocus).then(PromptRowTouch)
    // The same field edits an input's initial text or a pick's initial filter.
    var query by remember { mutableStateOf(prompt.value.orEmpty()) }
    val chosen = remember { mutableStateListOf<String>().apply { addAll(prompt.items.filter { it.selected }.map { it.id }) } }
    val confirm = prompt.confirm?.ifBlank { null } ?: "Done"
    // An IME can commit text and send Go before the next composition. Read the same filter at both sites.
    val filter by remember(prompt) { derivedStateOf { PickFilter(prompt, query) } }
    val onGo: () -> Unit = {
        when {
            prompt.input -> onAnswer(PromptAnswer.Text(query))
            // A multiple pick answers in the question's order: the core keeps that order too.
            prompt.multiple -> onAnswer(PromptAnswer.Ids(prompt.items.map { it.id }.filter { it in chosen }))
            else -> filter.firstAnswer()?.let(onAnswer)
        }
    }

    PromptWindow(
        query, { query = it }, onGo = onGo, onDismissRequest = { onAnswer(PromptAnswer.Cancelled) }, modifier = keys.touch,
        // The question's title is the palette's first line, so the field does not repeat it.
        placeholder = prompt.placeholder?.ifBlank { null } ?: if (prompt.input) "" else "Filter",
        keyFocus = keys.canFocus,
    ) {
        item {
            // As the command palette's "No matching command": the palette's own words, not a row.
            Column(Modifier.padding(VeloTheme.sizes.menuPadding)) {
                // As a pane alert names its remote: "remote · title".
                Text(listOfNotNull(remote, prompt.title).joinToString(" · "), style = VeloTheme.type.body, color = VeloTheme.surface.secondary)
                prompt.action?.ifBlank { null }?.let { Text("Asked by $it", style = VeloTheme.type.caption, color = VeloTheme.surface.secondary) }
            }
        }
        when {
            prompt.input -> item { PaletteRow(confirm, modifier = gate, onClick = onGo) }
            else -> {
                val matches = filter.matches
                val other = filter.other
                // This index belongs to the original question, so even repeated IDs keep distinct
                // identities through filtering. A new question gets a new palette (including reused calls).
                items(matches, key = { "option:${it.index}:${it.value.id}" }) { (_, item) ->
                    val note = listOfNotNull(item.subtitle, item.detail).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { null }
                    SelectMenuItem(
                        item.title, selected = prompt.multiple && item.id in chosen, note = note, modifier = gate, checkbox = prompt.multiple,
                        onClick = {
                            if (!prompt.multiple) onAnswer(PromptAnswer.Ids(listOf(item.id)))
                            else if (!chosen.remove(item.id)) chosen.add(item.id)
                        },
                    )
                }
                if (other != null) item(key = "other:$other") {
                    PaletteRow("Use “$other”", modifier = gate, onClick = {
                        // The row may still show the previous text while the new filter is pending.
                        if (other == filter.other) onAnswer(PromptAnswer.Text(other))
                    })
                }
                if (matches.isEmpty() && other == null) item {
                    Text("No matching item", Modifier.padding(VeloTheme.sizes.menuPadding), style = VeloTheme.type.body,
                        color = VeloTheme.surface.secondary)
                }
                if (prompt.multiple) item { PaletteRow(confirm, modifier = gate, onClick = onGo) }
            }
        }
    }
}
