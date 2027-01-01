# Source extensibility: adding features source-agnostically

The app's most important promise: **more than just Komga**. More servers (Kavita, OPDS), multiple
sources at once, local folders, later plugins. For this to hold, **every** new metadata field and
**every** new source feature follows this pattern — never a shortcut via source-specific code in
`domain` or `app`.

## Recipe A — new metadata field (e.g. description, status, genres)

Reference implementation: the series detail rework (summary/status/genres/readingDirection).
Steps, **in this order**:

1. **Extend the domain model** (`domain/model/*.kt`): add the field with a sensible default
   (`val summary: String? = null`). Generic, source-neutral name — no Komga jargon.
2. **Extend the interface if needed** (`source-api/…/source/MediaSource.kt`): is a new fetch needed
   (e.g. `seriesDetail(remoteId): Series?`)? Then add it to the `BrowsableSource` interface, with a
   nullable/empty return contract for sources that can't provide it.
3. **Every** source implements it: Komga (real mapping), OPDS (as much as the feed provides, else
   `null`). `StubSource` stays untouched (knows no content).
4. **Source-specific mapping** lives **only** in the source module (`KomgaMapper`, DTOs). DTO
   fields with defaults (`val summary: String = ""`), mapper does `.ifBlank { null }`.
5. **ViewModel** pulls the field via the interface, falls back cleanly on error/absence
   (`runCatching { source.seriesDetail(id) }.getOrNull()`).
6. **UI** renders conditionally: only show when present. Localized raw values (status etc.) via
   `i18n`, never hardcoded.
7. **Tests:** mapper unit tests for populated **and** empty/null. E2E against the local test
   Komga (set metadata via `PATCH /api/v1/series/{id}/metadata` — see [[local-test-komga]]).

**Anti-pattern (reject immediately):** letting a Komga DTO or Komga-specific field leak into
`app`/`domain`; `if (source is KomgaSource)` in the UI; filling the field in only one source and
forgetting the others (silently breaks on source switch).

## Recipe B — a whole new server (e.g. Kavita, Phase 3)

1. New module `source-kavita`, depends **only** on `domain`.
2. Class implements `BrowsableSource` (+ `SyncingSource` if the server can sync progress). Add a
   `SourceKind` entry. Deterministic `id` via `SourceId.of(...)`.
3. Own mapper + DTOs in the module. HTTP as with Komga (Retrofit/OkHttp + kotlinx.serialization).
4. Register in `SourceManager`/DI. **No** changes to `domain` or `app` except registration.
5. Contract tests against mocked server responses (MockWebServer pattern as in `source-komga`).

Proof that the pattern holds: `source-opds` already exists exactly like this and shares no Komga
knowledge.

Second example (current state, 2026-06-14): **`source-local`** (`LocalSource`,
`SourceKind.LOCAL`, id 0) reads a SAF device folder as a source — exactly per this recipe, plus
two special features that concern every device-local or purely local source: (1) the module is an
**Android library** (not pure-JVM like `source-opds`), because it needs `Context`/SAF
(`DocumentFile`) — pure logic (parser/mapper/sorting) still stays in plain Kotlin classes,
JVM-unit-tested; it still depends only on `domain`/`source-api`, **never** on `render-core`/UI.
(2) remoteIds must be **opaque** (no `/`), because the app threads them as individual nav path
segments — `LocalSource` exposes Base64-URL-encoded remoteIds and decodes internally; always
encode source-specific IDs with special characters (paths, spaces). Reading without page-wise
streaming: return `emptyList()` from `pages()`, then the reader renders whole-file (see
`architecture-seams.md` "Reader reading path").

## Recipe C — external file "open with" (no source module, transient download row)

Sometimes a work does **not** come from a registered source, but as a one-off "open with" VIEW
intent (e.g. a `.epub`/`.cbz`/`.cbr`/`.pdf` from the Boox file manager). For that there is **no**
new `MediaSource` — the reserved transient source ID `SourceId.EXTERNAL = 1L` (`source-api`) and
the **existing offline/download reading path** carry it:

- **External Book File Handler (current state, 2026-06-15):**
  `detectBookFormat(mime, fileName): BookFormat?` (`domain/usecase`) detects the format
  (`enum BookFormat{CBZ,CBR,PDF,EPUB}`). `ExternalBookOpener` (`app/data`) `prepareEphemeral`
  inserts a **transient** `DownloadedBook` row with `sourceId = SourceId.EXTERNAL` and
  `localPath` = the content URI → the existing reader reads it via the offline path (no reader
  rework, no `MediaSource`); `importToFolder` copies the bytes via `DocumentFile` into the
  local(=download) SAF folder; `purgeTransient` (`DownloadRepository.removeBySourceId` → DAO
  `deleteBySourceId`) cleans up the EXTERNAL rows at `SyncCoordinator.onAppStart`.
  **`LocalDownloadSync` reconciles only `sourceId == SourceId.LOCAL`** (id 0) — the EXTERNAL rows
  (id 1) remain untouched; that is the reason for the separate reserved ID. Behavior persists via
  `SettingsRepository.externalOpenBehavior` (`ExternalOpenBehavior{ASK,IMPORT,READ_ONLY}`, Room
  key `external_open_behavior`, no migration), editable in Settings → Downloads. The download
  folder picker there now also sets the local folder (`setBothFolders` as default; the separate
  "shared folder" button is removed). **Device caveat:** EPUB ephemeral open (crengine `.so`
  arm64-only) and the actual "open with" listing in the Boox file manager are **not yet verified
  on a real arm64 Boox** (target); build + unit + DAO androidTest are green.

## References

Assumes `architecture-seams.md` (seam A). Belongs to [[project-komga-eink-reader]].
