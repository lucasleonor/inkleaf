package com.inkleaf.domain.model

/**
 * A series the user explicitly added to their curated library ("add to library").
 * Stored locally per source via [sourceId] + [seriesRemoteId]; [title] is cached
 * so the entry survives source disconnects (StubSource pattern).
 *
 * [addedAt] is epoch millis and powers the "recently added" sort order.
 */
data class LibraryEntry(
    val sourceId: Long,
    val seriesRemoteId: String,
    val title: String,
    val addedAt: Long,
)
