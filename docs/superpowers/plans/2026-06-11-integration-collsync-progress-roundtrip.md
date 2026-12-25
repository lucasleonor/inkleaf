# Integration test — Plan 5: Multi-source collection sync (D15/D16) + progress round-trip (E)

> **For agentic workers:** REQUIRED SUB-SKILL: subagent-driven-development or executing-plans. Checkbox steps.
> **Mandatory skill before building:** `komga-collection-server-sync` (the 5 sync invariants).

**Goal:** Close the integration-test gaps that the (merged) single-server `CollectionSyncLiveTest`
does not cover: **multi-source collection sync** over the CI topology (A+B) — one app collection with
members from two servers syncs each subset to **its** source (D15), and `removeSource` of one
source keeps the members of the **other** source + deletes **nothing** on the server (D16, invariant #2).
Plus the user-requested **reading-progress round-trip over a fresh connection**: progress set on
"device 1" → lands on the server → a **fresh local DB** ("reconnect/reinstall",
same user) pulls it back.

**Architecture:** Builds on the Plan-2 harness. `CiSourceStack` is extended with the collection wiring
(`collectionRepo` + a real `CollectionSyncManager`, identical to the `CollectionSyncLiveTest`
wiring, in one place = DRY). The round-trip uses **two** `CiSourceStack` instances against the **same**
server A: each has its own in-memory DB → stack 2 = "local state gone, reconnected".

**Tech Stack:** like Plan 2/3 (AndroidJUnit4, inMemory Room, coroutines-test). Emulator `emulator-5554`,
CI fixtures running (`tools/ci-fixtures/up.sh`).

**Reference:** Spec §9 block D (D15/D16/D17) + block E. Skill `komga-collection-server-sync`. Complements the
merged `app/src/androidTest/.../CollectionSyncLiveTest.kt` (single-server: discovery/push-pull-LWW/
reconnect) with the multi-source dimension.

---

## Grounding (verified against the merged master code)

- `CollectionSyncSource` (seam-A capability): `canWriteCollections()`, `listCollections(kind)`,
  `createCollection(kind, name, memberRemoteIds)`, `updateCollection(...)`, `deleteCollection(kind, remoteId)`.
  `KomgaSource` implements it; with admin creds (CiKomga) `canWriteCollections()==true`.
- `ActiveSource` (master): `collectionSource(sourceId): CollectionSyncSource?`,
  `allCollectionSources(): List<Pair<Long, CollectionSyncSource>>`.
- `CollectionRepository`/`RoomCollectionRepository(db.collectionDao())`: `create(name, kind): Long`,
  `setMembers(id, List<CollectionMember>)`, `collections: Flow<List<UserCollection>>`,
  `syncLinks(id): Flow<List<CollectionSyncLink>>`, `updateSyncLink(link)`, `removeSource(sourceId)`,
  `get(id): UserCollection?`.
- `CollectionMember(sourceId: Long, remoteId: String, title: String)`. `CollectionKind.SERIES`.
- `CollectionSyncManager(repo, resolver = {id -> active.collectionSource(id)}, allSources = {active.allCollectionSources()}, titleResolver = {sourceId,kind,remoteId -> …seriesDetail(remoteId)?.title})`;
  `fullSync(): List<VanishedCollection>` (push+pull+discovery), `pullOnlySync()` (pull only).
- `SyncingSource.pushProgress(bookRemoteId, ReadProgress)`, `pullProgress(bookRemoteId): ReadProgress?`.
  `ReadProgress(bookId, page, totalPages, completed=false, locator=null, dirty=false, updatedAt)`.
- Fixtures: A=25701 (`Sample-Manga`), B=25702 (`sample webtoon`). `CiKomga.A/B`, `CiFixtures`.
- **Invariants (skill):** connect=pull-only, disconnect=`removeSource` (local only, never server deletion),
  multi-source collection keeps the other sources on `removeSource`. Member identity `(sourceId, remoteId)`.

---

## Task 1: Extend CiSourceStack with collection wiring (DRY)

**Files:**
- Modify: `app/src/androidTest/kotlin/com/komgareader/app/ci/CiSourceStack.kt`

- [ ] **Step 1: Add collectionRepo + syncManager**

In `CiSourceStack` (after the existing `activeSource` field) add:
```kotlin
    // Collection sync wiring (identical to CollectionSyncManager production / CollectionSyncLiveTest).
    val collectionRepo = com.komgareader.data.repository.RoomCollectionRepository(db.collectionDao())
    val collectionSyncManager = com.komgareader.app.data.CollectionSyncManager(
        collectionRepo,
        resolver = { id -> activeSource.collectionSource(id) },
        allSources = { activeSource.allCollectionSources() },
        titleResolver = { sourceId, kind, remoteId ->
            if (kind == com.komgareader.domain.model.CollectionKind.SERIES) {
                runCatching { activeSource.get(sourceId)?.seriesDetail(remoteId)?.title }.getOrNull()
            } else {
                null
            }
        },
    )
```
> Note: `db` is `private` in `CiSourceStack` today — if `db.collectionDao()` were needed from outside,
> it stays encapsulated (collectionRepo/Manager are the public boundary). `db` stays private.

- [ ] **Step 2: Compiles**

Run: `./gradlew :app:compileDebugAndroidTestKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/CiSourceStack.kt
git commit -m "test(ci): CiSourceStack extended with collection sync wiring (DRY)"
```

---

## Task 2: Block D — multi-source collection sync (D15/D16)

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/BlockDCollectionSyncTest.kt`

- [ ] **Step 1: Write the test class**

```kotlin
package com.komgareader.app.ci

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.domain.model.CollectionKind
import com.komgareader.domain.model.CollectionMember
import com.komgareader.domain.source.CollectionSyncSource
import com.komgareader.domain.source.SourceFilter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec §9 block D — multi-source collection sync over the CI topology (A+B). Complements the
 * single-server CollectionSyncLiveTest with the multi-source dimension. Skill: komga-collection-server-sync.
 */
@RunWith(AndroidJUnit4::class)
class BlockDCollectionSyncTest {

    private lateinit var stack: CiSourceStack

    @Before fun setUp() { stack = CiSourceStack() }
    @After fun tearDown() { stack.close() }

    private suspend fun seriesRemoteId(sourceId: Long, title: String): String {
        val src = stack.activeSource.get(sourceId)!!
        return src.browse(0, SourceFilter()).items.first { it.title == title }.remoteId
    }

    private suspend fun collSource(idx: Int): Pair<Long, CollectionSyncSource> =
        stack.activeSource.allCollectionSources()[idx]

    private suspend fun cleanup(name: String) {
        for ((_, src) in stack.activeSource.allCollectionSources()) {
            src.listCollections(CollectionKind.SERIES).firstOrNull { it.name == name }
                ?.let { runCatching { src.deleteCollection(CollectionKind.SERIES, it.remoteId) } }
        }
    }

    /**
     * D15: One app collection with members from TWO servers (A: manga, B: webtoon) syncs each
     * subset to ITS source — A gets the manga collection, B the webtoon collection (same name).
     */
    @Test fun d15_cross_source_collection_syncs_each_subset_to_its_own_source() = runTest {
        stack.register(CiKomga.A, CiKomga.B)
        val sources = stack.activeSource.allCollectionSources()
        assertTrue("Two collection-capable sources expected", sources.size >= 2)
        val aId = sources.first { it.second.name.contains("A") }.first
        val bId = sources.first { it.second.name.contains("B") }.first

        val mangaRid = seriesRemoteId(aId, CiFixtures.MANGA_SERIES)
        val webtoonRid = seriesRemoteId(bId, CiFixtures.WEBTOON_SERIES)
        val name = "CI-Cross-${System.nanoTime()}"

        // Local collection with one member from A and one from B.
        val localId = stack.collectionRepo.create(name, CollectionKind.SERIES)
        stack.collectionRepo.setMembers(
            localId,
            listOf(
                CollectionMember(aId, mangaRid, CiFixtures.MANGA_SERIES),
                CollectionMember(bId, webtoonRid, CiFixtures.WEBTOON_SERIES),
            ),
        )

        try {
            stack.collectionSyncManager.fullSync()

            val onA = stack.activeSource.get(aId) as CollectionSyncSource
            val onB = stack.activeSource.get(bId) as CollectionSyncSource
            val aColl = onA.listCollections(CollectionKind.SERIES).firstOrNull { it.name == name }
            val bColl = onB.listCollections(CollectionKind.SERIES).firstOrNull { it.name == name }
            assertTrue("Server A must carry the collection", aColl != null)
            assertTrue("Server B must carry the collection", bColl != null)
            assertEquals("A collection contains exactly the manga member", listOf(mangaRid), aColl!!.memberRemoteIds)
            assertEquals("B collection contains exactly the webtoon member", listOf(webtoonRid), bColl!!.memberRemoteIds)
        } finally {
            cleanup(name)
        }
    }

    /**
     * D16: removeSource(A) on a synced multi-source collection keeps the members of the other
     * source (B) locally — and deletes NOTHING on the server (invariant #2, disconnect=local-only).
     */
    @Test fun d16_remove_source_keeps_other_source_and_deletes_nothing_on_server() = runTest {
        stack.register(CiKomga.A, CiKomga.B)
        val sources = stack.activeSource.allCollectionSources()
        val aId = sources.first { it.second.name.contains("A") }.first
        val bId = sources.first { it.second.name.contains("B") }.first
        val mangaRid = seriesRemoteId(aId, CiFixtures.MANGA_SERIES)
        val webtoonRid = seriesRemoteId(bId, CiFixtures.WEBTOON_SERIES)
        val name = "CI-Remove-${System.nanoTime()}"

        val localId = stack.collectionRepo.create(name, CollectionKind.SERIES)
        stack.collectionRepo.setMembers(
            localId,
            listOf(
                CollectionMember(aId, mangaRid, CiFixtures.MANGA_SERIES),
                CollectionMember(bId, webtoonRid, CiFixtures.WEBTOON_SERIES),
            ),
        )

        try {
            stack.collectionSyncManager.fullSync()

            // DISCONNECT A: only local cleanup of the A members.
            stack.collectionRepo.removeSource(aId)

            val local = stack.collectionRepo.collections.first().firstOrNull { it.name == name }
            assertTrue("Collection must remain locally (B member left)", local != null)
            assertTrue(
                "A member (manga) must be gone locally, was: ${local!!.members.map { it.remoteId }}",
                local.members.none { it.remoteId == mangaRid },
            )
            assertTrue(
                "B member (webtoon) must remain locally",
                local.members.any { it.remoteId == webtoonRid },
            )

            // Server A must NOT have lost the collection (disconnect is local-only).
            val onA = stack.activeSource.get(aId) as CollectionSyncSource
            assertTrue(
                "removeSource must NOT delete the collection on server A",
                onA.listCollections(CollectionKind.SERIES).any { it.name == name },
            )
        } finally {
            cleanup(name)
        }
    }
}
```

> Implementer note: the source assignment via `name.contains("A")`/`"B")` uses the CiKomga names
> (`CI-Komga-A`/`-B`). If `allCollectionSources()` delivers the order differently, the
> name-based selection is robust. If `get(sourceId)` is not castable to `CollectionSyncSource`
> (it should be: KomgaSource implements both), use `collectionSource(sourceId)`. Note on deviation.
> **Do not hide a real finding:** A's subset syncing wrongly to B (or removeSource deleting on the
> server) → BLOCKED, that violates an invariant.

- [ ] **Step 2: Compile + run**

Run: `./gradlew :app:compileDebugAndroidTestKotlin`, then
`ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.BlockDCollectionSyncTest`
Expected: 2 tests green.

- [ ] **Step 3: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/BlockDCollectionSyncTest.kt
git commit -m "test(ci): Block D — multi-source collection sync (D15 cross-source, D16 removeSource)"
```

---

## Task 3: Block E — reading-progress round-trip over a fresh connection

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/BlockEProgressRoundTripTest.kt`

The user-described scenario: progress on "device 1" → lands on the server → a **fresh
local DB** (= local state gone / server reconnected, same user account) pulls it back.
Two `CiSourceStack`s against the same server A model this (each has its own in-memory DB).

- [ ] **Step 1: Write the test class**

```kotlin
package com.komgareader.app.ci

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.domain.model.ReadProgress
import com.komgareader.domain.source.SourceFilter
import com.komgareader.domain.source.SyncingSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec §9 block E — server round-trip of the reading progress over a local wipe / reconnect.
 * "Device 1" reads (push) → server holds the progress → a FRESH local DB ("device 2" /
 * reconnected same account) pulls it back. Proves offline-first + server-side persistence.
 */
@RunWith(AndroidJUnit4::class)
class BlockEProgressRoundTripTest {

    /** Sets a known, non-default page — so "really came from the server" is unambiguous. */
    @Test fun progress_survives_local_wipe_via_server_pull() = runTest {
        // DEVICE 1: reads a manga book up to a middle page.
        val device1 = CiSourceStack()
        val targetPage: Int
        val bookRemoteId: String
        try {
            device1.register(CiKomga.A)
            val src1 = device1.activeSource.all().first()
            val series = src1.browse(0, SourceFilter()).items.first { it.title == CiFixtures.MANGA_SERIES }
            val book = src1.books(series.remoteId).first()
            bookRemoteId = book.remoteId
            val pages = src1.pages(bookRemoteId)
            targetPage = (pages.size / 2).coerceAtLeast(2)   // middle, ≠ 1 (default), ≠ 0
            (src1 as SyncingSource).pushProgress(
                bookRemoteId,
                ReadProgress(bookId = 0L, page = targetPage, totalPages = pages.size, updatedAt = 1_700_000_000_000L),
            )
        } finally {
            device1.close()   // local state "gone"
        }

        // DEVICE 2: fresh local DB, same server/user. Without ever having read locally, the
        // server must return the progress.
        val device2 = CiSourceStack()
        try {
            device2.register(CiKomga.A)
            val src2 = device2.activeSource.all().first() as SyncingSource
            val pulled = src2.pullProgress(bookRemoteId)
            assertNotNull("Server must deliver the progress set on device 1", pulled)
            assertEquals("Device 2 must get exactly the page read on device 1 from the server", targetPage, pulled!!.page)
            assertTrue("Progress must not be the default (page 1)", pulled.page >= 2)
        } finally {
            device2.close()
        }
    }
}
```

> Implementer note: pushProgress mutates server state (stays in the komga-c/a volume). Since push+Pull
> use the same `bookRemoteId`, the round-trip is deterministic. No cleanup needed (progress
> is overwritten on the next run). If `pullProgress` returns `page` 0-based (instead of
> 1-based as pushed), adapt to the real semantics + note it — do NOT weaken the assertion.

- [ ] **Step 2: Compile + run**

Run: compile, then
`ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.BlockEProgressRoundTripTest`
Expected: 1 test green.

- [ ] **Step 3: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/BlockEProgressRoundTripTest.kt
git commit -m "test(ci): Block E — progress round-trip over local wipe (server pull, user scenario)"
```

---

## Task 4: Full run + spec update

- [ ] **Step 1: All ci tests (seam) together**

Run: `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.package=com.komgareader.app.ci`
Expected: previous 17 seam + 6 UI + **3 new** (D15/D16 + E round-trip) = **26 ci tests green**
(plus the separate `CollectionSyncLiveTest` against the dev Komga, if its 25600 instance is up).

- [ ] **Step 2: Update spec §9b implementation status**

Mark D15/D16 (multi-source) + E round-trip as implemented; note D17 (single-server push/pull/LWW/
reconnect) as covered by the merged `CollectionSyncLiveTest`. Commit:
```bash
git add docs/superpowers/specs/2026-06-10-integration-test-suite-design.md
git commit -m "docs(spec): D15/D16 (multi-source) + E round-trip implemented; D17 via CollectionSyncLiveTest"
```

---

## Self-review (plan author)

- **Complements instead of duplicating:** the merged `CollectionSyncLiveTest` covers single-server (discovery/
  push-pull-LWW/reconnect) — this plan covers the **multi-source** dimension (D15/D16), which only the
  CI topology (A+B) enables, plus the user-requested **round-trip** (block E).
- **Invariants upheld (skill):** D16 checks disconnect=local-only (no server deletion) + multi-source
  keeps the other source; D15 checks per-source subset push (member identity `(sourceId, remoteId)`).
- **DRY:** collection wiring once in `CiSourceStack` (mirrors production/live test).
- **Round-trip = real user scenario:** two stacks/DBs against one server = "local gone, server maps
  back" — deterministic via a known non-default page.
- **Open assumptions:** `pullProgress` page base (1- vs 0-based), `allCollectionSources` order
  (bypassed name-based) — implementer verifies on the first run.

## Still open afterwards

- Optional: UI-level round-trip (read in the reader → close → settings disconnect → reconnect → reopen
  book → resume page). Heavier/more brittle; the seam round-trip proves the server side robustly.
- Block H (plugins `[pending]`), C10-UI (webtoon), first real CI push (runner registration).
