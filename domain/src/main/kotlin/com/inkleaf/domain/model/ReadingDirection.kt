package com.inkleaf.domain.model

/**
 * Reading direction of a series, source-agnostic (seam A). `VERTICAL`/`WEBTOON`
 * bedeuten vertikalen Strip; `LTR`/`RTL` paginierte Comics/Manga. `null` =
 * unknown → the viewer falls back to format or library default.
 */
enum class ReadingDirection { LTR, RTL, VERTICAL, WEBTOON }
