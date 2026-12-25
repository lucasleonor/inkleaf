package com.inkleaf.app.data

import com.inkleaf.app.data.coil.SourceCover
import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.model.DownloadState
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.repository.DownloadedBook

/**
 * Builds out downloaded Books a Series-List for **Offline-Browsing**  -  grouped
 * after Series, with the at Download saved Series-Metadata (Title/Cover). Without Server
 * there it no other Source for this Display.
 */
fun List<DownloadedBook>.localSeries(sourceId: Long? = null): List<Series> =
    filter { sourceId == null || it.sourceId == sourceId }
        .groupBy { it.seriesRemoteId }
        .map { (remoteId, books) ->
            val first = books.first()
            Series(
                id = 0,
                sourceId = first.sourceId,
                remoteId = remoteId,
                title = first.seriesTitle.ifBlank { first.title },
                coverUrl = first.seriesCoverUrl,
            )
        }
        .sortedBy { it.title.lowercase() }

/** Amount the Series-Remote-IDs, the local Downloads have (for the "local"-Cover-Badge). */
fun List<DownloadedBook>.localSeriesIds(): Set<String> = mapTo(mutableSetOf()) { it.seriesRemoteId }

/**
 * The downloaded Books **a** Series as Domain-[Book]s  -  the Offline-Fallback, if
 * the Server (Seam A) a Series not load can. So shows the Series-Detail without Network the
 * local existing Volumes instead to block (analog to Offline-Browsing over [localSeries]).
 * Natural sorts (Band 10 after Band 2), as [DownloadState.LOCAL] marked.
 */
fun List<DownloadedBook>.localBooks(seriesRemoteId: String, sourceId: Long): List<Book> =
    filter { it.seriesRemoteId == seriesRemoteId && it.sourceId == sourceId }
        // After the Volume-Number sort (as online), not after the Title-String  -  the Title is often
        // the Chapter-Name without Number. Falls back to the Title, if no Number saved is
        // (Downloads from before Migration 21→22).
        .sortedBy { naturalSortKey(it.number?.ifBlank { null } ?: it.title) }
        .map { dl ->
            Book(
                id = 0,
                sourceId = dl.sourceId,
                seriesId = 0,
                remoteId = dl.bookRemoteId,
                title = dl.title,
                format = bookFormatOf(dl.format),
                pageCount = dl.totalPages,
                downloadState = DownloadState.LOCAL,
                seriesTitle = dl.seriesTitle,
                number = dl.number,
            )
        }

/**
 * Rich Series-Metadata **offline** out the downloaded Volumes (at Download
 * persisted, je Band redundant how [DownloadedBook.seriesTitle])  -  Description/Status/Genres for
 * the Detail without Server. `null`, if no Volumes the Series local are.
 */
fun List<DownloadedBook>.localSeriesDetail(seriesRemoteId: String, sourceId: Long): Series? {
    val first = firstOrNull { it.seriesRemoteId == seriesRemoteId && it.sourceId == sourceId } ?: return null
    return Series(
        id = 0,
        sourceId = sourceId,
        remoteId = seriesRemoteId,
        title = first.seriesTitle.ifBlank { first.title },
        coverUrl = first.seriesCoverUrl,
        summary = first.seriesSummary,
        status = first.seriesStatus,
        genres = first.seriesGenres,
    )
}

/**
 * The downloaded Book, the a [SourceCover] offline serves  -  Series-Cover = first Band
 * this Series, Book-Cover = exact this Book. Sources-cross (matches the [SourceCover.sourceId]),
 * so also Server-Downloads (Komga & Co.) offline a Cover out the local File get, not
 * only the LOCAL-Source.
 */
fun List<DownloadedBook>.coverBookFor(model: SourceCover): DownloadedBook? =
    if (model.isSeries) {
        // Series cover = the naturally-first downloaded volume (vol. 1), independent of DB/list order.
        filter { it.sourceId == model.sourceId && it.seriesRemoteId == model.remoteId }
            .minByOrNull { naturalSortKey(it.title) }
    } else {
        firstOrNull { it.sourceId == model.sourceId && it.bookRemoteId == model.remoteId }
    }

/**
 * A cover the offline cache should hold for a downloaded work, addressed exactly like a [SourceCover]
 * (sourceId, remoteId, isSeries). Fetched from the source's own `coverBytes` while the download is
 * still online and persisted in `SourceCoverCache`, so the library grid and the series-detail list
 * show covers **instantly** offline  -  for every format, not just the app-rendered PDF/CBR.
 */
data class CoverRequest(val sourceId: Long, val remoteId: String, val isSeries: Boolean)

/**
 * Distinct covers to prewarm for these downloads: one **series** cover per (source, series)  -  what the
 * library grid and the detail hero show  -  plus each downloaded **book**'s own cover (the detail list).
 */
fun List<DownloadedBook>.coverRequests(): List<CoverRequest> {
    val series = map { CoverRequest(it.sourceId, it.seriesRemoteId, isSeries = true) }
    val books = map { CoverRequest(it.sourceId, it.bookRemoteId, isSeries = false) }
    return (series + books).distinct()
}

/** Tolerant Parser for the persisted Format-String ("CBZ"/"cbz"/…); Unknown → [BookFormat.CBZ]. */
private fun bookFormatOf(format: String): BookFormat =
    BookFormat.entries.firstOrNull { it.name.equals(format, ignoreCase = true) } ?: BookFormat.CBZ

/** More Sort: Number null-padded, so "Vol. 10" after "Vol. 2" sorts. */
private fun naturalSortKey(title: String): String =
    Regex("\\d+").replace(title.lowercase()) { it.value.padStart(12, '0') }
