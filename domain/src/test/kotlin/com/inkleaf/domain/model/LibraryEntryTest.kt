package com.inkleaf.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class LibraryEntryTest {

    @Test
    fun `entry holds source id, remote id, cached title and added-at timestamp`() {
        val entry = LibraryEntry(sourceId = 42L, seriesRemoteId = "abc", title = "My Series", addedAt = 1000L)
        assertEquals(42L, entry.sourceId)
        assertEquals("abc", entry.seriesRemoteId)
        assertEquals("My Series", entry.title)
        assertEquals(1000L, entry.addedAt)
    }

    @Test
    fun `entries with same key but different added-at are not equal`() {
        val a = LibraryEntry(1L, "x", "Title", 100L)
        val b = LibraryEntry(1L, "x", "Title", 200L)
        assertNotEquals(a, b)
    }

    @Test
    fun `entries with same key and same added-at are equal`() {
        val a = LibraryEntry(1L, "x", "Title", 100L)
        val b = LibraryEntry(1L, "x", "Title", 100L)
        assertEquals(a, b)
    }
}

class LibrarySortOrderTest {

    @Test
    fun `all four sort orders are available`() {
        assertEquals(
            setOf(
                LibrarySortOrder.LAST_READ,
                LibrarySortOrder.TITLE,
                LibrarySortOrder.AUTHOR,
                LibrarySortOrder.RECENTLY_ADDED,
            ),
            LibrarySortOrder.entries.toSet(),
        )
    }

    @Test
    fun `valueOf round-trips enum names`() {
        for (order in LibrarySortOrder.entries) {
            assertEquals(order, LibrarySortOrder.valueOf(order.name))
        }
    }
}
