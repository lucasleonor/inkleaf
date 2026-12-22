package com.inkleaf.app.data

import com.inkleaf.domain.model.SourceKind
import com.inkleaf.plugin.ConfigSchema
import com.inkleaf.plugin.PluginMetadata
import com.inkleaf.plugin.host.DiscoveredPlugin
import kotlin.test.Test
import kotlin.test.assertEquals

class PluginServerConfigTest {

    private val plugin = DiscoveredPlugin(
        packageName = "com.inkleaf.plugin.suwayomi",
        signatureSha256 = "abcd",
        abiVersion = 1,
        metadata = PluginMetadata(displayName = "Suwayomi"),
        configSchema = ConfigSchema(emptyList()),
        entryClass = "com.inkleaf.plugin.suwayomi.SuwayomiSourcePlugin",
    )

    @Test
    fun new_connection_defaults_to_id_zero() {
        val cfg = pluginServerConfig(plugin, mapOf("url" to "http://host:4567"))

        assertEquals(0L, cfg.id)
        assertEquals(SourceKind.PLUGIN, cfg.kind)
        assertEquals("http://host:4567", cfg.baseUrl)
        assertEquals("http://host:4567", cfg.extras["url"])
        assertEquals("com.inkleaf.plugin.suwayomi", cfg.extras["__pkg"])
    }

    @Test
    fun edit_passes_existing_id_for_in_place_update() {
        // Editing a plugin server must reuse the existing rowid so save() upserts in place
        // (a fresh id would create a duplicate connection instead of updating the URL).
        val cfg = pluginServerConfig(plugin, mapOf("url" to "http://192.168.1.10:4567"), id = 42L)

        assertEquals(42L, cfg.id)
        assertEquals("http://192.168.1.10:4567", cfg.baseUrl)
        assertEquals("http://192.168.1.10:4567", cfg.extras["url"])
    }
}
