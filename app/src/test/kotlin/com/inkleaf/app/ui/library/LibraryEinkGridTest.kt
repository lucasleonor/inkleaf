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
}
