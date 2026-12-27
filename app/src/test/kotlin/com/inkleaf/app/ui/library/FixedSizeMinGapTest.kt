package com.inkleaf.app.ui.library

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit tests for [FixedSizeMinGap]: cell count and size in px. The cell size mirrors what
 * [LibraryGridCalculator] produces (ideal minus [LibraryGridCalculator.CELL_SIZE_SAFETY_MARGIN]),
 * which is what keeps an exact fit from truncating one column after the dp-to-px conversion
 * (regression: 390dp at density 2.75 used to show 2 columns instead of 3).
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
    fun `390dp at density 2_75 - safety margin keeps the third column`() {
        // 390dp * 2.75 = 1072.5 -> 1072/1073px available. Cell dp = (390-16)/3 - margin = 123.667dp
        // -> 340.08px at density 2.75, gap = 11px; (1072-11)/(340.08+11) = 3.02 -> 3 columns.
        val d = density(2.75f)
        val cellDp = (390.dp - 4.dp * 4) / 3 - LibraryGridCalculator.CELL_SIZE_SAFETY_MARGIN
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
        // 360dp at density 3 -> 1080px; cell = (344/3 - margin)dp = 113.667dp -> 341px; gap = 12px
        // count = floor(1068/353) = 3, no shrink needed
        val d = density(3f)
        val cellDp = (360.dp - 4.dp * 4) / 3 - LibraryGridCalculator.CELL_SIZE_SAFETY_MARGIN
        val sizes = cellSizes(d, FixedSizeMinGap(cellDp, 4.dp), 1080, spacing = 12)
        assertEquals(listOf(341, 341, 341), sizes)
    }

    @Test
    fun `more room allows more columns, cells stay at requested size`() {
        // 640dp at density 3 -> 1920px; cell 341px, gap 12px -> floor(1908/353) = 5
        val d = density(3f)
        val cellDp = (360.dp - 4.dp * 4) / 3 - LibraryGridCalculator.CELL_SIZE_SAFETY_MARGIN
        val sizes = cellSizes(d, FixedSizeMinGap(cellDp, 4.dp), 1920, spacing = 12)
        assertEquals(5, sizes.size)
        assertTrue(sizes.all { it == 341 })
    }

    @Test
    fun `zero or negative available size still yields one cell`() {
        val sizes = cellSizes(density(2f), FixedSizeMinGap(100.dp, 4.dp), 0, spacing = 0)
        assertEquals(1, sizes.size)
        assertTrue(sizes[0] >= 1)
    }
}
