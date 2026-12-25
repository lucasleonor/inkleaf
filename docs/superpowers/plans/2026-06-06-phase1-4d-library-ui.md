# Phase 1 · Plan 4d/… — Library/Settings UI on KomgaSource

> REQUIRED SUB-SKILL: subagent-driven-development / executing-plans.

**Goal:** Connect a Komga server in Settings (persisted); the library then shows the real series grid with covers + cloud badge. Theme/language are persisted. Verified against a **real local Komga** on the emulator.

**Architecture:** Hilt view models (`SettingsViewModel`, `LibraryViewModel`) via the persisted `ServerRepository`/`SettingsRepository` (from 1.4c). A `KomgaSourceProvider` builds a `KomgaSource` from the `ServerConfig` (factory from `:source-komga`). Covers load via Coil with the `X-API-Key` header.

**Tech:** Coil 2.7 · Hilt ViewModel · `:source-komga` · Material3 Compose.

## Test Komga (local, running)
- Emulator URL: `http://10.0.2.2:25600/api/v1/` · API key: `<KOMGA_API_KEY>`
- Content: series `Berserk`, `Saga`. (Container `komga-test`; if stopped: `docker start komga-test`.)
- Cleartext HTTP → network security config needed (Task 0).

---

### Task 0: app dependencies + cleartext config + BuildConfig

**Files:** `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/network_security_config.xml`.

- [ ] **Step 1** Catalog: `[versions]` `coil = "2.7.0"`; `[libraries]` `coil-compose = { module = "io.coil-kt:coil-compose", version.ref = "coil" }`.

- [ ] **Step 2** `app/build.gradle.kts`: add to `dependencies` `implementation(project(":source-komga"))`, `implementation(libs.coil.compose)` (`:domain`, `:data`, Hilt, hilt-navigation-compose already exist). Nothing in `android { defaultConfig { ... } }`; in `android { buildFeatures { compose = true } }` → add `buildConfig = true`.

- [ ] **Step 3** `network_security_config.xml` (cleartext only for local test hosts, otherwise default-secure):
```xml
<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
    <domain-config cleartextTrafficPermitted="true">
        <domain includeSubdomains="true">10.0.2.2</domain>
        <domain includeSubdomains="true">localhost</domain>
        <domain includeSubdomains="true">127.0.0.1</domain>
    </domain-config>
</network-security-config>
```
In the manifest `<application ... android:networkSecurityConfig="@xml/network_security_config">`.

- [ ] **Step 4** `./gradlew :app:assembleDebug` → SUCCESSFUL. Commit: `build(app): source-komga + Coil + cleartext config (local tests)`.

---

### Task 1: KomgaSourceProvider (ServerConfig → KomgaSource)

**Files:** Create `app/src/main/kotlin/com/komgareader/app/data/KomgaSourceProvider.kt`.

- [ ] **Step 1**
```kotlin
package com.komgareader.app.data

import com.komgareader.domain.repository.ServerConfig
import com.komgareader.source.komga.KomgaSource
import com.komgareader.source.komga.KomgaSourceFactory
import javax.inject.Inject
import javax.inject.Singleton

/** Builds a [KomgaSource] from a persisted [ServerConfig]. Null = not connected. */
@Singleton
class KomgaSourceProvider @Inject constructor() {
    fun from(config: ServerConfig?): KomgaSource? = config?.let {
        KomgaSourceFactory.create(name = it.name, baseUrl = it.baseUrl, apiKey = it.apiKey)
    }
}
```
- [ ] **Step 2** `./gradlew :app:compileDebugKotlin` → SUCCESSFUL. Commit: `feat(app): KomgaSourceProvider`.

---

### Task 2: SettingsViewModel + Settings UI (connect server + persisted theme/language)

**Files:** Create `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt`; modify `SettingsScreen.kt`.

- [ ] **Step 1** `SettingsViewModel.kt`:
```kotlin
package com.komgareader.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.komgareader.domain.repository.ServerConfig
import com.komgareader.domain.repository.ServerRepository
import com.komgareader.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val servers: ServerRepository,
) : ViewModel() {
    val themeMode = settings.themeMode.stateIn(viewModelScope, SharingStarted.Eagerly, "SYSTEM")
    val language = settings.language.stateIn(viewModelScope, SharingStarted.Eagerly, "de")
    val server = servers.config.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setTheme(value: String) = viewModelScope.launch { settings.setThemeMode(value) }.let {}
    fun setLanguage(value: String) = viewModelScope.launch { settings.setLanguage(value) }.let {}
    fun saveServer(name: String, baseUrl: String, apiKey: String) = viewModelScope.launch {
        servers.save(ServerConfig(name = name, baseUrl = baseUrl.trimEnd('/') + "/", apiKey = apiKey))
    }.let {}
    fun disconnect() = viewModelScope.launch { servers.clear() }.let {}
}
```
- [ ] **Step 2** `SettingsScreen.kt`: switch parameters to `viewModel: SettingsViewModel = hiltViewModel()` (import `androidx.hilt.navigation.compose.hiltViewModel`), theme/language from `viewModel.themeMode.collectAsState()` etc., callbacks to `viewModel.setTheme/setLanguage`. NEW section "Komga server": three `OutlinedTextField` (name, URL, API key — key with `PasswordVisualTransformation`), a "Connect" button → `viewModel.saveServer(...)`, plus a status line (connected: show `server.value?.name`, else "not connected") and a "Disconnect" button. Add i18n keys (`settingsServer`, `serverName`, `serverUrl`, `serverApiKey`, `connect`, `disconnect`, `connected`, `notConnected`) in `Strings`/`StringsDe`/`StringsEn`. The `onBack` param stays.
- [ ] **Step 3** `./gradlew :app:assembleDebug` → SUCCESSFUL. Commit: `feat(app): SettingsViewModel + connect-server UI (persisted)`.

---

### Task 3: LibraryViewModel + grid with covers

**Files:** Create `app/src/main/kotlin/com/komgareader/app/ui/library/LibraryViewModel.kt`; modify `LibraryScreen.kt`.

- [ ] **Step 1** `LibraryViewModel.kt`:
```kotlin
package com.komgareader.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.komgareader.app.data.KomgaSourceProvider
import com.komgareader.domain.model.Series
import com.komgareader.domain.repository.ServerRepository
import com.komgareader.domain.source.SourceFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface LibraryUiState {
    data object NoServer : LibraryUiState
    data object Loading : LibraryUiState
    data class Content(val series: List<Series>, val apiKey: String) : LibraryUiState
    data class Error(val message: String) : LibraryUiState
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val servers: ServerRepository,
    private val sourceProvider: KomgaSourceProvider,
) : ViewModel() {

    private val _state = MutableStateFlow<LibraryUiState>(LibraryUiState.Loading)
    val state: StateFlow<LibraryUiState> = _state

    init { refresh() }

    fun refresh() = viewModelScope.launch {
        _state.value = LibraryUiState.Loading
        val config = servers.config.first()
        val source = sourceProvider.from(config)
        if (config == null || source == null) { _state.value = LibraryUiState.NoServer; return@launch }
        _state.value = try {
            val page = source.browse(page = 0, filter = SourceFilter())
            LibraryUiState.Content(series = page.items, apiKey = config.apiKey)
        } catch (e: Exception) {
            LibraryUiState.Error(e.message ?: "Connection failed")
        }
    }.let {}
}
```
- [ ] **Step 2** `LibraryScreen.kt`: `viewModel: LibraryViewModel = hiltViewModel()`, `val state by viewModel.state.collectAsState()`. TopBar with settings icon + refresh icon (`viewModel.refresh()`). Body by state:
  - `NoServer` → the previous empty text (`libraryEmpty`).
  - `Loading` → centered `CircularProgressIndicator`.
  - `Error` → error text + retry button.
  - `Content` → `LazyVerticalGrid(columns = GridCells.Fixed(3))` over `series`; each cell: cover via Coil + badge.
  Cover composable (Coil with API-key header):
```kotlin
@Composable
private fun SeriesCover(series: Series, apiKey: String) {
    val ctx = LocalContext.current
    val request = remember(series.coverUrl, apiKey) {
        ImageRequest.Builder(ctx).data(series.coverUrl)
            .addHeader("X-API-Key", apiKey).crossfade(false).build()
    }
    Box(Modifier.aspectRatio(2f / 3f).border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))) {
        AsyncImage(model = request, contentDescription = series.title,
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Icon(Icons.Filled.CloudQueue, contentDescription = null,
            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp))
        Text(series.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.7f)).padding(2.dp), color = Color.White, fontSize = 10.sp)
    }
}
```
  (Add all needed imports: coil `AsyncImage`/`ImageRequest`, compose foundation grid/border/background, etc.)
- [ ] **Step 3** `./gradlew :app:assembleDebug` → SUCCESSFUL. Commit: `feat(app): LibraryViewModel + Cover-Grid`.

---

### Task 4: MainActivity on persisted settings + view models

**Files:** modify `MainActivity.kt`.

- [ ] **Step 1** MainActivity: `@AndroidEntryPoint` (already there). Theme/language from a `SettingsViewModel = hiltViewModel()` (or `viewModel()`), `collectAsState`, translated into `KomgaReaderTheme(themeMode = ThemeMode.valueOf(themeStr))` and `stringsFor(if (langStr=="en") EN else DE)`. NavHost as before; `LibraryScreen(onOpenSettings=...)` and `SettingsScreen(onBack=...)` pull their view models themselves via `hiltViewModel()`. Remove the previous in-memory `remember` state.
- [ ] **Step 2** `./gradlew :app:assembleDebug` → SUCCESSFUL + `bash tools/e2e/app_smoke.sh` → PASS (app still boots crash-free). Commit: `feat(app): MainActivity on persisted settings/view models`.

---

### Task 5: Instrumented E2E against real Komga + screenshot

**Files:** Create `app/src/androidTest/kotlin/com/komgareader/app/LibraryFlowInstrumentedTest.kt`.

- [ ] **Step 1** Test: persists a `ServerConfig` to 10.0.2.2 and checks that the app stack loads the real series.
```kotlin
package com.komgareader.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.app.data.KomgaSourceProvider
import com.komgareader.data.db.AppDatabase
import com.komgareader.data.repository.RoomServerRepository
import com.komgareader.data.security.EncryptedCredentialStore
import com.komgareader.domain.repository.ServerConfig
import com.komgareader.domain.source.SourceFilter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryFlowInstrumentedTest {

    @Test fun loads_real_series_from_local_komga() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        val store = EncryptedCredentialStore(ctx).apply { clear() }
        val repo = RoomServerRepository(db.serverDao(), store)
        repo.save(ServerConfig(
            name = "Test", baseUrl = "http://10.0.2.2:25600/api/v1/",
            apiKey = "<KOMGA_API_KEY>",
        ))
        val source = KomgaSourceProvider().from(repo.config.first())!!
        val page = source.browse(0, SourceFilter())
        val titles = page.items.map { it.title }
        assertTrue("series loaded: $titles", titles.any { it.contains("Berserk") })
        assertTrue("series loaded: $titles", titles.any { it.contains("Saga") })
        db.close()
    }
}
```
- [ ] **Step 2** Make sure the test Komga is running: `docker start komga-test` (idempotent), `curl -s -H "X-API-Key: <KOMGA_API_KEY>" http://localhost:25600/api/v1/series | grep -q Berserk`. Then `./gradlew :app:connectedDebugAndroidTest` → green.
- [ ] **Step 3 (Screenshot, optional visual proof)** Connect via the UI and photograph the grid:
  - Start the app, navigate to Settings, fill the fields (`adb shell input`), connect, back to the library, `adb exec-out screencap -p > /tmp/library_grid.png`. If `adb input` navigation is too fragile: skip this step — the instrumented test in Step 2 is the authoritative E2E proof. Note in the report whether a screenshot was produced.
- [ ] **Step 4** Commit: `test(app): instrumented E2E loads real series from local Komga`.

---

## Self-Review note
- **Spec coverage:** §8 library grid + cover + badge, settings connect-server, persisted theme/language → tasks 2–4; source-agnostic binding via KomgaSource → tasks 1/3.
- **Deliberately deferred:** series detail + book list + reader navigation (1.4e), offline cache/Room mirror of series (later), shelf management/multi-source (phase 2), custom controls instead of Material3 TextField/RadioButton (polish).
- **Acceptance:** `:app:assembleDebug` green, app boots (smoke PASS), `:app:connectedDebugAndroidTest` loads real Berserk/Saga from the local Komga.
