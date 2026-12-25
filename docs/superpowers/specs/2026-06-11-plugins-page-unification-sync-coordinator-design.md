# Unify the plugins page + central SyncCoordinator

**Date:** 2026-06-11
**Status:** Design (approved, before implementation plan)

## Problem

Two complaints, one cut:

1. **Split plugins UI.** Plugins live on two surfaces today: the plugins tab
   (`PluginsScreen`/`PluginsViewModel` — manage installed sources + colour presets)
   and a separate pushed page "Discover plugins" (`RepoBrowserScreen`/
   `RepoBrowserViewModel` — browse repo index + install). Switching via a
   "Discover plugins" button is superfluous; everything belongs on **one** page.

2. **Scattered sync triggers.** Every ViewModel triggers its sync itself, individually:
   - `CollectionsViewModel.syncOnceOnEnter()` / `syncOnTabOpen()` → `CollectionSyncManager.fullSync()`
   - `SettingsViewModel.saveServer()` → `CollectionSyncManager.pullOnlySync()`
   - `PluginsViewModel.addPluginSource()` → `CollectionSyncManager.pullOnlySync()`
   - `PluginsViewModel.refresh()` (onResume) → `PluginHost.discoverPlugins()` / `discoverColorPresetPlugins()` (isolated, uncoordinated)
   - `LibraryViewModel` loads reactively via `ActiveSource.all()` (refreshTrigger)

   The sync **decision** ("what syncs when") is distributed across the code instead of living in one
   place. Sync covers **collections, works/libs from the servers AND plugin discovery** —
   the coordinator should own all of it.

## Goals

- **One** plugins tab unites management + discovery. No separate route, no
  "Discover plugins" button.
- **One** central `SyncCoordinator` owns the sync decision. Call sites only
  report the *event* ("server added", "app started", "manual reload"), not the
  concrete sync action.
- App loads **once** at start (battery-kind on E-Ink). No network fetch on every onResume.
- Existing seam invariants untouched: source-agnostic (no Komga knowledge in the coordinator),
  E-Ink design language, shared `Eink*` components.

## Non-goals (YAGNI)

- **No** repo-index cache (Room). Without network no download is possible; offline only
  local/installed plugins are shown anyway. Caching repo entries buys nothing.
- No change to install/config/uninstall flows, fingerprint verify, TOFU pinning,
  `planPluginPrune`, ABI gate — all reused unchanged.
- No worker/background-sync infrastructure (WorkManager etc.).

---

## Part A — `SyncCoordinator` (sync unification)

New class `SyncCoordinator` (`app/data`, `@Singleton`). The **one** place where the
sync decisions live. Owns three sync domains: collections, works/libs from servers,
plugin discovery.

### Contracts (event in, sync decision inside)

| Method | Called when | Does |
|---|---|---|
| `onAppStart()` | **once** per app launch (from `MainActivity`, not onResume) | app-start latch check (max. 1×); local plugin scan; **one-time** repo live fetch; collection `fullSync()` (E-Ink gated); library refresh trigger |
| `onServerAdded()` | after server add/update (settings, add plugin source) | `pullOnlySync()` |
| `onServerRemoved()` | after server removal | existing cleanup paths (`CollectionRepository.removeSource` already runs in the VMs; the coordinator only bundles the sync part, if any) |
| `onManualReload()` | reload button in the plugins tab | repo live fetch + local plugin scan |
| `onCollectionsTabEntered()` | collections tab visible (today `syncOnceOnEnter`/`syncOnTabOpen`) | `fullSync()` or gated re-sync per `aggressiveSyncAllowed` |

### Gating

E-Ink discipline stays: `aggressiveSyncAllowed(displayMode)` (`SyncGating.kt`) decides as
today. On E-Ink: aggressive sync only at app start / manually, not on every tab open. The
**logic** moves into the coordinator, the gate helper stays pure/unit-tested.

### App-start latch

Once-per-launch via a flag in the coordinator (the singleton lives app-wide). `onAppStart()` from
`MainActivity` (lifecycle `ON_CREATE` / one-time `LaunchedEffect(Unit)`), **not** onResume.
Rationale: battery-kind on E-Ink, matches the user decision "load once at the beginning".

### Agnosticism

The coordinator uses only `CollectionSyncManager`, `ActiveSource`, `PluginHost` and
the plugins repo fetch — **no** `KomgaSource`/`*Provider` knowledge. (`source-agnostic-integration.md`.)

### Plugin discovery: local scan vs. network fetch (nuance)

Two separate things:

- **Local scan** (`PluginHost.discoverPlugins()` / `discoverColorPresetPlugins()`, **no network**,
  cheap): runs at app start **and** still onResume of the plugins tab — so OS uninstall/
  install cleanup (`planPluginPrune`) applies immediately when the user returns from the OS dialog.
- **Network repo fetch** (load repo index, merge, compute install state): only at **app start 1×**
  + manual **reload**. Not onResume.

---

## Part B — One plugins page

### Removed

- `RepoBrowserScreen.kt`, `RepoBrowserViewModel.kt`
- Route `"plugin-repos"` (`MainActivity` NavHost) + callback `onOpenRepoBrowser`
- "Discover plugins"/"Open repo browser" button in `PluginsScreen`

### TopBar (HomeScreen, `TAB_PLUGINS`)

Analogous to the library-tab pattern (shared components, nothing raw):

- `EinkSearchBar` centered. `leading` = **type-filter chip** (All / Sources / Presets) — same
  slot/style as the library filter chips.
- Right: two action icons (`AppIcons`, 24 dp, only working actions):
  - **⚙ Repo settings** → opens the existing `RepoManagementModal` (add/remove repos,
    toggle the official repo).
  - **⟳ Reload** → `SyncCoordinator.onManualReload()`.

### List (`PluginsScreen`)

Filtered by the active type chip **and** the search text. Within the filter:

```
[ Installed ]   sources + presets (filtered), always on top
———— Divider ————  (only when both sections have content)
[ Discovered ]      from repos (filtered); offline/empty → only this section empty
```

- Search text filters **both** sections; installed stay on top.
- The **divider** appears **only when the installed section is non-empty after filtering**
  (and discovered entries exist) — no floating line above an empty "Installed" area.
  Independent of the type chip, but dependent on actual content.
- Offline / no repo reachable: installed stay visible, only "Discovered" is empty
  (no hard error).
- E-Ink layout stability: fixed frame placeholders, no loading→content height jump.

### Reused (unchanged)

Install flow + fingerprint verify (`PluginInstaller`), config/TOFU flow for sources,
preset import/removal, uninstall via OS intent, `planPluginPrune`, `RepoManagementModal`,
install-state display (`NOT_INSTALLED`/`INSTALLED`/`UPDATE_AVAILABLE`) + ABI gate.

---

## Part C — Unified `PluginsViewModel`

Merge `PluginsViewModel` + `RepoBrowserViewModel` → one `PluginsViewModel`.

### State

| Field | Source |
|---|---|
| `installedSources: List<DiscoveredPlugin>` | `PluginHost.discoverPlugins()` |
| `installedPresets: List<DiscoveredPresetPlugin>` | `PluginHost.discoverColorPresetPlugins()` |
| `profiles: List<ColorProfile>` | `ColorProfileRepository` (import-state reconciliation) |
| `discovered: List<BrowserRow>` | repo fetch (`PluginRepoClient` + `parseRepoIndex`/`mergeRepoEntries`) |
| `query: String` | search bar |
| `typeFilter: PluginTypeFilter` (ALL/SOURCES/PRESETS) | filter chip |
| `loading: Boolean`, `error: String?` | repo fetch |
| `repos: List<RepoSource>` | `RepoStore.observeActive()` |

### Actions

`addPluginSource` · `importPreset` · `removeImportedProfile` · `installFromRepo` (=
`PluginInstaller.verifyAndInstall`) · `addRepo`/`removeRepo`/`setOfficialEnabled` · local
`rescan()` (onResume, no network). Repo fetch + local scan are additionally driven by the
`SyncCoordinator` (app start / reload).

### Pure functions (in `:data`, unit-tested)

Existing: `parseRepoIndex`, `mergeRepoEntries`, `installState`, `planPluginPrune`,
`fingerprintMatches`. **New:** pure filter function `visibleRows(installed, discovered, query,
typeFilter) → (installedVisible, discoveredVisible)` — chip + query → visible sections,
no I/O, fully testable.

---

## Data flow

```
MainActivity ──onAppStart()──▶ SyncCoordinator
                                  ├─ local plugin scan ─▶ PluginsViewModel.installed*
                                  ├─ repo live fetch 1× ──▶ PluginsViewModel.discovered
                                  ├─ CollectionSyncManager.fullSync() (E-Ink gated)
                                  └─ library refresh trigger ─▶ LibraryViewModel

Plugins tab:
  filter chip / search ─▶ visibleRows(...) ─▶ [Installed] ─Divider─ [Discovered]
  ⚙ ─▶ RepoManagementModal      ⟳ ─▶ SyncCoordinator.onManualReload()
  onResume ─▶ rescan() (local, no network) ─▶ planPluginPrune
```

## Error handling

- Repo fetch error / offline: `error` set **or** silent; "Discovered" empty; installed stay.
  No crash, no empty whole screen.
- Fingerprint mismatch on install: hard abort, APK deleted (existing, unchanged).
- App-start sync errors of individual domains isolated (`runCatching` per domain) — one failing
  domain does not take the others down.

## Testing

- **Unit (pure, `:data`/`domain`):** new `visibleRows` filter function (set/empty/chip variants);
  existing parse/merge/prune/fingerprint tests stay.
- **Unit (coordinator logic):** gating decision per `displayMode` (E-Ink vs. LCD), app-start latch
  (only 1× per launch), event→action mapping with mocked managers.
- **E2E (emulator `eink_test` 1264×1680@300, local test Komga + Docker Kavita):** one plugins page
  shows installed on top / discovered below with divider; filter chip + search filter; reload fetches repo;
  install from repo (fingerprint verify) green; app start loads once; "Discover plugins" button gone.

## Affected files (guideline)

**New:** `app/data/SyncCoordinator.kt` (+ test); pure `visibleRows` in `:data` (+ test).
**Changed:** `PluginsScreen.kt`, `PluginsViewModel.kt` (merge), `HomeScreen.kt` (TopBar TAB_PLUGINS),
`MainActivity.kt` (route + onAppStart), `CollectionsViewModel.kt` / `SettingsViewModel.kt`
(sync triggers → coordinator). **Deleted:** `RepoBrowserScreen.kt`, `RepoBrowserViewModel.kt`.

## Docs follow-up (docs-match-code — mandatory, same commit)

- The **`komga-collection-server-sync` skill** today describes the **scattered** sync entry points
  (`syncOnceOnEnter`/`syncOnTabOpen`, server connect → `pullOnlySync`, plugin add → `pullOnlySync`).
  With the `SyncCoordinator` that is outdated: the skill must describe the coordinator as **the** sync seam
  (event→action contracts, app-start latch, gating inside) and mark the old single triggers
  as "now call the coordinator". Otherwise the skill misleads the next reader.
- Bring **`architecture-seams.md`** (or the sync-relevant spot) up to the coordinator actual state.
- Check and align the `collection-sync` memory / project-relevant memos.

## References

`architecture-seams.md` (seam A, agnostic), `source-agnostic-integration.md`,
`shared-structure-before-variants.md` (shared before variant — here: one VM/one page instead of two,
one sync coordinator instead of N triggers), `eink-design-language.md` + `komga-eink-ui-polish`
(top bar/list/divider/chips), `roadmap-and-invariants.md` (phase 4 plugin loader),
`komga-collection-server-sync` skill (must be updated, see above).
