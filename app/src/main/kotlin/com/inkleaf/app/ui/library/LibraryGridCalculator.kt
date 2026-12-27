package com.inkleaf.app.ui.library

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Calculates the grid layout for library items based on available dimensions.
 *
 * The portrait width (shorter side) anchors the cell size, which is then clamped
 * to ensure rows fit in any orientation without cropping.
 *
 * At zoom = 1f the portrait cell is the exact 3-column fit minus [CELL_SIZE_SAFETY_MARGIN].
 * Landscape (and portrait in portrait orientation) uses dynamic column/row counts.
 *
 * @param idealNumColumns Number of columns in portrait orientation (typically 3)
 * @param minSpacing The minimum spacing between grid cells and outer edges
 * @param zoom Multiplier for the cell size (default 1f = no zoom)
 */
internal class LibraryGridCalculator(
    private val idealNumColumns: Int = 3,
    private val minSpacing: Dp = SPACING,
    private val zoom: Float = 1f,
) {
    val totalMinSpacing = minSpacing.value * (idealNumColumns + 1)

    /**
     * Calculates layout metrics for a library grid.
     * A zoom multiplier is applied to the ideal portrait-derived cell size. The resulting
     * cell is clamped to guarantee at least one full tile fits height AND width without cropping.
     * 
     * - At zoom = 1f no clamp engages (idealCell <= rowMaxHeight and <= maxWidth - spacing
     *   in all tested cases); the cell is the ideal size minus [CELL_SIZE_SAFETY_MARGIN].
     * - zoom > 1f reduces columns/rows while keeping tiles fully visible.
     * - zoom < 1f increases columns (and total items per page).
     * 
     * @param maxWidth The maximum available width constraint
     * @param maxHeight The maximum available height constraint
     * @param bottomInset Bottom inset for the SafeArea (navigation bar)
     * @return A [LibraryGridLayout] containing cellWidth, columns, and rows
     */
    internal fun calculate(maxWidth: Dp, maxHeight: Dp, bottomInset: Dp): LibraryGridLayout {
        val smallestDimension = minOf(maxWidth, maxHeight)
        val idealCellWidth = idealCellWidth(smallestDimension)

        // Max allowed cell size based on height constraint: available height for row must fit at 2:3 aspect ratio
        val rowMaxHeight = (smallestDimension - bottomInset - minSpacing) / (3f / 2f)

        // Apply zoom multiplier and clamp to guarantees: a cell always fits height AND width
        val targetCellWidth = idealCellWidth * zoom
        val cellWidth = minOf(targetCellWidth, rowMaxHeight, maxWidth - minSpacing).coerceAtLeast(1.dp)

        return LibraryGridLayout(
            cellWidth = cellWidth,
            columns = numFullColumns(maxWidth, cellWidth),
            rows = numFullRows(cellWidth, maxHeight, bottomInset),
        )
    }

    /** @return max number of rows that can fit, without cropping, in the space available */
    private fun numFullRows(
        cellWidth: Dp,
        maxHeight: Dp,
        bottomInset: Dp
    ): Int {
        val rowHeight = cellWidth * (3f / 2f) + minSpacing
        val rowsFit = ((maxHeight - bottomInset - minSpacing) / rowHeight).toInt()
        val rows = maxOf(1, rowsFit)
        return rows
    }

    /** @return max number of columns that can fit, without cropping, in the space available */
    private fun numFullColumns(
        maxWidth: Dp,
        cellWidth: Dp
    ): Int {
        val columnsFit = ((maxWidth - minSpacing) / (cellWidth + minSpacing)).toInt()
        return maxOf(1, columnsFit)
    }

    private fun idealCellWidth(portraitWidth: Dp): Dp {
        // Degenerate narrow screen: even the minimum gaps alone don't fit -> 0 cell, clamped
        // to 1.dp by the caller so the grid never disappears
        if (totalMinSpacing >= portraitWidth.value) return 0.dp

        val ideal = (portraitWidth.value - totalMinSpacing) / idealNumColumns - CELL_SIZE_SAFETY_MARGIN.value
        return maxOf(0f, ideal).dp
    }
    companion object {
        val SPACING = 4.dp

        /**
         * Safety margin subtracted from the ideal cell width. The ideal cell is an exact fit
         * for [LibraryGridCalculator]'s ideal column count, so dp→px rounding when rendering can
         * make the px-level count land a hair below the integer (2.9999… → 2) and drop a column.
         * Shaving the cell by this margin creates real headroom instead of forcing a numeric
         * tolerance into the row/column count formulas.
         *
         * 1.dp rather than 0.5.dp: at the lowest common density (2.0) it still adds 2px of
         * headroom, above the ≤ ~1.5px worst-case px rounding of cell+gap; 0.5.dp would only be
         * safe up to density 2. On a ~114dp tile, 1.dp is under 1% — invisible.
         */
        val CELL_SIZE_SAFETY_MARGIN = 1.dp
    }
}

/**
 * Layout descriptor returned by [LibraryGridCalculator.calculate].
 * Contains the calculated cell width, column count, and row count for an E-Ink grid page.
 */
internal data class LibraryGridLayout(
    val cellWidth: Dp,
    val columns: Int,
    val rows: Int,
)
