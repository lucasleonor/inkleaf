package com.inkleaf.ui.catalog.dialog

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Smartphone rendering of [AdaptiveDialog]: standard Material3 [AlertDialog] with title (plus
 * optional header action in the title row), custom body and text-button actions. Material
 * animations and platform-default width apply — the look a smartphone user expects.
 */
internal object SmartphoneDialogElement : DialogElement {

    @Composable
    override fun Show(spec: AdaptiveDialogSpec) {
        AlertDialog(
            onDismissRequest = spec.onDismissRequest,
            title = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(spec.title, modifier = Modifier.weight(1f))
                    spec.headerAction?.invoke()
                }
            },
            text = { androidx.compose.foundation.layout.Column { spec.content(this) } },
            confirmButton = {
                when {
                    spec.confirmLabel != null -> TextButton(
                        onClick = { spec.onConfirm?.invoke() },
                        enabled = spec.confirmEnabled,
                    ) { Text(spec.confirmLabel.orEmpty()) }
                    // Single-action dismiss-only dialog: the dismiss button takes the primary slot.
                    spec.singleAction && spec.dismissLabel != null -> TextButton(onClick = { spec.onDismiss?.invoke() }) {
                        Text(spec.dismissLabel.orEmpty())
                    }
                }
            },
            dismissButton = {
                if (!spec.singleAction && spec.dismissLabel != null) {
                    TextButton(onClick = { spec.onDismiss?.invoke() }) {
                        Text(spec.dismissLabel.orEmpty())
                    }
                }
            },
        )
    }
}
