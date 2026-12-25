package com.inkleaf.domain.repository

/**
 * Normalizes Komga server URLs entered by the user.
 * Ensures that a complete API base path (`/api/v1/`) is always present.
 */
object KomgaUrl {

    /** Normalizes a user-entered server URL to `<base>/api/v1/`. */
    fun normalize(input: String): String {
        var url = input.trim()
        if (!url.contains("://")) url = "https://$url"
        url = url.trimEnd('/')
        val apiVersionPattern = Regex("/api/v\\d+$")
        if (!apiVersionPattern.containsMatchIn(url)) url = "$url/api/v1"
        return "$url/"
    }
}
