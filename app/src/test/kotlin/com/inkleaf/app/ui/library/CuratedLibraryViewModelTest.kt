package com.inkleaf.app.ui.library

import com.inkleaf.app.data.ActiveSource
import com.inkleaf.app.data.KomgaSourceProvider
import com.inkleaf.app.data.SourceRegistration
import com.inkleaf.domain.eink.EinkContext
import com.inkleaf.domain.eink.EinkContextProfile
import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.model.LibraryEntry
import com.inkleaf.domain.model.LibrarySortOrder
import com.inkleaf.domain.model.ScreenSaverOrientation
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.model.WebtoonNavMode
import com.inkleaf.domain.render.NovelFonts
import com.inkleaf.domain.repository.LibraryRepository
import com.inkleaf.domain.repository.LocalReadProgress
import com.inkleaf.domain.repository.ReadProgressRepository
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.domain.repository.ServerRepository
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.PageRef
import com.inkleaf.domain.source.PagedResult
import com.inkleaf.domain.source.SourceFilter
import com.inkleaf.domain.source.SourceManager
import io.mockk.mockk
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CuratedLibraryViewModelTest {

    /**
     * runTest with a Main dispatcher installed — ViewModels use viewModelScope (Dispatchers.Main).
     * VMs created via [vm] are cancelled and joined BEFORE Dispatchers.resetMain(): the stateIn
     * upstreams keep running in the background and would touch Main after the reset otherwise.
     */
    private val createdVms = mutableListOf<CuratedLibraryViewModel>()

    private fun vm(
        library: LibraryRepository,
        settings: SettingsRepository,
        active: ActiveSource,
        progress: ReadProgressRepository,
    ): CuratedLibraryViewModel = CuratedLibraryViewModel(library, settings, active, progress).also { createdVms.add(it) }

    /** Cancels the VM's scope via onCleared so no coroutine touches Main after resetMain. */
    private fun clearViewModel(vm: ViewModel) {
        val clear = runCatching { ViewModel::class.java.getDeclaredMethod("clear\$lifecycle_viewmodel_release") }.getOrNull()
        if (clear != null) clear.invoke(vm)
        else ViewModel::class.java.getDeclaredMethod("onCleared").apply { isAccessible = true }.invoke(vm)
    }

    private fun runVmTest(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            createdVms.forEach { clearViewModel(it) }
            createdVms.forEach { it.viewModelScope.coroutineContext[Job]?.join() }
            createdVms.clear()
            Dispatchers.resetMain()
        }
    }


    private class FakeLibraryRepository(initial: List<LibraryEntry> = emptyList()) : LibraryRepository {
        val flow = MutableStateFlow(initial)
        override fun entries(): Flow<List<LibraryEntry>> = flow
        override suspend fun isInLibrary(sourceId: Long, seriesRemoteId: String): Boolean =
            flow.value.any { it.sourceId == sourceId && it.seriesRemoteId == seriesRemoteId }
        override suspend fun add(sourceId: Long, seriesRemoteId: String, title: String) {
            flow.value = flow.value + LibraryEntry(sourceId, seriesRemoteId, title, addedAt = 1L)
        }
        override suspend fun remove(sourceId: Long, seriesRemoteId: String) {
            flow.value = flow.value.filterNot { it.sourceId == sourceId && it.seriesRemoteId == seriesRemoteId }
        }
        override suspend fun removeSource(sourceId: Long) {
            flow.value = flow.value.filterNot { it.sourceId == sourceId }
        }
    }

    private class FakeReadProgress(initial: Map<String, LocalReadProgress> = emptyMap()) : ReadProgressRepository {
        val flow = MutableStateFlow(initial)
        override val all: Flow<Map<String, LocalReadProgress>> = flow
        override suspend fun findBook(bookRemoteId: String): LocalReadProgress? = flow.value[bookRemoteId]
        override suspend fun findSeries(sourceId: Long, seriesRemoteId: String): List<LocalReadProgress> =
            flow.value.values.filter { it.sourceId == sourceId && it.seriesRemoteId == seriesRemoteId }
        override suspend fun markProgress(
            sourceId: Long, bookRemoteId: String, page: Int, completed: Boolean, totalPages: Int,
            seriesRemoteId: String?,
        ) = error("not used")
        override suspend fun dirty(): List<LocalReadProgress> = emptyList()
        override suspend fun markSynced(bookRemoteId: String) = error("not used")
    }

    /** Fake source keyed by seriesRemoteId, so each library entry resolves to its own data. */
    private class FakeSource(
        override val id: Long,
        private val details: Map<String, Series> = emptyMap(),
        private val booksBySeries: Map<String, List<Book>> = emptyMap(),
    ) : BrowsableSource {
        override val name = "fake"
        override val kind = SourceKind.OPDS
        override suspend fun browse(page: Int, filter: SourceFilter): PagedResult<Series> = error("not used")
        override suspend fun search(query: String, page: Int): PagedResult<Series> = error("not used")
        override suspend fun books(seriesRemoteId: String): List<Book> = booksBySeries[seriesRemoteId].orEmpty()
        override suspend fun seriesDetail(seriesRemoteId: String): Series? = details[seriesRemoteId]
        override suspend fun pages(bookRemoteId: String): List<PageRef> = error("not used")
        override suspend fun openPage(ref: PageRef): ByteArray = error("not used")
        override suspend fun downloadFile(bookRemoteId: String, onProgress: (Long, Long) -> Unit): ByteArray = error("not used")
        override suspend fun seriesIdOf(bookRemoteId: String): String = error("not used")
        override suspend fun coverBytes(remoteId: String, isSeriesCover: Boolean): ByteArray = error("not used")
    }

    private class FakeActiveSource(private val sources: List<BrowsableSource>) : ActiveSource(
        sources = SourceManager(),
        servers = FakeServerRepository(),
        registration = SourceRegistration(SourceManager(), KomgaSourceProvider(), mockk(relaxed = true), mockk(relaxed = true)),
    ) {
        override suspend fun get(sourceId: Long): BrowsableSource? = sources.firstOrNull { it.id == sourceId }
        override suspend fun all(): List<BrowsableSource> = sources
    }

    private class FakeServerRepository : ServerRepository {
        override val configs: Flow<List<ServerConfig>> = flowOf(emptyList())
        override val config: Flow<ServerConfig?> = flowOf(null)
        override suspend fun save(config: ServerConfig) = error("not used")
        override suspend fun remove(id: Long) = error("not used")
        override suspend fun clear() = error("not used")
    }

    private class FakeSettings : SettingsRepository {
        val sortOrderFlow = MutableStateFlow(LibrarySortOrder.LAST_READ)
        override val librarySortOrder: Flow<LibrarySortOrder> = sortOrderFlow
        override suspend fun setLibrarySortOrder(order: LibrarySortOrder) { sortOrderFlow.value = order }

        override val themeMode: Flow<String> = flowOf("SYSTEM")
        override val language: Flow<String> = flowOf("auto")
        override val displayMode: Flow<String> = flowOf("EINK")
        override val shellLayoutMode: Flow<String> = flowOf("AUTO")
        override val bookmarkMarkerStyle: Flow<String> = flowOf("FLAG")
        override val externalOpenBehavior: Flow<String> = flowOf("ASK")
        override val downloadDir: Flow<String?> = flowOf(null)
        override val misdetectionDir: Flow<String?> = flowOf(null)
        override val comicGuidedPanelOverlay: Flow<Boolean> = flowOf(false)
        override val comicUseMlDetection: Flow<Boolean> = flowOf(true)
        override val activeColorProfileId: Flow<Long?> = flowOf(null)
        override val webtoonOverlapPercent: Flow<Int> = flowOf(25)
        override val webtoonNavMode: Flow<WebtoonNavMode?> = flowOf(null)
        override val chapterViewMode: Flow<String> = flowOf("LIST")
        override val collectionsViewMode: Flow<String> = flowOf("LARGE_TILE")
        override val libraryGridZoom: Flow<Float> = flowOf(1.0f)
        override val novelFontSizeEm: Flow<Float> = flowOf(1.0f)
        override val novelLineHeight: Flow<Float> = flowOf(1.0f)
        override val novelMarginPreset: Flow<String> = flowOf("NORMAL")
        override val novelFontFamily: Flow<String> = flowOf(NovelFonts.DEFAULT)
        override val novelTextAlign: Flow<String> = flowOf("JUSTIFY")
        override val novelHyphenationLang: Flow<String> = flowOf("")
        override val novelFontWeight: Flow<Int> = flowOf(400)
        override val novelDarkMode: Flow<Boolean> = flowOf(false)
        override val novelOverrideStyles: Flow<Boolean> = flowOf(true)
        override val readerAutoAdvance: Flow<Boolean> = flowOf(false)
        override val mangaSpreadMode: Flow<String> = flowOf("OFF")
        override val mangaSpreadOffset: Flow<Boolean> = flowOf(true)
        override val officialRepoEnabled: Flow<Boolean> = flowOf(true)
        override val activeUiPack: Flow<String> = flowOf("")
        override val lastSeenVersion: Flow<String> = flowOf("")
        override val einkContextProfiles: Flow<Map<EinkContext, EinkContextProfile>> = flowOf(emptyMap())
        override val screenSaverMode: Flow<String> = flowOf("OFF")
        override val screenSaverCustomUri: Flow<String> = flowOf("")
        override val screenSaverFillCrop: Flow<Boolean> = flowOf(false)
        override val screenSaverOrientation: Flow<String> = flowOf(ScreenSaverOrientation.DEFAULT.name)
        override fun pluginConfig(pkg: String, key: String): Flow<String?> = flowOf(null)
        override suspend fun setPluginConfig(pkg: String, key: String, value: String) = error("not used")
        override suspend fun setThemeMode(value: String) = error("not used")
        override suspend fun setLanguage(value: String) = error("not used")
        override suspend fun setDisplayMode(value: String) = error("not used")
        override suspend fun setShellLayoutMode(value: String) = error("not used")
        override suspend fun setBookmarkMarkerStyle(value: String) = error("not used")
        override suspend fun setExternalOpenBehavior(value: String) = error("not used")
        override suspend fun setDownloadDir(uri: String?) = error("not used")
        override suspend fun setMisdetectionDir(uri: String?) = error("not used")
        override suspend fun setComicGuidedPanelOverlay(value: Boolean) = error("not used")
        override suspend fun setComicUseMlDetection(value: Boolean) = error("not used")
        override suspend fun setActiveColorProfileId(id: Long) = error("not used")
        override suspend fun setWebtoonOverlapPercent(percent: Int) = error("not used")
        override suspend fun setWebtoonNavMode(mode: WebtoonNavMode?) = error("not used")
        override suspend fun setMangaSpreadMode(mode: String) = error("not used")
        override suspend fun setMangaSpreadOffset(offset: Boolean) = error("not used")
        override suspend fun setChapterViewMode(mode: String) = error("not used")
        override suspend fun setCollectionsViewMode(mode: String) = error("not used")
        override suspend fun setNovelFontSizeEm(value: Float) = error("not used")
        override suspend fun setNovelLineHeight(value: Float) = error("not used")
        override suspend fun setNovelMarginPreset(preset: String) = error("not used")
        override suspend fun setNovelFontFamily(family: String) = error("not used")
        override suspend fun setNovelTextAlign(align: String) = error("not used")
        override suspend fun setNovelHyphenationLang(lang: String) = error("not used")
        override suspend fun setNovelFontWeight(value: Int) = error("not used")
        override suspend fun setNovelDarkMode(dark: Boolean) = error("not used")
        override suspend fun setNovelOverrideStyles(override: Boolean) = error("not used")
        override suspend fun setLibraryGridZoom(value: Float) = error("not used")
        override suspend fun setReaderAutoAdvance(enabled: Boolean) = error("not used")
        override suspend fun setOfficialRepoEnabled(enabled: Boolean) = error("not used")
        override suspend fun setActiveUiPack(packageName: String) = error("not used")
        override suspend fun setLastSeenVersion(version: String) = error("not used")
        override suspend fun setEinkContextProfile(context: EinkContext, profile: EinkContextProfile) = error("not used")
        override suspend fun setScreenSaverMode(value: String) = error("not used")
        override suspend fun setScreenSaverCustomUri(uri: String) = error("not used")
        override suspend fun setScreenSaverOrientation(value: String) = error("not used")
        override suspend fun setScreenSaverFillCrop(value: Boolean) = error("not used")
    }

    private fun entry(id: String, title: String, addedAt: Long, sourceId: Long = 1L) =
        LibraryEntry(sourceId = sourceId, seriesRemoteId = id, title = title, addedAt = addedAt)

    private fun seriesOf(id: String, title: String, sourceId: Long = 1L) =
        Series(id = 0L, sourceId = sourceId, remoteId = id, title = title)

    private fun book(id: String, sourceId: Long = 1L) =
        Book(
            id = 0L, sourceId = sourceId, seriesId = 0L, remoteId = id,
            title = id, format = BookFormat.CBZ, pageCount = 10,
        )

    private fun progress(
        bookRemoteId: String,
        updatedAt: Long,
        seriesRemoteId: String? = null,
        sourceId: Long = 1L,
    ) = LocalReadProgress(
        bookRemoteId = bookRemoteId, sourceId = sourceId, seriesRemoteId = seriesRemoteId, page = 3,
        completed = false, totalPages = 10, dirty = false, updatedAt = updatedAt,
    )

    @Test
    fun `entries are sorted by LAST_READ by default - read series first`() = runVmTest {
        val source = FakeSource(
            id = 1L,
            details = mapOf("a" to seriesOf("a", "Alpha"), "b" to seriesOf("b", "Beta")),
        )
        val library = FakeLibraryRepository(
            listOf(entry("a", "Alpha", addedAt = 100L), entry("b", "Beta", addedAt = 200L)),
        )
        val progress = FakeReadProgress(mapOf("b1" to progress("b1", updatedAt = 9_000L, seriesRemoteId = "a")))
        val vm = vm(library, FakeSettings(), FakeActiveSource(listOf(source)), progress)

        val items = vm.items.first { it.isNotEmpty() }

        assertEquals(listOf("a", "b"), items.map { it.seriesRemoteId })
        assertEquals(9_000L, items.first().lastReadAt)
        assertTrue(items.all { it.available })
    }

    @Test
    fun `setSortOrder persists via settings and re-sorts by title`() = runVmTest {
        val settings = FakeSettings()
        val source = FakeSource(
            id = 1L,
            details = mapOf("a" to seriesOf("a", "Zulu"), "b" to seriesOf("b", "alpha")),
        )
        val library = FakeLibraryRepository(
            listOf(entry("a", "Zulu", addedAt = 100L), entry("b", "alpha", addedAt = 200L)),
        )
        val vm = vm(library, settings, FakeActiveSource(listOf(source)), FakeReadProgress())

        vm.items.first { it.isNotEmpty() }
        vm.setSortOrder(LibrarySortOrder.TITLE)
        advanceUntilIdle()

        assertEquals(LibrarySortOrder.TITLE, settings.sortOrderFlow.value)
        val reordered = vm.items.first { list: List<CuratedLibraryItem> ->
            list.map { it.seriesRemoteId } == listOf("b", "a")
        }
        assertEquals(listOf("b", "a"), reordered.map { it.seriesRemoteId })
    }

    @Test
    fun `missing source keeps cached title and marks entry unavailable`() = runVmTest {
        val library = FakeLibraryRepository(listOf(entry("gone", "Cached Title", addedAt = 100L, sourceId = 99L)))
        val vm = vm(library, FakeSettings(), FakeActiveSource(emptyList()), FakeReadProgress())

        val items = vm.items.first { it.isNotEmpty() }

        assertEquals(1, items.size)
        assertEquals("Cached Title", items.single().title)
        assertFalse(items.single().available)
        assertNull(items.single().series)
    }

    @Test
    fun `lastReadAt comes from local progress even when the source is gone`() = runVmTest {
        val library = FakeLibraryRepository(listOf(entry("gone", "Cached Title", addedAt = 100L, sourceId = 99L)))
        val progress = FakeReadProgress(
            mapOf("b1" to progress("b1", updatedAt = 9_000L, seriesRemoteId = "gone", sourceId = 99L)),
        )
        val vm = vm(library, FakeSettings(), FakeActiveSource(emptyList()), progress)

        val item = vm.items.first { it.isNotEmpty() }.single()

        assertFalse(item.available)
        assertEquals(9_000L, item.lastReadAt)
    }

    @Test
    fun `reachable source refreshes the title from seriesDetail`() = runVmTest {
        val source = FakeSource(id = 1L, details = mapOf("a" to seriesOf("a", "Fresh Title")))
        val library = FakeLibraryRepository(listOf(entry("a", "Stale Cached Title", addedAt = 100L)))
        val vm = vm(library, FakeSettings(), FakeActiveSource(listOf(source)), FakeReadProgress())

        val items = vm.items.first { it.isNotEmpty() }

        assertEquals("Fresh Title", items.single().title)
        assertTrue(items.single().available)
        assertEquals("Fresh Title", items.single().series?.title)
    }

    @Test
    fun `available entry carries the resolved series metadata`() = runVmTest {
        val detail = Series(
            id = 0L, sourceId = 1L, remoteId = "a", title = "Alpha",
            coverUrl = "https://example.test/cover.jpg", summary = "A summary",
            status = "ONGOING", genres = listOf("Action"),
        )
        val source = FakeSource(id = 1L, details = mapOf("a" to detail))
        val library = FakeLibraryRepository(listOf(entry("a", "Alpha", addedAt = 100L)))
        val vm = vm(library, FakeSettings(), FakeActiveSource(listOf(source)), FakeReadProgress())

        val item = vm.items.first { it.isNotEmpty() }.single()

        assertEquals(detail, item.series)
        assertTrue(item.available)
    }
}
