package com.inkleaf.data.plugin

import com.inkleaf.domain.model.ReaderPreset
import com.inkleaf.domain.model.ReaderPresetOverrides
import org.json.JSONArray
import org.json.JSONObject

/**
 * Parses a JSON array of named reader preset entries (data-only plugin category READER_PRESET)
 * into [ReaderPreset]. Pure — no Android/I/O; the JSON comes from the host as a string. `null` when the
 * top level is not an array. Entries without `name` are skipped. In the `settings` object,
 * unknown or wrongly-typed keys are skipped (valid ones remain) → robust partial snapshots.
 *
 * If an entry lacks `abiVersion`, it inherits the [manifestAbi] declared in the manifest. ABI/value
 * validation on apply is the UI's/host's business (setters clamp themselves).
 */
fun parseReaderPresetSpecs(json: String, manifestAbi: Int): List<ReaderPreset>? {
    val array = runCatching { JSONArray(json) }.getOrNull() ?: return null
    val presets = mutableListOf<ReaderPreset>()
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
        val abi = if (obj.has("abiVersion")) obj.optInt("abiVersion", manifestAbi) else manifestAbi
        val settings = obj.optJSONObject("settings") ?: JSONObject()
        presets.add(ReaderPreset(name, abi, settings.toOverrides()))
    }
    return presets
}

private fun JSONObject.toOverrides(): ReaderPresetOverrides = ReaderPresetOverrides(
    displayMode = optStringOrNull("displayMode"),
    webtoonOverlapPercent = optIntOrNull("webtoonOverlapPercent"),
    novelFontSizeEm = optFloatOrNull("novelFontSizeEm"),
    novelLineHeight = optFloatOrNull("novelLineHeight"),
    novelMarginPreset = optStringOrNull("novelMarginPreset"),
    novelFontFamily = optStringOrNull("novelFontFamily"),
    novelTextAlign = optStringOrNull("novelTextAlign"),
    novelHyphenationLang = optStringOrNull("novelHyphenationLang"),
    novelFontWeight = optIntOrNull("novelFontWeight"),
    guidedPanelOverlay = optBoolOrNull("guidedPanelOverlay"),
)

private fun JSONObject.optStringOrNull(key: String): String? =
    if (has(key) && get(key) is String) getString(key).takeIf { it.isNotBlank() } else null
private fun JSONObject.optBoolOrNull(key: String): Boolean? =
    if (has(key) && get(key) is Boolean) getBoolean(key) else null
private fun JSONObject.optIntOrNull(key: String): Int? =
    if (has(key) && get(key) is Number) getInt(key) else null
private fun JSONObject.optFloatOrNull(key: String): Float? =
    if (has(key) && get(key) is Number) getDouble(key).toFloat() else null
