package com.inkleaf.data.repository

import com.inkleaf.data.db.LibraryDao
import com.inkleaf.data.db.LibrarySeriesEntity
import com.inkleaf.domain.model.LibraryEntry
import com.inkleaf.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Room implementation of [LibraryRepository]. */
class RoomLibraryRepository(private val dao: LibraryDao) : LibraryRepository {

    override fun entries(): Flow<List<LibraryEntry>> =
        dao.entries().map { list -> list.map { it.toDomain() } }

    override suspend fun isInLibrary(sourceId: Long, seriesRemoteId: String): Boolean =
        dao.isInLibrary(sourceId, seriesRemoteId)

    override suspend fun add(sourceId: Long, seriesRemoteId: String, title: String) {
        dao.put(
            LibrarySeriesEntity(
                sourceId = sourceId,
                seriesRemoteId = seriesRemoteId,
                title = title,
                addedAt = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun remove(sourceId: Long, seriesRemoteId: String) {
        dao.delete(sourceId, seriesRemoteId)
    }

    override suspend fun removeSource(sourceId: Long) {
        dao.deleteBySource(sourceId)
    }

    private fun LibrarySeriesEntity.toDomain() = LibraryEntry(
        sourceId = sourceId,
        seriesRemoteId = seriesRemoteId,
        title = title,
        addedAt = addedAt,
    )
}
