package io.github.yhzion.velo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.ui.theme.VeloMenu
import io.github.yhzion.velo.ui.theme.MenuItem as VeloMenuItem
import io.github.yhzion.velo.ui.theme.VeloTheme
import io.github.yhzion.velo.ui.theme.glass
import io.github.yhzion.velo.ui.theme.rememberTitleText
import kotlin.math.roundToInt

/*
 * The session strip at the top of the overview (#229), as macOS shows its desktops above the
 * windows of Mission Control: one chip per session of the server, and a tap shows that session's
 * tabs in the row below. A chip draws a sketch of the session's tabs, not their screens: a
 * terminal shown is taken and fitted to this device, so drawing another session's would resize it.
 */

/** A chip draws at most this many tab cells. */
private const val MAX_CELLS = 6

/**
 * One session's chip. [tabs] counts its tabs, null while they are not known. [shownTab] is the
 * place of the tab it shows (-1 when none is known); [current] marks the session the panes show;
 * [attention]: one of its tabs has news the user has not seen.
 */
data class SessionChip(
    val id: String,
    val label: String,
    val tabs: Int?,
    val shownTab: Int,
    val current: Boolean,
    val attention: Boolean,
    /** The session's tab ids in the strip's cell order. */
    val tabIds: List<String> = emptyList(),
    /** The tab indices whose cells are lit; empty for a New Tab-only focus. */
    val activeTabs: Set<Int> = setOfNotNull(shownTab.takeIf { it >= 0 }),
)

/** The overview focus whose session chip and tab cells the strip shows: the tab ids active in [session] on [remote]. */
data class StripFocus(val remote: String, val session: String, val tabs: Set<String> = emptySet())

/**
 * The chips of [state]'s sessions in the server's order. [attention] says whether a tab's row
 * wants the user, as the sidebar's mark does ([wantsAttention]).
 */
fun sessionChips(state: UiState, attention: (TabRow) -> Boolean): List<SessionChip> {
    val groups = sessionGroups(state, active = true, collapsed = emptySet(), activityOnly = false, query = "")
        .associateBy { it.id }
    return state.sessions.map { s ->
        val current = s.id == state.session
        val tabs = s.tabs.orEmpty()
        // The panes' own selection first: the session list may still mark the tab shown before.
        val shown = tabs.indexOfFirst { current && it.id == state.window }.takeIf { it >= 0 }
            ?: tabs.indexOfFirst { it.active }
        SessionChip(
            id = s.id,
            label = s.label.ifEmpty { "Session" },
            tabs = s.tabs?.size,
            shownTab = shown,
            current = current,
            attention = groups[s.id]?.rows.orEmpty().any(attention),
            tabIds = tabs.map { it.id },
            activeTabs = setOfNotNull(shown.takeIf { it >= 0 }),
        )
    }
}

/** The cells a chip draws for [tabs] tabs, true for each active tab index (past the last cell, the last). */
fun chipCells(tabs: Int, active: Set<Int>): List<Boolean> {
    val cells = tabs.coerceIn(0, MAX_CELLS)
    val lit = active.filter { it >= 0 }.map { minOf(it, cells - 1) }.toSet()
    return List(cells) { it in lit }
}

/** The cells a chip draws for [tabs] tabs, true for the one of the tab shown ([shown]; past the last cell, the last). */
fun chipCells(tabs: Int, shown: Int): List<Boolean> = chipCells(tabs, if (shown < 0) emptySet() else setOf(shown))

/** [remotes] with the chip of [session] on [remote] current and light from [tabs], no other chip lit; unknown sessions change nothing. */
fun stripFocus(remotes: List<StripRemote>, remote: String, session: String, tabs: Set<String>): List<StripRemote> {
    if (remotes.none { r -> r.id == remote && r.chips.any { it.id == session } }) return remotes
    return remotes.map { r ->
        r.copy(chips = r.chips.map { chip ->
            val here = r.id == remote && chip.id == session
            chip.copy(current = here,
                activeTabs = if (here) chip.tabIds.withIndex().filter { it.value in tabs }.map { it.index }.toSet() else emptySet())
        })
    }
}

/** What a screen reader says for a session's chip; [remote] names the remote of a session the panes are not on (#236). */
fun sessionChipDescription(label: String, tabs: Int?, remote: String? = null): String {
    val name = if (remote == null) "Session $label" else "Session $label on $remote"
    return when (tabs) {
        null -> name
        0 -> "$name, no tabs"
        1 -> "$name, 1 tab"
        else -> "$name, $tabs tabs"
    }
}

/**
 * A saved remote as the strip sees it (#236). [chips] are its sessions' ([sessionChips]), [active]
 * marks the remote the panes show, and [connected] says whether its connection is up. [icon] is
 * its saved `Remote.icon` (#325), drawn by its name.
 */
data class StripRemote(val id: String, val name: String, val active: Boolean, val connected: Boolean,
                       val chips: List<SessionChip>, val icon: String, val instance: String? = null)

/**
 * The remotes whose sessions the strip shows, in the order saved. The active remote is always
 * shown: it holds New Session, and offline its chips are greyed out. Another remote is shown only
 * while it is connected and has a session to go to. A chip is current only on the active remote,
 * because another remote's shown session is not what the panes show. [chosen] is a session of the
 * active remote tapped on the strip that the server has not shown yet: it is the current chip at
 * once (#246). A [chosen] session the active remote does not have changes nothing.
 */
fun stripRemotes(remotes: List<StripRemote>, chosen: String? = null): List<StripRemote> =
    remotes.filter { it.active || (it.connected && it.chips.isNotEmpty()) }
        .map { r ->
            when {
                !r.active -> r.copy(chips = r.chips.map { it.copy(current = false) })
                chosen != null && r.chips.any { it.id == chosen } -> r.copy(chips = r.chips.map { it.copy(current = it.id == chosen) })
                else -> r
            }
        }

/**
 * [remotes] with the chip of the session [session] of the remote [remote] as the current one, and no other (#508): the
 * overview's row stands on that session's cards, whichever remote it is on. A session the strip has no chip for
 * changes nothing.
 */
fun stripFront(remotes: List<StripRemote>, remote: String, session: String): List<StripRemote> {
    if (remotes.none { r -> r.id == remote && r.chips.any { it.id == session } }) return remotes
    return remotes.map { r -> r.copy(chips = r.chips.map { it.copy(current = r.id == remote && it.id == session) }) }
}

/** One thing the strip draws: a remote's name, a session's chip, or New Session. */
sealed interface StripItem {
    data class Name(val remote: StripRemote) : StripItem
    data class Chip(val remote: StripRemote, val chip: SessionChip) : StripItem
    data object NewSession : StripItem
}

/**
 * What the strip draws from left to right. With one remote it is its chips and New Session, as in
 * #229. With several, each remote's chips follow its name. New Session follows the active remote's
 * chips, since it makes the session on that remote.
 */
fun stripItems(remotes: List<StripRemote>, showNewSession: Boolean = true): List<StripItem> {
    val named = remotes.size > 1
    return remotes.flatMap { r ->
        listOfNotNull<StripItem>(if (named) StripItem.Name(r) else null) +
            r.chips.map { StripItem.Chip(r, it) } +
            listOfNotNull<StripItem>(if (r.active && showNewSession) StripItem.NewSession else null)
    }
}

/** The middle of item [index] along the strip, from the [widths] of its items and the [gap] between two. */
fun stripMiddle(widths: List<Float>, gap: Float, index: Int): Float =
    widths.take(index).sum() + index * gap + widths[index] / 2

/** Above the row in the overview, for the session strip (#229). */
internal val StripRoom = 96.dp
private val ChipWidth = 136.dp
private val ChipHeight = 64.dp
private val ChipGap = 12.dp
private val StripPadding = 16.dp
private val CellWidth = 14.dp
private val CellHeight = 10.dp
/** A remote's name before its chips, where the strip shows several remotes (#236). */
private val RemoteNameWidth = 72.dp

/** What TalkBack says a long press on a session's chip does (#236). */
private const val SessionMenuLabel = "Show session menu"

/**
 * What the strip shows, and what its chips do beyond a switch of session on this remote (#236).
 * The workspace makes it, since it knows every remote. [remotes] is read while the strip is drawn,
 * so only the strip follows the other remotes' sessions. [showElsewhere] shows another remote's
 * session; [rename] and [close] act on a chip's session on its own remote, as the sidebar's menu does.
 */
internal class StripSource(
    val remotes: () -> List<StripRemote>,
    val showElsewhere: (StripRemote, SessionChip) -> Unit,
    val rename: (StripRemote, SessionChip) -> Unit,
    val close: (StripRemote, SessionChip) -> Unit,
)

/**
 * The session strip above the row (#229): a chip for every session and New Session. With other
 * remotes connected, their sessions follow under each remote's name (#236). It comes down with the
 * overview. A chip draws its session's tabs as cells, the one it shows lit, and a dot while one of
 * them has news; the session shown has the accent edge. A long press opens the session's menu.
 * [opaque]: the strip's room has the backdrop's colour behind the chips, for cards that pass under it (the grid's, #281).
 */
@Composable
internal fun SessionStrip(strip: StripSource, overview: OverviewState, modifier: Modifier, opaque: Boolean = false, showNewSession: Boolean = true) {
    // While the row stands on another session's cards (#508) the current chip is that of the card in front, on its
    // remote. A chip that was tapped keeps the mark until its session is shown ([OverviewState.chosen]).
    // The overview's own focus lights its session chip and tab cells; a tapped chip keeps the mark until its session
    // is shown ([OverviewState.chosen]); the rail's wheel keeps the front-session chip it had.
    val focus = overview.focus.takeIf { overview.chosen == null && !overview.wheel }
    val front = overview.frontSession.takeIf { overview.chosen == null && focus == null }
    val remotes = strip.remotes().let { all ->
        when {
            focus != null -> stripFocus(all, focus.remote, focus.session, focus.tabs)
            front != null -> stripFront(all, front.first, front.second)
            else -> all
        }
    }
    val items = stripItems(remotes, showNewSession)
    val online = remotes.firstOrNull { it.active }?.connected == true
    // While the rail's wheel turns (#510) the strip is only seen: a thumb on it would cut the wheel out under the
    // other finger, so its chips take no tap, no long press and no click, and it does not scroll.
    val touchable = !overview.wheel
    val scroll = overview.stripScroll
    val density = LocalDensity.current
    val current = items.indexOfFirst { it is StripItem.Chip && it.chip.current }
    val currentChip = (items.getOrNull(current) as? StripItem.Chip)?.let { it.remote.id to it.chip.id }
    // The chip of the session shown stays in sight: after a switch, a new session, a strip drawn anew. Not when only
    // its place changes (another remote connects): the strip stays where the user scrolled it.
    LaunchedEffect(currentChip) {
        if (current < 0) return@LaunchedEffect
        // Once the strip is laid out with that chip.
        withFrameNanos {}
        val widths = with(density) { items.map { stripItemWidth(it).toPx() } }
        val gap = with(density) { ChipGap.toPx() }
        val padding = with(density) { StripPadding.toPx() }
        val middle = padding + stripMiddle(widths, gap, current) - scroll.viewportSize / 2f
        scroll.animateScrollTo(middle.roundToInt().coerceIn(0, scroll.maxValue))
    }
    Box(
        modifier.stripPlace(overview)
            // Every touch on the strip is the strip's: beside the chips it would be a tap beside the cards,
            // which closes the overview.
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() } }
            // Inside the layer: the colour comes down and fades in with the chips.
            .then(if (opaque) Modifier.background(VeloTheme.colors.backdrop.surface) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.horizontalScroll(scroll, enabled = touchable).padding(horizontal = StripPadding),
            horizontalArrangement = Arrangement.spacedBy(ChipGap), verticalAlignment = Alignment.CenterVertically,
        ) {
            for (item in items) when (item) {
                is StripItem.Name -> key("remote", item.remote.id) { StripRemoteName(item.remote) }
                is StripItem.Chip -> key(item.remote.id, item.chip.id) { SessionChipView(item.remote, item.chip, strip, overview, touchable) }
                StripItem.NewSession -> key("new") { NewSessionChip(online, overview, touchable) }
            }
        }
    }
}

/** Where the session strip stands: across the top of the pane area, its room high, coming down and fading in with the overview. */
private fun Modifier.stripPlace(overview: OverviewState): Modifier = fillMaxWidth().height(StripRoom).graphicsLayer {
    alpha = overview.progress
    translationY = -(1f - overview.progress) * size.height
}

/**
 * The strip's room with no strip in it, in the backdrop's colour the strip has over the grid ([SessionStrip]): a pane move's
 * overview draws no strip ([showsStrip]), and grid cards scrolled up pass under its capsule there (#281). Laid over the cards
 * and their places, under the capsule. It takes no touch, as the gesture under it is the move's.
 */
@Composable
internal fun StripBackdrop(overview: OverviewState, modifier: Modifier) {
    Box(modifier.stripPlace(overview).background(VeloTheme.colors.backdrop.surface))
}

/** How wide the strip draws [item]: the widths [stripMiddle] adds up. */
private fun stripItemWidth(item: StripItem): Dp = when (item) {
    is StripItem.Name -> RemoteNameWidth
    is StripItem.Chip -> ChipWidth
    StripItem.NewSession -> ChipHeight
}

/**
 * A remote's name before its chips (#236), under the remote's chosen icon at 18 (#325, RailMark board: no slash, the
 * cell does not show the connection); the active remote's is drawn as the sidebar marks it.
 */
@Composable
internal fun StripRemoteName(remote: StripRemote) {
    val backdrop = VeloTheme.colors.backdrop
    val color = if (remote.active) backdrop.text else backdrop.secondary
    Column(
        Modifier.testTag("overview-name-${remote.name}").size(RemoteNameWidth, ChipHeight).clearAndSetSemantics {
            heading()
            contentDescription = "Remote ${remote.name}"
        },
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(remoteIconDrawable(remote.icon, forDevice = false)), null, Modifier.size(18.dp).testTag("strip-remote-icon-${remote.name}"),
            tint = if (remote.active) backdrop.accent else color)
        Text(remote.name, color = color, style = VeloTheme.type.caption, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun SessionChipView(remote: StripRemote, chip: SessionChip, strip: StripSource, overview: OverviewState, touchable: Boolean) {
    val backdrop = VeloTheme.colors.backdrop
    val context = LocalContext.current
    val shape = RoundedCornerShape(12.dp)
    val online = remote.connected
    val description = sessionChipDescription(chip.label, chip.tabs, remote = if (remote.active) null else remote.name)
    var menu by remember { mutableStateOf(false) }
    val show = { if (remote.active) overview.showSession(chip.id) else strip.showElsewhere(remote, chip) }
    val link = if (online) copyableRexSessionLink(chip.id, remote.instance) else null
    Box(
        Modifier.testTag("strip-chip-${chip.id}").size(ChipWidth, ChipHeight).graphicsLayer { alpha = if (online) 1f else OFFLINE_ALPHA }
            // The chip is chrome's glass under the backdrop's ink, in the appearance the backdrop follows (#1113).
            .glass(VeloTheme.colors.chrome, shape, VeloTheme.sizes.edge, selected = chip.current)
            .then(if (chip.current) Modifier.border(2.dp, backdrop.accent, shape) else Modifier)
            // Not even a disabled click while the wheel turns: that would still be one to the screen reader.
            .then(if (touchable) Modifier.combinedClickable(enabled = online, onLongClickLabel = SessionMenuLabel, onLongClick = { menu = true }, onClick = show)
                else Modifier)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                selected = chip.current
                if (!online) disabled()
                if (touchable) onClick {
                    show()
                    true
                }
                if (online && touchable) onLongClick(SessionMenuLabel) {
                    menu = true
                    true
                }
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(rememberTitleText(chip.label), Modifier.weight(1f, fill = false), color = if (chip.current) backdrop.text else backdrop.secondary,
                    style = VeloTheme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                chip.tabs?.let { Text("$it", color = backdrop.secondary, style = VeloTheme.type.caption, maxLines = 1) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                chipCells(chip.tabs ?: 0, chip.activeTabs).forEach { lit ->
                    Box(Modifier.size(CellWidth, CellHeight).clip(RoundedCornerShape(2.dp))
                        .background(if (lit) backdrop.accent else backdrop.glassEdge))
                }
            }
        }
        // News in one of its tabs, by the sidebar's measure.
        if (chip.attention) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(backdrop.accent))
        // The sidebar's session menu, with the same questions ([sessionMenu]).
        VeloMenu(menu, onDismissRequest = { menu = false }) {
            for (item in sessionMenu(online, copyLink = link != null)) {
                val close = item.action == SessionAction.Close
                VeloMenuItem(item.label, {
                    menu = false
                    when (item.action) {
                        SessionAction.Close -> strip.close(remote, chip)
                        SessionAction.Rename -> strip.rename(remote, chip)
                        SessionAction.CopyLink -> link?.let { copyToClipboard(context, it) }
                        else -> Unit
                    }
                }, icon = when (item.action) {
                    SessionAction.Close -> Icons.Default.Close
                    SessionAction.CopyLink -> Icons.Outlined.Link
                    else -> Icons.Default.Edit
                }, enabled = item.enabled, destructive = close)
            }
        }
    }
}

@Composable
private fun NewSessionChip(online: Boolean, overview: OverviewState, touchable: Boolean) {
    val backdrop = VeloTheme.colors.backdrop
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.size(ChipHeight, ChipHeight).graphicsLayer { alpha = if (online) 1f else OFFLINE_ALPHA }
            .clip(shape).border(1.dp, backdrop.glassEdge, shape)
            .then(if (touchable) Modifier.clickable(enabled = online) { overview.newSession() } else Modifier)
            .clearAndSetSemantics {
                contentDescription = "New Session"
                role = Role.Button
                if (!online) disabled()
                if (touchable) onClick {
                    overview.newSession()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.Add, null, Modifier.size(24.dp), tint = backdrop.secondary)
    }
}
