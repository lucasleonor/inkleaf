# Font plugins P2 — font subsystem (data-only FONT plugins, crengine live registration, license gate)

> Date: 2026-06-14 · Status: design approved · Phase: P2 of 3 (font plugin project)

## classification: the 3-Spec-Vorhaben

Goal of the overall project: **fonts as user-installable plugins** for the
NOVEL/crengine reader, with good discover UX and clean license hygiene. Three specs, each
own spec→plan→build:

- **P1 (done, on main) — generic discover UX:** info button → modal with rendered
  README + preview image; `RepoPluginEntry` carries `previewUrl`/`readmeUrl`/`license`.
- **P2 (this document) — font plugin subsystem:** `PluginCategory.FONT` (additive), discovery,
  TTF from third-party APK assets, `nativeAddFont` JNI (crengine live, without restart), **SPDX license gate**
  (Allowlist, hard Block), settings integration (Plugin-Fonts in `NovelFonts` merge, Picker,
  Live sample in the actual font).
- **P3 — 5 fonts + specimen generator:** build script TTF→specimen PNG, five data-only font APKs
  (OFL-1.1), `repo.json` entries, provenance/NOTICE per font.

This document specifies **only P2**. It builds on P1 (`license` field, info modal) and is
a prerequisite for P3 (which uses the category + the gate).

## Motivation

Today, reading fonts are bundled fixed (`NovelFonts.ALL`: DejaVu Sans, Literata, Bitter) and
registered via `assets/fonts/*.ttf` before the first crengine init. The user cannot
add more fonts. P2 makes fonts **user-installable** via the same
data-only plugin mechanism that already carries color presets, languages, reader presets and UI packs
— as a new category `FONT`, registered live behind seam B (render engine), without
app restart and without rebuilding the crengine core.

Fonts are license-sensitive (many common fonts are proprietary). Therefore a
**hard SPDX license gate**: only fonts under an allowlist license are ever installed
or registered — on repo install **and** on sideload.

## goals

1. New data-only category `PluginCategory.FONT` (additive, `PluginAbi.VERSION` stays **2**).
2. crengine registers plugin TTFs **at runtime** (`nativeAddFont` + `RegisterFont`), without
   restart and without a second `nativeInit`. Seam B stays intact (domain crengine-free).
3. Extract TTF assets from the third-party APK into **permanent** app storage, versioned (no
   stale TTF on plugin update).
4. **SPDX license gate** with allowlist `{OFL-1.1, Apache-2.0, CC0-1.0, MIT, Ubuntu-1.0}`, hard
   block (missing/not in list → never installed, never registered) — repo install **and** sideload.
5. settings integration: Plugin-Fonts in the Font-selection merged; Picker shows **Live-Sample in the
   real font**; the active font family is cleaned up when its plugin disappears.
6. Plugins tab lists font plugins (P1 info modal applies automatically); repo kind `font`.

## non-goals (deliberately cut out)

- **UI typography fonts** (app font) — different mechanism (`Typography`/`UiPack`), later.
- Variable fonts — only STATIC instances (Android/Compose VF axes fragile). P3 convention.
- The 5 real fonts, the specimen PNG generator, `repo.json` contents → **P3**.
- Per-font weights/styles (bold/italic variants as own faces) — one family = one TTF
   in P2. Multi-face families are additively possible later (FontSpec is extensible).
- Hyphenation/language packs for fonts — orthogonal, not P2.

## Architektur

Four modules are touched, strictly along the existing layers. Build order:
seam B (render) → contract/Discovery (plugin-api/host) → reine Parser/Policy (data) → Verdrahtung/UI
(app).

### A) seam B — crengine Live-Font-registration

**`render-crengine/.../cpp/cr3_bridge.cpp`** — new JNI function after `nativeInit` (JNI uses
**auto-naming**, no `RegisterNatives` table → one additional function is enough):

```cpp
JNIEXPORT jboolean JNICALL
Java_com_komgareader_render_crengine_CrengineNative_nativeAddFont(
        JNIEnv* env, jobject /*thiz*/, jstring jPath) {
    // Font manager must be booted (InitFontManager ran in nativeInit).
    if (fontMan == nullptr)
        return JNI_FALSE;
    const char* path = env->GetStringUTFChars(jPath, nullptr);
    bool registered = fontMan->RegisterFont(lString8(path));
    LOGI("nativeAddFont(%s) -> %d", path, registered);
    env->ReleaseStringUTFChars(jPath, path);
    // Re-registering the same path returns false (already known) — benign.
    // Success of the manager as a whole is "has at least one usable font".
    return (fontMan->GetFontCount() > 0) ? JNI_TRUE : JNI_FALSE;
}
```

`RegisterFont` can be called at any time after `InitFontManager`; a second call with the same
path returns `false` (already known) — not an error.

**`render-crengine/.../CrengineNative.kt`** — `external fun nativeAddFont(absolutePath: String): Boolean`
(after `nativeFontFaces`).

**`domain/render/Document.kt`** → `interface ReflowableDocumentFactory` — Default-method:

```kotlin
/**
 * Registers an additional reflowable-reader font at runtime (absolute TTF path).
 * Returns true if the engine font manager has at least one usable font afterwards.
 * Default no-op so non-crengine factories need no change (domain stays engine-free).
 */
fun registerFont(absolutePath: String): Boolean = false
```

**`render-crengine/.../CrengineDocumentFactory.kt`** — the Live-/pending mechanics. `nativeInit`
must run **only once** (`fontManagerReady: AtomicBoolean`), therefore:

```kotlin
private val pendingFontPaths = mutableListOf<String>()

@Synchronized
override fun registerFont(absolutePath: String): Boolean {
    // Boot not done yet → defer; ensureFontManager() will pass these to the single nativeInit.
    if (!fontManagerReady.get()) {
        if (absolutePath !in pendingFontPaths) pendingFontPaths.add(absolutePath)
        return false
    }
    // Already booted → register live; a second nativeInit is forbidden.
    return CrengineNative.nativeAddFont(absolutePath)
}
```

`ensureFontManager()` passes **`NovelFonts.ALL`-paths + `pendingFontPaths`** to `nativeInit`:

```kotlin
private fun ensureFontManager() {
    if (!fontManagerReady.compareAndSet(false, true)) return
    val builtinPaths = NovelFonts.ALL.map { extractAsset(it.asset, context.cacheDir).absolutePath }
    val pending = synchronized(this) { pendingFontPaths.toList() }
    val fontPaths = (builtinPaths + pending).toTypedArray()
    val hyphDir = extractHyphenationPatterns()
    CrengineNative.nativeInit(fontPaths, hyphDir)
}
```

> **Race note:** `registerFont` (install time, rare) vs. `ensureFontManager`/`nativeApplyLayout`
> (read time). `@Synchronized` on `registerFont` + compareAndSet boot cover the real case.
> Remaining gap (pending add exactly while `ensureFontManager` grabs the list) is benign:
> the font is live-added on the next `registerFont` call after boot, or re-registered on the next
> `scanLocal` (idempotent). Documented, not "solved" via a second `nativeInit`.

`@Singleton` binding of `ReflowableDocumentFactory` in `AppModule` already exists.

### B) contract + Discovery (plugin-api / plugin-host)

**`plugin-api/.../PluginCategory.kt`** — additive:

```kotlin
enum class PluginCategory { COLOR_PRESET, READER_PRESET, LANGUAGE, UI_PACK, FONT }
```

**`domain/render/FontSpec.kt`** (NEW, next to `NovelFont.kt`, primitives only — no plugin-api-/
Android dependency):

```kotlin
package com.komgareader.domain.render

/**
 * One installable reflowable-reader font, declared by a data-only FONT plugin's JSON asset.
 * [family] MUST equal the TTF's internal FreeType family name — crengine selects by it
 * (novelFontFamily setting → font.face.default). [license] is per-font SPDX for display/
 * provenance; the install/registration gate is the APK-level SPDX (see spec §E).
 */
data class FontSpec(
    val family: String,
    val label: String,
    val asset: String,
    val license: String = "",
)
```

**`data/.../plugin/FontSpecParser.kt`** (NEW, pure, unit-tested — mirrors `parseReaderPresetSpecs`):

```kotlin
fun parseFontSpecs(json: String, manifestAbi: Int): List<FontSpec>? {
    val array = runCatching { JSONArray(json) }.getOrNull() ?: return null
    val out = mutableListOf<FontSpec>()
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val family = obj.optString("family").takeIf { it.isNotBlank() } ?: continue
        val asset = obj.optString("asset").takeIf { it.isNotBlank() } ?: continue
        val label = obj.optString("label").takeIf { it.isNotBlank() } ?: family
        val license = obj.optString("license")
        out.add(FontSpec(family = family, label = label, asset = asset, license = license))
    }
    return out
}
```

Bad/partially-empty entries are skipped (`family`/`asset` required). The `manifestAbi` parameter is
carried along for signature symmetry with the sibling parsers (not further evaluated in P2).

**`plugin-host/.../PluginManifestKeys.kt`** — new key:

```kotlin
const val LICENSE = "com.komgareader.plugin.LICENSE"
```

**`plugin-host/.../DiscoveredDataPlugin.kt`** — two fields (with defaults, so existing
Construction + tests stay tolerant):

```kotlin
data class DiscoveredDataPlugin(
    val packageName: String,
    val category: PluginCategory,
    val abiVersion: Int,
    val assetName: String,
    val displayName: String,
    val assetJson: String,
    val license: String = "",
    val versionCode: Long = 0,
)
```

**`plugin-host/.../PluginHost.kt`** — `discoverDataPlugins` reads both new fields:
`license = meta.getString(PluginManifestKeys.LICENSE)?.trim().orEmpty()` and
`versionCode = PackageInfoCompat.getLongVersionCode(pkg)` (resp. `pkg.longVersionCode`), and passes
them through into `DiscoveredDataPlugin`. New method:

```kotlin
/**
 * Extracts a data-only plugin asset (e.g. a TTF) to permanent storage, version-keyed.
 * Path: <destRoot>/<packageName>/<versionCode>/<asset-basename>. Stale version dirs of the
 * same package are removed first (no stale TTF after a plugin update). Returns null on I/O error.
 * Uses createPackageContext(pkg, 0) — resources only, no code load / no TOFU.
 */
fun extractFontAsset(packageName: String, assetPath: String, destRoot: File): File?
```

Implementation sketch: `versionCode` via `PackageManager.getPackageInfo`; target
`destRoot/<pkg>/<versionCode>/`; beforehand delete other `<versionCode>` subfolders under `destRoot/<pkg>/`;
copy the asset via `createPackageContext(pkg, 0).assets.open(assetPath)` to the target (if
not present); return `File`, `null` on error.

### C) Font-plugin APK form (data-only) — for P3, only the contract here

manifest metadata: `DATA_CATEGORY=FONT`, `DATA_ASSET=<index.json>`, `ABI_VERSION=2`,
`LICENSE=<SPDX>`, `android:hasCode="false"`. Assets: `assets/fonts/*.ttf` (STATIC) +
`assets/<index.json>` (JSON array of `FontSpec`: `family`/`label`/`asset`/`license`). Standalone repo,
gitignored. P2 verifies the contract with **one test APK** (one free OFL font, e.g. an
already bundled one for the sideload test) + one **negative APK** (non-allowlisted license).

### D) License gate (data, pure)

**`data/.../plugin/repo/FontLicensePolicy.kt`** (NEW, pure, unit-tested):

```kotlin
/** SPDX identifiers permitted for installable FONT plugins. Hard allowlist. */
val FONT_LICENSE_ALLOWLIST: Set<String> = setOf(
    "OFL-1.1", "Apache-2.0", "CC0-1.0", "MIT", "Ubuntu-1.0",
)

/**
 * True iff [spdx] is an allowed font license. Comparison is trimmed + case-insensitive
 * (SPDX matching is officially case-insensitive). Blank or unknown → false → blocked.
 */
fun isLicenseAllowed(spdx: String): Boolean {
    val v = spdx.trim()
    if (v.isEmpty()) return false
    return FONT_LICENSE_ALLOWLIST.any { it.equals(v, ignoreCase = true) }
}
```

**Decision (case):** case-insensitive after trim. **Decision (authority):** the gate
checks the **APK level** — repo install: `RepoPluginEntry.license`; sideload:
`DiscoveredDataPlugin.license` (Manifest-`LICENSE`). `FontSpec.license` is display/provenance per
font, **not** the gate.

### E) Verdrahtung + UI (app)

**`app/.../data/PluginCatalog.kt`** — new dep `ReflowableDocumentFactory`; FONT-Block in
`scanLocal` (analog `rawUiPacks`):

1. `rawFonts = pluginHost.discoverDataPlugins(PluginCategory.FONT)`
2. **Gate B (Sideload):** `allowedFonts = rawFonts.filter { isLicenseAllowed(it.license) }`
   (skip non-allowed silently — never registered).
3. Pro erlaubtem Plugin: `parseFontSpecs(assetJson, abiVersion)` → pro `FontSpec`:
   `extractFontAsset(pkg, spec.asset, fontsRoot)` → `reflowableDocumentFactory.registerFont(file.path)`
   → `NovelFont(family = spec.family, label = spec.label, asset = file.path)` + entry `family → file`.
4. StateFlows set:
   - `fontDataPlugins: StateFlow<List<DiscoveredDataPlugin>>` = `rawFonts` (raw, plugins tab; **all**
     discovered, also blocked ones — stay uninstallable, but are never registered/merged).
   - `allNovelFonts: StateFlow<List<NovelFont>>` = `NovelFonts.ALL + Plugin-Fonts`.
   - `fontSampleFiles: StateFlow<Map<String, File>>` = Plugin-`family→file` **+** extracted
     Built-in TTFs (`NovelFonts.ALL` extracted once to `filesDir`) — for the live sample.
5. **Active-font prune** (pattern active-ui-pack): `val active = settings.novelFontFamily.first()`;
   if `active` is not in the `allNovelFonts` families → `settings.setNovelFontFamily(NovelFonts.DEFAULT)`.

`fontsRoot = File(context.filesDir, "plugin-fonts")`. Registration runs on `Dispatchers.IO`
(like the other discovery steps); `registerFont` is `@Synchronized`.

`installedEntriesOf(...)` gets the parameter `fonts: List<DiscoveredDataPlugin> = emptyList()` + branch
`fonts.map { InstalledEntry(it.packageName, it.displayName, PluginKind.FONT) }`.

**Gate A (repo install)** in `PluginCatalog.install(row)` — after download OK, **before**
`verifyAndInstall`:

```kotlin
if (row.item.kind == PluginKind.FONT && !isLicenseAllowed(row.item.entry.license)) {
    dest.delete()
    _error.value = "license_blocked"
    return
}
```

**Repo-Kinds/Filter (data + app):**
- `RepoModels.kt`: `enum class PluginKind { SOURCE, PRESET, LANGUAGE, READER_PRESET, UI_PACK, FONT }`
- `RepoIndexParser.kt`: `pluginKindOf`-branch `type.equals("font", ignoreCase = true) -> PluginKind.FONT`
- `PluginCatalogFilter.kt`: `PluginTypeFilter { …, FONTS }` + `matches`-branch `FONTS -> this == FONT`
- `PluginFilterMenu.kt`: filter row for `FONTS`
- The P1 info-modal path (`RepoRow` ℹ) applies automatically for font rows (generic).

**Settings/Picker/Live-Sample:**
- `SettingsViewModel` + `NovelReaderViewModel` exposen `allNovelFonts = catalog.allNovelFonts.stateIn(...)`
  and `fontSampleFiles = catalog.fontSampleFiles.stateIn(...)`.
- `NovelTypographyControls` (`app/ui/reader/`): new parameters
  `availableFonts: List<NovelFont> = NovelFonts.ALL` and `fontFiles: Map<String, File> = emptyMap()`;
  the font loop iterates `availableFonts`. **Live sample:** each row renders its `label` (or
  a short sample) in the real font via `remember(file) { FontFamily(Font(file)) }`
  (`androidx.compose.ui.text.font.Font(File)`, API 26+); if the file is missing → default font. E-ink-
  Invariants stay host-enforced (no crossfade, no motion).
- Call sites (`NovelTypoPanel` etc. + settings reader section) pass `availableFonts`/`fontFiles`
  through.

**i18n** (`app/i18n/Strings.kt`, de+en, compile parity): new key for the `license_blocked` message
(e.g. `pluginErrorLicenseBlocked`) in the `PluginsScreen` error `when`; real umlauts.

## data flow

```
Font-APK (assets/index.json: [FontSpec], assets/fonts/*.ttf; Manifest DATA_CATEGORY=FONT, LICENSE=SPDX)
  ── Sideload ──────────────────────────────────────────────────────────────────────────────────┐
  └ Repo: repo.json {type:"font", license, fingerprint, apkUrl}                                   │
        → PluginRepoClient.fetchIndex → parseRepoIndex (kind=FONT) → BrowserRow                    │
        → PluginCatalog.install(row): Download → [Gate A: isLicenseAllowed(entry.license)?]        │
              no → delete + error "license_blocked";  yes → verifyAndInstall (Fingerprint) → OS   │
                                                                                                   │
PluginCatalog.scanLocal() (app start / Plugins-Tab onResume) ◄────────── installed ─────────────┘
  → discoverDataPlugins(FONT) = rawFonts
  → [Gate B: rawFonts.filter { isLicenseAllowed(it.license) }] = allowedFonts
  → ever allowed: parseFontSpecs → ever Spec: extractFontAsset(filesDir/plugin-fonts/<pkg>/<vc>/) 
        → ReflowableDocumentFactory.registerFont(path)
              ├ boot not done yet? → pendingFontPaths (applies on the first novel open via nativeInit)
              └ Boot done?      → CrengineNative.nativeAddFont(path) → fontMan->RegisterFont
  → allNovelFonts = NovelFonts.ALL + Plugin-NovelFonts ;  fontSampleFiles = family→File
  → active font prune: novelFontFamily ∉ allNovelFonts → DEFAULT
        ↓
SettingsViewModel / NovelReaderViewModel exposen allNovelFonts + fontSampleFiles
        ↓
NovelTypographyControls(availableFonts, fontFiles): picker + live sample in the actual font
        ↓  (selection → setNovelFontFamily)
settings.novelFontFamily → reflowConfig → observeReflowConfig → relayout (existing) → crengine picks
   font.face.default = family → renders in the chosen (plugin) font
```

## error handling

- `parseFontSpecs` null/empty (broken JSON, no valid entry) → plugin provides no fonts,
  no crash; the package stays visible in the tab (uninstallable).
- `extractFontAsset` null (I/O) → this font is skipped, other specs continue.
- `registerFont` false (boot open → pending; or crengine rejects) → font appears in the picker
  (merged), gets registered on the next boot/`scanLocal`; otherwise crengine falls back to the default
  family (`font.face.default` mismatch is benign in crengine).
- License missing/not allowlisted → Gate A blocks install (file deleted, error message), Gate B
  skips still. Never installed, never registered.
- Plugin uninstalled → `scanLocal` re-scans, `allNovelFonts` shrinks, active-font prune applies
  falling back to `DEFAULT`. Stale version folders are cleaned up on a future `extractFontAsset` (update);
  a full cleanup of uninstalled packages is YAGNI (filesDir is small).

## e-ink invariants (host-enforced)

- Picker live sample: no crossfade/motion; `FontFamily(Font(file))` is static. Conformant
  `animation-gating.md` / `eink-design-language.md`.
- Plugins tab + error messages via the existing flat Onyx components; icons via `AppIcons`.
- Font rendering in the reader unchanged (crengine → bitmap → existing refresh path).

## License & doc obligations

- **No** new third-party code in P2 (only own code + one test font that is already AGPL-compatible).
  `data-provenance.md` applies in **P3** (the 5 real fonts), not here.
- `komga-doc-sync`: update affected rules/docs in the same commit — `architecture-seams.md`
  (seam-B live registration + new FONT data category), `source-extensibility.md` (FONT as
  a data-only category), the English community docs (README/ARCHITECTURE/PROJECT-STATUS), Memory
  `data-plugin-distribution` (new category) + `plugin-host-kavita` (discovery extension).

## Tests

- **Unit, pur (`:data`):**
  - `FontSpecParserTest`: set (multiple specs), `label` fallback to `family`, empty array,
    broken JSON → null, entries without `family`/`asset` skipped, `license` passed through.
  - `FontLicensePolicyTest`: every allowlist entry → true; blank → false; unknown → false;
    Case variants (`"ofl-1.1"`, `"APACHE-2.0"`) → true; with spaces (`" MIT "`) → true.
- **Unit (`:data`/`:app`), repo kind:** `pluginKindOf("font") == FONT`; `FONTS` filter matches only FONT.
- **crengine (instrumented, emulator `eink_test`):** `nativeAddFont` against a real TTF on disk
  → true; `nativeFontFaces` then contains the new family.
- **E2E manual (only `emulator-5554`):** build + install font test APK → `scanLocal` registers
  → picker shows the font with live sample → novel reader renders in it (screenshot proof).
  Negative test: non-allowlisted APK → Gate A blocks install / Gate B skips → font never appears
  in the picker. Version update: higher `versionCode` → new folder, old one gone.
- test-driven for the pure functions (parser, policy) first (red→green→refactor).

## Risks / open points

- **FreeType family-name mismatch:** `FontSpec.family` must exactly match the internal TTF name
  must match, otherwise crengine does not pick the font. Plugin author's responsibility (P3 checks
  via `nativeFontFaces`/`fc-scan`). P2 trusts the spec value.
- **`Font(File)` compatibility:** API 26+ (check app `minSdk` — if <26, fallback sample in
  default font; fix against `minSdk` during implementation).
- **`compileOnly` contract:** font APKs are data-only (`hasCode=false`) → they link **nothing**, no
  `plugin-sdk` needed; the JSON schema *is* the contract (like UI packs).
- **`versionCode` in `DiscoveredDataPlugin`:** purely additive (default 0); other categories ignore
  it. No migration, no ABI bump.

## Demarcation from the follow-up

P3 **fills** the category: five OFL-1.1 font APKs (`FontSpec` index + STATIC TTFs +
`LICENSE=OFL-1.1`),  a specimen PNG generator (TTF → specimen image that appears in the README via P1),
`repo.json` entries (`type:"font"`, `license`, `previewUrl`, `readmeUrl`, `fingerprint`) +
provenance/NOTICE per font. P3 builds purely on P2's category + gate, without changing P2 code.
