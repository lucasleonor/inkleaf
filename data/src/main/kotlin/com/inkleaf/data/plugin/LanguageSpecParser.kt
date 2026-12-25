package com.inkleaf.data.plugin

import org.json.JSONObject

/** A discovered language payload (data-only plugin category LANGUAGE). */
data class LanguageSpec(
    val code: String,
    val name: String,
    val abiVersion: Int,
    val strings: Map<String, String>,
)

/**
 * Parses a single language JSON object into [LanguageSpec]. Pure — no Android/I/O. `null` when
 * the top level is not an object or `code`/`name`/`strings` are missing. Non-string values in the
 * `strings` object are skipped. If `abiVersion` is missing, it inherits [manifestAbi].
 */
fun parseLanguageSpec(json: String, manifestAbi: Int): LanguageSpec? {
    val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
    val code = obj.optString("code").takeIf { it.isNotBlank() } ?: return null
    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: return null
    val stringsObj = obj.optJSONObject("strings") ?: return null
    val abi = if (obj.has("abiVersion")) obj.optInt("abiVersion", manifestAbi) else manifestAbi
    val strings = buildMap {
        stringsObj.keys().forEach { key ->
            if (stringsObj.get(key) is String) put(key, stringsObj.getString(key))
        }
    }
    return LanguageSpec(code, name, abi, strings)
}
