package com.inkleaf.domain.repository

import kotlinx.coroutines.flow.Flow

data class DownloadedBook(
    val bookRemoteId: String,
    val sourceId: Long,
    val seriesRemoteId: String,
    val title: String,
    val format: String,
    val localPath: String,
    val totalPages: Int,
    /** Series metadata for offline browsing (without a server there is no other source). */
    val seriesTitle: String = "",
    val seriesCoverUrl: String? = null,
    /** Volume number (as delivered by the source) — for correct offline sorting of volumes
     *  instead of by title string. `null` = unknown (older downloads), then title fallback. */
    val number: String? = null,
    /** Rich series metadata for the offline detail page (not queryable without a server) —
     *  stored redundantly per volume like [seriesTitle]/[seriesCoverUrl]. */
    val seriesSummary: String? = null,
    val seriesStatus: String? = null,
    val seriesGenres: List<String> = emptyList(),
)

interface DownloadRepository {
    val downloads: Flow<List<DownloadedBook>>
    suspend fun get(bookRemoteId: String): DownloadedBook?
    suspend fun put(book: DownloadedBook)
    suspend fun remove(bookRemoteId: String)
    suspend fun removeBySourceId(sourceId: Long)
}
