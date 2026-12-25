# L2: External UI pack — installable declarative UI descriptor (data-only plugin) — Design spec

**As of:** 2026-06-12 · **Status:** Design · **Sub-project L2** (keystone) of the roadmap
`…complete-ui-modularity-roadmap.md`. Builds on L1 (`DeclarativeShell`/`ShellDescriptor`), I1 (`ActiveIconPack`),
theme pack (`DesignTokens`).

> **Self-contained.** Read first: `big-picture-and-goals.md` (ui-modularity → "community **installs** a
> UI"; **declarative, no arbitrary Compose**; E-Ink invariants **host-enforced**), `architecture-seams.md`
> (plugin loader/data-only mechanics, shell/theme/slot seams), `source-extensibility.md`. Model category:
> **LANGUAGE** (runtime override, active selection via setting) — a UI pack is analogous.

## 1. Goal & principle

An **externally installable UI pack**: a **data-only APK** (no code, only a JSON asset) that delivers a
**declarative descriptor** and thereby replaces parts of the UI — **each section optional**
(subset packs: only icons, only shell, only theme, or combinations; missing section → host default). This is
the "community installs a UI" end state, **strictly declarative** (no plugin Compose, no host-rights
crash risk) and reuses the **existing** data-only plugin infrastructure (`discoverDataPlugins`, repo browser,
fingerprint-verified installation, prune) **1:1** — like COLOR_PRESET/READER_PRESET/LANGUAGE.

**Three sections (all optional):**
- **shell** — `navStyle` (BOTTOM_BAR/DRAWER): overrides the form-factor default (L1 `descriptorFor`).
- **icons** — remap among the **existing** Lucide glyphs (`IconKey`→`IconKey`): no SVG import (YAGNI I1).
- **theme** — token override (accent hex, corner radius) on the device-class-selected pack.

> **E-Ink invariant host-enforced (central):** the **accent override** is applied ONLY when the
> device class allows accent colour (`DisplayBehavior.allowsAccentColor`) — **ignored on
> mono E-Ink** (stays black, user decision 2026-06-10). Motion/accent policy stays with the host, never the pack. Corner radius/shell/icons
> are invariant-neutral and always apply.

## 2. ABI / category (plugin-api, plugin-host — additive, no break)

- `PluginCategory` (`plugin-api/.../PluginCategory.kt`): add the constant **`UI_PACK`** additively
  (`{ COLOR_PRESET, READER_PRESET, LANGUAGE, UI_PACK }`). **No PluginAbi bump needed** — the category is the
  discriminator; UI-pack APKs declare `ABI_VERSION=2` (in the gate `MIN_SUPPORTED=1..VERSION=2`). `PluginAbi`
  stays unchanged (`VERSION=2`).
- **No** ui-api code-ABI freeze in L2: data packs link **no** ui-api (`compileOnly`) — they are pure
  JSON. The contract is the **JSON schema** (below) + the data-plugin ABI. (The ui-api code-ABI freeze would
  only be needed for future **code** UI packs — not part of L2, stays a should.)
- `discoverDataPlugins(PluginCategory.UI_PACK)` works **without host changes** (generic). Optional thin
  wrapper `discoverUiPackPlugins()` analogous to `discoverColorPresetPlugins` — **not** needed (parser lives in data).

## 3. JSON schema (the contract) + manifest

Asset `ui_pack.json` (example; all three sections optional):
```json
{
  "abiVersion": 2,
  "shell":  { "navStyle": "DRAWER" },
  "icons":  { "Home": "Library", "Settings": "Palette" },
  "theme":  { "accent": "#3A5BC7", "cornerRadius": 4 }
}
```
- `icons`: map **IconKey name → IconKey name** (both from the 41-entry `IconKey` enum). Invalid names → entry
  discarded (no crash). Meaning: "render the `Home` semantics with the glyph of the `Library` semantics".
- `theme.accent`: hex (`#RRGGBB` or `RRGGBB`). `theme.cornerRadius`: int dp (clamped 0..32).

APK manifest (data-only, `android:hasCode="false"`):
```xml
<meta-data android:name="com.komgareader.plugin.DATA_CATEGORY" android:value="UI_PACK" />
<meta-data android:name="com.komgareader.plugin.DATA_ASSET"    android:value="ui_pack.json" />
<meta-data android:name="com.komgareader.plugin.ABI_VERSION"   android:value="2" />
```

## 4. Data model + parser (pure, no Compose)

**`domain/model/UiPackSpec.kt`** (pure primitive — like the `ReaderPreset` precedence; **no** ui-api/Compose types,
so `data`/`domain` stay clean):
```kotlin
data class UiPackSpec(
    val packageName: String,
    val displayName: String,
    val abiVersion: Int,
    val navStyle: String? = null,                 // "BOTTOM_BAR" | "DRAWER" | null
    val iconRemap: Map<String, String> = emptyMap(), // IconKey name -> IconKey name
    val accentHex: String? = null,
    val cornerRadiusDp: Int? = null,
) {
    /** true when the pack delivers at least one section (otherwise it is ineffective). */
    val hasAnyOverride: Boolean
        get() = navStyle != null || iconRemap.isNotEmpty() || accentHex != null || cornerRadiusDp != null
}
```

**`data/plugin/UiPackParser.kt`** (analogous to `LanguageSpecParser`/`ReaderPresetParser`, `org.json`):
`fun parseUiPackSpec(json: String, packageName: String, displayName: String, manifestAbi: Int): UiPackSpec?`
— ABI range check, optional sections stay tolerant (missing → null/empty), `cornerRadius` as int. Returns `null` on
broken JSON; returns a `UiPackSpec` (even if empty — the caller filters `hasAnyOverride`).
**`data` needs no new module dep** (only `domain` + `org.json`).

## 5. Application (app) — three paths, defaults safe

### 5.1 Persist the active selection (like LANGUAGE)
- `SettingsRepository` (domain) + `RoomSettingsRepository` (data): key **`active_ui_pack`** (`Flow<String>`,
  default `""` = none), setter `setActiveUiPack(pkg)`. **No** migration (key-value `SettingEntity`).
- `SettingsViewModel`: `activeUiPack: StateFlow<String>` + `availableUiPacks: StateFlow<List<UiPackSpec>>`
  (from `PluginCatalog`) + `setActiveUiPack`.

### 5.2 Discovery (PluginCatalog)
- `PluginCatalog.scanLocal()`: additionally `discoverDataPlugins(UI_PACK)` → `parseUiPackSpec` →
  `_uiPackPlugins: StateFlow<List<UiPackSpec>>` (only `hasAnyOverride`). Prune analogous (uninstalled → out;
  active pointer falls back to `""` when the package disappears).

### 5.3 Resolver + apply (MainActivity, central — like `resolveStrings`)
In `MainActivity` (where `LocalStrings`/`LocalDisplayBehavior`/`KomgaReaderTheme` are already set):
```kotlin
val activeUiPackId by settingsViewModel.activeUiPack.collectAsState()
val uiPacks by settingsViewModel.availableUiPacks.collectAsState()
val activePack = remember(activeUiPackId, uiPacks) { uiPacks.firstOrNull { it.packageName == activeUiPackId } }
```
Three pure **app-side converters** (`app/ui/pack/UiPackApply.kt`, unit-testable where sensible):
- **Icons:** `fun UiPackSpec.toIconPack(): IconPack?` — builds from `iconRemap` (name→name via
  `IconKey.entries.firstOrNull{it.name==…}`, invalid dropped) an `IconPack { resolve(key) =
  remap[key]?.let{DefaultIconPack.resolve(it)} }` (else `null` → fallback default).
  `LaunchedEffect(activePack) { ActiveIconPack.current = activePack?.toIconPack() ?: DefaultIconPack }`.
  > **Reactivity limit (document):** `ActiveIconPack` is process-global, not recompose-reactive (I1).
  > At app start with a persisted pack it applies before the screens compose. A **live** switched
  > pack only applies when the icon-reading screens recompose (tab switch) or after a restart —
  > accepted (I1 limit), no crash.
- **Shell:** `fun UiPackSpec.shellOverride(): ShellDescriptor?` — `navStyle?.let{ ShellNavStyle.entries.firstOrNull{e->e.name==it} }?.let{ ShellDescriptor(it) }`. Is **passed into the host**:
  `HomeScreen`/`ShellPackRegistry.forFormFactor(ff, override)` → `override ?: descriptorFor(ff)`. (Extend the
  signature of `forFormFactor` with an optional `override: ShellDescriptor? = null`; `HomeScreen` passes
  `activePack?.shellOverride()` through.)
- **Theme:** `fun UiPackSpec.tokenOverride(): TokenOverride?` (`TokenOverride(accent: Color?, cornerRadius: Dp?)`,
  hex→Color tolerant). `KomgaReaderTheme(tokenOverride = …)` (new optional param) applies to
  `pack.designTokens(dark)`: **accent only when `LocalDisplayBehavior.current.allowsAccentColor`** (else
  ignored — mono-E-Ink invariant host-enforced), `cornerRadius` always. Derive `onAccent` from accent
  (contrast) or pass along — minimal: only `accent`+`cornerRadius`, `onAccent` stays from the pack.

### 5.4 Settings UI (selection, like language)
- Picker "UI pack" in `AppearanceSettingsContent` (appearance): options = "Default" + each
  `availableUiPacks` entry (`displayName`); selection → `setActiveUiPack(pkg|"")`. i18n keys (de+en):
  `settingsUiPack` ("UI-Pack"/"UI pack"), `uiPackDefault` ("Standard"/"Default").
- Plugins tab: extend `PluginTypeFilter` with **`UI_PACKS`**; the `visible` list shows installed UI packs
  (uninstall via OS intent like other data plugins). Discovery/prune via `PluginCatalog`.

## 6. Repo distribution

- `RepoIndexParser.pluginKindOf`: `"ui_pack"` → new `PluginKind.UI_PACK` (enum additive). Install/fingerprint
  path (`PluginInstaller`, debug-signed, index `fingerprint`) **unchanged** reused.
- **Sample pack in the distribution repo** (`KomgaReaderPlugins`, separate) later; for the L2 **E2E** a locally
  built APK suffices (§8).

## 7. Tests

- **data** `UiPackParserTest` (pure): full pack, subset (only icons / only shell / only theme), empty/broken
  JSON → null or `!hasAnyOverride`, invalid IconKey names discarded, ABI out of range → null. Real umlauts.
- **app** `UiPackApplyTest` (pure where possible): `toIconPack` maps valid, skips invalid names, empty →
  `null`; `shellOverride` maps navStyle, invalid → `null`; `tokenOverride` parses hex, invalid → `null`.
- (The accent host-gating logic is checked in E2E, not pure.)

## 8. Sample UI-pack APK (for E2E) + E2E

- New data-only APK project `plugin/komga-ui-pack-sample/` (structure like `plugin/komga-eink-preset-kindle`:
  `build.gradle.kts` without deps, `AndroidManifest.xml` with the three metadata keys + `android:hasCode="false"`,
  `src/main/assets/ui_pack.json`). Asset: `{ "abiVersion":2, "shell":{"navStyle":"DRAWER"},
  "icons":{"Home":"Library"}, "theme":{"cornerRadius":4} }` (deliberately omit or set the accent — on
  mono E-Ink it is gated anyway). **Do not** add it to the app's `settings.gradle` (separate standalone project like
  the other plugin APKs) — build via `gradle`/`apkanalyzer` or its own mini-Gradle, then `adb install`.
- **E2E (emulator `eink_test`):** build+install the app; install the sample APK; in Settings → Appearance →
  "UI pack" select the sample. Verify: (a) **shell** = drawer instead of bottom bar (even at Boox width,
  because the override beats the form factor), (b) **icons** = `Home` glyph shows the library symbol, (c) **theme** =
  cards/tiles with a tighter corner radius; (d) accent (if set) **stays black** (mono-E-Ink gate
  applies). Switch back to "Default" → everything default. Discovery: sample appears in the plugins tab (filter UI_PACK).

## 9. Acceptance

- `PluginCategory.UI_PACK`; `UiPackSpec` (domain, pure); `UiPackParser` (data); `toIconPack`/`shellOverride`/
  `tokenOverride` (app) with mono-E-Ink accent gate; `active_ui_pack` setting; `PluginCatalog` discovery+prune;
  settings picker + plugins-tab filter; `RepoIndexParser` `ui_pack` type; sample APK.
- `./gradlew :data:test :app:test :app:assembleDebug` green; parser/apply tests green.
- **E2E** as in §8 (shell/icons/theme switch, accent gated, back-to-default).
- **docs-match-code (same branch):** `architecture-seams.md` (plugin loader: new data category UI_PACK +
  the three apply paths; ui-modularity: external loader **built**), `big-picture-and-goals.md` (ui-modularity:
  "external pack loader" + `DeclarativeShell` external from should → actual; only code UI packs/ui-api ABI
  freeze remains as future should), `data-plugin-distribution` memory + [[ui-modularity-roadmap]].

## 10. Not in L2 (YAGNI)

**No** code/Compose UI pack (stays forbidden — declarative rule). **No** ui-api **code**-ABI freeze (only needed for
code packs). **No** runtime SVG icon import (I1-YAGNI; remap only among existing glyphs). **No**
new shell geometry/theme fields beyond what is named (additive later). **No** reactive live icon
switching beyond the I1 limit. **No** per-slot override (header/overlay/… individually) — the region slots
are in-tree swappable, the **external** pack in L2 controls only shell/icons/theme (external slot packs = later
additive should).

## References

Roadmap (keystone) · L1 (`DeclarativeShell`/`ShellDescriptor`) · I1 (`ActiveIconPack`) · theme pack
(`DesignTokens`) · `big-picture-and-goals.md` (declarative, E-Ink host-enforced) · data-only plugin mechanics
(`plugin-host`/`PluginCatalog`/repo). With this the **complete UI is externally modular** — only the
additive should remains (code UI packs/ui-api ABI, external per-slot packs).
