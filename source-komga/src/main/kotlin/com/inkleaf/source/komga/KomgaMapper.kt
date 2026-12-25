package com.inkleaf.source.komga

import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.DownloadState
import com.inkleaf.domain.model.ReadProgress
import com.inkleaf.domain.model.ReadingDirection
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.source.PageRef
import com.inkleaf.domain.model.RemoteCollection
import com.inkleaf.source.komga.dto.BookDto
import com.inkleaf.source.komga.dto.CollectionDto
import com.inkleaf.source.komga.dto.PageDto
import com.inkleaf.source.komga.dto.ReadListDto
import com.inkleaf.source.komga.dto.SeriesDto
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

/** Local DB ID, only assigned when persisting. */
private const val UNASSIGNED_ID = 0L

/**
 * Translates Komga DTOs into domain models. Pure functions — no I/O.
 * [baseUrl] ends with `.../api/v1/` and is used to build absolute cover/page URLs.
 */
class KomgaMapper(private val sourceId: Long, private val baseUrl: String) {

    fun toSeries(dto: SeriesDto): Series = Series(
        id = UNASSIGNED_ID,
        sourceId = sourceId,
        remoteId = dto.id,
        title = dto.metadata.title.ifBlank { dto.name },
        coverUrl = "${baseUrl}series/${dto.id}/thumbnail",
        summary = dto.metadata.summary.ifBlank { null },
        status = dto.metadata.status.ifBlank { null },
        genres = dto.metadata.genres,
        readingDirection = toReadingDirection(dto.metadata.readingDirection),
        libraryId = dto.libraryId.ifBlank { null },
    )

    private fun toReadingDirection(raw: String): ReadingDirection? = when (raw) {
        "LEFT_TO_RIGHT" -> ReadingDirection.LTR
        "RIGHT_TO_LEFT" -> ReadingDirection.RTL
        "VERTICAL" -> ReadingDirection.VERTICAL
        "WEBTOON" -> ReadingDirection.WEBTOON
        else -> null
    }

    fun toBook(dto: BookDto): Book = Book(
        id = UNASSIGNED_ID,
        sourceId = sourceId,
        seriesId = UNASSIGNED_ID,
        remoteId = dto.id,
        title = dto.metadata.title.ifBlank { dto.name },
        format = mediaTypeToFormat(dto.media.mediaType),
        pageCount = dto.media.pagesCount,
        downloadState = DownloadState.REMOTE,
        seriesTitle = dto.seriesTitle,
        sizeBytes = dto.sizeBytes,
        fileUrl = dto.url.ifBlank { null },
        createdDate = dto.created,
        modifiedDate = dto.lastModified,
        summary = dto.metadata.summary.ifBlank { null },
        number = dto.metadata.number.ifBlank { null },
        lastReadPage = dto.readProgress?.page,
        readCompleted = dto.readProgress?.completed ?: false,
    )

    fun toPageRefs(bookRemoteId: String, pages: List<PageDto>): List<PageRef> =
        pages.map { p ->
            PageRef(
                index = p.number - 1,
                bookRemoteId = bookRemoteId,
                pageNumber = p.number,
                url = "${baseUrl}books/$bookRemoteId/pages/${p.number}",
            )
        }

    /**
     * Builds page refs solely from the known page count — without a network call.
     * Komga numbers pages contiguously 1..[pageCount] under
     * `books/{id}/pages/{n}`, so [pageCount] (from `books(seriesId)`) is enough
     * to build the entire webtoon strip; Coil loads the images lazily.
     */
    fun toPageRefs(bookRemoteId: String, pageCount: Int): List<PageRef> =
        (1..pageCount).map { n ->
            PageRef(
                index = n - 1,
                bookRemoteId = bookRemoteId,
                pageNumber = n,
                url = "${baseUrl}books/$bookRemoteId/pages/$n",
            )
        }

    fun toReadProgress(dto: BookDto, localBookId: Long, updatedAt: Long): ReadProgress? {
        val rp = dto.readProgress ?: return null
        return ReadProgress(
            bookId = localBookId,
            page = rp.page,
            totalPages = dto.media.pagesCount,
            completed = rp.completed,
            updatedAt = updatedAt,
        )
    }

    fun toRemoteCollection(dto: CollectionDto) =
        RemoteCollection(dto.id, dto.name, dto.seriesIds, parseIsoUtcMillis(dto.lastModifiedDate))

    fun toRemoteCollection(dto: ReadListDto) =
        RemoteCollection(dto.id, dto.name, dto.bookIds, parseIsoUtcMillis(dto.lastModifiedDate))

    /**
     * Komga timestamp → UTC epoch millis. Komga returns `lastModifiedDate` sometimes with offset/`Z`,
     * sometimes WITHOUT a zone (then UTC is meant, NOT the local zone) — hence the UTC fallback.
     */
    internal fun parseIsoUtcMillis(s: String): Long {
        if (s.isBlank()) return 0L   // no timestamp → 0 = "ancient", LWW overwrites safely
        return runCatching { Instant.parse(s).toEpochMilli() }                          // Z suffix (UTC instant)
            .recoverCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }     // with offset ±HH:mm
            .recoverCatching { LocalDateTime.parse(s).toInstant(ZoneOffset.UTC).toEpochMilli() } // without zone → as UTC
            .getOrDefault(0L)
    }
}
