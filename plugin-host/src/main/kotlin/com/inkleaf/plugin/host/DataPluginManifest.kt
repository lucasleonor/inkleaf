package com.inkleaf.plugin.host

import com.inkleaf.plugin.PluginCategory

/**
 * Pure derivation of the data-only plugin identity from the manifest metadata. No Android,
 * no I/O — the host passes in the three raw values.
 *
 * - An explicit [PluginManifestKeys.DATA_CATEGORY] + [PluginManifestKeys.DATA_ASSET] takes precedence.
 * - Legacy: only [PluginManifestKeys.COLOR_PRESETS] present → ([PluginCategory.COLOR_PRESET], its value).
 *   This keeps old color-preset APKs loadable without a rebuild.
 *
 * Returns `null` when no data-only declaration is present, the asset is missing, or the category
 * is unknown.
 */
fun resolveDataPluginManifest(
    dataCategory: String?,
    dataAsset: String?,
    legacyColorPresets: String?,
): Pair<PluginCategory, String>? {
    if (!dataCategory.isNullOrBlank()) {
        val asset = dataAsset?.takeIf { it.isNotBlank() } ?: return null
        val category = runCatching { PluginCategory.valueOf(dataCategory.trim()) }.getOrNull() ?: return null
        return category to asset
    }
    val legacy = legacyColorPresets?.takeIf { it.isNotBlank() } ?: return null
    return PluginCategory.COLOR_PRESET to legacy
}
