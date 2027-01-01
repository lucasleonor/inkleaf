package com.inkleaf.ui.slots

import com.inkleaf.domain.model.Series

/**
 * Capability surface of the tile region (`tiles` slot): the work + its local status + the
 * navigation callbacks. A [TilesSlot] pack renders a tile from it; cover loading and the
 * E-Ink filter (`FilteredAsyncImage`, `crossfade(false)`) are **host-enforced** and not part
 * of this surface — a pack only arranges look/structure, not the image/E-Ink policy.
 */
data class TileState(
    val series: Series,
    val isLocal: Boolean,
    /** true = the series is in the user's curated library → library badge on the tile (Browse tab). */
    val inLibrary: Boolean = false,
    val onClick: () -> Unit,
    val onLongClick: () -> Unit,
)
