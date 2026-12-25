package com.inkleaf.plugin

/**
 * Categories for **data-only** plugins (no code, just a JSON asset). Code source plugins
 * run via [com.inkleaf.plugin.host.PluginManifestKeys.ENTRY_CLASS] and have
 * NO entry here. Adding a new category = additive, no ABI break.
 */
enum class PluginCategory { COLOR_PRESET, READER_PRESET, LANGUAGE, UI_PACK, PANEL_MODEL, FONT }
