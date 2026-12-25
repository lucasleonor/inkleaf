# Data plugin features — design spec (spec 2)

**Date:** 2026-06-12
**Branch:** `feat/json-data-plugins` (worktree)
**Builds on:** Spec 1 `2026-06-12-data-plugin-foundation-design.md` (generic `PluginCategory` +
`discoverDataPlugins` — already built). This is the second of two rounds: the **three features**.

## Features

1. **Source plugin in the "Add server" selector** (bugfix: Kavita/source plugins missing next to Komga/OPDS).
2. **Reader preset plugins** (`READER_PRESET`) — named partial snapshots of the reader settings, data-only.
3. **Language plugins** (`LANGUAGE`) — es/fr/it as data-only JSON, runtime override via `MapBackedStrings`.

---

## Feature A — source plugin in "Add server"

**Problem:** `AddConnectionModal` (`app/ui/settings/SettingsContent.kt`) hardcodes the source-type selector
to only `KOMGA`/`OPDS`. Installed source plugins (Kavita) can only be added via the Plugins tab,
not here — contrary to the user expectation "source next to Komga/OPDS".

**Design:**
- The type selector gets a third segment **"Plugin"**. `KOMGA`/`OPDS` → existing URL/credentials
  form. **"Plugin"** → list of discovered source plugins (`pluginHost.discoverPlugins()` via
  `PluginCatalog`); selection → **existing** TOFU confirmation modal + generic `PluginConfigForm` →
  `addPluginSource(...)`.
- **Shared-structure-before-variants:** the plugin-add flow (TOFU → config → persist as
  `ServerConfig` with `SourceKind.PLUGIN` + `__pkg`/`__entry`/`__sig`) is extracted as **one** shared piece
  that the Plugins tab **and** AddConnectionModal call. No duplicate persistence logic.
- **Empty state:** no source plugins installed → hint text "Install in the Plugins tab" instead of an empty list.

**Paint-it test:** a newly installed source plugin appears in the "Plugin" segment without code changes.

---

## Feature B — reader preset plugins (`READER_PRESET`)

**Design:**
- **JSON (data-only asset):** array of named **partial** snapshots:
  ```json
  [{ "abiVersion": 2, "name": "E-Ink novel comfortable",
     "settings": { "novelFontSizeEm": 1.2, "novelLineHeight": 1.4, "novelMarginPreset": "WIDE" } }]
  ```
  Allowed keys = the ~11 reader fields: `displayMode`, `deviceManagedRefresh`, `webtoonOverlapPercent`,
  `novelFontSizeEm`, `novelLineHeight`, `novelMarginPreset`, `novelFontFamily`, `novelTextAlign`,
  `novelHyphenationLang`, `novelFontWeight`, `guidedPanelOverlay`. **Missing key → untouched** (partial).
- **Domain:** `ReaderPresetOverrides` (all fields nullable, `null` = not set) + `name`.
  Apply: for each non-null field call the matching `SettingsRepository.setX(...)` setter.
- **Parser `parseReaderPresetSpecs(json, manifestAbi): List<ReaderPreset>?`** (pure, org.json, `:data`) —
  analogous to `parsePresetSpecs`. Unknown/type-wrong keys are skipped, valid ones remain.
- **No Room table (YAGNI):** presets are discovered **live** from installed `READER_PRESET` plugins
  (`discoverDataPlugins(READER_PRESET)` → `parseReaderPresetSpecs`); apply only mutates the existing
  settings. No preset persistence, no migration.
- **UI:** reader settings gets an "Apply preset" row (picker of the discovered presets). Selection →
  `BaseDialog` confirmation ("overwrites: …") → apply. Animation E-Ink gated (host-enforced).
- **Plugins tab hub:** lists installed reader preset plugins (uninstall), type filter chip covers the category.

---

## Feature C — language plugins (`LANGUAGE`)

**Design:**
- **`MapBackedStrings(overrides: Map<String,String>, fallback: Strings) : Strings`** (`app/i18n/`) —
  implements all 273 properties + the 5 parameterized functions. Each property:
  `overrides["propertyName"] ?: fallback.propertyName`. Functions as **template** with placeholders
  (`overrides["downloadingChapters"]?.let{ it.replace("{count}", count.toString()) } ?: fallback.downloadingChapters(count)`).
  **Hand-generated** (mechanically from `Strings.kt`); drift-proof because the interface enforces all members.
  Fallback = `StringsEn` (a partial language plugin falls back to English per key).
- **JSON (data-only asset):** one object per language plugin:
  ```json
  { "abiVersion": 2, "code": "es", "name": "Español",
    "strings": { "appName": "Komga Reader", "libraryTitle": "Biblioteca",
                 "downloadingChapters": "Cargando {count} capítulos…", "...": "..." } }
  ```
- **Parser `parseLanguageSpec(json, manifestAbi): LanguageSpec?`** (pure, org.json, `:data`) →
  `LanguageSpec(code, name, strings: Map<String,String>, abiVersion)`. `null` if `code`/`name`/`strings` missing.
- **Selection/resolution:** the `language` setting now holds **any code** (not just "de"/"en").
  `PluginCatalog` discovers installed languages once as `StateFlow<List<LanguageSpec>>`
  (`discoverDataPlugins(LANGUAGE)` → `parseLanguageSpec`). MainActivity builds the active `Strings`:
  - Code ∈ built-in (`de`/`en`) → `stringsFor(builtin)`.
  - Otherwise a plugin spec with this code found → `MapBackedStrings(spec.strings, StringsEn)`.
  - Otherwise → `StringsEn` (safe default).
- **Picker:** Settings → Language lists `Deutsch`/`English` **+ every installed language** (by `name`);
  selection sets `language=code`.
- **Machine translation:** the es/fr/it JSONs are generated from the EN strings (placeholders `{…}`
  preserved), raw but complete — native speakers refine later.

---

## Cross-cutting

- **`PluginCatalog`** adds discovery for `LANGUAGE` + `READER_PRESET` (via `discoverDataPlugins`),
  holds them as `StateFlow`. Plugins tab hub shows them (uninstall), type filter chip covers the new categories.
- **New UI strings** in `StringsDe`/`StringsEn` (segment "Plugin", "Apply preset", confirmation texts,
  empty states). **Important:** `MapBackedStrings` is generated **after** adding all new strings.
- **Deliverables** (correction 2026-06-12: **not** under `komga-reader/plugins/`, but as
  built, debug-signed APKs + `repo.json` entries in the distribution repo
  `Gabriel-Graf/KomgaReaderPlugins`): `komga-lang-es`, `komga-lang-fr`, `komga-lang-it` (LANGUAGE)
  + `komga-reader-preset-eink` (READER_PRESET sample).
- **Tests:** parser units (`parseReaderPresetSpecs`, `parseLanguageSpec` — set **and** empty/missing);
  `MapBackedStrings` unit (override applies, missing key → fallback, template interpolation);
  `ReaderPresetOverrides` apply logic (only non-null set). E2E per category (discovery→parse→
  select/apply), `assumeTrue`-gated like Color-Preset.

## Architecture references

- `architecture-seams.md` (seam-A integration for feature A, data-only loader for B/C),
  `source-agnostic-integration.md` (feature A: no concrete source type in the VM),
  `eink-design-language.md` + `animation-gating.md` (picker/dialog host-enforced),
  `shared-structure-before-variants.md` (plugin-add-flow extraction), `plugin-domain` (category recipe),
  `docs-match-code` (apply rules in the same commit).

## Decisions (recorded)

| Fork | Decision |
|---|---|
| Feature A surfacing | "Plugin" segment → picker → existing TOFU/`PluginConfigForm` flow (extracted, shared). |
| Reader preset scope | Import + apply, **partial** allowed; no save-current, no Room table. |
| i18n | `MapBackedStrings` hand-generated, fallback `StringsEn`; `language` setting = any code. |
| Language content | es/fr/it machine-translated, complete, now. |
| Deliverables | 3 language plugin repos + 1 reader preset sample. |
