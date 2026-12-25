package com.inkleaf.domain.model

/**
 * A named **partial** snapshot of the reader settings (data-only plugin category READER_PRESET).
 * Every field is nullable — `null` = NOT set by the preset, left untouched when applied.
 * Generic, source-/device-neutral field names (mirroring the SettingsRepository setters).
 */
data class ReaderPresetOverrides(
    val displayMode: String? = null,
    val webtoonOverlapPercent: Int? = null,
    val novelFontSizeEm: Float? = null,
    val novelLineHeight: Float? = null,
    val novelMarginPreset: String? = null,
    val novelFontFamily: String? = null,
    val novelTextAlign: String? = null,
    val novelHyphenationLang: String? = null,
    val novelFontWeight: Int? = null,
    val guidedPanelOverlay: Boolean? = null,
)

data class ReaderPreset(
    val name: String,
    val abiVersion: Int,
    val overrides: ReaderPresetOverrides,
)
