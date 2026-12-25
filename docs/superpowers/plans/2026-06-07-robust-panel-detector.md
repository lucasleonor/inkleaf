# Robuster panel detector — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the XY-cut `PanelDetector` with a robust flood-fill + connected-components detector (Otsu) that reliably segments real comic pages; plus a degenerate guard (never zoom to ~full page) and a letterbox tap/zoom fix.

**Architecture:** Pure-Kotlin pipeline in `guided-view` of small, individually host-testable units: binarization (Otsu) → edge-seed gutter flood-fill → connected-component bounding boxes → filter/merge → reading order. The interface `PanelDetector.detect(page, dir): List<PanelRect>` stays stable. Key idea: the white gutter network is connected to the page border; flooding from the border separates panels even when art bulges into a gutter (XY-cut needed fully clean gutters). Integration fixes in the `app` module (VM guard, screen letterbox).

**Tech Stack:** Kotlin (pure JVM in `guided-view`, JUnit5 + kotlin.test), Jetpack Compose (app), `domain.render.RenderedPage`.

**Authoritative:** `docs/superpowers/specs/2026-06-07-robust-panel-detector-design.md`, skill `komga-guided-comic-reader`. Working directory: this worktree (`feat/guided-comic-reader`). All `git` commands from here.

**Existing, unchanged types** (`guided-view/.../Panel.kt`): `data class PanelRect(val x:Int, val y:Int, val width:Int, val height:Int)` with `centerX`/`centerY`; `enum class ReadingDirection { LEFT_TO_RIGHT, RIGHT_TO_LEFT }`. `RenderedPage(width:Int, height:Int, pixels:IntArray)` (ARGB) from `domain`.

---

## File overview

**New (`guided-view/src/main/kotlin/com/komgareader/guidedview/`):**
- `ImageBinarization.kt` — luminance + Otsu threshold + background mask.
- `GutterFill.kt` — edge-seed flood fill of the background/gutter network.
- `RegionLabeling.kt` — Connected components over the non-flooded → bounding boxes.
 - `ReadingOrder.kt` — boxes → reading order (row bands, LTR/RTL).

**New (Test):**
- `guided-view/src/test/.../SyntheticPage.kt` — test helper: builds `RenderedPage` from panel specs.
- `guided-view/src/test/.../ImageBinarizationTest.kt`, `GutterFillTest.kt`, `RegionLabelingTest.kt`, `ReadingOrderTest.kt`, new `PanelDetectorTest.kt`.
- `guided-view/src/test/.../RealPageHarness.kt` — gitignored harness against real pages (manual).

**Replace/modify:**
- `guided-view/.../PanelDetector.kt` — replace XY-cut internals completely, interface unchanged.
 - `guided-view/.../PanelGeometry.kt` — add `maxAreaFraction` + `fitScale`.
- `app/.../ui/reader/ComicReaderViewModel.kt` — degenerate guard.
- `app/.../ui/reader/ComicReaderScreen.kt` — letterbox tap + transformOrigin + fitScale.
- `.gitignore` (Repo-Root) — `guided-view/realpages/`.
- `.claude/skills/komga-guided-comic-reader/SKILL.md` — Detektion + Guard + Letterbox update.

---

## Task 1: ImageBinarization (Otsu) — pure, test-driven

**Files:**
- Create: `guided-view/src/main/kotlin/com/komgareader/guidedview/ImageBinarization.kt`
- Test: `guided-view/src/test/kotlin/com/komgareader/guidedview/ImageBinarizationTest.kt`

- [ ] **Step 1: Failing test**

```kotlin
package com.komgareader.guidedview

import com.komgareader.domain.render.RenderedPage
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ImageBinarizationTest {
    private fun page(vararg lum: Int): RenderedPage {
        val px = IntArray(lum.size) { val v = lum[it]; (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
        return RenderedPage(lum.size, 1, px)
    }

    @Test
    fun `luminance from ARGB`() {
        assertEquals(0, ImageBinarization.luminance(0xFF000000.toInt()))
        assertEquals(255, ImageBinarization.luminance(0xFFFFFFFF.toInt()))
    }

    @Test
    fun `Otsu separates zwei clear separate Populationen`() {
         // half dark (10), half bright (240) -> threshold in between
        val p = page(10, 10, 10, 10, 240, 240, 240, 240)
        val t = ImageBinarization.otsuThreshold(p)
        assertTrue(t in 11..239, "threshold was $t")
    }

    @Test
    fun `backgroundMask marks bright pixels as background`() {
        val p = page(10, 240)
        val mask = ImageBinarization.backgroundMask(p, threshold = 128)
        assertEquals(false, mask[0]) // dark = foreground
        assertEquals(true, mask[1])  // light = background
    }
}
```

- [ ] **Step 2: Run, expect FAIL**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.ImageBinarizationTest"`
Expected: FAIL — `ImageBinarization` unresolved.

- [ ] **Step 3: Implement**

```kotlin
package com.komgareader.guidedview

import com.komgareader.domain.render.RenderedPage

/** Binarization of a page: luminance + adaptive Otsu threshold → background mask. Pure Kotlin. */
object ImageBinarization {

    /** Perceived brightness 0..255 from an ARGB pixel (Rec. 601). */
    fun luminance(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    /** Otsu threshold: maximizes inter-class variance over the luminance histogram. */
    fun otsuThreshold(page: RenderedPage): Int {
        val hist = IntArray(256)
        for (p in page.pixels) hist[luminance(p)]++
        val total = page.pixels.size
        if (total == 0) return 127
        var sumAll = 0.0
        for (t in 0..255) sumAll += t.toDouble() * hist[t]
        var sumB = 0.0
        var wB = 0
        var maxVar = -1.0
        var threshold = 127
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t.toDouble() * hist[t]
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > maxVar) { maxVar = between; threshold = t }
        }
        return threshold
    }

    /** true = background (luminance > [threshold]). */
    fun backgroundMask(page: RenderedPage, threshold: Int): BooleanArray =
        BooleanArray(page.pixels.size) { luminance(page.pixels[it]) > threshold }
}
```

- [ ] **Step 4: Run, expect PASS**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.ImageBinarizationTest"`
Expected: PASS (3 Tests).

- [ ] **Step 5: Commit**

```bash
git add guided-view/src/main/kotlin/com/komgareader/guidedview/ImageBinarization.kt guided-view/src/test/kotlin/com/komgareader/guidedview/ImageBinarizationTest.kt
git commit -m "feat(guided-view): ImageBinarization (luminance + Otsu + background mask)"
```

---

## Task 2: GutterFill (edge seed flood) — pure, test-driven

**Files:**
- Create: `guided-view/src/main/kotlin/com/komgareader/guidedview/GutterFill.kt`
- Test: `guided-view/src/test/kotlin/com/komgareader/guidedview/GutterFillTest.kt`

- [ ] **Step 1: Failing test**

```kotlin
package com.komgareader.guidedview

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GutterFillTest {
    // helper construction of a mask: true=background. 'b'=bg, '#'=foreground.
    private fun mask(vararg rows: String): Triple<BooleanArray, Int, Int> {
        val h = rows.size; val w = rows[0].length
        val m = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) m[y * w + x] = rows[y][x] == 'b'
        return Triple(m, w, h)
    }

    @Test
    fun `edge background is flooded, enclosed island is not`() {
         // 5x5: outside bg, in the middle a foreground ring with a bg island inside
        val (m, w, h) = mask(
            "bbbbb",
            "b###b",
            "b#b#b",
            "b###b",
            "bbbbb",
        )
        val flooded = GutterFill.floodFromEdges(m, w, h)
        assertTrue(flooded[0])                 // corner (edge) flooded
        assertFalse(flooded[2 * w + 2])        // bg island (2,2) NOT flooded (enclosed)
        assertFalse(flooded[1 * w + 1])        // foreground never flooded
    }

    @Test
    fun `full-bleed at the edge is not flooded`() {
        // left column is foreground (panel bleeds to the edge) -> no seed there
        val (m, w, h) = mask(
            "#bbb",
            "#bbb",
        )
        val flooded = GutterFill.floodFromEdges(m, w, h)
        assertFalse(flooded[0])      // (0,0) foreground, no seed
        assertTrue(flooded[1])       // (1,0) bg reachable from the right/top edge
    }
}
```

- [ ] **Step 2: Run, expect FAIL**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.GutterFillTest"`
Expected: FAIL — `GutterFill` unresolved.

- [ ] **Step 3: Implement**

```kotlin
package com.komgareader.guidedview

/**
 * Floods the background (gutter/margin) grid reachable from the page edge.
 * ONLY light edge pixels are seeded — dark edges (full-bleed panels) stay unflooded.
 * 4-connectivity. Pure Kotlin.
 */
object GutterFill {

    fun floodFromEdges(background: BooleanArray, width: Int, height: Int): BooleanArray {
        val flooded = BooleanArray(background.size)
        val stack = ArrayDeque<Int>()

        fun push(i: Int) {
            if (background[i] && !flooded[i]) { flooded[i] = true; stack.addLast(i) }
        }

        for (x in 0 until width) {
            push(x)                          // top edge
            push((height - 1) * width + x)   // bottom edge
        }
        for (y in 0 until height) {
            push(y * width)                  // left edge
            push(y * width + (width - 1))    // right edge
        }

        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            val x = i % width
            val y = i / width
            if (x > 0) push(i - 1)
            if (x < width - 1) push(i + 1)
            if (y > 0) push(i - width)
            if (y < height - 1) push(i + width)
        }
        return flooded
    }
}
```

- [ ] **Step 4: Run, expect PASS**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.GutterFillTest"`
Expected: PASS (2 Tests).

- [ ] **Step 5: Commit**

```bash
git add guided-view/src/main/kotlin/com/komgareader/guidedview/GutterFill.kt guided-view/src/test/kotlin/com/komgareader/guidedview/GutterFillTest.kt
git commit -m "feat(guided-view): GutterFill (edge-seed flood of the gutter network)"
```

---

## Task 3: RegionLabeling (Connected-Components) — pure, test-driven

**Files:**
- Create: `guided-view/src/main/kotlin/com/komgareader/guidedview/RegionLabeling.kt`
- Test: `guided-view/src/test/kotlin/com/komgareader/guidedview/RegionLabelingTest.kt`

- [ ] **Step 1: Failing test**

```kotlin
package com.komgareader.guidedview

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class RegionLabelingTest {
    private fun mask(vararg rows: String): Triple<BooleanArray, Int, Int> {
        val h = rows.size; val w = rows[0].length
        val m = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) m[y * w + x] = rows[y][x] == 'b'
        return Triple(m, w, h)
    }

    @Test
    fun `two non-flooded regions yield two boxes`() {
         // flooded='b'; two # blocks left/right, separated by a bg column
        val (flooded, w, h) = mask(
            "##b##",
            "##b##",
        )
        val boxes = RegionLabeling.labelRegions(flooded, w, h)
        assertEquals(2, boxes.size)
        val sorted = boxes.sortedBy { it.x }
        assertEquals(PanelRect(0, 0, 2, 2), sorted[0])
        assertEquals(PanelRect(3, 0, 2, 2), sorted[1])
    }

    @Test
    fun `fully flooded yields no box`() {
        val (flooded, w, h) = mask("bbb", "bbb")
        assertEquals(0, RegionLabeling.labelRegions(flooded, w, h).size)
    }
}
```

- [ ] **Step 2: Run, expect FAIL**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.RegionLabelingTest"`
Expected: FAIL — `RegionLabeling` unresolved.

- [ ] **Step 3: Implement**

```kotlin
package com.komgareader.guidedview

/**
 * Labels connected NOT-flooded regions (= panels enclosed by gutters)
 * via 8-connectivity BFS and returns their bounding boxes. Pure Kotlin.
 */
object RegionLabeling {

    fun labelRegions(flooded: BooleanArray, width: Int, height: Int): List<PanelRect> {
        val visited = BooleanArray(flooded.size)
        val boxes = mutableListOf<PanelRect>()
        val stack = ArrayDeque<Int>()

        for (start in flooded.indices) {
            if (flooded[start] || visited[start]) continue
            visited[start] = true
            stack.addLast(start)
            var minX = Int.MAX_VALUE; var minY = Int.MAX_VALUE
            var maxX = Int.MIN_VALUE; var maxY = Int.MIN_VALUE
            while (stack.isNotEmpty()) {
                val i = stack.removeLast()
                val x = i % width; val y = i / width
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
                var dy = -1
                while (dy <= 1) {
                    var dx = -1
                    while (dx <= 1) {
                        if (!(dx == 0 && dy == 0)) {
                            val nx = x + dx; val ny = y + dy
                            if (nx in 0 until width && ny in 0 until height) {
                                val ni = ny * width + nx
                                if (!flooded[ni] && !visited[ni]) { visited[ni] = true; stack.addLast(ni) }
                            }
                        }
                        dx++
                    }
                    dy++
                }
            }
            boxes.add(PanelRect(minX, minY, maxX - minX + 1, maxY - minY + 1))
        }
        return boxes
    }
}
```

- [ ] **Step 4: Run, expect PASS**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.RegionLabelingTest"`
Expected: PASS (2 Tests).

- [ ] **Step 5: Commit**

```bash
git add guided-view/src/main/kotlin/com/komgareader/guidedview/RegionLabeling.kt guided-view/src/test/kotlin/com/komgareader/guidedview/RegionLabelingTest.kt
git commit -m "feat(guided-view): RegionLabeling (connected-component bounding boxes)"
```

---

## Task 4: ReadingOrder (row bands, LTR/RTL) — pure, test-driven

**Files:**
- Create: `guided-view/src/main/kotlin/com/komgareader/guidedview/ReadingOrder.kt`
- Test: `guided-view/src/test/kotlin/com/komgareader/guidedview/ReadingOrderTest.kt`

- [ ] **Step 1: Failing test**

```kotlin
package com.komgareader.guidedview

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class ReadingOrderTest {
    // 2x2-Raster: TL, TR (top row y=0), BL, BR (bottom row y=100)
    private val tl = PanelRect(0, 0, 40, 40)
    private val tr = PanelRect(60, 0, 40, 40)
    private val bl = PanelRect(0, 100, 40, 40)
    private val br = PanelRect(60, 100, 40, 40)

    @Test
    fun `LTR reads line by line left to right, top to bottom`() {
        val out = ReadingOrder.sort(listOf(br, tr, bl, tl), ReadingDirection.LEFT_TO_RIGHT)
        assertEquals(listOf(tl, tr, bl, br), out)
    }

    @Test
    fun `RTL reads each line right to left`() {
        val out = ReadingOrder.sort(listOf(tl, tr, bl, br), ReadingDirection.RIGHT_TO_LEFT)
        assertEquals(listOf(tr, tl, br, bl), out)
    }

    @Test
    fun `empty list stays empty`() {
        assertEquals(emptyList(), ReadingOrder.sort(emptyList(), ReadingDirection.LEFT_TO_RIGHT))
    }
}
```

- [ ] **Step 2: Run, expect FAIL**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.ReadingOrderTest"`
Expected: FAIL — `ReadingOrder` unresolved.

- [ ] **Step 3: Implement**

```kotlin
package com.komgareader.guidedview

/**
 * Sorts panel boxes into reading order: group into row bands (vertical overlap
 * with the current band), bands top→bottom, per band left→right (LTR) resp. right→left (RTL).
 */
object ReadingOrder {

    fun sort(boxes: List<PanelRect>, direction: ReadingDirection): List<PanelRect> {
        if (boxes.isEmpty()) return boxes
        val byTop = boxes.sortedBy { it.y }
        val rows = mutableListOf<MutableList<PanelRect>>()
        for (b in byTop) {
            val row = rows.lastOrNull()
            if (row != null && overlapsRow(row, b)) row.add(b) else rows.add(mutableListOf(b))
        }
        return rows.flatMap { row ->
            val ltr = row.sortedBy { it.x }
            if (direction == ReadingDirection.RIGHT_TO_LEFT) ltr.reversed() else ltr
        }
    }

     /** true if [b] overlaps the previous band vertically enough (same row). */
    private fun overlapsRow(row: List<PanelRect>, b: PanelRect): Boolean {
        val top = row.minOf { it.y }
        val bottom = row.maxOf { it.y + it.height }
        val overlap = minOf(bottom, b.y + b.height) - maxOf(top, b.y)
        return overlap > b.height / 2
    }
}
```

- [ ] **Step 4: Run, expect PASS**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.ReadingOrderTest"`
Expected: PASS (3 Tests).

- [ ] **Step 5: Commit**

```bash
git add guided-view/src/main/kotlin/com/komgareader/guidedview/ReadingOrder.kt guided-view/src/test/kotlin/com/komgareader/guidedview/ReadingOrderTest.kt
git commit -m "feat(guided-view): ReadingOrder (row bands, LTR/RTL)"
```

---

## Task 5: New PanelDetector + synthetic page generator — test-driven

Replaces the XY-cut internals. Orchestrates the pipeline + CC refinement (min-area filter, merge contained boxes).

**Files:**
- Modify (completely replace): `guided-view/src/main/kotlin/com/komgareader/guidedview/PanelDetector.kt`
- Create: `guided-view/src/test/kotlin/com/komgareader/guidedview/SyntheticPage.kt`
- Replace: `guided-view/src/test/kotlin/com/komgareader/guidedview/PanelDetectorTest.kt`

- [ ] **Step 1: Test helper (synthetic page generator)**

`SyntheticPage.kt`:

```kotlin
package com.komgareader.guidedview

import com.komgareader.domain.render.RenderedPage

/** Builds synthetic comic pages as RenderedPage for detector tests. */
object SyntheticPage {
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF101010.toInt()

    /**
      * White page [w]x[h]; every rect in [panels] is filled dark (panel content).
      * [holes] are filled white again afterwards (e.g. speech-bubble islands).
     */
    fun of(w: Int, h: Int, panels: List<PanelRect>, holes: List<PanelRect> = emptyList()): RenderedPage {
        val px = IntArray(w * h) { WHITE }
        fun fill(r: PanelRect, color: Int) {
            for (y in r.y until r.y + r.height) for (x in r.x until r.x + r.width) {
                if (x in 0 until w && y in 0 until h) px[y * w + x] = color
            }
        }
        panels.forEach { fill(it, BLACK) }
        holes.forEach { fill(it, WHITE) }
        return RenderedPage(w, h, px)
    }
}
```

- [ ] **Step 2: Failing tests** — `PanelDetectorTest.kt` (replaces the old file completely)

```kotlin
package com.komgareader.guidedview

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PanelDetectorTest {
    private val det = PanelDetector()

    @Test
    fun `clean 3x2 grid yields 6 panels in LTR order`() {
        // 1000x800, 20px Gutter, 6 Panels (3 columns x 2 Reihen)
        val panels = mutableListOf<PanelRect>()
        val pw = 300; val ph = 370; val gx = 20; val gy = 20; val m = 20
        for (row in 0..1) for (col in 0..2) {
            panels.add(PanelRect(m + col * (pw + gx), m + row * (ph + gy), pw, ph))
        }
        val page = SyntheticPage.of(1000, 800, panels)
        val out = det.detect(page, ReadingDirection.LEFT_TO_RIGHT)
        assertEquals(6, out.size, "expected 6 panels, was ${out.size}")
        // order: top-left first, then to the right
        assertTrue(out[0].x < out[1].x && out[1].x < out[2].x)
        assertTrue(out[0].y < out[3].y) // first row before second
    }

    @Test
    fun `speech bubble in a panel stays one panel`() {
        val panel = PanelRect(50, 50, 900, 700)
         val bubble = PanelRect(400, 300, 200, 150) // white island
        val page = SyntheticPage.of(1000, 800, listOf(panel), holes = listOf(bubble))
        val out = det.detect(page, ReadingDirection.LEFT_TO_RIGHT)
        assertEquals(1, out.size)
    }

    @Test
    fun `full-bleed up to the edge is preserved`() {
        // panel bleeds to the left/top/bottom edge (x=0), a second panel to its right
        val left = PanelRect(0, 0, 460, 800)
        val right = PanelRect(500, 20, 480, 760)
        val page = SyntheticPage.of(1000, 800, listOf(left, right))
        val out = det.detect(page, ReadingDirection.LEFT_TO_RIGHT)
        assertEquals(2, out.size)
    }

    @Test
    fun `blank page yields no panels`() {
        val page = SyntheticPage.of(1000, 800, emptyList())
        assertEquals(0, det.detect(page, ReadingDirection.LEFT_TO_RIGHT).size)
    }

    @Test
    fun `single full-page panel yields exactly one panel`() {
        val page = SyntheticPage.of(1000, 800, listOf(PanelRect(20, 20, 960, 760)))
        assertEquals(1, det.detect(page, ReadingDirection.LEFT_TO_RIGHT).size)
    }

    @Test
    fun `mini blob below min area is discarded`() {
        val panel = PanelRect(40, 40, 900, 700)
         val speck = PanelRect(10, 10, 8, 8) // ~0.0001 area
        val page = SyntheticPage.of(1000, 800, listOf(panel, speck))
        assertEquals(1, det.detect(page, ReadingDirection.LEFT_TO_RIGHT).size)
    }
}
```

- [ ] **Step 3: Run, expect FAIL** (old XY-cut behavior/signature)

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.PanelDetectorTest"`
Expected: FAIL/compile error (old `PanelDetector` constructor parameters, different behavior).

- [ ] **Step 4: PanelDetector completely replace**

`PanelDetector.kt` (gesamter Dateiinhalt):

```kotlin
package com.komgareader.guidedview

import com.komgareader.domain.render.RenderedPage

/**
 * Erkennt Panels via Hybrid flood fill + Connected-Components (pure Kotlin, host-testable):
 * Otsu binarization → edge seed gutter flood → Component-bounding boxes → Filter/Merge →
 * reading order. The white gutter network is connected to the page border, so the
 * flooding separates panels even when art protrudes into the gutter (unlike the earlier XY-cut).
 *
 * @param minPanelAreaFraction  boxes smaller than this share of the page area are discarded.
 * @param containmentFraction   a box counts as "contained" when this fraction of its area lies inside a larger one.
 */
class PanelDetector(
    private val minPanelAreaFraction: Double = 0.01,
    private val containmentFraction: Double = 0.8,
) {

    fun detect(page: RenderedPage, direction: ReadingDirection): List<PanelRect> {
        if (page.width <= 0 || page.height <= 0 || page.pixels.isEmpty()) return emptyList()
        val threshold = ImageBinarization.otsuThreshold(page)
        val background = ImageBinarization.backgroundMask(page, threshold)
        val flooded = GutterFill.floodFromEdges(background, page.width, page.height)
        val regions = RegionLabeling.labelRegions(flooded, page.width, page.height)

        val minArea = page.width.toLong() * page.height * minPanelAreaFraction
        val filtered = regions.filter { it.width.toLong() * it.height >= minArea }
        val merged = dropContained(filtered)
        return ReadingOrder.sort(merged, direction)
    }

     /** Removes boxes that lie [containmentFraction] inside another (larger) one. */
    private fun dropContained(boxes: List<PanelRect>): List<PanelRect> {
        val bySize = boxes.sortedByDescending { it.width.toLong() * it.height }
        val kept = mutableListOf<PanelRect>()
        for (b in bySize) {
            val area = b.width.toLong() * b.height
            val contained = kept.any { k ->
                val ix = maxOf(b.x, k.x); val iy = maxOf(b.y, k.y)
                val ax = minOf(b.x + b.width, k.x + k.width); val ay = minOf(b.y + b.height, k.y + k.height)
                val iw = ax - ix; val ih = ay - iy
                if (iw <= 0 || ih <= 0) false
                else iw.toLong() * ih >= area * containmentFraction
            }
            if (!contained) kept.add(b)
        }
        return kept
    }
}
```

- [ ] **Step 5: Run, expect PASS**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.PanelDetectorTest"`
Expected: PASS (6 tests). If the 3×2 grid does not yield exactly 6: check that the generator gutter (20px) is > 0 and pure white — the flood must get through. Min-area 0.01 not too high.

- [ ] **Step 6: Old-Test `PanelDetectorE2ETest` adapt**

`guided-view/src/test/kotlin/com/komgareader/guidedview/PanelDetectorE2ETest.kt` still exists and uses the old API/expectations (XY-cut, old constructor params like `darkThreshold`). Read the file: if it only uses synthetic clear-cut cases (clean gutters), rewrite the tests to the new `SyntheticPage` generator + new API (behavior: same panel count/order on clean pages). If it only references removed XY-cut behavior without added value (confidence/communication), delete the file. Afterwards:

Run: `./gradlew :guided-view:test`
Expected: BUILD SUCCESSFUL (GuidedNavigator/PanelGeometry/new units + adjusted E2E test green).

- [ ] **Step 7: Commit**

```bash
git add guided-view/src/main/kotlin/com/komgareader/guidedview/PanelDetector.kt guided-view/src/test/kotlin/com/komgareader/guidedview/PanelDetector*.kt guided-view/src/test/kotlin/com/komgareader/guidedview/SyntheticPage.kt
git commit -m "feat(guided-view): PanelDetector new (flood-fill + CC), XY-cut replaced"
```

---

## Task 6: PanelGeometry extend (maxAreaFraction + fitScale) — pure, test-driven

**Files:**
- Modify: `guided-view/src/main/kotlin/com/komgareader/guidedview/PanelGeometry.kt`
- Test: `guided-view/src/test/kotlin/com/komgareader/guidedview/PanelGeometryTest.kt` (extend)

- [ ] **Step 1: Append failing tests** (to the existing `PanelGeometryTest` class)

```kotlin
    @Test
    fun `maxAreaFraction returns the largest area share`() {
        val a = NormRect(0f, 0f, 0.3f, 0.4f)      // 0.12
        val b = NormRect(0.5f, 0.5f, 0.4f, 0.5f)  // 0.20
        assertTrue(kotlin.math.abs(PanelGeometry.maxAreaFraction(listOf(a, b)) - 0.20f) < 1e-4f)
        assertEquals(0f, PanelGeometry.maxAreaFraction(emptyList()))
    }

    @Test
    fun `fitScale fills the panel in the viewport with margin`() {
         // image content 1000x1500 in viewport 1000x1500 (no letterbox), panel half the height
        val panel = NormRect(0f, 0f, 0.5f, 0.5f)
        val s = PanelGeometry.fitScale(panel, contentW = 1000f, contentH = 1500f, viewportW = 1000f, viewportH = 1500f, marginFraction = 0.05f)
         // height is limiting: (1-0.1)/0.5 = 1.8
        assertTrue(kotlin.math.abs(s - 1.8f) < 1e-3f, "was $s")
    }

    @Test
    fun `fitScale accounts for letterbox (narrower content rect)`() {
        // content only 800 wide in a 1000 viewport (letterbox), panel full width
        val panel = NormRect(0f, 0f, 1.0f, 0.25f)
        val s = PanelGeometry.fitScale(panel, contentW = 800f, contentH = 1500f, viewportW = 1000f, viewportH = 1500f, marginFraction = 0f)
         // width is limiting: viewportW/(wN*contentW)=1000/800=1.25; height: 1500/(0.25*1500)=4 -> min=1.25
        assertTrue(kotlin.math.abs(s - 1.25f) < 1e-3f, "was $s")
    }
```

- [ ] **Step 2: Run, expect FAIL**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.PanelGeometryTest"`
Expected: FAIL — `maxAreaFraction`/`fitScale` unresolved.

- [ ] **Step 3: Add to `PanelGeometry` (object)**

```kotlin
     /** Largest normalized area share (w*h) among the panels; 0 when empty. */
    fun maxAreaFraction(panels: List<NormRect>): Float =
        panels.maxOfOrNull { it.width * it.height } ?: 0f

    /**
      * Scale factor by which [panel] (image-normalized) fills the screen in the viewport,
      * taking into account the content rect shown with ContentScale.Fit
     * ([contentW]x[contentH]) within the viewport ([viewportW]x[viewportH]). Pivot = panel center.
     */
    fun fitScale(
        panel: NormRect,
        contentW: Float, contentH: Float,
        viewportW: Float, viewportH: Float,
        marginFraction: Float,
    ): Float {
        val panelW = (panel.width * contentW).coerceAtLeast(1f)
        val panelH = (panel.height * contentH).coerceAtLeast(1f)
        val sx = viewportW / panelW
        val sy = viewportH / panelH
        return (1f - 2f * marginFraction) * minOf(sx, sy)
    }
```

- [ ] **Step 4: Run, expect PASS**

Run: `./gradlew :guided-view:test --tests "com.komgareader.guidedview.PanelGeometryTest"`
Expected: PASS (existing 4 + 3 new).

- [ ] **Step 5: Commit**

```bash
git add guided-view/src/main/kotlin/com/komgareader/guidedview/PanelGeometry.kt guided-view/src/test/kotlin/com/komgareader/guidedview/PanelGeometryTest.kt
git commit -m "feat(guided-view): PanelGeometry.maxAreaFraction + fitScale (letterbox-aware)"
```

---

## Task 7: degenerate guard in the ComicReaderViewModel

A page with <2 panels OR one panel >85 % area is treated as a full-page fallback (no zoom units → tap pages/opens chrome instead of "zooming to the whole page").

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderViewModel.kt` (method `loadPanels`/`ensurePanels`)

- [ ] **Step 1: `loadPanels` adapt**

Change the block that sets `panelCache`/`unitsPerPage` so that degenerate panel sets are discarded. In `loadPanels` (after `val norms = det.panels.map { ... }`):

```kotlin
val usable = if (norms.size < 2 || PanelGeometry.maxAreaFraction(norms) > 0.85f) emptyList() else norms
panelCache[page] = usable
unitsPerPage[page] = if (usable.isEmpty()) 1 else usable.size
return usable
```

(Ensure the import: `import com.komgareader.guidedview.PanelGeometry` — should be present.)

Thus `currentPanels` is empty on degenerate pages → `onPageTap` if into the fallback branch (thirds tap zones / chrome), and `step()` never zooms into a ~full-page panel.

- [ ] **Step 2: Build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderViewModel.kt
git commit -m "fix(app): degenerate guard — never zoom to a ~full-page panel"
```

---

## Task 8: letterbox fix in the ComicReaderScreen

Compute tap normalization + `transformOrigin` + zoom scale against the actually displayed image rect (Fit letterbox). Image aspect from the current page (`pageWidth/pageHeight` of the detection); while unknown, use the viewport aspect as an approximation.

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderViewModel.kt` (Aspekt in State expose)
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderScreen.kt`

- [ ] **Step 1: Aspekt in the VM-State expose**

Add a field to `ComicUiState`:

```kotlin
data class ComicUiState(
    val guidedEnabled: Boolean = true,
    val zoomed: Boolean = false,
    val position: GuidedPosition = GuidedPosition(0, 0),
    val currentPanels: List<NormRect> = emptyList(),
    val chromeVisible: Boolean = false,
     /** Aspect ratio (width/height) of the current page; 0 = unknown. */
    val pageAspect: Float = 0f,
)
```

Carry the aspect ratio in `loadPanels`: after detection, if `det.pageWidth>0 && det.pageHeight>0` and the page is the current one, additionally update `_uiState` with `pageAspect = det.pageWidth.toFloat()/det.pageHeight`. Concretely, when updating the state in `loadPanels` (and in the `ensurePanels` update), also set `pageAspect` when `position.page == page`.

Example (in the `ensurePanels` callback and everywhere `currentPanels` is set for the current page):

```kotlin
if (_uiState.value.position.page == page) {
    _uiState.value = _uiState.value.copy(
        currentPanels = usable,
        pageAspect = if (det.pageWidth > 0 && det.pageHeight > 0) det.pageWidth.toFloat() / det.pageHeight else _uiState.value.pageAspect,
    )
}
```
(To make `det` available here, compute the aspect ratio inside `loadPanels` and return it, or set it directly there. Simplest variant: `loadPanels` sets `pageAspect` itself, since it has `det`.)

- [ ] **Step 2: Screen — content rect + correct tap/zoom**

In `ComicReaderScreen`, replace the `graphicsLayer` and tap logic. Helper computation in the composable (with `BoxWithConstraints` for viewport dimensions):

Replace the outer `Box(...)` with `BoxWithConstraints(...)`, get `val vw = constraints.maxWidth.toFloat(); val vh = constraints.maxHeight.toFloat()`, and compute the content rect:

```kotlin
val aspect = if (state.pageAspect > 0f) state.pageAspect else vw / vh
// ContentScale.Fit: content fills the limiting dimension, centered
val contentW: Float; val contentH: Float
if (aspect < vw / vh) { contentH = vh; contentW = vh * aspect } else { contentW = vw; contentH = vw / aspect }
val offX = (vw - contentW) / 2f
val offY = (vh - contentH) / 2f
```

zoom modifier of the current image:

```kotlin
val panel = if (isCurrent && state.zoomed) state.currentPanels.getOrNull(state.position.unit) else null
val mod = if (panel != null) {
    val scale = PanelGeometry.fitScale(panel, contentW, contentH, vw, vh, marginFraction = 0.05f)
     // pivot = panel center, expressed as a viewport fraction (incl. letterbox offset)
    val pivotX = (offX + panel.centerX * contentW) / vw
    val pivotY = (offY + panel.centerY * contentH) / vh
    Modifier.fillMaxSize().graphicsLayer(
        scaleX = scale, scaleY = scale,
        transformOrigin = TransformOrigin(pivotX, pivotY),
    )
} else Modifier.fillMaxSize()
```

Tap normalization against the content rect:

```kotlin
detectTapGestures { offset ->
    if (state.zoomed) {
        when {
            offset.x < vw / 3f -> comicVm.previous()
            offset.x > vw * 2f / 3f -> comicVm.next()
            else -> comicVm.zoomOut()
        }
    } else {
        val xN = ((offset.x - offX) / contentW).coerceIn(0f, 1f)
        val yN = ((offset.y - offY) / contentH).coerceIn(0f, 1f)
        comicVm.onPageTap(xN, yN)
    }
}
```

Add imports: `androidx.compose.foundation.layout.BoxWithConstraints`. `PanelGeometry` and `TransformOrigin` are already imported (Task 7a).

- [ ] **Step 3: Build**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL. (If the `BoxWithConstraints` scope `constraints` does not resolve: make sure the entire content is inside the `BoxWithConstraints { }` lambda.)

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderViewModel.kt app/src/main/kotlin/com/komgareader/app/ui/reader/ComicReaderScreen.kt
git commit -m "fix(app): letterbox-aware tap normalization + panel zoom (fitScale, pivot)"
```

---

## Task 9: real harness (gitignored) + .gitignore + skill update + verification

**Files:**
- Create: `guided-view/src/test/kotlin/com/komgareader/guidedview/RealPageHarness.kt`
- Modify: `.gitignore` (Repo-Root)
- Modify: `.claude/skills/komga-guided-comic-reader/SKILL.md`

- [ ] **Step 1: Extend .gitignore**

Append to `.gitignore` (repo root):

```
# Local real-page corpus for the PanelDetector harness (copyrighted, never commit)
guided-view/realpages/
```

- [ ] **Step 2: Fill the real-page corpus locally**

```bash
mkdir -p guided-view/realpages
cd guided-view/realpages
unzip -o "/mnt/nas/Manga/Comics/Marvel/The Amazing Spider-Man/Amazing Spider-Man 001 (2025) (Digital) (Shan-Empire).cbz" >/dev/null
cd -
```
(Lives under the gitignored path — not checked in.)

- [ ] **Step 3: Write the harness** (`@Disabled` by default, manually enable-able)

`RealPageHarness.kt`:

```kotlin
package com.komgareader.guidedview

import com.komgareader.domain.render.RenderedPage
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * MANUAL harness (not committed, not run continuously): runs PanelDetector against real pages in
 * guided-view/realpages/** (gitignored), scaled like ComicPageLoader to ~1000px and writes
* overlay PNGs with panel boxes + order to guided-view/realpages/_out/.
* Enable: remove @Disabled and `./gradlew :guided-view:test --tests "*RealPageHarness*"`.
 */
@Disabled("Manual harness — enable locally")
class RealPageHarness {

    private val detector = PanelDetector()
    private val detectionWidth = 1000

    @Test
    fun `panels visualized on real pages`() {
        val root = File("realpages")
        val out = File(root, "_out").apply { mkdirs() }
        val files = root.walkTopDown().filter {
            it.isFile && it.extension.lowercase() in setOf("jpg", "jpeg", "png")
        }.sorted().toList()
        println("Harness: ${files.size} pages")
        for (f in files) {
            val src = ImageIO.read(f) ?: continue
            val scaled = downscale(src)
            val page = toRenderedPage(scaled)
            val panels = detector.detect(page, ReadingDirection.LEFT_TO_RIGHT)
            drawOverlay(scaled, panels, File(out, f.nameWithoutExtension + "_panels.png"))
            println("${f.name}: ${panels.size} Panels")
        }
    }

    private fun downscale(src: BufferedImage): BufferedImage {
        if (src.width <= detectionWidth) return src
        val r = detectionWidth.toDouble() / src.width
        val h = (src.height * r).toInt()
        val dst = BufferedImage(detectionWidth, h, BufferedImage.TYPE_INT_ARGB)
        val g = dst.createGraphics()
        g.drawImage(src.getScaledInstance(detectionWidth, h, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null)
        g.dispose()
        return dst
    }

    private fun toRenderedPage(b: BufferedImage): RenderedPage {
        val px = IntArray(b.width * b.height)
        b.getRGB(0, 0, b.width, b.height, px, 0, b.width)
        return RenderedPage(b.width, b.height, px)
    }

    private fun drawOverlay(base: BufferedImage, panels: List<PanelRect>, dest: File) {
        val img = BufferedImage(base.width, base.height, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.drawImage(base, 0, 0, null)
        g.color = Color.RED
        panels.forEachIndexed { i, p ->
            g.drawRect(p.x, p.y, p.width - 1, p.height - 1)
            g.drawString("#$i", p.x + 4, p.y + 16)
        }
        g.dispose()
        ImageIO.write(img, "png", dest)
    }
}
```

- [ ] **Step 4: Run the harness manually (proof)**

```bash
# remove @Disabled temporarily OR override with a property:
sed -i 's/@Disabled("Manual harness — enable locally")//' guided-view/src/test/kotlin/com/komgareader/guidedview/RealPageHarness.kt
./gradlew :guided-view:test --tests "com.komgareader.guidedview.RealPageHarness" -i 2>&1 | grep -E "Pages|Panels"
git checkout guided-view/src/test/kotlin/com/komgareader/guidedview/RealPageHarness.kt  # restore @Disabled
```
Expectation: most pages yield several (>1, <85%) panels; the double-page and splash pages possibly 1 (→ fallback). Inspect the overlay PNGs in `guided-view/realpages/_out/` with the Read tool: boxes plausibly lie on the panels, order is correct. On systematic under-/over-segmentation: adjust `minPanelAreaFraction`/Otsu and repeat Task 5.

- [ ] **Step 5: Skill update**

In `.claude/skills/komga-guided-comic-reader/SKILL.md`, replace the detection paragraph: no longer XY-cut, but "flood-fill + connected components (Otsu binarization, edge-seed gutter flood, component boxes, reading order)". The anti-pattern "own direction detection" stays. Add: degenerate guard (panel >85 % or <2 → full-page fallback) and letterbox-aware tap/zoom (`fitScale`, content rect). Name the pipeline units (`ImageBinarization`/`GutterFill`/`RegionLabeling`/`ReadingOrder`).

- [ ] **Step 6: full Verifikation**

Run: `./gradlew :guided-view:test :domain:test :app:assembleDebug`
Expected: BUILD SUCCESSFUL, all unit tests green.

- [ ] **Step 7: Commit**

```bash
git add .gitignore guided-view/src/test/kotlin/com/komgareader/guidedview/RealPageHarness.kt .claude/skills/komga-guided-comic-reader/SKILL.md
git commit -m "test(guided-view): real-page harness (gitignored) + skill update detector"
```

---

## Open / not in this plan (YAGNI)

- Optional internal projection split of very large components: flood-fill already separates internal gutters (they are connected to the margin). Only retrofit if the real harness shows a concrete under-segmentation.
- On-device E2E (Boox/emulator) of the visible zoom behavior: separately, once NAS/server is stably connected.
