package com.inkleaf.ui.slots

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable

/**
 * Capability surface of the dialog: a **named set** of the dialog capabilities that a
 * [DialogSlot] pack arranges. Mirrors the real `EinkModal` parameters 1:1 (no loss of function) —
 * except the pure layout detail `modifier`, which no call site sets and which therefore belongs
 * to the default renderer, not the surface. The E-Ink invariants (no animation, accent/motion via
 * `LocalEinkMode` & co.) are **host-enforced**, not part of this surface — a pack only supplies
 * content/structure.
 */
data class DialogState(
    val title: String,
    val onDismiss: () -> Unit,
    val confirmLabel: String,
    val onConfirm: () -> Unit,
    val dismissLabel: String,
    val confirmEnabled: Boolean = true,
    val headerAction: (@Composable () -> Unit)? = null,
    val content: @Composable ColumnScope.() -> Unit,
    /** When true, the renderer shows a single full-width action button (confirm) instead of the dismiss+confirm pair. */
    val singleAction: Boolean = false,
)
