package com.inkleaf.plugin

import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.source.BrowsableSource

/**
 * Entry point of a source plugin APK (plugin type a). The host instantiates the class declared
 * in the manifest and calls [create] with the config values entered by the user.
 *
 * Classloader rule: the plugin links plugin-api COMPILE-ONLY — these classes come at runtime
 * from the host classloader (parent), never from the APK (otherwise ClassCastException).
 */
interface SourcePlugin {
    val metadata: PluginMetadata
    fun configSchema(): ConfigSchema
    /** Creates the live source. Implementations may additionally implement SyncingSource. */
    fun create(config: Map<String, String>): BrowsableSource
}

data class PluginMetadata(
    val displayName: String,
    val kind: SourceKind = SourceKind.PLUGIN,
)
