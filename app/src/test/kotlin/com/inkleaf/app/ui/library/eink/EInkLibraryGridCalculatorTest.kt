package com.inkleaf.app.ui.library.eink

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit tests for the E-Ink page geometry of the library (#21): page size is derived from the
 * available height (2:3 tiles), ensuring that all rows of a page are visible and usable on every
 * display — a fixed 3×6 grid would be too tall on most screens.
 */
class EInkLibraryGridCalculatorTest {

    private val columns = 3
    private val spacing = 4.dp

    /** Total height of a grid with [rows] rows of 2:3 tiles plus row spacing. */
    private fun gridHeight(rows: Int, cellWidth: Dp): Dp =
        cellWidth * (rows * 3f / 2f) + spacing * (rows - 1)

    @Test
    fun `Phone portrait - only as many rows as fit the height`() {
        // 360dp wide screen, 640dp available height, 8dp horizontal pager inset.
        val cellWidth = einkCellWidth(360.dp - 8.dp, columns, spacing)
        val rows = einkRowsForHeight(640.dp, cellWidth, spacing)

        // 6 rows (old fixed 18 cells) do not fit: 6 rows need ~1052dp > 640dp.
        assertTrue(gridHeight(6, cellWidth) > 640.dp, "Assumption: 6 rows do not fit in 640dp")
        assertEquals(3, rows)
        assertTrue(gridHeight(rows, cellWidth) <= 640.dp, "all rows of the page fit in the height")
    }

    @Test
    fun `10-inch E-Ink tablet - 6 rows do not fit, page is calculated smaller`() {
        // ~560dp wide, 800dp usable height.
        val cellWidth = einkCellWidth(560.dp - 8.dp, columns, spacing)
        val rows = einkRowsForHeight(800.dp, cellWidth, spacing)

        assertTrue(gridHeight(6, cellWidth) > 800.dp, "Assumption: 6 rows do not fit in 800dp")
        assertEquals(2, rows)
        assertTrue(gridHeight(rows, cellWidth) <= 800.dp)
    }

    @Test
    fun `Landscape phone - more columns so no row is cropped`() {
        // Phone landscape: 640dp wide, 300dp usable height. Fixed 3 columns -> cell 208dp ->
        // row 316dp > 300dp: covers would be cropped at the bottom (regression #34).
        val gridWidth = 640.dp - 8.dp
        val availableHeight = 300.dp
        val fixedCell = einkCellWidth(gridWidth, columns, spacing)
        assertTrue(gridHeight(1, fixedCell) > availableHeight, "Assumption: no row fits with fixed 3 columns")

        val cols = einkGridColumns(gridWidth, availableHeight, spacing, columns)
        assertTrue(cols > columns, "landscape must have more than 3 columns")
        val cellWidth = einkCellWidth(gridWidth, cols, spacing)
        val rows = einkRowsForHeight(availableHeight, cellWidth, spacing)

        assertTrue(rows >= 1)
        assertTrue(gridHeight(rows, cellWidth) <= availableHeight, "page must not be cropped in landscape")
    }

    @Test
    fun `Portrait - column count remains at minimum`() {
        assertEquals(3, einkGridColumns(360.dp - 8.dp, 640.dp, spacing, columns))
        assertEquals(3, einkGridColumns(560.dp - 8.dp, 800.dp, spacing, columns))
    }

    @Test
    fun `Tablet landscape - page is calculated to be fully visible`() {
        // 10-inch landscape: 1200dp wide, 700dp usable. Fixed 3 columns -> row ~599dp < 700dp, fits;
        // the column count must still not drop below the minimum.
        val gridWidth = 1200.dp - 8.dp
        val availableHeight = 700.dp
        val cols = einkGridColumns(gridWidth, availableHeight, spacing, columns)
        val cellWidth = einkCellWidth(gridWidth, cols, spacing)
        val rows = einkRowsForHeight(availableHeight, cellWidth, spacing)
        assertTrue(gridHeight(rows, cellWidth) <= availableHeight)
    }

    @Test
    fun `very small height yields at least one row`() {
        val cellWidth = einkCellWidth(360.dp - 8.dp, columns, spacing)

        assertEquals(1, einkRowsForHeight(10.dp, cellWidth, spacing))
        assertEquals(1, einkRowsForHeight(0.dp, cellWidth, spacing))
    }

    @Test
    fun `all items land on visible pages`() {
        // 18 series on a phone: every chunked page must fit in the height.
        val availableHeight = 640.dp
        val cellWidth = einkCellWidth(360.dp - 8.dp, columns, spacing)
        val rows = einkRowsForHeight(availableHeight, cellWidth, spacing)
        val pageCells = rows * columns
        val series = (1..18).map { "s$it" }

        val pages = series.chunked(pageCells)

        assertTrue(pages.all { it.size <= pageCells })
        assertEquals(18, pages.flatten().size)
        assertTrue(gridHeight(rows, cellWidth) <= availableHeight)
    }

    @Test
    fun `cell width accounts for column spacing`() {
        // (352dp - 2 * 4dp) / 3 = 114.67dp — without spacing it would be 117.33dp.
        val cellWidth = einkCellWidth(352.dp, columns, spacing)
        assertEquals(344.dp / 3, cellWidth)
        assertTrue(einkCellWidth(2.dp, columns, spacing) >= 1.dp, "cell width must never be <= 0")
    }

    // --- Restructure 2026-12-26 (R10/D8): uniform geometry via LibraryGridCalculator ---

    @Test
    fun `Portrait 360x640 - parity - cell 344dp divided by 3, 3 columns, remaining four 4dp gaps`() {
        // portraitWidth = min(360dp, 640dp) = 360dp; idealCell = (360dp - 4*4dp)/3 = 344dp/3;
        // maxCell = (360dp - 0 - 4dp)/1.5 > idealCell -> no clamping.
        val layout = EInkLibraryGridCalculator().calculate(360.dp, 640.dp, 0.dp)

        assertEquals(344.dp / 3, layout.cellWidth)
        assertEquals(3, layout.columns)
        // 3 cells + 4 gaps (including both margins) exactly fill the width.
        assertEquals(360.dp, layout.cellWidth * layout.columns + spacing * (layout.columns + 1))
        assertEquals(3, layout.rows)
    }

    @Test
    fun `Landscape 640x360 - maximum columns with exact portrait cell and 4dp minimum spacing`() {
        // portraitWidth = min(640dp, 360dp) = 360dp -> cell stays 344dp/3.
        val layout = EInkLibraryGridCalculator().calculate(640.dp, 360.dp, 0.dp)

        assertEquals(344.dp / 3, layout.cellWidth)
        // floor((640dp - 4dp) / (cell + 4dp)) = 5 columns.
        assertEquals(5, layout.columns)
        // all columns plus minimum gaps fit the width (no partially visible tile) ...
        assertTrue(layout.cellWidth * layout.columns + spacing * (layout.columns + 1) <= 640.dp)
        // ... and one more column would no longer fit (maximum).
        assertTrue(layout.cellWidth * (layout.columns + 1) + spacing * (layout.columns + 2) > 640.dp)
    }

    @Test
    fun `Large bottom inset clamps the cell - row plus 4dp fits, otherwise it would be cropped`() {
        // Landscape 640dp wide, 150dp tall, but 100dp bottom inset -> 50dp height available.
        // portraitWidth = min(640dp, 150dp) = 150dp: idealCell = (150dp - 4*4dp)/3 = 134dp/3,
        // maxCell = (150dp - 100dp - 4dp)/1.5 = 46dp/1.5 < idealCell -> clamping engages.
        val bottomInset = 100.dp
        val layout = EInkLibraryGridCalculator().calculate(640.dp, 150.dp, bottomInset)

        assertEquals(46.dp / 1.5f, layout.cellWidth)
        assertTrue(layout.cellWidth < 134.dp / 3, "cell smaller than idealCell: clamping engages")
        // one complete 2:3 row plus 4dp gap fits the available height (R5: no crop) ...
        assertTrue(layout.cellWidth * 1.5f + spacing <= 150.dp - bottomInset)
        // ... the unclamped cell would have cropped the row instead.
        assertTrue(134.dp / 3 * 1.5f + spacing > 150.dp - bottomInset)
    }

    @Test
    fun `Rows only fully with minimum spacing - portrait 360x640 and landscape 640x360`() {
        val portrait = EInkLibraryGridCalculator().calculate(360.dp, 640.dp, 0.dp)
        val landscape = EInkLibraryGridCalculator().calculate(640.dp, 360.dp, 0.dp)

        for ((maxHeight, layout) in listOf(640.dp to portrait, 360.dp to landscape)) {
            val availableHeight = maxHeight // bottomInset = 0.dp
            val rowHeight = layout.cellWidth * 1.5f + spacing

            assertTrue(rowHeight * layout.rows + spacing <= availableHeight, "Height $maxHeight: all rows of the page fit")
            assertTrue(rowHeight * (layout.rows + 1) + spacing > availableHeight, "Height $maxHeight: one more row would be cropped (maximum)")
        }
        assertEquals(3, portrait.rows)
        assertEquals(2, landscape.rows)
    }

    @Test
    fun `Rotation - portrait 360x640 and landscape 640x360 produce the same cell width`() {
        // portraitWidth = min(w, h) in both orientations is 360dp -> exactly the same tile (R6/R10).
        val portrait = EInkLibraryGridCalculator().calculate(360.dp, 640.dp, 0.dp)
        val landscape = EInkLibraryGridCalculator().calculate(640.dp, 360.dp, 0.dp)

        assertEquals(portrait.cellWidth, landscape.cellWidth)
        assertEquals(344.dp / 3, landscape.cellWidth)
    }

    @Test
    fun `Degenerate - very narrow width yields at least 1dp cell, one column, one row`() {
        val layout = EInkLibraryGridCalculator().calculate(2.dp, 640.dp, 0.dp)

        assertEquals(1.dp, layout.cellWidth)
        assertEquals(1, layout.columns)
        assertTrue(layout.rows >= 1)

        val zero = EInkLibraryGridCalculator().calculate(0.dp, 0.dp, 0.dp)
        assertEquals(1.dp, zero.cellWidth)
        assertEquals(1, zero.columns)
        assertEquals(1, zero.rows)
    }

    @Test
    fun `zoom = 1f parity - 360x640 returns expected cell, 3 cols, 3 rows`() {
        val layout = EInkLibraryGridCalculator().calculate(360.dp, 640.dp, 0.dp)

        assertEquals(344.dp / 3, layout.cellWidth)
        assertEquals(3, layout.columns)
        assertEquals(3, layout.rows)
        assertEquals(360.dp, layout.cellWidth * layout.columns + 4.dp * (layout.columns + 1))
    }

    @Test
    fun `zoom = 2f on 360x640 - cell doubled, one column and one row fit`() {
        val layout = EInkLibraryGridCalculator(portraitColumns = 3, spacing = 4.dp, zoom = 2f)
            .calculate(360.dp, 640.dp, 0.dp)

        // ideal = 344/3 dp ≈ 114.67dp; zoomedCell = 2 * ideal = 688/3 dp ≈ 229.33dp
        // rowMaxHeight = (360-4)/1.5 = 237.33dp; maxWidth-spacing = 356dp
        // min(zoomedCell, rowMaxHeight, maxWidth-spacing) = 688/3 dp (no clamp engages, zoomed > ideal)
        assertEquals(688.dp / 3, layout.cellWidth)
        // columns = floor((360-4) / (688/3 + 4)) = floor(356 / 233.33) = 1
        assertEquals(1, layout.columns)
        // rowHeight = 688/3*1.5 + 4 = 348dp; rows = floor((640-4)/348) = 1
        assertEquals(1, layout.rows)

        // No-crop invariants hold
        assertTrue(
            layout.cellWidth * layout.columns + 4.dp * (layout.columns + 1) <= 360.dp,
            "width fully contains tiles",
        )
        assertTrue(
            layout.cellWidth * (3f / 2f) + 4.dp * layout.rows <= 640.dp,
            "height allows a full 2:3 tile per row",
        )
        assertTrue(layout.columns >= 1 && layout.rows >= 1, "at least one column and one row")
    }

    @Test
    fun `zoom = 0_5f on 360x640 - more columns fit, invariants hold`() {
        val layout = EInkLibraryGridCalculator(portraitColumns = 3, spacing = 4.dp, zoom = 0.5f)
            .calculate(360.dp, 640.dp, 0.dp)

        // zoomedCell = 0.5 * ideal = 57.33dp, which allows more columns
        assertTrue(layout.cellWidth < 344.dp / 3, "cell smaller than ideal")
        assertTrue(layout.columns > 3, "more columns at lower zoom")

        // No-crop invariants
        assertTrue(
            layout.cellWidth * layout.columns + 4.dp * (layout.columns + 1) <= 360.dp,
            "width fully contains tiles",
        )
        assertTrue(layout.rows >= 3, "many rows fit at small cell height")
    }

    @Test
    fun `zoom = 2f on 160x640 - one column, four rows, cell never disappears`() {
        // portraitWidth=160, ideal=(160-16)/3=48dp, zoomed=96dp, rowMaxHeight=(160-4)/1.5=104dp, width-clamp=156dp
        // cell=96dp; columns = floor((160-4)/(96+4)) = 1
        // rowHeight = 96*1.5+4 = 148dp; rows = floor((640-4)/148) = 4
        val layout = EInkLibraryGridCalculator(portraitColumns = 3, spacing = 4.dp, zoom = 2f)
            .calculate(160.dp, 640.dp, 0.dp)

        assertEquals(96.dp, layout.cellWidth)
        assertEquals(1, layout.columns)
        assertEquals(4, layout.rows)
        assertTrue(layout.cellWidth >= 1.dp, "cell never disappears")
        
        // Height invariant preserved
        assertTrue(
            layout.cellWidth * (3f / 2f) + 4.dp * layout.rows <= 640.dp,
            "full tile fits the height",
        )
    }
}
