package com.inkleaf.domain.reader

import kotlin.test.Test
import kotlin.test.assertEquals

class WebtoonStripTest {

    @Test
    fun `empty strip has null pages`() {
        val strip = WebtoonStrip(emptyList())
        assertEquals(0, strip.totalPages)
    }

    @Test
    fun `one chapter — totalPages and localization`() {
        val strip = WebtoonStrip(listOf(WebtoonChapter("a", 3)))
        assertEquals(3, strip.totalPages)
        assertEquals(0, strip.chapterStart(0))
        assertEquals(StripPosition(0, 0, "a"), strip.locate(0))
        assertEquals(StripPosition(0, 2, "a"), strip.locate(2))
        assertEquals(1, strip.globalIndex(0, 1))
    }

    @Test
    fun `multiple chapters — seamless global indices`() {
        // chapters: a=3, b=2, c=4 → global indices 0..8
        val strip = WebtoonStrip(
            listOf(WebtoonChapter("a", 3), WebtoonChapter("b", 2), WebtoonChapter("c", 4)),
        )
        assertEquals(9, strip.totalPages)
        assertEquals(0, strip.chapterStart(0))
        assertEquals(3, strip.chapterStart(1))
        assertEquals(5, strip.chapterStart(2))

        // chapter transitions without a seam
        assertEquals(StripPosition(0, 2, "a"), strip.locate(2))
        assertEquals(StripPosition(1, 0, "b"), strip.locate(3))
        assertEquals(StripPosition(1, 1, "b"), strip.locate(4))
        assertEquals(StripPosition(2, 0, "c"), strip.locate(5))
        assertEquals(StripPosition(2, 3, "c"), strip.locate(8))

        assertEquals(8, strip.globalIndex(2, 3))
        assertEquals(5, strip.globalIndex(2, 0))
    }

    @Test
    fun `chapters with zero pages are skipped`() {
        val strip = WebtoonStrip(
            listOf(WebtoonChapter("a", 2), WebtoonChapter("empty", 0), WebtoonChapter("c", 1)),
        )
        assertEquals(3, strip.totalPages)
        assertEquals(StripPosition(0, 1, "a"), strip.locate(1))
        assertEquals(StripPosition(2, 0, "c"), strip.locate(2))
    }

    @Test
    fun `locate clamps outside the range`() {
        val strip = WebtoonStrip(listOf(WebtoonChapter("a", 2), WebtoonChapter("b", 2)))
        assertEquals(StripPosition(0, 0, "a"), strip.locate(-5))
        assertEquals(StripPosition(1, 1, "b"), strip.locate(99))
    }
}
