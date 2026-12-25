package com.inkleaf.app.ci

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.download.DownloadManager
import com.inkleaf.data.repository.RoomDownloadRepository
import com.inkleaf.data.repository.RoomSettingsRepository
import com.inkleaf.domain.source.SourceFilter
import com.inkleaf.render.mupdf.MupdfDocumentFactory
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicLong

/** Spec §9 Block F — download with progress → stored offline, readable, deletable (F21). */
@RunWith(AndroidJUnit4::class)
class BlockFDownloadTest {

    private lateinit var stack: CiSourceStack
    private lateinit var db: AppDatabase
    private lateinit var downloads: DownloadManager

    @Before fun setUp() {
        stack = CiSourceStack()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        downloads = DownloadManager(
            ctx,
            RoomDownloadRepository(db.downloadDao()),
            RoomSettingsRepository(db.settingsDao()),
        )
    }

    @After fun tearDown() { db.close(); stack.close() }

    /** F21: downloadFile reports progress → store → readBytes non-empty → MuPDF renders → delete. */
    @Test fun f21_download_then_offline_readable() = runTest {
        stack.register(CiKomga.A)
        val source = stack.activeSource.all().first()
        val series = source.browse(0, SourceFilter()).items.first { it.title == CiFixtures.MANGA_SERIES }
        val book = source.books(series.remoteId).first()

        // Download via the seam, with progress callback.
        val lastRead = AtomicLong(0)
        val bytes = source.downloadFile(book.remoteId) { read, _ -> lastRead.set(read) }
        assertTrue("Downloaded bytes > 1 KiB", bytes.size > 1024)
        assertTrue("onProgress must have fired at least once with read>0", lastRead.get() > 0)

        // Store offline and read back.
        downloads.store(
            bookRemoteId = book.remoteId, sourceId = source.id, seriesRemoteId = series.remoteId,
            title = book.title, format = "cbz", totalPages = book.pageCount,
        ) { out -> out.write(bytes) }
        val entity = db.downloadDao().get(book.remoteId)
        assertNotNull("Download entry must be persisted", entity)
        val localBytes = downloads.readBytes(entity!!.localPath)
        assertTrue("Local bytes not empty", localBytes.isNotEmpty())

        // Render offline (MuPDF) — proves "readable without network".
        val doc = MupdfDocumentFactory().open(localBytes, ".cbz")
        assertTrue("At least one page renderable", doc.pageCount() >= 1)

        // Clean up → entry + file gone.
        downloads.delete(book.remoteId)
        assertNull("After delete no entry remains", db.downloadDao().get(book.remoteId))
    }
}
