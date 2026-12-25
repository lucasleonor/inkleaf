# User collections with server-agnostic partial sync — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The user creates named collections (whole series or individual books), collects hand-picked works and syncs them local-first / best-effort server-agnostically to the server (Komga `/collections` or `/readlists`), across sources via fan-out + merge.

**Architecture:** New *optional* seam-A capability `CollectionSyncSource` (additive like `ContainerSource`). An app collection is the canonical union across N sources; a `CollectionSyncManager` engine (imperative shell in `app`) groups members by `sourceId`, pushes the per-source subset for each sync-capable source (replace semantics), merges on pull. Offline-first via Room with `dirty`/status per source — same pattern as the existing reading-progress sync. Pure merge/grouping functions in `domain` (test-driven).

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, Room, Retrofit/OkHttp + kotlinx.serialization, JUnit + MockWebServer + Turbine (existing Test-Infra).

**Spec:** `docs/superpowers/specs/2026-06-09-user-collections-server-sync-design.md`

**Konventionen (mandatory):**
- test-driven: pure functions/mappers first red, then green. Domain/mappers without I/O.
- Source agnosticism: no `KomgaSource`/`*Provider` type in ViewModel/UI; resolution via `ActiveSource`.
- E-ink design language: `EinkModal`, `ChoiceRow`, `SettingsGroup`, `EinkInfoDialog`, `AppIcons.*`, hairline token; animation gated via `LocalDisplayBehavior`/`LocalEinkMode`.
- i18n: every visible text as a `Strings` key in DE **and** EN, real umlaut characters.
- Commit often (at least once per task).
- Migration: **no** destructive `ALTER … DEFAULT`; new tables via `CREATE TABLE`. Upgrade test on a real DB (no inMemory false-green) — see `memory/room-migration-destructive-pitfall.md`.

---

## File Structure

**New:**
- `domain/.../model/UserCollection.kt` — `CollectionKind`, `UserCollection`, `CollectionMember`, `SyncStatus`.
- `domain/.../source/CollectionSyncSource.kt` — seam-A capability + `RemoteCollection`.
- `domain/.../repository/CollectionRepository.kt` — repo interface.
- `domain/.../usecase/CollectionMerge.kt` — pure `groupBySource`/`mergeSubsets`/`deriveStatus`.
- `data/.../db/CollectionEntities.kt` — 3 Entities.
- `data/.../db/CollectionDao.kt` — DAO.
- `data/.../repository/RoomCollectionRepository.kt` — Impl.
- `source-komga/.../dto/CollectionDtos.kt` — DTOs (collection/readlist/me).
- `app/.../data/CollectionSyncManager.kt` — Fan-out/Merge-Engine.
- `app/.../ui/collections/CollectionsViewModel.kt`, `CollectionsScreen.kt`, `CollectionDetailScreen.kt`, `AddToCollectionSheet.kt`.

**Changed:**
- `source-api/.../source/MediaSource.kt` *(no — own file `CollectionSyncSource.kt` in the same package `com.komgareader.domain.source`)*. Note: the package physically lies in `source-api` **and** `domain`? → it lies in **`domain`** (model/interface) resp. **`source-api`** depending on the actual state. **Check:** `MediaSource.kt` lies in `source-api/src/main/kotlin/com/komgareader/domain/source/` → put the new interface file next to it.
- `source-komga/.../KomgaApi.kt` — collections/readlists/me-endpoints.
- `source-komga/.../KomgaSource.kt` — implemented `CollectionSyncSource`.
- `source-komga/.../KomgaMapper.kt` — `toRemoteCollection`.
- `data/.../db/AppDatabase.kt` — Entities + Version 13→14 + Migration.
- `data/.../di/DataModule.kt` — `CollectionRepository`-Binding.
- `app/.../data/ActiveSource.kt` — `collectionSource(sourceId)`-Grenze.
- `app/.../i18n/Strings.kt` — new keys.
- app navigation (groups region) — entry point "Collections".

---

## Phase A — domain foundation (pure, no server)

### Task 1: Domain model

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/UserCollection.kt`

- [ ] **Step 1: Create model**

```kotlin
package com.komgareader.domain.model

/** Granularity of a collection. SERIES → Komga /collections, BOOK → Komga /readlists. */
enum class CollectionKind { SERIES, BOOK }

/** Sync status of a collection relative to ONE source. */
enum class SyncStatus { SYNCED, DIRTY, LOCAL_ONLY, UNSUPPORTED, FORBIDDEN }

/** A member: a work (series or book) of a specific source. */
data class CollectionMember(
    val sourceId: Long,
    val remoteId: String,
    val title: String,
)

/**
 * Canonical, cross-source collection. Identity across sources = [name].
 * [members] is ordered; the app holds the canonical order.
 */
data class UserCollection(
    val id: Long,
    val name: String,
    val kind: CollectionKind,
    val members: List<CollectionMember>,
)
```

- [ ] **Step 2: Build**

Run: `./gradlew :domain:compileKotlin -q`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/model/UserCollection.kt
git commit -m "feat(domain): UserCollection model (kind, members, sync status)"
```

---

### Task 2: seam-A capability `CollectionSyncSource`

**Files:**
- Create: `source-api/src/main/kotlin/com/komgareader/domain/source/CollectionSyncSource.kt`

> Put the file in the same directory as `MediaSource.kt` (`find . -name MediaSource.kt -path '*/main/*'` confirms the path).

- [ ] **Step 1: Interface create**

```kotlin
package com.komgareader.domain.source

import com.komgareader.domain.model.CollectionKind

/** A server-held collection/read-list (within ONE source). */
data class RemoteCollection(
    val remoteId: String,
    val name: String,
    val memberRemoteIds: List<String>,
)

/**
 * Optional capability (seam A): a source can write user collections server-side.
 * Sources without a write path (OPDS, Stub) do **not** implement this → the UI keeps their
 * members purely local. [kind] selects the endpoint family in the impl (Komga: collections vs
 * readlists). Membership is set via the full list (replace semantics).
 */
interface CollectionSyncSource : MediaSource {
    /** May this session really write? (Komga: role ADMIN). If false, read-only/local only. */
    suspend fun canWriteCollections(): Boolean
    suspend fun listCollections(kind: CollectionKind): List<RemoteCollection>
    suspend fun createCollection(kind: CollectionKind, name: String, memberRemoteIds: List<String>): RemoteCollection
    suspend fun updateCollection(kind: CollectionKind, remoteId: String, name: String, memberRemoteIds: List<String>)
    suspend fun deleteCollection(kind: CollectionKind, remoteId: String)
}
```

- [ ] **Step 2: Build**

Run: `./gradlew :source-api:compileKotlin -q`
Expected: BUILD SUCCESSFUL (source-api depends on domain — `CollectionKind` is visible)

- [ ] **Step 3: Commit**

```bash
git add source-api/src/main/kotlin/com/komgareader/domain/source/CollectionSyncSource.kt
git commit -m "feat(source-api): CollectionSyncSource-Capability (seam A, additive)"
```

---

### Task 3: Pure Merge-/Status-functions (test-driven)

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/usecase/CollectionMerge.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/usecase/CollectionMergeTest.kt`

- [ ] **Step 1: Failing test**

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.CollectionMember
import com.komgareader.domain.model.SyncStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class CollectionMergeTest {

    private fun m(source: Long, remote: String) = CollectionMember(source, remote, "T-$remote")

    @Test
    fun `groupBySource splits members by sourceId preserving order`() {
        val members = listOf(m(1, "a"), m(2, "b"), m(1, "c"))
        val grouped = groupBySource(members)
        assertEquals(listOf("a", "c"), grouped.getValue(1).map { it.remoteId })
        assertEquals(listOf("b"), grouped.getValue(2).map { it.remoteId })
    }

    @Test
    fun `mergeSubsets keeps canonical order, appends new remote members, drops removed`() {
        val canonical = listOf(m(1, "a"), m(2, "b"), m(1, "c"))
        // Source 1 now reports a, c (unchanged) + d (new); source 2 reports empty (b removed).
        val perSource = mapOf(
            1L to listOf("a", "c", "d"),
            2L to emptyList(),
        )
        val merged = mergeSubsets(canonical, perSource, titleFor = { _, r -> "srv-$r" })
        // a, c stay in canonical order; b gone (source 2 empty); d appended at the end.
        assertEquals(listOf("a" to 1L, "c" to 1L, "d" to 1L), merged.map { it.remoteId to it.sourceId })
        assertEquals("srv-d", merged.first { it.remoteId == "d" }.title)
    }

    @Test
    fun `mergeSubsets leaves members of non-syncable sources untouched`() {
        val canonical = listOf(m(9, "opds1"), m(1, "a"))
        // Only source 1 is sync-capable (in the map). Source 9 is missing → its members stay.
        val merged = mergeSubsets(canonical, mapOf(1L to listOf("a")), titleFor = { _, r -> r })
        assertEquals(listOf("opds1" to 9L, "a" to 1L), merged.map { it.remoteId to it.sourceId })
    }

    @Test
    fun `deriveStatus maps capability and dirty flag`() {
        assertEquals(SyncStatus.UNSUPPORTED, deriveStatus(syncable = false, canWrite = false, dirty = true))
        assertEquals(SyncStatus.FORBIDDEN, deriveStatus(syncable = true, canWrite = false, dirty = true))
        assertEquals(SyncStatus.DIRTY, deriveStatus(syncable = true, canWrite = true, dirty = true))
        assertEquals(SyncStatus.SYNCED, deriveStatus(syncable = true, canWrite = true, dirty = false))
    }
}
```

- [ ] **Step 2: Run — verify fails**

Run: `./gradlew :domain:test --tests '*CollectionMergeTest*' -q`
Expected: FAIL (unresolved `groupBySource`/`mergeSubsets`/`deriveStatus`)

- [ ] **Step 3: Implement**

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.CollectionMember
import com.komgareader.domain.model.SyncStatus

/** Group members by source, preserving order per source. */
fun groupBySource(members: List<CollectionMember>): Map<Long, List<CollectionMember>> =
    members.groupBy { it.sourceId }

/**
 * Merge: reconcile the canonical app list with the subsets reported by the sync-capable sources.
 * - Members of a source that appears in the map are filtered to its reported remoteIds
 *   (removed ones disappear), in canonical order.
 * - New remoteIds of a source (in the map, but not canonical) are appended at the end.
 * - Members of sources that are NOT in the map (not sync-capable) remain untouched.
 */
fun mergeSubsets(
    canonical: List<CollectionMember>,
    perSourceRemoteIds: Map<Long, List<String>>,
    titleFor: (sourceId: Long, remoteId: String) -> String,
): List<CollectionMember> {
    val result = mutableListOf<CollectionMember>()
    val seen = mutableSetOf<Pair<Long, String>>()
    for (member in canonical) {
        val reported = perSourceRemoteIds[member.sourceId]
        if (reported == null) {
            // Source not sync-capable → member stays.
            result += member
            seen += member.sourceId to member.remoteId
        } else if (member.remoteId in reported) {
            result += member
            seen += member.sourceId to member.remoteId
        }
        // otherwise: removed on the server → dropped.
    }
    // Append new server members at the end.
    for ((sourceId, remoteIds) in perSourceRemoteIds) {
        for (remoteId in remoteIds) {
            if ((sourceId to remoteId) !in seen) {
                result += CollectionMember(sourceId, remoteId, titleFor(sourceId, remoteId))
                seen += sourceId to remoteId
            }
        }
    }
    return result
}

/** Derive per-source status from capability + dirty. */
fun deriveStatus(syncable: Boolean, canWrite: Boolean, dirty: Boolean): SyncStatus = when {
    !syncable -> SyncStatus.UNSUPPORTED
    !canWrite -> SyncStatus.FORBIDDEN
    dirty -> SyncStatus.DIRTY
    else -> SyncStatus.SYNCED
}
```

- [ ] **Step 4: Run — verify passes**

Run: `./gradlew :domain:test --tests '*CollectionMergeTest*' -q`
Expected: PASS (4 Tests)

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/usecase/CollectionMerge.kt domain/src/test/kotlin/com/komgareader/domain/usecase/CollectionMergeTest.kt
git commit -m "feat(domain): pure groupBySource/mergeSubsets/deriveStatus + Tests"
```

---

### Task 4: Repository-Interface

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/repository/CollectionRepository.kt`

- [ ] **Step 1: Interface**

```kotlin
package com.komgareader.domain.repository

import com.komgareader.domain.model.CollectionKind
import com.komgareader.domain.model.CollectionMember
import com.komgareader.domain.model.SyncStatus
import com.komgareader.domain.model.UserCollection
import kotlinx.coroutines.flow.Flow

/** Per-source sync link of a collection (app-side truth about the sync state). */
data class CollectionSyncLink(
    val collectionId: Long,
    val sourceId: Long,
    val remoteCollectionId: String?,
    val status: SyncStatus,
    val dirty: Boolean,
)

interface CollectionRepository {
    val collections: Flow<List<UserCollection>>
    fun syncLinks(collectionId: Long): Flow<List<CollectionSyncLink>>

    suspend fun create(name: String, kind: CollectionKind): Long
    suspend fun rename(collectionId: Long, name: String)
    suspend fun delete(collectionId: Long)

    /** Sets the ordered member list (canonical) + marks affected sources dirty. */
    suspend fun setMembers(collectionId: Long, members: List<CollectionMember>)
    suspend fun addMember(collectionId: Long, member: CollectionMember)
    suspend fun removeMember(collectionId: Long, sourceId: Long, remoteId: String)

    /** Sync engine writes the result back. */
    suspend fun updateSyncLink(link: CollectionSyncLink)
    suspend fun get(collectionId: Long): UserCollection?
}
```

- [ ] **Step 2: Build**

Run: `./gradlew :domain:compileKotlin -q`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/repository/CollectionRepository.kt
git commit -m "feat(domain): CollectionRepository-Interface + CollectionSyncLink"
```

---

## Phase B — persistence (Room)

### Task 5: Room entities + DAO

**Files:**
- Create: `data/src/main/kotlin/com/komgareader/data/db/CollectionEntities.kt`
- Create: `data/src/main/kotlin/com/komgareader/data/db/CollectionDao.kt`

- [ ] **Step 1: Entities**

```kotlin
package com.komgareader.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: String,                       // CollectionKind.name
)

@Entity(
    tableName = "collection_members",
    indices = [Index("collectionId")],
)
data class CollectionMemberEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val collectionId: Long,
    val sourceId: Long,
    val remoteId: String,
    val title: String,
    val position: Int,
)

@Entity(
    tableName = "collection_sync_links",
    primaryKeys = ["collectionId", "sourceId"],
)
data class CollectionSyncLinkEntity(
    val collectionId: Long,
    val sourceId: Long,
    val remoteCollectionId: String?,
    val status: String,                     // SyncStatus.name
    val dirty: Boolean,
    val updatedAt: Long,
)
```

- [ ] **Step 2: DAO**

```kotlin
package com.komgareader.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface CollectionDao {
    @Query("SELECT * FROM collections ORDER BY id ASC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collection_members ORDER BY collectionId ASC, position ASC")
    fun observeMembers(): Flow<List<CollectionMemberEntity>>

    @Query("SELECT * FROM collection_sync_links WHERE collectionId = :collectionId")
    fun observeLinks(collectionId: Long): Flow<List<CollectionSyncLinkEntity>>

    @Query("SELECT * FROM collections WHERE id = :id")
    suspend fun getCollection(id: Long): CollectionEntity?

    @Query("SELECT * FROM collection_members WHERE collectionId = :id ORDER BY position ASC")
    suspend fun getMembers(id: Long): List<CollectionMemberEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCollection(entity: CollectionEntity): Long

    @Query("UPDATE collections SET name = :name WHERE id = :id")
    suspend fun renameCollection(id: Long, name: String)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun deleteCollection(id: Long)

    @Query("DELETE FROM collection_members WHERE collectionId = :id")
    suspend fun clearMembers(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMembers(members: List<CollectionMemberEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLink(link: CollectionSyncLinkEntity)

    @Query("DELETE FROM collection_sync_links WHERE collectionId = :id")
    suspend fun clearLinks(id: Long)

    /** members atomically replaced (canonical order via position). */
    @Transaction
    suspend fun replaceMembers(collectionId: Long, members: List<CollectionMemberEntity>) {
        clearMembers(collectionId)
        insertMembers(members)
    }
}
```

- [ ] **Step 3: Build**

Run: `./gradlew :data:compileKotlin -q`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/db/CollectionEntities.kt data/src/main/kotlin/com/komgareader/data/db/CollectionDao.kt
git commit -m "feat(data): Room entities + DAO for collections"
```

---

### Task 6: Register AppDatabase + migration 13→14 (with upgrade test)

**Files:**
- Modify: `data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt`
- Test: `data/src/androidTest/kotlin/com/komgareader/data/db/CollectionMigrationTest.kt` *(if androidTest is missing: `data/src/test/...` with a Robolectric migration helper analogous to existing migration tests — check `find data -name '*MigrationTest*'` and follow the pattern established there)*

- [ ] **Step 1: Migration + registration**

In `AppDatabase.kt`: add the 3 new entities to the `entities` list, `version = 13` → `version = 14`, add `abstract fun collectionDao(): CollectionDao`, and append to the migrations block (where `MIGRATION_4_5` etc. live):

```kotlin
/** v13 → v14: collections (user-curated work lists) + members + sync links. */
val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `collections` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `kind` TEXT NOT NULL
            )""",
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `collection_members` (
                `rowId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `collectionId` INTEGER NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `remoteId` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `position` INTEGER NOT NULL
            )""",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_collection_members_collectionId` ON `collection_members` (`collectionId`)",
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `collection_sync_links` (
                `collectionId` INTEGER NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `remoteCollectionId` TEXT,
                `status` TEXT NOT NULL,
                `dirty` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`collectionId`, `sourceId`)
            )""",
        )
    }
}
```

> Then register `MIGRATION_13_14` where the DB is built (`Room.databaseBuilder(...).addMigrations(...)` in `DataModule.kt` — the existing `MIGRATION_*` as template; **never** `fallbackToDestructiveMigration`).

- [ ] **Step 2: Migration test (real DB, no inMemory)**

Follow the migration-test pattern established in the repo (`find data -name '*Migration*Test*'`). Minimal: open an old DB at v13, apply `MIGRATION_13_14`, check that `collections`/`collection_members`/`collection_sync_links` exist and an insert into `collections` works.

```kotlin
// Sketch (adapt to the existing MigrationTestHelper pattern):
@Test
fun migrate13To14_createsCollectionTables() {
    helper.createDatabase(TEST_DB, 13).close()
    val db = helper.runMigrationsAndValidate(TEST_DB, 14, true, MIGRATION_13_14)
    db.execSQL("INSERT INTO collections (name, kind) VALUES ('X', 'SERIES')")
    val c = db.query("SELECT COUNT(*) FROM collections")
    c.moveToFirst(); assertEquals(1, c.getInt(0))
}
```

- [ ] **Step 3: Run**

Run: `./gradlew :data:test --tests '*CollectionMigration*' -q` (or `:data:connectedAndroidTest` if androidTest)
Expected: PASS

- [ ] **Step 4: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt data/src/main/kotlin/com/komgareader/data/di/DataModule.kt data/src/*/kotlin/com/komgareader/data/db/CollectionMigrationTest.kt
git commit -m "feat(data): DB v14 + migration 13->14 for collections (upgrade test)"
```

---

### Task 7: RoomCollectionRepository + DI

**Files:**
- Create: `data/src/main/kotlin/com/komgareader/data/repository/RoomCollectionRepository.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/di/DataModule.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/repository/RoomCollectionRepositoryTest.kt`

- [ ] **Step 1: Failing test (in-memory DB for repo behavior — NOT for migration)**

```kotlin
package com.komgareader.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.komgareader.data.db.AppDatabase
import com.komgareader.domain.model.CollectionKind
import com.komgareader.domain.model.CollectionMember
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RoomCollectionRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: RoomCollectionRepository

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = RoomCollectionRepository(db.collectionDao())
    }
    @After fun tear() = db.close()

    @Test fun `create then setMembers yields ordered canonical collection`() = runBlocking {
        val id = repo.create("Reading now", CollectionKind.SERIES)
        repo.setMembers(id, listOf(CollectionMember(1, "a", "A"), CollectionMember(2, "b", "B")))
        val c = repo.collections.first().single()
        assertEquals("Reading now", c.name)
        assertEquals(listOf("a", "b"), c.members.map { it.remoteId })
        // Both sources were marked dirty.
        val links = repo.syncLinks(id).first().associateBy { it.sourceId }
        assertEquals(true, links.getValue(1).dirty)
        assertEquals(true, links.getValue(2).dirty)
    }
}
```

- [ ] **Step 2: Run — fails**

Run: `./gradlew :data:test --tests '*RoomCollectionRepositoryTest*' -q`
Expected: FAIL (RoomCollectionRepository missing)

- [ ] **Step 3: Implement**

```kotlin
package com.komgareader.data.repository

import com.komgareader.data.db.CollectionDao
import com.komgareader.data.db.CollectionEntity
import com.komgareader.data.db.CollectionMemberEntity
import com.komgareader.data.db.CollectionSyncLinkEntity
import com.komgareader.domain.model.CollectionKind
import com.komgareader.domain.model.CollectionMember
import com.komgareader.domain.model.SyncStatus
import com.komgareader.domain.model.UserCollection
import com.komgareader.domain.repository.CollectionRepository
import com.komgareader.domain.repository.CollectionSyncLink
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class RoomCollectionRepository(private val dao: CollectionDao) : CollectionRepository {

    override val collections: Flow<List<UserCollection>> =
        combine(dao.observeCollections(), dao.observeMembers()) { cols, members ->
            val byCol = members.groupBy { it.collectionId }
            cols.map { c ->
                UserCollection(
                    id = c.id,
                    name = c.name,
                    kind = CollectionKind.valueOf(c.kind),
                    members = byCol[c.id].orEmpty().sortedBy { it.position }
                        .map { CollectionMember(it.sourceId, it.remoteId, it.title) },
                )
            }
        }

    override fun syncLinks(collectionId: Long): Flow<List<CollectionSyncLink>> =
        dao.observeLinks(collectionId).map { rows -> rows.map(::toLink) }

    override suspend fun create(name: String, kind: CollectionKind): Long =
        dao.insertCollection(CollectionEntity(name = name, kind = kind.name))

    override suspend fun rename(collectionId: Long, name: String) = dao.renameCollection(collectionId, name)

    override suspend fun delete(collectionId: Long) = dao.deleteCollection(collectionId)

    override suspend fun setMembers(collectionId: Long, members: List<CollectionMember>) {
        dao.replaceMembers(
            collectionId,
            members.mapIndexed { i, m ->
                CollectionMemberEntity(
                    collectionId = collectionId, sourceId = m.sourceId,
                    remoteId = m.remoteId, title = m.title, position = i,
                )
            },
        )
        // Mark all affected sources dirty (status DIRTY until the engine resolves them).
        members.map { it.sourceId }.toSet().forEach { sourceId ->
            dao.upsertLink(
                CollectionSyncLinkEntity(
                    collectionId = collectionId, sourceId = sourceId,
                    remoteCollectionId = existingRemoteId(collectionId, sourceId),
                    status = SyncStatus.DIRTY.name, dirty = true, updatedAt = nowMillis(),
                ),
            )
        }
    }

    override suspend fun addMember(collectionId: Long, member: CollectionMember) {
        val current = currentMembers(collectionId)
        if (current.any { it.sourceId == member.sourceId && it.remoteId == member.remoteId }) return
        setMembers(collectionId, current + member)
    }

    override suspend fun removeMember(collectionId: Long, sourceId: Long, remoteId: String) {
        val current = currentMembers(collectionId)
        setMembers(collectionId, current.filterNot { it.sourceId == sourceId && it.remoteId == remoteId })
    }

    override suspend fun updateSyncLink(link: CollectionSyncLink) {
        dao.upsertLink(
            CollectionSyncLinkEntity(
                collectionId = link.collectionId, sourceId = link.sourceId,
                remoteCollectionId = link.remoteCollectionId,
                status = link.status.name, dirty = link.dirty, updatedAt = nowMillis(),
            ),
        )
    }

    override suspend fun get(collectionId: Long): UserCollection? {
        val c = dao.getCollection(collectionId) ?: return null
        return UserCollection(
            id = c.id, name = c.name, kind = CollectionKind.valueOf(c.kind),
            members = dao.getMembers(collectionId).map { CollectionMember(it.sourceId, it.remoteId, it.title) },
        )
    }

    private suspend fun currentMembers(collectionId: Long): List<CollectionMember> =
        dao.getMembers(collectionId).map { CollectionMember(it.sourceId, it.remoteId, it.title) }

    private suspend fun existingRemoteId(collectionId: Long, sourceId: Long): String? = null // engine sets it.

    private fun toLink(e: CollectionSyncLinkEntity) = CollectionSyncLink(
        collectionId = e.collectionId, sourceId = e.sourceId,
        remoteCollectionId = e.remoteCollectionId, status = SyncStatus.valueOf(e.status), dirty = e.dirty,
    )

    private fun nowMillis(): Long = System.currentTimeMillis()
}
```

- [ ] **Step 4: DI-Binding**

In `DataModule.kt` analogous to the existing `ShelfRepository` provider:

```kotlin
@Provides @Singleton
fun provideCollectionRepository(db: AppDatabase): CollectionRepository =
    RoomCollectionRepository(db.collectionDao())
```

- [ ] **Step 5: Run — passes**

Run: `./gradlew :data:test --tests '*RoomCollectionRepositoryTest*' -q`
Expected: PASS

- [ ] **Step 6: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/repository/RoomCollectionRepository.kt data/src/main/kotlin/com/komgareader/data/di/DataModule.kt data/src/test/kotlin/com/komgareader/data/repository/RoomCollectionRepositoryTest.kt
git commit -m "feat(data): RoomCollectionRepository + DI + Test"
```

---

## Phase C — Komga impl (SERIES first, BOOK included right away)

### Task 8: Komga-DTOs + API endpoints

**Files:**
- Create: `source-komga/src/main/kotlin/com/komgareader/source/komga/dto/CollectionDtos.kt`
- Modify: `source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaApi.kt`

- [ ] **Step 1: DTOs**

```kotlin
package com.komgareader.source.komga.dto

import kotlinx.serialization.Serializable

@Serializable
data class CollectionDto(
    val id: String,
    val name: String,
    val ordered: Boolean = false,
    val seriesIds: List<String> = emptyList(),
)

@Serializable
data class CollectionCreationDto(
    val name: String,
    val ordered: Boolean = true,
    val seriesIds: List<String>,
)

@Serializable
data class CollectionUpdateDto(
    val name: String? = null,
    val ordered: Boolean? = null,
    val seriesIds: List<String>? = null,
)

@Serializable
data class ReadListDto(
    val id: String,
    val name: String,
    val summary: String = "",
    val ordered: Boolean = true,
    val bookIds: List<String> = emptyList(),
)

@Serializable
data class ReadListCreationDto(
    val name: String,
    val summary: String = "",
    val ordered: Boolean = true,
    val bookIds: List<String>,
)

@Serializable
data class ReadListUpdateDto(
    val name: String? = null,
    val summary: String? = null,
    val ordered: Boolean? = null,
    val bookIds: List<String>? = null,
)

/** Excerpt from GET /users/me — only the roles for the write capability. */
@Serializable
data class KomgaUserDto(val roles: List<String> = emptyList())
```

- [ ] **Step 2: Add API endpoints**

In `KomgaApi.kt` add imports for `Body`/`POST`/`PUT` (`retrofit2.http.POST`, `retrofit2.http.PATCH` is present) and add methods:

```kotlin
    @GET("users/me")
    suspend fun getMe(): KomgaUserDto

    @GET("collections")
    suspend fun listCollections(
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 500,
    ): KomgaPage<CollectionDto>

    @POST("collections")
    suspend fun createCollection(@Body body: CollectionCreationDto): CollectionDto

    @PATCH("collections/{id}")
    suspend fun updateCollection(@Path("id") id: String, @Body body: CollectionUpdateDto)

    @DELETE("collections/{id}")
    suspend fun deleteCollection(@Path("id") id: String)

    @GET("readlists")
    suspend fun listReadLists(
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 500,
    ): KomgaPage<ReadListDto>

    @POST("readlists")
    suspend fun createReadList(@Body body: ReadListCreationDto): ReadListDto

    @PATCH("readlists/{id}")
    suspend fun updateReadList(@Path("id") id: String, @Body body: ReadListUpdateDto)

    @DELETE("readlists/{id}")
    suspend fun deleteReadList(@Path("id") id: String)
```

Add imports at the top of `KomgaApi.kt`:
```kotlin
import com.komgareader.source.komga.dto.CollectionCreationDto
import com.komgareader.source.komga.dto.CollectionDto
import com.komgareader.source.komga.dto.CollectionUpdateDto
import com.komgareader.source.komga.dto.KomgaUserDto
import com.komgareader.source.komga.dto.ReadListCreationDto
import com.komgareader.source.komga.dto.ReadListDto
import com.komgareader.source.komga.dto.ReadListUpdateDto
import retrofit2.http.POST
```

- [ ] **Step 3: Build**

Run: `./gradlew :source-komga:compileKotlin -q`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Commit**

```bash
git add source-komga/src/main/kotlin/com/komgareader/source/komga/dto/CollectionDtos.kt source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaApi.kt
git commit -m "feat(source-komga): collections/readlists/me DTOs + endpoints"
```

---

### Task 9: KomgaSource implemented CollectionSyncSource (contract test)

**Files:**
- Modify: `source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaSource.kt`
- Test: `source-komga/src/test/kotlin/com/komgareader/source/komga/KomgaCollectionSyncTest.kt`

- [ ] **Step 1: Failing contract test (MockWebServer pattern like existing source-komga tests)**

> Check an existing `source-komga` test to copy the Retrofit/Json/MockWebServer setup exactly (`find source-komga/src/test -name '*.kt'`).

```kotlin
package com.komgareader.source.komga

import com.komgareader.domain.model.CollectionKind
import com.komgareader.domain.source.CollectionSyncSource
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class KomgaCollectionSyncTest {
    private lateinit var server: MockWebServer
    private lateinit var source: CollectionSyncSource

    @Before fun setup() {
        server = MockWebServer(); server.start()
        // Build KomgaSource against server.url("/api/v1/") — use the existing
        // KomgaSource-Konstruktionsmuster (KomgaApi via Retrofit + KomgaMapper).
        source = buildKomgaSource(server.url("/api/v1/").toString(), id = 7, name = "K") as CollectionSyncSource
    }
    @After fun tear() = server.shutdown()

    @Test fun `canWriteCollections true when role ADMIN`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"roles":["ADMIN","USER"]}"""))
        assertTrue(source.canWriteCollections())
    }

    @Test fun `createCollection posts ordered seriesIds and returns remote id`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"id":"col1","name":"X","ordered":true,"seriesIds":["a","b"]}"""))
        val remote = source.createCollection(CollectionKind.SERIES, "X", listOf("a", "b"))
        assertEquals("col1", remote.remoteId)
        val req = server.takeRequest()
        assertEquals("POST /api/v1/collections", "${req.method} ${req.path}")
        assertTrue(req.body.readUtf8().contains("\"seriesIds\":[\"a\",\"b\"]"))
    }

    @Test fun `createCollection BOOK kind hits readlists`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"id":"rl1","name":"X","ordered":true,"bookIds":["a"]}"""))
        val remote = source.createCollection(CollectionKind.BOOK, "X", listOf("a"))
        assertEquals("rl1", remote.remoteId)
        assertEquals("POST /api/v1/readlists", server.takeRequest().let { "${it.method} ${it.path}" })
    }
}
```

> `buildKomgaSource(...)` is a test helper you write following the existing `source-komga` construction pattern (or reuse the existing helper if one exists).

- [ ] **Step 2: Run — fails**

Run: `./gradlew :source-komga:test --tests '*KomgaCollectionSyncTest*' -q`
Expected: FAIL (KomgaSource does not implement CollectionSyncSource yet)

- [ ] **Step 3: Implement — `KomgaSource` extend**

`class KomgaSource ... : BrowsableSource, SyncingSource, ContainerSource, CollectionSyncSource {` plus methods + import (`com.komgareader.domain.model.CollectionKind`, `com.komgareader.domain.source.CollectionSyncSource`, `com.komgareader.domain.source.RemoteCollection`, DTOs):

```kotlin
    override suspend fun canWriteCollections(): Boolean =
        runCatching { api.getMe().roles.contains("ADMIN") }.getOrDefault(false)

    override suspend fun listCollections(kind: CollectionKind): List<RemoteCollection> = when (kind) {
        CollectionKind.SERIES -> api.listCollections().content.map(mapper::toRemoteCollection)
        CollectionKind.BOOK -> api.listReadLists().content.map(mapper::toRemoteCollection)
    }

    override suspend fun createCollection(kind: CollectionKind, name: String, memberRemoteIds: List<String>): RemoteCollection =
        when (kind) {
            CollectionKind.SERIES ->
                mapper.toRemoteCollection(api.createCollection(CollectionCreationDto(name = name, seriesIds = memberRemoteIds)))
            CollectionKind.BOOK ->
                mapper.toRemoteCollection(api.createReadList(ReadListCreationDto(name = name, bookIds = memberRemoteIds)))
        }

    override suspend fun updateCollection(kind: CollectionKind, remoteId: String, name: String, memberRemoteIds: List<String>) {
        when (kind) {
            CollectionKind.SERIES -> api.updateCollection(remoteId, CollectionUpdateDto(name = name, seriesIds = memberRemoteIds))
            CollectionKind.BOOK -> api.updateReadList(remoteId, ReadListUpdateDto(name = name, bookIds = memberRemoteIds))
        }
    }

    override suspend fun deleteCollection(kind: CollectionKind, remoteId: String) {
        when (kind) {
            CollectionKind.SERIES -> api.deleteCollection(remoteId)
            CollectionKind.BOOK -> api.deleteReadList(remoteId)
        }
    }
```

- [ ] **Step 4: Mapper-methods (`KomgaMapper.kt`)**

```kotlin
    fun toRemoteCollection(dto: com.komgareader.source.komga.dto.CollectionDto) =
        com.komgareader.domain.source.RemoteCollection(dto.id, dto.name, dto.seriesIds)

    fun toRemoteCollection(dto: com.komgareader.source.komga.dto.ReadListDto) =
        com.komgareader.domain.source.RemoteCollection(dto.id, dto.name, dto.bookIds)
```

- [ ] **Step 5: Run — passes**

Run: `./gradlew :source-komga:test --tests '*KomgaCollectionSyncTest*' -q`
Expected: PASS

- [ ] **Step 6: Commit**

```bash
git add source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaSource.kt source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaMapper.kt source-komga/src/test/kotlin/com/komgareader/source/komga/KomgaCollectionSyncTest.kt
git commit -m "feat(source-komga): KomgaSource implemented CollectionSyncSource (+contract test)"
```

---

## Phase D — sync engine (app, imperative Shell)

### Task 10: `ActiveSource.collectionSource(sourceId)`-Grenze

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/data/ActiveSource.kt`

- [ ] **Step 1: Add method** (agnostic boundary — no Komga type leaks out)

```kotlin
import com.komgareader.domain.source.CollectionSyncSource
// ...
    /** Source as a write capability, or null if it cannot write collections. */
    open suspend fun collectionSource(sourceId: Long): CollectionSyncSource? {
        syncAll()
        return sources.get(sourceId) as? CollectionSyncSource
    }
```

- [ ] **Step 2: Build**

Run: `./gradlew :app:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/data/ActiveSource.kt
git commit -m "feat(app): ActiveSource.collectionSource — source-agnostic write boundary"
```

---

### Task 11: `CollectionSyncManager` (fan-out + merge + name adoption) — test-driven with fake source

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/data/CollectionSyncManager.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/data/CollectionSyncManagerTest.kt`

- [ ] **Step 1: Failing test (Fake `ActiveSource` + Fake `CollectionRepository`)**

```kotlin
package com.komgareader.app.data

import com.komgareader.domain.model.CollectionKind
import com.komgareader.domain.model.CollectionMember
import com.komgareader.domain.model.SyncStatus
import com.komgareader.domain.model.UserCollection
import com.komgareader.domain.source.CollectionSyncSource
import com.komgareader.domain.source.RemoteCollection
import com.komgareader.domain.source.SourceKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CollectionSyncManagerTest {

    private class FakeSource(
        override val id: Long, private val canWrite: Boolean,
        val existing: MutableList<RemoteCollection> = mutableListOf(),
    ) : CollectionSyncSource {
        override val name = "fake$id"; override val kind = SourceKind.KOMGA
        var lastCreate: Pair<String, List<String>>? = null
        var lastUpdate: Triple<String, String, List<String>>? = null
        override suspend fun canWriteCollections() = canWrite
        override suspend fun listCollections(kind: CollectionKind) = existing.toList()
        override suspend fun createCollection(kind: CollectionKind, name: String, memberRemoteIds: List<String>): RemoteCollection {
            lastCreate = name to memberRemoteIds
            val rc = RemoteCollection("remote-$name-$id", name, memberRemoteIds); existing += rc; return rc
        }
        override suspend fun updateCollection(kind: CollectionKind, remoteId: String, name: String, memberRemoteIds: List<String>) {
            lastUpdate = Triple(remoteId, name, memberRemoteIds)
        }
        override suspend fun deleteCollection(kind: CollectionKind, remoteId: String) { existing.removeAll { it.remoteId == remoteId } }
    }

    @Test fun `push creates per-source collection with that source subset`() = runBlocking {
        val s1 = FakeSource(1, canWrite = true)
        val s2 = FakeSource(2, canWrite = true)
        val repo = FakeCollectionRepo()
        val mgr = CollectionSyncManager(repo, resolver = { id -> mapOf(1L to s1, 2L to s2)[id] })
        val col = UserCollection(
            id = 10, name = "Mix", kind = CollectionKind.SERIES,
            members = listOf(CollectionMember(1, "a", "A"), CollectionMember(2, "b", "B"), CollectionMember(1, "c", "C")),
        )
        mgr.push(col)
        assertEquals("a,c" to true, (s1.lastCreate!!.second.joinToString(",")) to (s1.lastCreate!!.first == "Mix"))
        assertEquals(listOf("b"), s2.lastCreate!!.second)
        assertEquals(SyncStatus.SYNCED, repo.links.getValue(1).status)
        assertEquals(SyncStatus.SYNCED, repo.links.getValue(2).status)
    }

    @Test fun `push adopts existing remote collection by name instead of creating`() = runBlocking {
        val s1 = FakeSource(1, canWrite = true, existing = mutableListOf(RemoteCollection("pre1", "Mix", listOf("x"))))
        val repo = FakeCollectionRepo()
        val mgr = CollectionSyncManager(repo, resolver = { s1 })
        val col = UserCollection(10, "Mix", CollectionKind.SERIES, listOf(CollectionMember(1, "a", "A")))
        mgr.push(col)
        // adopted pre1 → update instead of create
        assertEquals(null, s1.lastCreate)
        assertEquals("pre1", s1.lastUpdate!!.first)
        assertEquals(listOf("a"), s1.lastUpdate!!.third)
    }

    @Test fun `push marks non-writable source FORBIDDEN, keeps local`() = runBlocking {
        val s1 = FakeSource(1, canWrite = false)
        val repo = FakeCollectionRepo()
        val mgr = CollectionSyncManager(repo, resolver = { s1 })
        mgr.push(UserCollection(10, "X", CollectionKind.SERIES, listOf(CollectionMember(1, "a", "A"))))
        assertEquals(SyncStatus.FORBIDDEN, repo.links.getValue(1).status)
        assertEquals(null, s1.lastCreate)
    }

    @Test fun `push marks unsupported source (no CollectionSyncSource) UNSUPPORTED`() = runBlocking {
        val repo = FakeCollectionRepo()
        val mgr = CollectionSyncManager(repo, resolver = { null })  // e.g. OPDS
        mgr.push(UserCollection(10, "X", CollectionKind.SERIES, listOf(CollectionMember(5, "o", "O"))))
        assertEquals(SyncStatus.UNSUPPORTED, repo.links.getValue(5).status)
    }
}
```

> `FakeCollectionRepo` is a minimal in-memory implementation of `CollectionRepository` that writes `updateSyncLink` into a `val links: MutableMap<Long, CollectionSyncLink>` (key = sourceId) and holds `setMembers`/`get` trivially. Write it in the test file.

- [ ] **Step 2: Run — fails**

Run: `./gradlew :app:testDebugUnitTest --tests '*CollectionSyncManagerTest*' -q`
Expected: FAIL (CollectionSyncManager missing)

- [ ] **Step 3: Implement**

```kotlin
package com.komgareader.app.data

import com.komgareader.domain.model.SyncStatus
import com.komgareader.domain.model.UserCollection
import com.komgareader.domain.repository.CollectionRepository
import com.komgareader.domain.repository.CollectionSyncLink
import com.komgareader.domain.source.CollectionSyncSource
import com.komgareader.domain.usecase.groupBySource
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrates the server-agnostic part-sync of a collection: per source the subset
 * (replace semantics) upsert, write the per-source status into the repository link. Holds
 * NO HTTP details (those live in the source impl); source resolution via [resolver]
 * (in Prod = ActiveSource::collectionSource).
 */
@Singleton
class CollectionSyncManager(
    private val repo: CollectionRepository,
    private val resolver: suspend (sourceId: Long) -> CollectionSyncSource?,
) {
    @Inject constructor(repo: CollectionRepository, active: com.komgareader.app.data.ActiveSource) :
        this(repo, { id -> active.collectionSource(id) })

    /** Pushes the canonical collection to all affected sources (best-effort, per source). */
    suspend fun push(collection: UserCollection) {
        val perSource = groupBySource(collection.members)
        for ((sourceId, members) in perSource) {
            val source = resolver(sourceId)
            if (source == null) {
                writeLink(collection.id, sourceId, null, SyncStatus.UNSUPPORTED, dirty = true)
                continue
            }
            if (!source.canWriteCollections()) {
                writeLink(collection.id, sourceId, null, SyncStatus.FORBIDDEN, dirty = true)
                continue
            }
            val remoteIds = members.map { it.remoteId }
            val result = runCatching {
                val adopt = source.listCollections(collection.kind).firstOrNull { it.name == collection.name }
                if (adopt != null) {
                    source.updateCollection(collection.kind, adopt.remoteId, collection.name, remoteIds)
                    adopt.remoteId
                } else {
                    source.createCollection(collection.kind, collection.name, remoteIds).remoteId
                }
            }
            result.fold(
                onSuccess = { remoteId -> writeLink(collection.id, sourceId, remoteId, SyncStatus.SYNCED, dirty = false) },
                onFailure = { writeLink(collection.id, sourceId, null, SyncStatus.FORBIDDEN, dirty = true) },
            )
        }
    }

    private suspend fun writeLink(collectionId: Long, sourceId: Long, remoteId: String?, status: SyncStatus, dirty: Boolean) {
        repo.updateSyncLink(CollectionSyncLink(collectionId, sourceId, remoteId, status, dirty))
    }
}
```

> If Hilt chokes on the second constructor: instead a `@Provides` in an app DI module that injects `ActiveSource` and builds `CollectionSyncManager(repo) { active.collectionSource(it) }`. Pick the path that fits the existing DI structure.

- [ ] **Step 4: Run — passes**

Run: `./gradlew :app:testDebugUnitTest --tests '*CollectionSyncManagerTest*' -q`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/data/CollectionSyncManager.kt app/src/test/kotlin/com/komgareader/app/data/CollectionSyncManagerTest.kt
git commit -m "feat(app): CollectionSyncManager — Fan-out/Adopt/Status (test-driven)"
```

---

### Task 12: pull/merge in the manager

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/data/CollectionSyncManager.kt`
- Modify: `app/src/test/kotlin/com/komgareader/app/data/CollectionSyncManagerTest.kt`

- [ ] **Step 1: Add failing test**

```kotlin
    @Test fun `refresh merges server subsets back into canonical list`() = runBlocking {
        val s1 = FakeSource(1, canWrite = true, existing = mutableListOf(RemoteCollection("r1", "Mix", listOf("a", "d"))))
        val repo = FakeCollectionRepo()
        val mgr = CollectionSyncManager(repo, resolver = { s1 })
        val col = UserCollection(10, "Mix", CollectionKind.SERIES,
            listOf(CollectionMember(1, "a", "A"), CollectionMember(1, "b", "B")))  // b local, gone on server; d new on server
        val merged = mgr.refresh(col)
        assertEquals(listOf("a", "d"), merged.members.map { it.remoteId })  // b gone, d new
    }
```

- [ ] **Step 2: Run — fails** (`refresh` missing)

Run: `./gradlew :app:testDebugUnitTest --tests '*CollectionSyncManagerTest*refresh*' -q`
Expected: FAIL

- [ ] **Step 3: Implement `refresh`**

```kotlin
import com.komgareader.domain.usecase.mergeSubsets
// ...
    /** Loads the subset per sync-capable source, merges into the canonical list, persists. */
    suspend fun refresh(collection: UserCollection): UserCollection {
        val perSourceRemote = mutableMapOf<Long, List<String>>()
        val titles = mutableMapOf<Pair<Long, String>, String>()
        for (sourceId in collection.members.map { it.sourceId }.toSet()) {
            val source = resolver(sourceId) ?: continue   // not sync-capable → members stay
            val remote = runCatching {
                source.listCollections(collection.kind).firstOrNull { it.name == collection.name }
            }.getOrNull() ?: continue
            perSourceRemote[sourceId] = remote.memberRemoteIds
        }
        val merged = mergeSubsets(collection.members, perSourceRemote) { sid, rid ->
            titles[sid to rid] ?: collection.members.firstOrNull { it.sourceId == sid && it.remoteId == rid }?.title ?: rid
        }
        repo.setMembers(collection.id, merged)
        return collection.copy(members = merged)
    }
```

- [ ] **Step 4: Run — passes**

Run: `./gradlew :app:testDebugUnitTest --tests '*CollectionSyncManagerTest*' -q`
Expected: PASS (all)

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/data/CollectionSyncManager.kt app/src/test/kotlin/com/komgareader/app/data/CollectionSyncManagerTest.kt
git commit -m "feat(app): CollectionSyncManager.refresh — merge from N sources"
```

---

## Phase E — UI (e-ink design language)

### Task 13: i18n-Keys

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt`

- [ ] **Step 1: Add keys** (interface + `StringsDe` + `StringsEn`, real umlauts)

Interface:
```kotlin
    val collections: String
    val collectionsEmpty: String
    val newCollection: String
    val collectionName: String
    val collectionKindSeries: String
    val collectionKindBook: String
    val addToCollection: String
    val removeFromCollection: String
    val collectionSyncNow: String
    val collectionLocalOnly: String
    val collectionSyncInfoTitle: String
    val collectionSyncUnsupported: String
    val collectionSyncForbidden: String
    val deleteCollection: String
    val deleteCollectionServerToo: String
```
`StringsDe`:
```kotlin
    override val collections = "Collections"
    override val collectionsEmpty = "No collections yet. Gather works into your own list."
    override val newCollection = "New collection"
    override val collectionName = "Name"
    override val collectionKindSeries = "Series"
    override val collectionKindBook = "Books"
    override val addToCollection = "Add to collection"
    override val removeFromCollection = "Remove from collection"
    override val collectionSyncNow = "Sync now"
    override val collectionLocalOnly = "Local only"
    override val collectionSyncInfoTitle = "Sync status"
    override val collectionSyncUnsupported = "The configured source does not support syncing — these works stay local only, no cross-device sync."
    override val collectionSyncForbidden = "Your account cannot create collections on the server (admins only) — these works stay local only."
    override val deleteCollection = "Delete collection"
    override val deleteCollectionServerToo = "Also delete on server"
```
`StringsEn`:
```kotlin
    override val collections = "Collections"
    override val collectionsEmpty = "No collections yet. Gather works into your own list."
    override val newCollection = "New collection"
    override val collectionName = "Name"
    override val collectionKindSeries = "Series"
    override val collectionKindBook = "Books"
    override val addToCollection = "Add to collection"
    override val removeFromCollection = "Remove from collection"
    override val collectionSyncNow = "Sync now"
    override val collectionLocalOnly = "Local only"
    override val collectionSyncInfoTitle = "Sync status"
    override val collectionSyncUnsupported = "The configured source does not support syncing — these works stay local only, no cross-device sync."
    override val collectionSyncForbidden = "Your account cannot create collections on the server (admins only) — these works stay local only."
    override val deleteCollection = "Delete collection"
    override val deleteCollectionServerToo = "Also delete on server"
```

- [ ] **Step 2: Build (compile-time DE/EN parity)**

Run: `./gradlew :app:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt
git commit -m "feat(i18n): Collections-Strings (DE+EN)"
```

---

### Task 14: `CollectionsViewModel`

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionsViewModel.kt`

- [ ] **Step 1: VM** (depends only on agnostic abstractions)

```kotlin
package com.komgareader.app.ui.collections

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.komgareader.app.data.CollectionSyncManager
import com.komgareader.domain.model.CollectionKind
import com.komgareader.domain.model.CollectionMember
import com.komgareader.domain.model.UserCollection
import com.komgareader.domain.repository.CollectionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CollectionsViewModel @Inject constructor(
    private val repo: CollectionRepository,
    private val sync: CollectionSyncManager,
) : ViewModel() {

    val collections: StateFlow<List<UserCollection>> =
        repo.collections.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun create(name: String, kind: CollectionKind) = viewModelScope.launch {
        repo.create(name, kind)
    }

    fun rename(id: Long, name: String) = viewModelScope.launch { repo.rename(id, name) }

    fun delete(id: Long, serverToo: Boolean) = viewModelScope.launch {
        if (serverToo) repo.get(id)?.let { sync.deleteEverywhere(it) }
        repo.delete(id)
    }

    fun addMember(id: Long, member: CollectionMember) = viewModelScope.launch {
        repo.addMember(id, member)
        repo.get(id)?.let { sync.push(it) }
    }

    fun removeMember(id: Long, sourceId: Long, remoteId: String) = viewModelScope.launch {
        repo.removeMember(id, sourceId, remoteId)
        repo.get(id)?.let { sync.push(it) }
    }

    fun syncNow(id: Long) = viewModelScope.launch {
        repo.get(id)?.let { sync.push(it); sync.refresh(it) }
    }
}
```

- [ ] **Step 2: Add `deleteEverywhere` in the manager**

In `CollectionSyncManager.kt`:
```kotlin
    /** Deletes the server collections in all sync-capable sources (best-effort). */
    suspend fun deleteEverywhere(collection: UserCollection) {
        for (sourceId in collection.members.map { it.sourceId }.toSet()) {
            val source = resolver(sourceId) ?: continue
            if (!source.canWriteCollections()) continue
            runCatching {
                source.listCollections(collection.kind).firstOrNull { it.name == collection.name }
                    ?.let { source.deleteCollection(collection.kind, it.remoteId) }
            }
        }
    }
```

- [ ] **Step 3: Build**

Run: `./gradlew :app:compileDebugKotlin -q`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionsViewModel.kt app/src/main/kotlin/com/komgareader/app/data/CollectionSyncManager.kt
git commit -m "feat(app): CollectionsViewModel + deleteEverywhere"
```

---

### Task 15: Collections overview + sync badge + info dialog

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionsScreen.kt`

- [ ] **Step 1: Screen** (uses existing building blocks: `SettingsTile`/`SeriesTile` style, `EinkInfoDialog`, `EinkModal`, `ChoiceRow`, `AppIcons`, hairline token)

Content:
- `LazyColumn` with one bordered card per collection: name (titleSmall) + "N works" + **badge** (small bordered chip with `AppIcons` + text `collectionLocalOnly` if any link status ∈ {LOCAL_ONLY, UNSUPPORTED, FORBIDDEN}). Tap on the badge → `EinkInfoDialog(title = collectionSyncInfoTitle, closeLabel = close)` with the matching explanatory texts (`collectionSyncUnsupported`/`collectionSyncForbidden`). Tap on the row → detail (Task 17).
- Empty-State: `collectionsEmpty` + full-width `EinkOutlinedButton` "New Collection".
- TopBar action `AppIcons.Plus` → opens the create modal (Task 16).
- Badge status: observe `repo.syncLinks(id)` per collection (or derive it — for the overview it is enough: collection has at least one source without SYNCED → badge).

> Strictly follow the E-ink checklist of the `komga-eink-ui-polish` skill. No animation except gated via `LocalEinkMode`/`LocalDisplayBehavior`. Badge chip = hairline border, no shadow.

- [ ] **Step 2: Build + verify visually**

Run: `./gradlew :app:installDebug -q` and open on `emulator-5554`; screenshot of the (empty) collections overview.
Expected: empty state visible, E-ink compliant.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionsScreen.kt
git commit -m "feat(app): collections overview + sync badge + explanation dialog"
```

---

### Task 16: Create-Collection-Modal

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionsScreen.kt`

- [ ] **Step 1: `EinkModal`** with `OutlinedTextField` (name) + two `ChoiceRow` (series/books → `CollectionKind`), confirm calls `vm.create(name, kind)`. Button order: cancel left, create right. Confirm disabled when the name is empty.

- [ ] **Step 2: Build + verify** (open modal, create collection "Test/Series" → appears in the list)

Run: `./gradlew :app:installDebug -q`; at the Emulator create, Screenshot.
Expected: new collection appears without a full reload.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionsScreen.kt
git commit -m "feat(app): Create-Collection-Modal (Name + kind)"
```

---

### Task 17: Collection detail (list, remove, sync status, sync now)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionDetailScreen.kt`

- [ ] **Step 1: Screen** — `SubPageScaffold(title = collection.name, onBack)`:
  - ordered member list (cover via the existing Coil fetcher over `coverBytes`, title, `AppIcons` "remove" → `vm.removeMember`).
  - per-source sync status line (from `repo.syncLinks(id)`), badge + tap → info dialog (same texts as Task 15).
  - TopBar-Aktion `collectionSyncNow` → `vm.syncNow(id)`.
  - delete action → confirmation `EinkModal` with checkbox/`ChoiceRow` `deleteCollectionServerToo` → `vm.delete(id, serverToo)`.
  - reorder: optional (YAGNI) — if too big now, only remove/add; order = insertion order. (Reorder can be added in a later task.)

- [ ] **Step 2: Build + verify** (open detail, empty member layout correct)

Run: `./gradlew :app:installDebug -q`; Screenshot.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/collections/CollectionDetailScreen.kt
git commit -m "feat(app): collection detail (members, status, sync, delete)"
```

---

### Task 18: "Add to collection" from SeriesDetail (SERIES)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/collections/AddToCollectionSheet.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt`

- [ ] **Step 1: Selection sheet** (`EinkModal`): list of existing SERIES collections as `ChoiceRow` (check mark if the series is in it) + "New collection". Selection calls `vm.addMember(collectionId, CollectionMember(series.sourceId, series.remoteId, series.title))` resp. `removeMember`.

- [ ] **Step 2: Entry in SeriesDetail** — action `AppIcons` + label `addToCollection` in the detail action bar; opens the sheet with `series.sourceId`/`remoteId`/`title`. No source-specific types — only the domain `Series`.

- [ ] **Step 3: Build + E2E against test Komga (admin)**

Run: `./gradlew :app:installDebug -q`. With the test Komga connected (admin key, see `memory/local-test-komga.md`): add a series to a SERIES collection → visible in the app; check on the server:
`curl -H "X-API-Key: <key>" <baseUrl>/api/v1/collections` → the collection contains the `seriesId`.
Expected: the server holds the collection with the work.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/collections/AddToCollectionSheet.kt app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt
git commit -m "feat(app): add to SERIES collection + E2E against test Komga"
```

---

### Task 19: Navigation — entry point "Collections" in the groups region

**Files:**
- Modify: the app navigation of the "groups" region (`app/.../ui/groups/…` resp. `MainActivity`/`AppNavigation` — `grep -rn "settingsRoute\|Groups\|navGroups" app/src/main` to locate)

- [ ] **Step 1:** Hang a toggle/second entry "Collections" next to the shelf groups (own area, default per spec). Route to `CollectionsScreen`; from there navigate to `CollectionDetailScreen`. i18n label `collections`. Bottom-nav mechanics unchanged (icon above label, accent-bar logic as existing).

- [ ] **Step 2: Build + verify** (entry visible, navigation overview↔detail works)

Run: `./gradlew :app:installDebug -q`; screenshot of the entry point.

- [ ] **Step 3: Commit**

```bash
git add -A app/src/main/kotlin/com/komgareader/app
git commit -m "feat(app): navigation entry point Collections (groups region)"
```

---

## Phase F — Close BOOK granularity

### Task 20: "Add to collection" from the book/chapter list (BOOK) + E2E

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/collections/AddToCollectionSheet.kt` (BOOK-Variante)
- Modify: the book/chapter list UI (`grep -rn "chapters\|BookTile\|chapterView" app/src/main` to locate — `SeriesDetailScreen`/chapter list)

- [ ] **Step 1:** Sheet also for `CollectionKind.BOOK` (list of BOOK collections); long-press/action on a book/chapter → `vm.addMember(collectionId, CollectionMember(book.sourceId, book.remoteId, book.title))`. Filter in the sheet by `kind`, so series only land in SERIES and books only in BOOK collections.

- [ ] **Step 2: Build + E2E** — add a book to a BOOK collection → check on the server:
`curl -H "X-API-Key: <key>" <baseUrl>/api/v1/readlists` → the read list contains the `bookId`.
Expected: the server holds the read list with the book.

- [ ] **Step 3: Commit**

```bash
git add -A app/src/main/kotlin/com/komgareader/app
git commit -m "feat(app): add to BOOK collection (read list) + E2E"
```

---

## Final verification

- [ ] Full build + all unit tests: `./gradlew :domain:test :data:test :source-komga:test :app:testDebugUnitTest -q` → green.
- [ ] Migration test green (real DB).
- [ ] Emulator smoke: create a collection (SERIES) → add a series → badge/status correct → verified on the server; then a BOOK collection analogously.
- [ ] OPDS fallback: with an OPDS source the member stays local, badge + explanation popup appear (no crash).
- [ ] Update rules (`docs-match-code`): extend `architecture-seams.md` with the **write** path (seam A: `CollectionSyncSource`), reference `source-extensibility.md`. In the same commit.

---

## Self-review note (plan ↔ spec)

- Spec §1 (local-first/best-effort) → Tasks 11/12 (status per source, FORBIDDEN/UNSUPPORTED local).
- Spec §2 (two granularities, one concept) → `CollectionKind` (Task 1), `when(kind)` in Komga (Task 9), BOOK completion (Task 20).
- Spec §3 (own concept) → own tables/screens, shelf untouched.
- Spec §4 (no type) → model without type (Task 1).
- Spec §5 (Fan-out + Merge) → Tasks 11/12.
- Spec "name adoption" → Task 11 test 2. "Delete with server" → Tasks 14/17. "Badge + popup" → Tasks 15/17.
- Open deliberate simplification: member reorder is YAGNI-deferred (Task 17 note) — order = insertion order, can be added later.
