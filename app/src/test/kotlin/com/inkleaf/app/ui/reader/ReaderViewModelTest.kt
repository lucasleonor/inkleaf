package com.inkleaf.app.ui.reader

import androidx.lifecycle.SavedStateHandle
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Beweist, dass der [ReaderViewModel] **quellen-agnostisch** lädt: er kennt nur
 * [ActiveSource]/[BrowsableSource], baut [SourceImage]-Seiten (kein url/authHeaders)
 * und der Webtoon-Strip entsteht über `seriesIdOf` + `books` + `buildPageRefs`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelTest {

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

    /** Multi-source-fähig: löst Quellen per `id` auf, genau wie der echte [ActiveSource]. */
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
        override suspend fun get(sourceId: Long, seriesRemoteId: String): ContentType? = bySeries[seriesRemoteId]
        override suspend fun all(sourceId: Long): Map<String, ContentType> = emptyMap()
        override suspend fun set(sourceId: Long, seriesRemoteId: String, type: ContentType?) = error("not used")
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

    /** Beweist, dass der VM die **injizierte** [DocumentFactory] (DIP) nutzt, nicht eine selbst gebaute. */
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
        autoTypes: Map<String, ContentType> = emptyMap(),
    ): ReaderViewModel {
        val downloads = FakeDownloads(downloadBook)
        val sourceManager = SourceManager().apply { source?.let { register(it) } }
        return ReaderViewModel(
            savedStateHandle = SavedStateHandle(
                mapOf("bookId" to bookId, "sourceId" to sourceId, "format" to "CBZ", "viewerMode" to mode, "stream" to stream),
            ),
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
            overrideRepository = FakeOverrides(overrides),
            autoTypeRepository = FakeAutoTypes(autoTypes),
            screenSaverScheduler = mockk(relaxed = true),
            appScope = CoroutineScope(Dispatchers.Unconfined),
        )
    }

    private fun downloadedBook(localPath: String = "/tmp/x.cbz") = DownloadedBook(
        bookRemoteId = "b1", sourceId = 42L, seriesRemoteId = "s1",
        title = "T", format = "cbz", localPath = localPath, totalPages = 3,
    )

    @Test
    fun `paged-laden nutzt active source und liefert SourceImage-seiten`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 5), mode = "PAGED")

            val content = vm.content.first { it !is ReaderContent.Loading } as ReaderContent.Pages
            assertEquals(5, content.pages.size)
            assertEquals(SourceImage(sourceId = 42L, bookRemoteId = "b1", pageNumber = 1), content.pages.first())
            assertEquals(SourceImage(sourceId = 42L, bookRemoteId = "b1", pageNumber = 5), content.pages.last())
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `webtoon-strip baut refs ueber seriesIdOf + books + buildPageRefs`() = runTest {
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
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `paged-laden loest bei mehreren quellen die per sourceId auf - nicht die erste`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            // Zwei aktive Quellen; geöffnet wird das Werk der ZWEITEN (id 99). Greift der Reader
            // fälschlich auf „die erste/aktive" zu, lädt er 5 statt 2 Seiten.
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
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `rendered-pfad oeffnet lokalen download als RenderedPageImage-seiten ueber den RenderedPageStore`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val factory = FakeDocumentFactory(FakeDocument(pages = 3))
            val file = createTempFile(suffix = ".cbz")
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
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `fehlende lokale datei faellt auf den server-download zurueck`() = runTest {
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
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `fehlende lokale datei und server ohne datei wird als NOT_FOUND gemeldet`() = runTest {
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
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `nicht oeffnenbare lokale datei wird als FILE_ERROR gemeldet`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val file = createTempFile(suffix = ".cbz")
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
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `rtl wird aus den serien-metadaten der quelle aufgeloest`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 5, readingDirection = ReadingDirection.RTL), mode = "PAGED")
            vm.content.first { it !is ReaderContent.Loading }
            assertEquals(true, vm.isRtl.value)
        } finally {
            Dispatchers.resetMain()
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
            Dispatchers.resetMain()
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
            Dispatchers.resetMain()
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
            Dispatchers.resetMain()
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
            Dispatchers.resetMain()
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
            Dispatchers.resetMain()
        }
    }

    /** Sammelt Events im Hintergrund (SharedFlow mit replay=0 — wer zu spät
     *  subscribt, verpasst das Event; daher vor dem Auslöser collecten). */
    private fun CoroutineScope.collectAdvances(vm: ReaderViewModel, advances: MutableList<Book>, scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) =
        launch(UnconfinedTestDispatcher(scheduler)) { vm.advanceToNext.collect { advances.add(it) } }

    private fun CoroutineScope.collectPrevious(vm: ReaderViewModel, out: MutableList<Book>, scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) =
        launch(UnconfinedTestDispatcher(scheduler)) { vm.goToPrevious.collect { out.add(it) } }

    private fun CoroutineScope.collectNotices(vm: ReaderViewModel, out: MutableList<ReaderNotice>, scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) =
        launch(UnconfinedTestDispatcher(scheduler)) { vm.notice.collect { out.add(it) } }

    @Test
    fun `erreichen der letzten seite durch setteln loest keinen auto-advance aus`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            // Weder das initiale Settle der wiederhergestellten letzten Seite noch ein
            // Vorwärts-Settle auf die letzte Seite darf advancen — erst ein Vorwärts-Versuch
            // AN der Kante (requestNextAtEnd) wechselt das Buch (#18).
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
            testScheduler.advanceUntilIdle() // Collector subscribt, BEVOR ein Event feuert
            vm.onPageSettled(content.initialPage) // initiales Settle der wiederhergestellten letzten Seite
            vm.onPageSettled(3)
            vm.onPageSettled(4) // Vorwärts-Settle auf die letzte Seite
            vm.onPageSettled(4) // erneutes Settle derselben Seite
            testScheduler.advanceUntilIdle()

            assertEquals(emptyList<Book>(), advances, "Setteln darf nie auto-advancen")
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `requestNextAtEnd loest auto-advance zum naechsten buch aus`() = runTest {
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
            testScheduler.advanceUntilIdle() // Collector subscribt, BEVOR ein Event feuert
            vm.updateEdgeState(atStart = false, atEnd = true)
            vm.requestNextAtEnd() // Vorwärts-Versuch an der letzten Seite
            testScheduler.advanceUntilIdle()

            assertEquals(listOf("b2"), advances.map { it.remoteId })
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `hardware-taste next an der letzten seite loest auto-advance aus`() = runTest {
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
            vm.updateEdgeState(atStart = false, atEnd = true) // letzter Slot (z. B. letzte Doppelseite)
            bus.emit(ButtonEvent(HardwareButton.PAGE_NEXT))
            testScheduler.advanceUntilIdle()

            assertEquals(listOf("b2"), advances.map { it.remoteId })
            assertEquals(-1, vm.requestedPage.value, "an der Kante darf keine Seite angefordert werden")
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `requestNextAtEnd ohne naechstes buch meldet warnung statt advance`() = runTest {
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
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `requestNextAtEnd bei deaktiviertem auto-advance wechselt nicht und warnt nicht`() = runTest {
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

            assertEquals(emptyList<Book>(), advances, "Auto-Advance deaktiviert → kein Wechsel")
            assertEquals(emptyList<ReaderNotice>(), notices, "nächstes Buch existiert → keine Warnung")
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `requestPreviousAtStart wechselt zum vorherigen buch`() = runTest {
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
            vm.requestPreviousAtStart() // Rückwärts-Versuch an der ersten Seite
            testScheduler.advanceUntilIdle()

            assertEquals(listOf("b1"), previous.map { it.remoteId })
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `requestPreviousAtStart ohne vorheriges buch meldet warnung`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val source = FakeSource(
                pageCount = 5,
                seriesId = "s1",
                booksInSeries = listOf(book("b1", 5), book("b2", 3)),
            )
            val vm = readerVm(source, mode = "PAGED") // bookId = "b1" → kein vorheriges Buch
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
            Dispatchers.resetMain()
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
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `spread cycle derives from the effective mode - AUTO+portrait first tap turns spreads ON`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 5), mode = "PAGED")
            vm.content.first { it !is ReaderContent.Loading }

            // Default AUTO in portrait: spreads are currently OFF (only the screen knows the
            // orientation) → the first tap must advance AUTO → ON, not stay dead.
            assertEquals(null, vm.spreadModeOverride.value)
            vm.cycleSpreadMode(currentEffective = "AUTO")
            assertEquals("ON", vm.spreadModeOverride.value)
        } finally {
            Dispatchers.resetMain()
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
            Dispatchers.resetMain()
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
            Dispatchers.resetMain()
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
            Dispatchers.resetMain()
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
            Dispatchers.resetMain()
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
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `webtoon-kapitelgrenze loest keinen auto-advance aus`() = runTest {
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
            testScheduler.advanceUntilIdle() // Collector subscribt, BEVOR ein Event feuert
            // Webtoon: _nextBook bleibt null (kein resolveSeriesMeta auf diesem Pfad) und eine
            // Kapitelgrenze ist nicht das Buchende — es darf nie advanceToNext feuern.
            vm.onPageSettled(1) // letzte Seite von Kapitel 1
            vm.onPageSettled(4) // letzter globaler Index des Strips
            testScheduler.advanceUntilIdle()

            assertEquals(emptyList<Book>(), advances)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `spread button cycles ON → OFF → AUTO → ON`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = readerVm(FakeSource(pageCount = 5), mode = "PAGED")
            vm.content.first { it !is ReaderContent.Loading }

            assertEquals(null, vm.spreadModeOverride.value)
            vm.cycleSpreadMode(currentEffective = "ON")
            assertEquals("OFF", vm.spreadModeOverride.value)
            vm.cycleSpreadMode(currentEffective = "ON") // override wins over the passed effective mode
            assertEquals("AUTO", vm.spreadModeOverride.value)
            vm.cycleSpreadMode(currentEffective = "ON")
            assertEquals("ON", vm.spreadModeOverride.value)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
