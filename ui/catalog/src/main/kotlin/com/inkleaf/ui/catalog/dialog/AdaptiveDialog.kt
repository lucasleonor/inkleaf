package com.inkleaf.ui.catalog.dialog

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import com.inkleaf.ui.catalog.uitype.LocalUiType

/**
 * Parameters of [AdaptiveDialog], resolved by [adaptiveDialogSpec]: a null label means the button
 * is omitted; when exactly one of dismiss/confirm remains, [singleAction] is true and that button
 * takes the full footer width. [onDismissRequest] (system back / tap outside) falls back to the
 * confirm handler, then to the dismiss handler, so the dialog always closes.
 */
class AdaptiveDialogSpec internal constructor(
    val title: String,
    val onDismissRequest: () -> Unit,
    val dismissLabel: String?,
    val onDismiss: (() -> Unit)?,
    val confirmLabel: String?,
    val onConfirm: (() -> Unit)?,
    val confirmEnabled: Boolean,
    val headerAction: (@Composable () -> Unit)?,
    val content: @Composable ColumnScope.() -> Unit,
) {
    /** True when exactly one footer button remains (it then takes the full row width). */
    val singleAction: Boolean
        get() = (dismissLabel == null) != (confirmLabel == null)
}

/**
 * Pure mapping from [AdaptiveDialog] parameters to [AdaptiveDialogSpec] — extracted so the
 * parameter contract is unit-testable without a compose runtime (this module runs plain JUnit).
 *
 * Contract: a button is only kept when BOTH its label and its handler are present; `onDismiss`
 * without a label is still used as the system-dismiss fallback.
 */
internal fun adaptiveDialogSpec(
    title: String,
    onDismiss: (() -> Unit)? = null,
    confirmLabel: String? = null,
    onConfirm: (() -> Unit)? = null,
    dismissLabel: String? = null,
    confirmEnabled: Boolean = true,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
): AdaptiveDialogSpec {
    val hasConfirm = confirmLabel != null && onConfirm != null
    val hasDismiss = dismissLabel != null && onDismiss != null
    return AdaptiveDialogSpec(
        title = title,
        onDismissRequest = onDismiss ?: onConfirm ?: {},
        dismissLabel = dismissLabel.takeIf { hasDismiss },
        onDismiss = onDismiss.takeIf { hasDismiss },
        confirmLabel = confirmLabel.takeIf { hasConfirm },
        onConfirm = onConfirm.takeIf { hasConfirm },
        confirmEnabled = confirmEnabled,
        headerAction = headerAction,
        content = content,
    )
}

/**
 * Generic dialog primitive: title, optional dismiss and confirm buttons (labels + handlers) and a
 * fully customizable [content] body. Reads [LocalUiType] and delegates rendering to the matching
 * internal [DialogElement] ([EinkDialogElement] / [SmartphoneDialogElement]) — callers never branch
 * on the UI form-factor themselves.
 *
 * Reusable for every dialog (confirmations, pickers, info): feature-specific wrappers (e.g. an
 * image-reader-mode dialog) build their [content] on top of this instead of adding parallel
 * dialog types.
 *
 * @param onDismiss Handler for the dismiss button AND system dismiss (back / tap outside) when no
 *   separate handler is given. Optional: falls back to [onConfirm].
 * @param confirmLabel Label of the primary (confirm) button. Null (or null [onConfirm]) → no
 *   confirm button; if the dismiss button is also absent the footer is omitted entirely.
 * @param dismissLabel Label of the secondary (dismiss) button. Null → single full-width confirm
 *   button ([AdaptiveDialogSpec.singleAction]).
 */
@Composable
fun AdaptiveDialog(
    title: String,
    onDismiss: (() -> Unit)? = null,
    confirmLabel: String? = null,
    onConfirm: (() -> Unit)? = null,
    dismissLabel: String? = null,
    confirmEnabled: Boolean = true,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    DialogElement.forUiType(LocalUiType.current).Show(
        adaptiveDialogSpec(
            title = title,
            onDismiss = onDismiss,
            confirmLabel = confirmLabel,
            onConfirm = onConfirm,
            dismissLabel = dismissLabel,
            confirmEnabled = confirmEnabled,
            headerAction = headerAction,
            content = content,
        ),
    )
}
