package com.inkleaf.app.i18n

import com.inkleaf.data.plugin.LanguageSpec

/**
 * Resolves the stored language code to the active [Strings]. Built-in `de`/`en` first; otherwise an
 * installed language plugin with that code → [MapBackedStrings] with EN fallback; otherwise [StringsEn]
 * (safe default, never null).
 */
fun resolveStrings(code: String, installed: List<LanguageSpec>): Strings = when (code) {
    "de" -> StringsDe
    "en" -> StringsEn
    else -> installed.firstOrNull { it.code == code }
        ?.let { MapBackedStrings(it.strings, StringsEn) }
        ?: StringsEn
}
