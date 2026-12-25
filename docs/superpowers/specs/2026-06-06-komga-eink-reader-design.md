# Komga E-Ink Reader — Design Spec

**Status:** Draft · **Date:** 2026-06-06 · **Working title:** Komga E-Ink Reader

---

## 1. Problem & Vision

E-Ink devices (specifically: Onyx Boox Go Color 7 Gen 2) have no reader that simultaneously:

- talks to a **Komga server** (browse, stream, download, progress sync),
- masters **three reading modes** — paged comic/manga, vertical webtoon endless scroll, EPUB reflow for novels,
- is **E-Ink optimized** (refresh control against ghosting, strong monochrome rendering, cover color correction),
- maps the **physical Boox buttons** cleanly to page turning.

Existing apps force a compromise: Mihon (top comic/webtoon, native Komga, but **zero EPUB text** — architecture is image parser), KOReader/Moon+ (top EPUB + E-Ink, but OPDS only, weak webtoon scroll), Komelia (native Komga + comic+EPUB, but **no demonstrable E-Ink/button optimization**). No single-app product closes the gap.

**Vision:** A native Android app (Kotlin) that closes this gap — and, through a **source-agnostic architecture**, is open to more than just Komga from day 1: other servers (Kavita, OPDS), multiple sources at once, local folders, and later user-installable online source plugins (Mihon model).

## 2. Goals & Non-Goals

### Goals
- Native Android app in **Kotlin + Jetpack Compose**.
- **One** render engine (MuPDF via JNI) for cbz/cbr/pdf **and** EPUB reflow, rendered to **bitmap** for full pixel/refresh control.
- Source seam (`MediaSource`) as a **stable API from day 1** — runtime plugin loader only later, but not blocked.
- User-defined **shelves**, bundling multiple sources and fixing the viewer per type tag.
- **Offline-first** progress sync with Komga; streaming AND download.
- **E-Ink adaptation:** own refresh scheduler, Boox SDK encapsulation with no-op fallback, hardware button mapping, cover color filter.
- **i18n** (at least DE + EN) and **theme** (light / dark / system) from the start.

### Non-goals (for now)
- iOS / desktop.
- Own EPUB reflow engine **from scratch** (we wrap MuPDF; crengine only as optional phase-4 fallback).
- Runtime APK plugin loader in the MVP (only stable interface preparation).
- Komga admin features (manage server, trigger scans) — reading client, not an admin client.
- OPDS in the MVP (native Komga REST first; OPDS phase 2).

## 3. Architecture Overview

Clean Architecture (Mihon model) with its own engine layer (KOReader model). **Two load-bearing seams** encapsulate all variability:

```
┌─ UI (Compose) ─────────────────────────────────────────────┐
│  Library (shelf tabs, grid, badges) · Reader host ·        │
│  Settings · BaseDialog · Theme (light/dark/system) · i18n  │
└──────────────────────────── ↓ ─────────────────────────────┘
┌─ Domain (knows neither UI nor data) ───────────────────────┐
│  Models: Source · Shelf · Series · Book · Page · Progress  │
│  UseCases · Repository interfaces · ViewerType resolution  │
└────────── ↓ SEAM A: sources ──────── ↓ SEAM B: engine ─────┘
┌─ MediaSource ───────────┐   ┌─ PageRenderer / Viewer ───────┐
│ KomgaSource (REST)      │   │ MuPDF (C++/JNI) → Bitmap      │
│ LocalSource (id=0)      │   │ RefreshScheduler (E-Ink)      │
│ [OpdsSource, plugins…]  │   │ EinkController (Onyx ⟂ No-Op) │
│ SourceManager + Stub    │   │ Paged/Webtoon/Epub viewer     │
└─────────────────────────┘   └───────────────────────────────┘
┌─ Data (imperative shell) ──────────────────────────────────┐
│  Room DB (cross-source) · Offline sync queue ·             │
│  Download manager · PageCache (hash+mtime, prefetch)       │
└─────────────────────────────────────────────────────────────┘
```

**Guiding principle:** Everything above the seams is source- and device-agnostic. A new source or a new E-Ink device = new implementation behind the interface, **no core rework**.

### Gradle modules
| Module | Content |
|---|---|
| `app` | Compose UI, ViewModels, reader host, DI setup (imperative shell) |
| `domain` | Models, use cases, repository **interfaces** — no Android/network dependency |
| `data` | Room repo impls, sync queue, download manager |
| `source-api` | Stable `MediaSource` API (seam A) — candidate for later `compileOnly` of plugins |
| `source-komga` | Komga REST implementation |
| `source-local` | `LocalSource` (file system, id=0) |
| `render-core` | `PageRenderer`/`Document` interface + MuPDF JNI wrapper (seam B) |
| `eink` | `EinkController`, `RefreshScheduler`, Boox SDK adapter + no-op |
| `i18n` | Type-safe string keys, DE + EN |
| `ui-core` | Theme tokens, BaseDialog, shared composables, icon registry |

## 4. Domain Model

```kotlin
// A backend connection. Stable, deterministic ID (hash of name/type/config).
interface MediaSource { val id: Long; val name: String; val kind: SourceKind /* KOMGA, LOCAL, OPDS, PLUGIN */ }

// User-defined shelf: bundles sources, declares the reading mode.
data class Shelf(
    val id: Long,
    val name: String,
    val contentType: ContentType,      // COMIC | NOVEL | WEBTOON  → default viewer
    val sourceIds: List<Long>,         // n:m to MediaSource
)

enum class ContentType { COMIC, NOVEL, WEBTOON }

data class Series(
    val id: Long, val sourceId: Long, val remoteId: String,
    val title: String, val coverUrl: String?,
    val contentTypeOverride: ContentType? = null,   // overridable per series (Mihon viewerFlags pattern)
)

data class Book(
    val id: Long, val sourceId: Long, val seriesId: Long, val remoteId: String,
    val title: String, val format: BookFormat,      // CBZ | CBR | PDF | EPUB
    val pageCount: Int, val downloadState: DownloadState,  // REMOTE | DOWNLOADING | LOCAL
)

data class ReadProgress(
    val bookId: Long, val page: Int, val totalPages: Int,
    val completed: Boolean, val locator: String?,   // EPUB: CFI/position; comic: page index
    val dirty: Boolean,                              // not yet pushed to Komga
    val updatedAt: Long,
)
```

**Viewer resolution (deterministic):** `Series.contentTypeOverride ?: Shelf.contentType → ViewerType`. No fragile auto-detection.

## 5. Seam A — Sources (`source-api`)

Layered after the Mihon model, JSON instead of HTML scraping:

```kotlin
interface MediaSource {
    val id: Long; val name: String; val kind: SourceKind
}
interface BrowsableSource : MediaSource {
    suspend fun browse(page: Int, filter: SourceFilter): PagedResult<Series>
    suspend fun search(query: String, page: Int): PagedResult<Series>
    suspend fun books(seriesId: String): List<Book>
    suspend fun pages(bookId: String): List<PageRef>           // URL/path per page
    suspend fun openBook(bookId: String): ByteSource           // stream or local file
}
interface SyncingSource : MediaSource {                        // Komga can, LocalSource cannot
    suspend fun pushProgress(bookId: String, progress: ReadProgress)
    suspend fun pullProgress(bookId: String): ReadProgress?
}
```

- **Deterministic ID:** `id = hash64(name + kind + serverUrl)` — globally unique without a central registry, multiple Komga servers possible.
- **`SourceManager`:** reactive `Map<Long, MediaSource>` (Flow), always injects `LocalSource` as id=0; `StubSource` fallback when a library entry points to a removed/uninstalled source → library never breaks.
- **Stability for later plugins:** `source-api` has **no** app/Android-internal dependencies, is versioned. A phase-4 runtime loader (ChildFirstClassLoader, `compileOnly` lib, signature trust) can dock on without breaking the interface.

### KomgaSource (MVP)
Native Komga REST API (`/api/v1/...`): auth (API key or basic), `series`, `books`, `pages`, `progress` (write-back). Streams pages over HTTP; downloads whole books for offline.

## 6. Seam B — Render & E-Ink

### Render engine (`render-core`)
```kotlin
interface Document { fun pageCount(): Int; fun pageSize(i: Int): Size
                     fun renderPage(i: Int, target: Bitmap, zoom: Float, rot: Int) }
```
- **MuPDF** (C++/NDK) renders cbz/cbr/pdf **and** EPUB reflow into an `android.graphics.Bitmap` (`fz_pixmap` → Bitmap). Render target strictly separated from the view (KOReader blitbuffer pattern).
- **Interface encapsulation:** `Document`/`PageRenderer` is the seam. If MuPDF's EPUB reflow is not good enough qualitatively, **crengine slots in only for EPUB** without touching the rest (phase 4, optional).
- **PageCache:** LRU, key = hash(source, bookId, mtime, render params); prefetch of neighboring pages in a worker.

### RefreshScheduler (`eink`) — the most valuable KOReader takeaway
Own layer with **mode precedence + region merge + partial→full promotion** against ghosting:
- `FAST/A2` during scroll, `PARTIAL` on page turn, `FULL` (flash) on image change/rotation/after N partials.
- Each refresh carries its `(x,y,w,h)` region.

### EinkController (`eink`)
```kotlin
interface EinkController {
    fun refresh(region: Rect, mode: RefreshMode)
    fun setContrast(level: Int); fun invert(enabled: Boolean)   // dark mode
    val hardwareButtons: Flow<ButtonEvent>
    val capabilities: EinkCapabilities                          // hasEink, canColor, …
}
```
- **OnyxEinkController:** Boox SDK (`EpdController`/Onyx SDK, repo `onyx-intl/OnyxAndroidDemo`) — refresh modes per region, intercept volume/page buttons.
- **NoOpEinkController:** on emulator/non-Boox — standard view invalidate, buttons = normal key events. Development never crashes on non-Boox hardware.
- **Cover color filter:** Boox Kaleido display mutes colors — optional saturation/contrast boost on cover bitmaps before display (phase 3).

### Viewer (`app`/`ui-core`)
```kotlin
interface Viewer { fun bind(book: Book, progress: ReadProgress); fun onButton(e: ButtonEvent); fun teardown() }
```
- **PagedViewer** (pager: L→R / R→L / vertical), **WebtoonViewer** (RecyclerView, continuous vertical), **EpubViewer** (reflow + Aa settings).
- Shared **chrome logic:** tap center = toggle bars; otherwise immersive. Hardware buttons + tap zones page.
- **Guided View** (tap panel → fullscreen → next): phase 2, own module with OpenCV gutter detection, behind interface — independent of the engine.

## 7. Sync, Streaming & Download

- **Offline-first:** reading writes `ReadProgress(dirty=true)` locally to Room → `SyncQueue` pushes to Komga as soon as online (`SyncingSource.pushProgress`). Pull on open for cross-device state. Conflict rule: newest `updatedAt` wins.
- **Streaming:** pages over HTTP from Komga, into PageCache. No download needed.
- **Download:** whole book → local file, `downloadState = LOCAL`, then read by `LocalSource` logic. Badge in the library (☁ remote · ⤓ downloading · ✓ local).

## 8. UI

- **One home screen — library:** shelf tabs on top (`All · <shelves> · +`), grid with covers, source/offline badge, reading-progress bar, type ribbon. Source/shelf filters.
- **Shelf editor:** name, type→viewer switch (Comic/Novel/Webtoon), source selection (1+ sources, mixed). "Own folder" = `LocalSource` on a user-chosen path.
- **Reader:** 3 modes (§6), tap-toggle chrome, Material Symbols icons.
- **Settings:** side tab bar — server (connect Komga), sources/shelves, E-Ink (refresh behavior, contrast, button mapping), display (theme light/dark/system, language), about.
- **E-Ink design language:** white background (dark mode inverts), depth via **1.5px borders instead of shadows/gradients**, rounded corners (8px), **no animations** (instant state changes + targeted refresh), flat Material3 (ripple/elevation off).
- **Icons:** **Material Symbols Outlined, weight ~500** (`material-icons-extended`) — native, monochrome, E-Ink strong. Central icon registry in `ui-core`.
- **BaseDialog:** one composable as the basis of all dialogs (sticky header/footer, scrolling body, hardware back = cancel), max. one dialog at a time.

## 9. i18n
- `i18n` module: type-safe string keys, one map per language (`de`, `en`), compile-time parity (key missing in one language = build error/lint).
- Namespacing by area (`common.*`, `library.*`, `reader.*`, `settings.*`).
- Real umlaut characters in the German strings. Placeholder interpolation for counters/names. Language as a persisted setting (default `system`).

## 10. Tech Stack
Kotlin · Jetpack Compose (Material3, flat) · Room · Coroutines/Flow · MuPDF (NDK/JNI, C++) · OpenCV (phase 2, Guided View) · Onyx Boox SDK (encapsulated) · DI (Hilt or Koin — decision in the plan phase) · OkHttp/Ktor + kotlinx.serialization for Komga REST · Material Symbols (`material-icons-extended`).

## 10a. License (design decision 2026-06-06)
The app uses **MuPDF** as the only render engine (cbz/cbr/pdf/epub from one hand). MuPDF is **AGPL-3.0**. Decision: **AGPL accepted — the app is open-sourced under AGPL-3.0-or-later** (fits the open plugin ecosystem). Consequence: every distribution must disclose the app source code under AGPL. `LICENSE` (AGPL-3.0 full text) and `NOTICE` (third-party software) live in the repo root. Alternatives (Pdfium split, commercial Artifex license) were rejected.

## 11. Phase Roadmap
Each phase = its own spec→plan→build round, each runnable on its own.

- **Phase 1 / MVP** (detail §12): connect Komga → library (one default shelf) → **only PagedViewer** streaming → Boox buttons + basic refresh → progress sync. Proves the whole pipeline.
- **Phase 2:** WebtoonViewer + EpubViewer · download/offline · bookmark sync · shelf management (multiple sources, type tag) · OPDS source · Guided View (OpenCV).
- **Phase 3:** cover color filter · per-region refresh fine-tuning · extended E-Ink settings · more servers (Kavita).
- **Phase 4:** runtime plugin loader (user-installable online sources, Mihon model) · optional crengine as EPUB engine.

## 12. Phase-1 MVP — Detail scope
**In:**
1. **Settings → Server:** one Komga connection (URL + auth), connection test, persisted.
2. **KomgaSource** (`BrowsableSource` + `SyncingSource`): browse, search, books, pages, openBook (stream), push/pullProgress.
3. **Library:** one automatic shelf "All" over the Komga source; grid with cover + cloud badge + progress bar. Tap → series → book → reader.
4. **render-core + MuPDF JNI:** comic pages (cbz/pdf) to bitmap. PageCache + prefetch.
5. **PagedViewer:** L→R, tap zones + hardware buttons, tap-toggle chrome, page slider.
6. **eink:** `EinkController` with Onyx + NoOp impl; basic RefreshScheduler (partial/full + promotion); button mapping.
7. **Sync:** offline-first ReadProgress in Room + SyncQueue → Komga.
8. **Cross-cutting:** i18n (DE+EN) scaffold, theme (light/dark/system), BaseDialog, icon registry, module split + DI.

**Deliberately out:** webtoon/EPUB viewer, download, shelf editor/multi-source, OPDS, Guided View, cover filter, plugins.

## 13. Risks
- **MuPDF JNI build** (NDK, libc++_shared, Android ABI) — highest technical risk; secure early as a spike.
- **Onyx SDK reach** — refresh/button API is device-specific; no-op fallback keeps development running, real behavior only testable on Boox.
- **MuPDF EPUB reflow quality** — only relevant in phase 2; the `Document` seam allows crengine retrofit.
- **Komga REST progress semantics** (read lists, EPUB reading position) — verify against a real Komga instance.

## 14. Test Strategy
- **Domain/use cases:** pure unit tests (test-driven) — viewer resolution, sync conflict rule, shelf aggregation.
- **source-komga:** contract tests against mocked Komga REST responses; optional integration test against a local Komga instance.
- **render-core:** golden bitmap tests (known page → expected rendering).
- **eink/RefreshScheduler:** unit tests of the mode precedence/region merge logic (device-independent).
- **UI:** Compose UI tests for library/reader chrome.

## 15. Open Points (for the plan phase)
- DI framework: Hilt vs. Koin.
- Komga auth: API key vs. session/basic — what the target Komga version cleanly supports.
- Network lib: OkHttp+Retrofit vs. Ktor client.
- EPUB reading position format (CFI vs. MuPDF-native position) and Komga compatibility.
