# Lucide-Icon-Refactor Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace all Material Design icons (`material-icons-extended`) with a central, E-Ink-tuned Lucide icon registry — generated from the Lucide MIT SVGs with a thicker stroke (2.5px), one source of truth, semantically named.

**Architecture:** A Node generator (`tools/icons/`) reads the needed `lucide-static` SVGs, normalizes all SVG primitives (`circle`/`rect`/`line`/`polyline`/`polygon`/`ellipse`) to path `d` strings, concatenates them per icon and emits a generated Kotlin file (`LucideIcons.kt`) with the `d` strings. At runtime a shared helper builds each `ImageVector` via `PathParser().parsePathString(d).toNodes()` with **one** central stroke constant (`STROKE = 2.5f`) — stroke is thus tunable without re-generating. A hand-maintained `AppIcons.kt` maps **semantic** names (`AppIcons.Delete`) to the generated Lucide glyphs; all call sites use only `AppIcons`. `material-icons-extended` is removed as a dependency.

**Tech Stack:** Kotlin/Jetpack Compose (Compose BOM 2024.10.01, `androidx.compose.ui.graphics.vector.PathParser`), Node v22 (generator, `lucide-static`), JUnit (generator unit tests via `node:test`).

---

## File Structure

| File | Responsibility | New/Change |
|---|---|---|
| `tools/icons/package.json` | Generator deps (`lucide-static`) + npm scripts | New |
| `tools/icons/lib/svg-to-pathdata.mjs` | Pure functions: SVG primitives → path `d`, SVG file → concatenated `d` | New |
| `tools/icons/lib/svg-to-pathdata.test.mjs` | `node:test` unit tests for the converter | New |
| `tools/icons/icon-set.mjs` | List of needed icons (kebab name → Kotlin property name) | New |
| `tools/icons/generate.mjs` | Reads the set, calls the converter, emits `LucideIcons.kt` | New |
| `tools/icons/README.md` | Provenance + regeneration instructions | New |
| `app/src/main/kotlin/com/komgareader/app/ui/icons/LucideIcons.kt` | **Generated** — `d` strings + lazy `ImageVector`s + stroke helper + `STROKE` constant | New (generated) |
| `app/src/main/kotlin/com/komgareader/app/ui/icons/AppIcons.kt` | **SSOT** — semantic names → Lucide glyphs | New |
| 18 UI files (see Task 6) | `Icons.*` → `AppIcons.*`, swap imports | Change |
| `app/build.gradle.kts` | Remove `material-icons-extended` | Change |
| `gradle/libs.versions.toml` | Remove `compose-material-icons-extended` | Change |
| `NOTICE` | Remove Material Symbols, add Lucide (ISC) | Change |
| `tools/e2e/` (screenshot) | E2E verification on the `eink_test` emulator | Use |

## icon mapping (binding SSOT)

Semantic name in `AppIcons` → Lucide glyph (kebab SVG / Kotlin property). **Bold = deliberate improvement** instead of 1:1.

| `AppIcons.X` | Purpose (call sites) | Old (Material) | Lucide |
|---|---|---|---|
| `Close` | Close modal, clear search, remove chip | `Outlined.Close` | `x` → `X` |
| `Back` | Back navigation | `AutoMirrored.*.ArrowBack` | `arrow-left` → `ArrowLeft` |
| `Forward` | next preview | `AutoMirrored.Outlined.ArrowForward` | `arrow-right` → `ArrowRight` |
| `Check` | Selection/read checkmark (unified outlined) | `Outlined/Filled.Check` | `check` → `Check` |
| `Plus` | Increment / new / add | `Outlined.Add` | `plus` → `Plus` |
| `Minus` | Decrement (stepper) | `Outlined.Remove` | `minus` → `Minus` |
| `ChevronRight` | Drill-in | `AutoMirrored.*.KeyboardArrowRight` | `chevron-right` → `ChevronRight` |
| `ChevronDown` | Expand (accordion/profile list) | `Outlined.KeyboardArrowDown`, `ExpandMore` | `chevron-down` → `ChevronDown` |
| `ChevronUp` | Collapse | `Outlined.ExpandLess` | `chevron-up` → `ChevronUp` |
| `Search` | Search | `Outlined.Search` | `search` → `Search` |
| `Refresh` | Refresh/sync/reload (unified) | `Filled.Refresh`, `Outlined.Sync` | `refresh-cw` → `RefreshCw` |
| **`Edit`** | Edit group/profile (gear→pen, clearer) | `Filled/Outlined.Settings` | `square-pen` → `SquarePen` |
| `Settings` | Settings tab + section | `Outlined.Settings` | `settings` → `Settings` |
| `Delete` | Delete group/download (unified outlined) | `Filled/Outlined.Delete` | `trash-2` → `Trash2` |
| `Download` | Download action + section | `Filled/Outlined.CloudDownload`, `Outlined.Download` | `cloud-download` → `CloudDownload` |
| **`Local`** | Badge "on device" (clearer than DownloadDone) | `Outlined/Filled.DownloadDone` | `hard-drive-download` → `HardDriveDownload` |
| `Cloud` | Badge "online only" | `Outlined/Filled.CloudQueue` | `cloud` → `Cloud` |
| `Info` | Info | `Outlined.Info` | `info` → `Info` |
| **`Filter`** | Type filter | `Outlined.FilterList` | `list-filter` → `ListFilter` |
| **`Overflow`** | Overflow menu | `Filled.MoreVert` | `ellipsis-vertical` → `EllipsisVertical` |
| **`Stop`** | Cancel download | `Filled.Stop` | `circle-stop` → `CircleStop` |
| `GridView` | Layout toggle grid | `Filled/Outlined.GridView` | `layout-grid` → `LayoutGrid` |
| `ListView` | Layout toggle list | `AutoMirrored.Outlined.ViewList` | `list` → `List` |
| `Bookmark` | "Resume here" | `Outlined/Filled.Bookmark` | `bookmark` → `Bookmark` |
| `Library` | Library tab | `Outlined.LibraryBooks` | `library` → `Library` |
| **`Groups`** | Groups tab | `Outlined.Dashboard` | `layout-dashboard` → `LayoutDashboard` |
| **`Plugins`** | Plugins tab (puzzle ≈ Onyx apps) | `Outlined.Extension` | `puzzle` → `Puzzle` |
| `Contrast` | Appearance/theme | `Outlined.Contrast` | `contrast` → `Contrast` |
| `Palette` | Color filter section | `Outlined.Palette` | `palette` → `Palette` |
| **`Reader`** | Reader section | `Outlined.ChromeReaderMode` | `book-open` → `BookOpen` |
| **`Language`** | Language | `Outlined.Language` | `languages` → `Languages` |
| **`Connection`** | Connection/server section | `Outlined.Cloud` | `server` → `Server` |
| **`ReaderMode`** | Reader-mode toggle paged↔webtoon | `Filled.ViewDay` | `gallery-vertical` → `GalleryVertical` |
| **`PanelMode`** | Guided panel mode (comic) | `Filled.GridView` | `grid-2x2` → `Grid2x2` |

**Removed entirely:** `Outlined.BatteryStd` (StatusCluster) — battery icon out, only the `%` text remains (user decision).

36 Lucide glyphs. The generator pulls exactly these.

---

### Task 1: Generator project + provenance

**Files:**
- Create: `tools/icons/package.json`
- Create: `tools/icons/icon-set.mjs`
- Create: `tools/icons/README.md`

- [ ] **Step 1: Create package.json**

```json
{
  "name": "komga-reader-icon-generator",
  "private": true,
  "type": "module",
  "scripts": {
    "test": "node --test",
    "generate": "node generate.mjs"
  },
  "dependencies": {
    "lucide-static": "^0.460.0"
  }
}
```

- [ ] **Step 2: Create icon-set.mjs** (kebab SVG name → Kotlin property)

```js
// Exactly the glyphs used in the app UI. Order = alphabetical by property.
export const ICONS = {
  "arrow-left": "ArrowLeft",
  "arrow-right": "ArrowRight",
  "book-open": "BookOpen",
  "bookmark": "Bookmark",
  "check": "Check",
  "chevron-down": "ChevronDown",
  "chevron-right": "ChevronRight",
  "chevron-up": "ChevronUp",
  "circle-stop": "CircleStop",
  "cloud": "Cloud",
  "cloud-download": "CloudDownload",
  "contrast": "Contrast",
  "download": "Download",
  "ellipsis-vertical": "EllipsisVertical",
  "gallery-vertical": "GalleryVertical",
  "grid-2x2": "Grid2x2",
  "hard-drive-download": "HardDriveDownload",
  "info": "Info",
  "languages": "Languages",
  "layout-dashboard": "LayoutDashboard",
  "layout-grid": "LayoutGrid",
  "library": "Library",
  "list": "List",
  "list-filter": "ListFilter",
  "minus": "Minus",
  "palette": "Palette",
  "plus": "Plus",
  "puzzle": "Puzzle",
  "refresh-cw": "RefreshCw",
  "search": "Search",
  "server": "Server",
  "settings": "Settings",
  "square-pen": "SquarePen",
  "trash-2": "Trash2",
  "x": "X",
};
```

- [ ] **Step 3: README.md with provenance** (data-provenance requirement)

```markdown
# Icon-Generator

Generates `app/.../ui/icons/LucideIcons.kt` from Lucide SVGs with an E-Ink stroke (2.5px).

## Source (Provenance)
- **Name:** Lucide (`lucide-static`)
- **URL:** https://github.com/lucide-icons/lucide
- **License:** ISC (SPDX: ISC)
- **Captured on:** 2026-06-07
- **Cap/Filter:** only the 36 glyphs listed in `icon-set.mjs` (not a full set)
- **Risk:** none — ISC is permissive, attribution in NOTICE.

## Regenerate
\`\`\`bash
cd tools/icons && npm install && npm test && npm run generate
\`\`\`
Stroke width is NOT set here, but centrally in `LucideIcons.kt` (the `STROKE` constant) — change only the value, no re-generation needed.
```

- [ ] **Step 4: Install + commit**

```bash
cd tools/icons && npm install 2>&1 | tail -2
git add tools/icons/package.json tools/icons/package-lock.json tools/icons/icon-set.mjs tools/icons/README.md
git commit -m "build(icons): generator scaffolding + lucide-static + provenance"
```

---

### Task 2: SVG→Path converter (test-driven, pure)

Lucide SVGs are 24×24 viewBox, children: `path`, `circle`, `rect`, `line`, `polyline`, `polygon`. The converter turns all primitives into path `d` and concatenates them (shared stroke style → one path string).

**Files:**
- Create: `tools/icons/lib/svg-to-pathdata.mjs`
- Test: `tools/icons/lib/svg-to-pathdata.test.mjs`

- [ ] **Step 1: Write failing tests**

```js
import { test } from "node:test";
import assert from "node:assert/strict";
import { lineToPath, rectToPath, circleToPath, polyToPath, svgToPathData } from "./svg-to-pathdata.mjs";

test("line → M..L", () => {
  assert.equal(lineToPath({ x1: "1", y1: "2", x2: "3", y2: "4" }), "M1 2L3 4");
});

test("polyline → open (no Z)", () => {
  assert.equal(polyToPath({ points: "1,2 3,4 5,6" }, false), "M1 2L3 4L5 6");
});

test("polygon → closed (Z)", () => {
  assert.equal(polyToPath({ points: "1,2 3,4 5,6" }, true), "M1 2L3 4L5 6Z");
});

test("rect without rx → 4 edges + Z", () => {
  assert.equal(rectToPath({ x: "2", y: "3", width: "10", height: "6" }), "M2 3H12V9H2Z");
});

test("rect with rx → rounded via arcs", () => {
  // Corner arcs: start on the top edge, inset by rx
  const d = rectToPath({ x: "0", y: "0", width: "10", height: "10", rx: "2" });
  assert.match(d, /^M2 0H8A2 2 0 0 1 10 2/);
});

test("circle → two semicircle arcs", () => {
  assert.equal(circleToPath({ cx: "12", cy: "12", r: "10" }),
    "M2 12A10 10 0 1 0 22 12A10 10 0 1 0 2 12");
});

test("svgToPathData concatenates all children", () => {
  const svg = '<svg viewBox="0 0 24 24"><path d="M4 4h2"/><line x1="1" y1="1" x2="2" y2="2"/></svg>';
  assert.equal(svgToPathData(svg), "M4 4h2 M1 1L2 2");
});
```

- [ ] **Step 2: Run tests, they must fail**

Run: `cd tools/icons && node --test lib/`
Expected: FAIL — "Cannot find module ./svg-to-pathdata.mjs" resp. functions undefined.

- [ ] **Step 3: Implement the converter**

```js
// Pure SVG primitives → path d. Lucide only uses these primitives.
const num = (v, d = 0) => (v === undefined ? d : parseFloat(v));

export function lineToPath(a) {
  return `M${num(a.x1)} ${num(a.y1)}L${num(a.x2)} ${num(a.y2)}`;
}

export function polyToPath(a, closed) {
  const pts = a.points.trim().split(/\s+/).map((p) => p.split(",").map(Number));
  const [h, ...rest] = pts;
  return `M${h[0]} ${h[1]}` + rest.map((p) => `L${p[0]} ${p[1]}`).join("") + (closed ? "Z" : "");
}

export function rectToPath(a) {
  const x = num(a.x), y = num(a.y), w = num(a.width), h = num(a.height);
  const rx = num(a.rx, num(a.ry, 0)), ry = num(a.ry, rx);
  if (rx <= 0 && ry <= 0) {
    return `M${x} ${y}H${x + w}V${y + h}H${x}Z`;
  }
  return (
    `M${x + rx} ${y}` +
    `H${x + w - rx}A${rx} ${ry} 0 0 1 ${x + w} ${y + ry}` +
    `V${y + h - ry}A${rx} ${ry} 0 0 1 ${x + w - rx} ${y + h}` +
    `H${x + rx}A${rx} ${ry} 0 0 1 ${x} ${y + h - ry}` +
    `V${y + ry}A${rx} ${ry} 0 0 1 ${x + rx} ${y}Z`
  );
}

export function circleToPath(a) {
  const cx = num(a.cx), cy = num(a.cy), r = num(a.r);
  return `M${cx - r} ${cy}A${r} ${r} 0 1 0 ${cx + r} ${cy}A${r} ${r} 0 1 0 ${cx - r} ${cy}`;
}

export function ellipseToPath(a) {
  const cx = num(a.cx), cy = num(a.cy), rx = num(a.rx), ry = num(a.ry);
  return `M${cx - rx} ${cy}A${rx} ${ry} 0 1 0 ${cx + rx} ${cy}A${rx} ${ry} 0 1 0 ${cx - rx} ${cy}`;
}

const attrs = (tag) => {
  const o = {};
  for (const m of tag.matchAll(/([a-zA-Z0-9_-]+)="([^"]*)"/g)) o[m[1]] = m[2];
  return o;
};

export function svgToPathData(svg) {
  const parts = [];
  for (const m of svg.matchAll(/<(path|line|polyline|polygon|rect|circle|ellipse)\b([^>]*)\/?>/g)) {
    const tag = m[1], a = attrs(m[2]);
    if (tag === "path") parts.push(a.d.trim());
    else if (tag === "line") parts.push(lineToPath(a));
    else if (tag === "polyline") parts.push(polyToPath(a, false));
    else if (tag === "polygon") parts.push(polyToPath(a, true));
    else if (tag === "rect") parts.push(rectToPath(a));
    else if (tag === "circle") parts.push(circleToPath(a));
    else if (tag === "ellipse") parts.push(ellipseToPath(a));
  }
  return parts.join(" ");
}
```

- [ ] **Step 4: Run tests, they must be green**

Run: `cd tools/icons && node --test lib/`
Expected: PASS (7 tests).

- [ ] **Step 5: Commit**

```bash
git add tools/icons/lib/
git commit -m "feat(icons): SVG primitives→path-d converter (test-driven)"
```

---

### Task 3: Generator → LucideIcons.kt

**Files:**
- Create: `tools/icons/generate.mjs`
- Create (generated): `app/src/main/kotlin/com/komgareader/app/ui/icons/LucideIcons.kt`

- [ ] **Step 1: Write generate.mjs**

```js
import { readFileSync, writeFileSync, mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";
import { ICONS } from "./icon-set.mjs";
import { svgToPathData } from "./lib/svg-to-pathdata.mjs";

const here = dirname(fileURLToPath(import.meta.url));
const svgDir = join(here, "node_modules", "lucide-static", "icons");
const outFile = join(here, "..", "..", "app", "src", "main", "kotlin",
  "com", "komgareader", "app", "ui", "icons", "LucideIcons.kt");

const entries = Object.entries(ICONS).map(([kebab, prop]) => {
  const svg = readFileSync(join(svgDir, `${kebab}.svg`), "utf8");
  const d = svgToPathData(svg).replace(/\\/g, "\\\\").replace(/"/g, '\\"');
  return { prop, d };
});

const body = entries.map(({ prop, d }) =>
  `    val ${prop}: ImageVector by lazy { lucide("${prop}", "${d}") }`
).join("\n");

const out = `// GENERATED by tools/icons/generate.mjs — do NOT edit by hand.
// Source: Lucide (ISC), https://github.com/lucide-icons/lucide
package com.komgareader.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Lucide glyphs with E-Ink stroke. Stroke tunable centrally here — no re-generation needed. */
object LucideIcons {
    /** E-Ink stroke width (Lucide default 2f; thicker here for E-Ink visibility). */
    const val STROKE: Float = 2.5f

    private fun lucide(name: String, pathData: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).addPath(
            pathData = PathParser().parsePathString(pathData).toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = STROKE,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()

${body}
}
`;
mkdirSync(dirname(outFile), { recursive: true });
writeFileSync(outFile, out);
console.log(`${entries.length} icons → ${outFile}`);
```

- [ ] **Step 2: Generate**

Run: `cd tools/icons && node generate.mjs`
Expected: `36 Icons → .../LucideIcons.kt`

- [ ] **Step 3: Visual check of the generated file**

Run: `head -40 app/src/main/kotlin/com/komgareader/app/ui/icons/LucideIcons.kt`
Expected: `object LucideIcons`, `STROKE = 2.5f`, one `val ... by lazy` line per icon, no empty `pathData=""`.

- [ ] **Step 4: Commit**

```bash
git add tools/icons/generate.mjs app/src/main/kotlin/com/komgareader/app/ui/icons/LucideIcons.kt
git commit -m "feat(icons): generator + generated LucideIcons.kt (stroke 2.5px)"
```

---

### Task 4: AppIcons SSOT

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/icons/AppIcons.kt`

- [ ] **Step 1: Write AppIcons** (semantic → Lucide; the only layer the UI touches)

```kotlin
package com.komgareader.app.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Central icon registry (SSOT). The UI uses ONLY `AppIcons.*` — never `LucideIcons.*` or
 * `androidx.compose.material.icons.*` directly. New need: add a semantic name here
 * and point it at a Lucide glyph (if needed, add the glyph in tools/icons/icon-set.mjs + regenerate).
 */
object AppIcons {
    val Close: ImageVector get() = LucideIcons.X
    val Back: ImageVector get() = LucideIcons.ArrowLeft
    val Forward: ImageVector get() = LucideIcons.ArrowRight
    val Check: ImageVector get() = LucideIcons.Check
    val Plus: ImageVector get() = LucideIcons.Plus
    val Minus: ImageVector get() = LucideIcons.Minus
    val ChevronRight: ImageVector get() = LucideIcons.ChevronRight
    val ChevronDown: ImageVector get() = LucideIcons.ChevronDown
    val ChevronUp: ImageVector get() = LucideIcons.ChevronUp
    val Search: ImageVector get() = LucideIcons.Search
    val Refresh: ImageVector get() = LucideIcons.RefreshCw
    val Edit: ImageVector get() = LucideIcons.SquarePen
    val Settings: ImageVector get() = LucideIcons.Settings
    val Delete: ImageVector get() = LucideIcons.Trash2
    val Download: ImageVector get() = LucideIcons.CloudDownload
    val Local: ImageVector get() = LucideIcons.HardDriveDownload
    val Cloud: ImageVector get() = LucideIcons.Cloud
    val Info: ImageVector get() = LucideIcons.Info
    val Filter: ImageVector get() = LucideIcons.ListFilter
    val Overflow: ImageVector get() = LucideIcons.EllipsisVertical
    val Stop: ImageVector get() = LucideIcons.CircleStop
    val GridView: ImageVector get() = LucideIcons.LayoutGrid
    val ListView: ImageVector get() = LucideIcons.List
    val Bookmark: ImageVector get() = LucideIcons.Bookmark
    val Library: ImageVector get() = LucideIcons.Library
    val Groups: ImageVector get() = LucideIcons.LayoutDashboard
    val Plugins: ImageVector get() = LucideIcons.Puzzle
    val Contrast: ImageVector get() = LucideIcons.Contrast
    val Palette: ImageVector get() = LucideIcons.Palette
    val Reader: ImageVector get() = LucideIcons.BookOpen
    val Language: ImageVector get() = LucideIcons.Languages
    val Connection: ImageVector get() = LucideIcons.Server
    val ReaderMode: ImageVector get() = LucideIcons.GalleryVertical
    val PanelMode: ImageVector get() = LucideIcons.Grid2x2
}
```

- [ ] **Step 2: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/icons/AppIcons.kt
git commit -m "feat(icons): AppIcons SSOT (semantic → Lucide)"
```

---

### Task 5: Remove the battery icon (StatusCluster)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/components/StatusCluster.kt:65,73`

- [ ] **Step 1: Remove the battery `Icon` call + import, keep only the `%` text**

Read the file, remove the `Icon(Icons.Outlined.BatteryStd, …)` block and the `import androidx.compose.material.icons.outlined.BatteryStd` (+ the `Icons` import if no longer used there). Adjust the layout so only the percent `Text` remains (no empty row slot/spacing leftover).

- [ ] **Step 2: Commit** (build follows in Task 7)

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/components/StatusCluster.kt
git commit -m "refactor(status): battery icon removed, only percent remains"
```

---

### Task 6: Migrate call sites (Icons.* → AppIcons.*)

Mechanical swap per the mapping table. Per file: remove `androidx.compose.material.icons.*` imports, add `import com.komgareader.app.ui.icons.AppIcons`, replace each `Icons.X.Y` with the matching `AppIcons.Z`. The **Filled/Outlined mix** dissolves, since `AppIcons` only has one (outline) variant. Toggle spots keep their logic (same icon, only the glyph swapped), only the `contentDescription` stays.

**Files (all `app/src/main/kotlin/com/komgareader/app/ui/`):**
- `components/EinkModal.kt` — Close→`AppIcons.Close`
- `components/EinkComponents.kt` — KeyboardArrowRight→`ChevronRight`, Check→`Check`, Remove→`Minus`, Add→`Plus`, ArrowBack→`Back`
- `components/EinkSearchBar.kt` — Close→`Close`, Search→`Search`
- `components/StatusCluster.kt` — (done in Task 5)
- `home/HomeScreen.kt` — LibraryBooks→`Library`, Dashboard→`Groups`, Extension→`Plugins`, Settings→`Settings`, FilterList→`Filter`, Sync→`Refresh`, Add→`Plus`, Close→`Close`
- `library/LibraryScreen.kt` — DownloadDone→`Local`, CloudQueue→`Cloud`
- `groups/GroupsScreen.kt` — Settings→`Edit`, Delete→`Delete`
- `groups/GroupBrowseRoute.kt` — ArrowBack→`Back`, Refresh→`Refresh`, DownloadDone→`Local`, CloudQueue→`Cloud`
- `plugins/PluginsScreen.kt` — Extension→`Plugins`
- `settings/SettingsScreen.kt` — KeyboardArrowDown/KeyboardArrowRight→`ChevronDown`/`ChevronRight`
- `settings/SettingsSections.kt` — Cloud→`Connection`, Contrast→`Contrast`, Palette→`Palette`, ChromeReaderMode→`Reader`, Download→`Download`, Language→`Language`, Info→`Info`
- `settings/ColorFilterSettingsContent.kt` — ArrowBack→`Back`, ArrowForward→`Forward`, Info→`Info`, ExpandLess/ExpandMore→`ChevronUp`/`ChevronDown`, Add→`Plus`, Check→`Check`, Settings→`Edit`, Remove→`Minus`
- `series/SeriesDetailScreen.kt` — ArrowBack→`Back`, GridView→`GridView`, ViewList→`ListView`, MoreVert→`Overflow`, Stop→`Stop`, Delete→`Delete`, CloudDownload→`Download`, Check→`Check`, Bookmark→`Bookmark`, Info→`Info`
- `series/` TypeFilterMenu.kt — Check→`Check`
- `reader/ReaderChrome.kt` — ArrowBack→`Back`
- `reader/PagedReaderScreen.kt` — ViewDay→`ReaderMode`
- `reader/WebtoonReaderScreen.kt` — ViewDay→`ReaderMode`
- `reader/ComicReaderScreen.kt` — GridView→`PanelMode`, ViewDay→`ReaderMode`

- [ ] **Step 1:** Per file, swap imports + references (see above).
- [ ] **Step 2: Verify that no Material icon reference remains**

Run: `grep -rn "androidx.compose.material.icons\|Icons\." app/src/main/kotlin/`
Expected: **empty** (no hits).

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/
git commit -m "refactor(ui): all icons switched to the AppIcons registry"
```

---

### Task 7: Remove dependency, NOTICE, build

**Files:**
- Modify: `app/build.gradle.kts`, `gradle/libs.versions.toml`, `NOTICE`

- [ ] **Step 1:** In `gradle/libs.versions.toml`, remove the line `compose-material-icons-extended = …`; in `app/build.gradle.kts`, remove the corresponding `implementation(libs.compose.material.icons.extended)` line.
- [ ] **Step 2:** `NOTICE` — replace the line "Material Symbols (Icons) — Apache-2.0, Google." with:

```
- Lucide (Icons) — ISC, Lucide Contributors.
  https://github.com/lucide-icons/lucide — ImageVectors generated via tools/icons, stroke tuned for E-Ink.
```

- [ ] **Step 3: Build**

Run: `./gradlew :app:assembleDebug 2>&1 | tail -20`
Expected: `BUILD SUCCESSFUL`. On compile errors: missed `Icons.` reference → fix.

- [ ] **Step 4: Commit**

```bash
git add app/build.gradle.kts gradle/libs.versions.toml NOTICE
git commit -m "build(icons): material-icons-extended removed, NOTICE switched to Lucide"
```

---

### Task 8: E2E screenshot verification (E-Ink)

**Files:**
- Use: `eink_test` emulator (1264×1680@300), `tools/e2e/`

- [ ] **Step 1:** Start the `eink_test` emulator, install the debug APK.
- [ ] **Step 2:** Take screenshots of the key screens (library bottom bar, settings section icons, SeriesDetail action bar, reader chrome).
- [ ] **Step 3:** Visually check: Lucide glyphs visible, stroke strong enough on E-Ink, no battery icon in the StatusCluster (only `%`), no missing/empty icons.
- [ ] **Step 4:** Store the screenshots in `docs/superpowers/plans/artifacts/`, commit.

```bash
git add docs/superpowers/plans/artifacts/
git commit -m "test(icons): E2E screenshots of Lucide icons on eink_test"
```

---

## Self-Review

- **Spec coverage:** Material→Lucide (Tasks 2–4,6), stroke tuning (Task 3 `STROKE`), SSOT (Task 4), better icons (mapping table, bold), battery icon out (Task 5), dependency/NOTICE (Task 7), test-driven generator (Task 2), E2E (Task 8). ✓
- **Type consistency:** `LucideIcons.<Prop>` (PascalCase from `icon-set.mjs`) == `AppIcons` references == generator output. `STROKE` defined once. ✓
- **Placeholders:** none — converter, generator, registry, mapping fully as code. ✓
- **Risk:** verify the `grid-2x2`/`circle-stop`/`square-pen`/`list-filter` SVG file names in `lucide-static` (Task 3 Step otherwise fails with ENOENT → correct the name in `icon-set.mjs`).
