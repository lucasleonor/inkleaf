package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.LibraryEntry
import com.inkleaf.domain.model.LibrarySortOrder

/**
 * Pure sort for the curated library tab (unit-testable, no Android/Flow).
 *
 * [lastReadAt] maps `seriesRemoteId` → epoch millis of the series' most recent read
 * progress (series never read are absent → sorted last in [LibrarySortOrder.LAST_READ]).
 * [authors] maps `seriesRemoteId` → author; absent/blank = unknown and sorts last in
 * [LibrarySortOrder.AUTHOR].
 */
fun sortLibraryEntries(
    entries: List<LibraryEntry>,
    lastReadAt: Map<String, Long> = emptyMap(),
    authors: Map<String, String> = emptyMap(),
    order: LibrarySortOrder,
): List<LibraryEntry> = when (order) {
    LibrarySortOrder.LAST_READ -> entries.sortedWith(
        compareByDescending<LibraryEntry> { lastReadAt[it.seriesRemoteId] }
            .thenByDescending { it.addedAt },
    )
    LibrarySortOrder.TITLE -> entries.sortedWith(
        compareBy(String.CASE_INSENSITIVE_ORDER, LibraryEntry::title)
            .thenByDescending { it.addedAt },
    )
    LibrarySortOrder.AUTHOR -> entries.sortedWith(
        compareBy<LibraryEntry> { authors[it.seriesRemoteId].isNullOrBlank() }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { authors[it.seriesRemoteId] ?: "" }
            .thenBy(String.CASE_INSENSITIVE_ORDER, LibraryEntry::title)
            .thenByDescending { it.addedAt },
    )
    LibrarySortOrder.RECENTLY_ADDED -> entries.sortedByDescending { it.addedAt }
}
