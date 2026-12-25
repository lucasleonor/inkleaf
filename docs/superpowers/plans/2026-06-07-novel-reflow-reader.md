# Novel Reader (Reflow, crengine) — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a reflowable novel reader with KOReader-style typography (font size, line height, margins, font, justification, hyphenation), E-Ink optimized, behind seam B with the crengine engine — and replace the old fixed EPUB viewer.

**Architecture:** New engine `render-crengine` (C++/JNI/NDK) implements an engine-neutral `ReflowableDocument` interface in `domain/render`. `ViewerType.NOVEL` replaces `ViewerType.EPUB`. Progress stored locally as crengine xpointer (Room), only `totalProgression`-% to Komga (`SyncingSource`). Global typo settings persisted. Paged-only, all transitions E-Ink gated.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, Room, Android NDK (CMake), crengine (CoolReader engine, GPL-2.0), authoritative: `docs/superpowers/specs/2026-06-07-novel-reflow-reader-design.md`.

**Binding rules/skills:** `komga-viewer-type-resolution` (do NOT reorder the order), `komga-eink-ui`, `eink-design-language`, `animation-gating`, `room-migration-destructive-pitfall`, `architecture-seams`, `data-provenance`, `tdd`.

---

## Phase 0 — License gate (HARD, before any NDK line) — ✅ DONE

> Runs FIRST. If red, the plan ends here. No vendoring, no build before it.

**Result (2026-06-07):**
- **KOReader `crengine` fork → 🔴 RED** (GPL-2.0-**only**, repo `koreader/crengine`
  @ `e32ab96`). Report: `tools/crengine/LICENSE-SCAN.md`, commit `ab1de7d`.
- **`crengine-ng` → 🟢 GREEN** (GPL-2.0-**or-later**, README clause "or (at your
  option) any later version"; core `or-later=335, only=0`, all `unknown` =
  thirdparty MIT/BSD/MPL). Repo `gitlab.com/coolreader-ng/crengine-ng` @
  `ec57cc1d16c47237c10ac6f3cfa491791e23a952`. Report:
  `tools/crengine/LICENSE-SCAN-NG.md`, commit `ea335cd`.

→ **Chosen engine: `crengine-ng`.** All further "crengine" mentions in this
plan/spec mean **crengine-ng**. Module name stays `render-crengine`.

### Task 0: Verify crengine license

**Files:**
- Create: `tools/crengine/scan-license.sh`
- Create: `tools/crengine/LICENSE-SCAN.md` (report output, checked in)

- [ ] **Step 1: Fetch crengine-ng source as reference (read-only, do NOT vendor)**

```bash
git clone --depth 1 --branch master https://gitlab.com/coolreader-ng/crengine-ng.git /tmp/crengine-ng-src
```
Expectation: source in `/tmp/crengine-ng-src` (GREEN candidate from Phase 0, GPL-2.0-or-later). Layout: `crengine/src` + `crengine/include`.

- [ ] **Step 2: Write the scan script** (`#!/bin/bash`, `set -euo pipefail`, ShellCheck clean)

```bash
#!/bin/bash
set -euo pipefail
# Scans crengine source files in the render path for GPL version + or-later.
# Output: TSV  file \t verdict(or-later|only|unknown)  + summary.
src="${1:?path to crengine source}"
green=0 red=0 unknown=0
while IFS= read -r f; do
  hdr="$(head -n 40 "${f}")"
  if grep -qiE 'SPDX-License-Identifier:\s*GPL-2\.0-or-later|GPL-3\.0' <<<"${hdr}" ||
     grep -qiE 'version 2 .*or .*(any )?later version' <<<"${hdr}"; then
    echo -e "${f}\tor-later"; green=$((green+1))
  elif grep -qiE 'SPDX-License-Identifier:\s*GPL-2\.0(-only)?\b' <<<"${hdr}" ||
       grep -qiE 'GNU General Public License.*version 2' <<<"${hdr}"; then
    echo -e "${f}\tonly"; red=$((red+1))
  else
    echo -e "${f}\tunknown"; unknown=$((unknown+1))
  fi
done < <(find "${src}/crengine/src" "${src}/crengine/include" \
          -type f \( -name '*.cpp' -o -name '*.c' -o -name '*.h' -o -name '*.hpp' \) 2>/dev/null)
echo "SUMMARY or-later=${green} only=${red} unknown=${unknown}" >&2
```

- [ ] **Step 3: Run the scan, save the report**

Run: `bash tools/crengine/scan-license.sh /tmp/crengine-src | tee tools/crengine/LICENSE-SCAN.md`
Expectation: report table + `SUMMARY` line on STDERR.

- [ ] **Step 4: DECISION NODE (manual, cannot be automated away)**

- **Green** = `only == 0` AND `unknown == 0` for files in the actual render path → continue to Phase 1.
- **Red** = ≥1 `only` or unresolved `unknown` in the render path → **STOP**. Report the finding to the user, plan ends. No automatic fallback.

Check `unknown` files individually (some crengine files are 3rd-party with their own, possibly more permissive license — those are ok; only core crengine counts).

- [ ] **Step 5: Document the finding + commit**

```bash
git add tools/crengine/scan-license.sh tools/crengine/LICENSE-SCAN.md
git commit -m "chore(crengine): license scan (phase-0 gate) + report"
```
On green, additionally in `NOTICE` + provenance file: crengine source (permalink), version/commit, license verdict, collection date.

---

## Phase 1 — crengine-ng NDK spike (de-risk, test-driven-exempt: spike) — ✅ DONE

> **Result (2026-06-07):** Pipeline runs end-to-end. 1a dep cross-build
> (`1a2ca5b`), 1b crengine-ng (`8cb72d4`), 1c JNI render (`49eb2cf`). Instrumented
> test `renders_reflowed_epub_page_with_text` PASS — reflowed EPUB page as bitmap.
> Module `render-crengine` (arm64-v8a, NDK 28.2). Perf verification still on real Boox.

> **Reference recipe: LxReader** (`gitlab.com/coolreader-ng/lxreader`, GPL-3.0,
> license-compatible) — the Android app by the crengine-ng authors. It builds crengine-ng
> via NDK and renders into an Android bitmap. We cook their recipe instead of researching.
> Locally checked out: `/tmp/lxreader-src` + `/tmp/crengine-ng-src`.
> **Only arm64-v8a** (Boox target) first. Spike success = ONE reflowed EPUB page as bitmap.
> Authoritative findings: `docs/superpowers/plans/` + feasibility report (session).

### Task 1a: Dependency cross-build (arm64-v8a)

**Files:**
- Create: `render-crengine/native/thirdparty/` (cross-build scripts, adapted from LxReader)
- Create: `render-crengine/native/prefix/aarch64-linux-android/` (build output: `.a` + headers)

- [ ] **Step 1: Fetch LxReader scripts as reference** — `git clone --depth 1 https://gitlab.com/coolreader-ng/lxreader.git /tmp/lxreader-src` (if gone). Relevant: `tools/thirdparty-bldtool/repo/*.meta.sh`, `tools/crengine-ng-build/build-all.sh`.

- [ ] **Step 2: Cross-build ~10 deps** (freetype, harfbuzz, fribidi, libunibreak, libpng, libjpeg-turbo, libwebp, utf8proc, zlib, zstd) via NDK toolchain (`$NDK/build/cmake/android.toolchain.cmake`, `ANDROID_ABI=arm64-v8a`, `ANDROID_PLATFORM=android-21`, `ANDROID_STL=c++_static`) into the prefix. **NOT fontconfig** (will be disabled).

- [ ] **Step 3: Verify artifacts** — `find render-crengine/native/prefix -name '*.a'` lists all dep libs + headers. Expectation: complete prefix.

- [ ] **Step 4: Commit** — `git commit -at the "spike(render-crengine): dep cross-build arm64-v8a (LxReader recipe)"`

### Task 1b: Cross-build crengine-ng

**Files:**
- Vendor: crengine-ng source under `render-crengine/native/crengine-ng/` (commit `ec57cc1`, GPL-2.0-or-later)
- Create: `render-crengine/native/build-crengine.sh` (from LxReader's `build-all.sh`)

- [ ] **Step 1: Vendor crengine-ng** (pin to `ec57cc1`; `NOTICE`/provenance entry in Task 13 final).

- [ ] **Step 2: Cross-build `crengine-ng_static`** — flags from LxReader's `build-all.sh`, **critical `-DUSE_FONTCONFIG=OFF`**, `-DCRE_BUILD_STATIC=ON`, `-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON`, deps via `CMAKE_FIND_ROOT_PATH=<prefix>`.

- [ ] **Step 3: Verify** — `libcrengine-ng_static.a` + CMake config (`find_package(crengine-ng CONFIG)`-capable) are in the prefix.

- [ ] **Step 4: Commit** — `git commit -at the "spike(render-crengine): crengine-ng cross-build arm64-v8a"`

### Task 1c: Module `render-crengine` + JNI render of one page

**Files:**
- Create: `render-crengine/build.gradle.kts`, `render-crengine/src/main/cpp/CMakeLists.txt`
- Create: `render-crengine/src/main/cpp/cr3_bridge.cpp` (JNI, adapted from LxReader's `crengine-ng-jni.cpp` + `jnigraphicslib.cpp`)
- Modify: `settings.gradle` (`include(":render-crengine")`)
- Test: `render-crengine/src/androidTest/.../CrengineRenderInstrumentedTest.kt`

- [ ] **Step 1: Module + settings.gradle** — `include(":render-crengine")`; `build.gradle.kts`: `com.android.library`, `externalNativeBuild { cmake { … } }`, `ndk { abiFilters += "arm64-v8a" }`, `dependencies { implementation(project(":domain")) }`.

- [ ] **Step 2: CMake** — `find_package(crengine-ng CONFIG)` from the prefix, JNI lib links `crengine-ng::crengine-ng_static` + dep libs.

- [ ] **Step 3: JNI bridge** — `nativeOpen(byte[] bytes, String fmt) -> long`, `nativeRenderPage(long, int idx, int w, int h, Bitmap dst)`, `nativeClose(long)`. `LVDocView::Render`+`Draw` into `LVColorDrawBuf(w,h, lockedPixels, 32)` (LxReader's `lvcolordrawbufex.cpp` pattern), via `AndroidBitmap_lockPixels`.

- [ ] **Step 4: Verify build** — `./gradlew :render-crengine:assembleDebug` → BUILD SUCCESSFUL, `libcr3bridge.so` (arm64-v8a) in the AAR.

- [ ] **Step 5: Render smoke (instrumented, `eink_test`)** — opens `render-core/src/androidTest/assets/sample.epub`, renders page 0 into a bitmap, checks non-uniform pixels (text present). `./gradlew :render-crengine:connectedDebugAndroidTest` → PASS. **Spike success = gate to Phase 2.**

- [ ] **Step 6: Commit** — `git commit -at the "spike(render-crengine): JNI render of a reflowed EPUB page"`

> **Off-ramp (noted, not chosen):** If the effort is not enough, MuPDF reflow
> is the conflict-free fallback (spec phase-4 logic, already behind seam B). The user
> deliberately chose crengine-ng — only pull this if the spike hard-blocks.

---

## Phase 2 — Seam extension in `domain` (test-driven, pure)

### Task 2: `ReflowConfig` + value types

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/render/ReflowConfig.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/render/ReflowConfigTest.kt`

- [ ] **Step 1: Failing test** — default config + value ranges

```kotlin
package com.komgareader.domain.render
import kotlin.test.Test
import kotlin.test.assertEquals

class ReflowConfigTest {
    @Test fun `default config has readable start values`() {
        val c = ReflowConfig.DEFAULT
        assertEquals(1.0f, c.lineHeight)
        assertEquals(TextAlign.JUSTIFY, c.textAlign)
        assertEquals(Hyphenation.Off, c.hyphenation)
    }
}
```

- [ ] **Step 2: Run, verify fail** — `./gradlew :domain:test --tests '*ReflowConfigTest*'` → FAIL (unresolved `ReflowConfig`).

- [ ] **Step 3: Implement**

```kotlin
package com.komgareader.domain.render

enum class TextAlign { LEFT, JUSTIFY }
sealed interface Hyphenation {
    data object Off : Hyphenation
    data class Language(val lang: String) : Hyphenation
}
data class Margins(val top: Int, val bottom: Int, val left: Int, val right: Int) {
    companion object { val NORMAL = Margins(24, 24, 24, 24) }
}
data class ReflowConfig(
    val fontSizeEm: Float = 1.0f,
    val lineHeight: Float = 1.0f,
    val margin: Margins = Margins.NORMAL,
    val fontFamily: String = "Literata",
    val textAlign: TextAlign = TextAlign.JUSTIFY,
    val hyphenation: Hyphenation = Hyphenation.Off,
) { companion object { val DEFAULT = ReflowConfig() } }
```

- [ ] **Step 4: Run, verify pass** — `./gradlew :domain:test --tests '*ReflowConfigTest*'` → PASS.

- [ ] **Step 5: Commit** — `git commit -at the "feat(domain): ReflowConfig + typo value types"`

### Task 3: `ReflowableDocument` interface + `Chapter`/`SearchHit`

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/render/Document.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/render/ReflowableDocumentContractTest.kt`

- [ ] **Step 1: Failing test** — a fake implements the interface, contract checkable

```kotlin
package com.komgareader.domain.render
import kotlin.test.Test
import kotlin.test.assertEquals

private class FakeReflowDoc : ReflowableDocument {
    var lastCfg: ReflowConfig? = null
    var anchor = "a0"
    override fun applyLayout(cfg: ReflowConfig) { lastCfg = cfg }
    override fun chapters() = listOf(Chapter("K1", "a0", 0))
    override fun currentAnchor() = anchor
    override fun seekToAnchor(a: String) { anchor = a }
    override fun seekToProgress(fraction: Float) { anchor = "p$fraction" }
    override fun search(query: String) = listOf(SearchHit("a0", query))
    override fun pageCount() = 3
    override fun pageSize(index: Int) = PageSize(100, 100)
    override fun renderPage(index: Int, zoom: Float, rotation: Int) = RenderedPage(1, 1, intArrayOf(0))
    override fun close() {}
}

class ReflowableDocumentContractTest {
    @Test fun `applyLayout remembers config, seek sets anchor`() {
        val d = FakeReflowDoc()
        d.applyLayout(ReflowConfig.DEFAULT.copy(fontSizeEm = 1.4f))
        assertEquals(1.4f, d.lastCfg!!.fontSizeEm)
        d.seekToAnchor("a2"); assertEquals("a2", d.currentAnchor())
    }
}
```

- [ ] **Step 2: Run, verify fail** → FAIL (unresolved `ReflowableDocument`).

- [ ] **Step 3: Add the interface** (in `Document.kt` below the existing `Document`)

```kotlin
data class Chapter(val title: String, val anchor: String, val depth: Int)
data class SearchHit(val anchor: String, val snippet: String)

/** Reflowable document (novel): re-layout, TOC, stable anchors, search. Engine-neutral. */
interface ReflowableDocument : Document {
    fun applyLayout(cfg: ReflowConfig)
    fun chapters(): List<Chapter>
    fun currentAnchor(): String
    fun seekToAnchor(anchor: String)
    fun seekToProgress(fraction: Float)
    fun search(query: String): List<SearchHit>
}
```

- [ ] **Step 4: Run, verify pass** → PASS.

- [ ] **Step 5: Commit** — `git commit -at the "feat(domain): ReflowableDocument seam (TOC/anchors/search)"`

---

## Phase 3 — Switch ViewerType resolution (test-driven, pure)

### Task 4: `ViewerType.EPUB` → `NOVEL`, adjust resolution rule

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/model/ViewerType.kt`
- Modify: `domain/src/main/kotlin/com/komgareader/domain/usecase/ResolveViewerType.kt`
- Modify: `domain/src/test/kotlin/com/komgareader/domain/usecase/ResolveViewerTypeTest.kt`
- Modify: `docs/domain/viewer-type-resolution.md`, `.claude/skills/komga-viewer-type-resolution/SKILL.md`

- [ ] **Step 1: Failing tests** — tier 2 + map yield NOVEL

In `ResolveViewerTypeTest.kt` change the EPUB expectations to NOVEL and add:
```kotlin
@Test fun `step 2 — EPUB format yields NOVEL`() {
    val r = ResolveViewerType()
    val series = seriesFixture(override = null, dir = ReadingDirection.LTR)
    val book = bookFixture(format = BookFormat.EPUB)
    assertEquals(ViewerType.NOVEL, r(series, book, fallback = null))
}
@Test fun `map — content type NOVEL yields NOVEL`() {
    assertEquals(ViewerType.NOVEL, ResolveViewerType().forContentType(ContentType.NOVEL))
}
```
(Existing tests expecting `ViewerType.EPUB` → switch to `NOVEL` — fixtures `seriesFixture`/`bookFixture` as in the existing test.)

- [ ] **Step 2: Run, verify fail** — `./gradlew :domain:test --tests '*ResolveViewerTypeTest*'` → FAIL (EPUB ≠ NOVEL / `NOVEL` enum missing).

- [ ] **Step 3: Implement** — Enum + use case

`ViewerType.kt`:
```kotlin
enum class ViewerType { PAGED, WEBTOON, NOVEL, COMIC }
```
`ResolveViewerType.kt`: tier 2 `if (book.format == BookFormat.EPUB) return ViewerType.NOVEL` and `ContentType.NOVEL -> ViewerType.NOVEL`. **Order of the 6 tiers unchanged.**

- [ ] **Step 4: Run, verify pass** — `./gradlew :domain:test` → PASS (whole module, no remaining `ViewerType.EPUB` hits).

- [ ] **Step 5: Pull docs + skill along** — in both files `tier 2 → NOVEL`, `map: NOVEL→NOVEL`, "EPUB viewer removed".

- [ ] **Step 6: Commit** — `git commit -at the "feat(domain): ViewerType.NOVEL replaces EPUB in resolution + docs"`

---

## Phase 3.5 — Unify reader chrome base (refactor BEFORE the 4th reader)

> Four readers today share only `ReaderChromeOverlay` + (partly) `ReaderViewModel`.
> `ComicReaderViewModel` breaks ranks, every screen wires tap zones/HW keys/
> immersive/refresh itself → drift risk (on E-Ink: inconsistent refresh behavior).
> Before NOVEL joins as the fourth reader, extract a **thin shared layer**.
> Pure behavior-preserving refactor — existing reader tests +
> screenshots as safety net.

### Task 5a: Shared `ReaderChromeState` interface

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/reader/ReaderChromeState.kt`
- Modify: `ReaderViewModel.kt`, `ComicReaderViewModel.kt`

- [ ] **Step 1: Define the interface** — the shared chrome/navigation contract both VMs carry ad-hoc today:

```kotlin
interface ReaderChromeState {
    val chromeVisible: StateFlow<Boolean>
    fun toggleChrome()
    fun navigateTo(page: Int)
    fun onPageSettled(page: Int)
}
```

- [ ] **Step 2: Let both VMs implement it** — `ReaderViewModel : …, ReaderChromeState` and `ComicReaderViewModel : …, ReaderChromeState`. Existing members fulfill the contract (adjust visibility if needed). No behavior change.

- [ ] **Step 3: Build green** — `./gradlew :app:assembleDebug`. Existing reader instrumented tests run unchanged.

- [ ] **Step 4: Commit** — `git commit -at the "refactor(reader): shared ReaderChromeState interface"`

### Task 5b: `ReaderScaffold` composable + migrate existing screens

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/reader/ReaderScaffold.kt`
- Modify: `PagedReaderScreen.kt`, `WebtoonReaderScreen.kt`, `ComicReaderScreen.kt`

- [ ] **Step 1: Build the scaffold** — encapsulates the today 3–4× duplicated chrome mechanics **in one place**:

```kotlin
@Composable
fun ReaderScaffold(
    chrome: ReaderChromeState,
    title: String,
    onBack: () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    content: @Composable () -> Unit,
)
```
Contains: tap zones (left/right = `onPrev`/`onNext`, center = `chrome.toggleChrome()`), immersive mode, `ReaderChromeOverlay(visible, title, onBack)`, optional status footer slot, HW key routing → `onPrev`/`onNext`. **No animation** (`LocalEinkMode`-gated, rule `animation-gating`).

- [ ] **Step 2: Switch Paged/Webtoon/Comic to `ReaderScaffold`** — replace the hand-made `detectTapGestures`/overlay blocks per screen with `ReaderScaffold { … }`. Behavior identical.

- [ ] **Step 3: Build + screenshot comparison** — `./gradlew :app:assembleDebug`; per reader bars-toggle + paging + refresh as before (emulator/Boox screenshot).

- [ ] **Step 4: Commit** — `git commit -at the "refactor(reader): ReaderScaffold encapsulates tap/HW/overlay/footer for all readers"`

---

## Phase 4 — Reflow engine adapter + reader screen (paged)

### Task 5: `CrengineDocument : ReflowableDocument` (adapter via JNI)

**Files:**
- Create: `render-crengine/src/main/kotlin/com/komgareader/render/crengine/CrengineDocument.kt`
- Create: `render-crengine/src/main/kotlin/com/komgareader/render/crengine/ReflowCss.kt` (pure mapping)
- Test: `render-crengine/src/test/kotlin/com/komgareader/render/crengine/ReflowCssTest.kt`

- [ ] **Step 1: Failing test** — `ReflowConfig → crengine properties` (pure, no JNI)

```kotlin
class ReflowCssTest {
    @Test fun `justify + lineHeight are passed through to properties`() {
        val p = ReflowCss.toProperties(ReflowConfig.DEFAULT.copy(lineHeight = 1.5f, textAlign = TextAlign.JUSTIFY))
        assertEquals("justify", p["crengine.style.text-align"])
        assertEquals("150", p["crengine.style.line-height"])  // % as integer
    }
    @Test fun `hyphenation off sets none`() {
        val p = ReflowCss.toProperties(ReflowConfig.DEFAULT.copy(hyphenation = Hyphenation.Off))
        assertEquals("@none", p["crengine.hyphenation.dictionary"])
    }
}
```

- [ ] **Step 2: Run, verify fail** → FAIL.

- [ ] **Step 3: Implement** — `ReflowCss.toProperties(cfg): Map<String,String>` (pure function: em→font-size, lineHeight→%, margins, font-family, align, hyph dict). `CrengineDocument` calls `nativeApplyProperties` + `nativeRender…` and implements `ReflowableDocument` (xpointer from `nativeGetXPointer`, TOC from `nativeGetToc`, search from `nativeFind`).

- [ ] **Step 4: Run, verify pass** → PASS (`./gradlew :render-crengine:test --tests '*ReflowCssTest*'`).

- [ ] **Step 5: Instrumented test** — real reflow: after `applyLayout(fontSizeEm=2.0)` the `pageCount()` changes vs. `1.0`. Run: `./gradlew :render-crengine:connectedDebugAndroidTest`. Expectation: PASS.

- [ ] **Step 6: Commit** — `git commit -at the "feat(render-crengine): CrengineDocument + ReflowCss mapping"`

### Task 6: `NovelReaderScreen` (paged, eink-ui) + dispatch

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/reader/NovelReaderScreen.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ViewerMode.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ReaderRoute.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/reader/ReaderViewModel.kt`
- Delete: `app/src/main/kotlin/com/komgareader/app/ui/reader/EpubReaderScreen.kt`

- [ ] **Step 1: Extend `ViewerMode`** — `enum class ViewerMode { PAGED, WEBTOON, COMIC, NOVEL }`.

- [ ] **Step 2: `NovelReaderScreen` via `ReaderScaffold`** — no own tap/HW/overlay anymore, but `ReaderScaffold(chrome = novelVm, …, onPrev/onNext, footer = { NovelFooter(...) }) { FilteredReaderImage(renderPage(currentIndex)) }`. `NovelReaderViewModel : ReaderChromeState` (same base as the other three). Page turn/re-layout = full refresh via `refresher`. UI per `komga-eink-ui` (flat, 1.5px border, Lucide via `AppIcons`). Animation gated (`animation-gating`).

- [ ] **Step 3: Switch `ReaderRoute`** — replace the `ReaderContent.Rendered`→`EpubReaderScreen` branch with `NovelReaderScreen`; `ReaderViewModel.renderEpubPage` → `renderNovelPage` (via `ReflowableDocument`). Delete `EpubReaderScreen.kt`.

- [ ] **Step 4: Build + instrumented smoke** — `./gradlew :app:assembleDebug` green; reader opens a novel from the local test Komga and renders page 1.

- [ ] **Step 5: Commit** — `git commit -at the "feat(app): NovelReaderScreen (paged) replaces EpubReaderScreen"`

---

## Phase 5 — Typo panel + global settings (test-driven for persistence)

### Task 7: Global `ReflowConfig` persistence (settings pattern `webtoonOverlapPercent`)

**Files:**
- Modify: `domain/src/main/kotlin/com/komgareader/domain/repository/SettingsRepository.kt`
- Modify: `data/src/main/kotlin/com/komgareader/data/repository/RoomSettingsRepository.kt`
- Test: `data/src/test/kotlin/com/komgareader/data/repository/RoomSettingsRepositoryTest.kt`

- [ ] **Step 1: Failing test** — reflow settings round-trip (exactly the `webtoonOverlapPercent` pattern)

```kotlin
@Test fun `novel fontSizeEm persists and reads back`() = runTest {
    repo.setNovelFontSizeEm(1.4f)
    assertEquals(1.4f, repo.novelFontSizeEm.first())
}
```
(Analogous per control: lineHeight, marginPreset, fontFamily, textAlign, hyphenationLang.)

- [ ] **Step 2: Run, verify fail** → FAIL.

- [ ] **Step 3: Implement** — per control `val novelX: Flow<…>` + `suspend fun setNovelX(...)` in the interface; `RoomSettingsRepository` with key constants + defaults (exactly like `KEY_WEBTOON_OVERLAP_PERCENT`).

- [ ] **Step 4: Run, verify pass** → PASS (`./gradlew :data:test --tests '*RoomSettingsRepositoryTest*'`).

- [ ] **Step 5: Commit** — `git commit -at the "feat(settings): global novel typo settings persisted"`

### Task 8: Typo panel UI (BaseDialog, eink-ui, i18n)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/reader/NovelTypoPanel.kt`
- Modify: `app/.../i18n/` (DE+EN keys), `AppIcons` registry (if icon missing)

- [ ] **Step 1: Build the panel** — `BaseDialog`/bottom sheet, controls per setting (font size ±, line height, margins, font select, left/justify, hyphenation on/off). Change → ViewModel → `applyLayout` → full refresh. Texts via `i18n` (DE+EN, real umlauts, compile-time parity). No animation (gated).

- [ ] **Step 2: Build + Boox/emulator screenshot** — panel opens, font-size change visible (page count changes), position stays.

- [ ] **Step 3: Commit** — `git commit -at the "feat(app): novel typo panel (eink-ui, i18n)"`

---

## Phase 6 — Progress (xpointer) + Komga %-sync (test-driven)

### Task 9: `novel_progress` table (Room, recreate migration)

**Files:**
- Create: `data/src/main/kotlin/com/komgareader/data/db/NovelProgressEntity.kt` + DAO
- Modify: `data/src/main/kotlin/com/komgareader/data/db/AppDatabase.kt` (version 11 → 12, migration)
- Test: `data/src/test/kotlin/com/komgareader/data/db/NovelProgressDaoTest.kt`

- [ ] **Step 1: Failing test** — upsert + read-back (anchor + fraction + dirty)

```kotlin
@Test fun `upsert saves anchor and fraction`() = runTest {
    dao.upsert(NovelProgressEntity(sourceId = 1, bookId = "b1", anchor = "/body/1/3", fraction = 0.42f, dirty = true, updatedAt = 0))
    val p = dao.get(1, "b1")!!
    assertEquals("/body/1/3", p.anchor); assertEquals(0.42f, p.fraction)
}
```

- [ ] **Step 2: Run, verify fail** → FAIL.

- [ ] **Step 3: Implement** — entity (PK `sourceId`+`bookId`), DAO (`upsert`/`get`/`dirtyEntries`). `AppDatabase` version 12; migration **recreate-table pattern** (rule `room-migration-destructive-pitfall`, no `ALTER ADD COLUMN+DEFAULT`); keep `onOpen` self-healing.

- [ ] **Step 4: Run, verify pass** → PASS. Additionally migration instrumented test 11→12 (no wipe).

- [ ] **Step 5: Commit** — `git commit -at the "feat(data): novel_progress (xpointer) + migration 11->12"`

### Task 10: Progress mapper xpointer ↔ Komga-% (test-driven, pure) + sync hookup

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/usecase/NovelProgressMapper.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/usecase/NovelProgressMapperTest.kt`
- Modify: sync queue hookup (like the existing progress push via `SyncingSource.pushProgress`)

- [ ] **Step 1: Failing test** — fraction ↔ ReadProgress, empty/null clean

```kotlin
@Test fun `fraction becomes totalProgression in percent`() {
    val rp = NovelProgressMapper.toReadProgress(fraction = 0.5f)
    assertEquals(0.5f, rp.totalProgression)
}
@Test fun `missing anchor falls back to fraction seek`() {
    assertEquals(0.5f, NovelProgressMapper.resumeFraction(anchor = null, fraction = 0.5f))
}
```

- [ ] **Step 2: Run, verify fail** → FAIL.

- [ ] **Step 3: Implement** — pure functions: `toReadProgress(fraction)`, `resumeFraction(anchor, fraction)`. Anchor = local resume (exact), fraction = Komga sync (coarse). Push via existing sync queue (`dirty`→`pushProgress`), pull → `seekToProgress`.

- [ ] **Step 4: Run, verify pass** → PASS.

- [ ] **Step 5: E2E** — read a novel → `dirty` → %-push to local test Komga; app restart → resume via xpointer exact; other device simulated → coarse %-seek.

- [ ] **Step 6: Commit** — `git commit -at the "feat(sync): novel progress xpointer local + %-sync to Komga"`

---

## Phase 7 — TOC · footer · full-text search · go-to-%

### Task 11: Status footer + TOC

**Files:**
- Create: `app/.../reader/NovelFooter.kt`, `app/.../reader/NovelTocPanel.kt`
- Modify: `NovelReaderScreen.kt`, i18n

- [ ] **Step 1: Footer** — %, page (current pagination), chapter title; via `i18n`; flat, no shadow.
- [ ] **Step 2: TOC panel** — `chapters()` → list → `seekToAnchor` → full refresh. `BaseDialog`.
- [ ] **Step 3: Build + screenshot** — footer shows chapter, TOC jump lands correctly.
- [ ] **Step 4: Commit** — `git commit -at the "feat(app): novel footer + TOC"`

### Task 12: Full-text search + go-to-%

**Files:**
- Create: `app/.../reader/NovelSearchPanel.kt`
- Modify: `NovelReaderScreen.kt`, i18n

- [ ] **Step 1: Search panel** — input → `search(query)` → hit list (snippet) → `seekToAnchor`. "Go to %" → `seekToProgress`.
- [ ] **Step 2: Build + smoke** — search hit jumps to the right place; %-jump roughly correct.
- [ ] **Step 3: Commit** — `git commit -at the "feat(app): novel full-text search + go-to-%"`

---

## Phase 8 — Fonts/hyphenation + license/provenance final

### Task 13: Bundle fonts + hyph patterns + document

**Files:**
- Create: `render-crengine/src/main/assets/fonts/` (2–3 fonts), `…/hyph/` (DE+EN)
- Create/Modify: `NOTICE`, provenance file (`tools/crengine/PROVENANCE.md` or similar)

- [ ] **Step 1: Choose + bundle fonts** — serif (Literata/Bitter) + sans, OFL-licensed. Register with crengine (`nativeRegisterFont`).
- [ ] **Step 2: Bundle hyph patterns DE+EN**, couple to `Hyphenation.Language`.
- [ ] **Step 3: Provenance** — per asset name/URL/license(SPDX)/version/collection date (rule `data-provenance`); finalize the crengine entry from Phase 0; extend `NOTICE`.
- [ ] **Step 4: E2E on Boox** — render a novel with chosen font + DE hyphenation, check justification without "rivers" (screenshot).
- [ ] **Step 5: Commit** — `git commit -at the "feat(render-crengine): fonts + hyphenation + provenance/NOTICE"`

---

## STATUS: ✅ COMPLETE (2026-06-08)

All phases built, final code review + fixes, **E2E on real Boox passed**
(real EPUB → reflowed prose, font size→reflow persisted, TOC/search/resume).
Emulator confirmed app flow + the expected arm64 engine boundary. Branch
`feat/novel-reflow-reader`, not yet merged.

**Open follow-ups (non-blocking):** (1) `:render-crengine` instrumented batch
flaky on process-wide engine singleton (green individually) → CI hardening; (2)
rename `EpubReaderScreen` → `OfflineRenderedReaderScreen` (it is the offline reader for
all formats, not EPUB-only); (3) x86_64 prefix if emulator engine runs desired.

## Final checks

- [ ] `./gradlew test` (all modules) green.
- [ ] `./gradlew :app:assembleDebug` green; note APK size growth (risk R3).
- [ ] No remaining `ViewerType.EPUB` / `EpubReaderScreen` hits (`grep -r`).
- [ ] `komga-viewer-type-resolution` skill + `docs/domain/viewer-type-resolution.md` current.
- [ ] `NOTICE`/provenance complete (crengine + fonts + hyph).
- [ ] E2E against local test Komga + Boox screenshot of typo quality as "done" proof.
