package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.ReadingDirection
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.ReaderKind
import kotlin.test.Test
import kotlin.test.assertEquals

class ResolveViewerTypeTest {

    private val resolve = ResolveViewerType()

    private fun series(
        override: ContentType? = null,
        direction: ReadingDirection? = null,
    ) = Series(
        id = 0, sourceId = 0, remoteId = "S", title = "t",
        contentTypeOverride = override, readingDirection = direction,
    )

    private fun book(format: BookFormat) =
        Book(id = 0, sourceId = 0, seriesId = 0, remoteId = "B", title = "t", format = format, pageCount = 1)

    @Test
    fun `step 1 - series override beats everything`() {
        val result = resolve(series(override = ContentType.WEBTOON), book(BookFormat.CBZ), fallback = ContentType.MANGA)
        assertEquals(ReaderKind.WEBTOON, result)
    }

    @Test
    fun `step 2 - EPUB format yields NOVEL`() {
        val result = resolve(series(direction = ReadingDirection.WEBTOON), book(BookFormat.EPUB), fallback = null)
        assertEquals(ReaderKind.NOVEL, result)
    }

    @Test
    fun `step 3 - vertical reading direction yields WEBTOON despite archive format`() {
        val result = resolve(series(direction = ReadingDirection.VERTICAL), book(BookFormat.CBZ), fallback = null)
        assertEquals(ReaderKind.WEBTOON, result)
    }

    @Test
    fun `step 4 - library default WEBTOON yields WEBTOON despite CBZ`() {
        // The decisive case: webtoons come as CBZ; the library tag
        // must beat the format default (PAGED).
        val result = resolve(series(), book(BookFormat.CBZ), fallback = ContentType.WEBTOON)
        assertEquals(ReaderKind.WEBTOON, result)
    }

    @Test
    fun `step 4 - library default COMIC yields COMIC for CBZ`() {
        val result = resolve(series(), book(BookFormat.CBZ), fallback = ContentType.COMIC)
        assertEquals(ReaderKind.COMIC, result)
    }

    @Test
    fun `step 6 - archive format without library default yields PAGED`() {
        val result = resolve(series(direction = ReadingDirection.LTR), book(BookFormat.CBR), fallback = null)
        assertEquals(ReaderKind.PAGED, result)
    }

    @Test
    fun `step 7 - no signal yields PAGED as the default`() {
        val result = resolve(series(), book(BookFormat.CBZ), fallback = null)
        assertEquals(ReaderKind.PAGED, result)
    }

    @Test
    fun `COMIC override yields COMIC`() {
        val result = resolve(series(override = ContentType.COMIC), book(BookFormat.CBZ), fallback = null)
        assertEquals(ReaderKind.COMIC, result)
    }

    @Test
    fun `step 5 - auto suggestion applies without override direction or library`() {
        val result = resolve(series(), book(BookFormat.CBZ), fallback = null, auto = ContentType.MANGA)
        assertEquals(ReaderKind.PAGED, result) // MANGA -> PAGED
    }

    @Test
    fun `step 5 - auto suggestion WEBTOON yields WEBTOON for CBZ`() {
        val result = resolve(series(), book(BookFormat.CBZ), fallback = null, auto = ContentType.WEBTOON)
        assertEquals(ReaderKind.WEBTOON, result)
    }

    @Test
    fun `library default beats auto suggestion`() {
        val result = resolve(series(), book(BookFormat.CBZ), fallback = ContentType.COMIC, auto = ContentType.MANGA)
        assertEquals(ReaderKind.COMIC, result)
    }

    @Test
    fun `manual override beats auto suggestion`() {
        val result = resolve(series(override = ContentType.COMIC), book(BookFormat.CBZ), fallback = null, auto = ContentType.WEBTOON)
        assertEquals(ReaderKind.COMIC, result)
    }

    @Test
    fun `server reading direction beats auto suggestion`() {
        val result = resolve(series(direction = ReadingDirection.WEBTOON), book(BookFormat.CBZ), fallback = null, auto = ContentType.MANGA)
        assertEquals(ReaderKind.WEBTOON, result)
    }

    @Test
    fun `map - content type NOVEL yields NOVEL`() {
        assertEquals(ReaderKind.NOVEL, resolve.forContentType(ContentType.NOVEL))
    }

}
