# Font-Plugins P1 — Generic Plugin Discover UX (info modal + preview image)

> Date: 2026-06-13 · Status: **implemented** (branch `feat/font-plugins-p1`) · Phase: P1 of 3 (font plugin project)

> **Actual addendum (2026-06-13):** Implemented with `multiplatform-markdown-renderer` **0.28.0** instead of 0.41.0
> — 0.41.0 is built with Kotlin 2.2 (metadata 2.2.0 + stdlib 2.3.21) and breaks against the project Kotlin
> 2.0.21; 0.28.0 is the newest 2.0.21-compatible release with **identical API** (m3-`Markdown`,
> `Coil2ImageTransformerImpl`, `markdownAnimations{this}`) and transitively Coil 2.7.0. Therefore **no**
> project-Kotlin and **no** compileSdk bump needed (stays 34). The "0.41.0" mentioned below counts
> as the research target; the actual is 0.28.0. The loading state uses `LoadingIndicator` (not the
> originally planned dedicated i18n text — animation-gating convention).

## Context: the 3-spec project

Goal of the overall project: **fonts as user-installable plugins**, with good
discover UX and clean license hygiene. Too big for one plan → three specs, each with its own
spec→plan→build, in this order:

- **P1 (this document) — Generic discover UX:** info button → modal with rendered
  README + generic preview image. Font-independent, applies immediately to **all** plugin types
  (sources, presets, languages, UI packs, later fonts). Lowest risk, foundation.
- **P2 — Font plugin subsystem:** `PluginCategory.FONT` (additive), discovery, TTF from
  third-party APK assets, `nativeAddFont` JNI (crengine live, without restart), **SPDX license gate**
  (allowlist, hard block), settings integration (merge plugin fonts into `NovelFonts`,
  picker, live sample in the real font).
- **P3 — 5 fonts + specimen generator:** build script TTF→specimen PNG, five data-only
  font APKs (OFL-1.1), `repo.json` entries with `license`+`previewUrl`+`readmeUrl`,
  provenance/NOTICE per font. (Fonts + upstreams are in the memory `font-plugins-research`.)

This document specifies **only P1**.

## Motivation

Today the plugins tab shows only name + type + version + ABI + repo per discovered repo entry
(`RepoRow` in `app/ui/plugins/PluginsScreen.kt`). A user cannot see **before** installation
**what** a plugin is or — especially important for fonts — **what a font looks like**.

P1 closes this gap generically: an info button opens a modal that renders the plugin's README
formatted (incl. embedded images) and shows an optional preview image. Because the preview
image is a generic field, UI packs benefit later without extra work
("possibly later also images for UI packs" — user).

## Goals

1. `RepoPluginEntry` carries three **optional, forward-compatible** metadata fields
   (`previewUrl`, `readmeUrl`, `license`) — generic for all plugin types.
2. An **ℹ info button** to the left of the download/install control in every **discover row**.
3. A **plugin info modal** showing: header (name/type/version/SPDX license), optional
   preview image, rendered README (with remote images → a font specimen embedded in the
   README appears automatically). Fallback to the existing `description` field when
   no README is present/loadable.
4. Render README markdown via an **AGPL-compatible, compose-native** lib with remote-image
   support; E-Ink motion invariant **host-enforced** (no loading animation).
5. License/documentation obligations of the new lib fulfilled (`NOTICE` + README).

## Non-goals (deliberately excluded)

- Font category, font settings, live font sample → **P2**.
- License **enforcement** (allowlist, install **block**) → **P2**. P1 only **shows** the license.
- Specimen PNG generation, the 5 font APKs, `repo.json` contents → **P3**.
- Info button for **installed** plugins: installed ones come from the `PackageManager`
  (`DiscoveredPlugin`/`DiscoveredDataPlugin`), carry no README/preview URL → no README
  available. Stays out (YAGNI); only discover rows (`RepoRow`).
- Own README image caching strategy beyond the existing Coil `ImageLoader`.

## Architecture

### Dependency: markdown renderer

`com.mikepenz:multiplatform-markdown-renderer` **0.41.0** (stable; **not** 0.42.0-b01 beta).
Research-verified (LICENSE file + Maven POM opened, workflow 2026-06-13, details in the
memory `font-plugins-research`):

- **Apache-2.0** — one-way **AGPL-3.0-or-later compatible** (FSF-confirmed: Apache-2.0 →
  GPLv3/AGPLv3). Trailing MIT block (Erik Hellman) for forked parts, also compatible.
- **Pure Jetpack Compose** (no TextView/Markwon view interop).
- **Use the Coil 2 variant** (app is on **Coil 2.7.0**, not Coil 3 — otherwise a second
  Coil stack). Modules:
  - `com.mikepenz:multiplatform-markdown-renderer-android:0.41.0`
  - `com.mikepenz:multiplatform-markdown-renderer-m3:0.41.0` (Material3 theming)
  - `com.mikepenz:multiplatform-markdown-renderer-coil2:0.41.0` (remote images)
  Version maintained centrally in `gradle/libs.versions.toml`.
- Remote images: `Markdown(text, imageTransformer = <coil2 transformer>)`; the app `ImageLoader`
  from `app/di/AppModule.kt` is passed in (shared cache; `crossfade(false)` for E-Ink).
- **E-Ink invariant (mandatory):** default `markdownAnimations()` calls `animateContentSize()`
  when loading an image → violates `animation-gating.md`. Opt-out via `LocalEinkMode`:
  `animations = markdownAnimations(animateTextSize = { mod -> if (eink) mod else mod.animateContentSize() })`.
  On E-Ink the modifier is returned unchanged → no motion. The exact
  signature/class names of the coil2 transformer + `markdownAnimations` are pinned against the
  0.41.0 source during implementation (plan task).

### Data contract (module `:data`)

`data/.../plugin/repo/RepoModels.kt` — extend `RepoPluginEntry` with three fields, all with
default `""` (tolerant parsing; `parseRepoIndex` already ignores unknown fields):

```kotlin
@Serializable
data class RepoPluginEntry(
    val packageName: String = "",
    val name: String = "",
    val description: String = "",
    val type: String = "source",
    val abiVersion: Int = 0,
    val versionCode: Long = 0,
    val versionName: String = "",
    val apkUrl: String = "",
    val fingerprint: String = "",
    val previewUrl: String = "",   // NEW — generic preview image (all types)
    val readmeUrl: String = "",    // NEW — README.md to render
    val license: String = "",      // NEW — SPDX (P1: display only; P2: allowlist/block)
)
```

- `parseRepoIndex` stays unchanged (required-field filter untouched; the three new fields
  are optional). `previewUrl`/`readmeUrl` are — when relative — resolved like `apkUrl` via
  `resolveApkUrl(repoUrl, …)` against the repo base (reuse the shared resolution, don't
  duplicate — `shared-structure-before-variants.md`).
- The fields flow unchanged through `BrowsableEntry` → `BrowserRow` (both already carry
  `entry`/`item.entry`, so no structural change — the UI reads `row.item.entry.previewUrl` etc.).

### README fetch (module `:data`)

`data/.../plugin/repo/PluginRepoClient.kt` — sibling of `fetchIndex`:

```kotlin
/** Loads arbitrary text (README markdown); null on network/HTTP error. */
suspend fun fetchText(url: String): String?
```

Pure I/O on `Dispatchers.IO`, identical error behavior to `fetchIndex` (null on
error/non-2xx). No parsing.

### State (module `:app`)

`app/ui/plugins/PluginsViewModel.kt` — info modal state:

- `infoFor: StateFlow<BrowserRow?>` — which row the modal shows (null = closed).
- `readmeState: StateFlow<ReadmeState>` — `Loading | Loaded(text) | Empty` (Empty = no
  README/error → fallback to `description`).
- `openInfo(row)` sets `infoFor`, starts (if `readmeUrl` is not empty) `fetchText` and fills
  `readmeState`; otherwise `Empty`. `closeInfo()` clears both.

### UI (module `:app`)

`app/ui/plugins/PluginsScreen.kt`:

1. `RepoRow` gets `onInfo: () -> Unit`. An **ℹ `IconButton`** is rendered **before** the
   install/update/status block (to its left). Glyph: `AppIcons.Info` (verify it exists in the
   icon registry; otherwise add `IconKey` + mapping in `DefaultIconPack`, see
   `eink-design-language.md` / icon system). Flat 1.5px style unchanged.
2. A new `PluginInfoModal` (private composable, `EinkInfoDialog` base — the established
   dialog seam, `eink-design-language.md`):
   - **header:** name (`entry.name`), type label (existing `typeLabel` mapping), `v{versionName}`,
     and — if `entry.license` is not empty — the SPDX license as a muted line.
   - **Preview image:** if `entry.previewUrl` is not empty → `FilteredImage`/`AsyncImage` with the
     app `ImageLoader`, `crossfade(false)`. Missing/error → omit (no placeholder ghosting).
   - **Body:** `readmeState` → `Loading` = `LoadingIndicator`; `Loaded` = rendered markdown
     (lib, remote images on, E-Ink animations off); `Empty` = `entry.description` as plain text
     (or a "no description" hint if `description` is also empty).
3. `PluginsScreen` wires `onInfo = { viewModel.openInfo(row) }` and renders
   `PluginInfoModal` at `infoFor`.

### i18n (`app/i18n/Strings.kt`, de+en, compile parity)

New keys: `pluginInfo` (button label/contentDescription), `pluginInfoTitle` (optional),
`pluginInfoLicense` (label "License"), `pluginInfoNoReadme`/`pluginInfoLoadingReadme`. Real
umlauts.

## Data flow

```
repo.json (P3 fills previewUrl/readmeUrl/license)
  → PluginRepoClient.fetchIndex → parseRepoIndex (RepoPluginEntry incl. 3 new fields)
  → mergeRepoEntries → BrowsableEntry → BrowserRow
  → PluginsScreen RepoRow [ℹ]  --onInfo-->  PluginsViewModel.openInfo(row)
       │                                        ├─ readmeUrl empty? → readmeState=Empty
       │                                        └─ else PluginRepoClient.fetchText(readmeUrl)
       │                                              → Loaded(text) | Empty (error)
       └─ PluginInfoModal(infoFor, readmeState)
            header(name/type/version/license) + previewUrl image + Markdown(readme) / description fallback
```

## Error handling

- `readmeUrl` empty **or** `fetchText` returns null → `Empty` → show `description` (or
  a hint text if that is empty too). Never a spinner hang.
- `previewUrl` empty **or** image loading fails (Coil) → omit the image section.
- Unknown/future `repo.json` fields → ignored by `Json { ignoreUnknownKeys = true }`
  (existing behavior).
- No network when the modal opens → README `Empty`, image missing → modal shows only header + maybe
  `description`. No crash.

## E-Ink invariants (host-enforced)

- **No motion:** `markdownAnimations` opt-out via `LocalEinkMode` (see above); Coil
  `crossfade(false)`. Verify that the lib otherwise introduces no motion (research: it
  doesn't — pure text/image renderer).
- Flat Onyx look: modal via `EinkInfoDialog` (1.5px border, no shadow), icons via
  `AppIcons`. Conformant with `eink-design-language.md`.
- Accent/theme via tokens (no hardcoding).

## License & documentation obligations (part of P1)

- `NOTICE`: entry "multiplatform-markdown-renderer (markdown rendering in the plugin info modal) —
  Apache-2.0, Mike Penz" + the embedded MIT notice (Erik Hellman 2021) + Coil transitive
  (Apache-2.0, if not already listed) — with repo URL.
- `README.md`: add a bundled/dependency license line for the lib; **link to the lib repo**
  (`https://github.com/mikepenz/multiplatform-markdown-renderer`). (User request: README links
  the individual projects.)
- `komga-doc-sync`: pull along affected rules/docs in the same commit as far as P1 touches
  them (plugin discover UX). `data-provenance.md` does not concern P1 (no data source), kicks in at P3.

## Tests

- **Unit, pure (`:data`):** extend `RepoIndexParserTest` — `parseRepoIndex` with set
  `previewUrl`/`readmeUrl`/`license` **and** with missing ones (default `""`); relative
  `previewUrl`/`readmeUrl` are resolved correctly against the repo base.
- **ViewModel logic:** `openInfo` with empty `readmeUrl` → `Empty` without a network call; with a set
  one → `fetchText` called, `Loaded`/`Empty` depending on the result (with fake client).
- **E-Ink gating:** wiring of the `markdownAnimations` opt-out against `LocalEinkMode` proven
  (unit/preview or small UI test — the path must exist).
- **E2E/manual:** test `repo.json` fixture (MockWebServer, pattern `PluginRepoClientTest`) with
  one entry incl. `readmeUrl`+`previewUrl` → info modal shows image + rendered README
  (emulator `eink_test`, Boox dimensions). Proof via screenshot.

## Risks / open points

- **Exact 0.41.0 API** (coil2 transformer class, `markdownAnimations` signature) must be pinned
  against the source during implementation — plan task, not a design risk.
- Lib pulls Coil 2 transitively: fits the app stack (no new Coil). Method count minimal.
- Markdown rendering on a large README: keep the README deliberately small (font plugins: name +
  specimen image + 2–3 lines). No paging needed (modal scrolls).

## Boundary to follow-ups

P2 builds **on** the `license` fields (allowlist/block) and uses `previewUrl`/`readmeUrl`
for the font discover rows unchanged. P3 **fills** the fields in the real
`repo.json` entries + delivers the specimen PNGs (which appear embedded in the README via P1).
