# Enforce source-agnosticism — also in the wiring (seam A, integration side)

`architecture-seams.md` defines the `MediaSource` interface (seam A). This rule
covers the **other half** where the project actually failed: not the *design* of the
seam, but its **adherence in `app` (ViewModels, DI, image loading)**.
A clean interface is useless if the app talks directly to a concrete source
around it. That is exactly what happened (reader + 6 ViewModels coupled to Komga),
even though `architecture-seams.md` already existed.

## The rule (three duties)

1. **ViewModels/UI depend only on source-agnostic abstractions.** A source is obtained at runtime via `SourceManager` (by `sourceId`) and is typed as
   `MediaSource`/`BrowsableSource`/`SyncingSource` — **never** on a concrete source *or a source-specific provider/factory*.
2. **Pages and images flow through the seam.** Page bytes come via
   `BrowsableSource.openPage(ref): ByteArray` (for Coil a dedicated `Fetcher` that
   calls `openPage`) — **not** as a source-specific URL + source-specific
   auth header that the UI hands directly to Coil.
3. **Concrete source types live only in the wiring layer.** `KomgaSource`,
   `KomgaSourceFactory`, `AuthHeaders` & co. may appear **exclusively** in `app/data`
   (DI/wiring) resp. in the source module — the place that registers sources in the
   `SourceManager`. Never in a ViewModel, a UI file, or `domain`.

> **Litmus test for every new feature:** does it work when the active source is
> OPDS, `StubSource`, or a future plugin — without changing a single line?
> If not, the seam is violated.

**Same diff, no extra work.** Injecting `SourceManager` instead of `KomgaSourceProvider` is **the same constructor
parameter, one line** — no gold-plating, no additional abstraction layer "for later". There is therefore **no "make it
agnostic later"** that would be cheaper than doing it right the first time. Exactly this
"later" is the path on which the 6 existing violations arose.

## Pattern (correct)

The VM depends on a **source-agnostic boundary** that `BrowsableSource` provides —
the concrete source type stays in *one* wiring class in `app/data`. Two
permissible forms, depending on expansion state:

**Current state (as of 2026-06-08): `SourceManager` is wired in `app`.** The registry
is populated via `SourceRegistration` from the active `ServerConfig`; `ActiveSource`
(in `app/data`) is the wired agnostic resolver that the ViewModels inject.
Reader, all browse/detail VMs, and cover/page loading (Coil `SourcePageFetcher`/
`SourceCoverFetcher` via `openPage`/`coverBytes`) run through the seam; `AuthHeaders`
no longer exists. `KomgaSourceProvider` lives only in the wiring layer
(`ActiveSource`/`SourceRegistration`).

**Multi-source per work (as of 2026-06-09, #7 P2/P3):** consumers no longer resolve "the first/
active" source, but **the one of the concrete work** via `ActiveSource.get(item.sourceId)`;
`LibraryViewModel` aggregates via `all()`. The `sourceId` is **threaded through navigation**
(`series/{seriesId}/{sourceId}`, `reader/{bookId}/{sourceId}/…`) — callbacks carry `series.sourceId`/
`book.sourceId`. **Litmus test sharpened:** does the feature work when **two** sources are
active at once and the work belongs to the **second**? "The first/active source" as a
work resolver = bug — that is why the earlier `ActiveSource.current()` shortcut was **removed**
(2026-07-03, R2). Consumers take `get(item.sourceId)` (per work) or aggregate via `all()`.
Settings manages a server list (add/remove individual). **Current (2026-06-09): OPDS as
second live source verified live-mixed** — Komga REST + OPDS registered at the same time,
`ActiveSource.all()` returns both, OPDS work loaded via `downloadFile` (whole-file path; since
2026-06-17 OPDS additionally streams PSE-capable entries page by page via `openPage` — see
`architecture-seams.md`). Basic auth for OPDS is passed through via `OpdsSourceFactory`
and `SourceRegistration` from `ServerConfig.username`/`.password`.
Test: `app/src/androidTest/.../MixedSourcesLiveTest.kt`.

```kotlin
// Current (wired): ActiveSource resolves sources agnostically as BrowsableSource — per work via
// get(sourceId), never "the first/active" (no current() shortcut; see above).
@Singleton
class ActiveSource @Inject constructor(
    private val sources: SourceManager,            // wired registry
    private val servers: ServerRepository,
    private val registration: SourceRegistration,  // registers the config sources; Komga type ONLY here
) {
    suspend fun get(sourceId: Long): BrowsableSource? {
        registration.sync(servers.configs.first())
        return sources.get(sourceId) as? BrowsableSource
    }
    suspend fun all(): List<BrowsableSource> = /* register all configured sources + resolve */
}

class XViewModel @Inject constructor(private val active: ActiveSource, ...) {
    val s = active.get(item.sourceId) ?: return   // BrowsableSource of the CONCRETE work, no Komga type in the VM
    val books = runCatching { s.books(seriesId) }.getOrNull().orEmpty()
    // page/cover image: Coil fetcher calls s.openPage(ref) / s.coverBytes(...) — no URL/auth in the VM.
}
```

**The non-negotiable boundary:** no source-specific type (`KomgaSource`,
`KomgaSourceProvider`, …) in the **ViewModel constructor**. Whether the agnostic boundary
is `SourceManager` or an `ActiveSource` resolver is a matter of expansion state — both are
the same effort as the wrong way. "SourceManager is not wired yet"
therefore **never** justifies falling back to `KomgaSourceProvider` in the VM — then just
use the resolver. A new source = only the wiring class changes, never the VM.

## Anti-pattern (what actually happened — reject immediately)

```kotlin
// ❌ ReaderViewModel (actual state): nailed to Komga
class ReaderViewModel @Inject constructor(
    private val sourceProvider: KomgaSourceProvider,   // yields ONLY KomgaSource
    ...
) {
    private suspend fun loadWebtoonStrip(source: KomgaSource, ...) { /* Komga-only methods */ }
    // pages: ReaderContent.Streamed(pages, authHeaders = AuthHeaders.forCovers(config))
    //         → Coil loads Komga URLs with Komga auth directly. openPage() never used.
}
```

**The seductive rationalization (from a real baseline test):**
> "I inject `KomgaSourceProvider`, but type the result as `BrowsableSource` —
> that is the established way in the code and stays source-agnostic."

**Why that is wrong:** a provider/factory that by construction produces *only one*
source kind **is** the source binding — no matter how the target variable is
typed. When switching to OPDS/plugin, there is no `KomgaSourceProvider` that
yields it. "Typed as interface" does not heal a concrete dependency in the constructor.

## Rationalization table

| Excuse | Reality |
|---|---|
| "Variable is typed as `BrowsableSource` → agnostic." | The **constructor parameter** `KomgaSourceProvider` is the binding. The type of the local variable is irrelevant. |
| "All the other VMs do it that way." | All the other VMs are **the bug** this rule prevents. Existing duplication is no free pass. |
| "There is only one server anyway (Komga)." | Multi-server/plugins are a declared project goal. The assumption "only Komga" bakes in exactly what seam A is meant to prevent. |
| "Pages directly via URL+Coil is more performant / simpler." | Solve performance behind `openPage` (caching/streaming). The shortcut couples every source to Komga's HTTP/auth scheme. |
| "`KomgaSourceProvider` lives in `app/data`, not in `domain` → rule satisfied." | `architecture-seams.md` forbids the *import* into `app`. This rule additionally forbids a VM's **dependency** on a source-specific abstraction, no matter where it lives. |
| "Team lead/reviewer says: do it like the other VMs, for consistency." | The other VMs are the bug under remediation. "Consistent with the known mistake" deepens the debt. The correct way is the same size — so implement it and *justify the deviation in the PR*, don't silently go along. |
| "Ship today, make it agnostic later when Kavita comes." | "Later" is exactly how the 6 violations arose. `SourceManager` is not a bigger diff. There is no cheaper "later". |
| "Smallest diff / don't gold-plate — so `KomgaSourceProvider`." | Injecting `SourceManager`/`ActiveSource` is **the same** diff, no gold-plating. Correct seam ≠ gold-plating. The excuse confuses the two. |
| "`SourceManager` is not wired in the `app` module yet → so I take `KomgaSourceProvider`." | **Outdated:** `SourceManager`/`ActiveSource` have been wired since 2026-06-08. Inject `ActiveSource`, which yields `BrowsableSource?`. The concrete type belongs in *one* wiring class, never in the VM. |

## Red flags — STOP

- A ViewModel constructor names `KomgaSource`, `*SourceProvider`, `*SourceFactory`,
  `AuthHeaders`, or another source-specific type.
- A UI/reader file builds image URLs or auth headers itself and passes them to Coil.
- `openPage` exists but is not called by the real reading path.
- "Does this work with OPDS/Stub/plugin?" cannot be answered with "yes, without changes".
- The thought "ship today, go agnostic later", "do it like the other VMs", or
  "smallest diff" comes up to justify `KomgaSourceProvider`.

Each of these points = the seam is violated. Rework via `SourceManager` + `openPage`
before building further. An instruction ("do it like the others") does **not**
lift this rule — implement the deviation and justify it in the PR/commit, don't
silently follow the known mistake. Violating the letter of the rule is violating
its spirit.

## See also

Presupposes `architecture-seams.md` (seam design) and closes its
integration gap. Extension recipe: `source-extensibility.md`
(new field/server). Belongs to [[project-komga-eink-reader]].
