package com.komgareader.app.ui.settings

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
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.app.ui.components.ChoiceRow
import com.komgareader.app.ui.components.CompactStepperRow
import com.komgareader.app.ui.components.EinkModal
import com.komgareader.app.ui.components.FieldCaption
import com.komgareader.app.ui.components.FolderPickerRow
import com.komgareader.app.ui.components.PickerModal
import com.komgareader.app.ui.components.PickerRow
import com.komgareader.app.ui.components.ScopeHeader
import com.komgareader.app.ui.components.SegmentOption
import com.komgareader.app.ui.components.SegmentedChoiceRow
import com.komgareader.app.ui.components.SettingsGroup
import com.komgareader.app.ui.components.SettingsGroupIndent
import com.komgareader.app.ui.components.SettingsRow
import com.komgareader.app.ui.components.StepperRow
import com.komgareader.app.ui.components.SwitchRow
import com.komgareader.app.ui.reader.HyphenationPicker
import com.komgareader.domain.model.BookmarkMarkerStyle
import com.komgareader.domain.model.ReaderPreset
import com.komgareader.domain.model.ShellLayoutMode
import com.komgareader.domain.render.NovelFonts
import com.komgareader.domain.render.NovelSettings
import com.komgareader.ui.theme.EinkTokens
import kotlin.math.roundToInt

/** Schrittweite und Grenzen der Webtoon-Überlappung (in Prozent). */
private const val OVERLAP_STEP = 5
private const val OVERLAP_MIN = 0
private const val OVERLAP_MAX = 50

/**
 * Snappt Wort-/Buchstabenabstand und Erstzeileneinzug auf das [NovelSettings.SPACING_STEP]-Raster,
 * damit wiederholte +/-0.05f-Schritte nicht vom Dezimalraster driften (7x +0.05f = 0.35000002f).
 * Der persistierte Wert bleibt dadurch sauber — für Label UND User-CSS.
 */
private fun snapSpacing(value: Float): Float =
    (value / NovelSettings.SPACING_STEP).roundToInt() * NovelSettings.SPACING_STEP

/** em-Wert als Dezimal mit '.' (Locale.US), ohne hängende Nullen: 0.35000002f → "0.35". */
private fun formatEm(value: Float): String =
    java.util.Locale.US.let { "%.2f".format(it, value) }.trimEnd('0').trimEnd('.')

/**
 * Reader-Einstellungen als **scope-gruppierte Hierarchie**: dominante [ScopeHeader]
 * gliedern nach Lese-Kontext (Allgemein · Roman-Reader · Webtoon · Comic) statt nach
 * neun gleichrangigen Flach-Gruppen. Jeder Scope rendert seine Zeilen über die geteilten,
 * wiederverwendbaren Settings-Bausteine — kein Inline-Sonderwidget.
 */
@Composable
fun ReaderSettingsContent(viewModel: SettingsViewModel, query: String) {
    Column(verticalArrangement = Arrangement.spacedBy(EinkTokens.sectionGap)) {
        GeneralScope(viewModel, query)
        NovelScope(viewModel, query)
        WebtoonScope(viewModel, query)
        ComicScope(viewModel, query)
    }
}

/** Scope „Allgemein": Anzeige-Modus (Wert + Picker-Modal) und Reader-Presets. */
@Composable
private fun GeneralScope(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val shellLayoutModeStr by viewModel.shellLayoutMode.collectAsState()
    val shellLayoutMode = runCatching { ShellLayoutMode.valueOf(shellLayoutModeStr) }.getOrDefault(ShellLayoutMode.AUTO)
    val presets by viewModel.readerPresets.collectAsState()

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
            // Form-Faktor des Home-Skeletts (Override). Der Anzeige-Modus lebt jetzt in der Darstellung.
            PickerRow(
                label = s.settingsShellLayout,
                value = shellLayoutLabel(shellLayoutMode),
                onClick = { showShellLayoutPicker = true },
                query = query,
            )
            // Reader-Presets: je installierten Preset eine ChoiceRow (analog Sprach-Picker).
            // Auswahl setzt confirmPreset → Bestätigungs-Modal → applyReaderPreset.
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
 * Scope „Roman-Reader": die Roman-Typografie im nativen Settings-Stil. Stepper für Schrift,
 * Segment-Selektoren für Ränder/Ausrichtung/Silbentrennung, Wert+Picker-Modal für die
 * (lange) Schriftart-Liste. Gleiche Ranges/Presets/Fonts wie das In-Reader-Panel
 * ([NovelTypographyControls]) — alle aus [NovelSettings]/[NovelFonts] (SSOT). Das In-Reader-
 * Panel bleibt unberührt.
 */
@Composable
private fun NovelScope(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val fontSizeEm by viewModel.novelFontSizeEm.collectAsState()
    val lineHeight by viewModel.novelLineHeight.collectAsState()
    val fontWeight by viewModel.novelFontWeight.collectAsState()
    val wordSpacingEm by viewModel.novelWordSpacingEm.collectAsState()
    val letterSpacingEm by viewModel.novelLetterSpacingEm.collectAsState()
    val paragraphIndentEm by viewModel.novelParagraphIndentEm.collectAsState()
    val marginPreset by viewModel.novelMarginPreset.collectAsState()
    val textAlign by viewModel.novelTextAlign.collectAsState()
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

    // Genau EIN Modal gleichzeitig (E-Ink-Invariante).
    var showFontPicker by remember { mutableStateOf(false) }

    Column {
        ScopeHeader(s.settingsScopeNovel)
        Column(Modifier.padding(start = SettingsGroupIndent)) {
            // Schrift: Größe, Zeilenabstand, Gewicht — identisches Format zum In-Reader-Panel.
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
                CompactStepperRow(
                    label = s.novelWordSpacing,
                    valueText = "${formatEm(wordSpacingEm)} em",
                    onDecrement = { viewModel.setNovelWordSpacingEm(snapSpacing(wordSpacingEm - NovelSettings.SPACING_STEP).coerceAtLeast(NovelSettings.SPACING_MIN)) },
                    onIncrement = { viewModel.setNovelWordSpacingEm(snapSpacing(wordSpacingEm + NovelSettings.SPACING_STEP).coerceAtMost(NovelSettings.SPACING_MAX)) },
                )
                CompactStepperRow(
                    label = s.novelLetterSpacing,
                    valueText = "${formatEm(letterSpacingEm)} em",
                    onDecrement = { viewModel.setNovelLetterSpacingEm(snapSpacing(letterSpacingEm - NovelSettings.SPACING_STEP).coerceAtLeast(NovelSettings.SPACING_MIN)) },
                    onIncrement = { viewModel.setNovelLetterSpacingEm(snapSpacing(letterSpacingEm + NovelSettings.SPACING_STEP).coerceAtMost(NovelSettings.SPACING_MAX)) },
                )
                CompactStepperRow(
                    label = s.novelParagraphIndent,
                    valueText = "${formatEm(paragraphIndentEm)} em",
                    onDecrement = { viewModel.setNovelParagraphIndentEm(snapSpacing(paragraphIndentEm - NovelSettings.SPACING_STEP).coerceAtLeast(NovelSettings.SPACING_MIN)) },
                    onIncrement = { viewModel.setNovelParagraphIndentEm(snapSpacing(paragraphIndentEm + NovelSettings.SPACING_STEP).coerceAtMost(NovelSettings.SPACING_MAX)) },
                )
            }
            // Ränder/Ausrichtung/Silbentrennung als Inline-Segment-Selektoren.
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
            // Schriftart: lange Liste → Wert+Chevron → Picker-Modal.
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

/** Scope „Webtoon": die Streifen-Überlappung. */
@Composable
private fun WebtoonScope(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val overlap by viewModel.webtoonOverlapPercent.collectAsState()
    Column {
        ScopeHeader(s.settingsScopeWebtoon)
        Column(Modifier.padding(start = SettingsGroupIndent)) {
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

/** Scope „Comic (Guided)": ML-Erkennung + Panel-Rahmen einblenden + Misdetection-Capture-Ordner. */
@Composable
private fun ComicScope(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val useMlDetection by viewModel.useMlDetection.collectAsState()
    val panelOverlay by viewModel.guidedPanelOverlay.collectAsState()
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
        ScopeHeader(s.settingsScopeComic)
        Column(Modifier.padding(start = SettingsGroupIndent)) {
            SwitchRow(
                label = s.readerUseMlDetection,
                checked = useMlDetection,
                onCheckedChange = { viewModel.setUseMlDetection(it) },
                query = query,
            )
            SwitchRow(
                label = s.readerPanelOverlay,
                checked = panelOverlay,
                onCheckedChange = { viewModel.setGuidedPanelOverlay(it) },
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
