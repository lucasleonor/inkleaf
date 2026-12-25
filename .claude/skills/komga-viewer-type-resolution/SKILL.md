---
name: komga-viewer-type-resolution
description: Use when touching Viewer-/Reader-Mode selection in the Komga-Reader (ResolveViewerType, readingDirection mapping, Shelf defaultContentType fallback, auto content-type suggestion, per-book viewer in SeriesDetailViewModel). Keeps the binding 7-level priority rule fixed so it is not accidentally broken.
---

# Viewer type resolution (domain rule)

`ResolveViewerType(series, book, fallback, auto = null)` — do NOT change the order:

1. `series.contentTypeOverride` → map
2. `book.format == EPUB` → NOVEL
3. `readingDirection ∈ {VERTICAL, WEBTOON}` → WEBTOON
4. `fallback (shelf.defaultContentType)` → map
5. `auto (persisted pixel suggestion)` → map
6. `book.format ∈ {CBZ, CBR, PDF}` → PAGED
7. else → PAGED

**Level 4 (library default) comes BEFORE the format default:** webtoons
almost always come as CBZ; an explicit WEBTOON library tag must
beat the format default (PAGED), otherwise the library default would be
effectless for comics (CBZ would otherwise always force PAGED).

**Level 5 (auto suggestion)** is a persisted pixel heuristic (`series_auto_types`,
`SeriesAutoTypeRepository`): inner pages gray → MANGA, colored → COMIC, long strips →
WEBTOON (`SuggestContentType`/`measureGrayFraction`, pure/tested; sampler =
`ContentTypeDetector` in `app`). It **only** fills the gap when neither manual
override (1) nor server reading direction (3) nor library default (4) apply — all
three deliberately beat it. **Gray ⇒ B/W-vs-color, never reading direction** (RTL stays
metadata-driven).

`map`: MANGA/COMIC → PAGED, WEBTOON → WEBTOON, NOVEL → NOVEL.

Komga `readingDirection`: `LEFT_TO_RIGHT → LTR`, `RIGHT_TO_LEFT → RTL`,
`VERTICAL → VERTICAL`, `WEBTOON → WEBTOON`, else `null`. EPUB/novel =
`BookFormat.EPUB` (mediaProfile), **not** reading direction.

App: `ViewerMode` only `PAGED`/`WEBTOON`; `ViewerType.NOVEL`/`EPUB`/`PAGED` → `ViewerMode.PAGED`,
`ViewerType.WEBTOON` → `ViewerMode.WEBTOON`. A reflowable book chooses the reader by format.

`ViewerType.EPUB` is legacy (the old EPUB viewer is being retired) and is
removed in Phase 4 with the NovelReader migration; reflowable books now
resolve to `ViewerType.NOVEL`. The NovelReader wiring follows in Phase 4 — until
then `NOVEL` falls back to `ViewerMode.PAGED` via the `else` branch.

Resolution happens per book in `SeriesDetailViewModel` (fallback from
`Shelf.defaultContentType`, looked up by `shelfId`).

Full text + rationale: `docs/domain/viewer-type-resolution.md`.
Tests: `domain/.../usecase/ResolveViewerTypeTest.kt` (one test per level),
`SuggestContentTypeTest`, `MeasureGrayFractionTest`.
