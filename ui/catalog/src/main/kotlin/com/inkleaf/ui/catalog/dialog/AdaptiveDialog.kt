package com.inkleaf.ui.catalog.dialog

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import com.inkleaf.ui.catalog.uitype.LocalUiType
import com.inkleaf.ui.catalog.uitype.UiType

/**
 * Parameters of [AdaptiveDialog], normalized at construction: a button is only kept when BOTH
 * its label and its handler are present; a null label means the button is omitted; when exactly
 * one of dismiss/confirm remains, [singleAction] is true and that button takes the full footer
 * width. [onDismissRequest] (system back / tap outside) falls back to the confirm handler, then
 * to the dismiss handler, so the dialog always closes.
 */
class AdaptiveDialogSpec(
    val title: String,
    onDismiss: (() -> Unit)? = null,
    dismissLabel: String? = null,
    confirmLabel: String? = null,
    onConfirm: (() -> Unit)? = null,
    val confirmEnabled: Boolean = true,
    val headerAction: (@Composable () -> Unit)? = null,
    val content: @Composable ColumnScope.() -> Unit,
) {
    /** Handler for system dismiss (back / tap outside); falls back to confirm, then dismiss. */
    val onDismissRequest: () -> Unit = onDismiss ?: onConfirm ?: {}

    /** Kept only when both label and handler are present. */
    val dismissLabel: String? = dismissLabel.takeIf { onDismiss != null }

    /** Kept only when both label and handler are present. */
    val onDismiss: (() -> Unit)? = onDismiss.takeIf { dismissLabel != null }

    /** Kept only when both label and handler are present. */
    val confirmLabel: String? = confirmLabel.takeIf { onConfirm != null }

    /** Kept only when both label and handler are present. */
    val onConfirm: (() -> Unit)? = onConfirm.takeIf { confirmLabel != null }

    /** True when exactly one footer button remains (it then takes the full row width). */
    val singleAction: Boolean
        get() = (dismissLabel == null) != (confirmLabel == null)
}

/**
 * Generic dialog primitive: title, optional dismiss and confirm buttons (labels + handlers) and a
 * fully customizable [AdaptiveDialogSpec.content] body. Reads [LocalUiType] and delegates rendering
 * to the matching internal [DialogElement] ([EinkDialogElement] / [SmartphoneDialogElement]) —
 * callers never branch on the UI form-factor themselves.
 *
 * Reusable for every dialog (confirmations, pickers, info): feature-specific wrappers (e.g. an
 * image-reader-mode dialog) build their spec's content on top of this instead of adding parallel
 * dialog types.
 *
 * ```kotlin
 * AdaptiveDialog(
 *     AdaptiveDialogSpec(
 *         title = "Delete?",
 *         dismissLabel = "Cancel",
 *         onDismiss = onCancel,
 *         confirmLabel = "Delete",
 *         onConfirm = onDelete,
 *         content = { Text("This cannot be undone.") },
 *     )
 * )
 * ```
 */
@Composable
fun AdaptiveDialog(spec: AdaptiveDialogSpec) {
    val element = when (LocalUiType.current) {
        UiType.EINK -> EinkDialogElement
        UiType.SMARTPHONE -> SmartphoneDialogElement
    }
    element.Show(spec)
}
