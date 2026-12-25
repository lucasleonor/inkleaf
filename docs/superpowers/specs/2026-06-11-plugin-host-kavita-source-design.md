# Plugin Foundation + Kavita Source Plugin — Design

> Date: 2026-06-11 · Phase 4 (runtime plugin loader) · first subsystem
> Status: Design approved, implementation to follow.

## Purpose & scope

Phase 4 (`roadmap-and-invariants.md`) is the runtime plugin loader. Instead of building all four
desired plugin kinds (modular UI, AI guided reader, new server, settings-per-plugin)
at once, this subsystem builds **the foundation + the first real consumer**:

1. **Plugin loader** (`plugin-host`) + **ABI contract** (`plugin-api` extended) — discovers,
   verifies and loads plugin APKs at runtime.
2. **Kavita source plugin** as the first separate APK — plugin kind (a) sources, the first consumer
   designated as "the designed path" in `big-picture-and-goals.md`.

Rationale for the choice (Kavita first, not color presets): source plugins exercise the **largest
ABI surface** (`BrowsableSource` + `SyncingSource` + config schema + identity/`SourceId`) and
surface architecture gaps fastest. `source-agnostic-integration.md` is already fully wired
(prerequisite), and Kavita is, alongside Komga, the most popular self-hosted manga/comic/book
server with a REST API in the community.

**Deliberately NOT in this subsystem** (own later spec→plan→build rounds):
- Modular UI pack loader (kind b) — riskiest, last.
- AI guided reader (special case b / reader engine + external API call).
- Full settings-per-plugin (kind c extended) — the **generic config schema** here
  is its seed, the rest follows.

## Decisions made (from the brainstorming)

| Question | Decision |
|---|---|
| First subsystem | Loader + Kavita source (a) — largest ABI surface, finds gaps |
| Repo structure | `plugin/` (gitignored) in the host repo; **each plugin its own git repo + own Gradle project**. Host provides `plugin-api` as a local Maven artifact. |
| ABI boundary | `plugin-api` **re-exports the seam types** (`api(project(":source-api"))`); plugin links only `plugin-api` (compileOnly). We commit to keeping the ABI-relevant `domain` models stable. |
| Verification | **Docker Kavita** (analogous to `local-test-komga`), seeded with content the test Komga does *not* have → proves multi-source with different content. |
| Config acquisition | **Generic config schema now** (plugin declares fields, host renders form) — directly serves goal #4 (settings-per-plugin). |
| Plugin config storage | `ServerConfig.extras: Map<String,String>` — a plugin server is a normal server-list entry (max. reuse of add/remove/collection sync). |

Loader mechanics adopt the plugin plan decisions 1–5 already fixed in `big-picture-and-goals.md`
(own `plugin-host` module, ABI gate as 2 ints, separate APK via
`PackageManager` discovery + `createPackageContext` classloader, `packageName` identity,
`SourceId` namespace). These are not re-derived here.

## Current state (verified, no phantoms)

- `plugin-api` (pure JVM) today contains **only** `PluginAbi` (VERSION=1, MIN_SUPPORTED=1) and
  `ColorPresetSpec`. Depends on `:domain`. No loader, no `SourcePlugin`.
- `SourceKind.PLUGIN` already exists (`domain/model/SourceKind.kt`).
- Seam A complete: `BrowsableSource`/`SyncingSource` in `source-api` (pkg
  `com.komgareader.domain.source`), returning `domain.model` types. `SourceManager.register`,
  `SourceId.of(name, kind, config)`, `StubSource` present.
- Wiring point: `SourceRegistration.build(config)` in `app/data` maps `ServerConfig.kind` →
  concrete source (today Komga/OPDS). The PLUGIN branch hooks in here.
- `ServerConfig` (domain) is rigid today: name, baseUrl, apiKey?, username?, password?, kind, id.
- The in-app plugin pattern exists for color presets: `ColorPresetImporter` (`data`) with an ABI gate
  via `toProfileOrNull`. The loader uses the same gate pattern.

## Architecture

```
app (Settings: server list, generic config form) ─┐
                                                      ▼
  plugin-host (loader, Android lib)
      │  discover (PackageManager + metadata flag)
      │  abi-check (PluginAbi.MIN_SUPPORTED..VERSION)
      │  load (createPackageContext(...).classLoader, parent=host)
      │  instantiate entry class → SourcePlugin
      ▼
  SourceRegistration.build(): SourceKind.PLUGIN → pluginHost.sourceFor(config)
      ▼
  SourceManager.register(BrowsableSource)   ◀── from here on everything agnostic (existing seam)

  Kavita APK (plugin/komga-kavita-source/, own repo)
      implements SourcePlugin + BrowsableSource (+ SyncingSource)
      links plugin-api compileOnly · own Retrofit/OkHttp/serialization
```

### Module cut

| Module | Change | Depends on | Must NOT depend on |
|---|---|---|---|
| `plugin-api` | + `SourcePlugin`, `PluginMetadata`, `ConfigSchema`/`ConfigField`; `api(project(":source-api"))` | `domain`, `source-api` | Android, network, UI |
| `plugin-host` (**new**, Android lib) | loader, ABI gate, classloader, instantiation | `plugin-api`, `source-api`, Android `Context` | UI, concrete sources |
| `domain` | `ServerConfig.extras: Map<String,String>` | — | otherwise unchanged |
| `data` | Room: `extras` as JSON column + recreate-table migration | `domain` | — |
| `app` | generic config form from `ConfigSchema`; `SourceRegistration` PLUGIN branch; DI for `plugin-host` | everything (shell) | concrete plugin types outside wiring |

## ABI contract (`plugin-api` extended)

```kotlin
// Entry point a source plugin APK implements.
interface SourcePlugin {
    val metadata: PluginMetadata
    fun configSchema(): ConfigSchema
    // Creates the running source from the config values entered by the user.
    // Return MUST be BrowsableSource; SyncingSource optionally implemented additionally.
    fun create(config: Map<String, String>): BrowsableSource
}

data class PluginMetadata(
    val displayName: String,       // displayed source name (default before user override)
    val kind: SourceKind = SourceKind.PLUGIN,
)

data class ConfigSchema(val fields: List<ConfigField>)

data class ConfigField(
    val key: String,               // storage key in ServerConfig.extras
    val label: String,             // displayed label (host does not localize — plugin provides it)
    val type: FieldType,
    val required: Boolean = true,
    val default: String = "",
)

enum class FieldType { TEXT, SECRET, URL, BOOL }
```

- `plugin-api` does `api(project(":source-api"))` → `BrowsableSource`/`SyncingSource` +
  ABI-relevant `domain` models (`Series`, `Book`, `PageRef`, `ReadProgress`, `SourceKind`)
  are visible to the plugin without the plugin linking `source-api`/`domain` directly.
- **Stability commitment:** the `domain` models reachable through `BrowsableSource`/`SyncingSource` are ABI surface from now on. Changes to them = potential ABI break →
  only additive with defaults, otherwise bump `PluginAbi.VERSION`.
- **Classloader rule:** plugin links `plugin-api` **compileOnly**; the contract classes come
  at runtime from the host classloader (parent). The plugin APK does NOT pack them → no
  `ClassCastException` from duplicate interface classes.

### ABI gate

`PluginAbi.VERSION`/`MIN_SUPPORTED` (exists) stays the gate. The plugin manifest declares
its `abiVersion` as metadata. Outside `MIN_SUPPORTED..VERSION` → "incompatible", never
instantiated (same pattern as `ColorPresetImporter.toProfileOrNull`).

### Security: TOFU signature pinning (plugin trust)

`createPackageContext` with `CONTEXT_INCLUDE_CODE` **without** `IGNORE_SECURITY` only loads APKs
signed with **the host certificate** — that forbids an open third-party ecosystem
(Mihon goal). `IGNORE_SECURITY` opens arbitrary signatures → **arbitrary code execution** if
ungated. Solution (user decision 2026-06-11, Mihon model): **`IGNORE_SECURITY` stays, but
loading is gated behind a user-confirmed, pinned cert SHA-256 (trust-on-first-use).**
- `discoverPlugins()` returns per plugin `signatureSha256` (first signer cert, SHA-256 hex).
- When adding, the host shows the digest, the user confirms once → pin is stored
  (`ServerConfig.extras["__sig"]`).
- `sourceFor(packageName, entryClass, expectedSignature, config)` reads the **current** signature
  and only loads **on pin match**; mismatch (substituted/swapped APK) → `null`,
  no `instantiate`. Pure hash/comparison logic in `PluginSignature` (unit-tested).

## Loader flow (`plugin-host`)

1. **Discovery:** `PackageManager.getInstalledPackages(GET_META_DATA)` → APKs with
   metadata key `com.komgareader.plugin.SOURCE` (value = fully qualified entry class name)
   and `com.komgareader.plugin.ABI_VERSION` (int).
2. **ABI check:** `abiVersion ∈ MIN_SUPPORTED..VERSION`, otherwise skip + log.
3. **Signature gate (TOFU):** read signature before loading; only load when the pinned,
   user-confirmed cert SHA-256 matches the current signature (see security above).
4. **Load:** `PathClassLoader(appInfo.sourceDir, nativeLibDir, hostClassLoader)` → `loadClass(entry)`
   → `newInstance()` → cast to `SourcePlugin`. Parent = host classloader. No `DexClassLoader`.
   > **Actual correction (2026-06-11):** originally `createPackageContext` planned — but for a
   > foreign package it only loads the primary `classes.dex`, so the entry class of a multidex plugin
   > (Retrofit/serialization blow past 64K) is not found. `PathClassLoader` over `sourceDir`
   > loads all dex files. Additionally the host needs `QUERY_ALL_PACKAGES` (package visibility from API 30).
4. **Identity:** `SourceId.of(metadata.displayName, SourceKind.PLUGIN, "$packageName/$configHash")`
   with `configHash` = stable hash of the config values. Every DB row carries this `sourceId` →
   uninstall cleanly falls back to `StubSource`, no schema change.
5. **Instantiation per source:** `sourceFor(config)` calls `plugin.create(config.extras)` →
   `BrowsableSource` (optionally additionally `SyncingSource`).

`plugin-host` exposes:
- `discoverPlugins(): List<DiscoveredPlugin>` (packageName, metadata, configSchema) for the
  settings "add server" list.
- `sourceFor(config: ServerConfig): BrowsableSource?` for `SourceRegistration`.

## Config & storage

- `ServerConfig` gets `extras: Map<String,String> = emptyMap()`.
- Room: two **nullable** columns `extrasCiphertext`/`extrasIv` (Keystore-encrypted
  JSON blob). Migration via `ALTER TABLE ADD COLUMN` — correct + non-destructive for nullable
  columns without DEFAULT (exactly the pattern of the existing `MIGRATION_4_5`). The memory trap
  `room-migration-destructive-pitfall` only concerns **NON-NULL + DEFAULT** without a matching
  `@ColumnInfo` — does not apply here, so NO recreate-table needed. Migration test against a
  real upgrade DB (not inMemory).
- **"Add server" generic:** if the user picks a discovered plugin, the host renders the
  form from `plugin.configSchema()` (field type → Compose control: TEXT/URL→text field, SECRET→
  masked, BOOL→toggle). Inputs → `ServerConfig.extras`. **No Kavita-specific code in `app`.**
  E-Ink design language + `i18n` (frame/buttons; field labels come from the plugin).
- **Wiring:** `SourceRegistration.build()` new branch
  `SourceKind.PLUGIN -> pluginHost.sourceFor(config)`. The concrete plugin type stays in the
  wiring layer — `source-agnostic-integration.md` (no source-specific type in the VM) preserved.

## Kavita plugin (`plugin/komga-kavita-source/`, own repo)

- Android APK, own Gradle project + git. left `plugin-api` **compileOnly** (from local
  Maven). Own deps: Retrofit/OkHttp + kotlinx.serialization (packed into the APK).
- Implements `SourcePlugin` + `BrowsableSource` + `SyncingSource` (Kavita can do progress).
- **Auth:** `configSchema` = { `url` (URL, required), `apiKey` (SECRET, required) }. Flow:
  `x-api-key` → `POST /api/Plugin/authenticate` → JWT → `Authorization: Bearer <token>` for
  subsequent requests (verified, source below). Token refresh on expiry.
- **Mapper** Kavita DTO→`domain` in the plugin module (series/volume/chapter→`Series`/`Book`,
  pages→`PageRef`, reading progress→`ReadProgress`). Pin exact endpoints at build time against the
  Kavita OpenAPI: `raw.githubusercontent.com/Kareadita/Kavita/develop/openapi.json`.
- **Manifest:** metadata `com.komgareader.plugin.SOURCE` = entry class,
  `com.komgareader.plugin.ABI_VERSION` = 1.

## Tests

- **Plugin (in the plugin repo):** MockWebServer contract tests against mocked Kavita responses
  (pattern `source-komga`) — auth flow, browse/search/books/pages/openPage/seriesDetail,
  progress push/pull. Set **and** empty/null.
- **Host (`plugin-host`):** unit tests for the ABI gate (compatible/too old/too new), discovery
  parsing of the metadata, `configHash`/`SourceId` determinism. Form mapping `ConfigField`→control
  purely testable.
- **`data`:** Room migration test (real upgrade DB, `extras` preserved/populatable).
- **E2E (emulator):** Docker Kavita, seeded with content the test Komga **does not** have.
  Extends `MixedSourcesLiveTest`: Komga + Kavita plugin registered at the same time,
  `ActiveSource.all()` returns both, Kavita book read via the seam. Proves mixed
  sources with distinguishable content.

## Dev workflow

- `plugin-api` → `publishToMavenLocal` (fix Maven group/artifact/version). Plugin repo
  consumes it as a `compileOnly` artifact from `mavenLocal()`.
- Loop: build plugin → install APK on emulator/Boox → host `discoverPlugins()` →
  add in Settings → registered.
- `plugin/` stays gitignored; plugin repos are versioned independently.

## Build order

1. Extend `plugin-api` (`SourcePlugin`/`ConfigSchema`/`PluginMetadata`, `api(source-api)`) +
   `publishToMavenLocal`.
2. `plugin-host` loader + ABI gate (test-driven: gate/discovery/identity pure).
3. `ServerConfig.extras` + Room recreate migration + migration test.
4. Generic config form in `app` (from `ConfigSchema`).
5. `SourceRegistration` PLUGIN branch + DI wiring `plugin-host`.
6. Kavita APK in its own repo (SourcePlugin+BrowsableSource+SyncingSource, mapper, MockWebServer).
7. Seed Docker Kavita + E2E mixed-source; document memory.

## Risks & open points

- **Classloader traps:** plugin must NOT pack `plugin-api`/`source-api`/`domain` classes into
  the APK (`compileOnly`) — otherwise duplicate classes → `ClassCastException`. Build verification
  needed (inspect APK contents).
- **`domain` as ABI:** re-export binds `domain` models to the ABI. Discipline (additive only)
  or a later DTO cut if `domain` becomes too volatile. Documented as commitment above.
- **Kavita auth details/token expiry:** verify exact endpoints + refresh against the live API.
- **`CONTEXT_IGNORE_SECURITY`:** needed for `createPackageContext` of foreign packages; signature/
  integrity is done by the OS at install time (no download `.dex`). Noted in the spec as deliberate.

## Sources

- Kavita auth (`x-api-key` → `/api/Plugin/authenticate` → JWT):
  [Kavita Wiki — API](https://wiki.kavitareader.com/guides/api/),
  [DeepWiki — Authentication](https://deepwiki.com/Kareadita/Kavita/3.2-authentication-and-authorization)
- Kavita OpenAPI: `https://raw.githubusercontent.com/Kareadita/Kavita/develop/openapi.json`

## References

Assumes `architecture-seams.md` (seam A) + `source-agnostic-integration.md` (integration wired)
as prerequisites. Implements `big-picture-and-goals.md` → plugins (a) + plugin plan decisions 1–5.
Memory: `room-migration-destructive-pitfall`, `local-test-komga`, `architecture-source-agnostic-debt`.
