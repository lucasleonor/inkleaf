# Integration test — Plan 4b: UI test catalog (real user path)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The user-visible end-to-end flows through the real Compose UI: add/remove server, library→series→reader navigation, **correct reader per content type** (core invariant #4), create collection. Built on the Hilt UI infra from Plan 4a.

**Architecture:** Shared `UiTestBase` (Hilt in-memory DB + `createEmptyComposeRule` + seed-before-launch) carries all UI tests (`shared-structure-before-variants`). Reader dispatch is made robustly assertable via **four additive `Modifier.testTag`s** on the reader screen roots (`reader_paged/webtoon/comic/novel`) — semantics-only, no behavior/E-Ink impact. Selection otherwise via visible UI text strings/contentDescriptions.

**Tech Stack:** like Plan 4a (Hilt test, Compose UI test, ActivityScenario). Tests against `emulator-5554`, CI fixtures running.

**Reference:** Spec §2/§9 block A (A1/A4), B (B7), C (C9-C11), D (D14). CLAUDE.md invariant #4 (deterministic viewer dispatch). Rule `shared-structure-before-variants.md`.

---

## Grounding (verified — UI strings + flows)

- **Bottom nav** (`HomeScreen.kt:107-115`, tabs as text **and** contentDescription): "Browse" (library), "Collections", "Libraries", "Plugins", **"Settings"** (Settings is a **tab**, not a route).
- **Add server:** Settings tab "Settings" → section **"Connection"** → "+" (contentDescription **"Add server"**) → modal fields `OutlinedTextField` labels: **"Display name"**, **"Server URL"**, **"Username"**, **"Password"**, **"API key (optional)"**; save button **"Save"** (enabled when name+URL non-empty). Source-kind segment "Komga"/"OPDS".
- **Remove server:** each `ServerRow` has an IconButton contentDescription **"Remove"** (no confirm dialog) → `removeServer(cfg.id)`. Empty → library shows **"No content yet. Connect a Komga server in Settings."**.
- **Series tile** (`SeriesTile.kt`): whole tile clickable; image `contentDescription = series.title`, title also as text → selection `hasContentDescription("Sample-Manga")` / `hasText(...)`.
- **SeriesDetail → Reader:** button **"Read"** (`SeriesDetailScreen.kt:524`, `s.read`).
- **Reader distinction today:** Novel = "Table of contents"/"Typography" (unique), Comic = "Panel mode on/off" (unique), Webtoon = "Switch to paged mode" (unique), **Paged = no unique positive semantic** → testTag needed. Chrome must be visible (tap center) for the overlay buttons.
- **Dispatch logic:** without shelf tag → Manga(CBZ)=PAGED, Novel(EPUB)=NOVEL; webtoon needs shelf `defaultContentType=WEBTOON` (CBZ alone otherwise yields PAGED). `Shelf(id, name, sources: List<ShelfSource>, defaultContentType: ContentType?)`, `ShelfSource(sourceId, containerIds=emptyList())`.
- **Create collection (D14):** "Collections" tab → "+" (contentDescription **"New collection"**) → modal field **"Collection name"**, selection **"Series"**/**"Books"**, confirm **"Create"**.
- **G22:** not robustly UI-assertable (purely visual) → stays with `DisplayBehaviorTest` (documented in Plan 3).
- Infra (Plan 4a): `@HiltAndroidTest`, `HiltAndroidRule`, `createEmptyComposeRule`, `TestDataModule` (in-memory), `@Inject ServerRepository`/`ShelfRepository`, `ActivityScenario.launch(MainActivity::class.java)`. Harness: `CiKomga.A/B`, `CiFixtures`.

---

## Task 1: Make reader dispatch robustly testable — testTags on the reader roots

**Files (prod, additive):**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/PagedReaderScreen.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/WebtoonReaderScreen.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderScreen.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/NovelReaderScreen.kt`

Each of the four reader `@Composable` functions gets a on the **outermost** layout container
(the root `Box`/`Scaffold` enclosing the whole screen):
```kotlin
Modifier.testTag("reader_paged")   // or _webtoon / _comic / _novel
```
`testTag` is semantics-only (invisible, no layout/E-Ink/behavior impact) — it only makes the
core-invariant-#4 dispatch uniquely assertable.

- [ ] **Step 1: Add import + testTag (per file)**

Per reader file: add `import androidx.compose.ui.platform.testTag` and append
`.testTag("reader_<type>")` to the root modifier. Example `PagedReaderScreen` (root container):
```kotlin
// before e.g.:  Box(modifier = Modifier.fillMaxSize()) {
// after:
Box(modifier = Modifier.fillMaxSize().testTag("reader_paged")) {
```
Analogously: `WebtoonReaderScreen` → `"reader_webtoon"`, `ComicReaderScreen` → `"reader_comic"`,
`NovelReaderScreen` → `"reader_novel"`. Identify the root container in each file (the
outermost `Box`/`Scaffold`/`Column` spanning the screen — not an inner element).

- [ ] **Step 2: Compiles**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader/PagedReaderScreen.kt \
        app/src/main/kotlin/com/komgareader/app/ui/reader/WebtoonReaderScreen.kt \
        app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderScreen.kt \
        app/src/main/kotlin/com/komgareader/app/ui/reader/NovelReaderScreen.kt
git commit -m "feat(reader): testTags on reader roots — deterministic dispatch UI-testable (invariant #4)"
```

---

## Task 2: UiTestBase — shared Hilt+Compose+seed scaffold

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/ui/UiTestBase.kt`

Extracts the scaffold established in Plan 4a (smoke) before the 2nd UI test class copies it
(`shared-structure-before-variants`).

- [ ] **Step 1: Write UiTestBase**

```kotlin
package com.komgareader.app.ci.ui

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import com.komgareader.app.MainActivity
import com.komgareader.domain.repository.ServerRepository
import dagger.hilt.android.testing.HiltAndroidRule
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import javax.inject.Inject

/**
 * Base for all Compose UI integration tests: isolated Hilt in-memory DB (via [TestDataModule]),
 * seed BEFORE the activity starts, then manual launch. Subclasses seed in @Before via [seedServers]
 * and call [launch]. Selection via visible UI text strings (no testTags except reader roots).
 */
abstract class UiTestBase {

    @get:Rule(order = 0) val hiltRule = HiltAndroidRule(this)
    @get:Rule(order = 1) val composeRule = createEmptyComposeRule()

    @Inject lateinit var servers: ServerRepository

    /** Injects the Hilt graph. Call in @Before BEFORE seeding. */
    fun inject() = hiltRule.inject()

    fun seedServers(vararg configs: com.komgareader.domain.repository.ServerConfig) =
        runBlocking { configs.forEach { servers.save(it) } }

    /** Starts MainActivity — only call AFTER seeding. */
    fun launch() { ActivityScenario.launch(MainActivity::class.java) }
}
```

> Implementer note: if `@Inject` fields in the abstract base act up with Hilt, move the fields
> into the concrete test classes (Hilt only injects annotated test instances).

- [ ] **Step 2: Migrate the smoke test (Plan 4a) onto the base (DRY)**

Rework `HiltUiSmokeTest` to extend `UiTestBase` (rules/inject/seed from it), only the
`@Test` method remains. Behavior unchanged.

- [ ] **Step 3: Compiles**

Run: `./gradlew :app:compileDebugAndroidTestKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/ui/UiTestBase.kt \
        app/src/androidTest/kotlin/com/komgareader/app/ci/ui/HiltUiSmokeTest.kt
git commit -m "test(ui): UiTestBase — shared Hilt+Compose+seed scaffold (DRY); smoke migrated onto it"
```

---

## Task 3: A1 + A4 — add/remove server via the real UI

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/ui/BlockAServerUiTest.kt`

- [ ] **Step 1: Write the test class**

```kotlin
package com.komgareader.app.ci.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.app.ci.CiFixtures
import com.komgareader.app.ci.CiKomga
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Test
import org.junit.runner.RunWith

/** Spec §9 block A — add server via the real UI (A1) and remove it (A4). */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BlockAServerUiTest : UiTestBase() {

    /**
     * A1: User adds a server via the UI (fill fields → save) and then sees the live library.
     * No DB seeding — the real add-server flow IS the test.
     */
    @Test fun a1_add_server_via_ui_shows_library() {
        inject(); launch()   // start without seed — empty library

        // Go to Settings → Connection → "+".
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Connection").performClick()
        composeRule.onNodeWithContentDescription("Add server").performClick()

        // Fill the fields (basic auth against CI Komga A).
        composeRule.onNodeWithText("Display name").performTextInput("CI-A")
        composeRule.onNodeWithText("Server URL").performTextInput(CiKomga.A.baseUrl)
        composeRule.onNodeWithText("Username").performTextInput(CiKomga.ADMIN_USER)
        composeRule.onNodeWithText("Password").performTextInput(CiKomga.ADMIN_PASS)
        composeRule.onNodeWithText("Save").performClick()

        // Back to the library ("Browse") → live content must appear.
        composeRule.onNodeWithText("Browse").performClick()
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText(CiFixtures.MANGA_SERIES, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * A4: Remove a preconfigured server via the UI → library falls back to the empty state,
     * app does not break.
     */
    @Test fun a4_remove_server_shows_empty_state() {
        inject()
        seedServers(CiKomga.A)
        launch()

        // Wait until the library is loaded, then remove.
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText(CiFixtures.MANGA_SERIES, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Connection").performClick()
        composeRule.onNodeWithContentDescription("Remove").performClick()

        // Back to the library → empty-state text.
        composeRule.onNodeWithText("Browse").performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("No content yet", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }
}
```

> Implementer note: add the needed imports (`onAllNodesWithText`, `waitUntil` is a member of the rule).
> If the settings master-detail view renders "Connection" differently (sidebar vs. accordion depending
> on width), tolerate both paths: if `onNodeWithText("Connection")` does not exist right away, the
> section may already be open — then try the "+" click directly. On the first run, check the actual
> layout via `composeRule.onRoot().printToLog("UI")` and adjust selectors, noting the deviation in the report.

- [ ] **Step 2: Compile + run**

Run: `./gradlew :app:compileDebugAndroidTestKotlin`, then
`ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.ui.BlockAServerUiTest`
Expected: 2 tests green.

- [ ] **Step 3: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/ui/BlockAServerUiTest.kt
git commit -m "test(ui): Block A — add server (A1) + remove→empty state (A4) via real UI"
```

---

## Task 4: B7 + C9/C11 — navigation & deterministic reader dispatch

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/ui/BlockCReaderDispatchUiTest.kt`

- [ ] **Step 1: Write the test class**

```kotlin
package com.komgareader.app.ci.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.app.ci.CiFixtures
import com.komgareader.app.ci.CiKomga
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec §9 block B/C — library→series→reader (B7) and deterministic reader dispatch (C9/C11).
 * Manga(CBZ) → paged reader, Novel(EPUB) → novel reader (core invariant #4).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BlockCReaderDispatchUiTest : UiTestBase() {

    private fun openFirstBookOf(seriesTitle: String) {
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText(seriesTitle, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        // B7: tap tile → SeriesDetail.
        composeRule.onAllNodesWithText(seriesTitle, substring = true)[0].performClick()
        // "Read" opens the reader.
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Read").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Read").performClick()
    }

    /** C9: Manga (CBZ, no shelf tag) → paged reader. */
    @Test fun c9_manga_opens_paged_reader() {
        inject(); seedServers(CiKomga.A); launch()
        openFirstBookOf(CiFixtures.MANGA_SERIES)
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithTag("reader_paged").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("reader_paged").assertIsDisplayed()
    }

    /** C11: Novel (EPUB) → novel reader (format beats everything). */
    @Test fun c11_novel_opens_novel_reader() {
        inject(); seedServers(CiKomga.A); launch()
        openFirstBookOf(CiFixtures.NOVELS_A.first())  // "Alpha-Novel"
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithTag("reader_novel").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("reader_novel").assertIsDisplayed()
    }
}
```

> Implementer note: import `onAllNodesWithTag`. If "Read" is covered by another element or the
> SeriesDetail hero card opens differently, use `printToLog` on the first run. If the reader
> loads briefly after "Read", the `waitUntil` covers that.

- [ ] **Step 2: Compile + run**

Run: compile, then
`ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.ui.BlockCReaderDispatchUiTest`
Expected: 2 tests green (Manga→`reader_paged`, Novel→`reader_novel`).

- [ ] **Step 3: If dispatch is wrong (real finding)**

If manga opens the novel reader or similar, that is a **real violation of invariant #4** — report
as BLOCKED, do not adjust the test.

- [ ] **Step 4: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/ui/BlockCReaderDispatchUiTest.kt
git commit -m "test(ui): Block B/C — navigation + reader dispatch manga→paged, novel→novel (B7/C9/C11)"
```

---

> **C10 (Webtoon→webtoon reader) deliberately NOT in the UI set:** the webtoon reader only engages
> when the content is tagged WEBTOON (shelf `defaultContentType=WEBTOON`). That would need shelf
> seeding whose `ShelfSource.sourceId` exactly matches the `KomgaSource` `id` derived internally from
> `normalizedBase` (`SourceId.of(name, KOMGA, normalizedBase)`) — fragile re-implementation of internal
> normalization. The **webtoon dispatch logic is already green at seam level**
> (Plan 3 `BlockCViewerDispatchTest.c10`, `fallback=WEBTOON` → `WEBTOON`). A UI-level C10 is
> incremental and deferred until there is a clean way to set the shelf tag without re-implementing
> sourceId normalization.

---

## Task 5: D14 — create a collection via the UI

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/ui/BlockDCollectionUiTest.kt`

> Only **create** (local action, stable). The server push/pull sync (block D17) stays excluded until
> the parallel-developed feature lands.

- [ ] **Step 1: Write the test class**

```kotlin
package com.komgareader.app.ci.ui

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.app.ci.CiKomga
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Test
import org.junit.runner.RunWith

/** Spec §9 block D — create a collection via the UI (D14, create only; sync separate). */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BlockDCollectionUiTest : UiTestBase() {

    @Test fun d14_create_collection() {
        inject(); seedServers(CiKomga.A); launch()

        composeRule.onNodeWithText("Collections").performClick()
        composeRule.onNodeWithContentDescription("New collection").performClick()
        composeRule.onNodeWithText("Collection name").performTextInput("My collection")
        composeRule.onNodeWithText("Create").performClick()

        // The new collection must appear in the list.
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("My collection", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
```

> Implementer note: if the "+"/"New collection" action only appears after clicking the tab at the top
> right, or the default kind "Series" must be selected, check on the first run and add selectors.

- [ ] **Step 2: Run + commit**

Run: `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.ui.BlockDCollectionUiTest`
Expected: 1 test green.

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/ui/BlockDCollectionUiTest.kt
git commit -m "test(ui): Block D — create collection via UI (D14)"
```

---

## Task 6: Full UI-set run

- [ ] **Step 1: All UI tests together**

Run: `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.package=com.komgareader.app.ci.ui`
Expected: Smoke (1) + A (2) + C (2) + D (1) = **6 UI tests green**. Together with the 17 seam tests,
this makes **23 integration tests** over `com.komgareader.app.ci.*`.

- [ ] **Step 2: Note G22 status in the spec**

In the spec, mark A1/A4/B7/C9-11/D14 `[UI]` as implemented; G22 stays "only domain unit test
(not robustly UI-assertable without testTag)". Commit:
```bash
git add docs/superpowers/specs/2026-06-10-integration-test-suite-design.md
git commit -m "docs(spec): UI set A1/A4/B7/C9-11/D14 implemented; G22-UI noted as not robust"
```

---

## Self-review (plan author)

- **Spec coverage:** A1 (add-server UI), A4 (remove→empty state), B7 (tile→detail), C9 (manga→paged), C11 (novel→novel), D14 (create collection). C10 (webtoon UI) deferred — logic already seam-green (Plan 3). G22 deliberately not (not robustly UI-assertable).
- **Prod change minimal + justified:** 4 `testTag`s on reader roots — semantics-only, makes invariant #4 robustly testable. No behavior/E-Ink impact.
- **DRY:** `UiTestBase` carries all UI tests; smoke migrated onto it (`shared-structure-before-variants`).
- **Open assumptions (marked in plan):** settings master-detail layout path (Task 3), exact "Read"/tab selectors — implementer verifies on first run via `printToLog`.
- **Do not hide real findings:** wrong reader dispatch (C9-C11) or non-engaging shelf fallback (C10) = BLOCKED, do not weaken the test.

## Next plans

- **CI pipeline** `.gitlab-ci.yml` + runner `devices=["/dev/kvm"]` + stages (build/unit/fixtures/instrumented/teardown) — makes all 24 tests runnable in GitLab.
- **Block D17** (collections push/pull sync), once the feature lands.
- **Plan 5** plugin/modular-UI tests (block H, `[pending]`).
```
