package com.inkleaf.source.komga

import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.model.DownloadState
import com.inkleaf.domain.model.ReadingDirection
import com.inkleaf.source.komga.dto.BookDto
import com.inkleaf.source.komga.dto.BookMediaDto
import com.inkleaf.source.komga.dto.BookMetadataDto
import com.inkleaf.source.komga.dto.PageDto
import com.inkleaf.source.komga.dto.ReadProgressDto
import com.inkleaf.source.komga.dto.SeriesDto
import com.inkleaf.source.komga.dto.SeriesMetadataDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KomgaMapperTest {

    private val mapper = KomgaMapper(sourceId = 77, baseUrl = "https://nas.local/api/v1/")

    @Test
    fun `Series takes remoteId, title and builds the cover URL`() {
        val dto = SeriesDto(id = "S1", name = "Berserk", metadata = SeriesMetadataDto(title = "Berserk Deluxe"))
        val series = mapper.toSeries(dto)
        assertEquals(77, series.sourceId)
        assertEquals("S1", series.remoteId)
        assertEquals("Berserk Deluxe", series.title) // metadata.title takes precedence
        assertEquals("https://nas.local/api/v1/series/S1/thumbnail", series.coverUrl)
    }

    @Test
    fun `Series falls back to name when the metadata title is empty`() {
        val dto = SeriesDto(id = "S2", name = "Solo Leveling")
        assertEquals("Solo Leveling", mapper.toSeries(dto).title)
    }

    @Test
    fun `Series takes libraryId for the shelf assignment`() {
        val dto = SeriesDto(id = "S3", name = "Spider-Man", libraryId = "LIB42")
        assertEquals("LIB42", mapper.toSeries(dto).libraryId)
    }

    @Test
    fun `Series libraryId is null when empty`() {
        val dto = SeriesDto(id = "S4", name = "X")
        assertEquals(null, mapper.toSeries(dto).libraryId)
    }

    @Test
    fun `Book maps format, page count and remoteIds`() {
        val dto = BookDto(
            id = "B1", seriesId = "S1", name = "Vol. 1",
            media = BookMediaDto(mediaType = "application/zip", pagesCount = 220),
        )
        val book = mapper.toBook(dto)
        assertEquals("B1", book.remoteId)
        assertEquals(77, book.sourceId)
        assertEquals(BookFormat.CBZ, book.format)
        assertEquals(220, book.pageCount)
        assertEquals(DownloadState.REMOTE, book.downloadState)
    }

    @Test
    fun `Series takes summary, status and genres from the metadata`() {
        val dto = SeriesDto(
            id = "S1", name = "Berserk",
            metadata = SeriesMetadataDto(
                title = "Berserk",
                status = "ONGOING",
                summary = "Guts travels through a dark world.",
                genres = listOf("Dark Fantasy", "Seinen"),
            ),
        )
        val series = mapper.toSeries(dto)
        assertEquals("Guts travels through a dark world.", series.summary)
        assertEquals("ONGOING", series.status)
        assertEquals(listOf("Dark Fantasy", "Seinen"), series.genres)
    }

    @Test
    fun `Series summary and status are null when empty`() {
        val dto = SeriesDto(id = "S2", name = "Empty")
        val series = mapper.toSeries(dto)
        assertNull(series.summary)
        assertNull(series.status)
        assertEquals(emptyList(), series.genres)
    }

    @Test
    fun `Book takes summary and chapter number`() {
        val dto = BookDto(
            id = "B1", seriesId = "S1", name = "Vol. 1",
            media = BookMediaDto(mediaType = "application/zip", pagesCount = 10),
            metadata = BookMetadataDto(summary = "First volume.", number = "1"),
        )
        val book = mapper.toBook(dto)
        assertEquals("First volume.", book.summary)
        assertEquals("1", book.number)
    }

    @Test
    fun `Book summary and number are null when empty`() {
        val dto = BookDto(
            id = "B2", seriesId = "S1", name = "Vol. 2",
            media = BookMediaDto(mediaType = "application/zip", pagesCount = 10),
        )
        val book = mapper.toBook(dto)
        assertNull(book.summary)
        assertNull(book.number)
    }

    @Test
    fun `Book takes read progress from the server`() {
        val inProgress = mapper.toBook(
            BookDto(
                id = "B1", seriesId = "S1", name = "v01",
                media = BookMediaDto(mediaType = "application/zip", pagesCount = 187),
                readProgress = ReadProgressDto(page = 45, completed = false),
            ),
        )
        val finished = mapper.toBook(
            BookDto(
                id = "B2", seriesId = "S1", name = "v02",
                media = BookMediaDto(mediaType = "application/zip", pagesCount = 187),
                readProgress = ReadProgressDto(page = 187, completed = true),
            ),
        )
        assertEquals(45, inProgress.lastReadPage)
        assertEquals(false, inProgress.readCompleted)
        assertEquals(187, finished.lastReadPage)
        assertEquals(true, finished.readCompleted)
    }

    @Test
    fun `Book without read progress is unread`() {
        val dto = BookDto(
            id = "B3", seriesId = "S1", name = "v03",
            media = BookMediaDto(mediaType = "application/zip", pagesCount = 10),
        )
        val book = mapper.toBook(dto)
        assertNull(book.lastReadPage)
        assertEquals(false, book.readCompleted)
    }

    @Test
    fun `PageRefs point to the page endpoint (1-based)`() {
        val pages = listOf(PageDto(number = 1), PageDto(number = 2))
        val refs = mapper.toPageRefs(bookRemoteId = "B1", pages = pages)
        assertEquals(2, refs.size)
        assertEquals(0, refs[0].index) // 0-based internal index
        assertEquals("https://nas.local/api/v1/books/B1/pages/1", refs[0].url)
        assertEquals("https://nas.local/api/v1/books/B1/pages/2", refs[1].url)
    }

    @Test
    fun `PageRefs from page count build the same endpoint without PageDtos`() {
        val refs = mapper.toPageRefs(bookRemoteId = "B7", pageCount = 3)
        assertEquals(3, refs.size)
        assertEquals(0, refs[0].index)
        assertEquals(1, refs[0].pageNumber)
        assertEquals("https://nas.local/api/v1/books/B7/pages/1", refs[0].url)
        assertEquals("https://nas.local/api/v1/books/B7/pages/3", refs[2].url)
    }

    @Test
    fun `PageRefs from page count 0 yield an empty list`() {
        assertEquals(emptyList(), mapper.toPageRefs(bookRemoteId = "B0", pageCount = 0))
    }

    @Test
    fun `ReadProgress is taken over when present`() {
        val dto = BookDto(
            id = "B1", seriesId = "S1", name = "x",
            media = BookMediaDto(mediaType = "application/zip", pagesCount = 100),
            readProgress = ReadProgressDto(page = 42, completed = false),
        )
        val progress = mapper.toReadProgress(dto, localBookId = 9, updatedAt = 123)!!
        assertEquals(9, progress.bookId)
        assertEquals(42, progress.page)
        assertEquals(100, progress.totalPages)
        assertEquals(false, progress.completed)
        assertEquals(123, progress.updatedAt)
    }

    @Test
    fun `ReadProgress is null when the book was never opened`() {
        val dto = BookDto(id = "B1", seriesId = "S1", name = "x",
            media = BookMediaDto(mediaType = "application/pdf", pagesCount = 10))
        assertNull(mapper.toReadProgress(dto, localBookId = 9, updatedAt = 1))
    }

    @Test
    fun `Series readingDirection is mapped from the Komga value`() {
        val webtoon = mapper.toSeries(
            SeriesDto(id = "S1", name = "Tower", metadata = SeriesMetadataDto(readingDirection = "WEBTOON")),
        )
        val rtl = mapper.toSeries(
            SeriesDto(id = "S2", name = "Berserk", metadata = SeriesMetadataDto(readingDirection = "RIGHT_TO_LEFT")),
        )
        assertEquals(ReadingDirection.WEBTOON, webtoon.readingDirection)
        assertEquals(ReadingDirection.RTL, rtl.readingDirection)
    }

    @Test
    fun `Series readingDirection is null when empty or unknown`() {
        val blank = mapper.toSeries(SeriesDto(id = "S3", name = "X"))
        val unknown = mapper.toSeries(
            SeriesDto(id = "S4", name = "Y", metadata = SeriesMetadataDto(readingDirection = "DIAGONAL")),
        )
        assertNull(blank.readingDirection)
        assertNull(unknown.readingDirection)
    }
}
