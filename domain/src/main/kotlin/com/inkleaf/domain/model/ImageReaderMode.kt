package com.inkleaf.domain.model

/**
 * Per-book viewer for image files (CBZ/CBR/PDF). Picked from the series'
 * [ContentType] (or a user selection dialog) via `ResolveReaderForBook` and carried
 * as a nav argument. EPUB books always use the novel reader and have no image mode.
 *
 * - [PAGED]: one page per screen with optional double spreads (manga-style).
 * - [WEBTOON]: vertical strip, frame steps instead of pages.
 * - [COMIC]: guided panel-zoom reader.
 */
enum class ImageReaderMode { PAGED, WEBTOON, COMIC }
