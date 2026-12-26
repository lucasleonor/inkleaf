package com.inkleaf.app.ui.library

import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.Series

/**
 * Pure filter function for browsing. A series is kept when **all** active
 * axes match:
 * - **Title** contains the (empty or set) search text.
 * - **Content Type**: filter empty OR the effective type (via [typeOf]) belongs to [types].
 *   The effective type is passed in — exactly the value that appears as the type tag
 *   (library default ⟶ otherwise manual assignment; see [LibraryViewModel]), DRY.
 * - **Downloaded**: if [downloadedOnly] is active, only series with at least one
 *   locally stored chapter ([isDownloaded]) remain.
 *
 * Series with no discernible type are excluded when a type filter is active.
 */
fun filterSeries(
    series: List<Series>,
    query: String,
    types: Set<ContentType>,
    downloadedOnly: Boolean = false,
    typeOf: (Series) -> ContentType? = { it.contentTypeOverride },
    isDownloaded: (Series) -> Boolean = { false },
): List<Series> = series.filter { item ->
    (query.isBlank() || fuzzyMatchesTitle(item.title, query)) &&
        (types.isEmpty() || typeOf(item) in types) &&
        (!downloadedOnly || isDownloaded(item))
}

/**
 * Typo-tolerant title search (pure, client-side over already loaded series). A series
 * matches when **each** search token hits the title — either as substring (fast, exact path)
 * or fuzzy against a title word within a length-dependent Levenshtein tolerance (short tokens
 * tolerate nothing so that "ber" doesn't hit half the library). Thus "berserc"/"narto" still
 * finds "Berserk"/"Naruto", while exact input remains unchanged.
 */
fun fuzzyMatchesTitle(title: String, query: String): Boolean {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return true
    val t = title.lowercase()
    if (t.contains(q)) return true // exact (sub)string — unchanged behaviour, fastest path
    val titleWords = t.split(*WORD_SEPARATORS).filter { it.isNotEmpty() }
    return q.split(*WORD_SEPARATORS).filter { it.isNotEmpty() }.all { token ->
        t.contains(token) || titleWords.any { word -> fuzzyHit(word, token) }
    }
}

private val WORD_SEPARATORS = charArrayOf(' ', '-', '_', '.', ':', ',', '/', '\'', '!', '?')

/** A token fuzzily hits a title word within a length-scaled Levenshtein tolerance. */
private fun fuzzyHit(word: String, token: String): Boolean {
    val tolerance = when {
        token.length <= 3 -> 0
        token.length <= 6 -> 1
        else -> 2
    }
    if (tolerance == 0) return false
    return levenshteinWithin(word, token, tolerance)
}

/** Levenshtein distance with an early-out: returns true iff `distance(a, b) <= max`. */
private fun levenshteinWithin(a: String, b: String, max: Int): Boolean {
    if (kotlin.math.abs(a.length - b.length) > max) return false
    var prev = IntArray(b.length + 1) { it }
    var curr = IntArray(b.length + 1)
    for (i in 1..a.length) {
        curr[0] = i
        var rowMin = curr[0]
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            curr[j] = minOf(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost)
            if (curr[j] < rowMin) rowMin = curr[j]
        }
        if (rowMin > max) return false // whole row already exceeds tolerance
        val tmp = prev; prev = curr; curr = tmp
    }
    return prev[b.length] <= max
}
