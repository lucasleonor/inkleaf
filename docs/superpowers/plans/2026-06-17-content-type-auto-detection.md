# Content-Type Auto-Detection Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Automatically suggest the content type (MANGA/COMIC/WEBTOON) of a series from real image signals, closing the manga-vs-comic gap in viewer resolution without weakening its determinism.

**Architecture:** Pure decision logic + pure measurement helpers in `domain` (source-agnostic, JVM-unit-tested). Imperative image extraction (Android `BitmapFactory`) as a thin shell in `app`. The suggestion is persisted in its own Room table (parallel to the manual override) and flows into `ResolveViewerType` as a new, low-priority stage — manual override + server `readingDirection` + library default still outrank it.

**Tech Stack:** Kotlin, Room, Hilt, Jetpack Compose, JUnit/kotlin.test. No new dependency.

## Global Constraints

- Code-facing artifacts (comments/KDoc/docs/commits) **always English**; UI text via i18n **de+en**.
- Real umlauts/ss wherever the text is German.
- `domain` does **not** depend on Android/network/source. Pure logic there, pure unit tests.
- Seam A stays intact: no concrete source type in `domain`/ViewModel constructor; image bytes via `BrowsableSource.openPage`/`downloadFile`.
- Room migration **additive** with `@ColumnInfo` parity — avoid destructive wipes (`room-migration-destructive-pitfall`).
- E-Ink design language + animation gating in all UI work.
- Invariant 4 (deterministic viewer resolution) holds: auto-detection is only a **pre-persisted suggestion** in its own stage.

---

## File Structure

**domain (pure):**
- Create `domain/.../model/ContentSignals.kt` — `PageSample`, `ContentSignals` value objects.
- Create `domain/.../usecase/MeasureGrayFraction.kt` — pure pixel gray fraction over `IntArray`.
- Create `domain/.../usecase/SuggestContentType.kt` — pure cascade `ContentSignals → ContentType?`.
- Modify `domain/.../usecase/ResolveViewerType.kt` — new param `auto`, new stage 5.
- Create `domain/.../repository/SeriesAutoTypeRepository.kt` — persistence interface.

**data:**
- Modify `data/.../db/Entities.kt` — `SeriesAutoTypeEntity`.
- Create `data/.../db/SeriesAutoTypeDao.kt`.
- Modify `data/.../db/AppDatabase.kt` — Entity+DAO, v20→21, `MIGRATION_20_21`.
- Create `data/.../repository/RoomSeriesAutoTypeRepository.kt`.
- Modify `data/.../di/DataModule.kt` — DAO+Repo provide, Register the migration.

**app (shell):**
- Create `app/.../data/ContentTypeDetector.kt` — @Singleton: samples pages, decodes, measures, suggests, persists.
- Modify `app/.../ui/series/SeriesDetailViewModel.kt` — read auto type + pass it to `resolveViewerType` + trigger detection lazily.

**docs:**
- Modify `docs/domain/viewer-type-resolution.md`, `.claude/skills/komga-viewer-type-resolution/SKILL.md`, `CLAUDE.md` (invariant 4).

---

## Task 1: Reine Graufraktion-Messung (domain)

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/usecase/MeasureGrayFraction.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/usecase/MeasureGrayFractionTest.kt`

**Interfaces:**
- Produces: `fun measureGrayFraction(pixels: IntArray, satEps: Int = 16): Float` — fraction (0f..1f) of ARGB pixels whose saturation (`max(r,g,b) - min(r,g,b)`) `< satEps`. Empty array → `0f`.

- [ ] **Step 1: Failing test**

```kotlin
package com.komgareader.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals

class MeasureGrayFractionTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test fun `all-gray pixels yield 1`() {
        val px = intArrayOf(argb(10, 10, 10), argb(200, 200, 200), argb(0, 0, 0))
        assertEquals(1f, measureGrayFraction(px))
    }

    @Test fun `all-colorful pixels yield 0`() {
        val px = intArrayOf(argb(200, 10, 10), argb(10, 200, 10), argb(10, 10, 200))
        assertEquals(0f, measureGrayFraction(px))
    }

    @Test fun `half gray yields one half`() {
        val px = intArrayOf(argb(50, 50, 50), argb(200, 10, 10))
        assertEquals(0.5f, measureGrayFraction(px))
    }

    @Test fun `near-gray within eps counts as gray`() {
        val px = intArrayOf(argb(100, 108, 95)) // span 13 < 16
        assertEquals(1f, measureGrayFraction(px))
    }

    @Test fun `empty array yields zero`() {
        assertEquals(0f, measureGrayFraction(intArrayOf()))
    }
}
```

- [ ] **Step 2: Run, verify FAIL** — `./gradlew :domain:test --tests "*MeasureGrayFractionTest"` → unresolved reference `measureGrayFraction`.

- [ ] **Step 3: Implement**

```kotlin
package com.komgareader.domain.usecase

/**
 * Fraction (0f..1f) of ARGB [pixels] that are effectively grayscale: channel span
 * `max(r,g,b) - min(r,g,b)` below [satEps]. Pure; usable on any pixel buffer. Empty
 * buffer yields 0f (no evidence either way — callers treat as "undecidable").
 */
fun measureGrayFraction(pixels: IntArray, satEps: Int = 16): Float {
    if (pixels.isEmpty()) return 0f
    var gray = 0
    for (p in pixels) {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        val span = maxOf(r, g, b) - minOf(r, g, b)
        if (span < satEps) gray++
    }
    return gray.toFloat() / pixels.size
}
```

- [ ] **Step 4: Run, verify PASS** — `./gradlew :domain:test --tests "*MeasureGrayFractionTest"` → PASS.

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/usecase/MeasureGrayFraction.kt domain/src/test/kotlin/com/komgareader/domain/usecase/MeasureGrayFractionTest.kt
git commit -m "feat(domain): pure grayscale-fraction pixel measure"
```

---

## Task 2: signal value objects + pure suggestion cascade (domain)

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/ContentSignals.kt`
- Create: `domain/src/main/kotlin/com/komgareader/domain/usecase/SuggestContentType.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/usecase/SuggestContentTypeTest.kt`

**Interfaces:**
- Consumes: nothing from earlier tasks (pure via value objects).
- Produces:
  - `data class PageSample(val widthPx: Int, val heightPx: Int, val grayFraction: Float)`
  - `data class ContentSignals(val samples: List<PageSample>)`
  - `class SuggestContentType { operator fun invoke(signals: ContentSignals): ContentType? }`
  - Constants: `WEBTOON_MIN_ASPECT = 3.0f`, `MANGA_MIN_GRAY = 0.92f`, `COMIC_MAX_GRAY = 0.60f`.

- [ ] **Step 1: Failing test**

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.ContentSignals
import com.komgareader.domain.model.ContentType
import com.komgareader.domain.model.PageSample
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SuggestContentTypeTest {
    private val suggest = SuggestContentType()
    private fun signals(vararg s: PageSample) = ContentSignals(s.toList())
    // 1000x1500 = aspect 1.5 (normal page); 800x4000 = aspect 5 (strip)
    private fun page(w: Int, h: Int, gray: Float) = PageSample(w, h, gray)

    @Test fun `empty samples yield null`() {
        assertNull(suggest(ContentSignals(emptyList())))
    }

    @Test fun `tall strips yield WEBTOON`() {
        val r = suggest(signals(page(800, 4000, 0.9f), page(800, 5000, 0.2f)))
        assertEquals(ContentType.WEBTOON, r)
    }

    @Test fun `grayscale normal pages yield MANGA`() {
        val r = suggest(signals(page(1000, 1500, 0.98f), page(1000, 1500, 0.95f), page(1000, 1500, 0.99f)))
        assertEquals(ContentType.MANGA, r)
    }

    @Test fun `colorful normal pages yield COMIC`() {
        val r = suggest(signals(page(1000, 1500, 0.2f), page(1000, 1500, 0.1f), page(1000, 1500, 0.3f)))
        assertEquals(ContentType.COMIC, r)
    }

    @Test fun `ambiguous mid-saturation yields null`() {
        val r = suggest(signals(page(1000, 1500, 0.75f), page(1000, 1500, 0.8f)))
        assertNull(r)
    }

    @Test fun `aspect ratio uses median so one tall outlier does not flip`() {
        // two normal grayscale pages + one tall outlier -> median aspect ~1.5 -> not webtoon, gray -> MANGA
        val r = suggest(signals(page(1000, 1500, 0.97f), page(1000, 1500, 0.96f), page(800, 6000, 0.9f)))
        assertEquals(ContentType.MANGA, r)
    }
}
```

- [ ] **Step 2: Run, verify FAIL** — `./gradlew :domain:test --tests "*SuggestContentTypeTest"`.

- [ ] **Step 3a: ContentSignals.kt**

```kotlin
package com.komgareader.domain.model

/** One sampled interior page: pixel dimensions + grayscale fraction (0f..1f). */
data class PageSample(val widthPx: Int, val heightPx: Int, val grayFraction: Float)

/**
 * pixels-derived signals for content-type detection. Source-agnostic: any source's
 * sampled interior pages feed this; the decision is pure (see [com.komgareader.domain.usecase.SuggestContentType]).
 */
data class ContentSignals(val samples: List<PageSample>)
```

- [ ] **Step 3b: SuggestContentType.kt**

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.ContentSignals
import com.komgareader.domain.model.ContentType

/**
 * Pure content-type suggestion from sampled interior pages. Returns `null` when the
 * evidence is inconclusive — callers must NOT guess. Order strong → weak:
 *   1. median page aspect (h/w) >= [WEBTOON_MIN_ASPECT]  -> WEBTOON (long strips)
 *   2. median gray fraction    >= [MANGA_MIN_GRAY]       -> MANGA  (B/W interior)
 *   3. median gray fraction    <= [COMIC_MAX_GRAY]       -> COMIC  (coloured interior)
 *   4. otherwise -> null (ambiguous mid band)
 *
 * Medians (not means) so a single coloured spread / tall outlier cannot flip the verdict.
 * Grayscale decides B/W-vs-colour ONLY — never reading direction (RTL stays metadata-driven).
 */
class SuggestContentType {
    operator fun invoke(signals: ContentSignals): ContentType? {
        val samples = signals.samples
        if (samples.isEmpty()) return null
        val medianAspect = samples
            .map { it.heightPx.toFloat() / it.widthPx.toFloat() }
            .median()
        if (medianAspect >= WEBTOON_MIN_ASPECT) return ContentType.WEBTOON
        val medianGray = samples.map { it.grayFraction }.median()
        if (medianGray >= MANGA_MIN_GRAY) return ContentType.MANGA
        if (medianGray <= COMIC_MAX_GRAY) return ContentType.COMIC
        return null
    }

    private fun List<Float>.median(): Float {
        val sorted = sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2f
    }

    companion object {
        const val WEBTOON_MIN_ASPECT = 3.0f
        const val MANGA_MIN_GRAY = 0.92f
        const val COMIC_MAX_GRAY = 0.60f
    }
}
```

- [ ] **Step 4: Run, verify PASS.**

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/model/ContentSignals.kt domain/src/main/kotlin/com/komgareader/domain/usecase/SuggestContentType.kt domain/src/test/kotlin/com/komgareader/domain/usecase/SuggestContentTypeTest.kt
git commit -m "feat(domain): pure content-type suggestion cascade from page samples"
```

---

## Task 3: `ResolveViewerType` new auto stage (domain)

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/usecase/ResolveViewerType.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/usecase/ResolveViewerTypeTest.kt`

**Interfaces:**
- Produces: `operator fun invoke(series, book, fallback: ContentType?, auto: ContentType? = null): ViewerType`. New stage **5** (auto) between library default (4) and format default (now 6). Default `auto = null` → existing call sites/tests compile unchanged.

- [ ] **Step 1: Failing tests** — append to `ResolveViewerTypeTest.kt`:

```kotlin
    @Test fun `step 5 — auto suggestion applies without override, direction or library`() {
        val result = resolve(series(), book(BookFormat.CBZ), fallback = null, auto = ContentType.MANGA)
        assertEquals(ViewerType.PAGED, result) // MANGA -> PAGED
    }

    @Test fun `step 5 — auto suggestion WEBTOON yields WEBTOON for CBZ`() {
        val result = resolve(series(), book(BookFormat.CBZ), fallback = null, auto = ContentType.WEBTOON)
        assertEquals(ViewerType.WEBTOON, result)
    }

    @Test fun `library default beats auto suggestion`() {
        val result = resolve(series(), book(BookFormat.CBZ), fallback = ContentType.COMIC, auto = ContentType.MANGA)
        assertEquals(ViewerType.COMIC, result)
    }

    @Test fun `manual override beats auto suggestion`() {
        val result = resolve(series(override = ContentType.COMIC), book(BookFormat.CBZ), fallback = null, auto = ContentType.WEBTOON)
        assertEquals(ViewerType.COMIC, result)
    }

    @Test fun `server reading direction beats auto suggestion`() {
        val result = resolve(series(direction = ReadingDirection.WEBTOON), book(BookFormat.CBZ), fallback = null, auto = ContentType.MANGA)
        assertEquals(ViewerType.WEBTOON, result)
    }
```

Helper `resolve` is `private val resolve = ResolveViewerType()` and is invoked via `operator` → the new calls with `auto =` use the default param. If the existing test helper had its own wrapper function: here `resolve(...)` is called directly as `ResolveViewerType.invoke`, no wrapper needed.

- [ ] **Step 2: Run, verify FAIL** — `./gradlew :domain:test --tests "*ResolveViewerTypeTest"` → no value passed for `auto` is fine (default), tests fail because the logic ignores `auto` (e.g. `step 5 WEBTOON` yields PAGED).

- [ ] **Step 3: Implement** — modify `ResolveViewerType.invoke`:

```kotlin
    operator fun invoke(
        series: Series,
        book: Book,
        fallback: ContentType?,
        auto: ContentType? = null,
    ): ViewerType {
        series.contentTypeOverride?.let { return map(it) }
        if (book.format == BookFormat.EPUB) return ViewerType.NOVEL
        if (series.readingDirection == ReadingDirection.VERTICAL ||
            series.readingDirection == ReadingDirection.WEBTOON
        ) {
            return ViewerType.WEBTOON
        }
        fallback?.let { return map(it) }
        auto?.let { return map(it) }
        if (book.format == BookFormat.CBZ ||
            book.format == BookFormat.CBR ||
            book.format == BookFormat.PDF
        ) {
            return ViewerType.PAGED
        }
        return ViewerType.PAGED
    }
```

Update the KDoc above (stage list) to 7 stages (auto = stage 5, renumbering).

- [ ] **Step 4: Run, verify PASS** — `./gradlew :domain:test --tests "*ResolveViewerTypeTest"`.

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/usecase/ResolveViewerType.kt domain/src/test/kotlin/com/komgareader/domain/usecase/ResolveViewerTypeTest.kt
git commit -m "feat(domain): add auto-suggestion stage to ResolveViewerType"
```

---

## Task 4: persistence interface (domain)

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/repository/SeriesAutoTypeRepository.kt`

**Interfaces:**
- Produces:
```kotlin
interface SeriesAutoTypeRepository {
    suspend fun get(sourceId: Long, seriesRemoteId: String): ContentType?
    suspend fun detectorVersion(sourceId: Long, seriesRemoteId: String): Int?
    suspend fun set(sourceId: Long, seriesRemoteId: String, type: ContentType?, detectorVersion: Int)
}
```

- [ ] **Step 1: Create file** (no own unit test — pure interface; behavior is built in the Room task)

```kotlin
package com.komgareader.domain.repository

import com.komgareader.domain.model.ContentType

/**
 * Persists the *auto-detected* content-type suggestion per series (source-agnostic via
 * [sourceId] + [seriesRemoteId]). Separate from the manual SeriesOverrideRepository: this
 * is a heuristic guess that the user / server metadata / library tag all outrank. The
 * stored [detectorVersion] lets re-detection be idempotent and re-runnable after an
 * algorithm bump without touching manual overrides.
 */
interface SeriesAutoTypeRepository {
    /** Detected type, or `null` if none stored. */
    suspend fun get(sourceId: Long, seriesRemoteId: String): ContentType?

    /** Detector version that produced the stored value, or `null` if none stored. */
    suspend fun detectorVersion(sourceId: Long, seriesRemoteId: String): Int?

    /** Stores ([type] != null) or clears ([type] == null) the detected type. */
    suspend fun set(sourceId: Long, seriesRemoteId: String, type: ContentType?, detectorVersion: Int)
}
```

- [ ] **Step 2: Build** — `./gradlew :domain:compileKotlin` → success.

- [ ] **Step 3: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/repository/SeriesAutoTypeRepository.kt
git commit -m "feat(domain): SeriesAutoTypeRepository interface"
```

---

## Task 5: Room persistence — entity, DAO, migration, repo, DI (data)

**Files:**
- Modify: `data/src/main/kotlin/com/komgareader/data/db/Entities.kt`
- Create: `data/src/main/kotlin/com/komgareader/data/db/SeriesAutoTypeDao.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt`
- Create: `data/src/main/kotlin/com/komgareader/data/repository/RoomSeriesAutoTypeRepository.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/di/DataModule.kt`
- Test: `data/src/androidTest/kotlin/com/komgareader/data/db/SeriesAutoTypeDaoTest.kt`

**Interfaces:**
- Consumes: `SeriesAutoTypeRepository` (Task 4).
- Produces: table `series_auto_types(sourceId, seriesRemoteId, contentType, detectorVersion)`, PK `(sourceId, seriesRemoteId)`; `RoomSeriesAutoTypeRepository`; `MIGRATION_20_21`; DB version **21**.

- [ ] **Step 1: Entity** — append to `Entities.kt` (next to `SeriesOverrideEntity`):

```kotlin
@Entity(tableName = "series_auto_types", primaryKeys = ["sourceId", "seriesRemoteId"])
data class SeriesAutoTypeEntity(
    val sourceId: Long,
    val seriesRemoteId: String,
    /** ContentType enum name; row absent when undecidable. */
    val contentType: String,
    val detectorVersion: Int,
)
```

- [ ] **Step 2: DAO** — `SeriesAutoTypeDao.kt`:

```kotlin
package com.komgareader.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface SeriesAutoTypeDao {
    @Query("SELECT * FROM series_auto_types WHERE sourceId = :sourceId AND seriesRemoteId = :seriesRemoteId")
    suspend fun get(sourceId: Long, seriesRemoteId: String): SeriesAutoTypeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(e: SeriesAutoTypeEntity)

    @Query("DELETE FROM series_auto_types WHERE sourceId = :sourceId AND seriesRemoteId = :seriesRemoteId")
    suspend fun delete(sourceId: Long, seriesRemoteId: String)
}
```

- [ ] **Step 3: AppDatabase** — add the entity to `entities = [...]`, `version = 21`, `abstract fun seriesAutoTypeDao(): SeriesAutoTypeDao`, and `MIGRATION_20_21` next to `MIGRATION_19_20`:

```kotlin
/** v20 -> v21: series_auto_types (detected content-type suggestion per series). */
val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `series_auto_types` (
                `sourceId` INTEGER NOT NULL,
                `seriesRemoteId` TEXT NOT NULL,
                `contentType` TEXT NOT NULL,
                `detectorVersion` INTEGER NOT NULL,
                PRIMARY KEY(`sourceId`, `seriesRemoteId`)
            )""".trimIndent(),
        )
    }
}
```

- [ ] **Step 4: Repo impl** — `RoomSeriesAutoTypeRepository.kt`:

```kotlin
package com.komgareader.data.repository

import com.komgareader.data.db.SeriesAutoTypeDao
import com.komgareader.data.db.SeriesAutoTypeEntity
import com.komgareader.domain.model.ContentType
import com.komgareader.domain.repository.SeriesAutoTypeRepository

class RoomSeriesAutoTypeRepository(private val dao: SeriesAutoTypeDao) : SeriesAutoTypeRepository {
    override suspend fun get(sourceId: Long, seriesRemoteId: String): ContentType? =
        dao.get(sourceId, seriesRemoteId)?.let { runCatching { ContentType.valueOf(it.contentType) }.getOrNull() }

    override suspend fun detectorVersion(sourceId: Long, seriesRemoteId: String): Int? =
        dao.get(sourceId, seriesRemoteId)?.detectorVersion

    override suspend fun set(sourceId: Long, seriesRemoteId: String, type: ContentType?, detectorVersion: Int) {
        if (type == null) dao.delete(sourceId, seriesRemoteId)
        else dao.put(SeriesAutoTypeEntity(sourceId, seriesRemoteId, type.name, detectorVersion))
    }
}
```

- [ ] **Step 5: DI** — in `DataModule.kt`: register migration `MIGRATION_20_21` in `addMigrations(...)`; provide DAO + repo (same pattern as `seriesOverrideDao`/`RoomSeriesOverrideRepository` — look it up exactly and mirror it).

- [ ] **Step 6: DAO androidTest** (mirrors existing DAO tests, e.g. `DownloadDaoSourceIdTest`):

```kotlin
package com.komgareader.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
class SeriesAutoTypeDaoTest {
    private lateinit var db: AppDatabase
    private lateinit var dao: SeriesAutoTypeDao

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
        dao = db.seriesAutoTypeDao()
    }
    @After fun tearDown() = db.close()

    @Test fun put_then_get_roundtrips() = runBlocking {
        dao.put(SeriesAutoTypeEntity(1L, "S1", "MANGA", 1))
        val e = dao.get(1L, "S1")
        assertEquals("MANGA", e?.contentType)
        assertEquals(1, e?.detectorVersion)
    }

    @Test fun delete_removes_row() = runBlocking {
        dao.put(SeriesAutoTypeEntity(1L, "S1", "COMIC", 1))
        dao.delete(1L, "S1")
        assertNull(dao.get(1L, "S1"))
    }
}
```

- [ ] **Step 7: Build + test** — `./gradlew :data:compileDebugKotlin` (compile) + `:data:test`. androidTest needs an emulator; if none is running, note the build success as evidence and mark androidTest as device-bound.

- [ ] **Step 8: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/db/Entities.kt data/src/main/kotlin/com/komgareader/data/db/SeriesAutoTypeDao.kt data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt data/src/main/kotlin/com/komgareader/data/repository/RoomSeriesAutoTypeRepository.kt data/src/main/kotlin/com/komgareader/data/di/DataModule.kt data/src/androidTest/kotlin/com/komgareader/data/db/SeriesAutoTypeDaoTest.kt
git commit -m "feat(data): persist detected content-type in series_auto_types (v20->21)"
```

---

## Task 6: image sampler shell (app)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/data/ContentTypeDetector.kt`

**Interfaces:**
- Consumes: `SuggestContentType`, `ContentSignals`, `PageSample`, `measureGrayFraction`, `SeriesAutoTypeRepository`, `BrowsableSource` (via `ActiveSource.get`).
- Produces: `class ContentTypeDetector { suspend fun detectIfNeeded(source: BrowsableSource, seriesRemoteId: String, books: List<Book>) }` — idempotent via `detectorVersion`; writes the suggestion (or deletes it on `null`).
- Constant `DETECTOR_VERSION = 1`.

- [ ] **Step 1: Implement** (no unit test — `BitmapFactory` is Android framework; the pure logic is tested in Tasks 1/2. Build-verified.)

```kotlin
package com.komgareader.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.komgareader.domain.model.Book
import com.komgareader.domain.model.ContentSignals
import com.komgareader.domain.model.PageSample
import com.komgareader.domain.repository.SeriesAutoTypeRepository
import com.komgareader.domain.source.BrowsableSource
import com.komgareader.domain.usecase.SuggestContentType
import com.komgareader.domain.usecase.measureGrayFraction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Imperative shell for content-type auto-detection (seam-respecting: pages flow through
 * [BrowsableSource.openPage]). Samples a few interior pages, decodes them downsampled,
 * measures grayscale fraction + aspect via the pure domain helpers, and persists the
 * [SuggestContentType] verdict. Idempotent: skips when a fresh-version row already exists.
 * Runs off the read path (caller launches it in the background).
 */
@Singleton
class ContentTypeDetector @Inject constructor(
    private val autoTypes: SeriesAutoTypeRepository,
) {
    private val suggest = SuggestContentType()

    suspend fun detectIfNeeded(source: BrowsableSource, seriesRemoteId: String, books: List<Book>) {
        if (autoTypes.detectorVersion(source.id, seriesRemoteId) == DETECTOR_VERSION) return
        val book = books.firstOrNull { it.format.isImageArchive() } ?: return
        val signals = runCatching { sample(source, book) }.getOrNull() ?: return
        val verdict = suggest(signals)
        autoTypes.set(source.id, seriesRemoteId, verdict, DETECTOR_VERSION)
    }

    private suspend fun sample(source: BrowsableSource, book: Book): ContentSignals = withContext(Dispatchers.IO) {
        val refs = source.pages(book.remoteId)
        if (refs.isEmpty()) return@withContext ContentSignals(emptyList())
        // Skip cover (index 0): covers are often coloured even in B/W manga.
        val interior = refs.drop(1)
        if (interior.isEmpty()) return@withContext ContentSignals(emptyList())
        val pick = listOf(0.25, 0.5, 0.75)
            .map { (it * (interior.size - 1)).toInt() }
            .distinct()
            .map { interior[it] }
        val samples = pick.mapNotNull { ref ->
            val bytes = runCatching { source.openPage(ref) }.getOrNull() ?: return@mapNotNull null
            decodeSample(bytes)
        }
        ContentSignals(samples)
    }

    private fun decodeSample(bytes: ByteArray): PageSample? {
        // Bounds first to size the downsample, then decode small for cheap pixel stats.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        val target = 200 // px on the long edge for stats
        val sample = maxOf(1, maxOf(w, h) / target)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        return try {
            val pixels = IntArray(bmp.width * bmp.height)
            bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            PageSample(widthPx = w, heightPx = h, grayFraction = measureGrayFraction(pixels))
        } finally {
            bmp.recycle()
        }
    }

    private fun com.komgareader.domain.model.BookFormat.isImageArchive() =
        this == com.komgareader.domain.model.BookFormat.CBZ ||
            this == com.komgareader.domain.model.BookFormat.CBR ||
            this == com.komgareader.domain.model.BookFormat.PDF

    companion object { const val DETECTOR_VERSION = 1 }
}
```

- [ ] **Step 2: Build** — `./gradlew :app:compileDebugKotlin` → success.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/data/ContentTypeDetector.kt
git commit -m "feat(app): ContentTypeDetector samples interior pages off the read path"
```

---

## Task 7: wiring in SeriesDetailViewModel (app)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailViewModel.kt`

**Interfaces:**
- Consumes: `ContentTypeDetector` (Task 6), `SeriesAutoTypeRepository` (Task 4).
- Produces: the auto type flows as `auto` arg into `resolveViewerType`; detection triggered lazily.

- [ ] **Step 1: Constructor** — inject `SeriesAutoTypeRepository` + `ContentTypeDetector` (next to `overrideRepository`). Both are Hilt-provided (repo from DataModule, detector @Inject @Singleton).

- [ ] **Step 2: Resolution** — in the `baseState` flow after `val manualType = ...`:

```kotlin
                            val autoType: ContentType? = autoTypeRepository.get(source.id, seriesId)
                            val viewerModes = books.associate { book ->
                                book.remoteId to mapViewerMode(
                                    resolveViewerType(seriesForResolve, book, effectiveType, autoType),
                                ).name
                            }
```

- [ ] **Step 3: Lazy trigger** — after building the `Content` state (or at the flow edge) in `viewModelScope` without blocking the state:

```kotlin
                            // Detect off the read path; result lands on next open via autoTypeRepository.
                            if (autoType == null) {
                                viewModelScope.launch {
                                    runCatching { detector.detectIfNeeded(source, seriesId, books) }
                                }
                            }
```

(Placement: inside the `fold` success branch, before the `SeriesDetailUiState.Content(...)` return — `books`/`source`/`seriesId` are in scope there. `viewModelScope.launch` + `import kotlinx.coroutines.launch` if needed.)

- [ ] **Step 4: Build** — `./gradlew :app:compileDebugKotlin` → success.

- [ ] **Step 5: Full build + domain tests** — `./gradlew :domain:test :app:assembleDebug` → green.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailViewModel.kt
git commit -m "feat(app): wire auto content-type suggestion into series resolution"
```

---

## Task 8: doc maintenance (komga-doc-sync)

**Files:**
- Modify: `docs/domain/viewer-type-resolution.md`
- Modify: `.claude/skills/komga-viewer-type-resolution/SKILL.md`
- Modify: `CLAUDE.md` (invariant 4)

- [ ] **Step 1:** In `viewer-type-resolution.md` + SKILL.md document the new **stage 5 (auto)**, renumber stages 5/6 → 6/7, explain the `auto` param + `series_auto_types` table + detector source (pixel sampler). Clarify: auto only beats the format default, NOT manual/server/library; gray ⇒ B/W-vs-colour, never reading direction.

- [ ] **Step 2:** Extend CLAUDE.md invariant 4: "deterministic; auto-detection only as a pre-persisted suggestion (own stage 5); manual override + server `readingDirection` + library default outrank it".

- [ ] **Step 3: Commit**

```bash
git add docs/domain/viewer-type-resolution.md .claude/skills/komga-viewer-type-resolution/SKILL.md CLAUDE.md
git commit -m "docs: document auto content-type suggestion stage"
```

---

## Verification Summary

- `./gradlew :domain:test` — all pure tests green (Tasks 1–3).
- `./gradlew :app:assembleDebug` — full app build green (Tasks 6–7).
- `:data` androidTest (`SeriesAutoTypeDaoTest`) — emulator-bound; if no device, noted as device-bound.
- **Real E2E** (B/W manga → MANGA, colour comic → COMIC, strip → WEBTOON against a local test Komga/emulator) is **device-/image-bound** and possibly open in this run — like other features in the repo marked that way. pixels math + cascade are verified via the pure unit tests.

## Self-review notes

- Spec coverage: webtoon (aspect), manga vs comic (gray level), determinism (own low stage), persistence/idempotence (detectorVersion) — all in tasks.
- ComicInfo parsing + language tiebreaker deliberately **out of scope** (v1) — Komga `readingDirection` covers the manga-RTL server case, gray level covers manga-vs-comic. Additive follow-up extension.
- Type consistency: `SuggestContentType`/`ContentSignals`/`PageSample`/`measureGrayFraction`/`SeriesAutoTypeRepository`/`ContentTypeDetector.DETECTOR_VERSION` named identically across tasks.
