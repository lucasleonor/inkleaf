package com.inkleaf.domain.usecase

import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.ImageReaderMode
import kotlin.test.Test
import kotlin.test.assertEquals

class ResolveReaderForBookTest {

    private val resolve = ResolveReaderForBook()

    @Test
    fun `epub always resolves to the novel reader regardless of content type`() {
        for (type in ContentType.entries) {
            assertEquals(ReaderResolution.Novel, resolve(BookFormat.EPUB, type))
        }
        assertEquals(ReaderResolution.Novel, resolve(BookFormat.EPUB, null))
    }

    @Test
    fun `manga content type maps to paged for image formats`() {
        for (format in listOf(BookFormat.CBZ, BookFormat.CBR, BookFormat.PDF)) {
            assertEquals(ReaderResolution.Image(ImageReaderMode.PAGED), resolve(format, ContentType.MANGA))
        }
    }

    @Test
    fun `comic content type maps to the comic viewer for image formats`() {
        for (format in listOf(BookFormat.CBZ, BookFormat.CBR, BookFormat.PDF)) {
            assertEquals(ReaderResolution.Image(ImageReaderMode.COMIC), resolve(format, ContentType.COMIC))
        }
    }

    @Test
    fun `webtoon content type maps to the webtoon viewer for image formats`() {
        for (format in listOf(BookFormat.CBZ, BookFormat.CBR, BookFormat.PDF)) {
            assertEquals(ReaderResolution.Image(ImageReaderMode.WEBTOON), resolve(format, ContentType.WEBTOON))
        }
    }

    @Test
    fun `novel content type on a non-epub file is invalid`() {
        for (format in listOf(BookFormat.CBZ, BookFormat.CBR, BookFormat.PDF)) {
            assertEquals(ReaderResolution.InvalidNovel, resolve(format, ContentType.NOVEL))
        }
    }

    @Test
    fun `unknown content type on an image file asks the user`() {
        for (format in listOf(BookFormat.CBZ, BookFormat.CBR, BookFormat.PDF)) {
            assertEquals(ReaderResolution.UnknownContentType, resolve(format, null))
        }
    }
}
