package com.inkleaf.app.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.data.PluginCatalog
import com.inkleaf.app.data.ScreenSaverManager
import com.inkleaf.app.data.SourceRegistration
import com.inkleaf.app.data.SyncCoordinator
import com.inkleaf.app.data.pluginServerConfig
import com.inkleaf.plugin.host.DiscoveredPlugin
import com.inkleaf.domain.eink.EinkContext
import com.inkleaf.domain.eink.EinkContextProfile
import com.inkleaf.domain.eink.EinkController
import com.inkleaf.domain.eink.EinkModeOption
import com.inkleaf.domain.model.WebtoonNavMode
import com.inkleaf.domain.model.BookmarkMarkerStyle
import com.inkleaf.domain.model.ColorProfile
import com.inkleaf.domain.model.ScreenSaverMode
import com.inkleaf.domain.model.ScreenSaverOrientation
import com.inkleaf.domain.model.ShellLayoutMode
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.render.NovelFonts
import com.inkleaf.domain.repository.CollectionRepository
import com.inkleaf.domain.repository.ColorProfileRepository
import com.inkleaf.domain.repository.KomgaUrl
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.domain.repository.ServerRepository
import com.inkleaf.domain.repository.ReadingStatsRepository
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.model.ReadingStats
import com.inkleaf.domain.model.ReaderPreset
import com.inkleaf.domain.usecase.ReaderPresetSink
import com.inkleaf.domain.usecase.applyReaderPreset
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val servers: ServerRepository,
    private val colorProfiles: ColorProfileRepository,
    private val registration: SourceRegistration,
    private val collections: CollectionRepository,
    private val coordinator: SyncCoordinator,
    private val catalog: PluginCatalog,
    private val einkController: EinkController,
    @param:ApplicationContext private val context: Context,
    private val readingStats: ReadingStatsRepository,
    private val screenSaver: ScreenSaverManager,
) : ViewModel() {
    val themeMode = settings.themeMode.stateIn(viewModelScope, SharingStarted.Eagerly, "SYSTEM")
    val language = settings.language.stateIn(viewModelScope, SharingStarted.Eagerly, "auto")
    val statsState: kotlinx.coroutines.flow.StateFlow<ReadingStats> =
        readingStats.observeStats()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReadingStats())
    val displayMode = settings.displayMode.stateIn(viewModelScope, SharingStarted.Eagerly, "EINK")
    val shellLayoutMode =
        settings.shellLayoutMode.stateIn(viewModelScope, SharingStarted.Eagerly, ShellLayoutMode.AUTO.name)
    val downloadDir = settings.downloadDir.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val misdetectionDir = settings.misdetectionDir.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** What to do when an external book file is opened via a VIEW intent (ASK/IMPORT/READ_ONLY). */
    val externalOpenBehavior =
        settings.externalOpenBehavior.stateIn(viewModelScope, SharingStarted.Eagerly, "ASK")

    fun setExternalOpenBehavior(value: String) = viewModelScope.launch { settings.setExternalOpenBehavior(value) }.let {}

    /**
     * SAF tree URI of the local folder (the one `SourceKind.LOCAL` source) or null.
     * Derived from the server list — the local folder is managed under "Downloads",
     * internally it remains a LOCAL source.
     */
    val localFolderUri = servers.configs
        .map { list -> list.firstOrNull { it.kind == SourceKind.LOCAL }?.baseUrl }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val comicGuidedPanelOverlay = settings.comicGuidedPanelOverlay.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val comicUseMlDetection = settings.comicUseMlDetection.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    // E-Ink Dynamics: device capabilities (static) + per-context overrides (persistent).
    val einkRefreshModes: List<EinkModeOption> = einkController.capabilities.refreshModes
    val einkColorModes: List<EinkModeOption> = einkController.capabilities.colorModes

    // Screensaver (E-Ink only): the device standby image. Hidden on hardware without one.
    val hasScreenSaver: Boolean = einkController.capabilities.hasEink
    val screenSaverMode = settings.screenSaverMode.stateIn(viewModelScope, SharingStarted.Eagerly, ScreenSaverMode.BOOK_COVER.name)
    val screenSaverFillCrop = settings.screenSaverFillCrop.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val screenSaverOrientation = settings.screenSaverOrientation.stateIn(viewModelScope, SharingStarted.Eagerly, ScreenSaverOrientation.DEFAULT.name)
    val einkContextProfiles = settings.einkContextProfiles
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val webtoonOverlapPercent =
        settings.webtoonOverlapPercent.stateIn(viewModelScope, SharingStarted.Eagerly, 25)
    val webtoonNavMode =
        settings.webtoonNavMode.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val readerAutoAdvance =
        settings.readerAutoAdvance.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val mangaSpreadMode =
        settings.mangaSpreadMode.stateIn(viewModelScope, SharingStarted.Eagerly, "AUTO")
    val mangaSpreadOffset =
        settings.mangaSpreadOffset.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    // Novel typography (global). Mirrored from the same SettingsRepository as the in-reader panel
    // — one source, both mount points write here (DRY). Defaults = SettingsRepository defaults.
    val novelDarkMode =
        settings.novelDarkMode.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val novelOverrideStyles =
        settings.novelOverrideStyles.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val novelFontSizeEm = settings.novelFontSizeEm.stateIn(viewModelScope, SharingStarted.Eagerly, 1.0f)
    val novelLineHeight = settings.novelLineHeight.stateIn(viewModelScope, SharingStarted.Eagerly, 1.0f)
    val novelMarginPreset = settings.novelMarginPreset.stateIn(viewModelScope, SharingStarted.Eagerly, "NORMAL")
    val novelFontFamily = settings.novelFontFamily.stateIn(viewModelScope, SharingStarted.Eagerly, NovelFonts.DEFAULT)
    val novelTextAlign = settings.novelTextAlign.stateIn(viewModelScope, SharingStarted.Eagerly, "JUSTIFY")
    val novelHyphenationLang = settings.novelHyphenationLang.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val novelFontWeight = settings.novelFontWeight.stateIn(viewModelScope, SharingStarted.Eagerly, 400)
    val bookmarkMarkerStyle =
        settings.bookmarkMarkerStyle.stateIn(viewModelScope, SharingStarted.Eagerly, BookmarkMarkerStyle.UNDERLINE.name)
    /** All configured servers (several at once, mixed source kinds). */
    val serverList = servers.configs.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val activeColorProfile = colorProfiles.observeActive()
        .stateIn(viewModelScope, SharingStarted.Eagerly, ColorProfile.OFF)

    val availableLanguages = catalog.languagePlugins
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val readerPresets = catalog.readerPresetPlugins
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Active UI pack (packageName, "" = none) + the installed UI packs for the picker. */
    val activeUiPack = settings.activeUiPack.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val availableUiPacks = catalog.uiPackPlugins.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Discovered source plugins (for the "Plugin" segment in the add-server modal). */
    val sourcePlugins = catalog.sources
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val availableNovelFonts =
        catalog.allNovelFonts.stateIn(viewModelScope, SharingStarted.Eagerly, NovelFonts.ALL)
    val fontSampleFiles =
        catalog.fontSampleFiles.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /**
     * Persists a confirmed plugin source as [ServerConfig] (kind = PLUGIN).
     * Mirrors [PluginsViewModel.addPluginSource] — both use [pluginServerConfig] (DRY).
     *
     * [id] == 0 creates a new connection; an existing rowid updates the plugin source
     * in-place (editing the URL/config via the plugin config form instead of delete + re-add).
     */
    fun addPluginSource(plugin: DiscoveredPlugin, values: Map<String, String>, id: Long = 0L) =
        viewModelScope.launch {
            servers.save(pluginServerConfig(plugin, values, id))
            coordinator.onServerChanged()
        }.let {}

    /**
     * Persists a local-folder source (kind = LOCAL): the SAF tree-uri is stored in [ServerConfig.baseUrl];
     * a local folder needs no url/apiKey/credentials. The picker already took the persistable permission.
     */
    /**
     * Sets (or replaces) the local folder — the one `SourceKind.LOCAL` source. Upsert via the
     * existing rowid so no second LOCAL entry is created (V1 = exactly one local folder).
     * Called under "Downloads"; the UI takes the persistable read permissions before the call.
     */
    fun saveLocalFolder(name: String, treeUri: String) = viewModelScope.launch {
        val existingId = servers.configs.first().firstOrNull { it.kind == SourceKind.LOCAL }?.id ?: 0L
        servers.save(ServerConfig(name = name, baseUrl = treeUri, kind = SourceKind.LOCAL, id = existingId))
        coordinator.onServerChanged()
    }.let {}

    /** Removes the local folder (LOCAL source): release the SAF permission, delete the entry + its data. */
    fun removeLocalFolder() = viewModelScope.launch {
        val cfg = servers.configs.first().firstOrNull { it.kind == SourceKind.LOCAL } ?: return@launch
        releaseTreePermission(cfg.baseUrl)
        servers.remove(cfg.id)
        registration.sourceIdOf(cfg)?.let { collections.removeSource(it) }
        // Mirror the change into the downloads table (the local rows are now stale → cleared).
        coordinator.onServerChanged()
    }.let {}

    /** Sets the download folder AND the local folder to the same SAF folder. */
    fun setBothFolders(name: String, treeUri: String) {
        setDownloadDir(treeUri)
        saveLocalFolder(name, treeUri)
    }

    /** Empties the download folder AND the local folder — the one "folder" reset of the downloads section. */
    fun clearBothFolders() {
        setDownloadDir(null)
        removeLocalFolder()
    }

    private fun releaseTreePermission(treeUri: String) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                android.net.Uri.parse(treeUri),
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    fun applyReaderPreset(preset: ReaderPreset) {
        applyReaderPreset(
            preset.overrides,
            ReaderPresetSink(
                setDisplayMode = ::setDisplayMode,
                setWebtoonOverlapPercent = ::setWebtoonOverlap,
                setNovelFontSizeEm = ::setNovelFontSizeEm,
                setNovelLineHeight = ::setNovelLineHeight,
                setNovelMarginPreset = ::setNovelMarginPreset,
                setNovelFontFamily = ::setNovelFontFamily,
                setNovelTextAlign = ::setNovelTextAlign,
                setNovelHyphenationLang = ::setNovelHyphenationLang,
                setNovelFontWeight = ::setNovelFontWeight,
                setGuidedPanelOverlay = ::setComicGuidedPanelOverlay,
            ),
        )
    }

    fun setTheme(value: String) = viewModelScope.launch { settings.setThemeMode(value) }.let {}
    fun setLanguage(value: String) = viewModelScope.launch { settings.setLanguage(value) }.let {}
    fun setDisplayMode(value: String) = viewModelScope.launch { settings.setDisplayMode(value) }.let {}

    /** Screensaver mode. Switching to CUSTOM re-applies the stored custom image immediately. */
    fun setScreenSaverMode(value: String) = viewModelScope.launch {
        settings.setScreenSaverMode(value)
        if (value == ScreenSaverMode.CUSTOM.name) {
            val uri = settings.screenSaverCustomUri.first()
            if (uri.isNotBlank()) screenSaver.applyUri(Uri.parse(uri))
        }
    }.let {}

    /** Persists the picked custom image, switches to CUSTOM mode, and applies it now. */
    fun setScreenSaverCustomImage(uri: Uri) = viewModelScope.launch {
        settings.setScreenSaverCustomUri(uri.toString())
        settings.setScreenSaverMode(ScreenSaverMode.CUSTOM.name)
        screenSaver.applyUri(uri)
    }.let {}

    /** Switches the standby canvas orientation and re-fits the last applied image at once — works
     *  for any mode (custom or book cover), since the manager caches the last source. */
    fun setScreenSaverOrientation(value: String) = viewModelScope.launch {
        settings.setScreenSaverOrientation(value)
        screenSaver.reapply()
    }.let {}
    /** Toggles fill-crop vs letterbox and re-fits the last applied image at once — works for any mode
     *  (custom or book cover), since the manager caches the last source. */
    fun setScreenSaverFillCrop(value: Boolean) = viewModelScope.launch {
        settings.setScreenSaverFillCrop(value)
        screenSaver.reapply()
    }.let {}
    fun setShellLayoutMode(value: String) =
        viewModelScope.launch { settings.setShellLayoutMode(value) }.let {}
    fun setActiveUiPack(packageName: String) =
        viewModelScope.launch { settings.setActiveUiPack(packageName) }.let {}
    fun setDownloadDir(uri: String?) = viewModelScope.launch { settings.setDownloadDir(uri) }.let {}
    fun setMisdetectionDir(uri: String?) = viewModelScope.launch { settings.setMisdetectionDir(uri) }.let {}
    fun setComicGuidedPanelOverlay(value: Boolean) = viewModelScope.launch { settings.setComicGuidedPanelOverlay(value) }.let {}
    fun setComicUseMlDetection(value: Boolean) = viewModelScope.launch { settings.setComicUseMlDetection(value) }.let {}

    fun setEinkRefreshMode(context: EinkContext, id: String?) {
        val current = einkContextProfiles.value[context] ?: EinkContextProfile()
        viewModelScope.launch {
            settings.setEinkContextProfile(context, current.copy(refreshModeId = id))
        }
    }

    fun setEinkColorMode(context: EinkContext, id: String?) {
        val current = einkContextProfiles.value[context] ?: EinkContextProfile()
        viewModelScope.launch {
            settings.setEinkContextProfile(context, current.copy(colorModeId = id))
        }
    }

    fun setWebtoonOverlap(percent: Int) =
        viewModelScope.launch { settings.setWebtoonOverlapPercent(percent) }.let {}

    fun setWebtoonNavMode(mode: WebtoonNavMode?) =
        viewModelScope.launch { settings.setWebtoonNavMode(mode) }.let {}
    fun setReaderAutoAdvance(enabled: Boolean) =
        viewModelScope.launch { settings.setReaderAutoAdvance(enabled) }.let {}
    fun setMangaSpreadMode(mode: String) =
        viewModelScope.launch { settings.setMangaSpreadMode(mode) }.let {}
    fun setMangaSpreadOffset(offset: Boolean) =
        viewModelScope.launch { settings.setMangaSpreadOffset(offset) }.let {}
    fun setNovelDarkMode(dark: Boolean) =
        viewModelScope.launch { settings.setNovelDarkMode(dark) }.let {}
    fun setNovelOverrideStyles(override: Boolean) =
        viewModelScope.launch { settings.setNovelOverrideStyles(override) }.let {}
    fun setNovelFontSizeEm(value: Float) = viewModelScope.launch { settings.setNovelFontSizeEm(value) }.let {}
    fun setNovelLineHeight(value: Float) = viewModelScope.launch { settings.setNovelLineHeight(value) }.let {}
    fun setNovelFontWeight(value: Int) = viewModelScope.launch { settings.setNovelFontWeight(value) }.let {}
    fun setNovelMarginPreset(preset: String) = viewModelScope.launch { settings.setNovelMarginPreset(preset) }.let {}
    fun setNovelTextAlign(align: String) = viewModelScope.launch { settings.setNovelTextAlign(align) }.let {}
    fun setNovelHyphenationLang(lang: String) = viewModelScope.launch { settings.setNovelHyphenationLang(lang) }.let {}
    fun setNovelFontFamily(family: String) = viewModelScope.launch { settings.setNovelFontFamily(family) }.let {}
    fun setBookmarkMarkerStyle(value: String) =
        viewModelScope.launch { settings.setBookmarkMarkerStyle(value) }.let {}
    /**
     * Creates a connection ([id] == 0) or updates it in-place ([id] != 0 = Edit).
     * [save] is an upsert via the rowid — the edit path simply passes through the existing [id].
     */
    fun saveServer(
        name: String,
        baseUrl: String,
        apiKey: String,
        username: String,
        password: String,
        kind: SourceKind = SourceKind.KOMGA,
        id: Long = 0,
    ) = viewModelScope.launch {
        servers.save(
            ServerConfig(
                // Do not Komga-normalize OPDS URLs (the feed path stays as entered).
                name = name,
                baseUrl = if (kind == SourceKind.OPDS) baseUrl.trim() else KomgaUrl.normalize(baseUrl),
                apiKey = apiKey.trimToNull(),
                username = username.trimToNull(),
                password = password.trimToNull(),
                kind = kind,
                id = id,
            )
        )
        // Server connected (new/updated) → ONLY pull its collections (never push local ones).
        coordinator.onServerChanged()
    }.let {}

    private fun String.trimToNull(): String? = trim().ifBlank { null }

    /** Removes a server connection (by rowid) and cleans up the local collection data of that source. */
    fun removeServer(id: Long) = viewModelScope.launch {
        val cfg = servers.configs.first().firstOrNull { it.id == id }
        // Local-folder source: release the persisted SAF permission so we don't leak grants.
        if (cfg?.kind == SourceKind.LOCAL) {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    android.net.Uri.parse(cfg.baseUrl),
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        servers.remove(id)
        cfg?.let { registration.sourceIdOf(it) }?.let { collections.removeSource(it) }
    }.let {}
}
