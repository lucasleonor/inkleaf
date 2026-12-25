package com.inkleaf.app.ui.plugins

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.inkleaf.plugin.host.DiscoveredPlugin

/**
 * Shared TOFU→Config→Persist-Flow for the Add a Sources-Plugin-Connection.
 * Holds the 2-Levels-Modal-State intern and calls [onAdd] with the selected Plugin +
 * Config-Values. Reused from Plugins-Tab ([PluginsScreen]) and "Server add"
 * ([AddConnectionModal])  -  `shared-structure-before-variants`.
 *
 * [trigger] = the current selected Plugin (from outside set); `null` = no Flow offen.
 * E-Ink-Invariant: exact a Modal simultaneously (TOFU → then Config, never both).
 */
@Composable
fun AddPluginSourceModals(
    trigger: DiscoveredPlugin?,
    onDismiss: () -> Unit,
    onAdd: (DiscoveredPlugin, Map<String, String>) -> Unit,
) {
    var confirmed by remember(trigger) { mutableStateOf(false) }
    val plugin = trigger ?: return
    if (!confirmed) {
        PluginTofuModal(plugin = plugin, onDismiss = onDismiss, onConfirm = { confirmed = true })
    } else {
        PluginConfigModal(
            plugin = plugin,
            onDismiss = onDismiss,
            onSubmit = { values -> onAdd(plugin, values); onDismiss() },
        )
    }
}
