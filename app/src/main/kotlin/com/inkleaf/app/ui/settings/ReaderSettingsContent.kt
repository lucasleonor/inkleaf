package com.inkleaf.app.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.i18n.Strings
import com.inkleaf.app.ui.components.ChoiceRow
import com.inkleaf.app.ui.components.CompactStepperRow
import com.inkleaf.app.ui.components.EinkModal
import com.inkleaf.app.ui.components.FieldCaption
import com.inkleaf.app.ui.components.FolderPickerRow
import com.inkleaf.app.ui.components.PickerModal
import com.inkleaf.app.ui.components.PickerRow
import com.inkleaf.app.ui.components.ScopeHeader
import com.inkleaf.app.ui.components.SegmentOption
import com.inkleaf.app.ui.components.SegmentedChoiceRow
import com.inkleaf.app.ui.components.SettingsGroup
import com.inkleaf.app.ui.components.SettingsGroupIndent
import com.inkleaf.app.ui.components.SettingsRow
import com.inkleaf.app.ui.components.StepperRow
import com.inkleaf.app.ui.components.SwitchRow
import com.inkleaf.app.ui.reader.HyphenationPicker
import com.inkleaf.domain.model.BookmarkMarkerStyle
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.WebtoonNavMode
import com.inkleaf.domain.model.ReaderPreset
import com.inkleaf.domain.model.ShellLayoutMode
import com.inkleaf.domain.render.NovelFonts
import com.inkleaf.domain.render.NovelSettings
import com.inkleaf.ui.theme.EinkTokens

/** Step size and bounds of the webtoon overlap (in percent). */
private const val OVERLAP_STEP = 5
private const val OVERLAP_MIN = 0
private const val OVERLAP_MAX = 50

/** Scope header label keyed by the [ContentType] whose per-type settings the scope edits. */
private fun scopeHeaderLabel(s: Strings, type: ContentType): String = when (type) {
    ContentType.NOVEL -> s.settingsScopeNovel
    ContentType.MANGA -> s.settingsScopeManga
    ContentType.WEBTOON -> s.settingsScopeWebtoon
    ContentType.COMIC -> s.settingsScopeComic
}

/**
 * Reader settings as a **scope-grouped hierarchy**: prominent [ScopeHeader]s structure by
 * reading context (General - Novel - Webtoon - Manga - Comic) instead of nine flat equal
 * groups. Each scope is keyed by its [ContentType] (see [scopeHeaderLabel]) and renders its
 * rows with the shared, reusable settings building blocks - no inline special widgets.
 */
@Composable
fun ReaderSettingsContent(viewModel: SettingsViewModel, query: String) {
    Column(verticalArrangement = Arrangement.spacedBy(EinkTokens.sectionGap)) {
        GeneralScope(viewModel, query)
        NovelScope(viewModel, query)
        WebtoonScope(viewModel, query)
        MangaScope(viewModel, query)
        ComicScope(viewModel, query)
    }
}

/** Scope "General": display mode (value + picker modal) and reader presets. */
@Composable
private fun GeneralScope(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val shellLayoutModeStr by viewModel.shellLayoutMode.collectAsState()
    val shellLayoutMode = runCatching { ShellLayoutMode.valueOf(shellLayoutModeStr) }.getOrDefault(ShellLayoutMode.AUTO)
    val presets by viewModel.readerPresets.collectAsState()
    val readerAutoAdvance by viewModel.readerAutoAdvance.collectAsState()

    // Genau EIN Modal gleichzeitig (E-Ink-Invariante): null = zu.
    var showShellLayoutPicker by remember { mutableStateOf(false) }
    var confirmPreset by remember { mutableStateOf<ReaderPreset?>(null) }
    val shellLayoutLabel: (ShellLayoutMode) -> String = { mode ->
        when (mode) {
            ShellLayoutMode.AUTO -> s.shellLayoutAuto
            ShellLayoutMode.COMPACT -> s.shellLayoutCompact
            ShellLayoutMode.EXPANDED -> s.shellLayoutExpanded
        }
    }

    Column {
        ScopeHeader(s.settingsScopeGeneral)
        Column(Modifier.padding(start = SettingsGroupIndent)) {
            // Form factor of the home skeleton (override). The display mode now lives in Appearance.
            PickerRow(
                label = s.settingsShellLayout,
                value = shellLayoutLabel(shellLayoutMode),
                onClick = { showShellLayoutPicker = true },
                query = query,
            )
            // Auto-advance only fires in the paged reader (ReaderContent.Pages branch of
            // onPageSettled) - comic and webtoon readers never fire -> scope "General".
            SwitchRow(
                label = s.readerAutoAdvance,
                checked = readerAutoAdvance,
                onCheckedChange = { viewModel.setReaderAutoAdvance(it) },
                query = query,
            )
            // Reader presets: one ChoiceRow per installed preset (like the language picker).
            // Selection sets confirmPreset -> confirmation modal -> applyReaderPreset.
            if (presets.isEmpty()) {
                SettingsRow(label = s.readerPresetApply, query = query, helper = s.readerPresetNone) {}
            } else {
                presets.forEach { preset ->
                    ChoiceRow(
                        label = "${s.readerPresetApply}: ${preset.name}",
                        selected = false,
                        query = query,
                        dense = true,
                        onSelect = { confirmPreset = preset },
                    )
                }
            }
        }
    }

    if (showShellLayoutPicker) {
        PickerModal(
            title = s.settingsShellLayout,
            options = ShellLayoutMode.entries,
            selectedKey = shellLayoutMode.name,
            keyOf = { it.name },
            labelOf = shellLayoutLabel,
            onSelect = { viewModel.setShellLayoutMode(it) },
            onDismiss = { showShellLayoutPicker = false },
            closeLabel = s.close,
        )
    }

    confirmPreset?.let { p ->
        EinkModal(
            title = s.readerPresetConfirmTitle,
            onDismiss = { confirmPreset = null },
            confirmLabel = s.readerPresetApply,
            onConfirm = { viewModel.applyReaderPreset(p); confirmPreset = null },
            dismissLabel = s.cancel,
        ) {
            Text(s.readerPresetConfirmBody(p.name), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * Scope [ContentType.NOVEL]: the novel typography in native settings style. Steppers for
 * font, segment selectors for margins/alignment/hyphenation, value+picker modal for the
 * (long) font list. Same ranges/presets/fonts as the in-reader panel
 * ([NovelTypographyControls]) - all from [NovelSettings]/[NovelFonts] (SSOT). The in-reader
 * panel stays untouched.
 */
@Composable
private fun NovelScope(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val fontSizeEm by viewModel.novelFontSizeEm.collectAsState()
    val lineHeight by viewModel.novelLineHeight.collectAsState()
    val fontWeight by viewModel.novelFontWeight.collectAsState()
    val novelDarkMode by viewModel.novelDarkMode.collectAsState()
    val marginPreset by viewModel.novelMarginPreset.collectAsState()
    val textAlign by viewModel.novelTextAlign.collectAsState()
    val novelOverrideStyles by viewModel.novelOverrideStyles.collectAsState()
    val hyphenationLang by viewModel.novelHyphenationLang.collectAsState()
    val fontFamily by viewModel.novelFontFamily.collectAsState()
    val bookmarkMarkerStyle by viewModel.bookmarkMarkerStyle.collectAsState()
    val availableNovelFonts by viewModel.availableNovelFonts.collectAsState()
    val fontSampleFiles by viewModel.fontSampleFiles.collectAsState()

    // Precompute FontFamily per family key to avoid rebuilding on each recomposition.
    val fontFamilyMap = remember(fontSampleFiles) {
        fontSampleFiles.mapValues { (_, file) ->
            runCatching { FontFamily(Font(file)) }.getOrNull()
        }
    }

    // Exactly ONE modal at a time (E-Ink invariant).
    var showFontPicker by remember { mutableStateOf(false) }

    Column {
        ScopeHeader(scopeHeaderLabel(s, ContentType.NOVEL))
        Column(Modifier.padding(start = SettingsGroupIndent)) {
            SegmentedChoiceRow(
                label = s.novelTheme,
                options = listOf(
                    SegmentOption("LIGHT", s.novelThemeLight),
                    SegmentOption("DARK", s.novelThemeDark),
                ),
                selectedKey = if (novelDarkMode) "DARK" else "LIGHT",
                onSelect = { viewModel.setNovelDarkMode(it == "DARK") },
                query = query,
            )
            // Font: size, line height, weight - same format as the in-reader panel.
            FieldCaption(s.novelTextHeading)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                CompactStepperRow(
                    label = s.novelFontSize,
                    valueText = "${(fontSizeEm * 100).toInt()} %",
                    onDecrement = { viewModel.setNovelFontSizeEm((fontSizeEm - NovelSettings.FONT_SIZE_STEP).coerceAtLeast(NovelSettings.FONT_SIZE_MIN)) },
                    onIncrement = { viewModel.setNovelFontSizeEm((fontSizeEm + NovelSettings.FONT_SIZE_STEP).coerceAtMost(NovelSettings.FONT_SIZE_MAX)) },
                )
                CompactStepperRow(
                    label = s.novelLineHeight,
                    valueText = "${(lineHeight * 100).toInt()} %",
                    onDecrement = { viewModel.setNovelLineHeight((lineHeight - NovelSettings.LINE_HEIGHT_STEP).coerceAtLeast(NovelSettings.LINE_HEIGHT_MIN)) },
                    onIncrement = { viewModel.setNovelLineHeight((lineHeight + NovelSettings.LINE_HEIGHT_STEP).coerceAtMost(NovelSettings.LINE_HEIGHT_MAX)) },
                )
                CompactStepperRow(
                    label = s.novelFontWeight,
                    valueText = "+${(fontWeight - NovelSettings.FONT_WEIGHT_MIN) / NovelSettings.FONT_WEIGHT_STEP}",
                    onDecrement = { viewModel.setNovelFontWeight((fontWeight - NovelSettings.FONT_WEIGHT_STEP).coerceAtLeast(NovelSettings.FONT_WEIGHT_MIN)) },
                    onIncrement = { viewModel.setNovelFontWeight((fontWeight + NovelSettings.FONT_WEIGHT_STEP).coerceAtMost(NovelSettings.FONT_WEIGHT_MAX)) },
                )
            }
            // Margins/alignment/hyphenation as inline segment selectors.
            SegmentedChoiceRow(
                label = s.novelMargin,
                options = listOf(
                    SegmentOption(NovelSettings.MARGIN_NARROW, s.novelMarginNarrow),
                    SegmentOption(NovelSettings.MARGIN_NORMAL, s.novelMarginNormal),
                    SegmentOption(NovelSettings.MARGIN_WIDE, s.novelMarginWide),
                    SegmentOption(NovelSettings.MARGIN_XWIDE, s.novelMarginXWide),
                ),
                selectedKey = marginPreset,
                onSelect = { viewModel.setNovelMarginPreset(it) },
                query = query,
            )
            SegmentedChoiceRow(
                label = s.novelTextAlign,
                options = listOf(
                    SegmentOption("LEFT", s.novelAlignLeft),
                    SegmentOption("JUSTIFY", s.novelAlignJustify),
                ),
                selectedKey = textAlign,
                onSelect = { viewModel.setNovelTextAlign(it) },
                query = query,
            )
            SwitchRow(
                label = s.novelOverrideStyles,
                checked = novelOverrideStyles,
                onCheckedChange = { viewModel.setNovelOverrideStyles(it) },
                query = query,
            )
            HyphenationPicker(
                value = hyphenationLang,
                onValue = { viewModel.setNovelHyphenationLang(it) },
                query = query,
            )
            // Global DEFAULT marker for *new* bookmarks (existing bookmarks keep their own style,
            // changeable per-bookmark in the reader). Relabelled accordingly (request 2026-06-16).
            SegmentedChoiceRow(
                label = s.novelBookmarkDefaultMarker,
                options = listOf(
                    SegmentOption(BookmarkMarkerStyle.UNDERLINE.name, s.novelBookmarkMarkerUnderline),
                    SegmentOption(BookmarkMarkerStyle.MARGIN.name, s.novelBookmarkMarkerMargin),
                    SegmentOption(BookmarkMarkerStyle.FLAG.name, s.novelBookmarkMarkerFlag),
                ),
                selectedKey = bookmarkMarkerStyle,
                onSelect = { viewModel.setBookmarkMarkerStyle(it) },
                query = query,
            )
            // Font family: long list -> value+chevron -> picker modal.
            // Use availableNovelFonts for label lookup so plugin fonts show their real name.
            val currentFontLabel = availableNovelFonts.firstOrNull { it.family == fontFamily }?.label
                ?: NovelFonts.byFamily(fontFamily).label
            PickerRow(
                label = s.novelFontFamily,
                value = currentFontLabel,
                onClick = { showFontPicker = true },
                query = query,
            )
        }
    }

    if (showFontPicker) {
        PickerModal(
            title = s.novelFontFamily,
            options = availableNovelFonts,
            selectedKey = fontFamily,
            keyOf = { it.family },
            labelOf = { it.label },
            onSelect = { viewModel.setNovelFontFamily(it) },
            onDismiss = { showFontPicker = false },
            closeLabel = s.close,
            labelFontFamilyOf = { font -> fontFamilyMap[font.family] },
        )
    }
}

/** Scope [ContentType.WEBTOON]: the strip overlap. */
@Composable
private fun WebtoonScope(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val overlap by viewModel.webtoonOverlapPercent.collectAsState()
    val navModeStored by viewModel.webtoonNavMode.collectAsState()
    val displayMode by viewModel.displayMode.collectAsState()
    // Null = device default: E-Ink pages (tap), smartphone scrolls.
    val navMode = navModeStored ?: if (displayMode == "EINK") WebtoonNavMode.PAGED else WebtoonNavMode.SCROLL
    Column {
        ScopeHeader(scopeHeaderLabel(s, ContentType.WEBTOON))
        Column(Modifier.padding(start = SettingsGroupIndent)) {
            SegmentedChoiceRow(
                label = s.webtoonNavMode,
                options = listOf(
                    SegmentOption(WebtoonNavMode.PAGED.name, s.webtoonNavModePaged),
                    SegmentOption(WebtoonNavMode.SCROLL.name, s.webtoonNavModeScroll),
                ),
                selectedKey = navMode.name,
                onSelect = { viewModel.setWebtoonNavMode(WebtoonNavMode.valueOf(it)) },
                query = query,
            )
            StepperRow(
                label = s.webtoonOverlap,
                value = overlap,
                canDecrement = overlap > OVERLAP_MIN,
                canIncrement = overlap < OVERLAP_MAX,
                onDecrement = { viewModel.setWebtoonOverlap(overlap - OVERLAP_STEP) },
                onIncrement = { viewModel.setWebtoonOverlap(overlap + OVERLAP_STEP) },
                display = { "$it %" },
            )
        }
    }
}

/** Scope [ContentType.MANGA]: spread mode + cover offset (per-type `manga_*` keys). */
@Composable
private fun MangaScope(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val spreadMode by viewModel.mangaSpreadMode.collectAsState()
    val spreadOffset by viewModel.mangaSpreadOffset.collectAsState()
    Column {
        ScopeHeader(scopeHeaderLabel(s, ContentType.MANGA))
        Column(Modifier.padding(start = SettingsGroupIndent)) {
            SegmentedChoiceRow(
                label = s.pagedSpreadMode,
                options = listOf(
                    SegmentOption("OFF", s.pagedSpreadOff),
                    SegmentOption("AUTO", s.shellLayoutAuto),
                    SegmentOption("ON", s.pagedSpreadOn),
                ),
                selectedKey = spreadMode,
                onSelect = { viewModel.setMangaSpreadMode(it) },
                query = query,
            )
            SwitchRow(
                label = s.pagedSpreadOffset,
                checked = spreadOffset,
                onCheckedChange = { viewModel.setMangaSpreadOffset(it) },
                query = query,
            )
        }
    }
}

/** Scope [ContentType.COMIC]: ML detection + show panel frames + misdetection capture folder. */
@Composable
private fun ComicScope(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val useMlDetection by viewModel.comicUseMlDetection.collectAsState()
    val panelOverlay by viewModel.comicGuidedPanelOverlay.collectAsState()
    val misdetectionUri by viewModel.misdetectionDir.collectAsState()

    val misdetectionPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            viewModel.setMisdetectionDir(uri.toString())
        }
    }

    val misdetectionPath = misdetectionUri?.let { treeUriToDisplayPath(it) }

    Column {
        ScopeHeader(scopeHeaderLabel(s, ContentType.COMIC))
        Column(Modifier.padding(start = SettingsGroupIndent)) {
            SwitchRow(
                label = s.readerUseMlDetection,
                checked = useMlDetection,
                onCheckedChange = { viewModel.setComicUseMlDetection(it) },
                query = query,
            )
            SwitchRow(
                label = s.readerPanelOverlay,
                checked = panelOverlay,
                onCheckedChange = { viewModel.setComicGuidedPanelOverlay(it) },
                query = query,
            )
            SettingsGroup(s.misdetectionDirLabel, query) {
                FolderPickerRow(
                    path = misdetectionPath ?: s.misdetectionDirPick,
                    onClick = { misdetectionPicker.launch(null) },
                    onReset = if (misdetectionUri != null) ({ viewModel.setMisdetectionDir(null) }) else null,
                )
            }
        }
    }
}
