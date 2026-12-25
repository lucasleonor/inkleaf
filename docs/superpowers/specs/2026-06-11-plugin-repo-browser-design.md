# Plugin Repo Browser + APK Download/Install (Slice P2) — Design

> Date: 2026-06-11 · Phase 4, subsystem 2 (slice **P2**) · Branch (to follow): `feat/plugin-repo-browser`
> Status: Design approved (brainstorming), implementation to follow (plan → build).
> Prerequisite: slice P1 (plugin tab + data-only color preset plugin) is merged on `master`.

## Purpose & scope

P1 built the **plugins tab** for *installed* plugins (sources + data-only presets, ⚙/🗑) and
left the screen `+` as a placeholder ("repos to follow"). **P2 makes the `+` real:** plugins
**discover → download → install**, with update detection.

**Slice P2 (this spec) covers:**
1. **Repo management:** an **official default repo** (constant, toggleable) + user-added repo URLs
   (add/remove).
2. **Browse + search:** per repo a JSON index (`repo.json`) is loaded, all entries merged,
   searchable list (name/description), with type label (source/preset) + version/ABI info.
3. **Install:** download APK (HTTPS) → **verify signature fingerprint against the index entry**
   → `PackageInstaller` session → OS install dialog.
4. **Update detection:** per entry `installState` (`NOT_INSTALLED` / `INSTALLED` / `UPDATE_AVAILABLE`)
   from index `versionCode` vs. installed package; update = re-install via the same path.

**Deliberately NOT in P2 (later slice / YAGNI):** periodic/startup auto-refresh of the index + badge on
the tab; plugin icons/screenshots in the index; ratings; signing of the index itself (only the individual
APK fingerprints are verified); in-app update without OS dialog (technically not allowed).

## Decisions made (brainstorming)

| Question | Decision |
|---|---|
| Repo model | **One official default repo + optional own URLs.** Official repo = code constant with enable toggle (not seeded as a DB row → robust against URL swaps); own repos in a Room table. |
| Install trust | **Index fingerprint + verify before install.** The index names per plugin the cert SHA-256; the app downloads the APK, reads its signature certificate (`getPackageArchiveInfo`), compares (colon-/case-normalized) against the index value; only on match → `PackageInstaller`. Mismatch → abort, delete file, never install. The existing TOFU pin for source plugins (P1) remains additionally. |
| Scope | **Browse + install + update detection.** No auto-refresh/badge (later slice). |
| Install mechanics | `PackageInstaller` session + `REQUEST_INSTALL_PACKAGES`; the OS shows the install dialog (no silent install possible/desired). |
| UI location | Screen `+` in the plugins tab → **pushed route** `RepoBrowserScreen` (repo management + search + list). No modal (too narrow). |
| Official repo URL | To be supplied by the user at the end (own GitHub repo with the first Komga-Reader plugins). Until then a **placeholder constant** `PluginRepoDefaults.OFFICIAL_URL`; E2E against a **local test repo**. |

## Current state (verified — no phantoms)

- **P1 (master):** `PluginsScreen`/`PluginsViewModel` (plugins tab), `planPluginPrune`, `PluginSourceFlow`
  (TOFU/config modals). The screen `+` is today only the text `pluginTabReposHint` — **no** repo code.
- **`plugin-host`:** `PluginSignature.sha256(certBytes): String` (lowercase hex, **no separators**) +
  `matches(pinned, actual)` (case-/whitespace-tolerant, **not** colon-tolerant) — the P2 verify
  normalizes colons itself. `AbiGate.isCompatible(abi)`, `PluginAbi.{VERSION,MIN_SUPPORTED}`.
  `PluginHost.discoverPlugins()`/`discoverColorPresetPlugins()` (re-scan shows installed ones in the tab).
- **`data`:** has `kotlinx.serialization.json` + coroutines, but **no OkHttp** → must be added
  (`okhttp` is in the version catalog, `mockwebserver` already as androidTest). Room DB version
  **16** → P2 migration **16→17**. Settings-KV pattern present (`SettingsRepository`).
- **App manifest:** has `INTERNET` + `QUERY_ALL_PACKAGES`; **`REQUEST_INSTALL_PACKAGES` missing** → add.
- **Navigation:** tab-/route pattern present (P1 push routes, e.g. reader→settings). The browser is
  a new pushed route on top of the plugins tab.

## Architecture & module cut

```
Plugins tab  ──"+"──▶  RepoBrowserScreen (pushed route)
                         RepoBrowserViewModel
                           ├─ RepoStore (data)            → own repo URLs (Room: plugin_repos) + official toggle (settings KV)
                           ├─ PluginRepoClient (data)     → OkHttp: load repo.json + download APK to cache
                           └─ PluginInstaller (app)       → read APK cert → fingerprint verify → PackageInstaller session

Pure, unit-tested building blocks (in :data, JVM unit tests):
  • parseRepoIndex(json): RepoIndex?                          (kotlinx.serialization, null on broken)
  • resolveApkUrl(repoUrl, entry.apkUrl): String             (absolute OR relative to the repo.json base)
  • mergeRepoEntries(perRepo): List<BrowsableEntry>          (dedup by packageName, highest versionCode wins, keep repo origin)
  • installState(entryVersionCode, installedVersionCode?): InstallState
  • normalizeFingerprint(s): String  +  fingerprintMatches(indexFp, apkCertSha)  (colon/whitespace/case)
```

| Module | Change |
|---|---|
| `data` | + `RepoIndex`/`RepoPluginEntry`/`PluginKind`/`InstallState` (pure models); + `parseRepoIndex`/`resolveApkUrl`/`mergeRepoEntries`/`installState`/`fingerprintMatches` (pure); + `PluginRepoClient` (OkHttp fetch+download, `implementation(libs.okhttp...)`); + `plugin_repos` table + Room **migration 16→17** + `RepoStore` (own repos CRUD); + `PluginRepoDefaults.OFFICIAL_URL` (placeholder constant). |
| `domain` | **no** change (stays network-/plugin-free). |
| `app` | + `RepoBrowserScreen`/`RepoBrowserViewModel`; + `PluginInstaller` (PackageInstaller session + APK cert via `getPackageArchiveInfo` → `PluginSignature.sha256` → `fingerprintMatches`); `+`-route in the plugin tab navigation; i18n; manifest `REQUEST_INSTALL_PACKAGES` + possibly `FileProvider`/cache path. DI for `PluginRepoClient`/`RepoStore`/`PluginInstaller`. |

> **Seam fidelity:** `domain` stays untouched. Networking (`PluginRepoClient`) and install
> (`PluginInstaller`) live in the data/app layer; the pure parse/version/fingerprint functions
> are free of Android/network and individually testable (functional core). Reuse of `PluginSignature` (plugin-host)
> for the APK cert digest — `app` already depends on `plugin-host`.

## `repo.json` format (what a repo must serve)

```json
{
  "name": "Komga Reader Official",
  "plugins": [
    {
      "packageName": "com.komgareader.preset.kindle",
      "name": "Kindle E-Ink Presets",
      "description": "Muted E-Ink color profiles",
      "type": "preset",                          // "source" | "preset" (only label/filter)
      "abiVersion": 1,
      "versionCode": 1,
      "versionName": "1.0",
      "apkUrl": "plugins/kindle-presets-1.0.apk", // absolute OR relative to the repo.json base
      "fingerprint": "3a:7b:..."                  // cert SHA-256, colons/case irrelevant
    }
  ]
}
```

- Unknown fields are ignored (`ignoreUnknownKeys = true`) → forward-compatible.
- `description` optional (default empty). Unknown `type` → treated as "source" (conservative).
- An entry without `packageName`/`apkUrl`/`fingerprint`/`versionCode` is invalid → skipped
  (valid entries remain), analogous to `parsePresetSpecs` from P1.

## Data flow — install (one row → button)

1. **Load:** per active repo (official if toggle on + all `plugin_repos`) `PluginRepoClient.fetchIndex(url)`
   → `parseRepoIndex`. Missing/broken repos are skipped (error shown per repo, does not
   block the others).
2. **Merge + state:** `mergeRepoEntries` dedups by `packageName` (highest `versionCode`); per entry
   `installState(entry.versionCode, pm.getPackageInfo(pkg)?.longVersionCode)`. ABI outside the range
   → entry marked **"incompatible"** (no button).
3. **Tap install/update:** `PluginRepoClient.download(resolveApkUrl(repoUrl, apkUrl))` → file in the
   app cache (`cacheDir/plugin-repo/<pkg>-<versionCode>.apk`).
4. **Verify:** `PluginInstaller` reads the signature certificate of the downloaded APK
   (`packageManager.getPackageArchiveInfo(path, GET_SIGNING_CERTIFICATES)` → `apkContentsSigners.first()`
   → `PluginSignature.sha256(cert.toByteArray())`) and compares via `fingerprintMatches` against
   `entry.fingerprint`. **Mismatch → abort, delete file, show error, do NOT install.**
5. **Install:** match → `PackageInstaller` session (MODE_FULL_INSTALL): write APK bytes → `commit`
   with `IntentSender` (status receiver). The OS shows its install dialog; the user confirms.
6. **Aftermath:** no reliable in-process result needed — the existing plugins tab discovers the
   new plugin on `onResume` re-scan; the browser calls `refresh()` when becoming visible again and
   updates `installState` (exactly like P1 does the uninstall prune via `onResume`).

## Persistence / migration

- **`plugin_repos`** (own repos): `id` (PK autoincrement), `url` TEXT NOT NULL (unique), `name` TEXT
  (optional, filled from the index). **Migration 16→17:** pure `CREATE TABLE` (no existing data,
  no `ALTER`) — exactly the schema the entity generates, so Room's validation passes cleanly and
  `fallbackToDestructiveMigration` does NOT kick in. Bump `@Database(version=17)`, register in
  `DataModule.addMigrations(...)`.
- **Official repo:** **not** in the table — code constant `PluginRepoDefaults.OFFICIAL_URL` +
  settings KV `official_repo_enabled` (default `true`). The browser merges "official (if on) + all
  `plugin_repos`". That way a later URL swap is a one-line edit without migration/seed traps.
- Migration androidTest: empty v16 DB → open with 16→17 → `plugin_repos` exists, empty; existing data untouched.

## UI — `RepoBrowserScreen` (E-Ink design language)

Pushed route, own scaffold title ("Discover plugins"). Flat, 1.5px border, Lucide via `AppIcons`,
no animation, `EinkModal` for dialogs, all texts via `LocalStrings` (DE+EN).

- **header:** search field (filters the merged list by name/description) + an action icon "Manage
  repos" (opens `EinkModal`: official toggle, list of own repos with 🗑, "Add repo"
  = URL input). "Refresh" action reloads the indices.
- **List:** per entry one row (like P1 `PluginRow`): name + "type · v{versionName} · ABI {n} · {repo name}",
  right a state button:
  - `NOT_INSTALLED` → **Install** (download icon)
  - `UPDATE_AVAILABLE` → **Update** (update icon)
  - `INSTALLED` → label "Installed" (no button; management/uninstall in the plugins tab)
  - incompatible → label "Incompatible" (muted, no button)
- **Loading/error states:** `LoadingIndicator` (E-Ink: static text) while loading indices; per repo that
  fails, a subtle hint; download/verify errors as `EinkInfoDialog`.
- **Empty state:** "No plugins found" when all repos are empty/off.

## Error handling

| Case | Behavior |
|---|---|
| Repo index unreachable / not JSON | repo skipped, subtle error hint; other repos keep loading. |
| Entry incomplete/invalid | skipped (valid ones remain). |
| ABI incompatible | entry visible, marked "incompatible", not installable. |
| APK download failed | error dialog, clean up cache file, no install. |
| **Fingerprint mismatch** | **hard abort**, delete file, clear security error, never hand to PackageInstaller. |
| `REQUEST_INSTALL_PACKAGES` not granted | OS routes to the permission page; retryable after return. |
| User cancels OS dialog | no state change; entry stays `NOT_INSTALLED`/`UPDATE_AVAILABLE`. |

## Tests

- **`data` (unit, JVM):** `parseRepoIndex` (valid / empty / broken / unknown fields / entry missing
  mandatory field), `resolveApkUrl` (absolute / relative / with-without slash), `mergeRepoEntries` (dedup by
  highest versionCode, repo origin), `installState` (all three states, null=not installed),
  `fingerprintMatches`/`normalizeFingerprint` (colon/case/whitespace). `PluginRepoClient` against
  `MockWebServer` (fetch-OK, 404, timeout, download bytes).
- **`data` (migration androidTest):** v16→v17 creates `plugin_repos`, existing data untouched.
- **`app` (unit):** `PluginInstaller` fingerprint gate (pure part) — verify rejects mismatch.
- **E2E (emulator):** local HTTP server (`python -m http.server`) serves `repo.json` + the
  **Kindle preset APK** from P1 (`plugin/komga-eink-preset-kindle`); `OFFICIAL_URL` → local URL.
  Browser shows the entry → install → fingerprint verify → confirm OS dialog → plugins tab
  shows it → preset importable (P1 path). Update case: raise versionCode in the index + new APK →
  row shows "Update". Negative: wrong fingerprint in the index → install aborts.

## Build order

1. `data`: pure models + `parseRepoIndex`/`resolveApkUrl`/`mergeRepoEntries`/`installState`/`fingerprintMatches` (test-driven).
2. `data`: `plugin_repos` + migration 16→17 + `RepoStore` + `PluginRepoDefaults.OFFICIAL_URL` (+ migration test).
3. `data`: `PluginRepoClient` (OkHttp fetch+download) against MockWebServer (test-driven); add okhttp dep.
4. `app`: `PluginInstaller` (read APK cert → `fingerprintMatches` → PackageInstaller); manifest `REQUEST_INSTALL_PACKAGES`.
5. `app`: `RepoBrowserViewModel` (load/merge/state indices, trigger install/update, repo management).
6. `app`: `RepoBrowserScreen` + `+`-route + i18n + manage-repos modal.
7. E2E against local test repo (incl. update and fingerprint-mismatch cases).

## Risks

- **`PackageInstaller` session callback:** the commit `IntentSender` status is async + not always
  reliable across process boundaries — hence state update via `onResume` re-scan (like P1), not
  via the session result alone.
- **Reading the APK cert before install:** `getPackageArchiveInfo(..., GET_SIGNING_CERTIFICATES)` must
  return the signature of a not-yet-installed file — verify on the target API (min 28).
- **Relative `apkUrl` resolution:** cleanly against the `repo.json` base (GitHub raw paths) — unit-tested.
- **`REQUEST_INSTALL_PACKAGES` + Play policy:** fine for sideload/F-Droid distribution; with a later
  Play distribution the permission is declaration-mandatory (document it).

## References

Assumes P1 (`plugin-host`, plugins tab) + the Mihon trust model (OS installs, app pins cert).
Domain rules: `architecture-seams.md` (seam A, domain stays network-free), `source-agnostic-integration.md`
(concrete types only in wiring), `eink-design-language.md` + `animation-gating.md` (UI),
`room-migration-destructive-pitfall.md` (migration 16→17). Memory: [[plugin-host-kavita]],
[[room-migration-destructive-pitfall]]. Completes the plugin type (a)/(c) distribution picture; UI plugins (b)
remain a separate path.
