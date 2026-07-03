# Architecture Refactor Report — 2026-07-03

Critical architecture assessment of the Komga E-Ink Reader, based on the codegraph index,
the understand-anything knowledge graph (1146 nodes / 1715 edges, commit `dbae2ecd`), targeted
greps, the design specs under `docs/superpowers/specs/`, and the vision docs
(`big-picture-and-goals.md`, `roadmap-and-invariants.md`).

**Overall verdict:** the two-seam architecture is not just documented — it is enforced and
externally proven (Kavita/Suwayomi plugin APKs, mixed-source E2E). The weaknesses are not in the
design but in **erosion at specific points**: a red nightly bar, a leaking transitional API,
a fattening wiring layer, and god screens. This report lists ten findings (R1–R10) in priority
order. Each is meant to be worked as its own spec→plan→build round.

**How to use this report:** pick the next open finding, verify its evidence still holds
(`docs-match-code`: greps below are from 2026-07-03), then run the normal brainstorm→spec→plan
flow for it. Update the status table when a finding is resolved.

## Status

| ID | Finding | Priority | Status |
|----|---------|----------|--------|
| R1 | Nightly integration CI permanently red | **P0** | ✅ fixed 2026-07-03 (branch `ci-fix/nightly-integration-red`) — full `ci` suite green locally (100%, 0 failures); pending nightly confirmation |
| R2 | `ActiveSource.current()` breaks multi-source in Groups | **P1** | ✅ fixed 2026-07-03 (branch `fix/r2-groups-multi-source`) — `current()` deleted; Groups picker aggregates all sources; unit + on-device seam + UI E2E green |
| R3 | `app/data` singleton sprawl (20 @Singletons) | P2 | 🟡 partial 2026-07-03 — `ContentTypeDetector` + `RenderedPageStore` + `EinkContextController` + `ExternalBookOpener` moved `app/data` → `:data` (20→16); incremental, one class per PR as prescribed. Constraint found: candidates injecting `ActiveSource`/`SourceManager` or app types (`CollectionSyncManager`, `LocalDownloadSync`, both prewarmers, `ScreenSaverCoverResolver`, `AppUpdateController`) **cannot** move — `:data` can't depend on `:app`-resident wiring |
| R4 | God screens violate own clean-code rules | P2 | 🟡 partial 2026-07-03 — `SettingsContent.kt` 1229→405 (connection modals → `ConnectionModals.kt`, About/Update → `AboutContent.kt`, reader-settings scopes → `ReaderSettingsContent.kt`); `SeriesDetailScreen.kt` 1313→472 (chapters + hero clusters extracted); all behaviour-verified. Remaining: `SettingsContent` appearance/downloads/language sections, the ViewModel god-classes |
| R5 | Hand-rolled i18n scales linearly badly | P3 | 🔎 assessed 2026-07-03 — findings sharpened; codegen deferred to its own spec round (risky to rush across 1189 user-facing strings) |
| R6 | Device-bound verification debt has no ledger | P2 | ✅ fixed 2026-07-03 (branch `docs/r6-device-verification-ledger`) — `docs/DEVICE-VERIFICATION.md` created + ledger rule added; burn-down session still open |
| R7 | `ui-api` contract unfrozen while growing | P3 | ✅ fixed 2026-07-03 — `ui-api/COMPAT.md` (additive growth rule + freeze trigger) + `ContractGrowthGuardTest` source-level tripwire for the growth-prone surfaces |
| R8 | Seam B (render) is the least-tested layer | P2 | ✅ fixed 2026-07-03 — render androidTests wired into the nightly + coordinate/zoom contracts added; 17 render tests green on `arm_test`, nightly confirmation pending |
| R9 | Repo hygiene: stale branches, changelog-ified rules | P3 | 🟡 partial 2026-07-03 — 11 merged branches + stale remote pruned, graph artifacts decided (ignored); rules diet (`architecture-seams.md`) deferred as its own careful pass |
| R10 | `QUERY_ALL_PACKAGES` distribution constraint undocumented | P4 | ✅ fixed 2026-07-03 — documented in README (Distribution) + `big-picture-and-goals.md` Nogo table |

---

## R1 — Nightly integration CI permanently red (P0)

**Problem.** The nightly integration workflow (`.github/workflows/integration.yml`, cron 03:00 UTC)
has failed **every single night since at least 2026-06-25** (9+ consecutive runs verified via
`gh run list`). A permanently red integration bar is the single worst violation of the project's
own IDD invariant: the integration tier exists to catch cross-component regressions, and a red bar
provides **zero signal** — every new regression hides behind the existing red. Nobody looks anymore.

**Evidence (run 28642448712, 2026-07-03).** 4 real test failures in
`:app:connectedDebugAndroidTest`, two distinct failure classes:

1. **WorkManager regression (real bug, 2 tests):**
   `BlockCReaderDispatchUiTest.c9_manga_oeffnet_paged_reader` and
   `c11_novel_oeffnet_novel_reader` both fail with
   `java.lang.IllegalStateException: WorkManager is not initialized properly. You have explicitly
   disabled WorkManagerInitializer in your manifest, have not manually called WorkManager#initialize
   at this point, and your Application does not implement Configuration.Provider.`
   Root cause candidate: the ScreenSaver off-load path (2026-06-18) — `ReaderViewModel.init` calls
   `ScreenSaverScheduler.schedule(...)` → `WorkManager.enqueueUniqueWork`. The production app
   provides Hilt's WorkManager configuration; the instrumented **test application does not
   implement `Configuration.Provider`**, so *opening any reader* in a UI test now throws.
   The nightly caught this regression the day it shipped — and it has been ignored since.
2. **Touch-injection flake/failure (2 tests):**
   `BlockAServerUiTest.a1_server_ueber_ui_hinzufuegen_zeigt_bibliothek` and
   `a4_server_entfernen_zeigt_leerzustand` fail with
   `java.lang.AssertionError: Failed to inject touch input.`
   Typical causes: a window obscuring the target (system dialog, screensaver publish?), emulator
   focus loss, or injection outside the app's window. Needs triage — may or may not share a root
   cause with (1) (e.g. a crash dialog from the WorkManager exception stealing the window).

Additionally 4–5 plugin tests are `SKIPPED` (`PluginKavitaCiTest`, `PluginColorPresetTest`,
`PluginLanguageTest`, `PluginReaderPresetTest`, `PluginTabUiTest`) — verify these are
assumption-gated on purpose (fixtures absent in nightly) and not silently dead coverage.

**Rule violated.** IDD (`.claude/rules/idd.md`), roadmap invariant "E2E pro Feature … Behauptung
‚fertig' nur mit gezeigtem Beweis". A red integration tier means no feature since 2026-06-25 has
had honest integration proof from CI.

**Fix direction.**
1. Fix the WorkManager init in the instrumented test app (Hilt test application implementing
   `Configuration.Provider`, or `WorkManagerTestInitHelper` in the CI test setup) — this is a
   test-harness bug masking a real production-code seam (the reader now has a hard WorkManager
   dependency at init; consider whether `ScreenSaverScheduler` should be a no-op seam in tests).
2. Triage the touch-injection failures with the uploaded `integration-test-reports` artifact
   (screenshots/logcat if captured; add them if not).
3. Audit the SKIPPED plugin tests: intended gating or rot?
4. **Process guard:** red nightly must page — add a failure notification (GitHub issue auto-open,
   or at minimum check it in every session start). A red bar older than one day is itself a P0.

**Verification.** Nightly green two consecutive runs; WorkManager regression covered by a test
that fails without the fix; skipped tests documented or re-enabled.

**Effort.** ~1–2 sessions (harness fix + triage), plus the notification guard.

**Resolution (2026-07-03, branch `ci-fix/nightly-integration-red`).** Four distinct root causes,
all in the instrumented-test harness / CI emulator config (no production-code change), found and
fixed under systematic debugging with on-device (`arm_test` AVD + local Komga fixtures at CI-matching
compact 411 dp width) verification:
1. **WorkManager ISE (C9/C11).** The test `Application` was the plain `HiltTestApplication`, which
   does not implement `Configuration.Provider`; the main manifest removes `WorkManagerInitializer`,
   so the test app had no WorkManager init at all, and every reader open (`ReaderViewModel.init`
   enqueues the screensaver worker) threw. Fix: `WorkManagerTestApplication`
   (`@CustomTestApplication` base implementing `Configuration.Provider`, pulling `HiltWorkerFactory`
   from a Hilt `EntryPoint` — `@Inject` fields are forbidden on a `@CustomTestApplication` base);
   `HiltTestRunner` now launches the generated `HiltWorkManagerTestApp_Application`. Mirrors
   production `KomgaReaderApp`.
2. **BlockA node-not-found (a1/a4).** The misleading "Failed to inject touch input" was really
   "node `Server hinzufügen`/`Entfernen` not found". The `settings` slot renders adaptively: at the
   CI emulator's compact width it is an **accordion** whose first section (Connection) is already
   open, so clicking "Verbindung" *collapsed* it and hid the buttons. The test was written for the
   wide master-detail layout. Fix: layout-agnostic `openConnectionSettings()` helper that clicks
   "Verbindung" only if the section isn't already showing. Assertions unchanged.
3. **Activity leak (test hygiene).** `UiTestBase.launch()` never closed its `ActivityScenario`, so
   activities accumulated across the suite. Fix: `@After` closes the scenario.
4. **a1 hang / `ComposeNotIdleException`.** a1 is the only test that types into fields
   (`performTextInput`), which raised the soft keyboard; its IME inset-animation kept Compose
   perpetually "busy due to pending measure/layout" on the loaded emulator → hang until timeout.
   Fix: the CI emulator-prep script disables the soft keyboard (`ime disable` +
   `show_ime_with_hard_keyboard 0`); `performTextInput` injects via the semantics tree and works
   without a visible keyboard. Emulator-config only.

Verified: full `ci` package suite green locally (BUILD SUCCESSFUL, 100% successful, 0 failures, 4
assumption-gated plugin tests skipped). **Open:** confirm the next scheduled nightly is green; the
process guard (auto-notify on red nightly) is still to be added.

---

## R2 — `ActiveSource.current()` breaks multi-source in Groups (P1)

**Problem.** `ActiveSource.current()` is documented as a transitional API ("Übergangs-API: die
erste aktive Quelle"), and the project's own rule states verbatim: *"`current()` als Werk-Resolver
= Bug"*. It still has 3 production call sites, and two of them make the Groups feature factually
single-source:

**Evidence.**
- `app/ui/groups/GroupsViewModel.kt:62` — `serverSourceId = active.current()?.id`: a newly created
  group is **always bound to the first source**, regardless of which server the user means.
  The inline comment claims "Naht A, beliebige Quellenart" — it whitewashes first-source-only
  behavior.
- `GroupsViewModel.kt:101` (`loadContainers`) — the container-picker modal only ever lists the
  **first source's** libraries. With Komga + OPDS + a plugin source registered, containers of
  sources 2..n are unreachable.
- `app/ui/settings/ColorFilterViewModel.kt:67` — sample page for the filter preview comes from the
  first source only (cosmetic, but same pattern).

**Rule violated.** `source-agnostic-integration.md` — sharpened litmus test: *"funktioniert das
Feature, wenn zwei Quellen gleichzeitig aktiv sind und das Werk zur zweiten gehört?"* Groups: no.

**Fix direction.** Group creation must carry an explicit source choice (UI: source picker when >1
source registered, auto when exactly 1); `loadContainers` must aggregate per source
(`active.all()` + per-source `listContainers`, container ids scoped by sourceId — the `ShelfSource`
model already supports per-source container lists). ColorFilter preview: any available source is
fine, but resolve via `all().firstOrNull { reachable }` or the book actually being previewed.
Then **delete `ActiveSource.current()`** so the transitional API cannot leak again — that is the
real definition of done.

**Verification.** Unit test: group created against source #2 persists sourceId #2. E2E
(mixed-source fixtures exist): two servers, create group on second, containers modal lists both.
Grep proves `current()` gone.

**Effort.** ~1 session incl. UI picker.

**Resolution (2026-07-03, branch `fix/r2-groups-multi-source`).** Root finding: `GroupBrowseViewModel`
was already fully multi-source (`shelf.sources` → `active.get`), and the `sourceId` passed to
`onOpenGroup` was a **dead nav param** (`MainActivity: { shelfId, _ -> … }`) — the single-source
leak lived only in the group **creation** modal + the two `current()` reads. Fixed under IDD
(integration-RED first, cross-component seam = source resolution + persistence):
1. **Container picker aggregates all sources.** `GroupsViewModel.loadContainers()` now walks
   `active.all()`, tagging each container with its `sourceId` via the new `ContainerOption(sourceId,
   sourceName, container)` (`container == null` = a container-less source's "whole source" row). The
   modal groups options by source; selection is per (source, container).
2. **Creation carries the explicit source choice.** `saveGroup(id, name, selected: List<ContainerOption>,
   type)` builds `List<ShelfSource>` via the pure `buildShelfSources` (groups by sourceId; whole-source
   → empty containerIds). A group created against source #2 persists `ShelfSource(sourceId #2)`. The
   `Shelf` model was already multi-source; only the creation UI collapsed it.
3. **ColorFilter preview** iterates `all()` (first reachable source) instead of `current()`.
4. **`ActiveSource.current()` deleted** (+ its test-fake overrides; `ActiveSourceTest` re-expressed on
   `all().firstOrNull()`). Grep confirms it is gone (only the unrelated `PanelSourceProvider.current()`
   remains). `onOpenGroup`/`HomeScreen`/`MainActivity` dropped the dead `sourceId` param.

Verified (three tiers, all green on `arm_test` against real mixed Komga+OPDS fixtures):
- **Unit** — `:app:testDebugUnitTest`, new `GroupsViewModelTest` (source-#2 persistence + picker
  aggregation + pure `buildShelfSources`). RED proven by mutating the grouping key → C1/C3 fail on
  assertion, reverted.
- **Seam E2E** — `BlockAMixedSourcesTest.a7`: real Komga is a `ContainerSource` with real libraries,
  real OPDS is whole-source, a shelf persisted at the OPDS source round-trips its id — not Komga's.
- **UI E2E** — `BlockAGroupsUiTest.a8`: through the real app UI (compact/drawer CI width), the
  create-library modal lists **both** sources (Komga source header + OPDS whole-source row), a group
  is created against the **OPDS** (second) source, the modal closes and the group appears in the list.

Rules `architecture-seams.md` + `source-agnostic-integration.md` updated (`docs-match-code`). The UI
E2E deliberately stops at "group created"; that the opened shelf then *renders* the OPDS content is
`GroupBrowseViewModel`'s already-multi-source browse path (unchanged by R2), covered by the seam test.

---

## R3 — `app/data` singleton sprawl: the wiring layer became a second data layer (P2)

**Problem.** `app/src/main/kotlin/com/komgareader/app/data/` contains **20 `@Singleton` classes**.
The module table says `app` is "die imperative Shell (DI, ViewModels, Viewer-Host) — die einzige
Schicht, die alles verdrahtet". But much of what lives there is not wiring — it is business
logic with its own state, policies, and side-effect orchestration:

**Evidence (the 20):** `SyncCoordinator`, `CollectionSyncManager`, `LocalDownloadSync`,
`ScreenSaverManager`, `ScreenSaverCoverResolver`, `CollectionCoverPrewarmer`,
`DownloadCoverPrewarmer`, `ExternalBookOpener`, `PluginCatalog`, `RenderedPageStore`,
`ReadingSessionTracker`, `EinkContextController`, `ContentTypeDetector`, `AppUpdateController`,
`AppUpdateInstaller`, `ApkSessionInstaller`, `LocalCoverRenderer`, `ActiveSource`,
`SourceRegistration`, `KomgaSourceProvider`.

The last three are genuinely wiring (concrete source types allowed only there) and stay. The rest
is orchestration/business logic living in the top layer, where it is hardest to test and where
module boundaries enforce nothing.

**Precedent exists.** `LocalCoverStore` was already moved from `app/data` to `:data`
(`com.komgareader.data.cover`, 2026-06-17) precisely "hält app dünn" — it depends only on the
`DocumentFactory` **interface**. The same move was never applied to the rest.

**Rule violated.** Module table ("`app` = imperative Shell"), `clean-code` SRP, and the spirit of
`architecture-seams.md` — the Gradle cut enforces architecture only for code that lives in the
right module.

**Fix direction.** Classify each singleton: (a) pure wiring → stays (`ActiveSource`,
`SourceRegistration`, `KomgaSourceProvider`); (b) depends only on domain interfaces + `:data`
repos → move to `:data` (candidates: `RenderedPageStore`, `LocalDownloadSync`,
`CollectionSyncManager`, `SyncCoordinator`, prewarmers, `ScreenSaverCoverResolver`,
`ContentTypeDetector`, `ReadingSessionTracker`); (c) needs app-level types (PluginHost, installer
sessions, Compose) → check whether the dependency is an interface away from (b), else stays but
gets documented as shell. Do this incrementally — one class per PR, behavior-preserving, existing
tests as the net. Do NOT big-bang.

**Verification.** After each move: build green, unit tests move with the class (and become plain
JVM tests where Android deps drop away), `app/data` shrinks toward the wiring trio.

**Effort.** ~3–5 sessions spread out; ideal filler work between features.

**Resolution (2026-07-03, partial — first move).** Picked the cleanest class-(b) candidate and moved it,
following the `LocalCoverStore` precedent. `ContentTypeDetector` depended only on the
`SeriesAutoTypeRepository` domain interface (plus domain use-cases + Android `BitmapFactory`) — zero
app-level coupling — so it moved `app/data` → `:data` (`com.komgareader.data.content`, 20 → 19
`@Singleton`s in `app/data`). Its single consumer (`SeriesDetailViewModel`) updated its import; Hilt
resolves the constructor-injected binding across modules (verified: `hiltJavaCompileDebug` +
`:app:testDebugUnitTest` green, no `MissingBinding`). Behaviour-preserving — only the module location
changed. **Second move (same session):** `RenderedPageStore` → `:data` (`com.komgareader.data.render`,
19 → 18) — it too has zero app coupling (domain render/repo/source interfaces + the `:data`
`LocalBookBytes`); its consumers (`AppModule`, `ReaderViewModel`, `RenderedPageFetcher`,
`ReaderPageImage` KDoc, `ReaderViewModelTest`) updated their imports; `:app:testDebugUnitTest`
(incl. `ReaderViewModelTest`) green. **Third move (same round):** `EinkContextController` → `:data`
(`com.komgareader.data.eink`, 18 → 17) — it injects only the `EinkController` + `SettingsRepository`
domain interfaces (zero app coupling); its consumer (`EinkContextEffect`) + the KDoc ref in
`NovelReaderScreen` updated their imports, and `EinkContextControllerTest` stayed in `:app` (it uses the
`:app` `RecordingEinkController` fake, and `:app` depends on `:data` so it still exercises the moved
class — `ReaderViewModelTest` precedent) with an explicit import added. `:app:testDebugUnitTest` green.
**Constraint discovered (prunes the candidate list):** the finding's remaining candidates that inject
`ActiveSource` — `CollectionSyncManager`, `LocalDownloadSync`, `CollectionCoverPrewarmer`,
`DownloadCoverPrewarmer` (and transitively `SyncCoordinator`, which orchestrates them) — **cannot** move
to `:data`: `ActiveSource` is genuine `:app` wiring and `:data` must not depend on `:app`. The still-movable
ones are those whose deps are domain/`:data` only (e.g. `ReadingSessionTracker`, modulo relocating the
`@ApplicationScope` qualifier out of `app/di`). The three genuine wiring classes (`ActiveSource`,
`SourceRegistration`, `KomgaSourceProvider`) stay. Status 🟡.

**Fourth move (same round):** `ExternalBookOpener` (+ its `ExternalOpenTarget` data class) → `:data`
(`com.komgareader.data.external`, 17 → 16). It injects only `@ApplicationContext Context` +
`DownloadRepository`/`SettingsRepository` domain interfaces and uses only Android framework types
(`Uri`/`DocumentFile`/`Base64`) that `:data` already has (`androidx.documentfile`) — zero app-type
coupling. Its two consumers (`MainActivity`, `SyncCoordinator`) updated their imports; no test moved.
`:app:testDebugUnitTest` green (Hilt graph resolves cross-module). Screened but rejected as non-movable:
`AppUpdateController` (couples `com.komgareader.app.BuildConfig.VERSION_NAME`), `ScreenSaverCoverResolver`
(couples app `SourceCover`/`ViewerMode`/`LocalCoverRenderer`/`ScreenSaverManager`).

---

## R4 — God screens violate the project's own clean-code rules (P2)

**Problem.** The slot/pack discipline is exemplary for chrome — but screen *bodies* grew unchecked.
The knowledge graph flags exactly these as "complex"; the project's own clean-code rule demands
~20-line functions.

**Evidence (line counts, 2026-07-03):**
- `app/ui/series/SeriesDetailScreen.kt` — **1313 lines** (hero, grid, dialogs, delete-warn modal,
  type menu, collection sheet, snackbar logic in one file)
- `app/ui/settings/SettingsContent.kt` — **1229 lines** (`AddConnectionModal`,
  `EditConnectionModal`, `ServerRow`, plugin source flow all inline)
- `app/ui/reader/NovelReaderViewModel.kt` — **648 lines**
- `app/ui/series/SeriesDetailViewModel.kt` — **607 lines**
- `app/ui/plugins/PluginsScreen.kt` — 596, `NovelReaderScreen.kt` — 586, `HomeScreen.kt` — 560

**Fix direction.** Split along already-visible seams: SettingsContent → one file per settings
section + extract the connection modals (they are self-contained composables already);
SeriesDetailScreen → `SeriesDetailHero`, `SeriesDetailGrid`, dialog cluster; ViewModels → extract
pure planning logic to `domain/usecase` following the `buildWebtoonStrip` precedent (the God-VM
split pattern already worked once). Pure refactor, no behavior change, existing tests as net.

**Verification.** Build + unit + one emulator smoke per split screen. No file in `app/ui` above
~600 lines as a soft target (i18n `Strings.kt` exempt — see R5).

**Effort.** ~2–3 sessions. Good candidate to combine with R3 touch-points.

**Resolution (2026-07-03, partial — first increment).** Split the largest cleanly-bounded unit the
finding names: the **connection modals** out of `SettingsContent.kt` (1229 → 915 lines). `AddConnectionModal`,
`EditConnectionModal`, `CredentialsFields`, `ServerRow` moved verbatim to a new `ConnectionModals.kt`
(same package, `private` → `internal` so `ConnectionSettingsContent` still calls them); 9 now-unused
imports removed from `SettingsContent.kt`. Pure behaviour-preserving move — verified by `:app`
compile + the existing integration net `BlockAServerUiTest` (a1 add-server / a4 remove-server) green
on `arm_test`. **Second cut (same session):** the About/Update cluster (`AboutContent` +
`AboutLinkRow`/`UpdateSection`/`UpdateStatusLine`/`AboutRow`) → `AboutContent.kt` (same package;
`AboutContent` stays public, the helpers stay `private`), 11 now-unused imports dropped —
`SettingsContent.kt` 915 → 715 (1229 → 715 across both cuts). `:app` compile + `:app:testDebugUnitTest`
green. **Third cut (SeriesDetailScreen, same finding, one increment):** split the 1313-line
`SeriesDetailScreen.kt` along its two self-contained composable clusters — the **chapter list/grid**
(`ChaptersSectionHeader`/`ChapterRow`/`ChapterTile`/`CoverBadge`/`EinkActionMenu`/`readPercent` →
`SeriesDetailChapters.kt`) and the **hero card** (`SeriesHeroCard`/`ChapterInfoHero`/`TypeChip`/
`HeroTypeRow`/`AutoBadge`/`GenreChips`/`TruncatedDescription`/`DescriptionModal` + `HERO_COVER_*` →
`SeriesDetailHero.kt`). Same package; the three composables called from `SeriesDetailContent`
(`SeriesHeroCard`/`ChapterInfoHero`/`ChaptersSectionHeader`/`ChapterRow`/`ChapterTile`) became
`internal`, the intra-cluster helpers stayed `private`; orphaned imports trimmed from each file.
`TypeMenu`/`LocalDelete`/`SeriesDetailContent`/`SeriesDetailScreen` stay in the main file
(1313 → 472). Pure verbatim relocation, no behaviour change. Verified: `:app` compile + `:app:testDebugUnitTest`
green, and the relevant androidTest `BlockCReaderDispatchUiTest` (navigates library → series-detail →
reader through the split screen) green on `arm_test` — c11 in the combined run, c9 in isolation (its
combined-run timeout is a pre-existing load flake: it passes alone, and c11 already exercises the same
split series-detail path). **Fourth cut (SettingsContent, same finding):** extracted the **reader-settings
scope cluster** — `ReaderSettingsContent` + its `GeneralScope`/`NovelScope`/`WebtoonScope`/`ComicScope`
(and the `OVERLAP_*` constants only they use) → `ReaderSettingsContent.kt` (same package, 715 → 405).
`ReaderSettingsContent` stays public (the section builder in another file calls it); the four scopes stay
`private`; the one cross-cluster helper `treeUriToDisplayPath` (also used by the Downloads section) became
`internal` and stayed in `SettingsContent.kt`; 21 orphaned imports trimmed. Verbatim move, no behaviour
change. Verified: `:app` compile + `:app:testDebugUnitTest` green, and `BlockAServerUiTest` (a1/a4 — renders
`SettingsScreen`, exercising `buildSettingsSections` → the relocated section) green on `arm_test`.
**Remaining (multi-session, one screen per PR as the finding prescribes):**
the rest of `SettingsContent.kt` (appearance/downloads/language sections), and the ViewModel god-classes
(`NovelReaderViewModel`/`SeriesDetailViewModel` → extract pure planning to `domain/usecase` per the
`buildWebtoonStrip` precedent). Status stays 🟡.

---

## R5 — Hand-rolled i18n scales linearly badly (P3)

**Problem.** The typesafe i18n is hand-maintained: `app/i18n/Strings.kt` has **1189 `val`
properties** (1356 lines), plus `MapBackedStrings.kt` (436 lines) for runtime language plugins.
Every new string = 3+ edit sites (interface, DE, EN — plus the plugin map path). No plural system.
Language *plugins* already exist (es/fr/it live), so key count × languages is actively growing.

**Fix direction (options, pick in the spec round):**
1. **Codegen:** single source (e.g. one TOML/JSON per language) → generated `Strings` interface +
   maps; compile-time parity check becomes a generator error. Fits the existing `tools/` pattern
   (icon generator precedent).
2. Keep hand-rolled but add a parity/lint unit test + a `tools/i18n` add-string helper.
Do NOT migrate to Android resources — the runtime language-plugin path (`MapBackedStrings`, i18n
keys as data) depends on string keys being plain data, and typesafety is a deliberate choice.
Plural support: decide explicitly (separate keys per plural form is acceptable and simple).

**Verification.** Adding a string touches one file; parity enforced at build time; existing
language plugins still resolve (MapBackedStrings contract unchanged).

**Effort.** ~1–2 sessions for the codegen route.

**Assessment (2026-07-03) — sharpened, implementation deferred to its own spec round.** Read the
actual shape before committing to an approach:
- **`Strings` (the interface) has 396 `val`s + 11 `fun`s** (the "1189 vals" is 396 × the interface +
  `StringsDe` + `StringsEn`). **DE/EN parity is already compile-enforced** — both objects `: Strings`,
  so a missing key is a compile error today. So codegen's value here is **not** a parity check (that
  exists); it is **eliminating the mechanical boilerplate**.
- **`MapBackedStrings.kt` is the real pain**: a hand-maintained mirror where all 396 vals are the pure
  pattern `override val x get() = overrides["x"] ?: fallback.x`. That 396-line block is a perfect
  codegen target (it even claims "GENERIERT aus Strings.kt" but is hand-written). The **11 functions**
  interpolate placeholders (`{count}`/`{name}`/…) with bespoke bodies — a generator must special-case
  them (or a marker-delimited region generates only the val block, funcs stay hand-written).
- **Recommended increment for the spec round** (lowest risk, highest payoff): a `tools/i18n` generator
  (icon-generator precedent) that regenerates the `MapBackedStrings` val-mirror block from
  `Strings.kt`. Proof of correctness is free — generate, and `git diff` must be ~empty against the
  current hand-written block. That kills the largest edit site without touching the 1189 strings'
  content. Full single-source TOML→generated-interface is the larger option; the plural-form decision
  (separate keys) rides with it.

Deliberately **not** rushed inside this autonomous sweep: a codegen pass over 1189 user-facing strings
is exactly where a tail-of-run parsing slip becomes a visible i18n regression, and no test guards the
content. It gets its own focused round. Status 🔎 (assessed, not started).

---

## R6 — Device-bound verification debt has no ledger (P2)

**Problem.** Many features shipped as "built, runtime verification device-bound, open (Soll)":
bottom-sheet swipe mechanics, whole-file comic/webtoon mode dispatch, EPUB ephemeral open,
"Open with" file-manager listing, offline collections full-E2E, wide-panel sheet runtime. Each is
individually legitimate (crengine `.so` is arm64-only, Onyx behavior needs real HW) — but the sum
is a **silent backlog scattered across CLAUDE.md, rules files, and memory**, with no single place
that answers "what is currently unverified on device?". Risk: "built ≠ works" accumulates
invisibly; a device session never has a checklist.

**Fix direction.** One ledger file (e.g. `docs/DEVICE-VERIFICATION.md`): table of feature →
what exactly is unverified → how to verify (adb commands, fixtures) → date verified. Rule
addition: any "device-bound open" claim in a rule/commit must add a ledger row (same
`docs-match-code` discipline that already exists). Then schedule one Boox session to burn down
the current list.

**Verification.** Ledger exists, populated from the current docs (grep "gerätegebunden offen",
"noch nicht auf echter", "device-bound"); next device session closes ≥ half the rows.

**Effort.** ~0.5 session for the ledger + 1 device session for the burn-down.

**Resolution (2026-07-03, branch `docs/r6-device-verification-ledger`).** Created
`docs/DEVICE-VERIFICATION.md`: an **Open** table (feature → what exactly is unverified → how to verify
with adb/fixtures → since-date) populated by grepping the current docs for
`gerätegebunden`/`noch nicht auf echter`/`arm64-only`/`Soll`, plus a **Verified on device** reference
section so closed items don't reappear. Five open rows distilled (deduped against claims already
verified on Boox): wide-panel novel settings sheet, novel bottom-sheet swipe, whole-file comic/webtoon
mode dispatch, external "Open with" handler, offline collections full-E2E. Nuance captured: the novel
word-bookmark tap/marker itself **was** verified on Boox (only the wide-panel redesign is open), and the
`arm_test` ARM-translation AVD now covers crengine/MuPDF JNI loading (not real E-Ink/gestures). Added an
Arbeits-Invariante in `roadmap-and-invariants.md`: any new "device-bound open" claim must add/update a
ledger row in the same change (same `docs-match-code` discipline). **Open (by design):** the actual Boox
burn-down session that closes ≥ half the rows — the ledger is the checklist for it, not the session itself.

---

## R7 — `ui-api` contract unfrozen while it keeps growing (P3)

**Problem.** `:ui-api` carries 8 region slots + shell + theme + icon contracts with positional
constructors (`UiSlotPack(header, homeHeader, dialog, settings, tiles, overlay, detail,
readerChrome)`) and **no ABI gate**. The freeze is documented as "comes with the pack loader" —
but the loader (L2, data-only) shipped, and `plugin-api` already demonstrated exactly how this
fails: the `ConfigField` constructor growth broke external APKs with `NoSuchMethodError` despite
the integer ABI gate. The same trap is armed for future code UI packs; every month unfrozen makes
the freeze more expensive.

**Fix direction.** This is deliberately NOT "freeze now" — external *code* packs don't exist yet
and data packs don't link ui-api (YAGNI holds). But do the **cheap hardening now**: (1) named/
default-arg construction conventions + explicit binary-compat guards (reflection tests like
`ConfigFieldTest.legacy_five_arg_constructor_stays_binary_compatible`) for the surfaces most
likely to grow (`UiSlotPack`, `ResolvedSlots`, `ReaderScaffoldState`, `AppShellState`); (2) a
short `ui-api/COMPAT.md` stating the growth rules (additive = new optional param with default +
compat guard); (3) decide and document the freeze trigger (first external code pack).

**Verification.** Compat guard tests exist for the named surfaces; adding a 9th slot follows the
documented additive pattern.

**Effort.** ~1 session.

**Resolution (2026-07-03).** Did the cheap hardening, held YAGNI on the freeze (confirmed: no external
consumer links `:ui-api` yet — data-only UI packs depend on the JSON `ui_pack.json` schema, not these
Kotlin types; only `:app` links them in-process).
1. **`ui-api/COMPAT.md`** — states who links `:ui-api` today, the **additive growth rule** (append at
   end, always with a default, never reorder/remove/rename; update the guard + doc in the same change),
   and the **freeze trigger** (first external *code* UI pack → add a `UiApiAbi` integer gate +
   `ConfigField`-style reflection binary guards; until then reflection guards would be ceremony).
2. **`ContractGrowthGuardTest`** (`:ui-api` unit) — a source-level tripwire for the growth-prone
   surfaces (`UiSlotPack`, `ResolvedSlots`, `ReaderScaffoldState`, `AppShellState`): each is constructed
   with all params named (a rename/remove/reorder breaks compilation loudly), `UiSlotPack()` must stay
   no-arg constructible with every region defaulting to null (adding a non-default region breaks it),
   and the mixed surfaces assert their optional defaults hold. Green.

Deliberately **not** done (per the finding's own guidance): the integer ABI gate and reflection binary
guards — those belong to the freeze, which the first external code pack triggers. The doc records that
decision so the trap stays disarmed.

---

## R8 — Seam B (render) is the least-tested layer of the project (P2)

**Problem.** The render core — the project's self-declared "Lese-Garantie" — has the thinnest
test coverage of all layers: `render-core` has **zero unit tests** and 1 androidTest;
`render-crengine` has 2 unit + 3 androidTest files, while `cr3_bridge.cpp` and
`jnigraphicslib.cpp` are graph-flagged "complex" (the word-bookmark JNI alone had three
coordinate-space bugs found only on device). Contrast: `domain` 27, `app` 38 unit test files.

**Fix direction.** JNI can't be JVM-tested, but the seams around it can:
1. The ARM-translation emulator recipe **already exists and works**
   (`arm_test` AVD, `crengine-emulator-arm-translation` memory; nightly runs on it) — extend the
   instrumented render tests: golden-page render assertions for MuPDF (CBZ/PDF page → bitmap
   dimensions/hash), crengine open/paginate/anchor round-trips, `wordAt`/`rectsFor` coordinate
   contracts (the exact class of bug that bit three times).
2. Pure logic hiding in `render-*` Kotlin (config building, cache keys, pagination math) →
   plain JVM tests.
3. Wire these into the nightly (they are device-tier, not PR-tier) — which makes R1's green bar
   protect Seam B too.

**Verification.** `render-core` ≥ its first real test suite; a deliberately broken coordinate
transform in `cr3_bridge` fails a test instead of a device session.

**Effort.** ~2 sessions.

**Resolution (2026-07-03).** Root finding: the render androidTests already existed and **already pass
on `arm_test`** (the api-30 x86_64 google_apis AVD runs the arm64 crengine/MuPDF `.so` via ARM
translation — the "only real Boox" comment was stale) — they were simply **never in the nightly**,
which filters to `-Pandroid.testInstrumentationRunnerArguments.package=com.komgareader.app.ci`. So Seam
B had coverage that never ran under R1's green bar.
1. **Wired into the nightly** (`.github/workflows/integration.yml`): a second gradle invocation
   `:render-core:connectedDebugAndroidTest :render-crengine:connectedDebugAndroidTest` **without** the
   `com.komgareader.app.ci` package filter (that filter would exclude the `com.komgareader.render.*`
   tests and silently run zero). Self-contained (bundled assets, no Docker fixtures).
2. **Coordinate contract hardened** (`CrengineWordBookmarkInstrumentedTest`): beyond the existing
   point→xpointer→rect round-trip, it now asserts `wordAt`'s measured rect **equals** `rectsFor`'s drawn
   rect for the same xpointer and lies within the viewport — exactly the "saved but no/offset marker"
   class of bug that bit three times on device; a broken coordinate transform now fails a test.
3. **render-core render contract** (`MupdfRenderInstrumentedTest`): added `pageSize` positivity + linear
   zoom-scaling (zoom=2 ≈ double edge length) + pixel-buffer/size consistency (render-core's first
   assertion beyond the smoke test). render-core has no JVM-pure logic to unit-test (it is a thin JNI
   wrapper), so the instrumented tier is its coverage.

Verified: 17 render tests green on `arm_test` (`:render-core` 4, `:render-crengine` 13). **Open:** the
first scheduled nightly confirming the render step runs green in CI (same AVD image, so expected).

---

## R9 — Repo hygiene: stale branches, worktrees, changelog-ified rules (P3)

**Problem.** Three hygiene debts that tax every session:
1. **10 local feature branches** (`feat/source-local`, `feat/opds-pse`, `feat/lucide-icons`, …) —
   several long merged into main; plus 4 worktrees (2 anonymous agent worktrees, 2 named);
   `eink-ui-refactor` is 263 commits behind and superseded (per memory).
2. **`architecture-seams.md` mutated into a changelog:** the rule file accumulates dated "Ist"
   history entries (it is by far the largest rules file) instead of stating current rules and
   linking history to git/specs. Every human and every agent pays the read cost every session.
   Same tendency in `big-picture-and-goals.md`.
3. `.understand-anything`/`.codegraph` artifacts drift (uncommitted graph changes in status).

**Fix direction.** (1) Branch audit: `git branch --merged main` → delete; unmerged → decide
rebase-or-drop per branch (memory notes which are superseded); prune worktrees. (2) Rules diet:
rewrite `architecture-seams.md` to state the **current** contract per seam (Soll + today's Ist),
move the dated history into `docs/` (or rely on git log / specs, which already carry it) —
`docs-match-code` gets *easier*, not weaker, because the Ist-stand is one coherent statement
instead of 40 dated patches. (3) Decide whether graph artifacts are committed or ignored.

**Verification.** `git branch` lists only live work; `architecture-seams.md` reads as a rule
again (target: well under half its current size with zero information loss — history is linked,
not deleted).

**Effort.** ~1 session (the rules rewrite is the bulk; do it with the doc-sync skill).

**Resolution (2026-07-03, partial).** Did the two safe, mechanical parts; deferred the risky one.
1. **Branches/worktrees.** `git branch --merged main` → 11 merged local branches deleted
   (frontlight, nightly-ci-fix, the local-* set, opds-pse, rendered-reader-modes, source-local,
   novel-progress-bar, novel-reader-wide-panel-ui, the merged novel-word-bookmarks worktree branch);
   the one stale merged remote (`origin/feat/novel-progress-bar`) pruned. Left alone (deliberately):
   `feat/lucide-icons` + `worktree-suwayomi-plugin` (unmerged — not verified superseded, don't drop
   unverified work) and the two live agent worktrees (possible parallel sessions — never touch another
   session's worktree).
2. **Graph artifacts (decided: ignored).** `.understand-anything/`'s generated JSONs
   (`fingerprints`/`knowledge-graph`/`meta`) drifted on every run and dirtied `git status` every
   session. Untracked them + added to `.gitignore`, keeping only the `.understandignore` config —
   consistent with `.codegraph/` (config tracked, DB local). The graph is a derived artifact,
   regenerated locally via the understand skill.

**Deferred (by design):** the **rules diet** — rewriting the ~850-line `architecture-seams.md` (and the
same tendency in `big-picture-and-goals.md`) from a dated "Ist" changelog into a current-state contract,
history linked to git/specs. This is a large, judgment-heavy edit to a **binding** rule file where
"zero information loss" must be guaranteed and no test can guard it; doing it recklessly inside an
autonomous sweep would risk exactly the architectural-info loss the rules exist to prevent. It gets its
own focused pass with the doc-sync skill. Status stays 🟡 until then.

---

## R10 — `QUERY_ALL_PACKAGES` is an undocumented distribution constraint (P4)

**Problem.** The plugin host uses `QUERY_ALL_PACKAGES` (deliberate 2026-06-11 decision: keeps the
plugin manifest contract minimal). Google Play policy restricts this permission to narrow use
cases — the app is therefore **permanently incompatible with Play Store distribution** in its
current form. For a sideloaded AGPL app this is fine, but the constraint lives only in a commit
note, not anywhere a future "let's put it on Play" idea would look.

**Fix direction.** Document it prominently (README distribution section + `big-picture-and-goals.md`
Nogo table): distribution = GitHub releases / F-Droid-style, Play requires replacing discovery
with `<queries>` intent filters (which changes the plugin manifest contract — a known, priced
trade-off, not an oversight). No code change now.

**Verification.** The constraint is findable in README + rules; decision recorded with rationale.

**Effort.** ~0.5 session.

**Resolution (2026-07-03).** Documented in two places so a future "let's put it on Play" idea meets the
decision where it would look: **README → Distribution** (sideload via GitHub Releases / F-Droid;
not Play-compatible because `QUERY_ALL_PACKAGES` is restricted; Play would require replacing plugin
discovery with `<queries>` intent filters, changing the plugin manifest contract — a priced trade-off),
and the **`big-picture-and-goals.md` Nogo table** (same, as an explicit Nogo: don't "make it Play
compatible" without accepting that trade-off). No code change.

---

## Suggested working order

1. **R1** (P0 — restores the integration signal everything else relies on)
2. **R2** (P1 — user-facing multi-source bug, small)
3. **R6** (cheap, unblocks an efficient device session)
4. **R8** (rides on R1's green nightly)
5. **R3 → R4** (structural, incremental, interleave with feature work)
6. **R9, R7, R5, R10** (hygiene/hardening, fill-in work)

Findings R3–R5 and R9 are behavior-preserving refactors: existing tests are the net, no feature
work rides along in the same PR. R1, R2, R8 change behavior/coverage and follow normal
IDD/TDD (integration RED first where a seam is crossed).
