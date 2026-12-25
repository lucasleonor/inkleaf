package com.inkleaf.ui.slots

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset

/**
 * The **capability surface** of the home header: a named set of capabilities + callbacks that the
 * host (core) builds and a [HomeHeaderSlot] (pack) **arranges** — never
 * re-implements ("new UI, same core logic"). Cut ABI-compatible; E-Ink invariants remain
 * host-enforced (`LocalDisplayBehavior`/`LocalDesignTokens`), NOT part of the surface.
 */
data class HomeHeaderState(
    val status: @Composable () -> Unit,
    /** Title of the active destination — orientation in drawer mode (next to the burger). Bottom bar shows
     *  the [status] cluster instead and ignores it. Empty = no title. */
    val title: String = "",
    val search: HomeHeaderSearch,
    val filter: HomeHeaderFilter?,
    val menu: @Composable () -> Unit,
    val actions: @Composable RowScope.() -> Unit,
)

/** Search capability: text + callbacks + optional `leading` content (e.g. library filter chips). */
data class HomeHeaderSearch(
    val query: String,
    val onQueryChange: (String) -> Unit,
    val onSubmit: () -> Unit,
    val placeholder: String,
    val actionLabel: String,
    val clearLabel: String?,
    val onClear: (() -> Unit)?,
    val leading: (@Composable RowScope.() -> Unit)?,
)

/** Generic filter icon slot — library AND plugins share it (DRY). The associated menu is supplied
 *  by the host via [HomeHeaderState.menu]; here only icon + anchor + click. */
data class HomeHeaderFilter(
    val icon: ImageVector,
    val contentDescription: String,
    val onClick: () -> Unit,
    val onAnchor: (IntOffset) -> Unit,
)
