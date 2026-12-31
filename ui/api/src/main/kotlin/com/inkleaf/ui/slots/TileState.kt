package com.inkleaf.ui.slots

import com.inkleaf.domain.model.Series

/**
 * Capability-Surface der Kachel-Region (`tiles`-Slot): das Werk + sein Lokal-Status + die
 * Navigations-Callbacks. Ein [TilesSlot]-Pack rendert daraus eine Kachel; das Cover-Laden und der
 * E-Ink-Filter (`FilteredAsyncImage`, `crossfade(false)`) sind **host-erzwungen** und nicht Teil
 * dieser Surface — ein Pack arrangiert nur Look/Struktur, nicht die Bild-/E-Ink-Policy.
 */
data class TileState(
    val series: Series,
    val isLocal: Boolean,
    /** true = the series is in the user's curated library → library badge on the tile (Browse tab). */
    val inLibrary: Boolean = false,
    val onClick: () -> Unit,
    val onLongClick: () -> Unit,
)
