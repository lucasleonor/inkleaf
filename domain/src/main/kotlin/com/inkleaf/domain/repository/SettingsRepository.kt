package com.inkleaf.domain.repository

import com.inkleaf.domain.eink.EinkContext
import com.inkleaf.domain.eink.EinkContextProfile
import kotlinx.coroutines.flow.Flow

/** App-wide settings (theme, language, display mode, download directory) as strings (UI-neutral). */
interface SettingsRepository {
    val themeMode: Flow<String>      // "LIGHT" | "DARK" | "SYSTEM"
    val language: Flow<String>       // "auto" | "de" | "en" — auto = system locale, EN fallback (#30)
    val displayMode: Flow<String>    // "EINK" | "SMARTPHONE"
    val shellLayoutMode: Flow<String>  // "AUTO" | "COMPACT" | "EXPANDED" — Home skeleton layout mode (Override)
    /** "UNDERLINE" | "MARGIN" | "FLAG" — default marker style for *new* novel bookmarks (existing ones carry their own style). */
    val bookmarkMarkerStyle: Flow<String>
    /** "ASK" | "IMPORT" | "READ_ONLY" — what to do when an external book file is opened. */
    val externalOpenBehavior: Flow<String>
    val downloadDir: Flow<String?>   // SAF tree URI or null (= internal app storage)
    /** SAF tree URI of the misdetection capture folder, null = not set (capture button hidden). */
    val misdetectionDir: Flow<String?>
    val guidedPanelOverlay: Flow<Boolean>   // Debug: show detected panel frames in comic reader
    /** Comic-Guided: panel detection via ML model plugin (PANEL_MODEL); disabled = geometry fallback. Default true. */
    val useMlDetection: Flow<Boolean>
    val activeColorProfileId: Flow<Long?>  // ID of the active color filter profile, null = none set
    val webtoonOverlapPercent: Flow<Int>  // Overlap between webtoon stripes in percent (0–50)
    /** Spread mode in the PAGED reader: "OFF" | "AUTO" (on in landscape / on large screens) | "ON". Default AUTO. */
    val pagedSpreadMode: Flow<String>
    /** true = page 0 (cover) stands alone, pairing starts at page 1 (offset). Default true (manga-typical). */
    val pagedSpreadOffset: Flow<Boolean>
    val chapterViewMode: Flow<String>  // "LIST" | "GRID" — Kapitel als Textliste oder Cover-Gitter
    val librariesViewMode: Flow<String>    // "LIST" | "TILE" | "LARGE_TILE" — Bibliotheken-Tab (Default LIST)
    val collectionsViewMode: Flow<String>  // "LIST" | "TILE" | "LARGE_TILE" — Sammlungen-Tab (Default LARGE_TILE)
    /** Book tile zoom multiplier for the E-Ink library grid (1.0 = calculated default). */
    val libraryGridZoom: Flow<Float>
    // Roman reader typography (global, applies to all novels). Strings/floats are UI-neutral;
    // the mapper NovelSettings.toReflowConfig() translates them into a ReflowConfig.
    val novelFontSizeEm: Flow<Float>          // Schriftgröße in em (1.0 = Basis)
    val novelLineHeight: Flow<Float>          // Zeilenhöhe als Faktor (1.0 = einfach)
    val novelMarginPreset: Flow<String>       // "NARROW" | "NORMAL" | "WIDE"
    val novelFontFamily: Flow<String>         // Registered family name (bundled, e.g. "DejaVu Sans")
    val novelTextAlign: Flow<String>          // "LEFT" | "JUSTIFY"
    val novelHyphenationLang: Flow<String>    // "" = disabled, otherwise language code ("de"/"en")
    val novelFontWeight: Flow<Int>            // Base font weight (400 = normal, higher = bolder)
    val readerAutoAdvance: Flow<Boolean>      // Automatically advance to next book at end of current book
    /** Whether the official plugin repository is loaded in the browser (default true). */
    val officialRepoEnabled: Flow<Boolean>
    /** Package name of the active UI pack (data-only plugin category UI_PACK); "" = none (host default). */
    val activeUiPack: Flow<String>
    /** Last app version (versionName) the user has seen. "" = never set (first run). Basis for the
     *  "what's new" modal: shows release notes exactly once after a version bump. */
    val lastSeenVersion: Flow<String>
    /** Per-context E-Ink mode overrides; unset axes fall back to the device default. */
    val einkContextProfiles: Flow<Map<EinkContext, EinkContextProfile>>
    /** Device screensaver mode (E-Ink only): "OFF" | "CUSTOM" | "BOOK_COVER". Default BOOK_COVER. */
    val screenSaverMode: Flow<String>
    /** Content URI of the user-picked custom screensaver image, or "" if none. */
    val screenSaverCustomUri: Flow<String>
    /** Screensaver scaling: true = fill width & crop top/bottom (cover), false = letterbox (contain). */
    val screenSaverFillCrop: Flow<Boolean>
    /** Orientation of the screensaver image canvas (a [ScreenSaverOrientation] name);
     *   independent of fill/crop (#58). */
    val screenSaverOrientation: Flow<String>
    suspend fun setThemeMode(value: String)
    suspend fun setLanguage(value: String)
    suspend fun setDisplayMode(value: String)
    suspend fun setShellLayoutMode(value: String)
    suspend fun setBookmarkMarkerStyle(value: String)
    suspend fun setExternalOpenBehavior(value: String)
    suspend fun setDownloadDir(uri: String?)
    /** Sets (or clears) the SAF-Tree-URI of the misdetection-capture folder. */
    suspend fun setMisdetectionDir(uri: String?)
    suspend fun setGuidedPanelOverlay(value: Boolean)
    suspend fun setUseMlDetection(value: Boolean)
    suspend fun setActiveColorProfileId(id: Long)
    suspend fun setWebtoonOverlapPercent(percent: Int)
    suspend fun setPagedSpreadMode(mode: String)
    suspend fun setPagedSpreadOffset(offset: Boolean)
    suspend fun setChapterViewMode(mode: String)
    suspend fun setLibrariesViewMode(mode: String)
    suspend fun setCollectionsViewMode(mode: String)
    suspend fun setNovelFontSizeEm(value: Float)
    suspend fun setNovelLineHeight(value: Float)
    suspend fun setNovelMarginPreset(preset: String)
    suspend fun setNovelFontFamily(family: String)
    suspend fun setNovelTextAlign(align: String)
    suspend fun setNovelHyphenationLang(lang: String)
    suspend fun setNovelFontWeight(value: Int)
    suspend fun setLibraryGridZoom(value: Float)
    suspend fun setReaderAutoAdvance(enabled: Boolean)
    suspend fun setOfficialRepoEnabled(enabled: Boolean)
    suspend fun setActiveUiPack(packageName: String)
    suspend fun setLastSeenVersion(version: String)
    suspend fun setEinkContextProfile(context: EinkContext, profile: EinkContextProfile)
    suspend fun setScreenSaverMode(value: String)
    suspend fun setScreenSaverCustomUri(uri: String)
    suspend fun setScreenSaverOrientation(value: String)
    suspend fun setScreenSaverFillCrop(value: Boolean)
    /** Value of a plugin config field (data-only plugin config), null = not set. */
    fun pluginConfig(pkg: String, key: String): Flow<String?>
    suspend fun setPluginConfig(pkg: String, key: String, value: String)
}
