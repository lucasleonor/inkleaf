package com.inkleaf.app.ui.library.eink

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Calculates the grid layout for library items based on available dimensions.
 *
 * The portrait width (shorter side) anchors the cell size, which is then clamped
 * to ensure rows fit in any orientation without cropping.
 *
 * Portrait rendering stays pixel-identical to pre-feature behavior.
 * Landscape (and portrait in portrait orientation) uses dynamic column/row counts.
 *
 * @param portraitColumns Number of columns in portrait orientation (typically 3)
 * @param spacing The spacing between grid cells and outer edges
 */
internal class EInkLibraryGridCalculator(
    private val portraitColumns: Int = 3,
    private val spacing: Dp = 4.dp,
) {

    /**
     * Calculates layout metrics for a library grid.
     *
     * @param maxWidth The maximum available width constraint
     * @param maxHeight The maximum available height constraint
     * @param bottomInset Bottom inset for the SafeArea (navigation bar)
     * @return A [LibraryGridLayout] containing cellWidth, columns, and rows
     */
    internal fun calculate(maxWidth: Dp, maxHeight: Dp, bottomInset: Dp): LibraryGridLayout {
        // Portrait width is the shorter dimension
        val portraitWidth = minOf(maxWidth, maxHeight)
        
        // Ideal cell size based on portrait layout formula: (width - (n+1)*spacing) / n
        // idealCell = (portraitWidth - (portraitColumns + 1) * spacing) / portraitColumns
        val idealCellWidthValue = portraitWidth.value - (spacing.value * (portraitColumns + 1))
        val idealCell = if (idealCellWidthValue <= 0f) 0.dp else (idealCellWidthValue / portraitColumns).dp
        
        // Max cell size based on height constraint: available height for row must fit at 2:3 aspect
        // maxCell = (portraitWidth - bottomInset - spacing) / (3f / 2f)
        val rowMaxHeight = (portraitWidth - bottomInset - spacing) / (3f / 2f)
        val maxCell = minOf(idealCell, rowMaxHeight).coerceAtLeast(1.dp)
        
        // Fit as many columns as possible with the calculated cell width
        // columns = ((maxWidth - spacing) / (cellWidth + spacing)).toInt().coerceAtLeast(1)
        val columnsFit = ((maxWidth - spacing) / (maxCell + spacing)).toInt()
        val columns = maxOf(1, columnsFit)
        
        // Fit as many full rows as possible without cropping
        // rows = ((maxHeight - bottomInset - spacing) / (cellWidth * 1.5f + spacing)).toInt().coerceAtLeast(1)
        val rowHeight = maxCell * (3f / 2f) + spacing
        val rowsFit = ((maxHeight - bottomInset - spacing) / rowHeight).toInt()
        val rows = maxOf(1, rowsFit)
        
        return LibraryGridLayout(maxCell, columns, rows)
    }
}

/**
 * Width of a grid cell: available grid width minus column spacing, divided by
 * the number of columns. Minimum 1.dp to prevent calculation issues on extremely narrow displays.
 */
internal fun einkCellWidth(gridWidth: Dp, columns: Int, spacing: Dp): Dp =
    ((gridWidth - spacing * (columns - 1)) / columns).coerceAtLeast(1.dp)

/**
 * Number of rows that fit in the available height: tiles are 2:3 (height = width * 3/2),
 * plus spacing per row. Minimum 1 — an E-Ink page must never be empty.
 */
internal fun einkRowsForHeight(availableHeight: Dp, cellWidth: Dp, spacing: Dp): Int {
    val rowHeight = cellWidth * 3f / 2f + spacing
    if (rowHeight <= 0.dp) return 1
    return (availableHeight / rowHeight).toInt().coerceAtLeast(1)
}

/**
 * Number of columns in the E-Ink grid: at least [minColumns], but in landscape mode
 * enough to fit at least one 2:3 row in [availableHeight] — otherwise covers would be
 * cropped at the bottom (cell wider than maxCellWidth => row height > availableHeight).
 */
internal fun einkGridColumns(gridWidth: Dp, availableHeight: Dp, spacing: Dp, minColumns: Int): Int {
    val maxCellWidth = (availableHeight - spacing) / 1.5f
    if (maxCellWidth <= 0.dp) return minColumns
    var columns = minColumns
    while (columns < 10 && einkCellWidth(gridWidth, columns, spacing) > maxCellWidth) columns++
    return columns
}

/**
 * Layout descriptor returned by [EInkLibraryGridCalculator.calculate].
 * Contains the calculated cell width, column count, and row count for an E-Ink grid page.
 */
internal data class LibraryGridLayout(
    val cellWidth: Dp,
    val columns: Int,
    val rows: Int,
)
