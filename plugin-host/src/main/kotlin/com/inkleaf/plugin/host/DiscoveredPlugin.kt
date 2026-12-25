package com.inkleaf.plugin.host

import com.inkleaf.plugin.ConfigSchema
import com.inkleaf.plugin.PluginMetadata

/** An installed, ABI-compatible source plugin (for the settings selection list). */
data class DiscoveredPlugin(
    val packageName: String,
    /** SHA-256 hex of the signing cert bytes — shown at first confirmation (TOFU)
     *  and then stored as a pin. */
    val signatureSha256: String,
    val abiVersion: Int,
    val metadata: PluginMetadata,
    val configSchema: ConfigSchema,
    /** Fully qualified class name of the [com.inkleaf.plugin.SourcePlugin] implementation,
     *  as declared in the manifest under [PluginManifestKeys.ENTRY_CLASS].
     *  Needed by [com.inkleaf.plugin.host.PluginHost.sourceFor] to load the plugin —
     *  part of the identity of a discovered plugin source. */
    val entryClass: String,
)
