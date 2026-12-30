package com.inkleaf.domain

import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.ReadProgress
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.Shelf
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.model.ReaderKind
import com.inkleaf.domain.source.MediaSource
import com.inkleaf.domain.source.SourceId
import com.inkleaf.domain.source.SourceManager
import com.inkleaf.domain.source.StubSource
import com.inkleaf.domain.usecase.ResolveProgressConflict
import com.inkleaf.domain.usecase.ResolveViewerType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class FakeKomga(override val id: Long, override val name: String) : MediaSource {
    override val kind: SourceKind = SourceKind.KOMGA
}

/**
 * End-to-end wiring of the foundation: deterministic source ID -> registry ->
 * viewer resolution via a shelf -> offline sync conflict rule. Proves that the
 * domain building blocks work as a pipeline, not just in isolation.
 */
class FoundationE2ETest {

    @Test
    fun `complete domain flow from source to progress`() {
        // 1. Deterministic, stable ID for a Komga server
        val komgaId = SourceId.of("Mein Komga", SourceKind.KOMGA, "https://nas.local:25600")
        assertTrue(komgaId >= 0L)

        // 2. Quelle in der reaktiven Registry registrieren und wiederfinden
        val manager = SourceManager()
        manager.register(FakeKomga(id = komgaId, name = "My Komga"))
        assertEquals("My Komga", manager.get(komgaId)?.name)

        // A missing source does not break the library - stub instead of null
        val missing = manager.getOrStub(id = 999, name = "Gone")
        assertTrue(missing is StubSource)

        // 3. Shelf declares COMIC -> viewer is deterministically COMIC
        val shelf = Shelf(id = 1, name = "Comics", sources = emptyList(), defaultContentType = ContentType.COMIC)
        val series = Series(id = 10, sourceId = komgaId, remoteId = "s-1", title = "Berserk")
        val defaultBook = Book(id = 0, sourceId = komgaId, seriesId = 10, remoteId = "b-1", title = "Berserk #1", format = BookFormat.CBZ, pageCount = 200)
        val resolveViewer = ResolveViewerType()
        assertEquals(ReaderKind.COMIC, resolveViewer(series, defaultBook, fallback = shelf.defaultContentType))

        // A series marked as webtoon overrides the shelf type
        val webtoonSeries = series.copy(contentTypeOverride = ContentType.WEBTOON)
        assertEquals(ReaderKind.WEBTOON, resolveViewer(webtoonSeries, defaultBook, fallback = shelf.defaultContentType))

        // 4. Offline-first sync: read further locally (newer) wins against the server
        val resolveConflict = ResolveProgressConflict()
        val local = ReadProgress(bookId = 10, page = 80, totalPages = 200, dirty = true, updatedAt = 5000)
        val remote = ReadProgress(bookId = 10, page = 60, totalPages = 200, updatedAt = 3000)
        assertEquals(80, resolveConflict(local, remote).page)
    }
}
