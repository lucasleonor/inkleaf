package com.inkleaf.app.ui.library

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit-Tests für die E-Ink-Seitengeometrie der Bibliothek (#21): Die Seitengröße wird aus der
 * verfügbaren Höhe abgeleitet (2:3-Kacheln), damit auf jedem Display alle Reihen einer Seite
 * sichtbar und bedienbar bleiben — ein fix 3x6-Raster wäre auf den meisten Screens zu hoch.
 */
class LibraryEinkGridTest {

    private val columns = 3
    private val spacing = 4.dp

    /** Gesamthöhe eines Rasters mit [rows] Reihen à 2:3-Kacheln plus Reihenabstände. */
    private fun gridHeight(rows: Int, cellWidth: Dp): Dp =
        cellWidth * (rows * 3f / 2f) + spacing * (rows - 1)

    @Test
    fun `Telefon portrait - nur so viele Reihen wie in die Hoehe passen`() {
        // 360dp breiter Screen, 640dp verfügbare Höhe, 8dp horizontaler Pager-Rand.
        val cellWidth = einkCellWidth(360.dp - 8.dp, columns, spacing)
        val rows = einkRowsForHeight(640.dp, cellWidth, spacing)

        // 6 Reihen (alt fix 18 Zellen) passen nicht: 6 Reihen brauchen ~1052dp > 640dp.
        assertTrue(gridHeight(6, cellWidth) > 640.dp, "Annahme: 6 Reihen passen nicht auf 640dp")
        assertEquals(3, rows)
        assertTrue(gridHeight(rows, cellWidth) <= 640.dp, "alle Reihen der Seite passen in die Höhe")
    }

    @Test
    fun `10 Zoll E-Ink Tablet - 6 Reihen passen nicht, Seite wird kleiner gerechnet`() {
        // ~560dp breit, 800dp nutzbare Höhe.
        val cellWidth = einkCellWidth(560.dp - 8.dp, columns, spacing)
        val rows = einkRowsForHeight(800.dp, cellWidth, spacing)

        assertTrue(gridHeight(6, cellWidth) > 800.dp, "Annahme: 6 Reihen passen nicht auf 800dp")
        assertEquals(2, rows)
        assertTrue(gridHeight(rows, cellWidth) <= 800.dp)
    }

    @Test
    fun `Querformat Telefon - mehr Spalten, damit keine Reihe abgeschnitten wird`() {
        // Telefon quer: 640dp breit, 300dp nutzbare Höhe. Fix 3 Spalten -> Zelle 208dp ->
        // Reihe 316dp > 300dp: die Cover wären unten abgeschnitten (Regression #34).
        val gridWidth = 640.dp - 8.dp
        val availableHeight = 300.dp
        val fixedCell = einkCellWidth(gridWidth, columns, spacing)
        assertTrue(gridHeight(1, fixedCell) > availableHeight, "Annahme: bei fix 3 Spalten passt keine Reihe")

        val cols = einkGridColumns(gridWidth, availableHeight, spacing, columns)
        assertTrue(cols > columns, "im Querformat muessen es mehr als 3 Spalten sein")
        val cellWidth = einkCellWidth(gridWidth, cols, spacing)
        val rows = einkRowsForHeight(availableHeight, cellWidth, spacing)

        assertTrue(rows >= 1)
        assertTrue(gridHeight(rows, cellWidth) <= availableHeight, "Seite darf im Querformat nicht abgeschnitten sein")
    }

    @Test
    fun `Hochformat - Spaltenzahl bleibt beim Minimum`() {
        assertEquals(3, einkGridColumns(360.dp - 8.dp, 640.dp, spacing, columns))
        assertEquals(3, einkGridColumns(560.dp - 8.dp, 800.dp, spacing, columns))
    }

    @Test
    fun `Querformat Tablet - Seite wird komplett sichtbar gerechnet`() {
        // 10 Zoll quer: 1200dp breit, 700dp nutzbar. Fix 3 Spalten -> Reihe ~599dp < 700dp, passt;
        // die Spaltenzahl darf trotzdem nicht unter das Minimum fallen.
        val gridWidth = 1200.dp - 8.dp
        val availableHeight = 700.dp
        val cols = einkGridColumns(gridWidth, availableHeight, spacing, columns)
        val cellWidth = einkCellWidth(gridWidth, cols, spacing)
        val rows = einkRowsForHeight(availableHeight, cellWidth, spacing)
        assertTrue(gridHeight(rows, cellWidth) <= availableHeight)
    }

    @Test
    fun `sehr kleine Hoehe liefert mindestens eine Reihe`() {
        val cellWidth = einkCellWidth(360.dp - 8.dp, columns, spacing)

        assertEquals(1, einkRowsForHeight(10.dp, cellWidth, spacing))
        assertEquals(1, einkRowsForHeight(0.dp, cellWidth, spacing))
    }

    @Test
    fun `alle Elemente landen auf sichtbaren Seiten`() {
        // 18 Serien auf einem Telefon: jede gechunkte Seite muss in die Höhe passen.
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
    fun `Zellbreite beruecksichtigt Spalten-Zwischenraeume`() {
        // (352dp - 2 * 4dp) / 3 = 114.67dp — ohne Abstand kämen 117.33dp heraus.
        val cellWidth = einkCellWidth(352.dp, columns, spacing)
        assertEquals(344.dp / 3, cellWidth)
        assertTrue(einkCellWidth(2.dp, columns, spacing) >= 1.dp, "Zellbreite nie <= 0")
    }

    // --- Refactor 2026-12-26 (R10/D8, Task 5): einheitliche Geometrie via libraryGridLayout ---

    @Test
    fun `Portrait 360x640 - Paritaet - Zelle 344dp durch 3, 3 Spalten, Rest vier 4dp-Luecken`() {
        // portraitWidth = min(360dp, 640dp) = 360dp; idealCell = (360dp - 4*4dp)/3 = 344dp/3;
        // maxCell = (360dp - 0 - 4dp)/1.5 ist groesser -> keine Klemmung.
        val layout = libraryGridLayout(360.dp, 640.dp, 0.dp, spacing, columns)

        assertEquals(344.dp / 3, layout.cellWidth)
        assertEquals(3, layout.columns)
        // 3 Zellen + 4 Abstaende (inkl. beider Raender) fuellen die Breite exakt aus.
        assertEquals(360.dp, layout.cellWidth * layout.columns + spacing * (layout.columns + 1))
        assertEquals(3, layout.rows)
    }

    @Test
    fun `Querformat 640x360 - maximale Spalten bei exakter Portrait-Zelle und 4dp Mindestabstand`() {
        // portraitWidth = min(640dp, 360dp) = 360dp -> Zelle bleibt 344dp/3.
        val layout = libraryGridLayout(640.dp, 360.dp, 0.dp, spacing, columns)

        assertEquals(344.dp / 3, layout.cellWidth)
        // floor((640dp - 4dp) / (cell + 4dp)) = 5 Spalten.
        assertEquals(5, layout.columns)
        // alle Spalten plus Mindestabstaende passen in die Breite (keine teil sichtbare Kachel) ...
        assertTrue(layout.cellWidth * layout.columns + spacing * (layout.columns + 1) <= 640.dp)
        // ... und eine weitere Spalte wuerde nicht mehr passen (Maximalitaet).
        assertTrue(layout.cellWidth * (layout.columns + 1) + spacing * (layout.columns + 2) > 640.dp)
    }

    @Test
    fun `Grosses bottomInset klemmt die Zelle - Reihe plus 4dp passt, ungeklemmt wuerde sie croppen`() {
        // Querformat 640dp breit, 150dp hoch, aber 100dp bottomInset -> verfuegbar 50dp Hoehe.
        // portraitWidth = min(640dp, 150dp) = 150dp: idealCell = (150dp - 4*4dp)/3 = 134dp/3,
        // maxCell = (150dp - 100dp - 4dp)/1.5 = 46dp/1.5 < idealCell -> Klemmung greift.
        val bottomInset = 100.dp
        val layout = libraryGridLayout(640.dp, 150.dp, bottomInset, spacing, columns)

        assertEquals(46.dp / 1.5f, layout.cellWidth)
        assertTrue(layout.cellWidth < 134.dp / 3, "Zelle kleiner als idealCell: Klemmung greift")
        // eine komplette 2:3-Reihe plus 4dp Abstand passt in die verfuegbare Hoehe (R5: kein Crop) ...
        assertTrue(layout.cellWidth * 1.5f + spacing <= 150.dp - bottomInset)
        // ... die ungeklemmte Zelle haette die Reihe dagegen croppen lassen.
        assertTrue(134.dp / 3 * 1.5f + spacing > 150.dp - bottomInset)
    }

    @Test
    fun `Reihen nur vollstaendig mit Mindestabstand - Portrait 360x640 und Querformat 640x360`() {
        val portrait = libraryGridLayout(360.dp, 640.dp, 0.dp, spacing, columns)
        val landscape = libraryGridLayout(640.dp, 360.dp, 0.dp, spacing, columns)

        for ((maxHeight, layout) in listOf(640.dp to portrait, 360.dp to landscape)) {
            val availableHeight = maxHeight // bottomInset = 0.dp
            val rowHeight = layout.cellWidth * 1.5f + spacing

            assertTrue(rowHeight * layout.rows + spacing <= availableHeight, "Hoehe $maxHeight: alle Reihen der Seite passen")
            assertTrue(rowHeight * (layout.rows + 1) + spacing > availableHeight, "Hoehe $maxHeight: eine weitere Reihe wuerde croppen (Maximalitaet)")
        }
        assertEquals(3, portrait.rows)
        assertEquals(2, landscape.rows)
    }

    @Test
    fun `Rotation - Portrait 360x640 und Querformat 640x360 liefern dieselbe Zellbreite`() {
        // portraitWidth = min(w, h) ist in beiden Lagen 360dp -> exakt dieselbe Kachel (R6/R10).
        val portrait = libraryGridLayout(360.dp, 640.dp, 0.dp, spacing, columns)
        val landscape = libraryGridLayout(640.dp, 360.dp, 0.dp, spacing, columns)

        assertEquals(portrait.cellWidth, landscape.cellWidth)
        assertEquals(344.dp / 3, landscape.cellWidth)
    }

    @Test
    fun `Degeneriert - zu schmale Breite liefert mindestens 1dp Zelle, eine Spalte, eine Reihe`() {
        val layout = libraryGridLayout(2.dp, 640.dp, 0.dp, spacing, columns)

        assertEquals(1.dp, layout.cellWidth)
        assertEquals(1, layout.columns)
        assertTrue(layout.rows >= 1)

        val zero = libraryGridLayout(0.dp, 0.dp, 0.dp, spacing, columns)
        assertEquals(1.dp, zero.cellWidth)
        assertEquals(1, zero.columns)
        assertEquals(1, zero.rows)
    }
}
