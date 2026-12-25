package com.inkleaf.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.inkleaf.app.ui.slots.resolveSlots
import com.inkleaf.ui.slots.DialogState
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.slots.UiSlotPack
import com.inkleaf.ui.theme.EinkTokens

/**
 * Swap proof: an alternative dialog layout (title centered, actions stacked vertically,
 * confirm on top) that arranges the same [DialogState] surface differently — without touching
 * a single call site. Demonstrates that a UI pack can replace the dialog look via the `dialog`
 * region while [EinkModal] is still called unchanged. ONLY debug/preview, not a user setting.
 */
@Composable
fun AlternativeDialog(state: DialogState) {
    Dialog(onDismissRequest = state.onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    EinkTokens.strongBorder,
                    MaterialTheme.colorScheme.outline,
                    MaterialTheme.shapes.large,
                ),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // headerAction is deliberately omitted in this swap proof (not part of the
                // centered alternative layout). Production packs must render headerAction.
                if (state.title.isNotBlank()) {
                    Text(
                        state.title,
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                state.content(this)
                Button(
                    onClick = state.onConfirm,
                    enabled = state.confirmEnabled,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(state.confirmLabel) }
                EinkOutlinedButton(onClick = state.onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text(state.dismissLabel)
                }
            }
        }
    }
}

/**
 * Shows that the same [EinkModal] call, via a pack with an alternative `dialog` slot, renders
 * the [AlternativeDialog] — same surface, different dialog, call site unchanged.
 */
@Preview(widthDp = 1264, heightDp = 600)
@Composable
private fun AlternativeDialogPreview() {
    CompositionLocalProvider(
        LocalResolvedSlots provides
            resolveSlots(UiSlotPack(dialog = { state -> AlternativeDialog(state) })),
    ) {
        EinkModal(
            title = "Sample dialog",
            onDismiss = {},
            confirmLabel = "Confirm",
            onConfirm = {},
            dismissLabel = "Cancel",
        ) {
            Text("Dialog content.")
        }
    }
}
