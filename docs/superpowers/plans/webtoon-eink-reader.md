# Plan: Webtoon reader — E-Ink frame scroll + seamless multi-chapter chaining

Branch `feat/webtoon-eink-reader` (worktree, branched from master @ dc85daa).
Another agent is working on master in parallel.

## Goal (from user requirements)

1. **Seamless multi-chapter chaining (MOST IMPORTANT)** — webtoons have no
   pages, only endless scrolling. All chapters of a series are hung below each
   other without a seam, so that while scrolling one continuous flow emerges.
   The user does not notice when a chapter ends. Applies to both modes.
2. **Width-zoom fix** — image always fills 100% width (short side), never the
   long height (FillWidth). Like the original phone behavior.
3. **Two modes behind the global app setting `DisplayMode` (default EINK):**
   - **SMARTPHONE:** smooth, freely scrollable, animated chapter transition.
   - **EINK:** no free scroll, no animation. "Paging" = frame jump
     (≈1 screen height, small overlap) via **tap zones left/right**
     and hardware/volume buttons. One GC full refresh per frame.
   - `DisplayMode` is deliberately modeled **app-wide** (later also for
     animations, color filter/correction etc. — functions that make no sense
     on a smartphone).

## Components

### domain (pure, test-driven)
- `model/DisplayMode.kt` — enum EINK | SMARTPHONE.
- `reader/WebtoonStrip.kt` — maps a global (cross-chapter) page index
  to (chapter, page-in-chapter). Pure function → for progress push.
- `repository/SettingsRepository.kt` — `displayMode` Flow + `setDisplayMode`.

### data
- `RoomSettingsRepository` — `display_mode` key, default "EINK".

### source-komga
- `KomgaSource.seriesIdOf(bookRemoteId)` — resolve the series for a book
  (for the chapter list without nav arg).

### eink-onyx
- `OnyxRefresher.fullRefreshNow(view)` — immediate GC refresh per frame.

### app
- `ReaderContent.Webtoon` — flat PageRef list over all chapters + strip.
- `ReaderViewModel` — in WEBTOON mode load all chapters (in parallel),
  build strip, push chapter-accurate progress, `frameStep` flow for buttons,
  expose `displayMode`.
- `ReaderRoute` — pass webtoon content + displayMode through.
- `WebtoonReaderScreen` — two modes (see above), FillWidth fix.
- `SettingsViewModel`/`SettingsScreen`/`Strings` — DisplayMode selection.

## Verification
- domain host tests for `WebtoonStrip` (test-driven) + DisplayMode default.
- `./gradlew :app:compileDebugKotlin` green.
- If emulator/Komga available: manual smoke against a real webtoon series.
