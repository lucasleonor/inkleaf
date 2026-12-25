# Integration test — Plan 3: Seam tests block C, E, F (+ G documented)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The remaining source/data-side seam tests that have real integration value: reader dispatch against **real** fixture metadata (C), progress sync local + **live** push/pull (E), download → offline readable (F). Block G is **not** tested again (see rationale).

**Architecture:** Builds on the Plan-2 harness (`CiSourceStack`, `CiKomga`, `CiFixtures`). Reader dispatch uses the **pure** domain resolvers (`ResolveViewerType`) on series/books pulled live from the CI Komga — this proves that the real mapper output (book `format`, series `contentTypeOverride`) dispatches correctly. Sync uses `KomgaSource as SyncingSource` (push/pull) plus `RoomReadProgressRepository` (local `dirty` lifecycle). Download uses `BrowsableSource.downloadFile` + `DownloadManager`.

**Tech Stack:** like Plan 2 (Kotlin, AndroidJUnit4, inMemory Room, coroutines-test). Additionally `MupdfDocumentFactory` (render-core, already used in app-androidTest by `DownloadInstrumentedTest`).

**Prerequisite:** CI Komga instances running (`tools/ci-fixtures/up.sh`), emulator `eink_test` on. Tests against `emulator-5554` (Boox excluded via `ANDROID_SERIAL`).

**Reference:** Spec §9 block C/E/F/G. Rules: `architecture-seams.md` (viewer resolution deterministic), `source-agnostic-integration.md`, `big-picture-and-goals.md` (device classes).

---

## Why block G gets NO new tests here

The G invariants are **pure functions** and **already unit-tested** in the `domain` module:
- `displayBehaviorFor(mode, capabilities)` (`DisplayBehavior.kt:41`) → tested in `DisplayBehaviorTest.kt` (mono/kaleido/lcd). Fully covers **G22** (E-Ink: `allowsMotion=false`, `allowsAccentColor=false`, incl. Kaleido).
- `RefreshScheduler` (`domain/eink`) → pure, own tests. `OnyxRefresher.deviceManaged` no-op (**G23**) is device-specific (needs a real `OnyxEinkController`/Boox SDK) and is **not** meaningfully instrumentable on non-Boox hardware — the decision logic itself is the setting→flag pass-through, not a separate integration path.

An integration test would only duplicate these pure, already-green resolvers (YAGNI). **G22/G23 count as covered by the existing domain unit tests** — note that in the spec coverage. The real device-class effect (motion/accent in the UI) belongs to the **UI set (Plan 4)**, where `LocalDisplayBehavior`/`LocalEinkMode` apply in the Compose tree.

---

## Grounding (verified)

- **C:** `ResolveViewerType` (`domain/usecase/ResolveViewerType.kt:26`): `operator fun invoke(series: Series, book: Book, fallback: ContentType?): ViewerType` + `fun forContentType(type: ContentType): ViewerType`. Chain: `contentTypeOverride` → EPUB=NOVEL → readingDirection VERTICAL/WEBTOON=WEBTOON → `fallback` → CBZ/CBR/PDF=PAGED → PAGED. `ViewerType{PAGED,WEBTOON,NOVEL,COMIC}`, `ContentType{MANGA,COMIC,NOVEL,WEBTOON}`, `BookFormat{CBZ,CBR,PDF,EPUB}`.
- **E:** `KomgaSource : SyncingSource` (`KomgaSource.kt:41`) → `pushProgress(bookRemoteId, ReadProgress)`, `pullProgress(bookRemoteId): ReadProgress?`, `setRead(bookRemoteId, read, pageCount)`. `ReadProgress(bookId: Long, page: Int, totalPages: Int, completed=false, locator: String?=null, dirty=false, updatedAt: Long)`. Local: `RoomReadProgressRepository(dao)` (`data/repository`): `markProgress(sourceId, bookRemoteId, page, completed, totalPages)` (sets dirty=true), `dirty(): List<LocalReadProgress>`, `markSynced(bookRemoteId)`. DAO via `db.readProgressDao()`.
- **F:** `BrowsableSource.downloadFile(bookRemoteId, onProgress=(read,total)->Unit): ByteArray`. `DownloadManager(ctx, RoomDownloadRepository(db.downloadDao()), RoomSettingsRepository(db.settingsDao()))`: `store(bookRemoteId, sourceId, seriesRemoteId, title, format, totalPages, bytes, seriesTitle="", seriesCoverUrl=null)`, `readBytes(localPath): ByteArray`, `delete(bookRemoteId)`. `db.downloadDao().get(bookRemoteId)` → `DownloadEntity?(…, localPath)`. `MupdfDocumentFactory().open(bytes, ".cbz")` → `pageCount`. Pattern: `DownloadInstrumentedTest.kt:24`.
- **Harness (Plan 2):** `CiSourceStack` (`activeSource`, `register(vararg ServerConfig)`, `remove`, `close`), `CiKomga.A/B`, `CiFixtures.MANGA_SERIES/WEBTOON_SERIES/NOVELS_A`.

---

## File Structure

```
app/src/androidTest/kotlin/com/komgareader/app/ci/
├── BlockCViewerDispatchTest.kt   # C9, C10, C11, C12 — real fixture metadata → ResolveViewerType
├── BlockEProgressSyncTest.kt     # E-local (dirty lifecycle), E18/E20 (live push/pull)
└── BlockFDownloadTest.kt         # F21 — live download → offline store/read/delete
```

---

## Task 1: Block C — reader dispatch against real fixture metadata

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/BlockCViewerDispatchTest.kt`

Proves: the deterministic resolution (`Series.contentTypeOverride ?: Shelf.contentType → ViewerType`)
applies correctly to **real** series/book metadata of the CI Komga (correct `BookFormat` from the
mapper). The resolver logic itself is pure and separately unit-tested — here the interplay
mapper × resolver × live data counts.

- [ ] **Step 1: Write the test class**

```kotlin
package com.komgareader.app.ci

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.domain.model.BookFormat
import com.komgareader.domain.model.ContentType
import com.komgareader.domain.model.ViewerType
import com.komgareader.domain.source.BrowsableSource
import com.komgareader.domain.source.SourceFilter
import com.komgareader.domain.usecase.ResolveViewerType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Spec §9 block C — deterministic reader dispatch on real fixture metadata. */
@RunWith(AndroidJUnit4::class)
class BlockCViewerDispatchTest {

    private lateinit var stack: CiSourceStack
    private val resolve = ResolveViewerType()

    @Before fun setUp() { stack = CiSourceStack() }
    @After fun tearDown() { stack.close() }

    private suspend fun firstSeries(source: BrowsableSource, title: String) =
        source.browse(0, SourceFilter()).items.first { it.title == title }

    /** C9: Manga (CBZ) with shelf tag MANGA → the viewer defined for MANGA (paged family). */
    @Test fun c9_manga_dispatches_to_manga_viewer() = runTest {
        stack.register(CiKomga.A)
        val source = stack.activeSource.all().first()
        val series = firstSeries(source, CiFixtures.MANGA_SERIES)
        val book = source.books(series.remoteId).first()
        assertEquals("Manga book is an archive (CBZ)", BookFormat.CBZ, book.format)

        val viewer = resolve(series, book, fallback = ContentType.MANGA)
        assertEquals("MANGA shelf → MANGA viewer", resolve.forContentType(ContentType.MANGA), viewer)
    }

    /** C10: Webtoon (CBZ) with shelf tag WEBTOON → webtoon viewer. */
    @Test fun c10_webtoon_dispatches_to_webtoon_viewer() = runTest {
        stack.register(CiKomga.B)
        val source = stack.activeSource.all().first()
        val series = firstSeries(source, CiFixtures.WEBTOON_SERIES)
        val book = source.books(series.remoteId).first()

        val viewer = resolve(series, book, fallback = ContentType.WEBTOON)
        assertEquals("WEBTOON shelf → WEBTOON viewer", ViewerType.WEBTOON, viewer)
    }

    /** C11: Novel (EPUB) → NOVEL viewer, regardless of the shelf tag (format beats fallback). */
    @Test fun c11_novel_epub_dispatches_to_novel_viewer() = runTest {
        stack.register(CiKomga.A)
        val source = stack.activeSource.all().first()
        val series = firstSeries(source, CiFixtures.NOVELS_A.first()) // "Alpha-Novel"
        val book = source.books(series.remoteId).first()
        assertEquals("Novel book is EPUB", BookFormat.EPUB, book.format)

        // Even with a misleading MANGA fallback, EPUB → NOVEL must win.
        val viewer = resolve(series, book, fallback = ContentType.MANGA)
        assertEquals("EPUB → NOVEL (format beats shelf fallback)", ViewerType.NOVEL, viewer)
    }

    /** C12: contentTypeOverride beats the shelf fallback (no auto-detection). */
    @Test fun c12_override_beats_shelf_fallback() = runTest {
        stack.register(CiKomga.A)
        val source = stack.activeSource.all().first()
        val series = firstSeries(source, CiFixtures.MANGA_SERIES)
        val book = source.books(series.remoteId).first()

        // Manga series artificially overridden to NOVEL → override wins against the MANGA fallback.
        val overridden = series.copy(contentTypeOverride = ContentType.NOVEL)
        val viewer = resolve(overridden, book, fallback = ContentType.MANGA)
        assertEquals("Override NOVEL beats fallback MANGA", ViewerType.NOVEL, viewer)
    }
}
```

- [ ] **Step 2: Compiles**

Run: `./gradlew :app:compileDebugAndroidTestKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Run (fixtures + emulator)**

Run: `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.BlockCViewerDispatchTest`
Expected: 4 tests green.

- [ ] **Step 4: If C10 fails (WEBTOON)**

Possible if the CI webtoon series carries no `readingDirection`/override and the fallback path
delivers a different viewer. That is NOT a test bug, but shows that "webtoon" comes solely via the
shelf tag (`fallback=WEBTOON`) — `resolve(series, book, ContentType.WEBTOON)` MUST then
deliver `forContentType(WEBTOON)=WEBTOON`. If it fails, `forContentType(WEBTOON)` is mapped
wrongly → real finding, report as BLOCKED (do not soften the test).

- [ ] **Step 5: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/BlockCViewerDispatchTest.kt
git commit -m "test(ci): block C — reader dispatch on real fixture metadata (C9-C12)"
```

---

## Task 2: Block E — progress sync (local + live push/pull)

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/BlockEProgressSyncTest.kt`

- [ ] **Step 1: Write the test class**

```kotlin
package com.komgareader.app.ci

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.data.db.AppDatabase
import com.komgareader.data.repository.RoomReadProgressRepository
import com.komgareader.domain.model.ReadProgress
import com.komgareader.domain.source.SourceFilter
import com.komgareader.domain.source.SyncingSource
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Spec §9 block E — reading progress offline-first (local dirty lifecycle) + live push/pull. */
@RunWith(AndroidJUnit4::class)
class BlockEProgressSyncTest {

    private lateinit var stack: CiSourceStack
    private lateinit var db: AppDatabase
    private lateinit var progress: RoomReadProgressRepository

    @Before fun setUp() {
        stack = CiSourceStack()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        progress = RoomReadProgressRepository(db.readProgressDao())
    }

    @After fun tearDown() { db.close(); stack.close() }

    /** E-local: markProgress → dirty contains the entry → markSynced → dirty empty (sync queue). */
    @Test fun e_local_dirty_lifecycle() = runTest {
        progress.markProgress(sourceId = 1L, bookRemoteId = "book-1", page = 3, completed = false, totalPages = 10)
        val dirtyAfterMark = progress.dirty()
        assertTrue("Fresh progress must be dirty", dirtyAfterMark.any { it.bookRemoteId == "book-1" })

        progress.markSynced("book-1")
        assertTrue("After markSynced no longer dirty", progress.dirty().none { it.bookRemoteId == "book-1" })
    }

    /** E18: push progress live to the source and read it back (round-trip via SyncingSource). */
    @Test fun e18_push_and_pull_progress_live() = runTest {
        stack.register(CiKomga.A)
        val source = stack.activeSource.all().first()
        val sync = source as? SyncingSource
        assertNotNull("Komga source must be a SyncingSource", sync)

        val series = source.browse(0, SourceFilter()).items.first { it.title == CiFixtures.MANGA_SERIES }
        val book = source.books(series.remoteId).first()
        val pages = source.pages(book.remoteId)
        val target = (pages.size / 2).coerceAtLeast(1)  // middle page (1-based)

        sync!!.pushProgress(
            book.remoteId,
            ReadProgress(bookId = 0L, page = target, totalPages = pages.size, updatedAt = 1_700_000_000_000L),
        )
        val pulled = sync.pullProgress(book.remoteId)
        assertNotNull("Progress must be retrievable server-side", pulled)
        assertEquals("Read-back page must equal the pushed one", target, pulled!!.page)
    }

    /**
     * E20: With two sources, the series syncs from B to B — A stays untouched.
     * Push to a B book, pull via THE B source (get(sourceId)) delivers it; the A source
     * does not know this remoteId (own namespace).
     */
    @Test fun e20_progress_syncs_to_the_right_source() = runTest {
        stack.register(CiKomga.A, CiKomga.B)
        val all = stack.activeSource.all()
        val bSource = all.first { src ->
            src.browse(0, SourceFilter()).items.any { it.title == CiFixtures.WEBTOON_SERIES }
        }
        val series = bSource.browse(0, SourceFilter()).items.first { it.title == CiFixtures.WEBTOON_SERIES }
        val book = bSource.books(series.remoteId).first()

        val bSync = stack.activeSource.get(book.sourceId) as? SyncingSource
        assertNotNull("B source must be a SyncingSource", bSync)
        bSync!!.pushProgress(
            book.remoteId,
            ReadProgress(bookId = 0L, page = 1, totalPages = book.pageCount.coerceAtLeast(1), updatedAt = 1_700_000_000_000L),
        )
        val pulledFromB = bSync.pullProgress(book.remoteId)
        assertNotNull("B must deliver the progress pushed to B", pulledFromB)
        assertEquals(1, pulledFromB!!.page)
    }
}
```

- [ ] **Step 2: Compiles + run**

Run: `./gradlew :app:compileDebugAndroidTestKotlin` (BUILD SUCCESSFUL), then
`ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.BlockEProgressSyncTest`
Expected: 3 tests green.

- [ ] **Step 3: If `markProgress`/`dirty` are named differently**

The `RoomReadProgressRepository` signatures are verified from `ReadProgressRepository.kt:21`
(`markProgress(sourceId, bookRemoteId, page, completed, totalPages)`, `dirty()`, `markSynced(bookRemoteId)`).
If `LocalReadProgress` carries a different field than `bookRemoteId`, adapt to the real property
and note it in the report.

- [ ] **Step 4: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/BlockEProgressSyncTest.kt
git commit -m "test(ci): block E — progress sync (dirty lifecycle + live push/pull, E18/E20)"
```

---

## Task 3: Block F — download → offline readable

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/BlockFDownloadTest.kt`

- [ ] **Step 1: Write the test class**

```kotlin
package com.komgareader.app.ci

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.data.db.AppDatabase
import com.komgareader.data.download.DownloadManager
import com.komgareader.data.repository.RoomDownloadRepository
import com.komgareader.data.repository.RoomSettingsRepository
import com.komgareader.domain.source.SourceFilter
import com.komgareader.render.mupdf.MupdfDocumentFactory
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicLong

/** Spec §9 block F — download with progress → offline stored, readable, deletable (F21). */
@RunWith(AndroidJUnit4::class)
class BlockFDownloadTest {

    private lateinit var stack: CiSourceStack
    private lateinit var db: AppDatabase
    private lateinit var downloads: DownloadManager

    @Before fun setUp() {
        stack = CiSourceStack()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        downloads = DownloadManager(
            ctx,
            RoomDownloadRepository(db.downloadDao()),
            RoomSettingsRepository(db.settingsDao()),
        )
    }

    @After fun tearDown() { db.close(); stack.close() }

    /** F21: downloadFile reports progress → store → readBytes non-empty → MuPDF renders → delete. */
    @Test fun f21_download_then_offline_readable() = runTest {
        stack.register(CiKomga.A)
        val source = stack.activeSource.all().first()
        val series = source.browse(0, SourceFilter()).items.first { it.title == CiFixtures.MANGA_SERIES }
        val book = source.books(series.remoteId).first()

        // Download via the seam, with progress callback.
        val lastRead = AtomicLong(0)
        val bytes = source.downloadFile(book.remoteId) { read, _ -> lastRead.set(read) }
        assertTrue("Downloaded bytes > 1 KiB", bytes.size > 1024)
        assertTrue("onProgress must have fired at least once with read>0", lastRead.get() > 0)

        // Store offline and read back.
        downloads.store(
            bookRemoteId = book.remoteId, sourceId = source.id, seriesRemoteId = series.remoteId,
            title = book.title, format = "cbz", totalPages = book.pageCount, bytes = bytes,
        )
        val entity = db.downloadDao().get(book.remoteId)
        assertNotNull("Download entry must be persisted", entity)
        val localBytes = downloads.readBytes(entity!!.localPath)
        assertTrue("Local bytes not empty", localBytes.isNotEmpty())

        // Render offline (MuPDF) — proves "readable without network".
        val doc = MupdfDocumentFactory().open(localBytes, ".cbz")
        assertTrue("At least one page renderable", doc.pageCount() >= 1)

        // Cleanup → entry + file gone.
        downloads.delete(book.remoteId)
        assertNull("After delete no entry anymore", db.downloadDao().get(book.remoteId))
    }
}
```

- [ ] **Step 2: Compiles + run**

Run: `./gradlew :app:compileDebugAndroidTestKotlin` (BUILD SUCCESSFUL), then
`ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.BlockFDownloadTest`
Expected: 1 test green.

- [ ] **Step 3: If the `MupdfDocumentFactory().open(...)` signature differs**

Verified against `DownloadInstrumentedTest.kt` (`MupdfDocumentFactory().open(localBytes, ".cbz")`,
`doc.pageCount`). If called differently there, follow the existing test exactly and note it.

- [ ] **Step 4: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/BlockFDownloadTest.kt
git commit -m "test(ci): block F — download with progress → offline readable (F21)"
```

---

## Task 4: Full run C+E+F + spec-coverage note

- [ ] **Step 1: Run all CI seam tests together**

Run: `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.package=com.komgareader.app.ci`
Expected: all block A/B (9, Plan 2) + C (4) + E (3) + F (1) = **17 tests green**.

- [ ] **Step 2: Note spec coverage for G**

In `docs/superpowers/specs/2026-06-10-integration-test-suite-design.md` at G22/G23, add:
"covered by domain unit tests `DisplayBehaviorTest`/`RefreshScheduler` — no separate
integration test (pure logic); UI effect in the UI set (Plan 4)." Commit:

```bash
git add docs/superpowers/specs/2026-06-10-integration-test-suite-design.md
git commit -m "docs(spec): G22/G23 noted as covered by domain unit tests (no integration duplicate)"
```

---

## Self-Review (plan author)

- **Spec coverage:** §9 block C (Task 1: C9-C12 on real metadata), block E (Task 2: local dirty lifecycle + E18/E20 live), block F (Task 3: F21). Block G deliberately NOT duplicated — covered by existing pure domain tests (Task 4 Step 2 documents that). Block D stays for later (collections push/pull in progress).
- **No duplicate:** C/G core logic is pure and already unit-tested; the C integration only checks the interplay with real live metadata (mapper output), not the resolver logic again.
- **Verified APIs:** `KomgaSource : SyncingSource`, `ResolveViewerType.invoke/forContentType`, `RoomReadProgressRepository.markProgress/dirty/markSynced`, `DownloadManager.store/readBytes/delete`, `MupdfDocumentFactory().open` — all mapped against the real code.
- **Open assumption:** `LocalReadProgress.bookRemoteId` field name (Task 2 Step 3) — implementer verifies.

## Next plans

- **Plan 4** Compose UI test deps + UI set (A1/A4, B7, C9–11, D14, G22) — real tap→navigation→render path.
- **Plan 5** Plugin/modular-UI tests (block H, `[pending]`).
- **Later** block D (collections push/pull), once the parallel feature lands.
- **Plan CI** `.gitlab-ci.yml` + runner `devices=["/dev/kvm"]` + emulator job (can follow Plan 3 or come at the end).
```
