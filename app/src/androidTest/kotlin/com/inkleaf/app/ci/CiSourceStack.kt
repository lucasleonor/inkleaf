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
 * Baut einen frischen, isolierten quellen-agnostischen Stack für einen Seam-Test:
 * inMemory-Room (kein Zugriff auf echte App-DB) + eindeutiger Keystore-Alias (keine
 * Kollision mit App-Credentials, kein Wipe echter Daten) + verdrahtete [ActiveSource].
 *
 * Spiegelt das etablierte `MixedSourcesLiveTest`-Setup, an genau einer Stelle (DRY).
 * [close] schließt die DB — im `@After` aufrufen.
 */
class CiSourceStack {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
    private val store = KeystoreCredentialStore("ci-seam-${System.nanoTime()}")
    private val repo = RoomServerRepository(db.serverDao(), store)
    private val sources = SourceManager()
    // PluginHost wird vom SourceRegistration-Vertrag verlangt; in den Seam-Tests nicht ausgeübt
    // (keine PLUGIN-Quelle registriert) — nur konstruiert, damit die Verdrahtung wie in Produktion steht.
    private val registration = SourceRegistration(sources, KomgaSourceProvider(), PluginHost(ctx), ctx)

    val activeSource = ActiveSource(sources, repo, registration)

    /** Server-/Shelf-/Settings-Repos auf derselben inMemory-DB — für VM-Seam-Tests (z. B. Groups). */
    val serverRepository = repo
    val shelfRepository = RoomShelfRepository(db.shelfDao())
    val settingsRepository = RoomSettingsRepository(db.settingsDao())

    // Collection-Sync-Verdrahtung (identisch zu CollectionSyncManager-Produktion / CollectionSyncLiveTest).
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

    /** Persistiert die gegebenen Server-Konfigurationen (wie der echte Settings-Flow). */
    suspend fun register(vararg configs: ServerConfig) {
        configs.forEach { repo.save(it) }
    }

    /** Entfernt eine zuvor registrierte Verbindung über ihre Rowid. */
    suspend fun remove(rowId: Long) = repo.remove(rowId)

    fun close() = db.close()
}
