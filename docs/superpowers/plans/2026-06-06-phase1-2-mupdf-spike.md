# Phase 1 · Plan 2/4 — MuPDF engine spike

**Goal:** rescue the project's highest risk first — prove that MuPDF actually renders the three mandatory formats (CBZ/comic, PDF, EPUB/novel) to pixels, with a **working** end-to-end test.

**Approach:** `mutool` (MuPDF 1.23.10) is installed on the host — exactly the same engine that will later be bound via JNI on Android. Instead of waiting for a missing Android device, the spike renders the formats host-side and verifies the raster result. This proves engine suitability before a single line of JNI/NDK is written.

**Status:** ✅ COMPLETED (2026-06-06)

---

## Execution
Script: `tools/spikes/mupdf/render_spike.py` (Python + PIL + `mutool`).

1. Generates one fixture per format:
   - **CBZ**: ZIP of two generated PNG pages (comic/manga path).
   - **PDF**: two-page image PDF (scanned comic path).
   - **EPUB**: minimal valid EPUB3 with a text chapter (reflow path).
2. Renders page 1 of each file with `mutool draw -r 150 -o out.png <doc> 1`.
3. Checks per result: PNG exists, dimensions ≥ 200px, and contains real dark content (≥ 500 pixels < brightness 80) → not empty.

Run: `python3 tools/spikes/mupdf/render_spike.py` (exit 0 = all passed).

## Result (verified)
```
MuPDF: mutool version 1.23.10
Format Render   Detail
CBZ    OK       1250x1875, 1169398 dark pixels
PDF    OK       1667x2500, 2090406 dark pixels
EPUB   OK       875x1240,  84896 dark pixels
RESULT: ALL FORMATS PASSED ✓
```

## Conclusions
- **MuPDF covers all three formats from one engine** — the architecture assumption (one engine behind `Document`/Seam B) holds. EPUB is reflowed (875×1240 at 150 DPI, scaled appropriately), image formats at full resolution.
- The `Document.renderPage(...) → RenderedPage(ARGB)` abstraction is viable: `mutool draw` delivers a raster per page, exactly what the JNI wrapper will later copy into an `android.graphics.Bitmap`.

## Deliberately deferred to Plan 1.4 (device-bound)
- **Android JNI binding** (`:render-core` module, C++ wrapper around `fz_open_document_with_stream`/`fz_run_page` → ARGB pixmap, `external` Kotlin methods) and the **NDK build of libmupdf** as a `.so` per ABI. These can only be runtime-verified on a real device/emulator; they are built/linked with Plan 1.4, once reader UI + emulator target exist. Engine suitability itself is already proven by this spike, so the residual risk there is purely integration/build in nature, not "does MuPDF work at all".
