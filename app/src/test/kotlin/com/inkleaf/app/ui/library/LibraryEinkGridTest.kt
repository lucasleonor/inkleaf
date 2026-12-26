package com.inkleaf.app.ui.library

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit-Tests für die E-Ink-Seitengeometrie der Bibliothek (#60): Das Preset legt fest, wie viele
 * Kacheln entlang der kurzen bzw. langen Geräteseite liegen (Hochformat: Spalten x Reihen,
 * Querformat: getauscht). Zellen füllen die Seite exakt aus — weder abgeschnittene Reihen noch
 * Leerraum am unteren Rand.
 */
class LibraryEinkGridTest {

    private val spacing = 4.dp

    /** Gesamthöhe eines Rasters mit [rows] Reihen à [cellHeight] plus Reihenabstände. */
    private fun gridHeight(rows: Int, cellHeight: Dp): Dp =
        cellHeight * rows + spacing * (rows - 1)

    @Test
    fun `Zellbreite beruecksichtigt Spalten-Zwischenraeume`() {
        // (352dp - 2 * 4dp) / 3 = 114.67dp — ohne Abstand kämen 117.33dp heraus.
        val cellWidth = einkCellWidth(352.dp, 3, spacing)
        assertEquals(344.dp / 3, cellWidth)
        assertTrue(einkCellWidth(2.dp, 3, spacing) >= 1.dp, "Zellbreite nie <= 0")
    }

    @Test
    fun `Zellhoehe fuellt die Seite exakt aus`() {
        // 640dp verfügbare Höhe, 5 Reihen: jede Zelle ist (640 - 4*4)/5 = 124.8dp hoch.
        val cellHeight = einkCellHeight(640.dp, 5, spacing)
        assertEquals((640.dp - spacing * 4) / 5, cellHeight)
        assertEquals(640.dp, gridHeight(5, cellHeight), "Preset-Reihen füllen die Höhe exakt")
    }

    @Test
    fun `zu viele Reihen werden angezeigt - Zellen schrumpfen statt abgeschnitten zu werden`() {
        // 8 Reihen auf 640dp: Zellen werden klein, aber alle 8 Reihen landen auf der Seite.
        val cellHeight = einkCellHeight(640.dp, 8, spacing)
        assertTrue(cellHeight > 0.dp)
        assertEquals(640.dp, gridHeight(8, cellHeight))
    }

    @Test
    fun `sehr kleine Hoehe liefert mindestens 1dp Zellhoehe`() {
        assertEquals(1.dp, einkCellHeight(10.dp, 8, spacing))
        assertEquals(1.dp, einkCellHeight(0.dp, 8, spacing))
    }

    @Test
    fun `Preset wird pro Geraeteseite aufgeloest`() {
        val preset = GridPreset(3, 5)
        assertEquals(3 to 5, preset.grid(isLandscape = false)) // Hochformat: 3 Spalten x 5 Reihen
        assertEquals(5 to 3, preset.grid(isLandscape = true))  // Querformat: getauscht
        assertEquals(3, preset.columns(isLandscape = false))
        assertEquals(5, preset.columns(isLandscape = true))
    }

    @Test
    fun `Preset-Parse liest gespeicherte Paare und faellt auf DEFAULT zurueck`() {
        assertEquals(GridPreset(3, 5), GridPreset.parse("3x5"))
        assertEquals(GridPreset(5, 4), GridPreset.parse("5x4"))
        assertEquals(GridPreset.DEFAULT, GridPreset.parse("kaputt"))
        assertEquals(GridPreset.DEFAULT, GridPreset.parse("3"))
        // Out-of-Range-Werte werden in den Slider-Bereich geklemmt.
        assertEquals(GridPreset(GridPreset.MIN_COLUMNS, GridPreset.MAX_COLUMNS), GridPreset.parse("1x99"))
    }

    @Test
    fun `alle Elemente landen auf vollstaendigen Seiten`() {
        val columns = 3
        val rows = 5
        val pageCells = rows * columns
        val series = (1..18).map { "s$it" }
        val pages = series.chunked(pageCells)

        assertTrue(pages.all { it.size <= pageCells })
        assertEquals(18, pages.flatten().size)
        assertEquals(2, pages.size)
    }
}
