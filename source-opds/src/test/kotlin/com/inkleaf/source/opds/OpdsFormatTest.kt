package com.inkleaf.source.opds

import com.inkleaf.domain.model.BookFormat
import kotlin.test.Test
import kotlin.test.assertEquals

class OpdsFormatTest {

    @Test
    fun `application-x-cbz maps to CBZ`() {
        assertEquals(BookFormat.CBZ, opdsTypeToFormat("application/x-cbz"))
    }

    @Test
    fun `application-zip maps to CBZ`() {
        assertEquals(BookFormat.CBZ, opdsTypeToFormat("application/zip"))
    }

    @Test
    fun `application-x-cbr maps to CBR`() {
        assertEquals(BookFormat.CBR, opdsTypeToFormat("application/x-cbr"))
    }

    @Test
    fun `application-pdf maps to PDF`() {
        assertEquals(BookFormat.PDF, opdsTypeToFormat("application/pdf"))
    }

    @Test
    fun `application-epub-zip maps to EPUB`() {
        assertEquals(BookFormat.EPUB, opdsTypeToFormat("application/epub+zip"))
    }

    @Test
    fun `null falls back to CBZ`() {
        assertEquals(BookFormat.CBZ, opdsTypeToFormat(null))
    }

    @Test
    fun `unknown type falls back to CBZ`() {
        assertEquals(BookFormat.CBZ, opdsTypeToFormat("application/unknown"))
    }
}
