# Phase 1 · Plan 4b/… — render-core (MuPDF) implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: subagent-driven-development / executing-plans. Checkbox steps.

**Goal:** A `:render-core` Android module that implements the domain seam `Document`/`DocumentFactory` with MuPDF: bytes of a cbz/cbr/pdf/epub → rendered page (`RenderedPage`, ARGB pixels). Verified by an **instrumented test on the emulator** that renders real fixtures of all three formats.

**Architecture:** MuPDF comes as the official prebuilt AAR `com.artifex.mupdf:fitz:1.27.1` (from `https://maven.ghostscript.com`, AGPL, all ABIs, NDK-ready — no own NDK build). `MupdfDocument` implements the Android-free `Document` interface from `:domain`: renders via `AndroidDrawDevice.drawPage(page, dpi) → android.graphics.Bitmap`, extracts the pixels into an `IntArray` and returns them as `RenderedPage` — so the domain model stays free of `Bitmap`. Engine suitability is already proven by the host spike (plan 1.2); here it is only about the Android integration.

**Tech stack:** Android library (AGP 8.7.2) · MuPDF fitz 1.27.1 · `:domain` · androidx.test (instrumented).

## Render API (MuPDF fitz, verified)
- `com.artifex.mupdf.fitz.Document.openDocument(bytes: ByteArray, magic: String)` — `magic` = file-extension hint (`.cbz`/`.cbr`/`.pdf`/`.epub`).
- `doc.countPages(): Int`, `doc.loadPage(i): Page`, `page.getBounds(): Rect`.
- `com.artifex.mupdf.fitz.android.AndroidDrawDevice.drawPage(page, dpi: Float, rotate: Int): Bitmap` (ARGB_8888). `dpi = 72 * zoom` (72dpi = 1:1).
- All native objects (`Document`, `Page`) need explicit `destroy()`.

## Emulator
AVD `eink_test` (Android 14, x86_64) is booted (`adb devices` → `emulator-5554 device`). Instrumented tests run via `./gradlew :render-core:connectedDebugAndroidTest`.

---

### Task 0: Module `:render-core` + MuPDF repo/dependency

**Files:** Modify `settings.gradle.kts`, `gradle/libs.versions.toml`; Create `render-core/build.gradle.kts`, `render-core/src/main/AndroidManifest.xml`.

- [ ] **Step 1: MuPDF repo in settings.gradle.kts**

In `settings.gradle.kts`, in the `dependencyResolutionManagement { repositories { ... } }` block, add (before `google()`):
```kotlin
        maven { url = uri("https://maven.ghostscript.com") }
```
And add `include(":render-core")`.

- [ ] **Step 2: Version catalog**

In `gradle/libs.versions.toml` under `[versions]`: `mupdf = "1.27.1"`, `androidxTestRunner = "1.6.2"`, `androidxTestExt = "1.2.1"`.
Under `[libraries]`:
```toml
mupdf-fitz = { module = "com.artifex.mupdf:fitz", version.ref = "mupdf" }
androidx-test-runner = { module = "androidx.test:runner", version.ref = "androidxTestRunner" }
androidx-test-ext-junit = { module = "androidx.test.ext:junit", version.ref = "androidxTestExt" }
```

- [ ] **Step 3: Module build**

Create `render-core/build.gradle.kts`:
```kotlin
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.komgareader.render"
    compileSdk = 34
    defaultConfig {
        minSdk = 28
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":domain"))
    implementation(libs.mupdf.fitz)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
```

Add `android-library` plugin to `gradle/libs.versions.toml` `[plugins]` if missing:
```toml
android-library = { id = "com.android.library", version.ref = "agp" }
```

Create `render-core/src/main/AndroidManifest.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest />
```

- [ ] **Step 4: Verify build** — `./gradlew :render-core:assembleDebug` → BUILD SUCCESSFUL (downloads the 20 MB AAR).

- [ ] **Step 5: Commit** — `git add settings.gradle.kts gradle/libs.versions.toml render-core/build.gradle.kts render-core/src/main/AndroidManifest.xml && git commit -m "build: :render-core with MuPDF fitz 1.27.1 (prebuilt AAR)"`

---

### Task 1: Domain — extend `DocumentFactory.open` with a format hint

The domain interface needs the format hint so the renderer can distinguish cbz vs. epub (both ZIP).

**Files:** Modify `domain/src/main/kotlin/com/komgareader/domain/render/Document.kt`.

- [ ] **Step 1: Change signature**

In `Document.kt`, replace the `DocumentFactory`:
```kotlin
/** Opens a document from raw bytes. [formatHint] = file extension (e.g. ".cbz"). */
interface DocumentFactory {
    fun open(bytes: ByteArray, formatHint: String): Document
}
```

- [ ] **Step 2: Keep domain tests green** — `./gradlew :domain:test` → 17 green (no implementation affected). Commit: `git add domain/src/main/kotlin/com/komgareader/domain/render/Document.kt && git commit -m "refactor(domain): DocumentFactory.open with format hint"`

---

### Task 2: MupdfDocument + MupdfDocumentFactory

**Files:** Create `render-core/src/main/kotlin/com/komgareader/render/mupdf/MupdfDocument.kt`.

- [ ] **Step 1: Implement**

Create `MupdfDocument.kt`:
```kotlin
package com.komgareader.render.mupdf

import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import com.komgareader.domain.render.Document
import com.komgareader.domain.render.DocumentFactory
import com.komgareader.domain.render.PageSize
import com.komgareader.domain.render.RenderedPage
import com.artifex.mupdf.fitz.Document as FitzDocument

/**
 * MuPDF implementation of the render seam. Holds a native Fitz document; renders
 * pages into an Android bitmap and extracts the pixels into a [RenderedPage],
 * so the domain model stays Android-free. Not thread-safe — one instance per
 * reading flow; [close] releases the native resources.
 */
class MupdfDocument(bytes: ByteArray, formatHint: String) : Document {

    private val doc: FitzDocument = FitzDocument.openDocument(bytes, formatHint)

    override fun pageCount(): Int = doc.countPages()

    override fun pageSize(index: Int): PageSize {
        val page = doc.loadPage(index)
        try {
            val b = page.bounds
            return PageSize(width = (b.x1 - b.x0).toInt(), height = (b.y1 - b.y0).toInt())
        } finally {
            page.destroy()
        }
    }

    override fun renderPage(index: Int, zoom: Float, rotation: Int): RenderedPage {
        val page = doc.loadPage(index)
        try {
            val bitmap = AndroidDrawDevice.drawPage(page, 72f * zoom, rotation)
            try {
                val w = bitmap.width
                val h = bitmap.height
                val pixels = IntArray(w * h)
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                return RenderedPage(width = w, height = h, pixels = pixels)
            } finally {
                bitmap.recycle()
            }
        } finally {
            page.destroy()
        }
    }

    override fun close() = doc.destroy()
}

/** Opens MuPDF documents from bytes. */
class MupdfDocumentFactory : DocumentFactory {
    override fun open(bytes: ByteArray, formatHint: String): Document =
        MupdfDocument(bytes, formatHint)
}
```

- [ ] **Step 2: Compile** — `./gradlew :render-core:compileDebugKotlin` → SUCCESSFUL. Commit: `git add render-core/src/main/kotlin/ && git commit -m "feat(render): MupdfDocument + Factory (Document seam)"`

---

### Task 3: Instrumented E2E on the emulator (renders all 3 formats)

**Files:**
- Create: `tools/spikes/mupdf/make_fixtures.py`
- Create (generated): `render-core/src/androidTest/assets/sample.cbz`, `sample.pdf`, `sample.epub`
- Create: `render-core/src/androidTest/kotlin/com/komgareader/render/mupdf/MupdfRenderInstrumentedTest.kt`

- [ ] **Step 1: Fixture generator**

Create `tools/spikes/mupdf/make_fixtures.py` — writes the three test files into a target directory. Reuse the image/CBZ/PDF/EPUB generation from `render_spike.py` (same logic), but without rendering/deleting. Signature: `python3 make_fixtures.py <target-dir>` generates `sample.cbz`, `sample.pdf`, `sample.epub`.
```python
#!/usr/bin/env python3
"""Generates CBZ/PDF/EPUB test fixtures in <target-dir> (for instrumented tests)."""
import io, sys, zipfile
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

PAGE_W, PAGE_H = 800, 1200


def _page(label: str, n: int) -> Image.Image:
    img = Image.new("RGB", (PAGE_W, PAGE_H), "white")
    d = ImageDraw.Draw(img)
    d.rectangle([10, 10, PAGE_W - 10, PAGE_H - 10], outline="black", width=6)
    d.rectangle([40, 40, PAGE_W - 40, 160], fill="black")
    for i in range(6):
        y = 220 + i * 150
        d.rectangle([60, y, PAGE_W - 60, y + 90], fill=(20, 20, 20))
    d.text((60, 90), f"{label} page {n}", fill="white", font=ImageFont.load_default())
    return img


def make_cbz(p: Path):
    with zipfile.ZipFile(p, "w", zipfile.ZIP_DEFLATED) as z:
        for n in (1, 2):
            buf = io.BytesIO(); _page("CBZ", n).save(buf, "PNG"); z.writestr(f"p{n:02d}.png", buf.getvalue())


def make_pdf(p: Path):
    _page("PDF", 1).save(p, "PDF", save_all=True, append_images=[_page("PDF", 2)], resolution=72.0)


def make_epub(p: Path):
    container = '<?xml version="1.0"?>\n<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>'
    opf = '<?xml version="1.0" encoding="utf-8"?>\n<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="b"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="b">urn:uuid:fx</dc:identifier><dc:title>FX</dc:title><dc:language>de</dc:language></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="c1"/></spine></package>'
    nav = '<?xml version="1.0" encoding="utf-8"?>\n<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>n</title></head><body><nav epub:type="toc"><ol><li><a href="c1.xhtml">K1</a></li></ol></nav></body></html>'
    para = ("The sun rose over the crumbling tower. " * 14)
    c1 = f'<?xml version="1.0" encoding="utf-8"?>\n<html xmlns="http://www.w3.org/1999/xhtml"><head><title>K1</title></head><body><h1>Chapter 1</h1><p>{para}</p><p>{para}</p></body></html>'
    with zipfile.ZipFile(p, "w") as z:
        zi = zipfile.ZipInfo("mimetype"); zi.compress_type = zipfile.ZIP_STORED
        z.writestr(zi, "application/epub+zip")
        z.writestr("META-INF/container.xml", container)
        z.writestr("OEBPS/content.opf", opf)
        z.writestr("OEBPS/nav.xhtml", nav)
        z.writestr("OEBPS/c1.xhtml", c1)


def main() -> int:
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    make_cbz(out / "sample.cbz"); make_pdf(out / "sample.pdf"); make_epub(out / "sample.epub")
    print(f"Fixtures in {out}: {[p.name for p in out.iterdir()]}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
```

- [ ] **Step 2: Generate fixtures**
Run: `python3 tools/spikes/mupdf/make_fixtures.py render-core/src/androidTest/assets`
Expected: generates `sample.cbz`, `sample.pdf`, `sample.epub` in the assets folder. (These binary files are checked in.)

- [ ] **Step 3: Instrumented test**

Create `render-core/src/androidTest/kotlin/com/komgareader/render/mupdf/MupdfRenderInstrumentedTest.kt`:
```kotlin
package com.komgareader.render.mupdf

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * E2E on the device: renders one real fixture per format with MuPDF and checks
 * that page 0 has plausible dimensions and is not empty (dark pixels present).
 */
@RunWith(AndroidJUnit4::class)
class MupdfRenderInstrumentedTest {

    private val factory = MupdfDocumentFactory()

    private fun assetBytes(name: String): ByteArray =
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { it.readBytes() }

    private fun renderFirstPage(asset: String, hint: String) {
        factory.open(assetBytes(asset), hint).use { doc ->
            assertTrue("page count > 0 for $asset", doc.pageCount() > 0)
            val page = doc.renderPage(index = 0, zoom = 2f, rotation = 0)
            assertTrue("width > 100 for $asset", page.width > 100)
            assertTrue("height > 100 for $asset", page.height > 100)
            val darkPixels = page.pixels.count { argb ->
                val r = (argb shr 16) and 0xff; val g = (argb shr 8) and 0xff; val b = argb and 0xff
                (r + g + b) / 3 < 80
            }
            assertTrue("not empty (dark pixels) for $asset, was $darkPixels", darkPixels > 300)
        }
    }

    @Test fun renders_cbz() = renderFirstPage("sample.cbz", ".cbz")
    @Test fun renders_pdf() = renderFirstPage("sample.pdf", ".pdf")
    @Test fun renders_epub() = renderFirstPage("sample.epub", ".epub")
}
```

- [ ] **Step 4: Run the instrumented test on the emulator**
Run: `./gradlew :render-core:connectedDebugAndroidTest`
Expected: BUILD SUCCESSFUL, 3 tests green (cbz/pdf/epub rendered). Result HTML under `render-core/build/reports/androidTests/connected/`.
If a test fails: check logcat/stacktrace — common causes: wrong `formatHint`, missing `libc++_shared` (the AAR should bring it), asset not found.

- [ ] **Step 5: Commit**
```bash
git add tools/spikes/mupdf/make_fixtures.py render-core/src/androidTest/
git commit -m "test(render): instrumented E2E renders CBZ/PDF/EPUB on emulator"
```

---

## Self-Review note (author)
- **Spec coverage:** §6 Seam B (MuPDF→Bitmap, `Document` impl) → tasks 0,2; format hint for cbz/epub disambiguation → task 1; real device verification → task 3.
- **Deliberately deferred:** thread safety/locking of the native context (the reader uses one instance per reading flow; real prefetch threading comes with the page cache in 1.4e), EPUB reflow fine-tuning, RefreshScheduler wiring (1.4e). `pageSize` returns point bounds rounded — good enough for layout, fine details later.
- **Risk/mitigated:** MuPDF engine suitability already proven in 1.2; here only Android integration. The AAR ships `.so` for x86_64 (emulator) and arm64-v8a (Boox) → runs on both.
