package com.inkleaf.app.ui.reader

import com.inkleaf.domain.reader.WebtoonChapter
import com.inkleaf.domain.source.PageRef
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Pins the **pure** webtoon strip planning: from the chapters (remoteId + page count), the
 * opened book and its local start-page index, the cross-chapter strip, the flat page list
 * and the global start index emerge — without I/O. Exactly the logic
 * that previously lived in the god-`ReaderViewModel.loadWebtoonStrip`.
 */
class WebtoonStripPlannerTest {

    private fun chapter(remoteId: String, pageCount: Int) = WebtoonChapter(remoteId, pageCount)

    @Test
    fun `flat page strip appends all chapters seamlessly`() {
        val plan = buildWebtoonStrip(
            chapters = listOf(chapter("b1", 2), chapter("b2", 3)),
            openedBookRemoteId = "b1",
            localStartPage = 0,
        )

        assertEquals(5, plan.pages.size)
        assertEquals(PageRef(index = 0, bookRemoteId = "b1", pageNumber = 1, url = ""), plan.pages.first())
        assertEquals(PageRef(index = 0, bookRemoteId = "b2", pageNumber = 1, url = ""), plan.pages[2])
        assertEquals(PageRef(index = 2, bookRemoteId = "b2", pageNumber = 3, url = ""), plan.pages.last())
    }

    @Test
    fun `strip maps chapters and page counts`() {
        val plan = buildWebtoonStrip(
            chapters = listOf(chapter("b1", 2), chapter("b2", 3)),
            openedBookRemoteId = "b1",
            localStartPage = 0,
        )
        assertEquals(2, plan.strip.chapters.size)
        assertEquals(5, plan.strip.totalPages)
    }

    @Test
    fun `start index is global - start page in the opened chapter plus its offset`() {
        // Opened: b2 (offset 2), local start page 1 → global index 3.
        val plan = buildWebtoonStrip(
            chapters = listOf(chapter("b1", 2), chapter("b2", 3)),
            openedBookRemoteId = "b2",
            localStartPage = 1,
        )
        assertEquals(3, plan.initialGlobalIndex)
    }

    @Test
    fun `unknown opened book falls back to the first chapter`() {
        val plan = buildWebtoonStrip(
            chapters = listOf(chapter("b1", 2), chapter("b2", 3)),
            openedBookRemoteId = "unknown",
            localStartPage = 0,
        )
        assertEquals(0, plan.initialGlobalIndex)
    }

    @Test
    fun `empty strip has start index 0 and no pages`() {
        val plan = buildWebtoonStrip(
            chapters = emptyList(),
            openedBookRemoteId = "b1",
            localStartPage = 0,
        )
        assertEquals(0, plan.initialGlobalIndex)
        assertEquals(emptyList<PageRef>(), plan.pages)
    }
}
