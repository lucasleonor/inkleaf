package com.inkleaf.domain.source

import com.inkleaf.domain.model.SourceKind

/**
 * Placeholder source for library entries whose real source is (not yet)
 * available (removed server, uninstalled plugin). Keeps title/ID so the
 * library never breaks. Browsing/sync deliberately fail.
 */
data class StubSource(
    override val id: Long,
    override val name: String,
) : MediaSource {
    override val kind: SourceKind = SourceKind.UNKNOWN
}
