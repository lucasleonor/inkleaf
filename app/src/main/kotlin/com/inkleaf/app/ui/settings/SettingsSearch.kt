package com.inkleaf.app.ui.settings

/**
 * All occurrences of [query] in [text], case-insensitive, as inclusive IntRanges.
 * Empty/blank [query] or no hit → empty list. Pure function (testable).
 */
fun matchRanges(text: String, query: String): List<IntRange> {
    val needle = query.trim()
    if (needle.isEmpty() || needle.length > text.length) return emptyList()
    val haystack = text.lowercase()
    val lowered = needle.lowercase()
    val ranges = mutableListOf<IntRange>()
    var from = haystack.indexOf(lowered)
    while (from >= 0) {
        ranges += from..(from + lowered.length - 1)
        from = haystack.indexOf(lowered, from + lowered.length)
    }
    return ranges
}

/** Section matches, if some Term the (trimmed) [query] contains. Blank → false. */
fun sectionMatches(searchTerms: List<String>, query: String): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return false
    return searchTerms.any { it.contains(needle, ignoreCase = true) }
}
