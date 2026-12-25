# Plugin Tab (installed) + Color-Preset Plugin (kind c) + remove import UI — Design

> Date: 2026-06-11 · Phase 4, subsystem 2 (slice **P1**) · Branch `feat/plugin-tab-color-preset`
> Status: Design approved, implementation to follow (plan → build).
> Prerequisite: subsystem 1 (plugin loader + Kavita) is merged on `master`.

## Purpose & scope

Makes **color filter presets into plugins** (plugin kind c, "declarative, no classloader" — big-picture)
and gives plugins a **management home**: the **plugins tab** already wired in `HomeScreen`
(`PluginsScreen`, today a "coming soon" placeholder). The bespoke color-filter
**import UI** (JSON file import) is removed — presets will come from installed plugin APKs.

**Slice P1 (this spec) covers:**
1. Color preset as a **data-only** plugin kind (host reads a JSON asset from the foreign APK **without**
   loading its code).
2. **Plugin tab** for **installed** plugin APKs (sources **and** preset plugins): per row
   **⚙ settings** + **🗑 remove** (= uninstall APK via OS intent, cascade cleanup).
3. **Removing** the bespoke color-filter import UI.
4. A **sample preset plugin** in `plugin/` (another E-Ink device) as the first consumer.

**Deliberately NOT in P1 (own later spec → "slice P2"):** the **repo browser** — aggregate repo
index + external repo link + **search** + APK **download/install** via `PackageInstaller`
+ signature pin on install. The screen-level **+** is P2; in P1 only a placeholder/hint.

## Decisions made (brainstorming)

| Question | Decision |
|---|---|
| Preset delivery mechanics | **Pure data (JSON asset, no code, no classloader, no TOFU).** The ABI gate still applies. |
| Preset lifecycle | User **imports manually** per plugin (⚙ → import); plugin presets are **read-only/locked** (like the built-in "Go 7"). Management lives in the **plugin tab**. |
| 🗑 Remove | **Uninstall APK** via OS intent (`ACTION_DELETE`/`ACTION_UNINSTALL_PACKAGE`, no special permission). Cascade on the next scan: source config → `removeSource`, preset rows → pruned by `pluginPackage`. |
| Tab location | Existing `PluginsScreen` (bottom nav `TAB_PLUGINS`, `HomeScreen:290`) — replace the placeholder. |
| Repo browser | **P2**, not in P1. |

## Current state (verified — no phantoms)

- **Plugin loader (subsystem 1, on master):** `plugin-host` with `PluginHost(context)`
  (`discoverPlugins()` for sources via `getInstalledPackages(GET_META_DATA)`, ABI gate, TOFU,
  `PathClassLoader`), `PluginManifestKeys` (`ENTRY_CLASS`/`ABI_VERSION`), `DiscoveredPlugin`.
  Host needs `QUERY_ALL_PACKAGES` (in the app manifest, set).
- **plugin-api / plugin-sdk:** `ColorPresetSpec(abiVersion, name, saturation, contrast, brightness)`
  exists in `plugin-api`; `PluginAbi` (VERSION=1, MIN_SUPPORTED=1). `plugin-sdk` = shaded
  single jar (for code plugins). **Preset plugins need no SDK** (pure data).
- **Color filter seam (domain rule `komga-eink-color-filter`):** `LocalImageFilter` (one
  CompositionLocal), `ColorProfile` (+ `toColorFilterOrNull`, `OFF` id 1), `color_profiles` table
  (`ColorProfileDao`/`RoomColorProfileRepository`), active pointer stored separately as settings KV
  `active_color_profile_id`. **Seeding gotcha:** built-ins come via `seedColorProfiles(db)` from TWO
  paths — `MIGRATION_6_7` (upgrades) **and** `SEED_CALLBACK.onCreate` (fresh install). A new
  schema = new migration **and** `@Database(version=…)` bump.
- **In-app import (to be removed):** `ColorFilterSettingsContent.kt` — `rememberLauncherForActivityResult(
  OpenDocument())` (line 100), "import preset" button (lines 241–246, `s.colorFilterImportPreset`),
  import-error dialog (lines 377–379, `s.colorFilterImportError`). `ColorFilterViewModel.kt` —
  `importPresetJson(json)` (line 175), `_importError`/`importError`/`dismissImportError` (lines 164–167),
  `org.json` parse → `ColorPresetSpec` → `ColorPresetImporter.toProfileOrNull`.
- **`ColorPresetImporter`** (`data/plugin`): `toProfileOrNull(spec)` (ABI gate + clamp) — **stays**,
  used by the plugin path.
- **`ColorProfile`/`ColorProfileEntity`:** fields id/name/saturation/contrast/brightness/blackPoint/
  whitePoint/gamma/sharpenAmount/sharpenRadius/ditherMode/ditherLevels/builtIn. **No** source-/
  package tag → must be added.
- **`PluginsScreen.kt`:** content-only placeholder (`s.pluginsComingSoon`), TopBar from HomeScreen.

## Architecture

```
Plugins tab (HomeScreen TAB_PLUGINS → PluginsScreen)
  PluginsViewModel
    ├─ PluginHost.discoverPlugins()             → installed source plugins (code, subsystem 1)
    └─ PluginHost.discoverColorPresetPlugins()  → installed preset plugins (NEW, data-only)
  per row: ⚙ configure · 🗑 uninstall APK (ACTION_DELETE)

Preset plugin APK (plugin/komga-eink-preset-*, data-only)
  AndroidManifest meta-data: COLOR_PRESETS=assets/color_presets.json, ABI_VERSION=1
  assets/color_presets.json = [ ColorPresetSpec, … ]   (pure data, NO code)

Host reads:  createPackageContext(pkg, 0).assets.open(name)   ← flags 0 = resources only, no code
  → JSON parse → List<ColorPresetSpec> → ColorPresetImporter.toProfileOrNull → ColorProfile
  → color_profiles (builtIn=false, pluginPackage=pkg, locked)
```

### Module cut

| Module | Change |
|---|---|
| `plugin-host` | + `PluginManifestKeys.COLOR_PRESETS`; + `DiscoveredPresetPlugin(packageName, abiVersion, presets: List<ColorPresetSpec>)`; + `PluginHost.discoverColorPresetPlugins()` (reads asset via `createPackageContext(pkg, 0).assets`, ABI gate, JSON parse with `org.json`); + `uninstallIntent(packageName)` helper (or in app). |
| `domain` | `ColorProfile` + `pluginPackage: String? = null`. `ColorProfileRepository`: `deleteByPluginPackage(pkg)` + (if needed) `upsert` tagging. |
| `data` | `ColorProfileEntity` + `pluginPackage`; **Room migration** (new version; leave `seedColorProfiles` untouched, only add the column — `ALTER TABLE color_profiles ADD COLUMN pluginPackage TEXT`, nullable); `RoomColorProfileRepository` mapping + `deleteByPluginPackage`. |
| `app` | real `PluginsScreen` + `PluginsViewModel`; remove import UI from `ColorFilterSettingsContent`/`ColorFilterViewModel`; Settings "add server": plugin selection removed (only Komga/OPDS remains); DI for `PluginHost` already present. |
| `plugin/komga-eink-preset-*` | sample preset plugin (own git repo, gitignored). |

## Loader: preset discovery (data-only)

```kotlin
// plugin-host
data class DiscoveredPresetPlugin(
    val packageName: String,
    val abiVersion: Int,
    val presets: List<ColorPresetSpec>,
)

fun discoverColorPresetPlugins(): List<DiscoveredPresetPlugin> {
    val pm = context.packageManager
    return pm.getInstalledPackages(PackageManager.GET_META_DATA).mapNotNull { pkg ->
        val meta = pkg.applicationInfo?.metaData ?: return@mapNotNull null
        val assetName = meta.getString(PluginManifestKeys.COLOR_PRESETS) ?: return@mapNotNull null
        val abi = readAbiVersion(meta) ?: return@mapNotNull null            // existing robust int/string read
        if (!AbiGate.isCompatible(abi)) return@mapNotNull null
        val json = runCatching {
            context.createPackageContext(pkg.packageName, 0)                 // flags 0 = resources ONLY, no code
                .assets.open(assetName).bufferedReader().use { it.readText() }
        }.getOrNull() ?: return@mapNotNull null
        val specs = parsePresetSpecs(json, abi) ?: return@mapNotNull null    // org.json → List<ColorPresetSpec>
        DiscoveredPresetPlugin(pkg.packageName, abi, specs)
    }
}
```

- **No** `CONTEXT_INCLUDE_CODE`, **no** `PathClassLoader`, **no** TOFU: only a file is read + parsed,
  never plugin code executed. That fully eliminates the multidex/signature/classloader concerns of code plugins.
- `parsePresetSpecs` is pure parsing (org.json), per entry `ColorPresetSpec`; the ABI/value
  validation is still done by `ColorPresetImporter.toProfileOrNull` at import time.

## Plugin tab (`PluginsScreen` + `PluginsViewModel`)

- **State:** `installedSources: List<DiscoveredPlugin>` + `presetPlugins: List<DiscoveredPresetPlugin>`,
  refreshed on tab visibility (`getInstalledPackages` is cheap).
- **Row** (E-Ink design language: flat, 1.5px border, Lucide via `AppIcons`, no animation):
  name + type label (i18n: "Source"/"Color profiles") + ABI; right **⚙** and **🗑**.
  - **⚙ source:** opens the existing add/config-server flow (config schema form + TOFU dialog,
    from subsystem 1) for exactly this plugin.
  - **⚙ preset plugin:** detail (`EinkModal`/sub-screen) lists the plugin's presets with
    "import/activate" → `ColorPresetImporter.toProfileOrNull` → `color_profiles`
    (`builtIn=false`, `pluginPackage=pkg`). Already-imported ones show "remove".
  - **🗑:** `Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))` (or
    `ACTION_UNINSTALL_PACKAGE`) → OS dialog. On return, re-scan; vanished packages →
    `removeSource` (sources) or `ColorProfileRepository.deleteByPluginPackage(pkg)` (presets).
- **+** (screen level): placeholder/hint "Repos to follow" (P2). No repo code in P1.
- TopBar keeps coming from `HomeScreen` (content-only screen, like the placeholder).
- **Cleanup trigger:** on tab open/`onResume` re-scan plugin packages; for every `pluginPackage` tagged in
  `color_profiles` whose APK is no longer installed,
  `deleteByPluginPackage`. The active pointer may then point nowhere → existing fallback `OFF`.

## Persistence / migration

- `ColorProfile.pluginPackage: String? = null`; `ColorProfileEntity.pluginPackage: String? = null`.
- Room: new **nullable** column → `ALTER TABLE color_profiles ADD COLUMN pluginPackage TEXT`
  (non-destructive, like `MIGRATION_4_5`/`14_15`; **no** recreate). Bump `@Database(version=…)`,
  register the migration in `DataModule.addMigrations(...)`. **`seedColorProfiles` stays** (built-ins
  unchanged, `pluginPackage=null`) — the seeding gotcha only applies to **new built-ins**, none here.
- Migration androidTest (real upgrade DB): existing profile survives, new column NULL.

## Remove the import UI

- `ColorFilterSettingsContent.kt`: `OpenDocument` launcher, "import preset" button, import-
  error dialog **out** (+ unused imports).
- `ColorFilterViewModel.kt`: `importPresetJson`, `_importError`/`importError`/`dismissImportError`,
  `ColorPresetImporter`/`ColorPresetSpec` import **out**.
- i18n keys `colorFilterImportPreset`/`colorFilterImportError`: remove if not used anywhere else
  (otherwise keep). Keep DE+EN parity.
- `ColorPresetImporter` **stays** (plugin path). `ColorPresetSpec` stays (plugin-api).

## Settings cleanup

- "Add server" (Settings) will in future offer only **Komga/OPDS**; the plugin-source selection
  + TOFU dialog + `PluginConfigForm` are invoked from the **plugin tab** (same composables,
  moved, not duplicated). The existing server list (incl. already-configured plugin servers)
  stays untouched. If the move turns out too big, an intermediate step is allowed: the tab calls
  the **existing** settings flow; the settings-selection cleanup follows — documented in the same PR.

## Sample preset plugin (`plugin/komga-eink-preset-<device>/`)

- Own git repo (gitignored under `plugin/`). **Minimal APK, pure data:** `AndroidManifest.xml`
  with `<meta-data COLOR_PRESETS=color_presets.json>` + `ABI_VERSION=1`, `assets/color_presets.json`
  with 1–2 `ColorPresetSpec` for another E-Ink device (e.g. more muted saturation than Go-7). **No**
  code, **no** dependency (not even `plugin-sdk`) — only manifest + asset. Own Gradle
  build (copy the wrapper), installable debug APK.

## Tests

- **plugin-host (unit):** `parsePresetSpecs` (valid / empty / broken / ABI too old) pure. Discovery
  metadata parse (as far as testable without a real PM; otherwise E2E).
- **data:** `RoomColorProfileRepository` tagging + `deleteByPluginPackage` (unit/Robolectric per
  project pattern). Migration androidTest (`pluginPackage` column).
- **E2E (emulator):** install the sample preset APK → plugin tab shows it → import presets →
  profile appears in the color filter, activatable, image filtered; **🗑/uninstall** → tagged profiles
  gone (re-scan prune), active pointer falls back to `OFF`.

## Build order

1. `plugin-host`: `COLOR_PRESETS` key + `DiscoveredPresetPlugin` + `parsePresetSpecs` (test-driven) +
   `discoverColorPresetPlugins` (asset read with flags 0).
2. `domain`/`data`: `ColorProfile.pluginPackage` + entity + migration + `deleteByPluginPackage` (test-driven/
   migration test).
3. `app`: `PluginsViewModel` + `PluginsScreen` (list, ⚙, 🗑/uninstall + re-scan prune).
4. `app`: remove the import UI in `ColorFilterSettingsContent`/`ColorFilterViewModel`; reduce Settings
   "add server" to Komga/OPDS, plugin flow in the tab.
5. Build the sample preset plugin in `plugin/`.
6. E2E on the emulator against the installed sample plugin.

## Risks

- **Asset read from a foreign APK:** `createPackageContext(pkg, 0)` must serve resources without
  `CONTEXT_INCLUDE_CODE` — verify (it should; code is deliberately not loaded). Package visibility via
  the already-set `QUERY_ALL_PACKAGES`.
- **Uninstall-intent return:** no reliable result callback → cleanup via re-scan on tab
  `onResume`, not via the intent result.
- **Settings/tab duplication:** plugin flow in only one place (the tab); reduce the settings selection
  accordingly, otherwise two paths.

## References

Assumes subsystem 1 (`plugin-host`, master). Strictly follow the domain rule `komga-eink-color-filter` (seam +
seeding gotcha). Extends the big-picture plugin kind (c) to "APK data-only + tab".
Memory: [[plugin-host-kavita]], [[local-test-kavita]], [[room-migration-destructive-pitfall]].
Slice P2 (repo browser + APK install) = own spec.
