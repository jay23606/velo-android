package io.github.yhzion.velo.ui

/** Decoded result of `VeloCore.paneFind` / `HostConnection.find`. */
internal sealed interface NativeFindResult {
    data object Unavailable : NativeFindResult
    /** The native matcher refused the pattern (`-2`): the regular expression is invalid (#928). */
    data object Invalid : NativeFindResult
    data class Found(val count: Int, val position: Int, val pending: Boolean) : NativeFindResult
}

/** The packing is `-1` unavailable, `-2` invalid regex, else pending/count/position (#928). */
internal fun decodeFindResult(raw: Long): NativeFindResult {
    if (raw == -2L) return NativeFindResult.Invalid
    if (raw < 0) return NativeFindResult.Unavailable
    val pending = (raw and (1L shl 62)) != 0L
    val count = ((raw ushr 32) and 0x3fffffff).toInt()
    val position = raw.toInt()
    return NativeFindResult.Found(count = count, position = position, pending = pending)
}

/** The last completed (non-pending) search outcome for the bar's count slot. */
internal sealed interface SearchTerminalState {
    data class Matches(val position: Int, val count: Int) : SearchTerminalState
    data object NoMatches : SearchTerminalState
    data object Unavailable : SearchTerminalState
    /** The pattern did not compile, so the slot says that instead of a count (#928). */
    data object Invalid : SearchTerminalState
}

internal enum class CountTone { Primary, Secondary, Danger }

/**
 * What the count slot displays right now (#911, #928). On a narrow pane the slot moves below the
 * query row instead of sharing the field with the query, so the strings stay the sheet's full
 * words at every width.
 */
internal sealed interface SearchCountSlot {
    data object Blank : SearchCountSlot
    data object Spinner : SearchCountSlot
    data class Text(
        val shown: String,
        val spoken: String = shown,
        val tone: CountTone,
    ) : SearchCountSlot
}

/**
 * Pure state machine for the search bar's count slot and navigation buttons (#911, #928).
 * - Empty query: blank slot, prev/next disabled.
 * - Typing or running within the first 150 ms: keeps the last terminal text (no flicker).
 * - Still running past 150 ms: shows the 14 dp spinner ("Searching", not a live region).
 * - Terminal result: swaps directly to `"n of m"`, `"No matches"`, `"Unavailable"`
 *   (spoken `"Search unavailable"`), or `"Invalid"` (spoken `"Invalid regular expression"`).
 * [options] is the mask every find for this query carries; clearing the query keeps it (#928).
 */
internal data class PaneSearchState(
    val query: String = "",
    val lastTerminal: SearchTerminalState? = null,
    val running: Boolean = false,
    val showSpinner: Boolean = false,
    val options: Int = 0,
) {
    val countSlot: SearchCountSlot
        get() = when {
            query.isEmpty() -> SearchCountSlot.Blank
            running && showSpinner -> SearchCountSlot.Spinner
            else -> when (val t = lastTerminal) {
                null -> SearchCountSlot.Blank
                is SearchTerminalState.Matches -> SearchCountSlot.Text("${t.position} of ${t.count}", tone = CountTone.Primary)
                SearchTerminalState.NoMatches -> SearchCountSlot.Text("No matches", tone = CountTone.Secondary)
                SearchTerminalState.Unavailable -> SearchCountSlot.Text("Unavailable", spoken = "Search unavailable", tone = CountTone.Danger)
                SearchTerminalState.Invalid -> SearchCountSlot.Text("Invalid", spoken = "Invalid regular expression", tone = CountTone.Danger)
            }
        }

    val canNavigate: Boolean
        get() = query.isNotEmpty() && lastTerminal is SearchTerminalState.Matches && lastTerminal.count > 0

    /** Whether the last result refused the pattern; the field exposes this as a semantics error (#928). */
    val invalidPattern: Boolean
        get() = query.isNotEmpty() && lastTerminal == SearchTerminalState.Invalid

    fun onEmpty(): PaneSearchState = PaneSearchState(options = options)

    fun onQueryChanged(next: String): PaneSearchState =
        if (next.isEmpty()) onEmpty()
        else copy(query = next, running = false, showSpinner = false)

    fun onSearchStarted(): PaneSearchState =
        if (query.isEmpty()) onEmpty()
        else copy(running = true, showSpinner = false)

    fun onSpinnerDue(): PaneSearchState =
        if (query.isNotEmpty() && running) copy(showSpinner = true) else this

    fun onNativeResult(result: NativeFindResult): PaneSearchState = when (result) {
        NativeFindResult.Unavailable -> copy(
            lastTerminal = SearchTerminalState.Unavailable,
            running = false,
            showSpinner = false,
        )
        NativeFindResult.Invalid -> copy(
            lastTerminal = SearchTerminalState.Invalid,
            running = false,
            showSpinner = false,
        )
        is NativeFindResult.Found -> if (result.pending) {
            copy(running = true)
        } else {
            copy(
                lastTerminal = if (result.count > 0) SearchTerminalState.Matches(result.position, result.count) else SearchTerminalState.NoMatches,
                running = false,
                showSpinner = false,
            )
        }
    }
}
