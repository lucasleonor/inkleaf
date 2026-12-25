package com.inkleaf.ui.slots

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable

/**
 * Capability surface of the toggleable reader chrome menu bar: title + navigation/shortcut
 * callbacks ([onBack] · [onHome] · [onSettings]) + the reader-specific [actions]
 * (table of contents, search, typography, …). An [OverlaySlot] pack arranges the bar from these.
 *
 * **Deliberately no `visible` flag:** the visibility (chromeVisible) **and** the E-Ink scrim
 * (`readerOverlayScrim`) are **host-enforced** (`ReaderScaffold` renders the bar only when
 * `chromeVisible`) — not part of this surface. So it stays clean and consistent with the other
 * slot surfaces (no layout/state flag in the surface).
 */
data class ReaderOverlayState(
    val title: String,
    val onBack: () -> Unit,
    val onHome: () -> Unit,
    val onSettings: () -> Unit,
    val actions: @Composable RowScope.() -> Unit,
)
