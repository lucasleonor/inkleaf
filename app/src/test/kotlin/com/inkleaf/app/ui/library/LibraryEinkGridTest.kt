package com.inkleaf.app.ui.library

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Unit-Tests für die E-Ink-Seitengeometrie der Bibliothek (#21): Die Seitengröße wird aus der
 * verfügbaren Höhe abgeleitet (2:3-Kacheln), damit auf jedem Display alle Reihen einer Seite
 * sichtbar und bedienbar bleiben — ein fix 3x6-Raster wäre auf den meisten Screens zu hoch.
 */
class LibraryEinkGridTest {

    private val columns = 3
    private val spacing = 4.dp
    private val pagePadding = 8.dp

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

    // --- Querformat-Geometrie (Plan 2026-12-26, D3-D6): Kachelgroesse exakt aus dem Portrait ---

    @Test
    fun `Portrait-Zellbreite entspricht einkCellWidth ohne Pager-Rand`() {
        // 360dp portrait: (360dp - 8dp - 2*4dp) / 3 = 344dp/3 ≈ 114.67dp.
        val cell = portraitCellWidth(360.dp, pagePadding, columns, spacing)
        assertEquals(einkCellWidth(360.dp - pagePadding, columns, spacing), cell)
        assertEquals(344.dp / 3, cell)
    }

    @Test
    fun `Portrait-Zellbreite skaliert mit der Referenzbreite`() {
        // Kurze Seite 300dp (Querformat 640x300): (300dp - 8dp - 2*4dp) / 3 = 284dp/3 ≈ 94.67dp.
        assertEquals(284.dp / 3, portraitCellWidth(300.dp, pagePadding, columns, spacing))
        // 10 Zoll portrait: (560dp - 8dp - 2*4dp) / 3 = 544dp/3.
        assertEquals(544.dp / 3, portraitCellWidth(560.dp, pagePadding, columns, spacing))
    }

    @Test
    fun `Querformat Telefon 360x640 - maximale Spalten bei exakter Portrait-Zelle`() {
        // Portrait-Zelle 344dp/3 ≈ 114.67dp; quer ist die Grid-Breite 640dp (Pager-Rand faellt weg, D4):
        // floor(640 / 114.67) = 5 Spalten.
        val cell = portraitCellWidth(360.dp, pagePadding, columns, spacing)
        val gridWidth = 640.dp
        val cols = landscapeColumnsForCell(gridWidth, cell)

        assertEquals(5, cols)
        assertTrue(cell * cols <= gridWidth, "keine teilweise Kachel am rechten Rand (R4)")
        assertTrue(cell * (cols + 1) > gridWidth, "Leftover < eine Zelle: SpaceEvenly verteilt ihn gleichmaessig (R7)")
    }

    @Test
    fun `Querformat Telefon 640x300 - kurze Seite bestimmt die Zelle`() {
        // min(640, 300) = 300dp -> Zelle 284dp/3 ≈ 94.67dp; Grid-Breite 640dp -> floor(640 / 94.67) = 6.
        val gridWidth = 640.dp
        val availableHeight = 300.dp
        val cell = portraitCellWidth(minOf(gridWidth, availableHeight), pagePadding, columns, spacing)
        val cols = landscapeColumnsForCell(gridWidth, cell)

        assertEquals(284.dp / 3, cell)
        assertEquals(6, cols)
        assertTrue(cell * cols <= gridWidth, "jede Kachel exakt portraitCell breit, keine am Rand abgeschnitten")
        assertTrue(cell * (cols + 1) > gridWidth)
    }

    @Test
    fun `Landscape-Spaltenzahl degeneriert auf mindestens eine Spalte`() {
        val cell = 100.dp
        assertEquals(1, landscapeColumnsForCell(50.dp, cell), "Grid schmaler als eine Zelle -> 1 Spalte")
        assertEquals(1, landscapeColumnsForCell(cell, cell))
        assertEquals(2, landscapeColumnsForCell(cell * 2, cell))
        assertEquals(1, landscapeColumnsForCell(cell * 2 - 1.dp, cell))
    }

    @Test
    fun `Zelle passt in die Hoehe - eine 2-3-Reihe plus ein Abstand`() {
        val cell = portraitCellWidth(360.dp, pagePadding, columns, spacing)
        val rowHeight = cell * 3f / 2f + spacing

        assertTrue(einkCellFitsHeight(cell, 640.dp, spacing))
        assertTrue(einkCellFitsHeight(cell, rowHeight, spacing), "Grenze inklusiv: exakt eine Reihe passt noch")
        assertFalse(einkCellFitsHeight(cell, rowHeight - 1.dp, spacing))
        assertFalse(einkCellFitsHeight(cell, 100.dp, spacing), "bei 100dp Hoehe passt keine Portrait-Reihe (D3-Fallback)")
    }

    @Test
    fun `Querformat 640x300 - nur vollstaendige Reihen auf einer Seite`() {
        // Querformat-Telefon mit bottomInset 0: gridWidth = 640dp, verfuegbare Hoehe 300dp.
        val gridWidth = 640.dp
        val availableHeight = 300.dp
        val cell = portraitCellWidth(minOf(gridWidth, availableHeight), pagePadding, columns, spacing)
        val cols = landscapeColumnsForCell(gridWidth, cell)
        val rows = einkRowsForHeight(availableHeight, cell, spacing)

        assertEquals(6, cols)
        assertEquals(2, rows)
        assertTrue(gridHeight(rows, cell) <= availableHeight, "keine Reihe wird unten abgeschnitten (R5)")
        assertTrue(gridHeight(rows + 1, cell) > availableHeight, "die naechste Reihe wuerde nicht mehr passen")
    }

    @Test
    fun `Rotation - Portrait 360x640 und Querformat 640x360 liefern dieselbe Zellbreite`() {
        // Die kurze Seite min(w, h) ist in beiden Lagen 360dp -> exakt dieselbe Kachel (R6).
        val portrait = portraitCellWidth(minOf(360.dp, 640.dp), pagePadding, columns, spacing)
        val landscape = portraitCellWidth(minOf(640.dp, 360.dp), pagePadding, columns, spacing)

        assertEquals(portrait, landscape)
        assertEquals(344.dp / 3, landscape)
    }

    @Test
    fun `D3-Fallback - passt keine Portrait-Reihe in die Hoehe, liefert einkGridColumns passende Reihen`() {
        // Querformat 640dp breit, aber nur 150dp nutzbar (z.B. grosse bottomInset):
        // Portrait-Zelle 344dp/3 -> Reihe ~176dp > 150dp -> einkCellFitsHeight false.
        val gridWidth = 640.dp
        val availableHeight = 150.dp
        val portraitCell = portraitCellWidth(360.dp, pagePadding, columns, spacing)
        assertFalse(einkCellFitsHeight(portraitCell, availableHeight, spacing), "Fallback-Bedingung am Rand")

        // Legacy-Pfad (D3): mehr Spalten, kleinere Zellen, mindestens eine komplette Reihe.
        val cols = einkGridColumns(gridWidth, availableHeight, spacing, columns)
        val cell = einkCellWidth(gridWidth, cols, spacing)
        val rows = einkRowsForHeight(availableHeight, cell, spacing)

        assertTrue(cols > columns, "Fallback waechst ueber die 3 Portrait-Spalten hinaus")
        assertTrue(gridHeight(rows, cell) <= availableHeight, "Fallback-Seite bleibt vollstaendig sichtbar")
    }
}
