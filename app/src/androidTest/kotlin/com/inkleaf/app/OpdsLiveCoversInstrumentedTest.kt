package com.inkleaf.app

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.inkleaf.app.ui.library.browseAllSeries
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.source.opds.OpdsSourceFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device E2E against the real local test servers (Komga + Kavita on `10.0.2.2`) exercising the
 * **app cover/reading path**: `coverBytes` (what Coil's `SourceCoverFetcher` calls) is **decoded**
 * into a real `Bitmap` — proves "covers work" in the app machinery, not just bytes —, plus OPDS
 * navigation, pagination and PSE page streaming.
 *
 * **On-demand only:** unlocked via `-e opdsLive 1` (+ `-e kavitaKey <key>` for the Kavita part),
 * otherwise skipped — the suite needs neither network nor running servers.
 *
 * Known asymmetry documented here: **Komga**'s `/opds/v1.2/series` nav feed delivers **no**
 * series thumbnails → series covers empty (book covers work). **Kavita**'s library feed delivers
 * series covers → they work.
 */
@RunWith(AndroidJUnit4::class)
class OpdsLiveCoversInstrumentedTest {

    private fun arg(key: String): String? =
        InstrumentationRegistry.getArguments().getString(key)

    private fun decodes(bytes: ByteArray): Boolean =
        bytes.isNotEmpty() && BitmapFactory.decodeByteArray(bytes, 0, bytes.size) != null

    @Test
    fun komga_navigation_pagination_covers_and_pse() {
        assumeTrue("set -e opdsLive 1", arg("opdsLive") == "1")
        runBlocking {
            val src: BrowsableSource = OpdsSourceFactory.create(
                name = "Komga-Live",
                catalogUrl = "http://10.0.2.2:25600/opds/v1.2/series",
                username = "admin@test.local",
                password = "testpass123",
            )

            // Navigation + pagination: all series via the next cursor.
            val all = browseAllSeries(src)
            assertTrue("Komga: no series", all.isNotEmpty())
            assertTrue(
                "Pagination: Berserk (page 1+) not reached",
                all.any { it.title.contains("Berserk", ignoreCase = true) },
            )

            val aot = all.first { it.title.contains("Attack on Titan", ignoreCase = true) }

            // Series cover: Komga nav feed delivers none → empty (documented limit).
            val seriesCover = src.coverBytes(aot.remoteId, isSeriesCover = true)
            assertTrue("Komga series cover should be empty (nav feed without thumbnail)", seriesCover.isEmpty())

            // Book via the seam navigation.
            val book = src.books(aot.remoteId).first { it.pageCount > 0 }

            // Book cover: real decodable image (app cover path).
            val bookCover = src.coverBytes(book.remoteId, isSeriesCover = false)
            assertTrue("Komga book cover must decode as a bitmap", decodes(bookCover))

            // PSE page: real decodable image.
            val refs = src.pages(book.remoteId)
            assertTrue("Komga: no PSE pages", refs.isNotEmpty())
            val page = src.openPage(refs.first())
            assertTrue("Komga PSE page must decode as a bitmap", decodes(page))

            Log.i(TAG, "KOMGA: ${all.size} series, seriesCover=${seriesCover.size}B, bookCover=${bookCover.size}B, page0=${page.size}B")
        }
    }

    @Test
    fun kavita_navigation_covers_and_pse() {
        assumeTrue("set -e opdsLive 1", arg("opdsLive") == "1")
        val key = arg("kavitaKey")
        assumeTrue("set -e kavitaKey <key>", key != null && key.isNotBlank())
        runBlocking {
            val src: BrowsableSource = OpdsSourceFactory.create(
                name = "Kavita-Live",
                catalogUrl = "http://10.0.2.2:5001/api/opds/$key/libraries/1",
            )

            val all = browseAllSeries(src)
            assertTrue("Kavita: no series", all.isNotEmpty())
            val series = all.first()

            // Series cover: Kavita delivers it → real decodable image.
            val seriesCover = src.coverBytes(series.remoteId, isSeriesCover = true)
            assertTrue("Kavita series cover must decode as a bitmap", decodes(seriesCover))

            val book = src.books(series.remoteId).first { it.pageCount > 0 }
            val refs = src.pages(book.remoteId)
            assertTrue("Kavita: no PSE pages", refs.isNotEmpty())
            val page = src.openPage(refs.first())
            assertTrue("Kavita PSE page must decode as a bitmap", decodes(page))

            Log.i(TAG, "KAVITA: ${all.size} series, seriesCover=${seriesCover.size}B, page0=${page.size}B")
        }
    }

    private companion object {
        const val TAG = "OpdsLiveCovers"
    }
}
