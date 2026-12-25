package com.inkleaf.app.ci

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.inkleaf.app.data.ActiveSource
import com.inkleaf.app.data.KomgaSourceProvider
import com.inkleaf.app.data.SourceRegistration
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.repository.RoomServerRepository
import com.inkleaf.data.repository.RoomSettingsRepository
import com.inkleaf.data.repository.RoomShelfRepository
import com.inkleaf.data.security.KeystoreCredentialStore
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.domain.source.SourceManager
import com.inkleaf.plugin.host.PluginHost

/**
 * Builds a fresh, isolated source-agnostic stack for a seam test:
 * inMemory Room (no access to the real app DB) + unique keystore alias (no
 * collision with app credentials, no wipe of real data) + wired [ActiveSource].
 *
 * Mirrors the established `MixedSourcesLiveTest` setup in exactly one place (DRY).
 * [close] closes the DB — call it in `@After`.
 */
class CiSourceStack {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
    private val store = KeystoreCredentialStore("ci-seam-${System.nanoTime()}")
    private val repo = RoomServerRepository(db.serverDao(), store)
    private val sources = SourceManager()
    // PluginHost is required by the SourceRegistration contract; not exercised in the seam tests
    // (no PLUGIN source registered) — only constructed so the wiring matches production.
    private val registration = SourceRegistration(sources, KomgaSourceProvider(), PluginHost(ctx), ctx)

    val activeSource = ActiveSource(sources, repo, registration)

    /** Server/shelf/settings repos on the same inMemory DB — for VM seam tests (e.g. Groups). */
    val serverRepository = repo
    val shelfRepository = RoomShelfRepository(db.shelfDao())
    val settingsRepository = RoomSettingsRepository(db.settingsDao())

    // Collection sync wiring (identical to CollectionSyncManager production / CollectionSyncLiveTest).
    val collectionRepo = com.inkleaf.data.repository.RoomCollectionRepository(db.collectionDao())
    val collectionSyncManager = com.inkleaf.app.data.CollectionSyncManager(
        collectionRepo,
        resolver = { id -> activeSource.collectionSource(id) },
        allSources = { activeSource.allCollectionSources() },
        titleResolver = { sourceId, kind, remoteId ->
            if (kind == com.inkleaf.domain.model.CollectionKind.SERIES) {
                runCatching { activeSource.get(sourceId)?.seriesDetail(remoteId)?.title }.getOrNull()
            } else {
                null
            }
        },
    )

    /** Persists the given server configs (like the real settings flow). */
    suspend fun register(vararg configs: ServerConfig) {
        configs.forEach { repo.save(it) }
    }

    /** Removes a previously registered connection via its rowid. */
    suspend fun remove(rowId: Long) = repo.remove(rowId)

    fun close() = db.close()
}
