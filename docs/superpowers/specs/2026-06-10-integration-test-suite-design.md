# Integrationstest-Suite + CI — Design

> Status: Design (approved 2026-06-10). Next step: implementation plan (writing-plans).
> reference: `.claude/rules/big-picture-and-goals.md`, `architecture-seams.md`,
> `source-agnostic-integration.md`, `roadmap-and-invariants.md`,
> `2026-06-09-user-collections-server-sync-design.md` (collections push/pull, in progress in parallel).

## 1. Goal & scope

A **feature-oriented integration test suite** that tests real complete features against real
backends — not individual functions/modules (the 272 existing unit tests do that).
Each test additionally guards a **big-picture invariant** (source agnosticism, viewer dispatch,
device class, plugin integration), so a convenient shortcut cannot silently undermine a long-term
zumauert.

The suite runs **fully locally first**, then as **GitLab CI** on the self-hosted
KVM runner. Features that do not exist yet (plugins, modular UI, collections sync) are
**pre-formulated** and marked `[pending]` — they run as soon as the feature is built.

**Non-goals:** pixel-exact render comparisons (MuPDF/crengine version-dependent); load/performance tests;
Ersatz the unit tests.

## 2. Test-Ebenen (Hybrid)

Both sets are `androidTest` (run on-device in the emulator; KVM is available, so no
JVM/Robolectric rework needed).

| Set | Driven via | Covers | Strength |
|---|---|---|---|
| **Seam-Set** | VM · `ActiveSource` · `SourceManager` · Room against real Komga | A2–6, B, C12–13, D15–17, E, F, G23, H2/H5–6/H10 | fast, stable, proves architecture invariants |
| **UI set** | Compose test rule + semantics, real user path (dialog→tap→reader) | A1/A4, B7, C9–11, D14, G22, H1/H3–4/H7–9/H11 | closest to the real "complete feature" |

Some scenarios run on both levels (e.g. "remove server → StubSource" seam **and** UI).

## 3. Fixture strategy (two-stage, license-driven)

### Tier 1 — committable (deterministic core)
Public-domain / CC-BY / CC0 comics + own minimal EPUBs. **In the repo** under `tools/ci-fixtures/content/`.
Real, renderable content, license-clean, shareable, bit-deterministic — carries the bulk of the
structure/agnosticism tests and is CI-portable even without the NAS (default path).

- **Deferred task:** web search for suitable works — candidates: Pepper&Carrot (CC-BY),
  Sintel comic, comics on Wikimedia Commons, PD pre-~1929. License per find in `PROVENANCE.md`.
- ⚠️ Original 1939 Batman etc. are **still protected** → do not use. Only explicit PD/CC.

### Tier 2 — frozen runner-locally (real variety)
Curated subset of `/mnt/nas/Manga`, copied once to `~/komga-ci-fixtures/` on the runner.
**Never committed** (copyright-protected). Only for render smoke / real-world edge cases
(real cbz/cbr/pdf/epub with real quirks). Frozen = deterministic.

### Determinismus-Garanten
- **`tools/ci-fixtures/manifest.json`** (committable, metadata only): expected series names,
  book counts, content types, SHA of the source files (Tier 1 complete, Tier 2 as reference).
  Tests assert against the manifest — not "whatever is on the NAS right now".
- **`tools/ci-fixtures/PROVENANCE.md`** (`data-provenance` rule, mandatory): per source name, URL,
  license (SPDX where possible), cap/volume, capture date, risk note. Tier 2 explicitly marked
  as "runner-local, never distributed".

## 4. fixture topology (Komga-Instanzen)

| instance | Libraries | purpose |
|---|---|---|
| **Komga-A** | "Manga" (cbz) + "Novels-A" (epub, Set 1) | Hauptquelle, Manga + novel dispatch |
| **Komga-B** | "Webtoon" (cbz) + "Novels-B" (epub, set 2, **disjoint** from A) | second source, webtoon dispatch, n-different servers |
| **Komga-C** (optional) | Mirror of A (identical content) | n-**same** servers, sourceId stability/dedup |

Each instance additionally provides a free **OPDS endpoint** → mixed source types without
extra infra. Disjoint novel sets enable "book belongs to the second source" asserts and
cross-source-Collections.

## 5. orchestration (Hybrid: Compose + gecachtes Volume)

`tools/ci-fixtures/`:
- **`docker-compose.yml`** — N Komga container (`gotson/komga`), each with its own port, fixture dirs
  mounted read-only (Tier 1 from repo, Tier 2 from the runner path).
- **`seed.sh`** — via Komga REST: create admin user + API key, point libraries at the mount paths,
  poll for **scan completion** (`/api/v1/libraries` status), build the topology from §4.
- **`freeze-from-nas.sh`** — one-time curator: copies the tier-2 subset deterministically from
  `/mnt/nas/Manga`, writes manifest entries + PROVENANCE.
- **Volume cache:** the scanned Komga config volume is cached between runs; cache key =
  hash of `manifest.json`. Rebuild only on fixture change. Locally one starts via the
  Compose+seed path; the cache layer is the CI accelerator (start in seconds instead of scan-minutes).

## 6. Harness ergonomics (DRY topology in one place)

`app/src/androidTest/.../ci/`:
- **`CiKomga`** — provides one `ServerConfig` per instance (`A`/`B`/`C`) (port, API key, OPDS creds).
  Tests declaratively say "register A+B", not hardcoded URLs scattered across the suite.
  (Today all instrumented tests hardcode `10.0.2.2:25600` + key — this debt is fixed here
  centralized; `shared-structure-before-variants`.)
- **`CiFixtures`** — reads `manifest.json`, provides expected counts/names for asserts.
- **Base-Rules** — shared Setup (DB, isolated credential store, source registration).

## 7. Prerequisites (before the tests, own plan phase)

1. **fix the prefs isolation bug** — `KeystoreCredentialStore`/prefs file name make injectable;
   Tests use their **own** prefs file. Today `clear()` hits the REAL app prefs →
   every test run deletes the app's saved API key (`local-test-komga`, known bug).
   Blocker for repeatable/parallel runs.
2. **Runner-Config** — `devices = ["/dev/kvm"]` in `[runners.docker]` the `config.toml`
   (least-privilege, no `privileged = true`); CI image as root, so the job user can use `/dev/kvm`
   (root:kvm 0660). Verified: host is bare-metal with `/dev/kvm` + VT-x; the only
   missing line is the device passthrough.

## 8. CI pipeline (`.gitlab-ci.yml`)

| Stage | Content | Environment |
|---|---|---|
| `build` | `assembleDebug` | JVM |
| `unit` | `test` (272 existing) | JVM, KVM-free, fast |
| `fixtures` | Compose up + `seed.sh` (or cache hit) | Docker |
| `instrumented` | headless Emulator (`-no-window -gpu swiftshader_indirect`, KVM) → `connectedDebugAndroidTest` | Emulator + KVM |
| `teardown` | Tear down Compose, back up artifacts (test reports, logcat) | — |

Emulator AVD like the local `eink_test`: Boox geometry 1264×1680@300dpi, so CI UI tests hit the
real hardware proportions.

> **Current state (2026-06-10, built):** implemented as a 3-stage pipeline (`build`/`unit`/`integration`)
> on a **shell-executor** runner (tag `android-kvm`), **not** docker-executor+dind. Reason:
> `up.sh` volume mounts (relative) and the KVM emulator run directly on the host just like locally,
> without dind/socket/volume-path problems. The `integration` job wraps `up.sh` + `tools/ci/emulator-up.sh`
> (before), `connectedDebugAndroidTest …package=com.komgareader.app.ci` (script), Teardown (after).
> The docker-executor `devices=["/dev/kvm"]` fix only applies to the rejected docker path and is
> dropped here. `.gitlab-ci.yml` in the root, helpers `tools/ci/emulator-{up,down}.sh`. The first real run
> needs `git push` + the registered runner (see CI plan, runner prerequisites).

## 9. Scenario catalog (A–H, 34 scenarios)

Marker: `[UI]` / `[Seam]` level · `[pending]` feature does not exist yet.
"watches" = the big-picture invariant that the test secures.

### A — Source connection & multi-source (seam A)
- **A1** Connect 1 server → library appears `[UI]`
- **A2** n different servers (A+B) → `all()` aggregates both, each book has the correct `sourceId` `[Seam]` — guards aggregation
- **A3** n "same" servers (same baseUrl/key 2× OR mirror C) → `SourceId` stability/dedup `[Seam]` — guards deterministic sourceId
- **A4** Remove server → books fall back to `StubSource`, library never breaks `[Seam+UI]` — guards StubSource invariant
- **A5** Mixed types live: Komga-REST + OPDS → both browsable, reading via `openPage`/`downloadFile` `[Seam]` (= `MixedSourcesLiveTest`, extended)
- **A6** Acid test: one feature runs with Stub/OPDS **without code change** `[Seam]`

### B — Book resolution per source
- **B7** Book of the **second** source is resolved via `get(sourceId)` (not `current()`); sourceId threaded through navigation `[UI/Seam]` — guards multi-source per-book
- **B8** Cover/pages through the seam (`SourcePageFetcher`/`CoverFetcher`), no direct URL/auth `[Seam]`

### C — Reader dispatch (viewer resolution deterministic)
- **C9** Manga-tagged → Paged/comic reader `[UI]`
- **C10** Webtoon-tagged → webtoon reader `[UI]`
- **C11** Novel/EPUB → Novel-Reader (Reflow) `[UI]`
- **C12** `contentTypeOverride` beats `Shelf.contentType` `[Seam]` — guards "no auto-detection"
- **C13** In-Reader-Toggle paged⟷webtoon shares **one** `RefreshScheduler`/`currentPage` `[Seam]`

### D — Sammlungen
- **D14** Create collection + add book `[UI]`
- **D15** Collection across n sources (books from A + B in one collection) `[UI/Seam]` — guards cross-source
- **D16** Collection with book of a deleted source → stub entry, no crash `[Seam]`
- **D17** Collections push/pull sync across n servers (server-side Komga collections, per source) `[Seam]` — guards multi-source sync; see `2026-06-09-user-collections-server-sync-design.md`

### E — reading progress / Sync (offline-first)
- **E18** Progress local (`dirty`) → sync queue → pushed to the correct source `[Seam]`
- **E19** Read offline → sync later `[Seam]`
- **E20** Book from B syncs to B, not A `[Seam]` — guards multi-source sync

### F — Download / Offline
- **F21** `downloadFile` with progress → readable offline `[Seam]` (= `DownloadInstrumentedTest`, extended)

### G — Device class / E-ink (orthogonal axes)
- **G22** E-ink mode: no motion, accent monochrome black (also Kaleido) `[Seam/UI]` — guards device class
  - *Status (plan 3):* the pure logic `displayBehaviorFor(mode, capabilities)` is **fully covered** by the domain unit test `DisplayBehaviorTest` (mono/kaleido/lcd) — no integration duplicate. Visible UI effect (motion/accent in the Compose tree) → UI set (plan 4).
- **G23** Device-managed Refresh default → `fullRefresh` No-Op, Fast-Mode an `[Seam]`
  - *Status (plan 3):* `RefreshScheduler` is pure + unit-tested on its own; the `OnyxRefresher.deviceManaged` no-op is device-specific (Boox SDK) and not meaningfully instrumentable on non-Boox HW — no dedicated integration test.

### H — Plugins & modular UI
System mostly not built yet → pre-formulated, `[pending]` until the feature exists.
**Cross-cutting guarantee for ALL H tests:** not "loads/registers", but **"is integrated"** —
the loaded thing is really effective/visible in the UI (source in library, preset really filters,
Slot renders pack content, theme tokens effective at the call sites).

*Color-Presets (c) — partly built (`ColorPresetImporter`):*
- **H1** Load only a color preset (JSON→`ColorPresetSpec`→DB) → applied for real in selection **and** filter `[UI]`
- **H2** Preset deletable, built-ins not `[Seam]`

*Settings-Pack:*
- **H3** Load complete settings → all settings blocks filled by the pack `[UI/pending]`
- **H4** Load only partial settings → remaining blocks fall back to default `[UI/pending]` — guards slot fallback

*Source-Plugin (a):*
- **H5** Load server plugin → `SourcePlugin`→`BrowsableSource`→`register` → books browsable **and visible in the library** `[Seam+UI/pending]`
- **H6** Uninstall plugin source → books fall back to `StubSource` `[Seam/pending]`

*UI-Erweiterung / Slots (b, declarative):*
- **H7** UI pack fills **subset** of the slots (only header) → rest default, no visual breakage, E-ink invariants host-enforced `[UI/pending]`
- **H8** UI pack replaces **all** chrome slots = completely new surface (smartphone only) → reader engines (core) unchanged `[UI/pending]` — guards core-stays/chrome-swappable
- **H9** Declarative pack **cannot** break an E-ink invariant (wants animation/accent → host gates it away) `[UI/pending]` — guards host-enforced motion/accent

*Theme-Packs (built: `UiPack`):*
- **H10** Full `UiPack` per device class (LCD Indigo / Kaleido muted / mono B/W) via `packFor(behavior)`, applied in the host `[Seam/UI]`
- **H11** Only color palette (token-only, smartphone and/or tablet) → ColorScheme replaced, layout/slots unchanged `[UI/pending]` — guards "theme first, layout later"

## 9b. implementation status (2026-06-11)

**Locally green, 29 integration tests** (`com.komgareader.app.ci.*`, emulator against live CI backends):
- **Seam (17):** A1seam/A2/A3a/A3b/A4 · A5/A6 (Komga+OPDS) · B7/B8 · C9–C12 (resolver on real metadata) · E-local/E18/E20 · F21.
- **UI (6):** Smoke · A1 (add server via UI) · A4 (remove→empty state) · C9 (manga→`reader_paged`) · C11 (novel→`reader_novel`) · D14 (create collection).
- **Collection sync multi-source (2):** D15 (cross-source: app collection with members from A+B syncs each subset to its source) · D16 (`removeSource` keeps the other source + deletes nothing on the server, invariant #2).
- **Progress round-trip (1):** reading progress survives a local wipe/reconnect via server pull (two stacks/DBs, one server).
- **Plugin E2E (3, block H):** plugin tab UI (installed Kavita plugin appears in the plugins tab → discovery→UI integration) · color-preset discovery (data-only APK → `discoverColorPresetPlugins` + spec parse) · source plugin against **reproducible CI Kavita** (`PluginKavitaCiTest`, port 25710, arg-fed). All three with an `assumeTrue` precondition (APK/args present) → skip instead of fail when the prerequisite is missing.
- **D17 single-server sync:** covered by the merged `app/src/androidTest/.../CollectionSyncLiveTest.kt` (discovery/push-pull-LWW/reconnect-pull-only against dev Komga 25600). Full source-plugin load chain E2E additionally in `KavitaPluginLiveTest` (manual, dev Kavita 5001).
- **Kavita reproducible:** Kavita instance in `tools/ci-fixtures` (compose `kavita:25710` + `seed-kavita.sh`, emits `KAVITA_URL`/`KAVITA_KEY` to `.keys.env`); CC0 manga content shared with Komga.
- **G22/G23:** covered by domain unit tests (`DisplayBehaviorTest`/`RefreshScheduler`) — no integration duplicate; UI accent/motion not robustly UI-assertable.
- **Deferred:** C10 (webtoon UI, logic seam-green) · H1-"really filters"/H6 (`[pending]`) · optional UI-level progress round-trip · **plugin APK build/install in the CI pipeline** (plugin E2E assumes installed APKs; without provisioning they skip).
- **CI pipeline:** `.gitlab-ci.yml` (shell-executor, KVM emulator) built + locally validated; first real run = push + runner registration. ⚠️ The pipeline should monitor the **skip count** so that "all plugin tests skipped" (no APK provisioned) does not silently pass as green.

Plans: `plans/2026-06-10-integration-{fixtures-orchestration, harness-seam-AB, seam-CEFG, ui-hilt-infra, ui-catalog, ci-pipeline}.md` + `plans/2026-06-11-integration-{collsync-progress-roundtrip, plugin-e2e}.md`.

## 10. New/touched files (overview)

- `tools/ci-fixtures/` — `docker-compose.yml`, `seed.sh`, `freeze-from-nas.sh`, `manifest.json`,
  `PROVENANCE.md`, `content/` (Tier-1 works)
- `app/src/androidTest/.../ci/` — `CiKomga`, `CiFixtures`, Base-Rules
- Test classes per block A–H; existing (`MixedSourcesLiveTest`, `DownloadInstrumentedTest`,
  `MultiServerPersistenceTest`, `LibraryFlowInstrumentedTest`, `ReaderFlowInstrumentedTest`)
  integrated/extended instead of duplicated
- `.gitlab-ci.yml`
- Prereq: `KeystoreCredentialStore` (injizierbarer Prefs-Name) + callers

## 11. Open points / order

1. Deferred: web search for CC/PD Tier-1 works + licenses in PROVENANCE.
2. H block stays `[pending]` until the plugin/modular-UI system exists (phase 4 / ui-modularity).
3. D17 depends on the collections push/pull feature (in progress in parallel) — the test may run ahead.
4. Implementation order (for the plan): prereqs (§7) → harness (§6) → orchestration (§5,
   Tier-1-Fixtures) → Seam-Block A/B/E/F → UI-Block A/C/D → G → Tier-2-Smoke → CI (§8) → H (`[pending]`).
