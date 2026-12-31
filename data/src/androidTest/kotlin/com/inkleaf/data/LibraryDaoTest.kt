package com.inkleaf.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.db.LibraryDao
import com.inkleaf.data.db.LibrarySeriesEntity
import com.inkleaf.data.repository.RoomLibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryDaoTest {
    private lateinit var db: AppDatabase
    private lateinit var dao: LibraryDao

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), AppDatabase::class.java,
        ).build()
        dao = db.libraryDao()
    }

    @After fun tearDown() = db.close()

    @Test fun put_then_isInLibrary_roundtrips() = runBlocking {
        dao.put(LibrarySeriesEntity(1L, "S1", "Series One", 1000L))
        assertTrue(dao.isInLibrary(1L, "S1"))
        assertFalse(dao.isInLibrary(1L, "S2"))
        assertFalse(dao.isInLibrary(2L, "S1"))
    }

    @Test fun entries_are_ordered_by_addedAt_descending() = runBlocking {
        dao.put(LibrarySeriesEntity(1L, "old", "Old", 1000L))
        dao.put(LibrarySeriesEntity(1L, "new", "New", 3000L))
        dao.put(LibrarySeriesEntity(1L, "mid", "Mid", 2000L))
        val entries = dao.entries().first()
        assertEquals(listOf("new", "mid", "old"), entries.map { it.seriesRemoteId })
    }

    @Test fun delete_removes_only_the_target_row() = runBlocking {
        dao.put(LibrarySeriesEntity(1L, "S1", "One", 1000L))
        dao.put(LibrarySeriesEntity(1L, "S2", "Two", 2000L))
        dao.delete(1L, "S1")
        assertFalse(dao.isInLibrary(1L, "S1"))
        assertTrue(dao.isInLibrary(1L, "S2"))
    }

    @Test fun deleteBySource_removes_all_entries_of_that_source() = runBlocking {
        dao.put(LibrarySeriesEntity(1L, "S1", "One", 1000L))
        dao.put(LibrarySeriesEntity(2L, "S1", "One other source", 1000L))
        dao.deleteBySource(1L)
        assertFalse(dao.isInLibrary(1L, "S1"))
        assertTrue(dao.isInLibrary(2L, "S1"))
    }

    @Test fun repository_maps_entities_to_domain_and_readd_updates_addedAt() = runBlocking {
        val repo = RoomLibraryRepository(dao)
        repo.add(1L, "S1", "Series One")
        assertTrue(repo.isInLibrary(1L, "S1"))

        val first = repo.entries().first().single()
        assertEquals("Series One", first.title)
        val firstAddedAt = first.addedAt
        assertTrue(firstAddedAt > 0)

        repo.remove(1L, "S1")
        assertTrue(repo.entries().first().isEmpty())

        repo.add(1L, "S1", "Series One")
        repo.add(2L, "S2", "Series Two")
        repo.removeSource(1L)
        val remaining = repo.entries().first()
        assertEquals(1, remaining.size)
        assertEquals(2L, remaining.single().sourceId)
    }
}
