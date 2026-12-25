package com.inkleaf.ui.slots

/**
 * Declarative tap-zone description of the reader region. The **geometry belongs to the host**
 * (finite vocabulary), the screen/pack supplies only the **action** per zone — no opaque
 * modifier. Replaces the former bespoke `tapModifier` of [ReaderScaffoldState] (sub-project A1b).
 *
 * Additively extensible: further geometries (halves, quadrants) are added as new cases without
 * breaking existing ones. The external/enum action form (tap zone → `TapAction` enum instead of callback)
 * comes with the external pack loader (L1/L2).
 */
sealed interface ReaderTapZones {
    /** Horizontal thirds: left/center/right → one action each. Today the only geometry. */
    data class HorizontalThirds(
        val left: () -> Unit,
        val center: () -> Unit,
        val right: () -> Unit,
    ) : ReaderTapZones
}

/**
 * Pure zone dispatch: calls the matching zone action based on the **normalized** tap share (x/width ∈ [0,1]).
 * The thirds geometry thus lives at exactly one place → unit-testable
 * without Compose (see `ReaderTapZonesTest`). Boundaries as before in the host: `< 1/3` left, `> 2/3`
 * right, otherwise center (the boundary shares 1/3 and 2/3 themselves fall to center).
 */
fun ReaderTapZones.HorizontalThirds.dispatch(xFraction: Float) = when {
    xFraction < 1f / 3f -> left()
    xFraction > 2f / 3f -> right()
    else -> center()
}
