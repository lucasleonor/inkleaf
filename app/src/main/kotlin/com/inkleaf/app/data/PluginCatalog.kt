package com.inkleaf.app.data

import android.content.Context
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import com.inkleaf.app.ui.plugins.planPluginPrune
import com.inkleaf.app.ui.plugins.repo.InstallResult
import com.inkleaf.app.ui.plugins.repo.PluginInstaller
import com.inkleaf.data.plugin.repo.BrowsableEntry
import com.inkleaf.data.plugin.repo.BrowserRow
import com.inkleaf.data.plugin.repo.InstalledEntry
import com.inkleaf.data.plugin.repo.PluginKind
import com.inkleaf.data.plugin.repo.PluginRepoClient
import com.inkleaf.data.plugin.repo.RepoSource
import com.inkleaf.data.plugin.repo.RepoStore
import com.inkleaf.data.plugin.repo.installState
import com.inkleaf.data.plugin.repo.isLicenseAllowed
import com.inkleaf.data.plugin.repo.mergeRepoEntries
import com.inkleaf.data.plugin.repo.parseRepoIndex
import com.inkleaf.data.plugin.repo.pluginKindOf
import com.inkleaf.data.plugin.repo.resolveRepoUrl
import com.inkleaf.data.plugin.LanguageSpec
import com.inkleaf.data.plugin.parseFontSpecs
import com.inkleaf.data.plugin.parseLanguageSpec
import com.inkleaf.data.plugin.parseReaderPresetSpecs
import com.inkleaf.data.plugin.parseUiPackSpec
import com.inkleaf.domain.model.ReaderPreset
import com.inkleaf.domain.model.UiPackSpec
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.render.NovelFont
import com.inkleaf.domain.render.NovelFonts
import com.inkleaf.domain.render.ReflowableDocumentFactory
import com.inkleaf.domain.repository.CollectionRepository
import com.inkleaf.plugin.PluginCategory
import com.inkleaf.domain.repository.ColorProfileRepository
import com.inkleaf.domain.repository.ServerRepository
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.plugin.PluginAbi
import com.inkleaf.plugin.host.DataPluginInfo
import com.inkleaf.plugin.host.DiscoveredDataPlugin
import com.inkleaf.plugin.host.DiscoveredPlugin
import com.inkleaf.plugin.host.DiscoveredPresetPlugin
import com.inkleaf.plugin.host.PluginHost
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Pure mapping of installed plugins onto the source-agnostic [InstalledEntry] view. */
fun installedEntriesOf(
    sources: List<DiscoveredPlugin>,
    presets: List<DiscoveredPresetPlugin>,
    languages: List<DiscoveredDataPlugin> = emptyList(),
    readerPresets: List<DiscoveredDataPlugin> = emptyList(),
    uiPacks: List<DiscoveredDataPlugin> = emptyList(),
    fonts: List<DiscoveredDataPlugin> = emptyList(),
): List<InstalledEntry> =
    sources.map { InstalledEntry(it.packageName, it.metadata.displayName, PluginKind.SOURCE) } +
        presets.map { InstalledEntry(it.packageName, it.displayName, PluginKind.PRESET) } +
        languages.map { InstalledEntry(it.packageName, it.displayName, PluginKind.LANGUAGE) } +
        readerPresets.map { InstalledEntry(it.packageName, it.displayName, PluginKind.READER_PRESET) } +
        uiPacks.map { InstalledEntry(it.packageName, it.displayName, PluginKind.UI_PACK) } +
        fonts.map { InstalledEntry(it.packageName, it.displayName, PluginKind.FONT) }

/**
 * Single holder of the plugin discovery state (installed APK sources/presets + discovered
 * repo entries). Shared by [SyncCoordinator] (app start/reload) and the thin `PluginsViewModel`
 * (reader). Local scan = no network; repo fetch = network (only app start 1x + manual reload).
 */
@Singleton
class PluginCatalog @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pluginHost: PluginHost,
    private val servers: ServerRepository,
    private val registration: SourceRegistration,
    private val collections: CollectionRepository,
    private val colorProfiles: ColorProfileRepository,
    private val settings: SettingsRepository,
    private val repoStore: RepoStore,
    private val client: PluginRepoClient,
    private val installer: PluginInstaller,
    private val reflowableDocumentFactory: ReflowableDocumentFactory,
) {
    private val _sources = MutableStateFlow<List<DiscoveredPlugin>>(emptyList())
    val sources: StateFlow<List<DiscoveredPlugin>> = _sources.asStateFlow()

    private val _presetPlugins = MutableStateFlow<List<DiscoveredPresetPlugin>>(emptyList())
    val presetPlugins: StateFlow<List<DiscoveredPresetPlugin>> = _presetPlugins.asStateFlow()

    private val _languagePlugins = MutableStateFlow<List<LanguageSpec>>(emptyList())
    val languagePlugins: StateFlow<List<LanguageSpec>> = _languagePlugins.asStateFlow()

    private val _readerPresetPlugins = MutableStateFlow<List<ReaderPreset>>(emptyList())
    val readerPresetPlugins: StateFlow<List<ReaderPreset>> = _readerPresetPlugins.asStateFlow()

    /** Raw [DiscoveredDataPlugin] view of the language plugins (for the hub: packageName + displayName). */
    private val _languageDataPlugins = MutableStateFlow<List<DiscoveredDataPlugin>>(emptyList())
    val languageDataPlugins: StateFlow<List<DiscoveredDataPlugin>> = _languageDataPlugins.asStateFlow()

    /** Raw [DiscoveredDataPlugin] view of the reader-preset plugins (for the hub: packageName + displayName). */
    private val _readerPresetDataPlugins = MutableStateFlow<List<DiscoveredDataPlugin>>(emptyList())
    val readerPresetDataPlugins: StateFlow<List<DiscoveredDataPlugin>> = _readerPresetDataPlugins.asStateFlow()

    /** Parsed UI-pack specs (only effective ones, `hasAnyOverride`) — for the settings picker + application. */
    private val _uiPackPlugins = MutableStateFlow<List<UiPackSpec>>(emptyList())
    val uiPackPlugins: StateFlow<List<UiPackSpec>> = _uiPackPlugins.asStateFlow()

    /** Raw [DiscoveredDataPlugin] view of the UI-pack plugins (for the plugins tab: packageName + displayName). */
    private val _uiPackDataPlugins = MutableStateFlow<List<DiscoveredDataPlugin>>(emptyList())
    val uiPackDataPlugins: StateFlow<List<DiscoveredDataPlugin>> = _uiPackDataPlugins.asStateFlow()

    /**
     * Metadata of installed PANEL_MODEL plugins (metadata-only, no asset read).
     * Large ONNX assets are only loaded lazily via [PluginHost.binaryDataPluginBytes].
     */
    private val _panelModelDataPlugins = MutableStateFlow<List<DataPluginInfo>>(emptyList())
    val panelModelDataPlugins: StateFlow<List<DataPluginInfo>> = _panelModelDataPlugins.asStateFlow()

    // Raw discovered font plugins (Plugins tab; includes license-blocked ones so they stay uninstallable-visible).
    private val _fontDataPlugins = MutableStateFlow<List<DiscoveredDataPlugin>>(emptyList())
    val fontDataPlugins: StateFlow<List<DiscoveredDataPlugin>> = _fontDataPlugins.asStateFlow()

    // Built-in + license-allowed plugin fonts, merged for the novel font picker.
    private val _allNovelFonts = MutableStateFlow(NovelFonts.ALL)
    val allNovelFonts: StateFlow<List<NovelFont>> = _allNovelFonts.asStateFlow()

    // family -> TTF file on disk (plugin fonts + extracted built-ins), for the picker live sample.
    private val _fontSampleFiles = MutableStateFlow<Map<String, File>>(emptyMap())
    val fontSampleFiles: StateFlow<Map<String, File>> = _fontSampleFiles.asStateFlow()

    private val _discovered = MutableStateFlow<List<BrowserRow>>(emptyList())
    val discovered: StateFlow<List<BrowserRow>> = _discovered.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val fetchMutex = Mutex()

    /** Active repo sources (for the repo-management modal). */
    val reposFlow: Flow<List<RepoSource>> = repoStore.observeActive()

    fun dismissError() { _error.value = null }

    /** Loads a discovered plugin's README markdown (null on error/empty). */
    suspend fun fetchReadme(url: String): String? =
        if (url.isBlank()) null else client.fetchText(url)

    /** Installed as source-agnostic [InstalledEntry] (for the pure `visibleRows` filtering). */
    fun installedEntries(): List<InstalledEntry> =
        installedEntriesOf(
            _sources.value,
            _presetPlugins.value,
            _languageDataPlugins.value,
            _readerPresetDataPlugins.value,
            _uiPackDataPlugins.value,
            _fontDataPlugins.value,
        ) + _panelModelDataPlugins.value.map { InstalledEntry(it.packageName, it.displayName, PluginKind.PANEL_MODEL) }

    /**
     * Local APK scan (no network): rediscover sources + presets, then prune orphans
     * (uninstalled APKs → delete profiles/plugin sources). Moved out of PluginsViewModel.refresh().
     */
    suspend fun scanLocal() {
        val srcs = withContext(Dispatchers.IO) {
            runCatching { pluginHost.discoverPlugins() }
                .onFailure { Log.w("PluginCatalog", "discoverPlugins failed", it) }
                .getOrDefault(emptyList())
        }
        val presets = withContext(Dispatchers.IO) {
            runCatching { pluginHost.discoverColorPresetPlugins() }
                .onFailure { Log.w("PluginCatalog", "discoverColorPresetPlugins failed", it) }
                .getOrDefault(emptyList())
        }
        val rawLanguages = withContext(Dispatchers.IO) {
            runCatching { pluginHost.discoverDataPlugins(PluginCategory.LANGUAGE) }
                .onFailure { Log.w("PluginCatalog", "discoverLanguagePlugins failed", it) }
                .getOrDefault(emptyList())
        }
        val rawReaderPresets = withContext(Dispatchers.IO) {
            runCatching { pluginHost.discoverDataPlugins(PluginCategory.READER_PRESET) }
                .onFailure { Log.w("PluginCatalog", "discoverReaderPresetPlugins failed", it) }
                .getOrDefault(emptyList())
        }
        val rawUiPacks = withContext(Dispatchers.IO) {
            runCatching { pluginHost.discoverDataPlugins(PluginCategory.UI_PACK) }
                .onFailure { Log.w("PluginCatalog", "discoverUiPackPlugins failed", it) }
                .getOrDefault(emptyList())
        }
        val rawPanelModels = withContext(Dispatchers.IO) {
            runCatching { pluginHost.discoverDataPluginInfos(PluginCategory.PANEL_MODEL) }
                .onFailure { Log.w("PluginCatalog", "discoverPanelModelPlugins failed", it) }
                .getOrDefault(emptyList())
        }
        val rawFonts = withContext(Dispatchers.IO) {
            runCatching { pluginHost.discoverDataPlugins(PluginCategory.FONT) }
                .onFailure { Log.w("PluginCatalog", "discoverFontPlugins failed", it) }
                .getOrDefault(emptyList())
        }
        _sources.value = srcs
        _presetPlugins.value = presets
        _languageDataPlugins.value = rawLanguages
        _readerPresetDataPlugins.value = rawReaderPresets
        _uiPackDataPlugins.value = rawUiPacks
        _panelModelDataPlugins.value = rawPanelModels
        _languagePlugins.value = rawLanguages.mapNotNull { parseLanguageSpec(it.assetJson, it.abiVersion) }
        _readerPresetPlugins.value = rawReaderPresets.flatMap { parseReaderPresetSpecs(it.assetJson, it.abiVersion).orEmpty() }
        _uiPackPlugins.value = rawUiPacks
            .mapNotNull { parseUiPackSpec(it.assetJson, it.packageName, it.displayName, it.abiVersion) }
            .filter { it.hasAnyOverride }

        // Active UI-pack pointer falls back to "" when the package is no longer installed/effective.
        val activeUiPack = settings.activeUiPack.first()
        if (activeUiPack.isNotBlank() && _uiPackPlugins.value.none { it.packageName == activeUiPack }) {
            settings.setActiveUiPack("")
        }

        _fontDataPlugins.value = rawFonts
        val fontsRoot = File(context.filesDir, "plugin-fonts")
        val pluginFonts = mutableListOf<NovelFont>()
        val sampleFiles = mutableMapOf<String, File>()
        withContext(Dispatchers.IO) {
            // Gate B (sideload): only license-allowed font APKs are extracted/registered/merged.
            rawFonts.filter { isLicenseAllowed(it.license) }.forEach { plugin ->
                parseFontSpecs(plugin.assetJson, plugin.abiVersion).orEmpty().forEach { spec ->
                    val file = pluginHost.extractFontAsset(plugin.packageName, spec.asset, fontsRoot)
                        ?: return@forEach
                    reflowableDocumentFactory.registerFont(file.absolutePath)
                    pluginFonts.add(NovelFont(family = spec.family, label = spec.label, asset = file.absolutePath))
                    sampleFiles[spec.family] = file
                }
            }
            // Extract built-in TTFs too, so the picker can sample them in their real face.
            NovelFonts.ALL.forEach { font ->
                runCatching {
                    val out = File(fontsRoot, "builtin/${font.asset.substringAfterLast('/')}")
                    if (!out.exists()) {
                        out.parentFile?.mkdirs()
                        context.assets.open(font.asset).use { input -> out.outputStream().use { input.copyTo(it) } }
                    }
                    sampleFiles[font.family] = out
                }
            }
        }
        _allNovelFonts.value = NovelFonts.ALL + pluginFonts
        _fontSampleFiles.value = sampleFiles

        // Active novel font falls back to default if its plugin is gone / license-blocked.
        val activeFont = settings.novelFontFamily.first()
        if (_allNovelFonts.value.none { it.family == activeFont }) {
            settings.setNovelFontFamily(NovelFonts.DEFAULT)
        }

        val installed = (srcs.map { it.packageName } + presets.map { it.packageName }).toSet()
        val taggedPkgs = colorProfiles.observeAll().first().mapNotNull { it.pluginPackage }
        val pluginConfigs = servers.configs.first().filter { it.kind == SourceKind.PLUGIN }
        val plan = planPluginPrune(installed, taggedPkgs, pluginConfigs)
        plan.presetPackagesToDrop.forEach { colorProfiles.deleteByPluginPackage(it) }
        plan.sourceConfigIdsToRemove.forEach { id ->
            val cfg = pluginConfigs.firstOrNull { it.id == id }
            servers.remove(id)
            cfg?.let { registration.sourceIdOf(it) }?.let { collections.removeSource(it) }
        }

        // Re-derive the install states of the discovered repo entries locally (no network): after
        // install/uninstall (onResume rescan), an uninstalled plugin must immediately show up as
        // installable again in the discovery list instead of "Imported" — the network index
        // stays the same, only the local package state changes, so just re-derive.
        if (_discovered.value.isNotEmpty()) {
            _discovered.value = withContext(Dispatchers.IO) { _discovered.value.map { it.item.toRow() } }
        }
    }

    /** Network repo fetch: load active repos, merge, compute install state. */
    suspend fun fetchRepos() {
        fetchMutex.withLock {
            _loading.value = true
            try {
                val sources = repoStore.observeActive().first()
                val collected = mutableListOf<BrowsableEntry>()
                for (src in sources) {
                    val body = client.fetchIndex(src.url) ?: continue
                    val index = parseRepoIndex(body) ?: continue
                    if (!src.official) repoStore.rememberName(src.url, index.name)
                    val repoLabel = index.name.ifBlank { src.name }
                    index.plugins.forEach {
                        collected += BrowsableEntry(it, repoLabel, src.url, pluginKindOf(it.type))
                    }
                }
                val merged = mergeRepoEntries(collected)
                _discovered.value = withContext(Dispatchers.IO) { merged.map { it.toRow() } }
            } finally {
                _loading.value = false
            }
        }
    }

    private fun BrowsableEntry.toRow(): BrowserRow {
        val installedVersion = runCatching {
            PackageInfoCompat.getLongVersionCode(
                context.packageManager.getPackageInfo(entry.packageName, 0),
            )
        }.getOrNull()
        val compatible = entry.abiVersion in PluginAbi.MIN_SUPPORTED..PluginAbi.VERSION
        return BrowserRow(this, installState(entry.versionCode, installedVersion), compatible)
    }

    /** Downloads the APK, verifies the fingerprint, starts the installation (OS dialog). */
    suspend fun install(row: BrowserRow) {
        _error.value = null
        val url = resolveRepoUrl(row.item.repoUrl, row.item.entry.apkUrl)
        val dir = File(context.cacheDir, "plugin-repo").apply { mkdirs() }
        val dest = File(dir, "${row.item.entry.packageName}-${row.item.entry.versionCode}.apk")
        val ok = client.download(url, dest)
        if (!ok) { _error.value = "download"; return }
        if (row.item.kind == PluginKind.FONT && !isLicenseAllowed(row.item.entry.license)) {
            dest.delete()
            _error.value = "license_blocked"
            return
        }
        when (installer.verifyAndInstall(dest, row.item.entry.fingerprint)) {
            is InstallResult.FingerprintMismatch -> _error.value = "fingerprint"
            is InstallResult.Failed -> _error.value = "install"
            is InstallResult.SessionStarted -> Unit // OS dialog; re-scan on onResume
        }
    }

    suspend fun addRepo(url: String) { repoStore.addUserRepo(url); fetchRepos() }
    suspend fun removeRepo(id: Long) { repoStore.removeUserRepo(id); fetchRepos() }
    suspend fun setOfficialEnabled(enabled: Boolean) { repoStore.setOfficialEnabled(enabled); fetchRepos() }
}
