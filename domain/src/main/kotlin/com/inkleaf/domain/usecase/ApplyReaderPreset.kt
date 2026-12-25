package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.ReaderPresetOverrides

/**
 * Sink for [applyReaderPreset] — decouples the pure apply order from the concrete
 * SettingsRepository wiring (testable without Android). The shell (ViewModel) passes the real
 * Setter herein.
 */
class ReaderPresetSink(
    val setDisplayMode: (String) -> Unit,
    val setWebtoonOverlapPercent: (Int) -> Unit,
    val setNovelFontSizeEm: (Float) -> Unit,
    val setNovelLineHeight: (Float) -> Unit,
    val setNovelMarginPreset: (String) -> Unit,
    val setNovelFontFamily: (String) -> Unit,
    val setNovelTextAlign: (String) -> Unit,
    val setNovelHyphenationLang: (String) -> Unit,
    val setNovelFontWeight: (Int) -> Unit,
    val setGuidedPanelOverlay: (Boolean) -> Unit,
)

/** Applies only the set (non-null) fields of a preset via the [sink]. */
fun applyReaderPreset(o: ReaderPresetOverrides, sink: ReaderPresetSink) {
    o.displayMode?.let(sink.setDisplayMode)
    o.webtoonOverlapPercent?.let(sink.setWebtoonOverlapPercent)
    o.novelFontSizeEm?.let(sink.setNovelFontSizeEm)
    o.novelLineHeight?.let(sink.setNovelLineHeight)
    o.novelMarginPreset?.let(sink.setNovelMarginPreset)
    o.novelFontFamily?.let(sink.setNovelFontFamily)
    o.novelTextAlign?.let(sink.setNovelTextAlign)
    o.novelHyphenationLang?.let(sink.setNovelHyphenationLang)
    o.novelFontWeight?.let(sink.setNovelFontWeight)
    o.guidedPanelOverlay?.let(sink.setGuidedPanelOverlay)
}
