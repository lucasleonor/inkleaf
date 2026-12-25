package com.inkleaf.app.ui.reader

import com.inkleaf.domain.reader.WebtoonChapter
import com.inkleaf.domain.reader.WebtoonStrip
import com.inkleaf.domain.source.PageRef
import com.inkleaf.domain.source.buildPageRefs

/**
 * Pure Result the Webtoon-Strip-Planning: the cross-chapter [strip] (Index ↔ Chapter/Page),
 * the flat, seamless Pages-List [pages] over all Chapter and the global Start
 * [initialGlobalIndex]. Pure Data  -  the Source map [pages] on their Picture-Refs.
 */
data class WebtoonStripPlan(
    val strip: WebtoonStrip,
    val pages: List<PageRef>,
    val initialGlobalIndex: Int,
)

/**
 * Builds the seamless, cross-chapter Webtoon-Strip rein and deterministic: out the
 * Chapters (remoteId + Page), the opened Book and whose local Home arises
 * the [WebtoonStrip], the flat Pages-List (over [buildPageRefs] je Chapter) and the global
 * Start. No Network, no I/O  -  the calling Source holt the Chapter/the Progress
 * and map the [PageRef]s on their Picture-Models.
 *
 * A unknown [openedBookRemoteId] falls on the first Chapter back (Index 0).
 */
fun buildWebtoonStrip(
    chapters: List<WebtoonChapter>,
    openedBookRemoteId: String,
    localStartPage: Int,
): WebtoonStripPlan {
    val strip = WebtoonStrip(chapters)
    val pages = chapters.flatMap { buildPageRefs(it.bookRemoteId, it.pageCount) }

    val openedIndex = chapters.indexOfFirst { it.bookRemoteId == openedBookRemoteId }.coerceAtLeast(0)
    val openedPageCount = chapters.getOrNull(openedIndex)?.pageCount ?: 0
    val clampedLocalStart = localStartPage.coerceIn(0, (openedPageCount - 1).coerceAtLeast(0))
    val initialGlobalIndex = if (strip.totalPages == 0) 0 else strip.globalIndex(openedIndex, clampedLocalStart)

    return WebtoonStripPlan(strip = strip, pages = pages, initialGlobalIndex = initialGlobalIndex)
}
