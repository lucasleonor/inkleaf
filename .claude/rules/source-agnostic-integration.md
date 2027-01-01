# Enforcing source-agnosticism — including in the wiring (Seam A, integration side)

`architecture-seams.md` defines the `MediaSource` interface (Seam A). This rule
covers the **other half**, the one the project actually failed at: not the
*design* of the seam, but its **adherence in `app` (ViewModels, DI, image loading)**.
A clean interface is useless if the app talks directly to a concrete source right
past it. That is exactly what happened (reader + 6 ViewModels coupled to Komga),
even though `architecture-seams.md` already existed.

## The rule (three duties)

1. **ViewModels/UI depend only on source-agnostic abstractions.** A source is
   obtained at runtime via `SourceManager` (by `sourceId`) and typed as
   `MediaSource`/`BrowsableSource`/`SyncingSource` — **never** on a concrete
   source *or a source-specific provider/factory*.
2. **Pages and images flow through the seam.** Page bytes come via
   `BrowsableSource.openPage(ref): ByteArray` (for Coil a dedicated `Fetcher` that
   calls `openPage`) — **not** as a source-specific URL + source-specific auth
   header that the UI hands directly to Coil.
3. **Concrete source types live only in the wiring layer.** `KomgaSource`,
   `KomgaSourceFactory`, `AuthHeaders` & co. may exist **exclusively** in `app/data`
   (DI/wiring) or in the source module — the place that registers sources in the
   `SourceManager`. Never in a ViewModel, a UI file, or `domain`.

> **Litmus test for every new feature:** Does it work if the active source is
> OPDS, `StubSource`, or a future plugin — without changing a single line?
> If not, the seam is violated.

**Same diff, no extra work.** Injecting `SourceManager` instead of
`KomgaSourceProvider` is **the same constructor parameter, one line** — no
gold-plating, no additional abstraction layer "just in case". That is why there
is **no "make it agnostic later"** that would be cheaper than doing it right
the first time. That "later" is exactly the path on which the 6 existing
violations arose.

## Pattern (correct)

The VM hangs on a **source-agnostic boundary** that `BrowsableSource` provides —
the concrete source type stays in *one* wiring class in `app/data`. Two permitted
forms, depending on the expansion stage:

**As-is (as of 2026-06-08): `SourceManager` is wired in `app`.** The registry is
populated via `SourceRegistration` from the active `ServerConfig`; `ActiveSource`
(in `app/data`) is the wired agnostic resolver that the ViewModels inject. Reader,
all browse/detail VMs, and cover/page loading (Coil `SourcePageFetcher`/
`SourceCoverFetcher` via `openPage`/`coverBytes`) run through the seam;
`AuthHeaders` no longer exists. `KomgaSourceProvider` lives only in the wiring
layer (`ActiveSource`/`SourceRegistration`).

**Multi-source per work (as of 2026-06-09, #7 P2/P3):** Consumers no longer
resolve "the first/active" source, but **the one of the concrete work** via
`ActiveSource.get(item.sourceId)`; `LibraryViewModel` aggregates via `all()`. The
`sourceId` is **threaded through navigation**
(`series/{seriesId}/{sourceId}`, `reader/{bookId}/{sourceId}/…`) — callbacks
carry `series.sourceId`/`book.sourceId`. **Sharpened litmus test:** does the
feature work when **two** sources are active simultaneously and the work belongs
to the **second** one? "The first/active source" as a work resolver = bug — that
is why the earlier `ActiveSource.current()` shortcut was **removed** (2026-07-03,
R2). Consumers take `get(item.sourceId)` (per work) or aggregate via `all()`.
Settings manages a server list (add/remove individual). **As-is (2026-06-09):
OPDS verified live as a second source mixed in** — Komga REST + OPDS registered
simultaneously, `ActiveSource.all()` returns both, OPDS work loaded via
`downloadFile` (whole-file path; since 2026-06-17 OPDS additionally streams
page-by-page via `openPage` for PSE-capable entries — see
`architecture-seams.md`). Basic auth for OPDS is passed through from
`ServerConfig.username`/`.password` via `OpdsSourceFactory` and
`SourceRegistration`. Test: `app/src/androidTest/.../MixedSourcesLiveTest.kt`.

```kotlin
// As-is (wired): ActiveSource resolves sources agnostically as BrowsableSource — per work via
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
    suspend fun all(): List<BrowsableSource> = /* register + resolve all configured sources */
}

class XViewModel @Inject constructor(private val active: ActiveSource, ...) {
    val s = active.get(item.sourceId) ?: return   // BrowsableSource of the CONCRETE work, no Komga type in the VM
    val books = runCatching { s.books(seriesId) }.getOrNull().orEmpty()
    // Page/cover image: Coil fetcher calls s.openPage(ref) / s.coverBytes(...) — no URL/auth in the VM.
}
```

**The non-negotiable boundary:** no source-specific type (`KomgaSource`,
`KomgaSourceProvider`, …) in the **ViewModel constructor**. Whether the
agnostic boundary is `SourceManager` or an `ActiveSource` resolver is a matter of
expansion stage — both cost the same as the wrong way. "SourceManager is not wired
yet" therefore **never** justifies falling back to `KomgaSourceProvider` in the
VM — then just use the resolver. A new source = only the wiring class changes,
never the VM.

## Anti-pattern (what actually happened — reject immediately)

```kotlin
// ❌ ReaderViewModel (as-is): nailed to Komga
class ReaderViewModel @Inject constructor(
    private val sourceProvider: KomgaSourceProvider,   // yields ONLY KomgaSource
    ...
) {
    private suspend fun loadWebtoonStrip(source: KomgaSource, ...) { /* Komga-only methods */ }
    // Pages: ReaderContent.Streamed(pages, authHeaders = AuthHeaders.forCovers(config))
    //         → Coil loads Komga URLs with Komga auth directly. openPage() never used.
}
```

**The seductive rationalization (from a real baseline test):**
> "I inject `KomgaSourceProvider`, but type the result as `BrowsableSource` —
> that's the established style in the code and stays source-agnostic."

**Why that's wrong:** A provider/factory that by construction produces *only
one* source kind **is** the source binding — no matter how the target variable is
typed. When switching to OPDS/plugin there is no `KomgaSourceProvider` that yields
it. "Typed as an interface" does not heal a concrete dependency in the
constructor.

## Rationalization table

| Excuse | Reality |
|---|---|
| "Variable is typed as `BrowsableSource` → agnostic." | The **constructor parameter** `KomgaSourceProvider` is the binding. The type of the local variable is irrelevant. |
| "All other VMs do it that way." | All other VMs are **the bug** this rule prevents. Existing duplication is no free pass. |
| "There's only one server anyway (Komga)." | Multi-server/plugins are a stated project goal. The assumption "Komga only" bakes in exactly what Seam A is meant to prevent. |
| "Pages directly via URL+Coil are more performant / simpler." | Solve performance behind `openPage` (caching/streaming). The shortcut couples every source to Komga's HTTP/auth schema. |
| "`KomgaSourceProvider` lives in `app/data`, not in `domain` → rule satisfied." | `architecture-seams.md` forbids the *import* into `app`. This rule additionally forbids a VM's **dependency** on a source-specific abstraction, no matter where it lives. |
| "Team lead/reviewer says: do it like the other VMs, for consistency." | The other VMs are the bug under remediation. "Consistent with the known bug" deepens the debt. The correct path is the same size — so implement it and *explain the deviation in the PR*, don't silently follow. |
| "Ship today, make it agnostic later when Kavita arrives." | "Later" is exactly how the 6 violations arose. `SourceManager` is not a bigger diff. There is no cheaper "later". |
| "Smallest diff / don't gold-plate — so `KomgaSourceProvider`." | Injecting `SourceManager`/`ActiveSource` is the **same** diff, no gold-plating. Correct seam ≠ gold-plating. The excuse confuses the two. |
| "`SourceManager` isn't wired in the `app` module yet → so I'll take `KomgaSourceProvider`." | **Outdated:** `SourceManager`/`ActiveSource` have been wired since 2026-06-08. Inject `ActiveSource`, which yields `BrowsableSource?`. The concrete type belongs in *one* wiring class, never in the VM. |

## Red flags — STOP

- A ViewModel constructor names `KomgaSource`, `*SourceProvider`, `*SourceFactory`,
  `AuthHeaders`, or another source-specific type.
- A UI/reader file builds image URLs or auth headers itself and hands them to Coil.
- `openPage` exists but is not called by the real reading path.
- "Does this work with OPDS/Stub/Plugin?" cannot be answered with "yes, without changes".
- The thought "ship today, agnostic later", "do it like the other VMs", or
  "smallest diff" comes up to justify `KomgaSourceProvider`.

Each of these points = the seam is violated. Rework via `SourceManager` +
`openPage` before building any further. An instruction ("do it like the others")
does **not** override this rule — implement the deviation and justify it in the
PR/commit, don't silently follow the known bug. Violating the letter of the rule
is violating its spirit.

## References

Assumes `architecture-seams.md` (seam design) and closes its integration gap.
Extension cookbook: `source-extensibility.md` (new field/server). Belongs to
[[project-komga-eink-reader]].
