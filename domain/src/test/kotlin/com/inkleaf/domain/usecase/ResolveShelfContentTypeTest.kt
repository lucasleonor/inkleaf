package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.Shelf
import com.inkleaf.domain.model.ShelfSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ResolveShelfContentTypeTest {

    private val resolve = ResolveShelfContentType()

    private fun series(sourceId: Long = 1, libraryId: String? = "L1") =
        Series(id = 0, sourceId = sourceId, remoteId = "S", title = "t", libraryId = libraryId)

    private fun shelf(type: ContentType?, sources: List<ShelfSource>) =
        Shelf(id = 1, name = "Shelf", sources = sources, defaultContentType = type)

    @Test
    fun `series in shelf with matching library inherits its type`() {
        val shelves = listOf(shelf(ContentType.COMIC, listOf(ShelfSource(sourceId = 1, containerIds = listOf("L1", "L2")))))
        assertEquals(ContentType.COMIC, resolve(series(), shelves))
    }

    @Test
    fun `empty containerIds = whole source matches every library of the source`() {
        val shelves = listOf(shelf(ContentType.WEBTOON, listOf(ShelfSource(sourceId = 1, containerIds = emptyList()))))
        assertEquals(ContentType.WEBTOON, resolve(series(libraryId = "egal"), shelves))
    }

    @Test
    fun `different source does not match`() {
        val shelves = listOf(shelf(ContentType.COMIC, listOf(ShelfSource(sourceId = 99, containerIds = emptyList()))))
        assertNull(resolve(series(sourceId = 1), shelves))
    }

    @Test
    fun `library not in containerIds does not match`() {
        val shelves = listOf(shelf(ContentType.COMIC, listOf(ShelfSource(sourceId = 1, containerIds = listOf("L9")))))
        assertNull(resolve(series(libraryId = "L1"), shelves))
    }

    @Test
    fun `shelf without defaultContentType is skipped, next matching one wins`() {
        val shelves = listOf(
            shelf(null, listOf(ShelfSource(sourceId = 1, containerIds = emptyList()))),
            Shelf(id = 2, name = "Manga", sources = listOf(ShelfSource(1, listOf("L1"))), defaultContentType = ContentType.MANGA),
        )
        assertEquals(ContentType.MANGA, resolve(series(libraryId = "L1"), shelves))
    }

    @Test
    fun `no shelves yields null`() {
        assertNull(resolve(series(), emptyList()))
    }

    @Test
    fun `unknown libraryId only matches shelves with empty containerIds`() {
        val shelves = listOf(shelf(ContentType.NOVEL, listOf(ShelfSource(sourceId = 1, containerIds = listOf("L1")))))
        assertNull(resolve(series(libraryId = null), shelves))
    }
}
