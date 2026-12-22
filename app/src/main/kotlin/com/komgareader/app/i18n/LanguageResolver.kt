package com.komgareader.app.i18n

import com.komgareader.data.plugin.LanguageSpec
import java.util.Locale

/**
 * Resolves the stored language code to the active [Strings]. Built-in `de`/`en` first; otherwise an
 * installed language plugin with that code → [MapBackedStrings] with EN fallback; otherwise [StringsEn]
 * (safe default, never null). `"auto"` (#30) follows the system locale: a supported system language
 * wins, everything else falls back to English. [locale] defaults to the system locale but can be
 * injected in tests.
 */
fun resolveStrings(code: String, installed: List<LanguageSpec>, locale: Locale = Locale.getDefault()): Strings = when (code) {
    "de" -> StringsDe
    "en" -> StringsEn
    "auto" -> resolveSystemLocale(installed, locale)
    else -> installed.firstOrNull { it.code == code }
        ?.let { MapBackedStrings(it.strings, StringsEn) }
        ?: StringsEn
}

/** System locale → supported language; unknown languages fall back to English (#30). */
private fun resolveSystemLocale(installed: List<LanguageSpec>, locale: Locale): Strings {
    val lang = locale.language.lowercase()
    return when (lang) {
        "de" -> StringsDe
        "en" -> StringsEn
        else -> installed.firstOrNull { it.code == lang }
            ?.let { MapBackedStrings(it.strings, StringsEn) }
            ?: StringsEn
    }
}
