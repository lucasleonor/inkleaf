package com.inkleaf.domain.repository

/**
 * Local novel reading progress (ViewerType.NOVEL): the crengine XPointer ([anchor]) is the
 * **exact**, font/viewport-independent position for resuming on the same
 * device; [fraction] (0.0..1.0) is the coarse share for the cross-device %-sync.
 */
data class NovelProgress(
    val sourceId: Long,
    val bookId: String,
    val anchor: String,
    val fraction: Float,
    val dirty: Boolean,
    val updatedAt: Long,
)

/**
 * Persists the novel progress **locally first** (`dirty`), until the coarse share has been
 * pushed to the server. The local xpointer is the only source of truth for
 * exact resuming — the server only knows the coarse percentage.
 */
interface NovelProgressRepository {

    /** Writes anchor + share locally with `dirty = true` (sync backlog for the %-push). */
    suspend fun save(sourceId: Long, bookId: String, anchor: String, fraction: Float)

    /** Local state for a book, or `null` if there is none locally yet. */
    suspend fun get(sourceId: Long, bookId: String): NovelProgress?

    /** Entries not yet pushed to the server. */
    suspend fun dirty(): List<NovelProgress>

    /** Marks an entry as synced (after a successful %-push). */
    suspend fun markSynced(sourceId: Long, bookId: String)
}
