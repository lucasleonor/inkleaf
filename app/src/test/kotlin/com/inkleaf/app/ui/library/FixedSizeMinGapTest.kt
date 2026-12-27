package com.inkleaf.app.ui.library

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit tests for [FixedSizeMinGap]: cell count and size in px, including the regression where an
 * exact dp-level fit (cell = (availableDp - (n+1)*gapDp) / n) lost one column after the dp-to-px
 * conversion rounded up (e.g. 390dp at density 2.75).
 */
class FixedSizeMinGapTest {

    private fun density(value: Float): Density = object : Density {
        override val density: Float = value
        override val fontScale: Float = 1f
    }

    private fun cellSizes(d: Density, cells: FixedSizeMinGap, availableSize: Int, spacing: Int): List<Int> =
        with(d) {
            with(cells) {
                calculateCrossAxisCellSizes(availableSize, spacing)
            }
        }

    @Test
    fun `390dp at density 2_75 - px rounding must not drop the third column`() {
        // 390dp * 2.75 = 1072.5 -> 1072/1073px available. Cell dp = (390-16)/3 = 124.667dp
        // -> 342.83px at density 2.75, gap = 11px; (1072-11)/(342.83+11) = 2.9986 truncates to 2
        // without the sub-pixel tolerance.
        val d = density(2.75f)
        val cellDp = (390.dp - 4.dp * 4) / 3
        for (available in intArrayOf(1072, 1073)) {
            val sizes = cellSizes(d, FixedSizeMinGap(cellDp, 4.dp), available, spacing = 11)
            assertEquals(3, sizes.size, "available=$available must fit 3 columns")
            assertTrue(sizes.all { it <= 343 }, "cells never grow beyond the requested size")
            // count cells + count+1 gaps fit without cropping
            assertTrue(sizes.sum() + 4 * 11 <= available, "available=$available fully contains cells and gaps")
        }
    }

    @Test
    fun `density 3 exact fit keeps full cell size`() {
        // 360dp at density 3 -> 1080px; cell = 344dp -> 344px; gap = 12px; count = 3, no shrink
        val d = density(3f)
        val cellDp = (360.dp - 4.dp * 4) / 3
        val sizes = cellSizes(d, FixedSizeMinGap(cellDp, 4.dp), 1080, spacing = 12)
        assertEquals(listOf(344, 344, 344), sizes)
    }

    @Test
    fun `more room allows more columns, cells stay at requested size`() {
        // 640dp at density 3 -> 1920px; cell 344px, gap 12px -> floor((1920-12)/356) = 5
        val d = density(3f)
        val cellDp = (360.dp - 4.dp * 4) / 3
        val sizes = cellSizes(d, FixedSizeMinGap(cellDp, 4.dp), 1920, spacing = 12)
        assertEquals(5, sizes.size)
        assertTrue(sizes.all { it == 344 })
    }

    @Test
    fun `zero or negative available size still yields one cell`() {
        val sizes = cellSizes(density(2f), FixedSizeMinGap(100.dp, 4.dp), 0, spacing = 0)
        assertEquals(1, sizes.size)
        assertTrue(sizes[0] >= 1)
    }
}
