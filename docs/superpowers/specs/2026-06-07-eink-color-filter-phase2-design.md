# Design: E-Ink Color Filter Phase 2 — pixels Pipeline

**Date:** 2026-06-07
**Branch:** `feat/eink-color-filter`
**Status:** Design approved, implementation pending
**Builds on:** `2026-06-06-eink-color-filter-design.md` (Phase 1, done)

## Purpose

Phase 1 compensates the Kaleido-3 color loss with a linear 4×5 ColorMatrix
(saturation/contrast/brightness) — as a Compose `colorFilter` at draw time, GPU-cheap,
on every image. That covers ~80%, but by design cannot do non-linear or
neighborhood-based operations.

Phase 2 adds four deliberately compute-/battery-intensive operations for visibly better
reproduction on the reader screen:

- **Gamma correction** — non-linear midtone lift (Kaleido looks flat/dark).
- **Levels correction** — black point/white point stretch the dynamic range.
- **Unsharp mask** — edge sharpening against the CFA softening effect.
- **Dithering** — error diffusion/ordered against banding and CFA grid.

The goal of the feature is **evaluation**: the user wants to see whether the result
justifies the extra battery consumption. Hence: fully switchable, neutral by default,
expensive only where it matters (while reading), never while browsing.

## Guiding principle — stages skippable depending on context

The expensive pixel processing must **never** slow down scrolling through the library.
Three contexts, three depths:

| Context | Applied stages | Mechanics |
|---|---|---|
| **Browsing (cover in lib/detail)** | linear only (sat/contrast/brightness) | GPU `colorFilter` (Phase 1, unchanged) |
| **Reader (paged/webtoon/EPUB)** | full pipeline (linear → levels → gamma → unsharp → dither) | pixel kernel on the bitmap |
| **Settings preview cover** | full pipeline (demo) | pixel kernel on the small bitmap, live |

A **neutral** stage (e.g. `gamma==1`) is skipped in the kernel (identity) — the
pipeline only costs what is actually set. Covers never go through the kernel.

## Architecture — one new seam, same wrappers

Phase 1 docks as a GPU `colorFilter` onto `FilteredAsyncImage`/`FilteredImage`. Phase 2 cannot
do that (gamma/unsharp/dither are not representable as a 4×5 matrix) and needs real
pixels. Solution: a **pure pixel kernel** in `domain` (no Android/Compose import),
that processes an ARGB `IntArray` in place. Above it, two docking points in the `app` module.

```
ColorProfile ── needsPixelPipeline? ──────┐
   no → toColorFilterOrNull() (matrix)      │  yes → applyPixelPipeline(IntArray, w, h, profile)
        ↓ GPU                               ↓ CPU
   Cover (lib/detail) — always cheap   Reader pages (all 3 viewers):
                                        · Coil transformation  (Komga streaming pages, AsyncImage)
                                        · Bitmap post-process  (MuPDF EPUB/PDF, FilteredImage)
                                        · Settings preview    (demo on the sample cover)
```

- **Cover path stays exactly like Phase 1:** `FilteredAsyncImage` at cover positions reads
  `LocalImageFilter` (GPU matrix). No intervention, no kernel — scrolling stays just as fast.
- **Reader path decides:** if `profile.needsPixelPipeline`, the page bitmap is sent through
  the kernel (incl. the linear stage, one pass) and rendered with `colorFilter = null`.
  Otherwise GPU matrix as before. **No double application.**
- **Kernel is the single source of truth** for the full order. The GPU matrix path
  and the kernel's linear stage use the same `buildColorMatrix` math (DRY).

### Reader page wrappers (new entry point)

The existing wrappers get reader variants that opt into the pixel pipeline:

- `FilteredReaderImage(bitmap, …)` — MuPDF bitmap (EPUB/PDF). If `needsPixelPipeline`:
  copy bitmap → `getPixels` → `applyPixelPipeline` → `setPixels` → render unfiltered.
  Otherwise like `FilteredImage` (GPU matrix).
- Coil pages (paged/webtoon stream Komga-ready page images via Coil): a Coil
  `Transformation` (`ColorPipelineTransformation`) that applies the same kernel to the decoded
  bitmap, **keyed** on the profile values (Coil cache key → computed once per
  image+profile, then cached). Only attached to reader page requests, not to covers.

Cover positions stay on `FilteredAsyncImage`/`FilteredImage` (GPU matrix only).

## pixels kernel — `domain/color/PixelPipeline.kt` (pure Kotlin)

```kotlin
/**
 * Processes ARGB pixels in place with the full filter pipeline. Order:
 * linear (sat→contrast→brightness) → levels → gamma → unsharp mask → dithering.
 * Neutral stages are skipped. Pure Kotlin, testable without Android.
 */
fun applyPixelPipeline(pixels: IntArray, width: Int, height: Int, profile: ColorProfile)
```

**Stages (in this order):**

1. **Linear** — apply `buildColorMatrix(sat, contrast, brightness)` per pixel
   (RGB separate, clamped 0..255). Identical to the GPU matrix, only on CPU. Skipped
   when the linear part is neutral.
2. **Levels** — black point `bp` (0..0.4), white point `wp` (0.6..1): `out = (in − bp·255) / ((wp−bp)·255) · 255`, clamped. Per channel. Skipped when `bp==0 && wp==1`.
3. **Gamma** — `out = 255·(in/255)^(1/gamma)` as a prebuilt 256-entry LUT (built once per
   profile application, then lookup only). Skipped when `gamma==1`.
4. **Unsharp mask** — box blur with radius `r` (1..3) on a bitmap copy, then
   `out = clamp(in + amount·(in − blur))`. Skipped when `amount==0`. Most battery-intensive stage.
5. **Dithering** — last (closest to the display). `ditherMode`:
   - `FLOYD_STEINBERG` — error diffusion (sequential), quantizes to `ditherLevels` levels/channel.
   - `ORDERED` — Bayer 4×4 threshold matrix (parallelizable, cheaper), quantizes to `ditherLevels`.
   - `NONE` — skipped.

Helper `buildGammaLut(gamma): IntArray` (256) separate + testable.

## Data model — `ColorProfile` grows (neutral defaults)

`domain/model/ColorProfile.kt` gets new fields with neutral defaults — existing
profiles (including custom ones in the DB) remain unchanged:

```kotlin
enum class DitherMode { NONE, FLOYD_STEINBERG, ORDERED }

data class ColorProfile(
    val id: Long,
    val name: String,
    val saturation: Float,
    val contrast: Float,
    val brightness: Float,
    // Phase 2 — all neutral:
    val blackPoint: Float = 0f,       // 0.0..0.4
    val whitePoint: Float = 1f,       // 0.6..1.0
    val gamma: Float = 1f,            // 0.4..2.5
    val sharpenAmount: Float = 0f,    // 0.0..2.0
    val sharpenRadius: Int = 1,       // 1..3 (px)
    val ditherMode: DitherMode = DitherMode.NONE,
    val ditherLevels: Int = 16,       // 2..64, only effective when ditherMode != NONE
    val builtIn: Boolean,
) {
    val isLinearNeutral: Boolean get() = saturation == 1f && contrast == 1f && brightness == 0f
    val needsPixelPipeline: Boolean get() =
        blackPoint > 0f || whitePoint < 1f || gamma != 1f ||
        sharpenAmount > 0f || ditherMode != DitherMode.NONE
    /** True when the profile changes nothing at all (no filter needed). */
    val isNeutral: Boolean get() = isLinearNeutral && !needsPixelPipeline
}
```

`toColorFilterOrNull()` (GPU path, covers) continues to be based **only** on the linear part
(`isLinearNeutral`) — the Phase-2 fields are never touched by the cover path.

## Persistence (Room v7 → v8)

- **`ALTER TABLE color_profiles`** with the new columns with neutral defaults:
  `black_point REAL NOT NULL DEFAULT 0`, `white_point REAL NOT NULL DEFAULT 1`,
  `gamma REAL NOT NULL DEFAULT 1`, `sharpen_amount REAL NOT NULL DEFAULT 0`,
  `sharpen_radius INTEGER NOT NULL DEFAULT 1`, `dither_mode TEXT NOT NULL DEFAULT 'NONE'`,
  `dither_levels INTEGER NOT NULL DEFAULT 16`. Existing rows automatically become neutral.
- **Seed new built-in:** "Boox Go Color 7 — Full" with moderately tuned values
  (suggestion: `saturation=1.4, contrast=1.15, brightness=0.05, blackPoint=0.05, whitePoint=0.95,
  gamma=1.2, sharpenAmount=0.6, sharpenRadius=1, ditherMode=NONE`). Dither deliberately off in the
  default — the user switches it on themselves for experimenting. Active pointer **not**
  switched (the user's existing choice remains).
- `ColorProfileEntity` + `SEED_CALLBACK.onCreate` (fresh install) **and** migration
  (upgrade) must both know the new built-in + the new columns — watch for the same dual-seeding
  trap as in Phase 1.

## UI — editor extended with an "Advanced" section

`ColorFilterSettingsContent.kt`: the existing three `CompactStepperRow`s (saturation/contrast/
brightness) remain. Below, a new block, E-Ink conformant (flat, 1.5dp border, no animation,
labeled steppers):

1. **SectionHeader "Advanced"** (i18n).
2. **Steppers:** black point, white point, gamma, sharpen, sharpen radius (`CompactStepperRow`,
   step sizes sensibly per control: levels/gamma 0.05, sharpen 0.1, radius 1).
3. **Dither:** a `ChoiceRow`-style selection (Off / Floyd-Steinberg / Ordered) + levels stepper,
   only visible/active when mode ≠ Off.
4. **Hint line** (bodySmall, `onSurfaceVariant`): "Only applies while reading, not to library
   covers. Increases battery consumption." (i18n, DE+EN).

**Live preview:** the preview cover shows the **full** pipeline effect, recomputed immediately on every
stepper change (kernel on the ~240dp bitmap — small enough for smooth
feedback, even with Floyd-Steinberg). The preview locally overrides with the editor values
(like Phase 1), but calls the kernel instead of only the GPU filter.

Editor logic in `ColorFilterViewModel`: `EditState` grows by the new fields + update
functions (clamped to the ranges). `beginNewProfile`/`saveAsNew`/`updateExisting`
take over the new fields.

## i18n (DE + EN, real umlauts, compile-time parity)

New keys: `colorFilterAdvanced`, `colorFilterBlackPoint`, `colorFilterWhitePoint`,
`colorFilterGamma`, `colorFilterSharpen`, `colorFilterSharpenRadius`, `colorFilterDither`,
`colorFilterDitherNone`, `colorFilterDitherFloyd`, `colorFilterDitherOrdered`,
`colorFilterDitherLevels`, `colorFilterReaderOnlyHint`. Built-in name "Boox Go Color 7 — Full"
(proper name, not translated; "Full" localized where sensible).

## Tests

**Unit (test-driven, first — pure Kotlin):**
- `buildGammaLut`: anchor points (evident data) — `lut[0]==0`, `lut[255]==255`, `gamma=1` →
  identity (`lut[i]==i`), `gamma>1` lifts midtones (`lut[128] > 128`).
- `applyPixelPipeline`: identity with neutral profile (pixels unchanged); levels clipping
  (values below black point → 0, above white point → 255); linear part matches
  `buildColorMatrix`; unsharp increases local contrast at an edge; Floyd-Steinberg
  preserves the mean brightness of a gray field (sum ≈ before, ± quantum); Ordered is
  deterministic (same input → same output).
- `needsPixelPipeline`/`isNeutral`/`isLinearNeutral`: correct for neutral and set fields.
- `RoomColorProfileRepository`: CRUD incl. new fields (round-trip through DB).
- Migration v7 → v8: columns exist with neutral defaults; existing row stays neutral;
  new built-in "Boox Go Color 7 — Full" present; active pointer unchanged.

**E2E / visible (invariant 5):**
- profiles with Phase-2 values active → reader page (paged + EPUB) visibly processed,
  library cover **unchanged** linear (proof that covers do not go through the pipeline).
- Settings preview shows the full effect live while adjusting.
- Screenshot emulator `eink_test` (1264×1680@300); ideally real Boox via USB for Kaleido impression
  and battery/latency real-world impression.

## Provenance / license

No new external data sources. All algorithms (levels, gamma LUT, box blur/unsharp,
Floyd-Steinberg, Bayer ordered) are self-implemented, public-domain standard procedures.
License unchanged AGPL-3.0-or-later.

## Touched/new files (overview)

**New:**
- `domain/color/PixelPipeline.kt` (`applyPixelPipeline`, `buildGammaLut`) + test
- `domain/model/DitherMode.kt` (enum)
- `app/.../ui/components/FilteredReaderImage.kt` (reader bitmap wrapper with kernel)
- `app/.../color/ColorPipelineTransformation.kt` (Coil transformation for reader pages)

**Changed:**
- `domain/model/ColorProfile.kt` — new fields + `needsPixelPipeline`/`isLinearNeutral`
- `data/.../db/ColorProfileEntity.kt`, `ColorProfileDao.kt` — new columns
- `data/.../db/AppDatabase.kt` — v7→v8 + `MIGRATION_7_8` + seed new built-in + SEED_CALLBACK
- `data/.../repository/RoomColorProfileRepository.kt` — mapping new fields
- `app/.../ui/settings/ColorFilterSettingsContent.kt` — "Advanced" section + dither selection
- `app/.../ui/settings/ColorFilterViewModel.kt` — `EditState` + update/save functions
- Reader page call sites (paged/webtoon Coil requests, EPUB `FilteredImage`→`FilteredReaderImage`)
- `app/.../i18n/Strings.kt` — new keys (DE+EN)
```
