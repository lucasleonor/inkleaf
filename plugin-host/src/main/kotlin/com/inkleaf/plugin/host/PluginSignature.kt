package com.inkleaf.plugin.host

import java.security.MessageDigest

/** Pure helpers for the signature cert digest (TOFU pinning). Separates the pure hash/comparison logic
 *  from the Android PackageManager query so it stays unit-testable. */
object PluginSignature {
    /** SHA-256 hex (lowercase, without separators) of the raw certificate bytes. */
    fun sha256(certBytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(certBytes)
            .joinToString("") { "%02x".format(it) }

    /** Compares two digests case-insensitively and whitespace-tolerantly. */
    fun matches(pinned: String, actual: String): Boolean =
        pinned.trim().equals(actual.trim(), ignoreCase = true)
}
