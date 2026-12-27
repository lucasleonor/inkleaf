package com.inkleaf.app.ui.library

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit tests for the E-Ink page geometry of the library (#21): page size is derived from the
 * available height (2:3 tiles), ensuring that all rows of a page are visible and usable on every
 * display — a fixed 3×6 grid would be too tall on most screens.
 */
class LibraryGridCalculatorTest {
    private val spacing = 4.dp
    private val margin = LibraryGridCalculator.CELL_SIZE_SAFETY_MARGIN

    // --- Restructure 2026-12-26 (R10/D8): uniform geometry via LibraryGridCalculator ---

    @Test
    fun `Portrait 360x640 - parity - cell 344dp divided by 3, 3 columns, remaining four 4dp gaps`() {
        // portraitWidth = min(360dp, 640dp) = 360dp; idealCell = (360dp - 4*4dp)/3 - margin;
        // maxCell = (360dp - 0 - 4dp)/1.5 > idealCell -> no clamping.
        val layout = LibraryGridCalculator().calculate(360.dp, 640.dp, 0.dp)

        assertEquals(344.dp / 3 - margin, layout.cellWidth)
        assertEquals(3, layout.columns)
        // 3 cells + 4 gaps (including both margins) fit the width, with the margin to spare.
        assertTrue(layout.cellWidth * layout.columns + spacing * (layout.columns + 1) <= 360.dp)
        assertEquals(3, layout.rows)
    }

    @Test
    fun `Landscape 640x360 - maximum columns with exact portrait cell and 4dp minimum spacing`() {
        // portraitWidth = min(640dp, 360dp) = 360dp -> cell stays 344dp/3 - margin.
        val layout = LibraryGridCalculator().calculate(640.dp, 360.dp, 0.dp)

        assertEquals(344.dp / 3 - margin, layout.cellWidth)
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
        // portraitWidth = min(640dp, 150dp) = 150dp: idealCell = (150dp - 4*4dp)/3 - margin,
        // maxCell = (150dp - 100dp - 4dp)/1.5 = 46dp/1.5 < idealCell -> clamping engages.
        val bottomInset = 100.dp
        val layout = LibraryGridCalculator().calculate(640.dp, 150.dp, bottomInset)

        assertEquals(46.dp / 1.5f, layout.cellWidth)
        assertTrue(layout.cellWidth < 134.dp / 3, "cell smaller than idealCell: clamping engages")
        // one complete 2:3 row plus 4dp gap fits the available height (R5: no crop) ...
        assertTrue(layout.cellWidth * 1.5f + spacing <= 150.dp - bottomInset)
        // ... the unclamped cell would have cropped the row instead.
        assertTrue(134.dp / 3 * 1.5f + spacing > 150.dp - bottomInset)
    }

    @Test
    fun `Rows only fully with minimum spacing - portrait 360x640 and landscape 640x360`() {
        val portrait = LibraryGridCalculator().calculate(360.dp, 640.dp, 0.dp)
        val landscape = LibraryGridCalculator().calculate(640.dp, 360.dp, 0.dp)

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
        val portrait = LibraryGridCalculator().calculate(360.dp, 640.dp, 0.dp)
        val landscape = LibraryGridCalculator().calculate(640.dp, 360.dp, 0.dp)

        assertEquals(portrait.cellWidth, landscape.cellWidth)
        assertEquals(344.dp / 3 - margin, landscape.cellWidth)
    }

    @Test
    fun `Degenerate - very narrow width yields at least 1dp cell, one column, one row`() {
        val layout = LibraryGridCalculator().calculate(2.dp, 640.dp, 0.dp)

        assertEquals(1.dp, layout.cellWidth)
        assertEquals(1, layout.columns)
        assertTrue(layout.rows >= 1)

        val zero = LibraryGridCalculator().calculate(0.dp, 0.dp, 0.dp)
        assertEquals(1.dp, zero.cellWidth)
        assertEquals(1, zero.columns)
        assertEquals(1, zero.rows)
    }

    @Test
    fun `zoom = 1f parity - 360x640 returns expected cell, 3 cols, 3 rows`() {
        val layout = LibraryGridCalculator().calculate(360.dp, 640.dp, 0.dp)

        assertEquals(344.dp / 3 - margin, layout.cellWidth)
        assertEquals(3, layout.columns)
        assertEquals(3, layout.rows)
        assertTrue(layout.cellWidth * layout.columns + 4.dp * (layout.columns + 1) <= 360.dp)
    }

    @Test
    fun `zoom = 2f on 360x640 - cell doubled, one column and one row fit`() {
        val layout = LibraryGridCalculator(idealNumColumns = 3, minSpacing = 4.dp, zoom = 2f)
            .calculate(360.dp, 640.dp, 0.dp)

        // ideal = 344/3 - margin ≈ 113.67dp; zoomedCell = 2 * ideal ≈ 227.33dp
        // rowMaxHeight = (360-4)/1.5 = 237.33dp; maxWidth-spacing = 356dp
        // min(zoomedCell, rowMaxHeight, maxWidth-spacing) = 2 * ideal (no clamp engages)
        assertEquals((344.dp / 3 - margin) * 2f, layout.cellWidth)
        // columns = floor((360-4) / (227.33 + 4)) = 1
        assertEquals(1, layout.columns)
        // rowHeight = 227.33*1.5 + 4 = 345dp; rows = floor((640-4)/345) = 1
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
        val layout = LibraryGridCalculator(idealNumColumns = 3, minSpacing = 4.dp, zoom = 0.5f)
            .calculate(360.dp, 640.dp, 0.dp)

        // zoomedCell = 0.5 * (344/3 - margin) ≈ 56.83dp, which allows more columns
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
        // portraitWidth=160, ideal=(160-16)/3 - margin = 47dp, zoomed=94dp, rowMaxHeight=(160-4)/1.5=104dp, width-clamp=156dp
        // cell=94dp; columns = floor((160-4)/(94+4)) = 1
        // rowHeight = 94*1.5+4 = 145dp; rows = floor((640-4)/145) = 4
        val layout = LibraryGridCalculator(idealNumColumns = 3, minSpacing = 4.dp, zoom = 2f)
            .calculate(160.dp, 640.dp, 0.dp)

        assertEquals((48.dp - margin) * 2f, layout.cellWidth)
        assertEquals(1, layout.columns)
        assertEquals(4, layout.rows)
        assertTrue(layout.cellWidth >= 1.dp, "cell never disappears")

        // Height invariant preserved
        assertTrue(
            layout.cellWidth * (3f / 2f) + 4.dp * layout.rows <= 640.dp,
            "full tile fits the height",
        )
    }

    @Test
    fun `zoom = 1f portrait - ideal column count survives px rounding on any width`() {
        // Regression: the ideal cell used to be an exact fit for idealNumColumns columns, so
        // dp->px rounding could truncate the count to n-1. CELL_SIZE_SAFETY_MARGIN now provides
        // the headroom, with no tolerance in the count formula.
        for (width in listOf(320.dp, 360.dp, 390.dp, 393.dp, 412.dp, 540.dp, 600.dp, 800.dp)) {
            val layout = LibraryGridCalculator().calculate(width, 640.dp, 0.dp)
            assertEquals(3, layout.columns, "width $width must fit 3 columns at zoom = 1f")
            assertTrue(
                layout.cellWidth * layout.columns + spacing * (layout.columns + 1) <= width,
                "width $width fully contains tiles",
            )
        }
    }
}
