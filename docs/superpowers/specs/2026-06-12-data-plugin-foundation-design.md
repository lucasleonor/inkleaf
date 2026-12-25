# Data-Plugin Foundation — Design-Spec

**Date:** 2026-06-12
**Branch:** `feat/json-data-plugins` (worktree, branched from `feat/modular-home-header`)
**Status:** Spec 1 of 2. This is the **foundation**. Spec 2 builds the three features
(source-plugin-in-settings fix, reader-preset plugins, language plugins) on top of it.

> **Correction (2026-06-12):** Section E ("`/plugins` layout + template") was based on a
> wrong assumption — plugins are **not** managed as separate gitignored repos under
> `komga-reader/plugins/`. The real distribution is **one** separate repo
> `Gabriel-Graf/KomgaReaderPlugins` (`PluginRepoDefaults.OFFICIAL_URL`) with a `repo.json` index +
> built, debug-signed APKs; the repo browser downloads from there. Section E is therefore
> obsolete; the introduced `komga-reader/plugins/` folder was rolled back. The rest of the
> foundation (PluginCategory, ABI, `discoverDataPlugins`, parser) remains valid.

## Problem & motivation

Today the app has exactly **two** plugin mechanisms, distinguished solely by the presence
of a manifest key:

- **Code source** (`ENTRY_CLASS`) — `SourcePlugin` via `PathClassLoader`, TOFU signature.
- **Color preset** (`COLOR_PRESETS`) — **data-only APK** (no code), JSON asset read via
  `createPackageContext(pkg, 0)`, imported into `color_profiles`.

Two more **data-only** categories are planned (Spec 2): **reader settings presets** and
**languages** (es/fr/it). Both fit the color-preset pattern exactly (JSON asset, no code),
but today's loader is hard-wired to the single category `COLOR_PRESETS`
(`discoverColorPresetPlugins()`). Without generalization, each new category would duplicate the
discovery/host code.

**This foundation** generalizes the data-only mechanism into a **categorized**
mechanism: a generic discovery + a category enum in the ABI. After that, a new
data-only category only needs a pure parser/importer + its home UI — no
discovery rework.

## Scope

### In the foundation (this spec)
1. `PluginCategory` enum + ABI bump in `plugin-api`.
2. Generic manifest keys (`DATA_CATEGORY`/`DATA_ASSET`) + legacy alias for `COLOR_PRESETS`.
3. Generic `discoverDataPlugins(category)` in `plugin-host`; `discoverColorPresetPlugins()`
   becomes a thin wrapper over it.
4. Rewire color preset to the new discovery (regression proof, E2E green).
5. `/plugins/` layout convention + data-only plugin template.

### NOT in the foundation (Spec 2)
- Source-plugin surfacing in the "add server" selector (bugfix).
- Reader-preset JSON shape, storage, apply UI.
- Language override layer (`MapBackedStrings`), language JSON shape, picker integration.
- Moving existing plugin repos to `/plugins/` (only convention+template now).

## Draft

### A · `plugin-api` — category + ABI

```kotlin
// New: data-only plugin categories. Code sources stay via ENTRY_CLASS (no enum entry).
enum class PluginCategory { COLOR_PRESET, READER_PRESET, LANGUAGE }
```

```kotlin
object PluginAbi {
    const val VERSION = 2        // was 1 — additive extension (categories)
    const val MIN_SUPPORTED = 1  // color-preset v1 APKs keep loading
}
```

Doc comment on `PluginCategory`/`PluginAbi`: new category = additive, **no** ABI break;
`MIN_SUPPORTED` stays 1 as long as v1 plugins are compatible.

### B · `PluginManifestKeys` — generic keys

```kotlin
const val DATA_CATEGORY = "com.komgareader.plugin.DATA_CATEGORY" // "COLOR_PRESET"|"READER_PRESET"|"LANGUAGE"
const val DATA_ASSET    = "com.komgareader.plugin.DATA_ASSET"    // asset file name of the JSON
// Legacy (stays): COLOR_PRESETS = "...COLOR_PRESETS" → category=COLOR_PRESET, asset=value
```

Legacy alias: an APK with the old `COLOR_PRESETS` key is treated as if it carried
`DATA_CATEGORY=COLOR_PRESET` + `DATA_ASSET=<value>`. The existing Kindle preset APK does not break.

### C · `plugin-host` — generic discovery

```kotlin
data class DiscoveredDataPlugin(
    val packageName: String,
    val category: PluginCategory,
    val abiVersion: Int,
    val assetName: String,
    val displayName: String,   // pm.getApplicationLabel, used by the color-preset wrapper
    val assetJson: String,
)
// No signatureSha256: data-only plugins never load code (flags 0) → no TOFU/pinning needed.

fun discoverDataPlugins(category: PluginCategory): List<DiscoveredDataPlugin>
```

- Scans installed packages (`QUERY_ALL_PACKAGES`, already present), reads `DATA_CATEGORY`
  (or legacy `COLOR_PRESETS`) + `DATA_ASSET`, filters to the requested `category`.
- Loads the asset via `createPackageContext(pkg, 0)` — **flags 0 = resources only, no
  classloader / no TOFU / no multidex** (identical to today's color-preset path).
- ABI gate via `AbiGate` (abiVersion in `[MIN_SUPPORTED, VERSION]`).
- `discoverColorPresetPlugins()` becomes a **thin wrapper**: `discoverDataPlugins(COLOR_PRESET)`
  → mapping onto the existing `DiscoveredPresetPlugin` type (or its replacement by
  `DiscoveredDataPlugin`, if that is lower-touch at the call sites). No duplicated scan code.

### D · `:data` — parse seam + color-preset proof

- The pure, category-specific parsers stay in `:data`/`plugin-host` (today
  `PresetSpecParser` → `ColorPresetImporter`). The foundation generalizes only the **discovery**,
  not the interpretation.
- **Color preset is rewired to the new `discoverDataPlugins`.** The existing
  color-preset import/E2E path must keep working unchanged = regression proof that the
  generalization is lossless.
- Reader-preset/language parsers+importers come in Spec 2.

### E · `/plugins` layout + template

- **Convention:** each plugin = its own git repo under `/plugins/<name>/`, gitignored in the main
  repo (like Kavita today under `plugin/komga-kavita-source/`). Target convention `/plugins/`.
- **Data-only template** `/plugins/_template-data/`: minimal APK Gradle setup,
  manifest metadata stub (`DATA_CATEGORY`/`DATA_ASSET`), example `assets/data.json`, README with
  step-by-step (choose category, fill JSON, build, install locally, discover in the app).
  left `:plugin-sdk` `compileOnly` (data-only needs no code, but a consistent template).
- **Move of existing repos:** NOT now (only document the convention). Kavita + possibly the
  color-preset repo stay where they are; moving is a separate, low-risk step.

### F · Tests

- **Unit (pure):** `discoverDataPlugins` category filter; legacy alias mapping
  (`COLOR_PRESETS` → `COLOR_PRESET`); ABI gate (inside/outside range). Existing
  color-preset parser tests stay green.
- **E2E:** the existing color-preset E2E (data-only APK → discovery → import → `color_profiles`)
  **must stay green**. That is the proof of the lossless generalization. No new E2E
  needed in the foundation (new categories bring their E2Es in Spec 2).

## Architecture references (binding rules)

- `architecture-seams.md` — loader current state; discovery stays in `plugin-host`, `domain` network-free.
- `plugin-domain` skill — data-only plugin pattern, category philosophy, "new capability = additive".
- `big-picture-and-goals.md` — plugins section (order preset→source→UI; data-only = lowest risk).
- `source-extensibility.md` — recipe thinking (new category = parser+importer+UI, no core rework).
- `docs-match-code` — update this spec + `architecture-seams.md` in the same commit to the actual state
  once built.

## Decisions (recorded)

| Fork | Decision |
|---|---|
| Cut | Foundation = 1 spec/plan; the 3 features = 1 spec/plan (after). |
| i18n approach (Spec 2) | Minimal override layer: `MapBackedStrings`, `map["prop"] ?: fallback(EN)`. |
| Category mechanism | Generic `DATA_CATEGORY` key + `PluginCategory` enum + one `discoverDataPlugins`. |
| Surfacing (Spec 2) | Home location per category + plugins tab as install hub. |
| Legacy `COLOR_PRESETS` | Keep as alias (no regression, Kindle APK stays). |
| `/plugins/` move | Only convention+template now; move repos later. |
