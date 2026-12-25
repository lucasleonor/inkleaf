# Integration test — plan 4a: Hilt UI test infrastructure + smoke test

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A clean, isolated Compose UI test infrastructure via Hilt: every UI test gets an **in-memory** `AppDatabase` (never pollutes the real `komga-reader.db` on the device), can seed a CI server before the activity starts, and drives the **real** `MainActivity` Compose UI. Proven by an end-to-end smoke test (seed server → launch app → library shows `Sample-Manga` live from the CI Komga).

**Architecture:** Custom `HiltTestRunner` (→ `HiltTestApplication`); a `@TestInstallIn` module replaces the productive `DataModule` with the same bindings on an in-memory `AppDatabase`. UI tests use `HiltAndroidRule` + `createEmptyComposeRule()` and launch `MainActivity` **manually after** seeding (otherwise the app would read the DB before the seed). Selection via visible DE texts (there are no `testTag`s).

**Tech Stack:** Hilt 2.52 (`hilt-android-testing`), Compose BOM 2024.10.01 (`ui-test-junit4`, `ui-test-manifest`), `androidx.test:core` (`ActivityScenario`), KSP. `testInstrumentationRunner` → custom.

**Prerequisite:** CI Komga running (`tools/ci-fixtures/up.sh`), emulator `eink_test` up, tests against `emulator-5554`.

**References:** spec §2 (UI set), §9 (A1). This infra carries **all** later UI tests (plan 4b) and plugin UI tests (plan 5).

---

## Grounding (verified)

- App uses Hilt: `@HiltAndroidApp KomgaReaderApp` (`app/.../KomgaReaderApp.kt:8`), `@AndroidEntryPoint MainActivity` (`MainActivity.kt:47`), single-activity Compose NavHost, start route `"home"`.
- `testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"` (`app/build.gradle.kts:19`) — will be replaced.
- `DataModule` (`data/.../di/DataModule.kt`, `@InstallIn(SingletonComponent)`) provides: `database` (`"komga-reader.db"`), `settingsRepository`, `keystoreCredentialStore`, `credentialStore`, `serverRepository`, `downloadRepository`, `localBookBytes`, `shelfRepository`, `seriesOverrideRepository`, `readProgressRepository`, `novelProgressRepository`, `colorProfileRepository`, `collectionRepository`. **Only `database` must be isolated** — all others derive from `db`.
- Plugin versions: hilt `2.52`, ksp `2.0.21-1.0.25`, composeBom `2024.10.01`. Plugins `ksp`+`hilt` already active in `app/build.gradle.kts`.
- Library empty-state text (DE): `"No content yet. Connect a Komga server in Settings."` Series tile shows `series.title` as text (e.g. `Sample-Manga`).
- Harness from plan 2: `CiKomga.A` (static Basic Auth `ServerConfig`), `CiFixtures.MANGA_SERIES`.

---

## Task 1: Gradle — Compose UI test + Hilt test deps + runner

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`

- [ ] **Step 1: Add version catalog entries**

In `gradle/libs.versions.toml` under `[versions]` add:
```toml
androidxTestCore = "1.6.1"
```
Under `[libraries]` add:
```toml
compose-ui-test-junit4 = { module = "androidx.compose.ui:ui-test-junit4" }
compose-ui-test-manifest = { module = "androidx.compose.ui:ui-test-manifest" }
hilt-android-testing = { module = "com.google.dagger:hilt-android-testing", version.ref = "hilt" }
androidx-test-core = { module = "androidx.test:core", version.ref = "androidxTestCore" }
```
(The Compose test artifacts take their version from the existing `compose-bom`.)

- [ ] **Step 2: app/build.gradle.kts — runner + androidTest deps**

Set the runner in `app/build.gradle.kts` (line 19) to:
```kotlin
testInstrumentationRunner = "com.komgareader.app.HiltTestRunner"
```
Add to the `dependencies` block (alongside the existing `androidTestImplementation` lines):
```kotlin
androidTestImplementation(platform(libs.compose.bom))
androidTestImplementation(libs.compose.ui.test.junit4)
androidTestImplementation(libs.hilt.android.testing)
androidTestImplementation(libs.androidx.test.core)
kspAndroidTest(libs.hilt.compiler)
debugImplementation(libs.compose.ui.test.manifest)
```

- [ ] **Step 3: Check sync/build**

Run: `./gradlew :app:help -q` (forces catalog/build-script evaluation)
Expected: no error (no "Unresolved reference" in the build script, catalog aliases resolvable).

- [ ] **Step 4: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts
git commit -m "test(ui): Compose UI test + Hilt test deps + custom test runner"
```

---

## Task 2: HiltTestRunner

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/HiltTestRunner.kt`

- [ ] **Step 1: Write the runner**

```kotlin
package com.komgareader.app

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import dagger.hilt.android.testing.HiltTestApplication

/**
 * Replaces the app application in the instrumented test with [HiltTestApplication], so the
 * `@TestInstallIn` modules (e.g. in-memory DB) take effect. Referenced in `app/build.gradle.kts`
 * as `testInstrumentationRunner`.
 */
class HiltTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader?, name: String?, context: Context?): Application =
        super.newApplication(cl, HiltTestApplication::class.java.name, context)
}
```

- [ ] **Step 2: Commit (compiles together with Task 3)**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/HiltTestRunner.kt
git commit -m "test(ui): HiltTestRunner → HiltTestApplication"
```

---

## Task 3: TestDataModule — in-memory DB instead of komga-reader.db

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/ui/TestDataModule.kt`

Fully replaces the productive `DataModule` (all bindings 1:1, only `database()` → in-memory).
That way the rest of the graph (ViewModels, ActiveSource, Reader …) stays unchanged and productive,
but every test gets a fresh, isolated DB.

- [ ] **Step 1: Write TestDataModule**

```kotlin
package com.komgareader.app.ci.ui

import android.content.Context
import androidx.room.Room
import com.komgareader.data.db.AppDatabase
import com.komgareader.data.db.SEED_CALLBACK
import com.komgareader.data.di.DataModule
import com.komgareader.data.download.DownloadManager
import com.komgareader.data.download.LocalBookBytes
import com.komgareader.data.repository.RoomCollectionRepository
import com.komgareader.data.repository.RoomColorProfileRepository
import com.komgareader.data.repository.RoomDownloadRepository
import com.komgareader.data.repository.RoomNovelProgressRepository
import com.komgareader.data.repository.RoomReadProgressRepository
import com.komgareader.data.repository.RoomSeriesOverrideRepository
import com.komgareader.data.repository.RoomServerRepository
import com.komgareader.data.repository.RoomSettingsRepository
import com.komgareader.data.repository.RoomShelfRepository
import com.komgareader.data.security.CredentialStore
import com.komgareader.data.security.KeystoreCredentialStore
import com.komgareader.domain.repository.CollectionRepository
import com.komgareader.domain.repository.ColorProfileRepository
import com.komgareader.domain.repository.DownloadRepository
import com.komgareader.domain.repository.NovelProgressRepository
import com.komgareader.domain.repository.ReadProgressRepository
import com.komgareader.domain.repository.SeriesOverrideRepository
import com.komgareader.domain.repository.ServerRepository
import com.komgareader.domain.repository.SettingsRepository
import com.komgareader.domain.repository.ShelfRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.testing.TestInstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Test double for [DataModule]: identical bindings, but the [AppDatabase] is **in-memory**
 * (fresh per Hilt test component → isolated per test, no access to the real
 * `komga-reader.db`). The KeystoreCredentialStore uses a unique alias per test run,
 * so no real app credentials are touched.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DataModule::class])
object TestDataModule {

    @Provides @Singleton
    fun database(@ApplicationContext ctx: Context): AppDatabase =
        Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java)
            .addCallback(SEED_CALLBACK)
            .build()

    @Provides @Singleton
    fun settingsRepository(db: AppDatabase): SettingsRepository = RoomSettingsRepository(db.settingsDao())

    @Provides @Singleton
    fun keystoreCredentialStore(): KeystoreCredentialStore = KeystoreCredentialStore("ci-ui-test")

    @Provides @Singleton
    fun credentialStore(store: KeystoreCredentialStore): CredentialStore = store

    @Provides @Singleton
    fun serverRepository(db: AppDatabase, credentials: KeystoreCredentialStore): ServerRepository =
        RoomServerRepository(db.serverDao(), credentials)

    @Provides @Singleton
    fun downloadRepository(db: AppDatabase): DownloadRepository = RoomDownloadRepository(db.downloadDao())

    @Provides @Singleton
    fun localBookBytes(manager: DownloadManager): LocalBookBytes = manager

    @Provides @Singleton
    fun shelfRepository(db: AppDatabase): ShelfRepository = RoomShelfRepository(db.shelfDao())

    @Provides @Singleton
    fun seriesOverrideRepository(db: AppDatabase): SeriesOverrideRepository =
        RoomSeriesOverrideRepository(db.seriesOverrideDao())

    @Provides @Singleton
    fun readProgressRepository(db: AppDatabase): ReadProgressRepository =
        RoomReadProgressRepository(db.readProgressDao())

    @Provides @Singleton
    fun novelProgressRepository(db: AppDatabase): NovelProgressRepository =
        RoomNovelProgressRepository(db.novelProgressDao())

    @Provides @Singleton
    fun colorProfileRepository(db: AppDatabase, settings: SettingsRepository): ColorProfileRepository =
        RoomColorProfileRepository(
            dao = db.colorProfileDao(),
            activePointer = settings.activeColorProfileId,
            setActivePointer = { settings.setActiveColorProfileId(it) },
        )

    @Provides @Singleton
    fun collectionRepository(db: AppDatabase): CollectionRepository = RoomCollectionRepository(db.collectionDao())
}
```

> Implementer note: the provider signatures **must** exactly match those in `DataModule`
> (same return types/parameters), otherwise Hilt complains about missing bindings. On deviation,
> take over the real `DataModule` signature and note it.

- [ ] **Step 2: Compiles**

Run: `./gradlew :app:compileDebugAndroidTestKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/ui/TestDataModule.kt
git commit -m "test(ui): TestDataModule — in-memory AppDatabase replaces DataModule (isolation)"
```

---

## Task 4: Smoke test — prove the scaffold end-to-end

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/ui/HiltUiSmokeTest.kt`

- [ ] **Step 1: Write the smoke test**

```kotlin
package com.komgareader.app.ci.ui

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.app.MainActivity
import com.komgareader.app.ci.CiFixtures
import com.komgareader.app.ci.CiKomga
import com.komgareader.domain.repository.ServerRepository
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

/**
 * Proves the UI test infrastructure end-to-end: in-memory DB (Hilt) + pre-start seeding of a
 * CI server + real MainActivity Compose UI + live library from the CI Komga.
 *
 * `createEmptyComposeRule` does NOT launch any activity automatically — we seed the DB first and
 * launch MainActivity manually only afterwards, otherwise the app would read the (empty) DB before the seed.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class HiltUiSmokeTest {

    @get:Rule(order = 0) val hiltRule = HiltAndroidRule(this)
    @get:Rule(order = 1) val composeRule = createEmptyComposeRule()

    @Inject lateinit var servers: ServerRepository

    @Before fun seedAndLaunch() {
        hiltRule.inject()
        runBlocking { servers.save(CiKomga.A) }   // in-memory DB → isolated
        ActivityScenario.launch(MainActivity::class.java)
    }

    /** A1 (UI smoke): after launch the live library shows the manga series. */
    @Test fun library_shows_seeded_server_content() {
        composeRule.waitUntil(timeoutMillis = 20_000) {
            composeRule.onAllNodesWithText(CiFixtures.MANGA_SERIES, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText(CiFixtures.MANGA_SERIES, substring = true)
            .fetchSemanticsNodes().isNotEmpty().let { found ->
                assert(found) { "Manga series '${CiFixtures.MANGA_SERIES}' must appear in the library" }
            }
    }
}
```

- [ ] **Step 2: Compiles**

Run: `./gradlew :app:compileDebugAndroidTestKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Run (fixtures + emulator) — the actual scaffold proof**

Run (with fixtures up): `tools/ci-fixtures/up.sh`, then
`ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.ui.HiltUiSmokeTest`
Expected: 1 test green. (Proves: Hilt test graph + in-memory DB + seeding + real UI + live Komga + Compose selection.)

- [ ] **Step 4: Common pitfalls (if red)**
  - **"No instrumentation registered" / runner not found:** `testInstrumentationRunner` (Task 1) not set or typo in the FQN `com.komgareader.app.HiltTestRunner`.
  - **Hilt "missing binding":** a `TestDataModule` provider signature deviates from `DataModule` → align exactly.
  - **Timeout, library empty:** fixtures not up (`up.sh`), or the app needs a different tab as start — first check which text is visible after launch (`composeRule.onRoot().printToLog(...)`), adjust the selector, note it in the report.
  - **`enterFullscreen()`/window-focus quirks:** if needed, `composeRule.waitForIdle()` after launch; keep the timeout generous (already 20s).

- [ ] **Step 5: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/ui/HiltUiSmokeTest.kt
git commit -m "test(ui): Hilt UI smoke — seed server → MainActivity → live library (A1 smoke)"
```

---

## Self-review (plan author)

- **Goal:** isolated UI test infra (in-memory DB, no real app state touched) + an end-to-end smoke proving the whole chain. No UI test catalog here — that is plan 4b (builds on this infra).
- **Isolation:** `@TestInstallIn replaces DataModule` swaps only the DB source; `HiltAndroidRule` builds the component per test → fresh in-memory DB per test. Keystore with test alias.
- **Seeding-before-launch:** `createEmptyComposeRule` + manual `ActivityScenario.launch` after `servers.save` — otherwise a race (app reads DB before seed).
- **Verified facts:** all `DataModule` providers listed (only `database` isolated); hilt 2.52/ksp/composeBom present; selection via DE text (no testTags).
- **Open:** exact provider signature fidelity (Task 3) + actually visible start text (Task 4 Step 4) — implementer verifies on the first run.

## Next plan

- **Plan 4b** UI test catalog on this infra: A1 (add server via real UI), A4 (remove server → empty state), B7 (open a book of the second source), C9–11 (reader dispatch: tile tap → correct reader), D14 (create collection), G22 (E-Ink accent/no motion visible). Extract a shared `UiTestBase` (Hilt+Compose rule+seed) once the 2nd UI test class appears (`shared-structure-before-variants`).
```
