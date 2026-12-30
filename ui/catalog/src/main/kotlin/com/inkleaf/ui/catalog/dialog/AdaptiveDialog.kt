package com.inkleaf.ui.catalog.dialog

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import com.inkleaf.ui.catalog.uitype.LocalUiType
import com.inkleaf.ui.catalog.uitype.UiType

/**
 * A dialog button: label and action are both required — a button without a label or without a
 * handler is a construction error, not a silently dropped button.
 */
data class DialogButtonSpec(
    val label: String,
    val onClick: () -> Unit,
)

/**
 * Specification of [AdaptiveDialog]. Sealed so the dialog kind is chosen at compile time —
 * there is no nullable-button constructor to get wrong:
 *
 * - [Info] — one button ("OK"); system back / outside tap just closes the dialog.
 * - [Choice] — two buttons (dismiss/confirm); system back / outside tap acts as the dismiss button.
 * - [ForcedChoice] — two buttons; system back / outside tap is disabled, the user MUST click.
 *
 * The platform elements render [buttons] (display order: dismiss first, confirm second) and use
 * [dismissOnSystemAction] for `DialogProperties`, so the system-dismiss behavior is explicit
 * per dialog kind instead of a fallback chain.
 */
sealed class AdaptiveDialogSpec {
    abstract val title: String
    abstract val headerAction: (@Composable () -> Unit)?
    abstract val content: @Composable ColumnScope.() -> Unit

    /** Whether system back / outside tap dismisses the dialog. */
    abstract val dismissOnSystemAction: Boolean

    /** Handler for system dismiss; only invoked when [dismissOnSystemAction] is true. */
    abstract val onSystemDismiss: () -> Unit

    /** Footer buttons in display order (dismiss first, then confirm). */
    abstract val buttons: List<DialogButtonSpec>

    /** Enabled state of the confirm (primary) button. */
    open val confirmEnabled: Boolean get() = true

    /** True when exactly one footer button exists (it then takes the full row width). */
    val singleAction: Boolean get() = buttons.size == 1

    /** Single-button acknowledgment dialog, e.g. "Got it". Back/outside just closes it. */
    data class Info(
        override val title: String,
        val button: DialogButtonSpec,
        override val headerAction: (@Composable () -> Unit)? = null,
        override val content: @Composable ColumnScope.() -> Unit,
        override val dismissOnSystemAction: Boolean = true,
    ) : AdaptiveDialogSpec() {
        override val onSystemDismiss: () -> Unit = {}
        override val buttons: List<DialogButtonSpec> = listOf(button)
    }

    /** Two-button choice dialog (dismiss/confirm, e.g. cancel/delete). Back/outside = dismiss. */
    data class Choice(
        override val title: String,
        val dismissButton: DialogButtonSpec,
        val confirmButton: DialogButtonSpec,
        override val confirmEnabled: Boolean = true,
        override val headerAction: (@Composable () -> Unit)? = null,
        override val content: @Composable ColumnScope.() -> Unit,
        override val dismissOnSystemAction: Boolean = true,
    ) : AdaptiveDialogSpec() {
        override val onSystemDismiss: () -> Unit = dismissButton.onClick
        override val buttons: List<DialogButtonSpec> = listOf(dismissButton, confirmButton)
    }

    /** Two-button choice dialog where the user MUST click: back/outside tap is disabled. */
    data class ForcedChoice(
        override val title: String,
        val dismissButton: DialogButtonSpec,
        val confirmButton: DialogButtonSpec,
        override val confirmEnabled: Boolean = true,
        override val headerAction: (@Composable () -> Unit)? = null,
        override val content: @Composable ColumnScope.() -> Unit,
    ) : AdaptiveDialogSpec() {
        override val dismissOnSystemAction: Boolean = false
        override val onSystemDismiss: () -> Unit = {}
        override val buttons: List<DialogButtonSpec> = listOf(dismissButton, confirmButton)
    }
}

/**
 * Generic dialog primitive. Takes an [AdaptiveDialogSpec] (sealed: [AdaptiveDialogSpec.Info],
 * [AdaptiveDialogSpec.Choice] or [AdaptiveDialogSpec.ForcedChoice]), reads [LocalUiType] and
 * delegates rendering to the matching internal [DialogElement] ([EinkDialogElement] /
 * [SmartphoneDialogElement]) — callers never branch on the UI form-factor themselves.
 *
 * Reusable for every dialog (confirmations, pickers, info): feature-specific wrappers (e.g. an
 * image-reader-mode dialog) build their spec on top of this instead of adding parallel dialog types.
 *
 * ```kotlin
 * AdaptiveDialog(
 *     AdaptiveDialogSpec.Choice(
 *         title = "Delete?",
 *         dismissButton = DialogButtonSpec("Cancel", onClick = onCancel),
 *         confirmButton = DialogButtonSpec("Delete", onClick = onDelete),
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
