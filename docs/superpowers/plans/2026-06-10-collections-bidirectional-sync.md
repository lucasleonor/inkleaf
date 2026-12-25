# Bidirectional collections sync — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Collections are synchronized bidirectionally — server collections are discovered locally (first connection), member changes reconciled last-write-wins (UTC), and collections deleted on the server are pulled locally with user confirmation.

**Architecture:** A pure domain function `planCollectionSync` decides (create/push/pull-overwrite/vanished); `CollectionSyncManager.fullSync()` is the thin I/O shell that lists sources agnostically via `ActiveSource` and executes the plan; `CollectionsViewModel` triggers device-class-gated and shows an `EinkModal` for deletions.

**Tech Stack:** Kotlin, Jetpack Compose, Room, Hilt, Retrofit/kotlinx.serialization, JUnit. `java.time` for UTC parsing.

**Spec:** `docs/superpowers/specs/2026-06-10-collections-bidirectional-sync-design.md`

---

## File overview

| File | Responsibility | Action |
|---|---|---|
| `source-api/.../source/CollectionSyncSource.kt` | `RemoteCollection` + `updatedAt` | Modify |
| `source-komga/.../dto/CollectionDtos.kt` | `lastModifiedDate` in DTOs | Modify |
| `source-komga/.../KomgaMapper.kt` | `parseIsoUtcMillis` + Mapping | Modify |
| `source-komga/src/test/.../KomgaMapperCollectionTest.kt` | Mapper-/Parse-Tests | Create |
| `domain/.../repository/CollectionRepository.kt` | `CollectionSyncLink.updatedAt` | Modify |
| `data/.../repository/RoomCollectionRepository.kt` | `toLink`/`updateSyncLink` pull through | Modify |
| `domain/.../usecase/CollectionSyncPlan.kt` | Reiner Planner + Plan-types | Create |
| `domain/src/test/.../CollectionSyncPlanTest.kt` | Planner-Tests (test-driven-Kern) | Create |
| `app/.../data/ActiveSource.kt` | `allCollectionSources()` | Modify |
| `app/.../data/CollectionSyncManager.kt` | `fullSync()`, `refresh()` out | Modify |
| `app/src/test/.../CollectionSyncManagerTest.kt` | `fullSync` tests, `refresh` test out | Modify |
| `app/.../ui/collections/SyncGating.kt` | pure gating function | Create |
| `app/src/test/.../SyncGatingTest.kt` | Gating-Test | Create |
| `app/.../ui/collections/CollectionsViewModel.kt` | `fullSync`, vanished-Flow, `syncNow` switch over | Modify |
| `app/.../ui/collections/CollectionsScreen.kt` | Vanished-`EinkModal`, Auto-sync trigger | Modify |
| `app/.../i18n/Strings.kt` | new strings (de+en) | Modify |

---

## Task 1: `RemoteCollection.updatedAt` + UTC-Parsing in the Komga-Mapper

**Files:**
- Modify: `source-api/src/main/kotlin/com/komgareader/domain/source/CollectionSyncSource.kt:5-10`
- Modify: `source-komga/src/main/kotlin/com/komgareader/source/komga/dto/CollectionDtos.kt`
- Modify: `source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaMapper.kt:103-107`
- Test: `source-komga/src/test/kotlin/com/komgareader/source/komga/KomgaMapperCollectionTest.kt`

- [ ] **Step 1: Write test — UTC parsing with/without offset**

Create `source-komga/src/test/kotlin/com/komgareader/source/komga/KomgaMapperCollectionTest.kt`:

```kotlin
package com.komgareader.source.komga

import com.komgareader.source.komga.dto.CollectionDto
import com.komgareader.source.komga.dto.ReadListDto
import org.junit.Assert.assertEquals
import org.junit.Test

class KomgaMapperCollectionTest {
    private val mapper = KomgaMapper()

    @Test fun `parseIsoUtcMillis reads Zulu time as UTC`() {
        // 2024-01-15T10:30:00Z = 1705314600000
        assertEquals(1705314600000L, mapper.parseIsoUtcMillis("2024-01-15T10:30:00Z"))
    }

    @Test fun `parseIsoUtcMillis without offset is interpreted as UTC`() {
        // Komga often delivers without a zone — must be GMT/UTC, not the local zone.
        assertEquals(1705314600000L, mapper.parseIsoUtcMillis("2024-01-15T10:30:00"))
    }

    @Test fun `parseIsoUtcMillis with offset converts back to UTC`() {
        // 12:30 +02:00 == 10:30 UTC == 1705314600000
        assertEquals(1705314600000L, mapper.parseIsoUtcMillis("2024-01-15T12:30:00+02:00"))
    }

    @Test fun `parseIsoUtcMillis with empty input returns 0`() {
        assertEquals(0L, mapper.parseIsoUtcMillis(""))
    }

    @Test fun `toRemoteCollection maps lastModifiedDate as updatedAt`() {
        val dto = CollectionDto(id = "c1", name = "X", seriesIds = listOf("s1"), lastModifiedDate = "2024-01-15T10:30:00Z")
        val rc = mapper.toRemoteCollection(dto)
        assertEquals("c1", rc.remoteId)
        assertEquals(listOf("s1"), rc.memberRemoteIds)
        assertEquals(1705314600000L, rc.updatedAt)
    }

    @Test fun `toRemoteCollection for ReadList maps updatedAt`() {
        val dto = ReadListDto(id = "r1", name = "Y", bookIds = listOf("b1"), lastModifiedDate = "2024-01-15T10:30:00Z")
        val rc = mapper.toRemoteCollection(dto)
        assertEquals(1705314600000L, rc.updatedAt)
    }
}
```

- [ ] **Step 2: Run test — does not compile (fields missing)**

Run: `./gradlew :source-komga:testDebugUnitTest --tests "*KomgaMapperCollectionTest*"`
Expected: compile error — `lastModifiedDate`, `parseIsoUtcMillis`, `RemoteCollection.updatedAt` do not exist.

- [ ] **Step 3: Extend `RemoteCollection` with `updatedAt`**

In `source-api/.../source/CollectionSyncSource.kt`:

```kotlin
data class RemoteCollection(
    val remoteId: String,
    val name: String,
    val memberRemoteIds: List<String>,
    val updatedAt: Long,   // UTC epoch millis (GMT), never zone-dependent
)
```

- [ ] **Step 4: Extend DTOs with `lastModifiedDate`**

In `source-komga/.../dto/CollectionDtos.kt`, add to both `CollectionDto` and `ReadListDto`:

```kotlin
@Serializable
data class CollectionDto(
    val id: String,
    val name: String,
    val ordered: Boolean = false,
    val seriesIds: List<String> = emptyList(),
    val lastModifiedDate: String = "",
)
```
```kotlin
@Serializable
data class ReadListDto(
    val id: String,
    val name: String,
    val summary: String = "",
    val ordered: Boolean = true,
    val bookIds: List<String> = emptyList(),
    val lastModifiedDate: String = "",
)
```

- [ ] **Step 5: Mapper — `parseIsoUtcMillis` + Mapping**

In `source-komga/.../KomgaMapper.kt`: add the imports at the top
```kotlin
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
```
and replace the `toRemoteCollection` functions + add a helper:

```kotlin
fun toRemoteCollection(dto: CollectionDto) =
    RemoteCollection(dto.id, dto.name, dto.seriesIds, parseIsoUtcMillis(dto.lastModifiedDate))

fun toRemoteCollection(dto: ReadListDto) =
    RemoteCollection(dto.id, dto.name, dto.bookIds, parseIsoUtcMillis(dto.lastModifiedDate))

/**
 * Komga timestamp → UTC epoch millis. Komga delivers `lastModifiedDate` sometimes with offset/`Z`,
 * sometimes WITHOUT a zone (then UTC is meant, NOT the local zone) — hence the UTC fallback.
 */
fun parseIsoUtcMillis(s: String): Long {
    if (s.isBlank()) return 0L
    return runCatching { Instant.parse(s).toEpochMilli() }
        .recoverCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }
        .recoverCatching { LocalDateTime.parse(s).toInstant(ZoneOffset.UTC).toEpochMilli() }
        .getOrDefault(0L)
}
```

- [ ] **Step 6: Run test — green**

Run: `./gradlew :source-komga:testDebugUnitTest --tests "*KomgaMapperCollectionTest*"`
Expected: PASS (6 Tests).

- [ ] **Step 7: Commit**

```bash
git add source-api/src/main/kotlin/com/komgareader/domain/source/CollectionSyncSource.kt source-komga/src/main/kotlin/com/komgareader/source/komga/dto/CollectionDtos.kt source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaMapper.kt source-komga/src/test/kotlin/com/komgareader/source/komga/KomgaMapperCollectionTest.kt
git commit -m "feat(source-api): RemoteCollection.updatedAt (UTC) + Komga lastModifiedDate-Mapping"
```

---

## Task 2: Pull `CollectionSyncLink.updatedAt` through domain + Room

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/repository/CollectionRepository.kt:10-16`
- Modify: `data/src/main/kotlin/com/komgareader/data/repository/RoomCollectionRepository.kt:86-118`
- Modify: `app/src/main/kotlin/com/komgareader/app/data/CollectionSyncManager.kt:86-88` (writeLink-signature)

> Context: the entity `collection_sync_links` already has `updatedAt`; only the domain model and the mappers ignore it. `updateSyncLink` currently overwrites it fixed with `nowMillis()` — it must respect the passed value so a pull can persist the server timestamp.

- [ ] **Step 1: Extend the domain model**

In `domain/.../repository/CollectionRepository.kt`:

```kotlin
data class CollectionSyncLink(
    val collectionId: Long,
    val sourceId: Long,
    val remoteCollectionId: String?,
    val status: SyncStatus,
    val dirty: Boolean,
    val updatedAt: Long,   // UTC epoch millis: local modification time resp. last synced server state
)
```

- [ ] **Step 2: Room mapping pull through**

In `data/.../RoomCollectionRepository.kt`:

Extend `toLink` (line ~112):
```kotlin
private fun toLink(e: CollectionSyncLinkEntity) = CollectionSyncLink(
    collectionId = e.collectionId,
    sourceId = e.sourceId,
    remoteCollectionId = e.remoteCollectionId,
    status = SyncStatus.valueOf(e.status),
    dirty = e.dirty,
    updatedAt = e.updatedAt,
)
```

`updateSyncLink` (line ~86) — persist `updatedAt` from the link instead of `nowMillis()`:
```kotlin
override suspend fun updateSyncLink(link: CollectionSyncLink) {
    dao.upsertLink(
        CollectionSyncLinkEntity(
            collectionId = link.collectionId,
            sourceId = link.sourceId,
            remoteCollectionId = link.remoteCollectionId,
            status = link.status.name,
            dirty = link.dirty,
            updatedAt = link.updatedAt,
        ),
    )
}
```

- [ ] **Step 3: Adapt `writeLink` in the manager to the new signature (keep the build green)**

In `app/.../data/CollectionSyncManager.kt` extend the private `writeLink` with `updatedAt` (default = now) so the existing `push()` callers still compile unchanged:

```kotlin
private suspend fun writeLink(
    collectionId: Long,
    sourceId: Long,
    remoteId: String?,
    status: SyncStatus,
    dirty: Boolean,
    updatedAt: Long = System.currentTimeMillis(),
) {
    repo.updateSyncLink(CollectionSyncLink(collectionId, sourceId, remoteId, status, dirty, updatedAt))
}
```

- [ ] **Step 4: Build + existing tests**

Run: `./gradlew :domain:test :data:testDebugUnitTest :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (existing `CollectionSyncManagerTest` still compiles — `refresh` stays for now).

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/repository/CollectionRepository.kt data/src/main/kotlin/com/komgareader/data/repository/RoomCollectionRepository.kt app/src/main/kotlin/com/komgareader/app/data/CollectionSyncManager.kt
git commit -m "feat(domain): CollectionSyncLink.updatedAt expose + in Room pull through"
```

---

## Task 3: Reiner Planner `planCollectionSync` (test-driven-Kern)

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/usecase/CollectionSyncPlan.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/usecase/CollectionSyncPlanTest.kt`

- [ ] **Step 1: write tests (all paths)**

Create `domain/src/test/kotlin/com/komgareader/domain/usecase/CollectionSyncPlanTest.kt`:

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.CollectionKind
import com.komgareader.domain.model.CollectionMember
import com.komgareader.domain.model.SyncStatus
import com.komgareader.domain.model.UserCollection
import com.komgareader.domain.repository.CollectionSyncLink
import com.komgareader.domain.source.RemoteCollection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionSyncPlanTest {

    private fun link(colId: Long, srcId: Long, remoteId: String?, dirty: Boolean, updatedAt: Long) =
        CollectionSyncLink(colId, srcId, remoteId, if (dirty) SyncStatus.DIRTY else SyncStatus.SYNCED, dirty, updatedAt)

    private fun col(id: Long, name: String, members: List<CollectionMember>) =
        UserCollection(id, name, CollectionKind.SERIES, members)

    private fun member(srcId: Long, remoteId: String) = CollectionMember(srcId, remoteId, remoteId)

    @Test fun `server has collection locally missing - createLocal (first connection)`() {
        val remote = RemoteCollection("rc1", "Marvel", listOf("s1", "s2"), updatedAt = 100)
        val plan = planCollectionSync(
            local = emptyList(),
            links = emptyMap(),
            remotePerSource = mapOf(7L to listOf(remote)),
        )
        assertEquals(1, plan.createLocal.size)
        assertEquals("rc1", plan.createLocal.first().remote.remoteId)
        assertEquals(7L, plan.createLocal.first().sourceId)
        assertTrue(plan.pushLocal.isEmpty())
        assertTrue(plan.pullOverwrite.isEmpty())
        assertTrue(plan.vanished.isEmpty())
    }

    @Test fun `both present, server newer - pullOverwrite`() {
        val local = col(1, "Marvel", listOf(member(7, "s1")))
        val links = mapOf(1L to listOf(link(1, 7, "rc1", dirty = false, updatedAt = 50)))
        val remote = RemoteCollection("rc1", "Marvel", listOf("s1", "s2"), updatedAt = 100)
        val plan = planCollectionSync(listOf(local), links, mapOf(7L to listOf(remote)))
        assertEquals(1, plan.pullOverwrite.size)
        assertEquals(listOf("s1", "s2"), plan.pullOverwrite.first().serverMemberRemoteIds)
        assertEquals(100L, plan.pullOverwrite.first().serverUpdatedAt)
        assertTrue(plan.pushLocal.isEmpty())
    }

    @Test fun `both present, local newer - pushLocal`() {
        val local = col(1, "Marvel", listOf(member(7, "s1"), member(7, "s9")))
        val links = mapOf(1L to listOf(link(1, 7, "rc1", dirty = true, updatedAt = 200)))
        val remote = RemoteCollection("rc1", "Marvel", listOf("s1"), updatedAt = 100)
        val plan = planCollectionSync(listOf(local), links, mapOf(7L to listOf(remote)))
        assertEquals(listOf(1L), plan.pushLocal)
        assertTrue(plan.pullOverwrite.isEmpty())
    }

    @Test fun `same timestamp - pushLocal (tie-break local)`() {
        val local = col(1, "Marvel", listOf(member(7, "s1")))
        val links = mapOf(1L to listOf(link(1, 7, "rc1", dirty = false, updatedAt = 100)))
        val remote = RemoteCollection("rc1", "Marvel", listOf("s1"), updatedAt = 100)
        val plan = planCollectionSync(listOf(local), links, mapOf(7L to listOf(remote)))
        assertEquals(listOf(1L), plan.pushLocal)
    }

    @Test fun `only local never synced - pushLocal (create)`() {
        val local = col(1, "Privat", listOf(member(7, "s1")))
        val links = mapOf(1L to listOf(link(1, 7, remoteId = null, dirty = true, updatedAt = 200)))
        val plan = planCollectionSync(listOf(local), links, mapOf(7L to emptyList()))
        assertEquals(listOf(1L), plan.pushLocal)
        assertTrue(plan.vanished.isEmpty())
    }

    @Test fun `was synced on the server but gone - vanished`() {
        val local = col(1, "way", listOf(member(7, "s1")))
        val links = mapOf(1L to listOf(link(1, 7, "rc1", dirty = false, updatedAt = 50)))
        val plan = planCollectionSync(listOf(local), links, mapOf(7L to emptyList()))
        assertEquals(1, plan.vanished.size)
        assertEquals(1L, plan.vanished.first().collectionId)
        assertEquals("way", plan.vanished.first().name)
    }

    @Test fun `match by name when remoteId is not yet known`() {
        // Never pushed locally (remoteId null), but the server has a same-named collection -> adopt = pushLocal, no duplicate create.
        val local = col(1, "Marvel", listOf(member(7, "s1")))
        val links = mapOf(1L to listOf(link(1, 7, remoteId = null, dirty = true, updatedAt = 200)))
        val remote = RemoteCollection("rc1", "Marvel", listOf("s1"), updatedAt = 100)
        val plan = planCollectionSync(listOf(local), links, mapOf(7L to listOf(remote)))
        assertEquals(listOf(1L), plan.pushLocal)
        assertTrue("no duplicate create", plan.createLocal.isEmpty())
    }

    @Test fun `multi-source - one source pulls, the other pushes`() {
        val local = col(1, "Misch", listOf(member(7, "a1"), member(8, "b1")))
        val links = mapOf(
            1L to listOf(
                link(1, 7, "rc7", dirty = false, updatedAt = 50),   // server 7 newer -> pull
                link(1, 8, "rc8", dirty = true, updatedAt = 300),   // local 8 newer -> push
            ),
        )
        val remotePerSource = mapOf(
            7L to listOf(RemoteCollection("rc7", "Misch", listOf("a1", "a2"), updatedAt = 100)),
            8L to listOf(RemoteCollection("rc8", "Misch", listOf("b1"), updatedAt = 100)),
        )
        val plan = planCollectionSync(listOf(local), links, remotePerSource)
        assertEquals(1, plan.pullOverwrite.size)
        assertEquals(7L, plan.pullOverwrite.first().sourceId)
        assertEquals(listOf(1L), plan.pushLocal)
    }
}
```

- [ ] **Step 2: tests run — fail (function missing)**

Run: `./gradlew :domain:test --tests "*CollectionSyncPlanTest*"`
Expected: compile error — `planCollectionSync`, `SyncPlan` etc. do not exist.

- [ ] **Step 3: Planner implement**

Create `domain/src/main/kotlin/com/komgareader/domain/usecase/CollectionSyncPlan.kt`:

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.CollectionKind
import com.komgareader.domain.model.UserCollection
import com.komgareader.domain.repository.CollectionSyncLink
import com.komgareader.domain.source.RemoteCollection

/** A collection discovered on the server, still missing locally (discovery / pull). */
data class DiscoveredCollection(
    val sourceId: Long,
    val kind: CollectionKind,
    val remote: RemoteCollection,
)

/** Server wins for exactly this (collection, source): its subset overwrites locally. */
data class PullOverwrite(
    val collectionId: Long,
    val sourceId: Long,
    val serverMemberRemoteIds: List<String>,
    val remoteId: String,        // matched server remoteId → write back into the link
    val serverUpdatedAt: Long,   // server lastModified (UTC) → write into the link after the pull
)

/** Present locally, was synced before, now gone on the server → user confirmation needed. */
data class VanishedCollection(
    val collectionId: Long,
    val name: String,
)

data class SyncPlan(
    val createLocal: List<DiscoveredCollection>,
    val pushLocal: List<Long>,
    val pullOverwrite: List<PullOverwrite>,
    val vanished: List<VanishedCollection>,
)

/**
 * Pure sync planner (last-write-wins per UTC timestamp). Per (collection, source) link:
 *  - both present: server `updatedAt` > local `link.updatedAt` → pull, else push.
 *  - only on server (no local match per remoteId/name): createLocal (discovery).
 *  - only local, never synced: push (create on the server).
 *  - only local, was synced, gone on the server: vanished.
 *
 * @param remotePerSource per source the merged server list (SERIES + BOOK). Match via
 *  remoteId/name, unique per source.
 */
fun planCollectionSync(
    local: List<UserCollection>,
    links: Map<Long, List<CollectionSyncLink>>,
    remotePerSource: Map<Long, List<RemoteCollection>>,
): SyncPlan {
    val createLocal = mutableListOf<DiscoveredCollection>()
    val pushLocal = mutableSetOf<Long>()
    val pullOverwrite = mutableListOf<PullOverwrite>()
    val vanished = mutableListOf<VanishedCollection>()

    // remoteIds + names that are "taken" by local collections — per source.
    val matchedRemoteIds = mutableMapOf<Long, MutableSet<String>>()

    for (collection in local) {
        val colLinks = links[collection.id].orEmpty()
        // Sources of this collection = sources with members OR with an existing link.
        val sourceIds = (collection.members.map { it.sourceId } + colLinks.map { it.sourceId }).toSet()
        for (sourceId in sourceIds) {
            val remotes = remotePerSource[sourceId] ?: continue   // source not sync-capable/offline → untouched
            val link = colLinks.firstOrNull { it.sourceId == sourceId }
            val match = remotes.firstOrNull { it.remoteId == link?.remoteCollectionId }
                ?: remotes.firstOrNull { it.name == collection.name }

            if (match != null) {
                matchedRemoteIds.getOrPut(sourceId) { mutableSetOf() } += match.remoteId
                val localUpdated = link?.updatedAt ?: Long.MIN_VALUE
                if (match.updatedAt > localUpdated) {
                    pullOverwrite += PullOverwrite(collection.id, sourceId, match.memberRemoteIds, match.remoteId, match.updatedAt)
                } else {
                    pushLocal += collection.id
                }
            } else {
                // no server counterpart
                if (link?.remoteCollectionId != null) {
                    vanished += VanishedCollection(collection.id, collection.name)
                } else {
                    pushLocal += collection.id   // only local, never synced → create
                }
            }
        }
    }

    // Server collections without a local match → discover.
    for ((sourceId, remotes) in remotePerSource) {
        val matched = matchedRemoteIds[sourceId].orEmpty()
        for (remote in remotes) {
            if (remote.remoteId !in matched) {
                createLocal += DiscoveredCollection(sourceId, CollectionKind.SERIES, remote)
            }
        }
    }

    return SyncPlan(
        createLocal = createLocal,
        pushLocal = pushLocal.toList(),
        pullOverwrite = pullOverwrite,
        vanished = vanished.distinctBy { it.collectionId },
    )
}
```

> Note on `kind` assignment during discovery: `RemoteCollection` carries no `kind`. The shell
> (Task 4) calls `planCollectionSync` **separately per kind** (once with the SERIES lists, once
> with the BOOK lists) and overwrites the default `SERIES` set here with the
> actual kind of the call when executing. This keeps the planner pure without kind knowledge.

- [ ] **Step 4: Tests run — green**

Run: `./gradlew :domain:test --tests "*CollectionSyncPlanTest*"`
Expected: PASS (8 tests). The multi-source and tie-break tests run with kind=SERIES; that is correct for the planner.

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/usecase/CollectionSyncPlan.kt domain/src/test/kotlin/com/komgareader/domain/usecase/CollectionSyncPlanTest.kt
git commit -m "feat(domain): reiner planCollectionSync (LWW UTC, Discovery, Vanish)"
```

---

## Task 4: `ActiveSource.allCollectionSources()` + `CollectionSyncManager.fullSync()`

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/data/ActiveSource.kt:44-50`
- Modify: `app/src/main/kotlin/com/komgareader/app/data/CollectionSyncManager.kt`
- Modify: `app/src/test/kotlin/com/komgareader/app/data/CollectionSyncManagerTest.kt`

- [ ] **Step 1: `ActiveSource` — list all collection sources agnostically**

In `app/.../data/ActiveSource.kt` after `collectionSource(...)` add:

```kotlin
/** All active, writable collection sources with their sourceId (for the full sync). */
open suspend fun allCollectionSources(): List<Pair<Long, CollectionSyncSource>> {
    val ids = syncAll()
    return ids.mapNotNull { id -> (sources.get(id) as? CollectionSyncSource)?.let { id to it } }
}
```

- [ ] **Step 2: Write test — `fullSync` executes a mixed plan**

In `app/src/test/.../CollectionSyncManagerTest.kt` extend/add a fake. Test (follow the existing style/fakes of the file — `FakeCollectionRepository` + `FakeCollectionSyncSource` already exist there from the push tests):

```kotlin
@Test fun `fullSync discovers server collection locally and returns vanished`() = runTest {
    // server source 7: has "New" (unknown locally) -> createLocal.
    val source = FakeCollectionSyncSource(
        canWrite = true,
        series = listOf(RemoteCollection("rc-new", "New", listOf("s1"), updatedAt = 100)),
    )
    val repo = FakeCollectionRepository()
    // local: "Gone" was synced with rc-gone, the server no longer has it -> vanished.
    val wegId = repo.seed(UserCollection(1, "way", CollectionKind.SERIES, listOf(CollectionMember(7, "x", "x"))))
    repo.seedLink(CollectionSyncLink(goneId, 7, "rc-gone", SyncStatus.SYNCED, dirty = false, updatedAt = 50))

    val manager = CollectionSyncManager(repo, resolver = { source }, allSources = { listOf(7L to source) })
    val vanished = manager.fullSync()

    assertTrue("New created locally", repo.collectionsNow().any { it.name == "New" })
    assertEquals(1, vanished.size)
    assertEquals("way", vanished.first().name)
}
```

> If the existing fakes lack the methods `seed`/`seedLink`/`collectionsNow`, minimally add them in the test file (they are test doubles, not prod API). `FakeCollectionSyncSource.listCollections(kind)` must return `series` for SERIES and a `books` list (default empty) for BOOK, with `updatedAt` from the RemoteCollection objects.

- [ ] **Step 3: Run test — fails**

Run: `./gradlew :app:testDebugUnitTest --tests "*CollectionSyncManagerTest*"`
Expected: compile error — `fullSync` and the `allSources` constructor parameter are missing.

- [ ] **Step 4: `CollectionSyncManager` — constructor + `fullSync`, remove `refresh`**

In `app/.../data/CollectionSyncManager.kt`:

Extend the constructor with `allSources`; adapt the Hilt constructor:
```kotlin
@Singleton
class CollectionSyncManager(
    private val repo: CollectionRepository,
    private val resolver: suspend (sourceId: Long) -> CollectionSyncSource?,
    private val allSources: suspend () -> List<Pair<Long, CollectionSyncSource>>,
) {
    @Inject constructor(repo: CollectionRepository, active: ActiveSource) :
        this(repo, { id -> active.collectionSource(id) }, { active.allCollectionSources() })
```

Delete `refresh(...)`. Add `fullSync()` (uses `push`, `planCollectionSync`, `mergeSubsets`):
```kotlin
/**
 * Full bidirectional sync: list server collections per source, compute the plan, execute it.
 * Returns collections that vanished on the server (previously synced) — the UI confirms their
 * local deletion. Discovery + pull run silently.
 */
suspend fun fullSync(): List<VanishedCollection> {
    val collections = repo.collections.first()
    val links = collections.associate { it.id to repo.syncLinks(it.id).first() }
    val srcs = allSources()

    val vanished = mutableListOf<VanishedCollection>()
    for (kind in CollectionKind.values()) {
        val remotePerSource = srcs.associate { (id, src) ->
            id to runCatching { src.listCollections(kind) }.getOrDefault(emptyList())
        }
        val kindCollections = collections.filter { it.kind == kind }
        val plan = planCollectionSync(
            local = kindCollections,
            links = links.filterKeys { id -> kindCollections.any { it.id == id } },
            remotePerSource = remotePerSource,
        )
        executePlan(plan, kind)
        vanished += plan.vanished
    }
    return vanished.distinctBy { it.collectionId }
}

private suspend fun executePlan(plan: SyncPlan, kind: CollectionKind) {
    // 1) Discovery: create the server collection locally.
    for (d in plan.createLocal) {
        val newId = repo.create(d.remote.name, kind)
        val members = d.remote.memberRemoteIds.map { CollectionMember(d.sourceId, it, it) }
        repo.setMembers(newId, members)   // marks link DIRTY/remoteId=null …
        writeLink(newId, d.sourceId, d.remote.remoteId, SyncStatus.SYNCED, dirty = false, updatedAt = d.remote.updatedAt)
    }
    // 2) Pull-overwrite: the server subset wins for this source.
    for (p in plan.pullOverwrite) {
        val current = repo.get(p.collectionId) ?: continue
        val merged = mergeSubsets(current.members, mapOf(p.sourceId to p.serverMemberRemoteIds)) { _, rid ->
            current.members.firstOrNull { it.sourceId == p.sourceId && it.remoteId == rid }?.title ?: rid
        }
        repo.setMembers(p.collectionId, merged)   // … nulls the link → then correct with the server state:
        val remoteId = repo.syncLinks(p.collectionId).first()
            .firstOrNull { it.sourceId == p.sourceId }?.remoteCollectionId
        writeLink(p.collectionId, p.sourceId, remoteId, SyncStatus.SYNCED, dirty = false, updatedAt = p.serverUpdatedAt)
    }
    // 3) Push: local state to the server (best-effort, unchanged).
    for (id in plan.pushLocal) {
        repo.get(id)?.let { push(it) }
    }
    // vanished: NOT deleted automatically — the UI confirms.
}
```

> Note: `repo.setMembers` sets the link to `remoteCollectionId = null`. In the pull path we do
> not lose the original `remoteCollectionId` before overwriting, because `writeLink`
> writes it again right after — the intermediate step reads it from the fresh `syncLinks` flow,
> which would contain `null` after `setMembers`; therefore keep the `remoteCollectionId` **before** `setMembers`
> from the plan context. **Cleaner variant (implement bindingly):** `PullOverwrite` additionally carries
> `remoteId: String` (the matched server `remoteId`); in the planner pass `match.remoteId`,
> here use `p.remoteId` instead of the re-read. Then the `syncLinks` re-read is eliminated entirely.

> **Implementation decision (binding):** `PullOverwrite` carries **two** additional fields
> `serverUpdatedAt: Long` **and** `remoteId: String`. The planner fills both from `match`. `executePlan`
> uses `p.remoteId` + `p.serverUpdatedAt` directly — **no** `syncLinks` re-read. The `pullOverwrite` test
> in Task 3 checks `serverUpdatedAt` (and optionally `remoteId`) as well.

Add the needed imports: `CollectionKind`, `CollectionMember`, `planCollectionSync`, `SyncPlan`, `VanishedCollection`, `kotlinx.coroutines.flow.first`.

- [ ] **Step 5: Remove the `refresh` test**

In `CollectionSyncManagerTest.kt` delete the `refresh` test(s) (the scenarios are covered in `CollectionSyncPlanTest`).

- [ ] **Step 6: Tests run — green**

Run: `./gradlew :app:testDebugUnitTest --tests "*CollectionSyncManagerTest*"`
Expected: PASS (incl. the new `fullSync` test; no more `refresh` references).

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/data/ActiveSource.kt app/src/main/kotlin/com/komgareader/app/data/CollectionSyncManager.kt app/src/test/kotlin/com/komgareader/app/data/CollectionSyncManagerTest.kt domain/src/main/kotlin/com/komgareader/domain/usecase/CollectionSyncPlan.kt domain/src/test/kotlin/com/komgareader/domain/usecase/CollectionSyncPlanTest.kt
git commit -m "feat(app): CollectionSyncManager.fullSync (bidirectional) + ActiveSource.allCollectionSources; refresh removed"
```

---

## Task 5: wire the gating function + `CollectionsViewModel`

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/collections/SyncGating.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/ui/collections/SyncGatingTest.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionsViewModel.kt`

- [ ] **Step 1: Test for the pure gating function**

Create `app/src/test/kotlin/com/komgareader/app/ui/collections/SyncGatingTest.kt`:

```kotlin
package com.komgareader.app.ui.collections

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncGatingTest {
    @Test fun `EINK disallows aggressive sync`() {
        assertFalse(aggressiveSyncAllowed("EINK"))
    }
    @Test fun `SMARTPHONE allows aggressive sync`() {
        assertTrue(aggressiveSyncAllowed("SMARTPHONE"))
    }
}
```

- [ ] **Step 2: Run test — fails**

Run: `./gradlew :app:testDebugUnitTest --tests "*SyncGatingTest*"`
Expected: compile error — `aggressiveSyncAllowed` missing.

- [ ] **Step 3: gating function**

Create `app/src/main/kotlin/com/komgareader/app/ui/collections/SyncGating.kt`:

```kotlin
package com.komgareader.app.ui.collections

/**
 * May a full sync happen on every tab open? Only on motion/battery-un critical devices
 * (LCD/smartphone). On E-ink the full sync runs only on server connect/app start and manually.
 * Deliberately no binary `isEink` cementing: derives from the display mode, later from
 * DisplayBehavior.allowsMotion.
 */
fun aggressiveSyncAllowed(displayMode: String): Boolean = displayMode != "EINK"
```

- [ ] **Step 4: Run test — green**

Run: `./gradlew :app:testDebugUnitTest --tests "*SyncGatingTest*"`
Expected: PASS (2 Tests).

- [ ] **Step 5: `CollectionsViewModel` — fullSync, vanished-Flow, Trigger, syncNow switch over**

In `app/.../ui/collections/CollectionsViewModel.kt`:

Add imports:
```kotlin
import com.komgareader.domain.usecase.VanishedCollection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
```

Fields + init (after `viewMode`):
```kotlin
private val _vanished = MutableStateFlow<List<VanishedCollection>>(emptyList())
val vanished: StateFlow<List<VanishedCollection>> = _vanished.asStateFlow()

private var autoSyncedOnce = false

init {
    // App start / server connect: fully synchronize once per VM lifetime (push + pull).
    syncOnceOnEnter()
}

/** One-time auto-sync on first becoming visible (recompositions do not cause a storm). */
fun syncOnceOnEnter() {
    if (autoSyncedOnce) return
    autoSyncedOnce = true
    fullSync()
}

/** Tab open: on non-E-ink additionally fully synchronize (battery saving on E-ink). */
fun syncOnTabOpen() = viewModelScope.launch {
    if (aggressiveSyncAllowed(settings.displayMode.first())) fullSync()
}

private fun fullSync() = viewModelScope.launch {
    _vanished.value = sync.fullSync()
}

/** "Delete here too": remove locally (server state stays as is — the collection is gone there). */
fun confirmVanishedDelete(ids: List<Long>) = viewModelScope.launch {
    ids.forEach { repo.delete(it) }
    _vanished.value = emptyList()
}

/** "Keep here": close the modal; the collection stays, the next push re-creates it on the server. */
fun dismissVanished() { _vanished.value = emptyList() }
```

Switch `syncNow` to bidirectional (replace the comment):
```kotlin
// User-initiated "sync now" = full bidirectional sync (push + pull).
fun syncNow(id: Long) = viewModelScope.launch {
    _vanished.value = sync.fullSync()
}
```

> `id` stays in the signature (call sites unchanged) but is no longer needed — the full sync covers all collections. If the compiler warns about the unused parameter: `@Suppress("UNUSED_PARAMETER")` is **not** needed here (Kotlin does not error on function parameters); keep the signature deliberately stable.

- [ ] **Step 6: Build + Tests**

Run: `./gradlew :app:testDebugUnitTest --tests "*SyncGatingTest*" :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/collections/SyncGating.kt app/src/test/kotlin/com/komgareader/app/ui/collections/SyncGatingTest.kt app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionsViewModel.kt
git commit -m "feat(collections): VM bidirectional fullSync + device-class-gated trigger + vanished flow"
```

---

## Task 6: Vanished-`EinkModal` + Auto-sync trigger in the Screen + i18n

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionsScreen.kt`

- [ ] **Step 1: Add i18n strings (de + en)**

In `app/.../i18n/Strings.kt` add the keys in the Strings interface/data class and fill them in **both** language implementations (follow the file's existing pattern — real umlaut characters):

Keys:
```kotlin
val collectionVanishedTitle: String        // DE: "Deleted on server"            EN: "Deleted on server"
val collectionVanishedBody: String         // DE: "These collections no longer exist on the server. Delete them here too?"  EN: "These collections no longer exist on the server. Delete them here too?"
val collectionVanishedDeleteHere: String   // DE: "Delete here too"             EN: "Delete here too"
val collectionVanishedKeepHere: String     // DE: "Keep here"                 EN: "Keep here"
```

- [ ] **Step 2: Auto-sync on entry + vanished modal in the screen**

In `app/.../ui/collections/CollectionsScreen.kt`:

Auto-sync on becoming visible — at the start of the screen composable (after obtaining the VM):
```kotlin
LaunchedEffect(Unit) { viewModel.syncOnceOnEnter() }
```
(`syncOnceOnEnter` is idempotent; additionally `viewModel.syncOnTabOpen()` can be hooked to the tab selection in `HomeScreen` — optional step, see Task 6a.)

Vanished modal — next to the existing dialogs (e.g. after the `deleting` block, before `syncInfoFor`):
```kotlin
val vanished by viewModel.vanished.collectAsState()
if (vanished.isNotEmpty()) {
    EinkModal(
        title = s.collectionVanishedTitle,
        onDismiss = { viewModel.dismissVanished() },
        confirmLabel = s.collectionVanishedDeleteHere,
        onConfirm = { viewModel.confirmVanishedDelete(vanished.map { it.collectionId }) },
        dismissLabel = s.collectionVanishedKeepHere,
    ) {
        Text(s.collectionVanishedBody, style = MaterialTheme.typography.bodyMedium)
        vanished.forEach { v ->
            Text("• ${v.name}", style = MaterialTheme.typography.bodyLarge)
        }
    }
}
```

ensure the imports: `androidx.compose.runtime.collectAsState`, `androidx.compose.runtime.getValue`, `androidx.compose.runtime.LaunchedEffect`, `com.komgareader.app.ui.components.EinkModal` (already in use).

- [ ] **Step 3: Build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL. (i18n has compile-time parity — a key missing in one language breaks the build here.)

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionsScreen.kt
git commit -m "feat(collections): vanished confirmation modal (EinkModal) + auto-sync on open + i18n"
```

### Task 6a (optional, LCD polish only): wire tab-open sync

**Files:** Modify `app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt:~261`

- [ ] At the spot where the Collections tab is selected, additionally call `collectionsVm.syncOnTabOpen()` (in a `LaunchedEffect(selectedTab)` block that only fires when switching **to** the Collections tab). On E-ink this is a no-op via `aggressiveSyncAllowed`. Build: `./gradlew :app:compileDebugKotlin`. Commit: `feat(collections): tab-open sync wired on LCD`.

---

## Task 7: Verification (build, lint, E2E against local test Komga)

**Files:** none (verification).

- [ ] **Step 1: Full build + all unit tests**

Run: `./gradlew :domain:test :source-komga:testDebugUnitTest :data:testDebugUnitTest :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL, all green.

- [ ] **Step 2: Pre-commit/Lint (if configured)**

Run: `./gradlew ktlintCheck detekt` (or the project's established tasks; otherwise skip).
Expected: no violations.

- [ ] **Step 3: E2E against the local test Komga (see `local-test-komga` memory)**

Manually/scripted against the Docker Komga:
1. **Discovery:** on the server, create a collection via `POST /api/v1/collections` that does not exist locally. Open the app (fresh) → Collections tab → the collection appears locally. **Proof:** screenshot.
2. **Push:** locally add a work to a collection → `GET /api/v1/collections/{id}` shows the new `seriesIds` member.
3. **Pull/LWW:** change the collection on the server (remove/add a member), `lastModifiedDate` becomes newer → in the app "Sync" → the local member list takes over the server state.
4. **Vanish:** delete the collection on the server → in the app "Sync" → `EinkModal` lists it → "Keep here" leaves it local, "Delete here too" removes it.

- [ ] **Step 4: Emulator verification `eink_test` (1264×1680@300)**

Start the app on the AVD, visually check steps 1 + 4 (modal matches the E-ink design language: flat, border, `AppIcons`, no animation).

- [ ] **Step 5: Update docs (docs-match-code)**

.claude/rules/architecture-seams.md` (seam A): note that `RemoteCollection` now carries `updatedAt` (UTC) and collections **synchronize bidirectionally** (push+pull, LWW, discovery, vanish modal). In the same commit as the feature completion.

```bash
git add .claude/rules/architecture-seams.md
git commit -m "docs(rules): seam A — RemoteCollection.updatedAt + bidirectional collections sync"
```

---

## Self-review notes (plan ↔ spec)

- **Spec coverage:** seam extension (T1), domain link (T2), planner incl. all five paths (T3), `fullSync` shell + discovery/pull/push execution (T4), device-class gating + triggers + vanished flow (T5), modal + i18n (T6), E2E (T7). Every spec section has a task.
- **`serverUpdatedAt`:** binding decision in T4 step 4 — `PullOverwrite` carries `serverUpdatedAt`; T3 is to be implemented accordingly (field + planner passes `match.updatedAt`). The `pullOverwrite` test in T3 checks the field as well.
- **Known limitation (clock drift):** documented in the spec; the LWW code compares UTC millis — no zone arithmetic. No open task.
- **Title on discovery:** members of a discovered collection temporarily carry `remoteId` as the title (RemoteCollection provides no titles). Deliberate, YAGNI — cover/title are resolved via `sourceId`+`remoteId` when browsing.
</content>
