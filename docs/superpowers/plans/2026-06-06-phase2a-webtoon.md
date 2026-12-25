# Phase 2a — Webtoon mode + viewer switch

> REQUIRED SUB-SKILL: subagent-driven-development.

**Goal:** Switch in the reader between **Paged** (horizontal) and **Webtoon** (vertical endless scroll). Webtoon = `LazyColumn` of the page images at full width, seamless. Switch as an icon in the reader chrome; selection per book remembered in the DB.

**Architecture:** Reuses `ReaderViewModel` (already loads `pages` + `apiKey`). New `WebtoonReaderScreen` (LazyColumn instead of HorizontalPager). A `ViewerMode` selection (PAGED/WEBTOON) in the VM; the reader host picks the composable. Progress in webtoon = first visible index.

**Tech:** Compose `LazyColumn` + Coil. No new network code.

## Test Komga is running (emulator `http://10.0.2.2:25600/api/v1/`, key `<KOMGA_API_KEY>`, Berserk vol01 = 4 pages).

---

### Task 0: ViewerMode in ReaderViewModel

**Files:** modify `app/.../ui/reader/ReaderViewModel.kt`.

- [ ] Add `enum class ViewerMode { PAGED, WEBTOON }` (own file `app/.../ui/reader/ViewerMode.kt`).
- [ ] In `ReaderViewModel`: `val viewerMode = MutableStateFlow(ViewerMode.PAGED)`; `fun toggleViewerMode() { viewerMode.value = if (viewerMode.value == ViewerMode.PAGED) ViewerMode.WEBTOON else ViewerMode.PAGED }`. (Persistence per book optional — for now in-memory per reader session is enough; NO new DB table.)
- [ ] `./gradlew :app:assembleDebug` → SUCCESSFUL. Commit: `feat(reader): ViewerMode-State (Paged/Webtoon)`.

---

### Task 1: WebtoonReaderScreen (vertical endless scroll)

**Files:** Create `app/.../ui/reader/WebtoonReaderScreen.kt`.

- [ ] Composable gets `pages: List<PageRef>`, `apiKey: String`, `initialPage: Int`, `chromeVisible`, `onToggleChrome`, `onBack`, `onPageVisible: (Int) -> Unit`, `onToggleMode: () -> Unit`.
  - `LazyColumn(state = rememberLazyListState(initialPage))` over `pages`; each page: `AsyncImage(ImageRequest.data(page.url).addHeader("X-API-Key", apiKey), contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())` on a black background, no spacing between pages (seamless).
  - `LaunchedEffect(listState.firstVisibleItemIndex) { onPageVisible(listState.firstVisibleItemIndex) }` for progress.
  - Tap (via `pointerInput`/`detectTapGestures` on an overlay, NOT blocking the scroll gesture — only single-tap in the middle toggles chrome): middle tap → `onToggleChrome`. (No tap-to-page in webtoon.)
  - Chrome (when visible): TopBar (back + "i / n" progress + mode-switch icon `Icons.Filled.ViewDay`/`ViewColumn`).
- [ ] `./gradlew :app:assembleDebug` → SUCCESSFUL. Commit: `feat(reader): WebtoonReaderScreen (vertical scroll)`.

---

### Task 2: Reader host picks viewer + switch icon in paged chrome

**Files:** modify `app/.../ui/reader/PagedReaderScreen.kt` (add mode icon to chrome) and the reader route in `MainActivity.kt` resp. a new `ReaderRoute` composable that shows `PagedReaderScreen` or `WebtoonReaderScreen` depending on `viewerMode`.

- [ ] Create `app/.../ui/reader/ReaderRoute.kt`: get `ReaderViewModel = hiltViewModel()`, `val mode by viewModel.viewerMode.collectAsState()`, `when(mode) { PAGED -> PagedReaderScreen(...); WEBTOON -> WebtoonReaderScreen(...) }`, pass `onToggleMode = viewModel::toggleViewerMode` to both. In `MainActivity` switch the reader `composable` to `ReaderRoute()`.
- [ ] `PagedReaderScreen` chrome: add one mode-switch icon (`Icons.Filled.ViewDay`), `onClick = onToggleMode`. Extend the parameter list with `onToggleMode: () -> Unit`.
- [ ] `./gradlew :app:assembleDebug` → SUCCESSFUL + `bash tools/e2e/app_smoke.sh` PASS. Commit: `feat(reader): Viewer switch Paged/Webtoon`.

---

### Task 3: E2E screenshot (webtoon scroll)

- [ ] Build/install the app, navigate to the reader view (server may already be connected; otherwise connect), switch mode to webtoon, scroll a bit, `adb exec-out screencap -p > /tmp/webtoon.png`. If UI navigation is fragile: at minimum build+smoke as acceptance, screenshot best-effort. Note the report.
- [ ] No new instrumented tests needed (data path identical to Paged, already tested) — but the existing `:app:connectedDebugAndroidTest` must stay green: run it. Commit (if changes): `test(reader): webtoon smoke`.

---

## Self-Review
- **Spec §6:** webtoon continuous-scroll mode + viewer selection → tasks 1,2.
- **Deferred:** persistent viewer choice per series/shelf (shelf UI later), EPUB mode (phase 2b), guided view.
- **Acceptance:** build green, smoke PASS, existing instrumented tests green; webtoon screenshot best-effort.
