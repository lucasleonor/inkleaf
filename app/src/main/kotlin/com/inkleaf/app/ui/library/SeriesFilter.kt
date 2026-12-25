package com.inkleaf.app.ui.library

import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.Series

/**
 * Pure Filter for Browse. A Series remains receive, if **all** active
 * Axes apply:
 * - **Title** contains the (empty or set) Search.
 * - **Work-Type**: Filter empty OR the effective Type (via [typeOf]) belongs to [types].
 *   The effective Type becomes submitted  -  exact the Value, the also as Type-Tag appears
 *   (Library-Default ⟶ otherwise manual Assignment; see [LibraryViewModel]), DRY.
 * - **Downloaded**: is [downloadedOnly] active, stay only Works with at a
 *   local saved Chapter ([isDownloaded]).
 *
 * Series without recognizable Type fall at active Type-Filter out.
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
 * Typo-tolerant Title (rein, client-sided over the already loaded Series). A Series
 * fits, if **each** Such-Token the Title meets  -  either as Substring (faster, exact Path)
 * or fuzzy against a Title within a lengths-dependent Levenshtein-Tolerance (short Tokens
 * tolerate nothing, so "ber" not half the Library meets). So finds "berserk"/"narto" still
 * "Berserk"/"Naruto", while exact Tap unchanged access.
 */
fun fuzzyMatchesTitle(title: String, query: String): Boolean {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return true
    val t = title.lowercase()
    if (t.contains(q)) return true // exact (sub)string  -  unchanged behaviour, fastest path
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
