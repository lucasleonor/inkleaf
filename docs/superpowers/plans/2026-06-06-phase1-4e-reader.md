# Phase 1 · Plan 4e/… — Reader (PagedViewer) + E-Ink buttons + sync

> REQUIRED SUB-SKILL: subagent-driven-development / executing-plans.

**Goal:** Tap a series → book list → open a book → **paged comic reader**: stream pages from Komga, page via tap zones AND hardware volume buttons, chrome on/off via middle tap, push/pull reading progress to Komga. Verified against the local Komga on the emulator.

**Architecture decision (important):** For **streamed** Komga comics the server already delivers pages as **ready-made images** (`/books/{id}/pages/{n}` → JPG). The PagedViewer shows these images directly via Coil (with `X-API-Key`) — **no MuPDF** while streaming (images are already rasterized server-side). `:render-core`/MuPDF is only needed for downloads/local raw files and EPUB (phase 2). The `Viewer` is abstracted via a "page provider": streaming provider = Komga image URLs.

**Tech:** Compose `HorizontalPager` · Coil · Hilt VM · KomgaSource (`pages`, `openPage`, `push/pullProgress`) · NoOp EinkController + volume-key routing.

## Test Komga (running): emulator `http://10.0.2.2:25600/api/v1/`, key `<KOMGA_API_KEY>`. Series `Berserk` (id `0QKVPRDV0293Z`) → book `vol01` (id `0QKVPRDV42BFA`, 4 pages).

---

### Task 0: LibraryViewModel — auto-reload on connection change (bugfix)

**Files:** modify `app/.../ui/library/LibraryViewModel.kt`.

- [ ] **Step 1** Instead of a one-shot `init { refresh() }`: derive `state` reactively from `servers.config`, plus a manual refresh trigger. Replace the state construction:
```kotlin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel @Inject constructor(
    private val servers: ServerRepository,
    private val sourceProvider: KomgaSourceProvider,
) : ViewModel() {

    private val refreshTrigger = MutableStateFlow(0)

    val state: StateFlow<LibraryUiState> =
        combine(servers.config, refreshTrigger) { config, _ -> config }
            .flatMapLatest { config ->
                flow {
                    emit(LibraryUiState.Loading)
                    val source = sourceProvider.from(config)
                    if (config == null || source == null) { emit(LibraryUiState.NoServer); return@flow }
                    emit(runCatching { source.browse(0, SourceFilter()) }
                        .fold(
                            { LibraryUiState.Content(it.items, config.apiKey) },
                            { LibraryUiState.Error(it.message ?: "Connection failed") },
                        ))
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState.Loading)

    fun refresh() { refreshTrigger.value++ }
}
```
(Import `kotlinx.coroutines.flow.combine`. Remove the old `_state`/`init` code.)
- [ ] **Step 2** `./gradlew :app:assembleDebug` → SUCCESSFUL. Commit: `fix(app): library reloads reactively on server connection`.

---

### Task 1: NoOp EinkController + hardware button routing

**Files:** Create `app/.../eink/NoOpEinkController.kt`, `app/.../eink/HardwareButtons.kt`; modify `MainActivity.kt`.

- [ ] **Step 1** `HardwareButtons.kt` — an app-wide bus for button events:
```kotlin
package com.komgareader.app.eink

import com.komgareader.domain.eink.ButtonEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Distributes physical button events (volume = paging) to the active reader. */
@Singleton
class HardwareButtonBus @Inject constructor() {
    private val _events = MutableSharedFlow<ButtonEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ButtonEvent> = _events
    fun emit(event: ButtonEvent) { _events.tryEmit(event) }
}
```
`NoOpEinkController.kt`:
```kotlin
package com.komgareader.app.eink

import com.komgareader.domain.eink.ButtonEvent
import com.komgareader.domain.eink.EinkCapabilities
import com.komgareader.domain.eink.EinkController
import com.komgareader.domain.eink.RefreshMode
import com.komgareader.domain.eink.Region
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Fallback for non-Boox devices/emulator: no E-Ink control, buttons from the bus. */
class NoOpEinkController @Inject constructor(bus: HardwareButtonBus) : EinkController {
    override val capabilities = EinkCapabilities(hasEink = false, canColor = true, canInvert = true)
    override val buttonEvents: Flow<ButtonEvent> = bus.events
    override fun refresh(region: Region, mode: RefreshMode) { /* No-Op */ }
    override fun setContrast(level: Int) { /* No-Op */ }
    override fun setInverted(inverted: Boolean) { /* No-Op */ }
}
```
Hilt binding: in a `@Module @InstallIn(SingletonComponent::class)` (new `app/.../di/AppModule.kt`) `@Provides @Singleton fun einkController(bus: HardwareButtonBus): EinkController = NoOpEinkController(bus)`.
- [ ] **Step 2** `MainActivity.kt`: inject `HardwareButtonBus` (`@Inject lateinit var buttonBus`), override `onKeyDown` — `KEYCODE_VOLUME_UP` → `ButtonEvent(HardwareButton.PAGE_PREV)`, `KEYCODE_VOLUME_DOWN` → `ButtonEvent(HardwareButton.PAGE_NEXT)`, `buttonBus.emit(...)`, `return true` to suppress system volume **while a reader is active** (for MVP always swallowing is ok). Otherwise `super`.
- [ ] **Step 3** `./gradlew :app:assembleDebug` → SUCCESSFUL. Commit: `feat(app): NoOp EinkController + volume button bus`.

---

### Task 2: Navigation + series detail (book list)

**Files:** Create `app/.../ui/series/SeriesDetailViewModel.kt`, `SeriesDetailScreen.kt`; modify `MainActivity.kt` (routes), `LibraryScreen.kt` (tap → detail).

- [ ] **Step 1** Extend routes: `library` → `series/{seriesId}` → `reader/{bookId}/{pageCount}`. `LibraryScreen`: `SeriesCover` clickable → `onOpenSeries(series.remoteId)`.
- [ ] **Step 2** `SeriesDetailViewModel(@HiltViewModel)` with `SavedStateHandle` (seriesId) + ServerRepository + KomgaSourceProvider: loads `source.books(seriesId)` → `StateFlow<List<Book>>` (+ apiKey). `SeriesDetailScreen`: TopBar (back + series title), list of books (title + page count), tap → `onOpenBook(book.remoteId, book.pageCount)`.
- [ ] **Step 3** `./gradlew :app:assembleDebug` → SUCCESSFUL. Commit: `feat(app): series detail with book list + navigation`.

---

### Task 3: ReaderViewModel + PagedReaderScreen

**Files:** Create `app/.../ui/reader/ReaderViewModel.kt`, `PagedReaderScreen.kt`; modify `MainActivity.kt` (reader route).

- [ ] **Step 1** `ReaderViewModel(@HiltViewModel, SavedStateHandle bookId)` + ServerRepository + KomgaSourceProvider + HardwareButtonBus:
  - loads `source.pages(bookId)` → `List<PageRef>` + apiKey; `pullProgress(bookId)` → start page.
  - State: `pages`, `apiKey`, `currentPage` (MutableStateFlow), `chromeVisible`.
  - `onPageSettled(index)`: `currentPage=index`; `viewModelScope.launch { source.pushProgress(bookId, ReadProgress(bookId=0, page=index+1, totalPages=pages.size, updatedAt=now)) }`. (now: `System.currentTimeMillis()`.)
  - collects `bus.events` → on PAGE_NEXT/PAGE_PREV `currentPage` ±1 (clamped) and exposes it as event/state that the pager observes (e.g. a `requestedPage: StateFlow<Int>`).
- [ ] **Step 2** `PagedReaderScreen`:
  - `HorizontalPager(state = rememberPagerState(initialPage, pageCount))`. Each page: `AsyncImage(ImageRequest.data(pages[i].url).addHeader("X-API-Key", apiKey))`, `ContentScale.Fit`, black background.
  - Tap gestures: left third → previous, right third → next, middle → toggle chrome (`pointerInput`/`detectTapGestures` with position evaluation).
  - `LaunchedEffect(pagerState.currentPage)` → `viewModel.onPageSettled(...)`. `LaunchedEffect(viewModel.requestedPage)` → `pagerState.animateScrollToPage` (for button navigation).
  - Chrome (visible when `chromeVisible`): TopBar (back + title), bottom page counter "i / n".
- [ ] **Step 3** hook the reader route into MainActivity (`onOpenBook` navigates there). `./gradlew :app:assembleDebug` → SUCCESSFUL + `bash tools/e2e/app_smoke.sh` PASS. Commit: `feat(app): PagedReader (streaming, tap+button paging, progress sync)`.

---

### Task 4: Instrumented E2E (reader against real Komga) + screenshot

**Files:** Create `app/src/androidTest/kotlin/com/komgareader/app/ReaderFlowInstrumentedTest.kt`.

- [ ] **Step 1** test (uses KomgaSourceProvider directly against local Komga):
```kotlin
@Test fun loads_pages_and_syncs_progress() = runTest {
    val source = KomgaSourceProvider().from(ServerConfig(
        name = "T", baseUrl = "http://10.0.2.2:25600/api/v1/",
        apiKey = "<KOMGA_API_KEY>"))!!
    val books = source.books("0QKVPRDV0293Z")          // Berserk
    val book = books.first { it.remoteId == "0QKVPRDV42BFA" } // vol01
    val pages = source.pages(book.remoteId)
    assertEquals(4, pages.size)
    val bytes = source.openPage(pages.first())
    assertTrue(bytes.size > 1000)                       // real image
    source.pushProgress(book.remoteId, ReadProgress(bookId=0, page=2, totalPages=4, updatedAt=1))
    val pulled = source.pullProgress(book.remoteId)!!
    assertEquals(2, pulled.page)                        // Komga has the state
}
```
- [ ] **Step 2** `docker start komga-test` (idempotent); `./gradlew :app:connectedDebugAndroidTest` → all green (LibraryFlow + ReaderFlow). 
- [ ] **Step 3 (Screenshot)** via adb: start app → (if needed connect server, or reuse existing connection) → series Berserk → book vol01 → reader; `adb exec-out screencap -p > /tmp/reader.png`. If UI navigation is too fragile: skip, the instrumented test is the proof. Note the report.
- [ ] **Step 4** Commit: `test(app): instrumented E2E reader loads pages + syncs progress`.

---

## Self-Review note
- **Spec coverage:** §6 PagedViewer + tap/button paging + chrome, §7 progress sync (push/pull) → tasks 1,3,4; Seam B device side (EinkController NoOp + buttons) → task 1; auto-reload bug → task 0.
- **Deliberately deferred:** MuPDF PagedViewer for local/download files + EPUB/webtoon viewer (phase 2), offline progress queue (for now direct push to Komga), Onyx SDK refresh (no Boox HW to test), custom slider instead of page counter.
- **Acceptance:** build green, smoke PASS, `connectedDebugAndroidTest` loads real pages + progress roundtrip against local Komga.
