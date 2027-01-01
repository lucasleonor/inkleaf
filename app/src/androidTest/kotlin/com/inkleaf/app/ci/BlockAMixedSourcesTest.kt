package com.inkleaf.app.ci

import com.inkleaf.domain.model.Shelf
import com.inkleaf.domain.model.ShelfSource
import com.inkleaf.domain.source.SourceContainer
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.ContainerSource
import com.inkleaf.domain.source.SourceFilter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/**
 * Spec §9 Block A — mixed source kinds live (Komga-REST + OPDS against the same CI instance A).
 * Replaces `MixedSourcesLiveTest` (against the dedicated CI topology instead of the dev Komga).
 */
@RunWith(AndroidJUnit4::class)
class BlockAMixedSourcesTest {

    private lateinit var stack: CiSourceStack

    @Before fun setUp() { stack = CiSourceStack() }
    @After fun tearDown() { stack.close() }

    /** A5: Komga-REST + OPDS at the same time → both aggregated, both browsable, distinct IDs. */
    @Test fun a5_komga_rest_and_opds_mixed() = runTest {
        stack.register(CiKomga.A, CiKomga.A_OPDS)
        val all = stack.activeSource.all()
        assertTrue("expected at least 2 sources, got ${all.size}", all.size >= 2)
        assertTrue("Komga-REST must be among them", all.any { it.kind == SourceKind.KOMGA })
        assertTrue("OPDS must be among them", all.any { it.kind == SourceKind.OPDS })

        val komga = all.first { it.kind == SourceKind.KOMGA }
        val opds = all.first { it.kind == SourceKind.OPDS }
        assertNotEquals("sources must have distinct ids", komga.id, opds.id)

        val opdsItems = opds.browse(0, SourceFilter()).items
        assertTrue("OPDS catalog must deliver at least one work", opdsItems.isNotEmpty())
    }

    /**
     * A6 (litmus test): the same agnostic operation (`browse` via `BrowsableSource`) yields
     * a non-empty result for BOTH KOMGA AND OPDS — without a source-specific code path.
     */
    @Test fun a6_litmus_test_agnostic_via_browsable_source() = runTest {
        stack.register(CiKomga.A, CiKomga.A_OPDS)
        val all = stack.activeSource.all()
        // Identical call, no matter which concrete source is behind it.
        val agnostic: (BrowsableSource) -> Int = { /* no type check! */ 0 }
        for (s in all) {
            val items = s.browse(0, SourceFilter()).items
            assertTrue("source ${s.kind} must be browsable agnostically", items.isNotEmpty())
            agnostic(s)
        }
    }

    /**
     * R2: an app library (group) created on the SECOND source must carry that source's
     * `sourceId` — not the first one's (the bug of the removed `ActiveSource.current()`).
     * Against real mixed sources: Komga is a [ContainerSource] with real libraries, OPDS
     * is not (→ "whole source"). Container options aggregate over ALL sources; the persisted
     * [Shelf] carries the selected OPDS source, round-trip via the (inMemory) Room persistence.
     */
    @Test fun a7_group_carries_the_selected_source_not_the_first() = runTest {
        stack.register(CiKomga.A, CiKomga.A_OPDS)
        val all = stack.activeSource.all()
        val komga = all.first { it.kind == SourceKind.KOMGA }
        val opds = all.first { it.kind == SourceKind.OPDS }

        assertTrue("Komga must be a ContainerSource", komga is ContainerSource)
        val komgaLibs = (komga as ContainerSource).listContainers()
        assertTrue("Komga must deliver at least one library", komgaLibs.isNotEmpty())
        assertFalse("OPDS is not a ContainerSource → whole source", opds is ContainerSource)

        // Container selection per source: aggregated over ALL sources (Komga libraries, OPDS as whole source).
        val options = all.flatMap { source ->
            val libs = (source as? ContainerSource)
                ?.let { runCatching { it.listContainers() }.getOrDefault(emptyList()) }
                .orEmpty()
            if (libs.isEmpty()) listOf(source.id to null as SourceContainer?)
            else libs.map { source.id to it }
        }
        assertTrue("options must carry Komga containers", options.any { it.first == komga.id && it.second != null })
        assertTrue("options must carry the OPDS whole-source", options.any { it.first == opds.id && it.second == null })

        // Group on the second (OPDS) source: the persisted shelf carries the OPDS id, not Komga.
        val shelfSources = options.filter { it.first == opds.id }
            .groupBy { it.first }.map { (sourceId, opts) ->
                ShelfSource(sourceId = sourceId, containerIds = opts.mapNotNull { it.second?.id })
            }
        val shelfId = stack.shelfRepository.add(Shelf(id = 0L, name = "OPDS only", sources = shelfSources))
        val persisted = stack.shelfRepository.shelves.first().first { it.id == shelfId }
        assertEquals(listOf(opds.id), persisted.sources.map { it.sourceId })
        assertNotEquals("must NOT hang on the first source (Komga)", komga.id, persisted.sources.single().sourceId)
    }
}
