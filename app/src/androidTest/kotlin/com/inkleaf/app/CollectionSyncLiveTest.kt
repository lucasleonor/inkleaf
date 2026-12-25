package com.inkleaf.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.app.data.ActiveSource
import com.inkleaf.app.data.CollectionSyncManager
import com.inkleaf.app.data.KomgaSourceProvider
import com.inkleaf.app.data.SourceRegistration
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.repository.RoomCollectionRepository
import com.inkleaf.data.repository.RoomServerRepository
import com.inkleaf.data.security.KeystoreCredentialStore
import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.CollectionMember
import com.inkleaf.domain.source.SourceManager
import com.inkleaf.plugin.host.PluginHost
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * E2E proof for the bidirectional collection sync against the local test Komga
 * (from the emulator via 10.0.2.2:25600). Registers ONE Komga REST source (admin key →
 * canWriteCollections()=true) and wires a real [CollectionSyncManager] via
 * [RoomCollectionRepository] + [ActiveSource] (agnostic seam A).
 *
 * Test 1 (discovery, server→app) is the core scenario: a collection created directly on the
 * server is pulled into the empty app by [CollectionSyncManager.fullSync].
 * Test 2 (push→server change→pull, LWW) proves the other direction + last-writer-wins.
 *
 * Each test cleans up its server collection in finally again, so repeated runs
 * do not accumulate collections on the server.
 */
@RunWith(AndroidJUnit4::class)
class CollectionSyncLiveTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: RoomServerRepository
    private lateinit var activeSource: ActiveSource
    private lateinit var collectionRepo: RoomCollectionRepository
    private lateinit var manager: CollectionSyncManager

    private companion object {
        const val BERSERK_SERIES_ID = "0QKVPRDV0293Z"
        const val SAGA_SERIES_ID = "0QKVPRDV42BFC"
    }

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        // Unique keystore name per run — works around the known prefs-wipe isolation bug.
        val store = KeystoreCredentialStore("collsync-live-${System.nanoTime()}")
        repo = RoomServerRepository(db.serverDao(), store)
        val sources = SourceManager()
        val registration = SourceRegistration(sources, KomgaSourceProvider(), PluginHost(ctx), ctx)
        activeSource = ActiveSource(sources, repo, registration)
        collectionRepo = RoomCollectionRepository(db.collectionDao())
        manager = CollectionSyncManager(
            collectionRepo,
            resolver = { id -> activeSource.collectionSource(id) },
            allSources = { activeSource.allCollectionSources() },
            titleResolver = { sourceId, kind, remoteId ->
                if (kind == CollectionKind.SERIES) {
                    runCatching { activeSource.get(sourceId)?.seriesDetail(remoteId)?.title }.getOrNull()
                } else {
                    null
                }
            },
        )
    }

    @After fun tearDown() = db.close()

    private suspend fun registerKomga() {
        repo.save(LocalTestServer.config(name = "Komga-REST"))
    }

    @Test fun discovery_pulls_server_collection_into_empty_app() = runTest {
        registerKomga()

        // Resolve the live source (exactly the one registered Komga source).
        val src = activeSource.allCollectionSources().first().second

        val uniqueName = "E2E-Discovery-${System.nanoTime()}"

        // SEED ON THE SERVER — independent of the pull path (direct source call).
        src.createCollection(CollectionKind.SERIES, uniqueName, listOf(BERSERK_SERIES_ID))

        try {
            // Precondition: the app does not know this collection yet.
            assertTrue(
                "Local DB must not know '$uniqueName' before the sync",
                collectionRepo.collections.first().none { it.name == uniqueName },
            )

            // ACT: full bidirectional sync → discovery pulls the server collection in.
            manager.fullSync()

            // ASSERT: discovered locally …
            val discovered = collectionRepo.collections.first().firstOrNull { it.name == uniqueName }
            assertTrue(
                "Collection '$uniqueName' must be discovered locally after fullSync()",
                discovered != null,
            )
            // … with the Berserk series as a member.
            assertTrue(
                "Discovered collection must carry member remoteId=$BERSERK_SERIES_ID, " +
                    "was: ${discovered!!.members.map { it.remoteId }}",
                discovered.members.any { it.remoteId == BERSERK_SERIES_ID },
            )
        } finally {
            // ALWAYS clean up — even on failure.
            src.listCollections(CollectionKind.SERIES)
                .firstOrNull { it.name == uniqueName }
                ?.let { src.deleteCollection(CollectionKind.SERIES, it.remoteId) }
        }
    }

    @Test fun push_then_server_change_is_pulled() = runTest {
        registerKomga()

        val resolved = activeSource.allCollectionSources().first()
        val src = resolved.second
        val sourceId = resolved.first

        val uniqueName = "E2E-PushPull-${System.nanoTime()}"

        // Create locally, with Berserk as the only member.
        val localId = collectionRepo.create(uniqueName, CollectionKind.SERIES)
        collectionRepo.setMembers(
            localId,
            listOf(CollectionMember(sourceId, BERSERK_SERIES_ID, "Berserk")),
        )

        try {
            // PUSH: fullSync pushes the local collection to the server (link → SYNCED).
            manager.fullSync()

            val onServer = src.listCollections(CollectionKind.SERIES).firstOrNull { it.name == uniqueName }
            assertTrue("Collection '$uniqueName' must exist on the server after push", onServer != null)
            assertTrue(
                "Server collection must carry Berserk as a member",
                onServer!!.memberRemoteIds.contains(BERSERK_SERIES_ID),
            )

            // Simulate an offline server change: the server swaps the member to Saga and
            // bumps lastModifiedDate. (Komga rejects an EMPTY member list with HTTP 400 —
            // a collection needs at least one series; hence swap to a DIFFERENT series
            // instead of emptying.) Since the push set the local link updatedAt to the server
            // state at push time and this update happens AFTER that, the server wins per LWW.
            src.updateCollection(CollectionKind.SERIES, onServer.remoteId, uniqueName, listOf(SAGA_SERIES_ID))

            // Artificially stamp the local link as "old" so the server state is unambiguously newer
            // (otherwise, with ~equal timestamps, the LWW tie would favor local → pull skipped, test flake).
            val link = collectionRepo.syncLinks(localId).first().first()
            collectionRepo.updateSyncLink(link.copy(updatedAt = 1L))

            // PULL: fullSync pulls the server member list (LWW, server newer).
            manager.fullSync()

            val afterPull = collectionRepo.collections.first().firstOrNull { it.name == uniqueName }
            assertTrue("Local collection '$uniqueName' must still exist after pull", afterPull != null)
            assertEquals(
                "Local collection must carry exactly the server member Saga after pull (LWW server newer), " +
                    "was: ${afterPull!!.members.map { it.remoteId }}",
                listOf(SAGA_SERIES_ID),
                afterPull.members.map { it.remoteId },
            )
        } finally {
            src.listCollections(CollectionKind.SERIES)
                .firstOrNull { it.name == uniqueName }
                ?.let { src.deleteCollection(CollectionKind.SERIES, it.remoteId) }
        }
    }

    /**
     * Disconnect+reconnect must NOT delete or empty anything on the server: disconnect is
     * local-only, reconnect is pull-only. Proves both user concerns: (1) disconnect does not
     * delete on the server, (2) the reconnect pull does not push/delete, it only rediscovers.
     */
    @Test fun reconnect_pulls_only_and_deletes_nothing_on_server() = runTest {
        registerKomga()

        val resolved = activeSource.allCollectionSources().first()
        val src = resolved.second
        val sourceId = resolved.first

        val uniqueName = "E2E-Reconnect-${System.nanoTime()}"

        // Create locally with Berserk as the only member, then push to the server via fullSync.
        val localId = collectionRepo.create(uniqueName, CollectionKind.SERIES)
        collectionRepo.setMembers(
            localId,
            listOf(CollectionMember(sourceId, BERSERK_SERIES_ID, "Berserk")),
        )

        try {
            manager.fullSync()
            assertTrue(
                "Collection '$uniqueName' must exist on the server after push",
                src.listCollections(CollectionKind.SERIES).any { it.name == uniqueName },
            )

            // DISCONNECT: clean up locally only (exactly what removeServer does via removeSource).
            collectionRepo.removeSource(sourceId)
            assertTrue(
                "After disconnect, '$uniqueName' must NO longer exist locally",
                collectionRepo.collections.first().none { it.name == uniqueName },
            )
            assertTrue(
                "Disconnect must NOT delete the collection on the server",
                src.listCollections(CollectionKind.SERIES).any { it.name == uniqueName },
            )

            // RECONNECT: pull-only pulls the server collection back in.
            manager.pullOnlySync()
            val rediscovered = collectionRepo.collections.first().firstOrNull { it.name == uniqueName }
            assertTrue(
                "pullOnlySync must rediscover '$uniqueName' locally",
                rediscovered != null,
            )
            assertTrue(
                "Rediscovered collection must carry Berserk as a member, " +
                    "was: ${rediscovered!!.members.map { it.remoteId }}",
                rediscovered.members.any { it.remoteId == BERSERK_SERIES_ID },
            )
            // The pull must NOT have emptied or deleted the server collection.
            val onServerAfter = src.listCollections(CollectionKind.SERIES).firstOrNull { it.name == uniqueName }
            assertTrue("Pull-only must NOT delete '$uniqueName' on the server", onServerAfter != null)
            assertTrue(
                "Pull-only must NOT empty '$uniqueName' on the server, " +
                    "was: ${onServerAfter!!.memberRemoteIds}",
                onServerAfter.memberRemoteIds.contains(BERSERK_SERIES_ID),
            )
        } finally {
            src.listCollections(CollectionKind.SERIES)
                .firstOrNull { it.name == uniqueName }
                ?.let { src.deleteCollection(CollectionKind.SERIES, it.remoteId) }
        }
    }
}
