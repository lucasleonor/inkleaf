package com.komgareader.app.ui.groups

import com.komgareader.app.data.ActiveSource
import com.komgareader.app.data.KomgaSourceProvider
import com.komgareader.app.data.SourceRegistration
import com.komgareader.domain.model.Book
import com.komgareader.domain.model.Series
import com.komgareader.domain.model.Shelf
import com.komgareader.domain.model.ShelfSource
import com.komgareader.domain.model.SourceKind
import com.komgareader.domain.repository.ServerConfig
import com.komgareader.domain.repository.ServerRepository
import com.komgareader.domain.repository.SettingsRepository
import com.komgareader.domain.repository.ShelfRepository
import com.komgareader.domain.source.BrowsableSource
import com.komgareader.domain.source.ContainerSource
import com.komgareader.domain.source.PageRef
import com.komgareader.domain.source.PagedResult
import com.komgareader.domain.source.SourceContainer
import com.komgareader.domain.source.SourceFilter
import com.komgareader.domain.source.SourceManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * R2: creating a group must carry an explicit per-source container choice, and the container
 * picker must aggregate all registered sources — not silently bind to the first source
 * ([ActiveSource.current], the removed transitional API). Uses fake sources at the network
 * boundary (same harness style as [GroupBrowseViewModelTest]); the VM ↔ [ActiveSource] ↔
 * persistence seam is exercised for real.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeEach fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterEach fun tearDown() = Dispatchers.resetMain()

    private open class FakeSource(
        override val id: Long,
        override val name: String,
        private val series: List<Series> = emptyList(),
    ) : BrowsableSource {
        override val kind = SourceKind.OPDS
        override suspend fun browse(page: Int, filter: SourceFilter): PagedResult<Series> =
            PagedResult(series, hasNextPage = false)
        override suspend fun search(query: String, page: Int): PagedResult<Series> = error("not used")
        override suspend fun books(seriesRemoteId: String): List<Book> = error("not used")
        override suspend fun seriesDetail(seriesRemoteId: String): Series? = error("not used")
        override suspend fun pages(bookRemoteId: String): List<PageRef> = error("not used")
        override suspend fun openPage(ref: PageRef): ByteArray = error("not used")
        override suspend fun downloadFile(bookRemoteId: String, onProgress: (Long, Long) -> Unit): ByteArray = error("not used")
        override suspend fun seriesIdOf(bookRemoteId: String): String = error("not used")
        override suspend fun coverBytes(remoteId: String, isSeriesCover: Boolean): ByteArray = error("not used")
    }

    private class FakeContainerSource(
        id: Long,
        name: String,
        private val containers: List<SourceContainer>,
    ) : FakeSource(id, name), ContainerSource {
        override suspend fun listContainers(): List<SourceContainer> = containers
    }

    private class FakeServerRepository(cfg: ServerConfig?) : ServerRepository {
        override val configs: Flow<List<ServerConfig>> = flowOf(listOfNotNull(cfg))
        override val config: Flow<ServerConfig?> = flowOf(cfg)
        override suspend fun save(config: ServerConfig) = error("not used")
        override suspend fun remove(id: Long) = error("not used")
        override suspend fun clear() = error("not used")
    }

    private class FakeActiveSource(private val sources: List<BrowsableSource>) : ActiveSource(
        sources = SourceManager(),
        servers = FakeServerRepository(null),
        registration = SourceRegistration(SourceManager(), KomgaSourceProvider(), mockk(relaxed = true), mockk(relaxed = true)),
    ) {
        override suspend fun get(sourceId: Long): BrowsableSource? = sources.firstOrNull { it.id == sourceId }
        override suspend fun all(): List<BrowsableSource> = sources
    }

    private class CapturingShelves : ShelfRepository {
        val added = mutableListOf<Shelf>()
        val updated = mutableListOf<Shelf>()
        override val shelves: Flow<List<Shelf>> = flowOf(emptyList())
        override suspend fun add(shelf: Shelf): Long { added += shelf; return 1L }
        override suspend fun update(shelf: Shelf) { updated += shelf }
        override suspend fun delete(id: Long) = error("not used")
    }

    private fun settings(): SettingsRepository =
        mockk(relaxed = true) { every { librariesViewMode } returns flowOf("LIST") }

    private fun vm(active: ActiveSource, shelves: ShelfRepository): GroupsViewModel =
        GroupsViewModel(
            shelfRepository = shelves,
            serverRepository = FakeServerRepository(ServerConfig("Heim", "http://h")),
            active = active,
            settings = settings(),
        )

    @Test
    fun `neue gruppe wird an der gewaehlten quelle gespeichert - nicht der ersten`() = runTest(dispatcher) {
        // Zwei Quellen registriert; #42 ist die erste (was current() liefern würde). Die Gruppe
        // wählt einen Container der ZWEITEN Quelle #99 — der persistierte Shelf muss #99 tragen.
        val s42 = FakeContainerSource(42L, "S42", listOf(SourceContainer("l42", "L42")))
        val s99 = FakeContainerSource(99L, "S99", listOf(SourceContainer("l99", "L99")))
        val shelves = CapturingShelves()
        val vm = vm(FakeActiveSource(listOf(s42, s99)), shelves)

        vm.saveGroup(0L, "Regal", listOf(ContainerOption(99L, "S99", SourceContainer("l99", "L99"))), null)
        advanceUntilIdle()

        assertEquals(listOf(ShelfSource(sourceId = 99L, containerIds = listOf("l99"))), shelves.added.single().sources)
    }

    @Test
    fun `loadContainers aggregiert optionen aus allen quellen`() = runTest(dispatcher) {
        val s42 = FakeContainerSource(42L, "S42", listOf(SourceContainer("l42", "L42")))
        val s99 = FakeContainerSource(99L, "S99", listOf(SourceContainer("l99", "L99")))
        val whole = FakeSource(7L, "S7") // keine ContainerSource → eine „ganze Quelle"-Option
        val vm = vm(FakeActiveSource(listOf(s42, s99, whole)), CapturingShelves())

        vm.loadContainers()
        advanceUntilIdle()

        val opts = vm.options.value
        assertEquals(setOf(42L, 99L, 7L), opts.map { it.sourceId }.toSet())
        assertTrue(opts.any { it.sourceId == 99L && it.container?.id == "l99" }) { "Container der zweiten Quelle fehlt" }
        assertTrue(opts.any { it.sourceId == 7L && it.container == null }) { "Container-lose Quelle braucht Ganz-Quelle-Option" }
    }

    @Test
    fun `buildShelfSources gruppiert nach quelle - ganze quelle als leere containerliste`() {
        val result = buildShelfSources(
            listOf(
                ContainerOption(42L, "S42", SourceContainer("a", "A")),
                ContainerOption(42L, "S42", SourceContainer("b", "B")),
                ContainerOption(7L, "S7", null),
            ),
        )
        assertEquals(
            listOf(
                ShelfSource(sourceId = 42L, containerIds = listOf("a", "b")),
                ShelfSource(sourceId = 7L, containerIds = emptyList()),
            ),
            result,
        )
    }
}
