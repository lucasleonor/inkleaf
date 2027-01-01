package com.inkleaf.app.ui.library

import com.inkleaf.domain.model.LibrarySortOrder

/**
 * Pure sort for the curated library tab (unit-testable, no Android/Flow).
 * Operates on the resolved [CuratedLibraryItem]s, not on the raw DB entries: the item
 * carries the fresh title and lastReadAt resolved from the source at load time.
 *
 * AUTHOR degrades to TITLE order: domain [com.inkleaf.domain.model.Series] has no author
 * field yet — once sources fill one (source-extensibility recipe), sort by it here.
 */
fun sortCuratedLibraryItems(
    items: List<CuratedLibraryItem>,
    order: LibrarySortOrder,
): List<CuratedLibraryItem> = when (order) {
    LibrarySortOrder.LAST_READ -> items.sortedWith(
        compareByDescending<CuratedLibraryItem> { it.lastReadAt }
            .thenByDescending { it.addedAt },
    )
    LibrarySortOrder.TITLE -> items.sortedWith(
        compareBy(String.CASE_INSENSITIVE_ORDER, CuratedLibraryItem::title)
            .thenByDescending { it.addedAt },
    )
    LibrarySortOrder.AUTHOR -> sortCuratedLibraryItems(items, LibrarySortOrder.TITLE)
    LibrarySortOrder.RECENTLY_ADDED -> items.sortedByDescending { it.addedAt }
}
