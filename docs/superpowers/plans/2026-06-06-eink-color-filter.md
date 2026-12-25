# E-Ink-color filter Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Filter all images shown in the app (covers + reader pages) centrally via a selectable
ColorMatrix profile, so colors look more true-to-original on the Kaleido-3 E-ink display.

**Architecture:** A Compose `colorFilter` seam: a `CompositionLocal<ColorFilter?>` from the
active `ColorProfile`, read by two thin wrappers (`FilteredAsyncImage`/`FilteredImage`),
through which all image call sites flow. Profiles in a new Room table (CRUD), active pointer
in the existing settings KV table. Pure matrix math in the `domain` module (test-driven).

**Tech Stack:** Kotlin, Jetpack Compose, Coil, Room, Hilt, kotlin.test (JUnit5) for domain unit tests,
androidTest (instrumented) for Room/migration.

**Spec:** `docs/superpowers/specs/2026-06-06-eink-color-filter-design.md`

**Conventions (binding):**
- Real umlaut characters everywhere (code comments, strings, commits). Never ae/oe/ue/ss.
- E-ink design language: flat, hairline/strongBorder instead of shadows, no animation, monochrome.
- Bash commands as one-liners without newlines.
- commit footer: `Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>`.
- Visible text only via `i18n` (DE+EN, maintain both objects + interface).

---

### Task 1: Verify baseline

**Files:** no change.

- [ ] **Step 1: Build + domain tests green as the starting point**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :domain:test :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL. If not: STOP, report baseline breakage, do not continue.

---

### Task 2: Domain — `ColorProfile` + `buildColorMatrix` (pure, test-driven)

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/ColorProfile.kt`
- Create: `domain/src/main/kotlin/com/komgareader/domain/color/ColorFilterMatrix.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/color/ColorFilterMatrixTest.kt`

- [ ] **Step 1: write a failing test**

`domain/src/test/kotlin/com/komgareader/domain/color/ColorFilterMatrixTest.kt`:
```kotlin
package com.komgareader.domain.color

import kotlin.test.Test
import kotlin.test.assertEquals

class ColorFilterMatrixTest {

    private val tol = 1e-4f

    @Test
    fun `neutral values yield the identity matrix`() {
        val m = buildColorMatrix(saturation = 1f, contrast = 1f, brightness = 0f)
        val expected = floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
        expected.forEachIndexed { i, v -> assertEquals(v, m[i], tol, "Index $i") }
    }

    @Test
    fun `saturation 0 maps every channel to the Rec709 luma`() {
        val m = buildColorMatrix(saturation = 0f, contrast = 1f, brightness = 0f)
        // R row == G row == B row == luminance weights
        listOf(0, 5, 10).forEach { row ->
            assertEquals(0.213f, m[row + 0], tol)
            assertEquals(0.715f, m[row + 1], tol)
            assertEquals(0.072f, m[row + 2], tol)
        }
    }

    @Test
    fun `contrast 0_5 halves the diagonal and offsets by the pivot`() {
        val m = buildColorMatrix(saturation = 1f, contrast = 0.5f, brightness = 0f)
        assertEquals(0.5f, m[0], tol)                 // R-Diagonale = c
        assertEquals(0.5f * 127.5f, m[4], tol)        // Offset = (1-c)*127.5 = 63.75
    }

    @Test
    fun `brightness adds a linear offset`() {
        val m = buildColorMatrix(saturation = 1f, contrast = 1f, brightness = 0.5f)
        assertEquals(0.5f * 255f, m[4], tol)          // Offset = brightness*255 = 127.5
        assertEquals(0.5f * 255f, m[9], tol)
        assertEquals(0.5f * 255f, m[14], tol)
    }

    @Test
    fun `alpha row stays unchanged`() {
        val m = buildColorMatrix(saturation = 1.4f, contrast = 1.2f, brightness = 0.1f)
        assertEquals(0f, m[15], tol); assertEquals(0f, m[16], tol)
        assertEquals(0f, m[17], tol); assertEquals(1f, m[18], tol); assertEquals(0f, m[19], tol)
    }
}
```

- [ ] **Step 2: Run test, verify failure**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :domain:test --tests "com.komgareader.domain.color.ColorFilterMatrixTest"`
Expected: FAIL — `buildColorMatrix` unresolved (compile error).

- [ ] **Step 3: Create the `ColorProfile` model**

`domain/src/main/kotlin/com/komgareader/domain/model/ColorProfile.kt`:
```kotlin
package com.komgareader.domain.model

/**
 * A named E-ink color-filter profile. Source/device-neutral: only numbers that map to a
 * map to a ColorMatrix (see [com.komgareader.domain.color.buildColorMatrix]).
 *
 * @param saturation 1.0 = neutral, 0.0 = grayscale, >1 = more vivid (Kaleido compensation).
 * @param contrast   1.0 = neutral; scales around the mean.
 * @param brightness 0.0 = neutral; linear offset.
 * @param builtIn    shipped → not editable/deletable (only duplicable).
 */
data class ColorProfile(
    val id: Long,
    val name: String,
    val saturation: Float,
    val contrast: Float,
    val brightness: Float,
    val builtIn: Boolean,
) {
     /** True when the profile changes nothing (no filter needed). */
    val isNeutral: Boolean get() = saturation == 1f && contrast == 1f && brightness == 0f

    companion object {
        /** Fallback when no profile is active: no filter. */
        val OFF = ColorProfile(id = 1L, name = "Aus", saturation = 1f, contrast = 1f, brightness = 0f, builtIn = true)
    }
}
```

- [ ] **Step 4: `buildColorMatrix` implement**

`domain/src/main/kotlin/com/komgareader/domain/color/ColorFilterMatrix.kt`:
```kotlin
package com.komgareader.domain.color

/**
 * Builds a row-major 4x5 ColorMatrix (FloatArray, length 20) in the 0..255 value range,
 * compatible with androidx.compose.ui.graphics.ColorMatrix.
 *
 * Order of effect: saturation (Rec.709 luminance) → contrast (pivot 127.5) →
 * linear brightness. Since contrast/brightness are pure scaling+offset, they can be
 * the chaining can be summarized analytically: out = c * (Sat·in) + ((1-c)*127.5 + b*255).
 *
 * @param saturation 1.0 = neutral, 0.0 = Graustufen.
 * @param contrast   1.0 = neutral.
 * @param brightness 0.0 = neutral; 1.0 corresponds +255.
 */
fun buildColorMatrix(saturation: Float, contrast: Float, brightness: Float): FloatArray {
    val lr = 0.213f
    val lg = 0.715f
    val lb = 0.072f
    val s = saturation
    val inv = 1f - s
    val m00 = lr * inv + s; val m01 = lg * inv;      val m02 = lb * inv
    val m10 = lr * inv;     val m11 = lg * inv + s;  val m12 = lb * inv
    val m20 = lr * inv;     val m21 = lg * inv;      val m22 = lb * inv + s
    val c = contrast
    val offset = (1f - c) * 127.5f + brightness * 255f
    return floatArrayOf(
        c * m00, c * m01, c * m02, 0f, offset,
        c * m10, c * m11, c * m12, 0f, offset,
        c * m20, c * m21, c * m22, 0f, offset,
        0f,      0f,      0f,      1f, 0f,
    )
}
```

- [ ] **Step 5: Run test, verify green**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :domain:test --tests "com.komgareader.domain.color.ColorFilterMatrixTest"`
Expected: PASS (5 tests green).

- [ ] **Step 6: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/model/ColorProfile.kt domain/src/main/kotlin/com/komgareader/domain/color/ColorFilterMatrix.kt domain/src/test/kotlin/com/komgareader/domain/color/ColorFilterMatrixTest.kt
git commit -m "feat(domain): ColorProfile + buildColorMatrix (saturation/contrast/brightness)

Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

### Task 3: Domain — `ColorProfileRepository` interface + settings active pointer

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/repository/ColorProfileRepository.kt`
- Modify: `domain/src/main/kotlin/com/komgareader/domain/repository/SettingsRepository.kt`

- [ ] **Step 1: `ColorProfileRepository`-Interface create**

`domain/src/main/kotlin/com/komgareader/domain/repository/ColorProfileRepository.kt`:
```kotlin
package com.komgareader.domain.repository

import com.komgareader.domain.model.ColorProfile
import kotlinx.coroutines.flow.Flow

/** Management of the E-ink color-filter profiles. Source/device-neutral. */
interface ColorProfileRepository {
    /** All profiles (built-ins first), reactive. */
    fun observeAll(): Flow<List<ColorProfile>>

     /** The active profile; falls back to [ColorProfile.OFF], never empty. */
    fun observeActive(): Flow<ColorProfile>

     /** Creates or updates; returns the id. Built-ins must not be updated. */
    suspend fun upsert(profile: ColorProfile): Long

     /** Deletes a custom profile. Built-ins are ignored. */
    suspend fun delete(id: Long)

    /** Marks profile [id] as active. */
    suspend fun setActive(id: Long)
}
```

- [ ] **Step 2: Extend `SettingsRepository` with the active pointer**

In `domain/src/main/kotlin/com/komgareader/domain/repository/SettingsRepository.kt` within the
`interface Strings`-… no, add to the `interface SettingsRepository` block — new lines
after `val downloadDir`:
```kotlin
    val activeColorProfileId: Flow<Long?>  // id of the active color-filter profile, null = none set yet
```
and after `suspend fun setDownloadDir(uri: String?)`:
```kotlin
    suspend fun setActiveColorProfileId(id: Long)
```

- [ ] **Step 3: Verify compile**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :domain:compileKotlin`
Expected: BUILD SUCCESSFUL (`RoomSettingsRepository` is adapted in Task 5; `:domain` alone has no impl).

- [ ] **Step 4: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/repository/ColorProfileRepository.kt domain/src/main/kotlin/com/komgareader/domain/repository/SettingsRepository.kt
git commit -m "feat(domain): ColorProfileRepository interface + settings active pointer

Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

### Task 4: Data — `ColorProfileEntity` + DAO

**Files:**
- Modify: `data/src/main/kotlin/com/komgareader/data/db/Entities.kt`
- Create: `data/src/main/kotlin/com/komgareader/data/db/ColorProfileDao.kt`

- [ ] **Step 1: Add entity**

Append to the end of `data/src/main/kotlin/com/komgareader/data/db/Entities.kt`:
```kotlin
/** Persisted E-Ink color-filter profile. */
@Entity(tableName = "color_profiles")
data class ColorProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val saturation: Float,
    val contrast: Float,
    val brightness: Float,
    val builtIn: Boolean,
)
```

- [ ] **Step 2: DAO create**

`data/src/main/kotlin/com/komgareader/data/db/ColorProfileDao.kt`:
```kotlin
package com.komgareader.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ColorProfileDao {
    /** Built-ins first, then alphabetical. */
    @Query("SELECT * FROM color_profiles ORDER BY builtIn DESC, name ASC")
    fun observeAll(): Flow<List<ColorProfileEntity>>

    @Query("SELECT * FROM color_profiles WHERE id = :id")
    fun observeById(id: Long): Flow<ColorProfileEntity?>

    @Upsert
    suspend fun upsert(entity: ColorProfileEntity): Long

    @Query("DELETE FROM color_profiles WHERE id = :id AND builtIn = 0")
    suspend fun deleteCustom(id: Long)
}
```

- [ ] **Step 3: Verify compile (entity not yet in @Database — comes in Task 6)**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :data:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/db/Entities.kt data/src/main/kotlin/com/komgareader/data/db/ColorProfileDao.kt
git commit -m "feat(data): ColorProfileEntity + ColorProfileDao

Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

### Task 5: Data — `RoomColorProfileRepository` + Settings-Impl (test-driven: fallback logic)

**Files:**
- Create: `data/src/main/kotlin/com/komgareader/data/repository/RoomColorProfileRepository.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/repository/RoomSettingsRepository.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/repository/RoomColorProfileRepositoryTest.kt`

- [ ] **Step 1: Failing test (Fake-DAO, JVM) write**

`data/src/test/kotlin/com/komgareader/data/repository/RoomColorProfileRepositoryTest.kt`:
```kotlin
package com.komgareader.data.repository

import com.komgareader.data.db.ColorProfileDao
import com.komgareader.data.db.ColorProfileEntity
import com.komgareader.domain.model.ColorProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** In-memory fake of the DAO — tests the mapping/fallback logic without real Room. */
private class FakeColorProfileDao : ColorProfileDao {
    val rows = MutableStateFlow<List<ColorProfileEntity>>(emptyList())
    override fun observeAll(): Flow<List<ColorProfileEntity>> = rows
    override fun observeById(id: Long): Flow<ColorProfileEntity?> =
        rows.map { list -> list.firstOrNull { it.id == id } }
    override suspend fun upsert(entity: ColorProfileEntity): Long {
        val id = if (entity.id == 0L) (rows.value.maxOfOrNull { it.id } ?: 0L) + 1L else entity.id
        rows.value = rows.value.filterNot { it.id == id } + entity.copy(id = id)
        return id
    }
    override suspend fun deleteCustom(id: Long) {
        rows.value = rows.value.filterNot { it.id == id && !it.builtIn }
    }
}

/** Fake of the active-pointer source. */
private class FakeActivePointer {
    val flow = MutableStateFlow<Long?>(null)
}

class RoomColorProfileRepositoryTest {

    private fun repo(dao: ColorProfileDao, pointer: FakeActivePointer) =
        RoomColorProfileRepository(dao, pointer.flow) { pointer.flow.value = it }

    @Test
    fun `observeActive falls back to OFF when no pointer is set`() = runTest {
        val dao = FakeColorProfileDao()
        dao.rows.value = listOf(ColorProfileEntity(1, "Aus", 1f, 1f, 0f, true))
        val active = repo(dao, FakeActivePointer()).observeActive().first()
        assertEquals(ColorProfile.OFF, active)
    }

    @Test
    fun `observeActive returns the profile for the pointer`() = runTest {
        val dao = FakeColorProfileDao()
        dao.rows.value = listOf(
            ColorProfileEntity(1, "Aus", 1f, 1f, 0f, true),
            ColorProfileEntity(2, "Boox Go Color 7 Gen2", 1.4f, 1.15f, 0.05f, true),
        )
        val pointer = FakeActivePointer().also { it.flow.value = 2L }
        val active = repo(dao, pointer).observeActive().first()
        assertEquals(2L, active.id)
        assertEquals(1.4f, active.saturation)
    }

    @Test
    fun `observeAll maps entities to domain profiles`() = runTest {
        val dao = FakeColorProfileDao()
        dao.rows.value = listOf(ColorProfileEntity(2, "Custom", 1.2f, 1.1f, 0f, false))
        val all = repo(dao, FakeActivePointer()).observeAll().first()
        assertEquals(1, all.size)
        assertEquals("Custom", all[0].name)
        assertEquals(false, all[0].builtIn)
    }

    @Test
    fun `upsert of a built-in is rejected`() = runTest {
        val dao = FakeColorProfileDao()
        val r = repo(dao, FakeActivePointer())
        try {
            r.upsert(ColorProfile(id = 1, name = "x", saturation = 1f, contrast = 1f, brightness = 0f, builtIn = true))
            kotlin.test.fail("expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) { /* expected */ }
    }
}
```

- [ ] **Step 2: Run test, verify failure**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.repository.RoomColorProfileRepositoryTest"`
Expected: FAIL — `RoomColorProfileRepository` unresolved.

- [ ] **Step 3: `RoomColorProfileRepository` implement**

`data/src/main/kotlin/com/komgareader/data/repository/RoomColorProfileRepository.kt`:
```kotlin
package com.komgareader.data.repository

import com.komgareader.data.db.ColorProfileDao
import com.komgareader.data.db.ColorProfileEntity
import com.komgareader.domain.model.ColorProfile
import com.komgareader.domain.repository.ColorProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/**
 * Room-backed profile management. The active pointer lives in the settings KV table and
 * is passed in here as a flow + setter (wired by [RoomSettingsRepository] via DI),
 * so that this repo has only one responsibility.
 */
class RoomColorProfileRepository(
    private val dao: ColorProfileDao,
    private val activePointer: Flow<Long?>,
    private val setActivePointer: suspend (Long) -> Unit,
) : ColorProfileRepository {

    override fun observeAll(): Flow<List<ColorProfile>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeActive(): Flow<ColorProfile> =
        combine(dao.observeAll(), activePointer) { list, activeId ->
            list.firstOrNull { it.id == activeId }?.toDomain() ?: ColorProfile.OFF
        }

    override suspend fun upsert(profile: ColorProfile): Long {
         require(!profile.builtIn) { "Built-in profiles must not be modified" }
        return dao.upsert(profile.toEntity())
    }

    override suspend fun delete(id: Long) = dao.deleteCustom(id)

    override suspend fun setActive(id: Long) = setActivePointer(id)
}

private fun ColorProfileEntity.toDomain() =
    ColorProfile(id, name, saturation, contrast, brightness, builtIn)

private fun ColorProfile.toEntity() =
    ColorProfileEntity(id, name, saturation, contrast, brightness, builtIn)
```

- [ ] **Step 4: Extend `RoomSettingsRepository` with the active pointer**

In `data/src/main/kotlin/com/komgareader/data/repository/RoomSettingsRepository.kt`:

Add import (at the top):
```kotlin
import kotlinx.coroutines.flow.Flow
```
(already present — make sure.)

After `override val downloadDir` add:
```kotlin
    override val activeColorProfileId: Flow<Long?> =
        dao.observe(KEY_ACTIVE_COLOR_PROFILE).map { it?.toLongOrNull() }
```
After `setDownloadDir` add:
```kotlin
    override suspend fun setActiveColorProfileId(id: Long) =
        dao.put(SettingEntity(KEY_ACTIVE_COLOR_PROFILE, id.toString()))
```
In the `companion object` add:
```kotlin
        const val KEY_ACTIVE_COLOR_PROFILE = "active_color_profile_id"
```
**Important:** loosen the `private companion object` to `companion object` so DI does not need the key default
— no, it stays `private`. The key is only used internally. Leave it as `private companion object`.

- [ ] **Step 5: Run test, verify green**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.repository.RoomColorProfileRepositoryTest"`
Expected: PASS (4 tests green).

- [ ] **Step 6: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/repository/RoomColorProfileRepository.kt data/src/main/kotlin/com/komgareader/data/repository/RoomSettingsRepository.kt data/src/test/kotlin/com/komgareader/data/repository/RoomColorProfileRepositoryTest.kt
git commit -m "feat(data): RoomColorProfileRepository + settings active pointer (fallback tested)

Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

### Task 6: Data — DB v6→v7 Migration + Seeds + AppDatabase-Verdrahtung

**Files:**
- Modify: `data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/di/DataModule.kt`
- Test: `data/src/androidTest/kotlin/com/komgareader/data/ColorProfileMigrationTest.kt`

- [ ] **Step 1: Add `@Database` + migration**

In `AppDatabase.kt`: extend the `entities` list with `ColorProfileEntity::class`, `version = 6` → `version = 7`,
add DAO getter:
```kotlin
@Database(
    entities = [
        SettingEntity::class, ServerEntity::class, DownloadEntity::class,
        ShelfEntity::class, ColorProfileEntity::class,
    ],
    version = 7,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun settingsDao(): SettingsDao
    abstract fun serverDao(): ServerDao
    abstract fun downloadDao(): DownloadDao
    abstract fun shelfDao(): ShelfDao
    abstract fun colorProfileDao(): ColorProfileDao
}
```

Append to the end of `AppDatabase.kt`:
```kotlin
/**
 * v6 → v7: color_profiles table for E-ink color-filter profiles. Seeds two built-ins
 * (Aus = neutral, Boox Go Color 7 Gen2 = Kaleido-tuned) and sets the Go-7 profile active.
 */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `color_profiles` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `saturation` REAL NOT NULL,
                `contrast` REAL NOT NULL,
                `brightness` REAL NOT NULL,
                `builtIn` INTEGER NOT NULL
            )""",
        )
        db.execSQL(
            "INSERT INTO `color_profiles` (`id`,`name`,`saturation`,`contrast`,`brightness`,`builtIn`) " +
                "VALUES (1,'Aus',1.0,1.0,0.0,1)",
        )
        db.execSQL(
            "INSERT INTO `color_profiles` (`id`,`name`,`saturation`,`contrast`,`brightness`,`builtIn`) " +
                "VALUES (2,'Boox Go Color 7 Gen2',1.4,1.15,0.05,1)",
        )
         // Active pointer = Go-7 profile (target device). Settings KV table.
        db.execSQL(
            "INSERT OR REPLACE INTO `settings` (`key`,`value`) VALUES ('active_color_profile_id','2')",
        )
    }
}
```

- [ ] **Step 2: Register migration + provide DAO/Repo in DI**

In `DataModule.kt`: add import `MIGRATION_6_7` and append in `addMigrations(...)`:
```kotlin
import com.komgareader.data.db.MIGRATION_6_7
```
```kotlin
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
```

Add provider (in the `object DataModule`), imports `ColorProfileRepository`, `RoomColorProfileRepository`,
`SettingsRepository` impl access for the pointer:
```kotlin
    @Provides @Singleton
    fun colorProfileRepository(
        db: AppDatabase,
        settings: SettingsRepository,
    ): ColorProfileRepository =
        RoomColorProfileRepository(
            dao = db.colorProfileDao(),
            activePointer = settings.activeColorProfileId,
            setActivePointer = { settings.setActiveColorProfileId(it) },
        )
```
Add imports at the top of `DataModule.kt`:
```kotlin
import com.komgareader.data.repository.RoomColorProfileRepository
import com.komgareader.domain.repository.ColorProfileRepository
```

- [ ] **Step 3: write an instrumented migration test**

`data/src/androidTest/kotlin/com/komgareader/data/ColorProfileMigrationTest.kt`:
```kotlin
package com.komgareader.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.komgareader.data.db.AppDatabase
import com.komgareader.data.db.MIGRATION_6_7
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class ColorProfileMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migration6To7_seedsBuiltInsAndSetsActive() {
        val name = "migration-test.db"
        // create v6 (empty is enough; the schema does not come from the bundled schemas — hence manually minimal).
        helper.createDatabase(name, 6).apply {
            execSQL("CREATE TABLE IF NOT EXISTS `settings` (`key` TEXT NOT NULL PRIMARY KEY, `value` TEXT NOT NULL)")
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 7, true, MIGRATION_6_7)
        db.query("SELECT COUNT(*) FROM color_profiles").use {
            it.moveToFirst(); assertEquals(2, it.getInt(0))
        }
        db.query("SELECT value FROM settings WHERE key='active_color_profile_id'").use {
            assertTrue(it.moveToFirst()); assertEquals("2", it.getString(0))
        }
        db.close()
    }
}
```
> Note executor: `exportSchema = false` → no bundled schema. The test only creates the
> v6 tables needed for the migration (`settings`) manually and validates the v7 migration in isolation.
> If `runMigrationsAndValidate` fails due to a missing overall schema, instead
> use `validateDroppedTables=false` or only check the migration effects (table + seeds), without
> full-schema validation. If `androidx.room:room-testing` is missing in `data/build.gradle.kts`
> (`androidTestImplementation`), add it.

- [ ] **Step 4: Compile + (if emulator available) run migration test**

Run (Compile): `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :data:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.
Run (instrumented, emulator `eink_test` running): `./gradlew :data:connectedDebugAndroidTest --tests "com.komgareader.data.ColorProfileMigrationTest"`
Expected: PASS. If no device: skip and verify together in Task 14.

- [ ] **Step 5: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt data/src/main/kotlin/com/komgareader/data/di/DataModule.kt data/src/androidTest/kotlin/com/komgareader/data/ColorProfileMigrationTest.kt
git commit -m "feat(data): DB v6→v7 Migration + built-in profile seeded, ColorProfileRepository in DI

Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

### Task 7: App — `LocalImageFilter` + `FilteredAsyncImage`/`FilteredImage` Wrapper

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/components/FilteredImage.kt`

- [ ] **Step 1: Set up CompositionLocal + wrapper + profile→ColorFilter mapping**

`app/src/main/kotlin/com/komgareader/app/ui/components/FilteredImage.kt`:
```kotlin
package com.komgareader.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.komgareader.domain.color.buildColorMatrix
import com.komgareader.domain.model.ColorProfile

/**
 * App-wide color filter from the active [ColorProfile]. `null` = no filter.
 * Provided in MainActivity from the active profile; all image wrappers read it.
 */
val LocalImageFilter = staticCompositionLocalOf<ColorFilter?> { null }

/** Converts a profile to a ColorFilter — or `null` when it changes nothing. */
fun ColorProfile.toColorFilterOrNull(): ColorFilter? =
    if (isNeutral) null
    else ColorFilter.colorMatrix(ColorMatrix(buildColorMatrix(saturation, contrast, brightness)))

/**
 * Coil `AsyncImage` with central E-ink color filter. Drop-in replacement for `AsyncImage`
 * at all cover/page call sites. `colorFilterOverride` overrides the global filter
 * (for the live preview in the profile editor).
 */
@Composable
fun FilteredAsyncImage(
    model: ImageRequest,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    colorFilterOverride: ColorFilter? = null,
    useOverride: Boolean = false,
) {
    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = contentScale,
        colorFilter = if (useOverride) colorFilterOverride else LocalImageFilter.current,
        modifier = modifier,
    )
}

/** Compose `Image` (MuPDF bitmap) with central E-Ink color filter. */
@Composable
fun FilteredImage(
    bitmap: ImageBitmap,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    Image(
        bitmap = bitmap,
        contentDescription = contentDescription,
        contentScale = contentScale,
        colorFilter = LocalImageFilter.current,
        modifier = modifier,
    )
}
```

- [ ] **Step 2: Verify compile**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/components/FilteredImage.kt
git commit -m "feat(app): LocalImageFilter + FilteredAsyncImage/FilteredImage Wrapper

Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

### Task 8: App — switch image call sites to wrappers + provide filter at root

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/library/LibraryScreen.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/groups/GroupBrowseRoute.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/PagedReaderScreen.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/WebtoonReaderScreen.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/EpubReaderScreen.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/MainActivity.kt`

- [ ] **Step 1: Extend `SettingsViewModel` with the active profile**

In `SettingsViewModel.kt`: add constructor parameter and expose flow.
Add import:
```kotlin
import com.komgareader.domain.model.ColorProfile
import com.komgareader.domain.repository.ColorProfileRepository
```
constructor:
```kotlin
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val servers: ServerRepository,
    private val colorProfiles: ColorProfileRepository,
) : ViewModel() {
```
Add property (after `val server`):
```kotlin
    val activeColorProfile = colorProfiles.observeActive()
        .stateIn(viewModelScope, SharingStarted.Eagerly, ColorProfile.OFF)
```

- [ ] **Step 2: Filter at the NavHost-Root provide**

In `MainActivity.kt`: add imports:
```kotlin
import com.komgareader.app.ui.components.LocalImageFilter
import com.komgareader.app.ui.components.toColorFilterOrNull
```
In `setContent`, after the existing `collectAsState()` lines:
```kotlin
            val activeColorProfile by settingsViewModel.activeColorProfile.collectAsState()
```
Extend the `CompositionLocalProvider` with the filter:
```kotlin
            CompositionLocalProvider(
                LocalStrings provides stringsFor(language),
                LocalEinkMode provides isEink,
                LocalImageFilter provides activeColorProfile.toColorFilterOrNull(),
            ) {
```

- [ ] **Step 3: `LibraryScreen` `SeriesCover` switch over**

In `LibraryScreen.kt`: replace import `coil.compose.AsyncImage` with the wrapper import:
```kotlin
import com.komgareader.app.ui.components.FilteredAsyncImage
```
(remove `import coil.compose.AsyncImage`.)
Replace the `AsyncImage(...)` block (lines ~173-178) with:
```kotlin
        FilteredAsyncImage(
            model = request,
            contentDescription = series.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
```

- [ ] **Step 4: `GroupBrowseRoute` switch over**

In `GroupBrowseRoute.kt`: replace `import coil.compose.AsyncImage` with
`import com.komgareader.app.ui.components.FilteredAsyncImage` replace. Den `AsyncImage(...)`-Aufruf
(from line ~147) rename to `FilteredAsyncImage(...)` — parameters `model`, `contentDescription`,
`contentScale`, `modifier` stay identical. If there are further parameters (e.g. `crossfade` is in the
request, not the composable) are set: only take over those present in the wrapper.

- [ ] **Step 5: `SeriesDetailScreen` switch over**

In `SeriesDetailScreen.kt`: replace `import coil.compose.AsyncImage` with
`import com.komgareader.app.ui.components.FilteredAsyncImage` replace. Den `AsyncImage(...)`-Aufruf
(from line ~269) to `FilteredAsyncImage(...)`. Keep parameters (`model`, `contentDescription`,
`contentScale`, `modifier`).

- [ ] **Step 6: `PagedReaderScreen` + `WebtoonReaderScreen` switch over**

In both: replace `import coil.compose.AsyncImage` with
`import com.komgareader.app.ui.components.FilteredAsyncImage` replace, `AsyncImage(...)` →
`FilteredAsyncImage(...)`. PagedReader: `contentScale = ContentScale.Fit` stays. Webtoon:
`contentScale = ContentScale.FillWidth` stays.

- [ ] **Step 7: `EpubReaderScreen` switch over (`Image` → `FilteredImage`)**

In `EpubReaderScreen.kt`: remove `import androidx.compose.foundation.Image`,
add `import com.komgareader.app.ui.components.FilteredImage`. Replace the `Image(bitmap = ...)` block
(lines ~70-75):
```kotlin
                    FilteredImage(
                        bitmap = bmp!!.asImageBitmap(),
                        contentDescription = "Page ${pageIndex + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
```

- [ ] **Step 8: Verify compile**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL. On "unused import coil.compose.AsyncImage": remove it.

- [ ] **Step 9: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/
git commit -m "feat(app): all image call sites via filter wrappers, active filter provided at root

Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

### Task 9: App — `StepperRow`-component (E-Ink-Regler)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/components/EinkComponents.kt`

- [ ] **Step 1: `StepperRow` create**

Append to the end of `EinkComponents.kt` (add imports `IconButton`, `Icons.Outlined.Add`/`Remove`):
```kotlin
/**
 * Discrete ± control row (no continuous slider — judders on E-Ink). Label on the left,
 * current value in the middle, − / + buttons on the right. [enabled] locks e.g. for built-in profiles.
 */
@Composable
fun StepperRow(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        IconButton(onClick = onDecrement, enabled = enabled) {
            Icon(Icons.Outlined.Remove, contentDescription = "−", modifier = Modifier.size(22.dp))
        }
        Text(
            valueText,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.width(56.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        IconButton(onClick = onIncrement, enabled = enabled) {
            Icon(Icons.Outlined.Add, contentDescription = "+", modifier = Modifier.size(22.dp))
        }
    }
}
```
Add imports at the top of `EinkComponents.kt`:
```kotlin
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
```

- [ ] **Step 2: Verify compile**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/components/EinkComponents.kt
git commit -m "feat(app): StepperRow (discrete ± stepper row for E-ink)

Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

### Task 10: App — `ColorFilterViewModel` (CRUD-State + preview cover)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterViewModel.kt`

- [ ] **Step 1: ViewModel create**

`app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterViewModel.kt`:
```kotlin
package com.komgareader.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.komgareader.app.data.AuthHeaders
import com.komgareader.app.data.KomgaSourceProvider
import com.komgareader.domain.model.ColorProfile
import com.komgareader.domain.repository.ColorProfileRepository
import com.komgareader.domain.repository.ServerRepository
import com.komgareader.domain.source.SourceFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Preview image source: a random cover + the associated auth headers. */
data class PreviewCover(val url: String, val headers: Map<String, String>)

/** Editor values (live, not yet persisted). */
data class EditState(
    val baseProfileId: Long,
    val name: String,
    val saturation: Float,
    val contrast: Float,
    val brightness: Float,
    val builtIn: Boolean,
)

@HiltViewModel
class ColorFilterViewModel @Inject constructor(
    private val colorProfiles: ColorProfileRepository,
    private val servers: ServerRepository,
    private val sourceProvider: KomgaSourceProvider,
) : ViewModel() {

    val profiles = colorProfiles.observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val active = colorProfiles.observeActive()
        .stateIn(viewModelScope, SharingStarted.Eagerly, ColorProfile.OFF)

    private val _edit = MutableStateFlow<EditState?>(null)
    val edit: StateFlow<EditState?> = _edit

    private val _preview = MutableStateFlow<PreviewCover?>(null)
    val preview: StateFlow<PreviewCover?> = _preview

    init { loadPreviewCover() }

    private fun loadPreviewCover() = viewModelScope.launch {
        val config = servers.config.first() ?: return@launch
        val source = sourceProvider.from(config) ?: return@launch
        runCatching { source.browse(0, SourceFilter()).items }
            .getOrNull()
            ?.mapNotNull { it.coverUrl }
            ?.randomOrNull()
            ?.let { url -> _preview.value = PreviewCover(url, AuthHeaders.forCovers(config)) }
    }

    fun setActive(id: Long) = viewModelScope.launch { colorProfiles.setActive(id) }

    /** Open the editor with the values of [profile]. */
    fun beginEdit(profile: ColorProfile) {
        _edit.value = EditState(
            baseProfileId = profile.id, name = profile.name,
            saturation = profile.saturation, contrast = profile.contrast,
            brightness = profile.brightness, builtIn = profile.builtIn,
        )
    }

    fun cancelEdit() { _edit.value = null }

    fun updateSaturation(delta: Float) = mutate { it.copy(saturation = clamp(it.saturation + delta, 0.5f, 2f)) }
    fun updateContrast(delta: Float) = mutate { it.copy(contrast = clamp(it.contrast + delta, 0.5f, 2f)) }
    fun updateBrightness(delta: Float) = mutate { it.copy(brightness = clamp(it.brightness + delta, -0.5f, 0.5f)) }

    /** Save current editor values as a new custom profile and set it active. */
    fun saveAsNew(name: String) = viewModelScope.launch {
        val e = _edit.value ?: return@launch
        val id = colorProfiles.upsert(
            ColorProfile(0, name.ifBlank { "profiles" }, e.saturation, e.contrast, e.brightness, builtIn = false),
        )
        colorProfiles.setActive(id)
        _edit.value = null
    }

    /** Update an existing custom profile. */
    fun updateExisting() = viewModelScope.launch {
        val e = _edit.value ?: return@launch
        if (e.builtIn) return@launch
        colorProfiles.upsert(ColorProfile(e.baseProfileId, e.name, e.saturation, e.contrast, e.brightness, builtIn = false))
        _edit.value = null
    }

    fun delete(id: Long) = viewModelScope.launch { colorProfiles.delete(id) }

    private fun mutate(f: (EditState) -> EditState) { _edit.value = _edit.value?.let(f) }
    private fun clamp(v: Float, lo: Float, hi: Float) = v.coerceIn(lo, hi)
}
```
> Note executor: `KomgaSourceProvider` is the same DI object that `LibraryViewModel` injects
> (`com.komgareader.app.data.KomgaSourceProvider`). `Series.coverUrl` is nullable → `mapNotNull`.

- [ ] **Step 2: Verify compile**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterViewModel.kt
git commit -m "feat(app): ColorFilterViewModel (profile CRUD state + preview cover)

Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

### Task 11: App — `ColorFilterSettingsScreen` (selection + preview + Editor)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterSettingsScreen.kt`

> This screen uses the i18n keys from Task 13. Order in the subagent run: Task 13 first
> (Strings) OR reference the keys provisionally via `s.<key>` and do Task 13 right after.
> Recommendation: **run Task 13 before Task 11.**

- [ ] **Step 1: Screen create**

`app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterSettingsScreen.kt`:
```kotlin
package com.komgareader.app.ui.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.request.ImageRequest
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.app.ui.components.ChoiceRow
import com.komgareader.app.ui.components.EinkModal
import com.komgareader.app.ui.components.FilteredAsyncImage
import com.komgareader.app.ui.components.SectionHeader
import com.komgareader.app.ui.components.StepperRow
import com.komgareader.app.ui.components.SubPageScaffold
import com.komgareader.app.ui.components.toColorFilterOrNull
import com.komgareader.domain.model.ColorProfile

private const val STEP = 0.05f

@Composable
fun ColorFilterSettingsScreen(
    onBack: () -> Unit,
    viewModel: ColorFilterViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    val profiles by viewModel.profiles.collectAsState()
    val active by viewModel.active.collectAsState()
    val edit by viewModel.edit.collectAsState()
    val preview by viewModel.preview.collectAsState()
    val ctx = LocalContext.current

    var showSaveDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    SubPageScaffold(title = s.settingsColorFilter, onBack = onBack) {
        // Preview: random cover, filtered with the editor values (or the active profile).
        val previewProfile = edit?.let {
            ColorProfile(it.baseProfileId, it.name, it.saturation, it.contrast, it.brightness, it.builtIn)
        } ?: active
        preview?.let { p ->
            val request = remember(p.url) {
                ImageRequest.Builder(ctx).data(p.url)
                    .apply { p.headers.forEach { addHeader(it.key, it.value) } }
                    .crossfade(false).build()
            }
            Box(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                FilteredAsyncImage(
                    model = request,
                    contentDescription = s.colorFilterPreview,
                    contentScale = ContentScale.Fit,
                    colorFilterOverride = previewProfile.toColorFilterOrNull(),
                    useOverride = true,
                    modifier = Modifier
                        .fillMaxWidth(0.5f)
                        .aspectRatio(2f / 3f)
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)),
                )
            }
        }

        SectionHeader(s.colorFilterProfiles)
        profiles.forEach { profile ->
            ChoiceRow(label = profile.name, selected = profile.id == active.id) {
                viewModel.setActive(profile.id)
                viewModel.beginEdit(profile)
            }
        }

        // Editor appears as soon as a profile is tapped.
        edit?.let { e ->
            SectionHeader(s.colorFilterAdjust)
            StepperRow(
                label = s.colorFilterSaturation,
                valueText = format(e.saturation),
                onDecrement = { viewModel.updateSaturation(-STEP) },
                onIncrement = { viewModel.updateSaturation(STEP) },
                enabled = !e.builtIn,
            )
            StepperRow(
                label = s.colorFilterContrast,
                valueText = format(e.contrast),
                onDecrement = { viewModel.updateContrast(-STEP) },
                onIncrement = { viewModel.updateContrast(STEP) },
                enabled = !e.builtIn,
            )
            StepperRow(
                label = s.colorFilterBrightness,
                valueText = format(e.brightness),
                onDecrement = { viewModel.updateBrightness(-STEP) },
                onIncrement = { viewModel.updateBrightness(STEP) },
                enabled = !e.builtIn,
            )

            Column(Modifier.padding(top = 8.dp)) {
                // Built-in: only "Duplicate" (= save as new). Custom: update + delete.
                ChoiceRow(label = s.colorFilterSaveAsNew, selected = false) {
                    newName = if (e.builtIn) "${e.name} (Kopie)" else e.name
                    showSaveDialog = true
                }
                if (!e.builtIn) {
                    ChoiceRow(label = s.colorFilterUpdate, selected = false) { viewModel.updateExisting() }
                    ChoiceRow(label = s.colorFilterDelete, selected = false) { viewModel.delete(e.baseProfileId) }
                }
            }
        }
    }

    if (showSaveDialog) {
        EinkModal(
            title = s.colorFilterSaveAsNew,
            onDismiss = { showSaveDialog = false },
            confirmLabel = s.save,
            onConfirm = { viewModel.saveAsNew(newName); showSaveDialog = false },
            dismissLabel = s.cancel,
            confirmEnabled = newName.isNotBlank(),
        ) {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text(s.colorFilterProfileName) },
                singleLine = true,
            )
        }
    }
}

private fun format(v: Float): String = ((v * 100).toInt() / 100f).toString()
```
> Note executor: `s.save` / `s.cancel` must exist in `Strings`. If not present,
> add them in Task 13 (check: maybe already there as `s.connect`/other confirmation text —
> do NOT reuse, own generic `save`/`cancel` keys create).

- [ ] **Step 2: Verify compile**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (requires task 13).

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/ColorFilterSettingsScreen.kt
git commit -m "feat(app): ColorFilterSettingsScreen (selection, live preview, editor, save dialog)

Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

### Task 12: App — wire settings page `COLOR_FILTER`

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsLandingScreen.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/MainActivity.kt`

- [ ] **Step 1: Add enum + tile**

In `SettingsLandingScreen.kt`:
- `enum class SettingsPage { CONNECTION, APPEARANCE, READER, DOWNLOADS, LANGUAGE, ABOUT }` →
  `enum class SettingsPage { CONNECTION, APPEARANCE, COLOR_FILTER, READER, DOWNLOADS, LANGUAGE, ABOUT }`
- Add import icon: `import androidx.compose.material.icons.outlined.Palette`
- In `buildTiles(...)` add after the APPEARANCE tile:
```kotlin
    SettingsTileModel(
        SettingsPage.COLOR_FILTER, Icons.Outlined.Palette, s.settingsColorFilter, s.colorFilterSummary,
        "${s.settingsColorFilter} ${s.colorFilterProfiles} ${s.colorFilterSaturation} ${s.colorFilterContrast} ${s.colorFilterBrightness}",
    ),
```

- [ ] **Step 2: Add nav route + routing**

In `MainActivity.kt`:
- Import: `import com.komgareader.app.ui.settings.ColorFilterSettingsScreen`
- In the `NavHost` after the `settings/appearance` block:
```kotlin
                        composable("settings/colorfilter") {
                            ColorFilterSettingsScreen(onBack = { nav.popBackStack() })
                        }
```
- In `settingsRoute(page)` add the branch:
```kotlin
    SettingsPage.COLOR_FILTER -> "settings/colorfilter"
```

- [ ] **Step 3: Verify compile**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsLandingScreen.kt app/src/main/kotlin/com/komgareader/app/MainActivity.kt
git commit -m "feat(app): color-filter tile + navigation in settings

Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

### Task 13: i18n — Strings (DE + EN)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt`

> **Run before Task 11 + 12** (both reference these keys).

- [ ] **Step 1: Add keys in `interface Strings`**

In the `interface Strings` block (near the other `settings*` keys) add:
```kotlin
    val settingsColorFilter: String
    val colorFilterSummary: String
    val colorFilterProfiles: String
    val colorFilterAdjust: String
    val colorFilterSaturation: String
    val colorFilterContrast: String
    val colorFilterBrightness: String
    val colorFilterSaveAsNew: String
    val colorFilterUpdate: String
    val colorFilterDelete: String
    val colorFilterProfileName: String
    val colorFilterPreview: String
    val save: String
    val cancel: String
```

- [ ] **Step 2: Add German values in `object StringsDe`**

```kotlin
    override val settingsColorFilter = "Color Filter"
    override val colorFilterSummary = "Tune images for the e-ink display"
    override val colorFilterProfiles = "Profiles"
    override val colorFilterAdjust = "Adjust"
    override val colorFilterSaturation = "Saturation"
    override val colorFilterContrast = "Contrast"
    override val colorFilterBrightness = "Brightness"
    override val colorFilterSaveAsNew = "Save as new profile"
    override val colorFilterUpdate = "Update profile"
    override val colorFilterDelete = "Delete profile"
    override val colorFilterProfileName = "profiles name"
    override val colorFilterPreview = "Preview"
    override val save = "Save"
    override val cancel = "Cancel"
```

- [ ] **Step 3: Add English values in `object StringsEn`**

```kotlin
    override val settingsColorFilter = "Color Filter"
    override val colorFilterSummary = "Tune images for the e-ink display"
    override val colorFilterProfiles = "Profiles"
    override val colorFilterAdjust = "Adjust"
    override val colorFilterSaturation = "Saturation"
    override val colorFilterContrast = "Contrast"
    override val colorFilterBrightness = "Brightness"
    override val colorFilterSaveAsNew = "Save as new profile"
    override val colorFilterUpdate = "Update profile"
    override val colorFilterDelete = "Delete profile"
    override val colorFilterProfileName = "profiles name"
    override val colorFilterPreview = "Preview"
    override val save = "Save"
    override val cancel = "Cancel"
```

- [ ] **Step 4: Verify compile (DE/EN parity)**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL. If an override is missing in one of the objects → compile error (parity enforced).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt
git commit -m "feat(i18n): color filter-Strings (DE + EN)

Co-Authored-By: Claude Opus 4.8 (1M context) <noreply@anthropic.com>"
```

---

### Task 14: Verification — build, tests, visible proof

**Files:** no change (pure verification).

- [ ] **Step 1: Full build + all unit tests**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :domain:test :data:testDebugUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL, all tests green.

- [ ] **Step 2: migration test instrumented (Emulator `eink_test`)**

Start emulator (see [[local-test-komga]]), then:
Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && ./gradlew :data:connectedDebugAndroidTest --tests "com.komgareader.data.ColorProfileMigrationTest"`
Expected: PASS.

- [ ] **Step 3: Visible E2E proof**

Install APK on emulator/Boox, connect local test Komga. Verify:
1. Library shows covers — profile "Boox Go Color 7 Gen2" is default-active (covers look more vivid).
2. Settings → Color filter: preview cover visible; select "Off" → preview + library become neutral.
3. Duplicate built-in → change saturation via ± → preview changes live → save → activate.
4. Open reader (Paged + EPUB) → pages are filtered.
5. Additionally enable dark mode → filter + invert do not collide (known interaction, spec).

Save a screenshot of each step 1–4 as proof.

- [ ] **Step 4: final commit (if still open) + branch status**

Run: `cd ~/.config/superpowers/worktrees/komga-reader/feat-eink-color-filter && git status && git log --oneline -15`
Expected: clean tree, all tasks committed.

---

## Self-review (by the plan author)

**Spec coverage:** central filter covers+viewer (Task 7/8) ✓ · profile list with built-ins +
custom CRUD (Task 3–6, 10–11) ✓ · default Go-7 active (Task 6 migration) ✓ · live preview with
real cover (Task 10–11) ✓ · StepperRow instead of Slider (Task 9, 11) ✓ · Settings→Display→Color Filter
(Task 12) ✓ · i18n DE/EN (Task 13) ✓ · pure Matrix test-driven (Task 2) ✓ · Repo-/migration tests (Task 5–6) ✓ ·
Phase-2 readiness (ColorProfile extensible, wrapper seam) ✓ · dark-mode interaction (Task 14) ✓.

**Order note:** run Task 13 (i18n) before Task 11 + 12.

**Type consistency:** `ColorProfile` fields, `buildColorMatrix`-signature, `ColorProfileRepository`-methods,
`toColorFilterOrNull()`, `LocalImageFilter`, `FilteredAsyncImage`/`FilteredImage`, `StepperRow`,
`PreviewCover`/`EditState` used consistently throughout.
