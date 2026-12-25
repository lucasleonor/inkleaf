# Phase 1 · Plan 4c/… — Persistence foundation (Hilt + Room)

> REQUIRED SUB-SKILL: subagent-driven-development / executing-plans. Checkbox steps.

**Goal:** Persist the Komga server connection (`ServerConfig`) and app settings (theme, language) permanently, injectable via Hilt. Instrumented-tested on the emulator (real Room).

**Architecture:** New Android lib module `:data` with Room (entities + DAO + DB) and repository impls; the domain gets slim repository interfaces. Hilt wires everything; `:app` becomes Hilt-enabled. Full library mirroring (series/books cache) deliberately later (1.4d+).

**Tech stack:** Room 2.6.1 · Hilt 2.52 · KSP 2.0.21-1.0.25 · androidx.test (instrumented).

## Versions (extend catalog)
`[versions]`: `room = "2.6.1"`, `hilt = "2.52"`, `ksp = "2.0.21-1.0.25"`, `hiltNavigationCompose = "1.2.0"`.
`[libraries]`: `room-runtime`(androidx.room:room-runtime), `room-ktx`(androidx.room:room-ktx), `room-compiler`(androidx.room:room-compiler), `hilt-android`(com.google.dagger:hilt-android), `hilt-compiler`(com.google.dagger:hilt-android-compiler), `hilt-navigation-compose`(androidx.hilt:hilt-navigation-compose:1.2.0).
`[plugins]`: `ksp`(com.google.devtools.ksp ref ksp), `hilt`(com.google.dagger.hilt.android ref hilt). Root `build.gradle.kts`: add both `apply false`.

---

### Task 0: Domain — repository interfaces

**Files:** Create `domain/src/main/kotlin/com/komgareader/domain/repository/SettingsRepository.kt`, `ServerRepository.kt`.

- [ ] **Step 1**

`SettingsRepository.kt`:
```kotlin
package com.komgareader.domain.repository

import kotlinx.coroutines.flow.Flow

/** App-wide settings (theme, language) as strings (UI-neutral). */
interface SettingsRepository {
    val themeMode: Flow<String>   // "LIGHT" | "DARK" | "SYSTEM"
    val language: Flow<String>    // "de" | "en"
    suspend fun setThemeMode(value: String)
    suspend fun setLanguage(value: String)
}
```

`ServerRepository.kt`:
```kotlin
package com.komgareader.domain.repository

import kotlinx.coroutines.flow.Flow

/** Persisted Komga connection. Exactly one in the MVP (null = not configured). */
data class ServerConfig(val name: String, val baseUrl: String, val apiKey: String)

interface ServerRepository {
    val config: Flow<ServerConfig?>
    suspend fun save(config: ServerConfig)
    suspend fun clear()
}
```

- [ ] **Step 2** `./gradlew :domain:test` → 17 green. Commit: `feat(domain): Settings-/Server-Repository-Interfaces`.

---

### Task 1: Create the `:data` module (Room)

**Files:** settings.gradle.kts (`include(":data")`), `data/build.gradle.kts`, `data/src/main/AndroidManifest.xml`.

- [ ] **Step 1** `data/build.gradle.kts`:
```kotlin
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}
android {
    namespace = "com.komgareader.data"
    compileSdk = 34
    defaultConfig {
        minSdk = 28
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(project(":domain"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
```
`AndroidManifest.xml`: `<manifest />`.

- [ ] **Step 2** `./gradlew :data:assembleDebug` → SUCCESSFUL. Commit: `build: :data module (Room + Hilt)`.

---

### Task 2: Room — entities, DAO, database

**Files:** Create under `data/src/main/kotlin/com/komgareader/data/db/`: `Entities.kt`, `SettingsDao.kt`, `ServerDao.kt`, `AppDatabase.kt`.

- [ ] **Step 1** `Entities.kt`:
```kotlin
package com.komgareader.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Key-value settings (id = key). */
@Entity(tableName = "settings")
data class SettingEntity(@PrimaryKey val key: String, val value: String)

/** Single server connection (id fixed = 1 in the MVP). */
@Entity(tableName = "server")
data class ServerEntity(
    @PrimaryKey val id: Int = 1,
    val name: String,
    val baseUrl: String,
    val apiKey: String,
)
```

`SettingsDao.kt`:
```kotlin
package com.komgareader.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SettingsDao {
    @Query("SELECT value FROM settings WHERE key = :key")
    fun observe(key: String): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: SettingEntity)
}
```

`ServerDao.kt`:
```kotlin
package com.komgareader.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerDao {
    @Query("SELECT * FROM server WHERE id = 1")
    fun observe(): Flow<ServerEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(entity: ServerEntity)

    @Query("DELETE FROM server")
    suspend fun clear()
}
```

`AppDatabase.kt`:
```kotlin
package com.komgareader.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [SettingEntity::class, ServerEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun settingsDao(): SettingsDao
    abstract fun serverDao(): ServerDao
}
```

- [ ] **Step 2** `./gradlew :data:assembleDebug` → SUCCESSFUL (Room codegen runs). Commit: `feat(data): Room Entities/DAO/Database`.

---

### Task 3: Repository impls

**Files:** Create `data/src/main/kotlin/com/komgareader/data/repository/RoomSettingsRepository.kt`, `RoomServerRepository.kt`.

- [ ] **Step 1** `RoomSettingsRepository.kt`:
```kotlin
package com.komgareader.data.repository

import com.komgareader.data.db.SettingEntity
import com.komgareader.data.db.SettingsDao
import com.komgareader.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomSettingsRepository(private val dao: SettingsDao) : SettingsRepository {
    override val themeMode: Flow<String> = dao.observe(KEY_THEME).map { it ?: "SYSTEM" }
    override val language: Flow<String> = dao.observe(KEY_LANG).map { it ?: "de" }
    override suspend fun setThemeMode(value: String) = dao.put(SettingEntity(KEY_THEME, value))
    override suspend fun setLanguage(value: String) = dao.put(SettingEntity(KEY_LANG, value))

    private companion object { const val KEY_THEME = "theme_mode"; const val KEY_LANG = "language" }
}
```

`RoomServerRepository.kt`:
```kotlin
package com.komgareader.data.repository

import com.komgareader.data.db.ServerDao
import com.komgareader.data.db.ServerEntity
import com.komgareader.domain.repository.ServerConfig
import com.komgareader.domain.repository.ServerRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomServerRepository(private val dao: ServerDao) : ServerRepository {
    override val config: Flow<ServerConfig?> = dao.observe().map { e ->
        e?.let { ServerConfig(it.name, it.baseUrl, it.apiKey) }
    }
    override suspend fun save(config: ServerConfig) =
        dao.save(ServerEntity(name = config.name, baseUrl = config.baseUrl, apiKey = config.apiKey))
    override suspend fun clear() = dao.clear()
}
```

- [ ] **Step 2** `./gradlew :data:assembleDebug` → SUCCESSFUL. Commit: `feat(data): Room-Repository-Impls`.

---

### Task 4: Hilt module (DI wiring)

**Files:** Create `data/src/main/kotlin/com/komgareader/data/di/DataModule.kt`.

- [ ] **Step 1**
```kotlin
package com.komgareader.data.di

import android.content.Context
import androidx.room.Room
import com.komgareader.data.db.AppDatabase
import com.komgareader.data.repository.RoomServerRepository
import com.komgareader.data.repository.RoomSettingsRepository
import com.komgareader.domain.repository.ServerRepository
import com.komgareader.domain.repository.SettingsRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides @Singleton
    fun database(@ApplicationContext ctx: Context): AppDatabase =
        Room.databaseBuilder(ctx, AppDatabase::class.java, "komga-reader.db").build()

    @Provides @Singleton
    fun settingsRepository(db: AppDatabase): SettingsRepository = RoomSettingsRepository(db.settingsDao())

    @Provides @Singleton
    fun serverRepository(db: AppDatabase): ServerRepository = RoomServerRepository(db.serverDao())
}
```

- [ ] **Step 2** `./gradlew :data:assembleDebug` → SUCCESSFUL. Commit: `feat(data): Hilt-DataModule`.

---

### Task 5: Make `:app` Hilt-enabled

**Files:** Modify `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`; Create `app/src/main/kotlin/com/komgareader/app/KomgaReaderApp.kt`; Modify `MainActivity.kt`.

- [ ] **Step 1** `app/build.gradle.kts`: add plugins `alias(libs.plugins.ksp)`, `alias(libs.plugins.hilt)`. Add dependencies: `implementation(project(":data"))`, `implementation(project(":domain"))`, `implementation(libs.hilt.android)`, `ksp(libs.hilt.compiler)`, `implementation(libs.hilt.navigation.compose)`.

- [ ] **Step 2** Create `KomgaReaderApp.kt`:
```kotlin
package com.komgareader.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class KomgaReaderApp : Application()
```

`AndroidManifest.xml`: add `android:name=".KomgaReaderApp"` to the `<application>` tag.

`MainActivity.kt`: annotate the class with `@AndroidEntryPoint` (import `dagger.hilt.android.AndroidEntryPoint`). Otherwise unchanged (view model binding comes in 1.4d).

- [ ] **Step 3** `./gradlew :app:assembleDebug` → SUCCESSFUL. Commit: `feat(app): Hilt enabled (Application + AndroidEntryPoint)`.

---

### Task 6: Instrumented E2E — persistence survives (Room on emulator)

**Files:** Create `data/src/androidTest/kotlin/com/komgareader/data/PersistenceInstrumentedTest.kt`.

- [ ] **Step 1**
```kotlin
package com.komgareader.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.data.db.AppDatabase
import com.komgareader.data.repository.RoomServerRepository
import com.komgareader.data.repository.RoomSettingsRepository
import com.komgareader.domain.repository.ServerConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersistenceInstrumentedTest {

    private lateinit var db: AppDatabase

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
    }
    @After fun teardown() = db.close()

    @Test fun server_is_saved_and_read() = runTest {
        val repo = RoomServerRepository(db.serverDao())
        assertNull(repo.config.first())
        repo.save(ServerConfig(name = "NAS", baseUrl = "https://nas.local/api/v1/", apiKey = "k"))
        val loaded = repo.config.first()!!
        assertEquals("NAS", loaded.name)
        assertEquals("k", loaded.apiKey)
        repo.clear()
        assertNull(repo.config.first())
    }

    @Test fun settings_defaults_and_overwrite() = runTest {
        val repo = RoomSettingsRepository(db.settingsDao())
        assertEquals("SYSTEM", repo.themeMode.first())
        assertEquals("de", repo.language.first())
        repo.setThemeMode("DARK")
        repo.setLanguage("en")
        assertEquals("DARK", repo.themeMode.first())
        assertEquals("en", repo.language.first())
    }
}
```

- [ ] **Step 2** `./gradlew :data:connectedDebugAndroidTest` → 2 tests green on the emulator. Commit: `test(data): instrumented persistence (Room) on emulator`.

---

## Self-Review note
- **Spec coverage:** §3 `:data` module, §8 persisted settings, §5 persisted server connection. Hilt DI wired.
- **Deliberately deferred:** series/book cache + sync queue (1.4d/e), DataStore (Room is enough), view model binding of the settings UI to the repos (1.4d).
- **Acceptance:** all modules build; `:data:connectedDebugAndroidTest` 2 green; `:app:assembleDebug` with Hilt green.
