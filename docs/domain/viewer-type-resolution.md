# Domain rule: viewer-type resolution

`ResolveViewerType(series, book, fallback, auto = null)` deterministically determines the
reading mode. The order is binding — do not reorder.

| Level | Condition | Result |
|-------|-----------|--------|
| 1 | `series.contentTypeOverride != null` | map(override) |
| 2 | `book.format == EPUB` | NOVEL |
| 3 | `series.readingDirection ∈ {VERTICAL, WEBTOON}` | WEBTOON |
| 4 | `fallback != null` | map(fallback) |
| 5 | `auto != null` (pixel suggestion) | map(auto) |
| 6 | `book.format ∈ {CBZ, CBR, PDF}` | PAGED |
| 7 | otherwise | PAGED |

`map`: MANGA/COMIC → PAGED, WEBTOON → WEBTOON, NOVEL → NOVEL.

> The old EPUB viewer is being retired: reflowable books have resolved to
> `ViewerType.NOVEL` (NovelReader) since phase 3. `ViewerType.EPUB` remains as a legacy enum
> value for now and is removed in phase 4 with the app migration.

**Why level 4 (library default) precedes the format default:** webtoons are almost always
CBZ. If the format default (CBZ → PAGED) came first, it would short-circuit the library
default for every CBZ — the WEBTOON tag of a library would be ineffective for comics. Hence
the explicit library tag beats the format default. Series override (1) and Komga reading
direction (3) remain higher prioritized.

## Level 5 — auto suggestion (pixel heuristic)

When neither a manual override (1), nor a server reading direction (3), nor a library default
(4) applies, a **persisted auto suggestion** fills the manga-vs-comic gap (CBZ does not carry
the type in the format). It is deterministic via a **pre-persisted** heuristic, not guessing
in the read path — invariant 4 remains intact.

- **Signals (pure, unit-tested):** several inner pages are sampled; median of the page aspect
  `h/w ≥ 2.0` → WEBTOON (strips); otherwise median of the gray fraction `≥ 0.96` → MANGA
  (B/W interior), `≤ 0.60` → COMIC (color); middle band → no suggestion (`null`, never guess).
  `SuggestContentType` + `measureGrayFraction`.
- **Thresholds calibrated** on the labeled NAS corpus (per-file median over 3 inner pages,
  box-downsampled to 200px). **Aspect:** normal pages cap low — manga ≤ 1.50,
  comic ≤ 1.54, even a **paginated** webtoon (Tower of God) ≤ 1.83; **real
  strips** (Solo Levelling) are at **3.15–5.56** (100% ≥ 3.0). Between 1.83 and 3.15 there is
  an **empty gap**, hence `≥ 2.0` — catches strips (even moderately tall ones from other
  sources) with wide margin above any real comic/manga page. **Gray:** manga is **true
  grayscale** (gray fraction = 1.000), comic colored (median 0.44), webtoon colored (median
  0.67); `0.96` cleanly separates manga (even excluding the grayest webtoon at 0.977).
  **Webtoon limit:** a **paginated** webtoon *is* physically just normal pages —
  **no** pixel signal separates it from a comic; it falls to `null` (no wrong guess) and needs
  the library/server tag.
- **Caveat:** gray decides **B/W-vs-color**, **never** reading direction — a B/W Western
  comic does not read backwards; RTL stays purely metadata-driven.
- **Sampler (shell):** `ContentTypeDetector` (`app/data`) loads pages through the seam
  (`BrowsableSource.openPage`), decodes downsampled, measures, calls `SuggestContentType`
  and persists. Runs **off the read path** (background, lazy when the suggestion is missing),
  idempotent via `detectorVersion`. The cover (index 0) is skipped (often colored).
- **Persistence:** table `series_auto_types` via `SeriesAutoTypeRepository`
  (parallel to the manual `SeriesOverrideRepository`, AppDatabase v21). Even a
  **null verdict** (ambiguous) writes a row (empty type name + `detectorVersion`),
  so an ambiguous series is **sampled once** and not rescanned on every open; `get` maps the
  empty marker back to `null`.
- **Out of scope (v1):** ComicInfo `<Manga>` parsing + language tiebreaker — additive
  follow-up extension; Komga's `readingDirection` already covers the manga-RTL server case.

## Komga field mapping (Seam A)

- `series.metadata.readingDirection`: `LEFT_TO_RIGHT → LTR`, `RIGHT_TO_LEFT → RTL`,
  `VERTICAL → VERTICAL`, `WEBTOON → WEBTOON`, otherwise `null`.
- EPUB/novel is detected via `BookFormat.EPUB` (Komga `mediaProfile`), **not**
  via reading direction.

## Known risk

Komga's default reading direction is `LEFT_TO_RIGHT`. Badly tagged webtoons therefore show
Paged until either (a) the series is tagged correctly in Komga, (b) the library default
(level 4) applies, or (c) a series override (level 1) is set.

## App mapping (ViewerMode)

`ViewerMode` only knows `PAGED` and `WEBTOON`. The domain `ViewerType` maps as follows:

- `ViewerType.WEBTOON` → `ViewerMode.WEBTOON`
- `ViewerType.PAGED` / `ViewerType.NOVEL` / `ViewerType.EPUB` → `ViewerMode.PAGED`

Reflowable books (`BookFormat.EPUB` → `ViewerType.NOVEL`) pick the reader
based on `BookFormat`. The NovelReader wiring follows in phase 4;
until then `NOVEL` falls back to `ViewerMode.PAGED` via the `else` branch.

## References

- Implementation: `domain/src/main/kotlin/com/inkleaf/domain/usecase/ResolveViewerType.kt`
- Tests: `domain/src/test/kotlin/com/inkleaf/domain/usecase/ResolveViewerTypeTest.kt` (one test per level)
- Resolution point: `SeriesDetailViewModel` resolves per book; the library default
  comes from `Shelf.defaultContentType` (looked up per `shelfId`).
