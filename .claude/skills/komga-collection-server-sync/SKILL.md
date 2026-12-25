---
name: komga-collection-server-sync
description: Use when touching how collections (or any per-source data) sync between the Komga-Reader app and a server — CollectionSyncManager, planCollectionSync, pullOnlySync/fullSync, server connect/disconnect triggers, removeSource, the vanished-modal, member titles, or LWW conflict handling. Also when "unifying"/refactoring the sync entry points or making server removal "cleaner".
---

# Komga Collections / Server Sync — binding invariants

Keeps the sync rules fixed so they are not accidentally (often disguised as "DRY cleanup" or "cleaner
cut") broken. Belongs to [[project-komga-eink-reader]]; presupposes
`architecture-seams.md` (seam A) + `source-agnostic-integration.md`.

## SyncCoordinator (current, 2026-06-11) — the central sync/discovery seam

`app/data/SyncCoordinator.kt` (@Singleton) bundles **all** sync and discovery triggers.
Call sites only report the event; the coordinator decides the action. The gating
(`aggressiveSyncAllowed`, now in `app/data/SyncGating.kt`) lies **in the coordinator** —
no ViewModel has to check it itself.

| Contract | Action | Called from |
|---|---|---|
| `onAppStart()` | latch-guarded (once/launch): `fullSync` + local plugin scan + 1× repo fetch | `MainActivity` (`LaunchedEffect`) |
| `onServerChanged()` | `pullOnlySync()` | `SettingsViewModel.saveServer`, `PluginsViewModel.addPluginSource` |
| `onManualReload()` | repo fetch + local scan | PluginsViewModel "⟳ Reload" |
| `onCollectionsTabEntered()` | `fullSync()` only when `aggressiveSyncAllowed` | `CollectionsViewModel.syncOnTabOpen` |

`CollectionSyncManager` stays the **executor under the coordinator** (unchanged): it knows
the sync directions (`pullOnlySync`/`fullSync`) and `planCollectionSync`. Formerly scattered
individual triggers (`syncOnceOnEnter`/`syncOnTabOpen` directly in VMs, server connect→direct
`pullOnlySync`, plugin add→direct `pullOnlySync`) now call the coordinator. The
direction invariants below remain valid unchanged.

## The five invariants

### 1. Three sync events — NOT one. They are no duplication.
Each event allows a **different direction**. That is intent, not an accident:

| Event | Method | Allows |
|---|---|---|
| **Connect** (add/edit server, `SettingsViewModel.saveServer`) | `SyncCoordinator.onServerChanged()` → `CollectionSyncManager.pullOnlySync()` (`allowPush=false`) | **pull only** (discovery + server-overwrite). **Never push, no vanished.** |
| **Disconnect** (remove server, `removeServer`) | `CollectionRepository.removeSource(sourceId)` | **local delete only.** Never push, never pull, **never** delete server-side. |
| **Steady-state** (app-start tab, "Sync" button, LCD tab open) | `SyncCoordinator.onAppStart()`/`onCollectionsTabEntered()` → `fullSync()` (`allowPush=true`) | bidirectional: push + pull + discovery + vanished. |

**Connect = pull only**, because otherwise local collections would be pushed onto a freshly connected server/
duplicated. The `allowPush=false` separation is an **explicit guarantee** — not "accidentally
safe because `pushLocal` is empty for a new source".

### 2. Disconnect ≠ server deletion. Vanish ≠ disconnect.
- **Removing a server** only cleans up **locally** (`removeSource`): members + sync links of the `sourceId`
  gone, thereby collections that became empty + were touched by the source are removed entirely; multi-source collections
  keep the other sources. **Nothing goes to the server.** The server collections belong to the server/other
  devices.
- **Deleting server-side** (`deleteEverywhere` → `source.deleteCollection`) is **exclusively** the
  explicit, user-confirmed action "delete collection incl. server" (`delete(serverToo=true)`). Never
  couple it to server removal.
- **Vanished** = a **still connected** source has lost a previously synced collection server-side → `fullSync` returns it → `EinkModal` with user confirmation ("Keep here / Delete here
  too"). That is a different path than server removal (silent).

### 3. LWW per (collection, source) link, in UTC.
`planCollectionSync` compares `remote.updatedAt` (server `lastModifiedDate`, UTC epoch millis) against
`link.updatedAt` (local sync link): server newer → `pullOverwrite`, else → `pushLocal` (tie
→ local). After **every** pull/discovery, `link.updatedAt` is re-anchored to the server timestamp
(`writeLink(updatedAt = serverUpdatedAt)`). Whole-subset LWW (no 3-way merge — the source has
replace semantics, no base snapshot). UTC parsing: `parseIsoUtcMillis` (no offset = UTC), never
`LocalDateTime.parse`.

### 4. Member identity = `(sourceId, remoteId)`. No internal ID.
`CollectionMember` carries `sourceId` + `remoteId` (+ `title` for display only). This pair **is** the
complete link: cover (`SourceCover(sourceId, remoteId)`), open (`series/{remoteId}/{sourceId}`)
and cleanup (`removeSource` keyed on `sourceId`) all run on it. **No internal DB id field** in the
domain model — that coupled navigation/cover to local DB state and would break the agnostic seam.

### 5. Resolve titles via the source + heal legacy data.
Komga's `listCollections` returns only member **IDs**, no titles. During sync, resolve the real title via
`BrowsableSource.seriesDetail(remoteId).title` (discovery + new pull members). **Healing:**
on every sync, for members with `title == remoteId` (legacy data from before the fix), reload the real title
and write it via **`updateMemberTitles`** — **never** via `setMembers` (that nulls
`remoteCollectionId` + sets DIRTY → corrupts the sync link).

## Rationalization table (reject immediately)

| Excuse | Reality |
|---|---|
| "Two sync entry points (`pullOnlySync`/`fullSync`) are confusing duplication — unify them." | They encode **different allowed directions**. Connect must not push. Unifying breaks the guarantee. |
| "`fullSync` is pull-only for a new source anyway, because `pushLocal` is empty." | Not guaranteed (name collisions/edge cases can push) and removes the **explicit** `allowPush=false` barrier — a future change would then push on connect. The guarantee must be explicit. |
| "Cleaner cut: removing a server should also delete the server collections so nothing dangles." | **Destructive.** The server collections belong to the server/other devices. Removal = local cleanup only. Server deletion is the separate, user-confirmed action. |
| "Title is just the ID — store and match an internal ID." | `(sourceId, remoteId)` is already the link. Resolve titles via `seriesDetail`, no second ID field. |
| "Title healing via `setMembers`." | `setMembers` nulls `remoteCollectionId` + dirties the link. Title-only via `updateMemberTitles`. |
| "Show the vanished modal on server removal." | Server removal is silent (local). The modal is only for collections **vanished** server-side on a **connected** source. |

## Red flags — STOP

- `fullSync()` / any push from `saveServer`/the connect path.
- `source.deleteCollection`/`deleteEverywhere` coupled to server removal.
- The `allowPush=false`/`pullOnlySync` distinction "cleaned up"/removed.
- Internal ID field on `CollectionMember`.
- Member titles updated via `setMembers` instead of `updateMemberTitles`.
- "Server removed" and "collection vanished on the server" treated as the same path.

Each point = an invariant violated. Violating the letter is violating the spirit.

## See also
`architecture-seams.md` (seam A: bidirectional collections sync, `RemoteCollection.updatedAt` in
`domain/model`), `source-agnostic-integration.md` (source resolution via `ActiveSource`),
`eink-design-language.md` (vanish `EinkModal`). Domain siblings: [[komga-viewer-type-resolution]],
[[komga-guided-comic-reader]], [[komga-eink-color-filter]].
