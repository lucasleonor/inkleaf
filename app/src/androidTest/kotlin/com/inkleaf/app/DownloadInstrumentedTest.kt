package com.inkleaf.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.app.data.KomgaSourceProvider
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.download.DownloadManager
import com.inkleaf.data.repository.RoomDownloadRepository
import com.inkleaf.data.repository.RoomSettingsRepository
import com.inkleaf.render.mupdf.MupdfDocumentFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DownloadInstrumentedTest {

    private lateinit var db: AppDatabase
    private lateinit var downloadManager: DownloadManager

    @Before fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        downloadManager = DownloadManager(
            ctx = ctx,
            downloads = RoomDownloadRepository(db.downloadDao()),
            settings = RoomSettingsRepository(db.settingsDao()),
        )
    }

    @After fun teardown() = db.close()

    @Test fun download_and_offline_render() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val source = KomgaSourceProvider().from(LocalTestServer.config("T"))!!
        val bookRemoteId = "0QKVPRDV42BFA"
        val bytes = source.downloadFile(bookRemoteId)
        assertTrue("bytes received: ${bytes.size}", bytes.size > 1000)

        // Store via DownloadManager (tests the store path)
        downloadManager.store(
            bookRemoteId = bookRemoteId,
            sourceId = 1L,
            seriesRemoteId = "0QKVPRDV0293Z",
            title = "Berserk Vol01",
            format = "CBZ",
            totalPages = 200,
        ) { out -> out.write(bytes) }

        // DB entry must exist
        val downloaded = db.downloadDao().get(bookRemoteId)
        assertTrue("DB entry present", downloaded != null)
        val localPath = downloaded!!.localPath

        // Read bytes via readBytes() (supports file path + content URI)
        val localBytes = downloadManager.readBytes(localPath)
        assertTrue("local bytes not empty: ${localBytes.size}", localBytes.size > 1000)

        // Render offline from the stored path
        val doc = MupdfDocumentFactory().open(localBytes, ".cbz")
        assertTrue("pageCount >= 4: ${doc.pageCount()}", doc.pageCount() >= 4)
        val page = doc.renderPage(0, 2f, 0)
        val dark = page.pixels.count { pixel ->
            val r = (pixel shr 16) and 0xff
            val g = (pixel shr 8) and 0xff
            val b = pixel and 0xff
            (r + g + b) / 3 < 80
        }
        assertTrue("not empty: $dark", dark > 100)
        doc.close()

        // Clean up via DownloadManager.delete()
        downloadManager.delete(bookRemoteId)
        assertTrue("DB entry deleted", db.downloadDao().get(bookRemoteId) == null)
        // The local file must also be gone
        if (!localPath.startsWith("content://")) {
            assertTrue("File deleted", !File(localPath).exists())
        }
    }
}
