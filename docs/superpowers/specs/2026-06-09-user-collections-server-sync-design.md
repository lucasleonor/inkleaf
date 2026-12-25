# User Collections with source-agnostic partial sync — Design

**Date:** 2026-06-09
**Modules:** `source-api` (extend seam A), `domain` (model + repo interface), `source-komga`
(impl + endpoints), `data` (Room + sync engine), `app` (UI, ViewModels)
**Status:** Approved (brainstorming), ready for plan

## Goal

The app can so far only **consume server content** (link libraries/containers in "groups").
This feature adds the **opposite direction**: the user creates a **collection** themselves, names it,
collects hand-picked works in it — and these are synced to the server **source-agnostically**, so they
appear on other devices.

Core decisions (from the brainstorming):

1. **Local-first, server best-effort.** A collection always lives locally and works with
   *every* source. If the source can write collections (Komga admin), it is additionally
   synced; otherwise it stays local — with a visible **badge** and a **read-only
   explain popup** on tap.
2. **Two granularities, one concept.** A collection gathers either **whole series**
   or **individual books/chapters** — distinguished by `memberKind`, **not** by two
   parallel lines (rule `shared-structure-before-variants.md`). Server mapping internally:
   `SERIES → /api/v1/collections`, `BOOK → /api/v1/readlists`.
3. **Own concept next to "groups".** Collections are separate from shelves (which link whole
   containers). They share UI building blocks (tiles, dialogs), but have their own
   data path + own sync seam. Mental model like Komga itself (libraries vs collections).
4. **No type field.** Only `name` + `memberKind` + ordered members. Keeps the
   deterministic viewer resolution (invariant #4) untouched — the per-book viewer stays
   at `Series.contentTypeOverride`, no multiple-membership conflict.
5. **Cross-source with partial sync + merge.** A collection may mix works from **multiple
   sources**. On sync, the same collection (by name) is created in **every affected sync-capable
   source** and **only its subset** is synchronized. On pull/refresh, the subsets from N sources are
   merged into the **canonical app list**.

## Komga facts (verified against `gotson/komga` master)

| Concept | groups | multiple membership | create/change |
|---|---|---|---|
| **Library** | Series | no (1 series → 1 library, filesystem) | admin only |
| **Collection** | **Series** | **yes (N:M)** | **admin only** |
| **Read List** | **Books** | **yes (N:M)** | **admin only** |

- Membership is set via **full replacement**: `PATCH` with the complete ordered
  `seriesIds`/`bookIds` list (its order = manual ordering). There is **no**
  add-one/remove-one. → Fits exactly our "re-push the subset per source".
- **Endpoints:**
  - Collections: `GET/POST /api/v1/collections`, `GET/PATCH/DELETE /api/v1/collections/{id}`,
    `GET /api/v1/collections/{id}/series`. Create body
    `{ name, ordered, seriesIds[] }` (seriesIds `NotEmpty`, `UniqueElements`).
    Update body: all fields **nullable** (omit = unchanged).
  - Read lists: `GET/POST /api/v1/readlists`, `GET/PATCH/DELETE /api/v1/readlists/{id}`,
    `GET /api/v1/readlists/{id}/books`. Create body `{ name, summary, ordered, bookIds[] }`.
- **No type/content-type field** on collection/read list — only `name` (+ read list
  `summary`) + `ordered` + members.
- **Admin role** is readable beforehand via `GET /api/v1/users/me` (field `roles`) → real
  capability probe instead of blindly running into `403`.
- **OPDS is read-only** (only `@GetMapping`): collections/read lists are **browsable**, but
  **not** creatable/changeable. → OPDS does not implement the write seam.

## Current state (relevant seams)

- **Seam A** (`source-api/.../source/MediaSource.kt`): `MediaSource` (base),
  `BrowsableSource` (reading), `SyncingSource` (write progress), `ContainerSource`
  (enumerate containers). **No** collection write path.
- **Write pattern (model):** reading progress — `SyncingSource.pushProgress` +
  local `ReadProgressEntity(dirty)` → push when online. We adopt exactly this offline-first pattern.
- **Multi-source wired:** `ActiveSource.get(sourceId)`/`all()`; every entity carries
  `sourceId`; `SourceManager` registry. `KomgaSource` implements
  `BrowsableSource, SyncingSource, ContainerSource`.
- **Shelf** (`domain/model/Shelf.kt`, `data` Room, UI "groups") = local grouping of whole
  containers + `defaultContentType`. **Stays untouched** — collections are separate.
- **Series.remoteId / Book.remoteId** + `sourceId` are the stable member keys.

## Architecture

### 1 — Domain model (`domain/model/UserCollection.kt`)

```kotlin
enum class CollectionKind { SERIES, BOOK }

/** Canonical, cross-source union. Identity across sources = [name]. */
data class UserCollection(
    val id: Long,                          // local, autogen
    val name: String,
    val kind: CollectionKind,
    val members: List<CollectionMember>,   // ordered (app holds the canonical order)
)

data class CollectionMember(
    val sourceId: Long,
    val remoteId: String,                  // series or book remoteId of the source
    val title: String,                     // denormalized → displayable offline
)
```

No type field. The app list is the canonical union across all sources.

### 2 — Seam A: optional capability interface (`source-api`)

Additive, analogous to `ContainerSource` — sources implement only what they can. **No**
source-specific assumptions in the interface (plugin readiness):

```kotlin
/** A server-held collection/read list (one source). */
data class RemoteCollection(
    val remoteId: String,
    val name: String,
    val memberRemoteIds: List<String>,     // ordered
)

interface CollectionSyncSource : MediaSource {
    suspend fun canWriteCollections(): Boolean                 // Komga: ADMIN role?
    suspend fun listCollections(kind: CollectionKind): List<RemoteCollection>
    suspend fun createCollection(kind: CollectionKind, name: String, memberRemoteIds: List<String>): RemoteCollection
    suspend fun updateCollection(kind: CollectionKind, remoteId: String, name: String, memberRemoteIds: List<String>)
    suspend fun deleteCollection(kind: CollectionKind, remoteId: String)
}
```

- `memberRemoteIds` always as a **full list** (maps 1:1 to Komga's replace semantics).
- `kind` selects the endpoint family in the impl (collections vs readlists).
- **Komga** implements it (admin → writable; non-admin → `canWriteCollections()=false`).
- **OPDS** does **not** implement it → `ActiveSource.get(id) as? CollectionSyncSource == null`
  → these members stay local.

### 3 — Sync engine: fan-out + merge (`app`/`data`, imperative shell)

`CollectionSyncManager` — the core. Holds **no** HTTP details (those live in the source impl),
only the source-agnostic orchestration via `ActiveSource`.

**Push** (one app collection → N servers):
1. Group members by `sourceId`.
2. Per `sourceId`: `active.get(sourceId) as? CollectionSyncSource`.
   - `null` or `!canWriteCollections()` → link status `UNSUPPORTED`/`FORBIDDEN`, subset
     stays local.
   - otherwise: is there a stored `remoteCollectionId`? → `updateCollection(...)`;
     otherwise **name adoption** (see below) → possibly `createCollection(...)`. Push the subset in
     canonical order, store `remoteCollectionId` + status `SYNCED`, clear `dirty`.

**Pull/refresh** (N servers → canonical app list):
1. Per sync-capable source, load the server collections (by `remoteCollectionId`, otherwise by name).
2. Map their `memberRemoteIds` to `CollectionMember(sourceId, remoteId, title)`.
3. **Merge:** unite subsets from N sources + local (non-sync-capable) members into the canonical
   list. Order: app order is truth; new server members appended at the end.

**Pure, test-driven-able functions** (in `domain`, no I/O):
- `groupBySource(members) : Map<Long, List<CollectionMember>>`
- `mergeSubsets(canonical, perSourceRemote) : List<CollectionMember>`
- `deriveStatus(link, online, canWrite) : SyncStatus`

### 4 — Persistence + offline-first (`data`, Room)

New tables (with migration; mind the recreate-table pattern — see
[[room-migration-destructive-pitfall]]):

- `collections(id, name, kind)`
- `collection_members(collectionId, sourceId, remoteId, title, position)` —
  FK→collections, index on collectionId.
- `collection_sync_links(collectionId, sourceId, remoteCollectionId?, status, dirty, updatedAt)`
  — status `SYNCED · DIRTY · LOCAL_ONLY · UNSUPPORTED · FORBIDDEN`.

`CollectionRepository` (domain interface, Room impl in `data`): observe, create,
rename, add/remove/reorder member, delete — marks affected
source links `dirty`. Push opportunistically (online + allowed), like the progress sync.

### 5 — UI (own surface, shares building blocks)

- **Collections overview** (own screen): reachable as its own entry in the
  "groups" region (default: second tab/toggle next to the shelf groups, "own surface").
  Tiles with **sync badge**. Badge tap → `EinkInfoDialog`
  (read-only, only X): explains e.g. "The backing OPDS source does not support sync →
  local only, no cross-device alignment." With mixed status: one row per source.
- **Create:** `EinkModal` — name + `kind` (series/books) choice.
- **Add:** action "Add to collection" from `SeriesDetailScreen` (for SERIES) and
  from the book/chapter list (for BOOK) → selection sheet of existing collections + "new".
- **Detail:** ordered member list (reorder, remove), sync status visible,
  "sync now" action. E-Ink design language, animation gated via `LocalDisplayBehavior`.

### 6 — Komga mapping (`source-komga`)

Extend `KomgaApi` with the collections/readlists endpoints + `GET /users/me`. `KomgaSource`
additionally implements `CollectionSyncSource`:
- `canWriteCollections()` → `me.roles.contains("ADMIN")` (cached per session).
- `SERIES` → collections endpoints, `BOOK` → readlists endpoints (one `when(kind)`).
- `403` from write calls defensively → as `FORBIDDEN` to the engine, never crash.
- Mapping in `KomgaMapper` (DTO↔`RemoteCollection`), mapper unit tests set **and** empty.

### 7 — Edge decisions (fixed)

- **Name collision on the server:** if a server collection with the same name already exists on the first push →
  **adopt** (link + merge by name), **do not** blindly create a new one
  (admin-global → otherwise duplicates). Remember the `remoteCollectionId` of the adopted one.
- **Deleting an app collection:** asks via confirmation `EinkModal` whether the server
  collections in the affected sources should be **deleted too**. **Default: yes, with
  confirmation** (approved as such). Cancel/No → only detach locally, server objects remain.
- **Removing a single work:** re-push the subset of the affected source (replace).
- **Order:** the app holds the canonical order; per source the ordered subset is pushed with
  `ordered=true`.

## Tests

- **Pure (test-driven first):** `mergeSubsets`, `groupBySource`, `deriveStatus` — set **and**
  empty/conflict cases (work in two sources, non-sync-capable source, reorder).
- **Contract (MockWebServer):** Komga `CollectionSyncSource` — create/update/delete for
  SERIES (collections) **and** BOOK (readlists); `canWriteCollections()` admin/non-admin;
  `403` path → `FORBIDDEN` without crash.
- **Migration:** Room upgrade test on a real DB instance (no inMemory false-green), see
  [[room-migration-destructive-pitfall]].
- **E2E:** against local test Komga (admin key) — create a collection (SERIES), add a work,
  verify on the server via `GET /api/v1/collections`; then BOOK/read list analogously.

## Non-goals (YAGNI)

- No collection **type**/contentType (deliberately rejected — conflict + invariant #4).
- No smart-/auto-sync from external providers (Kavita-Plus style).
- No change to the existing shelf/"groups" concept.
- Kavita impl not yet (but the interface stays source-agnostic and open for it).

## References

Assumes `architecture-seams.md` (seam A) + `source-agnostic-integration.md` (integration side)
and extends them with the **write** path. Follows `source-extensibility.md` (recipe A:
extend interface, each source fills what it can). Belongs to [[project-komga-eink-reader]].
