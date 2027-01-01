package com.inkleaf.data.repository

import com.inkleaf.data.db.SettingEntity
import com.inkleaf.data.db.SettingsDao
import com.inkleaf.data.eink.decodeEinkContextProfiles
import com.inkleaf.data.eink.encodeEinkContextProfiles
import com.inkleaf.domain.eink.EinkContext
import com.inkleaf.domain.eink.EinkContextProfile
import com.inkleaf.domain.model.BookmarkMarkerStyle
import com.inkleaf.domain.model.ExternalOpenBehavior
import com.inkleaf.domain.model.LibrarySortOrder
import com.inkleaf.domain.model.ScreenSaverMode
import com.inkleaf.domain.model.ScreenSaverOrientation
import com.inkleaf.domain.model.ShellLayoutMode
import com.inkleaf.domain.model.WebtoonNavMode
import com.inkleaf.domain.render.NovelFonts
import com.inkleaf.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class RoomSettingsRepository(private val dao: SettingsDao) : SettingsRepository {
    override val themeMode: Flow<String> = dao.observe(KEY_THEME).map { it ?: "SYSTEM" }
    override val language: Flow<String> = dao.observe(KEY_LANG).map { it ?: "auto" } // #30: follow system locale, EN fallback
    // Default EINK: target device is an Onyx Boox.
    override val displayMode: Flow<String> = dao.observe(KEY_DISPLAY).map { it ?: "EINK" }
    // Default AUTO: derive form factor from screen width (behavior unchanged from before).
    override val shellLayoutMode: Flow<String> =
        dao.observe(KEY_SHELL_LAYOUT).map { it ?: ShellLayoutMode.AUTO.name }
    // This is now the default marker for *new* bookmarks (existing ones carry their own style).
    override val bookmarkMarkerStyle: Flow<String> =
        dao.observe(KEY_BOOKMARK_MARKER_STYLE).map { it ?: BookmarkMarkerStyle.FLAG.name }
    override val externalOpenBehavior: Flow<String> =
        dao.observe(KEY_EXTERNAL_OPEN_BEHAVIOR).map { it ?: ExternalOpenBehavior.ASK.name }
    override val downloadDir: Flow<String?> = dao.observe(KEY_DOWNLOAD_DIR)
    override val misdetectionDir: Flow<String?> = dao.observe(KEY_MISDETECTION_DIR)
    // Per-type key with legacy fallback: comic_guided_panel_overlay wins, else the old global
    // guided_panel_overlay, else false.
    override val comicGuidedPanelOverlay: Flow<Boolean> =
        dao.observe(KEY_COMIC_PANEL_OVERLAY).combine(dao.observe(KEY_PANEL_OVERLAY)) { next, legacy ->
            (next ?: legacy) == "true"
        }
    // Default true: missing key or any value except "false" → ML detection active.
    override val comicUseMlDetection: Flow<Boolean> =
        dao.observe(KEY_COMIC_USE_ML).combine(dao.observe(KEY_USE_ML)) { next, legacy ->
            (next ?: legacy) != "false"
        }
    override val activeColorProfileId: Flow<Long?> = dao.observe(KEY_ACTIVE_COLOR_PROFILE)
        .map { it?.toLongOrNull() }
    override val webtoonOverlapPercent: Flow<Int> =
        dao.observe(KEY_WEBTOON_OVERLAP).map { it?.toIntOrNull() ?: 25 }
    override val webtoonNavMode: Flow<WebtoonNavMode?> =
        dao.observe(KEY_WEBTOON_NAV_MODE).map { it?.let { v -> runCatching { WebtoonNavMode.valueOf(v) }.getOrNull() } }
    // Per-type key with legacy fallback: manga_spread_mode wins, else the old global
    // paged_spread_mode, else AUTO (spreads active on large/landscape screens).
    override val mangaSpreadMode: Flow<String> =
        dao.observe(KEY_MANGA_SPREAD_MODE).combine(dao.observe(KEY_PAGED_SPREAD_MODE)) { next, legacy ->
            next ?: legacy ?: "AUTO"
        }
    // Default true: cover alone, pairing starts at page 1 (manga-typical).
    override val mangaSpreadOffset: Flow<Boolean> =
        dao.observe(KEY_MANGA_SPREAD_OFFSET).combine(dao.observe(KEY_PAGED_SPREAD_OFFSET)) { next, legacy ->
            (next ?: legacy)?.toBooleanStrictOrNull() ?: true
        }
    // Default GRID: chapters as cover tiles (uses book covers).
    override val chapterViewMode: Flow<String> =
        dao.observe(KEY_CHAPTER_VIEW_MODE).map { it ?: "GRID" }
    // Default LARGE_TILE (3-column grid) for collections.
    override val collectionsViewMode: Flow<String> =
        dao.observe(KEY_COLLECTIONS_VIEW_MODE).map { it ?: "LARGE_TILE" }
    // Roman typography: defaults = readable initial values (NovelSettings defaults).
    override val novelFontSizeEm: Flow<Float> =
        dao.observe(KEY_NOVEL_FONT_SIZE).map { it?.toFloatOrNull() ?: 1.0f }
    override val novelLineHeight: Flow<Float> =
        dao.observe(KEY_NOVEL_LINE_HEIGHT).map { it?.toFloatOrNull() ?: 1.0f }
    override val novelMarginPreset: Flow<String> =
        dao.observe(KEY_NOVEL_MARGIN_PRESET).map { it ?: "NORMAL" }
    override val novelFontFamily: Flow<String> =
        dao.observe(KEY_NOVEL_FONT_FAMILY).map { it ?: NovelFonts.DEFAULT }
    override val novelTextAlign: Flow<String> =
        dao.observe(KEY_NOVEL_TEXT_ALIGN).map { it ?: "JUSTIFY" }
    // Default "auto": resolves to disabled for unknown/unbundled languages; safe for existing users.
    override val novelHyphenationLang: Flow<String> =
        dao.observe(KEY_NOVEL_HYPHENATION).map { it ?: "auto" }
    override val novelFontWeight: Flow<Int> =
        dao.observe(KEY_NOVEL_FONT_WEIGHT).map { it?.toIntOrNull() ?: 400 }
    override val novelDarkMode: Flow<Boolean> =
        dao.observe(KEY_NOVEL_DARK_MODE).map { it?.toBooleanStrictOrNull() ?: false }
    override val novelOverrideStyles: Flow<Boolean> =
        dao.observe(KEY_NOVEL_OVERRIDE_STYLES).map { it?.toBooleanStrictOrNull() ?: true }
    override val readerAutoAdvance: Flow<Boolean> =
        dao.observe(KEY_READER_AUTO_ADVANCE).map { it?.toBooleanStrictOrNull() ?: true }
    // Default true: load the official plugin repository in the browser by default.
    override val officialRepoEnabled: Flow<Boolean> =
        dao.observe(KEY_OFFICIAL_REPO_ENABLED).map { it?.toBooleanStrictOrNull() ?: true }
    override val activeUiPack: Flow<String> = dao.observe(KEY_ACTIVE_UI_PACK).map { it ?: "" }
    override val lastSeenVersion: Flow<String> = dao.observe(KEY_LAST_SEEN_VERSION).map { it ?: "" }
    override val einkContextProfiles: Flow<Map<EinkContext, EinkContextProfile>> =
        dao.observe(KEY_EINK_CONTEXT_PROFILES).map { decodeEinkContextProfiles(it) }
    // Default BOOK_COVER: on the E-Ink target the standby showing the current work's cover is the
    // expected behaviour; an explicit OFF is still honoured (only an unset value falls back here).
    override val screenSaverMode: Flow<String> =
        dao.observe(KEY_SCREENSAVER_MODE).map { it ?: ScreenSaverMode.BOOK_COVER.name }
    override val screenSaverCustomUri: Flow<String> =
        dao.observe(KEY_SCREENSAVER_CUSTOM_URI).map { it ?: "" }
    override val screenSaverFillCrop: Flow<Boolean> =
        dao.observe(KEY_SCREENSAVER_FILL_CROP).map { it == "true" }
    override val screenSaverOrientation: Flow<String> =
        dao.observe(KEY_SCREENSAVER_ORIENTATION).map { it ?: ScreenSaverOrientation.DEFAULT.name }
    override val libraryGridZoom: Flow<Float> =
        dao.observe(KEY_LIBRARY_GRID_ZOOM).map { it?.toFloatOrNull() ?: 1.0f }
    override val librarySortOrder: Flow<LibrarySortOrder> =
        dao.observe(KEY_LIBRARY_SORT_ORDER).map { raw ->
            runCatching { LibrarySortOrder.valueOf(raw ?: "") }.getOrNull()
                ?: LibrarySortOrder.LAST_READ
        }

    override suspend fun setThemeMode(value: String) = dao.put(SettingEntity(KEY_THEME, value))
    override suspend fun setLanguage(value: String) = dao.put(SettingEntity(KEY_LANG, value))
    override suspend fun setDisplayMode(value: String) = dao.put(SettingEntity(KEY_DISPLAY, value))
    override suspend fun setShellLayoutMode(value: String) = dao.put(SettingEntity(KEY_SHELL_LAYOUT, value))
    override suspend fun setBookmarkMarkerStyle(value: String) = dao.put(SettingEntity(KEY_BOOKMARK_MARKER_STYLE, value))
    override suspend fun setExternalOpenBehavior(value: String) = dao.put(SettingEntity(KEY_EXTERNAL_OPEN_BEHAVIOR, value))
    override suspend fun setDownloadDir(uri: String?) {
        if (uri == null) dao.delete(KEY_DOWNLOAD_DIR)
        else dao.put(SettingEntity(KEY_DOWNLOAD_DIR, uri))
    }
    override suspend fun setMisdetectionDir(uri: String?) {
        if (uri == null) dao.delete(KEY_MISDETECTION_DIR)
        else dao.put(SettingEntity(KEY_MISDETECTION_DIR, uri))
    }
    override suspend fun setComicGuidedPanelOverlay(value: Boolean) = dao.put(SettingEntity(KEY_COMIC_PANEL_OVERLAY, value.toString()))
    override suspend fun setComicUseMlDetection(value: Boolean) = dao.put(SettingEntity(KEY_COMIC_USE_ML, value.toString()))
    override suspend fun setWebtoonOverlapPercent(percent: Int) =
        dao.put(SettingEntity(KEY_WEBTOON_OVERLAP, percent.toString()))
    override suspend fun setWebtoonNavMode(mode: WebtoonNavMode?) {
        if (mode == null) dao.delete(KEY_WEBTOON_NAV_MODE)
        else dao.put(SettingEntity(KEY_WEBTOON_NAV_MODE, mode.name))
    }
    override suspend fun setMangaSpreadMode(mode: String) =
        dao.put(SettingEntity(KEY_MANGA_SPREAD_MODE, mode))
    override suspend fun setMangaSpreadOffset(offset: Boolean) =
        dao.put(SettingEntity(KEY_MANGA_SPREAD_OFFSET, offset.toString()))
    override suspend fun setChapterViewMode(mode: String) =
        dao.put(SettingEntity(KEY_CHAPTER_VIEW_MODE, mode))
    override suspend fun setCollectionsViewMode(mode: String) =
        dao.put(SettingEntity(KEY_COLLECTIONS_VIEW_MODE, mode))
    override suspend fun setNovelFontSizeEm(value: Float) =
        dao.put(SettingEntity(KEY_NOVEL_FONT_SIZE, value.toString()))
    override suspend fun setNovelLineHeight(value: Float) =
        dao.put(SettingEntity(KEY_NOVEL_LINE_HEIGHT, value.toString()))
    override suspend fun setNovelMarginPreset(preset: String) =
        dao.put(SettingEntity(KEY_NOVEL_MARGIN_PRESET, preset))
    override suspend fun setNovelFontFamily(family: String) =
        dao.put(SettingEntity(KEY_NOVEL_FONT_FAMILY, family))
    override suspend fun setNovelTextAlign(align: String) =
        dao.put(SettingEntity(KEY_NOVEL_TEXT_ALIGN, align))
    override suspend fun setNovelHyphenationLang(lang: String) =
        dao.put(SettingEntity(KEY_NOVEL_HYPHENATION, lang))
    override suspend fun setNovelFontWeight(value: Int) =
        dao.put(SettingEntity(KEY_NOVEL_FONT_WEIGHT, value.toString()))
    override suspend fun setNovelDarkMode(dark: Boolean) =
        dao.put(SettingEntity(KEY_NOVEL_DARK_MODE, dark.toString()))
    override suspend fun setNovelOverrideStyles(override: Boolean) =
        dao.put(SettingEntity(KEY_NOVEL_OVERRIDE_STYLES, override.toString()))
    override suspend fun setReaderAutoAdvance(enabled: Boolean) =
        dao.put(SettingEntity(KEY_READER_AUTO_ADVANCE, enabled.toString()))
    override suspend fun setLibraryGridZoom(value: Float) =
        dao.put(SettingEntity(KEY_LIBRARY_GRID_ZOOM, value.toString()))
    override suspend fun setLibrarySortOrder(order: LibrarySortOrder) =
        dao.put(SettingEntity(KEY_LIBRARY_SORT_ORDER, order.name))
    override suspend fun setOfficialRepoEnabled(enabled: Boolean) =
        dao.put(SettingEntity(KEY_OFFICIAL_REPO_ENABLED, enabled.toString()))
    override suspend fun setActiveUiPack(packageName: String) =
        dao.put(SettingEntity(KEY_ACTIVE_UI_PACK, packageName))
    override suspend fun setScreenSaverMode(value: String) = dao.put(SettingEntity(KEY_SCREENSAVER_MODE, value))
    override suspend fun setScreenSaverCustomUri(uri: String) = dao.put(SettingEntity(KEY_SCREENSAVER_CUSTOM_URI, uri))
    override suspend fun setScreenSaverFillCrop(value: Boolean) = dao.put(SettingEntity(KEY_SCREENSAVER_FILL_CROP, value.toString()))
    override suspend fun setScreenSaverOrientation(value: String) = dao.put(SettingEntity(KEY_SCREENSAVER_ORIENTATION, value))
    override suspend fun setEinkContextProfile(context: EinkContext, profile: EinkContextProfile) {
        val current = decodeEinkContextProfiles(dao.observe(KEY_EINK_CONTEXT_PROFILES).first())
        val next = current + (context to profile)
        dao.put(SettingEntity(KEY_EINK_CONTEXT_PROFILES, encodeEinkContextProfiles(next)))
    }

    override suspend fun setLastSeenVersion(version: String) =
        dao.put(SettingEntity(KEY_LAST_SEEN_VERSION, version))

    override suspend fun setActiveColorProfileId(id: Long) =
        dao.put(SettingEntity(KEY_ACTIVE_COLOR_PROFILE, id.toString()))

    override fun pluginConfig(pkg: String, key: String): Flow<String?> = dao.observe(pluginCfgKey(pkg, key))
    override suspend fun setPluginConfig(pkg: String, key: String, value: String) =
        dao.put(SettingEntity(pluginCfgKey(pkg, key), value))

    private companion object {
        fun pluginCfgKey(pkg: String, key: String) = "plugincfg:$pkg:$key"

        const val KEY_THEME = "theme_mode"
        const val KEY_LANG = "language"
        const val KEY_DISPLAY = "display_mode"
        const val KEY_SHELL_LAYOUT = "shell_layout_mode"
        const val KEY_BOOKMARK_MARKER_STYLE = "bookmark_marker_style"
        const val KEY_EXTERNAL_OPEN_BEHAVIOR = "external_open_behavior"
        const val KEY_DOWNLOAD_DIR = "download_dir"
        const val KEY_MISDETECTION_DIR = "misdetection_dir"
        const val KEY_PANEL_OVERLAY = "guided_panel_overlay" // legacy global key (read fallback only)
        const val KEY_USE_ML = "use_ml_detection" // legacy global key (read fallback only)
        const val KEY_COMIC_PANEL_OVERLAY = "comic_guided_panel_overlay"
        const val KEY_COMIC_USE_ML = "comic_use_ml_detection"
        const val KEY_ACTIVE_COLOR_PROFILE = "active_color_profile_id"
        const val KEY_WEBTOON_OVERLAP = "webtoon_overlap_percent"
        const val KEY_WEBTOON_NAV_MODE = "webtoon_nav_mode"
        const val KEY_PAGED_SPREAD_MODE = "paged_spread_mode" // legacy global key (read fallback only)
        const val KEY_PAGED_SPREAD_OFFSET = "paged_spread_offset" // legacy global key (read fallback only)
        const val KEY_MANGA_SPREAD_MODE = "manga_spread_mode"
        const val KEY_MANGA_SPREAD_OFFSET = "manga_spread_offset"
        const val KEY_COLLECTIONS_VIEW_MODE = "collections_view_mode"
        const val KEY_CHAPTER_VIEW_MODE = "chapter_view_mode"
        const val KEY_NOVEL_FONT_SIZE = "novel_font_size_em"
        const val KEY_NOVEL_LINE_HEIGHT = "novel_line_height"
        const val KEY_NOVEL_MARGIN_PRESET = "novel_margin_preset"
        const val KEY_NOVEL_FONT_FAMILY = "novel_font_family"
        const val KEY_NOVEL_TEXT_ALIGN = "novel_text_align"
        const val KEY_NOVEL_HYPHENATION = "novel_hyphenation_lang"
        const val KEY_NOVEL_FONT_WEIGHT = "novel_font_weight"
        const val KEY_NOVEL_DARK_MODE = "novel_dark_mode"
        const val KEY_NOVEL_OVERRIDE_STYLES = "novel_override_styles"
        const val KEY_READER_AUTO_ADVANCE = "reader_auto_advance"
        const val KEY_OFFICIAL_REPO_ENABLED = "official_repo_enabled"
        const val KEY_ACTIVE_UI_PACK = "active_ui_pack"
        const val KEY_LAST_SEEN_VERSION = "last_seen_version"
        const val KEY_EINK_CONTEXT_PROFILES = "eink_context_profiles"
        const val KEY_SCREENSAVER_MODE = "screensaver_mode"
        const val KEY_SCREENSAVER_CUSTOM_URI = "screensaver_custom_uri"
        const val KEY_SCREENSAVER_FILL_CROP = "screensaver_fill_crop"
        const val KEY_LIBRARY_GRID_ZOOM = "library_grid_zoom"
        const val KEY_LIBRARY_SORT_ORDER = "library_sort_order"
    private const val KEY_SCREENSAVER_ORIENTATION = "screensaver_orientation"
    }
}
