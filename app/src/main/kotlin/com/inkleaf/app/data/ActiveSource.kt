package com.inkleaf.app.data

import com.inkleaf.domain.repository.ServerRepository
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.CollectionSyncSource
import com.inkleaf.domain.source.SourceManager
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** The agnostic Sources-Boundary for ViewModels: provides Sources as [BrowsableSource],
 *  never as concrete type. No ViewModel knows KomgaSourceProvider  -  see rule
 *  source-agnostic-integration.
 *
 *  **Multi-Source (generic):** It can arbitrary many Connections simultaneously configured
 *  be (n Komga, OPDS, later Plugin-Server, mixed). [all] provides all active Sources for
 *  the Library-Aggregation, [get] exact the to a `sourceId` (for a certain Work).
 *  It there aware **no** "first/active Source"-Abbreviation: `current()` was a Work-Resolver-Bug
 *  (band everything to the first Source) and is removed  -  Consumer resolve per Work over [get] on or
 *  aggregate over [all].
 *
 *  `open`, so Consumers in Unit-Test a feste Source deliver can, without a real
 *  (network-bound) Source to. */
@Singleton
open class ActiveSource @Inject constructor(
    private val sources: SourceManager,
    private val servers: ServerRepository,
    private val registration: SourceRegistration,
) {
    /** Places all configured Sources registered safe and provides the to [sourceId] (or null). */
    open suspend fun get(sourceId: Long): BrowsableSource? {
        syncAll()
        return sources.get(sourceId) as? BrowsableSource
    }

    /** All active Sources (for the Aggregation over several Server). */
    open suspend fun all(): List<BrowsableSource> {
        val ids = syncAll()
        return ids.mapNotNull { sources.get(it) as? BrowsableSource }
    }

    /** Source as Schreib-Capability, or null if they no Collections write can. */
    open suspend fun collectionSource(sourceId: Long): CollectionSyncSource? {
        syncAll()
        return sources.get(sourceId) as? CollectionSyncSource
    }

    /** All active, writable Collection-Sources with their sourceId (for the Full-Sync). */
    open suspend fun allCollectionSources(): List<Pair<Long, CollectionSyncSource>> {
        val ids = syncAll()
        return ids.mapNotNull { id -> (sources.get(id) as? CollectionSyncSource)?.let { id to it } }
    }

    private suspend fun syncAll(): Set<Long> = registration.sync(servers.configs.first())
}
