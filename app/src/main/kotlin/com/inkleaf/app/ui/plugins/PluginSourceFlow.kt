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
import com.inkleaf.app.ui.settings.PluginConfigForm
import com.inkleaf.app.ui.settings.rememberPluginFormState
import com.inkleaf.plugin.host.DiscoveredPlugin
import com.inkleaf.ui.catalog.dialog.AdaptiveDialog
import com.inkleaf.ui.catalog.dialog.AdaptiveDialogSpec
import com.inkleaf.ui.catalog.dialog.DialogButtonSpec

/**
 * TOFU-Bestätigungs-Dialog (Schritt 1 des Plugin-Flusses). Zeigt Anzeigename, Paketname
 * und Zertifikat-Fingerabdruck (SHA-256) des Plugins. Erst nach expliziter Bestätigung
 * werden die Plugin-Felder konfiguriert (Schritt 2). Abbrechen bricht den gesamten Fluss ab.
 *
 * E-Ink-Invariante: Kein zweites Modal gleichzeitig — dieser Dialog ersetzt das Add-Modal
 * (der aufrufende State wechselt von [ConnectionModal.Add] zu [ConnectionModal.PluginTofu]).
 */
@Composable
internal fun PluginTofuModal(
    plugin: DiscoveredPlugin,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val s = LocalStrings.current

    AdaptiveDialog(
        AdaptiveDialogSpec.Choice(
            title = s.pluginTrustTitle,
            dismissButton = DialogButtonSpec(s.cancel, onClick = onDismiss),
            confirmButton = DialogButtonSpec(label = s.pluginTrustConfirm, onClick = onConfirm),
            content = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s.pluginTrustBody, style = MaterialTheme.typography.bodyMedium)
            // Paketname + Zertifikat-Fingerabdruck: monospaced, damit Hex-String lesbar ist.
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
    },
        ),
    )
}

/** Kompakte Label-/Wert-Zeile im TOFU-Dialog: Label gedämpft links, Wert rechts. */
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
 * Plugin-Konfigurations-Modal (Schritt 2 des Plugin-Flusses). Rendert generisch die
 * Schema-Felder des Plugins via [PluginConfigForm] (state-Variante ohne eigenen Submit-Button).
 * Der [EinkModal]-eigene Bestätigen-Button übernimmt den Submit — [formState.isValid] steuert,
 * ob er aktiv ist.
 *
 * E-Ink-Invariante: Kein zweites Modal gleichzeitig — dieser Dialog ersetzt [PluginTofuModal].
 */
@Composable
internal fun PluginConfigModal(
    plugin: DiscoveredPlugin,
    onDismiss: () -> Unit,
    onSubmit: (Map<String, String>) -> Unit,
    initialValues: Map<String, String> = emptyMap(),
) {
    val s = LocalStrings.current
    // Formular-Zustand im Aufrufer gehalten, damit EinkModal confirmEnabled + onConfirm
    // auf den aktuellen Formular-Zustand zugreifen kann (Compose-State-Hoisting).
    // initialValues vorbelegt = Bearbeiten (gespeicherte Plugin-Config); leer = Hinzufügen.
    val formState = rememberPluginFormState(plugin.configSchema, initialValues)

    AdaptiveDialog(
        AdaptiveDialogSpec.Choice(
            title = plugin.metadata.displayName,
            dismissButton = DialogButtonSpec(s.cancel, onClick = onDismiss),
            confirmButton = DialogButtonSpec(label = s.save, onClick = { onSubmit(formState.snapshot()) }),
            confirmEnabled = formState.isValid,
            content = {
        PluginConfigForm(formState)
    },
        ),
    )
}
