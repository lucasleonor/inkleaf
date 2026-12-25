package com.inkleaf.app.ci

import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.source.SourceFilter
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/** Spec §9 Block A — connection & multi-source (seam A). Live against the CI Komga instances. */
@RunWith(AndroidJUnit4::class)
class BlockAConnectionTest {

    private lateinit var stack: CiSourceStack

    @Before fun setUp() { stack = CiSourceStack() }
    @After fun tearDown() { stack.close() }

    private suspend fun titlesOf(source: com.inkleaf.domain.source.BrowsableSource): List<String> =
        source.browse(0, SourceFilter()).items.map { it.title }

    /** A1: One source connected → the source's library is browsable. */
    @Test fun a1_one_source_connected_delivers_library() = runTest {
        stack.register(CiKomga.A)
        val all = stack.activeSource.all()
        assertEquals("Exactly one source expected", 1, all.size)
        val titles = titlesOf(all.first())
        assertTrue("Manga series must appear: $titles", titles.contains(CiFixtures.MANGA_SERIES))
    }

    /** A2: n different servers (A+B) → all() aggregates both, sourceId matches per work. */
    @Test fun a2_two_different_servers_aggregated() = runTest {
        stack.register(CiKomga.A, CiKomga.B)
        val all = stack.activeSource.all()
        assertEquals("Two sources expected", 2, all.size)

        val fromA = all.first { CiFixtures.MANGA_SERIES in titlesOf(it) }
        val fromB = all.first { CiFixtures.WEBTOON_SERIES in titlesOf(it) }
        assertNotEquals("A and B must have different sourceIds", fromA.id, fromB.id)

        // Each series carries the sourceId of ITS source (not "the first/active" one).
        val mangaSeries = fromA.browse(0, SourceFilter()).items.first { it.title == CiFixtures.MANGA_SERIES }
        assertEquals("Manga series must carry sourceId of A", fromA.id, mangaSeries.sourceId)
        val webtoonSeries = fromB.browse(0, SourceFilter()).items.first { it.title == CiFixtures.WEBTOON_SERIES }
        assertEquals("Webtoon series must carry sourceId of B", fromB.id, webtoonSeries.sourceId)
    }

    /** A3a: same server registered twice → stable sourceId → one source (dedup). */
    @Test fun a3_same_server_twice_deduplicated() = runTest {
        // Second registration with identical configuration (different settings entry, same URL/creds).
        stack.register(CiKomga.A, CiKomga.A.copy(name = CiKomga.A.name))
        val all = stack.activeSource.all()
        assertEquals("Identical source may only produce ONE sourceId (deterministic hash)", 1, all.size)
    }

    /** A3b: mirror server C (same content, different URL) → two different sourceIds. */
    @Test fun a3_mirror_server_two_sources() = runTest {
        stack.register(CiKomga.A, CiKomga.C)
        val all = stack.activeSource.all()
        assertEquals("A and mirror C are two different sources", 2, all.size)
        // Same content, but separate identities.
        assertNotEquals(all[0].id, all[1].id)
    }

    /** A4: remove server → it disappears from all(), the remaining library stays. */
    @Test fun a4_remove_server_does_not_break_library() = runTest {
        stack.register(CiKomga.A, CiKomga.B)
        assertEquals(2, stack.activeSource.all().size)

        // B (second stored connection) has rowid 2 (A=1). More robust: find the rowid via configs.
        stack.remove(2)
        val all = stack.activeSource.all()
        assertEquals("One source remains after removal", 1, all.size)
        assertEquals("Remaining source is A (KOMGA, manga)", SourceKind.KOMGA, all.first().kind)
        assertTrue("A stays browsable", CiFixtures.MANGA_SERIES in titlesOf(all.first()))
    }
}
