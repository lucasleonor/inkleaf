package com.inkleaf.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.repository.RoomSettingsRepository
import com.inkleaf.domain.model.LibrarySortOrder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsRepositoryLibrarySortTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: RoomSettingsRepository

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), AppDatabase::class.java,
        ).build()
        repo = RoomSettingsRepository(db.settingsDao())
    }

    @After fun tearDown() = db.close()

    @Test fun librarySortOrder_defaults_to_LAST_READ_when_unset() = runBlocking {
        assertEquals(LibrarySortOrder.LAST_READ, repo.librarySortOrder.first())
    }

    @Test fun setLibrarySortOrder_roundtrips_through_the_flow() = runBlocking {
        repo.setLibrarySortOrder(LibrarySortOrder.TITLE)
        assertEquals(LibrarySortOrder.TITLE, repo.librarySortOrder.first())
        repo.setLibrarySortOrder(LibrarySortOrder.RECENTLY_ADDED)
        assertEquals(LibrarySortOrder.RECENTLY_ADDED, repo.librarySortOrder.first())
    }

    @Test fun invalid_stored_value_falls_back_to_LAST_READ() = runBlocking {
        db.settingsDao().put(com.inkleaf.data.db.SettingEntity("library_sort_order", "BOGUS"))
        assertEquals(LibrarySortOrder.LAST_READ, repo.librarySortOrder.first())
    }
}
