package com.inkleaf.plugin.host

import com.inkleaf.plugin.ColorPresetSpec

/**
 * An installed, ABI-compatible **data-only** color-preset plugin (type c). Carries the specs already
 * parsed from the asset — NO plugin code is loaded (no classloader, no TOFU).
 */
data class DiscoveredPresetPlugin(
    val packageName: String,
    val displayName: String,
    val abiVersion: Int,
    val presets: List<ColorPresetSpec>,
)
