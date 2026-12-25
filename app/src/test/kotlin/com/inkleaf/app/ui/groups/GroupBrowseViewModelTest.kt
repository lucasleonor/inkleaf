package com.inkleaf.app.ui.groups

import androidx.lifecycle.SavedStateHandle
import com.inkleaf.app.data.ActiveSource
import com.inkleaf.app.data.KomgaSourceProvider
import com.inkleaf.app.data.SourceRegistration
import com.inkleaf.plugin.host.PluginHost
import io.mockk.mockk
import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.Shelf
import com.inkleaf.domain.model.ShelfSource
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.repository.DownloadRepository
import com.inkleaf.domain.repository.DownloadedBook
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.domain.repository.ServerRepository
import com.inkleaf.domain.repository.ShelfRepository
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.PageRef
import com.inkleaf.domain.source.PagedResult
import com.inkleaf.domain.source.SourceFilter
import com.inkleaf.domain.source.SourceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Proves task 11: the ViewModel loads **source-agnostically** via [ActiveSource]/
 * [BrowsableSource] — no `KomgaSourceProvider` in the constructor. An OPDS/stub/plugin
 * source would deliver the same results without changing a single line.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupBrowseViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeEach fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterEach fun tearDown() = Dispatchers.resetMain()

    private class FakeSource(
        override val id: Long = 99L,
        private val series: List<Series> = emptyList(),
    ) : BrowsableSource {
        override val name = "Fake"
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

    private class FakeServerRepository(cfg: ServerConfig?) : ServerRepository {
        override val configs: Flow<List<ServerConfig>> = flowOf(listOfNotNull(cfg))
        override val config: Flow<ServerConfig?> = flowOf(cfg)
        override suspend fun save(config: ServerConfig) = error("not used")
        override suspend fun remove(id: Long) = error("not used")
        override suspend fun clear() = error("not used")
    }

    /** Multi-source capable: resolves sources by `id`, exactly like the real [ActiveSource]. */
    private class FakeActiveSource(private val sources: List<BrowsableSource>) : ActiveSource(
        sources = SourceManager(),
        servers = FakeServerRepository(null),
        registration = SourceRegistration(SourceManager(), KomgaSourceProvider(), mockk(relaxed = true), mockk(relaxed = true)),
    ) {
        constructor(source: BrowsableSource?) : this(listOfNotNull(source))
        override suspend fun get(sourceId: Long): BrowsableSource? = sources.firstOrNull { it.id == sourceId }
        override suspend fun all(): List<BrowsableSource> = sources
    }

    private class FakeShelves(items: List<Shelf>) : ShelfRepository {
        override val shelves: Flow<List<Shelf>> = flowOf(items)
        override suspend fun add(shelf: Shelf): Long = error("not used")
        override suspend fun update(shelf: Shelf) = error("not used")
        override suspend fun delete(id: Long) = error("not used")
    }

    private class FakeDownloads : DownloadRepository {
        override val downloads: Flow<List<DownloadedBook>> = flowOf(emptyList())
        override suspend fun get(bookRemoteId: String): DownloadedBook? = null
        override suspend fun put(book: DownloadedBook) = error("not used")
        override suspend fun remove(bookRemoteId: String) = error("not used")
        override suspend fun removeBySourceId(sourceId: Long) = error("not used")
    }

    private fun series(remoteId: String, sourceId: Long = 99L) =
        Series(id = 0, sourceId = sourceId, remoteId = remoteId, title = remoteId)

    @Test
    fun `state loads series via active source (source-agnostic)`() = runTest(dispatcher) {
        val shelf = Shelf(id = 1L, name = "Shelf", sources = listOf(ShelfSource(sourceId = 99L, containerIds = emptyList())))
        val vm = GroupBrowseViewModel(
            savedStateHandle = SavedStateHandle(mapOf("shelfId" to 1L)),
            shelfRepository = FakeShelves(listOf(shelf)),
            serverRepository = FakeServerRepository(ServerConfig("Home", "http://h")),
            active = FakeActiveSource(FakeSource(series = listOf(series("a"), series("b"), series("c")))),
            downloadRepository = FakeDownloads(),
        )

        // Keep a subscriber so the WhileSubscribed flow runs.
        val seen = mutableListOf<GroupBrowseUiState>()
        val job = backgroundScope.launch { vm.state.collect { seen += it } }
        advanceUntilIdle()
        job.cancel()

        val content = seen.last() as GroupBrowseUiState.Content
        assertEquals(3, content.series.size)
        assertEquals(listOf("a", "b", "c"), content.series.map { it.remoteId })
    }

    @Test
    fun `state merges series from all sources of the shelf - not just the first`() = runTest(dispatcher) {
        // Shelf references TWO sources; each delivers its own series. If the VM only accessed
        // "the first/active" one, the series of the second source (b) would be missing → merge would break.
        val shelf = Shelf(
            id = 1L, name = "Shelf",
            sources = listOf(
                ShelfSource(sourceId = 42L, containerIds = emptyList()),
                ShelfSource(sourceId = 99L, containerIds = emptyList()),
            ),
        )
        val first = FakeSource(id = 42L, series = listOf(series("a", 42L)))
        val second = FakeSource(id = 99L, series = listOf(series("b", 99L)))
        val vm = GroupBrowseViewModel(
            savedStateHandle = SavedStateHandle(mapOf("shelfId" to 1L)),
            shelfRepository = FakeShelves(listOf(shelf)),
            serverRepository = FakeServerRepository(ServerConfig("Home", "http://h")),
            active = FakeActiveSource(listOf(first, second)),
            downloadRepository = FakeDownloads(),
        )

        val seen = mutableListOf<GroupBrowseUiState>()
        val job = backgroundScope.launch { vm.state.collect { seen += it } }
        advanceUntilIdle()
        job.cancel()

        val content = seen.last() as GroupBrowseUiState.Content
        assertEquals(listOf("a", "b"), content.series.map { it.remoteId })
    }
}
