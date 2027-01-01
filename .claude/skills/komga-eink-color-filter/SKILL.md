---
name: komga-eink-color-filter
description: Use when touching the central E-Ink color filter in the Komga-Reader (covers + reader pages getting saturation/contrast/brightness adjustment, ColorProfile, buildColorMatrix, LocalImageFilter, FilteredAsyncImage/FilteredImage, color_profiles table, built-in profile seeding). Records the seam and the seeding rule so they are not accidentally broken.
---

# E-Ink color filter (domain rule)

Goal: adjust all displayed images (covers + reader pages) centrally for the Kaleido-3 display
(raise saturation against CFA damping, contrast/brightness). Default profile "Boox Go Color 7 Gen2".

## The one seam — do NOT bypass

Exactly **one** `CompositionLocal` carries the filter:
`LocalImageFilter: ColorFilter?` (`app/ui/components/FilteredImage.kt`), provided **once**
at the NavHost root in `MainActivity` from `SettingsViewModel.activeColorProfile.toColorFilterOrNull()`.

All images go through **two wrappers**, nothing else:
- `FilteredAsyncImage` (Coil) — covers + streamed pages (Library, SeriesDetail, GroupBrowse, Paged, Webtoon)
- `FilteredImage` (Compose `Image`) — MuPDF bitmap (EPUB/PDF)

`colorFilterOverride` + `useOverride=true` override the global filter (live preview in the editor).

**Wrong (reject immediately):** setting `colorFilter=` directly per call site · Coil interceptor /
bitmap copy (allocation per image, cached filter result not switchable, misses MuPDF) ·
pixel loop over the bitmap. Phase 1 = pure Compose `colorFilter`, no bitmap processing.

## The math (pure, domain)

`domain/color/ColorFilterMatrix.kt`: `buildColorMatrix(saturation, contrast, brightness): FloatArray`
— row-major 4×5 in the 0..255 space, Rec.709 luminance (0.213/0.715/0.072), contrast pivot 127.5,
brightness linear (`*255`). Pure Kotlin, unit-tested (`ColorFilterMatrixTest`).

`ColorProfile.toColorFilterOrNull()` returns **`null`** when `isNeutral`
(`saturation==1 && contrast==1 && brightness==0`) → Compose doesn't filter at all (no allocation).
`ColorProfile.OFF` (id 1, "Off") is the canonical neutral profile.

## Persistence: list vs. active pointer

- **Profile list:** table `color_profiles` (`ColorProfileDao`, `RoomColorProfileRepository`).
- **Active pointer:** **separate** as a settings KV key `active_color_profile_id`
  (`SettingsRepository.activeColorProfileId: Flow<Long?>`), injected into the repo via
  constructor (SRP — the repo does not know `SettingsRepository` directly).
- `observeActive()` combines both; missing/invalid → fallback `ColorProfile.OFF`.

## Seeding gotcha (easiest to break)

Built-ins are set in **`seedColorProfiles(db)`** (`AppDatabase.kt`) — called from **TWO**
paths, both of which are needed:
1. `MIGRATION_6_7` → existing installations (v6 → v7).
2. `SEED_CALLBACK.onCreate` (in `DataModule` via `.addCallback(...)`) → **fresh installs**
   (Room creates tables directly from entities, **the migration does NOT run then**).

Adding a new built-in means: a row in `seedColorProfiles` **and** a **new** migration
(`MIGRATION_7_8`, register + bump `@Database(version=…)`) for existing installations.
`seedColorProfiles` alone only covers fresh installs.

## Phase 2 (open)

Gamma/tone curve, unsharp mask, dithering hook in behind **the same wrappers** as a
bitmap post-process; `ColorProfile` grows via fields with a neutral default. No call-site migration.

## Pointer

Spec/plan: `docs/superpowers/specs/2026-06-06-eink-color-filter-design.md`,
`docs/superpowers/plans/2026-06-06-eink-color-filter.md`.
Core: `domain/color/ColorFilterMatrix.kt`, `domain/model/ColorProfile.kt`,
`app/ui/components/FilteredImage.kt`, `app/ui/settings/ColorFilterViewModel.kt` + `ColorFilterSettingsScreen.kt`,
`data/db/AppDatabase.kt` (`seedColorProfiles`/`MIGRATION_6_7`/`SEED_CALLBACK`), `data/repository/RoomColorProfileRepository.kt`.
Tests: `ColorFilterMatrixTest`, `RoomColorProfileRepositoryTest`, `ColorProfileSeedTest` (instrumented).
Belongs to [[project-komga-eink-reader]]; UI look see `komga-eink-ui-polish`.
