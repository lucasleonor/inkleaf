package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.LibraryEntry
import com.inkleaf.domain.model.LibrarySortOrder
import kotlin.test.Test
import kotlin.test.assertEquals

class SortLibraryEntriesTest {

    private fun entry(id: String, title: String, addedAt: Long) =
        LibraryEntry(sourceId = 1L, seriesRemoteId = id, title = title, addedAt = addedAt)

    private val entries = listOf(
        entry("a", "Beta", addedAt = 100L),
        entry("b", "alpha", addedAt = 300L),
        entry("c", "Gamma", addedAt = 200L),
    )

    @Test
    fun `LAST_READ sorts most recently read first, never-read last by addedAt`() {
        val lastReadAt = mapOf("a" to 5_000L, "c" to 9_000L)
        val sorted = sortLibraryEntries(entries, lastReadAt = lastReadAt, order = LibrarySortOrder.LAST_READ)
        assertEquals(listOf("c", "a", "b"), sorted.map { it.seriesRemoteId })
    }

    @Test
    fun `TITLE sorts case-insensitively with addedAt as tiebreak`() {
        val sorted = sortLibraryEntries(entries, order = LibrarySortOrder.TITLE)
        assertEquals(listOf("b", "a", "c"), sorted.map { it.seriesRemoteId })
    }

    @Test
    fun `AUTHOR sorts by author, unknown authors last`() {
        val authors = mapOf("a" to "Zorro", "b" to "Adams")
        val sorted = sortLibraryEntries(entries, authors = authors, order = LibrarySortOrder.AUTHOR)
        assertEquals(listOf("b", "a", "c"), sorted.map { it.seriesRemoteId })
    }

    @Test
    fun `RECENTLY_ADDED sorts by addedAt descending`() {
        val sorted = sortLibraryEntries(entries, order = LibrarySortOrder.RECENTLY_ADDED)
        assertEquals(listOf("b", "c", "a"), sorted.map { it.seriesRemoteId })
    }

    @Test
    fun `empty list stays empty for every order`() {
        LibrarySortOrder.entries.forEach { order ->
            assertEquals(emptyList(), sortLibraryEntries(emptyList(), order = order))
        }
    }
}
