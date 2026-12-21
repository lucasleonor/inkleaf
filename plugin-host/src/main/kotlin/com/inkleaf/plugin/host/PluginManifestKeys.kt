package com.inkleaf.plugin.host

/** Manifest-Metadata-Schlüssel, die ein Plugin-APK deklariert. */
object PluginManifestKeys {
    const val ENTRY_CLASS = "com.inkleaf.plugin.SOURCE"
    const val ABI_VERSION = "com.inkleaf.plugin.ABI_VERSION"

    /**
     * Data-only Color-Preset-Plugin (Typ c): Wert = Asset-Dateiname (relativ zu `assets/`)
     * einer JSON-Liste von ColorPresetSpec. Anwesenheit dieses Keys → Preset-Plugin, nicht
     * Quellen-Plugin (das nennt [ENTRY_CLASS]). Der Host liest das Asset OHNE Plugin-Code.
     */
    const val COLOR_PRESETS = "com.inkleaf.plugin.COLOR_PRESETS"

    /**
     * Generischer data-only Plugin-Kategorie-Key. Wert = einer von
     * [com.inkleaf.plugin.PluginCategory] (`COLOR_PRESET`|`READER_PRESET`|`LANGUAGE`).
     * Zusammen mit [DATA_ASSET] der Nachfolger des kategorie-spezifischen [COLOR_PRESETS].
     */
    const val DATA_CATEGORY = "com.inkleaf.plugin.DATA_CATEGORY"

    /** Asset-Dateiname (relativ zu `assets/`) der data-only JSON-Nutzlast. */
    const val DATA_ASSET = "com.inkleaf.plugin.DATA_ASSET"

    /**
     * SPDX license identifier declared by the plugin APK (e.g. `OFL-1.1`). Optional;
     * empty string when not declared. Used by the host to display the license in the
     * Plugin-Info-Modal and to gate sideload installs for font plugins.
     */
    const val LICENSE = "com.inkleaf.plugin.LICENSE"

    /** Asset-Dateiname (relativ zu `assets/`) eines optionalen Config-Schemas (ConfigSchema-JSON) für data-only Plugins. */
    const val DATA_CONFIG = "com.inkleaf.plugin.DATA_CONFIG"
}
