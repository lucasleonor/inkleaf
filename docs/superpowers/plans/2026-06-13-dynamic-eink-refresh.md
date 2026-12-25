# Dynamic E-Ink refresh & colour mode per reading context — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Automatically switch an Onyx EinkWise refresh mode + system colour mode per reading context (Home/Manga/Webtoon/Comic/Novel); replace the old app-driven GC path (`RefreshScheduler`/`OnyxRefresher`/`deviceManagedRefresh`).

**Architecture:** Seam B (device side). Domain stays Onyx-free: the `EinkController` advertises an open list of modes (`EinkModeOption`) + device-specific per-context defaults; `eink-onyx` is the only place that maps to `UpdateOption`/`EpdController`. An `EinkContextController` (app/data) applies the resolved profile as soon as a screen reports its context. User overrides live as a JSON blob in the Room settings.

**Tech Stack:** Kotlin, Hilt, Jetpack Compose, Room (key-value settings), kotlinx.serialization, Onyx `onyxsdk-device:1.3.5` (`EpdController.setAppScopeRefreshMode`/`UpdateOption`, `enableColorAdjust`/`disableColorAdjust`), JUnit.

> **Code, KDoc, comments = ENGLISH** (project convention). Commit messages/specs in German.
> **Spec:** `docs/superpowers/specs/2026-06-13-dynamic-eink-refresh-design.md`.
> **Order:** new path first (tasks 1–6), app stays buildable throughout; old path removed only afterwards (tasks 7–9); docs last (task 10).

---

## File Structure

**New:**
- `domain/src/main/kotlin/com/komgareader/domain/eink/EinkProfiles.kt` — `EinkContext`, `EinkModeOption`, `EinkContextProfile`, `resolveEinkProfile`.
- `domain/src/test/kotlin/com/komgareader/domain/eink/EinkProfilesTest.kt`
- `data/src/main/kotlin/com/komgareader/data/eink/EinkContextProfilesCodec.kt` — pure JSON ↔ `Map<EinkContext,EinkContextProfile>`.
- `data/src/test/kotlin/com/komgareader/data/eink/EinkContextProfilesCodecTest.kt`
- `app/src/main/kotlin/com/komgareader/app/data/EinkContextController.kt` — `@Singleton`, applies profiles.
- `app/src/main/kotlin/com/komgareader/app/ui/reader/EinkContextEffect.kt` — composable + `EinkContextHolder` ViewModel; replaces `EinkReaderEffect`.
- `app/src/main/kotlin/com/komgareader/app/ui/settings/EinkDynamicsSettingsContent.kt` — matrix UI.

**Changed (interfaces/contracts):**
- `domain/.../eink/EinkController.kt` (capabilities + controller methods)
- `app/.../eink/NoOpEinkController.kt`, `eink-onyx/.../OnyxEinkController.kt` (implement new methods)
- `domain/.../repository/SettingsRepository.kt`, `data/.../repository/RoomSettingsRepository.kt` (+ fakes)
- `app/.../settings/SettingsViewModel.kt`, `SettingsSections.kt`, i18n `Strings.kt`/`MapBackedStrings.kt`
- `app/.../ui/home/HomeScreen.kt`, `app/.../ui/reader/ReaderRoute.kt`

**Removed (old path, tasks 7–9):**
- `domain/.../eink/RefreshScheduler.kt` (+ test), `eink-onyx/.../OnyxRefresher.kt`, `app/.../reader/ReaderEinkHolder.kt`, `app/.../reader/EinkReaderEffect.kt`
- `Viewer.refreshScheduler` + all reader VM/screen triggers; `deviceManagedRefresh` end-to-end; `ReaderPresetOverrides.deviceManagedRefresh`; dead Onyx methods.

---

## Phase 1 — Domain (pure, test-driven)

### Task 1: Domain models + resolver

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/eink/EinkProfiles.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/eink/EinkProfilesTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
package com.komgareader.domain.eink

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EinkProfilesTest {

    @Test
    fun `user override wins per axis over device default`() {
        val user = EinkContextProfile(refreshModeId = "speed", colorModeId = null)
        val device = EinkContextProfile(refreshModeId = "hd", colorModeId = "system")
        val resolved = resolveEinkProfile(user, device)
        assertEquals("speed", resolved.refreshModeId) // user wins
        assertEquals("system", resolved.colorModeId)  // falls back to device (user null)
    }

    @Test
    fun `null user falls back to device default`() {
        val device = EinkContextProfile(refreshModeId = "hd", colorModeId = "system")
        assertEquals(device, resolveEinkProfile(null, device))
    }

    @Test
    fun `both null yields untouched profile`() {
        val resolved = resolveEinkProfile(null, EinkContextProfile())
        assertNull(resolved.refreshModeId)
        assertNull(resolved.colorModeId)
    }

    @Test
    fun `all five contexts exist`() {
        assertEquals(5, EinkContext.entries.size)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.eink.EinkProfilesTest"`
Expected: FAIL — `EinkProfiles`/`resolveEinkProfile` unresolved.

- [ ] **Step 3: Write minimal implementation**

```kotlin
package com.komgareader.domain.eink

/** What is currently on screen — drives which E-Ink profile is applied. */
enum class EinkContext { HOME, PAGED, WEBTOON, COMIC, NOVEL }

/**
 * A device-advertised E-Ink mode option (refresh or colour). [id] is stable and persisted;
 * [label] is the device's default display name (the app may override it via i18n for known
 * built-in ids).
 */
data class EinkModeOption(val id: String, val label: String)

/** A per-context profile. `null` on an axis means "leave the device/system default untouched". */
data class EinkContextProfile(
    val refreshModeId: String? = null,
    val colorModeId: String? = null,
)

/**
 * Merges a user override over a device default, per axis: a set override wins, an unset
 * (null) axis falls back to the device default. Pure — no device/Onyx knowledge.
 */
fun resolveEinkProfile(
    userOverride: EinkContextProfile?,
    deviceDefault: EinkContextProfile,
): EinkContextProfile = EinkContextProfile(
    refreshModeId = userOverride?.refreshModeId ?: deviceDefault.refreshModeId,
    colorModeId = userOverride?.colorModeId ?: deviceDefault.colorModeId,
)
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.eink.EinkProfilesTest"`
Expected: PASS (4 tests).

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/eink/EinkProfiles.kt domain/src/test/kotlin/com/komgareader/domain/eink/EinkProfilesTest.kt
git commit -m "feat(eink): domain models + resolver for context-based E-Ink profiles"
```

---

### Task 2: Extend `EinkController`/`EinkCapabilities` + adapt all impls

Extending the interface breaks both impls — keep in ONE task so everything compiles. Onyx mapping is device code (not unit-testable) → secured via build + later manual Boox verification.

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/eink/EinkController.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/eink/NoOpEinkController.kt`
- Modify: `eink-onyx/src/main/kotlin/com/komgareader/eink/onyx/OnyxEinkController.kt`

- [ ] **Step 1: Extend `EinkCapabilities` + `EinkController`**

In `EinkController.kt`, add two fields to `EinkCapabilities` **with default `emptyList()`** (existing 3-arg calls stay valid):

```kotlin
data class EinkCapabilities(
    val hasEink: Boolean,
    val canColor: Boolean,
    val canInvert: Boolean,
    /** Refresh modes this device can switch app-wide; empty = axis unsupported (UI hides it). */
    val refreshModes: List<EinkModeOption> = emptyList(),
    /** System colour modes this device can switch; empty = axis unsupported. */
    val colorModes: List<EinkModeOption> = emptyList(),
)
```

Add to the `interface EinkController`:

```kotlin
    /** Applies an advertised refresh mode by id; null/unknown id = graceful no-op. */
    fun applyRefreshMode(id: String?)

    /** Applies an advertised system colour mode by id; null/unknown id = graceful no-op. */
    fun applyColorMode(id: String?)

    /** Device-specific sane default profile for the given context (app stores only overrides). */
    fun defaultProfile(context: EinkContext): EinkContextProfile
```

`EinkContext`, `EinkContextProfile`, `EinkModeOption` are in the same package — no import needed.

- [ ] **Step 2: `NoOpEinkController` implements the new methods (all no-op/empty)**

```kotlin
    override fun applyRefreshMode(id: String?) { /* No-Op */ }
    override fun applyColorMode(id: String?) { /* No-Op */ }
    override fun defaultProfile(context: EinkContext) = EinkContextProfile()
```

Add imports: `com.komgareader.domain.eink.EinkContext`, `com.komgareader.domain.eink.EinkContextProfile`. `capabilities` stays unchanged (empty mode lists via default → axis hidden).

- [ ] **Step 3: `OnyxEinkController` — real mapping to `UpdateOption` + colour**

Add imports:
```kotlin
import com.komgareader.domain.eink.EinkContext
import com.komgareader.domain.eink.EinkContextProfile
import com.komgareader.domain.eink.EinkModeOption
import com.onyx.android.sdk.api.device.epd.UpdateOption
```

Extend `capabilities` with the advertised mode lists (stable IDs, English labels as default — i18n override later in the UI):
```kotlin
    override val capabilities = EinkCapabilities(
        hasEink = true,
        canColor = true,
        canInvert = true,
        refreshModes = listOf(
            EinkModeOption(REFRESH_HD, "HD"),
            EinkModeOption(REFRESH_BALANCED, "Balanced"),
            EinkModeOption(REFRESH_REGAL, "Regal"),
            EinkModeOption(REFRESH_SPEED, "Speed"),
            EinkModeOption(REFRESH_ULTRA, "Ultra"),
        ),
        colorModes = listOf(
            EinkModeOption(COLOR_SYSTEM, "System"),
            EinkModeOption(COLOR_ON, "Colour"),
            EinkModeOption(COLOR_MONO, "Mono"),
        ),
    )
```

Implement the new methods:
```kotlin
    override fun applyRefreshMode(id: String?) {
        val option = when (id) {
            REFRESH_HD -> UpdateOption.NORMAL
            REFRESH_BALANCED -> UpdateOption.FAST_QUALITY
            REFRESH_REGAL -> UpdateOption.REGAL
            REFRESH_SPEED -> UpdateOption.FAST
            REFRESH_ULTRA -> UpdateOption.FAST_X
            else -> return // null/unknown = leave untouched
        }
        runCatching { EpdController.setAppScopeRefreshMode(option) }
            .onFailure { Log.e(TAG, "setAppScopeRefreshMode($option) failed", it) }
    }

    override fun applyColorMode(id: String?) {
        runCatching {
            when (id) {
                COLOR_ON -> EpdController.enableColorAdjust()
                COLOR_MONO -> EpdController.disableColorAdjust()
                else -> Unit // COLOR_SYSTEM / null / unknown = leave untouched
            }
        }.onFailure { Log.e(TAG, "applyColorMode($id) failed", it) }
    }

    override fun defaultProfile(context: EinkContext): EinkContextProfile {
        val refresh = if (context == EinkContext.WEBTOON) REFRESH_SPEED else REFRESH_HD
        return EinkContextProfile(refreshModeId = refresh, colorModeId = COLOR_SYSTEM)
    }
```

Add the ID constants to the `companion object`:
```kotlin
        const val REFRESH_HD = "hd"
        const val REFRESH_BALANCED = "balanced"
        const val REFRESH_REGAL = "regal"
        const val REFRESH_SPEED = "speed"
        const val REFRESH_ULTRA = "ultra"
        const val COLOR_SYSTEM = "system"
        const val COLOR_ON = "color"
        const val COLOR_MONO = "mono"
```

> The old methods (`enterFastMode`/`exitFastMode`/`fullRefresh`/…) stay **for now** (removed in Task 9) so the old path keeps compiling until then.

- [ ] **Step 4: Build (compiles all three modules)**

Run: `./gradlew :domain:compileDebugKotlin :eink-onyx:compileDebugKotlin :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/eink/EinkController.kt app/src/main/kotlin/com/komgareader/app/eink/NoOpEinkController.kt eink-onyx/src/main/kotlin/com/komgareader/eink/onyx/OnyxEinkController.kt
git commit -m "feat(eink): EinkController advertises modes + applies Onyx EinkWise refresh/colour"
```

---

## Phase 2 — Persistence (data, test-driven)

### Task 3: JSON codec for user overrides

**Files:**
- Create: `data/src/main/kotlin/com/komgareader/data/eink/EinkContextProfilesCodec.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/eink/EinkContextProfilesCodecTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
package com.komgareader.data.eink

import com.komgareader.domain.eink.EinkContext
import com.komgareader.domain.eink.EinkContextProfile
import kotlin.test.Test
import kotlin.test.assertEquals

class EinkContextProfilesCodecTest {

    @Test
    fun `round-trips a full map`() {
        val map = mapOf(
            EinkContext.PAGED to EinkContextProfile("hd", "system"),
            EinkContext.WEBTOON to EinkContextProfile("speed", null),
        )
        assertEquals(map, decodeEinkContextProfiles(encodeEinkContextProfiles(map)))
    }

    @Test
    fun `blank or invalid json decodes to empty map`() {
        assertEquals(emptyMap(), decodeEinkContextProfiles(null))
        assertEquals(emptyMap(), decodeEinkContextProfiles(""))
        assertEquals(emptyMap(), decodeEinkContextProfiles("not json"))
    }

    @Test
    fun `unknown context key is skipped, not fatal`() {
        val json = """{"PAGED":{"refreshModeId":"hd"},"BOGUS":{"refreshModeId":"x"}}"""
        val decoded = decodeEinkContextProfiles(json)
        assertEquals(setOf(EinkContext.PAGED), decoded.keys)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :data:test --tests "com.komgareader.data.eink.EinkContextProfilesCodecTest"`
Expected: FAIL — codec functions unresolved.

- [ ] **Step 3: Write minimal implementation**

```kotlin
package com.komgareader.data.eink

import com.komgareader.domain.eink.EinkContext
import com.komgareader.domain.eink.EinkContextProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class ProfileDto(val refreshModeId: String? = null, val colorModeId: String? = null)

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** Serialises user overrides to a compact JSON object keyed by EinkContext name. */
fun encodeEinkContextProfiles(map: Map<EinkContext, EinkContextProfile>): String {
    val dto = map.entries.associate { (k, v) -> k.name to ProfileDto(v.refreshModeId, v.colorModeId) }
    return json.encodeToString(dto)
}

/** Parses overrides; null/blank/invalid → empty map; unknown context keys are skipped. */
fun decodeEinkContextProfiles(raw: String?): Map<EinkContext, EinkContextProfile> {
    if (raw.isNullOrBlank()) return emptyMap()
    val parsed = runCatching { json.decodeFromString<Map<String, ProfileDto>>(raw) }.getOrNull()
        ?: return emptyMap()
    return parsed.mapNotNull { (key, dto) ->
        val ctx = runCatching { EinkContext.valueOf(key) }.getOrNull() ?: return@mapNotNull null
        ctx to EinkContextProfile(dto.refreshModeId, dto.colorModeId)
    }.toMap()
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :data:test --tests "com.komgareader.data.eink.EinkContextProfilesCodecTest"`
Expected: PASS (3 tests).

- [ ] **Step 5: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/eink/EinkContextProfilesCodec.kt data/src/test/kotlin/com/komgareader/data/eink/EinkContextProfilesCodecTest.kt
git commit -m "feat(eink): JSON codec for E-Ink context profiles (user overrides)"
```

---

### Task 4: Extend `SettingsRepository` with `einkContextProfiles`

Extending the interface breaks all impls/fakes — adjust all in ONE task.

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/repository/SettingsRepository.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/repository/RoomSettingsRepository.kt`
- Modify: `app/src/androidTest/kotlin/com/komgareader/app/ci/ui/TestDataModule.kt` (fake)
- Check/adjust: every other `SettingsRepository` fake in `app/src/test/...` and `data/src/test/...` (e.g. in `SettingsViewModelTest.kt`, `ReaderViewModelTest.kt`, `RoomSettingsRepositoryTest.kt`) — if they implement the interface directly.

- [ ] **Step 1: Extend the interface**

In `SettingsRepository.kt` add:
```kotlin
    /** Per-context E-Ink mode overrides (user); axes the user did not set fall back to the device default. */
    val einkContextProfiles: Flow<Map<EinkContext, EinkContextProfile>>
```
and with the setters:
```kotlin
    suspend fun setEinkContextProfile(context: EinkContext, profile: EinkContextProfile)
```
Imports: `com.komgareader.domain.eink.EinkContext`, `com.komgareader.domain.eink.EinkContextProfile`.

- [ ] **Step 2: Implement `RoomSettingsRepository`**

Flow (single-key JSON blob, codec from Task 3):
```kotlin
    override val einkContextProfiles: Flow<Map<EinkContext, EinkContextProfile>> =
        dao.observe(KEY_EINK_CONTEXT_PROFILES).map { decodeEinkContextProfiles(it) }
```
Setter (read-modify-write of the blob):
```kotlin
    override suspend fun setEinkContextProfile(context: EinkContext, profile: EinkContextProfile) {
        val current = decodeEinkContextProfiles(dao.observe(KEY_EINK_CONTEXT_PROFILES).first())
        val next = current + (context to profile)
        dao.put(SettingEntity(KEY_EINK_CONTEXT_PROFILES, encodeEinkContextProfiles(next)))
    }
```
Companion key:
```kotlin
        const val KEY_EINK_CONTEXT_PROFILES = "eink_context_profiles"
```
Add imports: codec functions, `EinkContext`, `EinkContextProfile`, `kotlinx.coroutines.flow.first`. **No Room migration** (new key in the existing key-value table).

- [ ] **Step 3: Adjust all fakes**

Every fake/stub `SettingsRepository` gets:
```kotlin
    override val einkContextProfiles = MutableStateFlow(emptyMap<EinkContext, EinkContextProfile>())
    override suspend fun setEinkContextProfile(context: EinkContext, profile: EinkContextProfile) {
        einkContextProfiles.value = einkContextProfiles.value + (context to profile)
    }
```
(For pure stubs without state: `flowOf(emptyMap())` + empty setter.)

- [ ] **Step 4: Build + existing settings tests green**

Run: `./gradlew :data:test :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL, existing tests green.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(eink): SettingsRepository holds per-context E-Ink overrides (JSON blob)"
```

---

## Phase 3 — App shell: dynamic switching

### Task 5: `EinkContextController` (@Singleton)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/data/EinkContextController.kt`

- [ ] **Step 1: Implementation**

```kotlin
package com.komgareader.app.data

import com.komgareader.domain.eink.EinkContext
import com.komgareader.domain.eink.EinkController
import com.komgareader.domain.eink.resolveEinkProfile
import com.komgareader.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Imperative shell for the device-managed E-Ink seam: given the context currently on screen,
 * resolves the effective profile (user override over device default) and applies it via the
 * [EinkController]. App-scope refresh is global, so each context change is a single apply call.
 * On non-Boox devices the controller advertises no modes and every apply is a no-op.
 */
@Singleton
class EinkContextController @Inject constructor(
    private val controller: EinkController,
    private val settings: SettingsRepository,
) {
    suspend fun applyFor(context: EinkContext) {
        val override = settings.einkContextProfiles.first()[context]
        val resolved = resolveEinkProfile(override, controller.defaultProfile(context))
        controller.applyRefreshMode(resolved.refreshModeId)
        controller.applyColorMode(resolved.colorModeId)
    }
}
```

- [ ] **Step 2: Build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (`EinkController` + `SettingsRepository` are already Hilt-provided).

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/data/EinkContextController.kt
git commit -m "feat(eink): EinkContextController applies the resolved profile per context"
```

---

### Task 6: `EinkContextEffect` + wiring Home/Reader

`EinkContextEffect` re-applies on **resume** of the screen (robust against back stack: when the reader closes, Home resumes and sets HOME again). Functionally replaces `EinkReaderEffect` (its removal in Task 7).

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/reader/EinkContextEffect.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ReaderRoute.kt`

- [ ] **Step 1: Effect + holder**

```kotlin
package com.komgareader.app.ui.reader

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.hilt.navigation.compose.hiltViewModel
import com.komgareader.app.data.EinkContextController
import com.komgareader.domain.eink.EinkContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

/** Bridges the singleton [EinkContextController] into Composition (mirrors ReaderEinkHolder). */
@HiltViewModel
class EinkContextHolder @Inject constructor(
    val controller: EinkContextController,
) : ViewModel()

/**
 * Declares the E-Ink context of the current screen. Re-applies on every resume so the correct
 * profile is restored when returning from a screen pushed on top (e.g. reader → home).
 */
@Composable
fun EinkContextEffect(context: EinkContext) {
    val holder = hiltViewModel<EinkContextHolder>()
    LifecycleResumeEffect(context) {
        runBlocking { holder.controller.applyFor(context) }
        onPauseOrDispose { }
    }
}
```

> Note: `applyFor` is `suspend` (reads a flow value). `runBlocking` is acceptable here (one fast settings read + one native call, once per context change). If the implementing agent wants to avoid it: `LaunchedEffect` + `rememberCoroutineScope` is an allowed alternative — then make sure it re-runs on resume (key = context + a resume trigger). `LifecycleResumeEffect` + `runBlocking` is the simpler, correct default.

- [ ] **Step 2: HomeScreen reports HOME**

In `HomeScreen.kt`, at the very top of the main composable (before rendering the shell), insert:
```kotlin
    EinkContextEffect(EinkContext.HOME)
```
Import: `com.komgareader.app.ui.reader.EinkContextEffect`, `com.komgareader.domain.eink.EinkContext`.

- [ ] **Step 3: ReaderRoute reports the reader context**

In `ReaderRoute.kt`: map the active `ViewerMode`/content to `EinkContext` and call `EinkContextEffect(ctx)` (keyed on the mode → follows the in-screen toggle paged⟷webtoon). Mapping:
```kotlin
private fun einkContextFor(mode: ViewerMode, isNovel: Boolean): EinkContext = when {
    isNovel -> EinkContext.NOVEL
    mode == ViewerMode.WEBTOON -> EinkContext.WEBTOON
    mode == ViewerMode.COMIC -> EinkContext.COMIC
    else -> EinkContext.PAGED
}
```
Call it where `ReaderRoute` knows the current `viewerMode`/content (where `EinkReaderEffect(refresher)` stands today — first insert the call **additionally**, removal of `EinkReaderEffect` in Task 7):
```kotlin
    EinkContextEffect(einkContextFor(viewerMode, isNovel = /* content is ReaderContent.Novel */))
```
The implementing agent reads in `ReaderRoute.kt` how the current mode/content type is available there (`viewModel.viewerMode`/`ReaderContent`-`when`) and fills `mode`/`isNovel` accordingly.

- [ ] **Step 4: Build + emulator smoke**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL. (E-Ink functional verification only after Task 8 manually on Boox; emulator uses NoOp → no visible change, must not crash.)

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(eink): Home/Reader report their context → automatic mode switch"
```

---

## Phase 4 — Settings UI

### Task 7: SettingsViewModel + matrix UI + i18n + section

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsViewModel.kt`
- Create: `app/src/main/kotlin/com/komgareader/app/ui/settings/EinkDynamicsSettingsContent.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsSections.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt`, `MapBackedStrings.kt`

- [ ] **Step 1: SettingsViewModel — expose capabilities + overrides + setters**

Inject `EinkController` into the `SettingsViewModel` (Hilt-provided). Expose:
- `val refreshModes: List<EinkModeOption> = einkController.capabilities.refreshModes`
- `val colorModes: List<EinkModeOption> = einkController.capabilities.colorModes`
- `val einkContextProfiles: StateFlow<Map<EinkContext, EinkContextProfile>>` (from `settings.einkContextProfiles`, `stateIn`)
- `fun setEinkRefreshMode(ctx, id: String?)` / `fun setEinkColorMode(ctx, id: String?)` → reads the current profile from the flow, calls `settings.setEinkContextProfile(ctx, updatedProfile)` in `viewModelScope`.

(Pattern: use existing setters in the same ViewModel, e.g. the former `setDeviceManagedRefresh`, as a template.)

- [ ] **Step 2: i18n strings**

Add to `Strings.kt` (interface) + `MapBackedStrings.kt` (de+en maps) — real umlauts in the German values:
- `settingsEinkDynamics` → de "E-Ink dynamics" / en "E-Ink dynamics"
- `settingsEinkDynamicsDesc` → de "Switch refresh and colour mode automatically per reading context." / en "Switch refresh and colour mode automatically per reading context."
- Context labels: `einkContextHome/Paged/Webtoon/Comic/Novel` (de: "Home/Manga/Webtoon/Comic/Novel", en: "Home/Manga/Webtoon/Comic/Novel")
- Axis labels: `einkAxisRefresh` ("Refresh"/"Refresh"), `einkAxisColor` ("Colour"/"Colour")
- Default option: `einkModeDeviceDefault` ("Device default"/"Device default")
- Known mode IDs i18n: `einkRefreshHd/Balanced/Regal/Speed/Ultra`, `einkColorSystem/Color/Mono`. UI fallback: if the ID is unknown, show the `EinkModeOption.label` advertised by the descriptor.

- [ ] **Step 3: `EinkDynamicsSettingsContent` (matrix)**

Composable rendering one row per `EinkContext` (entries order) with two dropdowns (refresh + colour), options from `refreshModes`/`colorModes` + a prepended "Device default" entry (= `null`). Selection → `viewModel.setEinkRefreshMode/​setEinkColorMode`. **E-Ink design language**: flat, 1.5px border, use `BaseDialog`/existing settings dropdown components; gate animations via `LocalEinkMode` (`animation-gating.md`). Label resolution: known ID → i18n, else `option.label`.

Template: an existing settings content with a dropdown (e.g. the novel typography or shell layout picker) as the structural pattern.

- [ ] **Step 4: Register the section (replace the old "E-Ink refresh")**

In `SettingsSections.kt`: **replace** the previous entry with `settingsEinkRefresh` (toggle "Let the device handle refresh") with a section `settingsEinkDynamics` whose `content = { EinkDynamicsSettingsContent(viewModel) }`, suitable icon (existing refresh/eink icon from `AppIcons`), `searchTerms` (refresh, eink, color, mode).
**Visibility:** list the section only when `viewModel.refreshModes.isNotEmpty()` (Boox) — otherwise hide on emulator/non-Boox (pattern: existing conditional sections).

- [ ] **Step 5: Build + i18n parity test**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest --tests "*Strings*"`
Expected: BUILD SUCCESSFUL; i18n DE/EN parity green (if such a test exists).

- [ ] **Step 6: Commit**

```bash
git add -A
git commit -m "feat(eink): settings section 'E-Ink dynamics' (refresh/colour per context)"
```

---

## Phase 5 — Remove the old path

### Task 8: Remove `Viewer.refreshScheduler` + reader triggers + `OnyxRefresher`/`EinkReaderEffect`/`ReaderEinkHolder`

**Files (all in `app/.../ui/reader/` + `eink-onyx/` + `app/di/`):**
- `Viewer.kt`, `ReaderScaffold.kt`, `ReaderViewModel.kt`, `ComicReaderViewModel.kt`, `NovelReaderViewModel.kt`, `PagedReaderScreen.kt`, `WebtoonReaderScreen.kt`, `ComicReaderScreen.kt`, `NovelReaderScreen.kt`, `ReaderRoute.kt`, `EinkReaderEffect.kt` (delete), `ReaderEinkHolder.kt` (delete), `OnyxRefresher.kt` (delete), `AppModule.kt`

- [ ] **Step 1: Clean the `Viewer` contract**

In `Viewer.kt`, remove the property `val refreshScheduler: RefreshScheduler` + its KDoc + the import.

- [ ] **Step 2: Reader VMs**

In `ReaderViewModel.kt`/`ComicReaderViewModel.kt`/`NovelReaderViewModel.kt`: remove the `refreshScheduler` field (override) + all `RefreshScheduler` creation/imports. Remove any `reset()`/`onContentChange` calls.

- [ ] **Step 3: Reader screens**

In `PagedReaderScreen.kt`/`WebtoonReaderScreen.kt`/`ComicReaderScreen.kt`/`NovelReaderScreen.kt`: remove all blocks calling `refreshScheduler.onContentChange(...)` or `refresher.fullRefreshNow/​fullRefreshIfNeeded(...)`, including the `OnyxRefresher` parameter/imports. (Refresh is now done by the device per the selected EinkWise mode.) `ReaderScaffold.kt`: remove the `RefreshScheduler` import/reference.

- [ ] **Step 4: `ReaderRoute.kt`**

Remove the `EinkReaderEffect(refresher)` call + `OnyxRefresher`/`ReaderEinkHolder` reference + the `deviceManagedRefresh` mirroring (`LaunchedEffect { refresher.deviceManaged = ... }`). `EinkContextEffect(...)` (Task 6) stays.

- [ ] **Step 5: Delete files + DI**

```bash
git rm app/src/main/kotlin/com/komgareader/app/ui/reader/EinkReaderEffect.kt app/src/main/kotlin/com/komgareader/app/ui/reader/ReaderEinkHolder.kt eink-onyx/src/main/kotlin/com/komgareader/eink/onyx/OnyxRefresher.kt
```
In `AppModule.kt`: remove the `OnyxRefresher` injection/chaining (`refresher.controller = controller`) in the `einkController` provider; the provider still returns `EinkController`.

- [ ] **Step 6: Build**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL (no references to removed symbols remain).

- [ ] **Step 7: Commit**

```bash
git add -A
git commit -m "refactor(eink): remove old app-driven refresh path (Viewer.refreshScheduler/OnyxRefresher)"
```

---

### Task 9: Remove `deviceManagedRefresh` end-to-end + `RefreshScheduler` + dead Onyx methods

**Files:**
- `domain/.../repository/SettingsRepository.kt`, `data/.../repository/RoomSettingsRepository.kt` (+ fakes)
- `domain/.../model/ReaderPreset.kt`, `domain/.../usecase/ApplyReaderPreset.kt`, `data/.../plugin/ReaderPresetParser.kt` (+ tests)
- `app/.../settings/SettingsViewModel.kt`, `SettingsContent.kt`, `app/.../reader/ReaderViewModel.kt`
- `app/.../i18n/Strings.kt`, `MapBackedStrings.kt`
- `domain/.../eink/RefreshScheduler.kt` (delete) + `domain/src/test/.../RefreshSchedulerTest.kt` (delete)
- `eink-onyx/.../OnyxEinkController.kt` (dead methods)
- Tests: `ReaderViewModelTest.kt`, `SettingsViewModelTest.kt`, `ApplyReaderPresetTest.kt`, `ReaderPresetParserTest.kt`, `RoomSettingsRepositoryTest.kt`

- [ ] **Step 1: Remove `deviceManagedRefresh` from the settings contract**

In `SettingsRepository.kt`: remove `val deviceManagedRefresh` + `suspend fun setDeviceManagedRefresh` + comment. In `RoomSettingsRepository.kt`: remove the override flow + setter + `KEY_DEVICE_MANAGED_REFRESH` (the Room key stays as an unused row in the table — **no** destructive change). Clean all fakes accordingly.

- [ ] **Step 2: Clean the ReaderPreset contract**

In `ReaderPreset.kt`: remove `deviceManagedRefresh: Boolean? = null` from `ReaderPresetOverrides`. In `ApplyReaderPreset.kt`: remove `setDeviceManagedRefresh` from `ReaderPresetSink` + the `o.deviceManagedRefresh?.let(...)` line from `applyReaderPreset`. In `ReaderPresetParser.kt`: remove reading of the `deviceManagedRefresh` key (unknown key in old plugin JSON is thereby ignored — no crash). Clean the related assertions in `ApplyReaderPresetTest.kt`/`ReaderPresetParserTest.kt`.

> **Consequence (noted in handoff/docs):** the shipped `komga-reader-preset-eink` plugin loses its only E-Ink field; it still parses, this field is then ineffective. Per-context E-Ink fields for reader presets are a later additive should.

- [ ] **Step 3: ViewModels + UI toggle**

In `SettingsViewModel.kt`/`ReaderViewModel.kt`: remove all `deviceManagedRefresh` reads/setters/mirrors. In `SettingsContent.kt`: remove the "Let the device handle refresh" toggle (the section is already replaced by "E-Ink dynamics", Task 7). Remove i18n keys `settingsEinkRefresh` (+ description) from `Strings.kt`/`MapBackedStrings.kt`.

- [ ] **Step 4: Delete `RefreshScheduler`**

```bash
git rm domain/src/main/kotlin/com/komgareader/domain/eink/RefreshScheduler.kt domain/src/test/kotlin/com/komgareader/domain/eink/RefreshSchedulerTest.kt
```

- [ ] **Step 5: Remove dead Onyx methods**

In `OnyxEinkController.kt` remove the now-unused `enterFastMode()`, `exitFastMode()`, `fullRefresh(view)`, `setViewFastMode(view)`, `resetViewMode(view)` + unused imports (`android.view.View`, `UpdateMode`). `setInverted`/`refresh`/`setContrast`/`capabilities` + the new methods stay.

- [ ] **Step 6: Build + full test suite of the affected modules**

Run: `./gradlew :domain:test :data:test :app:testDebugUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL, all unit tests green.

- [ ] **Step 7: Commit**

```bash
git add -A
git commit -m "refactor(eink): remove deviceManagedRefresh + RefreshScheduler + dead Onyx methods"
```

---

## Phase 6 — Verification & docs

### Task 10: Emulator smoke, docs follow-up

**Files:**
- `.claude/rules/architecture-seams.md`, `.claude/rules/big-picture-and-goals.md`, `docs/PROJECT-STATUS.md`

- [ ] **Step 1: Emulator smoke (NoOp path)**

Install on the `eink_test` AVD, start the app: no crash; Settings → "E-Ink dynamics" is **hidden** on the emulator (empty `refreshModes`). (If temporarily made visible for testing the UI: selection persists across restart.)
Run: `./gradlew :app:installDebug` + manual smoke.

- [ ] **Step 2: Manual Boox verification (mandatory, not emulatable)**

On a real Onyx Boox Go Color 7 Gen2: check the selected mode per context visually — HD while manga reading (no more GC "Regal" jump), Speed on webtoon scroll, colour toggle works. Change an override in Settings → takes effect on the next context entry. **Only report as "done" after visible proof** (`roadmap-and-invariants`).

- [ ] **Step 3: Docs follow-up (use the `komga-doc-sync` skill)**

`architecture-seams.md` (seam B: new context-based EinkWise path replaces `RefreshScheduler`/`deviceManagedRefresh`; `EinkController` advertises modes + defaults), `big-picture-and-goals.md` (refresh/device-class section), bring `PROJECT-STATUS.md` up to date. Adjust the `Viewer` contract description (no more `refreshScheduler`).

- [ ] **Step 4: Commit**

```bash
git add -A
git commit -m "docs(eink): bring seam-B refresh model (context-based) up to actual state"
```

---

## Self-review (performed)

- **Spec coverage:** refresh axis (Task 2 Onyx mapping, Task 7 UI) ✓ · colour axis (Task 2, Task 7) ✓ · dynamic descriptor/capabilities (Task 2) ✓ · 5 contexts (Task 1) ✓ · controller defaults (Task 2) ✓ · persistence JSON blob (Tasks 3–4) ✓ · auto-switch Home/Reader (Tasks 5–6) ✓ · legacy removal incl. `deviceManagedRefresh` (Tasks 8–9) ✓ · verification + docs (Task 10) ✓.
- **Not in spec, surfaced here:** `deviceManagedRefresh` is part of the READER_PRESET plugin contract → Task 9 Step 2 handles it explicitly (remove field, parser stays tolerant, consequence documented).
- **Type consistency:** `EinkContextProfile`/`EinkModeOption`/`resolveEinkProfile`/`einkContextProfiles`/`applyRefreshMode`/`applyColorMode`/`defaultProfile`/`EinkContextController.applyFor`/`EinkContextEffect` named identically throughout. ID constants (`hd/balanced/regal/speed/ultra`, `system/color/mono`) only in `OnyxEinkController`.
- **Placeholder scan:** no TBD/TODO; all new pure building blocks with full-text code; removals referenced symbol-exactly.
