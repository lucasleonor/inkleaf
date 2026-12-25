# Dynamic E-Ink refresh & colour mode per reading context

Date: 2026-06-13
Status: Design (approved) → plan pending
Seam: B (render & E-Ink, `architecture-seams.md`)

> Code, KDoc and comments in the implementation are **English** (project convention).
> This spec document is in English (consistent with the other specs).

## Problem

Today's app-driven refresh path is poorly tuned and therefore **off** by default
(`deviceManagedRefresh = true`). Specifically:

- `OnyxEinkController.enterFastMode()` forces the low-level mode `UpdateMode.DU`
  (Speed) app-wide via `applyAppScopeUpdate(...)`.
- The `RefreshScheduler` (`@Deprecated`) promotes to an `UpdateMode.GC`
  (full/ghosting clear) after N partials. This GC jump **while reading** acts like the "Regal" mode and
  disturbs the user.
- The user prefers fixed Onyx EinkWise modes depending on content (e.g. **HD** while reading,
  **Speed** while webtoon scrolling) instead of an app heuristic imposing a mode on them.

The Onyx-internal EinkWise modes are clearly better tuned than our heuristic. Since the
refresh rate is anyway an **E-Ink driver setting** (seam B), we bind the
Onyx EinkWise modes directly and switch them **automatically** per reading context —
instead of guessing for the user what they like.

## Goal

The user defines, **per reading context** (home screen, manga/paged, webtoon, guided
comic, novel), a **combination of refresh mode + colour mode**. The app switches this
combination **automatically** as soon as the respective context becomes visible. No more manual
switching, no app heuristic forcing a mode.

## SDK verification (actual, checked against `onyxsdk-device:1.3.5` AAR)

Both axes are really switchable via `com.onyx.android.sdk.api.device.epd.EpdController` —
**no phantom API** (`docs-match-code`):

**Refresh mode (app-wide, high-level):**
- `EpdController.setAppScopeRefreshMode(UpdateOption)` / `getAppScopeRefreshMode()`
- `UpdateOption` values = exactly the EinkWise modes:

  | `UpdateOption` | Boox name | Use |
  |---|---|---|
  | `NORMAL` | HD | crisp reading, home screen |
  | `FAST_QUALITY` | Balanced | compromise |
  | `REGAL` | Regal | text, anti-ghosting |
  | `FAST` | Speed | scrolling (webtoon) |
  | `FAST_X` | Ultra/A2 | very fast, low quality |

  App-scope means: affects **only our app**, the OS isolates other apps and restores on
  app exit by itself — no cleanup needed.

**Onyx system colour mode:**
- `EpdController.enableColorAdjust()` / `disableColorAdjust()` (colour boost on/off)
- `EpdController.applyMonoLevel(int)` / `applyColorFilter(int)` (levels, optional — not
  mandatory in v1)
- `GlobalContrastController.setGlobalContrast(int)` (separate, not part of v1)

  ⚠️ **Conflict risk:** Onyx colour boost runs *additionally* to our `ColorProfile` filter
  (cover/page colour correction). Double processing possible. Therefore: **default of every axis =
  "don't touch the system"**; Onyx colour is opt-in.

**Not used:** `SimpleEACManage` (EAC = per-app EinkWise registry of the launcher) is
**not** needed — `setAppScopeRefreshMode` drives our app directly at runtime (YAGNI).

## Design decision: fully dynamic descriptor (device-agnostic)

The modes are **not** modelled as a fixed domain enum, but as an **open list advertised by the
controller**. A future device plugin advertises its own modes; the UI renders whatever the active
controller advertises. That is the maximally agnostic form (seam B,
plugin future) — deliberately chosen over the more compact enum variant.

**Consequence:** the domain cannot know the sensible defaults (HD/Speed are Onyx IDs).
Therefore the **controller** also supplies the device-specific per-context defaults; the
user only overrides. This keeps `domain` and `app` free of Onyx IDs.

## Architecture

### 1. Domain contracts (pure, no Onyx types) — `domain/eink/`

```kotlin
// What is currently on screen — drives which profile is applied.
enum class EinkContext { HOME, PAGED, WEBTOON, COMIC, NOVEL }

// A device-advertised mode option. `label` is the device default display name;
// the app may override it via i18n for known built-in ids.
data class EinkModeOption(val id: String, val label: String)

// null on an axis = "leave device/system default untouched".
data class EinkContextProfile(
    val refreshModeId: String? = null,
    val colorModeId: String? = null,
)
```

`EinkCapabilities` (existing) is extended:
```kotlin
val refreshModes: List<EinkModeOption>   // empty = axis unsupported → UI hides it
val colorModes:   List<EinkModeOption>
```

`EinkController` (existing) is extended:
```kotlin
fun applyRefreshMode(id: String?)        // null/unknown id = graceful no-op
fun applyColorMode(id: String?)
fun defaultProfile(ctx: EinkContext): EinkContextProfile   // device-specific sane defaults
```

**Pure resolver** (domain, unit-testable):
```kotlin
fun resolveEinkProfile(
    ctx: EinkContext,
    userOverrides: Map<EinkContext, EinkContextProfile>,
    controller: EinkController,   // for defaultProfile(ctx)
): EinkContextProfile
```
Precedence: **user override > controller default > "don't touch" (null)**. Per axis individually
(a set refresh override + an unset colour override → colour falls back to default).

### 2. `eink-onyx` — the only place with Onyx knowledge

`OnyxEinkController`:
- `refreshModes` = 5 options with stable IDs (`"hd"`, `"balanced"`, `"regal"`, `"speed"`,
  `"ultra"`) → `applyRefreshMode(id)` maps to `UpdateOption` and calls
  `setAppScopeRefreshMode(...)`. Unknown ID → no-op.
- `colorModes` = `"system"` / `"color"` / `"mono"` → `applyColorMode(id)` calls
  `enableColorAdjust()` or `disableColorAdjust()` (+ optionally `applyMonoLevel`). `"system"`/null
  = do nothing.
- `defaultProfile(ctx)`:
  - HOME / PAGED / COMIC / NOVEL → refresh `"hd"`, color `"system"`
  - WEBTOON → refresh `"speed"` (scroll), color `"system"`
- `capabilities` advertises the lists above.

`NoOpEinkController` (non-Boox/emulator): `refreshModes`/`colorModes` **empty**, `applyXxx`
= no-op, `defaultProfile` = empty profile. → settings axis automatically hidden.

### 3. App shell — dynamic switching — `app/data/`

`EinkContextController` (`@Singleton`):
- holds the active `EinkContext` (internally), reads user overrides from `SettingsRepository`.
- `setContext(ctx)` → `resolveEinkProfile(...)` → `controller.applyRefreshMode(profile.refreshModeId)`
  + `controller.applyColorMode(profile.colorModeId)`.
- Reader screens report their context on entry (generalizes today's
  `EinkReaderEffect` → `EinkContextEffect(ctx)`), Home reports `HOME`. Mapping
  `ViewerType`/`ViewerMode` → `EinkContext` is trivial.
- App-scope mode is app-wide → exactly **one** call per context change.

### 4. Persistence + settings UI

- User overrides as **one JSON blob** in the Room settings: key `eink_context_profiles`,
  value = `Map<EinkContext, EinkContextProfile>` serialized. Pure parser/serializer in
  `data` (kotlinx.serialization, like other settings) — `domain` stays serialization-free.
  **No Room migration** (only a new settings key in the existing key-value table).
- `SettingsRepository`: `val einkContextProfiles: Flow<Map<EinkContext, EinkContextProfile>>`
  + `suspend fun setEinkContextProfile(ctx, profile)`.
- Settings section **"E-Ink dynamics"**: matrix `EinkContext` × { refresh dropdown,
  colour dropdown }. Dropdowns filled from `capabilities.refreshModes`/`colorModes`, plus
  entry **"Device decides"** (= null). Labels: i18n for known built-in IDs, otherwise
  the `label` advertised by the descriptor. E-Ink design language (flat, border, no
  ungated animations — `eink-design-language.md`, `animation-gating.md`).
- Section only visible when `capabilities.refreshModes` is non-empty (Boox).

### 5. Remove legacy (replaced by the new model)

- `RefreshScheduler` (`@Deprecated`, domain) — remove.
- `OnyxRefresher` GC promotion (`fullRefreshIfNeeded`/`fullRefreshNow`/`deviceManaged`/
  `GHOST_CLEAR_INTERVAL`) — remove; refresh now runs solely via the device-selected EinkWise mode.
- `enterFastMode()`/`exitFastMode()` (hardcoded `UpdateMode.DU`) — removed; replaced
  by context-driven `applyRefreshMode`.
- Setting `deviceManagedRefresh` + key `device_managed_refresh` + UI toggle "E-Ink refresh" —
  remove. (The Room key stays as an unused leftover in the table — **no** destructive
  migration change, cf. `room-migration-destructive-pitfall`.)
- Remove `Viewer.refreshScheduler` from the `Viewer` contract; reader call sites
  (`PagedReaderScreen`, `WebtoonReaderScreen`, `ComicReaderScreen`, `NovelReaderScreen`),
  which trigger the scheduler/`OnyxRefresher`, are dropped.

## Verification

- **Unit (pure, domain):** `resolveEinkProfile` — override beats default, default beats
  null, per axis individually; empty overrides; unknown context. JSON parser/serializer
  (data): round-trip set **and** empty/partial.
- **Onyx (manual, real Boox):** visually verify the selected mode per context (HD
  while reading, no GC jump; Speed on webtoon scroll; colour toggle). Not emulatable
  (`roadmap-and-invariants`).
- **Emulator (`eink_test`):** NoOp path does not crash; settings section hides on
  non-Boox or renders + persists (overrides survive restart).

## Non-goals (v1)

- Onyx `GlobalContrast`, `applyColorFilter`/`applyMonoLevel` levels (only on/off in v1).
- Onyx layout axis (unclearly defined, out).
- EAC/per-app launcher registry (`SimpleEACManage`).
- Migrating our `ColorProfile` filter into this model (stays a separate colour correction).
- The external device plugin itself (only the agnostic seam is ready for it).

## Docs follow-up (`docs-match-code`, same commit stream)

Bring `architecture-seams.md` (seam B), possibly `big-picture-and-goals.md` (device classes/refresh)
and `PROJECT-STATUS.md` up to the new actual state once built.
