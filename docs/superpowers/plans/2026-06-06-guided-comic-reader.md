# Guided Comic Reader Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A guided comic reading mode (`ViewerType.COMIC`): paged-reader core + panel-by-panel zoom, panels sorted in reading direction by the existing `PanelDetector`, pixels from the Coil bitmap, E-Ink-compliant.

**Architecture:** Pure logic (`GuidedNavigator` panel sequence incl. page boundaries, `PanelGeometry` hit-test + zoom) in the `guided-view` module (host-testable, JUnit5). `ComicReaderViewModel`/`ComicReaderScreen` in `app` are thin Compose/Coil shells. `ViewerType.COMIC` resolves deterministically via `ResolveViewerType` — no new `ContentType`, only the COMIC mapping changes.

**Tech Stack:** Kotlin, Jetpack Compose, Coil (Bitmap-Decode + ImageLoader.execute), Hilt, JUnit5 (`guided-view`/`domain` host-tests), existing `guided-view`-module (`PanelDetector`, `PanelRect`, `ReadingDirection`).

**Authoritative rules:** `docs/superpowers/specs/2026-06-06-guided-comic-reader-design.md`, skills `komga-guided-comic-reader`, `komga-viewer-type-resolution`, `komga-eink-ui`. COMIC = western comics = LTR (manga/RTL resolves to PAGED) → detector direction fixed to `LEFT_TO_RIGHT`.

---

## File overview

**Modify:**
- `domain/.../model/ViewerType.kt` — add `COMIC` to the enum.
- `domain/.../usecase/ResolveViewerType.kt` — `map(COMIC) → ViewerType.COMIC`.
- `domain/.../usecase/ResolveViewerTypeTest.kt` — COMIC-Tests.
- `app/.../ui/reader/ViewerMode.kt` — add `COMIC` to the enum.
- `app/.../ui/series/SeriesDetailViewModel.kt` — `mapViewerMode(COMIC) → ViewerMode.COMIC`.
- `app/.../ui/reader/ReaderRoute.kt` — `ViewerMode.COMIC → ComicReaderScreen`.
- `app/build.gradle.kts` — dependency `:guided-view`.
- `app/.../i18n/Strings.kt` — toggle label keys (DE+EN).

**New:**
- `guided-view/.../GuidedNavigator.kt` + `GuidedNavigatorTest.kt` — panel sequence (pure).
- `guided-view/.../PanelGeometry.kt` + `PanelGeometryTest.kt` — hit-test + zoom (pure).
- `app/.../ui/reader/ComicPageLoader.kt` — Coil bitmap → downscale → `RenderedPage` → panels.
- `app/.../ui/reader/ComicReaderViewModel.kt` — state, detection, cache, toggle.
- `app/.../ui/reader/ComicReaderScreen.kt` — Compose shell (full page/zoom, tap zones, chrome).

---

## Task 1: ViewerType.COMIC + resolution (domain, pure)

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/model/ViewerType.kt`
- Modify: `domain/src/main/kotlin/com/komgareader/domain/usecase/ResolveViewerType.kt:53-58`
- Test: `domain/src/test/kotlin/com/komgareader/domain/usecase/ResolveViewerTypeTest.kt`

- [ ] **Step 1: Add failing tests**

Append two tests to `ResolveViewerTypeTest.kt` (uses the existing `series(...)`/`book(...)` helpers):

```kotlin
@Test
fun `COMIC override yields COMIC`() {
    val result = resolve(series(override = ContentType.COMIC), book(BookFormat.CBZ), fallback = null)
    assertEquals(ViewerType.COMIC, result)
}

@Test
fun `step 4 — library default COMIC yields COMIC for CBZ`() {
    val result = resolve(series(), book(BookFormat.CBZ), fallback = ContentType.COMIC)
    assertEquals(ViewerType.COMIC, result)
}
```

- [ ] **Step 2: Run tests — must fail**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.usecase.ResolveViewerTypeTest"`
Expected: FAIL — `expected ViewerType.COMIC but was PAGED` (enum value COMIC does not exist yet → compile error or assertion).

- [ ] **Step 3: Extend ViewerType**

`ViewerType.kt`:

```kotlin
package com.komgareader.domain.model

enum class ViewerType { PAGED, WEBTOON, EPUB, COMIC }
```

- [ ] **Step 4: Adjust the mapping**

In `ResolveViewerType.kt`, method `map` (currently lines 53-58), change the COMIC line:

```kotlin
private fun map(type: ContentType): ViewerType = when (type) {
    ContentType.MANGA -> ViewerType.PAGED
    ContentType.COMIC -> ViewerType.COMIC
    ContentType.WEBTOON -> ViewerType.WEBTOON
    ContentType.NOVEL -> ViewerType.EPUB
}
```

The 6-level priority rule (`invoke`) stays unchanged.

- [ ] **Step 5: Run tests — green**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.usecase.ResolveViewerTypeTest"`
Expected: PASS (all, incl. the existing tier tests).

- [ ] **Step 6: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/model/ViewerType.kt domain/src/main/kotlin/com/komgareader/domain/usecase/ResolveViewerType.kt domain/src/test/kotlin/com/komgareader/domain/usecase/ResolveViewerTypeTest.kt
git commit -m "feat(domain): ViewerType.COMIC, ContentType.COMIC resolves to COMIC"
```

---

## Task 2: GuidedNavigator — panel sequence incl. page boundaries (guided-view, pure, test-driven)

Pure index model. Each page has `units = max(1, panelCount)` navigation units; a page with <2 panels = 1 unit (full-page fallback). Forward/backward steps across page boundaries.

**Files:**
- Create: `guided-view/src/main/kotlin/com/komgareader/guidedview/GuidedNavigator.kt`
- Test: `guided-view/src/test/kotlin/com/komgareader/guidedview/GuidedNavigatorTest.kt`

- [ ] **Step 1: Write failing tests**

`GuidedNavigatorTest.kt`:

```kotlin
package com.komgareader.guidedview

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GuidedNavigatorTest {

    // page 0: 3 units, page 1: 1 unit (splash), page 2: 2 units
    private val units = listOf(3, 1, 2)
    private val pageCount = units.size
    private val unitsAt: (Int) -> Int = { units[it] }

    @Test
    fun `forward within the page`() {
        assertEquals(GuidedPosition(0, 1), GuidedNavigator.next(GuidedPosition(0, 0), pageCount, unitsAt))
    }

    @Test
    fun `forward past the last panel jumps to the next page unit 0`() {
        assertEquals(GuidedPosition(1, 0), GuidedNavigator.next(GuidedPosition(0, 2), pageCount, unitsAt))
    }

    @Test
    fun `forward at the end of the book yields null`() {
        assertNull(GuidedNavigator.next(GuidedPosition(2, 1), pageCount, unitsAt))
    }

    @Test
    fun `backward within the page`() {
        assertEquals(GuidedPosition(0, 1), GuidedNavigator.previous(GuidedPosition(0, 2), pageCount, unitsAt))
    }

    @Test
    fun `backward before unit 0 jumps to the previous page's last unit`() {
        assertEquals(GuidedPosition(0, 2), GuidedNavigator.previous(GuidedPosition(1, 0), pageCount, unitsAt))
    }

    @Test
    fun `backward at the start of the book yields null`() {
        assertNull(GuidedNavigator.previous(GuidedPosition(0, 0), pageCount, unitsAt))
    }
}
```

- [ ] **Step 2: Run tests — must fail**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.GuidedNavigatorTest"`
Expected: FAIL — `GuidedNavigator`/`GuidedPosition` not defined (compile error).

- [ ] **Step 3: Implementation**

`GuidedNavigator.kt`:

```kotlin
package com.komgareader.guidedview

/** Position in the guided reading flow: [page] = page index, [unit] = navigation unit (panel index resp. 0 = full page). */
data class GuidedPosition(val page: Int, val unit: Int)

/**
 * Pure index logic for panel-by-panel navigation across page boundaries.
 * [unitsAt] returns the number of navigation units of a page (always >= 1;
 * a page with <2 detected panels has exactly 1 unit = full page).
 */
object GuidedNavigator {

    fun next(pos: GuidedPosition, pageCount: Int, unitsAt: (Int) -> Int): GuidedPosition? {
        if (pos.unit + 1 < unitsAt(pos.page)) return GuidedPosition(pos.page, pos.unit + 1)
        val nextPage = pos.page + 1
        if (nextPage >= pageCount) return null
        return GuidedPosition(nextPage, 0)
    }

    fun previous(pos: GuidedPosition, pageCount: Int, unitsAt: (Int) -> Int): GuidedPosition? {
        if (pos.unit > 0) return GuidedPosition(pos.page, pos.unit - 1)
        val prevPage = pos.page - 1
        if (prevPage < 0) return null
        return GuidedPosition(prevPage, unitsAt(prevPage) - 1)
    }
}
```

- [ ] **Step 4: Run tests — green**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.GuidedNavigatorTest"`
Expected: PASS (6 Tests).

- [ ] **Step 5: Commit**

```bash
git add guided-view/src/main/kotlin/com/komgareader/guidedview/GuidedNavigator.kt guided-view/src/test/kotlin/com/komgareader/guidedview/GuidedNavigatorTest.kt
git commit -m "feat(guided-view): GuidedNavigator for panel sequence across page boundaries"
```

---

## Task 3: PanelGeometry — hit-test + zoom (guided-view, pure, test-driven)

Works in **image-normalized** coordinates [0..1] (independent of detection resolution and viewport). `normalize` converts `PanelRect` (detection pixels) → `NormRect`. `hitTest` finds the tapped panel. `zoomScale` returns the magnification factor that makes the panel fill the screen (pivot = panel center, used by the Compose layer as `transformOrigin`).

**Files:**
- Create: `guided-view/src/main/kotlin/com/komgareader/guidedview/PanelGeometry.kt`
- Test: `guided-view/src/test/kotlin/com/komgareader/guidedview/PanelGeometryTest.kt`

- [ ] **Step 1: Write failing tests**

`PanelGeometryTest.kt`:

```kotlin
package com.komgareader.guidedview

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PanelGeometryTest {

    // page 1000x800; panel top-left 0..400 x 0..400
    private val panel = PanelRect(0, 0, 400, 400)

    @Test
    fun `normalize converts detection pixels to 0 to 1`() {
        val n = PanelGeometry.normalize(panel, pageW = 1000, pageH = 800)
        assertEquals(0f, n.left); assertEquals(0f, n.top)
        assertEquals(0.4f, n.width); assertEquals(0.5f, n.height)
    }

    @Test
    fun `hitTest hits the panel containing the point`() {
        val a = PanelGeometry.normalize(PanelRect(0, 0, 400, 800), 1000, 800)   // left column
        val b = PanelGeometry.normalize(PanelRect(600, 0, 400, 800), 1000, 800) // right column
        // point at x=0.1,y=0.5 lies in a (left)
        assertEquals(0, PanelGeometry.hitTest(0.1f, 0.5f, listOf(a, b)))
        // point at x=0.8 lies in b (right)
        assertEquals(1, PanelGeometry.hitTest(0.8f, 0.5f, listOf(a, b)))
    }

    @Test
    fun `hitTest in the gutter hits no panel`() {
        val a = PanelGeometry.normalize(PanelRect(0, 0, 400, 800), 1000, 800)
        val b = PanelGeometry.normalize(PanelRect(600, 0, 400, 800), 1000, 800)
        // x=0.5 lies in the gutter between 0.4 and 0.6
        assertNull(PanelGeometry.hitTest(0.5f, 0.5f, listOf(a, b)))
    }

    @Test
    fun `zoomScale fills the larger panel size minus margin`() {
        val n = PanelGeometry.normalize(panel, 1000, 800) // width 0.4, height 0.5
        // larger dimension = 0.5; margin 0.05 -> scale = (1 - 2*0.05) / 0.5 = 1.8
        val s = PanelGeometry.zoomScale(n, marginFraction = 0.05f)
        assertTrue(kotlin.math.abs(s - 1.8f) < 0.001f, "scale was $s")
    }
}
```

- [ ] **Step 2: Run tests — must fail**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.PanelGeometryTest"`
Expected: FAIL — `PanelGeometry`/`NormRect` not defined.

- [ ] **Step 3: Implementation**

`PanelGeometry.kt`:

```kotlin
package com.komgareader.guidedview

/** Panel in image-normalized coordinates [0..1] relative to the page. */
data class NormRect(val left: Float, val top: Float, val width: Float, val height: Float) {
    val centerX: Float get() = left + width / 2f
    val centerY: Float get() = top + height / 2f
    fun contains(x: Float, y: Float): Boolean =
        x >= left && x < left + width && y >= top && y < top + height
}

/**
 * Pure geometry for the comic reader: normalize panel coordinates,
 * determine tap hits, compute the zoom factor. No Android, no viewport knowledge —
 * the Compose layer converts viewport taps into image-normalized coordinates.
 */
object PanelGeometry {

    fun normalize(panel: PanelRect, pageW: Int, pageH: Int): NormRect =
        NormRect(
            left = panel.x.toFloat() / pageW,
            top = panel.y.toFloat() / pageH,
            width = panel.width.toFloat() / pageW,
            height = panel.height.toFloat() / pageH,
        )

    /** Index of the panel containing the (normalized) point, else null (gutter/edge). */
    fun hitTest(xNorm: Float, yNorm: Float, panels: List<NormRect>): Int? {
        val i = panels.indexOfFirst { it.contains(xNorm, yNorm) }
        return if (i >= 0) i else null
    }

    /**
     * Factor by which the page must be scaled so that [panel] (minus
     * [marginFraction] margin) fills the screen. Pivot is the panel center.
     */
    fun zoomScale(panel: NormRect, marginFraction: Float): Float {
        val largest = maxOf(panel.width, panel.height).coerceAtLeast(0.0001f)
        return (1f - 2f * marginFraction) / largest
    }
}
```

- [ ] **Step 4: Run tests — green**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.PanelGeometryTest"`
Expected: PASS (4 Tests).

- [ ] **Step 5: Commit**

```bash
git add guided-view/src/main/kotlin/com/komgareader/guidedview/PanelGeometry.kt guided-view/src/test/kotlin/com/komgareader/guidedview/PanelGeometryTest.kt
git commit -m "feat(guided-view): PanelGeometry (normalize, hitTest, zoomScale)"
```

---

## Task 4: app depends on guided-view + ViewerMode.COMIC

**Files:**
- Modify: `app/build.gradle.kts`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ViewerMode.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailViewModel.kt:178-181`

- [ ] **Step 1: Add the Gradle dependency**

In `app/build.gradle.kts` add in the `dependencies` block next to the other `implementation(project(":..."))` lines:

```kotlin
implementation(project(":guided-view"))
```

- [ ] **Step 2: Extend ViewerMode**

`ViewerMode.kt`:

```kotlin
package com.komgareader.app.ui.reader

enum class ViewerMode { PAGED, WEBTOON, COMIC }
```

- [ ] **Step 3: Extend mapViewerMode**

In `SeriesDetailViewModel.kt`, method `mapViewerMode` (currently lines 178-181):

```kotlin
private fun mapViewerMode(type: ViewerType): ViewerMode = when (type) {
    ViewerType.WEBTOON -> ViewerMode.WEBTOON
    ViewerType.COMIC -> ViewerMode.COMIC
    else -> ViewerMode.PAGED // PAGED and EPUB read paginated; an EPUB book picks the reader by format
}
```

- [ ] **Step 4: Compile**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (no `ComicReaderScreen` referenced yet — `ReaderRoute` handles COMIC only in Task 7; until then `when(mode)` would be non-exhaustive → do NOT build this task alone, but only after Task 7. Instead, skip `:app:compileDebugKotlin` here and commit without a build in the commit step.)

> Note: `ViewerMode.COMIC` makes the `when (mode)` in `ReaderRoute`/`PagedReaderScreen` non-exhaustive. That is closed in Task 7. This task does not compile on its own yet — expected.

- [ ] **Step 5: Commit**

```bash
git add app/build.gradle.kts app/src/main/kotlin/com/komgareader/app/ui/reader/ViewerMode.kt app/src/main/kotlin/com/komgareader/app/ui/series/SeriesDetailViewModel.kt
git commit -m "feat(app): ViewerMode.COMIC + guided-view dependency"
```

---

## Task 5: ComicPageLoader — Coil bitmap → panels (app)

Loads a page via Coil's `ImageLoader.execute`, downscales the bitmap, builds `RenderedPage` and calls the `PanelDetector`. `allowHardware(false)` so pixels stay readable. Direction fixed to `LEFT_TO_RIGHT` (COMIC = western; see plan header).

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/reader/ComicPageLoader.kt`

- [ ] **Step 1: Implementation**

`ComicPageLoader.kt`:

```kotlin
package com.komgareader.app.ui.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.core.graphics.scale
import coil.ImageLoader
import coil.request.ImageRequest
import com.komgareader.domain.render.RenderedPage
import com.komgareader.guidedview.PanelDetector
import com.komgareader.guidedview.PanelRect
import com.komgareader.guidedview.ReadingDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Fetches the panel rectangles of a comic page: Coil decodes the page image,
 * it is downscaled to [detectionWidth] (XY-cut does not need full resolution),
 * the [PanelDetector] returns the panels sorted in reading direction.
 *
 * Panel coordinates are in downscale space; the Compose layer normalizes them
 * via the actual detection dimensions (see [PageDetection]).
 */
class ComicPageLoader(
    private val context: Context,
    private val imageLoader: ImageLoader,
    private val detector: PanelDetector = PanelDetector(),
    private val detectionWidth: Int = 1000,
) {

    data class PageDetection(val panels: List<PanelRect>, val pageWidth: Int, val pageHeight: Int)

    suspend fun detect(pageUrl: String, headers: Map<String, String>): PageDetection =
        withContext(Dispatchers.Default) {
            val bitmap = decode(pageUrl, headers) ?: return@withContext PageDetection(emptyList(), 0, 0)
            val scaled = downscale(bitmap)
            val page = toRenderedPage(scaled)
            val panels = detector.detect(page, ReadingDirection.LEFT_TO_RIGHT)
            PageDetection(panels, page.width, page.height)
        }

    private suspend fun decode(url: String, headers: Map<String, String>): Bitmap? =
        withContext(Dispatchers.IO) {
            val request = ImageRequest.Builder(context)
                .data(url)
                .allowHardware(false)
                .apply { headers.forEach { addHeader(it.key, it.value) } }
                .build()
            val result = imageLoader.execute(request)
            (result.drawable as? BitmapDrawable)?.bitmap
        }

    private fun downscale(src: Bitmap): Bitmap {
        if (src.width <= detectionWidth) return src
        val ratio = detectionWidth.toFloat() / src.width
        return src.scale(detectionWidth, (src.height * ratio).toInt())
    }

    private fun toRenderedPage(bmp: Bitmap): RenderedPage {
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return RenderedPage(bmp.width, bmp.height, pixels)
    }
}
```

> `androidx.core.graphics.scale` comes from `androidx.core:core-ktx` (present in the project). If the import is missing: use `Bitmap.createScaledBitmap(src, w, h, true)` instead.

- [ ] **Step 2: Compile**

Run: `./gradlew :app:compileDebugKotlin` (still expects the non-exhaustive `when` error from Task 4 — green only after Task 7; here just make sure `ComicPageLoader.kt` itself throws no errors of its own, i.e. the error message concerns only `ReaderRoute.kt`/`PagedReaderScreen.kt`).

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader/ComicPageLoader.kt
git commit -m "feat(app): ComicPageLoader (Coil bitmap -> downscale -> PanelDetector)"
```

---

## Task 6: ComicReaderViewModel — state, detection, cache, toggle (app)

Keeps the comic state separate from the existing `ReaderViewModel`: current `GuidedPosition`, whether zoomed, panel cache per page, guided toggle. Uses `ComicPageLoader` (detection), `PanelGeometry`/`GuidedNavigator` (pure). Progress push is still delegated to the source as in the paged reader.

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderViewModel.kt`

- [ ] **Step 1: Implementation**

`ComicReaderViewModel.kt`:

```kotlin
package com.komgareader.app.ui.reader

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.ImageLoader
import com.komgareader.guidedview.GuidedNavigator
import com.komgareader.guidedview.GuidedPosition
import com.komgareader.guidedview.NormRect
import com.komgareader.guidedview.PanelGeometry
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** State of the comic reader for a page and the zoom status. */
data class ComicUiState(
    val guidedEnabled: Boolean = true,
    val zoomed: Boolean = false,
    val position: GuidedPosition = GuidedPosition(0, 0),
    /** Normalized panels of the current page (empty = full page/fallback). */
    val currentPanels: List<NormRect> = emptyList(),
    val chromeVisible: Boolean = false,
)

@HiltViewModel
class ComicReaderViewModel @Inject constructor(
    @ApplicationContext context: Context,
    imageLoader: ImageLoader,
) : ViewModel() {

    private val loader = ComicPageLoader(context, imageLoader)
    private val panelCache = mutableMapOf<Int, List<NormRect>>()
    private val unitsPerPage = mutableMapOf<Int, Int>()

    private val _uiState = MutableStateFlow(ComicUiState())
    val uiState: StateFlow<ComicUiState> = _uiState.asStateFlow()

    private var pageCount: Int = 0
    private var pages: List<String> = emptyList()
    private var headers: Map<String, String> = emptyMap()
    private val marginFraction = 0.05f

    fun init(pageUrls: List<String>, authHeaders: Map<String, String>, startPage: Int) {
        pages = pageUrls
        headers = authHeaders
        pageCount = pageUrls.size
        _uiState.value = ComicUiState(position = GuidedPosition(startPage.coerceIn(0, pageCount - 1), 0))
        ensurePanels(_uiState.value.position.page)
    }

    /** Number of navigation units of a page (>=1). Unknown → 1 (full page). */
    private fun unitsAt(page: Int): Int = unitsPerPage[page] ?: 1

    private fun ensurePanels(page: Int) {
        if (panelCache.containsKey(page) || page !in 0 until pageCount) return
        viewModelScope.launch {
            val det = loader.detect(pages[page], headers)
            val norms = det.panels.map { PanelGeometry.normalize(it, det.pageWidth, det.pageHeight) }
            panelCache[page] = norms
            unitsPerPage[page] = if (norms.size < 2) 1 else norms.size
            if (_uiState.value.position.page == page) {
                _uiState.value = _uiState.value.copy(currentPanels = norms)
            }
        }
    }

    /** Tap on a normalized point of the full page: hit panel → zoom there. */
    fun onPageTap(xNorm: Float, yNorm: Float) {
        val s = _uiState.value
        if (!s.guidedEnabled || s.currentPanels.size < 2) { toggleChrome(); return }
        val hit = PanelGeometry.hitTest(xNorm, yNorm, s.currentPanels)
        if (hit == null) { toggleChrome(); return }
        _uiState.value = s.copy(zoomed = true, position = s.position.copy(unit = hit), chromeVisible = false)
    }

    fun next() = step(forward = true)
    fun previous() = step(forward = false)

    private fun step(forward: Boolean) {
        val s = _uiState.value
        if (!s.zoomed) return // full-page paging is done by the screen via requestedPage
        val target = if (forward) GuidedNavigator.next(s.position, pageCount, ::unitsAt)
                     else GuidedNavigator.previous(s.position, pageCount, ::unitsAt)
        target ?: return
        ensurePanels(target.page)
        val panels = panelCache[target.page] ?: emptyList()
        // target page without detectable panels → show full page (fallback), do not zoom.
        val zoomed = panels.size >= 2
        _uiState.value = s.copy(position = target, currentPanels = panels, zoomed = zoomed)
        ensurePanels(target.page + 1) // preload neighbor
    }

    fun zoomOut() { _uiState.value = _uiState.value.copy(zoomed = false) }

    fun toggleGuided() {
        val s = _uiState.value
        _uiState.value = s.copy(guidedEnabled = !s.guidedEnabled, zoomed = false)
    }

    fun toggleChrome() {
        _uiState.value = _uiState.value.copy(chromeVisible = !_uiState.value.chromeVisible)
    }

    /** Called by the screen when the full page changed (pager settle). */
    fun onPageSettled(page: Int) {
        if (page == _uiState.value.position.page) return
        _uiState.value = _uiState.value.copy(
            position = GuidedPosition(page, 0),
            currentPanels = panelCache[page] ?: emptyList(),
            zoomed = false,
        )
        ensurePanels(page)
        ensurePanels(page + 1)
    }
}
```

> Coil's `ImageLoader` is Hilt-injectable if the project has a provider. If `imageLoader` is not available: add a `@Provides fun imageLoader(@ApplicationContext c: Context): ImageLoader = ImageLoader(c)` entry in a Hilt `@Module` (analogous to existing DI modules under `app/.../di/`). Before implementing, check: `grep -rn "ImageLoader" app/src/main/kotlin/com/komgareader/app/di`.

- [ ] **Step 2: DI check / ensure ImageLoader provider**

Run: `grep -rn "ImageLoader" app/src/main/kotlin/com/komgareader/app/di || echo "NO PROVIDER"`
If "NO PROVIDER": insert a `@Provides` entry as above into an existing `@Module` (e.g. the app/network module) and commit it along.

- [ ] **Step 3: Commit** (build green only after Task 7 — see note in Task 4)

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderViewModel.kt
git commit -m "feat(app): ComicReaderViewModel (state, detection, cache, toggle)"
```

---

## Task 7: ComicReaderScreen + ReaderRoute wiring (app)

Full page via `HorizontalPager` + Coil (like `PagedReaderScreen`). In the zoomed state the same page is shown with a `graphicsLayer` scale around the panel center. Tap zones per state. The chrome overlay contains the guided toggle.

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderScreen.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ReaderRoute.kt:62-115`

- [ ] **Step 1: Implement ComicReaderScreen**

`ComicReaderScreen.kt`:

```kotlin
package com.komgareader.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewDay
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.komgareader.guidedview.PanelGeometry

@Composable
fun ComicReaderScreen(
    pages: List<com.komgareader.domain.source.PageRef>,
    authHeaders: Map<String, String>,
    initialPage: Int,
    onBack: () -> Unit,
    onToggleMode: () -> Unit = {},
    comicVm: ComicReaderViewModel = hiltViewModel(),
) {
    val ctx = LocalContext.current
    val pageCount = pages.size
    if (pageCount == 0) return

    LaunchedEffect(Unit) {
        comicVm.init(pages.map { it.url }, authHeaders, initialPage)
    }

    val state by comicVm.uiState.collectAsState()
    val pagerState = rememberPagerState(initialPage = initialPage) { pageCount }

    // full page changed → inform the ViewModel
    LaunchedEffect(pagerState.currentPage) { comicVm.onPageSettled(pagerState.currentPage) }

    val marginFraction = 0.05f

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { pageIndex ->
            val pageRef = pages[pageIndex]
            val request = remember(pageRef.url, authHeaders) {
                ImageRequest.Builder(ctx).data(pageRef.url)
                    .apply { authHeaders.forEach { addHeader(it.key, it.value) } }
                    .crossfade(false).build()
            }
            // apply zoom only on the current page
            val isCurrent = pageIndex == state.position.page
            val panel = if (isCurrent && state.zoomed) state.currentPanels.getOrNull(state.position.unit) else null
            val mod = if (panel != null) {
                val scale = PanelGeometry.zoomScale(panel, marginFraction)
                Modifier.fillMaxSize().graphicsLayer(
                    scaleX = scale, scaleY = scale,
                    transformOrigin = TransformOrigin(panel.centerX, panel.centerY),
                )
            } else Modifier.fillMaxSize()

            AsyncImage(
                model = request,
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = mod,
            )
        }

        // tap zones per state
        Box(
            Modifier.fillMaxSize().pointerInput(state.zoomed, state.guidedEnabled, state.currentPanels) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    if (state.zoomed) {
                        when {
                            offset.x < w / 3f -> comicVm.previous()
                            offset.x > w * 2f / 3f -> comicVm.next()
                            else -> comicVm.zoomOut()
                        }
                    } else {
                        // full page: normalized tap → hit panel or chrome
                        comicVm.onPageTap(offset.x / w, offset.y / h)
                    }
                }
            },
        )

        ReaderChromeOverlay(
            visible = state.chromeVisible,
            title = "${state.position.page + 1} / $pageCount",
            onBack = onBack,
            actions = {
                IconButton(onClick = { comicVm.toggleGuided() }) {
                    Icon(
                        Icons.Filled.GridView,
                        contentDescription = if (state.guidedEnabled) "Panel mode off" else "Panel mode on",
                        tint = if (state.guidedEnabled) Color.White else Color.Gray,
                    )
                }
                IconButton(onClick = onToggleMode) {
                    Icon(Icons.Filled.ViewDay, contentDescription = "Switch to webtoon mode", tint = Color.White)
                }
            },
        )
    }
}
```

> `ReaderChromeOverlay` is the chrome component used in the paged/webtoon reader (`ReaderChrome.kt`). Check its signature there (`grep -n "fun ReaderChromeOverlay" app/.../ui/reader/ReaderChrome.kt`) and take over the parameters exactly. If `title`/`actions` are named differently, adjust.

- [ ] **Step 2: HW buttons in the zoomed state**

The comic reader uses the hardware buttons for panel steps in the zoomed state. The existing `ReaderViewModel.collectButtonEvents` only handles PAGED/WEBTOON. Since the comic reader has its own `ComicReaderViewModel`, additionally observe the `HardwareButtonBus` in `ComicReaderScreen` — analogous to the solution in the paged reader. Before implementing, check how the paged reader gets the bus:

Run: `grep -rn "HardwareButtonBus\|bus.events\|frameStep" app/src/main/kotlin/com/komgareader/app/ui/reader`

Take the bus via `hiltViewModel`/injection into `ComicReaderViewModel` (as `ReaderViewModel` does) and in `collectButtonEvents` call `next()/previous()` when `zoomed`, otherwise full-page paging via `pagerState` (the screen observes a `requestedPage` flow analogous to `ReaderViewModel`). Adopt the pattern from `ReaderViewModel.kt:208-238`.

- [ ] **Step 2b: E-Ink full refresh on image/panel change (spec §5)**

Panel change and zoom-out are image changes → full refresh like the page change in the paged reader. `PagedReaderScreen` gets a `refresher: OnyxRefresher?` for this and calls `refresher.fullRefreshIfNeeded(...)`. Check the pattern:

Run: `grep -n "OnyxRefresher\|fullRefreshIfNeeded\|triggerGhostClearIfNeeded\|rootView" app/src/main/kotlin/com/komgareader/app/ui/reader/PagedReaderScreen.kt`

Also take `refresher: OnyxRefresher? = null` as a parameter in `ComicReaderScreen` (passed through from `ReaderRoute`, like in Paged) and in a `LaunchedEffect(state.position, state.zoomed)` trigger a full refresh via `rootView = LocalView.current` once the shown panel or zoom status changes (no-op on non-Boox, HW-gated). No blind `invalidate`.

- [ ] **Step 3: Wire ReaderRoute**

In `ReaderRoute.kt` add the COMIC branch in **both** `when (mode)` blocks (`ReaderContent.Streamed` and `ReaderContent.Webtoon`):

```kotlin
ViewerMode.COMIC -> ComicReaderScreen(
    pages = c.pages,
    authHeaders = c.authHeaders,
    initialPage = c.initialPage,
    onBack = onBack,
    onToggleMode = viewModel::toggleViewerMode,
    refresher = refresher,
)
```

Also extend `ReaderViewModel.toggleViewerMode()` so that COMIC stays sensible in the cycle (e.g. COMIC ↔ WEBTOON like PAGED ↔ WEBTOON). Minimal: COMIC behaves like PAGED on toggle. In `ReaderViewModel.kt:106-108`:

```kotlin
fun toggleViewerMode() {
    viewerMode.value = when (viewerMode.value) {
        ViewerMode.WEBTOON -> ViewerMode.PAGED
        else -> ViewerMode.WEBTOON
    }
}
```

- [ ] **Step 4: Full build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL — `when (mode)` is now exhaustive (PAGED/WEBTOON/COMIC in both blocks).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderScreen.kt app/src/main/kotlin/com/komgareader/app/ui/reader/ReaderRoute.kt app/src/main/kotlin/com/komgareader/app/ui/reader/ReaderViewModel.kt
git commit -m "feat(app): ComicReaderScreen + ReaderRoute wiring for ViewerMode.COMIC"
```

---

## Task 8: i18n keys for the panel toggle (app)

Visible text always via `i18n` (E-Ink rule). Replace the content descriptions in the screen with i18n keys.

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderScreen.kt`

- [ ] **Step 1: Check the key structure**

Run: `grep -n "readerWebtoonMode\|reader" app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt | head`
Look at the existing reader key pattern (DE+EN), continue identically.

- [ ] **Step 2: Add the keys**

In `Strings.kt` analogous to existing reader keys (DE and EN, real umlauts):

```kotlin
val readerPanelModeOn: String   // DE value in the StringsDe pack / EN "Panel mode on"
val readerPanelModeOff: String  // DE value in the StringsDe pack / EN "Panel mode off"
```

Set the values in both language objects (compile-time parity — both must have the key, otherwise build error).

- [ ] **Step 3: Switch the screen to i18n**

In `ComicReaderScreen.kt` replace the hardcoded strings (access `Strings` like in other reader screens — check the pattern: `grep -n "Strings\|LocalStrings\|stringsOf" app/.../ui/reader/*.kt`):

```kotlin
contentDescription = if (state.guidedEnabled) strings.readerPanelModeOff else strings.readerPanelModeOn,
```

- [ ] **Step 4: Build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderScreen.kt
git commit -m "feat(app): i18n keys for comic panel toggle"
```

---

## Task 9: Verification — build, unit tests, E2E

**Files:** none (verification).

- [ ] **Step 1: All relevant unit tests**

Run: `./gradlew :domain:test :guided-view:test`
Expected: PASS (ResolveViewerType incl. COMIC, GuidedNavigator 6, PanelGeometry 4, PanelDetector unchanged green).

- [ ] **Step 2: Full build + lint**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: E2E against local test Komga**

Start the local test Komga (see memory `local-test-komga`). Tag a comic series as `COMIC`:

`PATCH /api/v1/series/{id}/metadata` with body `{"readingDirection":"LEFT_TO_RIGHT"}` and set the shelf/series `contentType` to COMIC (resp. series override COMIC). Verify that `SeriesDetailViewModel` yields `viewerMode = "COMIC"` for their books.

- [ ] **Step 4: Emulator verification (eink_test, 1264×1680@300)**

Install the app on emulator `eink_test`, open a comic series:
1. Full page appears.
2. Tap on a panel → zooms exactly that panel.
3. Right tap → next panel (without zoom-out); at the last panel → first panel of the next page.
4. Left tap → previous panel / previous page last panel.
5. Middle tap (zoomed) → zoom out to full page.
6. Tap in gutter (full page) → chrome appears; panel toggle off → pure full-page paging.
7. Splash page (0/1 panel) → no zoom, whole page.

Screenshot per step as proof (claim "done" only with visible behavior — working invariant).

- [ ] **Step 5: Completion commit (if E2E fixes)**

```bash
git add -A && git commit -m "fix(app): E2E fixes comic reader"
```

---

## Open follow-ups (not in this plan — YAGNI)

- RTL comics (rare; manga resolves to PAGED) → if needed, pass `readingDirection` as an additional nav arg and forward it to `ComicPageLoader.detect`.
- Aspect-accurate zoom (currently `zoomScale` via the larger panel dimension; slightly conservative with very different aspect ratios) → exact viewport/image aspect computation in `PanelGeometry`.
- Per-region refresh fine-tuning of the panel change (phase 3).
