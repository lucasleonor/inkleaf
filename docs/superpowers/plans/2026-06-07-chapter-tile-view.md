# Chapter view list/tile toggle — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** In the series detail view, make the chapter list toggleable between a text list and a cover-tile grid; the mode is global and persisted.

**Architecture:** New string setting `chapterViewMode` ("LIST"|"GRID") via the existing `SettingsRepository`/`RoomSettingsRepository` pattern. `SeriesDetailViewModel` exposes it as a standalone `StateFlow` (no reload combine). `SeriesDetailScreen` renders the whole content in **one** `LazyVerticalGrid` (adaptive): hero + header full-span, chapters depending on the mode as full-span `ChapterRow` or as a tile `ChapterTile`. The toggle replaces the removed collapse icon in the chapter header.

**Tech Stack:** Kotlin, Jetpack Compose (LazyVerticalGrid), Hilt, Room (key/value settings), Coil (`FilteredAsyncImage`), Material Symbols Outlined, kotlin.test.

**Reference spec:** `docs/superpowers/specs/2026-06-07-chapter-tile-view-design.md`
**Binding rules:** `komga-eink-ui` skill (tokens, outlined icons, hairline ≥1.5dp), `eink-design-language.md` (no animations/shadows, monochrome), Seam A (cover URL mirrors the existing series pattern).
**Binding rules:** `komga-eink-ui` skill (tokens, outlined icons, hairline ≥1.5dp), `eink-design-language.md` (no animations/shadows, monochrome), seam A (cover URL mirrors the existing series pattern).

---

## File overview

| File | Responsibility | Action |
|---|---|---|
| `domain/.../repository/SettingsRepository.kt` | Setting-Interface | Modify: `chapterViewMode` + Setter |
| `data/.../repository/RoomSettingsRepository.kt` | Room impl | Modify: Key + Flow + Setter |
| `data/src/test/.../repository/RoomSettingsRepositoryTest.kt` | unit test (Fake-DAO) | Create |
| `app/.../ui/series/SeriesDetailViewModel.kt` | VM exposure | Modify: inject `SettingsRepository`, `chapterViewMode` + `setChapterViewMode` |
| `app/.../i18n/Strings.kt` | i18n-Keys | Modify: 2 Toggle-Keys (DE+EN) |
| `app/.../ui/series/SeriesDetailScreen.kt` | detail UI | Modify: header toggle, a LazyVerticalGrid, `ChapterTile` |

No Room schema bump (the `settings` table is generic key/value).

---

## Task 1: Setting `chapterViewMode` in domain + data (test-driven)

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/repository/SettingsRepository.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/repository/RoomSettingsRepository.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/repository/RoomSettingsRepositoryTest.kt`

- [ ] **Step 1: Write the failing test**

Erstelle `data/src/test/kotlin/com/komgareader/data/repository/RoomSettingsRepositoryTest.kt`:

```kotlin
package com.komgareader.data.repository

import com.komgareader.data.db.SettingEntity
import com.komgareader.data.db.SettingsDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/** In-memory fake of the SettingsDao — no Room needed (pure unit test). */
private class FakeSettingsDao : SettingsDao {
    private val store = MutableStateFlow<Map<String, String>>(emptyMap())
    override fun observe(key: String): Flow<String?> = store.map { it[key] }
    override suspend fun put(entity: SettingEntity) {
        store.value = store.value + (entity.key to entity.value)
    }
    override suspend fun delete(key: String) {
        store.value = store.value - key
    }
}

class RoomSettingsRepositoryTest {

    @Test
    fun `chapterViewMode default is GRID without a set value`() = runBlocking {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        assertEquals("LIST", repo.chapterViewMode.first())
    }

    @Test
    fun `setChapterViewMode persists and the flow yields the new value`() = runBlocking {
        val repo = RoomSettingsRepository(FakeSettingsDao())
        repo.setChapterViewMode("GRID")
        assertEquals("GRID", repo.chapterViewMode.first())
    }
}
```

- [ ] **Step 2: Run the test — must fail (compile error: `chapterViewMode` does not exist)**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.repository.RoomSettingsRepositoryTest"`
Expected: FAIL — `unresolved reference: chapterViewMode` / `setChapterViewMode`.

- [ ] **Step 3: Interface extend**

In `domain/.../repository/SettingsRepository.kt` — add the property after `webtoonOverlapPercent` (line 12):

```kotlin
     val webtoonOverlapPercent: Flow<Int>  // overlap between webtoon strips in percent (0–50)
    val chapterViewMode: Flow<String>  // "LIST" | "GRID" — chapters as a text list or cover grid
```

and add the setter after `setWebtoonOverlapPercent` (line 18):

```kotlin
    suspend fun setWebtoonOverlapPercent(percent: Int)
    suspend fun setChapterViewMode(mode: String)
```

- [ ] **Step 4: Room impl extend**

In `data/.../repository/RoomSettingsRepository.kt`:

Add the flow property after line 18 (`webtoonOverlapPercent`):

```kotlin
    override val chapterViewMode: Flow<String> =
        dao.observe(KEY_CHAPTER_VIEW_MODE).map { it ?: "LIST" }
```

Add the setter after `setWebtoonOverlapPercent` (line 28):

```kotlin
    override suspend fun setChapterViewMode(mode: String) =
        dao.put(SettingEntity(KEY_CHAPTER_VIEW_MODE, mode))
```

Add the key constant in the `companion object` after `KEY_WEBTOON_OVERLAP` (line 39):

```kotlin
        const val KEY_WEBTOON_OVERLAP = "webtoon_overlap_percent"
        const val KEY_CHAPTER_VIEW_MODE = "chapter_view_mode"
```

- [ ] **Step 5: Run the test — must pass**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.repository.RoomSettingsRepositoryTest"`
Expected: PASS (2 Tests).

- [ ] **Step 6: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/repository/SettingsRepository.kt data/src/main/kotlin/com/komgareader/data/repository/RoomSettingsRepository.kt data/src/test/kotlin/com/komgareader/data/repository/RoomSettingsRepositoryTest.kt
git commit -m "feat(settings): chapterViewMode setting (list/tile) persisted"
```

---

## Task 2: `SeriesDetailViewModel` exposed chapterViewMode

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailViewModel.kt`

Rationale: the mode is **independent** of the content state — it must **not** feed into the `state` combine (otherwise full reload/ghosting when switching). Own `stateIn` flow + setter, mirroring the `SettingsViewModel` pattern.

- [ ] **Step 1: Add import + constructor injection**

Add the import after line 21 (`ShelfRepository`):

```kotlin
import com.komgareader.domain.repository.ShelfRepository
import com.komgareader.domain.repository.SettingsRepository
```

Add the constructor parameter after `readProgressRepository` (line 98):

```kotlin
    private val readProgressRepository: ReadProgressRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
```

- [ ] **Step 2: Add StateFlow + setter**

Insert directly after the `localBookIds` block (after line 224):

```kotlin
     /** Global chapter display mode ("LIST"|"GRID") — independent of the content state (no reload). */
    val chapterViewMode: StateFlow<String> = settings.chapterViewMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, "LIST")

    /** Switches the global chapter display mode and persists it. */
    fun setChapterViewMode(mode: String) {
        viewModelScope.launch { settings.setChapterViewMode(mode) }
    }


- [ ] **Step 3: Compile**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (Hilt resolves `SettingsRepository` via the existing `DataModule.settingsRepository` binding — no DI change needed).

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailViewModel.kt
git commit -m "feat(series): VM exposes chapterViewMode + setter"
```

---

## Task 3: i18n keys for the toggle (DE + EN)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt`

- [ ] **Step 1: Add interface keys**

In `interface Strings`, next to the other chapter-related keys (e.g. after `val chapters`), add:

```kotlin
    val chapterViewSwitchToGrid: String
    val chapterViewSwitchToList: String
```

- [ ] **Step 2: German values (`object StringsDe`)**

```kotlin
    override val chapterViewSwitchToGrid = "Grid view"
    override val chapterViewSwitchToList = "List view"
```

- [ ] **Step 3: English values (`object StringsEn`)**

```kotlin
    override val chapterViewSwitchToGrid = "Grid view"
    override val chapterViewSwitchToList = "List view"
```

- [ ] **Step 4: Compile (compile-time parity DE/EN enforced by the interface)**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL. If a language is missing a key → compile error.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt
git commit -m "i18n(series): keys for chapter view toggle (DE/EN)"
```

---

## Task 4: header rebuild — remove collapse, introduce toggle

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt`

Goal of this task: **completely** remove the collapse feature and replace it with the list/tile toggle. The chapter render logic (list vs. grid) comes in Task 6 — for now the existing `ChapterRow` list stays, only without `AnimatedVisibility`/collapse.

- [ ] **Step 1: Remove no-longer-needed imports**

Delete these imports in `SeriesDetailScreen.kt` (collapse animation is gone):

```
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
```

- [ ] **Step 2: Add toggle-icon imports + LazyVerticalGrid imports**

Add (insert alphabetically as appropriate):

```kotlin
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.ViewList
import com.komgareader.app.ui.theme.EinkTokens
```

- [ ] **Step 3: `ChaptersSectionHeader` rebuild (Collapse out, Toggle in)**

Replace the whole `ChaptersSectionHeader` function (lines 586–611) with:

```kotlin
@Composable
private fun ChaptersSectionHeader(
    count: Int,
    gridMode: Boolean,
    onToggleViewMode: () -> Unit,
) {
    val s = LocalStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${s.chapters} ($count)",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        // Toggle list ⇄ tile: shows the target layout icon. Immediate switch (E-Ink).
        IconButton(onClick = onToggleViewMode) {
            Icon(
                if (gridMode) Icons.Outlined.ViewList else Icons.Outlined.GridView,
                contentDescription =
                    if (gridMode) s.chapterViewSwitchToList else s.chapterViewSwitchToGrid,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
```

- [ ] **Step 4: `SeriesDetailContent` — remove collapse state, pass the mode through**

In `SeriesDetailContent` (from line 224):

(a) delete line 229:
```kotlin
    var chaptersExpanded by rememberSaveable { mutableStateOf(true) }
```

(b) add new parameters to the `SeriesDetailContent` signature (after `onTypeMenuAnchor`, before `modifier`):
```kotlin
    onTypeMenuAnchor: (IntOffset) -> Unit,
    gridMode: Boolean,
    onToggleViewMode: () -> Unit,
    modifier: Modifier = Modifier,
```

(c) Replace the `ChaptersSectionHeader` call (lines 274–280) with:
```kotlin
        item {
            ChaptersSectionHeader(
                count = books.size,
                gridMode = gridMode,
                onToggleViewMode = onToggleViewMode,
            )
        }
```

(d) Replace the `AnimatedVisibility` chapter block (lines 282–314) with the **plain list without animation** (grid comes in Task 6):
```kotlin
        item {
            Column {
                books.forEach { book ->
                    ChapterRow(
                        book = book,
                        isSelected = book.remoteId == currentBook?.remoteId,
                        showBookmark = book.remoteId == bookmarkBookId,
                        isLocal = book.remoteId in localIds,
                        isDownloading = book.remoteId in downloadingIds,
                        onOpen = {
                            onOpenChapter(book)
                            onOpenBook(
                                book.remoteId, book.pageCount, book.format.name, false,
                                viewerModes[book.remoteId] ?: "PAGED",
                            )
                        },
                        onDownload = { onDownload(book) },
                        onRemoveDownload = { onRemoveDownload(book.remoteId) },
                        onSetRead = { read -> onSetRead(book, read) },
                    )
                    HorizontalDivider()
                }
            }
        }
```

- [ ] **Step 5: `SeriesDetailScreen` — read the mode + pass it to Content**

In `SeriesDetailScreen` after line 101 (`cancelling`), add:
```kotlin
    val chapterViewMode by viewModel.chapterViewMode.collectAsState()
```

In the `SeriesDetailContent` call (after `onTypeMenuAnchor = { burgerAnchor = it },`, line 175), add:
```kotlin
                    onTypeMenuAnchor = { burgerAnchor = it },
                    gridMode = chapterViewMode == "GRID",
                    onToggleViewMode = {
                        viewModel.setChapterViewMode(if (chapterViewMode == "GRID") "LIST" else "GRID")
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
```

- [ ] **Step 6: Kompilieren**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL. Chapters are now always visible; toggle button there, switches the setting (grid rendering follows in Task 6 — until then the list stays in both modes).

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt
git commit -m "refactor(series): chapter collapse removed, list/tile toggle in the header"
```

---

## Task 5: `ChapterTile`-Composable (Cover + corner overlays)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt`

Pure UI composable — visual, no unit test (verification via E2E in Task 7). Imports `ImageRequest`, `AuthHeaders`, `FilteredAsyncImage`, `LocalContext`, `EinkActionMenu`, `LoadingIndicator` are already in the file.

- [ ] **Step 1: Add additional imports**

```kotlin
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.ui.text.style.TextOverflow
```

(If an import already exists, do not add it twice.)

- [ ] **Step 2: Add `ChapterTile` + `CoverBadge` at the end of the file (after `ChapterRow`)**

```kotlin
/**
 * Chapter as a tile: own cover with status/action overlays in the corners.
  * top-right = bookmark + "read" checkmark, bottom-right = download/delete.
  * Tap opens the chapter, long-press opens the read/unread menu (like ChapterRow).
 */
@Composable
private fun ChapterTile(
    book: Book,
    serverConfig: ServerConfig?,
    isSelected: Boolean,
    showBookmark: Boolean,
    isLocal: Boolean,
    isDownloading: Boolean,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    onSetRead: (Boolean) -> Unit,
) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    var tilePos by remember { mutableStateOf(Offset.Zero) }
    var pressAnchor by remember { mutableStateOf(IntOffset.Zero) }
    val coverUrl = serverConfig?.let { "${it.baseUrl}books/${book.remoteId}/thumbnail" }

    Column(
        Modifier
            .fillMaxWidth()
            .background(
                if (isSelected) MaterialTheme.colorScheme.surfaceVariant
                else MaterialTheme.colorScheme.surface,
            )
            .onGloballyPositioned { tilePos = it.positionInWindow() }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onOpen() },
                    onLongPress = { local ->
                        pressAnchor = IntOffset(
                            (tilePos.x + local.x).toInt(),
                            (tilePos.y + local.y).toInt(),
                        )
                        menuOpen = true
                    },
                )
            }
            .padding(4.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .border(
                    EinkTokens.hairline,
                    MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(EinkTokens.tileRadius),
                )
                .clip(RoundedCornerShape(EinkTokens.tileRadius)),
        ) {
            if (coverUrl != null) {
                val authHeaders = AuthHeaders.forCovers(serverConfig)
                FilteredAsyncImage(
                    model = ImageRequest.Builder(ctx)
                        .data(coverUrl)
                        .apply { authHeaders.forEach { (k, v) -> addHeader(k, v) } }
                        .crossfade(false)
                        .build(),
                    contentDescription = book.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
             // top-right: bookmark + checkmark (only what applies), stacked vertically.
            Column(
                Modifier.align(Alignment.TopEnd).padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showBookmark) CoverBadge {
                    Icon(
                        Icons.Outlined.Bookmark,
                        contentDescription = s.resumeHere,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (book.readCompleted) CoverBadge {
                    Icon(
                        Icons.Outlined.Check,
                        contentDescription = s.statusRead,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
             // bottom-right: download / delete / loading spinner.
            Box(Modifier.align(Alignment.BottomEnd).padding(4.dp)) {
                when {
                    isDownloading -> CoverBadge {
                        LoadingIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                    isLocal -> CoverBadge(onClick = onRemoveDownload) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = s.removeDownload,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    else -> CoverBadge(onClick = onDownload) {
                        Icon(
                            Icons.Outlined.CloudDownload,
                            contentDescription = s.download,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            book.number?.let { "$it · ${book.title}" } ?: book.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }

    if (menuOpen) {
        EinkActionMenu(
            anchor = pressAnchor,
            onDismiss = { menuOpen = false },
            items = listOf(
                s.markRead to { onSetRead(true) },
                s.markUnread to { onSetRead(false) },
            ),
        )
    }
}

/**
  * Opaque corner chip on the cover: solid area + hairline border, so icons stay
  * high-contrast on every (Kaleido) cover. Optionally clickable (download/delete).
 */
@Composable
private fun CoverBadge(
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    val base = Modifier
        .background(MaterialTheme.colorScheme.surface, shape)
        .border(EinkTokens.hairline, MaterialTheme.colorScheme.outlineVariant, shape)
    val sized = if (onClick != null) base.size(36.dp).clickable(onClick = onClick) else base.padding(4.dp)
    Box(sized, contentAlignment = Alignment.Center) { content() }
}
```

- [ ] **Step 3: Compile (composable not yet used — grid wiring in task 6)**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (possibly an "unused" warning for `ChapterTile` — wired in Task 6).

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt
git commit -m "feat(series): ChapterTile with cover + corner overlay badges"
```

---

## Task 6: Wire a LazyVerticalGrid — list vs. tile grid

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt`

Replace the `LazyColumn` container in `SeriesDetailContent` with **one** `LazyVerticalGrid`: hero + header full-span; chapters in LIST mode full-span `ChapterRow`, in GRID mode adaptive `ChapterTile` cells.

- [ ] **Step 1: Replace `LazyColumn` with `LazyVerticalGrid`**

In `SeriesDetailContent`: `LazyColumn(modifier = modifier) {` (line 239) replace with:

```kotlin
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
        verticalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
        contentPadding = PaddingValues(horizontal = EinkTokens.screenPadding, vertical = EinkTokens.tileGap),
    ) {
```

- [ ] **Step 2: Set hero and header `item`s to full-span**

Open the hero `item { SeriesHeroCard(...) }` (line 241) as:
```kotlin
        item(span = { GridItemSpan(maxLineSpan) }) {
            SeriesHeroCard(
```
(The `SeriesHeroCard` call itself stays unchanged. The `modifier = Modifier.padding(12.dp)` in the call stays — the grid `contentPadding` only replaces the LazyColumn insets.)

Open the header `item { ChaptersSectionHeader(...) }` from Task 4 as:
```kotlin
        item(span = { GridItemSpan(maxLineSpan) }) {
            ChaptersSectionHeader(
```

- [ ] **Step 3: Split chapter rendering by mode**

Replace the plain list `item { Column { books.forEach { ChapterRow(...) } } }` from Task 4 with:

```kotlin
        if (gridMode) {
            items(books, key = { it.remoteId }) { book ->
                ChapterTile(
                    book = book,
                    serverConfig = serverConfig,
                    isSelected = book.remoteId == currentBook?.remoteId,
                    showBookmark = book.remoteId == bookmarkBookId,
                    isLocal = book.remoteId in localIds,
                    isDownloading = book.remoteId in downloadingIds,
                    onOpen = {
                        onOpenChapter(book)
                        onOpenBook(
                            book.remoteId, book.pageCount, book.format.name, false,
                            viewerModes[book.remoteId] ?: "PAGED",
                        )
                    },
                    onDownload = { onDownload(book) },
                    onRemoveDownload = { onRemoveDownload(book.remoteId) },
                    onSetRead = { read -> onSetRead(book, read) },
                )
            }
        } else {
            items(books, key = { it.remoteId }, span = { GridItemSpan(maxLineSpan) }) { book ->
                Column {
                    ChapterRow(
                        book = book,
                        isSelected = book.remoteId == currentBook?.remoteId,
                        showBookmark = book.remoteId == bookmarkBookId,
                        isLocal = book.remoteId in localIds,
                        isDownloading = book.remoteId in downloadingIds,
                        onOpen = {
                            onOpenChapter(book)
                            onOpenBook(
                                book.remoteId, book.pageCount, book.format.name, false,
                                viewerModes[book.remoteId] ?: "PAGED",
                            )
                        },
                        onDownload = { onDownload(book) },
                        onRemoveDownload = { onRemoveDownload(book.remoteId) },
                        onSetRead = { read -> onSetRead(book, read) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
```

- [ ] **Step 4: Check/remove orphaned imports**

If `LazyColumn` (`androidx.compose.foundation.lazy.LazyColumn`) is now unused → remove the import. `androidx.compose.foundation.layout.PaddingValues` is already imported (line 15).

- [ ] **Step 5: Kompilieren**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: All unit tests green**

Run: `./gradlew :data:testDebugUnitTest :app:testDebugUnitTest`
Expected: PASS (incl. `RoomSettingsRepositoryTest`).

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt
git commit -m "feat(series): adaptive LazyVerticalGrid — list/tile depending on the mode"
```

---

## Task 7: E2E verification (emulator screenshots)

**Files:**
- No code change — verification against the local test Komga + emulator `eink_test` (1264×1680@300, see memory `local-test-komga`).

- [ ] **Step 1: build the debug APK**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 2: Start emulator `eink_test`, install app, connect test Komga**

Make sure the local test Komga (Docker) is running and the server is connected in the app. Open a series with several chapters (e.g. Berserk/Saga).

- [ ] **Step 3: Screenshot the list mode**

Open the detail view (default "LIST"). Take a screenshot:
```bash
adb -s emulator-5554 exec-out screencap -p > /tmp/chapter-list.png
```
Expected: chapters as a text list, in the chapter header on the right the **grid icon** (`GridView`), no more collapse chevron.

- [ ] **Step 4: Toggle → tile mode, screenshot**

Tap the toggle icon. Screenshot:
```bash
adb -s emulator-5554 exec-out screencap -p > /tmp/chapter-grid.png
```
Expected: ~4-column cover grid; per tile cover + title below; overlays — bookmark/checkmark top-right, download/delete bottom-right (as high-contrast chips); header icon now the **list icon** (`ViewList`).

- [ ] **Step 5: Check persistence**

Back to the library, open another series → must also appear in tile mode (global). Restart the app → mode stays "GRID".
```bash
adb -s emulator-5554 shell at the force-stop com.komgareader.app && adb -s emulator-5554 shell at the start -n com.komgareader.app/.MainActivity
```
Expected: after restart still tile mode.

- [ ] **Step 6: Inspect both screenshots (Read tool) and compare against the expectation**

Read `/tmp/chapter-list.png` and `/tmp/chapter-grid.png`. Check: E-Ink contrast of the corner chips, hairline border visible, no cut-off titles, toggle icon correct.

- [ ] **Step 7: Final note**

No own commit needed (no code change). On visible defects → reopen the affected task (tile dimensions/chip contrast in Task 5, column count `minSize` in Task 6).

---

## Self-review (by the plan author)

- **Spec coverage:** setting (T1) · VM exposure without reload (T2) · i18n (T3) · collapse removed + toggle (T4) · ChapterTile with corner overlays (T5) · one adaptive LazyVerticalGrid (T6) · test-driven unit + E2E (T1, T7). Seam-A cover URL mirrored (T5). All spec sections covered.
- **Type consistency:** `chapterViewMode`/`setChapterViewMode` identical in domain/data/VM. Mode strings `"LIST"`/`"GRID"` used throughout. `ChapterTile` signature in T5 = call in T6.
- **No placeholders:** all steps with real code/command + expected result.
- **E-Ink:** outlined icons, `EinkTokens.hairline`/`tileRadius`/`tileGap`/`screenPadding`, no animation, no reload on toggle.
```
