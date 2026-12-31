package com.inkleaf.app.ci

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.ReaderKind
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.SourceFilter
import com.inkleaf.domain.usecase.ResolveViewerType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Spec section 9 Block C - deterministic reader dispatch on real fixture metadata. */
@RunWith(AndroidJUnit4::class)
class BlockCViewerDispatchTest {

    private lateinit var stack: CiSourceStack
    private val resolve = ResolveViewerType()

    @Before fun setUp() { stack = CiSourceStack() }
    @After fun tearDown() { stack.close() }

    private suspend fun firstSeries(source: BrowsableSource, title: String) =
        source.browse(0, SourceFilter()).items.first { it.title == title }

    /** C9: Manga (CBZ) with shelf tag MANGA -> the viewer defined for MANGA (paged family). */
    @Test fun c9_manga_dispatches_to_manga_viewer() = runTest {
        stack.register(CiKomga.A)
        val source = stack.activeSource.all().first()
        val series = firstSeries(source, CiFixtures.MANGA_SERIES)
        val book = source.books(series.remoteId).first()
        assertEquals("Manga book is an archive (CBZ)", BookFormat.CBZ, book.format)

        val viewer = resolve(series, book, fallback = ContentType.MANGA)
        assertEquals("MANGA-Shelf -> MANGA-Viewer", resolve.forContentType(ContentType.MANGA), viewer)
    }

    /** C10: Webtoon (CBZ) with shelf tag WEBTOON -> webtoon viewer. */
    @Test fun c10_webtoon_dispatches_to_webtoon_viewer() = runTest {
        stack.register(CiKomga.B)
        val source = stack.activeSource.all().first()
        val series = firstSeries(source, CiFixtures.WEBTOON_SERIES)
        val book = source.books(series.remoteId).first()

        val viewer = resolve(series, book, fallback = ContentType.WEBTOON)
        assertEquals("WEBTOON-Shelf -> WEBTOON-Viewer", ReaderKind.WEBTOON, viewer)
    }

    /** C11: Novel (EPUB) -> NOVEL viewer, independent of the shelf tag (format beats fallback). */
    @Test fun c11_novel_epub_dispatches_to_novel_viewer() = runTest {
        stack.register(CiKomga.A)
        val source = stack.activeSource.all().first()
        val series = firstSeries(source, CiFixtures.NOVELS_A.first()) // "Alpha-Novel"
        val book = source.books(series.remoteId).first()
        assertEquals("Novel book is EPUB", BookFormat.EPUB, book.format)

        // Even with a misleading MANGA fallback, EPUB -> NOVEL must win.
        val viewer = resolve(series, book, fallback = ContentType.MANGA)
        assertEquals("EPUB -> NOVEL (format beats shelf fallback)", ReaderKind.NOVEL, viewer)
    }

    /** C12: contentTypeOverride beats the shelf fallback (no auto-detection). */
    @Test fun c12_override_beats_shelf_fallback() = runTest {
        stack.register(CiKomga.A)
        val source = stack.activeSource.all().first()
        val series = firstSeries(source, CiFixtures.MANGA_SERIES)
        val book = source.books(series.remoteId).first()

        // Manga series artificially overridden to NOVEL -> override wins against the MANGA fallback.
        val overridden = series.copy(contentTypeOverride = ContentType.NOVEL)
        val viewer = resolve(overridden, book, fallback = ContentType.MANGA)
        assertEquals("Override NOVEL beats fallback MANGA", ReaderKind.NOVEL, viewer)
    }
}
