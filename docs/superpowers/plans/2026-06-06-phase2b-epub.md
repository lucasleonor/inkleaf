# Phase 2b — EPUB reader (3rd reading mode, via MuPDF)

> REQUIRED SUB-SKILL: subagent-driven-development.

**Goal:** Read EPUB books. EPUB is reflowable — Komga does not serve ready-made page images for it. Therefore: download the whole EPUB file from Komga, render it to pages with **MuPDF (`:render-core`)**, show it in the reader. Completes the 3 reading modes (paged image / webtoon / EPUB reflow).

**Architecture:** `KomgaSource.downloadFile(bookRemoteId)` → whole file bytes (`GET /api/v1/books/{id}/file`). `:app` gets `:render-core` as a dependency. The reader distinguishes per `BookFormat`: `EPUB` → MuPDF path (load bytes, `MupdfDocumentFactory().open(bytes, ".epub")`, render pages to `Bitmap`), else → existing streaming image path. MuPDF rendering runs on `Dispatchers.IO`, bitmaps are cached per page; the `Document` is closed on VM cleanup.

**Tech:** `:render-core` (`Document`/`RenderedPage`/`MupdfDocumentFactory`), coroutines IO, Compose `HorizontalPager` + `Image(bitmap)`.

## Test Komga is running: EPUB series "Novels" (id `0QKW4K6NW233B`) → book id `0QKW4K6NW233C` (`application/epub+zip`). Emulator URL `http://10.0.2.2:25600/api/v1/`, key `<KOMGA_API_KEY>`.

---

### Task 0: KomgaSource.downloadFile (stream whole file)

**Files:** modify `source-komga/.../KomgaApi.kt`, `KomgaSource.kt`; test `source-komga/.../KomgaDownloadTest.kt`.

- [ ] **Step 1 (test-driven)** test (MockWebServer): `downloadFile("B1")` calls `GET books/B1/file` and returns the bytes.
```kotlin
@Test fun `downloadFile loads the whole file`() = runTest {
    server.enqueue(MockResponse().setBody("EPUBBYTES"))
    val bytes = source().downloadFile("B1")
    assertEquals("EPUBBYTES", bytes.decodeToString())
    assertTrue(server.takeRequest().path!!.endsWith("/books/B1/file"))
}
```
(Reuse the `source()`/server helpers from `KomgaSourceTest.kt` — put this test in a new file with its own MockWebServer setup, mirroring that pattern.) → RED.
- [ ] **Step 2** `KomgaApi`: `@GET("books/{id}/file") @Streaming suspend fun getFile(@Path("id") bookId: String): okhttp3.ResponseBody`. `KomgaSource`: `suspend fun downloadFile(bookRemoteId: String): ByteArray = api.getFile(bookRemoteId).bytes()`. → GREEN. Commit: `feat(komga): downloadFile (whole book file)`.

---

### Task 1: :app → :render-core dependency

**Files:** modify `app/build.gradle.kts`.

- [ ] Add `implementation(project(":render-core"))`. `./gradlew :app:assembleDebug` → SUCCESSFUL. Commit: `build(app): render-core-Dependency`.

---

### Task 2: Reader distinguishes format; EPUB loads + renders via MuPDF

**Files:** modify `app/.../ui/series/SeriesDetailScreen.kt` (onOpenBook gets format), `MainActivity.kt` (reader route + format arg), `ReaderViewModel.kt`; Create `app/.../ui/reader/EpubReaderScreen.kt`, `app/.../ui/reader/ReaderContent.kt`.

- [ ] **Step 1** Extend reader route: `reader/{bookId}/{pageCount}/{format}` (format = `book.format.name`, NavType.StringType). SeriesDetail `onOpenBook(remoteId, pageCount, format.name)`.
- [ ] **Step 2** `ReaderContent.kt`:
```kotlin
package com.komgareader.app.ui.reader
import com.komgareader.domain.render.Document
import com.komgareader.domain.source.PageRef

sealed interface ReaderContent {
    data object Loading : ReaderContent
    data class Streamed(val pages: List<PageRef>, val apiKey: String, val initialPage: Int) : ReaderContent
    data class Epub(val pageCount: Int, val initialPage: Int) : ReaderContent
    data class Error(val message: String) : ReaderContent
}
```
- [ ] **Step 3** `ReaderViewModel`: `format` from SavedStateHandle. `content: StateFlow<ReaderContent>`. When loading:
  - EPUB: `val bytes = source.downloadFile(bookId)` (on IO); `document = MupdfDocumentFactory().open(bytes, ".epub")`; `ReaderContent.Epub(document.pageCount(), initialPage)`. Keep the document in a field; `onCleared { document?.close() }`.
  - else: as before `Streamed(pages, apiKey, initialPage)`.
  - `suspend fun renderEpubPage(index: Int): Bitmap` (on `Dispatchers.IO`, cached in `MutableMap<Int, Bitmap>`): `val rp = document!!.renderPage(index, zoom = 2f, rotation = 0); Bitmap.createBitmap(rp.pixels, rp.width, rp.height, Bitmap.Config.ARGB_8888)`.
  - Progress push as before (page = index+1, totalPages = pageCount).
- [ ] **Step 4** `EpubReaderScreen`: `HorizontalPager(pageCount)`; per page `val bmp by produceState<Bitmap?>(null, page) { value = viewModel.renderEpubPage(page) }`; `if (bmp != null) Image(bmp!!.asImageBitmap(), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) else CircularProgressIndicator()`. White background (EPUB text). Tap zones like Paged (left/right to page, middle chrome), chrome with "i / n".
- [ ] **Step 5** `ReaderRoute`: when `content is ReaderContent.Epub` → `EpubReaderScreen`, else `Streamed` → existing paged/webtoon switch. `./gradlew :app:assembleDebug` → SUCCESSFUL + Smoke PASS. Commit: `feat(reader): EPUB mode via MuPDF (Download + Render)`.

---

### Task 3: Instrumented E2E (render EPUB from Komga via MuPDF)

**Files:** Create `app/src/androidTest/kotlin/com/komgareader/app/EpubReaderInstrumentedTest.kt`.

- [ ] **Step 1**
```kotlin
@Test fun renders_epub_from_komga() = runTest {
    val source = KomgaSourceProvider().from(ServerConfig(
        name="T", baseUrl="http://10.0.2.2:25600/api/v1/", apiKey="<KOMGA_API_KEY>"))!!
    val bytes = source.downloadFile("0QKW4K6NW233C")     // Novels/mistborn.epub
    assertTrue("epub bytes", bytes.size > 500)
    val doc = MupdfDocumentFactory().open(bytes, ".epub")
    assertTrue("pages > 0", doc.pageCount() > 0)
    val page = doc.renderPage(0, 2f, 0)
    val dark = page.pixels.count { val r=(it shr 16)and 0xff; val g=(it shr 8)and 0xff; val b=it and 0xff; (r+g+b)/3 < 80 }
    assertTrue("not empty: $dark", dark > 50)
    doc.close()
}
```
- [ ] **Step 2** `docker start komga-test`; `./gradlew :app:connectedDebugAndroidTest` → all green (Library + Reader + Epub). Optional screenshot of the EPUB reader to `/tmp/epub.png` (best-effort). Commit: `test(app): Instrumented E2E EPUB render from Komga`.

---

## Self-Review
- **Spec §6:** EPUB reflow mode via MuPDF on a downloaded file → tasks 0,2; render-core finally in the app → task 1.
- **Deferred:** EPUB text settings (Aa: font/size), offline persistence of the downloaded file (download phase), webtoon for local files.
- **Acceptance:** build green, smoke PASS, `connectedDebugAndroidTest` renders a real EPUB from Komga via MuPDF.
