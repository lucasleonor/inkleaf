package com.inkleaf.plugin.host

import com.inkleaf.plugin.ColorPresetSpec
import org.json.JSONArray

/**
 * Parses a JSON array of color-preset entries (data-only plugin type c) into [ColorPresetSpec].
 * Pure — no Android, no I/O, no classloader; the JSON comes from the host as an already-read
 * string. Returns null when the top level is not an array or the JSON is broken.
 * Individual broken entries (missing mandatory field) are skipped, valid ones remain.
 *
 * If an entry lacks the `abiVersion` field, it inherits [manifestAbi] declared in the manifest.
 * Value validation (clamp, ABI range, finiteness) is NOT done by this parser, but by
 * `ColorPresetImporter.toProfileOrNull` on import.
 */
fun parsePresetSpecs(json: String, manifestAbi: Int): List<ColorPresetSpec>? {
    val array = runCatching { JSONArray(json) }.getOrNull() ?: return null
    val specs = mutableListOf<ColorPresetSpec>()
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val spec = runCatching {
            ColorPresetSpec(
                abiVersion = if (obj.has("abiVersion")) obj.getInt("abiVersion") else manifestAbi,
                name = obj.getString("name"),
                saturation = obj.getDouble("saturation").toFloat(),
                contrast = obj.getDouble("contrast").toFloat(),
                brightness = obj.getDouble("brightness").toFloat(),
            )
        }.getOrNull() ?: continue
        specs.add(spec)
    }
    return specs
}
