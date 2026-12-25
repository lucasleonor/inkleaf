package com.inkleaf.app.ci

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.domain.model.ReadProgress
import com.inkleaf.domain.source.SourceFilter
import com.inkleaf.domain.source.SyncingSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec §9 Block E — server round-trip of reading progress across a local wipe / reconnect.
 * "Device 1" reads (push) → server holds the progress → a FRESH local DB ("device 2" /
 * newly connected same account) pulls it back. Proves offline-first + server-side persistence.
 */
@RunWith(AndroidJUnit4::class)
class BlockEProgressRoundTripTest {

    /** Sets a known page different from the default — so "really came from the server" is unambiguous. */
    @Test fun progress_survives_local_wipe_via_server_pull() = runTest {
        // DEVICE 1: reads a manga book up to a middle page.
        val device1 = CiSourceStack()
        val targetPage: Int
        val bookRemoteId: String
        try {
            device1.register(CiKomga.A)
            val src1 = device1.activeSource.all().first()
            val series = src1.browse(0, SourceFilter()).items.first { it.title == CiFixtures.MANGA_SERIES }
            val book = src1.books(series.remoteId).first()
            bookRemoteId = book.remoteId
            val pages = src1.pages(bookRemoteId)
            targetPage = (pages.size / 2).coerceAtLeast(2)   // middle, ≠ 1 (default), ≠ 0
            (src1 as SyncingSource).pushProgress(
                bookRemoteId,
                ReadProgress(bookId = 0L, page = targetPage, totalPages = pages.size, updatedAt = 1_700_000_000_000L),
            )
        } finally {
            device1.close()   // local state "gone"
        }

        // DEVICE 2: fresh local DB, same server/user. Without ever having read locally, the
        // server must deliver the progress back.
        val device2 = CiSourceStack()
        try {
            device2.register(CiKomga.A)
            val src2 = device2.activeSource.all().first() as SyncingSource
            val pulled = src2.pullProgress(bookRemoteId)
            assertNotNull("Server must deliver the progress set on device 1", pulled)
            assertEquals("Device 2 must get exactly the page read on device 1 from the server", targetPage, pulled!!.page)
            assertTrue("Progress must not be the default (page 1)", pulled.page >= 2)
        } finally {
            device2.close()
        }
    }
}
