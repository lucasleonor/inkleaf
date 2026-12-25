# Big-picture completion — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Close the six open big-picture gaps left after the `feat/ui-platform-skins` merge — from "cheap proof" (OPDS live) to "hard end" (UI slot seam).

**Architecture:** Six **independent work streams** (A–F), each runnable and testable on its own, ordered by risk/effort cheap→expensive. Each stream keeps the two seams (`architecture-seams.md`) and the agnosticism rules; none rebuilds the core. Streams can be executed individually, in parallel teams, or sequentially — there is **no** hard dependency between A–F except those noted below.

**Tech Stack:** Kotlin · Jetpack Compose · Hilt · Room · Retrofit/OkHttp · Coil · JUnit/MockWebStubs · Android instrumented tests (`androidTest`) · local test Komga (Docker) + emulator `eink_test` (1264×1680@300).

**State after the merge (verified via grep, not docs — commit `5fd5247`):**
- **#2 Multi-Device:** theme layer **done** — `UiPack`/`DesignTokens`/`packFor` branch on `DisplayBehavior`, `allowsAccentColor` resolved. Open: accent identity (design fork), Kaleido HW verify, broader `LocalDesignTokens` adoption, real device-class detection.
- **#4 Color filter:** **complete** across all 5 readers (`FilteredReaderAsyncImage` + `FilteredReaderImage`). Open: only a coverage proof test.
- **#1 Multi-Server:** seam A clean, OPDS registrable, canary/contract tests exist (`OpdsCanaryInstrumentedTest`, `OpdsE2ETest`). Open: **live mixed** Komga+OPDS operation proven on device.
- **#3 Multi-Reader:** `Viewer` seam there, but `ReaderViewModel` (320 LOC) = god VM (PAGED+WEBTOON+Rendered together).
- **#5 Plugins:** `ColorProfile` table + origin tag there. Open: `plugin-api` module, color-preset import (type c).
- **#6 Modular UI:** `UiPack` theme seam built. Open: layout **slot** seam, `ui-api` module, pack loader (skins plan P2/P3).

**Stream order & dependencies:**
- **A** (OPDS proof) · **B** (filter proof) — independent, cheapest, highest proof value. First.
- **C** (multi-device finish) — independent; contains **one design fork** (accent identity), clarify with the user before executing.
- **D** (god-VM split) — independent; pure refactor on the existing `Viewer` seam.
- **E** (plugin-api + presets) — **requires A green** (agnostic reading path must be proven, otherwise a plugin source cannot deliver pages).
- **F** (UI slot seam) — **benefits from D** (cleaner reader contract), but not a hard dependency.

---

## Stream A — OPDS as live-verified second source (#1 Multi-Server)

**Why:** Seam A is clean, but proven against only *one* live reality (Komga). Until Komga **and** OPDS run live at the same time, a silent Komga assumption can lurk. Sharpened acid test: does the book work when it belongs to the **second** source?

**Files:**
- Test: `app/src/androidTest/kotlin/com/komgareader/app/MixedSourcesLiveTest.kt` (Create)
- Inspect: `app/src/androidTest/kotlin/com/komgareader/app/OpdsCanaryInstrumentedTest.kt`, `app/src/androidTest/kotlin/com/komgareader/app/MultiServerPersistenceTest.kt`
- Inspect: `source-opds/src/main/kotlin/com/komgareader/source/opds/OpdsSource.kt`
- Doc: `.claude/rules/architecture-seams.md`, `.claude/rules/source-agnostic-integration.md` (Modify — remove "Open: OPDS live")

- [ ] **Step A1: Inventory — what does the existing canary already prove?**

Read `OpdsCanaryInstrumentedTest.kt` and `MultiServerPersistenceTest.kt` completely. Note: does the canary run against a **real** OPDS endpoint or an in-test stub? Is it registered **mixed** with Komga (two `ServerConfig`s at once)? Is a page of the OPDS book actually loaded via `openPage`?
Expected outcome: a written gap list (e.g. "canary loads only the feed, never a page" or "only OPDS alone, never mixed").

- [ ] **Step A2: Confirm the local OPDS endpoint of the test Komga**

Komga itself serves OPDS under `/opds/v1.2`. Check against the local test Komga (see `local-test-komga` memory):

Run: `curl -su <user>:<key> http://<komga-host>:<port>/opds/v1.2 | head -40`
Expected: valid OPDS acquisition/navigation feed XML (no 404/401).
→ Thereby the **same** test Komga is simultaneously a Komga-REST source **and** an OPDS source — ideal for "mixed", without a second server.

- [ ] **Step A3: Failing instrumented test — two sources at once, book belongs to the second**

Create `MixedSourcesLiveTest.kt`. The test registers **both** configs (Komga-REST + OPDS, both pointing at the local test Komga), aggregates the library via `ActiveSource.all()`, picks a book of the **OPDS** source (`item.sourceId == opdsId`) and loads its first page via the agnostic seam.

```kotlin
@RunWith(AndroidJUnit4::class)
class MixedSourcesLiveTest {

    @Test
    fun work_from_second_source_resolves_and_streams_a_page() = runBlocking {
        // Arrange: register both sources (same test Komga, once REST, once OPDS feed).
        val komgaId = sourceRegistration.activate(komgaConfig)!!
        val opdsId = sourceRegistration.activate(opdsConfig)!!
        check(komgaId != opdsId) { "IDs must differ — otherwise no real mix" }

        // Act: aggregated library; explicitly take a book of the SECOND (OPDS) source.
        val all = activeSource.all().flatMap { it.libraries() /* etc. — adapt to the real API */ }
        val opdsWork = all.first { it.sourceId == opdsId }
        val opdsSource = activeSource.get(opdsWork.sourceId) as BrowsableSource
        val firstBook = opdsSource.books(opdsWork.remoteId).first()
        val pageBytes = opdsSource.openPage(firstBook.pageRef(0))

        // Assert: real image bytes via the seam, no empty/error body.
        assertThat(pageBytes.size).isGreaterThan(1024)
    }
}
```

(Match method names like `libraries()`/`books()`/`pageRef()` in Step A1 against the real `BrowsableSource` signatures and use them here — do **not** commit invented methods.)

- [ ] **Step A4: Run test, confirm red (for the right reason)**

Run: `./gradlew :app:connectedDebugAndroidTest --tests "com.komgareader.app.MixedSourcesLiveTest"`
Expected: FAIL — either because OPDS registration/page loading still hits a Komga assumption, or (best case) PASS if the seam already holds. On PASS: stream A is pure proof → straight to A6.

- [ ] **Step A5: Fix the real bug (if red)**

Root-cause fix at the found spot — **never** adapt the test to Komga. Typical spots: OPDS `openPage` not implemented, `seriesIdOf`/`coverBytes` Komga-only, URL normalization forcing the Komga path onto OPDS. The fix lives **only** in `source-opds` or the wiring class, never in VM/UI.
Run again until PASS.

- [ ] **Step A6: Emulator proof (visible) + update docs**

Add both sources in Settings, show the library on emulator `eink_test` (screenshot: books of both sources mixed, one OPDS book opened). Then in `architecture-seams.md` and `source-agnostic-integration.md` replace "**Open:** OPDS as end-to-end verified second live source" with "**Actual (2026-06-09):** live mixed verified (`MixedSourcesLiveTest` + emulator screenshot)".

- [ ] **Step A7: Commit**

```bash
git add app/src/androidTest/.../MixedSourcesLiveTest.kt source-opds/ .claude/rules/architecture-seams.md .claude/rules/source-agnostic-integration.md
git commit -m "test(multi-source): OPDS live as second source mixed with Komga proven [#1]"
```

---

## Stream B — Prove color-filter coverage (#4)

**Why:** Implementation is done across all 5 readers (`FilteredReaderAsyncImage`/`FilteredReaderImage`). What is missing is a **regression proof** that no reader path bypasses the filter (a new 6th reader or a refactor could silently break it).

**Files:**
- Test: `app/src/test/kotlin/com/komgareader/app/ui/reader/ReaderFilterCoverageTest.kt` (Create)
- Inspect: `app/src/main/kotlin/com/komgareader/app/ui/reader/{Paged,Webtoon,Comic,Epub,Novel}ReaderScreen.kt`

- [ ] **Step B1: Failing test — every reader screen references a filtered image component**

Static source scan as a test (no Compose runtime needed): every reader screen file must reference `FilteredReaderAsyncImage` **or** `FilteredReaderImage` and must **not** use raw `AsyncImage(`/`Image(` for page content.

```kotlin
class ReaderFilterCoverageTest {
    private val readerDir = File("src/main/kotlin/com/komgareader/app/ui/reader")
    private val screens = listOf(
        "PagedReaderScreen", "WebtoonReaderScreen", "ComicReaderScreen",
        "EpubReaderScreen", "NovelReaderScreen",
    )

    @Test
    fun every_reader_screen_renders_pages_through_the_color_filter() {
        val offenders = screens.filterNot { name ->
            val src = File(readerDir, "$name.kt").readText()
            "FilteredReaderAsyncImage" in src || "FilteredReaderImage" in src
        }
        assertThat(offenders).isEmpty()
    }
}
```

- [ ] **Step B2: Run tests**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.reader.ReaderFilterCoverageTest"`
Expected: PASS (implementation is there). If FAIL → a reader bypasses the filter; switch that screen to `FilteredReader*` until green.

- [ ] **Step B3: Visible E2E proof on the emulator**

Activate a profile with strong contrast/saturation (Settings → Color filter), open one paged and one webtoon reader each, screenshot — page visibly filtered. Proves the static test matches reality.

- [ ] **Step B4: Commit**

```bash
git add app/src/test/.../ReaderFilterCoverageTest.kt
git commit -m "test(color-filter): coverage proof — all readers filter pages [#4]"
```

---

## Stream C — Multi-Device fertigstellen (#2)

**Why:** Theme layer is done after the merge. Three remaining gaps: (C1) so far only `EinkBottomBar` reads `LocalDesignTokens` → accent is real but barely visible; (C2) the accent **identity** is provisional (Indigo) — a deliberate choice to make with the user; (C3) device class comes from user `DisplayMode` + `EinkController.capabilities.canColor`, but `canColor` is unverified on real Onyx HW.

> **DESIGN FORK (clarify with the user before executing):** accent identity for LCD and Kaleido. Options: (a) keep the merged Indigo; (b) a brand-specific color; (c) system-dynamic color on LCD (Material You). Default without a decision: (a) keep. This choice is a one-line token change (`AccentVividLight/Dark`, `AccentMuted`), breaks no tests.

**Files:**
- Modify: selected chrome composables that today hardcode `onSurface`/`primary` for active states (candidates via grep, Step C1)
- Test: `app/src/test/kotlin/com/komgareader/app/ui/theme/DesignTokensTest.kt` (Modify — secure new consumer assumptions if needed)
- Inspect: `domain/src/main/kotlin/com/komgareader/domain/eink/EinkController.kt`, `eink-onyx/.../OnyxEinkController.kt`

- [ ] **Step C1: Record accent consumers — who renders "active"?**

Run: `grep -rn "colorScheme.primary\|onSurface\b" app/src/main/kotlin/com/komgareader/app/ui --include=*.kt | grep -i "select\|active\|tab\|nav\|toggle\|chip"`
For every real "active state" spot (tab indicator, nav selection, toggle knob, selected tile border): switch to `LocalDesignTokens.current.accent`/`onAccent`. **Only** where "active/selected" is meant — neutral text stays `onSurface`.

- [ ] **Step C2: Failing test — tokens separate the three classes on accent**

(`DesignTokensTest` exists; add the class separation if not yet covered.)

```kotlin
@Test fun mono_has_monochrome_accent() {
    val t = designTokensFor(DisplayBehavior(allowsMotion = false, allowsAccentColor = false), dark = false)
    assertThat(t.accent).isEqualTo(Color.Black)
    assertThat(t.usesShadows).isFalse()
}
@Test fun kaleido_has_muted_color_accent_but_stays_flat() {
    val t = designTokensFor(DisplayBehavior(allowsMotion = false, allowsAccentColor = true), dark = false)
    assertThat(t.accent).isEqualTo(AccentMuted)
    assertThat(t.usesShadows).isFalse()
}
@Test fun lcd_has_vivid_accent_and_depth() {
    val t = designTokensFor(DisplayBehavior(allowsMotion = true, allowsAccentColor = true), dark = false)
    assertThat(t.usesShadows).isTrue()
    assertThat(t.cardElevation).isGreaterThan(0.dp)
}
```

- [ ] **Step C3: Run tests**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.theme.DesignTokensTest"`
Expected: PASS.

- [ ] **Step C4: Verify `EinkCapabilities.canColor` on real Onyx HW**

Read: `OnyxEinkController.kt` — where does `canColor` come from? (Onyx SDK query vs. hardcoded.) On a real Go Color 7 via USB: start the app, log `capabilities`, check `canColor == true` → Kaleido pack applies automatically. If `canColor` is hardcoded `false`/`true`: hook it to the SDK device-class query (separate small fix in `eink-onyx`, seam B — do **not** pull it into the UI).
Expected: Go Color 7 resolves `KaleidoPack`, a mono Boox resolves `MonoEinkPack`.

- [ ] **Step C5: Emulator proof of the three looks**

Set the display-mode setting + (for the test) capabilities so that mono/Kaleido/LCD are each resolved once; screenshot per look (mono B/W, Kaleido muted, LCD Indigo+shadows). Proves "one host UI, three looks".

- [ ] **Step C6: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui eink-onyx/ app/src/test/.../DesignTokensTest.kt
git commit -m "feat(device): accent tokens resolved in chrome + Kaleido resolution HW-verified [#2]"
```

---

## Stream D — God-VM split on the Viewer seam (#3 Multi-Reader)

**Why:** `ReaderViewModel` (320 LOC) holds PAGED + WEBTOON + Rendered (offline) together; Comic/Novel have their own VMs. This is the debt from `shared-structure-before-variants.md`: the Nth reader variant drifts because the shared part (chrome/refresh via `Viewer`) is shared, but the **loading/mode state** clumps in the god VM. Goal: split paged-family and webtoon into focused VMs, both still `Viewer`, without changing behavior.

> **Behavior-preserving refactor.** Safety net = the existing tests (`ReaderViewModelTest`, `ReaderFlowInstrumentedTest`). No new function. Staying green is the acceptance criterion.

**Files:**
- Inspect first, completely: `app/.../reader/ReaderViewModel.kt`, `ReaderContent.kt`, `Viewer.kt`, `ReaderRoute.kt`, `ReaderViewModelTest.kt`
- Create: `app/.../reader/WebtoonReaderViewModel.kt`
- Modify: `ReaderViewModel.kt` (trim to paged-family), `ReaderRoute.kt` (dispatch)
- Test: `app/src/test/.../reader/WebtoonReaderViewModelTest.kt` (Create), `ReaderViewModelTest.kt` (Modify)

- [ ] **Step D1: Map actual responsibilities**

Read all four inspect files. Write a table: which fields/methods belong to PAGED-family (streamed/rendered), which to WEBTOON (`loadWebtoonStrip`, `WebtoonStrip`, frame jumps), what is **shared** (refresh, chrome, progress sync, `Viewer` contract). The shared part stays — it already is the `Viewer` seam.
Expected: a clear cut line webtoon ⟂ paged-family + list of the shared building blocks.

- [ ] **Step D2: Confirm characterization tests green (lay the net)**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.reader.ReaderViewModelTest"`
Expected: PASS (baseline). If the test has gaps (e.g. webtoon strip untested), add characterization tests **now** that pin down the current behavior — before moving anything.

- [ ] **Step D3: Failing test for the extracted `WebtoonReaderViewModel`**

```kotlin
class WebtoonReaderViewModelTest {
    @Test fun builds_seamless_strip_across_chapters() = runTest {
        val vm = WebtoonReaderViewModel(/* fakes: ActiveSource provides 2 chapters */)
        vm.open(bookId, sourceId)
        val content = vm.content.value as ReaderContent.Webtoon
        assertThat(content.pages).hasSize(/* sum of pageCounts */)
        assertThat(content.strip.chapters).hasSize(2)
    }
    @Test fun implements_viewer_contract() {
        assertThat(WebtoonReaderViewModel(/*…*/) as Viewer).isNotNull()
    }
}
```

- [ ] **Step D4: Extract `WebtoonReaderViewModel` (move the webtoon path over)**

Move `loadWebtoonStrip`, frame-jump logic, webtoon progress into the new VM; it implements `Viewer` and shares **the same** `RefreshScheduler` instance source as the others. `ReaderContent.Webtoon` stays unchanged. Rework the `toggleViewerMode` path (paged⟷webtoon) so `ReaderRoute` dispatches between the two VMs instead of one VM with a mode flag (or, if the toggle must stay in-VM, document the reasoning in code — no silent god-VM remainder).

- [ ] **Step D5: Trim `ReaderViewModel` to paged-family**

Remove webtoon fields/methods; what remains is streamed (paged) + rendered (offline). The `initialViewerMode` webtoon branch is removed from this VM.

- [ ] **Step D6: Dispatch in `ReaderRoute.kt`**

Extend `when(ViewerMode)` so that WEBTOON → `WebtoonReaderViewModel`, PAGED/COMIC/Rendered → existing VMs. Add Hilt provision of the new VM.

- [ ] **Step D7: All reader tests green**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.reader.*"` and `./gradlew :app:connectedDebugAndroidTest --tests "com.komgareader.app.ReaderFlowInstrumentedTest"`
Expected: PASS (same behavior, split state).

- [ ] **Step D8: docs + Commit**

Pull `architecture-seams.md` (section "Still TODO: god-VM split") to "resolved".

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader app/src/test/.../reader .claude/rules/architecture-seams.md
git commit -m "refactor(reader): God-VM split — WebtoonReaderViewModel on the viewer seam [#3]"
```

---

## Stream E — `plugin-api`-module + color preset import (#5 plugins, type c first)

**Why:** Plugins are phase 4, but the **lowest-risk** type (c) color presets is purely declarative data (JSON → clamped `ColorProfile` numbers) — no classloader/ABI risk, ideal proof of the loading path. Prerequisite: agnostic reading path proven (stream A green), and `ColorProfile`/`color_profiles` with origin tag (exists).

> **Scope cut (YAGNI):** This stream builds **only** type (c) (declarative presets, in-app import of a JSON file) + the thin `plugin-api` module as contract. **No** APK loader, **no** `DexClassLoader`, **no** source plugin (type a) and **no** UI plugin (type b) — those are later, separate plans. Rationale: prove the loading path on the harmless variant first (plugin architecture decision 5 in `big-picture-and-goals.md`).

**Files:**
- Create module: `plugin-api/` (pure Kotlin, depends only on `domain`), `settings.gradle.kts` (Modify), `plugin-api/build.gradle.kts`
- Create: `plugin-api/src/main/kotlin/com/komgareader/plugin/ColorPresetSpec.kt` (declarative DTO + ABI-Integer)
- Create: `data/.../ColorPresetImporter.kt` (JSON → clamped `ColorProfile`, `builtIn=false`, origin-tagged)
- Test: `data/src/test/.../ColorPresetImporterTest.kt`
- Modify: settings UI to "Import preset" (file picker → importer)
- Inspect: `domain/.../model/ColorProfile.kt`, `data/.../db/ColorProfileDao.kt`, `data/.../repository/RoomColorProfileRepository.kt`

- [ ] **Step E1: inventory `ColorProfile` + Origin-Tag**

Read `ColorProfile.kt`, `ColorProfileDao.kt`, `RoomColorProfileRepository.kt`, `ColorProfileSeedTest.kt`. Note: value ranges of each field (saturation/contrast/brightness), how `builtIn`/origin is tagged today, how seeding runs (for reuse on import).

- [ ] **Step E2: Create the `plugin-api` module (contract, not frozen)**

`settings.gradle.kts`: `include(":plugin-api")`. `plugin-api/build.gradle.kts`: pure-Kotlin lib, `implementation(project(":domain"))`, **no** Android/network deps. File `ColorPresetSpec.kt`:

```kotlin
package com.komgareader.plugin

/** ABI gate as two integers (no semver string) — plugin plan decision 2. */
object PluginAbi { const val VERSION = 1; const val MIN_SUPPORTED = 1 }

/**
 * Declarative description of a color preset (plugin type c). Pure data — no code,
 * no classloader. Clamped to the ColorProfile value ranges on import.
 */
data class ColorPresetSpec(
    val abiVersion: Int,
    val name: String,
    val saturation: Float,
    val contrast: Float,
    val brightness: Float,
)
```

- [ ] **Step E3: Failing test — Import clamped & taggt origin**

```kotlin
class ColorPresetImporterTest {
    @Test fun out_of_range_values_are_clamped() {
        val spec = ColorPresetSpec(abiVersion = 1, name = "Wild", saturation = 9f, contrast = -3f, brightness = 2f)
        val profile = ColorPresetImporter.toProfile(spec)
        assertThat(profile.saturation).isAtMost(ColorProfile.SATURATION_MAX)
        assertThat(profile.contrast).isAtLeast(ColorProfile.CONTRAST_MIN)
        assertThat(profile.builtIn).isFalse()        // imported = deletable
    }
    @Test fun incompatible_abi_is_rejected() {
        val spec = ColorPresetSpec(abiVersion = 999, name = "Future", saturation = 1f, contrast = 1f, brightness = 1f)
        assertThat(ColorPresetImporter.toProfileOrNull(spec)).isNull()
    }
}
```

(Match constant names like `SATURATION_MAX` in Step E1 against the real `ColorProfile` limits; if none exist, add them as named constants in `ColorProfile` — no magic number in the importer.)

- [ ] **Step E4: Run test, confirm red**

Run: `./gradlew :data:testDebugUnitTest --tests "*ColorPresetImporterTest"`
Expected: FAIL — `ColorPresetImporter` does not exist.

- [ ] **Step E5: `ColorPresetImporter` implement (clamped, origin-tagged)**

```kotlin
object ColorPresetImporter {
    fun toProfileOrNull(spec: ColorPresetSpec): ColorProfile? {
        if (spec.abiVersion < PluginAbi.MIN_SUPPORTED || spec.abiVersion > PluginAbi.VERSION) return null
        return toProfile(spec)
    }
    fun toProfile(spec: ColorPresetSpec): ColorProfile = ColorProfile(
        name = spec.name,
        saturation = spec.saturation.coerceIn(ColorProfile.SATURATION_MIN, ColorProfile.SATURATION_MAX),
        contrast = spec.contrast.coerceIn(ColorProfile.CONTRAST_MIN, ColorProfile.CONTRAST_MAX),
        brightness = spec.brightness.coerceIn(ColorProfile.BRIGHTNESS_MIN, ColorProfile.BRIGHTNESS_MAX),
        builtIn = false,
    )
}
```

Run again until PASS.

- [ ] **Step E6: Persistence test — imported preset lands in `color_profiles`, deletable**

```kotlin
@Test fun imported_preset_is_persisted_and_deletable() = runTest {
    val id = repo.insert(ColorPresetImporter.toProfile(spec))
    assertThat(repo.all().first().any { it.id == id && !it.builtIn }).isTrue()
    repo.delete(id)
    assertThat(repo.all().first().none { it.id == id }).isTrue()
}
```
Run: `./gradlew :data:testDebugUnitTest --tests "*ColorProfileRepositoryTest"` → PASS.

- [ ] **Step E7: Settings UI — "Import preset" (file picker → importer)**

In the color-filter settings section, add an `EinkOutlinedButton` "Import preset": `ActivityResultContracts.OpenDocument` (`application/json`) → parse JSON to `ColorPresetSpec` (kotlinx.serialization) → `ColorPresetImporter.toProfileOrNull` → on `null` a localized error toast, otherwise save + refresh the list. Visible text via i18n DE+EN.

- [ ] **Step E8: E2E proof on the emulator**

Put a `preset.json` on the device, import it, the preset appears in the list, apply it to a reader (screenshot), delete it again. Proves the whole loading path without classloader risk.

- [ ] **Step E9: Provenance + docs + Commit**

Since presets can be an external data source: short note in the project provenance (preset JSON format spec, ABI version). `big-picture-and-goals.md` plugin section: type (c) "built, in-app import; APK loader still TODO".

```bash
git add plugin-api/ settings.gradle.kts data/ app/src/main/kotlin/com/komgareader/app/ui/settings .claude/rules/big-picture-and-goals.md
git commit -m "feat(plugins): plugin-api contract + Color-Preset-Import (type c) [#5]"
```

---

## Stream F — UI slot seam for the chrome (#6 Modular UI, skins plan P2)

**Why:** The theme-pack seam (`UiPack`) is built. The hard end is the **layout slot seam**: addressable, individually replaceable chrome regions (header/overlay/tiles/nav/settings/dialog), host renders + enforces E-ink invariants, missing slot → default (like `StubSource`). That is skins plan P2.

> **Benefits from stream D** (cleaner reader contract) and from the already extracted building blocks (`SeriesTile`, `StandardTopAppBar`, `ReaderScaffold`, `BaseDialog`). **YAGNI/scope discipline:** make only **one** region really slot-capable (header) and prove an alternative pack can replace it — do not speculatively make all six slots at once. The contract is extracted from the first real slot, not invented upfront (skins plan guardrail 3, "do not freeze ABI now").

**Files:**
- Create: `app/.../ui/slots/UiSlots.kt` (slot contract: named composable lambdas with default), `app/.../ui/slots/DefaultSlots.kt`
- Modify: `StandardTopAppBar` call sites (obtain the header via the slot)
- Test: `app/src/test/.../ui/slots/SlotFallbackTest.kt`
- Doc: `big-picture-and-goals.md` (ui-modularity current state), `architecture-seams.md`

- [ ] **Step F1: Slot inventory + pick the first region**

Read `StandardTopAppBar.kt`, `ReaderScaffold.kt`, `BaseDialog.kt`. Fix the slot list (header/overlay/tiles/nav/settings/dialog) **as names**, but in this stream implement **only the header slot** end-to-end. Rationale in code: the header used to be duplicated everywhere (now `StandardTopAppBar`) → ideal first replaceable slot.

- [ ] **Step F2: Failing test — missing slot falls back to default**

```kotlin
class SlotFallbackTest {
    @Test fun missing_header_slot_falls_back_to_default_pack() {
        val pack = UiSlotPack(header = null)        // community pack without header
        val resolved = UiSlots.resolve(pack)
        assertThat(resolved.header).isEqualTo(DefaultSlots.header)   // default, never null
    }
    @Test fun provided_slot_overrides_default() {
        val custom: HeaderSlot = { /* alt */ }
        val resolved = UiSlots.resolve(UiSlotPack(header = custom))
        assertThat(resolved.header).isEqualTo(custom)
    }
}
```

- [ ] **Step F3: Run test, confirm red**

Run: `./gradlew :app:testDebugUnitTest --tests "*SlotFallbackTest"`
Expected: FAIL — types `UiSlotPack`/`UiSlots`/`HeaderSlot` do not exist.

- [ ] **Step F4: slot contract + Resolver implement (Default = supplied Onyx-Look-UI)**

```kotlin
typealias HeaderSlot = @Composable (title: String, onBack: (() -> Unit)?) -> Unit

/** A UI pack fills one, several, or no slots. Null = host takes the default (like StubSource). */
data class UiSlotPack(val header: HeaderSlot? = null /* further slots later, all optional */)

data class ResolvedSlots(val header: HeaderSlot)

object UiSlots {
    fun resolve(pack: UiSlotPack): ResolvedSlots =
        ResolvedSlots(header = pack.header ?: DefaultSlots.header)
}

object DefaultSlots {
    val header: HeaderSlot = { title, onBack -> StandardTopAppBar(title = title, onBack = onBack) }
}
```

Run F2 until PASS.

- [ ] **Step F5: Host renders the header via the slot + enforces invariants**

Rework the header call site(s) so they render `LocalResolvedSlots.current.header(title, onBack)` instead of `StandardTopAppBar` directly. Provide `LocalResolvedSlots` in the theme/host layer (default pack). **Important:** motion/accent stay host-gated (`LocalDisplayBehavior`/`LocalDesignTokens`) — a pack only supplies content/structure, never the motion/color policy.

- [ ] **Step F6: Proof — alternative header pack without core change**

Hook a trivial second `UiSlotPack` with a different header (e.g. centered title) into a debug/preview path, emulator screenshot: header different, rest unchanged, E-ink invariants held. That is the concrete proof "chrome swappable, core stays".

- [ ] **Step F7: Update docs + commit**

`big-picture-and-goals.md` ui-modularity section + `architecture-seams.md`: "header slot seam built (first region); further slots + `ui-api` extraction + APK loader still TODO (skins plan P2/P3)". Do not claim any type as real that does not exist.

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/slots app/src/main/kotlin/com/komgareader/app/ui .claude/rules
git commit -m "feat(ui): header slot seam — first replaceable chrome region [#6 ui-modularity P2]"
```

---

## Self-review (against the 6 points)

- **#1 OPDS live:** Stream A (live mixed, book of the second source, page via seam). ✓
- **#2 Multi-Device:** Stream C (accent consumers, class-separation tests, Kaleido HW verify). Theme build was already in the merge. ✓
- **#3 God-VM:** Stream D (webtoon VM extracted, both on `Viewer`, behavior preserved). ✓
- **#4 Color filter:** Stream B (coverage proof test + E2E). Impl. was already there. ✓
- **#5 Plugins:** Stream E (`plugin-api` + preset import type c, clamped/origin-tagged). type a/b deliberately cut out. ✓
- **#6 Modular UI:** Stream F (header slot seam as first region + fallback). Further slots/`ui-api`/loader deliberately later. ✓

**Open design forks (before execution with the user):** accent identity (stream C, default = keep Indigo).

**Cross-cutting invariants (all streams):** test-driven where pure · E2E/emulator per visible feature · seams A/B never bypassed · E-ink invariants host-enforced · i18n DE+EN · `docs-match-code` (update the affected rule in the same commit) · AGPL/provenance for external data (stream E).
