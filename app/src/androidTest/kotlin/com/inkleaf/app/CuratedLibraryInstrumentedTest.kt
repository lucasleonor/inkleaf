package com.inkleaf.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.app.data.KomgaSourceProvider
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.repository.RoomLibraryRepository
import com.inkleaf.data.repository.RoomReadProgressRepository
import com.inkleaf.data.repository.RoomServerRepository
import com.inkleaf.data.security.KeystoreCredentialStore
import com.inkleaf.domain.repository.LibraryRepository
import com.inkleaf.domain.repository.ReadProgressRepository
import com.inkleaf.domain.source.SourceFilter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * E2E for the curated library (issue #19, T10). Two parts:
 *
 * 1. **Offline round-trip (always runs):** add/remove library entries against a real on-device
 *    Room DB, mark read progress with `seriesRemoteId`, and verify the exact per-series lookup
 *    the [com.inkleaf.app.ui.library.CuratedLibraryViewModel] uses for last-read sorting works
 *    without any source — the offline-survival guarantee.
 * 2. **Live source resolution (dev-local Komga, skips without API key):** browse the test Komga,
 *    add a real series to the library, and resolve its detail through the seam (the VM path).
 */
@RunWith(AndroidJUnit4::class)
class CuratedLibraryInstrumentedTest {

    private lateinit var db: AppDatabase
    private lateinit var library: LibraryRepository
    private lateinit var progress: ReadProgressRepository

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        library = RoomLibraryRepository(db.libraryDao())
        progress = RoomReadProgressRepository(db.readProgressDao())
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun library_addRemove_entriesFlow_isInLibrary() = runTest {
        assertTrue(library.entries().first().isEmpty())
        assertFalse(library.isInLibrary(1L, "s1"))

        library.add(sourceId = 1L, seriesRemoteId = "s1", title = "Alpha")
        library.add(sourceId = 1L, seriesRemoteId = "s2", title = "Beta")

        val entries = library.entries().first()
        assertEquals(2, entries.size)
        assertTrue(library.isInLibrary(1L, "s1"))
        // entries() is ordered by addedAt DESC — s2 was added last.
        assertEquals("s2", entries.first().seriesRemoteId)

        library.remove(1L, "s1")
        assertFalse(library.isInLibrary(1L, "s1"))
        assertEquals(listOf("s2"), library.entries().first().map { it.seriesRemoteId })
    }

    @Test
    fun readProgress_findSeries_returnsOnlyThatSeries_lastReadWorksOffline() = runTest {
        // Two books of series s1, one book of series s2 — all local only, no source involved.
        progress.markProgress(sourceId = 1L, bookRemoteId = "b1", page = 3, completed = false, totalPages = 10, seriesRemoteId = "s1")
        progress.markProgress(sourceId = 1L, bookRemoteId = "b2", page = 7, completed = false, totalPages = 10, seriesRemoteId = "s1")
        progress.markProgress(sourceId = 1L, bookRemoteId = "b3", page = 1, completed = false, totalPages = 5, seriesRemoteId = "s2")

        val s1 = progress.findSeries(1L, "s1")
        assertEquals(2, s1.size)
        // Same computation as CuratedLibraryViewModel.resolveEntry: max updatedAt of the series' rows.
        val lastReadAt = s1.maxOf { it.updatedAt }
        assertTrue(lastReadAt > 0)

        assertEquals(listOf("b3"), progress.findSeries(1L, "s2").map { it.bookRemoteId })
        assertTrue(progress.findSeries(1L, "unknown").isEmpty())
        // A different source's series is isolated.
        assertTrue(progress.findSeries(2L, "s1").isEmpty())
    }

    @Test
    fun live_addRealSeries_resolvesDetailThroughSeam() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = KeystoreCredentialStore("test-cred-key-${System.nanoTime()}")
        val servers = RoomServerRepository(db.serverDao(), store)
        servers.save(LocalTestServer.config(name = "Test"))
        val source = KomgaSourceProvider().from(servers.config.first())!!

        val series = source.browse(0, SourceFilter()).items.first()
        library.add(source.id, series.remoteId, series.title)
        assertTrue(library.isInLibrary(source.id, series.remoteId))

        // The VM path: resolve the entry via ActiveSource-style lookup + seriesDetail.
        val detail = source.seriesDetail(series.remoteId)
        assertEquals(series.title, detail?.title)

        library.remove(source.id, series.remoteId)
        assertFalse(library.isInLibrary(source.id, series.remoteId))
    }
}
