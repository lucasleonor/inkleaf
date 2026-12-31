package com.inkleaf.domain.repository

import com.inkleaf.domain.model.LibraryEntry
import kotlinx.coroutines.flow.Flow

/**
 * Local, per-source selection of series the user curated into their library.
 * Entries survive source disconnects because [LibraryEntry] caches the title.
 * Not synced to any server (the curated library is a local layer on top of sources).
 */
interface LibraryRepository {
    /** All library entries, ordered by added-at descending (most recent first). */
    fun entries(): Flow<List<LibraryEntry>>

    /** Whether this series is in the library. */
    suspend fun isInLibrary(sourceId: Long, seriesRemoteId: String): Boolean

    /** Adds a series to the library. Idempotent: re-adding updates [LibraryEntry.addedAt]. */
    suspend fun add(sourceId: Long, seriesRemoteId: String, title: String)

    /** Removes a series from the library. No-op when not present. */
    suspend fun remove(sourceId: Long, seriesRemoteId: String)

    /** Removes all entries of a source (called when a server is removed from settings). */
    suspend fun removeSource(sourceId: Long)
}
