package com.inkleaf.ui.slots

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable

/**
 * Capability surface of the full-screen detail scaffold: title + back + header actions (→ header slot) +
 * optional header search ([search], → header slot), optional snackbar host, and the host-built
 * body. A [DetailSlot] pack frames these pieces; the host builds the body (hero/grid/dialogs/state),
 * the pack only places it — "new UI, same core logic". E-Ink invariants and the header look are
 * enforced via the header slot or the host, not part of this.
 */
data class DetailScaffoldState(
    val title: String,
    val onBack: () -> Unit,
    val actions: @Composable RowScope.() -> Unit = {},
    val search: HeaderSearch? = null,
    val snackbarHost: @Composable () -> Unit = {},
    val content: @Composable (padding: PaddingValues) -> Unit,
)
