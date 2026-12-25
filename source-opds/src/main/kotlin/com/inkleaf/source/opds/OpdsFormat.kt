package com.inkleaf.source.opds

import com.inkleaf.domain.model.BookFormat

/**
 * Maps the MIME type from an OPDS acquisition link to a [BookFormat].
 * Unknown types fall back to CBZ.
 */
fun opdsTypeToFormat(type: String?): BookFormat = when {
    type == null -> BookFormat.CBZ
    type == "application/x-cbz" || type == "application/zip" -> BookFormat.CBZ
    type == "application/x-cbr" || type == "application/x-rar-compressed" -> BookFormat.CBR
    type == "application/pdf" -> BookFormat.PDF
    type == "application/epub+zip" -> BookFormat.EPUB
    else -> BookFormat.CBZ
}
