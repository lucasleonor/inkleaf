package com.inkleaf.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {
    /** All library entries, most recently added first. */
    @Query("SELECT * FROM library_series ORDER BY addedAt DESC")
    fun entries(): Flow<List<LibrarySeriesEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM library_series WHERE sourceId = :sourceId AND seriesRemoteId = :seriesRemoteId)")
    suspend fun isInLibrary(sourceId: Long, seriesRemoteId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(e: LibrarySeriesEntity)

    @Query("DELETE FROM library_series WHERE sourceId = :sourceId AND seriesRemoteId = :seriesRemoteId")
    suspend fun delete(sourceId: Long, seriesRemoteId: String)

    @Query("DELETE FROM library_series WHERE sourceId = :sourceId")
    suspend fun deleteBySource(sourceId: Long)
}
