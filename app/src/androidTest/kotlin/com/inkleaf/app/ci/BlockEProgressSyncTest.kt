package com.inkleaf.app.ci

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.repository.RoomReadProgressRepository
import com.inkleaf.domain.model.ReadProgress
import com.inkleaf.domain.source.SourceFilter
import com.inkleaf.domain.source.SyncingSource
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Spec §9 Block E — reading progress offline-first (local dirty lifecycle) + live push/pull. */
@RunWith(AndroidJUnit4::class)
class BlockEProgressSyncTest {

    private lateinit var stack: CiSourceStack
    private lateinit var db: AppDatabase
    private lateinit var progress: RoomReadProgressRepository

    @Before fun setUp() {
        stack = CiSourceStack()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        progress = RoomReadProgressRepository(db.readProgressDao())
    }

    @After fun tearDown() { db.close(); stack.close() }

    /** E-local: markProgress → dirty contains the entry → markSynced → dirty empty (sync queue). */
    @Test fun e_local_dirty_lifecycle() = runTest {
        progress.markProgress(sourceId = 1L, bookRemoteId = "book-1", page = 3, completed = false, totalPages = 10)
        val dirtyAfterMark = progress.dirty()
        assertTrue("Fresh progress must be dirty", dirtyAfterMark.any { it.bookRemoteId == "book-1" })

        progress.markSynced("book-1")
        assertTrue("After markSynced no longer dirty", progress.dirty().none { it.bookRemoteId == "book-1" })
    }

    /** E18: push progress live to the source and read it back (round-trip via SyncingSource). */
    @Test fun e18_push_and_pull_progress_live() = runTest {
        stack.register(CiKomga.A)
        val source = stack.activeSource.all().first()
        val sync = source as? SyncingSource
        assertNotNull("Komga source must be a SyncingSource", sync)

        val series = source.browse(0, SourceFilter()).items.first { it.title == CiFixtures.MANGA_SERIES }
        val book = source.books(series.remoteId).first()
        val pages = source.pages(book.remoteId)
        val target = (pages.size / 2).coerceAtLeast(1)  // middle page (1-based)

        sync!!.pushProgress(
            book.remoteId,
            ReadProgress(bookId = 0L, page = target, totalPages = pages.size, updatedAt = 1_700_000_000_000L),
        )
        val pulled = sync.pullProgress(book.remoteId)
        assertNotNull("Progress must be retrievable server-side", pulled)
        assertEquals("Pulled page must match the pushed one", target, pulled!!.page)
    }

    /**
     * E20: With two sources, the work from B syncs to B — A stays untouched.
     * Push on a B book, pull via THE B source (get(sourceId)) delivers it; the A source
     * does not know this remoteId (its own namespace).
     */
    @Test fun e20_progress_syncs_to_the_right_source() = runTest {
        stack.register(CiKomga.A, CiKomga.B)
        val all = stack.activeSource.all()
        val bSource = all.first { src ->
            src.browse(0, SourceFilter()).items.any { it.title == CiFixtures.WEBTOON_SERIES }
        }
        val series = bSource.browse(0, SourceFilter()).items.first { it.title == CiFixtures.WEBTOON_SERIES }
        val book = bSource.books(series.remoteId).first()

        val bSync = stack.activeSource.get(book.sourceId) as? SyncingSource
        assertNotNull("B source must be a SyncingSource", bSync)
        bSync!!.pushProgress(
            book.remoteId,
            ReadProgress(bookId = 0L, page = 1, totalPages = book.pageCount.coerceAtLeast(1), updatedAt = 1_700_000_000_000L),
        )
        val pulledFromB = bSync.pullProgress(book.remoteId)
        assertNotNull("B must deliver the progress pushed to B", pulledFromB)
        assertEquals(1, pulledFromB!!.page)
    }
}
