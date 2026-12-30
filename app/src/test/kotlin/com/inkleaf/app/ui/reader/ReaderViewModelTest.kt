package com.inkleaf.app.ui.reader

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.data.ActiveSource
import com.inkleaf.app.data.KomgaSourceProvider
import com.inkleaf.data.render.RenderedPageStore
import com.inkleaf.app.data.SourceRegistration
import com.inkleaf.plugin.host.PluginHost
import io.mockk.mockk
import com.inkleaf.app.data.coil.RenderedPageImage
import com.inkleaf.app.data.coil.SourceImage
import com.inkleaf.app.eink.HardwareButtonBus
import com.inkleaf.app.ui.common.ErrorKind
import com.inkleaf.domain.eink.ButtonEvent
import com.inkleaf.domain.eink.HardwareButton
import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.ImageReaderMode
import com.inkleaf.domain.usecase.ReaderResolution
import com.inkleaf.domain.model.DownloadState
import com.inkleaf.domain.model.ReadProgress
import com.inkleaf.domain.model.ReadingDirection
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.Shelf
import com.inkleaf.domain.model.ShelfSource
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.repository.DownloadRepository
import com.inkleaf.domain.repository.DownloadedBook
import com.inkleaf.domain.repository.SeriesAutoTypeRepository
import com.inkleaf.domain.repository.SeriesOverrideRepository
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.domain.repository.ServerRepository
import com.inkleaf.domain.eink.EinkContext
import com.inkleaf.domain.eink.EinkContextProfile
import com.inkleaf.domain.render.Document
import com.inkleaf.domain.render.DocumentFactory
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.repository.ShelfRepository
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.PageRef
import com.inkleaf.domain.source.PagedResult
import com.inkleaf.domain.source.SourceFilter
import com.inkleaf.domain.source.SourceManager
import com.inkleaf.domain.source.SyncingSource
import com.inkleaf.domain.source.buildPageRefs
import com.inkleaf.domain.model.ScreenSaverOrientation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Proves that [ReaderViewModel] loads **source-agnostically**: it only knows
 * [ActiveSource]/[BrowsableSource], builds [SourceImage] pages (no url/authHeaders),
 * and the webtoon strip is created via `seriesIdOf` + `books` + `buildPageRefs`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelTest {

    /**
     * Every VM created by [readerVm] is registered here and cancelled in [tearDown] BEFORE
     * Dispatchers.resetMain(): the VMs run viewModelScope coroutines that resume onto
     * Dispatchers.Main from Dispatchers.IO (e.g. resolveSeriesMeta). If such a resume happens
     * after resetMain it throws 'Dispatchers.Main was accessed after resetMain' as an
     * uncaught exception, which surfaces as UncaughtExceptionsBeforeTest in whichever
     * runTest happens to execute next in the same JVM (order-dependent flake).
     * Cancelling alone is not enough - an in-flight Dispatchers.IO child can still complete
     * after the reset - so tearDown also joins each VM scope, draining those resumes while
     * Main is still set.
     */
    private val createdVms = mutableListOf<ViewModel>()

    /** Cancels the VM's scope via onCleared (protected) so no coroutine touches Main after resetMain. */
    private fun clearViewModel(vm: ViewModel) {
        // lifecycle 2.9+: clear$lifecycle_viewmodel_release() cancels viewModelScope (onCleared()
        // alone is an empty stub there). Fall back to onCleared() on older lifecycle versions.
        val clear = runCatching { ViewModel::class.java.getDeclaredMethod("clear\$lifecycle_viewmodel_release") }.getOrNull()
        if (clear != null) clear.invoke(vm)
        else ViewModel::class.java.getDeclaredMethod("onCleared").apply { isAccessible = true }.invoke(vm)
    }

    private suspend fun tearDown() {
        createdVms.forEach { clearViewModel(it) }
        // Wait until every VM scope has fully finished (including in-flight Dispatchers.IO
        // children and their resume onto Main) before unsetting the Main dispatcher.
        createdVms.forEach { vm -> vm.viewModelScope.coroutineContext[Job]?.join() }
        createdVms.clear()
        Dispatchers.resetMain()
    }

    private class FakeSource(
        override val id: Long = 42L,
        private val pageCount: Int = 0,
        private val seriesId: String = "",
        private val booksInSeries: List<Book> = emptyList(),
        private val progress: ReadProgress? = null,
        private val detail: Series? = null,
        private val readingDirection: ReadingDirection = ReadingDirection.LTR,
        private val downloadBytes: ByteArray = ByteArray(0),
        private val downloadError: Throwable? = null,
    ) : BrowsableSource, SyncingSource {
        override val name = "Fake"
        override val kind = SourceKind.KOMGA

        override suspend fun pages(bookRemoteId: String): List<PageRef> =
            buildPageRefs(bookRemoteId, pageCount)
        override suspend fun seriesIdOf(bookRemoteId: String): String = seriesId
        override suspend fun coverBytes(remoteId: String, isSeriesCover: Boolean): ByteArray = error("not used")
        override suspend fun books(seriesRemoteId: String): List<Book> = booksInSeries
        override suspend fun pullProgress(bookRemoteId: String): ReadProgress? = progress

        override suspend fun browse(page: Int, filter: SourceFilter): PagedResult<Series> = error("not used")
        override suspend fun search(query: String, page: Int): PagedResult<Series> = error("not used")
        override suspend fun seriesDetail(seriesRemoteId: String): Series? =
            detail ?: Series(id = 1, sourceId = id, remoteId = seriesRemoteId, title = "Fake", readingDirection = readingDirection)
        override suspend fun openPage(ref: PageRef): ByteArray = error("not used")
        override suspend fun downloadFile(bookRemoteId: String, onProgress: (Long, Long) -> Unit): ByteArray =
            downloadError?.let { throw it } ?: downloadBytes
        override suspend fun pushProgress(bookRemoteId: String, progress: ReadProgress) = error("not used")
        override suspend fun setRead(bookRemoteId: String, read: Boolean, pageCount: Int) = error("not used")
    }

    private class FakeServerRepository : ServerRepository {
        override val configs: Flow<List<ServerConfig>> = flowOf(emptyList())
        override val config: Flow<ServerConfig?> = flowOf(null)
        override suspend fun save(config: ServerConfig) = error("not used")
        override suspend fun remove(id: Long) = error("not used")
        override suspend fun clear() = error("not used")
    }

    /** Multi-source capable: resolves sources by `id`, exactly like the real [ActiveSource]. */
    private class FakeActiveSource(private val sources: List<BrowsableSource>) : ActiveSource(
        sources = SourceManager(),
        servers = FakeServerRepository(),
        registration = SourceRegistration(SourceManager(), KomgaSourceProvider(), mockk(relaxed = true), mockk(relaxed = true)),
    ) {
        constructor(source: BrowsableSource?) : this(listOfNotNull(source))
        override suspend fun get(sourceId: Long): BrowsableSource? = sources.firstOrNull { it.id == sourceId }
        override suspend fun all(): List<BrowsableSource> = sources
    }

    private class FakeDownloads(private val book: DownloadedBook? = null) : DownloadRepository {
        override val downloads: Flow<List<DownloadedBook>> = flowOf(emptyList())
        override suspend fun get(bookRemoteId: String): DownloadedBook? = book
        override suspend fun put(book: DownloadedBook) = error("not used")
        override suspend fun remove(bookRemoteId: String) = error("not used")
        override suspend fun removeBySourceId(sourceId: Long) = error("not used")
    }

    private class FakeShelves(private val list: List<Shelf> = emptyList()) : ShelfRepository {
        override val shelves: Flow<List<Shelf>> = flowOf(list)
        override suspend fun add(shelf: Shelf): Long = error("not used")
        override suspend fun update(shelf: Shelf) = error("not used")
        override suspend fun delete(id: Long) = error("not used")
    }

    private class FakeOverrides(private val bySeries: Map<String, ContentType> = emptyMap()) : SeriesOverrideRepository {
        val setCalls = mutableListOf<Triple<Long, String, ContentType?>>()
        override suspend fun get(sourceId: Long, seriesRemoteId: String): ContentType? = bySeries[seriesRemoteId]
        override suspend fun all(sourceId: Long): Map<String, ContentType> = emptyMap()
        override suspend fun set(sourceId: Long, seriesRemoteId: String, type: ContentType?) {
            setCalls += Triple(sourceId, seriesRemoteId, type)
        }
    }

    private class FakeAutoTypes(private val bySeries: Map<String, ContentType> = emptyMap()) : SeriesAutoTypeRepository {
        override suspend fun get(sourceId: Long, seriesRemoteId: String): ContentType? = bySeries[seriesRemoteId]
        override suspend fun detectorVersion(sourceId: Long, seriesRemoteId: String): Int? = null
        override suspend fun set(sourceId: Long, seriesRemoteId: String, type: ContentType?, detectorVersion: Int) = error("not used")
    }

    private class FakeDocument(private val pages: Int) : Document {
        override fun pageCount(): Int = pages
        override fun pageSize(index: Int) = error("not used")
        override fun renderPage(index: Int, zoom: Float, rotation: Int) = error("not used")
        override fun close() = Unit
    }

    /** Proves that the VM uses the **injected** [DocumentFactory] (DIP), not a self-built one. */
    private class FakeDocumentFactory(private val doc: Document) : DocumentFactory {
        var openedPath: String? = null
        override fun openFile(path: String, formatHint: String): Document {
            openedPath = path
            return doc
        }
        var openedWith: String? = null
        override fun open(bytes: ByteArray, formatHint: String): Document {
            openedWith = String(bytes); return doc
        }
    }

    private class FakeSettings(private val autoAdvance: Boolean = true) : SettingsRepository {
        override val themeMode: Flow<String> = flowOf("SYSTEM")
        override val language: Flow<String> = flowOf("de")
        override val displayMode: Flow<String> = flowOf("EINK")
        override val shellLayoutMode: Flow<String> = flowOf("AUTO")
        override val bookmarkMarkerStyle: Flow<String> = flowOf("UNDERLINE")
        override val externalOpenBehavior: Flow<String> = flowOf("ASK")
        override val downloadDir: Flow<String?> = flowOf(null)
        override val misdetectionDir: Flow<String?> = flowOf(null)
        override val guidedPanelOverlay: Flow<Boolean> = flowOf(false)
        override val useMlDetection: Flow<Boolean> = flowOf(true)
        override val activeColorProfileId: Flow<Long?> = flowOf(null)
        override val webtoonOverlapPercent: Flow<Int> = flowOf(0)
        override val pagedSpreadMode: Flow<String> = flowOf("OFF")
        override val pagedSpreadOffset: Flow<Boolean> = flowOf(true)
        override val chapterViewMode: Flow<String> = flowOf("LIST")
        override val librariesViewMode: Flow<String> = flowOf("LIST")
        override val collectionsViewMode: Flow<String> = flowOf("LARGE_TILE")
        override val novelFontSizeEm: Flow<Float> = flowOf(1f)
        override val novelLineHeight: Flow<Float> = flowOf(1f)
        override val novelMarginPreset: Flow<String> = flowOf("NORMAL")
        override val novelFontFamily: Flow<String> = flowOf("")
        override val novelTextAlign: Flow<String> = flowOf("LEFT")
        override val novelHyphenationLang: Flow<String> = flowOf("")
        override val novelFontWeight: Flow<Int> = flowOf(400)
        override val readerAutoAdvance: Flow<Boolean> = flowOf(autoAdvance)
        override val libraryGridZoom: Flow<Float> = flowOf(1.0f)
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
        override suspend fun setGuidedPanelOverlay(value: Boolean) = error("not used")
        override suspend fun setUseMlDetection(value: Boolean) = error("not used")
        override suspend fun setActiveColorProfileId(id: Long) = error("not used")
        override suspend fun setWebtoonOverlapPercent(percent: Int) = error("not used")
        override suspend fun setPagedSpreadMode(mode: String) = error("not used")
        override suspend fun setPagedSpreadOffset(offset: Boolean) = error("not used")
        override suspend fun setChapterViewMode(mode: String) = error("not used")
        override suspend fun setLibrariesViewMode(mode: String) = error("not used")
        override suspend fun setCollectionsViewMode(mode: String) = error("not used")
        override suspend fun setNovelFontSizeEm(value: Float) = error("not used")
        override suspend fun setNovelLineHeight(value: Float) = error("not used")
        override suspend fun setNovelMarginPreset(preset: String) = error("not used")
        override suspend fun setNovelFontFamily(family: String) = error("not used")
        override suspend fun setNovelTextAlign(align: String) = error("not used")
        override suspend fun setNovelHyphenationLang(lang: String) = error("not used")
        override suspend fun setNovelFontWeight(value: Int) = error("not used")
    override suspend fun setReaderAutoAdvance(enabled: Boolean) {}
        override suspend fun setOfficialRepoEnabled(enabled: Boolean) = error("not used")
        override suspend fun setActiveUiPack(packageName: String) = error("not used")
        override suspend fun setLastSeenVersion(version: String) = error("not used")
        override suspend fun setEinkContextProfile(context: EinkContext, profile: EinkContextProfile) = error("not used")
        override suspend fun setScreenSaverMode(value: String) = error("not used")
        override suspend fun setScreenSaverCustomUri(uri: String) = error("not used")
        override suspend fun setScreenSaverOrientation(value: String) {}
        override suspend fun setScreenSaverFillCrop(value: Boolean) = error("not used")
        override suspend fun setLibraryGridZoom(value: Float) = error("not used")
    }

    private fun book(remoteId: String, pageCount: Int) = Book(
        id = 0, sourceId = 42L, seriesId = 0, remoteId = remoteId, title = remoteId,
        format = BookFormat.CBZ, pageCount = pageCount, downloadState = DownloadState.REMOTE,
    )

    private fun readerVm(
        source: BrowsableSource?,
        mode: String,
        stream: Boolean = true,
        sourceId: Long = 42L,
        active: ActiveSource = FakeActiveSource(source),
        downloadBook: DownloadedBook? = null,
        documentFactory: DocumentFactory = FakeDocumentFactory(FakeDocument(0)),
        bus: HardwareButtonBus = HardwareButtonBus(),
        bookId: String = "b1",
        autoAdvance: Boolean = true,
        shelves: List<Shelf> = emptyList(),
        overrides: Map<String, ContentType> = emptyMap(),
        overridesFake: FakeOverrides? = null,
        autoTypes: Map<String, ContentType> = emptyMap(),
        format: String = "CBZ",
        contentType: String? = null,
    ): ReaderViewModel {
        val downloads = FakeDownloads(downloadBook)
        val sourceManager = SourceManager().apply { source?.let { register(it) } }
        val args = mutableMapOf<String, Any?>(
            "bookId" to bookId, "sourceId" to sourceId, "format" to format, "viewerMode" to mode, "stream" to stream,
        )
        contentType?.let { args["contentType"] = it }
        return ReaderViewModel(
            savedStateHandle = SavedStateHandle(args),
            active = active,
            bus = bus,
            downloadRepository = downloads,
            renderedPages = RenderedPageStore(
                documentFactory = documentFactory,
                downloads = downloads,
                sources = sourceManager,
            ),
            settings = FakeSettings(autoAdvance),
            shelfRepository = FakeShelves(shelves),
            overrideRepository = overridesFake ?: FakeOverrides(overrides),
            autoTypeRepository = FakeAutoTypes(autoTypes),
            screenSaverScheduler = mockk(relaxed = true),
            appScope = CoroutineScope(Dispatchers.Unconfined),
        ).also { createdVms += it }
    }

    private fun downloadedBook(localPath: String = "/tmp/x.cbz") = DownloadedBook(
        bookRemoteId = "b1", sourceId = 42L, seriesRemoteId = "s1",
        title = "T", format = "cbz", localPath = localPath, totalPages = 3,
    )

    @Test
    fun `paged load uses active source and returns SourceImage pages`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 5), mode = "PAGED")

            val content = vm.content.first { it !is ReaderContent.Loading } as ReaderContent.Pages
            assertEquals(5, content.pages.size)
            assertEquals(SourceImage(sourceId = 42L, bookRemoteId = "b1", pageNumber = 1), content.pages.first())
            assertEquals(SourceImage(sourceId = 42L, bookRemoteId = "b1", pageNumber = 5), content.pages.last())
        } finally {
            tearDown()
        }
    }

    @Test
    fun `webtoon strip builds refs via seriesIdOf + books + buildPageRefs`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val source = FakeSource(
                seriesId = "s1",
                booksInSeries = listOf(book("b1", pageCount = 2), book("b2", pageCount = 3)),
            )
            val vm = readerVm(source, mode = "WEBTOON")

            val content = vm.content.first { it !is ReaderContent.Loading } as ReaderContent.Webtoon
            assertEquals(5, content.pages.size)
            assertEquals(SourceImage(sourceId = 42L, bookRemoteId = "b1", pageNumber = 1), content.pages.first())
            assertEquals(SourceImage(sourceId = 42L, bookRemoteId = "b2", pageNumber = 1), content.pages[2])
        } finally {
            tearDown()
        }
    }

    @Test
    fun `paged load resolves by sourceId among multiple sources - not the first one`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            // Two active sources; the work of the SECOND one (id 99) is opened. If the reader
            // mistakenly reaches for "the first/active" one, it loads 5 instead of 2 pages.
            val first = FakeSource(id = 42L, pageCount = 5)
            val second = FakeSource(id = 99L, pageCount = 2)
            val vm = readerVm(
                source = second, mode = "PAGED", sourceId = 99L,
                active = FakeActiveSource(listOf(first, second)),
            )

            val content = vm.content.first { it !is ReaderContent.Loading } as ReaderContent.Pages
            assertEquals(2, content.pages.size)
            assertEquals(SourceImage(sourceId = 99L, bookRemoteId = "b1", pageNumber = 1), content.pages.first())
        } finally {
            tearDown()
        }
    }

    @Test
    fun `rendered path opens local download as RenderedPageImage pages via the RenderedPageStore`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val factory = FakeDocumentFactory(FakeDocument(pages = 3))
            val file = kotlin.io.path.createTempFile(suffix = ".cbz").toFile()
            val vm = readerVm(
                source = FakeSource(),
                mode = "PAGED",
                stream = false,
                downloadBook = downloadedBook(file.absolutePath),
                documentFactory = factory,
            )

            // Whole-file download → one RenderedPageImage per page (0-based), opened via the
            // injected DocumentFactory. The reader then dispatches paged/comic/webtoon on the mode.
            val content = vm.content.first { it !is ReaderContent.Loading } as ReaderContent.Pages
            assertEquals(3, content.pages.size)
            assertEquals(
                RenderedPageImage(sourceId = 42L, bookRemoteId = "b1", pageIndex = 0, ext = ".cbz"),
                content.pages.first(),
            )
            assertEquals(file.absolutePath, factory.openedPath)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `missing local file falls back to the server download`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val factory = FakeDocumentFactory(FakeDocument(pages = 3))
            val vm = readerVm(
                source = FakeSource(downloadBytes = "BYTES".toByteArray()),
                mode = "PAGED",
                stream = false,
                downloadBook = downloadedBook("/nonexistent/missing.cbz"),
                documentFactory = factory,
            )

            val content = vm.content.first { it !is ReaderContent.Loading } as ReaderContent.Pages
            assertEquals(3, content.pages.size)
            assertEquals(null, factory.openedPath)   // not opened from a file
            assertEquals("BYTES", factory.openedWith) // fell back to the source's bytes
        } finally {
            tearDown()
        }
    }

    @Test
    fun `missing local file and server without file is reported as NOT_FOUND`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(
                source = FakeSource(downloadError = RuntimeException("HTTP 404 Not Found")),
                mode = "PAGED",
                stream = false,
                downloadBook = downloadedBook("/nonexistent/missing.cbz"),
            )

            val content = vm.content.first { it !is ReaderContent.Loading } as ReaderContent.Error
            assertEquals(ErrorKind.NOT_FOUND, content.error.kind)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `unopenable local file is reported as FILE_ERROR`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val file = kotlin.io.path.createTempFile(suffix = ".cbz").toFile()
            val brokenFactory = object : DocumentFactory {
                override fun open(bytes: ByteArray, formatHint: String): Document = error("not used")
                override fun openFile(path: String, formatHint: String): Document = throw RuntimeException("corrupt")
            }
            val vm = readerVm(
                source = FakeSource(),
                mode = "PAGED",
                stream = false,
                downloadBook = downloadedBook(file.absolutePath),
                documentFactory = brokenFactory,
            )

            val content = vm.content.first { it !is ReaderContent.Loading } as ReaderContent.Error
            assertEquals(ErrorKind.FILE_ERROR, content.error.kind)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `rtl is resolved from the source series metadata`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 5, readingDirection = ReadingDirection.RTL), mode = "PAGED")
            vm.content.first { it !is ReaderContent.Loading }
            assertEquals(true, vm.isRtl.value)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `manga shelf default defaults to rtl when the source reports no direction`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val mangaShelf = Shelf(
                id = 1, name = "Manga",
                sources = listOf(ShelfSource(sourceId = 42L)),
                defaultContentType = ContentType.MANGA,
            )
            val noDirection = Series(id = 1, sourceId = 42L, remoteId = "s1", title = "Fake", readingDirection = null)
            val vm = readerVm(
                FakeSource(pageCount = 5, seriesId = "s1", detail = noDirection),
                mode = "PAGED",
                shelves = listOf(mangaShelf),
            )
            vm.content.first { it !is ReaderContent.Loading }
            assertEquals(true, vm.isRtl.value)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `explicit ltr metadata beats manga content type`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val mangaShelf = Shelf(
                id = 1, name = "Manga",
                sources = listOf(ShelfSource(sourceId = 42L)),
                defaultContentType = ContentType.MANGA,
            )
            val vm = readerVm(
                FakeSource(pageCount = 5, seriesId = "s1", readingDirection = ReadingDirection.LTR),
                mode = "PAGED",
                shelves = listOf(mangaShelf),
            )
            vm.content.first { it !is ReaderContent.Loading }
            assertEquals(false, vm.isRtl.value)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `manual manga override defaults to rtl when the source reports no direction`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val noDirection = Series(id = 1, sourceId = 42L, remoteId = "s1", title = "Fake", readingDirection = null)
            val vm = readerVm(
                FakeSource(pageCount = 5, seriesId = "s1", detail = noDirection),
                mode = "PAGED",
                overrides = mapOf("s1" to ContentType.MANGA),
            )
            vm.content.first { it !is ReaderContent.Loading }
            assertEquals(true, vm.isRtl.value)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `comic content type stays ltr without direction metadata`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val comicShelf = Shelf(
                id = 1, name = "Comics",
                sources = listOf(ShelfSource(sourceId = 42L)),
                defaultContentType = ContentType.COMIC,
            )
            val noDirection = Series(id = 1, sourceId = 42L, remoteId = "s1", title = "Fake", readingDirection = null)
            val vm = readerVm(
                FakeSource(pageCount = 5, seriesId = "s1", detail = noDirection),
                mode = "PAGED",
                shelves = listOf(comicShelf),
            )
            vm.content.first { it !is ReaderContent.Loading }
            assertEquals(false, vm.isRtl.value)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `short press events do turn the page`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val bus = HardwareButtonBus()
            val vm = readerVm(FakeSource(pageCount = 5), mode = "PAGED", bus = bus)

            // Wait until the content is loaded.
            vm.content.first { it !is ReaderContent.Loading }

            // Emit a PAGE_NEXT press — must advance to page 1.
            bus.emit(ButtonEvent(HardwareButton.PAGE_NEXT))
            testScheduler.advanceUntilIdle()

            assertEquals(1, vm.requestedPage.value, "Short press must advance requestedPage")
        } finally {
            tearDown()
        }
    }

    /** Collects events in the background (SharedFlow with replay=0 — whoever
     *  subscribes too late misses the event; therefore collect before the trigger). */
    private fun CoroutineScope.collectAdvances(vm: ReaderViewModel, advances: MutableList<Book>, scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) =
        launch(UnconfinedTestDispatcher(scheduler)) { vm.advanceToNext.collect { advances.add(it) } }

    private fun CoroutineScope.collectPrevious(vm: ReaderViewModel, out: MutableList<Book>, scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) =
        launch(UnconfinedTestDispatcher(scheduler)) { vm.goToPrevious.collect { out.add(it) } }

    private fun CoroutineScope.collectNotices(vm: ReaderViewModel, out: MutableList<ReaderNotice>, scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) =
        launch(UnconfinedTestDispatcher(scheduler)) { vm.notice.collect { out.add(it) } }

    @Test
    fun `reaching the last page by settling never triggers auto-advance`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            // Neither the initial settle of the restored last page nor a
            // forward-settle onto the last page may advance — only a forward attempt
            // AT the edge (requestNextAtEnd) switches the book (#18).
            val source = FakeSource(
                pageCount = 5,
                seriesId = "s1",
                booksInSeries = listOf(book("b1", 5), book("b2", 3)),
                progress = ReadProgress(bookId = 0, page = 5, totalPages = 5, updatedAt = 0L),
            )
            val vm = readerVm(source, mode = "PAGED")

            val content = vm.content.first { it !is ReaderContent.Loading } as ReaderContent.Pages
            assertEquals(4, content.initialPage)

            val advances = mutableListOf<Book>()
            backgroundScope.collectAdvances(vm, advances, testScheduler)
            testScheduler.advanceUntilIdle() // Collector subscribes BEFORE an event fires
            vm.onPageSettled(content.initialPage) // initial settle of the restored last page
            vm.onPageSettled(3)
            vm.onPageSettled(4) // forward-settle onto the last page
            vm.onPageSettled(4) // repeated settle of the same page
            testScheduler.advanceUntilIdle()

            assertEquals(emptyList<Book>(), advances, "settling must never auto-advance")
        } finally {
            tearDown()
        }
    }

    @Test
    fun `requestNextAtEnd triggers auto-advance to the next book`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val source = FakeSource(
                pageCount = 5,
                seriesId = "s1",
                booksInSeries = listOf(book("b1", 5), book("b2", 3)),
            )
            val vm = readerVm(source, mode = "PAGED")
            vm.content.first { it !is ReaderContent.Loading }

            val advances = mutableListOf<Book>()
            backgroundScope.collectAdvances(vm, advances, testScheduler)
            testScheduler.advanceUntilIdle() // Collector subscribes BEFORE an event fires
            vm.updateEdgeState(atStart = false, atEnd = true)
            vm.requestNextAtEnd() // forward attempt at the last page
            testScheduler.advanceUntilIdle()

            assertEquals(listOf("b2"), advances.map { it.remoteId })
        } finally {
            tearDown()
        }
    }

    @Test
    fun `hardware next button on the last page triggers auto-advance`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val bus = HardwareButtonBus()
            val source = FakeSource(
                pageCount = 5,
                seriesId = "s1",
                booksInSeries = listOf(book("b1", 5), book("b2", 3)),
            )
            val vm = readerVm(source, mode = "PAGED", bus = bus)
            vm.content.first { it !is ReaderContent.Loading }

            val advances = mutableListOf<Book>()
            backgroundScope.collectAdvances(vm, advances, testScheduler)
            testScheduler.advanceUntilIdle()
            vm.updateEdgeState(atStart = false, atEnd = true) // last slot (e.g. last spread)
            bus.emit(ButtonEvent(HardwareButton.PAGE_NEXT))
            testScheduler.advanceUntilIdle()

            assertEquals(listOf("b2"), advances.map { it.remoteId })
            assertEquals(-1, vm.requestedPage.value, "no page may be requested at the edge")
        } finally {
            tearDown()
        }
    }

    @Test
    fun `requestNextAtEnd without a next book reports a warning instead of advancing`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val source = FakeSource(
                pageCount = 5,
                seriesId = "s1",
                booksInSeries = listOf(book("b1", 5)),
            )
            val vm = readerVm(source, mode = "PAGED")
            vm.content.first { it !is ReaderContent.Loading }

            val advances = mutableListOf<Book>()
            val notices = mutableListOf<ReaderNotice>()
            backgroundScope.collectAdvances(vm, advances, testScheduler)
            backgroundScope.collectNotices(vm, notices, testScheduler)
            testScheduler.advanceUntilIdle()
            vm.requestNextAtEnd()
            testScheduler.advanceUntilIdle()

            assertEquals(emptyList<Book>(), advances)
            assertEquals(listOf(ReaderNotice.NO_NEXT_BOOK), notices)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `requestNextAtEnd with auto-advance disabled neither switches nor warns`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val source = FakeSource(
                pageCount = 5,
                seriesId = "s1",
                booksInSeries = listOf(book("b1", 5), book("b2", 3)),
            )
            val vm = readerVm(source, mode = "PAGED", autoAdvance = false)
            vm.content.first { it !is ReaderContent.Loading }

            val advances = mutableListOf<Book>()
            val notices = mutableListOf<ReaderNotice>()
            backgroundScope.collectAdvances(vm, advances, testScheduler)
            backgroundScope.collectNotices(vm, notices, testScheduler)
            testScheduler.advanceUntilIdle()
            vm.requestNextAtEnd()
            testScheduler.advanceUntilIdle()

            assertEquals(emptyList<Book>(), advances, "auto-advance disabled -> no switch")
            assertEquals(emptyList<ReaderNotice>(), notices, "next book exists -> no warning")
        } finally {
            tearDown()
        }
    }

    @Test
    fun `requestPreviousAtStart switches to the previous book`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val source = FakeSource(
                pageCount = 3,
                seriesId = "s1",
                booksInSeries = listOf(book("b1", 5), book("b2", 3)),
            )
            val vm = readerVm(source, mode = "PAGED", bookId = "b2")
            vm.content.first { it !is ReaderContent.Loading }

            val previous = mutableListOf<Book>()
            backgroundScope.collectPrevious(vm, previous, testScheduler)
            testScheduler.advanceUntilIdle()
            vm.updateEdgeState(atStart = true, atEnd = false)
            vm.requestPreviousAtStart() // backward attempt at the first page
            testScheduler.advanceUntilIdle()

            assertEquals(listOf("b1"), previous.map { it.remoteId })
        } finally {
            tearDown()
        }
    }

    @Test
    fun `requestPreviousAtStart without a previous book reports a warning`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val source = FakeSource(
                pageCount = 5,
                seriesId = "s1",
                booksInSeries = listOf(book("b1", 5), book("b2", 3)),
            )
            val vm = readerVm(source, mode = "PAGED") // bookId = "b1" → no previous book
            vm.content.first { it !is ReaderContent.Loading }

            val previous = mutableListOf<Book>()
            val notices = mutableListOf<ReaderNotice>()
            backgroundScope.collectPrevious(vm, previous, testScheduler)
            backgroundScope.collectNotices(vm, notices, testScheduler)
            testScheduler.advanceUntilIdle()
            vm.requestPreviousAtStart()
            testScheduler.advanceUntilIdle()

            assertEquals(emptyList<Book>(), previous)
            assertEquals(listOf(ReaderNotice.NO_PREVIOUS_BOOK), notices)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `scrubber jump remembers previous page and restore returns there`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 100), mode = "PAGED")
            vm.content.first { it !is ReaderContent.Loading }

            vm.navigateTo(10)
            vm.jumpToPage(50, 100)
            assertEquals(10, vm.previousPage.value, "jump must record the pre-jump page")
            assertEquals(50, vm.requestedPage.value)

            vm.restorePreviousPage(100)
            assertNull(vm.previousPage.value, "restore must clear the memory")
            assertEquals(10, vm.requestedPage.value)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `jump to current page does not record previous`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 100), mode = "PAGED")
            vm.content.first { it !is ReaderContent.Loading }

            vm.navigateTo(10)
            vm.jumpToPage(10, 100)
            assertNull(vm.previousPage.value, "no jump happened, so no previous may be recorded")
            assertEquals(10, vm.requestedPage.value)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `jump coerces target into page range`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 100), mode = "PAGED")
            vm.content.first { it !is ReaderContent.Loading }

            vm.navigateTo(10)
            vm.jumpToPage(150, 100)
            assertEquals(99, vm.requestedPage.value, "target must be coerced to pageCount - 1")
            assertEquals(10, vm.previousPage.value)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `restore coerces stored page into range when pageCount shrank`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 100), mode = "PAGED")
            vm.content.first { it !is ReaderContent.Loading }

            vm.navigateTo(90)
            vm.jumpToPage(95, 100)
            // e.g. a different edition with fewer pages: stored 90 must clamp to 49
            vm.restorePreviousPage(50)
            assertEquals(49, vm.requestedPage.value)
            assertNull(vm.previousPage.value)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `settling on the remembered page clears the back-to memory`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 100), mode = "PAGED")
            vm.content.first { it !is ReaderContent.Loading }

            vm.navigateTo(10)
            vm.jumpToPage(50, 100)
            assertEquals(10, vm.previousPage.value, "jump must record the pre-jump page")

            // Settling on the jump target keeps the memory.
            vm.onPageSettled(50)
            assertEquals(10, vm.previousPage.value, "settling on the target must keep the memory")

            // The user pages back to page 10 by other means (tap zone / hardware button,
            // which bypass jumpToPage): the settle on the remembered page must clear it.
            vm.navigateTo(10)
            vm.onPageSettled(10)
            assertNull(vm.previousPage.value, "settling on the remembered page must clear it")
        } finally {
            tearDown()
        }
    }

    @Test
    fun `multiple scrubber jumps keep the original previous page until returning to it`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 100), mode = "PAGED")
            vm.content.first { it !is ReaderContent.Loading }

            vm.navigateTo(10)
            vm.jumpToPage(50, 100)
            vm.jumpToPage(70, 100)
            vm.jumpToPage(30, 100)
            assertEquals(10, vm.previousPage.value, "repeated jumps must keep the original page, not overwrite it")
            assertEquals(30, vm.requestedPage.value)

            // Back at the original page: memory clears and the next jump records anew.
            vm.navigateTo(10)
            vm.onPageSettled(10)
            assertNull(vm.previousPage.value, "returning to the original page must clear the memory")
            vm.jumpToPage(80, 100)
            assertEquals(10, vm.previousPage.value, "after clearing, the next jump records the current page again")
        } finally {
            tearDown()
        }
    }

    @Test
    fun `webtoon chapter boundary does not trigger auto-advance`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val source = FakeSource(
                seriesId = "s1",
                booksInSeries = listOf(book("b1", 2), book("b2", 3)),
            )
            val vm = readerVm(source, mode = "WEBTOON")
            vm.content.first { it !is ReaderContent.Loading }

            val advances = mutableListOf<Book>()
            backgroundScope.collectAdvances(vm, advances, testScheduler)
            testScheduler.advanceUntilIdle() // Collector subscribes BEFORE an event fires
            // Webtoon: _nextBook stays null (no resolveSeriesMeta on this path) and a
            // chapter boundary is not the end of the book — advanceToNext must never fire.
            vm.onPageSettled(1) // last page of chapter 1
            vm.onPageSettled(4) // last global index of the strip
            testScheduler.advanceUntilIdle()

            assertEquals(emptyList<Book>(), advances)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `content type arg wins over the viewerMode arg when resolving the reader`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 5), mode = "WEBTOON", contentType = "MANGA")
            assertEquals(ReaderResolution.Image(ImageReaderMode.PAGED), vm.resolution)
            assertEquals(ImageReaderMode.PAGED, vm.viewerMode.value)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `unknown content type falls back to the viewerMode arg and emits a prompt`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 5), mode = "WEBTOON")

            assertEquals(ReaderResolution.UnknownContentType, vm.resolution)
            assertEquals(ImageReaderMode.WEBTOON, vm.viewerMode.value)
            assertEquals(TypePrompt.UnknownContentType, vm.typePrompt.value)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `novel content type on a cbz is invalid, falls back and emits a prompt without loading the book`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 5), mode = "PAGED", contentType = "NOVEL")
            testScheduler.advanceUntilIdle()

            assertEquals(ReaderResolution.InvalidNovel, vm.resolution)
            assertEquals(ImageReaderMode.PAGED, vm.viewerMode.value)
            assertEquals(TypePrompt.InvalidNovel, vm.typePrompt.value)
            assertEquals(ReaderContent.Loading, vm.content.value)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `selectImageReaderMode applies the mode, clears the prompt and persists the override`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val overrides = FakeOverrides()
            val vm = readerVm(
                FakeSource(pageCount = 5, seriesId = "s1"), mode = "PAGED", contentType = "NOVEL", overridesFake = overrides,
            )

            assertEquals(TypePrompt.InvalidNovel, vm.typePrompt.value)
            assertEquals(ReaderContent.Loading, vm.content.value)
            vm.selectImageReaderMode(ImageReaderMode.COMIC)
            testScheduler.advanceUntilIdle()

            assertEquals(ImageReaderMode.COMIC, vm.viewerMode.value)
            assertNull(vm.typePrompt.value)
            assertTrue(vm.content.value is ReaderContent.Pages)
            assertEquals(listOf(Triple(42L, "s1", ContentType.COMIC)), overrides.setCalls)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `dismissTypePrompt clears the prompt and the book is never loaded`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 5), mode = "WEBTOON", contentType = "NOVEL")
            testScheduler.advanceUntilIdle()

            assertEquals(TypePrompt.InvalidNovel, vm.typePrompt.value)
            vm.dismissTypePrompt()
            testScheduler.advanceUntilIdle()

            assertNull(vm.typePrompt.value)
            assertEquals(ImageReaderMode.WEBTOON, vm.viewerMode.value)
            assertEquals(ReaderContent.Loading, vm.content.value)
        } finally {
            tearDown()
        }
    }

    @Test
    fun `epub always resolves to the novel reader regardless of content type`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 5), mode = "PAGED", format = "EPUB", contentType = "COMIC")
            assertEquals(ReaderResolution.Novel, vm.resolution)
            vm.content.first { it !is ReaderContent.Loading }
            assertEquals(ReaderContent.Novel, vm.content.value)
        } finally {
            tearDown()
        }
    }

}
