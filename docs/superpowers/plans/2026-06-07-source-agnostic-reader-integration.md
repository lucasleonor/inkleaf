# Source-Agnostic Reader Integration + OPDS-Canary — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Decouple the app from Komga hard-wiring — ViewModels and image/byte loading go via `SourceManager` + the `MediaSource` seam instead of `KomgaSourceProvider`/`AuthHeaders`/Komga URLs — and prove the seam holds with OPDS as an end-to-end readable source.

**Architecture:** An agnostic source boundary (`SourceManager` + `ActiveSource` resolver in `app/data`) replaces `KomgaSourceProvider` injection in all ViewModels. Byte/page access flows through `BrowsableSource` (new seam methods `downloadFile`, `seriesIdOf`; existing `openPage`), images via a Coil `Fetcher` that calls `openPage` — no source-specific URLs/auth in the UI anymore. The concrete source type lives in only *one* wiring class. OPDS is registered and read through as a canary.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, Coil 3 (custom `Fetcher`), Retrofit/OkHttp, Room, JUnit + MockWebServer.

**Binding rules/skills:** `source-agnostic-integration` (this work implements it), `big-picture-and-goals`, `architecture-seams` (target vs. actual), `source-extensibility` (recipe A/B), `docs-match-code`, `tdd`, `roadmap-and-invariants` (E2E per feature), `concurrent-worktree-sessions` (Novel branch is a parallel session).

---

## Preliminary — state & coordination (read)

The novel reader (`feat/novel-reflow-reader`) is far along: `ReaderChromeState` + `ReaderScaffold`
(shared reader base), `NovelReaderViewModel` + `NovelReaderScreen`, `EpubBytesLoader`
(centralized byte fetching for paged EPUB **and** Novel), crengine engine, EPUB→NOVEL. This
refactor **builds on this state** — not on the old `master`.

**Two seam points the Novel work already created and this plan makes agnostic:**
1. `EpubBytesLoader` (`app/ui/reader/EpubBytesLoader.kt`) — centralizes "give me the bytes of a
   book", but still injects `KomgaSourceProvider` + calls `source.downloadFile()`.
2. `ReaderScaffold`/`ReaderChromeState` — the shared reader base (chrome/tap/HW), already agnostic.

**Coordination strategy (confirmed by the coordinator):** Novel first. Phase 0 merges the current
Novel commits into the refactor branch; work happens on top of that. The Novel agent keeps running in parallel;
the final merge is done by the coordinator (human) when both are done.

**Actual coupling this plan removes (verified in code):**
- 6 ViewModels inject `KomgaSourceProvider` (Library, Groups, GroupBrowse, SeriesDetail, ColorFilter, Reader).
- `EpubBytesLoader` injected `KomgaSourceProvider`.
- Concrete KomgaSource methods in the app path: `downloadFile`, `seriesIdOf`, `pageRefsFromCount` (all **not** on `BrowsableSource`).
- `AuthHeaders.forCovers(config)` + Komga URLs in 7 UI files → Coil loads directly with Komga auth.
- `SourceManager` (domain) + `OpdsSource` (module) exist but are **not wired** in `app`.

---

## File structure (what is created/changed)

**New:**
- `app/src/main/kotlin/com/komgareader/app/data/ActiveSource.kt` — agnostic source boundary (encapsulates the concrete type).
- `app/src/main/kotlin/com/komgareader/app/data/SourceRegistration.kt` — registers sources from `ServerConfig` in `SourceManager`.
- `app/src/main/kotlin/com/komgareader/app/data/coil/SourcePageFetcher.kt` + `SourcePageKeyer.kt` — Coil `Fetcher` loading pages/covers via `openPage`.
- `app/src/main/kotlin/com/komgareader/app/data/coil/SourceImage.kt` — Coil model `data class SourceImage(sourceId, bookRemoteId, pageNumber)`.
- `domain/src/main/kotlin/com/komgareader/domain/source/PageRefs.kt` — pure Helper `buildPageRefs(bookRemoteId, pageCount)`.

**Changed (domain — extend the seam, recipe A):**
- `domain/source/MediaSource.kt` — `BrowsableSource` gets `downloadFile(bookRemoteId): ByteArray` and `seriesIdOf(bookRemoteId): String`.

**Changed (source modules — each implements the new methods):**
- `source-komga/.../KomgaSource.kt` — `downloadFile`/`seriesIdOf` become `override` (the logic already exists concretely); `pageRefsFromCount` is dropped in favor of the domain helper.
- `source-opds/.../OpdsSource.kt` — `downloadFile` (acquisition link), `seriesIdOf` (feed hierarchy or empty).

**Changed (app — decoupling):**
- `EpubBytesLoader.kt`, `ReaderViewModel.kt`, all 6 ViewModels mentioned above, the cover-loading screens, `MainActivity` (registration), DI modules.

**Removed at the end:**
- `KomgaSourceProvider` as a VM dependency (only used by `ActiveSource`/`SourceRegistration`), `AuthHeaders` (replaced by the fetcher).

---

## Phase 0 — refactor branch + novel base hereinmergen

### Task 0: Create branch, merge Novel commits, verify green

**Files:** none (git + build).

- [ ] **Step 1: Commit rule changes** (they are uncommitted on `master`)

```bash
git add .claude/rules CLAUDE.md && git commit -m "docs(rules): source-agnostic-integration + big-picture-and-goals + seams target/actual"
```

- [ ] **Step 2: Refactor branch from master**

```bash
git switch -c feat/source-agnostic-integration
```

- [ ] **Step 3: Aktuellen Novel-Stand hereinmergen**

```bash
git merge --no-ff feat/novel-reflow-reader -m "merge: novel-reflow-reader base (ReaderScaffold + EpubBytesLoader) for the agnostic refactor"
```
Expectation: merge without conflicts (Novel branched from master, master has only doc changes since). On conflict only in `.claude/`/docs: resolve in favor of both.

- [ ] **Step 4: Build green**

Run: `./gradlew :domain:test :data:test :source-komga:test :source-opds:test`
Expectation: BUILD SUCCESSFUL (Novel base + existing tests green).

- [ ] **Step 5: Document the starting coupling (proof baseline)**

Run: `grep -rln 'KomgaSourceProvider\|AuthHeaders' app/src/main/kotlin | sort`
Expectation: the known list (6 VMs + EpubBytesLoader + cover screens). Record it — at the end of the plan it must be empty/reduced to `ActiveSource`+`SourceRegistration`.

---

## Phase 1 — Domain: seam extend (test-driven, pure)

### Task 1: `buildPageRefs` — source-neutral page-ref builder

Replaces the Komga-specific `pageRefsFromCount`. `PageRef.url` is left empty — images are in future loaded by the Coil `Fetcher` via `openPage`, not via the URL.

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/source/PageRefs.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/source/PageRefsTest.kt`

- [ ] **Step 1: Failing test**

```kotlin
package com.komgareader.domain.source
import kotlin.test.Test
import kotlin.test.assertEquals

class PageRefsTest {
    @Test fun `buildPageRefs creates 1-based pageNumbers and 0-based indices`() {
        val refs = buildPageRefs(bookRemoteId = "b1", pageCount = 3)
        assertEquals(3, refs.size)
        assertEquals(PageRef(index = 0, bookRemoteId = "b1", pageNumber = 1, url = ""), refs[0])
        assertEquals(PageRef(index = 2, bookRemoteId = "b1", pageNumber = 3, url = ""), refs[2])
    }
    @Test fun `buildPageRefs with 0 pages is empty`() {
        assertEquals(emptyList(), buildPageRefs("b1", 0))
    }
}
```

- [ ] **Step 2: Run, verify fail** — `./gradlew :domain:test --tests '*PageRefsTest*'` → FAIL (unresolved `buildPageRefs`).

- [ ] **Step 3: implement**

```kotlin
package com.komgareader.domain.source

/** Deterministically builds [PageRef]s from a page count — without network fetch, source-neutral.
 * `url` stays empty; bytes are supplied by the source via [BrowsableSource.openPage]. */
fun buildPageRefs(bookRemoteId: String, pageCount: Int): List<PageRef> =
    (1..pageCount).map { n -> PageRef(index = n - 1, bookRemoteId = bookRemoteId, pageNumber = n, url = "") }
```

- [ ] **Step 4: Run, verify pass** → PASS.

- [ ] **Step 5: Commit** — `git commit -at the "feat(domain): buildPageRefs (source-neutral, replaces pageRefsFromCount)"`

### Task 2: Extend `BrowsableSource` with `downloadFile` + `seriesIdOf`

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/source/MediaSource.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/source/BrowsableSourceContractTest.kt`

- [ ] **Step 1: Failing test** (a fake fulfills the extended contract)

```kotlin
package com.komgareader.domain.source
import com.komgareader.domain.model.*
import kotlin.test.Test
import kotlin.test.assertEquals

private class FakeBrowsable : BrowsableSource {
    override val id = 1L; override val name = "f"; override val kind = SourceKind.PLUGIN
    override suspend fun browse(page: Int, filter: SourceFilter) = PagedResult<Series>(emptyList(), false)
    override suspend fun search(query: String, page: Int) = PagedResult<Series>(emptyList(), false)
    override suspend fun books(seriesRemoteId: String) = emptyList<Book>()
    override suspend fun seriesDetail(seriesRemoteId: String): Series? = null
    override suspend fun pages(bookRemoteId: String) = buildPageRefs(bookRemoteId, 2)
    override suspend fun openPage(ref: PageRef) = byteArrayOf(ref.pageNumber.toByte())
    override suspend fun downloadFile(bookRemoteId: String) = "epub:$bookRemoteId".toByteArray()
    override suspend fun seriesIdOf(bookRemoteId: String) = "s-$bookRemoteId"
}

class BrowsableSourceContractTest {
    @Test fun `downloadFile and seriesIdOf satisfiable via the interface`() = kotlinx.coroutines.test.runTest {
        val s: BrowsableSource = FakeBrowsable()
        assertEquals("epub:b1", String(s.downloadFile("b1")))
        assertEquals("s-b1", s.seriesIdOf("b1"))
    }
}
```

- [ ] **Step 2: Run, verify fail** → FAIL (the interface does not know the methods).

- [ ] **Step 3: Interface extend** (in `MediaSource.kt`, in `interface BrowsableSource`)

```kotlin
    /** Raw bytes of the whole book (e.g. EPUB download / reflow source). */
    suspend fun downloadFile(bookRemoteId: String): ByteArray

    /** The series remote-ID a book belongs to (for cross-chapter views). */
    suspend fun seriesIdOf(bookRemoteId: String): String
```

- [ ] **Step 4: Run, verify pass** → PASS.

- [ ] **Step 5: Commit** — `git commit -at the "feat(domain): BrowsableSource.downloadFile + seriesIdOf (seam A extended)"`

---

## Phase 2 — Sources implement the new seam (test-driven per source)

### Task 3: KomgaSource — `downloadFile`/`seriesIdOf` become `override`, `pageRefsFromCount` out

**Files:**
- Modify: `source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaSource.kt`
- Modify: callers of `pageRefsFromCount` (see Phase 3).
- Test: `source-komga/src/test/kotlin/com/komgareader/source/komga/KomgaSourceContractTest.kt` (MockWebServer pattern like existing Komga tests)

- [ ] **Step 1: Failing test** — `downloadFile`/`seriesIdOf` via the interface handle

```kotlin
// Arrange: MockWebServer serves book bytes + series mapping (take the pattern from existing KomgaSource tests)
@Test fun `downloadFile loads book bytes via the interface handle`() = runTest {
    val source: BrowsableSource = komgaSourcePointingAt(server)   // Helper wie in existing Tests
    server.enqueue(MockResponse().setBody(Buffer().write("EPUBBYTES".toByteArray())))
    assertEquals("EPUBBYTES", String(source.downloadFile("book-1")))
}
```

- [ ] **Step 2: Run, verify fail** → FAIL (no `override`, type `BrowsableSource` does not know it via KomgaSource until override is set — resp. signature mismatch).

- [ ] **Step 3: Implement** — mark existing methods as `override`

In `KomgaSource.kt`: `suspend fun downloadFile(...)` → `override suspend fun downloadFile(bookRemoteId: String): ByteArray` (align the signature with the interface — keep the existing multi-parameter variant as a private detail if needed). `suspend fun seriesIdOf(...)` → `override`. **Delete** `fun pageRefsFromCount(...)` (callers use `buildPageRefs` from Phase 3).

- [ ] **Step 4: Run, verify pass** → `./gradlew :source-komga:test` PASS.

- [ ] **Step 5: Commit** — `git commit -at the "feat(source-komga): downloadFile/seriesIdOf override, pageRefsFromCount removed"`

### Task 4: OpdsSource — `downloadFile`/`seriesIdOf` implement

**Files:**
- Modify: `source-opds/src/main/kotlin/com/komgareader/source/opds/OpdsSource.kt`
- Test: `source-opds/src/test/kotlin/com/komgareader/source/opds/OpdsSourceContractTest.kt`

- [ ] **Step 1: Failing test** — `downloadFile` via the OPDS acquisition link

```kotlin
@Test fun `downloadFile follows the acquisition link of the entry`() = runTest {
    val source: BrowsableSource = opdsSourcePointingAt(server)
    // feed entry with <link rel="http://opds-spec.org/acquisition" href="/dl/book-1.epub"/>
    server.enqueue(MockResponse().setBody(opdsEntryFeed))      // resolve entry/link first ...
    server.enqueue(MockResponse().setBody(Buffer().write("OPDSBYTES".toByteArray())))  // ... then bytes
    assertEquals("OPDSBYTES", String(source.downloadFile("book-1")))
}
@Test fun `seriesIdOf falls back to bookId when the feed does not know a series`() = runTest {
    val source: BrowsableSource = opdsSourcePointingAt(server)
    assertEquals("book-1", source.seriesIdOf("book-1"))
}
```

- [ ] **Step 2: Run, verify fail** → FAIL.

- [ ] **Step 3: Implement** — `downloadFile` loads via the entry's acquisition link (the existing OPDS parser provides links); `seriesIdOf` uses the feed hierarchy, otherwise `bookRemoteId` as fallback (empty/flat feed). `openPage` for OPDS: if the feed provides no individual pages, go via the downloaded container — or document as unsupported (then OPDS is reflow-/download-only; readable in the canary via the NOVEL/download path).

- [ ] **Step 4: Run, verify pass** → `./gradlew :source-opds:test` PASS.

- [ ] **Step 5: Commit** — `git commit -at the "feat(source-opds): downloadFile (Acquisition) + seriesIdOf"`

---

## Phase 3 — agnostic agnostic source boundary in `app` (registration + resolver)

### Task 5: `SourceRegistration` — register sources from `ServerConfig` in `SourceManager`

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/data/SourceRegistration.kt`
- Modify: `domain/source/SourceManager.kt` (nothing — the API suffices: `register`/`unregister`/`get`)
- Test: `app/src/test/kotlin/com/komgareader/app/data/SourceRegistrationTest.kt`

- [ ] **Step 1: Failing test** — on config change exactly one source is registered

```kotlin
@Test fun `config registers komga source with deterministic id`() = runTest {
    val sm = SourceManager()
    val reg = SourceRegistration(sm, KomgaSourceProvider())
    val cfg = ServerConfig(name = "Home", baseUrl = "http://h", apiKey = "k")
    val id = reg.activate(cfg)                        // registers + returns sourceId
    assertEquals(SourceId.of("Home", SourceKind.KOMGA, "http://h"), id)
    assertTrue(sm.get(id) is BrowsableSource)
}
@Test fun `null config deactivates the previously active source`() = runTest {
    val sm = SourceManager(); val reg = SourceRegistration(sm, KomgaSourceProvider())
    val id = reg.activate(ServerConfig("Home", "http://h", apiKey = "k"))
    reg.activate(null)
    assertNull(sm.get(id))
}
```

- [ ] **Step 2: Run, verify fail** → FAIL.

- [ ] **Step 3: implement**

```kotlin
package com.komgareader.app.data

import com.komgareader.domain.model.SourceKind
import com.komgareader.domain.repository.ServerConfig
import com.komgareader.domain.source.SourceId
import com.komgareader.domain.source.SourceManager
import javax.inject.Inject
import javax.inject.Singleton

/** Registers the active source (today: one Komga connection) in the [SourceManager].
 *  The concrete source type (KomgaSourceProvider) lives ONLY here in the wiring layer. */
@Singleton
class SourceRegistration @Inject constructor(
    private val sources: SourceManager,
    private val komgaProvider: KomgaSourceProvider,
) {
    private var activeId: Long? = null

    /** Activates the source from [config] (registers it); null deactivates the previous one. Returns the active sourceId (null if none). */
    fun activate(config: ServerConfig?): Long? {
        activeId?.let { sources.unregister(it) }
        if (config == null) { activeId = null; return null }
        val id = SourceId.of(config.name, SourceKind.KOMGA, config.baseUrl)
        val source = komgaProvider.from(config) ?: run { activeId = null; return null }
        sources.register(SourceHandle(id, source))   // SourceHandle: thin wrapper enforcing MediaSource.id = id
        activeId = id
        return id
    }

    fun activeSourceId(): Long? = activeId
}
```
Note: if `KomgaSource.id` does not already return `SourceId.of(...)`, instead of `SourceHandle` pass the `id` directly into `KomgaSourceFactory.create(...)` (cleaner). Choose the path that works without a wrapper — wrapper only if `id` cannot be set otherwise.

- [ ] **Step 4: Run, verify pass** → PASS.

- [ ] **Step 5: Commit** — `git commit -at the "feat(app): SourceRegistration wires SourceManager (concrete type only here)"`

### Task 6: `ActiveSource` — agnostic resolver for ViewModels

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/data/ActiveSource.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/data/ActiveSourceTest.kt`

- [ ] **Step 1: Failing test**

```kotlin
@Test fun `current delivers the active source as BrowsableSource`() = runTest {
    val sm = SourceManager()
    val servers = FakeServerRepository(ServerConfig("Home", "http://h", apiKey = "k"))
    val reg = SourceRegistration(sm, KomgaSourceProvider())
    val active = ActiveSource(sm, servers, reg)
    val s = active.current()
    assertTrue(s is BrowsableSource)
}
@Test fun `current is null without a server`() = runTest {
    val active = ActiveSource(SourceManager(), FakeServerRepository(null), reg)
    assertNull(active.current())
}
```

- [ ] **Step 2: Run, verify fail** → FAIL.

- [ ] **Step 3: implement**

```kotlin
package com.komgareader.app.data

import com.komgareader.domain.repository.ServerRepository
import com.komgareader.domain.source.BrowsableSource
import com.komgareader.domain.source.SourceManager
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** The only way a ViewModel gets a source: agnostic, as a [BrowsableSource].
 *  No ViewModel knows KomgaSourceProvider — see rule source-agnostic-integration. */
@Singleton
class ActiveSource @Inject constructor(
    private val sources: SourceManager,
    private val servers: ServerRepository,
    private val registration: SourceRegistration,
) {
    /** Ensures the current config is registered and returns the active source (or null). */
    suspend fun current(): BrowsableSource? {
        val config = servers.config.first()
        val id = registration.activate(config) ?: return null
        return sources.get(id) as? BrowsableSource
    }
}
```

- [ ] **Step 4: Run, verify pass** → PASS.

- [ ] **Step 5: Commit** — `git commit -at the "feat(app): ActiveSource — agnostic source boundary for ViewModels"`

---

## Phase 4 — Image loading via the seam (Coil fetcher instead of URL+auth)

### Task 7: Coil `SourceImage` model + `Fetcher` via `openPage`

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/data/coil/SourceImage.kt`
- Create: `app/src/main/kotlin/com/komgareader/app/data/coil/SourcePageFetcher.kt`
- Modify: Coil-`ImageLoader`-Setup (DI/`MainActivity`) — register `Fetcher.Factory`.
- Test: `app/src/test/kotlin/com/komgareader/app/data/coil/SourcePageFetcherTest.kt`

- [ ] **Step 1: Failing test** — Fetcher delivers the bytes from `openPage`

```kotlin
@Test fun `loadPageBytes resolves bytes via openPage of the registered source`() = runTest {
    val sm = SourceManager()
    sm.register(fakeSourceReturning(pageBytes = "PAGE7".toByteArray(), forPage = 7, id = 42L))
    val fetcher = SourcePageFetcher(SourceImage(sourceId = 42L, bookRemoteId = "b1", pageNumber = 7), sm)
    val result = fetcher.fetch()
    assertEquals("PAGE7", result.readBytesAsString())   // check SourceResult → Buffer
}
```

- [ ] **Step 2: Run, verify fail** → FAIL.

- [ ] **Step 3: implement**

```kotlin
// SourceImage.kt
package com.komgareader.app.data.coil
/** Coil model for a source-loaded image (page/cover). The keyer turns it into the cache key. */
data class SourceImage(val sourceId: Long, val bookRemoteId: String, val pageNumber: Int)
```
```kotlin
// SourcePageFetcher.kt — Coil 3 Fetcher
package com.komgareader.app.data.coil

import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import com.komgareader.domain.source.BrowsableSource
import com.komgareader.domain.source.PageRef
import com.komgareader.domain.source.SourceManager
import okio.Buffer

class SourcePageFetcher(
    private val model: SourceImage,
    private val sources: SourceManager,
) : Fetcher {
    override suspend fun fetch(): coil3.fetch.FetchResult {
        val source = sources.get(model.sourceId) as? BrowsableSource
            ?: error("Source ${model.sourceId} not registered")
        val bytes = source.openPage(PageRef(model.pageNumber - 1, model.bookRemoteId, model.pageNumber, url = ""))
        return SourceFetchResult(
            source = coil3.decode.ImageSource(Buffer().apply { write(bytes) }, fileSystem = okio.FileSystem.SYSTEM),
            mimeType = null,
            dataSource = coil3.decode.DataSource.NETWORK,
        )
    }
    class Factory(private val sources: SourceManager) : Fetcher.Factory<SourceImage> {
        override fun create(data: SourceImage, options: coil3.request.Options, imageLoader: coil3.ImageLoader) =
            SourcePageFetcher(data, sources)
    }
}
```
(Verify Coil 3 API details via Context7 — `Fetcher`/`SourceFetchResult`/`ImageSource` signatures.)

- [ ] **Step 4: Run, verify pass** → PASS.

- [ ] **Step 5: Register `Fetcher.Factory` in the ImageLoader** (DI/`MainActivity`): `add(SourcePageFetcher.Factory(sourceManager))` to `ImageLoader.Builder().components { … }`. Build green.

- [ ] **Step 6: Commit** — `git commit -at the "feat(app): Coil SourcePageFetcher loads images via openPage (seam)"`

---

## Phase 5 — Decouple the reader (on the Novel base)

### Task 8: `EpubBytesLoader` → `SourceContentLoader` (agnostic)

Generalizes the loader created by the Novel work: `KomgaSourceProvider` → `ActiveSource`, `source.downloadFile`/`pullProgress` via the interface. **NovelReaderViewModel benefits without its own change** (it only injects the loader).

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/EpubBytesLoader.kt` (Rename optional → `SourceContentLoader`)
- Test: `app/src/test/kotlin/com/komgareader/app/ui/reader/SourceContentLoaderTest.kt`

- [ ] **Step 1: Failing test** — Loader uses `ActiveSource`, no KomgaSourceProvider

```kotlin
@Test fun `load fetches bytes via the active source when there is no download`() = runTest {
    val active = FakeActiveSource(sourceReturningDownload("EPUB!".toByteArray()))
    val loader = SourceContentLoader(active, FakeDownloadRepository(empty = true), downloadManager)
    assertEquals("EPUB!", String(loader.load("b1", forceStream = true)))
}
```

- [ ] **Step 2: Run, verify fail** → FAIL.

- [ ] **Step 3: Implement** — constructor: `(active: ActiveSource, downloadRepository, downloadManager)`. `load`: local download preferred; else `active.current()?.downloadFile(bookId) ?: error(...)`. `startProgressFraction`: `active.current()?.pullProgress(bookId)`. **No** `servers`/`sourceProvider` anymore.

- [ ] **Step 4: Run, verify pass** → PASS.

- [ ] **Step 5: Commit** — `git commit -at the "refactor(reader): EpubBytesLoader -> agnostic SourceContentLoader (ActiveSource)"`

### Task 9: `ReaderViewModel` decouple (paged + webtoon + epub)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ReaderViewModel.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ReaderContent.kt` (Streamed/Webtoon: remove `authHeaders`/`url` → `SourceImage` models)
- Modify: affected screens (`PagedReaderScreen`, `WebtoonReaderScreen`) — Coil loads `SourceImage` instead of URL.
- Test: `app/src/test/kotlin/com/komgareader/app/ui/reader/ReaderViewModelTest.kt` (Fake `ActiveSource`)

- [ ] **Step 1: Failing test** — VM without `KomgaSourceProvider`/`KomgaSource`

```kotlin
@Test fun `paged loading uses active source and delivers SourceImage pages`() = runTest {
    val vm = readerVmWith(active = FakeActiveSource(sourceWithPages("b1", count = 5)), bookId = "b1", mode = PAGED)
    val content = vm.content.value as ReaderContent.Streamed
    assertEquals(5, content.pages.size)
    assertEquals(SourceImage(sourceId = anyId, "b1", 1), content.pages.first())   // no more url/authHeaders
}
@Test fun `webtoon strip builds refs via seriesIdOf + books + buildPageRefs`() = runTest { /* … */ }
```

- [ ] **Step 2: Run, verify fail** → FAIL.

- [ ] **Step 3: implement**
  - constructor: `sourceProvider: KomgaSourceProvider` → `active: ActiveSource`; `servers`/`AuthHeaders` removed.
  - `loadBook`: `val source = active.current() ?: error("No server")`; the EPUB path uses `SourceContentLoader`; paged: `source.pages(bookId)` → `ReaderContent.Streamed(pages = refs.map { SourceImage(source.id, bookId, it.pageNumber) }, initialPage)`.
  - `loadWebtoonStrip(source: BrowsableSource, …)`: `source.seriesIdOf(bookId)`, `source.books(seriesId)`, per chapter `buildPageRefs(remoteId, pageCount)` → `SourceImage`s. (`pageRefsFromCount` is gone.)
  - Take `MupdfDocumentFactory()` as an injected `DocumentFactory` (DIP; see Task 10) — at least no longer needed directly for the stream path here.
  - `ReaderContent.Streamed`/`Webtoon`: `pages: List<SourceImage>`, remove the `authHeaders` field.

- [ ] **Step 4: Run, verify pass** → `./gradlew :app:testDebugUnitTest --tests '*ReaderViewModelTest*'` PASS.

- [ ] **Step 5: Adapt screens** — `AsyncImage(model = sourceImage)` instead of `model = url + headers`. Build green, instrumented smoke (open paged + webtoon, pages appear).

- [ ] **Step 6: Commit** — `git commit -at the "refactor(reader): ReaderViewModel via ActiveSource + SourceImage, AuthHeaders removed"`

### Task 10: `DocumentFactory` inject (DIP, Engine-choice)

**Files:**
- Modify: DI module (`app/.../di/…`) — `@Provides DocumentFactory = MupdfDocumentFactory()`.
- Modify: `ReaderViewModel` (and possibly `SourceContentLoader` consumers) — `MupdfDocumentFactory()` → injected `DocumentFactory`.
- Test: existing reader tests stay green (fake `DocumentFactory` possible).

- [ ] **Step 1: Failing test** — VM uses injected factory (fake delivers fake document)
- [ ] **Step 2: Run, verify fail** → FAIL.
- [ ] **Step 3: Implement** — `@Provides fun documentFactory(): DocumentFactory = MupdfDocumentFactory()`; add the constructor param, replace direct `MupdfDocumentFactory()` calls.
- [ ] **Step 4: Run, verify pass** → PASS.
- [ ] **Step 5: Commit** — `git commit -at the "refactor(render): DocumentFactory injected (DIP, engine choice prepared)"`

---

## Phase 6 — Remaining ViewModels + cover loading decoupled

### Task 11: Switch 5 browse/detail ViewModels to `ActiveSource`

affects: `LibraryViewModel`, `GroupsViewModel`, `GroupBrowseViewModel`, `SeriesDetailViewModel`, `ColorFilterViewModel`.

**Files (per VM):** modify VM + associated test.

- [ ] **Step 1: Failing test (per VM, same form)** — VM constructor takes `ActiveSource`, loads via the interface; a fake with an OPDS-like source delivers the same results.

```kotlin
@Test fun `state loads series via active source (source-agnostic)`() = runTest {
    val vm = LibraryViewModel(active = FakeActiveSource(sourceWithSeries(3)), shelfRepository, …)
    assertEquals(3, (vm.state.value as Content).series.size)
}
```

- [ ] **Step 2: Run, verify fail** → FAIL.
- [ ] **Step 3: implement (ever VM)** — `KomgaSourceProvider`/`servers.config→from(config)` → `active.current()` (typisiert `BrowsableSource`). `runCatching { … }.getOrNull()`-Fallbacks retained.
- [ ] **Step 4: Run, verify pass** → `./gradlew :app:testDebugUnitTest` PASS.
- [ ] **Step 5: Commit (one per VM)** — `git commit -at the "refactor(<feature>): ViewModel via ActiveSource instead of KomgaSourceProvider"`

> These 5 are the same mechanical change; one test + commit per VM (confidence + reviewable).

### Task 12: Cover loading via the `SourceImage` fetcher (browse screens)

affects the cover-loading screens: `LibraryScreen`, `GroupsScreen`, `GroupBrowseRoute/Screen`, `SeriesDetailScreen`, `ColorFilterViewModel`-preview.

**Files (ever Screen):** Modify Screen.

- [ ] **Step 1: Add the cover fetcher path** — covers may need their own capability. Pragmatic: `SourceImage` with `pageNumber = 0` = "cover"; `SourcePageFetcher` then calls `source.seriesCover(bookRemoteId)`/`bookCover(...)`. If not yet on the seam: **Task 12a** first — `BrowsableSource.coverBytes(remoteId, isSeriesCover): ByteArray` (recipe A; KomgaSource: existing thumbnail URL; OPDS: thumbnail link). test-driven like Task 2/3/4.
- [ ] **Step 2: migrate the screens** — `AsyncImage(model = SourceImage(activeSourceId, remoteId, 0))` instead of `"${baseUrl}…/thumbnail"` + `AuthHeaders`. Per screen: build + screenshot smoke test.
- [ ] **Step 3: Commit (one per screen)** — `git commit -at the "refactor(<screen>): cover via SourceImage fetcher instead of URL+AuthHeaders"`

### Task 13: Remove `AuthHeaders`, coupling proof

**Files:** delete `app/.../data/AuthHeaders.kt`; remove the last callers.

- [ ] **Step 1: Delete file + remains.** Run: `grep -rln 'AuthHeaders' app/src/main` → expected **empty**.
- [ ] **Step 2: VM coupling proof.** Run: `grep -rln 'KomgaSourceProvider' app/src/main/kotlin` → expected **only** `ActiveSource.kt`/`SourceRegistration.kt` (wiring), **no** ViewModel, **no** `EpubBytesLoader`/`SourceContentLoader`.
- [ ] **Step 3: Build + all unit tests green.** Run: `./gradlew testDebugUnitTest`.
- [ ] **Step 4: Commit** — `git commit -at the "refactor(app): AuthHeaders removed — image loading fully via the seam"`

---

## Phase 7 — OPDS canary (the proof that the seam holds)

### Task 14: OPDS as a second registrable source + selection

**Files:**
- Modify: `SourceRegistration` — derive source type from config (Komga vs OPDS); `OpdsSourceFactory` inject.
- Modify: `ServerConfig` — add `kind: SourceKind` (default KOMGA, migration-free as a string setting; extend the server-creation UI with a type picker).
- Test: `SourceRegistrationTest` — OPDS config registers an `OpdsSource`.

- [ ] **Step 1: Failing test**

```kotlin
@Test fun `opds config registers an opds source with deterministic id`() = runTest {
    val sm = SourceManager()
    val reg = SourceRegistration(sm, KomgaSourceProvider(), OpdsSourceFactory)
    val id = reg.activate(ServerConfig("Feed", "http://o/opds", kind = SourceKind.OPDS))
    assertEquals(SourceId.of("Feed", SourceKind.OPDS, "http://o/opds"), id)
    assertTrue(sm.get(id) is BrowsableSource)
}
```

- [ ] **Step 2: Run, verify fail** → FAIL.
- [ ] **Step 3: Implement** — `SourceRegistration.activate`: `when (config.kind) { KOMGA -> komgaProvider.from(...); OPDS -> opdsFactory.create(...) }`. `ServerConfig.kind` + UI type picker on server creation.
- [ ] **Step 4: Run, verify pass** → PASS.
- [ ] **Step 5: Commit** — `git commit -at the "feat(app): OPDS as registrable source (SourceRegistration by kind)"`

### Task 15: E2E — browse OPDS + read a book

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/OpdsCanaryInstrumentedTest.kt`
- Tooling: local OPDS feed (Komga itself serves `/opds/v2` — against the local test Komga, [[local-test-komga]]) or a mocked feed server.

- [ ] **Step 1: Test** — configure the OPDS server → library shows series → open a book → reader renders page 1 (download/NOVEL path). No Komga-specific code in the path.

```kotlin
@Test fun opds_browse_and_read_works_without_komga() { /* compose-rule: connect OPDS, open series, open book, assert page rendered */ }
```

- [ ] **Step 2: Run** — `./gradlew :app:connectedDebugAndroidTest --tests '*OpdsCanary*'` → PASS on `eink_test`.
- [ ] **Step 3: Record the proof** — screenshot/log: OPDS series read. **This is the acid test from `source-agnostic-integration.md`.**
- [ ] **Step 4: Commit** — `git commit -at the "test(e2e): OPDS canary — browse + read without Komga path"`

---

## Phase 8 — update docs + wrap-up

### Task 16: Update rules/docs to the new actual state (docs-match-code)

**Files:** `.claude/rules/source-agnostic-integration.md`, `architecture-seams.md`, `big-picture-and-goals.md`.

- [ ] **Step 1:** In `source-agnostic-integration.md` remove the "SourceManager not wired yet" caveat (now wired), register `ActiveSource`/`SourceRegistration`/`SourcePageFetcher` as actual patterns.
- [ ] **Step 2:** In `architecture-seams.md` update the actual state: the app now goes via `SourceManager`; image loading via `SourcePageFetcher`; OPDS readable end-to-end (seam proof).
- [ ] **Step 3:** `big-picture-and-goals.md`: mark the multi-server goal as "seam proven (OPDS)".
- [ ] **Step 4: Commit** — `git commit -at the "docs: seam actual state after agnosticism refactor (docs-match-code)"`

### final checks

- [ ] `./gradlew testDebugUnitTest` (all modules) green.
- [ ] `grep -rln 'KomgaSourceProvider' app/src/main/kotlin` → only `ActiveSource`/`SourceRegistration`.
- [ ] `grep -rln 'AuthHeaders' app/src/main` → empty.
- [ ] No ViewModel constructor references `KomgaSource`/`*SourceProvider` (red-flag scan from `source-agnostic-integration.md`).
- [ ] Acid test green: OPDS canary E2E (browse + read) **and** Komga still functional (regression test).
- [ ] Novel reader works unchanged (NovelReaderViewModel via the now-agnostic `SourceContentLoader`).
- [ ] Coordination note to the human: ready for the final merge with `feat/novel-reflow-reader`.

---

## Self-review note

- **Webtoon multi-chapter:** hung on Komga's `pageRefsFromCount`; replaced by `seriesIdOf`+`books`+`buildPageRefs` (all seam/domain). Verify no N-request storm arises (refs from pageCount, images lazy via fetcher).
- **OPDS page model:** if an OPDS feed provides no individual pages, OPDS is download-/reflow-only — the canary is then read via the NOVEL/download path (not paged-streamed). That is acceptable and still proves the seam.
- **Coil 3 API:** check `Fetcher`/`SourceFetchResult`/`ImageSource` signatures before implementing via Context7 against the Coil version used in the project.
- **Deliberately left open (YAGNI):** real multi-source simultaneously (several `ServerConfig`s) — `ActiveSource` encapsulates the selection in one place, so it can come later without VM changes.
