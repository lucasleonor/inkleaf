package com.inkleaf.app.data

import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.plugin.host.DiscoveredPlugin

/**
 * Pure Helper: builds a [ServerConfig] for a confirmed Plugin-Source.
 * Encapsulates the Wiring-Keys `__pkg`/`__entry`/`__sig` (TOFU-Pin) at a position  - 
 * used from [PluginsViewModel] and [SettingsViewModel] (DRY, no Duplication).
 *
 * [id] == 0 places a new connection; a existing Rowid lets `save()` the Plugin-Source
 * **in-place update** (Edit the URL/Config), instead a seconds Entry to.
 */
fun pluginServerConfig(
    plugin: DiscoveredPlugin,
    values: Map<String, String>,
    id: Long = 0L,
): ServerConfig =
    ServerConfig(
        name = plugin.metadata.displayName,
        baseUrl = values["url"]?.trim() ?: "",
        kind = SourceKind.PLUGIN,
        extras = values + mapOf(
            "__pkg" to plugin.packageName,
            "__entry" to plugin.entryClass,
            "__sig" to plugin.signatureSha256,
        ),
        id = id,
    )
