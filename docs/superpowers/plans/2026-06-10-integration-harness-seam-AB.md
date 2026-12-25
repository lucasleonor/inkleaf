# Integration test — Plan 2: Harness + seam tests block A & B

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A reusable on-device test harness that drives the three CI Komga instances (Plan 1) source-agnostically via `ActiveSource`/`SourceManager`, plus the seam tests for block A (connection & multi-source) and block B (work resolution per source) from the spec.

**Architecture:** Instrumented tests (`app/src/androidTest`) run on the emulator and reach the host Komga instances via `10.0.2.2:<port>`. Authentication via **static HTTP basic-auth admin creds** (`KomgaSource` uses basic auth when `apiKey` is empty) — so no test needs the dynamically generated API keys from the host-side `.keys.env`. The harness mirrors the `MixedSourcesLiveTest` pattern (inMemory Room + unique keystore alias + `SourceRegistration` + `ActiveSource`) into reusable helpers.

**Tech Stack:** Kotlin, JUnit4 (`AndroidJUnit4`), Room (inMemory), kotlinx-coroutines-test, the existing `androidTest` deps (no new Compose test dep — that comes in Plan 4 for the UI set).

**Prerequisite for running:** the CI Komga instances must be up — start `tools/ci-fixtures/up.sh` (Plan 1) first. Emulator `eink_test` started.

**Reference:** Spec `docs/superpowers/specs/2026-06-10-integration-test-suite-design.md` §2, §6, §9 (block A/B). Rules: `source-agnostic-integration.md`, `architecture-seams.md`.

---

## Grounding (verified APIs — no phantoms)

- `ServerConfig(name, baseUrl, apiKey?, username?, password?, kind=SourceKind.KOMGA, id=0)` — `domain/repository`.
- `KomgaSource` does **basic auth** when `apiKey` is empty and `username`+`password` are set (`KomgaSource.kt:183-184`). Admin creds of the CI instances: `admin@ci.local` / `ci-testpass-123` (Plan 1 `seed.sh`).
- Harness stack (from `MixedSourcesLiveTest`): `Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()`; `KeystoreCredentialStore("alias-${System.nanoTime()}")`; `RoomServerRepository(db.serverDao(), store)`; `SourceManager()`; `SourceRegistration(sources, KomgaSourceProvider())`; `ActiveSource(sources, repo, registration)`.
- `ActiveSource`: `suspend all(): List<BrowsableSource>`, `suspend get(sourceId: Long): BrowsableSource?`, `suspend current(): BrowsableSource?`.
- `BrowsableSource`: `browse(page: Int, filter: SourceFilter): PagedResult<Series>`, `books(seriesRemoteId): List<Book>`, `openPage(ref): ByteArray`, `coverBytes(remoteId, isSeriesCover): ByteArray`, `pages(bookRemoteId): List<PageRef>`, `seriesIdOf(bookRemoteId): String`.
- `Series(id, sourceId, remoteId, title, contentTypeOverride?, summary?, status?, genres, …)`.
- `Book(id, sourceId, seriesId, remoteId, title, format, pageCount, …)`.
- `SourceKind { KOMGA, LOCAL, OPDS, PLUGIN, UNKNOWN }`.
- `PagedResult<T>(items, hasNextPage)`, `SourceFilter(seriesId?, containerIds)`.
- Fixture topology (Plan 1 `manifest.json`): komga-a:25701 (manga "Sample-Manga" + Novels-A "Alpha-Novel"/"Beta-Novel"), komga-b:25702 (webtoon "sample webtoon" + Novels-B "Gamma-Novel"), komga-c:25703 (mirror of A).

---

## File Structure

```
app/src/androidTest/kotlin/com/komgareader/app/ci/
├── CiKomga.kt          # topology constants: one ServerConfig per instance (basic auth, 10.0.2.2:<port>)
├── CiFixtures.kt       # expected series names/counts (mirrors manifest.json; SSOT reference in the doc)
├── CiSourceStack.kt    # builds inMemory Room + ActiveSource stack (DRY for all seam tests)
├── BlockAConnectionTest.kt   # A1seam, A2, A3, A4
├── BlockAMixedSourcesTest.kt # A5, A6 (Komga REST + OPDS mixed) — replaces MixedSourcesLiveTest
└── BlockBResolutionTest.kt   # B7, B8
```

`MixedSourcesLiveTest.kt` is replaced by `BlockAMixedSourcesTest` (against the dedicated CI instance instead of the dev Komga) and deleted at the end.

---

## Task 1: CiKomga — topology constants

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/CiKomga.kt`

- [ ] **Step 1: Write CiKomga**

```kotlin
package com.komgareader.app.ci

import com.komgareader.domain.model.SourceKind
import com.komgareader.domain.repository.ServerConfig

/**
 * The CI Komga test topology (Plan 1 `tools/ci-fixtures`). One [ServerConfig] per instance.
 *
 * Auth: **static HTTP basic auth** with the fixture admin creds — `KomgaSource` uses basic
 * auth when `apiKey` is empty. So no test needs the dynamically generated API keys from
 * the host-side `.keys.env`; the topology is purely static and deterministic.
 *
 * URLs point to `10.0.2.2` — that is how the emulator reaches the host containers.
 */
object CiKomga {
    const val ADMIN_USER = "admin@ci.local"
    const val ADMIN_PASS = "ci-testpass-123"

    private fun komga(name: String, port: Int) = ServerConfig(
        name = name,
        baseUrl = "http://10.0.2.2:$port/api/v1/",
        username = ADMIN_USER,
        password = ADMIN_PASS,
        kind = SourceKind.KOMGA,
    )

    /** komga-a: manga + Novels-A. */
    val A: ServerConfig = komga("CI-Komga-A", 25701)

    /** komga-b: webtoon + Novels-B (disjoint from A). */
    val B: ServerConfig = komga("CI-Komga-B", 25702)

    /** komga-c: mirror of A (for the n-equal-server test). */
    val C: ServerConfig = komga("CI-Komga-C", 25703)

    /** OPDS view of komga-a (for mixed source kinds). Basic auth, OPDS catalog root. */
    val A_OPDS: ServerConfig = ServerConfig(
        name = "CI-Komga-A-OPDS",
        baseUrl = "http://10.0.2.2:25701/opds/v1.2/catalog",
        username = ADMIN_USER,
        password = ADMIN_PASS,
        kind = SourceKind.OPDS,
    )
}
```

- [ ] **Step 2: Compiles (no test run needed — pure constants)**

Run: `./gradlew :app:compileDebugAndroidTestKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/CiKomga.kt
git commit -m "test(ci): CiKomga — static CI Komga topology (basic auth, 10.0.2.2)"
```

---

## Task 2: CiFixtures — expected content

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/CiFixtures.kt`

- [ ] **Step 1: Write CiFixtures**

```kotlin
package com.komgareader.app.ci

/**
 * Expected fixture content to assert in seam tests. Mirrors
 * `tools/ci-fixtures/manifest.json` (SSOT) — when fixtures change, update both.
 * (The tests run on-device and cannot read the host-side manifest.json,
 * hence constants here.)
 */
object CiFixtures {
    const val MANGA_SERIES = "Sample-Manga"        // komga-a, 2 volumes
    const val WEBTOON_SERIES = "sample webtoon"    // komga-b, 1 volume
    val NOVELS_A = listOf("Alpha-Novel", "Beta-Novel")  // komga-a
    val NOVELS_B = listOf("Gamma-Novel")                // komga-b

    /** Expected total series count per instance (manga 1 + novels-A 2; webtoon 1 + novels-B 1). */
    const val SERIES_TOTAL_A = 3
    const val SERIES_TOTAL_B = 2
    const val SERIES_TOTAL_C = 3   // mirror of A
}
```

- [ ] **Step 2: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/CiFixtures.kt
git commit -m "test(ci): CiFixtures — expected content (mirrors manifest.json)"
```

---

## Task 3: CiSourceStack — reusable ActiveSource stack

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/CiSourceStack.kt`

- [ ] **Step 1: Write CiSourceStack**

```kotlin
package com.komgareader.app.ci

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.komgareader.app.data.ActiveSource
import com.komgareader.app.data.KomgaSourceProvider
import com.komgareader.app.data.SourceRegistration
import com.komgareader.data.db.AppDatabase
import com.komgareader.data.repository.RoomServerRepository
import com.komgareader.data.security.KeystoreCredentialStore
import com.komgareader.domain.repository.ServerConfig
import com.komgareader.domain.source.SourceManager

/**
 * Builds a fresh, isolated source-agnostic stack for a seam test:
 * inMemory Room (no access to the real app DB) + unique keystore alias (no
 * collision with app credentials, no wipe of real data) + wired-up [ActiveSource].
 *
 * Mirrors the established `MixedSourcesLiveTest` setup, in exactly one place (DRY).
 * Call [close] to close the DB — in `@After`.
 */
class CiSourceStack {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
    private val store = KeystoreCredentialStore("ci-seam-${System.nanoTime()}")
    private val repo = RoomServerRepository(db.serverDao(), store)
    private val sources = SourceManager()
    private val registration = SourceRegistration(sources, KomgaSourceProvider())

    val activeSource = ActiveSource(sources, repo, registration)

    /** Persists the given server configs (like the real settings flow). */
    suspend fun register(vararg configs: ServerConfig) {
        configs.forEach { repo.save(it) }
    }

    /** Removes a previously registered connection by its rowid. */
    suspend fun remove(rowId: Long) = repo.remove(rowId)

    fun close() = db.close()
}
```

> Verified: `ServerRepository.remove(id: Long)` (`RoomServerRepository.kt:52` → `dao.delete(id)`).

- [ ] **Step 2: Compiles**

Run: `./gradlew :app:compileDebugAndroidTestKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/CiSourceStack.kt
git commit -m "test(ci): CiSourceStack — isolated ActiveSource stack (DRY, MixedSources pattern)"
```

---

## Task 4: Block A — connection & multi-source

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/BlockAConnectionTest.kt`

These tests verify existing behavior against the **live** CI instances. "Red first"
here is not a new feature but a **coupling detector**: if a test fails, seam A is violated (spec §9 block A). Each test spins up a fresh `CiSourceStack`.

- [ ] **Step 1: Write the test class (A1seam, A2, A3, A4)**

```kotlin
package com.komgareader.app.ci

import com.komgareader.domain.model.SourceKind
import com.komgareader.domain.source.SourceFilter
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/** Spec §9 block A — connection & multi-source (seam A). Live against the CI Komga instances. */
@RunWith(AndroidJUnit4::class)
class BlockAConnectionTest {

    private lateinit var stack: CiSourceStack

    @Before fun setUp() { stack = CiSourceStack() }
    @After fun tearDown() { stack.close() }

    private suspend fun titlesOf(source: com.komgareader.domain.source.BrowsableSource): List<String> =
        source.browse(0, SourceFilter()).items.map { it.title }

    /** A1: One source connected → the source's library is browsable. */
    @Test fun a1_one_source_connected_delivers_library() = runTest {
        stack.register(CiKomga.A)
        val all = stack.activeSource.all()
        assertEquals("Exactly one source expected", 1, all.size)
        val titles = titlesOf(all.first())
        assertTrue("Manga series must appear: $titles", titles.contains(CiFixtures.MANGA_SERIES))
    }

    /** A2: n different servers (A+B) → all() aggregates both, sourceId matches per work. */
    @Test fun a2_two_different_servers_aggregated() = runTest {
        stack.register(CiKomga.A, CiKomga.B)
        val all = stack.activeSource.all()
        assertEquals("Two sources expected", 2, all.size)

        val fromA = all.first { CiFixtures.MANGA_SERIES in titlesOf(it) }
        val fromB = all.first { CiFixtures.WEBTOON_SERIES in titlesOf(it) }
        assertNotEquals("A and B must have different sourceIds", fromA.id, fromB.id)

        // Each series carries the sourceId of ITS source (not "the first/active").
        val mangaSeries = fromA.browse(0, SourceFilter()).items.first { it.title == CiFixtures.MANGA_SERIES }
        assertEquals("Manga series must carry sourceId of A", fromA.id, mangaSeries.sourceId)
        val webtoonSeries = fromB.browse(0, SourceFilter()).items.first { it.title == CiFixtures.WEBTOON_SERIES }
        assertEquals("Webtoon series must carry sourceId of B", fromB.id, webtoonSeries.sourceId)
    }

    /** A3a: same server registered twice → stable sourceId → one source (dedup). */
    @Test fun a3_same_server_twice_deduplicated() = runTest {
        // Second registration with identical config (different settings entry, same URL/creds).
        stack.register(CiKomga.A, CiKomga.A.copy(name = CiKomga.A.name))
        val all = stack.activeSource.all()
        assertEquals("Identical source must produce only ONE sourceId (deterministic hash)", 1, all.size)
    }

    /** A3b: mirror server C (same content, different URL) → two different sourceIds. */
    @Test fun a3_mirror_server_two_sources() = runTest {
        stack.register(CiKomga.A, CiKomga.C)
        val all = stack.activeSource.all()
        assertEquals("A and mirror-C are two different sources", 2, all.size)
        // Same content, but separate identities.
        assertNotEquals(all[0].id, all[1].id)
    }

    /** A4: remove server → it disappears from all(), the rest of the library stays. */
    @Test fun a4_remove_server_does_not_break_library() = runTest {
        stack.register(CiKomga.A, CiKomga.B)
        assertEquals(2, stack.activeSource.all().size)

        // B (second saved connection) has rowid 2 (A=1). More robust: find the rowid via configs.
        stack.remove(2)
        val all = stack.activeSource.all()
        assertEquals("After removal one source remains", 1, all.size)
        assertEquals("Remaining source is A (KOMGA, manga)", SourceKind.KOMGA, all.first().kind)
        assertTrue("A stays browsable", CiFixtures.MANGA_SERIES in titlesOf(all.first()))
    }
}
```

> Implementer note A4: the assumption "B has rowid 2" depends on the insert order in
> `register(A, B)` (A first → rowid 1, B → rowid 2). If `RoomServerRepository.save`
> does not assign ascending rowids starting at 1, instead resolve the rowid via `repo.configs.first()`
> (the connection with `baseUrl == CiKomga.B.baseUrl`) and pass its `id` to `remove`.
> Note in the report which path was needed.

- [ ] **Step 2: Run with emulator + fixtures up, execute the test**

Run (fixtures from Plan 1 must be up): `tools/ci-fixtures/up.sh` (once), then
`ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.BlockAConnectionTest`
Expected: 5 tests green (a1, a2, a3a, a3b, a4).

- [ ] **Step 3: If a3a (dedup) fails**

That would be a real finding: identical configs produce different `sourceId`s →
the `SourceId` derivation is not deterministic. Do NOT weaken the test — report as BLOCKED
with the observed ID difference; that is an architecture bug (spec §9 A3, `architecture-seams.md`).

- [ ] **Step 4: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/BlockAConnectionTest.kt
git commit -m "test(ci): Block A — connection & multi-source (A1/A2/A3/A4) against CI Komga"
```

---

## Task 5: Block A — mixed source kinds (A5, A6)

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/BlockAMixedSourcesTest.kt`
- Delete (at the end): `app/src/androidTest/kotlin/com/komgareader/app/MixedSourcesLiveTest.kt`

- [ ] **Step 1: Write the test class (A5, A6)**

```kotlin
package com.komgareader.app.ci

import com.komgareader.domain.model.SourceKind
import com.komgareader.domain.source.BrowsableSource
import com.komgareader.domain.source.SourceFilter
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/**
 * Spec §9 block A — mixed source kinds live (Komga REST + OPDS against the same CI instance A).
 * Replaces `MixedSourcesLiveTest` (against the dedicated CI topology instead of the dev Komga).
 */
@RunWith(AndroidJUnit4::class)
class BlockAMixedSourcesTest {

    private lateinit var stack: CiSourceStack

    @Before fun setUp() { stack = CiSourceStack() }
    @After fun tearDown() { stack.close() }

    /** A5: Komga REST + OPDS at the same time → both aggregated, both browsable, different IDs. */
    @Test fun a5_komga_rest_and_opds_mixed() = runTest {
        stack.register(CiKomga.A, CiKomga.A_OPDS)
        val all = stack.activeSource.all()
        assertTrue("At least 2 sources expected, got ${all.size}", all.size >= 2)
        assertTrue("Komga REST must be among them", all.any { it.kind == SourceKind.KOMGA })
        assertTrue("OPDS must be among them", all.any { it.kind == SourceKind.OPDS })

        val komga = all.first { it.kind == SourceKind.KOMGA }
        val opds = all.first { it.kind == SourceKind.OPDS }
        assertNotEquals("Sources must have different IDs", komga.id, opds.id)

        val opdsItems = opds.browse(0, SourceFilter()).items
        assertTrue("OPDS catalog must deliver at least one work", opdsItems.isNotEmpty())
    }

    /**
     * A6 (litmus test): the same agnostic operation (`browse` via `BrowsableSource`) yields a
     * non-empty result for BOTH KOMGA and OPDS — without a source-specific code path.
     */
    @Test fun a6_smoke_test_agnostic_via_browsable_source() = runTest {
        stack.register(CiKomga.A, CiKomga.A_OPDS)
        val all = stack.activeSource.all()
        // Identical call, no matter which concrete source is behind it.
        val agnostic: (BrowsableSource) -> Int = { /* no type check! */ 0 }
        for (s in all) {
            val items = s.browse(0, SourceFilter()).items
            assertTrue("Source ${s.kind} must be browsable agnostically", items.isNotEmpty())
            agnostic(s)
        }
    }
}
```

- [ ] **Step 2: Run**

Run: `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.BlockAMixedSourcesTest`
Expected: 2 tests green. (Adjust the OPDS catalog URL if Komga serves the root differently —
if A5 then shows "empty work", point it at `/opds/v1.2/series/<id>` of the manga series as in the
old `MixedSourcesLiveTest`.)

- [ ] **Step 3: Delete the old live test + commit**

```bash
git rm app/src/androidTest/kotlin/com/komgareader/app/MixedSourcesLiveTest.kt
git add app/src/androidTest/kotlin/com/komgareader/app/ci/BlockAMixedSourcesTest.kt
git commit -m "test(ci): Block A mixed source kinds (A5/A6); replaces MixedSourcesLiveTest"
```

---

## Task 6: Block B — work resolution per source

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/BlockBResolutionTest.kt`

- [ ] **Step 1: Write the test class (B7, B8)**

```kotlin
package com.komgareader.app.ci

import com.komgareader.domain.source.SourceFilter
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/** Spec §9 block B — work resolution per source (multi-source, get(sourceId) instead of current()). */
@RunWith(AndroidJUnit4::class)
class BlockBResolutionTest {

    private lateinit var stack: CiSourceStack

    @Before fun setUp() { stack = CiSourceStack() }
    @After fun tearDown() { stack.close() }

    /**
     * B7: With two active sources, the work of the SECOND source (webtoon from B) is resolved
     * via get(sourceId) — not via "the first/active". Proves multi-source per work.
     */
    @Test fun b7_work_of_second_source_resolved_via_get() = runTest {
        stack.register(CiKomga.A, CiKomga.B)
        val all = stack.activeSource.all()

        // The webtoon series belongs to B. Pull its sourceId from the aggregation …
        val webtoon = all
            .flatMap { it.browse(0, SourceFilter()).items }
            .first { it.title == CiFixtures.WEBTOON_SERIES }

        // … and resolve exactly this source via get(sourceId).
        val resolved = stack.activeSource.get(webtoon.sourceId)
        assertTrue("get(sourceId) must return the source of the work", resolved != null)
        // The resolved source must be able to deliver the books of the webtoon series.
        val books = resolved!!.books(webtoon.remoteId)
        assertTrue("Webtoon series must have at least one book", books.isNotEmpty())
        assertEquals("Book carries the sourceId of B", webtoon.sourceId, books.first().sourceId)
    }

    /**
     * B8: Page and cover bytes flow through the seam (openPage/coverBytes) — no direct
     * URL/auth path. Manga series from A: first page of the first book must deliver > 1 KiB.
     */
    @Test fun b8_pages_and_cover_via_the_seam() = runTest {
        stack.register(CiKomga.A)
        val source = stack.activeSource.all().first()
        val manga = source.browse(0, SourceFilter()).items.first { it.title == CiFixtures.MANGA_SERIES }

        val books = source.books(manga.remoteId)
        assertTrue("Manga must have books", books.isNotEmpty())
        val pages = source.pages(books.first().remoteId)
        assertTrue("Book must have pages", pages.isNotEmpty())

        val pageBytes = source.openPage(pages.first())
        assertTrue("Page bytes > 1 KiB (via openPage, not direct URL)", pageBytes.size > 1024)

        val cover = source.coverBytes(manga.remoteId, isSeriesCover = true)
        assertTrue("Cover bytes > 1 KiB (via coverBytes)", cover.size > 1024)
    }
}
```

- [ ] **Step 2: Run**

Run: `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.BlockBResolutionTest`
Expected: 2 tests green.

- [ ] **Step 3: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/BlockBResolutionTest.kt
git commit -m "test(ci): Block B — work resolution per source (B7/B8)"
```

---

## Task 7: Full run block A+B

- [ ] **Step 1: Run both blocks together**

Run: `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.package=com.komgareader.app.ci`
Expected: 9 tests green (A: 5, A-mixed: 2, B: 2). Save the test report under
`app/build/reports/androidTests/connected/`.

- [ ] **Step 2: If tests show red coupling findings**

Every failure traceable to source-specific coupling (e.g. `current()` instead of
`get()`) is a real finding against `source-agnostic-integration.md` — report as BLOCKED,
do not weaken the test.

- [ ] **Step 3: Commit (only if adjustments were needed)**

```bash
git add -A && git commit -m "test(ci): Block A+B full run green against CI topology"
```

---

## Self-review (plan author)

- **Spec coverage:** §6 harness (Task 1–3: CiKomga/CiFixtures/CiSourceStack), §9 block A (Task 4: A1/A2/A3a/A3b/A4; Task 5: A5/A6), block B (Task 6: B7/B8). C/D/E/F/G + UI deliberately in follow-up plans.
- **Auth decision verified:** `KomgaSource.kt:183-184` uses basic auth on empty apiKey → static creds, no `.keys.env` plumbing.
- **DRY:** one `CiSourceStack` for all tests (no repeated inMemory/keystore/registration setup); mirrors the proven `MixedSourcesLiveTest` pattern, which is deleted afterwards.
- **Open assumptions, marked in the plan:** `RoomServerRepository.delete(rowId)` signature (Task 3) and the A4 rowid assumption (Task 4) — implementer verifies against the real code and adjusts on deviation.

## Next plans

- **Plan 3** seam tests block C (reader dispatch/viewer), D (collections + push/pull sync), E (progress sync), F (download), G (device class/E-Ink).
- **Plan 4** Compose UI test deps + UI set (A1/A4, B7, C9–11, D14, G22).
- **Plan 5** plugin/modular-UI tests (block H, `[pending]`).
