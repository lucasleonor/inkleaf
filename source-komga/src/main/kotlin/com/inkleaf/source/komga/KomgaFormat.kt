package com.inkleaf.source.komga

import com.inkleaf.domain.model.BookFormat

/**
 * Maps Komga's `mediaType` to the internal [BookFormat]. CBR reports different
 * suffixes depending on the RAR version (`; version=5`), hence prefix matching.
 * Missing/unknown type is treated as CBZ (most common image container).
 */
fun mediaTypeToFormat(mediaType: String): BookFormat = when {
    mediaType.startsWith("application/x-rar-compressed") -> BookFormat.CBR
    mediaType.startsWith("application/pdf") -> BookFormat.PDF
    mediaType.startsWith("application/epub+zip") -> BookFormat.EPUB
    mediaType.startsWith("application/zip") -> BookFormat.CBZ
    else -> BookFormat.CBZ
}
