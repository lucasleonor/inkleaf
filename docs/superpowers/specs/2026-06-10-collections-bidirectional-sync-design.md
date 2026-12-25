# Bidirectional Collections Sync (Push + Pull)

**Date:** 2026-06-10
**Status:** Design approved
**Branch:** `feat/collections-bidirectional-sync`

## Problem

Today the collections sync is **one-directional (push only)**. App changes are pushed to the server
(`CollectionSyncManager.push()` after every member change / via `syncNow`), but there is
**no productive pull**:

1. `CollectionSyncManager.refresh()` is **never** called from production code (tests only).
2. `refresh()` is **structurally unsuitable** for the core scenario: it iterates over
   `collection.members.map { it.sourceId }` — i.e. only over sources in which members already
   exist locally. A collection that **does not exist locally at all** (first connection:
   server already has collections) is **never discovered**. `refresh()` can only merge known
   collections, not **discover** new ones.

**Desired:** Real bidirectional sync. When connecting to a server for the first time (server already
has collections), they appear in the app. On every sync, changes are reconciled **both ways** —
including changes the user made offline directly on the server.

## Target behavior

- **Discovery (pull):** server collections missing locally are created locally.
- **Merge on member change:** changed collections are reconciled via **last-write-wins**.
- **Push:** local changes still go to the server (unchanged).
- **Deletions on the server:** replay locally with user confirmation (modal).

## Architectural classification

Follows the project invariants:

- **Seam A (sources):** `RemoteCollection` is extended with a UTC timestamp — mandatory part
  of the source contract. Every `CollectionSyncSource` provides it.
- **Domain stays pure:** all sync **decision logic** (create / push /
  pull-overwrite / vanished) lives in a **pure** domain function `planCollectionSync`.
  Fully unit-testable, no I/O.
- **`app` is the shell:** `CollectionSyncManager.fullSync()` is the thin I/O wrapper (list servers,
  call planner, execute plan). Source resolution agnostic via `ActiveSource`.
- **Device-class awareness:** sync triggers are gated by device class (E-Ink frugal,
  LCD more aggressive) — no binary `isEink` cemented.
- **E-Ink design language:** the confirmation modal uses `BaseDialog`, `AppIcons`, flat/border.

## Components

### 1. Seam extension (UTC timestamp)

#### `RemoteCollection` (`source-api`)

```kotlin
data class RemoteCollection(
    val remoteId: String,
    val name: String,
    val memberRemoteIds: List<String>,
    val updatedAt: Long,   // UTC epoch millis (GMT), never zone-affected
)
```

- **Unit everywhere:** UTC epoch millis (absolute instant, timezone-free).
- **Komga mapping:** `lastModifiedDate` (ISO-8601, carries `Z`/offset) → UTC millis via
  `Instant.parse(...)` or `OffsetDateTime.parse(...).toInstant().toEpochMilli()`.
  **Never `LocalDateTime.parse`** (loses the offset → sync bug).
  Helper: `KomgaMapper.parseIsoUtcMillis(s: String): Long`.
- Extend DTOs `CollectionDto` / `ReadListDto` with `lastModifiedDate: String`.
- OPDS/stub do **not** implement `CollectionSyncSource` → untouched.

#### Domain `CollectionSyncLink` (`domain`)

The `updatedAt` already present in the entity `collection_sync_links` (local change time,
also UTC epoch millis via `System.currentTimeMillis()`) is exposed in the domain model:

```kotlin
data class CollectionSyncLink(
    val collectionId: Long,
    val sourceId: Long,
    val remoteCollectionId: String?,
    val status: SyncStatus,
    val dirty: Boolean,
    val updatedAt: Long,   // NEW: UTC epoch millis, local change time
)
```

`RoomCollectionRepository` mapping + `updateSyncLink` pass `updatedAt` through.

### 2. Pure domain planner (`domain/usecase/CollectionSyncPlan.kt`)

```kotlin
data class DiscoveredCollection(
    val sourceId: Long,
    val kind: CollectionKind,
    val remote: RemoteCollection,
)

data class PullOverwrite(
    val collectionId: Long,
    val sourceId: Long,
    val serverMemberRemoteIds: List<String>,
)

data class VanishedCollection(
    val collectionId: Long,
    val name: String,
)

data class SyncPlan(
    val createLocal: List<DiscoveredCollection>,   // server has it, local is missing → create locally
    val pushLocal: List<Long>,                     // collectionId: local wins → push()
    val pullOverwrite: List<PullOverwrite>,        // server wins for this source
    val vanished: List<VanishedCollection>,        // was synced, gone on the server → modal
)

fun planCollectionSync(
    local: List<UserCollection>,
    links: Map<Long, List<CollectionSyncLink>>,         // collectionId → links
    remotePerSource: Map<Long, List<RemoteCollection>>, // sourceId → server list (both kinds merged)
): SyncPlan
```

> Note: `remotePerSource` contains per source the merged list of both `kind`s
> (collections = SERIES, read lists = BOOK). Since `RemoteCollection` does not carry `kind`,
> the shell keeps the separation when listing/executing; the planner matches via `remoteId`/name, which is
> unique per source. (If a name collision SERIES↔BOOK becomes real: add `kind` to `RemoteCollection`
> — for now YAGNI.)

#### Logic (per source × kind)

1. **Match** local↔server: first `link.remoteCollectionId`, otherwise name (within `sourceId`).
2. **Both present** → **LWW**: `link.updatedAt` (local) vs `remote.updatedAt` (server).
   - Server **newer** → `pullOverwrite` (server subset wins for this source).
   - Local **newer or equal** → `pushLocal`.
3. **Server only** (no local match) → `createLocal` (discovery / first connection).
4. **Local only, never synced** (`remoteCollectionId == null`, LOCAL_ONLY) → `pushLocal` (create on server).
5. **Local only, was synced** (`remoteCollectionId != null`, gone on server) → `vanished`.

- **LWW granularity:** per **(collection, source) link**. Each source carries its own `updatedAt` +
  its own member subset → stays multi-source coherent and keeps using `mergeSubsets` semantics.
- The **pull overwrite** is applied in the shell via `mergeSubsets(canonical, mapOf(sourceId to serverIds), titleFor)`
  into the canonical list and persisted via `repo.setMembers`; afterwards the link is set
  to `updatedAt = remote.updatedAt`, `dirty = false`, `SYNCED` (prevents sync ping-pong).

### 3. `CollectionSyncManager.fullSync()` (`app/data`, shell)

```kotlin
suspend fun fullSync(): List<VanishedCollection>
```

Flow:
1. Load all local collections + links.
2. Via all active `CollectionSyncSource` sources, fetch `listCollections(SERIES)` + `listCollections(BOOK)`
   (best-effort per source; one offline → the rest continue), merge into `remotePerSource`.
3. `planCollectionSync(...)` → `SyncPlan`.
4. Execute plan:
   - `createLocal` → `repo.create(name, kind)` + `repo.setMembers(...)` (members from server,
     title resolution as far as possible) + link `SYNCED, dirty=false, updatedAt = remote.updatedAt`.
   - `pushLocal` → reuse existing `push(collection)` (unchanged).
   - `pullOverwrite` → `mergeSubsets` + `repo.setMembers` + write link to server state.
   - `vanished` → **do not** delete automatically; pass through as return value to the UI.
5. Return `vanished`.

`push()`, `deleteEverywhere()` stay unchanged. `refresh()` is replaced by `fullSync()` and
**removed** (including its test, whose scenarios move into `CollectionSyncPlanTest`).

### 4. Trigger + device-class gating (`CollectionsViewModel`)

New method `fullSync()` calls `CollectionSyncManager.fullSync()` and pushes the result into
a `StateFlow<List<VanishedCollection>>`.

| Trigger | E-Ink | LCD/Smartphone |
|---|---|---|
| Server connection / app start (collections tab visible for the first time) | ✅ | ✅ |
| Manual sync button (`syncNow` → bidirectional) | ✅ | ✅ |
| Tab opened (every time) | ❌ | ✅ |
| Periodic in background | ❌ | ❌ (not for now — YAGNI) |

- **Gating source:** persisted display-mode setting from `SettingsRepository` (the same one that
  feeds `LocalEinkMode`) — **not** the Compose `LocalEinkMode` (not available in the VM). Derived
  "may sync more aggressively" flag (≈ `allowsMotion`). Deliberately no binary `isEink` cemented.
- `syncNow` is switched to `fullSync`. The previous comment ("no refresh, otherwise badge
  wrong") becomes obsolete: `fullSync` writes links **correctly** (`dirty=false` + server `updatedAt`),
  instead of blindly setting DIRTY.
- The "visible for the first time" trigger fires once per VM lifetime (guard flag), so
  recompositions don't cause a sync storm.

### 5. Vanished modal (E-Ink conformant)

If `vanished` is not empty → **one** `BaseDialog`:
- Title: "Deleted on the server". Body: list of the affected collection names.
- **[Delete here too]** → per collection `repo.delete(id)`.
- **[Keep here]** → set link to `LOCAL_ONLY` / `dirty=true` → next push re-creates it on the server.
- Hardware back = cancel (= keep).
- Lucide icons via `AppIcons`, flat, 1.5px border, no animation — design-language requirement.
- Max. **one** dialog at a time (invariant).

Discovery (`createLocal`) + LWW pulls run **silently** (no modal) — only deletions need
confirmation.

## Known limitations (documented, not solved)

- **Clock drift:** LWW compares device clock (local change) against server clock (`lastModifiedDate`),
  both in UTC. The **timezone** error source is eliminated by UTC. What remains is **real
  clock drift** (device vs. server set wrong, NTP not run) — with strong drift the
  "wrong" side can win. Only occurs when the **same** collection is edited on
  **both** sides within a tight drift window → practically never for a single-user E-Ink reader. A real solution
  (vector clocks/tombstones) is massive overkill and deliberately excluded.
- **Periodic background sync:** deliberately not built (battery on E-Ink). Sync runs on
  server connect/app start, manually and (LCD only) on tab open.

## Tests

### Pure unit (test-driven, core) — `CollectionSyncPlanTest`
One test per path:
- Server-only → `createLocal` (first connection: local empty, server has 2 collections).
- Both, server `updatedAt` newer → `pullOverwrite`; local newer → `pushLocal`; equal → `pushLocal`.
- Local-only never synced → `pushLocal`; was synced + gone on server → `vanished`.
- Multi-source: one collection across two sources, one source pulls, the other pushes.
- Match via `remoteCollectionId` **and** fallback via name.

### Mapper unit
- `KomgaMapper.parseIsoUtcMillis` with `Z` **and** explicit offset (`+02:00`) → identical UTC value.
- `toRemoteCollection` maps `lastModifiedDate` correctly (set) — collection + read list.

### SyncManager (fakes) — `CollectionSyncManagerTest`
- `fullSync` executes a mixed plan correctly, writes links correctly, passes `vanished` through.
- Best-effort: one source throws while listing → the other source is still synced.

### E2E against local test Komga
- On the server via `POST /api/v1/collections` create a collection that **does not** exist locally →
  app start/sync → appears locally (discovery proof).
- Add member locally → server has it (push).
- Change member server-side, then sync → adopted locally (pull/LWW).
- Delete collection server-side → modal appears → "Delete here too" removes it locally.

## Build order

1. Seam extension: `RemoteCollection.updatedAt` + Komga DTOs/mapper (`parseIsoUtcMillis`) + tests.
2. Domain: expose `CollectionSyncLink.updatedAt` + pull through Room mapping.
3. Pure planner `planCollectionSync` + `CollectionSyncPlanTest` (test-driven, first).
4. `CollectionSyncManager.fullSync()` (shell) + fake tests; remove `refresh()`.
5. `CollectionsViewModel.fullSync()` + device-class gating + `vanished` StateFlow; switch `syncNow`.
6. Vanished `BaseDialog` in the collections screen.
7. E2E against local test Komga; emulator verification.

## References

- `architecture-seams.md` (seam A — pull the `RemoteCollection` extension along in the same commit),
  `source-agnostic-integration.md` (source resolution via `ActiveSource`),
  `eink-design-language.md` + `animation-gating.md` (modal),
  `big-picture-and-goals.md` (device-class gating instead of binary `isEink`),
  `roadmap-and-invariants.md` (test-driven + E2E per feature).
