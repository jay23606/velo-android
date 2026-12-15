package io.github.yhzion.velo.ui

import io.github.yhzion.velo.ui.icon.ProgramIconDefinitions
import io.github.yhzion.velo.ui.icon.ProgramIconInfo
import io.github.yhzion.velo.ui.icon.programIcon
import io.github.yhzion.velo.ui.theme.TileDot
import io.github.yhzion.velo.ui.theme.tileBehind
import io.github.yhzion.velo.ui.theme.tileLabel

/** [others] holds spoken names in layout order. [behind] holds the representative layers, nearest first. */
data class TabTileLook(
    val icon: ProgramIconInfo, val panes: Int, val dot: TileDot?,
    val others: List<String?> = emptyList(), val behind: List<ProgramIconInfo> = emptyList(),
    val progress: Int? = null,
    val leadHint: String? = null, val spoken: ProgramIconInfo = icon,
)

private fun PaneProgram.icon(shown: Boolean, focused: Boolean): ProgramIconInfo {
    val icon = programIcon(glyph)
    return icon.copy(instanceID = block ?: icon.instanceID, activeTab = shown, activePane = shown && focused)
}

/** Use the program of the pane whose status is drawn. A promoted visible pane exchanges its
 * place with the lead in layout order. A minimized pane can report without increasing the count.
 * A named status record already carries a canonical agent ID. No command is resolved here. */
internal fun tabTile(row: TabRow, activity: TabActivity, shown: Boolean = row.shown): TabTileLook {
    val leadAgent = activity.icon?.takeIf { it != row.icon }?.let(TabAgent::from)
    val lead = PaneProgram(row.block, activity.icon ?: row.icon, leadAgent?.wire ?: row.glyph)
    val count = row.panes.coerceAtLeast(1)
    val siblings = row.programs.visible
    val promoted = activity.block?.takeUnless { it == row.block }
    val index = if (promoted == null) -1 else siblings.indexOfFirst { it.block == promoted }
    val source = siblings.getOrNull(index) ?: row.programs.minimized.firstOrNull { it.block == promoted }
    val face = activity.reportedAgent?.let { PaneProgram(promoted, it.wire, it.wire) } ?: source ?: lead
    val panes = if (index < 0) siblings else siblings.toMutableList().apply {
        add(row.programs.leadIndex.coerceIn(0, size), lead)
        removeAll { it.block == promoted }
    }
    val dot = tileDot(activity.badge)
    val progress = tileProgress(row, activity)
    fun info(pane: PaneProgram) = pane.icon(shown, focused = !row.pane && pane.block == row.block)
    val icon = info(face).copy(badge = dot, progress = progress)
    val layers = tileBehind(icon, panes.map(::info), count)
    // Speech describes the tab, so a report never changes the lead program or the order of a tie.
    val names = siblings.map { pane -> pane.glyph?.let { programIcon(it).label } ?: pane.hint }
    return TabTileLook(icon, count, dot, names, layers, progress, lead.hint, if (face == lead) icon else info(lead))
}

/**
 * The progress the tile of [row] shows as a pie in place of its logo (#250): the percent the program of the pane whose
 * report the tile shows reports ([TabRow.tileReport]: the worst of the tab's panes', #790) while that program works and
 * the tab shows it working with nothing unseen. A program that waits, fails or finishes goes back to its logo and dot,
 * as Rex for Mac's does (report 242, section 6), even with a progress.
 */
internal fun tileProgress(row: TabRow, activity: TabActivity): Int? {
    val report = row.tileReport
    return report.progress?.takeIf { report.activity == "working" && activity.indicator == TabIndicator.Working &&
        (activity.badge == null || activity.badge == TabIndicator.Unread) }
}

/**
 * The dot a report not yet seen ([TabActivity.badge]) puts at the tile's upper right: blue for a
 * finish, red for a failure, orange for a program that waits for the user (owner decision 2).
 * A program at work is no report to see: it has no dot.
 */
internal fun tileDot(badge: TabIndicator?): TileDot? = when (badge) {
    TabIndicator.Done, TabIndicator.Unread -> TileDot.Unread
    TabIndicator.Error -> TileDot.Failed
    TabIndicator.Waiting, TabIndicator.Permission, TabIndicator.Question, TabIndicator.Auth -> TileDot.Waiting
    else -> null
}

/** Manual reminders say only Unread, never the name of a report that didn't happen. */
internal fun TabIndicator.unreadDescription(alreadySaid: TabIndicator? = null): String =
    if (this == TabIndicator.Unread || this == alreadySaid) "Unread" else "Unread, $description"

/** What a tab's row draws at its end: three dots while its program works, an orange dot while it waits, the offline mark. */
enum class RowMark { Working, Waiting, Offline }

/** The mark at the end of a row whose program shows [indicator] now; a finish or a failure is said by the tile's dot and the second line. */
internal fun rowMark(indicator: TabIndicator?): RowMark? = when (indicator) {
    TabIndicator.Working, TabIndicator.CodexActive -> RowMark.Working
    TabIndicator.Waiting, TabIndicator.Permission, TabIndicator.Question, TabIndicator.Auth -> RowMark.Waiting
    TabIndicator.Offline -> RowMark.Offline
    else -> null
}

/** Where the percent of a progress pie goes among a line's parts ([progressSaid]). */
enum class PercentAt {
    /** After the state that opens the line: a sidebar row's "Working · 30% · 2m since report · ~". */
    AfterState,
    /** Before words that have no state: an Activity row's session, "30% · T250". */
    First,
    /** After the words: the caption's "studio · Index files · 30%". */
    Last,
}

/**
 * What a screen reader hears for a line of [words] when its [tile] draws a progress pie (#251): the percent put [at]
 * its place among the parts. Null without a pie, when the line says only what it draws. The screen shows no percent,
 * as Rex for Mac's does not, and the words are no state, so a new percent is heard when the line is reached, not as
 * it comes.
 */
internal fun progressSaid(tile: TabTileLook, words: String?, at: PercentAt): String? {
    val percent = tile.progress?.let { "$it%" } ?: return null
    val parts = words?.split(" · ").orEmpty().filter(String::isNotEmpty)
    return when {
        at == PercentAt.AfterState && parts.isNotEmpty() -> listOf(parts.first(), percent) + parts.drop(1)
        at == PercentAt.Last -> parts + percent
        else -> listOf(percent) + parts
    }.joinToString(" · ")
}

/** The mark at the end of a row whose [tile] is drawn: a tile with a progress pie already shows the work, so no dots (#250). */
internal fun rowMark(indicator: TabIndicator?, tile: TabTileLook): RowMark? =
    rowMark(indicator).takeUnless { it == RowMark.Working && tile.progress != null }

/**
 * What a screen reader says for a tab's tile: its brand's name and its panes ([tileLabel]). A program
 * without a brand of its own is called by its name ([hint]), as its mark was before the tiles. When its
 * panes run more than one program, the make-up follows (#217): "bash, 8 panes: 4 Claude Code, 2 OpenCode,
 * 1 Codex, 1 bash", the most panes first, a tie in layout order, and the panes whose program is not known last.
 */
internal fun tabTileDescription(tile: TabTileLook, hint: String?): String =
    listOfNotNull(tileProgram(tile, hint), tilePanes(tile)).joinToString(", ") + tileMakeUp(tile, hint).orEmpty()

/** A monogram still speaks the program name. An unknown terminal can use its own hint. */
internal fun tileProgram(tile: TabTileLook, hint: String?): String =
    if (tile.spoken.glyphID != "terminal") tile.spoken.label
    else (tile.leadHint ?: hint)?.trim()?.takeIf { it.isNotEmpty() } ?: tile.spoken.label

/** Compare speech with the name of this program only. This never chooses a glyph from a title. */
internal fun ProgramIconInfo.namesProgram(name: String, hint: String?): Boolean {
    if (glyphID == "terminal") return false
    val command = name.trim().removePrefix("-").lowercase().removeSuffix(".exe")
    return glyphID == command || hint?.equals(name, ignoreCase = true) == true ||
        ProgramIconDefinitions.catalog[glyphID]?.commands.orEmpty().any { it.equals(command, ignoreCase = true) } ||
        TabAgent.from(command)?.wire == glyphID
}

private fun tilePanes(tile: TabTileLook): String? = if (tile.panes > 1) "${tile.panes} panes" else null

/** ": 4 Claude Code, 2 OpenCode, 1 bash" for a tile whose panes run more than one program, else null. */
private fun tileMakeUp(tile: TabTileLook, hint: String?): String? {
    if (tile.panes < 2) return null
    val others = (tile.others + List((tile.panes - 1 - tile.others.size).coerceAtLeast(0)) { null }).take(tile.panes - 1)
    val names = others.map { it?.trim()?.takeIf(String::isNotEmpty) }
    // The lead pane after the others, so a tie lists the other panes in layout order first.
    val counts = (names.filterNotNull() + tileProgram(tile, hint)).groupingBy { it }.eachCount()
    if (counts.size < 2) return null
    val unknown = names.count { it == null }
    return ": " + (counts.entries.sortedByDescending { it.value }.map { "${it.value} ${it.key}" } +
        listOfNotNull(unknown.takeIf { it > 0 }?.let { "$it unknown" })).joinToString(", ")
}

/**
 * What a screen reader hears for a tab's row besides its second line: the tile's [description] with
 * its [state], and the row's name unless it only says the tile's program again ([nameSaid]).
 */
internal data class RowTileSpeech(val description: String, val state: String?, val nameSaid: Boolean)

/**
 * What a tab's row says, so it says each part once (#150). The tile says the program and the panes
 * ([tabTileDescription]); the row's [name] is said unless it is that program. The second line says
 * what the program does now ([mark]) and the folder ([tabRowSubtitle]), so the tile's state is only
 * a report not yet seen ([badge]): "Unread", with the report's words when the second line does not
 * say them. A progress pie's percent is not the tile's state, which a screen reader would say again at each new
 * percent: the row's words say it ([progressSaid], #251).
 */
internal fun tabRowTileSpeech(tile: TabTileLook, hint: String?, name: String, badge: TabIndicator?, mark: TabIndicator?): RowTileSpeech =
    RowTileSpeech(
        tabTileDescription(tile, hint),
        badge?.unreadDescription(mark),
        nameSaid = name.trim().let { n ->
            // A tab without a name of its own is named by its command, such as nvim for Neovim. Every
            // unknown name maps to Terminal, so a Terminal tile's name is compared as it is.
            !(tileProgram(tile, hint).equals(n, ignoreCase = true) || tile.spoken.namesProgram(n, tile.leadHint ?: hint))
        },
    )
