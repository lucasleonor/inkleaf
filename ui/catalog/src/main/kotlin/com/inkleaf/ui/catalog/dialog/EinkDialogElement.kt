package com.inkleaf.ui.catalog.dialog

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.inkleaf.ui.theme.EinkTokens

/**
 * E-Ink rendering of [AdaptiveDialog]: strict black border (strongBorder), white surface, large
 * radius, no animation — the host-enforced E-Ink invariants. Title row with optional header action
 * on the right, scroll-free custom body, footer with the two actions (or one full-width action when
 * [AdaptiveDialogSpec.singleAction]).
 */
internal object EinkDialogElement : DialogElement {

    @Composable
    override fun Show(spec: AdaptiveDialogSpec) {
        Dialog(
            onDismissRequest = spec.onDismissRequest,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .border(EinkTokens.strongBorder, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (spec.title.isNotBlank() || spec.headerAction != null) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(spec.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                            spec.headerAction?.invoke()
                        }
                    }
                    spec.content(this)
                    if (spec.dismissLabel != null || spec.confirmLabel != null) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!spec.singleAction) {
                                OutlinedButton(
                                    onClick = { spec.onDismiss?.invoke() },
                                    modifier = Modifier.weight(1f),
                                ) { Text(spec.dismissLabel.orEmpty()) }
                            }
                            if (spec.confirmLabel != null) {
                                Button(
                                    onClick = { spec.onConfirm?.invoke() },
                                    enabled = spec.confirmEnabled,
                                    modifier = Modifier.weight(1f),
                                ) { Text(spec.confirmLabel.orEmpty()) }
                            } else {
                                // Only a dismiss button: it becomes the single full-width action.
                                OutlinedButton(
                                    onClick = { spec.onDismiss?.invoke() },
                                    modifier = Modifier.weight(1f),
                                ) { Text(spec.dismissLabel.orEmpty()) }
                            }
                        }
                    }
                }
            }
        }
    }
}
