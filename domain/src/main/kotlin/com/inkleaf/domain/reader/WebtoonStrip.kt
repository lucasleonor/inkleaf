package com.inkleaf.domain.reader

/** A chapter in the continuous webtoon strip. [pageCount] = actual image count. */
data class WebtoonChapter(val bookRemoteId: String, val pageCount: Int)

/** Position within the strip: chapter + 0-based page within the chapter. */
data class StripPosition(val chapterIndex: Int, val pageInChapter: Int, val bookRemoteId: String)

/**
 * Continuous webtoon strip across multiple chapters. Maps the global,
 * cross-chapter page index to (chapter, page-in-chapter) and
 * back — pure, no I/O. Used to determine the
 * reading progress chapter-precisely while seamless scrolling.
 */
class WebtoonStrip(val chapters: List<WebtoonChapter>) {

    /** Global start index of each chapter (prefix sum of the page counts). */
    private val starts: IntArray = IntArray(chapters.size).also { arr ->
        var acc = 0
        chapters.forEachIndexed { i, c ->
            arr[i] = acc
            acc += c.pageCount
        }
    }

    val totalPages: Int = chapters.sumOf { it.pageCount }

    /** Global start index (0-based) of chapter [chapterIndex]. */
    fun chapterStart(chapterIndex: Int): Int = starts[chapterIndex]

    /** Global index from chapter + local page. */
    fun globalIndex(chapterIndex: Int, pageInChapter: Int): Int = starts[chapterIndex] + pageInChapter

    /**
     * Locates a global index to chapter + page-in-chapter.
     * Clamps out-of-range indices to the first or last page.
     */
    fun locate(globalIndex: Int): StripPosition {
        require(chapters.isNotEmpty()) { "Strip has no chapters" }
        val clamped = globalIndex.coerceIn(0, totalPages - 1)
        // Last chapter whose start <= clamped — chapters with 0 pages are
        // skipped, since their start coincides with that of the successor.
        var chapterIndex = 0
        for (i in chapters.indices) {
            if (chapters[i].pageCount > 0 && starts[i] <= clamped) chapterIndex = i
        }
        return StripPosition(
            chapterIndex = chapterIndex,
            pageInChapter = clamped - starts[chapterIndex],
            bookRemoteId = chapters[chapterIndex].bookRemoteId,
        )
    }
}
