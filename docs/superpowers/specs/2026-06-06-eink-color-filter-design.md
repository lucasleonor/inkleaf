# Design: Central E-Ink colour filter

**Date:** 2026-06-06
**Branch:** `feat/eink-color-filter`
**Status:** Design approved, implementation pending

## Purpose

Apply a colour filter centrally to all images shown in the app (covers in library/series detail **and** reader pages
in all three viewers), so images arrive as true-to-original as possible on the
low-resolution Kaleido-3 E-Ink display (Onyx Boox Go Color 7 Gen2), taking its colour character into account.

Kaleido 3 background: colour filter array (CFA) over a monochrome panel → muted
saturation, small gamut, darker white, reduced dynamic range, effectively 150 PPI in colour mode. Countermeasure: raise saturation (compensates CFA loss), slightly raise
contrast, raise brightness/midtones.

## Scope (phases)

**Phase 1 (this spec): ColorMatrix.** Saturation, contrast, brightness (linear) as a
4×5 color matrix. Covers ~80 % of the Kaleido compensation. GPU-cheap, live, no bitmap copy.

**Phase 2 (later, not here): pixel pipeline.** Gamma/tone curve (real midtone lift),
unsharp mask, Floyd-Steinberg/ordered dithering against CFA raster. Hooks in behind the same
seam (bitmap post-process), the `ColorProfile` model grows via default fields. Only prepared here
via extensible interfaces, **not implemented** (YAGNI).

## Architecture — one seam

The ColorMatrix is applied as a Compose `colorFilter` parameter — it exists identically on
`AsyncImage` (Coil, cover + paged + webtoon) **and** `Image` (MuPDF bitmap, EPUB/PDF).
Therefore in phase 1: **no Coil interceptor, no bitmap copy, no MuPDF intervention.**

```
KomgaReaderTheme / app root
  └─ CompositionLocal  LocalImageFilter: ColorFilter?      (from the active ColorProfile)
       ↓ reads
  FilteredAsyncImage  /  FilteredImage    (thin wrappers = the only image entry points)
       ↓ colorFilter = LocalImageFilter.current
  LibraryScreen · SeriesDetailScreen · PagedReaderScreen · WebtoonReaderScreen · EpubReaderScreen
```

- **Wrapper principle:** all 5 existing image call sites are switched to `FilteredAsyncImage`
  or `FilteredImage`. The wrappers read `LocalImageFilter` and pass `colorFilter` through — otherwise identical to the Coil `AsyncImage`/Compose `Image` API (all existing parameters passed through). The only place the filter docks → DRY, one seam.
- **`null` = no filter:** the "Off" profile yields `null` → wrapper renders unfiltered
  (no overhead, identical to before).
- **Device-agnostic:** the matrix is just numbers, runs on any HW. Not HW-gated. The
  default profile is Kaleido-tuned, but the mechanics are device-neutral (invariant 2).
- **Phase-2 readiness:** the pixel pipeline would process the bitmap before display (Coil
  `Transformation` + MuPDF post-process) behind the same wrappers; `ColorProfile` then gets
  additional fields with neutral defaults — no rework of the call sites.

## Data model

### Domain (pure Kotlin, `domain/`)

`domain/model/ColorProfile.kt`:
```kotlin
data class ColorProfile(
    val id: Long,
    val name: String,
    val saturation: Float,   // 1.0 = neutral; Kaleido default ~1.4
    val contrast: Float,     // 1.0 = neutral; default ~1.15
    val brightness: Float,   // 0.0 = neutral; linear offset
    val builtIn: Boolean,    // shipped → not editable/deletable
)
```

`domain/color/ColorFilterMatrix.kt` — **pure function, no Compose/Android import:**
```kotlin
/** Builds a row-major 4x5 ColorMatrix (FloatArray length 20) in the 0..255 value range. */
fun buildColorMatrix(saturation: Float, contrast: Float, brightness: Float): FloatArray
```
Chaining order: saturation → contrast → brightness, combined into one matrix.
- Saturation: luminance weights 0.213/0.715/0.072 (Rec.709), standard saturation matrix.
- Contrast `c` around pivot 0.5 (= 127.5 in the 0..255 space): scale `c`, offset `(1-c)*127.5`.
- Brightness: linear offset `brightness * 255` on R/G/B.
Identity at `buildColorMatrix(1f, 1f, 0f)` (float tolerance). → test-driven core.

The app wraps the result: `ColorFilter.colorMatrix(ColorMatrix(buildColorMatrix(...)))`.
(`ColorMatrix` is `androidx.compose.ui.graphics` → stays in the `app` module, `domain` stays pure.)

### Repository

`domain/repository/ColorProfileRepository.kt` (new interface, SRP — separate from
`SettingsRepository`):
```kotlin
interface ColorProfileRepository {
    fun observeAll(): Flow<List<ColorProfile>>
    fun observeActive(): Flow<ColorProfile>          // falls back to "Off", never empty
    suspend fun upsert(profile: ColorProfile): Long  // builtIn=true → IllegalArgument on update
    suspend fun delete(id: Long)                     // builtIn → no-op/error
    suspend fun setActive(id: Long)
}
```

`observeActive` combines `active_color_profile_id` (from the settings KV) with the profile table;
missing/invalid → "Off" profile. Source-/device-agnostic.

### Persistence (Room)

- **New table** `color_profiles`: `id` (autoGenerate), `name`, `saturation`, `contrast`,
  `brightness`, `built_in`. Entity + DAO (`ColorProfileDao`: `observeAll`, `observeById`,
  `upsert`, `deleteById`).
- **Active pointer:** new settings KV key `active_color_profile_id` in the existing
  `settings` table (no settings schema break). Extend `SettingsRepository` +
  `RoomSettingsRepository` with `activeColorProfileId: Flow<Long?>` / `setActiveColorProfileId`.
- **Room migration v6 → v7:** create the `color_profiles` table **and** seed the built-ins:
  - "Off" — `saturation=1.0, contrast=1.0, brightness=0.0, built_in=1`
  - "Boox Go Color 7 Gen2" — `saturation=1.4, contrast=1.15, brightness=0.05, built_in=1`
  - Migration sets `active_color_profile_id` initially to the **Go-7** profile ID (default = the
    user's device, which is the point of the feature).

## UI

New screen **Settings → Display → Colour filter** (`ColorFilterSettingsScreen`), navigation
analogous to the existing settings screens. Consult the `komga-eink-ui` skill while building.

Layout (E-Ink design language: flat, 1.5px border, no animations, monochrome):
1. **profiles selection:** `ChoiceRow` list of all profiles (built-ins + custom), active one with a checkmark.
2. **Live preview box:** a random real cover from the library (locally present or via
   server URL), live-filtered with the current editor values (`FilteredAsyncImage` with locally
   overridden `colorFilter`). Fallback test image when no cover is available.
3. **Steppers:** `StepperRow` (± steps) for **saturation**, **contrast**, **brightness** —
   **deliberately no continuous slider** (jitters on E-Ink; discrete steps are
   design-language-conformant). Step size e.g. 0.05.
4. **Actions** (labelled buttons): "Save as new profile" (dialog for the name),
   "Update profile" (custom only), "Delete profile" (custom only). Built-ins: only "Duplicate".

**i18n:** all texts via `i18n` (DE + EN, compile-time parity), real umlaut characters. New keys include
`settings.colorFilter.title`, `.saturation`, `.contrast`, `.brightness`, `.saveAsNew`, `.update`,
`.delete`, `.duplicate`, built-in profile names localized where sensible (the device proper name "Boox Go
Color 7 Gen2" stays; "Off" localized).

## Tests

**Unit (test-driven, first):**
- `buildColorMatrix`: identity at (1,1,0); saturation 0 → grayscale (R=G=B = luminance);
  saturation 1.4 increases colour distance; contrast pivot 0.5 stays fixed; brightness offset additive.
  Evident-data style (computation visible in the assert).
- `ColorProfileRepository` (in-memory Room): CRUD; `observeActive` falls back to "Off" on
  missing/invalid pointer; `upsert`/`delete` on a built-in is rejected.
- Migration v6 → v7: table exists, both built-ins seeded, active pointer = Go-7.

**E2E / visible (invariant 5):**
- Switch profile → cover in the library visibly filtered differently; preview updates immediately.
- Reader page (paged + EPUB) shows the filtered image.
- Screenshot on the `eink_test` emulator (1264×1680@300) as proof; ideally a real Boox via USB for
  the Kaleido real impression.

## Known interaction (non-blocking)

Dark mode (app theme) resp. Onyx night-mode invert act globally/HW-side **above** the
in-app colour filter. They compose additively (filter on image pixels, invert global). No conflict
for phase 1; note it in the implementation plan as a verification point (check filter + dark mode
together).

## Touched/new files (overview)

**New:**
- `domain/model/ColorProfile.kt`
- `domain/color/ColorFilterMatrix.kt` (+ test)
- `domain/repository/ColorProfileRepository.kt`
- `data/.../db/ColorProfileEntity.kt`, `ColorProfileDao.kt`
- `data/.../repository/RoomColorProfileRepository.kt` (+ test)
- `app/.../ui/components/FilteredImage.kt` (`FilteredAsyncImage` + `FilteredImage` + `LocalImageFilter`)
- `app/.../ui/settings/ColorFilterSettingsScreen.kt`

**Changed:**
- `data/.../db/*` — DB version 6 → 7 + migration + seeds, DAO registration
- `domain/repository/SettingsRepository.kt` + `data/.../RoomSettingsRepository.kt` — active pointer
- `app/.../di/*` — provide `ColorProfileRepository`
- `app/.../ui/theme/Theme.kt` or app root — provide `LocalImageFilter`
- `LibraryScreen`, `SeriesDetailScreen`, `PagedReaderScreen`, `WebtoonReaderScreen`,
  `EpubReaderScreen` — switch to the wrappers
- `SettingsViewModel` (+ possibly its own `ColorFilterViewModel`), settings navigation
- `i18n/Strings.kt` (DE + EN)
