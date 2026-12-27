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
 * The formula mirrors Compose's own FixedSize behavior when used with SpaceEvenly:
 *   count = max(1, floor((availablePx - minGapPx) / (sizePx + minGapPx)))
 * and renders every cell exactly `sizePx` large.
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
        // Count of cells that fit with at least the minimum gap
        val count = if (availableSize <= 0) 1 else maxOf(1, ((availableSize - gap) / (cellPx + gap)).toInt())
        return List(count) { cellPx.toInt() }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FixedSizeMinGap) return false
        return size == other.size && minGap == other.minGap
    }

    override fun hashCode(): Int =
        31 * size.hashCode() + minGap.hashCode()
}
