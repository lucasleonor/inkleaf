package com.inkleaf.app.ui.plugins

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.EinkModal
import com.inkleaf.app.ui.settings.PluginConfigForm
import com.inkleaf.app.ui.settings.rememberPluginFormState
import com.inkleaf.plugin.host.DiscoveredPlugin

/**
 * TOFU-Confirmation-Dialog (Step 1 the Plugin-Flow). Shows Display, Package
 * and Certificate-Fingerprint (SHA-256) the Plugins. Only after explicit Confirmation
 * are the Plugin-fields configured (Step 2). Cancel breaks the entire flow.
 *
 * E-Ink-Invariant: No second Modal simultaneously  -  this Dialog replaces the Add-Modal
 * (the calling State switches from [ConnectionModal.Add] to [ConnectionModal.PluginTofu]).
 */
@Composable
internal fun PluginTofuModal(
    plugin: DiscoveredPlugin,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val s = LocalStrings.current

    EinkModal(
        title = s.pluginTrustTitle,
        onDismiss = onDismiss,
        confirmLabel = s.pluginTrustConfirm,
        onConfirm = onConfirm,
        dismissLabel = s.cancel,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s.pluginTrustBody, style = MaterialTheme.typography.bodyMedium)
            // Package + Certificate-Fingerprint: monospaced, so Hex-String readable is.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PluginInfoRow(label = plugin.metadata.displayName, value = plugin.packageName)
                PluginInfoRow(
                    label = "SHA-256",
                    value = plugin.signatureSha256
                        .chunked(8)
                        .joinToString(" "),
                )
            }
        }
    }
}

/** Compact Label-/Value-Row in TOFU-Dialog: Label dimmed links, Value right. */
@Composable
internal fun PluginInfoRow(label: String, value: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/**
 * Plugin-Configuration-Modal (Step 2 the Plugin-Flow). Renders generic the
 * Schema-fields the Plugins via [PluginConfigForm] (state-Variant without own Submit-Button).
 * The [EinkModal]-own Confirm-Button takes the Submit  -  [formState.isValid] controls,
 * whether it active is.
 *
 * E-Ink-Invariant: No second Modal simultaneously  -  this Dialog replaces [PluginTofuModal].
 */
@Composable
internal fun PluginConfigModal(
    plugin: DiscoveredPlugin,
    onDismiss: () -> Unit,
    onSubmit: (Map<String, String>) -> Unit,
    initialValues: Map<String, String> = emptyMap(),
) {
    val s = LocalStrings.current
    // Formular-State in Caller held, so EinkModal confirmEnabled + onConfirm
    // on the current Formular-State zugreifen can (Compose-State-Hoisting).
    // initialValues preset = Edit (saved Plugin-Config); empty = Add.
    val formState = rememberPluginFormState(plugin.configSchema, initialValues)

    EinkModal(
        title = plugin.metadata.displayName,
        onDismiss = onDismiss,
        confirmLabel = s.save,
        onConfirm = { onSubmit(formState.snapshot()) },
        confirmEnabled = formState.isValid,
        dismissLabel = s.cancel,
    ) {
        PluginConfigForm(formState)
    }
}
