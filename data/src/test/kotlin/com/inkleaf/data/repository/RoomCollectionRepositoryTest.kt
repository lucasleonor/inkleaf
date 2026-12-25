package com.inkleaf.data.repository

import com.inkleaf.data.db.CollectionDao
import com.inkleaf.data.db.CollectionEntity
import com.inkleaf.data.db.CollectionMemberEntity
import com.inkleaf.data.db.CollectionSyncLinkEntity
import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.CollectionMember
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** In-memory fake of the CollectionDao — tests the mapping/sync logic without real Room. */
private class FakeCollectionDao : CollectionDao {
    val collections = MutableStateFlow<List<CollectionEntity>>(emptyList())
    val members = MutableStateFlow<List<CollectionMemberEntity>>(emptyList())
    val links = MutableStateFlow<List<CollectionSyncLinkEntity>>(emptyList())
    private var nextId = 1L

    override fun observeCollections(): Flow<List<CollectionEntity>> = collections
    override fun observeMembers(): Flow<List<CollectionMemberEntity>> = members
    override fun observeLinks(collectionId: Long): Flow<List<CollectionSyncLinkEntity>> =
        links.map { it.filter { l -> l.collectionId == collectionId } }

    override suspend fun getCollection(id: Long): CollectionEntity? =
        collections.value.firstOrNull { it.id == id }

    override suspend fun getMembers(id: Long): List<CollectionMemberEntity> =
        members.value.filter { it.collectionId == id }.sortedBy { it.position }

    override suspend fun insertCollection(entity: CollectionEntity): Long {
        val id = if (entity.id == 0L) nextId++ else entity.id
        collections.value = collections.value.filterNot { it.id == id } + entity.copy(id = id)
        return id
    }

    override suspend fun renameCollection(id: Long, name: String) {
        collections.value = collections.value.map { if (it.id == id) it.copy(name = name) else it }
    }

    override suspend fun deleteCollection(id: Long) {
        collections.value = collections.value.filterNot { it.id == id }
    }

    override suspend fun clearMembers(id: Long) {
        members.value = members.value.filterNot { it.collectionId == id }
    }

    override suspend fun insertMembers(newMembers: List<CollectionMemberEntity>) {
        members.value = members.value + newMembers
    }

    override suspend fun upsertLink(link: CollectionSyncLinkEntity) {
        links.value = links.value.filterNot {
            it.collectionId == link.collectionId && it.sourceId == link.sourceId
        } + link
    }

    override suspend fun clearLinks(id: Long) {
        links.value = links.value.filterNot { it.collectionId == id }
    }

    override suspend fun collectionIdsWithMemberSource(sourceId: Long): List<Long> =
        members.value.filter { it.sourceId == sourceId }.map { it.collectionId }.distinct()

    override suspend fun collectionIdsWithLinkSource(sourceId: Long): List<Long> =
        links.value.filter { it.sourceId == sourceId }.map { it.collectionId }.distinct()

    override suspend fun clearMembersForSource(sourceId: Long) {
        members.value = members.value.filterNot { it.sourceId == sourceId }
    }

    override suspend fun clearLinksForSource(sourceId: Long) {
        links.value = links.value.filterNot { it.sourceId == sourceId }
    }

    override suspend fun memberCount(id: Long): Int =
        members.value.count { it.collectionId == id }

    override suspend fun linkCount(id: Long): Int =
        links.value.count { it.collectionId == id }
}

class RoomCollectionRepositoryTest {

    @Test
    fun `create then setMembers yields ordered canonical collection`() = runTest {
        val dao = FakeCollectionDao()
        val repo = RoomCollectionRepository(dao)

        val id = repo.create("Reading now", CollectionKind.SERIES)
        repo.setMembers(id, listOf(CollectionMember(1, "a", "A"), CollectionMember(2, "b", "B")))

        val c = repo.collections.first().single()
        assertEquals("Reading now", c.name)
        assertEquals(listOf("a", "b"), c.members.map { it.remoteId })

        val linksList = repo.syncLinks(id).first()
        val linksMap = linksList.associateBy { link -> link.sourceId }
        assertEquals(true, linksMap.getValue(1L).dirty)
        assertEquals(true, linksMap.getValue(2L).dirty)
    }

    @Test
    fun `delete clears members and syncLinks too — no orphans`() = runTest {
        val dao = FakeCollectionDao()
        val repo = RoomCollectionRepository(dao)

        val id = repo.create("Orphan test", CollectionKind.SERIES)
        repo.setMembers(id, listOf(CollectionMember(1, "a", "A"), CollectionMember(2, "b", "B")))

        // Before deleting: collection + members + links present
        assertEquals(1, repo.collections.first().size)
        assertEquals(2, repo.syncLinks(id).first().size)

        repo.delete(id)

        // collection gone
        assertTrue(repo.collections.first().isEmpty(), "collections should be empty after delete")
        // get() returns null
        assertEquals(null, repo.get(id), "get(id) should return null after delete")
        // no orphaned sync links
        assertTrue(repo.syncLinks(id).first().isEmpty(), "syncLinks should be empty — no orphans")
        // no orphaned members in the DAO
        assertTrue(dao.members.value.none { it.collectionId == id }, "dao.members should contain no orphan rows")
    }

    @Test
    fun `removeSource deletes members and links of only this source`() = runTest {
        val dao = FakeCollectionDao()
        val repo = RoomCollectionRepository(dao)

        // One collection across two sources (src=7 and src=8).
        val id = repo.create("Gemischt", CollectionKind.SERIES)
        repo.setMembers(
            id,
            listOf(CollectionMember(7, "s7a", "S7A"), CollectionMember(8, "s8a", "S8A")),
        )

        repo.removeSource(7)

        // Collection is preserved, only the src7 members are gone, src8 remains.
        val c = repo.collections.first().single()
        assertEquals(id, c.id)
        assertEquals(listOf(8L), c.members.map { it.sourceId })
        assertTrue(dao.members.value.none { it.sourceId == 7L }, "src7 members should be gone")
        assertTrue(dao.members.value.any { it.sourceId == 8L }, "src8 members should remain")
        // sync links analogous: src7 link gone, src8 link remains.
        assertTrue(dao.links.value.none { it.sourceId == 7L }, "src7 link should be gone")
        assertTrue(dao.links.value.any { it.sourceId == 8L }, "src8 link should remain")
    }

    @Test
    fun `removeSource removes a pure single-source collection entirely`() = runTest {
        val dao = FakeCollectionDao()
        val repo = RoomCollectionRepository(dao)

        // Collection with only src7 members (+ src7 link via setMembers).
        val id = repo.create("Only source 7", CollectionKind.SERIES)
        repo.setMembers(id, listOf(CollectionMember(7, "s7a", "S7A")))

        repo.removeSource(7)

        // Became completely empty AND was touched by src7 -> collection deleted entirely.
        assertTrue(repo.collections.first().isEmpty(), "collections should be empty")
        assertEquals(null, repo.get(id), "get(id) should return null")
        assertTrue(dao.members.value.isEmpty(), "no orphan members")
        assertTrue(dao.links.value.isEmpty(), "no orphan links")
    }

    @Test
    fun `removeSource leaves a foreign empty collection untouched`() = runTest {
        val dao = FakeCollectionDao()
        val repo = RoomCollectionRepository(dao)

        // A: freshly created, without members/links — never touched by src7.
        val idA = repo.create("Empty-A", CollectionKind.SERIES)
        // B: only src7 members.
        val idB = repo.create("Source-7-B", CollectionKind.SERIES)
        repo.setMembers(idB, listOf(CollectionMember(7, "s7a", "S7A")))

        repo.removeSource(7)

        // B gone (empty + touched), A preserved (never touched -> not in 'affected').
        val remaining = repo.collections.first()
        assertEquals(listOf(idA), remaining.map { it.id })
        assertEquals(null, repo.get(idB), "B should be deleted")
    }
}
