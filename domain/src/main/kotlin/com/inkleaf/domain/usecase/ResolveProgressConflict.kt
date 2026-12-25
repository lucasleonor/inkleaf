package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.ReadProgress

/**
 * Offline-first conflict rule on sync: the newest state (highest updatedAt)
 * wins. On a tie the local state wins. If the remote state is missing,
 * the local one is kept.
 */
class ResolveProgressConflict {

    operator fun invoke(local: ReadProgress, remote: ReadProgress?): ReadProgress {
        if (remote == null) return local
        return if (remote.updatedAt > local.updatedAt) remote else local
    }
}
