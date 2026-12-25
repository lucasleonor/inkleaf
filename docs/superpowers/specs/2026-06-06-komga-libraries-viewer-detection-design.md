# Spec: Komga libraries import + real viewer detection

**Date:** 2026-06-06
**Status:** Approved (brainstorming complete)

## Problem

Viewer-type detection (PAGED / WEBTOON / EPUB) does not work with
mixed content. Currently `ResolveViewerType` decides purely via
`series.contentTypeOverride ?: shelf.contentType` — i.e. a whole group is
forced to **one** content type. A Komga server with webtoons, manga and
novels in the same group shows the wrong reader for everything.

Komga already delivers the needed classification via the API
(`series.metadata.readingDirection`, `book.media.mediaProfile`), but these
fields are mapped in neither the DTOs nor the domain model.

Additionally, there is no reference at all to Komga's **libraries** (top-level containers that
contain series). `browse()` blindly pulls all series without a library filter.

## Goals

1. **Real viewer detection** from Komga metadata instead of a forced group type.
2. **Komga libraries importable** and freely assignable to an app library
   (multi-select, prospectively across several server sources).
3. **Clean, server-agnostic seam** — other sources (OPDS, future
   webtoon sites) can optionally implement the same capabilities.
4. **UI rename:** "Groups" → "Libraries", current browse tab →
   "Browse/Discover" (DE + EN).
5. **Libraries editable** after creation (settings icon → edit modal).
6. Viewer-resolution rule **documented** (docs + project skill).

## Non-goals (YAGNI)

- No server-side library management (creating/deleting Komga libraries).
- No Komga collections/read lists in this step (libraries only).
- No automatic re-tagging of poorly maintained Komga metadata.

---

## Architecture

### Seam A — Domain: `ReadingDirection`

New domain enum, source-neutral:

```kotlin
enum class ReadingDirection { LTR, RTL, VERTICAL, WEBTOON }
```

`Series` gets a nullable field:

```kotlin
data class Series(
    // ...existing...
    val contentTypeOverride: ContentType? = null,
    val readingDirection: ReadingDirection? = null,   // NEW; null = unknown
)
```

Komga fills the field. OPDS and other sources that don't know it leave it
`null` — then the fallback applies.

### Seam B — Viewer resolution (the domain rule)

`ResolveViewerType` is resolved at book level (EPUB is per book, webtoon
per series). New signature:

```kotlin
class ResolveViewerType {
    operator fun invoke(
        series: Series,
        book: Book,
        fallback: ContentType?,   // shelf.defaultContentType
    ): ViewerType
}
```

**Priority rule (binding, documented in skill + docs):**

| Stage | Condition | Result |
|-------|-----------|----------|
| 1 | `series.contentTypeOverride != null` | map(override) |
| 2 | `book.format == EPUB` | `EPUB` |
| 3 | `series.readingDirection ∈ {VERTICAL, WEBTOON}` | `WEBTOON` |
| 4 | `book.format ∈ {CBZ, CBR, PDF}` | `PAGED` |
| 5 | `fallback != null` | map(fallback) |
| 6 | otherwise | `PAGED` |

`map(ContentType)`: MANGA/COMIC → PAGED, WEBTOON → WEBTOON, NOVEL → EPUB
(existing logic).

Rationale for the order: manual override beats everything. EPUB is hard-recognizable from the
format and unambiguous. Webtoon direction beats the default paged of
archive formats. Fallback only when metadata yield nothing (e.g. webtoon
without a set `readingDirection`; Komga default is `LEFT_TO_RIGHT`).

### Seam C — Source container capability

New **optional** capability in the `domain/source` package:

```kotlin
data class SourceContainer(val id: String, val name: String)

interface ContainerSource : MediaSource {
    suspend fun listContainers(): List<SourceContainer>
}
```

`SourceFilter` is extended:

```kotlin
data class SourceFilter(
    val seriesId: String? = null,
    val containerIds: List<String> = emptyList(),  // NEW; empty = no filter
)
```

- `KomgaSource` implements `ContainerSource`: `listContainers()` →
  `GET /api/v1/libraries` → `[{id, name}]`. `browse()` with non-empty
  `containerIds` appends the query param `library_id` (multiple) to `GET /series`.
- OPDS/Stub do **not** implement `ContainerSource` → the UI treats such
  sources as "whole source, no containers".

### Seam D — Library (formerly shelf), multi-source/multi-lib

```kotlin
data class Shelf(
    val id: Long,
    val name: String,
    val sources: List<ShelfSource>,
    val defaultContentType: ContentType?,   // optional viewer emergency fallback
)

data class ShelfSource(
    val sourceId: Long,
    val containerIds: List<String>,   // empty = whole source
)
```

`ShelfRepository`:

```kotlin
interface ShelfRepository {
    val shelves: Flow<List<Shelf>>
    suspend fun add(shelf: Shelf): Long
    suspend fun update(shelf: Shelf)   // NEW
    suspend fun delete(id: Long)
}
```

**Room migration v5 → v6** (`AppDatabase` version 6):
- `ShelfEntity`: column `sourceIds: String` (CSV) **and** `contentType: String`
  replaced by `sources: String` (JSON of `List<ShelfSource>`) and
  `defaultContentType: String?` (nullable).
- Real migration: old CSV `sourceIds` → JSON `[{sourceId, containerIds:[]}]`,
  old `contentType` → `defaultContentType`. No data loss.

### Seam E — Browse flow

`GroupBrowseViewModel` (rename to match the "library" terminology,
but file rename optional): browse per `ShelfSource` with its `containerIds`,
merge results. When opening a book, viewer via
`ResolveViewerType(series, book, shelf.defaultContentType)`.

### Seam F — Modal (create + edit)

One shared `LibraryEditDialog` (replaces `CreateGroupDialog`):
- Name field (pre-filled in edit).
- Per connected `ContainerSource`: expandable section with a
  checkbox list of the `listContainers()` results; preselected in edit.
- Optional default-type chips (`defaultContentType`, also "none").
- Save → `add()` (new) resp. `update()` (edit).

The library card in `GroupsScreen` gets a settings icon → opens the
modal in edit mode.

### Seam G — i18n rename (DE + EN)

| Key (meaning) | DE old | DE new | EN new |
|-----------------|--------|--------|--------|
| Groups tab | Groups | Libraries | Libraries |
| Browse tab | Browse | Browse | Browse |
| (if any "library" label of the browse tab) | Library | Discover | Discover |

Verify the exact keys during implementation from `de.kt`/`en.kt`; keep both
languages parity-conformant.

### Seam H — Docs + project skill

- `docs/` (e.g. `docs/domain/viewer-type-resolution.md`): priority table +
  rationale + Komga field mapping.
- Project skill `.claude/skills/komga-viewer-type-resolution/SKILL.md`: compact
  domain rule, so future work does not break the order.

---

## Data flow (new)

```
Komga API
  GET /libraries           → SourceContainer[]        (modal: lib selection)
  GET /series?library_id=  → SeriesDto(+readingDirection)
  GET /books               → BookDto(+mediaProfile)
        ↓ KomgaMapper
  Series(readingDirection), Book(format)
        ↓ ResolveViewerType(series, book, shelf.defaultContentType)
  ViewerType → Reader
```

## Tests (test-driven)

- `ResolveViewerTypeTest`: one test per stage of the priority rule (override,
  EPUB format, WEBTOON direction, paged format, fallback, default-paged).
- `KomgaMapperTest`: `readingDirection` mapping incl. unknown/empty value →
  null; `mediaProfile`/format mapping.
- `KomgaSource` (MockWebServer): `listContainers()` parses `/libraries`;
  `browse()` with `containerIds` sets the `library_id` param.
- Migration v5→v6 (Room migration test): CSV+contentType → JSON+nullable.
- ShelfRepository: `update()` persists and emits.

## Risks

- **Komga default `LEFT_TO_RIGHT`**: poorly tagged webtoons show paged until
  the default fallback or a manual override applies — deliberately accepted,
  documented.
- **Migration**: existing groups must be migrated losslessly; secure a real
  Room migration with a test (no destructive fallback).

## Open points

None — design approved.
