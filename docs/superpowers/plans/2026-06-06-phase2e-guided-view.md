# Phase 2e — Guided View (panel detection)

> REQUIRED SUB-SKILL: subagent-driven-development.

**Goal:** Deliver the core of "Guided View": segment a comic page into **panels** and return them in reading order. With that, the reader can later zoom panel-by-panel (tap → next panel in fullscreen).

**Architecture decision:** Instead of OpenCV (NDK-heavy, device-bound), a **pure Kotlin algorithm** (projection profiles / recursive XY-cut) over the `RenderedPage` pixels (ARGB `IntArray`, already Android-free). Fully host-testable with synthetic pages of known panel arrangement — no device, no OpenCV. New JVM module `:guided-view` (dep `:domain`).

**Tech:** Kotlin/JVM · JUnit5.

## Algorithm (recursive XY-cut)
1. "Dark" = pixel brightness `(r+g+b)/3 < darkThreshold` (e.g. 128).
2. Row/column profile: share of dark pixels per row/column.
3. "Gutter" = contiguous band of rows/columns with dark share `< gutterMaxInk` (almost empty), minimum width `minGutter`.
4. Recursive: first horizontal gutters (→ row bands), in each band vertical gutters (→ panels), alternating, until no more splits. Trim borders (whitespace).
5. Order: bands top→bottom; within a band per `ReadingDirection` left→right (comic) or right→left (manga).

---

### Task 0: Module `:guided-view`

**Files:** `settings.gradle.kts` (`include(":guided-view")`), `guided-view/build.gradle.kts`.

- [ ] `kotlin("jvm")`, dep `implementation(project(":domain"))`, test `kotlin("test")` + junit-jupiter; `useJUnitPlatform()`, `jvmToolchain(21)`.
- [ ] `./gradlew :guided-view:build` → SUCCESSFUL. Commit: `build: module :guided-view`.

---

### Task 1: PanelDetector (test-driven)

**Files:** `guided-view/.../Panel.kt`, `PanelDetector.kt`; test `PanelDetectorTest.kt`.

- [ ] Types:
```kotlin
package com.komgareader.guidedview
data class PanelRect(val x: Int, val y: Int, val width: Int, val height: Int)
enum class ReadingDirection { LEFT_TO_RIGHT, RIGHT_TO_LEFT }
```
- [ ] **test-driven — test helper** builds a `RenderedPage` (white = 0xFFFFFFFF) and fills given rects dark (0xFF000000):
```kotlin
private fun page(w: Int, h: Int, panels: List<PanelRect>): RenderedPage {
    val px = IntArray(w * h) { 0xFFFFFFFF.toInt() }
    for (p in panels) for (y in p.y until p.y + p.height) for (x in p.x until p.x + p.width)
        px[y * w + x] = 0xFF000000.toInt()
    return RenderedPage(w, h, px)
}
```
- [ ] **Tests (behavior):**
  1. **One full-page area** → exactly 1 panel, ~full page.
  2. **2×2 grid** (4 dark blocks with white gutters between) → 4 panels; order LEFT_TO_RIGHT: top-left, top-right, bottom-left, bottom-right. Check the x/y order of the centers.
  3. **2×2 grid, RIGHT_TO_LEFT** → top-right before top-left.
  4. **3 horizontal strips** (stacked) → 3 panels top to bottom.
  5. **Empty/white page** → empty list (or 1 panel = whole page; decide and test consistently — recommended: empty list when <`minInk` total ink).
  Build the rects with clear gutters (e.g. 600×800 page, 40px gutter), so detection is unambiguous.
- [ ] `PanelDetector(darkThreshold=128, gutterMaxInk=0.02, minGutter=12, minPanel=20)` with `fun detect(page: RenderedPage, direction: ReadingDirection): List<PanelRect>`. Implement the recursive XY-cut. → GREEN.
- [ ] Commit: `feat(guided-view): PanelDetector (XY-Cut, test-driven)`.

---

### Task 2: E2E with a "realistic" multi-panel page

**Files:** `PanelDetectorE2ETest.kt`.

- [ ] Build a page with a mixed layout (e.g. a wide panel across the full width on top, two side-by-side below) → expect 3 panels in correct reading order (top, then bottom-left, bottom-right for LTR). `./gradlew :guided-view:test` → all green. Commit: `test(guided-view): E2E multi-panel layout`.

---

## Self-Review
- **Spec §11 P2 Guided-View:** panel segmentation as a testable core → tasks 1,2. Deliberately pure Kotlin instead of OpenCV (simpler, testable, no NDK) — documented.
- **Deferred:** UI integration (tap→panel-fullscreen-zoom in PagedReader), bleed/overlapping panels (XY-cut covers rectangular gutter layouts; complex layouts → fallback whole page), webtoon (needs no panels).
- **Acceptance:** `:guided-view:test` green — panel detection for 1-panel, grid (LTR/RTL), strips, empty, mixed.
