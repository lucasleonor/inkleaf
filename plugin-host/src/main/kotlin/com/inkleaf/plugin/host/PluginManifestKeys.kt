package com.inkleaf.plugin.host

/** Manifest metadata keys declared by a plugin APK. */
object PluginManifestKeys {
    const val ENTRY_CLASS = "com.inkleaf.plugin.SOURCE"
    const val ABI_VERSION = "com.inkleaf.plugin.ABI_VERSION"

    /**
     * Data-only color-preset plugin (type c): value = asset file name (relative to `assets/`)
     * of a JSON list of ColorPresetSpec. Presence of this key → preset plugin, not a
     * source plugin (that one uses [ENTRY_CLASS]). The host reads the asset WITHOUT plugin code.
     */
    const val COLOR_PRESETS = "com.inkleaf.plugin.COLOR_PRESETS"

    /**
     * Generic data-only plugin category key. Value = one of
     * [com.inkleaf.plugin.PluginCategory] (`COLOR_PRESET`|`READER_PRESET`|`LANGUAGE`).
     * Together with [DATA_ASSET], the successor of the category-specific [COLOR_PRESETS].
     */
    const val DATA_CATEGORY = "com.inkleaf.plugin.DATA_CATEGORY"

    /** Asset file name (relative to `assets/`) of the data-only JSON payload. */
    const val DATA_ASSET = "com.inkleaf.plugin.DATA_ASSET"

    /**
     * SPDX license identifier declared by the plugin APK (e.g. `OFL-1.1`). Optional;
     * empty string when not declared. Used by the host to display the license in the
     * Plugin-Info-Modal and to gate sideload installs for font plugins.
     */
    const val LICENSE = "com.inkleaf.plugin.LICENSE"

    /** Asset file name (relative to `assets/`) of an optional config schema (ConfigSchema JSON) for data-only plugins. */
    const val DATA_CONFIG = "com.inkleaf.plugin.DATA_CONFIG"

    /**
     * Prefix of the legacy keys from the plugin ABI published before the rebrand
     * (`com.komgareader.plugin.*`). Read additionally to the new keys during discovery
     * (see [dualReadManifestValue]) so that already published plugin APKs keep being found
     * until they are rebuilt against the new keys.
     */
    const val LEGACY_KEY_PREFIX = "com.komgareader.plugin."

    /** Maps a new key to its legacy key (`com.inkleaf.plugin.X` → `com.komgareader.plugin.X`). */
    fun legacyKey(key: String): String = key.replace("com.inkleaf.plugin.", LEGACY_KEY_PREFIX)
}

/**
 * Dual-read of a manifest metadata key via an arbitrary lookup: new
 * `com.inkleaf.plugin.*` key first, legacy `com.komgareader.plugin.*` key as fallback
 * ([PluginManifestKeys.legacyKey]). `null` when both keys are missing. Keeps already published
 * plugin APKs (old ABI, e.g. from the official plugin repo) discoverable.
 */
fun dualReadManifestValue(key: String, lookup: (String) -> String?): String? =
    lookup(key) ?: lookup(PluginManifestKeys.legacyKey(key))
