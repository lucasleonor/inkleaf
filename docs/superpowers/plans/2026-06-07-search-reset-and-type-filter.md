# Search Reset + Work-Type Filter — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The search field gets an ✕ reset, and while browsing, works can be filtered by work type via a non-modal multi-select menu (chips in the search field, explanatory placeholder on empty result).

**Architecture:** Pure filter function `filterSeries` (testable) in `app/ui/library`. `EinkSearchBar` gets a chips slot + ✕ button. Filter state in `HomeScreen`, passed through to `LibraryScreen`. The non-modal `AnchoredMenuPopup` is extracted from `SeriesDetailScreen` into `app/ui/components` and reused by the new `TypeFilterMenu`.

**Tech Stack:** Kotlin, Jetpack Compose, JUnit 5 (jupiter), Hilt. E-Ink design language (flat, hairline border, no animations).

---

## File overview

- Create: `app/src/main/kotlin/com/komgareader/app/ui/library/SeriesFilter.kt` — pure filter function
- Create: `app/src/test/kotlin/com/komgareader/app/ui/library/SeriesFilterTest.kt` — unit tests
- Create: `app/src/main/kotlin/com/komgareader/app/ui/components/AnchoredMenuPopup.kt` — extracted popup
- Create: `app/src/main/kotlin/com/komgareader/app/ui/components/TypeFilterMenu.kt` — multi-select filter menu
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt` — remove popup duplicate, import shared version
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/components/EinkSearchBar.kt` — chips slot + ✕ button
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt` — new keys (interface + StringsDe + StringsEn)
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt` — filter state, icon, menu, chips, ✕ reset
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/library/LibraryScreen.kt` — apply filter + placeholder

---

## Task 1: Pure filter function `filterSeries` (test-driven)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/library/SeriesFilter.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/ui/library/SeriesFilterTest.kt`

- [ ] **Step 1: Write failing test**

`app/src/test/kotlin/com/komgareader/app/ui/library/SeriesFilterTest.kt`:
```kotlin
package com.komgareader.app.ui.library

import com.komgareader.domain.model.ContentType
import com.komgareader.domain.model.Series
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SeriesFilterTest {

    private fun series(title: String, type: ContentType? = null) =
        Series(id = 0, sourceId = 1, remoteId = title, title = title, contentTypeOverride = type)

    private val all = listOf(
        series("Berserk", ContentType.MANGA),
        series("Saga", ContentType.COMIC),
        series("Tower", ContentType.WEBTOON),
        series("Novel without type", null),
    )

    @Test fun `empty query and empty filter returns all`() {
        assertEquals(all, filterSeries(all, "", emptySet()))
    }

    @Test fun `single type filter keeps only that type`() {
        assertEquals(listOf("Berserk"), filterSeries(all, "", setOf(ContentType.MANGA)).map { it.title })
    }

    @Test fun `multi type filter keeps all selected types`() {
        assertEquals(
            listOf("Berserk", "Saga"),
            filterSeries(all, "", setOf(ContentType.MANGA, ContentType.COMIC)).map { it.title },
        )
    }

    @Test fun `filter excludes untyped series`() {
        assertEquals(
            emptyList<String>(),
            filterSeries(all, "", setOf(ContentType.NOVEL)).map { it.title },
        )
    }

    @Test fun `all untyped with active filter returns empty`() {
        val untyped = listOf(series("A"), series("B"))
        assertEquals(emptyList<Series>(), filterSeries(untyped, "", setOf(ContentType.MANGA)))
    }

    @Test fun `query and type combine`() {
        assertEquals(
            listOf("Berserk"),
            filterSeries(all, "ber", setOf(ContentType.MANGA)).map { it.title },
        )
    }

    @Test fun `query is case insensitive`() {
        assertEquals(listOf("Saga"), filterSeries(all, "SAG", emptySet()).map { it.title })
    }
}
```

- [ ] **Step 2: Run test (must fail)**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.library.SeriesFilterTest"`
Expected: FAIL — `Unresolved reference: filterSeries`.

- [ ] **Step 3: Minimal implementation**

`app/src/main/kotlin/com/komgareader/app/ui/library/SeriesFilter.kt`:
```kotlin
package com.komgareader.app.ui.library

import com.komgareader.domain.model.ContentType
import com.komgareader.domain.model.Series

/**
 * Pure browsing filter function: keeps a series if the title contains the (empty or set)
 * query text AND the type filter is empty or the manually assigned type
 * ([Series.contentTypeOverride]) is among the selected types. Series without a type
 * always drop out when a filter is active (no shelf default applies while browsing).
 */
fun filterSeries(
    series: List<Series>,
    query: String,
    types: Set<ContentType>,
): List<Series> = series.filter { item ->
    (query.isBlank() || item.title.contains(query, ignoreCase = true)) &&
        (types.isEmpty() || item.contentTypeOverride in types)
}
```

- [ ] **Step 4: Run test (must pass)**

Run: `./gradlew :app:testDebugUnitTest --tests "com.komgareader.app.ui.library.SeriesFilterTest"`
Expected: PASS (7 tests green).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/library/SeriesFilter.kt app/src/test/kotlin/com/komgareader/app/ui/library/SeriesFilterTest.kt
git commit -m "feat(library): pure filterSeries function (title + work type) with tests"
```

---

## Task 2: Extract `AnchoredMenuPopup` into a shared component (DRY)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/components/AnchoredMenuPopup.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt`

- [ ] **Step 1: Create the shared component**

`app/src/main/kotlin/com/komgareader/app/ui/components/AnchoredMenuPopup.kt`:
```kotlin
package com.komgareader.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/**
 * Positions a popup at an absolute window anchor. [alignEnd] = true aligns the popup's
 * right edge with the anchor (dropdown opening to the left, e.g. under an icon at the top
 * right); otherwise the left edge (context menu exactly at the press point). Always clamped
 * inside the window.
 */
private class AnchorPositionProvider(
    private val anchor: IntOffset,
    private val alignEnd: Boolean,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val rawX = if (alignEnd) anchor.x - popupContentSize.width else anchor.x
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        return IntOffset(rawX.coerceIn(0, maxX), anchor.y.coerceIn(0, maxY))
    }
}

/** Bordered E-Ink popup container at [anchor]; flat, no Material dropdown. */
@Composable
fun AnchoredMenuPopup(
    anchor: IntOffset,
    alignEnd: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val provider = remember(anchor, alignEnd) { AnchorPositionProvider(anchor, alignEnd) }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            Modifier
                .width(260.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
            content = content,
        )
    }
}
```

- [ ] **Step 2: Remove the private duplicate from `SeriesDetailScreen.kt`**

In `app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt` delete the whole block `private class AnchorPositionProvider(...) { ... }` (formerly ~lines 1180–1200) **and** the `private fun AnchoredMenuPopup(...)` function (formerly ~lines 1202–1225). Both definitions move entirely into the new file.

- [ ] **Step 3: Import the shared version + remove unused imports**

In `SeriesDetailScreen.kt` add to the `com.komgareader.app.ui.components` imports:
```kotlin
import com.komgareader.app.ui.components.AnchoredMenuPopup
```
Remove the now-unused imports (were only for the popup):
```kotlin
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.PopupPositionProvider
```
`import androidx.compose.ui.unit.IntOffset` **stays** (anchor state still uses it).

- [ ] **Step 4: Check build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL, no "unresolved reference" errors for `AnchoredMenuPopup`.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/components/AnchoredMenuPopup.kt app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailScreen.kt
git commit -m "refactor(ui): AnchoredMenuPopup extracted into shared component (DRY)"
```

---

## Task 3: Add i18n keys

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt`

- [ ] **Step 1: Add interface keys**

In `Strings.kt` in `interface Strings` directly after `val searchNoResults: String` (line 108) insert:
```kotlin
    val clearSearch: String
    val filterByType: String
    val filterTypePlaceholder: String
```

- [ ] **Step 2: Add German values (`object StringsDe`)**

In `object StringsDe` after `override val searchNoResults = "No results"` (line 238) insert:
```kotlin
    override val clearSearch = "Clear search"
    override val filterByType = "Filter by type"
    override val filterTypePlaceholder =
        "No works found for the selected type.\n\n" +
            "The app needs to know which reading mode each work uses " +
            "(Manga, Comic, Webtoon, Novel). Set the type either in bulk under the " +
            "\"Libraries\" tab (edit a library → choose work type — applies to everything " +
            "in it) or per series in the series details via the three-dot menu in the top " +
            "right → \"Assign type\"."
```

- [ ] **Step 3: Add English values (`object StringsEn`)**

In `object StringsEn` after `override val searchNoResults = "No results"` (line 368) insert:
```kotlin
    override val clearSearch = "Clear search"
    override val filterByType = "Filter by type"
    override val filterTypePlaceholder =
        "No works found for the selected type.\n\n" +
            "The app needs to know which reading mode each work uses " +
            "(Manga, Comic, Webtoon, Novel). Set the type either in bulk under the " +
            "\"Libraries\" tab (edit a library → choose work type — applies to everything " +
            "in it) or per series in the series details via the three-dot menu in the top " +
            "right → \"Assign type\"."
```

- [ ] **Step 4: Check build (compile-time parity)**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL — if a key is missing in one language, the compiler breaks (both `object`s must fully implement `Strings`).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt
git commit -m "feat(i18n): keys for search reset, type filter and explanation placeholder (DE/EN)"
```

---

## Task 4: `EinkSearchBar` — chips slot + ✕ reset

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/components/EinkSearchBar.kt`

- [ ] **Step 1: Extend signature + layout**

Replace the whole `EinkSearchBar` function in `EinkSearchBar.kt` (lines 34–84) with:
```kotlin
@Composable
fun EinkSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    placeholder: String,
    actionLabel: String,
    modifier: Modifier = Modifier,
    clearLabel: String? = null,
    onClear: (() -> Unit)? = null,
    leading: @Composable (RowScope.() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(20.dp)
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        modifier = modifier.height(40.dp),
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .background(MaterialTheme.colorScheme.surface, shape)
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, shape)
                    .padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leading != null) {
                    leading()
                    Spacer(Modifier.size(6.dp))
                }
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    inner()
                }
                if (onClear != null && query.isNotEmpty()) {
                    IconButton(onClick = onClear, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = clearLabel,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onSubmit, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = actionLabel,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}
```

- [ ] **Step 2: Add missing imports**

Add to the imports in `EinkSearchBar.kt`:
```kotlin
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.outlined.Close
```

- [ ] **Step 3: Check build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL. (Existing calls without the new parameters keep compiling — all new parameters have defaults.)

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/components/EinkSearchBar.kt
git commit -m "feat(search): EinkSearchBar with ✕ reset and leading chip slot"
```

---

## Task 5: `TypeFilterMenu` — non-modal multi-select menu

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/components/TypeFilterMenu.kt`

- [ ] **Step 1: Create the component**

`app/src/main/kotlin/com/komgareader/app/ui/components/TypeFilterMenu.kt`:
```kotlin
package com.komgareader.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.app.i18n.localizedContentType
import com.komgareader.domain.model.ContentType

/**
 * Non-modal multi-select menu for filtering by work type (no "auto" — this is a
 * filter, not an assignment). Tapping toggles a type, the menu stays open; a checkmark
 * marks active types. Opens under the filter icon at the top right, towards the left.
 */
@Composable
fun TypeFilterMenu(
    anchor: IntOffset,
    selected: Set<ContentType>,
    onToggle: (ContentType) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val options = listOf(
        ContentType.MANGA,
        ContentType.COMIC,
        ContentType.WEBTOON,
        ContentType.NOVEL,
    )
    AnchoredMenuPopup(anchor = anchor, alignEnd = true, onDismiss = onDismiss) {
        options.forEachIndexed { index, type ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onToggle(type) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    s.localizedContentType(type),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (type in selected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (index < options.lastIndex) HorizontalDivider()
        }
    }
}
```

- [ ] **Step 2: Check build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL. (`localizedContentType` is an extension on `Strings` in `Strings.kt`.)

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/components/TypeFilterMenu.kt
git commit -m "feat(library): TypeFilterMenu (non-modal multi-select overlay)"
```

---

## Task 6: `HomeScreen` — filter state, icon, menu, chips, ✕ reset

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt`

- [ ] **Step 1: Add imports**

Add to the imports in `HomeScreen.kt`:
```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.komgareader.app.ui.components.TypeFilterMenu
import com.komgareader.app.i18n.localizedContentType
import com.komgareader.domain.model.ContentType
```
Note: `mutableStateOf`, `getValue`, `setValue`, `remember`, `Icon`, `IconButton`, `Box`, `Alignment`, `Modifier` are already imported.

- [ ] **Step 2: Add filter state + menu anchor as state**

In `fun HomeScreen(...)` directly after `var submitted by rememberSaveable { mutableStateOf("") }` (line 61) insert:
```kotlin
    val typeFilter = rememberSaveable(
        saver = listSaver<MutableState<Set<ContentType>>, Int>(
            save = { it.value.map(ContentType::ordinal) },
            restore = { mutableStateOf(it.map { o -> ContentType.entries[o] }.toSet()) },
        ),
    ) { mutableStateOf(emptySet()) }
    var filterMenuOpen by remember { mutableStateOf(false) }
    var filterAnchor by remember { mutableStateOf(IntOffset.Zero) }
```
For that, add the imports:
```kotlin
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.setValue
```
(`getValue` is already imported.)

- [ ] **Step 3: Tab switch resets the filter too**

In the `EinkBottomBar` `onSelect` lambda (lines 115–120) after `submitted = ""` insert:
```kotlin
                    typeFilter.value = emptySet()
                    filterMenuOpen = false
```

- [ ] **Step 4: Extend the `EinkSearchBar` call with chips + ✕**

Replace the `EinkSearchBar(...)` call (lines 89–96) with:
```kotlin
                        EinkSearchBar(
                            query = query,
                            onQueryChange = { query = it },
                            onSubmit = { submitSearch() },
                            placeholder = if (onSettingsTab) s.searchSettingsHint else s.searchMediaHint,
                            actionLabel = s.searchAction,
                            clearLabel = s.clearSearch,
                            onClear = { query = ""; submitted = "" },
                            leading = if (selected == TAB_LIBRARY && typeFilter.value.isNotEmpty()) {
                                {
                                    typeFilter.value.forEach { type ->
                                        FilterChip(
                                            label = s.localizedContentType(type),
                                            onRemove = { typeFilter.value = typeFilter.value - type },
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            modifier = Modifier.fillMaxWidth(0.6f).widthIn(max = 360.dp),
                        )
```
(`localizedContentType` was already imported in Step 1.)

- [ ] **Step 5: Filter icon in the CenterEnd cluster (library tab only)**

Replace the `Box(Modifier.align(Alignment.CenterEnd))` block (lines 97–106) with:
```kotlin
                        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                            if (selected == TAB_LIBRARY) {
                                IconButton(
                                    onClick = { filterMenuOpen = true },
                                    modifier = Modifier.onGloballyPositioned { coords ->
                                        val pos = coords.positionInWindow()
                                        filterAnchor = IntOffset(
                                            (pos.x + coords.size.width).toInt(),
                                            (pos.y + coords.size.height).toInt(),
                                        )
                                    },
                                ) {
                                    Icon(Icons.Outlined.FilterList, contentDescription = s.filterByType)
                                }
                            }
                            when (selected) {
                                TAB_LIBRARY -> IconButton(onClick = { libraryVm.refresh() }) {
                                    Icon(Icons.Outlined.Sync, contentDescription = null)
                                }
                                TAB_GROUPS -> IconButton(onClick = { showCreateGroup = true }) {
                                    Icon(Icons.Outlined.Add, contentDescription = s.newGroup)
                                }
                            }
                        }
```
Add the import:
```kotlin
import androidx.compose.ui.layout.positionInWindow
```

- [ ] **Step 6: Render the filter menu**

Directly after the `TopAppBar { ... }` title block, still inside `title = { Box(...) { ... } }` (i.e. directly before the outer Box's closing `}`, line 107), insert:
```kotlin
                        if (filterMenuOpen && selected == TAB_LIBRARY) {
                            TypeFilterMenu(
                                anchor = filterAnchor,
                                selected = typeFilter.value,
                                onToggle = { type ->
                                    typeFilter.value =
                                        if (type in typeFilter.value) typeFilter.value - type
                                        else typeFilter.value + type
                                },
                                onDismiss = { filterMenuOpen = false },
                            )
                        }
```

- [ ] **Step 7: Pass the filter through to `LibraryScreen`**

Replace the `TAB_LIBRARY -> LibraryScreen(...)` line (line 126) with:
```kotlin
                TAB_LIBRARY -> LibraryScreen(
                    query = submitted,
                    typeFilter = typeFilter.value,
                    onOpenSeries = onOpenSeries,
                    viewModel = libraryVm,
                )
```

- [ ] **Step 8: Add the local `FilterChip` helper**

At the end of `HomeScreen.kt` (after `HomeScreen`'s closing `}`) insert:
```kotlin
/** Compact E-Ink filter chip in the search field: label + ✕ to remove the type. */
@Composable
private fun FilterChip(label: String, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.onSurface)
            .clickable(onClick = onRemove)
            .padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.surface,
        )
        Icon(
            Icons.Outlined.Close,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(14.dp),
        )
    }
}
```
Add the import:
```kotlin
import androidx.compose.material3.MaterialTheme
```

- [ ] **Step 9: Check build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 10: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt
git commit -m "feat(home): work-type filter icon, multi-select menu, filter chips, ✕ reset"
```

---

## Task 7: `LibraryScreen` — apply filter + explanation placeholder

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/library/LibraryScreen.kt`

- [ ] **Step 1: `LibraryScreen` signature + pass-through**

Replace the `LibraryScreen` signature (lines 54–60) with:
```kotlin
@Composable
fun LibraryScreen(
    query: String = "",
    typeFilter: Set<ContentType> = emptySet(),
    onOpenSeries: (seriesId: String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
```
Add the import:
```kotlin
import com.komgareader.domain.model.ContentType
```

- [ ] **Step 2: Extend the `BrowseTab` call with `typeFilter`**

In the `BrowseTab(...)` call (lines 80–88) after `query = query,` insert:
```kotlin
            typeFilter = typeFilter,
```

- [ ] **Step 3: Extend the `BrowseTab` signature**

In the `private fun BrowseTab(` signature (lines 92–101) after `query: String,` insert:
```kotlin
    typeFilter: Set<ContentType>,
```

- [ ] **Step 4: Filter logic + placeholder in the content branch**

Replace the whole `is LibraryUiState.Content -> { ... }` block (lines 124–152) with:
```kotlin
        is LibraryUiState.Content -> {
            val shown = remember(current.series, query, typeFilter) {
                filterSeries(current.series, query, typeFilter)
            }
            if (shown.isEmpty() && typeFilter.isNotEmpty()) {
                Box(modifier, contentAlignment = Alignment.Center) {
                    Text(
                        s.filterTypePlaceholder,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(32.dp),
                    )
                }
            } else if (shown.isEmpty() && query.isNotBlank()) {
                Box(modifier, contentAlignment = Alignment.Center) {
                    Text(s.searchNoResults, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(shown) { series ->
                        SeriesCover(
                            series = series,
                            serverConfig = current.serverConfig,
                            isLocal = series.remoteId in localSeriesIds,
                            onClick = { onOpenSeries(series.remoteId) },
                            onLongClick = { onDownload(series) },
                        )
                    }
                }
            }
        }
```
Note: `filterSeries` comes from Task 1 (same package `com.komgareader.app.ui.library`, no import needed).

- [ ] **Step 5: Check build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Full test + commit**

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS (incl. `SeriesFilterTest`).
```bash
git add app/src/main/kotlin/com/komgareader/app/ui/library/LibraryScreen.kt
git commit -m "feat(library): apply work-type filter + explanation placeholder on empty result"
```

---

## Task 8: Verification (build + E2E screenshot)

**Files:** none

- [ ] **Step 1: Full debug build**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 2: Install APK on emulator `eink_test`**

Make sure the emulator `eink_test` (1264×1680@300) is running and the local test Komga
(see memory `local-test-komga`) is connected. Then:
Run: `./gradlew :app:installDebug`
Expected: `Installed on 1 device`.

- [ ] **Step 3: Manual E2E check (screenshots as proof)**

On the browse/library tab, check and save one screenshot each
(`adb exec-out screencap -p > /tmp/<name>.png`):
1. Type text → ✕ appears left of the magnifier → tap ✕ → search **and** results reset.
2. Tap the filter icon (right of sync) → non-modal menu → choose Manga + Comic → two chips
   in the search field; grid shows only manga/comic.
3. Tap a chip's ✕ → type disappears, grid updates.
4. Set the filter to a type with no hits (with server connected) → detailed
   explanation placeholder (libraries / 3-dot menu).
5. Without server + filter active → still the "connect server" placeholder (`libraryEmpty`).

- [ ] **Step 4: Final commit (if uncommitted leftovers)**

```bash
git status
```
Expectation: working tree clean (all changes committed in Tasks 1–7).

---

## Self-review notes

- **Spec coverage:** A (Task 4+6), B (Tasks 1,5,6,7), C (Task 7), D-refactor (Task 2),
  i18n (Task 3), tests (Task 1), E2E (Task 8). All spec sections covered.
- **Type consistency:** `filterSeries(series, query, types)` uniform in Tasks 1/7;
  `TypeFilterMenu(anchor, selected, onToggle, onDismiss)` uniform in Tasks 5/6;
  `EinkSearchBar` parameters `clearLabel/onClear/leading` uniform in Tasks 4/6;
  `localizedContentType` (existing extension) — no invented name used.
- **Saver:** `Set<ContentType>` via ordinals (`listSaver`) — survives process death via `rememberSaveable`.
