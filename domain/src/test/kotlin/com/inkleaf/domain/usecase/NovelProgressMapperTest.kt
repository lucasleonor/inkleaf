package com.inkleaf.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pure mapper for the novel progress: converts the device-independent share
 * (0.0..1.0) to the coarse percent grid that is synced to Komga, and resolves the
 * resume source (xpointer exact before %-fallback).
 */
class NovelProgressMapperTest {

    private val mapper = NovelProgressMapper()

    @Test
    fun `toReadProgress sets totalProgression as a percent grid`() {
        // 0.42 → page 42 of 100 (page/totalPages == 0.42).
        val rp = mapper.toReadProgress(fraction = 0.42f)
        assertEquals(100, rp.totalPages)
        assertEquals(42, rp.page)
    }

    @Test
    fun `toReadProgress at the start is page 1 of 100`() {
        // Komga pages are 1-based: a 0% share reports the first page, never page 0.
        val rp = mapper.toReadProgress(fraction = 0f)
        assertEquals(1, rp.page)
        assertEquals(100, rp.totalPages)
        assertEquals(false, rp.completed)
    }

    @Test
    fun `toReadProgress at the end is complete`() {
        val rp = mapper.toReadProgress(fraction = 1f)
        assertEquals(100, rp.page)
        assertEquals(100, rp.totalPages)
        assertEquals(true, rp.completed)
    }

    @Test
    fun `toReadProgress clamps shares outside 0 to 1`() {
        assertEquals(1, mapper.toReadProgress(fraction = -0.5f).page)
        assertEquals(100, mapper.toReadProgress(fraction = 1.5f).page)
    }

    @Test
    fun `resumeFraction uses the share when no anchor is present`() {
        assertEquals(0.30f, mapper.resumeFraction(anchor = null, fraction = 0.30f), 0.0001f)
        assertEquals(0.30f, mapper.resumeFraction(anchor = "", fraction = 0.30f), 0.0001f)
    }

    @Test
    fun `resumeFraction clamps the share to 0 to 1`() {
        assertEquals(0f, mapper.resumeFraction(anchor = null, fraction = -1f), 0.0001f)
        assertEquals(1f, mapper.resumeFraction(anchor = null, fraction = 2f), 0.0001f)
    }
}
