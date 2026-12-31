package com.inkleaf.data.repository

import com.inkleaf.data.db.ReadProgressDao
import com.inkleaf.data.db.ReadProgressEntity
import com.inkleaf.domain.repository.LocalReadProgress
import com.inkleaf.domain.repository.ReadProgressRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Room implementation of [ReadProgressRepository]. */
class RoomReadProgressRepository(private val dao: ReadProgressDao) : ReadProgressRepository {

    override val all: Flow<Map<String, LocalReadProgress>> =
        dao.observeAll().map { list -> list.associate { it.bookRemoteId to it.toDomain() } }

    override suspend fun findBook(bookRemoteId: String): LocalReadProgress? =
        dao.get(bookRemoteId)?.toDomain()

    override suspend fun findSeries(
        sourceId: Long,
        seriesRemoteId: String
    ): List<LocalReadProgress> =
        dao.get(sourceId, seriesRemoteId).map { it.toDomain() }

    override suspend fun markProgress(
        sourceId: Long,
        bookRemoteId: String,
        page: Int,
        completed: Boolean,
        totalPages: Int,
        seriesRemoteId: String?,
    ) {
        val existing = dao.get(bookRemoteId)
        // No regression: the last known (local) page is kept at minimum.
        val mergedPage = maxOf(page, existing?.page ?: 0)
        dao.put(
            ReadProgressEntity(
                bookRemoteId = bookRemoteId,
                sourceId = sourceId,
                page = mergedPage,
                completed = completed || (existing?.completed ?: false),
                totalPages = totalPages,
                dirty = true,
                updatedAt = System.currentTimeMillis(),
                // Keep the previously known series link when the caller doesn't supply one.
                seriesRemoteId = seriesRemoteId ?: existing?.seriesRemoteId,
            ),
        )
    }

    override suspend fun dirty(): List<LocalReadProgress> = dao.dirty().map { it.toDomain() }

    override suspend fun markSynced(bookRemoteId: String) = dao.markClean(bookRemoteId)

    private fun ReadProgressEntity.toDomain() = LocalReadProgress(
        bookRemoteId = bookRemoteId,
        sourceId = sourceId,
        page = page,
        completed = completed,
        totalPages = totalPages,
        dirty = dirty,
        updatedAt = updatedAt,
        seriesRemoteId = seriesRemoteId,
    )
}
