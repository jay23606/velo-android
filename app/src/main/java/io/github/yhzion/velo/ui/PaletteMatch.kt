package io.github.yhzion.velo.ui

private val PaletteWordSeparator = Regex("\\s+")

/**
 * The palette's match rule for a typed [query]: it is split on whitespace, and a label matches when it
 * contains every word, ignoring case, in any order, so `tab new` finds `New Tab` and `mac zsh` finds
 * `Go to Tab: zsh · mac`. A blank query matches every label.
 *
 * [filterRanked] lists labels that hold the whole query as typed ahead of the others, so a query that
 * matched before words could come in any order keeps its first row, and Enter runs the same command.
 */
internal class PaletteQuery(query: String) {
    private val phrase = query.trim()
    val words: List<String> = if (phrase.isEmpty()) emptyList() else phrase.split(PaletteWordSeparator)
    val isBlank: Boolean get() = words.isEmpty()

    fun matches(label: String): Boolean = words.all { label.contains(it, ignoreCase = true) }

    /** Whether [label] holds the whole query as typed, the rule before words could come in any order. */
    fun matchesAsTyped(label: String): Boolean = label.contains(phrase, ignoreCase = true)

    /** The matching [items], those whose [label] holds the query as typed first, each group in its own order. */
    fun <T> filterRanked(items: List<T>, label: (T) -> String): List<T> {
        if (isBlank) return items
        val phraseMatches = ArrayList<T>()
        val wordMatches = ArrayList<T>()
        for (item in items) {
            val text = label(item)
            when {
                matchesAsTyped(text) -> phraseMatches.add(item)
                matches(text) -> wordMatches.add(item)
            }
        }
        return phraseMatches + wordMatches
    }
}

/**
 * Gathers at most [limit] rows matching [search] while a list is walked, rows that hold the query as typed first,
 * so rows that only hold the words in another order never push one of them out of the cap. [add] reports when the
 * cap holds only as-typed rows, after which nothing later can change the result.
 */
internal class PaletteCappedMatches<T>(private val search: PaletteQuery, private val limit: Int) {
    private val asTyped = ArrayList<T>()
    private val anyOrder = ArrayList<T>()

    /** Adds [item] when [label] matches; true once [limit] as-typed rows are held. */
    fun add(item: T, label: String): Boolean {
        when {
            search.matchesAsTyped(label) -> asTyped.add(item)
            anyOrder.size < limit && search.matches(label) -> anyOrder.add(item)
        }
        return asTyped.size >= limit
    }

    fun toList(): List<T> = asTyped.take(limit) + anyOrder.take((limit - asTyped.size).coerceAtLeast(0))
}
