# Panel detector v2 (frame-line split + bubble filter) — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development. Steps use checkbox (`- [ ]`).

**Goal:** Separate black-bordered/tightly packed panels (axis-parallel frame-line split) and never count speech bubbles as panels — interface `PanelDetector.detect(page, dir): List<PanelRect>` unchanged.

**Architecture:** New pure unit `BorderLineSplit` (recursive cut at thin, continuous dark H/V lines between lighter areas) is hooked into `PanelDetector` between connected components and reading order; plus a bubble/containment filter. All in `guided-view`, pure Kotlin, host-testable.

**Tech Stack:** Kotlin, JUnit5 + kotlin.test. Existing units: `ImageBinarization` (luminance/otsuThreshold/backgroundMask), `GutterFill`, `RegionLabeling`, `ReadingOrder`, `PanelDetector`, `PanelRect`, `ReadingDirection`, `RenderedPage`.

**Binding:** `docs/superpowers/specs/2026-06-07-panel-detector-v2-line-detection-design.md`. Worktree `feat/guided-comic-reader`. Baseline (old detector, 300 pages): 41 % fallback.

---

## Task 1: BorderLineSplit — recursive cut at frame lines (pure, test-driven)

**Files:**
- Create: `guided-view/src/main/kotlin/com/komgareader/guidedview/BorderLineSplit.kt`
- Test: `guided-view/src/test/kotlin/com/komgareader/guidedview/BorderLineSplitTest.kt`

A "frame line" is a **thin, continuously dark** row/column band that spans a large share of the region **and** is surrounded by **lighter** areas (so uniform-dark art is NOT cut). `dark[y*width+x] == true` means ink/dark.

- [ ] **Step 1: Failing test** `BorderLineSplitTest.kt`:

```kotlin
package com.komgareader.guidedview

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BorderLineSplitTest {
    // build dark mask: '#'=dark, '.'=light
    private fun mask(vararg rows: String): Triple<BooleanArray, Int, Int> {
        val h = rows.size; val w = rows[0].length
        val m = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) m[y * w + x] = rows[y][x] == '#'
        return Triple(m, w, h)
    }
    private fun full(w: Int, h: Int) = PanelRect(0, 0, w, h)

    @Test
    fun `two bright fields separated by a dark horizontal line yield two`() {
        // 10 wide, 9 high: light fields top/bottom, in the middle (y=4) a full dark line
        val rows = Array(9) { y -> if (y == 4) "##########" else ".........." }
        val (m, w, h) = mask(*rows)
        val out = BorderLineSplit.split(m, w, h, full(w, h), minPanel = 2)
        assertEquals(2, out.size)
        assertTrue(out.all { it.height in 3..5 })
    }

    @Test
    fun `no clear line yields one unchanged field`() {
        // uniformly light region, no line
        val rows = Array(9) { "." .repeat(10) }
        val (m, w, h) = mask(*rows)
        assertEquals(1, BorderLineSplit.split(m, w, h, full(w, h), minPanel = 2).size)
    }

    @Test
    fun `uniform dark region is NOT split`() {
        // all dark (e.g. dark splash art) -> no line between LIGHT areas -> 1 field
        val rows = Array(9) { "#".repeat(10) }
        val (m, w, h) = mask(*rows)
        assertEquals(1, BorderLineSplit.split(m, w, h, full(w, h), minPanel = 2).size)
    }

    @Test
    fun `2x2 black-bordered without white gutter yields four`() {
        // cross of dark line (x=5 column, y=4 row), fields light
        val rows = Array(9) { y ->
            buildString { for (x in 0 until 11) append(if (y == 4 || x == 5) '#' else '.') }
        }
        val (m, w, h) = mask(*rows)
        val out = BorderLineSplit.split(m, w, h, full(w, h), minPanel = 2)
        assertEquals(4, out.size)
    }
}
```

- [ ] **Step 2: Run, expect FAIL**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.BorderLineSplitTest"`
Expected: FAIL — `BorderLineSplit` unresolved.

- [ ] **Step 3: Implement** `BorderLineSplit.kt`:

```kotlin
package com.komgareader.guidedview

/**
 * Recursively decomposes a region at thin, continuously dark, axis-parallel frame lines surrounded
 * by lighter areas. Separates black-bordered/tightly packed panels
 * that the white-gutter flood merged. Uniform-dark art is NOT split
 * (a line only counts when the neighboring bands are clearly lighter). Pure Kotlin.
 *
 * @param lineDarkFraction  Min. dark fraction along the line (across the region's span).
 * @param neighborMaxFraction  Max. dark fraction of the neighboring bands for the line to count as a boundary.
 * @param maxLineThickness  Max. thickness (px) of a line band.
 * @param minPanel  Min. sub-panel size (px) in the cut axis.
 * @param maxDepth  Recursion limit.
 */
object BorderLineSplit {

    fun split(
        dark: BooleanArray, width: Int, height: Int, box: PanelRect,
        lineDarkFraction: Double = 0.7,
        neighborMaxFraction: Double = 0.4,
        maxLineThickness: Int = 24,
        minPanel: Int = 30,
        maxDepth: Int = 8,
    ): List<PanelRect> {
        if (maxDepth <= 0) return listOf(box)
        val cut = bestCut(dark, width, height, box, lineDarkFraction, neighborMaxFraction, maxLineThickness, minPanel)
            ?: return listOf(box)
        val (a, b) = cut
        return split(dark, width, height, a, lineDarkFraction, neighborMaxFraction, maxLineThickness, minPanel, maxDepth - 1) +
            split(dark, width, height, b, lineDarkFraction, neighborMaxFraction, maxLineThickness, minPanel, maxDepth - 1)
    }

    /** Best cut (H or V) or null. Returns the two sub-boxes (without the line band). */
    private fun bestCut(
        dark: BooleanArray, width: Int, height: Int, box: PanelRect,
        lineDarkFraction: Double, neighborMaxFraction: Double, maxLineThickness: Int, minPanel: Int,
    ): Pair<PanelRect, PanelRect>? {
        val h = bestLine(box, minPanel, maxLineThickness, lineDarkFraction, neighborMaxFraction) { pos ->
            darkFractionRow(dark, width, height, box, pos)
        }
        val v = bestLine(box, minPanel, maxLineThickness, lineDarkFraction, neighborMaxFraction) { pos ->
            darkFractionCol(dark, width, height, box, pos)
        }
        // pick the stronger cut (higher dark fraction)
        val pickH = when {
            h == null -> false
            v == null -> true
            else -> h.second >= v.second
        }
        return when {
            pickH && h != null -> {
                val (start, _, end) = Triple(h.first, 0, h.third)
                val top = PanelRect(box.x, box.y, box.width, start - box.y)
                val bot = PanelRect(box.x, end, box.width, box.y + box.height - end)
                if (top.height >= minPanel && bot.height >= minPanel) top to bot else null
            }
            v != null -> {
                val start = v.first; val end = v.third
                val left = PanelRect(box.x, box.y, start - box.x, box.height)
                val right = PanelRect(end, box.y, box.x + box.width - end, box.height)
                if (left.width >= minPanel && right.width >= minPanel) left to right else null
            }
            else -> null
        }
    }

    /**
     * Finds the best internal line band along an axis. [fractionAt] gives the dark fraction
     * at position pos (row resp. column). Returns (bandStart, score, bandEndExclusive) or null.
     */
    private inline fun bestLine(
        box: PanelRect, minPanel: Int, maxLineThickness: Int,
        lineDarkFraction: Double, neighborMaxFraction: Double,
        axisLength: () -> Int = { 0 },
        fractionAt: (Int) -> Double,
    ): Triple<Int, Double, Int>? {
        // Axis length implicitly via box: for H = box.y..box.y+box.height, for V = box.x..box.x+box.width.
        // The caller passes the matching fractionAt; the bounds are determined generically here
        // via the minPanel margin. Since the axis cannot be derived from fractionAt, it is encapsulated
        // via the box in the caller -> here we use the interval [lo, hi).
        return null // replaced by axis-specific implementation below
    }

    // --- axis-specific helpers ---

    private fun darkFractionRow(dark: BooleanArray, width: Int, height: Int, box: PanelRect, y: Int): Double {
        if (y < 0 || y >= height) return 0.0
        var c = 0
        val x0 = box.x; val x1 = (box.x + box.width).coerceAtMost(width)
        for (x in x0 until x1) if (dark[y * width + x]) c++
        val span = (x1 - x0).coerceAtLeast(1)
        return c.toDouble() / span
    }

    private fun darkFractionCol(dark: BooleanArray, width: Int, height: Int, box: PanelRect, x: Int): Double {
        if (x < 0 || x >= width) return 0.0
        var c = 0
        val y0 = box.y; val y1 = (box.y + box.height).coerceAtMost(height)
        for (y in y0 until y1) if (dark[y * width + x]) c++
        val span = (y1 - y0).coerceAtLeast(1)
        return c.toDouble() / span
    }
}
```

> Implementation note: the generic `bestLine` above is a **placeholder** — instead implement two concrete functions `bestHLine(dark,width,height,box,...)` and `bestVLine(...)`, each of which:
> 1. iterates the interval of inner positions (`box.y+minPanel .. box.y+box.height-minPanel` resp. x-analog),
> 2. finds contiguous bands with `fraction >= lineDarkFraction` and thickness `<= maxLineThickness`,
> 3. checks that the positions immediately **before** and **after** the band have `fraction <= neighborMaxFraction` (lighter — i.e. a real boundary, not dark art),
> 4. returns the band with the highest mean dark fraction as (start, score, endExclusive), else null.
>
> The tests in Step 1 define the target behavior; implement `bestHLine`/`bestVLine` so all four tests turn green. Remove the placeholder `bestLine`.

- [ ] **Step 4: Run, expect PASS** (4 tests)

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.BorderLineSplitTest"`
If a test stays red: do NOT soften the tests — correct the algorithm (thresholds/band logic) until correct.

- [ ] **Step 5: Commit**

```bash
git add guided-view/src/main/kotlin/com/komgareader/guidedview/BorderLineSplit.kt guided-view/src/test/kotlin/com/komgareader/guidedview/BorderLineSplitTest.kt
git commit -m "feat(guided-view): BorderLineSplit (cut at axis-parallel frame lines)"
```

---

## Task 2: PanelDetector v2 — integrate split + bubble filter (test-driven)

**Files:**
- Modify: `guided-view/src/main/kotlin/com/komgareader/guidedview/PanelDetector.kt`
- Modify: `guided-view/src/test/kotlin/com/komgareader/guidedview/PanelDetectorTest.kt` (append tests)

`PanelDetector` already builds `background` (Otsu) and `flooded`; the dark mask is `!background[i]`. After `RegionLabeling` + min-area filter: replace each box that is page-wide/-high (e.g. width > 0.6*pageW AND height > 0.5*pageH, or very wide) via `BorderLineSplit.split(darkMask, pageW, pageH, box)`. Then bubble filter + contained merge, then reading order.

- [ ] **Step 1: Failing tests** appended to `PanelDetectorTest` (uses `SyntheticPage`):

```kotlin
    @Test
    fun `black-bordered 2x2 without white gutter yields 4 panels`() {
        // 1000x800: 2x2 panels, separated ONLY by dark frame lines (no white gutter)
        val px = IntArray(1000 * 800) { 0xFFFFFFFF.toInt() }
        fun vline(x: Int) { for (y in 0 until 800) for (dx in 0..5) px[y * 1000 + (x + dx)] = 0xFF101010.toInt() }
        fun hline(y: Int) { for (x in 0 until 1000) for (dy in 0..5) px[(y + dy) * 1000 + x] = 0xFF101010.toInt() }
        // outer frame + inner cross
        hline(10); hline(395); hline(784); vline(10); vline(495); vline(984)
        // some content in each field (mid gray), so fields are not "empty"
        for (q in 0..1) for (r in 0..1) {
            val ox = 60 + r * 485; val oy = 60 + q * 385
            for (y in oy until oy + 250) for (x in ox until ox + 350) px[y * 1000 + x] = 0xFF808080.toInt()
        }
        val page = com.komgareader.domain.render.RenderedPage(1000, 800, px)
        val out = PanelDetector().detect(page, ReadingDirection.LEFT_TO_RIGHT)
        assertEquals(4, out.size, "Expected 4 panels (frame split), got ${out.size}")
    }

    @Test
    fun `speech bubble is not counted as a separate panel`() {
        // One large panel with dark content + a small white island with "text" (dark dots)
        val panel = PanelRect(50, 50, 900, 700)
        val px = IntArray(1000 * 800) { 0xFFFFFFFF.toInt() }
        for (y in panel.y until panel.y + panel.height) for (x in panel.x until panel.x + panel.width)
            px[y * 1000 + x] = 0xFF303030.toInt() // dark panel content
        // white bubble
        for (y in 300 until 450) for (x in 400 until 600) px[y * 1000 + x] = 0xFFFFFFFF.toInt()
        // "text" in the bubble
        for (y in 360 until 380) for (x in 440 until 560) px[y * 1000 + x] = 0xFF101010.toInt()
        val page = com.komgareader.domain.render.RenderedPage(1000, 800, px)
        val out = PanelDetector().detect(page, ReadingDirection.LEFT_TO_RIGHT)
        assertEquals(1, out.size, "Bubble must not be its own panel, got ${out.size}")
    }
```

(The existing tests — clean 3×2 grid, full-bleed, blank, single panel, dirty gutter, Otsu gray — must stay green.)

- [ ] **Step 2: Run, expect FAIL** (new tests red)

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.PanelDetectorTest"`

- [ ] **Step 3: Extend PanelDetector**

In `detect()` after the min-area filter (`filtered`):

```kotlin
val darkMask = BooleanArray(background.size) { !background[it] }
val splitPageW = page.width; val splitPageH = page.height
val expanded = filtered.flatMap { box ->
    val wide = box.width > splitPageW * 0.6 && box.height > splitPageH * 0.5
    val bandlike = box.width > splitPageW * 0.85 || box.height > splitPageH * 0.85
    if (wide || bandlike)
        BorderLineSplit.split(darkMask, splitPageW, splitPageH, box)
    else listOf(box)
}
val minArea2 = page.width.toLong() * page.height * minPanelAreaFraction
val sized = expanded.filter { it.width.toLong() * it.height >= minArea2 }
val deBubbled = dropContainedSmall(sized, page.width, page.height)
val merged = dropContained(deBubbled)
return ReadingOrder.sort(merged, direction)
```

Add the bubble filter `dropContainedSmall` (discards small boxes fully contained in a larger one — speech bubbles):

```kotlin
/** Discards small boxes (< [smallAreaFraction] of page area) that lie fully inside a larger one (speech bubbles). */
private fun dropContainedSmall(
    boxes: List<PanelRect>, pageW: Int, pageH: Int, smallAreaFraction: Double = 0.06,
): List<PanelRect> {
    val pageArea = pageW.toLong() * pageH
    return boxes.filterNot { b ->
        val small = b.width.toLong() * b.height < pageArea * smallAreaFraction
        small && boxes.any { o ->
            o !== b && o.width.toLong() * o.height > b.width.toLong() * b.height &&
                b.x >= o.x && b.y >= o.y && b.x + b.width <= o.x + o.width && b.y + b.height <= o.y + o.height
        }
    }
}
```

> Constants (0.6/0.5/0.85, 0.06) are starting values; re-tune in Task 3 (300 validation) if over-/under-segmented.

- [ ] **Step 4: Run, expect PASS** (all PanelDetectorTest green, incl. 2 new + existing)

Run: `./gradlew :guided-view:test`
Expected: BUILD SUCCESSFUL (all guided-view tests). If existing tests break → adjust split/filter thresholds so clean grids/full-bleed/single-panel stay correct (do not soften any test).

- [ ] **Step 5: Commit**

```bash
git add guided-view/src/main/kotlin/com/komgareader/guidedview/PanelDetector.kt guided-view/src/test/kotlin/com/komgareader/guidedview/PanelDetectorTest.kt
git commit -m "feat(guided-view): PanelDetector v2 — frame-line split + bubble filter"
```

---

## Task 3: 300-page validation + tuning + skill (before/after)

**Files:** no production change except possibly threshold tuning in `BorderLineSplit`/`PanelDetector`; `.claude/skills/komga-guided-comic-reader/SKILL.md`.

- [ ] **Step 1: Run the harness against the 300 sample** (corpus already in `guided-view/realpages/sample300/`):

```bash
sed -i 's/@Disabled("Manual harness — activate locally")//' guided-view/src/test/kotlin/com/komgareader/guidedview/RealPageHarness.kt
./gradlew :guided-view:test --tests "com.komgareader.guidedview.RealPageHarness" --rerun-tasks -i > /tmp/v2.out 2>&1
git checkout guided-view/src/test/kotlin/com/komgareader/guidedview/RealPageHarness.kt
grep -oE ': [0-9]+ Panels' /tmp/v2.out | grep -oE '[0-9]+' | sort -n | uniq -c
```
Compare the distribution with the baseline (41 % fallback, outliers 24). **Goal:** fallback share clearly reduced on real multi-panel pages, no more 20+ outliers.

- [ ] **Step 2: Inspect overlays** (sample, incl. black-bordered + bubble pages) — overlays in `guided-view/realpages/_out/`. Check ~10 pages via the read tool: boxes plausibly on panels, no bubble box, no more horizontal bands. On a systematic problem → re-tune thresholds in `BorderLineSplit`/`dropContainedSmall`, rerun Task 2.

- [ ] **Step 3: Update the skill** — in `.claude/skills/komga-guided-comic-reader/SKILL.md`, extend the detector paragraph with the **frame-line split stage** (black-bordered panels) and the **bubble filter** (small contained box = not a panel).

- [ ] **Step 4: Full verification**

```bash
./gradlew :guided-view:test :domain:test :app:assembleDebug
```
Expected: BUILD SUCCESSFUL, all unit tests green.

- [ ] **Step 5: Commit**

```bash
git add .claude/skills/komga-guided-comic-reader/SKILL.md guided-view/src/main/kotlin/com/komgareader/guidedview/
git commit -m "test+docs(guided-view): 300-page validation v2, skill update, threshold tuning"
```

---

## Afterwards (outside this plan, controller-driven)

- On-device test (emulator: test Komga + COMIC shelf): comic via Browse → panel tap → zoom screenshot.
- Merge to master (integrate eink-color-filter + settings master-detail, color filter on comic pages).
