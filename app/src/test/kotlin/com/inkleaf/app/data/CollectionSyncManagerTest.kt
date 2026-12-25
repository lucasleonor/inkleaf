package com.inkleaf.app.data

import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.CollectionMember
import com.inkleaf.domain.model.SyncStatus
import com.inkleaf.domain.model.UserCollection
import com.inkleaf.domain.repository.CollectionRepository
import com.inkleaf.domain.repository.CollectionSyncLink
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.source.CollectionSyncSource
import com.inkleaf.domain.model.RemoteCollection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CollectionSyncManagerTest {

    private class FakeSource(
        override val id: Long,
        private val canWrite: Boolean,
        /** SERIES collections on the server (Komga: collections). */
        val existing: MutableList<RemoteCollection> = mutableListOf(),
        /** BOOK collections on the server (Komga: readlists) — separate, otherwise SERIES appear twice. */
        val existingBooks: MutableList<RemoteCollection> = mutableListOf(),
        private val failOnCreate: Boolean = false,
        /** Simulates an unreachable source (offline): listCollections throws. */
        private val failOnList: Boolean = false,
    ) : CollectionSyncSource {
        override val name = "fake$id"
        override val kind = SourceKind.KOMGA
        var lastCreate: Pair<String, List<String>>? = null
        var lastUpdate: Triple<String, String, List<String>>? = null
        /** Names of all create() calls — for the "no push" assertion in the pullOnlySync test. */
        val createdNames = mutableListOf<String>()
        /** Names of all update() calls — an adopted (renamed) collection also counts as a push. */
        val updatedNames = mutableListOf<String>()

        private fun storeFor(kind: CollectionKind) =
            if (kind == CollectionKind.SERIES) existing else existingBooks

        override suspend fun canWriteCollections() = canWrite
        override suspend fun listCollections(kind: CollectionKind): List<RemoteCollection> {
            if (failOnList) throw RuntimeException("offline")
            return storeFor(kind).toList()
        }
        override suspend fun createCollection(kind: CollectionKind, name: String, memberRemoteIds: List<String>): RemoteCollection {
            if (failOnCreate) throw RuntimeException("boom")
            lastCreate = name to memberRemoteIds
            createdNames += name
            val rc = RemoteCollection("remote-$name-$id", name, memberRemoteIds, updatedAt = 0L)
            storeFor(kind) += rc
            return rc
        }
        override suspend fun updateCollection(kind: CollectionKind, remoteId: String, name: String, memberRemoteIds: List<String>) {
            lastUpdate = Triple(remoteId, name, memberRemoteIds)
            updatedNames += name
        }
        override suspend fun deleteCollection(kind: CollectionKind, remoteId: String) {
            storeFor(kind).removeAll { it.remoteId == remoteId }
        }
    }

    private class FakeCollectionRepo : CollectionRepository {
        /** Last written link per sourceId — the push tests check via this. */
        val links = mutableMapOf<Long, CollectionSyncLink>()
        /** Complete link table per collectionId — for fullSync (plan input). */
        val linksByCollection = mutableMapOf<Long, MutableList<CollectionSyncLink>>()
        val storedCollections = mutableMapOf<Long, UserCollection>()
        private var nextId = 1L

        fun seedCollection(name: String, kind: CollectionKind, members: List<CollectionMember>): Long {
            val id = nextId++
            storedCollections[id] = UserCollection(id, name, kind, members)
            return id
        }

        fun seedLink(link: CollectionSyncLink) {
            linksByCollection.getOrPut(link.collectionId) { mutableListOf() } += link
            links[link.sourceId] = link
        }

        override val collections: Flow<List<UserCollection>>
            get() = flowOf(storedCollections.values.toList())

        override fun syncLinks(collectionId: Long): Flow<List<CollectionSyncLink>> =
            flowOf(linksByCollection[collectionId].orEmpty().toList())

        override suspend fun create(name: String, kind: CollectionKind): Long {
            val id = nextId++
            storedCollections[id] = UserCollection(id, name, kind, emptyList())
            return id
        }

        override suspend fun rename(collectionId: Long, name: String) = error("not used")
        override suspend fun delete(collectionId: Long) { storedCollections.remove(collectionId) }

        override suspend fun setMembers(collectionId: Long, members: List<CollectionMember>) {
            storedCollections[collectionId]?.let { storedCollections[collectionId] = it.copy(members = members) }
        }

        override suspend fun updateMemberTitles(collectionId: Long, members: List<CollectionMember>) {
            // Titles only — the sync links stay untouched (exactly like the Room impl).
            storedCollections[collectionId]?.let { storedCollections[collectionId] = it.copy(members = members) }
        }

        override suspend fun addMember(collectionId: Long, member: CollectionMember) = error("not used")
        override suspend fun removeMember(collectionId: Long, sourceId: Long, remoteId: String) = error("not used")

        override suspend fun updateSyncLink(link: CollectionSyncLink) {
            links[link.sourceId] = link
            val list = linksByCollection.getOrPut(link.collectionId) { mutableListOf() }
            list.removeAll { it.sourceId == link.sourceId }
            list += link
        }

        override suspend fun get(collectionId: Long): UserCollection? = storedCollections[collectionId]
        override suspend fun removeSource(sourceId: Long) {}
    }

    @Test
    fun `push creates per-source collection with that source subset`() = runBlocking {
        val s1 = FakeSource(1, canWrite = true)
        val s2 = FakeSource(2, canWrite = true)
        val repo = FakeCollectionRepo()
        val mgr = CollectionSyncManager(repo, resolver = { id -> mapOf(1L to s1, 2L to s2)[id] }, allSources = { emptyList() }, titleResolver = { _, _, _ -> null })
        val col = UserCollection(
            id = 10, name = "Mix", kind = CollectionKind.SERIES,
            members = listOf(CollectionMember(1, "a", "A"), CollectionMember(2, "b", "B"), CollectionMember(1, "c", "C")),
        )
        mgr.push(col)
        assertEquals("a,c" to true, (s1.lastCreate!!.second.joinToString(",")) to (s1.lastCreate!!.first == "Mix"))
        assertEquals(listOf("b"), s2.lastCreate!!.second)
        assertEquals(SyncStatus.SYNCED, repo.links.getValue(1).status)
        assertEquals(SyncStatus.SYNCED, repo.links.getValue(2).status)
    }

    @Test
    fun `push adopts existing remote collection by name instead of creating`() = runBlocking {
        val s1 = FakeSource(1, canWrite = true, existing = mutableListOf(RemoteCollection("pre1", "Mix", listOf("x"), updatedAt = 0L)))
        val repo = FakeCollectionRepo()
        val mgr = CollectionSyncManager(repo, resolver = { s1 }, allSources = { emptyList() }, titleResolver = { _, _, _ -> null })
        val col = UserCollection(10, "Mix", CollectionKind.SERIES, listOf(CollectionMember(1, "a", "A")))
        mgr.push(col)
        // adopts pre1 → update instead of create
        assertNull(s1.lastCreate)
        assertEquals("pre1", s1.lastUpdate!!.first)
        assertEquals(listOf("a"), s1.lastUpdate!!.third)
    }

    @Test
    fun `push marks non-writable source FORBIDDEN, keeps local`() = runBlocking {
        val s1 = FakeSource(1, canWrite = false)
        val repo = FakeCollectionRepo()
        val mgr = CollectionSyncManager(repo, resolver = { s1 }, allSources = { emptyList() }, titleResolver = { _, _, _ -> null })
        mgr.push(UserCollection(10, "X", CollectionKind.SERIES, listOf(CollectionMember(1, "a", "A"))))
        assertEquals(SyncStatus.FORBIDDEN, repo.links.getValue(1).status)
        assertNull(s1.lastCreate)
    }

    @Test
    fun `push marks unsupported source (no CollectionSyncSource) UNSUPPORTED`() = runBlocking {
        val repo = FakeCollectionRepo()
        val mgr = CollectionSyncManager(repo, resolver = { null }, allSources = { emptyList() }, titleResolver = { _, _, _ -> null })  // e.g. OPDS
        mgr.push(UserCollection(10, "X", CollectionKind.SERIES, listOf(CollectionMember(5, "o", "O"))))
        assertEquals(SyncStatus.UNSUPPORTED, repo.links.getValue(5).status)
    }

    @Test
    fun `push isolates exception — failing source gets FORBIDDEN, other source still syncs`() = runBlocking {
        val s1 = FakeSource(1, canWrite = true, failOnCreate = true)
        val s2 = FakeSource(2, canWrite = true)
        val repo = FakeCollectionRepo()
        val mgr = CollectionSyncManager(repo, resolver = { id -> mapOf(1L to s1, 2L to s2)[id] }, allSources = { emptyList() }, titleResolver = { _, _, _ -> null })
        val col = UserCollection(
            id = 10, name = "Mix", kind = CollectionKind.SERIES,
            members = listOf(CollectionMember(1, "a", "A"), CollectionMember(2, "b", "B")),
        )
        mgr.push(col)
        assertEquals(SyncStatus.FORBIDDEN, repo.links.getValue(1).status)
        assertEquals(true, repo.links.getValue(1).dirty)
        assertEquals(SyncStatus.SYNCED, repo.links.getValue(2).status)
        assertEquals(false, repo.links.getValue(2).dirty)
    }

    @Test
    fun `push adopt stores remoteId of the adopted remote collection`() = runBlocking {
        val s1 = FakeSource(1, canWrite = true, existing = mutableListOf(RemoteCollection("pre1", "Mix", listOf("x"), updatedAt = 0L)))
        val repo = FakeCollectionRepo()
        val mgr = CollectionSyncManager(repo, resolver = { s1 }, allSources = { emptyList() }, titleResolver = { _, _, _ -> null })
        val col = UserCollection(10, "Mix", CollectionKind.SERIES, listOf(CollectionMember(1, "a", "A")))
        mgr.push(col)
        assertEquals("pre1", repo.links.getValue(1).remoteCollectionId)
        assertEquals(SyncStatus.SYNCED, repo.links.getValue(1).status)
        assertEquals(false, repo.links.getValue(1).dirty)
    }

    @Test
    fun `fullSync discovers server collection locally and returns vanished`() = runBlocking {
        // Server (source 7) has a new collection "New" that is missing locally → discovery.
        val source = FakeSource(7, canWrite = true, existing = mutableListOf(
            RemoteCollection("rc-new", "New", listOf("s1"), updatedAt = 100L),
        ))
        val repo = FakeCollectionRepo()
        // Locally: "Gone" was synced with rc-gone, server no longer has it → vanished.
        val goneId = repo.seedCollection("Gone", CollectionKind.SERIES, listOf(CollectionMember(7, "x", "X")))
        repo.seedLink(CollectionSyncLink(goneId, 7, "rc-gone", SyncStatus.SYNCED, dirty = false, updatedAt = 50L))

        val mgr = CollectionSyncManager(repo, resolver = { source }, allSources = { listOf(7L to source) }, titleResolver = { _, _, _ -> null })
        val vanished = mgr.fullSync()

        val discoveredNew = repo.storedCollections.values.filter { it.name == "New" }
        assertEquals(1, discoveredNew.size, "exactly one New created (no BOOK duplicate)")
        assertEquals(CollectionKind.SERIES, discoveredNew.first().kind)
        assertEquals(1, vanished.size)
        assertEquals("Gone", vanished.first().name)
    }

    @Test
    fun `fullSync reports no vanished when the source is unreachable (offline)`() = runBlocking {
        // Source 7 is offline (listCollections throws). A previously synced collection must NOT be
        // reported as deleted on the server just because there is no connection (offline ≠ deleted).
        val source = FakeSource(7, canWrite = true, failOnList = true)
        val repo = FakeCollectionRepo()
        val goneId = repo.seedCollection("Gone", CollectionKind.SERIES, listOf(CollectionMember(7, "x", "X")))
        repo.seedLink(CollectionSyncLink(goneId, 7, "rc-gone", SyncStatus.SYNCED, dirty = false, updatedAt = 50L))

        val mgr = CollectionSyncManager(repo, resolver = { source }, allSources = { listOf(7L to source) }, titleResolver = { _, _, _ -> null })
        val vanished = mgr.fullSync()

        assertEquals(0, vanished.size, "offline = not deleted → no vanished")
        assertEquals(1, repo.storedCollections.values.count { it.name == "Gone" }, "collection remains locally")
    }

    @Test
    fun `discovery resolves real titles instead of remoteId`() = runBlocking {
        val source = FakeSource(7, canWrite = true, existing = mutableListOf(
            RemoteCollection("rc-marvel", "Marvel", listOf("s1", "s2"), updatedAt = 100L),
        ))
        val repo = FakeCollectionRepo()
        val titles = mapOf("s1" to "Berserk", "s2" to "Saga")
        val manager = CollectionSyncManager(
            repo,
            resolver = { source },
            allSources = { listOf(7L to source) },
            titleResolver = { _, _, rid -> titles[rid] },
        )
        manager.fullSync()

        val marvel = repo.storedCollections.values.first { it.name == "Marvel" }
        assertEquals(listOf("Berserk", "Saga"), marvel.members.map { it.title })
        assertEquals(listOf("s1", "s2"), marvel.members.map { it.remoteId }) // remoteId unchanged (= link)
    }

    @Test
    fun `fullSync heals legacy titles that are still the remoteId without changing the sync link`() = runBlocking {
        // Server already knows the collection (synced) — no discovery/pull/push needed.
        val source = FakeSource(7, canWrite = true, existing = mutableListOf(
            RemoteCollection("rc-marvel", "Marvel", listOf("s1"), updatedAt = 50L),
        ))
        val repo = FakeCollectionRepo()
        // Legacy state: member was discovered BEFORE title resolution → title == remoteId.
        val colId = repo.seedCollection("Marvel", CollectionKind.SERIES, listOf(CollectionMember(7, "s1", "s1")))
        repo.seedLink(CollectionSyncLink(colId, 7, "rc-marvel", SyncStatus.SYNCED, dirty = false, updatedAt = 50L))

        val mgr = CollectionSyncManager(
            repo,
            resolver = { source },
            allSources = { listOf(7L to source) },
            titleResolver = { _, _, rid -> mapOf("s1" to "Berserk")[rid] },
        )
        mgr.fullSync()

        val healed = repo.storedCollections.getValue(colId)
        assertEquals(listOf("Berserk"), healed.members.map { it.title }, "titles healed (real title instead of remoteId)")
        assertEquals(listOf("s1"), healed.members.map { it.remoteId }, "remoteId unchanged")
        // Sync link NOT changed: remoteCollectionId stays, status SYNCED, not dirty.
        val link = repo.links.getValue(7)
        assertEquals("rc-marvel", link.remoteCollectionId, "healing must NOT null the sync link")
        assertEquals(SyncStatus.SYNCED, link.status)
        assertEquals(false, link.dirty)
    }

    @Test
    fun `pullOnlySync discovers server collection but does NOT push local ones`() = runBlocking {
        // Server (source 7) has "ServerOnly", unknown locally → must be discovered via pull.
        val source = FakeSource(7, canWrite = true, existing = mutableListOf(
            RemoteCollection("rc-server", "ServerOnly", listOf("s1"), updatedAt = 100L),
        ))
        val repo = FakeCollectionRepo()
        // Local-only "LocalOnly" with DIRTY link (remoteId=null) — in a fullSync that would be a push.
        val localOnlyId = repo.seedCollection("LocalOnly", CollectionKind.SERIES, listOf(CollectionMember(7, "x", "X")))
        repo.seedLink(CollectionSyncLink(localOnlyId, 7, null, SyncStatus.DIRTY, dirty = true, updatedAt = 0L))

        val mgr = CollectionSyncManager(repo, resolver = { source }, allSources = { listOf(7L to source) }, titleResolver = { _, _, _ -> null })
        mgr.pullOnlySync()

        // Discovery ran: the server collection ServerOnly is now present locally.
        assertTrue(
            repo.storedCollections.values.any { it.name == "ServerOnly" },
            "pullOnlySync must discover the server collection ServerOnly locally",
        )
        // NO push: LocalOnly was neither created nor updated (via adopt).
        assertTrue(
            "LocalOnly" !in source.createdNames,
            "pullOnlySync must NOT push the local collection LocalOnly to the server (create), was: ${source.createdNames}",
        )
        assertTrue(
            "LocalOnly" !in source.updatedNames,
            "pullOnlySync must NOT push LocalOnly to the server (update), was: ${source.updatedNames}",
        )
    }
}
