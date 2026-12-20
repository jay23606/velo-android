package io.github.yhzion.velo.ui
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.horizontalScrollAxisRange
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.core.WindowInfo
import io.github.yhzion.velo.ui.theme.Feel
import io.github.yhzion.velo.ui.theme.feel
import io.github.yhzion.velo.ui.theme.VeloSizes
import io.github.yhzion.velo.ui.theme.VeloSurface
import io.github.yhzion.velo.ui.theme.tileBox
import io.github.yhzion.velo.ui.theme.VeloTheme
import io.github.yhzion.velo.ui.theme.glass
import io.github.yhzion.velo.ui.theme.rounded
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sign

private val CardGap = 24.dp

/** Between the last card of a session and the first card of the next in the row (#508): the session gap, where two tabs have [CardGap]. */
internal val SessionGap = 64.dp

/** How far a finger pulls the row past its first or last card before the end is felt. derived: the wheel's end pull, 0.35 of its 28 dp detent. */
private val RowEndPull = 10.dp

// The drum of the rail's window wheel (#304). derived: the mockup the owner chose (v2).
/** The least and the most width of a drum card's name. */
private val DrumLabelMin = 120.dp
private val DrumLabelMax = 250.dp
/** From a drum card's name to the card. */
private val DrumLabelGap = 22.dp
/** What the drum's cards and names leave at the pane area's sides, together. */
private val DrumMargin = 70.dp
/** The eye's distance from the drum's front card: about the camera's of a turned layer, 8 inches. */
private val DrumEye = 1300.dp
/** The size of a drum card's name. */
internal val DrumLabelText = 17.sp
private val LabelRoom = 44.dp

/** The grid's measures (#281): at each side, between two columns and two rows, above its first row, and under a card for its name. */
private val GridPad = 16.dp
private val GridGap = 12.dp
private val GridTop = 8.dp
internal val GridLabelRoom = 36.dp
/** Above each session's first line of cards in the grid of every tab (#509): the header that names its remote and session. */
internal val GridHeaderHeight = 32.dp

/** How long a tapped card waits for the server to select its tab before the row goes back. */
internal const val SELECT_WAIT_MS = 2000L

/** How long New Tab waits for the server's new tab before it stops looking for it (#230). */
internal const val NEW_TAB_WAIT_MS = 2000L

/** The new-tab card among the cards' drawn places and shifts: no tab has this ID. */
internal const val NEW_TAB_KEY = "\u0000new-tab"

/** The new-tab card's mark, drawn at the card's full size: it is scaled with the card. */
private val NewTabMark = 120.dp

/** How faint the new-tab card is while no tab can be made (offline). */
internal const val OFFLINE_ALPHA = .4f

/** Around the note under the row, a margin that takes touches meant for it. */
private val NoteMargin = 16.dp

/** Under the note, between it and the pane area's bottom edge. */
private val NoteBottom = 12.dp

/** How much of a neighbouring card shows at each side of the selected one in the row. */
private val RowPeek = 20.dp

/** Between the session strip and the top of a card that fills the row's height. */
private val RowPad = 16.dp

/**
 * From the pane area's bottom up to the top of the note's room, as the stage is laid out around it: its bottom
 * padding, the margin, and the room of a glass note with a button, which the note of a close had while its close
 * waited here for Undo (#228). The room stays, so the cards keep their place.
 */
internal fun noteRoom(sizes: VeloSizes): Dp = NoteBottom + NoteMargin * 2 + sizes.gapCompact * 2 + sizes.control

/** How far a card picked up to move its tab (#218) rises above the row, so the hand sees that it holds the card. */
private val PickupRaise = 16.dp

/**
 * What an overview open on the strip hands to the next remote's (#236): the session chosen there, and where the strip was
 * scrolled. [tab]: the tab the row came to rest on (#508), which that remote is told to show; null for a chip's session.
 */
internal data class Arrival(val session: String, val stripScroll: Int, val tab: String? = null)

/** Holds the [Arrival] of a tap on another remote's chip until that remote's overview is made. */
internal class OverviewCarry {
    var next: Arrival? = null
    fun take(): Arrival? = next.also { next = null }
}

@Composable
internal fun rememberOverviewState(
    conn: HostConnection, carry: OverviewCarry, global: GlobalSource = GlobalSource.None, onPick: (String) -> Unit,
): OverviewState {
    val currentOnPick by rememberUpdatedState(onPick)
    val scope = rememberCoroutineScope()
    return remember(conn) { OverviewState(conn, scope, carry.take(), global) { currentOnPick(it) } }
}

/**
 * The pane area: every tab of the session, each one a container that [overview] moves and
 * scales as a whole. The panes are the same views in the workspace and in the overview; only
 * the tab that fills the pane area has shown panes ([tabRoles]). Without [controls] no split draws
 * its drag handle ([WindowPanes]). [handles]: the panes' handles, drawn only on the shown tab and not while the overview shows. [haptics]: the Haptic feedback setting, which a pane's long press follows.
 * [strip]: what the session strip above the row shows and does ([SessionStrip]).
 * [selected]: the tab the server shows; null when the session shown has no tab (#520), whose row is
 * its New Tab card, with the other sessions' cards beside it and no panes in it.
 * [grid]: the overview is a grid of cards scrolled up and down (the Overview setting, #281), not the row. [fontSize]: the
 * terminal's font size, by which the grid has as many columns as keep the text on a card readable ([gridColumns]).
 * [onDismiss]: a card was lifted away and is out of sight, so its tab is to close (#216).
 * [onMoved]: a pane was moved across the overview ([PaneMoves.commit]), with the tabs as they were before.
 * [railOnLeft]: the rail is at the left edge, so the rail's window wheel is mirrored ([DrumSpec.railOnLeft]).
 */
@Composable
internal fun TabStage(
    conn: HostConnection, state: UiState, selected: WindowInfo?, overview: OverviewState, focused: String?, gap: Dp, radius: Dp,
    input: TerminalInputView, controls: Boolean, haptics: Boolean, handles: PaneHandles?, strip: StripSource, onFocus: (String) -> Unit,
    onDismiss: (String) -> Unit, onMoved: (block: String, place: MovePlace, before: List<WindowInfo>) -> Unit,
    grid: Boolean, fontSize: Float, railOnLeft: Boolean = false, showNewTabCard: Boolean = true, showNewSessionChip: Boolean = true,
    fullScreen: Boolean = false, onFullScreenGesture: ((Boolean) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val dismiss by rememberUpdatedState(onDismiss)
    // The tab the server shows, where there is one: an empty session's row answers to no tab of its own (#520).
    val selectedId = selected?.id
    overview.pickupRaise = with(density) { PickupRaise.toPx() }
    val haptic by rememberUpdatedState(haptics)
    // The row's own feel (#508): each card that comes in front and a pull past an end, as the rail's wheel says them.
    overview.rowEndPull = with(density) { RowEndPull.toPx() }
    overview.felt = remember(view) { { feel -> if (haptic) rowFeedback(feel, Build.VERSION.SDK_INT)?.let(view::performHapticFeedback) } }
    // The gesture outlives a composition: it reads what is current when a card is let go.
    val gestureEnds = remember {
        GestureEnds(
            dismiss = { dismiss(it) },
            flies = { if (haptic) view.feel(Feel.Confirm) },
            crossed = { closes -> if (haptic) view.feel(if (closes) Feel.ThresholdOn else Feel.ThresholdOff) },
            pickedUp = { if (haptic) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) },
            feel = { if (haptic) view.feel(it) },
        )
    }
    // A pane let go on a place that takes it is felt as done, as a dropped card that moved its tab is (#309).
    val paneMoves = rememberPaneMoves(conn, overview, gap) { block, place, before ->
        if (haptic) view.feel(Feel.Confirm)
        onMoved(block, place, before)
    }
    val backdrop = VeloTheme.colors.backdrop
    // The selected tab's edge takes the colour of the focused pane's edge, which it turns into.
    val selectedEdge = VeloTheme.selectedCardEdge
    // A fast pinch's preview: the pane's outline in the focused pane's colour over the terminal (the palette's
    // previewEdge), and the rest under the app's scrim.
    val previewEdge = VeloTheme.colors.previewEdge
    val scrim = VeloTheme.colors.scrim
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // The geometry of a pane's move (`native/src/rex/PaneMove.zig`): read in composition for the pinch's preview.
    val paneMoveRules = LocalPaneMoveRules.current
    val sizes = VeloTheme.sizes
    val serverTabs = state.windows.map { it.id }
    // A tab this overview moved stays where it was put until the server's order agrees ([OverviewState.orderHold]).
    val shown = heldOrder(serverTabs, overview.orderHold) ?: serverTabs
    // A tab whose close is sent has left the row already ([rowSlots]): its gap closes before the server answers.
    val closing = overview.closingTabs()
    val shownRow = shown.filter { it !in closing }
    // A dragged card (#218) opens the place it would drop on: the row is drawn as if its tab stood there already. That is
    // only drawn; the overview acts on the order shown, in which the drop moves the tab ([OverviewState.dropTab]).
    val drag = overview.tabDrag
    // Read as the place, which changes as the card comes over another, not as the finger, which moves on each frame (#373).
    val dragPlace = overview.shownDragPlace()
    val dragMove = drag?.let { d -> dragPlace?.let { tabMoveTo(shownRow, d.id, it) } }
    val tabs = dragMove?.let { movedTabs(shown, it) } ?: shown
    val row = tabs.filter { it !in closing }
    val slots = rowSlots(tabs, closing)
    // The server would not hear the move, or the tab went: the card goes back with nothing sent.
    val dragLost = drag != null && (!conn.connected || drag.id !in serverTabs)
    LaunchedEffect(overview, dragLost) { if (dragLost) overview.cancelTabDrag() }
    // Where the cards were drawn before this row, taken before any card is laid out for it.
    val drawnBefore = remember(overview, row) { overview.drawnPlaces() }
    // The pane a finger went down on: a second finger makes it the pinch's pane.
    val fourFingerMode by rememberUpdatedState(fullScreen.takeIf { onFullScreenGesture != null })
    val fourFingerAction by rememberUpdatedState(onFullScreenGesture)
    val finger = remember { arrayOfNulls<String>(1) }
    DisposableEffect(overview) { onDispose { overview.interrupted(covered = conn.cover.covering) } }
    LaunchedEffect(overview, serverTabs) { overview.serverOrder(serverTabs) }
    LaunchedEffect(overview, selectedId) { overview.selected(selectedId) }
    val pending by remember(overview) { derivedStateOf { overview.anchor.takeUnless { it == overview.lastConfirmed } } }
    LaunchedEffect(overview, pending, selectedId) {
        if (pending != null && pending != selectedId) {
            delay(SELECT_WAIT_MS)
            overview.selected(selectedId)
        }
    }
    // Read as whether the overview shows, not as its progress, which changes on each frame of its motion (#347).
    val showing = overview.showing
    // The normal overview's New Tab card is a place only while the setting asks for it; a pane move keeps its drop target.
    val newTabPlaces = !overview.wheel && (overview.forMove || showNewTabCard)
    overview.newTabCard = newTabPlaces
    // The cards' names are the tabs' titles. [state] is without them ([HostConnection.steady]): they are read with
    // the titles only while the cards are named, on the overview, the rail's wheel or a pane move.
    val named = if (showing || overview.wheel || overview.paneMove != null) conn.state else state
    val displayId by remember(overview, selectedId) {
        derivedStateOf { selectedId?.let { displayAnchor(it, overview.lastConfirmed, overview.anchor, rowActive = overview.showing || overview.pinching) } }
    }
    // The new-tab card is a place of the row too (#230): a single tab still has a row to scroll.
    val rowSemantics = if (showing && !overview.wheel) Modifier.semantics {
        val range = ScrollAxisRange(
            value = {
                val bounds = overview.rowBounds()
                overview.scroll.coerceIn(bounds) - bounds.start
            },
            maxValue = { overview.rowBounds().let { it.endInclusive - it.start } },
        )
        // The grid scrolls up and down, the row sideways.
        if (grid) verticalScrollAxisRange = range else horizontalScrollAxisRange = range
        scrollBy { x, y -> overview.scrollCards(if (grid) y else x) }
    } else Modifier
    // The note under the row lies over the stage, beside it: a tap on its Undo is not a tap beside the cards.
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // The strip's room, as the stage takes it: known here in the first frame, before the stage is laid out
    // (an overview that opens at once has no motion to draw the strip again, #236).
    val header = if (fullScreen && !overview.forMove && !overview.wheel) fullScreenOverviewRoom else 0.dp
    val headerPx = with(density) { header.toPx() }
    val stripRoom = with(density) { stripRoomFor(constraints.maxHeight.toFloat() - headerPx, LabelRoom.toPx(), StripRoom.toPx()) }
    BoxWithConstraints(
        // `overview-stage`: the stage as the design boards name it, for their measurements.
        Modifier.testTag("overview-stage").fillMaxSize().clipToBounds().then(rowSemantics)
            // The rail's wheel holds the finger: its drum takes no touch of its own. Where the stage has
            // no panes of its own (a session without a tab, #520), it takes no touch while the overview
            // is shut either: the pane area's own words under it are the way out then, and a finger on
            // them reached nothing while the stage carried its input over them. It is attached again
            // while the overview shows or is on its way ([showing]), the row's own condition. The
            // windowed stage keeps its touch while shut: the panes' pinch that opens the overview is
            // its gesture (#140).
            .then(if (overview.wheel || (selected == null && !showing)) Modifier else Modifier.pointerInput(overview, conn) {
                // The gestures end only when they are cut off (the wheel takes the stage, or it leaves the screen):
                // a pinch then has no end of its own, and its pane draws its text at the size it has (#334).
                // A fast pinch's preview goes with nothing sent ([OverviewState.dropPreview]).
                try {
                    stageGestures(overview, conn, finger, gestureEnds, paneMoves, { fourFingerMode }) { enter -> fourFingerAction?.invoke(enter) }
                } finally {
                    overview.letGoRow()
                    overview.dropPreview()
                    conn.settleScales()
                }
            })
            .onGloballyPositioned { overview.stageBox = it },
    ) {
        // The row walks every tab of every session of every connected remote (#508): the cards of the other sessions stand
        // beside the shown session's, in the sidebar's order. The grid walks them too, each session from a new line under
        // its header (#509). Not the rail's wheel (#510) or a pane move's overview, which offers its own session's places
        // alone. The order is read only while the row or the grid shows.
        val walks = showing && !overview.wheel && !overview.forMove
        val drawn = if (walks) overview.drawnOrder() else GlobalOrder.Empty
        val order = if (newTabPlaces) drawn else drawn.copy(slots = drawn.slots.filter { it.tab != null })
        // The rail's wheel walks every tab too (#510): its drum stands the tabs it turns, as they were when it opened, around
        // the shown session's own, with no New Tab card.
        val ownPlaces = if (overview.wheel) row.size else rowPlaces(row.size, newTabPlaces)
        val places = if (overview.wheel) orderPlaces(GlobalOrder(overview.wheelSlots, -1), overview.global.active(), state.session, row.size)
        else orderPlaces(order, overview.global.active(), state.session, ownPlaces)
        val stage = with(density) {
            val width = constraints.maxWidth.toFloat()
            // The rail's wheel: a drum of cards with their names beside them, no strip, note or new-tab card.
            if (overview.wheel) return@with Stage(width, constraints.maxHeight.toFloat(), CardGap.toPx(), CardGap.toPx(), 0f,
                drum = drumSpec(width, constraints.maxHeight.toFloat(), DrumLabelMin.toPx(), DrumLabelMax.toPx(), DrumLabelGap.toPx(),
                    DrumMargin.toPx(), DrumEye.toPx(), railOnLeft))
            // The sessions beside the shown one, as many cards as each has: null for the shown session alone.
            val groups = places.groups(SessionGap.toPx())
            // The grid's places are the row's: the tabs and the new-tab card, and the other sessions' (#509), each session
            // under its header. The strip's room is the row's too ([stripRoomFor]).
            val cells = if (grid) GridSpec(gridColumns(width, fontSize, GridPad.toPx(), GridGap.toPx()), GridPad.toPx(), GridGap.toPx(),
                GridTop.toPx(), ownPlaces, GridHeaderHeight.toPx(), groups?.before.orEmpty(), groups?.after.orEmpty()) else null
            Stage(width, constraints.maxHeight.toFloat(), CardGap.toPx(), CardGap.toPx(), (if (grid) GridLabelRoom else LabelRoom).toPx(),
                stripRoom + headerPx,
                noteRoom = noteRoom(sizes).toPx(), peek = RowPeek.toPx(), rowPad = RowPad.toPx(), grid = cells,
                row = if (grid) null else groups)
        }
        overview.stage = stage
        overview.tabs = shownRow
        overview.allTabs = shown
        overview.order = order
        overview.places = places
        // On the drum a card's transform is made once for the numbers it is asked at, and its layer, its drawing and its
        // name share it ([DrumTransforms], #361).
        val drums = remember(stage) { stage.drum?.let { DrumTransforms(stage, it) } }
        // Another pane area (the keyboard, a fold): the row rests on a card of the new size. The grid, whose columns may have
        // changed, rests with the anchor's card centred. A tab more or fewer is no other pane area.
        // Nor is a card more or fewer in another session, in the row or the grid.
        LaunchedEffect(stage.copy(grid = stage.grid?.copy(places = 0, before = emptyList(), after = emptyList()), row = null)) {
            // The rail turns the wheel's drum: nothing else moves it.
            overview.resizeStage(grid = stage.grid != null)
        }
        // A finger held at an end of the pane area scrolls the cards under a dragged card, as under a moved pane (#217): at a
        // side in the row, at the top under the strip's room or the bottom in the grid ([edgeScrollAt]); a card held up in
        // the strip's room scrolls up too. The place the card would drop on moves with them ([OverviewState.dragPlace]).
        val edgeBand = with(density) { EdgeBand.toPx() }
        val edgeStep = with(density) { EdgeStep.toPx() }
        LaunchedEffect(overview, stage, edgeBand, edgeStep) {
            followEdges({ overview.tabDrag?.finger }, stage, edgeBand, edgeStep, roomScrolls = true, overview::scrollBy)
        }
        val anchorId = if (displayId != null && displayId != selectedId && displayId in tabs) displayId else selectedId
        // A drag keeps the row built around the place it began with: the places stay put while the cards move between them.
        val anchor = drag?.frameAnchor ?: rowAnchor(tabs, closing, anchorId)
        // The drum turns around the anchor's card, and closes around the card of another session the rail's wheel was let
        // go on (#510, [OverviewState.wheelLanded]), which grows into the pane area while its session is on its way.
        val turnAnchor = if (stage.drum != null) overview.wheelLanded?.let { drumPlace(it, places, row) } ?: anchor else anchor
        // A card's transform on the stage, built around the anchor: the drum's shared ones where there is a drum, made
        // as asked otherwise.
        fun transform(index: Int, progress: Float, scroll: Float) =
            if (drums != null) drums.at(index, turnAnchor, progress, scroll) else tabTransform(index, anchor, progress, scroll, stage)
        fun boxAt(index: Int, progress: Float, scroll: Float) =
            if (drums != null) drums.box(index, turnAnchor, progress, scroll) else cardBox(index, anchor, progress, scroll, stage)
        overview.drawnAnchor = anchor
        // Before this frame is drawn: cards that stay slide from where they were to their new places.
        SideEffect { overview.arranged(tabs, row, anchor, stage, drawnBefore, state.session, fullScreen = fullScreen) }
        // The places that keep surfaces, read as such: a motion that keeps them runs no recomposition here (#347).
        val kept = overview.keptAt(row.size, anchor, stage)
        // While a pane is moved no tab is shown, from its first frame: nothing is sized for the lifted layout.
        val roles = tabRoles(row, selectedId, anchor, kept, closed = !showing, overview.pinching || overview.paneMove != null)
        // Read once for each change of the shown tab, before its panes hear of it.
        val session = state.session
        val shownWindow = row.getOrNull(roles.indexOf(PaneRole.Shown))?.let { id -> state.windows.firstOrNull { it.id == id } }
        val shown = shownWindow?.let { w -> session?.let { shownTab(it, w) } }
        val returning = remember(overview, shown, session) { overview.returns.step(shown, session) }
        DisposableEffect(overview, session, tabs, stage, selectedId, conn.connected) { onDispose { overview.resetPage() } }
        state.windows.forEach { w ->
            key(w.id) {
                // Its place in the row; a closing tab's card is out of sight in the place of the card after it.
                val slot = slots[w.id] ?: 0
                val cardSemantics = if (overview.hidden(w.id) || overview.wheel) {
                    // Out of sight, closing, or a card of the rail's wheel, which the rail's slider names: nothing to read or act on.
                    Modifier.clearAndSetSemantics {}
                } else if (overview.paneMove != null) {
                    // While a pane is moved the card only names its tab, and says when the move closes it ([sourceCardNote]):
                    // its panes are the places ([PaneMoveOverlay]).
                    val note = overview.paneMove?.let { sourceCardNote(w, it.block, it.sourceTab) }
                    Modifier.clearAndSetSemantics {
                        contentDescription = tabTitle(named, w)
                        if (note != null) stateDescription = note
                    }
                } else if (showing) Modifier.clearAndSetSemantics {
                    contentDescription = tabTitle(named, w)
                    // Compose suppresses Android ACTION_CLICK for a selected Role.Tab.
                    // This card can still be opened to close the overview on the same tab.
                    stateDescription = if (w.id == selectedId) "Selected" else "Not selected"
                    role = Role.Button
                    onClick {
                        if (!overview.isOpen) false else {
                            overview.pick(w.id)
                            true
                        }
                    }
                    // What lifting the card away does, for those who do not swipe.
                    customActions = listOf(CustomAccessibilityAction("Close tab") { overview.dismiss(w.id, gestureEnds.dismiss) }) +
                        tabCardMoves(shownRow, w.id, conn.connected).map { (text, move) -> CustomAccessibilityAction(text) { overview.moveTabAloud(move, tabTitle(named, w)) } }
                } else Modifier
                // A grid card aside ([OverviewState.aside]) rides over its neighbours too, so one swiped towards them passes
                // over them. Derived, so that only its start and end recompose, not each step of the finger.
                val aside by remember(overview) { derivedStateOf { overview.aside(w.id) } }
                val role = roles.getOrElse(row.indexOf(w.id)) { PaneRole.Detached }
                // While a pane is moved its own tab is drawn without it, and floating panes are the overlay's ([cardWindow]).
                val drawn = overview.paneMove?.let { cardWindow(w, it.block, it.sourceTab) } ?: w
                // A dragged card rides over the others; it stays under the finger, as it was held ([OverviewState.dragLeft],
                // and in the grid [OverviewState.dragTop]).
                Box(Modifier.fillMaxSize().then(if (w.id == drag?.id || aside) Modifier.zIndex(1f) else Modifier)
                    // On the drum the card in front is drawn over those behind it, read while laying out as the wheel turns.
                    .then(if (stage.drum != null) Modifier.layout { measurable, constraints ->
                        val card = measurable.measure(constraints)
                        layout(card.width, card.height) { card.place(0, 0, zIndex = -abs(drumOffset(slot, turnAnchor, overview.scroll))) }
                    } else Modifier)
                    .graphicsLayer {
                    val t = transform(slot, overview.progress, overview.scroll)
                    // A swipe between the workspace's pages ([OverviewState.dragPage]) moves the tabs' places alone.
                    val at = overview.drawnAt(w.id, Offset(t.dx + overview.pageOffset, t.dy))
                    overview.drew(w.id, at)
                    val shown = overview.shownAt(w.id, at)
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = t.scale
                    // A drum card is pressed in height as it turns away ([TabTransform.squash]); its dimming is drawn over it.
                    scaleY = t.scale * t.squash
                    translationX = shown.x
                    translationY = shown.y
                    alpha = if (overview.hidden(w.id)) 0f else 1f - overview.drop
                }.then(cardSemantics)
                    // Over a drum card's panes, in its own layer: black for the light it does not show ([TabTransform.alpha]),
                    // which dims a pane's surface where a layer's alpha would not, then its edge, the front one's in the
                    // selected tab's colour, which the focused pane's edge turns into.
                    .then(if (stage.drum != null) Modifier.drawWithContent {
                        val p = overview.progress
                        if (p <= 0f) {
                            drawContent()
                            return@drawWithContent
                        }
                        val t = transform(slot, p, overview.scroll)
                        // A card the drum has turned fully away puts no pixel on the glass: no content, no edge — the rims
                        // of a drawn card and its cover do not cancel, an undrawn card leaves none. Only a card that keeps
                        // a pane's surface is covered opaque instead, for the surface is drawn with no layer and a skipped
                        // card would leave it bare.
                        if (t.alpha <= 0f) {
                            if (role != PaneRole.Detached && tabBlocks(drawn).isNotEmpty())
                                drawRoundRect(backdrop.surface, cornerRadius = CornerRadius(radius.toPx()))
                            return@drawWithContent
                        }
                        drawContent()
                        val corner = CornerRadius(radius.toPx())
                        if (t.alpha < 1f) drawRoundRect(backdrop.surface.copy(alpha = 1f - t.alpha), cornerRadius = corner)
                        // The wheel's front, which a let-go wheel picks: past the halfway line by a little, the card behind.
                        val front = overview.wheelFront.let { if (it != NoFront) slot == it else abs(drumOffset(slot, turnAnchor, overview.scroll)) < 0.5f }
                        val width = (if (front) sizes.paneFocus else sizes.edge).toPx() / t.scale
                        drawRoundRect((if (front) selectedEdge else backdrop.glassEdge).copy(alpha = p * t.alpha),
                            Offset(width / 2, width / 2), Size(size.width - width, size.height - width),
                            CornerRadius(radius.toPx() - width / 2), Stroke(width))
                    } else Modifier)) {
                    // A tab far from the one in view keeps no surface: its card is a plain one until it comes near.
                    if (role == PaneRole.Detached || tabBlocks(drawn).isEmpty()) {
                        Box(Modifier.fillMaxSize().clip(rounded(radius)).background(backdrop.glass))
                    } else {
                        // Its panes are stills while the row moves, as large as the card is drawn ([PaneStill]).
                        val still = remember(overview, w.id, slot, anchor, stage) {
                            PaneStill({ overview.rowStill }, { transform(slot, overview.progress, overview.scroll).scale },
                                { inView(overview.placed(w.id, boxAt(slot, overview.progress, overview.scroll)), stage) }, overview.stills)
                        }
                        CompositionLocalProvider(LocalPaneStill provides still) {
                            WindowPanes(conn, drawn, focused, gap, radius, input, preview = role == PaneRole.Preview, controls = controls, haptics = haptics, handles = handles.takeIf { controls && role == PaneRole.Shown && !showing }, returning = returning,
                                focusMark = { 1f - overview.progress }, onFinger = { finger[0] = it }, onFocus = onFocus, outlineInPreview = true)
                        }
                    }
                }
            }
        }
        overview.otherPage?.let { (step, slot) ->
            key(slot.remote, slot.session, slot.tab) {
                val card = overview.global.card(slot)
                if (card != null) {
                    fun left() = step * (stage.width + stage.pageGap) + overview.pageOffset
                    val sight = remember(overview, step, stage, gap, input) {
                        CardSight(overview.global, {
                            val x = left()
                            CardBox(x, 0f, x + stage.width, stage.height).takeIf { inView(it, stage) }
                        }, gap, input)
                    }
                    OtherTabCard(card, radius, Modifier.graphicsLayer { translationX = left() }.clearAndSetSemantics {}, sight)
                }
            }
        }
        // The new-tab card (#230): one more place at the end of the row, drawn and tapped as a card. A pane move's
        // overview draws the move's New Tab card there instead ([forMove], [PaneMoveOverlay]).
        val online = state.status == "connected"
        val newTabCard = showing && !overview.forMove && !overview.wheel && showNewTabCard
        if (newTabCard) {
            val place = row.size
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val t = tabTransform(place, anchor, overview.progress, overview.scroll, stage)
                    val at = overview.drawnAt(NEW_TAB_KEY, Offset(t.dx, t.dy))
                    overview.drew(NEW_TAB_KEY, at)
                    val shown = overview.shownAt(NEW_TAB_KEY, at)
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = t.scale
                    scaleY = t.scale
                    translationX = shown.x
                    translationY = shown.y
                    alpha = overview.progress * (1f - overview.drop) * if (online) 1f else OFFLINE_ALPHA
                }.clearAndSetSemantics {
                    contentDescription = "New Tab"
                    role = Role.Button
                    if (!online) disabled()
                    onClick {
                        if (!overview.isOpen) false else {
                            overview.newTab()
                            true
                        }
                    }
                },
                contentAlignment = Alignment.Center,
            ) {
                NewTabMark(waiting = overview.addingTab && overview.addingIn == state.session)
            }
        }
        // The cards of the other sessions that are near the pane area (#508), read as their places: a card that comes
        // near or goes composes the stage again, a move among them does not (#347). Asked as the row stands, its cards
        // named as this composition draws the row (OverviewState.nearOthers, #531).
        val near = overview.decided(NearOthers) { overview.nearOthers(stage, places) }
        DisposableEffect(overview) { onDispose { overview.forgetDecided(NearOthers) } }
        for (index in near) {
            val slot = places.other(index) ?: continue
            key(slot.remote, slot.session, slot.tab) { OtherPlaceCard(overview, slot, index, anchor, stage, radius, gap, input) }
        }
        // On the rail's wheel's drum, the cards of the other sessions near its front (#510), read as their places as the
        // row's are: a card that comes near or goes composes the stage again, a turn among them does not.
        val drumNear = if (drums != null) overview.decided(NearDrum) { nearDrum(places, turnAnchor, overview.scroll) } else emptyList()
        DisposableEffect(overview) { onDispose { overview.forgetDecided(NearDrum) } }
        if (drums != null) for (index in drumNear) {
            val slot = places.other(index) ?: continue
            key(slot.remote, slot.session, slot.tab) {
                OtherDrumCard(overview, slot, index, turnAnchor, radius, { p, sc -> transform(index, p, sc) }, sizes.paneFocus, sizes.edge, selectedEdge,
                    stage, { p, sc -> boxAt(index, p, sc) }, gap, input)
            }
        }
        // Every card has an edge, the selected tab's in the accent colour. Drawn over the tabs:
        // a pane's surface lies behind the window and shows through whatever is under it.
        fun DrawScope.cardEdge(index: Int, id: String) {
            val p = overview.progress
            val box = overview.placed(id, cardBox(index, anchor, p, overview.scroll, stage))
            if (!inView(box, stage) || overview.hidden(id)) return
            // On the tab's own edge, where the focused pane's mark was: one edge fades into the other.
            val mine = id == selectedId
            val width = (if (mine) sizes.paneFocus else sizes.edge).toPx()
            drawRoundRect(
                (if (mine) selectedEdge else backdrop.glassEdge).copy(alpha = p * (1f - overview.drop)), Offset(box.left + width / 2, box.top + width / 2),
                Size(box.right - box.left - width, box.bottom - box.top - width),
                CornerRadius(radius.toPx() * (box.right - box.left) / stage.width - width / 2), Stroke(width),
            )
        }
        // The edge of another session's card (#508): a tab's as any card's that is not the selected one, a New Tab card's
        // dashed as the shown session's is.
        fun DrawScope.otherEdge(index: Int, newTab: Boolean) {
            val p = overview.progress
            val box = cardBox(index, anchor, p, overview.scroll, stage).let { it.copy(top = it.top + overview.dropBy(), bottom = it.bottom + overview.dropBy()) }
            if (!inView(box, stage)) return
            val width = sizes.edge.toPx() * if (newTab) 1.5f else 1f
            val dash = 10.dp.toPx()
            drawRoundRect(
                (if (newTab) backdrop.secondary else backdrop.glassEdge).copy(alpha = p * (1f - overview.drop)), Offset(box.left + width / 2, box.top + width / 2),
                Size(box.right - box.left - width, box.bottom - box.top - width),
                CornerRadius(radius.toPx() * (box.right - box.left) / stage.width - width / 2),
                style = if (newTab) Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * .7f))) else Stroke(width),
            )
        }
        // The cards that ride over the others ([zIndex]): the dragged one, and the grid's cards aside.
        fun rides(id: String) = id == drag?.id || overview.aside(id)
        // A fast pinch's preview (#140): the pane's outline on its way to its other place, and the rest of the pane area
        // dimmed. Drawn in the window over the panes' surfaces, which lie behind it, so no pane is laid out or scaled for it.
        fun DrawScope.layoutPreview(look: LayoutPreview) {
            val share = overview.previewShare
            if (share <= 0f) return
            val window = state.windows.firstOrNull { it.id == look.tab } ?: return
            val split = splitPlace(window, look.block, stage.width, stage.height, gap.toPx(), rtl, paneMoveRules) ?: return
            val reach = overview.previewReach * share
            val box = previewBox(look.toward, split, stage.width, stage.height, reach)
            val corner = CornerRadius(radius.toPx())
            val outline = Path().apply { addRoundRect(RoundRect(box.left, box.top, box.right, box.bottom, corner)) }
            clipPath(outline, ClipOp.Difference) { drawRect(scrim.copy(alpha = scrim.alpha * previewDim(reach))) }
            val width = sizes.paneFocus.toPx()
            drawRoundRect(previewEdge.copy(alpha = previewEdge.alpha * share), Offset(box.left + width / 2, box.top + width / 2),
                Size(box.right - box.left - width, box.bottom - box.top - width), CornerRadius(radius.toPx() - width / 2), Stroke(width))
        }
        Box(Modifier.fillMaxSize().drawBehind {
            val p = overview.progress
            // Only the tab in the workspace takes a step of the ladder.
            if (p == 0f) overview.preview?.takeIf { it.tab == selectedId }?.let { layoutPreview(it) }
            // The cards that ride over this layer have their edges drawn over them, below.
            // The drum's cards lean: a flat edge would not follow them.
            if (p > 0f && stage.drum == null) for ((index, id) in row.withIndex()) if (!rides(id)) cardEdge(index, id)
            if (p > 0f) for (index in near) places.other(index)?.let { otherEdge(index, newTab = it.tab == null) }
            // The new-tab card's edge is dashed: a place for a tab, not a tab.
            if (p > 0f && newTabCard) {
                val box = overview.placed(NEW_TAB_KEY, cardBox(row.size, anchor, p, overview.scroll, stage))
                if (inView(box, stage)) {
                    val width = sizes.edge.toPx() * 1.5f
                    val dash = 10.dp.toPx()
                    drawRoundRect(
                        backdrop.secondary.copy(alpha = p * (1f - overview.drop) * if (online) 1f else OFFLINE_ALPHA), Offset(box.left + width / 2, box.top + width / 2),
                        Size(box.right - box.left - width, box.bottom - box.top - width),
                        CornerRadius(radius.toPx() * (box.right - box.left) / stage.width - width / 2),
                        style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * .7f))),
                    )
                }
            }
        })
        // The edges of the cards that ride over the others, drawn after the cards themselves.
        if (drag != null || stage.grid != null) Box(Modifier.fillMaxSize().zIndex(1f).drawBehind {
            if (overview.progress > 0f) for ((index, id) in row.withIndex()) if (rides(id)) cardEdge(index, id)
        })
        if (showing) {
            val drum = stage.drum
            // The drum's front card's name is the bright one; the row's and the grid's, the selected tab's.
            val front by remember(overview, stage, anchor, row.size) {
                derivedStateOf { overview.wheelFront.takeIf { it != NoFront } ?: centredTab(row.size, anchor, overview.progress, overview.scroll, stage) }
            }
            state.windows.forEach { w ->
                key(w.id) {
                    val slot = slots[w.id] ?: 0
                    Box(
                        // Placed while laying out: the name follows its card without a recomposition.
                        Modifier.layout { measurable, constraints ->
                            val box = overview.placed(w.id, boxAt(slot, overview.progress, overview.scroll))
                            // On the drum the name stands beside the card away from the rail, level with its middle.
                            if (drum != null) {
                                val at = drumLabelAt(box, drum)
                                val name = measurable.measure(Constraints.fixedWidth(drum.labelWidth.roundToInt()))
                                return@layout layout(constraints.maxWidth, constraints.maxHeight) {
                                    name.place(at.x.roundToInt(), (at.y - name.height / 2f).roundToInt())
                                }
                            }
                            val span = labelSpan(box, stage)
                            val width = span?.let { (it.endInclusive - it.start).roundToInt() } ?: 0
                            val name = measurable.measure(Constraints.fixed(width, stage.labelRoom.roundToInt()))
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                if (span != null) name.place(span.start.roundToInt(), box.bottom.roundToInt())
                            }
                        }.graphicsLayer {
                            val drawn = if (overview.hidden(w.id)) 0f else overview.progress * (1f - overview.drop)
                            alpha = if (drum == null) drawn else drawn * drumLabelAlpha(drumOffset(slot, turnAnchor, overview.scroll)) *
                                transform(slot, 1f, overview.scroll).alpha
                        }.padding(horizontal = 8.dp).clearAndSetSemantics {},
                        // On the drum the name keeps to its card's side, the screen's as the card and its box are.
                        contentAlignment = when {
                            drum == null -> Alignment.Center
                            drum.railOnLeft -> AbsoluteAlignment.CenterLeft
                            else -> AbsoluteAlignment.CenterRight
                        },
                    ) {
                        val bright = if (drum != null) slot == front else w.id == selectedId
                        CardName(w.row(named, named.session.orEmpty(), w.id == named.window), named.status == "connected", conn.activityReadState,
                            bright = bright, room = if (drum != null) null else with(density) { stage.labelRoom.toDp() })
                    }
                }
            }
            // Under the new-tab card, where a tab's name is.
            if (newTabCard) Box(
                Modifier.layout { measurable, constraints ->
                    val box = overview.placed(NEW_TAB_KEY, cardBox(row.size, anchor, overview.progress, overview.scroll, stage))
                    val span = labelSpan(box, stage)
                    val width = span?.let { (it.endInclusive - it.start).roundToInt() } ?: 0
                    val name = measurable.measure(Constraints.fixed(width, stage.labelRoom.roundToInt()))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        if (span != null) name.place(span.start.roundToInt(), box.bottom.roundToInt())
                    }
                }.graphicsLayer { alpha = overview.progress * (1f - overview.drop) }.padding(horizontal = 8.dp).clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                Text(if (online) "New Tab" else "Offline", color = backdrop.secondary, style = VeloTheme.type.caption, maxLines = 1)
            }
            // Under the cards of the other sessions (#508), as under the shown session's.
            for (index in near) {
                val slot = places.other(index) ?: continue
                key(slot.remote, slot.session, slot.tab) { OtherPlaceName(overview, slot, index, anchor, stage) }
            }
            // Beside the drum's cards of the other sessions (#510), as beside the shown session's.
            if (drum != null && drums != null) for (index in drumNear) {
                val slot = places.other(index) ?: continue
                key(slot.remote, slot.session, slot.tab) {
                    OtherDrumName(overview, slot, index, drum, { p, sc -> transform(index, p, sc) }, { p, sc -> boxAt(index, p, sc) },
                        turnAnchor)
                }
            }
            // Above each session's cards in the grid of every tab (#509): its header. Those scrolled up pass under the strip.
            val headers = overview.decided(NearHeaders) { nearHeaders(anchor, overview.scroll, stage) }
            DisposableEffect(overview) { onDispose { overview.forgetDecided(NearHeaders) } }
            if (headers.isNotEmpty()) {
                val named = gridSessionSlots(places, stage)
                for (session in headers) {
                    val slot = named.getOrNull(session) ?: continue
                    key(slot.remote, slot.session) {
                        GridHeader(overview, slot, session, anchor, stage, shown = slot.remote == places.remote && slot.session == places.session)
                    }
                }
            }
        }
        val shownEmpty = sessionWithoutTabs(state, state.session)
        val showEmptyNotice = showing && !overview.forMove && !overview.wheel && shownEmpty &&
            places.own == 0 && places.before.isEmpty() && places.after.isEmpty()
        if (showEmptyNotice) {
            val notePx = with(density) { noteRoom(sizes).toPx() }
            Box(Modifier.align(Alignment.Center).graphicsLayer {
                    alpha = overview.progress
                    translationY = (stripRoom - notePx) / 2f
                },
                contentAlignment = Alignment.Center) {
                Text("No tabs in this session", Modifier.testTag("overview-empty-notice"), color = backdrop.secondary, style = VeloTheme.type.body)
            }
        }
        // A pane being moved: its places, the New Tab card, its ghost and the capsule, over the cards. It hides the grid's
        // cards under the strip's room while the move goes on; the closing after the move keeps them hidden here.
        PaneMoveOverlay(conn, state, overview, paneMoves, stage, row, roles, radius, haptics)
        if (showing && stage.grid != null && stage.stripRoom > 0f && overview.forMove && overview.paneMove == null) {
            StripBackdrop(overview, Modifier.align(Alignment.TopCenter))
        }
    }
    if (showing && !overview.wheel) RowNote(overview, Modifier.align(Alignment.BottomCenter))
    // Over the stage, beside it like the note: a tap on a chip is not a tap beside the cards.
    // Only where the cards keep room enough under it, and not in a pane move's overview ([showsStrip]).
    // Grid cards scrolled up pass under the strip: its room hides them behind the chips.
    // While the rail's wheel turns the strip shows too (#510): its current chip follows the session of the card in front.
    if (showing && showsStrip(stripRoom, overview.forMove)) SessionStrip(strip, overview,
        Modifier.align(Alignment.TopCenter).padding(top = header), opaque = grid, showNewSession = showNewSessionChip)
    }
}

/** The stage's question of which cards of the other sessions are near the pane area ([OverviewState.decided]). */
private object NearOthers

/** The stage's question of which cards of the other sessions are near the drum's front ([OverviewState.decided], #510). */
/** No card in front of the wheel's drum ([OverviewState.wheelFront]): every place, below 0 too, is a card's. */
internal const val NoFront = Int.MIN_VALUE

private object NearDrum

/** How far from the drum's front, in cards, a card of another session is composed: past it the drum has turned it out of sight. */
private const val DRUM_NEAR = 3f

/**
 * The place of the drum card [slot] stands for (#510): a tab of the shown session ([OrderPlaces.remote],
 * [OrderPlaces.session]) at its place in [own], the shown session's tabs as the stage draws them; another session's at
 * its place among the other cards of [places]. Null when it has none (its tab went).
 */
internal fun drumPlace(slot: GlobalSlot, places: OrderPlaces, own: List<String>): Int? =
    if (slot.remote == places.remote.orEmpty() && slot.session == places.session) own.indexOf(slot.tab).takeIf { it >= 0 }
    else places.indexOf(slot)

/** The places of the other sessions' cards within [DRUM_NEAR] cards of the drum's front, the drum turned [scroll] about [anchor] (#510). */
internal fun nearDrum(places: OrderPlaces, anchor: Int, scroll: Float): List<Int> =
    (places.first..places.last).filter { index -> index !in 0 until places.own && abs(drumOffset(index, anchor, scroll)) < DRUM_NEAR }

/**
 * The places of the other sessions' cards that are in the pane area or within a card's width of it, in the open row
 * built around [anchor] at [scroll]: those the stage composes. Their cards come into view from there. In the grid of
 * every tab (#509), those within the pane area's height above or below it.
 */
internal fun nearOthers(places: OrderPlaces, anchor: Int, scroll: Float, stage: Stage): List<Int> {
    val grid = stage.grid
    if (if (grid != null) !grid.headed else stage.row == null) return emptyList()
    return (places.first..places.last).filter { index ->
        if (index in 0 until places.own) return@filter false
        val box = cardBox(index, anchor, 1f, scroll, stage)
        if (grid != null) box.bottom > -stage.height && box.top < 2 * stage.height
        else box.right > -stage.width && box.left < 2 * stage.width
    }
}

/** The stage's question of which sessions' headers are near the pane area ([OverviewState.decided]). */
private object NearHeaders

/**
 * The grid's sessions ([GridMeasures.sessions]) whose headers are in the pane area or within its height above or below
 * it, in the open grid built around [anchor] at [scroll] (#509): those the stage composes. None in a grid without headers.
 */
internal fun nearHeaders(anchor: Int, scroll: Float, stage: Stage): List<Int> {
    val cells = stage.measures.grid ?: return emptyList()
    return (0 until cells.sessions).filter { session ->
        val top = gridHeaderTop(session, anchor, 1f, scroll, stage) ?: return@filter false
        top + (stage.grid?.header ?: 0f) > -stage.height && top < 2 * stage.height
    }
}

/** What the grid's header of a session says (#509): its remote, then its session, as the strip's chips name them. */
internal fun gridHeaderText(remote: String, session: String): String = "$remote · $session"

/**
 * The slot that names each of the grid's sessions ([GridMeasures.sessions]), from its first: a place of that session in
 * [places], the shown session's New Tab place for its own. Null for a session that has no place in [places].
 */
internal fun gridSessionSlots(places: OrderPlaces, stage: Stage): List<GlobalSlot?> {
    val cells = stage.measures.grid ?: return emptyList()
    return (0 until cells.sessions).map { session ->
        if (cells.sessionSize(session) <= 0) return@map null
        val start = cells.sessionStart(session)
        places.other(start)?.let { return@map it }
        val remote = places.remote ?: return@map null
        val id = places.session ?: return@map null
        GlobalSlot(remote, id, null, places.group)
    }
}

/**
 * The header of the grid's session that [slot] names (#509): `<remote> · <session>` in the strip's caption type, a
 * header's height ([GridSpec.header]) above the session's first card, from the grid's side padding. The [shown]
 * session's in the text colour, the others' in the secondary one. A screen reader hears it as a heading.
 */
@Composable
private fun GridHeader(overview: OverviewState, slot: GlobalSlot, session: Int, anchor: Int, stage: Stage, shown: Boolean) {
    val grid = stage.grid ?: return
    val card = overview.global.card(slot.copy(tab = null)) ?: return
    val backdrop = VeloTheme.colors.backdrop
    val text = gridHeaderText(card.remote, card.session)
    Box(
        // Placed while laying out, as the cards' names are: the header follows the grid without a recomposition.
        Modifier.layout { measurable, constraints ->
            val top = gridHeaderTop(session, anchor, overview.progress, overview.scroll, stage)
            val width = (stage.width - 2 * grid.pad).roundToInt().coerceAtLeast(0)
            val line = measurable.measure(Constraints.fixed(width, grid.header.roundToInt()))
            layout(constraints.maxWidth, constraints.maxHeight) {
                if (top != null) line.place(grid.pad.roundToInt(), (top + overview.dropBy()).roundToInt())
            }
        }.graphicsLayer { alpha = overview.progress * (1f - overview.drop) }
            .testTag("grid-header-${slot.remote}-${slot.session}")
            .semantics(mergeDescendants = true) { heading() },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, color = gridHeaderColor(shown, backdrop.text, backdrop.secondary), style = VeloTheme.type.caption, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

/** The colour of a grid header (#509): the [shown] session's in the backdrop's [text] colour, another's in its [secondary] one. */
internal fun gridHeaderColor(shown: Boolean, text: Color, secondary: Color): Color = if (shown) text else secondary

/** The new-tab card's mark, at the card's full size: a plus, or a spinner while its session's new tab is [waiting] for. */
@Composable
private fun NewTabMark(waiting: Boolean) {
    val backdrop = VeloTheme.colors.backdrop
    if (waiting) CircularProgressIndicator(Modifier.size(NewTabMark), color = backdrop.secondary, strokeWidth = 6.dp)
    else Icon(Icons.Default.Add, null, Modifier.size(NewTabMark), tint = backdrop.secondary)
}

/**
 * The card of [slot], a place of another session (#508), at the place [index] of the row built around [anchor]: the
 * tab's card ([OtherTabCard]) or the session's New Tab card, moved and scaled as the shown session's cards are. What
 * it shows is read here ([GlobalSource.card]), so a tab's new title composes its own card alone. It takes a tap and
 * nothing else: the stage's gestures find no card to lift or pick up here ([cardAt]), and a screen reader has its click.
 * A tab's card draws its panes [gap] apart over [input] once their latest screen has come (#511, [CardSight]).
 */
@Composable
private fun OtherPlaceCard(overview: OverviewState, slot: GlobalSlot, index: Int, anchor: Int, stage: Stage, radius: Dp, gap: Dp, input: TerminalInputView) {
    val card = overview.global.card(slot)
    val backdrop = VeloTheme.colors.backdrop
    val online = card?.connected != false
    // Where the card stands, for its panes' streams (#511): in the pane area as the row or the grid draws it now. Its
    // panes are stills while the row moves, as the shown session's previews are ([PaneStill]).
    val sight = remember(overview, index, anchor, stage, gap, input) {
        fun box() = cardBox(index, anchor, overview.progress, overview.scroll, stage)
        CardSight(overview.global, { box().takeIf { inView(it, stage) } }, gap, input,
            PaneStill({ overview.rowStill }, { tabTransform(index, anchor, overview.progress, overview.scroll, stage).scale }, { inView(box(), stage) }))
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            val t = tabTransform(index, anchor, overview.progress, overview.scroll, stage)
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = t.scale
            scaleY = t.scale
            translationX = t.dx
            translationY = t.dy + overview.dropBy()
            alpha = overview.progress * (1f - overview.drop) * if (online) 1f else OFFLINE_ALPHA
        }.clearAndSetSemantics {
            if (card == null) return@clearAndSetSemantics
            val row = card.row
            contentDescription = if (row == null) otherNewTabDescription(card.session, card.remote) else otherCardDescription(row.name, card.session, card.remote)
            role = Role.Button
            if (!online) disabled()
            onClick {
                if (!overview.isOpen) false else {
                    overview.pickOther(index)
                    true
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        when {
            // Its tab went while the row moves: a plain card until the row is drawn with the cards of now.
            card == null -> Box(Modifier.fillMaxSize().clip(rounded(radius)).background(VeloTheme.colors.chrome.glass))
            card.row == null -> NewTabMark(waiting = overview.addingTab && overview.addingIn == slot.session)
            else -> OtherTabCard(card, radius, sight = sight)
        }
    }
}

/** The name under the card of [slot], a place of another session (#508): its tab's, as under any card, or New Tab. */
@Composable
private fun OtherPlaceName(overview: OverviewState, slot: GlobalSlot, index: Int, anchor: Int, stage: Stage) {
    val card = overview.global.card(slot) ?: return
    val backdrop = VeloTheme.colors.backdrop
    val density = LocalDensity.current
    Box(
        // Placed while laying out, as the names of the shown session's cards are.
        Modifier.layout { measurable, constraints ->
            val drop = overview.dropBy()
            val box = cardBox(index, anchor, overview.progress, overview.scroll, stage).let { it.copy(top = it.top + drop, bottom = it.bottom + drop) }
            val span = labelSpan(box, stage)
            val width = span?.let { (it.endInclusive - it.start).roundToInt() } ?: 0
            val name = measurable.measure(Constraints.fixed(width, stage.labelRoom.roundToInt()))
            layout(constraints.maxWidth, constraints.maxHeight) {
                if (span != null) name.place(span.start.roundToInt(), box.bottom.roundToInt())
            }
        }.graphicsLayer { alpha = overview.progress * (1f - overview.drop) }.padding(horizontal = 8.dp).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        val row = card.row
        if (row == null) Text(if (card.connected) "New Tab" else "Offline", color = backdrop.secondary, style = VeloTheme.type.caption, maxLines = 1)
        else CardName(row, card.connected, card.readState, bright = false, room = with(density) { stage.labelRoom.toDp() })
    }
}

/**
 * The card of [slot], a tab of another session, on the rail's wheel's drum (#510), at the place [index] of the drum
 * turned about [anchor]: its tab's card ([OtherTabCard]) leaning and dimmed as the shown session's drum cards are
 * ([transform]), the card in front edged in the selected tab's colour ([selectedEdge], [focusWidth]) and the others in
 * the glass's ([edgeWidth]). The rail's slider names it, so it says nothing, and the drum takes no touch.
 * Its panes are drawn [gap] apart over [input] once their latest screen has come (#511, [CardSight]): the card is on
 * screen while the drum shows any of it ([boxAt] in [stage], and not turned fully away).
 */
@Composable
private fun OtherDrumCard(
    overview: OverviewState, slot: GlobalSlot, index: Int, anchor: Int, radius: Dp, transform: (progress: Float, scroll: Float) -> TabTransform,
    focusWidth: Dp, edgeWidth: Dp, selectedEdge: Color, stage: Stage, boxAt: (progress: Float, scroll: Float) -> CardBox, gap: Dp, input: TerminalInputView,
) {
    val card = overview.global.card(slot)
    val backdrop = VeloTheme.colors.backdrop
    // The lambdas are made anew with each stage: the sight is, too, and the card keeps what it asked for across them.
    val sight = remember(overview, index, anchor, stage, gap, input) {
        CardSight(overview.global, {
            val p = overview.progress
            val sc = overview.scroll
            boxAt(p, sc).takeIf { transform(p, sc).alpha > 0f && inView(it, stage) }
        }, gap, input)
    }
    Box(
        Modifier.fillMaxSize()
            // The card in front is drawn over those behind it, as on the shown session's drum.
            .layout { measurable, constraints ->
                val placed = measurable.measure(constraints)
                layout(placed.width, placed.height) { placed.place(0, 0, zIndex = -abs(drumOffset(index, anchor, overview.scroll))) }
            }
            .graphicsLayer {
                val t = transform(overview.progress, overview.scroll)
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = t.scale
                scaleY = t.scale * t.squash
                translationX = t.dx
                translationY = t.dy
                alpha = 1f - overview.drop
            }
            .drawWithContent {
                val p = overview.progress
                if (p <= 0f) {
                    drawContent()
                    return@drawWithContent
                }
                val t = transform(p, overview.scroll)
                // Turned fully away: nothing on the glass.
                if (t.alpha <= 0f) return@drawWithContent
                drawContent()
                if (t.alpha < 1f) drawRoundRect(backdrop.surface.copy(alpha = 1f - t.alpha), cornerRadius = CornerRadius(radius.toPx()))
                val front = overview.wheelFront.let { if (it != NoFront) it == index else abs(drumOffset(index, anchor, overview.scroll)) < 0.5f }
                val width = (if (front) focusWidth else edgeWidth).toPx() / t.scale
                drawRoundRect((if (front) selectedEdge else backdrop.glassEdge).copy(alpha = p * t.alpha),
                    Offset(width / 2, width / 2), Size(size.width - width, size.height - width),
                    CornerRadius(radius.toPx() - width / 2), Stroke(width))
            }
            .clearAndSetSemantics {},
    ) {
        val row = card?.row
        // Its tab went while the wheel turns: a plain card, as on the row.
        if (card == null || row == null) Box(Modifier.fillMaxSize().clip(rounded(radius)).background(VeloTheme.colors.chrome.glass))
        else OtherTabCard(card, radius, sight = sight)
    }
}

/**
 * The name beside the drum card of [slot], a tab of another session (#510), at the place [index] of the drum turned
 * about [anchor]: as beside the shown session's drum cards, away from the rail, the front one's [bright].
 */
@Composable
private fun OtherDrumName(
    overview: OverviewState, slot: GlobalSlot, index: Int, drum: DrumSpec, transform: (progress: Float, scroll: Float) -> TabTransform,
    boxAt: (progress: Float, scroll: Float) -> CardBox, anchor: Int,
) {
    val card = overview.global.card(slot) ?: return
    val row = card.row ?: return
    Box(
        // Placed while laying out: the name follows its card without a recomposition.
        Modifier.layout { measurable, constraints ->
            val at = drumLabelAt(boxAt(overview.progress, overview.scroll), drum)
            val name = measurable.measure(Constraints.fixedWidth(drum.labelWidth.roundToInt()))
            layout(constraints.maxWidth, constraints.maxHeight) { name.place(at.x.roundToInt(), (at.y - name.height / 2f).roundToInt()) }
        }.graphicsLayer {
            alpha = overview.progress * (1f - overview.drop) * drumLabelAlpha(drumOffset(index, anchor, overview.scroll)) *
                transform(1f, overview.scroll).alpha
        }.padding(horizontal = 8.dp).clearAndSetSemantics {},
        contentAlignment = if (drum.railOnLeft) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight,
    ) {
        CardName(row, card.connected, card.readState, bright = overview.wheelFront == index, room = null)
    }
}

/**
 * A tab's name under its card, centred in the [room] under it, or beside a drum card (a null [room]): the tab's caption
 * as under the panes ([TabCaption]), on the backdrop. The selected tab's name, or the drum's front card's, is
 * [bright]; the others' text is dimmer and their tiles keep their colour, as a sidebar row's do. Beside a drum card
 * the name is read at a glance, at a size near the body text's, and its tile and marks grow with it.
 */
@Composable
internal fun CardName(row: TabRow, connected: Boolean, readState: ActivityReadState, bright: Boolean, room: Dp?) =
    VeloSurface(VeloTheme.colors.backdrop) {
        val activity = readState.activity(row, connected)
        val colors = VeloTheme.surface
        val caption = VeloTheme.type.caption
        // The tile's layers step above its face, into the room its box has above it, and stay under the card. Where the
        // room under the card is lower than the face with that room above and below it (the grid's at the larger
        // sizes), the name drops so the face starts that far under the card.
        val drop = room?.let { (VeloTheme.medium((2 * tileBox(CaptionTile) - CaptionTile).dp) - it).coerceAtLeast(0.dp) }
        val tag = "card-name-${row.tab}"
        TabCaption(
            tabTile(row, activity), activity, row.name, if (bright) colors.text else colors.secondary,
            if (room == null) caption.copy(fontSize = DrumLabelText, lineHeight = 1.2.em) else caption, tag,
            Modifier.testTag(tag).padding(top = drop ?: 0.dp), fill = false,
            // The tile as the design boards name it, for their measurements.
            tileTag = "card-tile-${row.tab}", drawnTitle = row.title,
        )
    }

/**
 * Under the row: which tab was closed, once it is gone. Read by a screen reader as it changes.
 */
@Composable
internal fun RowNote(overview: OverviewState, modifier: Modifier) {
    val backdrop = VeloTheme.colors.backdrop
    val sizes = VeloTheme.sizes
    Row(
        modifier.padding(bottom = NoteBottom).graphicsLayer { alpha = overview.progress },
        horizontalArrangement = Arrangement.spacedBy(sizes.gapCompact), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(overview.closedNote.orEmpty(), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = backdrop.secondary, style = VeloTheme.type.caption)
    }
}

/** How far apart the fingers are: their mean distance from their centre. */
private fun span(points: List<Offset>): Float {
    val cx = points.sumOf { it.x.toDouble() }.toFloat() / points.size
    val cy = points.sumOf { it.y.toDouble() }.toFloat() / points.size
    return points.sumOf { hypot(it.x - cx, it.y - cy).toDouble() }.toFloat() / points.size
}

/**
 * Where a card lifted away goes: its tab to [dismiss] once it is out of sight, the feel of it
 * starting to fly ([flies]), and of its lift passing half its way, up or back ([crossed], [liftCrossing]).
 * [pickedUp]: the feel of a long press that picked a card up to move its tab (#218).
 * [feel]: the pinch's own places ([pinchFeel]) and a dropped card that moved its tab (#309).
 */
private class GestureEnds(
    val dismiss: (String) -> Unit, val flies: () -> Unit, val crossed: (Boolean) -> Unit, val pickedUp: () -> Unit, val feel: (Feel) -> Unit,
)

/**
 * Every finger on the pane area passes here before a pane sees it ([touchMode]): one finger
 * in the workspace is left to the pane under it; two are the pinch; three move the overview;
 * and on the overview they all belong to the row of cards. One finger moving up or down from a
 * card lifts that card ([cardLift]), in the grid one moving sideways takes it aside ([cardAside]); let go far or fast
 * enough, it flies away and its tab closes.
 * One finger held still on a card for a long press picks the card up ([Touch.TabDrag]): it follows
 * the finger, and letting go moves its tab to the place it is over (#218).
 * While a pane is moved ([OverviewState.paneMove]) the gesture is the move's, and [moves] takes it.
 */
private suspend fun PointerInputScope.stageGestures(
    overview: OverviewState, conn: HostConnection, finger: Array<String?>, ends: GestureEnds, moves: PaneMoves,
    fullScreenMode: () -> Boolean?, onFullScreen: (Boolean) -> Unit,
) {
    val slop = viewConfiguration.touchSlop
    val longPress = viewConfiguration.longPressTimeoutMillis
    awaitEachGesture {
        var mode: Touch? = null
        // Since the gesture became what it is: how far the fingers moved, and how much further apart they are.
        var travelX = 0f
        var travelY = 0f
        var spread = 0f
        var ratio = 1f
        var moving = false
        var horizontal = false
        var pageStart = 0f
        var pageGeneration = overview.pageGeneration
        var spreading = false
        var most = 0
        var start = 0f
        var block: String? = null
        var blockScale = 1f
        // The pinch's last step, to feel the places it passes ([pinchFeel]).
        var lastPinch = PinchStep(1f, 0f)
        // The step of the ladder the pinch can take, in which tab, its intent and speed, and whether a finger lifted,
        // which decides it (#140).
        var toward: LayoutPinch? = null
        var tab: String? = null
        var intent = LayoutIntent()
        var pinchSpeed = PinchSpeed()
        var decided = false
        var down = Offset.Zero
        var time = 0L
        var speed = ReleaseSpeed()
        // The card one finger lifts, the way its lift is measured on ([dismissWay]) and how far it may go the other way.
        var lifting: String? = null
        var aside = false
        var liftWay = 1f
        var liftLimit = 0f
        // The first finger landed on a grid still on its way, and stopped it ([catchesScroll]): it is no tap.
        var caught = false
        // One finger on the row: the card it went down on, whether that card can be lifted or picked up, when it went down,
        // where it is now, and whether it was held still for a long press ([rowFinger]).
        var onCard: String? = null
        var canLift = false
        var canPick = false
        var downTime = 0L
        var at = Offset.Zero
        var held = false
        // The touch was cancelled (the system took it): what the fingers did is not let go.
        var cancelled = false
        // The gesture ended as a throw of the row.
        var thrown = false
        finger[0] = null
        var fourFinger: FullScreenSpread? = null
        var fullScreenAtDown: Boolean? = null
        var overviewAtDown = false
        var visitAtDown = 0L
        var linkAtDown = 0
        var paneChecked = false

        // [cut]: the pinch became another gesture, or the touch was cancelled; it takes no step of the ladder.
        fun endPinch(cut: Boolean) {
            val pane = block ?: return
            if (!moving) return
            if (toward != null) {
                val op = liftOp(stepAtLift(toward, conn.state, tab, pane, conn.connected), intent, conn.connected, cut)
                // A preview that goes with nothing sent lets go of the step, as fingers that slow down do.
                if (op == null) layoutIntentFeel(intent, LayoutIntent())?.let(ends.feel)
                overview.endPreview(blockScale, op)
            }
            overview.pinchEnd(pane, blockScale, speed.perSecond(time))
        }

        // The ladder's intent at [time] ([layoutIntent]), felt as it turns on and off, and the pinch's step with it.
        fun intend(pane: String, step: PinchStep) {
            val way = toward ?: return
            val ln = ln(ratio)
            if (!decided) {
                val next = layoutIntent(intent, way, ln, pinchSpeed.perSecond(time), time)
                layoutIntentFeel(intent, next)?.let(ends.feel)
                intent = next
            }
            overview.pinchToward(tab ?: return, pane, way, blockScale, step, intent.on, previewReach(way, ln))
        }

        // The card under the first finger where the row stands now, and whether it can be lifted or picked up.
        fun lookAtCard() {
            val stage = overview.stage
            val tabs = overview.tabs
            val anchor = overview.rowAnchor()
            onCard = stage?.let { cardAt(down.x, down.y, tabs.size, anchor, overview.progress, overview.scroll, it) }?.let(tabs::get)
            canLift = onCard?.let(overview::liftable) == true
            canPick = mayPickUp(canLift, most, conn.connected, overview.paneMove != null)
        }

        // What the one finger on the cards is ([rowFinger]), by how far it moved along the way they scroll and across it.
        fun cardFinger(): RowFinger {
            val stage = overview.stage
            val scrolled = stage?.let { along(travelX, travelY, it) } ?: travelX
            val crossed = stage?.let { across(travelX, travelY, it) } ?: travelY
            return rowFinger(scrolled, crossed, slop, held, canLift, canPick)
        }

        while (true) {
            // A finger alone and still on a card that can move waits for the long press: when no event comes before it has
            // passed, the card is picked up. Any event in time is the gesture as before.
            val pressLeft = longPressLeft(longPress, time - downTime, mode == Touch.Row && canPick, held, most, decided = lifting != null || moving || spreading)
            // Fingers resting in a fast pinch send no event, yet they slow it: its intent is looked at again in time.
            val intentLeft = if (mode == Touch.Pinch && moving && toward != null && !decided) layoutIntentWait(intent, time) else null
            val wait = pressLeft ?: intentLeft
            val event = when {
                wait == null -> awaitPointerEvent(PointerEventPass.Initial)
                wait > 0 -> withTimeoutOrNull(wait) { awaitPointerEvent(PointerEventPass.Initial) }
                else -> null
            }
            if (event == null && pressLeft == null) {
                time = SystemClock.uptimeMillis()
                block?.let { intend(it, lastPinch) }
                continue
            }
            if (event == null) {
                held = true
                // A still finger does not stop a thrown row or the opening: only the card still under it is picked up.
                val card = onCard
                lookAtCard()
                if (card != null && onCard == card && cardFinger() == RowFinger.Pickup &&
                    overview.pickUpTab(card, at)) {
                    mode = Touch.TabDrag
                    ends.pickedUp()
                }
                continue
            }
            // A wheel over the showing overview is the row's (#551): it turns through the cards, and nothing under the
            // overview — the panes behind it, a list under the stage — scrolls with it. Where the overview is closed
            // the wheel is the pane's (#542): this stage takes none of it.
            if (event.type == PointerEventType.Scroll) {
                if (overview.showing) {
                    val stage = overview.stage
                    val change = event.changes.firstOrNull()
                    if (stage != null && change != null && overview.paneMove == null && overview.tabDrag == null) {
                        // Compose reports a scroll's axes as notch counts: scrollDelta.x the sideways ones as they
                        // come, and the wheel's turn towards the user negated in scrollDelta.y, so turned towards the
                        // user (a negative AXIS_VSCROLL) it is positive here, and to the later cards, as a tilt or a
                        // sideways scroll to the right (scrollDelta.x) is (#551): the row takes the finger's way, as
                        // the pane's sideways wheel does (#550). The notches are counted as the axes give them, not
                        // measured in the platform's px, so a device that sets the two axes' notch px differently
                        // still turns a card a notch on both.
                        overview.wheelBy(change.scrollDelta.x + change.scrollDelta.y)
                    }
                    event.changes.forEach(PointerInputChange::consume)
                }
                continue
            }
            // A finger that lands or lifts is no movement: it must not count as a rest before the release.
            val moved = event.type == PointerEventType.Move
            val pressed = event.changes.filter { it.pressed }
            event.changes.firstOrNull()?.let { time = it.uptimeMillis }
            if (event.changes.any { it.previousPressed && !it.pressed }) speed.lift(time)
            if (pressed.isEmpty()) {
                // A cancelled touch lifts every finger with the lift already consumed: a pinch then takes no step.
                if (event.changes.any { it.previousPressed && !it.pressed && it.isConsumed }) cancelled = true
                if (cancelled || overview.paneMove != null || overview.tabDrag != null) fourFinger?.cancel()
                // A handle's long press gave this gesture to the move, though its finger lifted before it moved.
                if (overview.paneMove != null && most > 0) mode = Touch.PaneDrag
                if (mode != null && mode != Touch.Pane) event.changes.forEach(PointerInputChange::consume)
                break
            }
            if (mode == null) {
                down = pressed.first().position
                downTime = time
                fullScreenAtDown = fullScreenMode()?.takeIf {
                    overview.progress == if (overview.isOpen) 1f else 0f
                }
                overviewAtDown = overview.isOpen
                visitAtDown = conn.focusMoves
                linkAtDown = conn.linkGeneration
            }
            at = pressed.first().position
            most = maxOf(most, pressed.size)
            if (fullScreenAtDown != null) {
                val blocked = moving || spreading || lifting != null || caught || overview.paneMove != null || overview.tabDrag != null ||
                    most > 4 || pressed.any { it.type != PointerType.Touch } || event.changes.any { it.isConsumed }
                val cameFromControl = !paneChecked && most > 1 && !overviewAtDown &&
                    (finger[0]?.let(conn::hasSelection) != false || time - downTime >= longPress)
                if (most > 1) paneChecked = true
                if (blocked || cameFromControl) {
                    fullScreenAtDown = null
                    fourFinger?.cancel()
                }
            }
            // A pane being moved takes the gesture: the long press on its handle began it, or a press in pick mode.
            val next = if (overview.paneMove != null) Touch.PaneDrag else touchMode(mode, pressed.size, overview.progress)
            if (next != mode) {
                if (mode == null && next == Touch.Row) {
                    caught = overview.stage?.let { catchesScroll(it, overview.rowMoving) } == true
                    if (caught) overview.holdRow()
                }
                if (mode == Touch.Pinch) endPinch(cut = true)
                // A pane move takes the gesture from a dragged card: the card goes back with nothing sent.
                if (mode == Touch.TabDrag) overview.cancelTabDrag()
                // Three fingers take over: the lifted card goes back.
                lifting?.let(overview::putBack)
                lifting = null
                mode = next
                travelX = 0f; travelY = 0f; spread = 0f; ratio = 1f
                moving = false
                start = overview.progress
                speed = ReleaseSpeed()
                if (next == Touch.Swipe) pageGeneration = overview.pageGeneration
                if (next == Touch.Pinch) {
                    // Fingers that began between the panes pinch the focused one.
                    block = finger[0] ?: conn.state.focused
                    blockScale = block?.let(conn::scaleOf) ?: 1f
                    lastPinch = PinchStep(blockScale, 0f)
                    val window = block?.let { b -> conn.state.windows.firstOrNull { b in tabBlocks(it) } }
                    tab = window?.id
                    toward = block?.let { layoutPinch(window, it, conn.connected) }
                    overview.dropPreview()
                    intent = LayoutIntent()
                    pinchSpeed = PinchSpeed()
                    decided = false
                }
                // Where the move's press began decides what it does ([PaneMoves.press]).
                if (next == Touch.PaneDrag) moves.press(pressed.first().position)
            }
            // Only fingers that were down before move the gesture: one that lands or lifts changes no distance.
            val kept = pressed.filter { it.previousPressed }
            var dx = 0f
            var dy = 0f
            if (kept.isNotEmpty()) {
                dx = kept.sumOf { (it.position.x - it.previousPosition.x).toDouble() }.toFloat() / kept.size
                dy = kept.sumOf { (it.position.y - it.previousPosition.y).toDouble() }.toFloat() / kept.size
                travelX += dx
                travelY += dy
            }
            if (kept.size >= 2) {
                val now = span(kept.map { it.position })
                val before = span(kept.map { it.previousPosition })
                spread += now - before
                if (before > 0f) ratio *= now / before
            }
            if (mode == Touch.Pane && maxOf(abs(travelX), abs(travelY)) > slop) fullScreenAtDown = null
            // This classification shares the legacy Swipe stream; there is no wait for a fourth finger.
            if (mode == Touch.Swipe && pressed.size == 4 && fourFinger == null) {
                fullScreenAtDown?.let { fourFinger = FullScreenSpread(pressed, enter = !it, slop = slop) }
            }
            fourFinger?.sample(pressed, translating = maxOf(abs(travelX), abs(travelY)) > slop)
            if (fourFinger?.claimed == true) {
                event.changes.forEach(PointerInputChange::consume)
                continue
            }
            val stage = overview.stage
            when (mode) {
                Touch.Swipe -> if (stage != null && pressed.size >= 3) {
                    if (!moving && maxOf(abs(travelX), abs(travelY)) > slop) {
                        horizontal = abs(travelX) > abs(travelY)
                        pageStart = overview.pageOffset
                        if (!horizontal) overview.resetPage()
                        travelX = 0f
                        moving = true
                        travelY = 0f
                        start = overview.progress
                        overview.hold()
                    }
                    if (moving && horizontal) {
                        if (start == 0f) {
                            if (overview.pageGeneration == pageGeneration) overview.dragPage(pageStart + travelX, stage)
                            if (moved) speed.add(time, travelX)
                        // An open grid scrolls up and down, which three fingers open and close: sideways they do nothing.
                        } else if (stage.grid == null) {
                            overview.scrollBy(-dx, pull = true)
                            if (moved) speed.add(time, overview.scroll)
                        }
                    } else if (moving) {
                        val p = swipeProgress(start, travelY, stage)
                        overview.follow(p)
                        if (moved) speed.add(time, p)
                    }
                }
                Touch.Pinch -> block?.let { pane ->
                    if (!moving && abs(spread) > slop) {
                        moving = true
                        ratio = 1f
                    }
                    if (moving) {
                        val step = ladderStep(blockScale, ratio, toward)
                        // While the intent is on the text goes back to its size from before: the fingers reach no end of it.
                        if (!intent.on) pinchFeel(lastPinch, step)?.let(ends.feel)
                        lastPinch = step
                        // The first finger to lift decides the step: the one left moves no distance, nor any intent.
                        if (pressed.size < 2) decided = true
                        if (toward == null) overview.pinchBy(pane, blockScale, step)
                        else {
                            if (moved && !decided) pinchSpeed.add(time, ln(ratio))
                            intend(pane, step)
                        }
                        if (moved) speed.add(time, step.progress)
                    }
                }
                Touch.Row -> if (pressed.size >= 2 && lifting == null) {
                    if (!spreading && abs(spread) > slop) {
                        spreading = true
                        moving = false
                        ratio = 1f
                        start = overview.progress
                        speed = ReleaseSpeed()
                        overview.hold()
                    }
                    if (spreading) {
                        val p = spreadProgress(start, ratio)
                        overview.follow(p)
                        if (moved) speed.add(time, p)
                    }
                } else if (!spreading) {
                    // Until the finger is something, how it moved and the card it went down on decide what ([rowFinger]).
                    if (lifting == null && !moving) {
                        lookAtCard()
                        when (cardFinger()) {
                            // Up or down before sideways, from a card that can go: the finger lifts that card. In the grid,
                            // sideways before up or down, it takes the card aside, either way.
                            RowFinger.Lift -> if (stage != null) {
                                lifting = onCard
                                aside = stage.grid != null
                                liftWay = dismissWay(overview.progress, stage)
                                liftLimit = stage.labelRoom
                                // From here: the card does not jump by the distance the finger needed to be a lift.
                                if (aside) travelX = 0f else travelY = 0f
                                overview.hold()
                            }
                            RowFinger.Scroll -> {
                                moving = true
                                dx = 0f
                                dy = 0f
                                overview.hold()
                            }
                            // A card is picked up when the long press passes with no event (above), not by an event.
                            RowFinger.Pickup, RowFinger.Undecided -> {}
                        }
                    }
                    val card = lifting
                    if (card != null) {
                        // Up in the row; aside in the grid, to the side the finger is on.
                        val lift = if (aside) cardAside(travelX, liftLimit, conn.connected) else cardLift(travelY, liftLimit, conn.connected)
                        val before = overview.liftOf(card) / liftWay
                        overview.lift(card, lift, side = if (aside) sign(travelX) else 0f)
                        liftCrossing(before, lift / liftWay)?.let(ends.crossed)
                        if (moved) speed.add(time, lift / liftWay)
                    } else if (moving) {
                        // Sideways in the row, up and down in the grid.
                        overview.scrollBy(-(stage?.let { along(dx, dy, it) } ?: dx), pull = true)
                        if (moved) speed.add(time, overview.scroll)
                    }
                }
                Touch.PaneDrag -> if (moves.follow(pressed.first().position, pressed.size, travelX, travelY, slop)) {
                    // Pick mode: a swipe begun beside every place moves the row, as on the overview: sideways in the row, up
                    // and down in the grid.
                    overview.scrollBy(-(stage?.let { along(dx, dy, it) } ?: dx))
                    if (moved) speed.add(time, overview.scroll)
                }
                // The card follows one finger; a second one puts it back, and the fingers stay the drag's until all lift.
                Touch.TabDrag -> if (pressed.size > 1) overview.cancelTabDrag() else overview.dragTab(pressed.first().position)
                Touch.Pane -> {}
            }
            if (mode != Touch.Pane) event.changes.forEach(PointerInputChange::consume)
        }

        val startedFull = fullScreenAtDown
        if (fourFinger?.clear == true && !cancelled && startedFull != null && startedFull == fullScreenMode() &&
            !overview.awaitingPage && overview.isOpen == overviewAtDown && conn.focusMoves == visitAtDown && conn.linkGeneration == linkAtDown) {
            onFullScreen(!startedFull)
        }
        when (mode) {
            Touch.Swipe -> if (moving) {
                val velocity = speed.perSecond(time)
                when {
                    !horizontal -> overview.release(velocity)
                    // Three fingers sideways moved no grid ([Touch.Swipe] above): there is nothing to throw. A touch the
                    // system took let nothing go: the row lands on no card of another session.
                    start > 0f -> if (overview.stage?.grid == null) {
                        thrown = true
                        overview.throwRow(velocity, lands = !cancelled, strays = cancelled)
                    }
                    overview.pageGeneration == pageGeneration -> overview.stage?.let { overview.releasePage(velocity, it, cancelled) }
                }
            }
            Touch.Pinch -> endPinch(cut = cancelled)
            Touch.Row -> when {
                lifting != null -> {
                    if (overview.letGo(lifting, speed.perSecond(time), ends.dismiss)) ends.flies()
                    // The lift stopped a row on its way: it rests on a card, and shows no tab of another session for that.
                    overview.throwRow(0f, strays = true)
                }
                spreading -> overview.release(speed.perSecond(time))
                // The row rests on a card: one of another session is shown (#508), unless the system took the touch.
                moving -> {
                    thrown = true
                    overview.throwRow(speed.perSecond(time), lands = !cancelled, strays = cancelled)
                }
                // The finger only stopped the grid: no tab is picked, and a grid stopped past an end of its content goes back within it.
                caught -> overview.throwRow(0f)
                // A tap: on a card it picks that tab, beside the cards it goes back to the selected one.
                most == 1 && abs(travelX) <= slop && abs(travelY) <= slop -> {
                    val stage = overview.stage
                    val tabs = overview.tabs
                    val anchor = overview.rowAnchor()
                    val card = stage?.let { placeAt(down.x, down.y, rowPlaces(tabs.size, overview.newTabCard), anchor, overview.progress, overview.scroll, it) }
                    when (card) {
                        null -> overview.close()
                        in tabs.indices -> overview.pick(tabs[card])
                        // The place after the last tab's is the new-tab card's (#230), when it shows.
                        else -> if (overview.newTabCard && card == tabs.size) overview.newTab() else overview.pickOther(card)
                    }
                }
            }
            Touch.PaneDrag -> moves.release(speed.perSecond(time))
            // Its tab moves to the place the card is over; on its own place, or after a cancel, nothing is sent.
            Touch.TabDrag -> if (overview.dropTab()) ends.feel(Feel.Confirm)
            Touch.Pane, null -> {}
        }
        // However the fingers left it: the overview never stays between its ends.
        if (mode != Touch.Pane && overview.adrift) overview.release(0f)
        // A finger that moved the row and ended as another gesture (a pinch, a swipe up or down) threw nothing: it has
        // the row no more, and the cards are those of now ([OverviewState.drawnOrder]). A thrown row keeps its order
        // until it has come to rest ([OverviewState.throwRow]).
        if (!thrown) overview.letGoRow()
    }
}
