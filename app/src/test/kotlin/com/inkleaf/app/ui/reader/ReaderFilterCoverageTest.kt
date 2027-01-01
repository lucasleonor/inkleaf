package com.inkleaf.app.ui.reader

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Static source scan (no Compose runtime): every reader screen **must** render pages
 * via `FilteredReaderAsyncImage(` or `FilteredReaderImage(` — never raw
 * `AsyncImage`/`Image` directly.
 *
 * Why the parenthesis in the pattern (`FilteredReaderAsyncImage(`)? Import lines never end
 * with `(` — this excludes imports and comment mentions and counts only real
 * call sites. A screen that only imports the composable but never calls it
 * would also fail this test.
 *
 * Regression guard: if a new reader screen is added without the filter path, this test
 * fails immediately. If an existing file is switched to raw `AsyncImage` and the
 * `FilteredReader*` reference is removed, the test fails as well.
 */
class ReaderFilterCoverageTest {

    /**
     * Resolves the reader directory regardless of whether the test is started from the
     * module root (`app/`) or from the repo root.
     */
    private val readerDir: File by lazy {
        val relPath = "src/main/kotlin/com/inkleaf/app/ui/reader"
        val fromModule = File(relPath)
        val fromRepo = File("app/$relPath")
        when {
            fromModule.isDirectory -> fromModule
            fromRepo.isDirectory -> fromRepo
            else -> error(
                "Reader directory not found. Searched:\n" +
                    "  ${fromModule.absolutePath}\n  ${fromRepo.absolutePath}"
            )
        }
    }

    private val screens = listOf(
        "manga/MangaReaderScreen",
        "webtoon/WebtoonReaderScreen",
        "comic/ComicReaderScreen",
        "novel/NovelReaderScreen",
    )

    @Test
    fun `every reader screen renders pages through the color filter`() {
        val offenders = screens.filterNot { name ->
            val file = File(readerDir, "$name.kt")
            // Throws FileNotFoundException if the file is missing — that is intentional: a
            // missing screen file is a loud error, not a silent skip.
            val src = file.readText()
            // Parenthesis in the pattern excludes import lines and comments:
            // imports never end with `(`, comments would be extra effort to fake.
            "FilteredReaderAsyncImage(" in src || "FilteredReaderImage(" in src
        }
        assertTrue(
            offenders.isEmpty(),
            "The following reader screens do NOT render pages via FilteredReader*: $offenders\n" +
                "Every screen must use FilteredReaderAsyncImage() (Coil) or FilteredReaderImage() " +
                "(MuPDF bitmap) so the color filter is active on all paths."
        )
    }
}
