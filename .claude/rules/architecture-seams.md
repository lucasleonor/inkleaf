# Architecture: the two seams

The whole project rests on **two load-bearing seams** that encapsulate all variability.
Above the seams, everything is source- and device-agnostic. A new source or a new
E-Ink device = **new implementation behind the interface, no core rework**. That is the
central design decision (Spec §3) — it must never be softened.

```
┌─ UI (Compose, app) — source-/device-agnostic ─────────────┐
└──────────────── ↓ ──────────────────────── ↓ ─────────────┘
┌─ Domain (knows neither UI nor data nor source) ────────────┐
│  models · use cases · repository interfaces · ViewerType  │
└──────── ↓ SEAM A: sources ──────────────── ↓ SEAM B: engine ┘
┌─ MediaSource ───────────┐   ┌─ Document (render) ───────────────┐
│ KomgaSource (REST)      │   │ MuPDF (C++/JNI) → Bitmap          │
│ OpdsSource              │   │ EinkController (Onyx ⟂ No-Op)     │
│ [LocalSource, plugins…] │   │ EinkContextController (@Singleton) │
│ SourceManager + Stub     │  │ Compose reader screens             │
└─────────────────────────┘   └───────────────────────────────────┘
```

> **Target vs. current — this rule separates the two.** Binding rules must not present
> non-existent types as real (otherwise the next one — human
> or agent — builds against a phantom, see `docs-match-code` in the big-picture doc).
> The seam **design** (below) is binding; where the **current state** deviates, it says
> so explicitly. Before building, verify the current state via `grep`, don't trust the
> doc's vocabulary.

## Seam A — sources (`source-api/…/source/MediaSource.kt`)

- Every backend connection implements `MediaSource` (+ `BrowsableSource` for reading,
  `SyncingSource` for progress sync). Stable, deterministic `id` (hash of name/type/config).
- `StubSource` keeps title/ID when the real source is missing — the library never breaks.
- **Rule:** UI and `domain` know **only** the `MediaSource` interfaces, **never** `KomgaSource`/`OpdsSource`
  concretely. Anyone writing `import …source.komga…` in `app` or `domain` has violated the seam.
- Cross-source DB (`data`): every record carries `sourceId`. `LocalSource` = id 0.
- Runtime plugin loader (Phase 4) hooks in exactly here — the interface is already stable for it,
  so don't bake source-specific assumptions into the interface.
- **LocalSource built (current, 2026-06-14):** `SourceKind.LOCAL` is real — module `:source-local`
  (`LocalSource : BrowsableSource`, `id = SourceId.LOCAL = 0`) reads a user-chosen
  **SAF device folder** as a source, fully mixed with Komga/OPDS. Convention: subfolder = series,
  files in it = volumes (naturally sorted), loose root files = single-volume series. **Renderer-free**
  (does **not** depend on `render-core`): a CBZ page *is* a stored image file, so
  `openPage` returns the raw zip entry (`java.util.zip`, no decode); for PDF/CBR/EPUB, `pages()`
  returns `emptyList()` → the reader renders whole-file (see below "Reader reading path"). `SyncingSource`
  is **not** implemented (no server to sync with — progress stays local). **Cover (current,
  2026-06-16 — split by format):** `coverBytes` passes the **renderer-free** formats straight through the seam:
  **CBZ** = first zip image (`CbzArchive`), **EPUB** = the **embedded
  cover image** from the EPUB zip (`EpubCover.kt`: follow OPF — EPUB3 `properties="cover-image"`, else
  EPUB2 `<meta name="cover">`→manifest item; pure zip+text parsing, JVM-unit-tested `EpubCoverTest`).
  The EPUB cover is thus **full-bleed like the server cover** (Komga serves the same embedded image),
  **not** the reflowed first page with reading margins. **PDF/CBR** really need a render engine →
  `coverBytes` returns `ByteArray(0)`, and the cover is created **outside the source**: the `@Singleton`
  **`LocalCoverStore`** (`:data`, `com.komgareader.data.cover` — depends only on the `DocumentFactory` **interface**
  of seam B, not on a render impl; moved here from `app/data` on 2026-06-17, keeps `app` thin)
  **renders ahead** (page 0 via `DocumentFactory`/MuPDF, `renderFirstPageCover`) and
  **persists** to `filesDir/local-covers/<key>.png` — signature-keyed (`coverCacheKey(remoteId,
  size:mtime)`, pure, unit-tested), bundled concurrency (`Semaphore`), pruned
  (`coverPrunePlan`, pure). The **background prewarm** runs as `appScope.launch` at the end of
  `LocalDownloadSync.sync()` (non-blocking, idempotent) → the library grid loads immediately instead of
  synchronously rendering per cover in Coil's `fetch` (E-Ink jank). `LocalCoverRenderer` (`app/data`) is
  now only the thin **on-demand fallback** in the `SourceCoverFetcher` (Coil), which delegates to
  `LocalCoverStore.get` on empty primary bytes + `sourceId == LOCAL` (PDF/CBR; CBZ/EPUB supplies the
  source). Metadata
  best-effort: filename as base, `seriesDetail` enriches from the **first** CBZ `ComicInfo.xml`
  (one materialize, not per book — otherwise a listing would copy every file). **Important — opaque
  remoteIds:** local paths contain `/`, but the app threads remoteIds as individual nav path segments
  → `LocalSource` exposes **Base64-URL-encoded** remoteIds and decodes internally to the real path
  (otherwise routing crashes). `LocalFileCache` materializes SAF files once into the app cache
  (LRU) for random access. Wiring: `SourceKind.LOCAL` branch in `SourceRegistration`
  (`LocalSourceFactory.create(context, name, treeUri)`, `@ApplicationContext`). **Folder choice in
  Settings → Downloads** (not in the server dialog — UX decision 2026-06-14: a local folder is
  not a server, so it is **hidden** from the "Connected servers" list via a `kind != LOCAL` filter):
  **ONE** folder picker (`ACTION_OPEN_DOCUMENT_TREE` + `takePersistableUriPermission`) via
  `SettingsViewModel.setBothFolders` sets the download folder **and** the local source (LOCAL upsert via the one
  rowid → no second entry) to the **same** folder; reset (`clearBothFolders`) clears both. (UX
  2026-06-20: separate "Download folder"/"Local folder" sections + "Shared folder" button
  merged — the user maintains only one folder. The two persistence backends stay internally
  separate.) The path is shown **fully qualified** (`treeUriToDisplayPath`: SAF tree URI →
  `/storage/emulated/0/…`).
  **E2E (emulator, 2026-06-14):** folder choice →
  library (series+volumes+loose works) → CBZ-PAGED (zip extract) + PDF (whole-file MuPDF) rendered,
  persistence across restart. (EPUB delivers bytes correctly; crengine `.so` missing for x86_64 emulator —
  arm64 Boox unaffected.) V1 = one folder; multiple folders = additive target.
- **Local works = "downloaded" (current, 2026-06-14):** works of the LOCAL source are mirrored into the
  **download table** (user decision: local == downloaded). `LocalSource.asDownloadedBooks()`
  builds `DownloadedBook`s (sourceId=0, `localPath` = real SAF document URI via O(1)
  `LocalFolderScanner.documentUri`, ids = the opaque encoded remoteIds, `totalPages=0`); the `@Singleton`
  **`LocalDownloadSync`** (app/data) **reconciles** the table (upsert all, delete stale sourceId=0 rows;
  folder gone → all sourceId=0 rows gone) and runs via `SyncCoordinator.onAppStart`/`onServerChanged`/
  `onManualReload`. Consequence: local works carry the **local/download badge** (`isLocal` from the download table)
  and read via the **offline path** (`documentFactory.open` from the content URI) instead of `openPage` — the
  CBZ zip-extract path thereby goes unused for local works (remains for other stream-less sources). **Deleting
  a local work deletes the REAL file** (no trash) — `SeriesDetailScreen` intercepts removal for
  sourceId=0 and first shows a **warning `EinkModal`** ("Delete local file?"), confirmed → `removeDownload`/
  `removeAll` → `DownloadManager.delete` → `DocumentFile.delete`. "Download all" skips local works
  automatically (`!in localBookIds`). E2E-verified (badge + warning modal + cancel leaves the file intact).
- **External file "open with" via transient download row (current, 2026-06-15):** a `.epub`/`.cbz`/`.cbr`/`.pdf` handed over via VIEW intent
  (Boox file manager / "Open with") opens **without** a new
  `MediaSource` — via the reserved transient source id **`SourceId.EXTERNAL = 1L`** (`source-api`) and
  the **existing offline/download reading path**. `ExternalBookOpener` (`app/data`): `prepareEphemeral`
  inserts a transient `DownloadedBook(sourceId = SourceId.EXTERNAL, localPath = content URI)` → the
  existing reader reads it (`documentFactory.open`, no reader rework); `importToFolder` copies via
  `DocumentFile` into the local(=download) SAF folder; `purgeTransient`
  (`DownloadRepository.removeBySourceId` → DAO `deleteBySourceId`) cleans up the EXTERNAL rows at
  `SyncCoordinator.onAppStart`. **`LocalDownloadSync` reconciles only `sourceId == SourceId.LOCAL`** (id 0),
  so it never touches the EXTERNAL rows (id 1) — hence the separate reserved id. `detectBookFormat(mime,
  fileName): BookFormat?` (`domain/usecase`, `enum BookFormat{CBZ,CBR,PDF,EPUB}`) determines the viewer resolution
  (route `viewerMode=PAGED`, EPUB→Novel via the format). `MainActivity` carries the VIEW `<intent-filter>`
  (content schema, book MIME types + `application/octet-stream`), catches the intent in `onCreate`/`onNewIntent`
  and shows — depending on the persisted `SettingsRepository.externalOpenBehavior`
  (`ExternalOpenBehavior{ASK,IMPORT,READ_ONLY}`, Room key `external_open_behavior`, no migration) — a
  prompt `EinkModal` (remember checkbox + import folder picker), imports directly, or opens read-only.
  Editable in Settings → Downloads; there the download-folder picker now also sets the local folder
  (`SettingsViewModel.setBothFolders` as default; the separate "Shared folder" button is removed).
  **Verification:** `detectBookFormat` unit tests + `:app:assembleDebug` green, `DownloadDaoSourceIdTest`
  androidTest green (emulator). **Not yet verified on a real arm64 Boox** (target): EPUB ephemeral open
  (crengine `.so` arm64-only) and the actual "open with" listing in the Boox file manager.
- **Current state (2026-06-08): the integration side is wired.** `SourceManager` is populated in `app`
  via `SourceRegistration` from the `ServerConfig`; `ActiveSource` (app/data) is the
  agnostic resolver for all ViewModels. Images/pages **and** covers flow through the seam
  (Coil `SourcePageFetcher`/`SourceCoverFetcher` → `BrowsableSource.openPage`/`coverBytes`); there is
  **no** `AuthHeaders` anymore and no source-specific URL/auth in the UI. `BrowsableSource`
  now carries `downloadFile(…, onProgress)`, `seriesIdOf`, `coverBytes`. `KomgaSource` types
  live only in `ActiveSource`/`SourceRegistration`/`KomgaSourceProvider`.
  **Streaming download (current, 2026-06-24):** `BrowsableSource.downloadTo(id, out: OutputStream, onProgress)`
  streams the book file in 64-KB chunks directly into the target stream — **never** the whole file in RAM. Default
  = buffered via `downloadFile` (backward compatible, OPDS/plugins), `KomgaSource` overrides with a real
  stream. `DownloadManager.store(…)` now takes a `write: suspend (OutputStream) -> Unit` lambda instead of
  `bytes` and streams into the SAF-/filesDir file (deletes a half-written file on error). **Reason:**
  `downloadFile` buffers the file in `ByteArrayOutputStream` + copies it again on `toByteArray()` →
  multiple/large downloads blew the ~256-MB E-Ink heap (`OutOfMemoryError` with 4 parallel ~58-MB CBZ,
  on a real Boox 2026-06-24). `downloadFile` remains for the in-RAM consumers (reader render, screensaver).
- **Multi-source wired (2026-06-09, #7 P2/P3):** N sources at once, mixed.
  `ActiveSource` offers `all()` (aggregation) + `get(sourceId)` (exactly the source of a work).
  The former `current()` transition API is **removed** (2026-07-03, R2): it bound works/groups to
  the first source (work-resolver bug) — the last consumers (`Groups` container picker + creation,
  `ColorFilter` preview) are switched to `all()`/`get()`. The `sourceId` of each work is **threaded through navigation**
  (`series/{seriesId}/{sourceId}`, `reader/{bookId}/{sourceId}/…`), and all consumers
  resolve **per work** via `get(item.sourceId)` instead of "the first/active" (`LibraryViewModel`
  aggregates via `all()`; `SeriesDetail`/`Reader`/`Novel`/`GroupBrowse`/`Groups` via `get`).
  Settings manages a **server list** (add + remove individual). Emulator-verified.
  **Current (2026-06-09): OPDS as second live source verified live-mixed.** Komga REST + OPDS
  registered at the same time, `ActiveSource.all()` returns both, OPDS work loaded via `downloadFile`
  — proven by `MixedSourcesLiveTest` on the emulator. `OpdsSource` now carries
  basic-auth credentials (Komga OPDS accepts no `X-API-Key` header). Details/integration rule:
  `source-agnostic-integration.md`.
- **Plugin loader built (current, 2026-06-11):** the runtime plugin mechanism for source plugins (Phase 4,
  type a) is real. `plugin-api` (pure JVM, `com.komgareader:plugin-api:0.1.0`) contains the ABI contract:
  `SourcePlugin` (interface: `metadata`, `configSchema()`, `create(config): BrowsableSource`),
  `PluginMetadata`, `ConfigSchema`/`ConfigField`/`FieldType{TEXT,SECRET,URL,BOOL,NUMBER}`, `PluginAbi`
  (VERSION=4, MIN_SUPPORTED=1) and `ColorPresetSpec`. It does `api(project(":source-api"))`, thereby re-exporting
  all seam-A types; `domain` and `source-api` are also published as 0.1.0 to mavenLocal,
  so plugins can resolve the transitive dependency.
  `plugin-host` (Android lib) contains: `AbiGate` (pure 2-int gate), `PluginSignature`/`PluginConfigHash`
  (pure, unit-testable helpers), `PluginManifestKeys` (`ENTRY_CLASS`=`com.komgareader.plugin.SOURCE`,
  `ABI_VERSION`=`com.komgareader.plugin.ABI_VERSION`), `DiscoveredPlugin` (carries `entryClass`) and
  `PluginHost(context)` with `discoverPlugins()`/`sourceFor(pkg, entry, expectedSignature, config)`.
  Loading happens via `PathClassLoader(appInfo.sourceDir, nativeLibDir, hostClassLoader)` (Mihon model) —
  no `DexClassLoader` of downloaded `.dex`, only the OS-installed APK is loaded. **Security model:
  TOFU** (trust-on-first-use): the trust gate is the cert-SHA-256 pin in `PluginHost.sourceFor` — a plugin
  is only instantiated when the current package signature matches the pin confirmed on first add.
  **Three seam hardenings discovered+fixed in E2E (2026-06-11)** (litmus "does it work on a real device?"):
  (1) **Package visibility** from API 30 — the host needs `QUERY_ALL_PACKAGES` (app manifest), otherwise
  `getInstalledPackages` doesn't see the plugin APK at all; deliberately chosen over intent `<queries>` to keep
  the plugin contract minimal (a plugin declares only metadata, no discovery component). (2) **Multidex foreign load** —
  `createPackageContext` loads only the primary `classes.dex` for a foreign package; the entry class of large plugins
  (Retrofit/serialization → multidex) lives in `classesN.dex` → `ClassNotFoundException`. `PathClassLoader` over
  `sourceDir` loads all dex (hence the move away from `createPackageContext`). (3) **ABI metadata** read robustly as
  int **or** string (`aapt` types `android:value` inconsistently).
  **Wiring:** `ServerConfig.extras: Map<String,String>` (domain, current) carries plugin config values +
  reserved wiring keys `__pkg`/`__entry`/`__sig`; keystore-encrypted in Room (columns
  `extrasCiphertext`/`extrasIv`, migration 14→15). `SourceRegistration.build()` has a
  `SourceKind.PLUGIN` branch: reads `__pkg`/`__entry`/`__sig`, filters out `__` keys, delegates to
  `pluginHost.sourceFor(...)`. Concrete source types stay exclusively in the wiring layer
  (`SourceRegistration`, `PluginHost` via Hilt in `AppModule`).
  **First APK plugin:** Kavita source (`plugin/komga-kavita-source/`, separate git repo, gitignored)
  implements `BrowsableSource`+`SyncingSource` and links `plugin-api` as `compileOnly`. **E2E-verified
  (2026-06-11):** `KavitaPluginLiveTest` on the emulator against Docker Kavita ([[local-test-kavita]]) — the whole
  chain discovery→ABI→TOFU signature→PathClassLoader load→`browse`/`books`/`pages`/`openPage` green, plus
  TOFU negative test (wrong pin does not load). **Plugin SDK (current, 2026-06-11):** a **single shaded**
  module `:plugin-sdk` (`com.komgareader:plugin-sdk:0.1.0`, Shadow without relocation) bundles
  plugin-api+source-api+domain (only `com.komgareader.**`, no third-party libs, clean POM) — plugins link **only
  that** `compileOnly`. The separate publishes of the three modules are gone. The Kavita plugin uses it; E2E green.
  Settings page: Settings "Add server" lists discovered plugins, shows the TOFU trust dialog
  (fingerprint display), then the generic `PluginConfigForm` from the `ConfigSchema`.
- **Data-only discovery generalized (current, 2026-06-12):** the data-only mechanics are now
  **categorized**: `PluginCategory{COLOR_PRESET,READER_PRESET,LANGUAGE,UI_PACK,PANEL_MODEL}`
  (plugin-api, ABI `VERSION=4`/`MIN_SUPPORTED=1`, additive — `PANEL_MODEL` has been the
  5th category since 2026-06-14, the `VERSION` bump 2→3 came with it; 3→4 brought `FieldType.NUMBER` + generic
  data-plugin config, see below). Manifest keys `DATA_CATEGORY`+`DATA_ASSET` (with
  legacy alias `COLOR_PRESETS`). `PluginHost.discoverDataPlugins(category)` is the generic
  discovery; the **shared private `scanDataPluginManifests`** helper (via
  `resolveDataPluginManifest`) backs it, and both metadata-discovery methods
  (`discoverDataPlugins`/`discoverDataPluginInfos`) delegate to it; `discoverColorPresetPlugins()`
  is now only a thin wrapper on top (+ `parsePresetSpecs`). Reader-preset/language plugins (Spec 2)
  hook in as new categories without a discovery rework. **Distribution:** no `/plugins/`
  in the app repo — all plugins (built APKs + `repo.json` index) live in the separate
  distribution repo `Gabriel-Graf/KomgaReaderPlugins` (`PluginRepoDefaults.OFFICIAL_URL`); the
  repo browser loads/verifies/installs from there. Data-only APKs are debug-signed (fingerprint
  in the index).
- **Reader-preset + language plugins (current, 2026-06-12, Spec 2):** two new data-only categories via
  `discoverDataPlugins`: `READER_PRESET` (named partial snapshots of the reader settings → `parseReaderPresetSpecs`
  → `applyReaderPreset` mutates only set fields, **no** Room table) and `LANGUAGE` (runtime i18n override
  `MapBackedStrings` with EN fallback, the `language` setting holds any code, `resolveStrings` in MainActivity).
  Source plugins are now also addable via the "Add server" selector ("Plugin" segment, shared
  `AddPluginSourceModals` flow), not only in the Plugins tab. Deliverables live in the
  distribution repo `KomgaReaderPlugins` (debug-signed APKs + `repo.json` entries `type:
  language|reader_preset`, `abiVersion:2`): `komga-lang-{es,fr,it}` (LANGUAGE) +
  `komga-reader-preset-eink` (READER_PRESET).
- **External UI pack (current, 2026-06-12, L2 — capstone of UI modularity):** fourth data-only category
  `UI_PACK` via `discoverDataPlugins` — an **externally installable** APK delivers a pure JSON asset
  `ui_pack.json` (manifest `DATA_CATEGORY=UI_PACK`/`DATA_ASSET`/`ABI_VERSION=2`, `android:hasCode="false"`),
  that **declaratively** replaces parts of the UI (no plugin Compose, no host-privilege risk). **Three
  sections, all optional** (subset packs, missing → host default): `shell.navStyle` (BOTTOM_BAR/DRAWER) ·
  `icons` (IconKey name→IconKey name remap among the existing Lucide glyphs, I1) · `theme`
  (`accent` hex + `cornerRadius` dp). The pure path stays pure: `UiPackSpec` (domain, **primitives only**),
  `parseUiPackSpec` (data, `org.json`, ABI range check); the translation into ui-api/Compose types
  (`toIconPack`/`shellOverride`/`tokenOverride`, `app/ui/pack/UiPackApply.kt`) happens **only in `:app`**.
  **Three apply paths:** icons → `ActiveIconPack.current` via `LaunchedEffect` in `MainActivity` (process-global,
  I1: live only after recompose/restart) · shell → `ShellPackRegistry.forFormFactor(ff, override)` (the
  navStyle override **beats** the form-factor default, passed through in `HomeScreen`) · theme →
  `KomgaReaderTheme(tokenOverride = …)`. **E-Ink invariant host-enforced:** the **accent override** applies
  ONLY when `LocalDisplayBehavior.current.allowsAccentColor` (mono E-Ink ignores it → stays black);
  corner radius/shell/icons are invariant-neutral and always apply. The active selection persists like LANGUAGE
  (setting key `active_ui_pack`, `Flow<String>`, **no** migration; picker "UI pack" in
  `AppearanceSettingsContent`, "Standard" = none). Discovery+prune in `PluginCatalog`
  (`uiPackPlugins`/`uiPackDataPlugins`; the active pointer falls back to `""` when the package disappears);
  Plugins tab filter `UI_PACKS`; repo index type `ui_pack`→`PluginKind.UI_PACK` (install/fingerprint path
  unchanged). Sample APK `plugin/komga-ui-pack-sample/` (standalone, gitignored). **No** ui-api code ABI
  freeze in L2 (data packs don't link ui-api — the contract is the JSON schema); code UI packs/external
  per-slot packs remain additive target.
- **Panel-model plugin (current, 2026-06-14, ML panel detector):** fifth data-only category
  `PANEL_MODEL` (ABI bump `VERSION=2`→`3`). A PANEL_MODEL plugin is a **data-only APK** that
  ships a binary **ONNX model** as an asset (manifest `DATA_CATEGORY=PANEL_MODEL`,
  `DATA_ASSET=<model>.onnx`, `ABI_VERSION=3`; since ABI 4 optionally also `DATA_CONFIG=config.json` for
  configurable parameters — see "Generic data-plugin config" below). **Special feature vs. the other data categories:**
  the asset is several MB, so it must **never be read during the scan**. Therefore `plugin-host`
  now has **binary/metadata-separated** discovery: `DataPluginInfo` (metadata only, no
  asset bytes), `PluginHost.discoverDataPluginInfos(category)` (metadata-only, for lists/UI) and
  `PluginHost.binaryDataPluginBytes(category): ByteArray?` (reads the ONNX **lazily**, only when actually
  needed). The `PanelSourceProvider` (seam B above) consumes `binaryDataPluginBytes`. Repo layer:
  `PluginKind.PANEL_MODEL`, `pluginKindOf("panel_model")`, `PluginTypeFilter.PANEL_MODELS`. Discovery
  metadata-only in `PluginCatalog`; the Plugins tab lists + filters them (label "Panel model", filter
  "Panel models"); the plugin info modal knows the new kind. Persisted setting **`useMlDetection`**
  (`SettingsRepository`, default **true**, Room key `use_ml_detection`, **no** migration; toggle in
  Settings → Comic). Distribution like the other categories via `KomgaReaderPlugins` (`type:panel_model`,
  `abiVersion:3`).
- **Generic data-plugin config (current, 2026-06-17):** ABI bump `VERSION=3`→`4` (MIN_SUPPORTED stays 1).
  **Correction (2026-06-22):** this bump was additive for data-only plugins, **not** binary for
  code plugins — `FieldType.NUMBER` added the constructor parameters `min/max/step` to `ConfigField` and thereby
  broke the JVM signature of the 5-arg constructor that older source-plugin APKs (Kavita/Calibre)
  were linked against → `NoSuchMethodError` on instantiation (reproduced on a real Boox 2026-06-22). Healed
  by an **explicit legacy 5-arg secondary constructor** on `ConfigField` (binary compatibility restored,
  `ConfigFieldTest.legacy_five_arg_constructor_stays_binary_compatible` as reflection guard) — that is why
  MIN_SUPPORTED stays 1. **The integer ABI gate does not detect signature breaks** (an `ABI_VERSION=1` plugin passes
  through gate `1..4`, then crashes on instantiation); additionally `PluginHost.discoverPlugins` now isolates
  per plugin (`runCatching`), so an incompatible plugin never masks the healthy ones. New manifest key
  `PluginManifestKeys.DATA_CONFIG` (`com.komgareader.plugin.DATA_CONFIG`)
  carries the asset name of a `config.json` schema file (parallel to `DATA_ASSET`). `DataPluginInfo`
  carries the new field `configAssetName: String?`. `PluginHost.dataPluginConfigJson(packageName): String?`
  reads the asset resources-only (currently limited to `PANEL_MODEL`). New `FieldType.NUMBER` in
  `ConfigSchema`/`ConfigField` (with nullable `min`/`max`/`step: Double?`). Parsing: pure
  `parseConfigSchema(json): ConfigSchema?` in `data/.../plugin/ConfigSchemaParser.kt` (org.json; unknown
  types are skipped; null on invalid JSON). Persistence: `SettingsRepository.pluginConfig(pkg,
  key): Flow<String?>` + `setPluginConfig(...)`, key schema `plugincfg:<pkg>:<key>` — **no new
  Room table, no migration**. UI: gear icon on the PANEL_MODEL row in `PluginsScreen` (only when the schema
  is non-empty) opens an `EinkModal` with the shared `PluginConfigForm`; NUMBER fields render as a discrete
  `EinkSliderRow` (E-Ink-safe, no Material slider). `PluginConfigForm` is shared between
  code plugins and data plugins.
- **Font plugins (current, 2026-06-14, P2):** sixth data-only category `PluginCategory.FONT` via
  `discoverDataPlugins(FONT)` (additive; `PluginAbi.VERSION` is 4, bumped from 3 by PANEL_MODEL and
  to 4 by the config feature) — an **externally installable** APK
  delivers TTFs as assets (manifest `DATA_CATEGORY=FONT`/`DATA_ASSET=<index.json>`/`LICENSE=<SPDX>`,
  `android:hasCode="false"`, `assets/fonts/*.ttf`). `DiscoveredDataPlugin` now also carries `license` +
  `versionCode`; manifest key `PluginManifestKeys.LICENSE` is new. `PluginHost.extractFontAsset(pkg, assetPath,
  destRoot)` extracts the TTF to permanent, version-keyed storage
  (`filesDir/plugin-fonts/<pkg>/<versionCode>/<basename>`, outdated version directories are pruned).
  **Hard SPDX license gate** (`FontLicensePolicy.isLicenseAllowed`, `data`, allowlist {OFL-1.1, Apache-2.0,
  CC0-1.0, MIT, Ubuntu-1.0}, case-insensitive): gate A at repo install (`PluginCatalog.install`, on
  `entry.license`), gate B at sideload (filter in `scanLocal`, on manifest `DiscoveredDataPlugin.license`).
  Not listed → never installed/registered; the APK license is authoritative, `FontSpec.license` is display only.
  Wiring: `PluginCatalog` merges license-allowed plugin fonts into `allNovelFonts`
  (= `NovelFonts.ALL` + plugin fonts), offers `fontDataPlugins` (raw) + `fontSampleFiles` (family→file);
  a vanished plugin resets `novelFontFamily` to the default. Repo index type `font`→
  `PluginKind.FONT`, Plugins tab filter `FONTS`. The render side (crengine `registerFont`/`nativeAddFont`)
  is in seam B below.

- **Collections sync bidirectional (current, 2026-06-10):** collections now sync **push AND
  pull**. The pure, purely-tested `planCollectionSync` (`domain/usecase/CollectionSyncPlan.kt`)
  decides per (collection, source) link via **last-write-wins (UTC)**: server collections that are missing
  locally are **discovered** and created locally (first connection); changed ones merge by newer
  `updatedAt`; ones deleted on the server (previously synced) are returned as `vanished` and pulled locally
  via an `EinkModal` with user confirmation. The shell `CollectionSyncManager.fullSync()`
  (`app/data`) lists all sources agnostically via `ActiveSource.allCollectionSources()`, per `kind`
  (SERIES/BOOK). Triggers device-class-gated (`aggressiveSyncAllowed`): E-Ink only at
  app start/first tab view + manually, LCD additionally on every tab open. The old `refresh()` is
  removed. **Seam change:** the server-side type `RemoteCollection` now lives in `domain/model/`
  (no longer in `source-api`) — `domain` must not depend on `source-api`, but the pure planner needs
  it; `source-api` (which depends on `domain`) references it from there. Timestamps: `RemoteCollection.updatedAt`
  + domain `CollectionSyncLink.updatedAt`, all **UTC epoch millis** (Komga `lastModifiedDate` via
  `parseIsoUtcMillis`, no offset = UTC). **Removing a server cleans up** (≠ vanish modal): when a
  connection is removed, `CollectionRepository.removeSource(sourceId)` deletes its members/sync links
  and thereby removes collections that became empty and were touched by the source (multi-source collections
  keep the other sources; foreign empty collections remain). Wired in
  `SettingsViewModel.removeServer` via `SourceRegistration.sourceIdOf(config)`. Details:
  `source-agnostic-integration.md`, `source-extensibility.md` (metadata recipe).
- **Collections offline (current, 2026-06-23):** two offline hardenings, all source-agnostic via
  `ActiveSource`. (1) **Covers never blank offline:** the `@Singleton SourceCoverCache`
  (`:data`, `com.komgareader.data.cover`) persists the raw `coverBytes` (seam A) **keyed to the work**
  (`sourceCoverKey(sourceId, remoteId, isSeries)`, sha256) — independent of a download file, unlike
  `LocalCoverStore` (file-signature-keyed, downloaded works only). Filled in three ways:
  **write-through** in the `SourceCoverFetcher` (every online-loaded cover is `putIfAbsent`-persisted),
  the `@Singleton CollectionCoverPrewarmer` (`app/data`) caches the covers of **all**
  collection members during collection sync (series that don't need to be downloaded → server cover otherwise blank offline),
  triggered via `SyncCoordinator.prewarmCovers` (onAppStart/onServerChanged/onCollectionsTabEntered),
  pruned to the current member keys (`coverPrunePlan`); **and (current, 2026-06-24)** the
  `@Singleton DownloadCoverPrewarmer` caches the **own server cover** of the work after every download
  (series + book, `coverRequests()` pure+unit-tested) via `ActiveSource` — for **every format**,
  closing the gap that downloaded CBZ/EPUB were blank/slow offline (`LocalCoverStore`
  app-renders only PDF/CBR). The `SourceCoverFetcher` fallback is now: primary (online) →
  `SourceCoverCache.get` (cached server thumbnail, instant — what the user saw online) →
  `LocalCoverRenderer.render` (download-file render, slow, only PDF/CBR) → empty. **Important: the
  order cache-before-render** — the cached thumbnail beats the slow file render. (2) **Collection detail offline = only local works:** `CollectionsViewModel.probeCollectionSources`
  probes reachability ONCE per distinct member source (one `coverBytes` fetch, 4s timeout); the
  pure `visibleMembers(members, downloadedMemberKeys(downloads, kind), onlineSources)`
  (`CollectionAvailability.kt`, unit-tested) shows a member only if its source is reachable **or**
  the work is downloaded — else the `collectionNoLocalWorks` message. Until the probe lands
  (`_onlineSources == null`) the screen shows a loading indicator (`CollectionMembersUi.loading`), no
  member flashes briefly and disappears again. Mixed-source clean (one source offline only hides its
  non-downloaded members). Build + unit green, Hilt graph on a real Boox; full offline E2E (Wi-Fi off,
  collection with downloads) device-bound open (target).
- **SyncCoordinator (current, 2026-06-11):** `app/data/SyncCoordinator.kt` (@Singleton) is the central
  sync/discovery seam: bundles app-start (`onAppStart`, latch-guarded: `fullSync` + local
  plugin scan + 1× repo fetch), server-changed (`onServerChanged` → `pullOnlySync`), reload
  (`onManualReload`: repo fetch + scan) and tab triggers (`onCollectionsTabEntered`, gated via
  `aggressiveSyncAllowed`). Call sites (`MainActivity`, `SettingsViewModel`, `PluginsViewModel`,
  `CollectionsViewModel`) only report the event. `CollectionSyncManager` remains the executor underneath.
  `PluginCatalog` (`app/data/PluginCatalog.kt`, @Singleton) holds the shared plugin-discovery state
  (local APK scan+prune, repo fetch, install). The plugin repo browser screen is removed — a unified
  Plugins page shows installed plugins on top, divider, below the discovered ones from the repos
  (type filter chip, ⚙ repo settings, ⟳ reload).

## Seam B — render & E-Ink (`render-core`, `eink-onyx`)

- **Render seam (current):** `Document`/`DocumentFactory` (`domain/render/Document.kt`) is the
  render seam: **MuPDF** renders cbz/cbr/pdf **and** EPUB into an `android.graphics.Bitmap`
  (`MupdfDocument` in `render-core`). Render target strictly separated from the view.
  If MuPDF's quality is not enough, another engine (crengine, novel reflow) hooks in behind
  `Document`/`ReflowableDocument` (Phase 4 / `novel-reflow-reader`) — without touching the rest.
- **Document language + auto hyphenation (current, 2026-06-15):** `ReflowableDocument.contentLanguage(): String`
  (default `""`, engine-neutral) returns the EPUB `dc:language` via the new JNI `nativeLanguage`
  (wraps `LVDocView::getLanguage`, mirrored on `nativeTitle` in `cr3_bridge.cpp`). The novel reader
  thereby resolves the hyphenation value **`"auto"`** via the **pure** `resolveHyphenationLang(setting, docLang)`
  (`domain/render`, "auto" → normalized supported doc language {de,en} or "" = off; explicit values
  unchanged; `SUPPORTED_HYPHENATION` mirrors `ReflowCss.PATTERN_DICTS`). `NovelReaderViewModel` reads
  `contentLanguage()` **once on open** and builds the initial `ReflowConfig` **deterministically** with
  already-resolved hyphenation (no stale read of the `combine` state flow → no double relayout/
  E-Ink flash). UI: "Automatic" in both hyphenation pickers (Settings + in-reader), i18n
  `novelHyphenationAuto` (de+en).
  **Extended (current, 2026-06-15, language selection):** default is now **`"auto"`**
  (`RoomSettingsRepository`, `?: "auto"`, no migration). The supported hyphenation languages are **domain SSOT**:
  `HyphenationLanguages.SUPPORTED` (24 base codes ar…uk) — `resolveHyphenationLang` uses them instead of the old
  hardcoded `{de,en}`. `ReflowCss.PATTERN_DICTS` (now `internal`) maps **exactly these codes** → `.pattern` filename;
  `CrengineDocumentFactory.HYPH_PATTERNS` is **derived** from it (`PATTERN_DICTS.values`), and a
  render unit test (`HyphenationParityTest`) guarantees `PATTERN_DICTS.keys == HyphenationLanguages.SUPPORTED`. The
  **full ~24 crengine `.pattern`** files sit as app assets (`app/src/main/assets/hyph/`, combo/Pinyin files
  omitted); `HyphMan::initDictionaries` registers them at startup (native side unchanged). UI: shared
  `HyphenationPicker` (composable, in **both** places) = chips **Automatic/Off** + chip **Language** → opens the
  `HyphenationLanguageModal` (`EinkInfoDialog`, scrolling list, `Locale`-localized names, alphabetical). Pure
  helpers `hyphenationModeOf(value)` (AUTO/OFF/LANGUAGE) drive the chip selection. i18n `novelHyphenationLanguage`/
  `hyphenationLanguageTitle` (de+en). Adding a hyphenation language = 1 asset + 1 `PATTERN_DICTS` entry + 1
  `SUPPORTED` entry, the parity test catches omissions.
- **Runtime font registration (current, 2026-06-14, P2):** plugin TTFs (data-only category `FONT`, see seam A)
  are hooked into the crengine font manager at **runtime** — no app restart. `domain` stays
  engine-free via `ReflowableDocumentFactory.registerFont(absolutePath): Boolean` (default no-op in
  `domain/render/Document.kt`). The crengine impl `CrengineDocumentFactory.registerFont` buffers paths before the
  (one-time) `nativeInit` boot in `pendingFontPaths` (flushed into the **single** `nativeInit` call)
  and registers live after the boot via the new JNI `CrengineNative.nativeAddFont`
  (`render-crengine/.../cr3_bridge.cpp` → `fontMan->RegisterFont`). A second `nativeInit` is forbidden.
  Wired in `PluginCatalog` (extracts TTF via `PluginHost.extractFontAsset`, calls `registerFont`).
- **Novel word bookmarks (current, 2026-06-15 — runtime verification device-bound open):** tap a
  word in the novel reader (crengine reflow path) to set/remove a numbered bookmark at exactly that word
  (list/rename/delete/jump-to; marker drawn on the page). The render seam got two new, engine-neutral
  methods on `ReflowableDocument`:
  `wordAt(page, x, y): WordHit?` + `rectsFor(page, xpointers): Map<String, IntRect>` (default no-op in
  `domain/render/Document.kt`; new engine-neutral types `WordHit`/`IntRect` there too). The crengine impl
  `CrengineDocument.wordAt`/`rectsFor` calls two new JNI `CrengineNative.nativeXPointerAtPoint` /
  `nativeRectsForXPointers` (`render-crengine/.../cr3_bridge.cpp`); jumping uses the existing
  `goToAnchor`/`seekToAnchor`. **Page-aware (2026-06-16, desync fix):** both methods carry a
  `page` index; the native side is set to it via `goToPage(page)` before the hit test — otherwise the native
  "current page" lagged **behind** the displayed page after back-navigation (VM `renderPage` caches
  and does not call native `goToPage` on a cache hit), the tap hit the wrong/no page, the marker was missing.
  The native hit test is additionally whitespace-tolerant (retry at small offsets) and logs every
  misstep (`adb logcat -s cr3bridge`). **Coordinate fix (2026-06-16, verified on a real Boox):**
  `getNodeByPoint` expects **window-/page-relative** coordinates (its `windowToDocPoint` maps into
  document coords itself) — the former `y + GetPos()` counted the page offset **twice** and always returned `null`
  ("tap marks no words"). Input is therefore raw `(x, y)`. The output rect (from `getRectEx`, document
  coords) is mapped back into window coords via the inverse: `x + pageMargin.left`,
  `y - GetPos() + pageMargin.top` (via `getPageMargins()`) — otherwise the marker drew offset by the page margin. **Local-only** (no server has word bookmarks): Room table
  `novel_bookmark` (`NovelBookmarkEntity`, `NovelBookmarkDao`, domain `NovelBookmarkRepository`,
  `RoomNovelBookmarkRepository`), `AppDatabase` 18 → 19 (`MIGRATION_18_19`) — deliberately **not** in the
  sync queue. The tap wiring runs via the declarative `ReaderTapZones` seam (A1b): bookmark mode
  → `tapZones = null` (the reader does the word hit test itself, like comic), else `HorizontalThirds`.
  Marker style (`BookmarkMarkerStyle{UNDERLINE,MARGIN,FLAG}`) + **marker color (ARGB)** have been stored
  **per bookmark** since the wide-panel redesign (see below) (`NovelBookmark.markerStyle`/`.color`,
  columns in `novel_bookmark`); the setting `bookmark_marker_style` is now only the **default for
  new** bookmarks (default **FLAG**). **Current (2026-06-16, verified on a real Boox Go Color 7 Gen2):** tap in bookmark mode
  sets the word bookmark (proven via `adb input tap` + `adb logcat -s cr3bridge`: `wordAt: HIT` →
  entry "#1 …" in the list); the word resolution hits the tapped word, the marker is
  margin-corrected. The coordinate fix above was the actual "marks no words" bug.
  **Marker fix (2026-06-16, on a real Boox: saved but no marker drawn):**
  `nativeRectsForXPointers` measured the stored start xpointer via `ptr.getRect` — for
  a single text position that yields an empty/degenerate caret rect → `rect.isEmpty()` → marker silently
  skipped. Fix: reconstruct the **word range** like `wordAt` (`ldomXRange::getWordRange` +
  `getRectEx`, `getRect` only as fallback) → the same rect `wordAt` measured when setting; the marker
  now draws. **UI swap (2026-06-16):** the table of contents is now a **chrome button** at the top
  (`NovelTocPanel` modal over `NovelTocList`), bookmarks are a **tab in the bottom sheet**
  (`NovelBookmarkList` frameless, next to typography; `NovelSheetTab{TYPOGRAPHY,BOOKMARKS}`) — swapped
  compared to before (TOC tab in the sheet, bookmark list as top modal). The expanded sheet is a
  **narrower (0.92), shorter (0.45) floating card** look (rounded, edge margin), the scrim
  stays transparent (live preview). **Wide-panel sheet redesign (current, 2026-06-16, pure UI/UX —
  runtime device-bound open):** the novel settings sheet is redesigned for wide panels.
  (1) **Per-bookmark marker style + color:** `NovelBookmark` now carries `markerStyle: String`
  (default FLAG) + `color: Int` (ARGB, default black); entity columns + DAO batch updates,
  `AppDatabase` **19 → 20** (`MIGRATION_19_20`: `ALTER ADD COLUMN` with @ColumnInfo `defaultValue` parity,
  existing rows backfilled via `COALESCE` from `bookmark_marker_style` → previous look preserved).
  `BookmarkMarkers` draws **per bookmark** in its style+color (no global `markerStyleName`
  anymore). Modes are switchable in between without changing existing ones. (2) **Bookmark tab** (`NovelBookmarkPanel`,
  replaces `NovelBookmarkList`): fixed default-marker selector + multi-select bar (all/count,
  color/marker/delete on the selection), tighter rows with color swatch → `EinkColorPicker` (palette +
  `#RRGGBB`, black default; the screen owns the one modal). (3) **Typography tab:** page margin +
  font size/line spacing/weight as a discrete `EinkSliderRow` (−/+ + gridded track + landmarks;
  margin steps `NovelSettings.MARGIN_STEPS` 12·20·25·40·50·100 with landmarks Narrow/Normal/Wide/Extra),
  alignment as `SegmentedChoiceRow`, hyphenation order Off/Auto/Language. Narrower `SheetTabRow`.
  `EinkSliderRow`/`EinkColorPicker` are new shared `ui/components` building blocks. Build green
  (`:app:assembleDebug`, `:domain:test`); word-tap render + color itself are arm64-crengine, only verifiable on a
  real Boox.
- **Device seam (current):** `EinkController` (`domain/eink/EinkController.kt`) encapsulates the device:
  `OnyxEinkController` (Boox SDK, **HW-gated** via `Build.MANUFACTURER`), `NoOpEinkController` as
  fallback. **Development never crashes on non-Boox hardware.** It carries `EinkCapabilities`
  (hasEink/canColor/canInvert, `refreshModes: List<EinkModeOption>`, `colorModes: List<EinkModeOption>`;
  empty list = axis unsupported, UI hides the section; `hasHardwareButtons: Boolean` = physical
  buttons, Onyx=true/NoOp=false) — see the big-picture doc on the device-class question.
- **Screensaver / standby image (current, 2026-06-16):** `EinkController.setScreenSaverImage(absolutePath): Boolean`
  (domain, default `false`; NoOp inert) sets the device standby image. **Onyx impl** uses
  `ScreenSaverUtils.setScreenResource(ctx, path, TYPE_SCREENSAVER, true)` (`com.onyx.android.sdk.api.device.screensaver`) —
  a **normal, non-system app may do that** (PoC + physically verified on a real Boox; not overridden by the system). **Hard requirement:** the image must be in **public shared storage** (the Onyx system process
  runs as another uid) — `filesDir` → "Image file not exists!", `Android/data` external → EACCES (FUSE); therefore the
  `@Singleton ScreenSaverManager` (`app/data`) publishes via **MediaStore/Pictures** and passes the resolved
  absolute path through (`coverBytes`/custom bytes → Bitmap → PNG, one reused file). **Feature
  (current, 2026-06-16):** Settings → Appearance → "Screensaver" (`ScreenSaverMode{OFF,CUSTOM,BOOK_COVER}`,
  Room keys `screensaver_mode`/`screensaver_custom_uri`, **no migration**, gated via `capabilities.hasEink`;
  **default `BOOK_COVER`** (2026-06-18 — the standby shows the work cover by default on the E-Ink target; explicit
  OFF is respected, only an unset value falls back to BOOK_COVER). `ScreenSaverManager.applyCached` aborts early on
  non-E-Ink (`!capabilities.hasEink`), so the default doesn't pointlessly write a cover into the LCD gallery.
  CUSTOM = SAF-chosen image (persistable URI); BOOK_COVER = on opening every work, its cover is set as
  screensaver. **Off-load path via a WorkManager worker (current, 2026-06-18):** `ReaderViewModel.init` only enqueues
  `ScreenSaverScheduler.schedule(sourceId, bookId, viewerMode, format)` (`enqueueUniqueWork(REPLACE)` — the last
  opened work wins); the `@HiltWorker ScreenSaverCoverWorker` calls the `@Singleton ScreenSaverCoverResolver`, which
  **(1)** sets the server cover immediately = **crash fallback** (`needsHighResUpgrade` policy beforehand) and **(2)** upgrades to high resolution when the cover is too small **once the short edge < screen edge** lies (every upscale blurs on the E-Ink panel — the Onyx standby additionally dithers/downscales, and fill/crop scales to full screen width; therefore **no** "close enough" thumbnail suffices, corrected 2026-06-23 from the earlier `< half screen edge` threshold that left medium ~1067px Komga thumbnails blurry-upscaled). Thus cover generation no longer blocks the reader start; all resolver calls are exception-safe + the worker always returns `Result.success()`.
  — **per type**: webtoon = series cover (no upgrade), paged/comic/novel = work cover. High-res source: the
  **full first page** via `openPage(0)` (image works, native resolution) resp. — when not streamable (EPUB/whole-file)
  — **load the whole file + extract the cover** (EPUB embedded cover `extractEpubCoverImage`, else MuPDF `renderFirstPageCover`);
  that also fixes the novel sharpness (Komga serves only a ~195×300 thumbnail for EPUB). Komga's cover *thumbnail* is per
  series 200×300…720×1024 → below the screen edge = blurry upscaled, therefore **always** only a fallback (the full
  first page wins once it is bigger). **Fit (current, 2026-06-23):** the standby image is created in `fitToScreen`/
  `fitCentered` (pure, `ScreenSaverManagerTest`) — letterbox (contain, whole image, centered) or fill/crop (cover/zoom).
  **In cover/zoom mode, never upscale beyond native resolution** (user decision 2026-06-23, sharpness over fill): a high-res cover is **down**scaled to screen size and the overflow is **top-aligned** (cropped only at the bottom), so the title stays visible; a cover **below screen size** (e.g. a
  ~1067px manga page on a 1264px standby width) stays **native + centered** (sharp, minimal margin) instead of upscaled-blurry — upscaling adds no detail, only softness. Applies to screensaver + power-off
  (both via `fitToScreen`). The image is sharpened + boosted in contrast/saturation before publishing (`enhanceForEink`) to compensate the Onyx standby renderer's softening/desaturating (no SDK quality knob exists); the standby-reload broadcast is sent immediately **and** after 1.5 s (async `setScreenResource` race → otherwise only the first set is visible). **Not visually verifiable via adb** (Onyx standby is a Daydream overlay, SurfaceFlinger doesn't see it); `ScreenSaverManager` verified end-to-end on a Boox
  (`adb logcat -s ScreenSaverManager OnyxEinkController` + Onyx "scanned successfully").
- **Reader input (current, 2026-06-15 — hardware buttons, manual refresh):**
  Two additive extensions of the device seam for device-local reader input, all agnostic
  (NoOp inert). (1) **Press kind:** `ButtonEvent` now carries `press: PressKind {SHORT, LONG}`
  (default SHORT, source-compatible). `MainActivity` classifies short/long volume presses via
  the Android long-press lifecycle (`startTracking`/`onKeyLongPress`/`onKeyUp`). **Finding + correction
  (2026-06-16, proven on a real Boox via `adb logcat -s HwButtons`):** the Go Color 7 Gen2 makes
  **real long-press impossible** — its firmware **collapses every hold into a single instant tap**
  (one `onKeyDown`+`onKeyUp` 1 ms apart, `downTime == eventTime`, `repeatCount = 0`, no second
  event — no matter whether held 0.1 s or 3 s). Neither `onKeyLongPress` (never fires) nor a hold-duration measurement ever sees a hold; the Onyx-own app can only do it because it reads **`/dev/input` directly as a system app**.
  Therefore `MainActivity` triggers the shortcuts via **double press** (two discrete taps of the same button
  within `doublePressMs = 300ms`): first tap = page turn + window sharp, second tap = shortcut
  (`longPress = true` path). `onKeyLongPress` stays as a secondary trigger for real Android devices that
  deliver it. The `PressKind.LONG`/`volumeButtonEvent(.., longPress)` wiring stays unchanged —
  on the Boox, "LONG" is now only the **shortcut signal**, triggered by double press instead of holding.
  the pure `volumeButtonEvent(keyCode, longPress)` maps: short → `PAGE_PREV`/`PAGE_NEXT` (page turn
  unchanged), long → `VOLUME_UP`/`VOLUME_DOWN` with `LONG`. All three reader VMs ignore LONG
  for page turning; the shared `ReaderShortcutsViewModel` (one place, not per-VM) maps
  `VOLUME_UP,LONG` → **Home** (`homeRequests` flow, hooked from `ReaderRoute` to `onHome`) and
  `VOLUME_DOWN,LONG` → **manual full refresh**. (2) **Manual GC refresh:** `EinkController.refresh`
  is now **real** on Onyx for `RefreshMode.FULL` (`EpdController.applyTransientUpdate(UpdateMode.GC)`
  — `repaintEveryThing` does **not** exist in SDK 1.3.5); `EinkContextController.manualFullRefresh()`
  is the agnostic trigger (NoOp = no-op). **Boox-verified** (buttons/refresh on real HW;
  `adb logcat -s OnyxEinkController HwButtons`).
- **Frontlight REMOVED (current, 2026-06-17):** the former brightness capability (`EinkCapabilities.brightnessRange`,
  `EinkController.setBrightness`/`brightness()`, `BrightnessBar`, `FrontlightHolder`, `SettingsRepository.frontlightLevel`,
  the edge-swipe strips in `DefaultReaderScaffold`) is **completely deleted**. Reason: on the only target device
  (Go Color 7 Gen2) the frontlight is **hardware-impossible** to control from a sideloaded app — onyxsdk-device 1.3.5
  doesn't know the qcom/`lito` chipset (`getBrightnessType()==NONE`, every provider/setter a no-op), and the
  sysfs node `/sys/class/backlight/onyx_bl_br` needs system context (app = EACCES, SELinux untrusted_app). It was
  thus pure dead surface (cap delivered `null` → UI always hidden). A future Boox whose SDK *really* controls the frontlight
  gets the capability back as an **additive** seam-B extension — no core rework. → [[onyx-frontlight-index-providers]]
- **Reader gestures + button overview (current, 2026-06-16, novel-reader polish):** (4) **System-gesture exclusion:**
  `ReaderScaffoldState.gestureExclusion` (host-enforced, opt-in per reader) lays out two full edge strips with
  `Modifier.systemGestureExclusion()` → edge swipe goes to the reader instead of system back (OS cap 200dp/edge,
  pure marking without `pointerInput` → steals no taps). **Only the novel reader** (`gestureExclusion = true`). The
  **system home swipe (from the bottom) CANNOT** be disabled (OS guarantee) — only the back edges.
  **Device finding (2026-06-16, real Boox):** the Go Color 7 runs **3-button Android nav**
  (`settings get secure navigation_mode == 0`), so there is no Android gesture-nav back swipe at all —
  `systemGestureExclusion` is **ineffective** there. The "swipe-back/from-bottom" gestures the user complains about
  are **Onyx-own system gestures** (Boox-proprietary), reachable by **no** Android API; they can only be
  disabled in the **Onyx system settings**. The code stays (correct for real Android gesture-nav devices). (5)
  **Button overview:** read-only settings section `SettingsSectionId.BUTTONS` (`ButtonsSettingsContent`) shows the
  two double-press bindings (double-volume-up→Home, double-volume-down→full refresh), gated via
  `EinkCapabilities.hasHardwareButtons` (not via `displayMode` — buttons are physical). (6) **Bottom-sheet polish:**
  the sheet "scrim" is a **transparent** tap dismisser (no dimming → live preview of the reflow changes),
  the collapsed peek bar is **black/white** like `DefaultReaderOverlay`.
- **E-Ink refresh + color (current, 2026-06-13 — context-based EinkWise path):**
  The refresh mode and the system color mode are applied **per reading context** via the Onyx EinkWise API.
  Core types in `domain/eink/`:
  `EinkContext{HOME,PAGED,WEBTOON,COMIC,NOVEL}` — what is currently on the screen;
  `EinkModeOption(id, label)` — a mode advertised by the device;
  `EinkContextProfile(refreshModeId?, colorModeId?)` — profile per context (null = leave device default
  untouched);
  `resolveEinkProfile(userOverride, deviceDefault)` — pure function, unit-tested
  (`EinkProfilesTest`): a set override wins, unset axes fall back to the device default.
  `EinkController` has new: `applyRefreshMode(id?)`, `applyColorMode(id?)`,
  `defaultProfile(context): EinkContextProfile`.
  `OnyxEinkController` maps ids to `EpdController.setAppScopeRefreshMode(UpdateOption)`
  (hd→NORMAL, balanced→FAST_QUALITY, regal→REGAL, speed→FAST, ultra→FAST_X) and switches
  system color via `enableColorAdjust()`/`disableColorAdjust()`. Device default: WEBTOON→speed,
  all others→hd, color always system.
  `EinkContextController` (@Singleton, `app/data`) is the imperative shell singleton: reads
  the user override from `SettingsRepository.einkContextProfiles` (JSON blob, Room key
  `eink_context_profiles`, no migration), resolves the profile via `resolveEinkProfile` and
  calls `controller.applyRefreshMode`/`applyColorMode`. `EinkContextEffect(context)` is the
  matching composable: `LifecycleResumeEffect` makes sure the right profile is restored
  after a push (e.g. reader→home) on resume as well. Every screen declares its context: `HomeScreen→HOME`,
  `ReaderRoute` maps `ViewerMode`/`ReaderContent.Novel`.
  Settings section **"E-Ink dynamics"** (matrix context × {refresh, color}): only visible on
  Boox (refreshModes/colorModes non-empty). Replaces the old `deviceManagedRefresh` toggle.
  Removed: `RefreshScheduler` (domain + test), `OnyxRefresher` (eink-onyx), `EinkReaderEffect`,
  `ReaderEinkHolder`, `Viewer.refreshScheduler` property, `deviceManagedRefresh` setting,
  `ReaderPresetOverrides.deviceManagedRefresh` field (legacy JSON key ignored on read),
  `enterFastMode`/`fullRefreshNow`/`fullRefreshIfNeeded` in `OnyxEinkController`.
- **Panel-detection seam (current, 2026-06-14 — external lib + ML swap):** comic panel detection
  (guided comic reader) no longer sits in the deleted in-tree module `:guided-view`, but
  in the **published lib `comic-cutter`** (`io.github.gabriel-graf:comic-cutter-jvm:0.4.0` +
  `comic-cutter-onnx-jvm:0.4.0`, package `com.panela.comiccutter.*`; + `com.microsoft.onnxruntime:
  onnxruntime-android` for the ML runtime). **0.4.0 new:** `PanelRect.score: Float` (ML confidence,
  default `1.0f`) + `NormRect.score` are passed through `PanelGeometry.normalize` — the
  ML source fills them, the geometric source returns `1.0f`. The lib is the old guided-view detector
  as an artifact (identical classes `PanelDetector`/`PanelGeometry`/`NormRect`/`PanelRect`/`GuidedNavigator`/
  `GuidedPosition`/`ReadingOrder`/`ReadingDirection`) **plus** an ML stack (`PanelSource`,
  `GeometricPanelSource`, `MlPanelSource`, `MlFilter`, `ModelRunner`, `OnnxModelRunner` —
  the latter in the sub-package `com.panela.comiccutter.onnx`). **The seam is `PanelSource`:** the
  `@Singleton` **`PanelSourceProvider`** (`app/ui/reader/PanelSourceProvider.kt`) provides the
  `com.panela.comiccutter.PanelSource` to use — `GeometricPanelSource()` by default, or
  `MlPanelSource(OnnxModelRunner(bytes), MlFilter(minConfidence, ...))` when
  `SettingsRepository.useMlDetection` is on **and** a `PANEL_MODEL` plugin is installed
  (`PluginHost.binaryDataPluginBytes`); every error (no plugin, ONNX init) **degrades cleanly**
  to geometric, the chosen source is cached. **`min_confidence` configurable (current,
  2026-06-17):** `PanelSourceProvider` reads the value via `SettingsRepository.pluginConfig(pkg,
  "min_confidence")` via `resolveMinConfidence(stored): Float` (pure, default `0.55`, package
  `com.komgareader.model.panel.yolo`) instead of hardcoded; cache invalidated on value change. The
  in-app `configSchemaFor(PANEL_YOLO_PKG)` additionally enforces its own `min_confidence` NUMBER field
  (`PANEL_MIN_CONFIDENCE_FIELD`, 0.10–0.95, step 0.05, default 0.55), so the slider gets correct bounds
  + default independently of the plugin's external `config.json` (a broken/missing
  range otherwise pinned it to the minimum). NMS/IoU stay hardcoded. `ComicReaderViewModel` injects the provider;
  `ComicPageLoader.detect(page, panelSource)` detects and **sorts the result into reading
  order** (`ReadingOrder.sort(panels, LEFT_TO_RIGHT)` — the ML source delivers
  confidence order, geometric was already sorted → idempotent). Everything behind it
  (`PanelGeometry.normalize`, the degenerate guard `<2 panels || maxAreaFraction>0.85`,
  `GuidedNavigator` stepping, the E-Ink dynamics wiring) is **unchanged** — the reader is
  agnostic to geometric-vs-ML. **Debug overlay (current, 2026-06-17):** `ComicReaderScreen`
  draws per panel `#<reading-order-index> <score>` top-left (debug builds only).
  **Misdetection capture loop (current, 2026-06-17):** `SettingsRepository.misdetectionDir:
  Flow<String?>` (Room key `misdetection_dir`, SAF tree URI, no migration); a capture button
  in the comic-reader overlay (only when `misdetectionDir` is set) writes the page as PNG +
  a pixel-space sidecar (`misdetectionSidecarJson`, mllabeltool prediction format) via
  `MisdetectionWriter` (SAF/`DocumentFile`) into the configured folder. The PC-side
  relabeling (mllabeltool → retraining) lies outside the app.
  **Behavior caveat:** the lib's geometric `PanelDetector` has a different algorithm
  than the old in-tree detector (with merge-over-split arbitration), so geometric
  panel *results* may differ slightly from before — expected, not a regression.
  **Dependency note:** comic-cutter is resolved from `mavenLocal()` during
  development (content-filtered to `io.github.gabriel-graf`); the public JitPack/Maven-Central coordinate
  must be substituted before CI (TODO in `settings.gradle.kts`). The `-jvm` artifact is linked
  directly (the KMP root publishes only jvm/js, no android) — pure Kotlin/JVM, Android consumes
  it; no `abiFilters`. Dependency verification is "trust-all-except-Onyx", so no new pins.
- **Reader / Viewer seam (current, 2026-06-08; updated 2026-06-13):** there is the **`Viewer`** contract
  (`app/ui/reader/Viewer.kt`) — a **Compose-state** seam (chromeVisible `StateFlow`,
  `toggleChrome`/`navigateTo`/`onPageSettled`), **not** the old OO `bind/onButton/teardown`
  (Compose manages the lifecycle declaratively). All reader VMs
  (`ReaderViewModel`, `ComicReaderViewModel`, `NovelReaderViewModel`) implement it; the shared
  `ReaderScaffold` works against it. Readers stay own `@Composable` screens
  (`PagedReaderScreen`/`WebtoonReaderScreen`/`ComicReaderScreen`/`NovelReaderScreen`), dispatched
  per `when(ViewerMode)`/`when(ReaderContent)` in `ReaderRoute.kt` — a 5th reader/UI plugin
  implements **`Viewer`** instead of a parallel line. **No `refreshScheduler`** in the `Viewer`
  (removed since 2026-06-13 — E-Ink refresh now runs via the context-based
  `EinkContextController` path, not via the Viewer seam).
- **Reader reading path: unified Coil page model (current, updated 2026-06-17):**
  `ReaderViewModel.loadBook` produces **one** content type `ReaderContent.Pages(pages:
  List<ReaderPageImage>, initialPage)` for both source kinds — streaming **and** whole-file. The
  page model `ReaderPageImage` (`app/data/coil`, sealed) has two variants: **`SourceImage`**
  (streamed via the source seam → Coil `SourcePageFetcher` → `openPage`; Komga/Kavita/OPDS-PSE)
  and **`RenderedPageImage`** (whole-file: local download, local PDF/CBR, OPDS without PSE — rendered
  by MuPDF). Coil resolves each variant via its own registered `Fetcher.Factory` (per
  concrete type), so a reader shows both via the same `ImageRequest.data(page)` call.
  **Choice source-agnostic:** if a local download exists → whole-file; else `source.pages(bookId)`
  — if that is **empty** (no page-by-page streaming), also whole-file; only a non-empty `pages()` goes
  the stream path. **Whole-file is rendered by the `@Singleton RenderedPageStore`** (`app/data`, depends only on the
  `DocumentFactory` interface of seam B): opens the document **once per book** (one-doc cache,
  `Mutex`-serialized because MuPDF is not thread-safe + Coil prefetches several pages in parallel), provides
  `prepare()` (page count) + `render()` (page→bitmap); bytes seam-true (local download via
  `LocalBookBytes`, else `source.downloadFile`). The `RenderedPageFetcher` (Coil) returns the rendered
  page as a `DrawableResult` (no re-encode) — the panel detector (`ComicPageLoader`) **and**
  `AsyncImage` consume it like a streamed page. **Consequence — the actual fix:** the reader host
  dispatches `ReaderContent.Pages` via `when(ViewerMode)` to paged/comic/webtoon **also for
  whole-file/downloaded works** — a local comic/webtoon now opens in the resolved viewer
  instead of always paged. The former `ReaderContent.Rendered` + the separate `EpubReaderScreen` (paged only,
  mode ignored) are **removed**; `renderEpubPage`/the doc handle in the VM likewise (rendering now
  lives in the `RenderedPageStore`, `release()` at reader end via the app scope). **Verification:** `:app`
  compile + `:app:testDebugUnitTest` (incl. `ReaderViewModelTest` rendered→`Pages` path,
  `ReaderFilterCoverageTest`) + androidTest compile + `assembleDebug` green. **Runtime device-bound
  (target):** MuPDF render + panel detection on rendered pages are arm64-crengine/MuPDF — the
  comic/webtoon mode for whole-file/downloaded works is only finally verified on a real Boox.
  - **OPDS-PSE (current, 2026-06-17):** `OpdsSource` now returns non-empty `pages()` for PSE-capable entries
    (OPDS Page Streaming Extension: `pse:count` + `{pageNumber}` template, NS `http://vaemendis.net/opds-pse/ns`)
    and streams single pages via `openPage` — **the same `Streamed` path as Komga, no
    whole download**. Without PSE (EPUB/PDF, servers without PSE) `pages()` stays empty → whole-file. **Purely
    source-internal, no app/seam edit** (`ReaderViewModel` unchanged). Since `SourceImage`/`loadPageBytes`
    feed `openPage` only (bookRemoteId, pageNumber) (no `PageRef.url` passed through), `OpdsSource`
    caches the PSE stream template per `remoteId` (`@Volatile`, immutable URL templates → no
    staleness worry; warmed by `pages()`, cold fallback in `openPage`). Placeholder **0-based per spec**.
    Unit-tested (parser + MockWebServer, `OpdsFeedParserTest`/`OpdsSourceTest`).
  - **OPDS navigation (current, 2026-06-17):** `OpdsSource` understands **hierarchical** feeds
    (catalog→series→books) — the normal case of real OPDS servers. The parser reads the `subsection` nav link
    (`navigationHref`) + matches the acquisition rel by **prefix** (Komga `…/acquisition`, Kavita
    `…/acquisition/open-access`). `browse()` maps nav entries→series; `books(seriesId)` **follows** the
    subsection link to the series' acquisition feed (PSE included). Flat catalogs stay
    backward compatible. `remoteId` = stable OPDS `<id>`; book ops resolve URLs from `browse`/`books`-
    warmed caches (`entriesById`/`seriesAcqFeed`/`bookSeries`). **Live-verified through `OpdsSource`**
    (env-gated `OpdsLiveTest`, `OPDS_LIVE=1`): real Komga (`/opds/v1.2/series`) + Kavita
    (`/api/opds/<key>/libraries/1`) navigate+stream PSE end-to-end. **Target:** full in-app E2E on
    device, `browse` pagination (only page 0), deeper trees (>1 nav level), Komga OPDS series covers.
  - **Prefetch (current, 2026-06-17):** the paged reader (`PagedReaderScreen`) warms via Coil `enqueue`
    the pages of the next 3 slots directly into the cache → streaming page switches (OPDS-PSE/Komga)
    from cache instead of a fresh roundtrip. Pure decode/cache work, no UI motion → E-Ink-safe
    (no gating).
- **Shared chrome shortcuts (current, 2026-06-10):** `ReaderScaffold`/`ReaderChromeOverlay` now carry
  `onHome`/`onSettings` and render top-right at **one** place the shared buttons
  **[Home][Settings]** (in this order), **after** them the reader-specific `actions`
  (mode toggle, novel TOC/search/typography). No reader builds them itself — `ReaderRoute` only passes
  the two callbacks through (`shared-structure-before-variants`). The callbacks are agnostic:
  `onHome` → `home` route (reader stack popped back to `home`), `onSettings` → new `settings` route,
  pushed **above** the reader and hosting the same `SettingsScreen` as the library tab
  (DRY, `SettingsRoute.kt`). Session scoping of "back to reader" comes automatically from the
  Compose back stack (settings sits above the concrete reader route → `popBackStack()` lands there);
  the settings **tab** in `HomeScreen` stays untouched (no back-to-reader).
- **God-VM split (current, 2026-06-09 — partially resolved):** the webtoon-specific *loading logic*
  is extracted from `ReaderViewModel`: the seamless, chapter-spanning strip (index↔
  chapter/page, flat page list, global start) is now created in the **purely-tested**
  `buildWebtoonStrip` (`app/ui/reader/WebtoonStripPlanner.kt`, `WebtoonStripPlan`).
  `ReaderViewModel.loadWebtoonStrip` keeps only the I/O (`seriesIdOf`/`books`/`pullProgress`)
  + the `SourceImage` mapping and delegates the planning. paged/webtoon/rendered **stay** in
  `ReaderViewModel`, because the **in-screen toggle `toggleViewerMode` (paged⟷webtoon, comic⟷webtoon)**
  renders both layouts on **one** loaded `ReaderContent` and shares `_currentPage` and
  `frameStep`. A full two-VM split would break this toggle (scroll/
  page position would be lost or content reloaded on toggle = loading storm +
  behavior change). The toggle therefore stays **deliberately** in `ReaderViewModel` — documented
  directly on `toggleViewerMode`. The genuinely webtoon-specific logic is nevertheless out of the
  god-VM and tested individually (`WebtoonStripPlannerTest`).

- **UI slot seam / chrome (current, 2026-06-09 — first region `header` built; current, 2026-06-12 — second
  region `homeHeader`, third `dialog`, fourth `settings`, fifth `tiles`,
  sixth `overlay`, seventh `detail` + eighth `readerChrome` built):**
  Above the reader engines, the *chrome*
  (header/overlay/tiles/nav/settings/dialog) is swappable region by region — the "layout later" piece of the
  modular UI (`big-picture-and-goals.md` → ui-modularity). **Built are six chrome regions + the
  detail region + the readerChrome region.** **Current (2026-06-12, A1): the contracts + decoupled
  surfaces now live in their own module `:ui-api`** (`ui-api/…/com/komgareader/ui/slots/UiSlots.kt`
  etc.), no longer in-tree in `app/ui/...`. The **coupled default renderers** (`DefaultSlots`/
  `DefaultHeader`/`DefaultDialog`/… — the Onyx look at app i18n/components) stay in `:app`. One
  consequence: `UiSlots.resolve` is **2-arg** (`resolve(pack, defaults)`, pure), `LocalResolvedSlots` has
  an **error default**, and the host feeds via the app `resolveSlots`/`DefaultSlots.resolved`.
  Contract **not frozen yet** (no ABI gate — comes with the pack loader L1/L2):
  - **Region `header` (current, 2026-06-09; search capability 2026-06-12, D1.1):** in-tree contract
    `HeaderSlot` is now **`@Composable (state: HeaderState) -> Unit`** — the capability surface
    `HeaderState(title, onBack?, actions, search: HeaderSearch?)` (in `UiSlots.kt`) additionally
    carries an **optional search capability** `HeaderSearch(active, query, onQueryChange, onOpen, onClose,
    placeholder?)` (title↔search field via magnifier, modeled on `HomeHeaderSearch`). The default renderer is
    `DefaultHeader(state)`: without search a `StandardTopAppBar` (with leading magnifier if
    `search != null`), with `search.active` a centered search field instead of the title (verbatim from the old
    `CollectionDetailHeader`). **Backward compatible:** the resolved property is called **`headerSlot`** (not
    `header`), and a thin **compat extension** `ResolvedSlots.header(title, onBack, actions)` builds the
    surface and calls `headerSlot` — the search-less call sites (`SubPageScaffold`, `SettingsRoute`,
    `HeaderSlotPreview`) stay **textually unchanged** (only an import of the extension needed). The
    search-capable path calls `headerSlot(HeaderState(…, search = …))` directly (via the `detail` scaffold,
    see below). Swap proof: `HeaderSlotPreview.kt` (centered alternative header + a search-state preview,
    debug/preview only).
  - **Region `homeHeader` (current, 2026-06-12):** in-tree contract `HomeHeaderSlot`
    (`@Composable (state: HomeHeaderState) -> Unit`). The **capability surface** `HomeHeaderState`
    encapsulates status, **tab title** (`title`, shown next to the burger in drawer mode; the bottom bar shows
    the status instead), search (`HomeHeaderSearch`), a generic filter slot (`HomeHeaderFilter`),
    menu overlay and tab-specific actions. The host (core) builds the surface and owns the logic; the pack
    **arranges** it — never reimplements it ("new UI, same core logic"). `DefaultHomeHeader`
    (`app/ui/home/HomeHeader.kt`) is the default layout (Onyx look). `HomeScreen` builds the surface per
    tab and calls `LocalResolvedSlots.current.homeHeader(state)`. The former **"HomeScreen exception"**
    (direct `TopAppBar` call, not swappable via `LocalResolvedSlots`) is thereby **lifted** —
    `HomeScreen` is fully integrated into the slot seam. Swap proof:
    `app/src/debug/kotlin/com/komgareader/app/ui/home/HomeHeaderSlotPreview.kt`
    (`AlternativeHomeHeader`: status on top, actions below — debug/preview only, no user setting).
  - **Region `dialog` (current, 2026-06-12):** in-tree contract `DialogSlot`
    (`@Composable (state: DialogState) -> Unit`). The **capability surface** `DialogState`
    (`app/ui/components/EinkModal.kt`) mirrors the `EinkModal` parameters 1:1 (title · `onDismiss`/
    `onConfirm` · confirm/dismiss label · `confirmEnabled` · optional `headerAction` · `content`) —
    the pure layout detail `modifier` belongs to the default renderer, not the surface (no call site
    sets it → parameter removed without replacement). `EinkModal(...)` is now a **thin host wrapper**:
    builds the surface and calls `LocalResolvedSlots.current.dialog(state)`; **none** of the ~9 call sites
    changes. `DefaultDialog` is the verbatim Onyx renderer extracted from the old `EinkModal` body
    (black border, title/body/actions). Swap proof:
    `app/src/debug/kotlin/com/komgareader/app/ui/components/DialogSlotPreview.kt`
    (`AlternativeDialog`: title centered, actions stacked vertically — debug/preview only, no
    user setting). `EinkInfoDialog`/scroll helpers stay untouched.
  - **Region `settings` (current, 2026-06-12):** in-tree contract `SettingsSlot`
    (`@Composable (state: SettingsState) -> Unit`). The **capability surface** `SettingsState`
    (`app/ui/settings/SettingsScreen.kt`) is minimal: the host-built `SettingsSection`s
    (from `buildSettingsSections`, each `id`/`icon`/`title`/`searchTerms` as data + `content` as a
    host-built composable) + the search `query`. The pack **arranges the sections** (sidebar-
    master-detail vs. accordion vs. flat) and owns the **navigation state itself** (`selectedId`/
    `openId` deliberately live *in* the layout impl, not in the surface — a flat pack has no
    "active section") — it never re-renders the section contents. `SettingsScreen(query, modifier,
    viewModel)` is now a **thin host wrapper**: builds the surface and calls
    `LocalResolvedSlots.current.settings(state)` in a `Box(modifier)` (the `modifier` stays —
    `SettingsRoute` passes the route padding through); **both** call sites (HomeScreen tab + SettingsRoute)
    unchanged. `DefaultSettings` is the verbatim extracted Onyx renderer (adaptive branching,
    private helpers `SettingsMasterDetail`/`SettingsSidebar`/`SettingsAccordion` unchanged). Swap proof:
    `app/src/debug/kotlin/com/komgareader/app/ui/settings/SettingsSlotPreview.kt`
    (`AlternativeSettings`: flat single scroll list instead of sidebar/accordion — debug/preview only, no
    user setting). `SettingsSections.kt`/`SettingsViewModel`/the section contents stay untouched.
  - **Region `tiles` (current, 2026-06-12):** in-tree contract `TilesSlot`
    (`@Composable (state: TileState, modifier: Modifier) -> Unit`). The **capability surface** `TileState`
    (`app/ui/components/SeriesTile.kt`) carries the work (`series`) + the local status (`isLocal`) + the
    navigation callbacks (`onClick`/`onLongClick`). The slot swaps **the single series tile, not
    the grid** — `LazyVerticalGrid`/column count/which items remain screen ownership (analogous: the
    dialog caller decides *when* a dialog appears, the slot only *how*). The `modifier` here is the
    **second slot parameter** (unlike dialog/settings): a grid tile carries a layout modifier.
    `SeriesTile(series, isLocal, onClick, onLongClick, modifier)` is now a **thin host wrapper**:
    calls `LocalResolvedSlots.current.tiles(TileState(...), modifier)`; **both** call sites unchanged
    (`LibraryScreen`, `GroupBrowseRoute`). **Prior DRY step** (`shared-structure-before-variants`):
    the ~95% clone `GroupSeriesCover` in `GroupBrowseRoute` was **before** the slot replaced by `SeriesTile`
    (`onLongClick = {}`) — otherwise a tiles pack would only hit the library, not the groups.
    `DefaultSeriesTile` is the verbatim extracted Onyx renderer (cover via `SourceCover`,
    local/cloud badge, `TileTitleBand`); cover loading + E-Ink filter (`FilteredAsyncImage`,
    `crossfade(false)`) stay **host-enforced**. Swap proof:
    `app/src/debug/kotlin/com/komgareader/app/ui/components/TileSlotPreview.kt`
    (`AlternativeTile`: title above the cover instead of scrim band at the bottom, badge deliberately omitted —
    debug/preview only, no user setting). The other tile types (`ChapterTile`/`CollageTile`/
    `MemberTile`) are own later regions, untouched here.
  - **Region `overlay` (current, 2026-06-12 — sixth/last):** in-tree contract `OverlaySlot`
    (`@Composable BoxScope.(state: ReaderOverlayState) -> Unit`). Slotifies exactly the **toggleable
    reader chrome menu bar** (`ReaderChromeOverlay` → replaced by `DefaultReaderOverlay`). The
    **capability surface** `ReaderOverlayState` (`app/ui/reader/ReaderChrome.kt`) carries `title` +
    `onBack`/`onHome`/`onSettings` + the reader-specific `actions`. **Special feature:** the slot is a
    **`BoxScope` extension** (the bar positions itself via `Modifier.align(TopCenter)` in the
    reader `Box`) — no second modifier parameter like in `tiles`. **No `visible` flag in the
    surface:** visibility (chromeVisible) **and** the E-Ink scrim (`readerOverlayScrim`) are
    **host-enforced** — `ReaderScaffold` renders the bar only in `if (chromeVisible) { … }`. **Compose
    pitfall:** the implicit `BoxScope` receiver doesn't apply to a function value; the call site
    makes it explicit (`val overlay = LocalResolvedSlots.current.overlay; with(this) { overlay(state) }`).
    `ReaderScaffold`/tap zones/`ReaderStatusBar`/`persistentBars`/hints + reader engines + `Viewer` seam
    untouched; only the *look* of the bar is swappable (NOT in R4: footer/tap zones → C1).
    Swap proof: `app/src/debug/kotlin/com/komgareader/app/ui/reader/OverlaySlotPreview.kt`
    (`AlternativeReaderOverlay`: shortcuts left, title centered, actions omitted — debug/preview only).
  - **Region `detail` (current, 2026-06-12 — seventh, sub-project D1):** in-tree contract `DetailSlot`
    (`@Composable (state: DetailScaffoldState) -> Unit`). Slotifies the **full-screen detail scaffold**
    (scaffold + header via the `header` slot + optional snackbar + padding-passed-through body) —
    not a chrome region of its own, but the shared scaffold that the detail routes
    **compose** via the `header` slot (`shared-structure-before-variants`: it was previously duplicated in every detail route). The
    **capability surface** `DetailScaffoldState` (`app/ui/detail/DetailScaffold.kt`) carries `title` +
    `onBack` + header `actions` (→ header slot) + optional `snackbarHost` + the **host-built** `content`
    (`@Composable (PaddingValues) -> Unit`). The body (hero/grid/dialogs/state) stays screen ownership; the
    pack only places it, never rebuilds it ("new UI, same core logic"). `DefaultDetailScaffold` is the
    verbatim extracted Onyx renderer (Material `Scaffold` + header slot + snackbar). **Switched:**
    `SeriesDetailScreen` (with snackbar + bookmark/home actions) + `GroupBrowseRoute` (without snackbar,
    refresh action) no longer build the scaffold themselves, but via `LocalResolvedSlots.current.detail(...)`;
    `TypeMenu`/`AddToCollectionSheet` stay after the detail call, `SeriesDetailContent`/hero/grid/VMs
    unchanged. E-Ink/header look host-enforced. Swap proof:
    `app/src/debug/kotlin/com/komgareader/app/ui/detail/DetailSlotPreview.kt`
    (`AlternativeDetailScaffold`: own slim title bar instead of header slot, without Material scaffold,
    snackbar/actions omitted — debug/preview only).
    **D1.1 (current, 2026-06-12) — D1 complete:** the last detail route `CollectionDetailScreen` is
    switched — `DetailScaffoldState` now additionally carries an optional `search: HeaderSearch?`, which
    `DefaultDetailScaffold` passes through via `headerSlot(HeaderState(title, onBack, actions, search))`
    (SeriesDetail/GroupBrowse leave `search = null`, behavior unchanged). CollectionDetail builds the
    scaffold via `current.detail(...)` with `actions` (add only series collection · sync with `onGloballyPositioned`
    anchor · delete) + `search` (title↔search field) + body (3-column `MemberTile` grid); the private
    `CollectionDetailHeader` is deleted (its search/title behavior now lives in `DefaultHeader`). Popups
    (`showSyncPanel`/`showAdd`/`showDelete`) · `collection==null` early return · `members` filter · `MemberTile`
    unchanged. **All three detail routes now modular.** `MemberTile` stays its own tile (own
    later `member` tiles region, YAGNI).
  - **Region `readerChrome` (current, 2026-06-12 — eighth, sub-project C1):** in-tree contract
    `ReaderChromeSlot` (`@Composable (state: ReaderScaffoldState) -> Unit`). Slotifies the **whole
    reader scaffold** (`ReaderScaffold` — fullscreen background, third-based tap zones, tap-zone hints, the
    chrome menu bar via the already-slotified `overlay` region, optional status footer, `persistentBars`,
    start hint and the actual content). The **capability surface** `ReaderScaffoldState`
    (`app/ui/reader/ReaderScaffold.kt`) carries `chromeVisible` + `onToggleChrome` + `title` + `onBack`/
    `onHome`/`onSettings` + `onPrev`/`onNext` + `background` + reader-specific `actions` + `tapZones`
    (declarative, A1b — see below) + `footer` + `persistentBars` + `showTapZoneHints` + the host-built `content`. **The decisive
    cut:** the surface does **NOT** carry the `Viewer` (seam B). `ReaderScaffold` used `chrome: Viewer`
    only for `chrome.chromeVisible.collectAsState()` + `chrome.toggleChrome()` (center tap; grep-verified
    — `refreshScheduler`/`navigateTo`/`onPageSettled` never touch the scaffold), so the surface carries the
    **derived** `chromeVisible: Boolean` + `onToggleChrome: () -> Unit` instead of the `Viewer`. Thus
    refresh scheduler + engine navigation (seam B) stay fully out of the swappable surface — a chrome pack
    cannot touch them. `ReaderScaffold(chrome, …)` stays a **thin host wrapper** (collectAsState +
    build surface + `LocalResolvedSlots.current.readerChrome(state)`); **the four reader call sites stay
    unchanged** (PagedReaderScreen/WebtoonReaderScreen/ComicReaderScreen/NovelReaderScreen — `EpubReaderScreen`
    is gone with the unified page model; whole-file now runs via `PagedReaderScreen`/the mode dispatch, see "Reader reading path").
    `DefaultReaderScaffold(state)` is the verbatim extracted Onyx renderer; the inner overlay call stays
    via the `overlay` region (composition). The E-Ink scrim (`readerOverlayScrim`) + the animation-gating paths
    stay host-enforced. Reader engines / `Viewer.kt` / the `ReaderChrome.kt` helpers
    untouched. Swap proof: `app/src/debug/kotlin/com/komgareader/app/ui/reader/ReaderChromeSlotPreview.kt`
    (`AlternativeReaderChrome`: status footer on top instead of bottom, tap hints/start hint omitted — debug/preview only).
    - **Bottom-sheet capability (current, 2026-06-15):** `ReaderScaffoldState` additionally carries an
      **optional** `bottomSheet: ReaderBottomSheet?` (`:ui-api`, fields `expanded`/`onExpandedChange`/
      `peekLabel`/`content`; `null` = none, default). The **mechanics belong to the host**: `DefaultReaderScaffold`
      renders (in *one* place, next to the tap zones) via `BoxScope.ReaderBottomSheetLayer`
      (`app/ui/reader/ReaderBottomSheet.kt`) the upward swipe at the bottom edge (only vertical drag is consumed
      → page-turn taps still pass through), the expandable/collapsible peek bar (only when `chromeVisible`), the scrim
      (`readerOverlayScrim`) and the full-width, height-capped container; the **reader only supplies
      `content`**. **E-Ink host-enforced** (`LocalEinkMode`): instant open/close on E-Ink, `slide`+`fade` only on
      phone. **Single consumer: the novel reader** — typography + TOC as two tabs (`NovelSettingsSheet` with
      `NovelSheetTab{TYPOGRAPHY,TOC}`, reuses `NovelTypographyControls` + the extracted `NovelTocList`),
      which **replace** the two centered modals (`NovelTypoPanel` deleted, `NovelTocPanel`→`NovelTocList`);
      the two old top icons are removed, search + bookmarks stay. Paged/Comic/Webtoon/Epub pass
      `null`. Swap proof: `ReaderBottomSheetPreview.kt` (peek + expanded). **Runtime device-bound** (real
      swipe gesture + crengine novel render arm64) — still to verify on a Boox (target).
  `UiSlotPack(header, homeHeader, dialog, settings, tiles, overlay, detail, readerChrome)` (contract
  now in module `:ui-api`, `com.komgareader.ui.slots`) · `ResolvedSlots(…, detail, readerChrome)` (ui-api) ·
  **app `DefaultSlots`** with all eight coupled default impls (Onyx look, stays in `:app`).
  **E-Ink invariants host-enforced:** slots supply
  content/structure, never the motion/accent policy (that stays with
  `LocalDisplayBehavior`/`LocalDesignTokens`/`LocalEinkMode`).
  The originally named region `nav` is
  **not** a region slot — the nav skeleton belongs to the **shell pack** (below). **Current (A1, 2026-06-12):** the
  `ui-api` module extraction is **built** (contracts + decoupled built-ins in module `:ui-api`).
  **Further target:** the APK pack loader (skins plan P2/P3); **reader chrome fully
  modular** is built with the `readerChrome` region as a **scaffold** **and since A1b (current, 2026-06-12)
  declarative**: the former opaque `tapModifier: Modifier?` is replaced by the finite data descriptor
  `ReaderTapZones` (sealed, `HorizontalThirds(left/center/right)` + pure `dispatch`, in `:ui-api`) —
  the thirds **geometry** belongs to the host (`DefaultReaderScaffold` interprets it in *one* place,
  `pointerInput(Unit)` + `rememberUpdatedState` against gesture restart), the reader supplies per zone only the
  **action**. Comic is the escape hatch (`tapZones = null` → no host tap layer, panel hit test in its
  content lambda). Only the **external/enum** action form + the pack loader (L1/L2) remain open; the
  later `DetailShell` (hero/grid as arrangeable pieces). Contract in the `:ui-api` module, **not
  frozen yet** (no ABI gate — that comes with L1/L2, then the loader module re-exports `ui-api` via `api()`).

- **Shell pack seam (current, 2026-06-12 — the topmost UI layer, form factor):** above the region slots
  there is now a seam that swaps the **whole home layout skeleton** (region slots restyle
  regions *in* a fixed tree; a shell pack owns the **whole tree** — nav location, arrangement).
  **Contract in module `:ui-api`** (`com.komgareader.ui.shell`, A1): the **capability surface** `AppShellState`
  (named pieces: `destinations` as
  nav **data** + `selectedId`/`onSelect`; each `ShellDestination` carries `icon`/`label` (data) and
  `header: HomeHeaderState?`/`content: @Composable` (host-built)), the contract `ShellPack`
  (`@Composable Render(AppShellState)`), the pure selection `formFactorFor(widthDp)` (<600dp=compact) +
  `resolveFormFactor`. **L1 (current, 2026-06-12): the two bespoke built-ins are replaced by ONE
  descriptor-driven `DeclarativeShell`.** Instead of `DefaultShell`/`PhoneShell` as separate
  `object … : ShellPack`, `:ui-api` now carries the **data descriptor** `ShellDescriptor(navStyle)` +
  the finite vocabulary `ShellNavStyle{BOTTOM_BAR,DRAWER}` + the pure `descriptorFor(formFactor)`
  (EXPANDED→BOTTOM_BAR, COMPACT→DRAWER; **Compose-free**, for L2 serialization). The **single**
  `DeclarativeShell(descriptor): ShellPack` (`:app`, `com.komgareader.app.ui.shell`) interprets the
  descriptor and renders the two skeletons as **descriptor-switched private composables**
  (`BottomBarShell`/`DrawerShell` — the verbatim bodies of the old objects). `ShellPackRegistry.forFormFactor`
  returns `DeclarativeShell(descriptorFor(ff))`. That is the in-tree proof of the 1→3 path: an external
  APK pack (L2) later supplies only the `ShellDescriptor`, this renderer stays. **Aurora / modern-mobile look
  (current, 2026-06-12, phase 1):** third `ShellNavStyle` **`FLOATING_NAV`** (floating pill bottom nav,
  `FloatingNavBar`/`FloatingNavShell` in `:app`) + fourth theme `UiPack` **`AuroraPack`** (`:ui-api`, Slate/
  Deeper-Grey + Cobalt `#3D5AFE`, dark+light, SoftShapes, tuned system typography); `packFor(LCD)→AuroraPack`
  (`LcdPack` stays registered fallback). **Active ONLY in smartphone mode** (`DisplayMode.SMARTPHONE`): the
  pure `auroraShellOverride(DisplayMode)` sets `FLOATING_NAV` (an L2 UI-pack `shellOverride()` **beats** it:
  `shellOverride ?: auroraShellOverride(...)`), and the host feeds the card tile `AuroraSeriesTile` via the
  `tiles` slot. `BottomBarShell`/`FloatingNavShell` share the scaffold (inset mechanics) via the shared
  `OverlayBarShell` (bar as `@Composable` slot, `shared-structure-before-variants`); the tile variants share
  `TileCoverContent`. E-Ink mode unchanged (default tile + `EinkBottomBar`). Emulator-verified (dark+light
  + E-Ink regression). **Phase 2 (current, 2026-06-13) — the declarative `ui_pack.json` `theme` now carries the
  full look as data:** `theme.light`/`dark` with 8 color roles (background/surface/navDock/accent/onAccent/
  onBackground/onSurfaceVariant/outline) + `cornerRadius`/`elevation`/`typography`. Purity: `ThemeSpec` (domain,
  primitives) → `parseUiPackSpec` (data) → `UiPackSpec.toUiPackOrNull()` (app, runtime `UiPack`) → `KomgaReaderTheme`
  **replaces** the device-class pack with the external one — **host-gated** (`allowsAccentColor`; mono E-Ink ignores
  colors, emulator-verified). `navDock`→`surfaceVariant` (floating-nav surface). Old flat accent/cornerRadius
  packs stay valid via `tokenOverride`. **External Aurora data APK** (`plugin/komga-ui-pack-aurora`,
  distribution repo) reproduces the in-tree look 1:1 (1→3 proof, distinctly proven with a red accent).
  **Form-factor user override (current, 2026-06-12, S0.1):** the
  pure `resolveFormFactor(mode: ShellLayoutMode, widthDp)` (next to `formFactorFor`, unit-tested) lets
  the user override the form factor — domain enum `ShellLayoutMode{AUTO,COMPACT,EXPANDED}`,
  persisted like `displayMode` (`SettingsRepository.shellLayoutMode`/`setShellLayoutMode`, Room key
  `shell_layout_mode`, **no migration**), picker in `AppearanceSettingsContent`/`GeneralScope`
  (i18n `settingsShellLayout`/`shellLayout{Auto,Compact,Expanded}`, de+en). Default `AUTO` =
  behavior-identical to before (derived from width). **Axis stays orthogonal to `displayMode`** (theme).
  **Three descriptor-switched skeletons (private composables in `DeclarativeShell`, scaffold shared via
  `OverlayBarShell`; `FLOATING_NAV`→`FloatingNavShell` came with Aurora/phase 1):** `BottomBarShell`
  (E-Ink/tablet bottom bar, pixel-identical to the old `HomeScreen`) and `DrawerShell` (compact: drawer nav instead
  of bottom bar; the active drawer row has followed the host mono tokens `LocalDesignTokens.accent`/`onAccent`
  via `NavigationDrawerItemDefaults.colors` since S0.3, consistent with `EinkBottomBar` — no more Material3 default accent).
  `HomeScreen`
  is the **host** (`HomeShellHost`): builds the surface per tab + owns all state/VMs/dialogs, resolves the
  pack via `resolveFormFactor(shellLayoutMode, screenWidthDp)` (override beats auto) and calls
  `pack.Render(...)`. **The decisive cut — data vs.
  host-built:** purely-presentational-over-data pieces (nav) go in as **data** (the pack builds the
  widget — the widget choice IS the variability); logic-bound (content/header) as **host-built**
  composables (the pack only places them, "new UI, same core logic"). **NavHost + reader untouched:** the reader
  is a sibling route in the NavHost (`MainActivity`), does not lie *in* the shell — the shell pack's scope
  is exactly the old `HomeScreen`. **Swipe navigation (current, 2026-06-13):** the shared `ShellContent`
  (in `DeclarativeShell`, used by all three skeletons) renders the active content in smartphone mode
  (`allowsMotion`) in a `HorizontalPager` across ALL destinations — the whole content is swipeable between tabs,
  tab tap ⇄ swipe gesture stay in sync via `selectedId`/`settledPage`. **E-Ink host-enforced:**
  with `!allowsMotion` NO pager (direct rendering), because every swipe motion causes ghosting/partial refresh
  (`animation-gating.md`). **E-Ink host-enforced:** `DrawerShell` gates the drawer motion via
  `LocalEinkMode` (`snapTo` instead of slide); the drawer carries a header on top (logo + app name), the active row
  is theme-rounded (`MaterialTheme.shapes.small`, no Material pill). **Form factor (shell) ⟂ device class (theme)** — orthogonal
  axes. Emulator-verified: expanded→bottom-bar skeleton, compact→drawer skeleton, same `AppShellState`.
  Swap proof: `app/src/debug/.../ui/shell/DeclarativeShellPreview.kt` (same `AppShellState`, only the
  `ShellDescriptor` switches the skeleton). **Further target:** the **external** declarative shell-pack loader
  (L2: separate APK / ABI gate / TOFU; supplies the `ShellDescriptor` externally, `DeclarativeShell` stays) +
  per-compact polish of the header (S0.2 — verify on emulator, only fix if really broken).
  Design/plan: `docs/superpowers/specs|plans/2026-06-12-modular-ui-shell-pack*` · `2026-06-12-shell-restposten-S0.md`.

## Module boundaries (Gradle cut = enforced architecture)

- `domain` has **no** Android/network/source dependency. Pure Kotlin, pure unit tests.
- Source modules depend only on `domain`, never on each other, never on `app`.
- `render-core`, `eink-onyx` do not depend on the UI. (The former `guided-view` is removed —
  panel detection is now the external lib `comic-cutter`, wired in `app` via `PanelSourceProvider`.)
- `app` is the imperative shell (DI, ViewModels, viewer host) — the only layer that wires everything.
- If a feature seems to need a new cross-module import: first check whether it doesn't
  belong behind an existing seam.

## See also

Belongs to [[project-komga-eink-reader]]. Extension recipe: `source-extensibility.md`.
