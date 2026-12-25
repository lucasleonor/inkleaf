# Phase 2d — OPDS source

> REQUIRED SUB-SKILL: subagent-driven-development.

**Goal:** A second backend source behind the same seam: `OpdsSource` speaks an OPDS catalog (Atom XML). Proves that the `MediaSource` seam carries beyond Komga. Host-testable with MockWebServer (no device needed).

**Architecture:** New Kotlin/JVM module `:source-opds`. Parses OPDS Atom feeds with JVM DOM (`javax.xml.parsers`). `OpdsSource : BrowsableSource` (+ `downloadFile`): `browse`/`search` fetch a feed and map `<entry>` → `Series`; `books` yields one `Book` per entry (format from the acquisition link `type`); `downloadFile` downloads the publication via the acquisition link. OPDS supports no per-page streaming → reading goes via download (like phase 2c). `pages()` returns an empty list, `openPage` throws `UnsupportedOperationException` (reading via downloadFile + MuPDF).

**Tech:** Kotlin/JVM · OkHttp · JVM DOM XML · JUnit5 · MockWebServer.

## OPDS basics (verified enough for MVP)
Atom feed: `<feed>` with `<entry>` elements. Per entry: `<title>`, `<id>`, `<link rel="..." href="..." type="...">`. Relevant rels: `http://opds-spec.org/acquisition` (download), `http://opds-spec.org/image` or `.../image/thumbnail` (cover). Acquisition `type` e.g. `application/epub+zip`, `application/x-cbz`, `application/pdf`.

---

### Task 0: Module `:source-opds`

**Files:** `settings.gradle.kts` (`include(":source-opds")`), `gradle/libs.versions.toml` (if needed, reuse existing okhttp/junit/mockwebserver), `source-opds/build.gradle.kts`.

- [ ] `source-opds/build.gradle.kts`: `kotlin("jvm")` + serialization NOT needed (DOM). Deps: `implementation(project(":domain"))`, `implementation(libs.kotlinx.coroutines.core)`, `implementation(libs.okhttp)`; test: `kotlin("test")`, junit-jupiter, okhttp-mockwebserver, coroutines-test. `tasks.test { useJUnitPlatform() }`, `jvmToolchain(21)`.
- [ ] `./gradlew :source-opds:build` → SUCCESSFUL. Commit: `build: module :source-opds`.

---

### Task 1: OpdsFeedParser (DOM → model, test-driven)

**Files:** `source-opds/.../OpdsModels.kt`, `OpdsFeedParser.kt`; test `OpdsFeedParserTest.kt`.

- [ ] Models: `data class OpdsEntry(val id: String, val title: String, val coverHref: String?, val acquisitionHref: String?, val acquisitionType: String?)`.
- [ ] **test-driven:** test parses a sample Atom feed (string) → 2 entries with correct title/id/coverHref/acquisitionHref/-type. Sample feed inline in the test:
```xml
<?xml version="1.0"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <entry><title>Vinland Saga 01</title><id>urn:vs:1</id>
    <link rel="http://opds-spec.org/image/thumbnail" href="/cover/1.jpg" type="image/jpeg"/>
    <link rel="http://opds-spec.org/acquisition" href="/dl/1.cbz" type="application/x-cbz"/></entry>
  <entry><title>Mistborn</title><id>urn:mb:1</id>
    <link rel="http://opds-spec.org/acquisition" href="/dl/mb.epub" type="application/epub+zip"/></entry>
</feed>
```
Expectation: 2 entries; entry0 cover `/cover/1.jpg`, acquisition `/dl/1.cbz` type `application/x-cbz`; entry1 cover null, acquisition `/dl/mb.epub`.
- [ ] `OpdsFeedParser.parse(xml: String): List<OpdsEntry>` via `DocumentBuilderFactory` (namespace-aware), iterate `entry` elements, read `title`/`id` text content and `link` elements (rel/href/type). → GREEN. Commit: `feat(opds): Atom feed parser (test-driven)`.

---

### Task 2: OPDS format mapping + OpdsSource + factory (MockWebServer)

**Files:** `source-opds/.../OpdsFormat.kt`, `OpdsSource.kt`; test `OpdsSourceTest.kt`.

- [ ] `opdsTypeToFormat(type: String?): BookFormat` — `application/x-cbz`/`application/zip`→CBZ, `...x-cbr`/`x-rar`→CBR, `application/pdf`→PDF, `application/epub+zip`→EPUB, else CBZ. (test-driven, a few cases.)
- [ ] `OpdsSource(BrowsableSource)` with OkHttp + base URL (catalog root) + `OpdsFeedParser`:
  - `browse(page, filter)`: GET catalog URL → parse → map entry→`Series(id=0, sourceId, remoteId=entry.id, title, coverUrl=absolute(coverHref))`. `hasNextPage=false` (MVP, no feed pagination).
  - `search(query, page)`: GET `catalogUrl?query={q}` (MVP) → same.
  - `books(seriesRemoteId)`: MVP — one entry = one book; build `Book(remoteId=entry.id, format=opdsTypeToFormat(...), pageCount=0)`. (Since OPDS does not separate series/book, the source keeps a map id→entry from the last browse; for the test it is enough to re-parse or mock a second response.)
  - `pages()` → `emptyList()`; `openPage()` → `throw UnsupportedOperationException("OPDS reads via download")`.
  - `downloadFile(bookRemoteId)`: GET the acquisition href → bytes.
  - `id = SourceId.of(name, SourceKind.OPDS, catalogUrl)`, `kind = OPDS`.
- [ ] `OpdsSourceFactory.create(name, catalogUrl): OpdsSource`.
- [ ] **MockWebServer test:** enqueue the sample feed → `browse` yields 2 series (titles "Vinland Saga 01", "Mistborn"); second test: `downloadFile` against a mocked acquisition response yields the bytes; `openPage` throws. → GREEN. Commit: `feat(opds): OpdsSource + Factory (MockWebServer)`.

---

### Task 3: E2E test (full OPDS flow)

- [ ] `OpdsE2ETest`: feed → browse → first series → (mocked) downloadFile → bytes. `./gradlew :source-opds:test` → all green. Commit: `test(opds): E2E browse→download`.

---

## Self-Review
- **Spec §11 P2 OPDS + §5 seam extensibility:** second `MediaSource` behind the same seam, host-tested → tasks 1,2,3.
- **Deferred:** app UI binding (multi-source selection/server-type choice in Settings — the app currently uses KomgaSourceProvider fixed; multi-source wiring + shelf UI is a separate step), feed navigation/pagination, OPDS PSE page streaming, auth variants.
- **Acceptance:** `:source-opds:test` green — parser + source + E2E against MockWebServer.
