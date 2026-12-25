package com.inkleaf.domain.repository

import kotlinx.coroutines.flow.Flow

/** Local read progress of a book (offline-first). */
data class LocalReadProgress(
    val bookRemoteId: String,
    val sourceId: Long,
    val page: Int,
    val completed: Boolean,
    val totalPages: Int,
    val dirty: Boolean,
    val updatedAt: Long,
)

/**
 * Persists reading progress **locally first** and marks it as `dirty` until it has been
 * pushed to the server. The UI merges the local state over the server state (higher
 * page wins). So a chapter shows its bookmark offline immediately.
 */
interface ReadProgressRepository {
    /** Local progress per bookRemoteId — reactive for the merge in the detail view. */
    val all: Flow<Map<String, LocalReadProgress>>

    /**
     * Records that a chapter is being read — sets at least [page] (no regress),
     * `dirty=true`. Thus creates the bookmark locally before the server knows it.
     */
    suspend fun markProgress(
        sourceId: Long,
        bookRemoteId: String,
        page: Int,
        completed: Boolean,
        totalPages: Int,
    )

    /** Not yet synced entries (for the later server push). */
    suspend fun dirty(): List<LocalReadProgress>

    /** Marks an entry as synced. */
    suspend fun markSynced(bookRemoteId: String)
}
