package com.inkleaf.app.ui.library

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp

/**
 * FixedSizeMinGap is a [androidx.compose.foundation.lazy.grid.GridCells] implementation that guarantees GridCells.FixedSize behavior while maintaining
 * a minimum px-gap between items. Unlike the stock [FixedSize], which under
 * [androidx.compose.foundation.layout.Arrangement.SpaceEvenly] assigns spacing=0 and computes floor(width/size), this variant
 * ensures that gaps never fall below the provided minGap value.
 *
 * It is stable (matching equals/hashCode on size+minGap) so it can be used as a remember key.
 * The count formula mirrors Compose's own FixedSize behavior when used with SpaceEvenly:
 *   count = max(1, floor((availablePx - minGapPx) / (sizePx + minGapPx)))
 * A small sub-pixel tolerance is added to the count: the cell size is derived in dp as an exact
 * fit ((availableDp - (n+1)*gapDp) / n), and the dp-to-px conversion can round up enough to make
 * the exact count truncate to n-1. Cells are then shrunk by at most a pixel so that
 * count cells plus count+1 gaps always fit without cropping.
 */
internal class FixedSizeMinGap(
    private val size: Dp,
    private val minGap: Dp,
) : GridCells {

    override fun Density.calculateCrossAxisCellSizes(
        availableSize: Int,
        spacing: Int,
    ): List<Int> {
        // Ensure spacing >= minGap to uphold the minimum gap invariant
        val gap = maxOf(minGap.toPx(), spacing.toFloat()).toInt()
        val cellPx = size.toPx()
        if (availableSize <= 0) return List(1) { cellPx.toInt().coerceAtLeast(1) }
        // Count of cells that fit with at least the minimum gap. The +0.01f tolerance is in count
        // units and covers the dp-to-px rounding of an exact fit (up to a few px at high density,
        // i.e. 0.01 * (cell+gap) px) — far below what a real additional column would need.
        val count = maxOf(1, ((availableSize - gap) / (cellPx + gap) + 0.01f).toInt())
        // Shrink cells (never grow) so count cells + count+1 gaps fit exactly, no cropping
        val fitCellPx = ((availableSize - (count + 1) * gap).toFloat() / count).toInt()
            .coerceAtMost(cellPx.toInt())
            .coerceAtLeast(1)
        return List(count) { fitCellPx }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FixedSizeMinGap) return false
        return size == other.size && minGap == other.minGap
    }

    override fun hashCode(): Int =
        31 * size.hashCode() + minGap.hashCode()
}
