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
 * Spec §9 Block A — gemischte Quellenarten live (Komga-REST + OPDS gegen dieselbe CI-Instanz A).
 * Löst `MixedSourcesLiveTest` ab (gegen die dedizierte CI-Topologie statt der Dev-Komga).
 */
@RunWith(AndroidJUnit4::class)
class BlockAMixedSourcesTest {

    private lateinit var stack: CiSourceStack

    @Before fun setUp() { stack = CiSourceStack() }
    @After fun tearDown() { stack.close() }

    /** A5: Komga-REST + OPDS gleichzeitig → beide aggregiert, beide browsebar, verschiedene IDs. */
    @Test fun a5_komga_rest_und_opds_gemischt() = runTest {
        stack.register(CiKomga.A, CiKomga.A_OPDS)
        val all = stack.activeSource.all()
        assertTrue("Mind. 2 Quellen erwartet, war ${all.size}", all.size >= 2)
        assertTrue("Komga-REST muss dabei sein", all.any { it.kind == SourceKind.KOMGA })
        assertTrue("OPDS muss dabei sein", all.any { it.kind == SourceKind.OPDS })

        val komga = all.first { it.kind == SourceKind.KOMGA }
        val opds = all.first { it.kind == SourceKind.OPDS }
        assertNotEquals("Quellen müssen verschiedene IDs haben", komga.id, opds.id)

        val opdsItems = opds.browse(0, SourceFilter()).items
        assertTrue("OPDS-Katalog muss mind. ein Werk liefern", opdsItems.isNotEmpty())
    }

    /**
     * A6 (Lackmustest): dieselbe agnostische Operation (`browse` über `BrowsableSource`) liefert
     * für KOMGA UND OPDS ein nicht-leeres Ergebnis — ohne quellen-spezifischen Code-Pfad.
     */
    @Test fun a6_lackmustest_agnostisch_ueber_browsable_source() = runTest {
        stack.register(CiKomga.A, CiKomga.A_OPDS)
        val all = stack.activeSource.all()
        // Identischer Aufruf, egal welche konkrete Quelle dahinter steckt.
        val agnostic: (BrowsableSource) -> Int = { /* keine Typprüfung! */ 0 }
        for (s in all) {
            val items = s.browse(0, SourceFilter()).items
            assertTrue("Quelle ${s.kind} muss agnostisch browsebar sein", items.isNotEmpty())
            agnostic(s)
        }
    }

    /**
     * R2: eine App-Bibliothek (Gruppe), die an der ZWEITEN Quelle erstellt wird, muss deren
     * `sourceId` tragen — nicht die der ersten (der Bug des entfernten `ActiveSource.current()`).
     * Gegen echte gemischte Quellen: Komga ist eine [ContainerSource] mit echten Libraries, OPDS
     * nicht (→ „ganze Quelle"). Container-Optionen aggregieren über ALLE Quellen; der persistierte
     * [Shelf] trägt die gewählte OPDS-Quelle, round-trip über die (inMemory-)Room-Persistenz.
     */
    @Test fun a7_gruppe_traegt_gewaehlte_quelle_nicht_die_erste() = runTest {
        stack.register(CiKomga.A, CiKomga.A_OPDS)
        val all = stack.activeSource.all()
        val komga = all.first { it.kind == SourceKind.KOMGA }
        val opds = all.first { it.kind == SourceKind.OPDS }

        assertTrue("Komga muss eine ContainerSource sein", komga is ContainerSource)
        val komgaLibs = (komga as ContainerSource).listContainers()
        assertTrue("Komga muss mind. eine Library liefern", komgaLibs.isNotEmpty())
        assertFalse("OPDS ist keine ContainerSource → ganze Quelle", opds is ContainerSource)

        // Container-Auswahl pro Quelle: über ALLE Quellen aggregiert (Komga-Libraries, OPDS als ganze Quelle).
        val options = all.flatMap { source ->
            val libs = (source as? ContainerSource)
                ?.let { runCatching { it.listContainers() }.getOrDefault(emptyList()) }
                .orEmpty()
            if (libs.isEmpty()) listOf(source.id to null as SourceContainer?)
            else libs.map { source.id to it }
        }
        assertTrue("Optionen müssen Komga-Container tragen", options.any { it.first == komga.id && it.second != null })
        assertTrue("Optionen müssen die OPDS-Ganz-Quelle tragen", options.any { it.first == opds.id && it.second == null })

        // Gruppe an der zweiten (OPDS-)Quelle: persistierter Shelf trägt OPDS-Id, nicht Komga.
        val shelfSources = options.filter { it.first == opds.id }
            .groupBy { it.first }.map { (sourceId, opts) ->
                ShelfSource(sourceId = sourceId, containerIds = opts.mapNotNull { it.second?.id })
            }
        val shelfId = stack.shelfRepository.add(Shelf(id = 0L, name = "Nur OPDS", sources = shelfSources))
        val persisted = stack.shelfRepository.shelves.first().first { it.id == shelfId }
        assertEquals(listOf(opds.id), persisted.sources.map { it.sourceId })
        assertNotEquals("Darf NICHT an der ersten Quelle (Komga) hängen", komga.id, persisted.sources.single().sourceId)
    }
}
