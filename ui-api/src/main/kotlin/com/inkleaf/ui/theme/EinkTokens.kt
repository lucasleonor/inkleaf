package com.inkleaf.ui.theme

import androidx.compose.ui.unit.dp

/**
 * Central dimension tokens for the Onyx E-Ink look. Colors/radii come from the
 * MaterialTheme (see [KomgaReaderTheme]); here only spacings and border widths,
 * so no magic dp lands in the UI code.
 */
object EinkTokens {
    /** Hairline border for calm areas (tiles, list rows, dividers). 1.5dp — thinner is invisible on E-Ink. */
    val hairline = 1.5.dp

    /** Emphasized border — always black; mandatory for modals. */
    val strongBorder = 2.dp

    /** Corner radius for tiles/quick-action tiles. */
    val tileRadius = 10.dp

    /** Margin to the screen edge. */
    val screenPadding = 16.dp

    /** Vertical gap between sections. */
    val sectionGap = 16.dp

    /** Gap in the tile grid. */
    val tileGap = 8.dp

    /** Icon size in the bottom menu bar. */
    val navIcon = 34.dp
}
