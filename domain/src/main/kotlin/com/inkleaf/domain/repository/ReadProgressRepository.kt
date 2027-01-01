package com.inkleaf.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * Local read progress of a book (offline-first). [seriesRemoteId] links the book to its
 * series (null = legacy row, series unknown) so per-series progress can be read from the
 * local DB without asking the source for the series' books.
 */
data class LocalReadProgress(
    val bookRemoteId: String,
    val sourceId: Long,
    val page: Int,
    val completed: Boolean,
    val totalPages: Int,
    val dirty: Boolean,
    val updatedAt: Long,
    val seriesRemoteId: String? = null,
)

/**
 * Persists read progress **locally first** and marks it `dirty` until it was pushed to the
 * server. The UI merges the local state over the server state (higher page wins), so a book
 * shows its bookmark immediately, even offline.
 */
interface ReadProgressRepository {
    /** Local progress per bookRemoteId — reactive for the merge in the detail view. */
    val all: Flow<Map<String, LocalReadProgress>>

    suspend fun findBook(bookRemoteId: String): LocalReadProgress?

    suspend fun findSeries(sourceId: Long, seriesRemoteId: String): List<LocalReadProgress>

    /**
     * Records that a book was (being) read — keeps at least [page] (no regression),
     * `dirty=true`. Creates the bookmark locally before the server knows it.
     */
    suspend fun markProgress(
        sourceId: Long,
        bookRemoteId: String,
        page: Int,
        completed: Boolean,
        totalPages: Int,
        seriesRemoteId: String? = null,
    )

    /** Not-yet-synced entries (for the later server push). */
    suspend fun dirty(): List<LocalReadProgress>

    /** Marks an entry as synced. */
    suspend fun markSynced(bookRemoteId: String)
}
