package com.inkleaf.app.ci

import com.inkleaf.domain.source.SourceFilter
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/** Spec §9 Block B — work resolution per source (multi-source, get(sourceId) instead of current()). */
@RunWith(AndroidJUnit4::class)
class BlockBResolutionTest {

    private lateinit var stack: CiSourceStack

    @Before fun setUp() { stack = CiSourceStack() }
    @After fun tearDown() { stack.close() }

    /**
     * B7: With two active sources, the work of the SECOND source (webtoon from B) is resolved
     * via get(sourceId) — not via "the first/active" one. Proves multi-source per work.
     */
    @Test fun b7_work_of_second_source_resolved_via_get() = runTest {
        stack.register(CiKomga.A, CiKomga.B)
        val all = stack.activeSource.all()

        // The webtoon series belongs to B. Pull its sourceId from the aggregation …
        val webtoon = all
            .flatMap { it.browse(0, SourceFilter()).items }
            .first { it.title == CiFixtures.WEBTOON_SERIES }

        // … and resolve exactly this source via get(sourceId).
        val resolved = stack.activeSource.get(webtoon.sourceId)
        assertTrue("get(sourceId) must deliver the source of the work", resolved != null)
        // The resolved source must be able to deliver the books of the webtoon series.
        val books = resolved!!.books(webtoon.remoteId)
        assertTrue("Webtoon series must have at least one book", books.isNotEmpty())
        assertEquals("Book carries the sourceId of B", webtoon.sourceId, books.first().sourceId)
    }

    /**
     * B8: Page and cover bytes flow through the seam (openPage/coverBytes) — no direct
     * URL/auth path. Manga series from A: first page of the first book must deliver > 1 KiB.
     */
    @Test fun b8_pages_and_cover_via_the_seam() = runTest {
        stack.register(CiKomga.A)
        val source = stack.activeSource.all().first()
        val manga = source.browse(0, SourceFilter()).items.first { it.title == CiFixtures.MANGA_SERIES }

        val books = source.books(manga.remoteId)
        assertTrue("Manga must have books", books.isNotEmpty())
        val pages = source.pages(books.first().remoteId)
        assertTrue("Book must have pages", pages.isNotEmpty())

        val pageBytes = source.openPage(pages.first())
        assertTrue("Page bytes > 1 KiB (via openPage, not direct URL)", pageBytes.size > 1024)

        val cover = source.coverBytes(manga.remoteId, isSeriesCover = true)
        assertTrue("Cover bytes > 1 KiB (via coverBytes)", cover.size > 1024)
    }
}
