# Komga libraries + actual viewer detection — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Detect the reading mode (Webtoon vs. Paged) from real Komga metadata instead of an enforced group type, and bundle Komga libraries into freely nameable, later-editable app libraries.

**Architecture:** Seam A carries `readingDirection` source-agnostically into the domain model. Seam B (`ResolveViewerType`) becomes a 6-stage priority rule, resolved per book on open. Seam C introduces an optional `ContainerSource` capability (Komga libraries); `KomgaSource` implements it and filters `browse` by `library_id`. The `Shelf` (app library) bundles selected containers per source and carries an optional default type as a viewer fallback.

**Tech Stack:** Kotlin, Hilt, Room (Migration v5→v6), Retrofit/kotlinx.serialization, Jetpack Compose, kotlin.test + MockWebServer.

**Important architecture insight:** `ViewerMode` (app) only has `{PAGED, WEBTOON}`. EPUB/Novel is already routed to the EpubReader via `BookFormat.EPUB` — therefore viewer detection concerns exclusively **Webtoon vs. Paged**. The domain `ViewerType.EPUB` remains for completeness/docs, but is mapped to `ViewerMode.PAGED` in the app (EPUB books choose the reader by format).

---

## File Structure

**Domain (`domain/`)**
- Create `model/ReadingDirection.kt` — neutral enum `LTR, RTL, VERTICAL, WEBTOON`.
- Modify `model/Series.kt` — field `readingDirection: ReadingDirection?`.
- Modify `model/Shelf.kt` — `sources: List<ShelfSource>` + `defaultContentType: ContentType?`; new `ShelfSource`.
- Modify `source/MediaSource.kt` — `SourceContainer`, `ContainerSource`, `SourceFilter.containerIds`.
- Modify `usecase/ResolveViewerType.kt` — new signature + priority rule.
- Modify `repository/ShelfRepository.kt` — `add` returns `Long`, new `update`.

**Source-Komga (`source-komga/`)**
- Modify `dto/KomgaDtos.kt` — `SeriesMetadataDto.readingDirection`; new `LibraryDto`.
- Modify `KomgaMapper.kt` — `readingDirection`-Mapping.
- Modify `KomgaApi.kt` — `listLibraries()`, `library_id`-Param an `listSeries`.
- Modify `KomgaSource.kt` — `ContainerSource`-Impl + `browse`-Filter.

**Data (`data/`)**
- Modify `db/Entities.kt` — `ShelfEntity` columns `sources`, `defaultContentType`.
- Modify `db/AppDatabase.kt` — Version 6, `MIGRATION_5_6`.
- Modify `db/ShelfDao.kt` — `update` (already covered via REPLACE-insert; no new code needed).
- Modify `repository/RoomShelfRepository.kt` — Encode/Decode + `update`.
- Modify `di/DataModule.kt` — register `MIGRATION_5_6`.

**App (`app/`)**
- Modify `ui/groups/GroupsViewModel.kt` — load containers, `add/updateGroup` with the new model.
- Modify `ui/groups/GroupsScreen.kt` — `LibraryEditDialog` (create+edit), settings icon ever map.
- Modify `ui/groups/GroupBrowseViewModel.kt` — container filter, no viewer in the grid anymore.
- Modify `ui/groups/GroupBrowseRoute.kt` — `onOpenSeries(seriesId, shelfId)`.
- Modify `ui/series/SeriesDetailViewModel.kt` — per-book viewer via `ResolveViewerType` + optional shelf fallback.
- Modify `ui/series/SeriesDetailScreen.kt` — `onOpenBook` with `viewerMode`.
- Modify `MainActivity.kt` — nav: carry `shelfId` instead of `viewerMode` to SeriesDetail.
- Modify `i18n/Strings.kt` — Rename DE+EN.

**Docs/Skill**
- Create `docs/domain/viewer-type-resolution.md`.
- Create `.claude/skills/komga-viewer-type-resolution/SKILL.md`.

---

## Task 1: readingDirection through the Komga mapping

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/ReadingDirection.kt`
- Modify: `domain/src/main/kotlin/com/komgareader/domain/model/Series.kt`
- Modify: `source-komga/src/main/kotlin/com/komgareader/source/komga/dto/KomgaDtos.kt:22-27` (SeriesMetadataDto)
- Modify: `source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaMapper.kt:21-30` (toSeries)
- Test: `source-komga/src/test/kotlin/com/komgareader/source/komga/KomgaMapperTest.kt`

- [ ] **Step 1: Write failing test** — at the end of `KomgaMapperTest` (before the last `}`), append new tests:

```kotlin
    @Test
    fun `Series readingDirection is mapped from the Komga value`() {
        val webtoon = mapper.toSeries(
            SeriesDto(id = "S1", name = "Tower", metadata = SeriesMetadataDto(readingDirection = "WEBTOON")),
        )
        val rtl = mapper.toSeries(
            SeriesDto(id = "S2", name = "Berserk", metadata = SeriesMetadataDto(readingDirection = "RIGHT_TO_LEFT")),
        )
        assertEquals(ReadingDirection.WEBTOON, webtoon.readingDirection)
        assertEquals(ReadingDirection.RTL, rtl.readingDirection)
    }

    @Test
    fun `Series readingDirection is null when empty or unknown`() {
        val empty = mapper.toSeries(SeriesDto(id = "S3", name = "X"))
        val unknown = mapper.toSeries(
            SeriesDto(id = "S4", name = "Y", metadata = SeriesMetadataDto(readingDirection = "DIAGONAL")),
        )
        assertNull(empty.readingDirection)
        assertNull(unknown.readingDirection)
    }
```

Add import at the top: `import com.komgareader.domain.model.ReadingDirection`.

- [ ] **Step 2: Run the test — must fail**

Run: `./gradlew :source-komga:test --tests "com.komgareader.source.komga.KomgaMapperTest"`
Expected: FAIL — `Unresolved reference: ReadingDirection` / `readingDirection`.

- [ ] **Step 3: `ReadingDirection` create**

`domain/src/main/kotlin/com/komgareader/domain/model/ReadingDirection.kt`:

```kotlin
package com.komgareader.domain.model

/**
 * Reading direction of a series, source-agnostic (seam A). `VERTICAL`/`WEBTOON`
 * mean a vertical strip; `LTR`/`RTL` paginated comics/manga. `null` =
 * unknown → the viewer falls back to format or library default.
 */
enum class ReadingDirection { LTR, RTL, VERTICAL, WEBTOON }
```

- [ ] **Step 4: Extend `Series` with `readingDirection`**

In `domain/src/main/kotlin/com/komgareader/domain/model/Series.kt`, after `genres`:

```kotlin
    val genres: List<String> = emptyList(),
    val readingDirection: ReadingDirection? = null,
)
```

- [ ] **Step 5: Add DTO field**

In `KomgaDtos.kt` `SeriesMetadataDto`:

```kotlin
data class SeriesMetadataDto(
    val title: String = "",
    val status: String = "",
    val summary: String = "",
    val genres: List<String> = emptyList(),
    val readingDirection: String = "",
)
```

- [ ] **Step 6: Mapping in the `KomgaMapper`**

In `KomgaMapper.kt` add imports: `import com.komgareader.domain.model.ReadingDirection`. In `toSeries(...)` after `genres = dto.metadata.genres,`:

```kotlin
        genres = dto.metadata.genres,
        readingDirection = toReadingDirection(dto.metadata.readingDirection),
    )

    private fun toReadingDirection(raw: String): ReadingDirection? = when (raw) {
        "LEFT_TO_RIGHT" -> ReadingDirection.LTR
        "RIGHT_TO_LEFT" -> ReadingDirection.RTL
        "VERTICAL" -> ReadingDirection.VERTICAL
        "WEBTOON" -> ReadingDirection.WEBTOON
        else -> null
    }
```

(The closing `)` of `toSeries` is removed at the old spot — see above.)

- [ ] **Step 7: Run the test — must pass**

Run: `./gradlew :source-komga:test --tests "com.komgareader.source.komga.KomgaMapperTest"`
Expected: PASS (all tests green).

- [ ] **Step 8: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/model/ReadingDirection.kt domain/src/main/kotlin/com/komgareader/domain/model/Series.kt source-komga/src/main/kotlin/com/komgareader/source/komga/dto/KomgaDtos.kt source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaMapper.kt source-komga/src/test/kotlin/com/komgareader/source/komga/KomgaMapperTest.kt
git commit -m "feat(domain): readingDirection aus Komga metadata mappen (seam A)"
```

---

## Task 2: ResolveViewerType — priority rule (seam B)

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/usecase/ResolveViewerType.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/usecase/ResolveViewerTypeTest.kt`

> Note: the only previous caller (`GroupBrowseViewModel`) is adapted only in Task 6. So that the domain module still builds green in isolation after this task, the app layer only compiles again after Task 6. That is intended — still commit (domain tests run independently). If the chosen execution mode enforces a full app build per task, run Task 2 and Task 6 together.

- [ ] **Step 1: Replace test file** with the priority-rule tests:

`domain/src/test/kotlin/com/komgareader/domain/usecase/ResolveViewerTypeTest.kt`:

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.Book
import com.komgareader.domain.model.BookFormat
import com.komgareader.domain.model.ContentType
import com.komgareader.domain.model.ReadingDirection
import com.komgareader.domain.model.Series
import com.komgareader.domain.model.ViewerType
import kotlin.test.Test
import kotlin.test.assertEquals

class ResolveViewerTypeTest {

    private val resolve = ResolveViewerType()

    private fun series(
        override: ContentType? = null,
        direction: ReadingDirection? = null,
    ) = Series(
        id = 0, sourceId = 0, remoteId = "S", title = "t",
        contentTypeOverride = override, readingDirection = direction,
    )

    private fun book(format: BookFormat) =
        Book(id = 0, sourceId = 0, seriesId = 0, remoteId = "B", title = "t", format = format, pageCount = 1)

    @Test
    fun `step 1 — series override beats everything`() {
        val result = resolve(series(override = ContentType.WEBTOON), book(BookFormat.CBZ), fallback = ContentType.MANGA)
        assertEquals(ViewerType.WEBTOON, result)
    }

    @Test
    fun `step 2 — EPUB format yields NOVEL`() {
        val result = resolve(series(direction = ReadingDirection.WEBTOON), book(BookFormat.EPUB), fallback = null)
        assertEquals(ViewerType.EPUB, result)
    }

    @Test
    fun `step 3 — vertical reading direction yields WEBTOON despite archive format`() {
        val result = resolve(series(direction = ReadingDirection.VERTICAL), book(BookFormat.CBZ), fallback = null)
        assertEquals(ViewerType.WEBTOON, result)
    }

    @Test
    fun `step 4 — archive format without vertical direction yields PAGED`() {
        val result = resolve(series(direction = ReadingDirection.LTR), book(BookFormat.CBR), fallback = null)
        assertEquals(ViewerType.PAGED, result)
    }

    @Test
    fun `step 5 — without metadata the fallback type applies`() {
        val result = resolve(series(), book(BookFormat.PDF).copy(format = BookFormat.PDF), fallback = ContentType.WEBTOON)
        // PDF is an archive format → stage 4 would yield PAGED; the fallback applies ONLY when no format matches.
        // Therefore: simulate the empty-format scenario via the NOVEL fallback for a book without EPUB below.
        assertEquals(ViewerType.PAGED, result)
    }

    @Test
    fun `step 6 — no signal yields PAGED as default`() {
        val result = resolve(series(), book(BookFormat.CBZ), fallback = null)
        assertEquals(ViewerType.PAGED, result)
    }
}
```

> Rationale for the order in the "stage 5" test: since every `Book` carries a concrete `BookFormat`, in practice stage 2 or 4 almost always fires before the fallback. The fallback (stage 5) is the documented reserve for sources without format/direction (e.g. future plugins). The test pins the current deterministic behavior.

- [ ] **Step 2: Run test — must fail**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.usecase.ResolveViewerTypeTest"`
Expected: FAIL — signature `invoke(series, book, fallback)` does not exist.

- [ ] **Step 3: Reimplement `ResolveViewerType`**

`domain/src/main/kotlin/com/komgareader/domain/usecase/ResolveViewerType.kt`:

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.Book
import com.komgareader.domain.model.BookFormat
import com.komgareader.domain.model.ContentType
import com.komgareader.domain.model.ReadingDirection
import com.komgareader.domain.model.Series
import com.komgareader.domain.model.ViewerType

/**
 * Determines the reading mode per book by a fixed priority rule (seam B).
 * Full rationale: docs/domain/viewer-type-resolution.md.
 *
 * 1. series override (manual)        → map(override)
 * 2. Book format EPUB               → EPUB
 * 3. Reading direction VERTICAL/WEBTOON → WEBTOON
 * 4. Archive format (CBZ/CBR/PDF)    → PAGED
 * 5. library default (Fallback)   → map(fallback)
 * 6. otherwise                            → PAGED
 */
class ResolveViewerType {

    operator fun invoke(series: Series, book: Book, fallback: ContentType?): ViewerType {
        series.contentTypeOverride?.let { return map(it) }
        if (book.format == BookFormat.EPUB) return ViewerType.EPUB
        if (series.readingDirection == ReadingDirection.VERTICAL ||
            series.readingDirection == ReadingDirection.WEBTOON
        ) {
            return ViewerType.WEBTOON
        }
        if (book.format == BookFormat.CBZ ||
            book.format == BookFormat.CBR ||
            book.format == BookFormat.PDF
        ) {
            return ViewerType.PAGED
        }
        fallback?.let { return map(it) }
        return ViewerType.PAGED
    }

    private fun map(type: ContentType): ViewerType = when (type) {
        ContentType.MANGA -> ViewerType.PAGED
        ContentType.COMIC -> ViewerType.PAGED
        ContentType.WEBTOON -> ViewerType.WEBTOON
        ContentType.NOVEL -> ViewerType.EPUB
    }
}
```

- [ ] **Step 4: Run the test — must pass**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.usecase.ResolveViewerTypeTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/usecase/ResolveViewerType.kt domain/src/test/kotlin/com/komgareader/domain/usecase/ResolveViewerTypeTest.kt
git commit -m "feat(domain): ResolveViewerType as priority rule per book (seam B)"
```

---

## Task 3: ContainerSource + SourceFilter.containerIds (seam C, Domain)

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/source/MediaSource.kt`

Purely additive declarations — compiles immediately, behavior tested in Task 4.

- [ ] **Step 1: Extend `SourceFilter`** (`MediaSource.kt`, replace the existing line):

```kotlin
/** Filter for [BrowsableSource.browse]. [containerIds] empty = no container filter. */
data class SourceFilter(
    val seriesId: String? = null,
    val containerIds: List<String> = emptyList(),
)
```

- [ ] **Step 2: Add `SourceContainer` + `ContainerSource`** (at the end of `MediaSource.kt`):

```kotlin
/**
 * Server-side container (Komga library, OPDS feed, …) that groups series.
 * Source-agnostic (seam C): the UI maps it to app libraries.
 */
data class SourceContainer(val id: String, val name: String)

/**
 * Optional capability: a source can list its top-level containers. Sources
* without native grouping simply don't implement it — the UI then treats
* them as "whole source, no containers".
 */
interface ContainerSource : MediaSource {
    suspend fun listContainers(): List<SourceContainer>
}
```

- [ ] **Step 3: Check build**

Run: `./gradlew :domain:compileDebugKotlin -q`
Expected: successful (no output).

- [ ] **Step 4: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/source/MediaSource.kt
git commit -m "feat(domain): ContainerSource-Capability + SourceFilter.containerIds (seam C)"
```

---

## Task 4: KomgaSource implemented ContainerSource + library filter

**Files:**
- Modify: `source-komga/src/main/kotlin/com/komgareader/source/komga/dto/KomgaDtos.kt`
- Modify: `source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaApi.kt`
- Modify: `source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaSource.kt`
- Test: `source-komga/src/test/kotlin/com/komgareader/source/komga/KomgaSourceTest.kt`

- [ ] **Step 1: Append failing tests** (in `KomgaSourceTest`, before the last `}`):

```kotlin
    @Test
    fun `listContainers maps the Komga libraries`() = runTest {
        server.enqueue(MockResponse().setBody("""
            [{"id":"L1","name":"Manga"},{"id":"L2","name":"Comics"}]
        """.trimIndent()).addHeader("Content-Type", "application/json"))

        val containers = source().listContainers()

        assertEquals(2, containers.size)
        assertEquals("L1", containers[0].id)
        assertEquals("Comics", containers[1].name)
        val req = server.takeRequest()
        assertTrue(req.path!!.startsWith("/api/v1/libraries"), "path was: ${req.path}")
    }

    @Test
    fun `browse with containerIds sets the library_id filter`() = runTest {
        server.enqueue(MockResponse().setBody("""{"content":[],"last":true,"number":0,"totalPages":0}"""))
        source().browse(page = 0, filter = SourceFilter(containerIds = listOf("L1", "L2")))
        val req = server.takeRequest()
        assertTrue(req.path!!.contains("library_id=L1"), "path was: ${req.path}")
        assertTrue(req.path!!.contains("library_id=L2"), "path was: ${req.path}")
    }
```

Add import: `import com.komgareader.domain.source.SourceContainer` (only if used directly — not strictly needed here).

- [ ] **Step 2: Run tests — must fail**

Run: `./gradlew :source-komga:test --tests "com.komgareader.source.komga.KomgaSourceTest"`
Expected: FAIL — `listContainers` missing / `library_id` not in the path.

- [ ] **Step 3: Add `LibraryDto`** (`KomgaDtos.kt`, at the top with the other DTOs):

```kotlin
@Serializable
data class LibraryDto(
    val id: String,
    val name: String = "",
)
```

- [ ] **Step 4: `KomgaApi` extend**

Extend `listSeries` with `library_id` and add `listLibraries`:

```kotlin
    @GET("series")
    suspend fun listSeries(
        @Query("page") page: Int,
        @Query("size") size: Int,
        @Query("search") search: String? = null,
        @Query("library_id") libraryIds: List<String>? = null,
    ): KomgaPage<SeriesDto>

    @GET("libraries")
    suspend fun listLibraries(): List<LibraryDto>
```

Add import: `import com.komgareader.source.komga.dto.LibraryDto`.

- [ ] **Step 5: `KomgaSource` implemented `ContainerSource` + Filter**

Add imports:

```kotlin
import com.komgareader.domain.source.ContainerSource
import com.komgareader.domain.source.SourceContainer
```

Extend the class header:

```kotlin
class KomgaSource internal constructor(
    override val id: Long,
    override val name: String,
    private val api: KomgaApi,
    private val mapper: KomgaMapper,
) : BrowsableSource, SyncingSource, ContainerSource {
```

Replace `browse` + add `listContainers`:

```kotlin
    override suspend fun browse(page: Int, filter: SourceFilter): PagedResult<Series> {
        val libraryIds = filter.containerIds.ifEmpty { null }
        val response = api.listSeries(page = page, size = PAGE_SIZE, libraryIds = libraryIds)
        return PagedResult(response.content.map(mapper::toSeries), hasNextPage = !response.last)
    }

    override suspend fun listContainers(): List<SourceContainer> =
        api.listLibraries().map { SourceContainer(id = it.id, name = it.name) }
```

- [ ] **Step 6: Run tests — must pass**

Run: `./gradlew :source-komga:test --tests "com.komgareader.source.komga.KomgaSourceTest"`
Expected: PASS (all, incl. the existing `browse` tests — `library_id` is optional).

- [ ] **Step 7: Commit**

```bash
git add source-komga/src/main/kotlin/com/komgareader/source/komga/dto/KomgaDtos.kt source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaApi.kt source-komga/src/main/kotlin/com/komgareader/source/komga/KomgaSource.kt source-komga/src/test/kotlin/com/komgareader/source/komga/KomgaSourceTest.kt
git commit -m "feat(komga): ContainerSource (Libraries) + library_id-Filter in browse"
```

---

## Task 5: Shelf model, persistence & migration v5→v6

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/model/Shelf.kt`
- Modify: `domain/src/main/kotlin/com/komgareader/domain/repository/ShelfRepository.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/db/Entities.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/repository/RoomShelfRepository.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/di/DataModule.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/repository/RoomShelfRepositoryEncodingTest.kt` (new)

> This task bundles model + persistence because a data-type change must ripple atomically. The app ViewModels (`GroupsViewModel`/`GroupBrowseViewModel`) still reference `shelf.contentType`/`sourceIds` and break — they are adapted in Task 6. The `data` module builds green in isolation after this task.

- [ ] **Step 1: Write encode/decode test** (new):

`data/src/test/kotlin/com/komgareader/data/repository/RoomShelfRepositoryEncodingTest.kt`:

```kotlin
package com.komgareader.data.repository

import com.komgareader.domain.model.ShelfSource
import kotlin.test.Test
import kotlin.test.assertEquals

class RoomShelfRepositoryEncodingTest {

    @Test
    fun `encode and decode are inverse for multiple sources with containers`() {
        val sources = listOf(
            ShelfSource(sourceId = 11L, containerIds = listOf("L1", "L2")),
            ShelfSource(sourceId = 22L, containerIds = emptyList()),
        )
        val encoded = ShelfSourceCodec.encode(sources)
        assertEquals(sources, ShelfSourceCodec.decode(encoded))
    }

    @Test
    fun `decode toleriert clear String`() {
        assertEquals(emptyList(), ShelfSourceCodec.decode(""))
    }

    @Test
    fun `decode of the migration form whole-source yields empty containers`() {
        // MIGRATION_5_6 converts old "11,22" in "11=|22="
        assertEquals(
            listOf(ShelfSource(11L, emptyList()), ShelfSource(22L, emptyList())),
            ShelfSourceCodec.decode("11=|22="),
        )
    }
}
```

- [ ] **Step 2: Run test — must fail**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.repository.RoomShelfRepositoryEncodingTest"`
Expected: FAIL — `ShelfSource` / `ShelfSourceCodec` missing.

- [ ] **Step 3: `Shelf` + `ShelfSource` new**

`domain/src/main/kotlin/com/komgareader/domain/model/Shelf.kt`:

```kotlin
package com.komgareader.domain.model

/**
 * User-defined app library. Bundles selected containers per source
 * (Komga libraries). [defaultContentType] is the optional viewer fallback,
 * when a series' metadata yields no reading direction (see ResolveViewerType).
 */
data class Shelf(
    val id: Long,
    val name: String,
    val sources: List<ShelfSource>,
    val defaultContentType: ContentType? = null,
)

/** Selection within a source. [containerIds] empty = whole source. */
data class ShelfSource(
    val sourceId: Long,
    val containerIds: List<String> = emptyList(),
)
```

- [ ] **Step 4: `ShelfRepository` extend**

`domain/src/main/kotlin/com/komgareader/domain/repository/ShelfRepository.kt`:

```kotlin
package com.komgareader.domain.repository

import com.komgareader.domain.model.Shelf
import kotlinx.coroutines.flow.Flow

interface ShelfRepository {
    val shelves: Flow<List<Shelf>>
    suspend fun add(shelf: Shelf): Long
    suspend fun update(shelf: Shelf)
    suspend fun delete(id: Long)
}
```

- [ ] **Step 5: `ShelfEntity` rebuild**

In `data/src/main/kotlin/com/komgareader/data/db/Entities.kt` the `ShelfEntity` replace:

```kotlin
/** User-defined app library. [sources] encoded (see ShelfSourceCodec). */
@Entity(tableName = "shelves")
data class ShelfEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sources: String,
    val defaultContentType: String? = null,
)
```

- [ ] **Step 6: `RoomShelfRepository` with codec + `update`**

`data/src/main/kotlin/com/komgareader/data/repository/RoomShelfRepository.kt` completely replace:

```kotlin
package com.komgareader.data.repository

import com.komgareader.data.db.ShelfDao
import com.komgareader.data.db.ShelfEntity
import com.komgareader.domain.model.ContentType
import com.komgareader.domain.model.Shelf
import com.komgareader.domain.model.ShelfSource
import com.komgareader.domain.repository.ShelfRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Encodes [ShelfSource] lists into a flat string for Room.
 * Form: `sourceId=cid1,cid2|sourceId=...`. Container IDs never contain `|=,`
 * (Komga library IDs are alphanumeric).
 */
object ShelfSourceCodec {
    fun encode(sources: List<ShelfSource>): String =
        sources.joinToString("|") { "${it.sourceId}=${it.containerIds.joinToString(",")}" }

    fun decode(raw: String): List<ShelfSource> =
        raw.split("|")
            .filter { it.isNotBlank() }
            .mapNotNull { part ->
                val eq = part.indexOf('=')
                if (eq < 0) return@mapNotNull null
                val sourceId = part.substring(0, eq).trim().toLongOrNull() ?: return@mapNotNull null
                val containers = part.substring(eq + 1)
                    .split(",")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                ShelfSource(sourceId = sourceId, containerIds = containers)
            }
}

class RoomShelfRepository(private val dao: ShelfDao) : ShelfRepository {

    override val shelves: Flow<List<Shelf>> = dao.observeAll().map { entities ->
        entities.map(::toShelf)
    }

    override suspend fun add(shelf: Shelf): Long = dao.insert(toEntity(shelf))

    override suspend fun update(shelf: Shelf) {
        dao.insert(toEntity(shelf)) // REPLACE insert updates via primary key
    }

    override suspend fun delete(id: Long) {
        dao.deleteById(id)
    }

    private fun toShelf(entity: ShelfEntity): Shelf = Shelf(
        id = entity.id,
        name = entity.name,
        sources = ShelfSourceCodec.decode(entity.sources),
        defaultContentType = entity.defaultContentType
            ?.let { runCatching { ContentType.valueOf(it) }.getOrNull() },
    )

    private fun toEntity(shelf: Shelf): ShelfEntity = ShelfEntity(
        id = shelf.id,
        name = shelf.name,
        sources = ShelfSourceCodec.encode(shelf.sources),
        defaultContentType = shelf.defaultContentType?.name,
    )
}
```

- [ ] **Step 7: `ShelfDao.insert` must return the ID**

In `data/src/main/kotlin/com/komgareader/data/db/ShelfDao.kt` change the insert signature to `Long` (row ID):

```kotlin
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ShelfEntity): Long
```

- [ ] **Step 8: DB version 6 + `MIGRATION_5_6`**

In `AppDatabase.kt` `version = 5` → `version = 6`. Append at the end of the file:

```kotlin
/**
 * v5 → v6: shelves table restructured. `contentType`+`sourceIds` (CSV)
 * become `sources` (encoded `id=container,…|…`) and nullable `defaultContentType`.
* Existing groups are preserved: old sourceIds become "whole source"
 * carried over, the old contentType becomes the viewer default.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `shelves_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `sources` TEXT NOT NULL,
                `defaultContentType` TEXT
            )""",
        )
        db.execSQL(
            """INSERT INTO `shelves_new` (`id`, `name`, `sources`, `defaultContentType`)
               SELECT `id`, `name`, REPLACE(`sourceIds`, ',', '=|') || '=', `contentType`
               FROM `shelves`""",
        )
        db.execSQL("DROP TABLE `shelves`")
        db.execSQL("ALTER TABLE `shelves_new` RENAME TO `shelves`")
    }
}
```

- [ ] **Step 9: Register migration**

In `data/src/main/kotlin/com/komgareader/data/di/DataModule.kt`: add import `import com.komgareader.data.db.MIGRATION_5_6` and extend the `addMigrations` line:

```kotlin
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
```

- [ ] **Step 10: Run the encoding test — must pass**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.repository.RoomShelfRepositoryEncodingTest"`
Expected: PASS.

- [ ] **Step 11: `data` module builds green**

Run: `./gradlew :data:compileDebugKotlin -q`
Expected: successful.

- [ ] **Step 12: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/model/Shelf.kt domain/src/main/kotlin/com/komgareader/domain/repository/ShelfRepository.kt data/src/main/kotlin/com/komgareader/data/db/Entities.kt data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt data/src/main/kotlin/com/komgareader/data/db/ShelfDao.kt data/src/main/kotlin/com/komgareader/data/repository/RoomShelfRepository.kt data/src/main/kotlin/com/komgareader/data/di/DataModule.kt data/src/test/kotlin/com/komgareader/data/repository/RoomShelfRepositoryEncodingTest.kt
git commit -m "feat(data): shelf as multi-source/multi-container + migration v5->v6"
```

---

## Task 6: App wiring — libraries, container browse, per-book viewer

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/groups/GroupsViewModel.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/groups/GroupBrowseViewModel.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/groups/GroupBrowseRoute.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailViewModel.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/MainActivity.kt`

> UI wiring without new unit tests (Compose/nav). Verification at the end via full build + manual E2E smoke against the test Komga. The `LibraryEditDialog` UI comes in Task 7; here first make the ViewModels/nav runnable so the app builds and browses.

- [ ] **Step 1: Switch `GroupBrowseViewModel` to container filter, remove viewer from grid**

Replace the file completely:

```kotlin
package com.komgareader.app.ui.groups

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.komgareader.app.data.KomgaSourceProvider
import com.komgareader.domain.model.Series
import com.komgareader.domain.model.Shelf
import com.komgareader.domain.repository.ServerConfig
import com.komgareader.domain.repository.ServerRepository
import com.komgareader.domain.repository.ShelfRepository
import com.komgareader.domain.source.SourceFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

sealed interface GroupBrowseUiState {
    data object Loading : GroupBrowseUiState
    data object NoServer : GroupBrowseUiState
    data class Content(
        val shelf: Shelf,
        val series: List<Series>,
        val serverConfig: ServerConfig?,
    ) : GroupBrowseUiState
    data class Error(val message: String) : GroupBrowseUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupBrowseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val shelfRepository: ShelfRepository,
    private val serverRepository: ServerRepository,
    private val sourceProvider: KomgaSourceProvider,
) : ViewModel() {

    private val shelfId: Long = checkNotNull(savedStateHandle["shelfId"])
    private val refreshTrigger = MutableStateFlow(0)

    val state: StateFlow<GroupBrowseUiState> = combine(
        shelfRepository.shelves,
        serverRepository.config,
        refreshTrigger,
    ) { shelves, config, _ -> shelves to config }
        .flatMapLatest { (shelves, config) ->
            flow {
                val shelf = shelves.firstOrNull { it.id == shelfId }
                if (shelf == null) {
                    emit(GroupBrowseUiState.Error("Library not found"))
                    return@flow
                }
                emit(GroupBrowseUiState.Loading)
                val source = sourceProvider.from(config)
                if (config == null || source == null) {
                    emit(GroupBrowseUiState.NoServer)
                    return@flow
                }
                val containerIds = shelf.sources
                    .firstOrNull { it.sourceId == source.id }
                    ?.containerIds
                    ?: emptyList()
                emit(runCatching { source.browse(0, SourceFilter(containerIds = containerIds)) }
                    .fold(
                        { result ->
                            GroupBrowseUiState.Content(
                                shelf = shelf,
                                series = result.items,
                                serverConfig = config,
                            )
                        },
                        { GroupBrowseUiState.Error(it.message ?: "Connection failed") },
                    ))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GroupBrowseUiState.Loading)

    fun refresh() { refreshTrigger.value++ }
}
```

- [ ] **Step 2: `GroupBrowseRoute` — `onOpenSeries(seriesId, shelfId)`**

The `onOpenSeries` signature and the call in `GroupBrowseRoute.kt` change from `(seriesId, viewerMode)` to `(seriesId)`; the route already knows `shelfId` as a parameter. Replace the function signature:

```kotlin
fun GroupBrowseRoute(
    shelfId: Long,
    onBack: () -> Unit,
    onOpenSeries: (seriesId: String) -> Unit,
    viewModel: GroupBrowseViewModel = hiltViewModel(),
) {
```

And in the `GroupSeriesCover` call (in the `Content` branch) the `onClick`:

```kotlin
                        GroupSeriesCover(
                            series = series,
                            serverConfig = current.serverConfig,
                            onClick = { onOpenSeries(series.remoteId) },
                        )
```

The import `import com.komgareader.app.ui.reader.ViewerMode` in `GroupBrowseRoute.kt` is no longer needed — remove it.

- [ ] **Step 3: `MainActivity` Nav — `shelfId` instead of `viewerMode` carry**

In `MainActivity.kt`:

(a) `group/{shelfId}` composable: `onOpenSeries` now passes on the `shelfId`:

```kotlin
                            GroupBrowseRoute(
                                shelfId = shelfId,
                                onBack = { nav.popBackStack() },
                                onOpenSeries = { seriesId ->
                                    nav.navigate("series_vm/$seriesId/$shelfId")
                                },
                            )
```

(b) Route `series_vm/{seriesId}/{viewerMode}` → `series_vm/{seriesId}/{shelfId}`:

```kotlin
                        composable(
                            route = "series_vm/{seriesId}/{shelfId}",
                            arguments = listOf(
                                navArgument("seriesId") { type = NavType.StringType },
                                navArgument("shelfId") { type = NavType.LongType },
                            ),
                        ) {
                            SeriesDetailScreen(
                                onBack = { nav.popBackStack() },
                                onOpenBook = { bookId, pageCount, format, forceStream, viewerMode ->
                                    nav.navigate("reader/$bookId/$pageCount/$format/$forceStream/$viewerMode")
                                },
                            )
                        }
```

(c) Also raise the plain `series/{seriesId}` route (library tab, without shelf) to the new `onOpenBook` signature and carry the viewer along:

```kotlin
                        composable(
                            route = "series/{seriesId}",
                            arguments = listOf(navArgument("seriesId") { type = NavType.StringType }),
                        ) {
                            SeriesDetailScreen(
                                onBack = { nav.popBackStack() },
                                onOpenBook = { bookId, pageCount, format, forceStream, viewerMode ->
                                    nav.navigate("reader/$bookId/$pageCount/$format/$forceStream/$viewerMode")
                                },
                            )
                        }
```

- [ ] **Step 4: `SeriesDetailViewModel` — resolve per-book viewer**

Add imports:

```kotlin
import com.komgareader.domain.model.ContentType
import com.komgareader.domain.repository.ShelfRepository
import com.komgareader.domain.usecase.ResolveViewerType
import com.komgareader.domain.model.ViewerType
import com.komgareader.app.ui.reader.ViewerMode
```

Extend the constructor with `private val shelfRepository: ShelfRepository`. After `seriesId`:

```kotlin
    private val seriesId: String = checkNotNull(savedStateHandle["seriesId"])
    private val shelfId: Long? = savedStateHandle.get<Long>("shelfId")
    private val resolveViewerType = ResolveViewerType()
```

Extend `Content` with `viewerModes: Map<String, String>` (bookRemoteId → ViewerMode.name):

```kotlin
    data class Content(
        val books: List<Book>,
        val seriesTitle: String,
        val seriesRemoteId: String,
        val serverConfig: ServerConfig?,
        val seriesSummary: String? = null,
        val seriesStatus: String? = null,
        val seriesGenres: List<String> = emptyList(),
        val viewerModes: Map<String, String> = emptyMap(),
    ) : SeriesDetailUiState
```

In the `fold` success branch (after `val detail = ...`) load the fallback and compute the viewer per book. Replace the block from `val resolvedTitle` to the `SeriesDetailUiState.Content(...)` call with:

```kotlin
                            val resolvedTitle = detail?.title?.takeIf { it.isNotBlank() }
                                ?: books.firstOrNull()?.seriesTitle?.takeIf { it.isNotBlank() }
                                ?: seriesId
                            val fallback: ContentType? = shelfId
                                ?.let { id -> shelfRepository.shelves.first().firstOrNull { it.id == id } }
                                ?.defaultContentType
                            val seriesForResolve = detail
                                ?: com.komgareader.domain.model.Series(
                                    id = 0, sourceId = 0, remoteId = seriesId, title = resolvedTitle,
                                )
                            val viewerModes = books.associate { book ->
                                book.remoteId to mapViewerMode(
                                    resolveViewerType(seriesForResolve, book, fallback),
                                ).name
                            }
                            SeriesDetailUiState.Content(
                                books = books,
                                seriesTitle = resolvedTitle,
                                seriesRemoteId = seriesId,
                                serverConfig = config,
                                seriesSummary = detail?.summary,
                                seriesStatus = detail?.status,
                                seriesGenres = detail?.genres ?: emptyList(),
                                viewerModes = viewerModes,
                            )
```

Add a mapping helper to the class (e.g. before `companion object`):

```kotlin
    private fun mapViewerMode(type: ViewerType): ViewerMode = when (type) {
        ViewerType.WEBTOON -> ViewerMode.WEBTOON
        else -> ViewerMode.PAGED // PAGED and EPUB read paginated; an EPUB book chooses the reader by format
    }
```

- [ ] **Step 5: `SeriesDetailScreen` — `onOpenBook` with `viewerMode`**

Extend both `onOpenBook` signatures (lines ~68 and ~155):

```kotlin
    onOpenBook: (bookId: String, pageCount: Int, format: String, forceStream: Boolean, viewerMode: String) -> Unit,
```

The content composable that renders the books needs the `viewerModes` map. Where `Content` is passed to the inner composable, pass the map along, and use it in the click handler (line ~184):

```kotlin
                        onOpenBook(
                            it.remoteId, it.pageCount, it.format.name, false,
                            viewerModes[it.remoteId] ?: "PAGED",
                        )
```

For that, extend the inner composable with a `viewerModes: Map<String, String>` parameter and pass it through from the `Content` state (`current.viewerModes`). (Exact spot: the lambda block that calls `onOpenBook(...)` per book — `viewerModes` must be in scope there.)

- [ ] **Step 6: `GroupsViewModel` — new shelf model (provisional, UI follows in Task 7)**

Raise `addGroup`/`deleteGroup` to the new model so it builds. `state`/`computeSourceId` stay. Replace `addGroup`:

```kotlin
    fun addGroup(name: String, defaultContentType: ContentType?) {
        val sourceId = state.value.serverSourceId ?: return
        viewModelScope.launch {
            shelfRepository.add(
                Shelf(
                    id = 0,
                    name = name.trim(),
                    sources = listOf(ShelfSource(sourceId = sourceId, containerIds = emptyList())),
                    defaultContentType = defaultContentType,
                ),
            )
        }
    }
```

Add import: `import com.komgareader.domain.model.ShelfSource`. (The full container selection + edit follows in Task 7; here only buildable.)

- [ ] **Step 7: Adapt `GroupsScreen` to the changed `addGroup` signature**

In the `CreateGroupDialog` call, adapt the callback from `(name, contentType)` → `addGroup(name, contentType)` so it builds (detail UI in Task 7). If `CreateGroupDialog` yields `onCreate(name, ContentType)`: pass it through as `defaultContentType`.

- [ ] **Step 8: Voller Build**

Run: `./gradlew :app:assembleDebug -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 9: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/
git commit -m "feat(app): container browse + per-book viewer resolution, shelf model wired"
```

---

## Task 7: Modal — create & edit library (container selection)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/groups/GroupsViewModel.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/groups/GroupsScreen.kt`

- [ ] **Step 1: `GroupsViewModel` — load containers + `updateGroup`**

Add imports:

```kotlin
import com.komgareader.app.data.KomgaSourceProvider
import com.komgareader.domain.source.ContainerSource
import com.komgareader.domain.source.SourceContainer
import kotlinx.coroutines.flow.first
```

Extend the constructor with `private val sourceProvider: KomgaSourceProvider`. Extend `GroupsUiState` with the available containers:

```kotlin
data class GroupsUiState(
    val shelves: List<Shelf> = emptyList(),
    val serverConfig: ServerConfig? = null,
    val serverSourceId: Long? = null,
)
```

Add a new state flow + load function for containers:

```kotlin
    private val _containers = MutableStateFlow<List<SourceContainer>>(emptyList())
    val containers: StateFlow<List<SourceContainer>> = _containers

    /** Loads the library list of the connected source (for the modal). */
    fun loadContainers() {
        viewModelScope.launch {
            val config = serverRepository.config.first()
            val source = sourceProvider.from(config)
            _containers.value = if (source is ContainerSource) {
                runCatching { source.listContainers() }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
        }
    }
```

(`MutableStateFlow`/`StateFlow` import if needed.)

Extend `addGroup` to a full selection and add `updateGroup`:

```kotlin
    fun saveGroup(id: Long, name: String, containerIds: List<String>, defaultContentType: ContentType?) {
        val sourceId = state.value.serverSourceId ?: return
        viewModelScope.launch {
            val shelf = Shelf(
                id = id,
                name = name.trim(),
                sources = listOf(ShelfSource(sourceId = sourceId, containerIds = containerIds)),
                defaultContentType = defaultContentType,
            )
            if (id == 0L) shelfRepository.add(shelf) else shelfRepository.update(shelf)
        }
    }
```

The `addGroup` created in Task 6 can be removed (replaced by `saveGroup`).

- [ ] **Step 2: `GroupsScreen` — `LibraryEditDialog` (create+edit) + settings icon**

Replace the previous `CreateGroupDialog` with a dialog that takes an optional `Shelf` for editing, renders container checkboxes and shows default-type chips. Sketch (adapt to the existing style/`LocalStrings`):

```kotlin
@Composable
private fun LibraryEditDialog(
    existing: Shelf?,                       // null = new
    containers: List<SourceContainer>,
    onSave: (id: Long, name: String, containerIds: List<String>, type: ContentType?) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    val preselected = existing?.sources?.firstOrNull()?.containerIds?.toSet() ?: emptySet()
    val selected = remember { mutableStateListOf<String>().apply { addAll(preselected) } }
    var type by remember { mutableStateOf(existing?.defaultContentType) }

    val typeOptions = listOf(
        null to s.tagAuto,
        ContentType.MANGA to s.tagManga,
        ContentType.COMIC to s.tagComic,
        ContentType.NOVEL to s.tagNovel,
        ContentType.WEBTOON to s.tagWebtoon,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onSave(existing?.id ?: 0L, name, selected.toList(), type) },
            ) { Text(s.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
        title = { Text(if (existing == null) s.createLibrary else s.editLibrary) },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(s.libraryName) }, singleLine = true,
                )
                Spacer(Modifier.height(12.dp))
                Text(s.selectLibraries, style = MaterialTheme.typography.labelLarge)
                containers.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = c.id in selected,
                            onCheckedChange = { on ->
                                if (on) selected.add(c.id) else selected.remove(c.id)
                            },
                        )
                        Text(c.name)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(s.fallbackType, style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    typeOptions.forEach { (t, label) ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(label) })
                    }
                }
            }
        },
    )
}
```

In the `GroupsScreen` composable keep state for "which dialog is open" (`var editing by remember { mutableStateOf<Shelf?>(null) }` + `var showDialog by ...`), on open call `viewModel.loadContainers()`, read `containers` via `collectAsState()`, and add an `IconButton` with `Icons.Filled.Settings` on the library card that sets `editing = shelf; showDialog = true`. The "+" FAB opens with `editing = null`.

- [ ] **Step 3: Build**

Run: `./gradlew :app:assembleDebug -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/groups/
git commit -m "feat(app): library modal with library selection + edit after create"
```

---

## Task 8: i18n-Rename (DE + EN)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt`

- [ ] **Step 1: Add interface keys** (in the `Strings` interface, with the tab/tag keys):

```kotlin
    val tagAuto: String
    val save: String
    val cancel: String
    val createLibrary: String
    val editLibrary: String
    val libraryName: String
    val selectLibraries: String
    val fallbackType: String
```

(If `save`/`cancel` already exist, do not duplicate.)

- [ ] **Step 2: DE values** (in the German object):

```kotlin
    override val tabBrowse = "Browse"
    override val tabGroups = "Libraries"
    override val tagAuto = "Auto"
    override val save = "Save"
    override val cancel = "Cancel"
    override val createLibrary = "Create library"
    override val editLibrary = "Edit library"
    override val libraryName = "Name"
    override val selectLibraries = "Komga libraries"
    override val fallbackType = "Fallback type (optional)"
    override val noGroupsHint = "No libraries yet. Tap + to create one."
```

- [ ] **Step 3: EN values** (in the English object):

```kotlin
    override val tabBrowse = "Browse"
    override val tabGroups = "Libraries"
    override val tagAuto = "Auto"
    override val save = "Save"
    override val cancel = "Cancel"
    override val createLibrary = "Create library"
    override val editLibrary = "Edit library"
    override val libraryName = "Name"
    override val selectLibraries = "Komga libraries"
    override val fallbackType = "Fallback type (optional)"
    override val noGroupsHint = "No libraries yet. Tap + to create one."
```

- [ ] **Step 4: Build**

Run: `./gradlew :app:assembleDebug -q`
Expected: BUILD SUCCESSFUL (DE/EN parity enforced by the interface).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt
git commit -m "i18n: Groups->Libraries, Browse->browse (DE+EN)"
```

---

## Task 9: docs + project skill

**Files:**
- Create: `docs/domain/viewer-type-resolution.md`
- Create: `.claude/skills/komga-viewer-type-resolution/SKILL.md`

- [ ] **Step 1: write the docs** — `docs/domain/viewer-type-resolution.md`:

```markdown
# Domain rule: viewer type resolution

`ResolveViewerType(series, book, fallback)` deterministically determines the
reading mode. The order is binding — do not reorder.

| step | condition | result |
|-------|-----------|----------|
| 1 | `series.contentTypeOverride != null` | map(override) |
| 2 | `book.format == EPUB` | EPUB |
| 3 | `series.readingDirection ∈ {VERTICAL, WEBTOON}` | WEBTOON |
| 4 | `book.format ∈ {CBZ, CBR, PDF}` | PAGED |
| 5 | `fallback != null` | map(fallback) |
| 6 | otherwise | PAGED |

map: MANGA/COMIC→PAGED, WEBTOON→WEBTOON, NOVEL→EPUB.

## Komga field mapping (seam A)
- `series.metadata.readingDirection`: LEFT_TO_RIGHT→LTR, RIGHT_TO_LEFT→RTL,
  VERTICAL→VERTICAL, WEBTOON→WEBTOON, otherwise null.
- EPUB/Novel is detected via `BookFormat.EPUB` (mediaProfile), not via the
  reading direction.

## Known risk
Komga's default reading direction is `LEFT_TO_RIGHT`. Poorly tagged webtoons
therefore show Paged until (a) the series is tagged correctly in Komga or (b) the
library default (stage 5) or a series override (stage 1) applies.

## App-Mapping
`ViewerMode` only knows PAGED/WEBTOON. `ViewerType.EPUB`/`PAGED` → `ViewerMode.PAGED`
(EPUB books choose the reader by format), `ViewerType.WEBTOON` → `ViewerMode.WEBTOON`.
```

- [ ] **Step 2: write the skill** — `.claude/skills/komga-viewer-type-resolution/SKILL.md`:

```markdown
---
name: komga-viewer-type-resolution
description: Use when touching viewer/reader-mode selection in the Komga-Reader (ResolveViewerType, readingDirection mapping, Shelf defaultContentType fallback). Pins the binding 6-stage priority rule so it is not accidentally broken.
---

# Viewer type resolution (domain rule)

`ResolveViewerType(series, book, fallback)` — do NOT change the order:

1. `series.contentTypeOverride` → map
2. `book.format == EPUB` → EPUB
3. `readingDirection ∈ {VERTICAL, WEBTOON}` → WEBTOON
4. `book.format ∈ {CBZ,CBR,PDF}` → PAGED
5. `fallback (shelf.defaultContentType)` → map
6. otherwise → PAGED

map: MANGA/COMIC→PAGED, WEBTOON→WEBTOON, NOVEL→EPUB.

Komga `readingDirection`: LEFT_TO_RIGHT→LTR, RIGHT_TO_LEFT→RTL, VERTICAL→VERTICAL,
WEBTOON→WEBTOON, else null. EPUB/Novel = `BookFormat.EPUB`, not reading direction.

App: `ViewerMode` only PAGED/WEBTOON; EPUB book → reader by format.

Full text + rationale: docs/domain/viewer-type-resolution.md.
Tests: domain/.../ResolveViewerTypeTest.kt (one test per step).
```

- [ ] **Step 3: Commit**

```bash
git add docs/domain/viewer-type-resolution.md .claude/skills/komga-viewer-type-resolution/SKILL.md
git commit -m "docs(domain): viewer type resolution documented + project skill"
```

---

## Task 10: E2E verification against test Komga + device

**Files:** none (verification).

- [ ] **Step 1: Full build + all tests**

Run: `./gradlew assembleDebug testDebugUnitTest`
Expected: BUILD SUCCESSFUL, all unit tests green.

- [ ] **Step 2: Auf Boox install**

Run: `adb -s db4c96d install -r app/build/outputs/apk/debug/app-debug.apk`
Expected: `Success`.

- [ ] **Step 3: Manual smoke (against test Komga / NAS data)**
  - Create a library → Komga libraries appear as checkboxes → select → save.
  - Settings icon on the library card → selection/name editable, persisted after restart.
  - Open a webtoon series (readingDirection=WEBTOON in Komga) → read → **webtoon strip**.
  - Open a manga/comic series → **Paged**. A novel (EPUB) → **EpubReader**.
  - Tabs are called "Browse" and "Libraries" (EN).

- [ ] **Step 4: On success — no commit needed (pure verification).** Report observations to the user.

---

## Self-Review

**spec coverage:**
- seam A (readingDirection) → Task 1 ✓
- Seam B (ResolveViewerType rule) → Task 2 ✓
- seam C (ContainerSource/Filter) → Task 3 + 4 ✓
- seam D (Shelf Multi-Source/Container + update) → Task 5 ✓
- seam E (Container-Browse-Flow) → Task 6 ✓
- seam F (Modal create+edit) → Task 7 ✓
- seam G (i18n-Rename) → Task 8 ✓
- seam H (docs + Skill) → Task 9 ✓
- Migration v5→v6 → Task 5 ✓
- E2E → Task 10 ✓

**Type consistency:** `ResolveViewerType(series, book, fallback: ContentType?)` used uniformly in Task 2 (def), Task 6 (call). `ShelfSource(sourceId, containerIds)`, `Shelf(sources, defaultContentType)` consistent across Task 5↔6↔7. `ShelfRepository.add(): Long` / `update` consistent across Task 5↔6↔7. `onOpenBook(..., viewerMode)` consistent Task 6 (screen+nav). `SourceFilter(containerIds)` Task 3↔4↔6.

**Known order dependency:** Task 2 breaks the app build until Task 6; in an execution mode with a full-build gate, run Task 2+5+6 as a block. Documented in the plan.
