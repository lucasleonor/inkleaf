package com.inkleaf.app.i18n

import com.inkleaf.data.plugin.LanguageSpec

/**
 * Resolves the stored language code to the active [Strings]. Built-in `de`/`en` first; otherwise an
 * installed language plugin with that code → [MapBackedStrings] with EN fallback; otherwise [StringsEn]
 * (safe default, never null). `"auto"` (#30) follows the system locale: a supported system language
 * wins, everything else falls back to English.
 */
fun resolveStrings(code: String, installed: List<LanguageSpec>): Strings = when (code) {
    "de" -> StringsDe
    "en" -> StringsEn
    "auto" -> resolveSystemLocale(installed)
    else -> installed.firstOrNull { it.code == code }
        ?.let { MapBackedStrings(it.strings, StringsEn) }
        ?: StringsEn
}

/** System locale → supported language; unknown languages fall back to English (#30). */
private fun resolveSystemLocale(installed: List<LanguageSpec>): Strings {
    val lang = java.util.Locale.getDefault().language.lowercase()
    return when (lang) {
        "de" -> StringsDe
        "en" -> StringsEn
        else -> installed.firstOrNull { it.code == lang }
            ?.let { MapBackedStrings(it.strings, StringsEn) }
            ?: StringsEn
    }
}
