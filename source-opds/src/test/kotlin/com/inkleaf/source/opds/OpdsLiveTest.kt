package com.inkleaf.source.opds

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assumptions.assumeTrue
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Live integration test against the real local test servers (Komga + Kavita). **Only** active
 * when `OPDS_LIVE=1` is set — the normal suite skips it (no network/CI compulsion).
 *
 * Proves the hierarchical OPDS navigation (series feed → subsection → books feed) + PSE streaming
 * end-to-end through [OpdsSource] against the two real server shapes:
 * - Komga `/opds/v1.2/series` (basic auth, `pse:` prefix, placeholder in the path)
 * - Kavita `/api/opds/<key>/libraries/1` (key in the path, `p5:` prefix, placeholder in the query)
 */
class OpdsLiveTest {

    @Test
    fun `Komga - browse navigates to a book and streams a PSE page`() = runTest {
        assumeTrue(System.getenv("OPDS_LIVE") == "1")
        val source = OpdsSourceFactory.create(
            name = "Komga-Live",
            catalogUrl = "http://localhost:25600/opds/v1.2/series",
            username = "admin@test.local",
            password = "testpass123",
        )

        // Pagination: page through all pages via the next cursor (like browseAllSeries).
        val filter = com.inkleaf.domain.source.SourceFilter()
        val allSeries = mutableListOf<com.inkleaf.domain.model.Series>()
        var page = 0
        var page0Size = 0
        while (page < 50) {
            val r = source.browse(page, filter)
            if (page == 0) page0Size = r.items.size
            allSeries += r.items
            if (!r.hasNextPage) break
            page++
        }
        assertTrue(page > 0, "Komga: browse should have more than one page (not paginating?)")
        assertTrue(allSeries.size > page0Size, "Pagination yielded no additional series")
        // Berserk sorts alphabetically beyond page 0 — proves that pagination reaches it.
        assertTrue(allSeries.any { it.title.contains("Berserk", ignoreCase = true) }, "Berserk (page 1+) not found")

        // Attack on Titan (page 0, stable mount) for the reading/PSE path.
        val aot = allSeries.first { it.title.contains("Attack on Titan", ignoreCase = true) }

        val books = source.books(aot.remoteId)
        assertTrue(books.isNotEmpty(), "Komga: no books in series ${aot.title}")
        val book = books.first { it.pageCount > 0 }

        val refs = source.pages(book.remoteId)
        assertTrue(refs.size == book.pageCount, "Komga: pages() != pseCount (${refs.size} vs ${book.pageCount})")
        val bytes = source.openPage(refs.first())
        assertTrue(bytes.size > 100, "Komga: PSE page 0 delivered ${bytes.size} bytes")
        println("KOMGA OK: ${aot.title} -> ${book.remoteId}, ${refs.size} pages, page0=${bytes.size}B")
    }

    @Test
    fun `Kavita - browse navigates to a chapter and streams a PSE page`() = runTest {
        assumeTrue(System.getenv("OPDS_LIVE") == "1")
        // No token in the repo: the Kavita OPDS key must come as an env var (otherwise skip).
        val key = System.getenv("KAVITA_KEY")
        assumeTrue(key != null && key.isNotBlank())
        val source = OpdsSourceFactory.create(
            name = "Kavita-Live",
            catalogUrl = "http://localhost:5001/api/opds/$key/libraries/1",
        )

        val series = source.browse(0, com.inkleaf.domain.source.SourceFilter()).items
        assertTrue(series.isNotEmpty(), "Kavita: no series from the OPDS feed")

        val books = source.books(series.first().remoteId)
        assertTrue(books.isNotEmpty(), "Kavita: no chapters in ${series.first().title}")
        val book = books.first { it.pageCount > 0 }

        val refs = source.pages(book.remoteId)
        assertTrue(refs.size == book.pageCount, "Kavita: pages() != pseCount (${refs.size} vs ${book.pageCount})")
        val bytes = source.openPage(refs.first())
        assertTrue(bytes.size > 100, "Kavita: PSE page 0 delivered ${bytes.size} bytes")
        println("KAVITA OK: ${series.first().title} -> ${book.remoteId}, ${refs.size} pages, page0=${bytes.size}B")
    }
}
