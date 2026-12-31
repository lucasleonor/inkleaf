# Task breakdown: reader-type split + module restructure

Source of truth: `docs/superpowers/plans/2026-12-27-reader-type-split.md` + ADR `docs/adr/0001-parent-module-groups-and-ui-catalog.md`.
Tracker: issues #71 (T0–T2), #72 (T3–T10), #73 (T11). Branch: `feat/reader-type-split` off `main`.

## T0 — repository restructure into parent groups

**Depends on:** none · **Issue:** #71 · **Status:** Done (commit b27800bb, reviewer PASS 6/6)

**Goal:** Move sibling modules under parent dirs so the seam structure is visible; keep the build green throughout.

**Scope:** `settings.gradle.kts`; `git mv` of `source-api→sources/api`, `source-komga→sources/komga`, `source-opds→sources/opds`, `source-local→sources/local`, `render-core→render/mupdf`, `render-crengine→render/crengine`, `eink-onyx→eink/onyx`, `ui-api→ui/api`, `plugin-api→plugins/api`, `plugin-sdk→plugins/sdk`, `plugin-host→plugins/host`; all `project(":...")` references (app, plugins, inter-module); parent `README.md` + `docs/` per group; per-module `README.md` + `.claude/` rules dir. New module `ui/catalog` is T1, not here.

**Acceptance criteria:**
1. `JAVA_HOME=/var/home/leonor/.jdks/temurin-21.0.12.1 ./gradlew assembleDebug` (or `build`) is green after the move.
2. `grep -rn '":source-\|":render-core"\|":render-crengine"\|":eink-onyx"\|":ui-api"\|":plugin-' --include=*.kts` finds nothing outside `build/`.
3. Unit tests pass (`:domain:test`, `:app:testDebugUnitTest` at minimum).
4. Every module dir has `README.md`; every parent has `README.md` + `docs/`; every module has `.claude/`.
5. `git log` shows the moves as renames.

**Out of scope:** any behavior change; the reader rework (T3+); creating `ui/catalog`.

## T1 — `:ui:catalog` scaffold

**Depends on:** T0 · **Issue:** #71 · **Status:** Done (commit 567eb05f, review PASS 5/5)

**Goal:** New Gradle module `ui/catalog` (namespace `com.inkleaf.ui.catalog`) depending on `:ui:api` + `:domain` + compose; `UiType { EINK, SMARTPHONE }` + `LocalUiType` CompositionLocal; `:app` sets it once at the root from `SettingsRepository.displayMode`.

**Acceptance criteria:**
1. Module included in `settings.gradle.kts` as `:ui:catalog`, builds, `:app` compiles with the `LocalUiType` provider wired.
2. Unit test: `UiType` mapping from `DisplayMode` string.

**Out of scope:** any concrete element (T2); moving themes/icons (stays in `ui/api` per ADR-0001).

## T2 — dialog primitive in the catalog

**Depends on:** T1 · **Issue:** #71 · **Status:** Open

**Goal:** Generic, reusable dialog element that owns the EInk/Smartphone delegation.

**Scope:** `ui/catalog/src/main/kotlin/com/inkleaf/ui/catalog/dialog/` — public `AdaptiveDialog` (title, optional dismiss, optional confirm, fully custom `@Composable ColumnScope.() -> Unit` body; reads `LocalUiType`, delegates), `internal DialogElement` interface, `internal EinkDialogElement` + `internal SmartphoneDialogElement` in separate files (EInk = no animation/large targets, today's EinkModal look; Smartphone = Material3 AlertDialog with motion). Migrate existing `EinkModal` call sites to `AdaptiveDialog` (BoyScout).

**Acceptance criteria:**
1. `AdaptiveDialog` is the only public dialog API of `:ui:catalog`; interface + impls are `internal` (verified by compile).
2. All existing dialog call sites compile and render through it on both UI types.
3. Unit/widget test: delegation picks the right impl per `UiType`.

**Out of scope:** specialized dialogs (T3, T5); other primitives (sheets, pickers — later, BoyScout).

## T3 — `ImageReaderModeDialog`

**Depends on:** T2, T4 · **Issue:** #72 · **Status:** Open

**Goal:** Hyper-specific dialog (lives in the reader UI package, not reusable) that builds an `AdaptiveDialog` listing `ImageReaderMode` options; used when a non-EPUB book has ContentType NOVEL (invalid combo).

**Acceptance criteria:**
1. Dialog shows the three modes, pick is returned via callback/persisted by caller.
2. Compiles against `AdaptiveDialog` only (no direct platform dialog).

## T4 — format-first resolution + ImageReaderMode rename

**Depends on:** T0 · **Issue:** #72 · **Status:** Open

**Goal:** Reader selection becomes a pure function: `BookFormat → ContentType → ImageReaderMode`, with explicit invalid/unknown outcomes instead of silent fallbacks.

**Scope:** rename `ViewerMode` → `ImageReaderMode` (app `ui/reader`); new domain use case (e.g. `ResolveReaderForBook`) implementing: EPUB→NOVEL; CBZ/CBR/PDF→map ContentType (MANGA→PAGED, COMIC→COMIC, WEBTOON→WEBTOON), NOVEL→Invalid, null→Unknown; add nullable `contentType` nav arg to both reader routes in `MainActivity` (keep `viewerMode` arg per Q6-A), forward it in auto-advance lambdas; `ReaderViewModel` reads it with fallback.

**Acceptance criteria:**
1. Unit tests cover every branch (EPUB, CBZ/CBR/PDF × MANGA/COMIC/WEBTOON/NOVEL/null).
2. Route change compiles; auto-advance forwards both args.
3. Existing `ResolveViewerType` tests still green (it stays for the series screen).

**Out of scope:** changing detection heuristics; UI of dialogs (T3/T5).

## T5 — type-prompt popup at tap-read (covers T3: unknown + invalid)

**Depends on:** T2, T4 · **Issue:** #72 · **Status:** Open

**Goal:** When the user taps read on a non-EPUB book and the series needs a type decision — no resolved ContentType (**UNKNOWN**) or ContentType NOVEL on an image file (**INVALID**, formerly T3) — ask on the series details screen before the reader opens; persist the answer as a series override so it asks once. One dialog, the title/body switch per kind; NOVEL is never offered (non-EPUB file, novel reader is EPUB-only). T3 is closed unmerged — same flow.

**Scope:** `typePromptFor(format, contentType)` + `TypePromptKind` and `TypePromptDialog` in series UI (wraps `AdaptiveDialog` with an `Info` spec); `SeriesOverrideRepository.set` on pick; then navigate with the picked `contentType` arg.

**Acceptance criteria:**
1. Unit test: `typePromptFor` — EPUB → null; image + null → UNKNOWN; image + NOVEL → INVALID; image + MANGA/COMIC/WEBTOON → null.
2. EPUB skips the popup.
3. Popup appears once per series (override present afterwards); the reader never opens before the pick.

## T6 — thin `ReaderRoute` host

**Depends on:** T4 · **Issue:** #72 · **Status:** Open

**Goal:** `ReaderRoute` dispatches `when(bookFormat/contentType)` to the 4 readers; delete the duplicated Pages/Webtoon `when(mode)` branches and the in-reader mode toggle.

**Acceptance criteria:**
1. Dispatch table unit-tested (format × contentType → screen type).
2. Reader nav smoke (existing instrumented/unit tests) green.

## T7 — per-type ViewModels

**Depends on:** T6 · **Issue:** #72 · **Status:** Open

**Goal:** Move PAGED-ONLY state from `ReaderViewModel` into new `MangaReaderViewModel`; WEBTOON-ONLY into `WebtoonReaderViewModel`; `ReaderViewModel` keeps host duties (loading, book advance, hardware buttons, progress). Both new VMs implement `Viewer`.

**Acceptance criteria:**
1. `ReaderViewModelTest` split into per-VM test files; all tests green.
2. No screen still reads paged/webtoon-only state from the host VM.

## T8 — per-type screens + buttons

**Depends on:** T7 · **Issue:** #72 · **Status:** Open

**Goal:** `PagedReaderScreen` → `manga/MangaReaderScreen` (spread button stays, webtoon toggle removed); webtoon screen without spread button; no in-reader mode toggle anywhere.

**Acceptance criteria:**
1. Pure tests moved with code (`PagedReaderTapZonesTest`, `SpreadFitTest`) green.
2. UI check: manga has no webtoon button, webtoon has no spread button.

## T9 — per-type settings keys

**Depends on:** T8 · **Issue:** #72 · **Status:** Open

**Goal:** `manga_*` / `webtoon_*` / `comic_*` / `novel_*` settings keys replace shared ones; `ReaderSettingsContent` scopes keyed by the series' ContentType; defaults = today's globals.

**Acceptance criteria:**
1. Settings persist per type; existing users keep today's defaults.
2. Settings UI tests green.

## T10 — cleanup + docs

**Depends on:** T6–T9 · **Issue:** #72 · **Status:** Open

**Goal:** Enum dedup (`ViewerType`/`ReaderKind`), `ARCHITECTURE.md` §4 update, delete dead toggle path, close out the plan doc.

**Acceptance criteria:** full build + test suite green; docs match the new structure.

## T11 — plugin-provided render/eink controllers (low priority)

**Depends on:** none (future) · **Issue:** #73 · **Status:** Open

**Goal:** `plugins:host` discovers and registers plugin-provided `DocumentFactory` / `EinkController` (TOFU/ABI gates like sources). No module moves.

**Acceptance criteria:** a test plugin with an `EinkController` is discovered and registered; unit tests green.
