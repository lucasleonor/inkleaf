package com.inkleaf.domain.source

import com.inkleaf.domain.model.SourceKind
import java.security.MessageDigest

/**
 * Generates globally unique, deterministic 64-bit source IDs without a central
 * registry — analogous to Mihon's source ID. This way multiple servers/sources
 * coexist stably. ID 0 is reserved for the local source.
 */
object SourceId {

    const val LOCAL: Long = 0L

    /**
     * Transient source for an externally-opened file (VIEW intent). Distinct from
     * [LOCAL] (0) so `LocalDownloadSync` — which only reconciles sourceId == LOCAL —
     * never touches these rows. `of()` results are always >= 0 via `and Long.MAX_VALUE`,
     * so the small constant 1 cannot collide with a generated id.
     */
    const val EXTERNAL: Long = 1L

    fun of(name: String, kind: SourceKind, config: String): Long {
        val key = "${name.lowercase()}/${kind.name}/$config"
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        var id = 0L
        for (i in 0 until 8) {
            id = (id shl 8) or (digest[i].toLong() and 0xff)
        }
        return id and Long.MAX_VALUE // clear sign bit → always >= 0
    }
}
