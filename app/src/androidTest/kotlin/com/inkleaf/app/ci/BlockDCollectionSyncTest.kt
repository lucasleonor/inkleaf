package com.inkleaf.app.ci

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.CollectionMember
import com.inkleaf.domain.source.CollectionSyncSource
import com.inkleaf.domain.source.SourceFilter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec §9 Block D — multi-source collection sync over the CI topology (A+B). Extends the
 * single-server CollectionSyncLiveTest with the multi-source dimension. Skill: komga-collection-server-sync.
 */
@RunWith(AndroidJUnit4::class)
class BlockDCollectionSyncTest {

    private lateinit var stack: CiSourceStack

    @Before fun setUp() { stack = CiSourceStack() }
    @After fun tearDown() { stack.close() }

    private suspend fun seriesRemoteId(sourceId: Long, title: String): String {
        val src = stack.activeSource.get(sourceId)!!
        return src.browse(0, SourceFilter()).items.first { it.title == title }.remoteId
    }

    private suspend fun collSource(idx: Int): Pair<Long, CollectionSyncSource> =
        stack.activeSource.allCollectionSources()[idx]

    private suspend fun cleanup(name: String) {
        for ((_, src) in stack.activeSource.allCollectionSources()) {
            src.listCollections(CollectionKind.SERIES).firstOrNull { it.name == name }
                ?.let { runCatching { src.deleteCollection(CollectionKind.SERIES, it.remoteId) } }
        }
    }

    /**
     * D15: An app collection with members from TWO servers (A: manga, B: webtoon) syncs each
     * subset to ITS source — A gets the manga collection, B the webtoon collection (same name).
     */
    @Test fun d15_cross_source_collection_syncs_each_subset_to_its_own_source() = runTest {
        stack.register(CiKomga.A, CiKomga.B)
        val sources = stack.activeSource.allCollectionSources()
        assertTrue("Two collection-capable sources expected", sources.size >= 2)
        val aId = sources.first { it.second.name.contains("A") }.first
        val bId = sources.first { it.second.name.contains("B") }.first

        val mangaRid = seriesRemoteId(aId, CiFixtures.MANGA_SERIES)
        val webtoonRid = seriesRemoteId(bId, CiFixtures.WEBTOON_SERIES)
        val name = "CI-Cross-${System.nanoTime()}"

        // Local collection with one member each from A and B.
        val localId = stack.collectionRepo.create(name, CollectionKind.SERIES)
        stack.collectionRepo.setMembers(
            localId,
            listOf(
                CollectionMember(aId, mangaRid, CiFixtures.MANGA_SERIES),
                CollectionMember(bId, webtoonRid, CiFixtures.WEBTOON_SERIES),
            ),
        )

        try {
            stack.collectionSyncManager.fullSync()

            val onA = stack.activeSource.get(aId) as CollectionSyncSource
            val onB = stack.activeSource.get(bId) as CollectionSyncSource
            val aColl = onA.listCollections(CollectionKind.SERIES).firstOrNull { it.name == name }
            val bColl = onB.listCollections(CollectionKind.SERIES).firstOrNull { it.name == name }
            assertTrue("Server A must carry the collection", aColl != null)
            assertTrue("Server B must carry the collection", bColl != null)
            assertEquals("A collection contains exactly the manga member", listOf(mangaRid), aColl!!.memberRemoteIds)
            assertEquals("B collection contains exactly the webtoon member", listOf(webtoonRid), bColl!!.memberRemoteIds)
        } finally {
            cleanup(name)
        }
    }

    /**
     * D16: removeSource(A) on a synced multi-source collection keeps the members
     * of the other source (B) locally — and deletes NOTHING on the server (invariant #2, disconnect=local).
     */
    @Test fun d16_remove_source_keeps_other_source_and_deletes_nothing_on_server() = runTest {
        stack.register(CiKomga.A, CiKomga.B)
        val sources = stack.activeSource.allCollectionSources()
        val aId = sources.first { it.second.name.contains("A") }.first
        val bId = sources.first { it.second.name.contains("B") }.first
        val mangaRid = seriesRemoteId(aId, CiFixtures.MANGA_SERIES)
        val webtoonRid = seriesRemoteId(bId, CiFixtures.WEBTOON_SERIES)
        val name = "CI-Remove-${System.nanoTime()}"

        val localId = stack.collectionRepo.create(name, CollectionKind.SERIES)
        stack.collectionRepo.setMembers(
            localId,
            listOf(
                CollectionMember(aId, mangaRid, CiFixtures.MANGA_SERIES),
                CollectionMember(bId, webtoonRid, CiFixtures.WEBTOON_SERIES),
            ),
        )

        try {
            stack.collectionSyncManager.fullSync()

            // DISCONNECT A: only local cleanup of the A members.
            stack.collectionRepo.removeSource(aId)

            val local = stack.collectionRepo.collections.first().firstOrNull { it.name == name }
            assertTrue("Collection must remain locally (B member left)", local != null)
            assertTrue(
                "A member (manga) must be gone locally, was: ${local!!.members.map { it.remoteId }}",
                local.members.none { it.remoteId == mangaRid },
            )
            assertTrue(
                "B member (webtoon) must remain locally",
                local.members.any { it.remoteId == webtoonRid },
            )

            // Server A must NOT have lost the collection (disconnect is local-only).
            val onA = stack.activeSource.get(aId) as CollectionSyncSource
            assertTrue(
                "removeSource must NOT delete the collection on server A",
                onA.listCollections(CollectionKind.SERIES).any { it.name == name },
            )
        } finally {
            cleanup(name)
        }
    }
}
