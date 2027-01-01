package com.inkleaf.app.data

import com.inkleaf.app.eink.RecordingEinkController
import com.inkleaf.data.eink.EinkContextController
import com.inkleaf.domain.eink.EinkContext
import com.inkleaf.domain.eink.EinkContextProfile
import com.inkleaf.domain.eink.EinkController
import com.inkleaf.domain.eink.RefreshMode
import com.inkleaf.domain.eink.Region
import com.inkleaf.domain.eink.EinkCapabilities
import com.inkleaf.domain.eink.ButtonEvent
import com.inkleaf.domain.render.NovelFonts
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.model.LibrarySortOrder
import com.inkleaf.domain.model.WebtoonNavMode
import com.inkleaf.domain.model.ScreenSaverOrientation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EinkContextControllerTest {

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------

    private class StubSettings : SettingsRepository {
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
        override val screenSaverMode: Flow<String> = flowOf("OFF")
        override val screenSaverCustomUri: Flow<String> = flowOf("")
        override val screenSaverFillCrop: Flow<Boolean> = flowOf(false)
        override val screenSaverOrientation: Flow<String> = flowOf(ScreenSaverOrientation.DEFAULT.name)
        override val libraryGridZoom: Flow<Float> = flowOf(1.0f)
        override val librarySortOrder: Flow<LibrarySortOrder> = flowOf(LibrarySortOrder.LAST_READ)
        override suspend fun setScreenSaverMode(value: String) {}
        override suspend fun setScreenSaverCustomUri(uri: String) {}
        override suspend fun setScreenSaverOrientation(value: String) {}
        override suspend fun setScreenSaverFillCrop(value: Boolean) {}
        override suspend fun setLibraryGridZoom(value: Float) {}
        override suspend fun setLibrarySortOrder(order: LibrarySortOrder) {}
    }

    private fun controllerWith(eink: EinkController) = EinkContextController(
        controller = eink,
        settings = StubSettings(),
    )

    // ---------------------------------------------------------------
    // Tests
    // ---------------------------------------------------------------

    @Test
    fun `manualFullRefresh issues a FULL refresh`() = runTest {
        val fake = RecordingEinkController()
        controllerWith(fake).manualFullRefresh()
        assertEquals(RefreshMode.FULL, fake.lastRefreshMode)
    }

    @Test
    fun `manualFullRefresh passes a zero region`() = runTest {
        val fake = RecordingEinkController()
        controllerWith(fake).manualFullRefresh()
        assertEquals(Region(0, 0, 0, 0), fake.lastRefreshRegion)
    }

    @Test
    fun `manualFullRefresh on no-eink device does not throw`() = runTest {
        val noOp = object : EinkController {
            override val capabilities = EinkCapabilities(hasEink = false, canColor = false, canInvert = false)
            override val buttonEvents: Flow<ButtonEvent> = emptyFlow()
            override fun refresh(region: Region, mode: RefreshMode) {}
            override fun setContrast(level: Int) {}
            override fun setInverted(inverted: Boolean) {}
            override fun applyRefreshMode(id: String?) {}
            override fun applyColorMode(id: String?) {}
            override fun defaultProfile(context: EinkContext) = EinkContextProfile()
        }
        // Must not throw — NoOp simply absorbs the call
        controllerWith(noOp).manualFullRefresh()
    }
}
