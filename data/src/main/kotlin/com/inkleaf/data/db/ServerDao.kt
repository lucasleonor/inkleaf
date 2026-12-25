package com.inkleaf.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerDao {
    /** All configured server connections, stably sorted by rowid. */
    @Query("SELECT * FROM server ORDER BY id")
    fun observeAll(): Flow<List<ServerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(entity: ServerEntity)

    /** Highest assigned rowid (0 when empty) — for assigning the next id. */
    @Query("SELECT COALESCE(MAX(id), 0) FROM server")
    suspend fun maxId(): Long

    @Query("DELETE FROM server WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM server")
    suspend fun clear()
}
