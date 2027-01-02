package com.inkleaf.app.ui.settings

import com.inkleaf.app.data.KomgaSourceProvider
import com.inkleaf.app.data.PluginCatalog
import com.inkleaf.app.data.SourceRegistration
import com.inkleaf.app.data.SyncCoordinator
import io.mockk.mockk
import com.inkleaf.domain.eink.EinkCapabilities
import com.inkleaf.domain.eink.EinkContext
import com.inkleaf.domain.eink.EinkContextProfile
import com.inkleaf.domain.eink.EinkController
import com.inkleaf.domain.model.LibrarySortOrder
import com.inkleaf.domain.model.WebtoonNavMode
import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.CollectionMember
import com.inkleaf.domain.model.ColorProfile
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.model.UserCollection
import com.inkleaf.domain.render.NovelFonts
import com.inkleaf.domain.model.ReadingSession
import com.inkleaf.domain.model.ReadingStats
import com.inkleaf.domain.repository.CollectionRepository
import com.inkleaf.domain.repository.CollectionSyncLink
import com.inkleaf.domain.repository.ColorProfileRepository
import com.inkleaf.domain.repository.ReadingStatsRepository
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.domain.repository.ServerRepository
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.source.SourceManager
import com.inkleaf.domain.model.ScreenSaverOrientation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeEach
    fun setUpDispatcher() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDownDispatcher() {
        Dispatchers.resetMain()
    }

    /** Captures the last saved connection - only [save] is relevant here. */
    private class CapturingServerRepository : ServerRepository {
        var saved: ServerConfig? = null
        override val configs: Flow<List<ServerConfig>> = flowOf(emptyList())
        override val config: Flow<ServerConfig?> = flowOf(null)
        override suspend fun save(config: ServerConfig) { saved = config }
        override suspend fun remove(id: Long) = error("not used")
        override suspend fun clear() = error("not used")
    }

    private fun registration(): SourceRegistration =
        SourceRegistration(SourceManager(), KomgaSourceProvider(), mockk(relaxed = true), mockk(relaxed = true))

    /** No-op coordinator - tests do not check the sync trigger, only server persistence. */
    private fun noOpCoordinator(): SyncCoordinator =
        SyncCoordinator(
            fullSync = { emptyList() },
            pullOnlySync = {},
            scanLocal = {},
            fetchRepos = {},
            syncLocalDownloads = {},
            purgeExternal = {},
            displayMode = { "EINK" },
        )

    private fun stubEinkController(): EinkController = object : EinkController {
        override val capabilities = EinkCapabilities(hasEink = false, canColor = false, canInvert = false)
        override val buttonEvents = kotlinx.coroutines.flow.flowOf<com.inkleaf.domain.eink.ButtonEvent>()
        override fun refresh(region: com.inkleaf.domain.eink.Region, mode: com.inkleaf.domain.eink.RefreshMode) {}
        override fun setContrast(level: Int) {}
        override fun setInverted(inverted: Boolean) {}
        override fun applyRefreshMode(id: String?) {}
        override fun applyColorMode(id: String?) {}
        override fun defaultProfile(context: EinkContext) = EinkContextProfile()
    }

    private fun viewModel(servers: ServerRepository): SettingsViewModel {
        val collections = StubCollectionRepository()
        return SettingsViewModel(
            StubSettingsRepository(),
            servers,
            StubColorProfileRepository(),
            registration(),
            collections,
            noOpCoordinator(),
            mockk(relaxed = true),
            stubEinkController(),
            mockk(relaxed = true),
            StubReadingStatsRepository(),
            mockk(relaxed = true),
        )
    }

    private fun viewModel(settings: SettingsRepository): SettingsViewModel {
        val collections = StubCollectionRepository()
        return SettingsViewModel(
            settings,
            CapturingServerRepository(),
            StubColorProfileRepository(),
            registration(),
            collections,
            noOpCoordinator(),
            mockk(relaxed = true),
            stubEinkController(),
            mockk(relaxed = true),
            StubReadingStatsRepository(),
            mockk(relaxed = true),
        )
    }

    @Test
    fun `saveServer with id 0 stores a new connection with id 0`() = runTest {
        val repo = CapturingServerRepository()
        val vm = viewModel(repo)

        vm.saveServer("Heim", "http://h", "", "", "", SourceKind.KOMGA, id = 0)

        assertEquals(0L, repo.saved?.id)
        assertEquals("Heim", repo.saved?.name)
    }

    @Test
    fun `saveServer with id 7 stores the edited connection with id 7`() = runTest {
        val repo = CapturingServerRepository()
        val vm = viewModel(repo)

        vm.saveServer("Heim", "http://h", "", "", "", SourceKind.KOMGA, id = 7L)

        assertEquals(7L, repo.saved?.id)
    }

    @Test
    fun `novel setters delegate to the SettingsRepository`() = runTest {
        val repo = CapturingSettingsRepository()
        val vm = viewModel(repo)

        vm.setNovelFontSizeEm(1.4f)
        vm.setNovelLineHeight(1.3f)
        vm.setNovelFontWeight(600)
        vm.setNovelMarginPreset("WIDE")
        vm.setNovelTextAlign("LEFT")
        vm.setNovelHyphenationLang("de")
        vm.setNovelFontFamily("Literata")
        vm.setNovelDarkMode(true)
        vm.setNovelOverrideStyles(false)

        assertEquals(1.4f, repo.novelFontSizeEmValue)
        assertEquals(1.3f, repo.novelLineHeightValue)
        assertEquals(600, repo.novelFontWeightValue)
        assertEquals("WIDE", repo.novelMarginPresetValue)
        assertEquals("LEFT", repo.novelTextAlignValue)
        assertEquals("de", repo.novelHyphenationLangValue)
        assertEquals("Literata", repo.novelFontFamilyValue)
        assertEquals(true, repo.novelDarkModeValue)
        assertEquals(false, repo.novelOverrideStylesValue)
    }

    @Test
    fun `novel values mirror the SettingsRepository flows`() = runTest {
        val repo = CapturingSettingsRepository(
            fontSizeEm = 1.6f,
            lineHeight = 1.2f,
            marginPreset = "NARROW",
            fontFamily = "Bitter",
            textAlign = "LEFT",
            hyphenationLang = "en",
            fontWeight = 700,
        )
        val vm = viewModel(repo)

        assertEquals(1.6f, vm.novelFontSizeEm.value)
        assertEquals(1.2f, vm.novelLineHeight.value)
        assertEquals("NARROW", vm.novelMarginPreset.value)
        assertEquals("Bitter", vm.novelFontFamily.value)
        assertEquals("LEFT", vm.novelTextAlign.value)
        assertEquals("en", vm.novelHyphenationLang.value)
        assertEquals(700, vm.novelFontWeight.value)
    }
}

/** Minimal stub: all flows with default values, setters are no-ops - the VM only reads during construction. */
private class StubSettingsRepository : SettingsRepository {
    override val themeMode: Flow<String> = flowOf("SYSTEM")
    override val language: Flow<String> = flowOf("de")
    override val displayMode: Flow<String> = flowOf("EINK")
    override val shellLayoutMode: Flow<String> = flowOf("AUTO")
    override val bookmarkMarkerStyle: Flow<String> = flowOf("UNDERLINE")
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
    override val novelFontSizeEm: Flow<Float> = flowOf(1.0f)
    override val novelLineHeight: Flow<Float> = flowOf(1.0f)
    override val novelMarginPreset: Flow<String> = flowOf("NORMAL")
    override val novelFontFamily: Flow<String> = flowOf(NovelFonts.DEFAULT)
    override val novelTextAlign: Flow<String> = flowOf("JUSTIFY")
    override val novelHyphenationLang: Flow<String> = flowOf("")
    override val novelFontWeight: Flow<Int> = flowOf(400)
    override val novelDarkMode: Flow<Boolean> = flowOf(false)
    override val novelOverrideStyles: Flow<Boolean> = flowOf(true)
    override val readerAutoAdvance: Flow<Boolean> = flowOf(true)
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
    override val libraryGridZoom: Flow<Float> = flowOf(1.0f)
    override val librarySortOrder: Flow<LibrarySortOrder> = flowOf(LibrarySortOrder.LAST_READ)
    override fun pluginConfig(pkg: String, key: String): Flow<String?> = flowOf(null)
    override suspend fun setPluginConfig(pkg: String, key: String, value: String) {}
    override suspend fun setThemeMode(value: String) {}
    override suspend fun setLanguage(value: String) {}
    override suspend fun setDisplayMode(value: String) {}
    override suspend fun setShellLayoutMode(value: String) {}
    override suspend fun setBookmarkMarkerStyle(value: String) {}
    override suspend fun setExternalOpenBehavior(value: String) {}
    override suspend fun setDownloadDir(uri: String?) {}
    override suspend fun setMisdetectionDir(uri: String?) {}
    override suspend fun setComicGuidedPanelOverlay(value: Boolean) {}
    override suspend fun setComicUseMlDetection(value: Boolean) {}
    override suspend fun setActiveColorProfileId(id: Long) {}
    override suspend fun setWebtoonOverlapPercent(percent: Int) {}
    override suspend fun setWebtoonNavMode(mode: WebtoonNavMode?) {}
    override suspend fun setMangaSpreadMode(mode: String) {}
    override suspend fun setMangaSpreadOffset(offset: Boolean) {}
    override suspend fun setChapterViewMode(mode: String) {}
    override suspend fun setCollectionsViewMode(mode: String) {}
    override suspend fun setNovelFontSizeEm(value: Float) {}
    override suspend fun setNovelLineHeight(value: Float) {}
    override suspend fun setNovelMarginPreset(preset: String) {}
    override suspend fun setNovelFontFamily(family: String) {}
    override suspend fun setNovelTextAlign(align: String) {}
    override suspend fun setNovelHyphenationLang(lang: String) {}
    override suspend fun setNovelFontWeight(value: Int) {}
    override suspend fun setNovelDarkMode(dark: Boolean) {}
    override suspend fun setNovelOverrideStyles(override: Boolean) {}
    override suspend fun setReaderAutoAdvance(enabled: Boolean) {}
    override suspend fun setOfficialRepoEnabled(enabled: Boolean) {}
    override suspend fun setActiveUiPack(packageName: String) {}
    override suspend fun setLastSeenVersion(version: String) {}
    override suspend fun setEinkContextProfile(context: EinkContext, profile: EinkContextProfile) {}
    override suspend fun setScreenSaverMode(value: String) {}
    override suspend fun setScreenSaverCustomUri(uri: String) {}
    override suspend fun setScreenSaverOrientation(value: String) {}
    override suspend fun setScreenSaverFillCrop(value: Boolean) {}
    override suspend fun setLibraryGridZoom(value: Float) {}
    override suspend fun setLibrarySortOrder(order: LibrarySortOrder) {}
}

/**
 * Fängt die Novel-Setter ein und liefert konfigurierbare Novel-Flow-Werte — prüft, dass das VM
 * die Novel-Settings spiegelt und seine Setter sauber durchreicht. Restliche Flows = Defaults.
 * Captures the novel setters and delivers configurable novel flow values - checks that the VM
 * mirrors the 7 settings and passes its setters through cleanly. Remaining flows = defaults.
 */
private class CapturingSettingsRepository(
    fontSizeEm: Float = 1.0f,
    lineHeight: Float = 1.0f,
    marginPreset: String = "NORMAL",
    fontFamily: String = "",
    textAlign: String = "LEFT",
    hyphenationLang: String = "",
    fontWeight: Int = 400,
) : SettingsRepository {
    var novelFontSizeEmValue: Float? = null
    var novelLineHeightValue: Float? = null
    var novelMarginPresetValue: String? = null
    var novelFontFamilyValue: String? = null
    var novelTextAlignValue: String? = null
    var novelHyphenationLangValue: String? = null
    var novelFontWeightValue: Int? = null
    var novelDarkModeValue: Boolean? = null
    var novelOverrideStylesValue: Boolean? = null
    var libraryGridZoomValue: Float? = null

    override val themeMode: Flow<String> = flowOf("SYSTEM")
    override val language: Flow<String> = flowOf("de")
    override val displayMode: Flow<String> = flowOf("EINK")
    override val shellLayoutMode: Flow<String> = flowOf("AUTO")
    override val bookmarkMarkerStyle: Flow<String> = flowOf("UNDERLINE")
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
    override val novelFontSizeEm: Flow<Float> = flowOf(fontSizeEm)
    override val novelLineHeight: Flow<Float> = flowOf(lineHeight)
    override val novelMarginPreset: Flow<String> = flowOf(marginPreset)
    override val novelFontFamily: Flow<String> = flowOf(fontFamily)
    override val novelTextAlign: Flow<String> = flowOf(textAlign)
    override val novelHyphenationLang: Flow<String> = flowOf(hyphenationLang)
    override val novelFontWeight: Flow<Int> = flowOf(fontWeight)
    override val novelDarkMode: Flow<Boolean> = flowOf(false)
    override val novelOverrideStyles: Flow<Boolean> = flowOf(true)
    override val readerAutoAdvance: Flow<Boolean> = flowOf(true)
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
    override val libraryGridZoom: Flow<Float> = flowOf(1.0f)
    override val librarySortOrder: Flow<LibrarySortOrder> = flowOf(LibrarySortOrder.LAST_READ)
    override suspend fun setThemeMode(value: String) {}
    override suspend fun setLanguage(value: String) {}
    override suspend fun setDisplayMode(value: String) {}
    override suspend fun setShellLayoutMode(value: String) {}
    override suspend fun setBookmarkMarkerStyle(value: String) {}
    override suspend fun setExternalOpenBehavior(value: String) {}
    override suspend fun setDownloadDir(uri: String?) {}
    override suspend fun setMisdetectionDir(uri: String?) {}
    override suspend fun setComicGuidedPanelOverlay(value: Boolean) {}
    override suspend fun setComicUseMlDetection(value: Boolean) {}
    override suspend fun setActiveColorProfileId(id: Long) {}
    override suspend fun setWebtoonOverlapPercent(percent: Int) {}
    override suspend fun setWebtoonNavMode(mode: WebtoonNavMode?) {}
    override suspend fun setMangaSpreadMode(mode: String) {}
    override suspend fun setMangaSpreadOffset(offset: Boolean) {}
    override suspend fun setChapterViewMode(mode: String) {}
    override suspend fun setCollectionsViewMode(mode: String) {}
    override suspend fun setLibraryGridZoom(value: Float) {}
    override suspend fun setLibrarySortOrder(order: LibrarySortOrder) {}
    override suspend fun setNovelFontSizeEm(value: Float) { novelFontSizeEmValue = value }
    override suspend fun setNovelLineHeight(value: Float) { novelLineHeightValue = value }
    override suspend fun setNovelMarginPreset(preset: String) { novelMarginPresetValue = preset }
    override suspend fun setNovelFontFamily(family: String) { novelFontFamilyValue = family }
    override suspend fun setNovelTextAlign(align: String) { novelTextAlignValue = align }
    override suspend fun setNovelHyphenationLang(lang: String) { novelHyphenationLangValue = lang }
    override suspend fun setNovelFontWeight(value: Int) { novelFontWeightValue = value }
    override suspend fun setNovelDarkMode(dark: Boolean) { novelDarkModeValue = dark }
    override suspend fun setNovelOverrideStyles(override: Boolean) { novelOverrideStylesValue = override }
    override suspend fun setReaderAutoAdvance(enabled: Boolean) {}
    override suspend fun setOfficialRepoEnabled(enabled: Boolean) {}
    override suspend fun setActiveUiPack(packageName: String) {}
    override suspend fun setLastSeenVersion(version: String) {}
    override suspend fun setEinkContextProfile(context: EinkContext, profile: EinkContextProfile) {}
    override fun pluginConfig(pkg: String, key: String): Flow<String?> = flowOf(null)
    override suspend fun setPluginConfig(pkg: String, key: String, value: String) {}
    override suspend fun setScreenSaverMode(value: String) {}
    override suspend fun setScreenSaverCustomUri(uri: String) {}
    override suspend fun setScreenSaverOrientation(value: String) {}
    override suspend fun setScreenSaverFillCrop(value: Boolean) {}
}

/** Minimal stub: empty collections; write operations are not exercised in these tests. */
private class StubCollectionRepository : CollectionRepository {
    override val collections: Flow<List<UserCollection>> = flowOf(emptyList())
    override fun syncLinks(collectionId: Long): Flow<List<CollectionSyncLink>> = flowOf(emptyList())
    override suspend fun create(name: String, kind: CollectionKind): Long = 0
    override suspend fun rename(collectionId: Long, name: String) {}
    override suspend fun delete(collectionId: Long) {}
    override suspend fun setMembers(collectionId: Long, members: List<CollectionMember>) {}
    override suspend fun updateMemberTitles(collectionId: Long, members: List<CollectionMember>) {}
    override suspend fun addMember(collectionId: Long, member: CollectionMember) {}
    override suspend fun removeMember(collectionId: Long, sourceId: Long, remoteId: String) {}
    override suspend fun updateSyncLink(link: CollectionSyncLink) {}
    override suspend fun get(collectionId: Long): UserCollection? = null
    override suspend fun removeSource(sourceId: Long) {}
}

/** Minimal-Stub: always returns empty stats; record is a no-op. */
private class StubReadingStatsRepository : ReadingStatsRepository {
    override suspend fun record(session: ReadingSession) {}
    override fun observeStats(): kotlinx.coroutines.flow.Flow<ReadingStats> =
        flowOf(ReadingStats())
}

/** Minimal stub: active profile is OFF; write operations are not exercised in this test. */
private class StubColorProfileRepository : ColorProfileRepository {
    override fun observeAll(): Flow<List<ColorProfile>> = flowOf(emptyList())
    override fun observeActive(): Flow<ColorProfile> = flowOf(ColorProfile.OFF)
    override suspend fun upsert(profile: ColorProfile): Long = 0
    override suspend fun delete(id: Long) {}
    override suspend fun deleteByPluginPackage(pkg: String) {}
    override suspend fun setActive(id: Long) {}
}
