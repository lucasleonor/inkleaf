# Plan: Split the reader into independent per-type views

Status: **Execution — tasks recalculated after T7 merged (`main` @ 2a6d422e)**
Branch: per-task branches off `main` (see Progress)

## Progress (recalculated @ 2a6d422e)

- **T0 + T1 — done** (#74): parent module groups + `:ui:catalog` scaffold, READMEs, `.claude` rules.
- **T12 + T13 — done** (#82, #81, issue #76): Gradle standards (convention plugins, version
  catalog, test-fixtures guard in root `allProjects`, Java 21 single source, version bumps).
  Not part of the original T-list; done alongside.
- **T7 — done** (#83): `MangaReaderViewModel` (spread mode/offset/override, chrome) and
  `WebtoonReaderViewModel` (frameStep gated on screen visibility, chrome) exist and implement
  `Viewer`; `ReaderViewModel` is host-only (loading, advance, paged buttons, progress, pager
  state) and no longer implements `Viewer`. New narrow `ReaderHost` interface bridges
  `navigateTo`/`onPageSettled` from the per-type VMs to the host (wired in `ReaderRoute`).
  `ReaderViewModelTest` split into per-VM files (27 + 5 + 3 green).
  Residual deliberately left for T8: the `ReaderHost` bridge, the in-reader `toggleViewerMode`,
  the duplicated `when(mode)` branches in `ReaderRoute`.
- **T2 — in progress, not merged**: branch `feat/reader-type-split` @ `748f0a1d` has the
  `AdaptiveDialog` contract tests; the dialog impl is in local `stash@{0}`
  ("T2 dialog WIP - hold until PR-A reviewed"). Recover from there when resuming T2.

## Goal (user's words)

"Each reader type is completely independent; we select which one to use based on the
series type. If the type is unknown, open a pop-up asking the user what the series is."

## Confirmed decisions

| # | Decision | User's answer |
|---|----------|---------------|
| Q1 | Series type source: **reuse `ContentType` { MANGA, COMIC, NOVEL, WEBTOON }** (with `Series.contentTypeOverride`, `Shelf.defaultContentType`, `SuggestContentType` auto-detection) | "Reuse ContentType (4 types)" |
| Q2 | Unknown type → popup at reader open; choice **saved as series override** via `SeriesOverrideRepository` (popup appears once per series) | "Save as series override" |
| Q3 | Split scope: **each type gets its own screen AND its own ViewModel behind one shared interface**; chrome (`ReaderScaffold`/`Viewer`) stays shared | "Screens + own ViewModels" |
| Q4 | MANGA vs COMIC: **separate screens**; shared logic (pager, chrome, tap zones) stays as reusable components. Per-type chrome actions differ: **manga loses the webtoon toggle button, webtoon loses the double-spread button** | "Q4 - separate screens, shared components for things that are used on both. Manga should lose the webtoon button and webtoon should drop the double spread button" |
| Q5 | Unknown type: **possible today** — `effectiveType = libraryDefault ?: manualType` (both nullable) and auto-detect may have no verdict; all null → silently falls back to PAGED via format default. Popup fires **when the user taps "read" on the series screen, before navigating to the reader**; answer persisted via `SeriesOverrideRepository` | "let's ask when the user wants tries to read but before opening the reader" |

## Current state (recon, branch `main` @ 33ade448, subagent `reader-recon` — pre-T7; see Progress for the post-#83 delta)

- Dispatch today lives in two places: nav arg `viewerMode` computed in
  `SeriesDetailViewModel` via `ResolveViewerType` (7-level priority,
  `docs/domain/viewer-type-resolution.md`), and `ReaderRoute.kt`'s
  `when(content) / when(mode)` with two identical branches (Pages vs Webtoon).
- Screens (`app/src/main/kotlin/com/inkleaf/app/ui/reader/`): `NovelReaderScreen` (589 ln,
  own `NovelReaderViewModel` 648 ln), `PagedReaderScreen` (451 ln, shared `ReaderViewModel`
  519 ln, spread/double-page slots), `WebtoonReaderScreen` (174 ln, shared VM, LazyColumn
  strip), `ComicReaderScreen` (250 ln, own `ComicReaderViewModel` 255 ln, panel hit-test).
- Shared chrome: `Viewer` interface (29 ln) + `ReaderScaffold` (205 ln) +
  `ReaderChrome` (328 ln) + `ReaderBottomSheet` (189 ln). `ReadingSessionEffect` +
  `EinkContextEffect` per screen.
- `ContentType` reaches the reader only as the MANGA→RTL fallback in
  `ReaderViewModel.resolveRtl` (ReaderViewModel.kt:185–212). No "ask the user" popup
  exists in the reader today; the only manual type choice is the type menu on
  `SeriesDetailScreen` → `SeriesOverrideRepository.set`.
- Tests to keep green: `app/src/test/.../ui/reader/*` (ReaderViewModelTest 932 ln,
  WebtoonStripPlannerTest, PagedReaderTapZonesTest, SpreadFitTest, …),
  `domain/src/test/.../reader|usecase/*`, androidTest reader flows.

## Requirements

1. A single shared interface (screen + ViewModel per type) selects the reader by
   `ContentType`; `ReaderRoute` becomes a thin host that resolves the type and
   delegates.
2. Type resolution order in the reader: series override → shelf default → auto-detect
   (`SuggestContentType`) → **unknown → popup asking the user, answer persisted via
   `SeriesOverrideRepository`**.
3. Each of the 4 types (NOVEL, MANGA, COMIC, WEBTOON) is an independent screen+VM;
   shared chrome stays behind `Viewer`/`ReaderScaffold`.
4. Existing tests stay green; reader behavior (spread slots, tap zones, panel zoom,
   webtoon strip, novel reflow) must not change — this is a structural refactor.

## Non-goals

- Changing `ResolveViewerType` priority table or detection heuristics.
- Changing reading stats (`ReaderKind`) mapping.
- New reader types beyond the four `ContentType` values.

## Open questions

- O3 (Q6): RESOLVED — option A (keep the nav arg, add `contentType`).
- **Q7 (PDF): RESOLVED** — "PDF then follows the same logic as CBZ and CBR": every
  non-EPUB format (`CBZ`/`CBR`/`PDF`) goes through the `ContentType` check and maps to
  an `ImageReaderMode`. Only EPUB forces the Novel reader. Pages still come from
  streaming or MuPDF whole-file rendering (`loadRendered`) — only the *viewer
  selection* changes.
- **Q8 (rename): RESOLVED** — `ViewerMode` → **`ImageReaderMode`** { PAGED, WEBTOON, COMIC },
  the per-book viewer for image files (CBZ/CBR/PDF), picked from `ContentType` or the
  selection dialogs. `ContentType` = series classification; `BookFormat` = file type.
  Context: Navigation Compose routes in `MainActivity.kt` are string patterns
  `reader/{bookId}/{sourceId}/{pageCount}/{format}/{stream}[/{viewerMode}]` with a
  `navArgument("viewerMode") defaultValue "PAGED"`; `navigateToReader()` pops an existing
  `reader/` entry off the back stack first (auto-advance re-entry reads the current
  entry's `viewerMode` and re-navigates with it, MainActivity.kt:326/372). The args land
  in `ReaderViewModel`'s `SavedStateHandle`, which survives process death — changing the
  route shape means old saved state lacks the new arg (needs a fallback). Recommendation:
  keep the route args stable, add nullable `contentType` alongside `viewerMode`, resolve
  `ContentType` in `SeriesDetailViewModel` (already done via `ResolveViewerType`) and let
  the reader prefer `contentType`, falling back to `viewerMode`.
- **Q6 decision: Option A** — keep `viewerMode` nav arg, add nullable `contentType`
  alongside it; `SeriesDetailViewModel` resolves `ContentType` (via `ResolveViewerType`)
  and passes both; reader prefers `contentType`, falls back to `viewerMode`.

Note on "PAGED" (Q5 context): PAGED is the generic paged image viewer
(`PagedReaderScreen`, `HorizontalPager`, one page per screen, tap zones, optional
double spread) — today it serves MANGA (spread-first) and any CBZ/CBR/PDF without a
COMIC/WEBTOON tag. COMIC is the separate panel-zoom viewer, WEBTOON the vertical strip,
NOVEL the EPUB reflow. Unknown type silently landing in PAGED = manga-style paged view.

## Enum inventory today (reader selection)

| Enum | Values | File | Role |
|------|--------|------|------|
| `ContentType` | MANGA, COMIC, NOVEL, WEBTOON | domain/model/ContentType.kt | "What the series is" — shelf default, manual override, pixel auto-detect. User-facing series type. |
| `ViewerType` | PAGED, WEBTOON, NOVEL, COMIC | domain/model/ViewerType.kt | "Which concrete reader the domain resolves" — output of `ResolveViewerType` (7-level priority). MANGA→PAGED, COMIC→COMIC. |
| `ViewerMode` | PAGED, WEBTOON, COMIC | app/ui/reader/ViewerMode.kt | App-side nav arg + in-reader toggle. ViewerType minus NOVEL (novel is picked by format). `ReaderRoute` dispatches on this. |
| `ReaderKind` | PAGED, WEBTOON, COMIC, NOVEL | domain/model/ReadingStats.kt | Stats label per reading session; identical values to `ViewerType`, different consumer. |
| `BookFormat` | CBZ, CBR, PDF, EPUB | domain/model/BookFormat.kt | File format; decides the engine (EPUB→crengine reflow, else paged images). Not a reader choice itself. |

Adjacent enums (settings, not selection): `DisplayMode { EINK, SMARTPHONE }`,
`ReadingDirection { LTR, RTL, VERTICAL, WEBTOON }` (also a `ResolveViewerType` input).

Redundancy: `ViewerType` and `ReaderKind` are duplicate 4-value enums; `ViewerMode` is
`ViewerType` minus NOVEL serialized into nav routes. Target state: one enum
(`ContentType`) drives selection; per-type models own their settings; stats can reuse
one of the existing enums instead of a third copy.

## Format-first resolution flow (user refinement, 2026-12-27)

Three enums, checked in this order when the user starts reading:

1. **`ContentType`** { MANGA, COMIC, NOVEL, WEBTOON } — the series classification
   (Komga-driven / detected / user override), shown on the series screen.
2. On read tap, check **`BookFormat`** first (content type ignored at this step):
   - `EPUB` → always the **Novel reader**.
   - `CBZ`/`CBR`/`PDF` (all non-EPUB formats, Q7) → check `ContentType`:
     MANGA→paged/manga, COMIC→comic, WEBTOON→webtoon;
     `NOVEL` on a non-EPUB file is **invalid** → error + viewer-mode selection dialog;
     `null` (unknown) → the Q5 unknown-type popup (persisted as series override).
3. **`ViewerMode` (to be renamed, Q8)** { PAGED, WEBTOON, COMIC } — the per-book viewer
   for image files, chosen from `ContentType` or the user dialogs; carried as nav arg.

## Draft approach (Gate 3)

### Target architecture

```
SeriesDetailScreen ──tap read──▶ unknown type? ──yes──▶ UnknownTypeDialog ──pick──▶ SeriesOverrideRepository.set
      │ contentType resolved (override → shelf default → auto)                        │ then navigate
      ▼                                                                              ▼
MainActivity route reader/.../{stream}/{viewerMode}/{contentType?} ──▶ ReaderRoute (thin host)
                                                          │ when (contentType)
              ┌────────────┬────────────┬───────────────┴───────┬────────────┐
              ▼            ▼            ▼                       ▼            (EPUB→NOVEL)
        MangaReader  WebtoonReader  ComicReader             NovelReader
        Screen+VM    Screen+VM      (exists)                (exists)
              └────────────┴────────────┬───────────────────────┘
                          shared components: ReaderScaffold + Viewer + ReaderChrome,
                          tap zones, HorizontalPager+prefetch, FilteredReaderAsyncImage,
                          ReadingSessionEffect, EinkContextEffect, host VM (loading/advance)
```

- **Selection**: format-first flow above. `ReaderRoute` dispatches on
  `BookFormat` → `ContentType` → `ImageReaderMode` (renamed `ViewerMode`, carried as
  nav arg per Q6-A). In-reader mode toggle is removed (type is a series-level
  decision, changeable via the existing TypeMenu/override) — derived from Q1+Q4;
  manga screen loses the webtoon button, webtoon loses the spread button.
- **Host VM** (`ReaderViewModel`, slimmed): route identity, content loading
  (`loadBook` → pages/strip/novel), book advance (`advanceToNext/goToPrevious/notice`),
  progress push, hardware-button loop. Shared = components, per user's Q4 answer.
- **Per-type VMs**: `MangaReaderViewModel` (gets the PAGED-ONLY group: requestedPage,
  previousPage, jumpToPage, spread mode/offset/cycle, isRtl/resolveRtl), `WebtoonReaderViewModel`
  (frameStep, displayMode, strip), `ComicReaderViewModel` + `NovelReaderViewModel` (already exist).
  Each implements `Viewer` (chrome) like Comic/Novel do today.
- **Screens**: `manga/MangaReaderScreen` (from `PagedReaderScreen`, spread slots, actions =
  spread cycle only), `webtoon/WebtoonReaderScreen` (strip LazyColumn, no spread, no mode toggle),
  existing `ComicReaderScreen` / `NovelReaderScreen`.
- **Settings**: per-type keys replacing the shared ones — `manga_spread_mode/offset/rtl`,
  `webtoon_frame_step/display_mode/overlap`, `comic_guided_zoom/panel_overlay/use_ml`,
  `novel_*` (existing). Defaults = today's globals; `ReaderSettingsContent` scopes keyed by
  the series' `ContentType`. Settings models live next to `NovelSettings` in `domain/render`.
- **Unknown-type popup**: `SeriesDetailViewModel` — when `effectiveContentType == null`
  (libraryDefault ?: manual, auto all null) and user taps read on a non-EPUB book: emit
  event → `UnknownTypeDialog` in `SeriesDetailScreen` (next to `TypeMenu`, :193-202) →
  `setType()` persists via `SeriesOverrideRepository.set` (:533) → then navigate.
  EPUB skips the popup (format decides NOVEL).
- **Nav (Q6 = option A)**: add nullable `{contentType}` path arg to both reader routes
  (`MainActivity.kt:303, :348`), forward it in both auto-advance lambdas (:328, :374) and
  both `onOpenBook` call sites (:269, :296); `ReaderViewModel` reads it from
  `SavedStateHandle`, falls back to `viewerMode`. `navigateToReader` string helper untouched.
- **Enums**: `ViewerMode` is renamed to **`ImageReaderMode`** (Q8) and becomes the
  per-book image-file viewer (nav arg); `ViewerType`/`ReaderKind` stay (stats +
  resolution) — dedup deferred to a later phase.

### Phases

1. **Type plumbing**: `contentType` nav arg, unknown-type popup + persistence, `ReaderRoute`
   dispatches on `contentType` (screens unchanged). Tests: route/dispatch + popup VM tests.
2. **Per-type VMs + screens**: move PAGED-ONLY/WEBTOON-ONLY state into
   `MangaReaderViewModel`/`WebtoonReaderViewModel`, rename `PagedReaderScreen`→manga,
   strip the webtoon button from manga and spread from webtoon, per-type settings keys.
   Split `ReaderViewModelTest` (29 tests) into per-VM test files; pure tests
   (`PagedReaderTapZonesTest`, `SpreadFitTest`, `WebtoonStripPlannerTest`) move with code.
3. **Cleanup**: enum dedup (`ViewerMode` removal), ARCHITECTURE.md §4 update, delete
   dead `viewerMode` toggle path.

### Risks

- `ReaderViewModelTest` (933 ln, 29 tests) constructs `ReaderViewModel` directly —
  the whole file needs a 1:many move in phase 2; biggest test-migration cost.
- Removing the in-reader mode toggle changes UX (users currently switch paged⇄webtoon
  inside the reader); mitigated by the series-level TypeMenu, but flag for review.
- Auto-advance across books of different types: `contentType` is per-book arg; the
  advance lambdas must forward the *target* book's type, not the current one — resolve
  via `ResolveViewerType` at advance time.

## Target architecture (Mermaid)

### Module DAG (new module `:ui-catalog` added)

```mermaid
flowchart BT
    domain[":domain — pure Kotlin<br/>models, ContentType, BookFormat,<br/>ImageReaderMode, SettingsRepository iface"]
    uiapi[":ui-api — UI contracts<br/>slots/packs/themes/icons, DialogState"]
    uicat[":ui-catalog (NEW) — generic UI elements<br/>public: AdaptiveDialog & co.<br/>internal: DialogElement, EinkDialogElement, SmartphoneDialogElement"]
    data[":data — Room impls, settings keys"]
    src[" :source-api/:source-komga/:source-opds/:source-local"]
    render[" :render-core/:render-crengine"]
    eink[" :eink-onyx"]
    app[" :app — screens, VMs, MainActivity routes<br/>specialized dialogs live here next to consumers<br/>(LibraryGridSizeDialog, ImageReaderModeDialog)"]
    domain --> uiapi --> uicat
    domain --> data
    domain --> src
    domain --> render
    domain --> eink
    uiapi --> app
    uicat --> app
    data --> app
    src --> app
    render --> app
    eink --> app
```

### Reader split (inside `:app`, package `com.inkleaf.app.ui.reader`)

```mermaid
flowchart LR
    SD["SeriesDetailScreen<br/>shows ContentType chip<br/>tap read → format-first resolution"]
    D1["UnknownTypeDialog<br/>(ContentType null)"]
    D2["ImageReaderModeDialog<br/>(non-EPUB + ContentType NOVEL)"]
    RT["ReaderRoute (thin host)<br/>when(bookFormat, contentType)"]
    subgraph readers["per-type: own screen + own VM + own settings"]
        M["manga/<br/>MangaReaderScreen<br/>MangaReaderViewModel<br/>(spread, RTL, scrubber)"]
        W["webtoon/<br/>WebtoonReaderScreen<br/>WebtoonReaderViewModel<br/>(frameStep, displayMode, strip)"]
        C["comic/ ComicReaderScreen + ComicReaderViewModel (exists)"]
        N["novel/ NovelReaderScreen + NovelReaderViewModel (exists)"]
    end
    HOST["ReaderViewModel (host, slimmed)<br/>loading, book advance, hardware buttons,<br/>progress push, chrome plumbing"]
    SHARED["shared components<br/>ReaderScaffold + Viewer + ReaderChrome,<br/>tap zones, pager+prefetch, ReadingSessionEffect"]
    SD -->|"format-first check"| RT
    SD --> D1 -->|"pick → SeriesOverrideRepository.set"| RT
    SD --> D2 -->|"pick ImageReaderMode"| RT
    RT --> M & W & C & N
    HOST --> RT
    M & W & C & N --> SHARED
```

### UI element rule (new standing rule, applied BoyScout-style)

UI elements own the EInk/Smartphone logic. Screens invoke only the **generic** element;
the generic element reads the UI type and delegates to the platform implementation.

- New module **`:ui-catalog`**, package `com.inkleaf.ui.catalog`. Kotlin `internal` is
  module-scoped, so the interface + both platform impls live in this module and are
  invisible outside it; only the generic element is public.
- UI type source: `UiType { EINK, SMARTPHONE }` in the catalog, fed from
  `SettingsRepository.displayMode` via a `LocalUiType` CompositionLocal that `:app` sets
  once at the root. (Today call sites each do `displayMode == DisplayMode.EINK` —
  e.g. WebtoonReaderScreen.kt:74 — that logic moves into the elements.)
- Granularity: one package per UI primitive (`catalog.dialog`, later `catalog.sheet`,
  `catalog.picker`, …). Per primitive: public generic composable + `internal` interface +
  `internal` EInk/Smartphone impls in separate files.
- Dialog example (first primitive to build):
  - `AdaptiveDialog` (public; "GenericDialog" renamed — it adapts per UI type):
    title, optional dismiss button, optional confirm button, fully custom
    `@Composable ColumnScope.() -> Unit` body; reads `LocalUiType`, delegates.
  - `DialogElement` (internal interface), `EinkDialogElement`, `SmartphoneDialogElement`
    (internal, separate files; EInk = no animation, full-refresh-friendly, large tap
    targets — today's `EinkModal`/`EinkTokens` look; Smartphone = Material3 `AlertDialog`
    with motion).
  - Specialized, hyper-specific wrappers next to their consumers (in `:app`):
    `LibraryGridSizeDialog` (next to library UI) and `ImageReaderModeDialog`
    (next to reader UI) — each only builds an `AdaptiveDialog` with its own content.
- Reusability rule: two dialogs never mean two strict dialog elements — one generic
  element, many specialized wrappers. BoyScout: when a screen is edited and needs a
  UI primitive, extract/promote it into the catalog instead of copy-pasting.

## Repository restructure into parent groups (user requirement, 2026-12-27)

Sibling modules move under parent directories; Gradle paths become `:group:name`.
Parents are pure containers (no build file) with a README + docs/; every leaf module
gets its own README (responsibilities, package structure, key classes) and its own
`.claude/` rules dir (root `.claude/rules` stays global; module `.claude` applies to that
subtree only).

```
sources/                 ← was source-api | source-komga | source-opds | source-local
├── README.md + docs/    ← Seam A: contract, registration in app, per-source rules
├── api/                 ← MediaSource, BrowsableSource, SyncingSource (pure JVM)
├── komga/               ← Komga REST impl
├── opds/                ← OPDS/PSE impl
├── local/               ← SAF folder source (only Android-lib source)
render/                  ← Seam B impls; contracts stay in :domain (domain/render, domain/eink)
├── README.md + docs/
├── mupdf/               ← was render-core ("core" misleading → mupdf); MuPDF JNI, Document
└── crengine/            ← was render-crengine; crengine-ng JNI, ReflowableDocument
eink/                    ← device/manufacturer impls; contracts stay in domain/eink
├── README.md + docs/
└── onyx/                ← was eink-onyx; the ONLY manufacturer-specific module today
                           (only one referencing com.onyx.android.sdk) — parent allows more later
ui/                      ← DAG domain → ui/api → ui/catalog → app
├── README.md + docs/
├── api/                 ← was ui-api (slots, shell, theme, icons contracts)
└── catalog/             ← NEW :ui-catalog (generic UI elements, see rule below)
plugins/
├── README.md + docs/    ← plugin system overview: author → sdk → install → host loads
├── api/                 ← was plugin-api: SourcePlugin, ConfigSchema, PluginCategory (published contract)
├── sdk/                 ← was plugin-sdk: shadow-jar bundling domain+sources:api+plugins:api
│                          into com.inkleaf:plugin-sdk (external APKs: compileOnly only)
└── host/                ← was plugin-host: discovery (PackageManager meta), TOFU cert pin,
                           ABI gate, PathClassLoader load, registers SourcePlugin into SourceManager
domain/  data/  app/     ← unchanged
```

Mechanics per group: physical `git mv`; `settings.gradle.kts` includes become
`:sources:api` etc.; update all `project(":source-*")` references — `app` (×4),
`plugins:api`, `plugins:host`, `plugins:sdk` (incl. shadow `include(project(...))` at
plugin-sdk/build.gradle.kts:27), inter-source deps, and `project(":render-core")` /
`project(":render-crengine")` / `project(":eink-onyx")` / `project(":ui-api")` refs in
`app` and elsewhere (grep before/after). Dependency rules unchanged: sources submodules
depend only on `:domain` + `:sources:api`; render/eink submodules only on `:domain`;
`ui/catalog` on `:ui/api` + `:domain`.

Answers recorded: render has **no separate api module** — the interfaces live in
`domain/render` + `domain/eink` (Seam B); they stay there (extracting `render/api` is a
possible later step, not now). `eink-onyx` is indeed the only manufacturer-specific
module. `ui-catalog` does NOT fit inside `ui-api` (it needs its own `internal` scope) —
it becomes `ui/catalog` under the new `ui/` parent; `ui/api` can be split further later.

**Q9 (render/api + eink/api for plugins?) — RESOLVED: no, not now.** Two reasons:
1. Plugins can already compile against the render/eink contracts: `plugins:sdk`'s
   shadow-jar bundles `:domain`, which contains `domain/render` + `domain/eink`. No new
   module is needed for a plugin to `implements Document` / `EinkController`.
2. Extracting them would create a Gradle cycle: `domain` itself references the
   contracts (`SettingsRepository` imports `domain.eink.EinkContext/EinkContextProfile`,
   `DisplayBehavior`/screen-saver models import `EinkCapabilities`), while `render/*` and
   `eink/*` impls depend on `:domain`. Contracts must stay at the bottom of the DAG.
   (`sources/api` can exist because `domain` does not reference `domain.source`.)
What plugins actually lack today is a **loading path**: `plugins:host` only registers
plugin `SourcePlugin`s into `SourceManager`; it has no discovery/registration for
plugin-provided `DocumentFactory` or `EinkController`. That is a code task
(T11, future), not a module move. If a renderer/eink plugin ever ships, extract
`render/api`/`eink/api` then, following the `sources/api` pattern and resolving the cycle.

## Tracking issues

- **#71** — Restructure codebase into parent module groups + generic UI element catalog (T0–T2)
- **#72** — Reader rework: format-first reader selection, per-type screens/VMs/settings (T3–T10)
- **#73** — [low priority] Plugins extend render/eink seams (T11)

## Q10 (themes/icons in catalog?) — RESOLVED: stay in `ui/api`

`ui/catalog` exists for elements that **branch on UI type** and therefore need `internal`
platform impls (public generic + internal EInk/Smartphone versions). Themes and icons
are not that: they are *packs* — data + contract (`IconPack`, `ThemePack`, `DesignTokens`/
`EinkTokens`) swapped as a whole through `ui/api`'s `LocalResolvedSlots` slot system, with
no per-UI-type behavior of their own. They must stay public (the app installs packs
directly), so the catalog's internal-impl structure buys them nothing. If `ui/api` grows too
big later, split it into `ui/api` (slots/shell) + `ui/theme` + `ui/icons` leaves — not into
catalog.

## Tasks (recalculated @ 2a6d422e — T7 done, see Progress)

Statuses: **[done]** merged, **[wip]** branch exists, **[todo]** not started.
Suggested order respects dependencies; each task = one branch + one PR off `main`
(review stop points).

0. **T0 — repository restructure** — **[done #74]** (acceptance met: build+tests green,
   renames in git log, READMEs per module).
1. **T1 — `:ui:catalog` scaffold** — **[done #74]** (`UiType` + `LocalUiType`, root wiring).
2. **T2 — dialog primitive** — **[wip]**: resume `feat/reader-type-split` @ `748f0a1d`
   (contract tests committed; impl in `stash@{0}`). `AdaptiveDialog` (public) + internal
   `DialogElement` / `EinkDialogElement` / `SmartphoneDialogElement` in `:ui:catalog`;
   migrate `EinkModal` call sites BoyScout-style. Acceptance: existing dialogs render
   identically on both UI types; unit test for delegation.
3. **T3 — `ImageReaderModeDialog`** — **[todo]** (needs T2 + T4): wrapper over
   `AdaptiveDialog` in the reader package, options = `ImageReaderMode` values, for the
   invalid combo (non-EPUB + ContentType NOVEL). Acceptance: dialog shows, pick persists.
4. **T4 — format-first resolution** — **[todo]**: `contentType` nav arg (Q6-A, both reader
   routes + auto-advance forwarding), `ViewerMode`→`ImageReaderMode` rename (now also touches
   `MangaReaderViewModel`/`WebtoonReaderViewModel` call sites + screen-saver policy),
   `ResolveReaderForBook` in domain (`BookFormat → ContentType → ImageReaderMode`;
   EPUB→NOVEL rule, non-EPUB+NOVEL→invalid flag, unknown→popup event).
   Acceptance: unit tests for all branches.
5. **T5 — unknown-type popup** — **[todo]** (needs T2 + T4): `UnknownTypeDialog` in series
   UI, fires on tap-read when `ContentType == null` on a non-EPUB book, persists via
   `SeriesOverrideRepository`. Acceptance: popup once per series, then navigate.
6. **T6 — `ReaderRoute` thin host** — **[todo]** (needs T4 for full dispatch): single
   `when(bookFormat, contentType)` dispatch to the 4 readers; delete the duplicated
   Pages/Webtoon `when(mode)` branches. Acceptance: reader tests + navigation smoke green.
7. **T7 — per-type VMs** — **[done #83]**: `MangaReaderViewModel` + `WebtoonReaderViewModel`
   (both implement `Viewer`), host slimmed, `ReaderHost` bridge added, tests split
   (27+5+3 green). Carried to T8: removing the `ReaderHost` bridge and `toggleViewerMode`.
8. **T8 — per-type screens, no toggle, no bridge** — **[todo]** (needs T6): rename
   `PagedReaderScreen`→`MangaReaderScreen`; each image screen talks only to its own VM +
   shared components — drop the `ReaderHost` delegate (navigation/settle/progress either
   move into the per-type VMs or stay explicit host calls from the route); remove the
   in-reader `toggleViewerMode`; per-type chrome actions (manga: no webtoon toggle button,
   webtoon: no spread button). Acceptance: `grep -r toggleViewerMode` finds only the
   removal; UI/device check; all unit tests green.
9. **T9 — per-type settings keys** — **[todo]**: `manga_*`/`webtoon_*`/`comic_*`/`novel_*`
   replacing the shared keys (defaults = today's globals); `MangaReaderViewModel` already
   reads `pagedSpreadMode` — it switches to `manga_spread_mode` here.
   `ReaderSettingsContent` scopes keyed by ContentType. Acceptance: settings persist per type.
10. **T10 — cleanup + docs** — **[todo]**: enum dedup (`ViewerType`/`ReaderKind`;
    `ImageReaderMode` rename lands in T4), ARCHITECTURE.md §4, delete dead toggle path,
    close this plan doc. Acceptance: full build + test suite green.
11. **T11 — plugin render/eink loading path** — **[todo, low, issue #73]**: `plugins:host`
    discovery/registration for plugin `DocumentFactory`/`EinkController` (no module moves;
    contracts stay in `:domain`).
