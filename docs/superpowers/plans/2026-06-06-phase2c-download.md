# Phase 2c — Download / Offline

> REQUIRED SUB-SKILL: subagent-driven-development.

**Goal:** Download a book from Komga (whole file → local app storage), status badge REMOTE→DOWNLOADING→LOCAL, and read downloaded books **offline** — rendered via MuPDF (`:render-core`) directly from the local file (cbz/cbr/pdf/epub).

**Architecture:** `DownloadEntity` + `DownloadDao` in `:data` (Room) remember `bookRemoteId → local path + format + title`. A `DownloadManager` (in `:data`, Hilt) downloads via `KomgaSource.downloadFile` and writes to `context.filesDir/downloads/{bookId}.{ext}`. When opening, the reader checks: does a download exist → local file bytes → `MupdfDocumentFactory().open(bytes, ".ext")` (MuPDF renders all formats, no network needed); otherwise the existing streaming/EPUB path.

**Tech:** Room · Hilt · `:render-core` · `:source-komga` · Coroutines IO.

## Test Komga: Berserk vol01 (id `0QKVPRDV42BFA`, cbz, 4 pages) @ `http://10.0.2.2:25600/api/v1/`, key `<KOMGA_API_KEY>`.

---

### Task 0: DownloadEntity + DAO + DB migration

**Files:** `data/.../db/Entities.kt` (add DownloadEntity), new `DownloadDao.kt`, `AppDatabase.kt` (version 2 + dao).

- [ ] `DownloadEntity(@PrimaryKey bookRemoteId: String, sourceId: Long, seriesRemoteId: String, title: String, format: String, localPath: String, totalPages: Int)`.
- [ ] `DownloadDao`: `@Query("SELECT * FROM downloads") fun observeAll(): Flow<List<DownloadEntity>>`, `@Query("SELECT * FROM downloads WHERE bookRemoteId=:id") suspend fun get(id:String): DownloadEntity?`, `@Insert(onConflict=REPLACE) suspend fun put(e)`, `@Query("DELETE FROM downloads WHERE bookRemoteId=:id") suspend fun delete(id:String)`.
- [ ] `AppDatabase`: add `DownloadEntity` to `entities`, `version = 2`, `abstract fun downloadDao(): DownloadDao`. In the Hilt DB provider `Room.databaseBuilder(...).fallbackToDestructiveMigration().build()` (no released schema → destructive ok).
- [ ] `./gradlew :data:assembleDebug` → SUCCESSFUL. Commit: `feat(data): DownloadEntity + DAO (DB v2)`.

---

### Task 1: Domain — DownloadRepository

**Files:** `domain/.../repository/DownloadRepository.kt`; `data/.../repository/RoomDownloadRepository.kt`; `data/.../di/DataModule.kt` (provider).

- [ ] Domain:
```kotlin
package com.komgareader.domain.repository
import kotlinx.coroutines.flow.Flow

data class DownloadedBook(val bookRemoteId: String, val seriesRemoteId: String, val title: String,
    val format: String, val localPath: String, val totalPages: Int)

interface DownloadRepository {
    val downloads: Flow<List<DownloadedBook>>
    suspend fun get(bookRemoteId: String): DownloadedBook?
    suspend fun put(book: DownloadedBook)
    suspend fun remove(bookRemoteId: String)
}
```
- [ ] `RoomDownloadRepository(dao)` mapped entity↔DownloadedBook. Hilt provider in DataModule. `./gradlew :data:assembleDebug` → SUCCESSFUL. Commit: `feat(data): DownloadRepository (Room)`.

---

### Task 2: DownloadManager (downloads + stores file)

**Files:** `data/.../download/DownloadManager.kt`.

- [ ] ```kotlin
@Singleton class DownloadManager @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val downloads: DownloadRepository,
) {
    /** Downloads bytes (supplied by the caller, since KomgaSource is built in the :app layer) and stores them locally. */
    suspend fun store(bookRemoteId: String, seriesRemoteId: String, title: String,
                      format: String, totalPages: Int, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val dir = File(ctx.filesDir, "downloads").apply { mkdirs() }
        val ext = format.lowercase()
        val file = File(dir, "$bookRemoteId.$ext")
        file.writeBytes(bytes)
        downloads.put(DownloadedBook(bookRemoteId, seriesRemoteId, title, format, file.absolutePath, totalPages))
    }
    suspend fun delete(bookRemoteId: String) = withContext(Dispatchers.IO) {
        downloads.get(bookRemoteId)?.let { File(it.localPath).delete() }
        downloads.remove(bookRemoteId)
    }
    fun bytesOf(d: DownloadedBook): ByteArray = File(d.localPath).readBytes()
}
```
(Imports: `android.content.Context`, `dagger.hilt.android.qualifiers.ApplicationContext`, `java.io.File`, coroutines.) `./gradlew :data:assembleDebug` → SUCCESSFUL. Commit: `feat(data): DownloadManager (store/delete file)`.

---

### Task 3: SeriesDetail — download button + status; reader reads locally

**Files:** `app/.../ui/series/SeriesDetailViewModel.kt`/`Screen.kt`, `app/.../ui/reader/ReaderViewModel.kt`.

- [ ] **SeriesDetailViewModel:** inject `DownloadManager` + `DownloadRepository` + `KomgaSourceProvider` + `ServerRepository`. Expose the download status per book (`downloads` flow → set of bookRemoteIds). `fun download(book: Book)`: `viewModelScope.launch`: source = provider.from(config); `val bytes = source.downloadFile(book.remoteId)`; `manager.store(book.remoteId, seriesId, book.title, book.format.name, book.pageCount, bytes)`. `fun removeDownload(id)`.
- [ ] **SeriesDetailScreen:** per book row an icon: not downloaded → `Icons.Filled.CloudDownload` (tap = download), downloading → `CircularProgressIndicator`, local → `Icons.Filled.CheckCircle` (tap = delete). 
- [ ] **ReaderViewModel:** when loading, first check `downloadRepo.get(bookId)`. If present → `val bytes = downloadManager.bytesOf(it)`; `document = MupdfDocumentFactory().open(bytes, ".\${it.format.lowercase()}")`; `ReaderContent.Epub(...)`-like **local** render path (rename if needed `ReaderContent.Local` ⇒ identical to the Epub bitmap path, uses `renderEpubPage`/`renderLocalPage`). No network. Otherwise existing logic (EPUB download / streaming).
  - Refactor note: the MuPDF bitmap render path (from 2b) is reused here — generalize `ReaderContent.Epub` to "MuPDF-rendered from Document" (e.g. `ReaderContent.Rendered(pageCount, initialPage)`), used by EPUB streaming AND local download. `EpubReaderScreen` stays the renderer.
- [ ] `./gradlew :app:assembleDebug` → SUCCESSFUL + Smoke PASS. Commit: `feat(app): download button + offline reading via MuPDF`.

---

### Task 4: Instrumented E2E (download + offline render)

**Files:** `app/src/androidTest/.../DownloadInstrumentedTest.kt`.

- [ ] ```kotlin
@Test fun download_and_offline_render() = runTest {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val source = KomgaSourceProvider().from(ServerConfig("T","http://10.0.2.2:25600/api/v1/","<KOMGA_API_KEY>"))!!
    val bytes = source.downloadFile("0QKVPRDV42BFA")     // Berserk vol01 cbz
    val dir = File(ctx.filesDir, "downloads-test").apply { mkdirs() }
    val f = File(dir, "b.cbz"); f.writeBytes(bytes)
    // Offline reading from the local file (no network):
    val doc = MupdfDocumentFactory().open(f.readBytes(), ".cbz")
    assertTrue(doc.pageCount() >= 4)
    val page = doc.renderPage(0, 2f, 0)
    val dark = page.pixels.count { val r=(it shr 16)and 0xff; val g=(it shr 8)and 0xff; val b=it and 0xff; (r+g+b)/3<80 }
    assertTrue("not empty: $dark", dark > 100)
    doc.close(); f.delete()
}
```
- [ ] `docker start komga-test`; `./gradlew :app:connectedDebugAndroidTest` → all green. Commit: `test(app): Instrumented-E2E Download + Offline-MuPDF-Render`.

---

## Self-Review
- **Spec §7 Download/Offline:** store file locally + read offline via MuPDF → tasks 2,3,4; badge status → task 3.
- **Deferred:** background download queue/progress (for now a simple suspending download), partial download/streaming range, automatic library mirroring. Cbz offline renders via MuPDF (instead of extracted images) — uniform, sufficient.
- **Acceptance:** build green, smoke PASS, `connectedDebugAndroidTest` downloads a real file + renders offline via MuPDF.
