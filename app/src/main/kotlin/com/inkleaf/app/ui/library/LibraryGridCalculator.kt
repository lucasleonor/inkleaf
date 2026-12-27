package com.inkleaf.app.ui.library

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Calculates the grid layout for library items based on available dimensions.
 *
 * The portrait width (shorter side) anchors the cell size, which is then clamped
 * to ensure rows fit in any orientation without cropping.
 *
 * Portrait rendering stays bit-identical to pre-feature behavior at zoom = 1f.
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
     * - At zoom = 1f the result is bit-identical to today (idealCell <= rowMaxHeight and
     *   <= maxWidth - spacing in all tested cases).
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
        // +0.001f tolerance (dp level, unlike the px-level 0.01f in FixedSizeMinGap): at an exact
        // fit the float division can land a hair below the integer (e.g. 2.9999998) and truncate
        // one row/column away
        val rowsFit = ((maxHeight - bottomInset - minSpacing) / rowHeight + 0.001f).toInt()
        val rows = maxOf(1, rowsFit)
        return rows
    }

    /** @return max number of columns that can fit, without cropping, in the space available */
    private fun numFullColumns(
        maxWidth: Dp,
        cellWidth: Dp
    ): Int {
        val columnsFit = ((maxWidth - minSpacing) / (cellWidth + minSpacing) + 0.001f).toInt()
        return maxOf(1, columnsFit)
    }

    private fun idealCellWidth(portraitWidth: Dp): Dp {
        // Degenerate narrow screen: even the minimum gaps alone don't fit -> 0 cell, clamped
        // to 1.dp by the caller so the grid never disappears
        if (totalMinSpacing >= portraitWidth.value) return 0.dp

        return ((portraitWidth.value - totalMinSpacing) / idealNumColumns).dp
    }
    companion object {
        val SPACING = 4.dp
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
