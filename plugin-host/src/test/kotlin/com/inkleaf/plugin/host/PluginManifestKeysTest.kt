package com.inkleaf.plugin.host

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PluginManifestKeysTest {

    @Test fun legacyKeyMapsNewKeysToKomgaReaderPrefix() {
        assertEquals(
            "com.komgareader.plugin.SOURCE",
            PluginManifestKeys.legacyKey(PluginManifestKeys.ENTRY_CLASS),
        )
        assertEquals(
            "com.komgareader.plugin.ABI_VERSION",
            PluginManifestKeys.legacyKey(PluginManifestKeys.ABI_VERSION),
        )
        assertEquals(
            "com.komgareader.plugin.COLOR_PRESETS",
            PluginManifestKeys.legacyKey(PluginManifestKeys.COLOR_PRESETS),
        )
        assertEquals(
            "com.komgareader.plugin.DATA_CATEGORY",
            PluginManifestKeys.legacyKey(PluginManifestKeys.DATA_CATEGORY),
        )
        assertEquals(
            "com.komgareader.plugin.DATA_ASSET",
            PluginManifestKeys.legacyKey(PluginManifestKeys.DATA_ASSET),
        )
        assertEquals(
            "com.komgareader.plugin.LICENSE",
            PluginManifestKeys.legacyKey(PluginManifestKeys.LICENSE),
        )
        assertEquals(
            "com.komgareader.plugin.DATA_CONFIG",
            PluginManifestKeys.legacyKey(PluginManifestKeys.DATA_CONFIG),
        )
    }

    @Test fun legacyKeyLeavesForeignKeysUntouched() {
        assertEquals("com.example.plugin.SOURCE", PluginManifestKeys.legacyKey("com.example.plugin.SOURCE"))
    }

    @Test fun dualReadPrefersNewKey() {
        val values = mapOf(
            PluginManifestKeys.ENTRY_CLASS to "com.example.NewPlugin",
            PluginManifestKeys.legacyKey(PluginManifestKeys.ENTRY_CLASS) to "com.example.OldPlugin",
        )
        assertEquals("com.example.NewPlugin", dualReadManifestValue(PluginManifestKeys.ENTRY_CLASS, values::get))
    }

    @Test fun dualReadFallsBackToLegacyKey() {
        // A plugin APK built against the old ABI (com.komgareader.plugin.*) stays discoverable.
        val values = mapOf(
            PluginManifestKeys.legacyKey(PluginManifestKeys.ENTRY_CLASS) to "com.example.OldPlugin",
        )
        assertEquals("com.example.OldPlugin", dualReadManifestValue(PluginManifestKeys.ENTRY_CLASS, values::get))
    }

    @Test fun dualReadNullWhenBothKeysMissing() {
        assertNull(dualReadManifestValue(PluginManifestKeys.DATA_ASSET) { null })
    }
}
