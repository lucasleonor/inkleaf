package com.inkleaf.app.ui.library

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit tests for [ArrangementEvenlyMinGap]: SpaceEvenly placement with a minimum gap that is
 * enforced in px (regression: the gap was previously compared in dp against px sizes, so at
 * density 3 the 4dp minimum collapsed to 4px instead of 12px).
 */
class ArrangementEvenlyMinGapTest {

    private fun density(value: Float): Density = object : Density {
        override val density: Float = value
        override val fontScale: Float = 1f
    }

    private fun placeLtr(d: Density, totalSize: Int, sizes: IntArray, minGapDp: Dp = 4.dp): IntArray {
        val arrangement = ArrangementEvenlyMinGap(minGapDp)
        val out = IntArray(sizes.size)
        with(d) {
            with(arrangement) {
                arrange(totalSize, sizes, LayoutDirection.Ltr, out)
            }
        }
        return out
    }

    @Test
    fun `exact fit keeps the minimum gap in px at density 3`() {
        // 3 cells of 344px in 1080px: free = 48px, even gap = 12px = 4dp at density 3
        val positions = placeLtr(density(3f), totalSize = 1080, sizes = intArrayOf(344, 344, 344))
        assertEquals(listOf(12, 368, 724), positions.toList())
    }

    @Test
    fun `extra space is distributed evenly, gaps never below the px minimum`() {
        // free = 168px -> even gap 42px
        val wide = placeLtr(density(3f), totalSize = 1200, sizes = intArrayOf(344, 344, 344))
        assertEquals(listOf(42, 428, 814), wide.toList())

        // Regression for the dp/px mix-up: free = 40px -> even gap would be 10px, but the
        // minimum 4dp at density 3 is 12px and must win.
        val tight = placeLtr(density(3f), totalSize = 1072, sizes = intArrayOf(344, 344, 344))
        val interItemGaps = (1 until tight.size).map { tight[it] - tight[it - 1] - 344 }
        assertTrue(interItemGaps.all { it >= 12 }, "inter-item gaps must be >= 12px, were $interItemGaps")
        assertTrue(tight.first() >= 12, "leading gap must be >= 12px")
    }

    @Test
    fun `rtl reverses the placement order`() {
        val arrangement = ArrangementEvenlyMinGap(4.dp)
        val out = IntArray(3)
        with(density(3f)) {
            with(arrangement) {
                arrange(1080, intArrayOf(344, 344, 344), LayoutDirection.Rtl, out)
            }
        }
        assertEquals(listOf(724, 368, 12), out.toList())
    }
}
