package com.inkleaf.app.ui.library

import com.inkleaf.domain.model.LibraryEntry
import com.inkleaf.domain.model.LibrarySortOrder
import kotlin.test.Test
import kotlin.test.assertEquals

class SortCuratedLibraryItemsTest {

    private fun item(id: String, title: String, addedAt: Long, lastReadAt: Long? = null) =
        CuratedLibraryItem(
            entry = LibraryEntry(sourceId = 1L, seriesRemoteId = id, title = title, addedAt = addedAt),
            lastReadAt = lastReadAt,
            series = null,
        )

    private val items = listOf(
        item("a", "Beta", addedAt = 100L, lastReadAt = 5_000L),
        item("b", "alpha", addedAt = 300L),
        item("c", "Gamma", addedAt = 200L, lastReadAt = 9_000L),
    )

    @Test
    fun `LAST_READ sorts most recently read first, never-read last by addedAt`() {
        val sorted = sortCuratedLibraryItems(items, LibrarySortOrder.LAST_READ)
        assertEquals(listOf("c", "a", "b"), sorted.map { it.seriesRemoteId })
    }

    @Test
    fun `TITLE sorts case-insensitively with addedAt as tiebreak`() {
        val sorted = sortCuratedLibraryItems(items, LibrarySortOrder.TITLE)
        assertEquals(listOf("b", "a", "c"), sorted.map { it.seriesRemoteId })
    }

    @Test
    fun `AUTHOR degrades to title order until Series carries an author`() {
        val sorted = sortCuratedLibraryItems(items, LibrarySortOrder.AUTHOR)
        assertEquals(listOf("b", "a", "c"), sorted.map { it.seriesRemoteId })
    }

    @Test
    fun `RECENTLY_ADDED sorts by addedAt descending`() {
        val sorted = sortCuratedLibraryItems(items, LibrarySortOrder.RECENTLY_ADDED)
        assertEquals(listOf("b", "c", "a"), sorted.map { it.seriesRemoteId })
    }

    @Test
    fun `empty list stays empty for every order`() {
        LibrarySortOrder.entries.forEach { order ->
            assertEquals(emptyList(), sortCuratedLibraryItems(emptyList(), order))
        }
    }
}
