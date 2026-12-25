package com.inkleaf.domain.source

import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.ReadProgress
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.SourceKind

/** Seam A: every backend source (Komga, local, online plugin) implements this. */
interface MediaSource {
    val id: Long
    val name: String
    val kind: SourceKind
}

/** One page of results with a cursor flag. */
data class PagedResult<T>(val items: List<T>, val hasNextPage: Boolean)

/** Filter for [BrowsableSource.browse]. [containerIds] empty = no container filter. */
data class SourceFilter(
    val seriesId: String? = null,
    val containerIds: List<String> = emptyList(),
)

/**
 * Reference to a single page (image) of a book. [index] is 0-based
 * (internal position), [pageNumber] 1-based (as addressed by the source).
 */
data class PageRef(
    val index: Int,
    val bookRemoteId: String,
    val pageNumber: Int,
    val url: String,
)

/** Source that can be browsed and read. */
interface BrowsableSource : MediaSource {
    suspend fun browse(page: Int, filter: SourceFilter): PagedResult<Series>
    suspend fun search(query: String, page: Int): PagedResult<Series>
    suspend fun books(seriesRemoteId: String): List<Book>

    /**
     * Rich metadata for a single series (description, status, genres).
     * Sources that cannot provide their own series detail return `null`;
     * the UI then falls back to the minimum derived from [books].
     */
    suspend fun seriesDetail(seriesRemoteId: String): Series?

    suspend fun pages(bookRemoteId: String): List<PageRef>
    /** Returns the raw bytes of a page (stream) or of the book (download). */
    suspend fun openPage(ref: PageRef): ByteArray

    /**
     * Loads the complete book file (e.g. EPUB/CBZ) as raw bytes. For readers that need the
     * whole document (reflow, MuPDF) instead of page-by-page streaming via [openPage].
     * [onProgress] reports `(read bytes, total bytes)` continuously (total `-1`/`0` when
     * unknown); sources without streaming progress report best-effort at the end. Default = ignore.
     */
    suspend fun downloadFile(
        bookRemoteId: String,
        onProgress: (read: Long, total: Long) -> Unit = { _, _ -> },
    ): ByteArray

    /**
     * Streams the complete book file into [out] without holding it entirely in RAM — the
     * memory-friendly path for **downloads** (the bytes go straight to disk). Important on
     * e-ink devices with a small heap: [downloadFile] buffers the whole file (and briefly copies
     * it twice during `toByteArray()`), which leads to `OutOfMemoryError` with multiple/large
     * downloads. Default = buffered via [downloadFile] (backward compatible); sources with real
     * streaming override it. [out] is **not** closed — the caller owns the stream.
     */
    suspend fun downloadTo(
        bookRemoteId: String,
        out: java.io.OutputStream,
        onProgress: (read: Long, total: Long) -> Unit = { _, _ -> },
    ) {
        out.write(downloadFile(bookRemoteId, onProgress))
    }

    /**
     * Resolves which series a book belongs to (for the chapter list of the webtoon strip).
     * Returns the source-internal series `remoteId`.
     */
    suspend fun seriesIdOf(bookRemoteId: String): String

    /**
     * Raw bytes of the cover image — of a series ([isSeriesCover] = true) or of a
     * book/chapter. This way the UI loads covers via the seam (Coil fetcher) instead of via a
     * source-specific URL + auth header. Sources without covers throw/return empty.
     */
    suspend fun coverBytes(remoteId: String, isSeriesCover: Boolean): ByteArray
}

/** Source that can sync reading progress server-side (e.g. Komga). */
interface SyncingSource : MediaSource {
    suspend fun pushProgress(bookRemoteId: String, progress: ReadProgress)
    suspend fun pullProgress(bookRemoteId: String): ReadProgress?

    /**
     * Marks a book as read server-side ([read] = true → last page/complete)
     * or removes the mark ([read] = false → delete progress). [pageCount] is
     * the page count reported as the read position when setting.
     */
    suspend fun setRead(bookRemoteId: String, read: Boolean, pageCount: Int)
}

/**
 * Server-side container (Komga library, OPDS feed, …) that groups series.
 * Source-agnostic (seam C): the UI maps it to app libraries.
 */
data class SourceContainer(val id: String, val name: String)

/**
 * Optional capability: source can list its top-level containers. Sources
 * without native grouping simply do not implement it — the UI then treats
 * them as "whole source, no containers".
 */
interface ContainerSource : MediaSource {
    suspend fun listContainers(): List<SourceContainer>
}
