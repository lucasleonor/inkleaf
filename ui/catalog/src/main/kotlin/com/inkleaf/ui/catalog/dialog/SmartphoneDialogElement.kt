package com.inkleaf.ui.catalog.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties

/**
 * Smartphone rendering of [AdaptiveDialog]: standard Material3 [AlertDialog] with title (plus
 * optional header action in the title row), custom body and text-button actions. Material
 * animations and platform-default width apply — the look a smartphone user expects.
 * System back/outside honor [AdaptiveDialogSpec.dismissOnSystemAction].
 */
internal object SmartphoneDialogElement : DialogElement {

    @Composable
    override fun Show(spec: AdaptiveDialogSpec) {
        val confirm = spec.buttons.last()
        AlertDialog(
            onDismissRequest = spec.onSystemDismiss,
            properties = DialogProperties(
                dismissOnBackPress = spec.dismissOnSystemAction,
                dismissOnClickOutside = spec.dismissOnSystemAction,
            ),
            title = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(spec.title, modifier = Modifier.weight(1f))
                    spec.headerAction?.invoke()
                }
            },
            text = { Column { spec.content(this) } },
            confirmButton = {
                TextButton(onClick = confirm.onClick, enabled = spec.confirmEnabled) {
                    Text(confirm.label)
                }
            },
            dismissButton = {
                if (!spec.singleAction) {
                    val dismiss = spec.buttons.first()
                    TextButton(onClick = dismiss.onClick) { Text(dismiss.label) }
                }
            },
        )
    }
}
