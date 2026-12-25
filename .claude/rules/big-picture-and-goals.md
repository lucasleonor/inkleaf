# Big Picture: vision, goals, Gos & Nogos

This file keeps the **big picture** visible, so that a convenient MVP shortcut doesn't wall off a
declared long-term goal. It is the answer to a really observed
mistake: a decision that looks "minimal and consistent with what exists"
(e.g. a binary `EINK/SMARTPHONE`) is *only then* right when you know the goals
it could run against. Whoever plans a feature checks it against the goals below —
not only against today's code.

## The vision (one sentence)

A **source- and device-agnostic** reader that unites several reading modes, several servers,
several device kinds (E-Ink **and** non-E-Ink) and user-installable plugins in
**one** app — all variability behind the two seams (`architecture-seams.md`).
The **UI itself is modular**: everything around the reader engines (chrome) is swappable up
to the whole UI, so the community can build its own looks (`ui-modularity` below).

## The long-term goals (always keep them in mind, even when the task doesn't mention them)

| Goal | What it means | What it already walls off today if ignored |
|---|---|---|
| **Multi-reader** | paged comic, webtoon, guided comic, novel reflow — and more | reader logic copied N times instead of on a shared seam (`shared-structure-before-variants.md`) |
| **Multi-server** | Komga, OPDS, Kavita, several at once | app coupled to *one* source (`source-agnostic-integration.md`) |
| **Multi-device** | mono E-Ink, **color E-Ink (Kaleido)**, LCD phone/tablet | binary device assumption; "E-Ink look" enforced globally instead of device-class-dependent |
| **Plugins** | user-installable: (a) sources, (b) UI views, (c) color presets | source-specific assumptions baked into interfaces; no stable plugin contract |
| **Modular UI** | every UI element (overlay, header, buttons, navigation, tiles, settings) individually swappable/rebuildable, up to a **completely replaced UI** — the reader engines stay core | UI as a monolithic Compose tree with hard-wired chrome blocks; no addressable slots → the community can replace nothing without a fork (`ui-modularity` below) |
| **Color filter** | Kaleido saturation/contrast before display, presets | filter only for one source / only covers instead of via the seam for all |

**Rule:** if a "minimal" solution of one of these goals walls it off (instead of merely not building it yet), it is **not** minimal — it is debt. The agnostic/extensible variant is almost always **the same size** (see `source-agnostic-integration.md`). YAGNI means "don't build it yet", not "make it impossible".

## Gos

- Put variability **behind** a seam (new source/engine/device = new impl, no core rework).
- Extract the shared part **before** the N-th variant (`shared-structure-before-variants.md`).
- Keep domain pure (no Android/network/source); concrete types only in the wiring layer.
- Generic, source-/device-neutral names in the domain model.
- Gate every animation via the device class (`animation-gating.md`).
- Offline-first: local progress (`dirty`) → sync queue.

## Nogos

- Concrete source/`*SourceProvider`/auth scheme in ViewModel/UI (`source-agnostic-integration.md`).
- Binary device assumption as an *end state* (see device classes below).
- Bake source-specific assumptions into the `MediaSource` interface (walls off plugins).
- Arbitrary plugin code with host rights / arbitrary plugin Compose UI (see plugins below).
- Hard-wire chrome (overlay/header/buttons/navigation/tiles/settings) into the Compose tree instead of behind addressable, swappable boundaries (`ui-modularity` below).
- Binding docs that present non-existent types as real (`docs-match-code`).
- "Make it agnostic/extensible later" as a justification for a walling-off shortcut.
- **Assuming the app would land on the Google Play Store without knowing the `QUERY_ALL_PACKAGES` trade-off.** The plugin host discovers installed plugin/pack APKs via `QUERY_ALL_PACKAGES`
  (deliberately 2026-06-11, keeps the plugin contract minimal). Play restricts the permission → the app
  is in this form **permanently Play-incompatible**. Distribution = GitHub releases / F-Droid-style
  (sideload), fitting the AGPL. Play would have to switch discovery to `<queries>` intent filters
  (changes the plugin manifest contract — a known, priced trade-off, not an accident).
  No code change needed; just don't accidentally "make it Play-compatible" without this decision.

## Device classes are not binary

The target spectrum is **mono E-Ink · color E-Ink (Boox Kaleido) · LCD phone/tablet**. These
separate on two **orthogonal** axes that a single `isEink` flag cannot carry:

| Class | Motion allowed | Accent color allowed |
|---|---|---|
| mono E-Ink | no | no |
| color E-Ink (Kaleido) | no | **no** (UI accent = black; cover color via color filter) |
| LCD phone/tablet | yes | yes |

> **User decision (2026-06-10, verified on a real Go Color 7):** the **E-Ink mode is monochrome in the
> UI accent** — even on Kaleido **black** (muted indigo looked wrong). `DisplayMode.EINK`
> sets `allowsAccentColor = false`, independent of `capabilities.canColor`. The **color of covers/pages**
> on Kaleido is still governed by the color filter (separate from the UI accent). The **model** keeps both
> orthogonal axes (no binary `isEink`): a future optional *color-E-Ink profile* could
> set `allowsAccentColor = true` — only today's E-Ink mode does not.

**Direction (target):** derive device behavior from a `DisplayBehavior` value object with separate
flags (`allowsMotion`, `allowsAccentColor`), fed from `EinkController.capabilities`
(today an existing but **unused** field) plus an optional user override. `LocalEinkMode`
stays as a thin derived bridge (`!allowsMotion`) so existing consumers stay untouched. **Nogo:** build new features so that they cement a binary `EINK/SMARTPHONE` as the end state — that blocks color E-Ink + the "on the tablet it may be pretty" requirement.
The "E-Ink design language" (`eink-design-language.md`) is mandatory on mono/color E-Ink, but on LCD
it is precisely **not** the goal — the theme must perspectively branch on the device class,
not only the animation.

> When a task touches "display mode" or device behavior: don't take the binary current state
> as given — the solution must at least be able to *accommodate* the three classes.

## Source classes — library servers vs. online aggregators (the multi-server lever)

The multi-server goal is not "support every e-reader server type" — sources fall into **two
fundamentally different classes**, and the difference matters for what seam A may assume. Bake
no assumption into `MediaSource` that holds only for one class (that re-introduces the very
coupling the seam removes).

**Class 1 — library servers (you own the files).** Komga, Kavita, and anything speaking OPDS
(Calibre Web/Content Server, Ubooquity, Stump, …). A work is a **finished file** (CBZ/CBR/PDF/EPUB)
you download; the offline-first model, the download manager and progress sync all rest on
"a work is a file". This is the class our invariants are built for.

> **The highest-leverage move is not another dedicated server type — it is a strong OPDS
> implementation.** A good OPDS client (esp. OPDS-PSE page streaming) implicitly covers Stump,
> Ubooquity, Calibre and many more with **one** codebase. That is exactly "sources are
> interchangeable" applied: spend effort on the common denominator, not on N bespoke clients.
> Add a native REST source (e.g. Kavita) **only** for things OPDS cannot express (per-book novel
> progress, reading lists, want-to-read) — and then as a plugin, not a core rewrite.

- **OPDS-PSE built (current, 2026-06-17):** `OpdsSource` now reads the OPDS Page Streaming Extension.
  A PSE entry (`pse:count` + `{pageNumber}` stream template, namespace
  `http://vaemendis.net/opds-pse/ns`) makes `pages()` return real `PageRef`s and `openPage()`
  stream a single page — the same paginated read path as Komga, **no whole-file download**.
  Without PSE (or for EPUB/PDF) `pages()` stays empty → the existing whole-file branch. Purely a
  source-internal change: **zero app/interface edits** — the reader's `pages().isEmpty()` branch
  picks streamed vs. whole-file automatically. The PSE stream template is cached per `remoteId`
  in `OpdsSource` (immutable URL templates, no staleness) so `openPage` is O(1) like Komga.
  Placeholder is **0-based per spec** (`pageNumber - 1`). Unit-tested (parser + MockWebServer).
  → `source-opds`, `source-extensibility.md` (recipe A/B).

**Class 2 — online aggregators (you do NOT own the files; you stream/scrape).** Suwayomi
(Tachidesk) and the like proxy external online sources via Mihon/Tachiyomi extensions. This class
**breaks the "a work is a file" semantics**: the catalog is dynamic (not your collection),
chapters load on demand (not a stored file), and the legal status per extension ranges from grey
to black. Suwayomi *can* present itself as OPDS or GraphQL, so it technically fits the seam — but
it brings streaming semantics that the file-based invariants do not.

> **Direction (target):** keep online aggregators **out of the core** — model them as an **isolated
> plugin (class 2)**, not a core `MediaSource`, so the clean file-based invariants (offline-first,
> download manager, progress sync) do not soften. They are the only way to reach online manga/webtoon
> catalogs (fits the Mihon ecosystem), but their on-demand/streaming nature and licensing risk must
> stay quarantined behind the plugin boundary. **Nogo:** wiring Suwayomi/streaming semantics into the
> core source path and thereby weakening "a work is a file" for every other source. License/legal
> implications are a separate open question (see roadmap brainstorm), distinct from the architecture.

Coverage with these two classes: comics/manga via Komga/Kavita/OPDS, novels via OPDS/Calibre/Kavita,
webtoons via the Komga/Kavita webtoon mode, and the online-aggregator world via Suwayomi-as-plugin.
A known gap the architecture cannot fix: closed official webtoon platforms (LINE Webtoon, …) ship no
open server standard — they fall under class-2 extensions or out of scope, not an architecture defect.

## Plugins — settled architecture decisions (reference, Phase 4)

**Update (2026-06-11): loader + first APK plugin are built** — decisions 1 and 3 described
below are now real, no longer just settled plan.

1. **Contract in its own module `plugin-api`** (pure JVM/Kotlin) — **current: built.** `plugin-api`
   (0.1.0, mavenLocal) contains `SourcePlugin`, `PluginMetadata`, `ConfigSchema`/`ConfigField`/
   `FieldType` (incl. `NUMBER` since ABI 4), `PluginAbi` (VERSION=4, MIN_SUPPORTED=1) and `ColorPresetSpec`. Does `api(project(":source-api"))`
   → re-exports the seam-A types. **Distribution (current, 2026-06-11): a single shaded
   `:plugin-sdk`** (`com.komgareader:plugin-sdk:0.1.0`, Shadow without relocation) bundles
   plugin-api+source-api+domain (only `com.komgareader.**`, no third-party libs, clean POM); plugins
   link only this one artifact `compileOnly`. The separate module publishes are gone.
2. **ABI gate as two integers** (`VERSION`, `MIN_SUPPORTED`), not semver strings. The plugin manifest
   names `abiVersion`; outside the range → "incompatible", never instantiated. New capability =
   new **optional** interface (like `ContainerSource`), additive, without an ABI bump.
   **Limit of the gate (current, 2026-06-22):** the integer gate does **not** detect **JVM signature breaks** — a
   plugin inside the range is instantiated and only crashes when a contract class was changed binary-
   incompatibly. That happened with `ConfigField` (ABI 3→4: new constructor parameters
   broke the 5-arg `<init>` that old source-plugin APKs were linked against → `NoSuchMethodError`). Two guardrails:
   (1) **keep the SDK binary-compatible** — new fields via explicit compat constructors/overloads, because
   raising `MIN_SUPPORTED` only locks out old plugins, it repairs no broken one; (2) `PluginHost.discoverPlugins`
   **isolates per plugin** (`runCatching`), so an incompatible one never masks all healthy ones.
3. **Package = separate APK**, discovered via `PackageManager` (metadata flag), loaded via
   `PathClassLoader(sourceDir, nativeLibDir, hostClassLoader)` (parent = host classloader, else
   `ClassCastException` from duplicate interface classes). The OS does signature/integrity/update/`.so`
   extraction — **no** `DexClassLoader` of downloaded `.dex` (security/Play policy). Module `plugin-host`
   — **current: built + E2E-verified (2026-06-11).** `PluginHost`, `AbiGate`, `DiscoveredPlugin`,
   `PluginManifestKeys`, `PluginSignature`, `PluginConfigHash` exist. **E2E hardenings:** the host needs
   `QUERY_ALL_PACKAGES` (package visibility from API 30); `PathClassLoader` instead of `createPackageContext` (the latter loads
   only the primary `classes.dex` for foreign packages → multidex entry class not found). **Trust decision
   (2026-06-11): TOFU signature pinning** — the trust gate is the cert-SHA-256 pin (confirmed by the
   user on first add, stored in `ServerConfig.extras["__sig"]`). No cert pin → no load.
4. **Identity:** `packageName` = the installable; `SourceId.of(name, PLUGIN, "$packageName/$configHash")`
   = the content namespace per source. Every DB row carries `sourceId` → uninstall falls back cleanly to
   `StubSource`, no schema change.
5. **The three types differ in weight:**
   - **(c) Color presets — current: data-only APK plugin built + E2E green (2026-06-11, P1):**
     `ColorPresetSpec` + `PluginAbi` in `plugin-api`; `ColorPresetImporter` in `data` clamps to
     `ColorProfile` constants. A preset plugin is a **data-only APK** (manifest metadata
     `COLOR_PRESETS`=asset name + `ABI_VERSION`, `assets/*.json` = list of `ColorPresetSpec`, **no
     code**). `PluginHost.discoverColorPresetPlugins()` reads the asset via `createPackageContext(pkg, 0)`
     (**flags 0 = resources only, no classloader/TOFU/multidex**), `parsePresetSpecs` (org.json) →
     `ColorPresetImporter.toProfileOrNull` → `color_profiles` (`builtIn=false`, `pluginPackage=pkg`,
     locked). Management in the **Plugins tab** (`PluginsScreen`/`PluginsViewModel`): ⚙ imports/removes
     presets, 🗑 uninstalls the APK (OS intent `ACTION_DELETE`), cleanup per re-scan on tab `onResume`
     (`planPluginPrune` → `deleteByPluginPackage`; an active pointer falls back to `OFF`). `color_profiles.pluginPackage`
     (nullable, migration 15→16). The **bespoke JSON file import UI is removed**.
     **Repo browser built + E2E green (slice P2, 2026-06-11):** the screen's `+` opens `RepoBrowserScreen`
     (pushed route). One official default repo (constant `PluginRepoDefaults.OFFICIAL_URL` + settings
     toggle, can be disabled) + user-added repo URLs (`plugin_repos`, migration 16→17). Each repo
     delivers a `repo.json` (`name` + list of {packageName,name,type,abiVersion,versionCode,apkUrl,**fingerprint**,
     plus optional **previewUrl/readmeUrl/license**}),
     loaded via `PluginRepoClient` (OkHttp), merged (dedup by highest versionCode), per entry
     `installState` (NOT_INSTALLED/INSTALLED/UPDATE_AVAILABLE) + ABI gate. Install = download APK →
     **verify cert-SHA-256 against the index `fingerprint`** (`PluginInstaller`, reuses `PluginSignature`) →
     only on match a `PackageInstaller` session (OS dialog). Mismatch = hard abort, file deleted, never
     installed. The pure parse/merge/version/fingerprint functions live in `:data` (unit-tested),
     `domain` stays network-free. **Plugin info modal built (current, 2026-06-13, font plugins P1):** every discovered
     repo row carries an ℹ button (left of the download) → `PluginInfoModal` (`app/ui/plugins`, `EinkInfoDialog` base)
     with header/license, optional preview image and **rendered README** (markdown via `multiplatform-markdown-renderer`
     0.28.0, coil2, E-Ink-anim host-gated; `description` fallback). For that, `RepoPluginEntry` now carries three
     **generic, optional** fields `previewUrl`/`readmeUrl`/`license` (apply to all plugin types, not only fonts;
     `PluginRepoClient.fetchText` loads the README, `resolveRepoUrl` resolves relative URLs). `license` is in P1 only
     **displayed** (allowlist/block = font plugins P2). **Target (later slice):** auto-refresh/update badge,
     plugin icons, signing of the index itself.
   - **(d) Panel models (ML) — current: data-only category + engine swap built (2026-06-14);
     configurable (2026-06-17):** via the generic data-only discovery came the 5th category
     `PluginCategory.PANEL_MODEL` (ABI bump `VERSION=2`→`3`→`4`). A PANEL_MODEL plugin ships a
     **binary ONNX model** as an asset (`DATA_CATEGORY=PANEL_MODEL`, `DATA_ASSET=<model>.onnx`,
     optional `DATA_CONFIG=config.json`). Comic panel detection runs via the external lib
     **comic-cutter** (0.4.0); `PanelSourceProvider` chooses geometric (default) or ML
     (`MlPanelSource`+ONNX when `useMlDetection` is on **and** a plugin is installed), reads `min_confidence`
     from `plugincfg:<pkg>:min_confidence` (default 0.55), degrades cleanly. `PanelRect.score`/
     `NormRect.score` passed through since 0.4.0. Details: seam B + seam-A panel-model item +
     "Generic data-plugin config" in `architecture-seams.md`.
   - **(a) Sources — current: first APK plugin built (Kavita, 2026-06-11):** `SourcePlugin` yields
     `BrowsableSource` impls → `PluginHost.sourceFor(...)` → `SourceRegistration` → `SourceManager`.
     The Kavita source (`plugin/komga-kavita-source/`, separate git repo, gitignored) is the first
     APK plugin (implements `BrowsableSource`+`SyncingSource`, links `plugin-api` as `compileOnly`).
     E2E against live Kavita still open (separate task).
   - **(b) UI views — risky, LAST, restricted:** **no** arbitrary Compose (compiler coupling,
     a crash tears the host down with it, host rights, E-Ink invariants not enforceable). Instead **declarative**:
     the plugin supplies a *description* (tap zones→action, panel strategy like the pure panel detector
     of the `comic-cutter` lib),
     the **host** renders it + controls refresh. Prerequisite: first extract the `Viewer` seam
     (`shared-structure-before-variants.md`), the UI plugin is then its 5th impl, not a parallel line.
## ui-modularity — the whole UI is swappable (target, direction — not yet built)

**The promise:** above the reader engines, **every** UI element should be individually swappable,
rebuildable or fully replaceable — up to a **completely community-built UI**. Not only readers as a plugin (`Viewer` seam, plugins (b) above), but the whole
*chrome* around them: overlays, header/top bar, action buttons, navigation/menubar, library tiles,
settings screens, dialog look. The goal is an architecture in which a "UI pack" can supply all these parts
without touching the core — the same seam principle as for sources and devices, only applied
to the presentation.

### Core stays, chrome becomes swappable

The dividing line is the central design decision of this goal:

| Layer | Examples | Status |
|---|---|---|
| **Core (stays)** | reader engines (paged/webtoon/comic/novel), the `Viewer` seam, `EinkContextController`/`EinkController` (seam B), the reading/sync path, the seam-A/B contracts | never replaceable by a UI plugin — they are the reading and E-Ink guarantee |
| **Chrome (swappable)** | overlays, header, buttons, navigation, tiles, settings, dialog frames, the theme | should sit behind addressable slots/regions, each individually replaceable; in sum = the whole UI |

The readers are **core because** they carry the render/refresh correctness (seam B, E-Ink invariants).
A community UI may reinvent the frame, but not the engine that puts the pixels on the E-Ink panel.

### Direction (how this is to be built once it's up)

- **Addressable UI slots instead of a monolith.** Chrome is decomposed so that every region (header,
  overlay, button bar, tile, settings block, …) has a **stable, named hook point**.
  A UI pack fills one, several or *all* slots. Default pack = the shipped Onyx-look UI;
  if a slot is missing in the community pack, it falls back cleanly to the default (analogous to `StubSource`).
- **Declarative, not arbitrary Compose code** — the same decision as plugins (b): no
  arbitrary plugin Compose with host rights (compiler coupling, a crash tears the host down,
  E-Ink invariants not enforceable). The pack supplies a **description** (slot→content,
  layout, tap zones→action, style tokens), the **host** renders and controls refresh. Thus the
  E-Ink invariants (`eink-design-language.md`, `animation-gating.md`) stay **enforced by the host**, no matter
  what the pack wants — motion/accent color keep being gated via the device class, not by the pack.
- **Own contract, frozen like the other seams.** The slot/theme contract belongs in a
  thin API module (candidate: next to `plugin-api`), not in `domain`/`app`. Keep it stable,
  extend additively (new slot = optional), so a pack doesn't break with every app version.
- **Theme first, layout later.** The cheapest, lowest-risk piece is the **theme/token pack**
  (colors, radius, border weight, icon set — purely declarative like color presets). The actual
  *rebuilding* of layout/slots is the heavy end and comes last — analogous to the plugin order
  (c)→(a)→(b).

### The three layers + the shell pack (the form-factor seam) — shell pack built (2026-06-12)

The modular UI is tiered into **three layers**, each its own seam with default + built-in variants:

| Layer | What it swaps | Selection trigger | Status |
|---|---|---|---|
| **Theme pack** (`UiPack`) | look: color/tokens/typography/shapes | device class (`DisplayBehavior`) | **built** (Mono/Kaleido/Lcd · **Aurora** = modern-mobile-LCD look, phase 1) |
| **Shell pack** (`AppShellState`/`DeclarativeShell`+`ShellDescriptor`) | **the whole layout skeleton**: nav location (bottom bar/side rail/drawer), arrangement, tree | **form factor** (screen size), orthogonal to the device class | **built** (L1: one descriptor-driven `DeclarativeShell` instead of two bespoke built-ins, 2026-06-12) |
| **Region slots** (`UiSlotPack`) | individual chrome regions that a shell pack places: header/homeHeader/overlay/tiles/settings/dialog — plus the full-screen detail scaffold `detail` and the whole reader scaffold `readerChrome` | chosen by the active shell pack | **six chrome regions + `detail` + `readerChrome` built** (header (with optional search capability `HeaderSearch`)+homeHeader+dialog+settings+tiles+overlay+detail+readerChrome; D1 complete: SeriesDetail+GroupBrowse+CollectionDetail; C1: whole `ReaderScaffold` behind `ReaderChromeSlot`, seam B/`Viewer` stays out) |

**Why the shell pack is the new topmost seam (user decision 2026-06-12):** region slots sit
*in* a fixed skeleton — they can restyle the bottom bar, but not turn it into a drawer/side rail. A real
**phone form factor** differs in the **skeleton itself** (nav elsewhere,
different arrangement, buttons in different places). Hence: a layer **above** the regions that owns the whole
layout tree. The **core** provides exactly **one capability surface** `AppShellState`; the
**shell pack** arranges it freely. Default shell = today's E-Ink/tablet bottom-bar layout (extracted from `HomeScreen`).
Phone shell = second built-in (drawer/different), proving the skeleton swap — exactly as
Mono/Kaleido/Lcd prove the theme swap. It is the **`homeHeader` pattern one level up**:
`DefaultHomeHeader(state)` → `DeclarativeShell(descriptor).Render(appShellState)`. Form factor (shell) and device class (theme)
stay **orthogonal axes** (consistent with "device classes are not binary"): a Boox = big
E-Ink → tablet shell + mono theme; a phone = small LCD → phone shell + LCD theme.

**Build path 1 now, 3 as the end form — and 1 grows cleanly into 3:** as with source plugins and the theme, there are
two contract forms, tiered from simple to heavy:

1. **In-tree Compose shell packs (preliminary stage):** the shell pack is a `@Composable (AppShellState) -> Unit`
   and arranges with full Compose freedom — like `DefaultHomeHeader`. The original two bespoke
   built-ins (default/phone shell) were exactly that.
3. **Declarative shell pack (in-tree since L1; external APK packs are L2):** the pack supplies **no**
   arbitrary Compose with host rights (crash/E-Ink invariants, the same rule as plugins (b)), but a
   **data descriptor** (nav style enum, which destination at which anchor, which region where).
   The host ships **one** `DeclarativeShell` — itself an approach-1 Compose built-in, parameterized per
   descriptor — and renders **the same** `AppShellState` pieces at the named places. **L1 (current, 2026-06-12)
   built exactly that in-tree:** `DeclarativeShell(ShellDescriptor)` replaces the two bespoke built-ins;
   `descriptorFor(formFactor)` supplies the descriptor, the registry drives the real app with it. **L2 (current,
   2026-06-12) closes the loop:** an **external** data-only UI-pack APK supplies the `ShellDescriptor`
   (`shell.navStyle`) externally (`ShellPackRegistry.forFormFactor(ff, override)`, override beats form factor) —
   the same renderer; only the ABI freeze for future **code** packs remains open.

**The 1→3 path is evolution, not a rewrite:** both forms consume the **same** `AppShellState`. Form 3
is only form 1 where the arrangement logic is driven by data instead of code; in-tree packs (1) are
the richer superset, external descriptor packs (3) the limited subset of the same surface. **The one
condition that carries this** (otherwise the evolution breaks): `AppShellState` must from the start be a **set
of named, host-built, individually renderable pieces** (`nav`, `content`, `header`, `status`, `search`,
`filter`, `actions`, `overlay` …) with a **finite arrangement vocabulary** (nav style enum, anchor positions) —
**never** an opaque "here's a content lambda, do something" blob. Opaque = a descriptor could never rebuild it.
This condition is **no extra work**: it is the same "new UI, same core logic" discipline as with
`homeHeader` (`menu`/`actions` are host-built fields, the pack only places them), only applied
at **design time** — which also automatically keeps the in-tree Compose packs descriptor-expressible.

### The path to full modularity — what is still missing (as of 2026-06-12)

The **end goal is the *whole* UI modular** (a completely community-built UI). What
is built so far are **first seams**, not a finished state — the shell pack covers only the
**home skeleton**. All points below remain **open until the complete UI is modular**:

**Built (as of 2026-06-12):**
- Theme pack (`UiPack`, look by device class) · **six chrome region slots** **header** + **homeHeader**
  + **dialog** (the one Onyx dialog `EinkModal` behind `DialogSlot`/`DialogState`) + **settings**
  (the settings skeleton behind `SettingsSlot`/`SettingsState`) + **tiles**
  (the series tile `SeriesTile` behind `TilesSlot`/`TileState`, in library + groups) + **overlay**
  (the toggleable reader chrome menu bar behind `OverlaySlot`/`ReaderOverlayState`) · the seventh
  region **detail** (the full-screen detail scaffold behind `DetailSlot`/`DetailScaffoldState`, in **all three**
  detail routes `SeriesDetail` + `GroupBrowse` + `CollectionDetail` — sub-project **D1 complete**, D1.1
  brought CollectionDetail in and extended the `header` region with an optional search capability
  `HeaderSearch`) · the eighth region **readerChrome** (the **whole reader scaffold** `ReaderScaffold`
  behind `ReaderChromeSlot`/`ReaderScaffoldState` — sub-project **C1**; the reader engines + the
  `Viewer` seam (seam B) stay core/outside, the surface only carries the derived
  `chromeVisible`/`onToggleChrome`, not the `Viewer`; **extended 2026-06-15 with the optional
  `bottomSheet` capability** — host-owned swipe-/peek-/scrim mechanics, reader-supplied content,
  sole consumer the novel reader with typography+TOC as two tabs instead of two modals) · **shell pack** for the home skeleton
  (`AppShellState`/`DeclarativeShell`+`ShellDescriptor`, form factor; L1: one descriptor-driven
  `DeclarativeShell` instead of two bespoke built-ins) · **icon pack infra** (`I1`): `AppIcons.*`
  delegates via `ActiveIconPack`/`IconKey` to the active icon pack (default = `DefaultIconPack`,
  today's Lucide map) — one pack replaces glyphs app-wide without call-site changes (`app/ui/icons/IconPack.kt`).
  Deliberately **process-global** instead of `CompositionLocal`, because `AppIcons.*` is also
  read outside composition (data-class fields/default args). Own seam, separate from the theme `UiPack`.

**Still open for "complete UI modular":**
- The chrome region slot series (six) + the `detail` region (D1 complete: all three detail routes
  modular) + the `readerChrome` region (C1: whole `ReaderScaffold` scaffold) are built. `nav` is
  **not** a region slot — the nav skeleton belongs to the shell pack. **A1** (`:ui-api` module) **and A1b**
  (reader chrome **declarative**: `ReaderTapZones` descriptor instead of bespoke `tapModifier`) are **built**
  (current, 2026-06-12). A separate `member` tiles region (collection member tile) remains later YAGNI.
- **Other full-screen routes:** the detail **scaffold** is swappable via `detail` for **all three**
  detail routes (`SeriesDetail` + `GroupBrowse` + `CollectionDetail`, D1 complete). But it is only the
  *scaffold* — the *hero/grid arrangement in the body* (and CollectionDetail's `MemberTile`) remains screen ownership
  until the later `DetailShell` stage (hero/grid as arrangeable pieces, master-detail on tablet).
- **Reader chrome modular:** the reader **engines** stay core (render/refresh/E-Ink guarantee, seam B);
  the *chrome* **scaffold** around them (overlay, chrome buttons, `ReaderScaffold`) is swappable via the
  `readerChrome` region (C1) **and since A1b declarative** (tap zones as `ReaderTapZones` data descriptor
  instead of opaque `tapModifier`; geometry host-owned, action per zone as data; comic opt-out via `null`). The
  external UI plugin form (plugins (b)) hangs off this declarative form with L1/L2 (enum actions + loader).
- **Icon pack external (current, L2, 2026-06-12):** the icon stack infra (I1) sits in module `:ui-api` (A1,
  `com.komgareader.ui.icons` — `IconKey`/`IconPack`/`DefaultIconPack`/`ActiveIconPack`/`AppIcons`/
  `LucideIcons`, the `tools/icons` generator writes there); the **external icon pack as an installable
  pack** is **built with L2** — the `icons` section of a data-only UI-pack APK (category `UI_PACK`)
  remaps IconKey→IconKey **among the existing glyphs** (`UiPackSpec.toIconPack` → `ActiveIconPack.current`
  via `LaunchedEffect` in `MainActivity`). **I1 limit documented:** process-global, not recompose-reactive
  — at app start with a persisted pack it applies before the first composition; a **live** switched
  pack only applies after recompose (tab switch) resp. restart. Runtime SVG import remains YAGNI.
  `IconKey`/`IconPack` are frozen together with the ui-api code ABI freeze (future code packs) — not part
  of L2 (data packs don't link ui-api).
- **`:ui-api` module (current, A1, 2026-06-12):** the slot/shell/theme/icon **contract** lies **built** in
  its own module `:ui-api` (`com.komgareader.ui.*`, android-library Compose, DAG `domain → ui-api → app`) —
  the UI counterpart to `source-api`. It carries the capability surfaces, slot typealiases, pack interfaces,
  pure resolver types, CompositionLocals **and** the decoupled built-ins (theme packs, icon stack); the
  **coupled default renderers** (Onyx look at app i18n/components: `DefaultSlots`/`DefaultHeader`/
  `DeclarativeShell`/`ShellPackRegistry`/`buildSettingsSections`, `Theme.kt` host) stay in `:app`.
  **Not frozen yet** (no ABI gate): the freezing + the `api()` re-export (like
  `plugin-api`→`source-api`) comes with the pack loader (L1/L2).
- **`DeclarativeShell` (current, L1, 2026-06-12):** the descriptor-driven shell is **built in-tree** —
  `DeclarativeShell(ShellDescriptor)` (`:app`) interprets the Compose-free `ShellDescriptor`
  (`:ui-api`, `navStyle: ShellNavStyle{BOTTOM_BAR,DRAWER}`) and drives the real app via
  `descriptorFor(formFactor)`.
- **External pack loader (current, L2, 2026-06-12 — capstone):** "the community **installs** a UI" is
  **built as a data-only UI pack** — a separate APK (category `UI_PACK`, ABI gate `VERSION=2`, repo
  browser + fingerprint install like source/preset plugins) delivers a **declarative JSON descriptor**
  `ui_pack.json` with three optional sections (subset packs, missing → host default): `shell.navStyle`
  (overrides the form-factor default — `ShellPackRegistry.forFormFactor(ff, override)`, override beats
  form factor), `icons` (IconKey remap, see above) and `theme` (in L2 only `accent` hex + `cornerRadius` →
  `KomgaReaderTheme(tokenOverride)`; **since phase 2 (2026-06-13) the full look as data** —
  `light`/`dark` × 8 roles + typography/elevation → `toUiPackOrNull` replaces the device-class pack host-gated, see theme-pack seam).
  **Strictly declarative** (no plugin Compose, no host-privilege crash);
  the pure path stays pure (`UiPackSpec` domain primitives, `parseUiPackSpec` data), the Compose translation
  lies only in `:app` (`UiPackApply.kt`). **E-Ink host-enforced:** the **accent override** applies ONLY when
  `LocalDisplayBehavior.allowsAccentColor` (mono E-Ink ignores it → stays black); corner radius/shell/icons
  always. The active selection persists like LANGUAGE (`active_ui_pack`, no migration), picker "UI pack" in the
  appearance, plugins tab filter `UI_PACKS`, sample `plugin/komga-ui-pack-sample/`. **Only the
  additive target remains:** the **ui-api code ABI freeze** (needed only for future **code** UI packs —
  data packs don't link ui-api) and **external per-slot packs** (header/overlay/… individually). Until then all
  code packs are built-ins in the app module; the external **data** pack loader is built.
- **Shell pack leftovers:** form-factor user override (current, S0.1: `ShellLayoutMode{AUTO,COMPACT,EXPANDED}`,
  settings picker, `resolveFormFactor`) · `DrawerShell` selection color on host mono tokens (current, S0.3) ·
  compact header polish (S0.2 — verify empirically, only fix if really broken) · form-factor user override
  stays orthogonal to `displayMode`.

**Order remains "theme first, layout later, loader last"** (analogous to the plugin order
(c)→(a)→(b)) and **lowest-risk piece first**. Every further UI task builds toward this goal
(chrome as standalone, swappable-against-an-alternative composables), instead of walling it off.

### What that already means today (even before any plugin exists)

Even without the plugin mechanism, **every UI task from now on builds toward this modularity**, instead
of walling it off (otherwise it becomes exactly the debt from the goals table):

- Build chrome blocks as **standalone, parameterized composables** with a clear boundary — not
  as inline blocks wired deep inside the screen. Whoever builds a header/an overlay/a button bar
  builds it so that it could be *swapped* against an alternative.
- Centralize shared scaffolds before the N-th variant appears (`shared-structure-before-variants.md`)
  — `ReaderScaffold`/`BaseDialog` are the seeds of exactly this slot idea.
- Pull style **via theme tokens** (`Theme.kt`), never hardcoded colors/dimensions — a theme pack
  then replaces tokens, not call sites.
> **docs-match-code (as of 2026-06-09, branches `feat/ui-platform-skins` / `feat/source-agnostic-integration`):**
> The **theme pack seam is built** — `UiPack` (`app/ui/theme/UiPack.kt`) is the in-tree contract
> "full look of a device class" (color scheme light+dark · `DesignTokens` · shapes · typography); three
> built-ins `MonoEinkPack`/`KaleidoPack`/`LcdPack`, selected via `packFor(behavior)` resp. the
> `UiPackRegistry`, applied in the host `KomgaReaderTheme`. The colors are thereby **device-class-aware**
> (LCD full indigo scheme, Kaleido muted, mono B/W), no longer globally mono. That is the
> "theme first" piece. **Aurora (current, 2026-06-12, phase 1):** fourth built-in `AuroraPack` (`:ui-api`) — a
> distinctive **modern mobile look** (Slate/Deeper-Grey + Cobalt `#3D5AFE`, dark+light, SoftShapes, tuned
> system typography); `packFor(LCD)→AuroraPack` (`LcdPack` stays fallback). On top, in smartphone mode the floating
> pill nav `ShellNavStyle.FLOATING_NAV` (`FloatingNavShell`, host-enforced via `auroraShellOverride`) + the
> card tile `AuroraSeriesTile` (`tiles` slot). Emulator-verified; E-Ink untouched. **Phase 2 (current,
> 2026-06-13) — built:** the declarative `ui_pack.json` `theme` now carries the **full look as data**
> (`light`/`dark` × 8 color roles + `cornerRadius`/`elevation`/`typography`). `ThemeSpec` (domain) →
> `parseUiPackSpec` (data) → `toUiPackOrNull` (app, runtime `UiPack`) → `KomgaReaderTheme` replaces the
> device-class pack **host-gated** (`allowsAccentColor`; mono E-Ink ignores colors). External
> **Aurora data APK** (distribution repo, `type:ui_pack`) reproduces the in-tree look 1:1 (1→3 proof,
> emulator-verified). Old flat accent/cornerRadius packs stay valid (`tokenOverride`). Docs:
> `docs/ui-packs/README.md`. Design/plan: `docs/superpowers/specs|plans/2026-06-12-modern-mobile-ui-pack-aurora*`,
> `2026-06-12-ui-pack-declarative-theme-phase2-design.md`, `2026-06-13-ui-pack-declarative-theme-phase2.md`.
> **The layout slot seam — all six regions built (series complete):**
> - **Region `header` (current, 2026-06-09; search capability 2026-06-12, D1.1):** `app/ui/slots/UiSlots.kt` carries
>   `HeaderSlot` (now `@Composable (state: HeaderState) -> Unit`), the surface
>   `HeaderState(title, onBack?, actions, search: HeaderSearch?)` + the optional `HeaderSearch`, the
>   search-capable `DefaultHeader`, `UiSlotPack(header)`, the pure resolver `UiSlots.resolve` (missing slot →
>   `DefaultSlots`, never `null`, analogous to `StubSource`) and `LocalResolvedSlots` (in the host `KomgaReaderTheme`).
>   Backward compatible: resolved property `headerSlot` + compat extension `ResolvedSlots.header(title, onBack,
>   actions)` → the search-less call sites (`SubPageScaffold`, `SettingsRoute`, `HeaderSlotPreview`) render
>   `LocalResolvedSlots.current.header(...)` **textually unchanged** (only an extension import). Swap proof:
>   `HeaderSlotPreview.kt` (`@Preview` centered alternative header + search state, debug/preview only,
>   **no** user setting).
> - **Region `homeHeader` (current, 2026-06-12):** second built slot region. Contract: `HomeHeaderSlot`
>   (typealias `@Composable (state: HomeHeaderState) -> Unit`). Capability-surface principle: **"new UI,
>   same core logic"** — the host (core) builds `HomeHeaderState` (status · `title` (tab title, drawer mode) ·
>   `HomeHeaderSearch` · optional `HomeHeaderFilter` · menu overlay · `actions: @Composable RowScope.() -> Unit`) and owns all
>   logic; a pack **arranges** the capabilities, never reimplements them. `DefaultHomeHeader`
>   (`app/ui/home/HomeHeader.kt`) is the shipped Onyx layout. `HomeScreen` builds the surface per tab
>   and calls `LocalResolvedSlots.current.homeHeader(state)`. The former **"HomeScreen exception"** (not
>   swappable via `LocalResolvedSlots`, direct `TopAppBar` call) is thereby **lifted** — `HomeScreen`
>   is fully integrated into the slot seam. Swap proof:
>   `app/src/debug/kotlin/com/komgareader/app/ui/home/HomeHeaderSlotPreview.kt`
>   (`AlternativeHomeHeader`: status on top, actions below — debug/preview only, **no** user setting).
>   Motion/accent stay **host-enforced** (`LocalDisplayBehavior`/`LocalDesignTokens`/`LocalEinkMode`) —
>   a slot supplies only content/structure.
> - **Region `dialog` (current, 2026-06-12):** third built slot region. Contract: `DialogSlot`
>   (typealias `@Composable (state: DialogState) -> Unit`). The capability surface `DialogState`
>   (`app/ui/components/EinkModal.kt`) mirrors the `EinkModal` parameters 1:1; `EinkModal(...)` is a
>   thin host wrapper that calls `LocalResolvedSlots.current.dialog(state)` — **none** of the ~9 call sites
>   changes. `DefaultDialog` is the verbatim extracted Onyx renderer; the pure layout detail
>   `modifier` (no call site sets it) is removed without replacement. Swap proof:
>   `app/src/debug/kotlin/com/komgareader/app/ui/components/DialogSlotPreview.kt`. `EinkInfoDialog`/
>   scroll helpers stay untouched.
> - **Region `settings` (current, 2026-06-12):** fourth built slot region. Contract: `SettingsSlot`
>   (typealias `@Composable (state: SettingsState) -> Unit`). Minimal capability surface `SettingsState`
>   (`app/ui/settings/SettingsScreen.kt`): the host-built `SettingsSection`s + the search `query`.
>   The pack arranges the sections (sidebar master-detail/accordion/flat) and owns the
>   navigation state itself (`selectedId`/`openId` deliberately live *in* the layout impl, not in the
>   surface — a flat pack has no "active section") — it never re-renders the section contents.
>   `SettingsScreen(query, modifier, viewModel)` is a thin host wrapper that
>   calls `LocalResolvedSlots.current.settings(state)` in `Box(modifier)` (the `modifier` stays —
>   `SettingsRoute` passes the route padding through); **both** call sites unchanged. `DefaultSettings` is
>   the verbatim extracted Onyx renderer (private helpers `SettingsMasterDetail`/`SettingsSidebar`/
>   `SettingsAccordion` unchanged). Swap proof:
>   `app/src/debug/kotlin/com/komgareader/app/ui/settings/SettingsSlotPreview.kt` (`AlternativeSettings`:
>   flat single scroll list). `SettingsSections.kt`/`SettingsViewModel`/the section contents untouched.
> - **Region `tiles` (current, 2026-06-12):** fifth built slot region. Contract: `TilesSlot`
>   (typealias `@Composable (state: TileState, modifier: Modifier) -> Unit`). Capability surface `TileState`
>   (`app/ui/components/SeriesTile.kt`): work + local status + navigation callbacks. The slot swaps the
>   **single series tile, not the grid** (grid/column count stays screen ownership); the `modifier`
>   is here the second slot parameter (grid item layout). `SeriesTile(...)` is a thin host wrapper that
>   calls `LocalResolvedSlots.current.tiles(TileState(...), modifier)` — **both** call sites unchanged
>   (`LibraryScreen`, `GroupBrowseRoute`). **Prior DRY step** (`shared-structure-before-variants`):
>   the ~95% clone `GroupSeriesCover` in `GroupBrowseRoute` was previously replaced by `SeriesTile` (`onLongClick = {}`),
>   otherwise a tiles pack would only hit the library. `DefaultSeriesTile` is the verbatim extracted
>   Onyx renderer; cover loading + E-Ink filter (`FilteredAsyncImage`, `crossfade(false)`) stay
>   host-enforced. Swap proof: `app/src/debug/kotlin/com/komgareader/app/ui/components/TileSlotPreview.kt`
>   (`AlternativeTile`: title above the cover). Other tile types (`ChapterTile`/`CollageTile`/`MemberTile`)
>   untouched. `UiSlotPack(header, homeHeader, dialog, settings, tiles)` ·
>   `ResolvedSlots(header, homeHeader, dialog, settings, tiles)`.
> - **Region `overlay` (current, 2026-06-12):** sixth chrome slot region.
>   Contract: `OverlaySlot` (typealias `@Composable BoxScope.(state: ReaderOverlayState) -> Unit`,
>   `BoxScope` extension because of `align(TopCenter)`). Slotifies the toggleable reader chrome menu bar
>   (`ReaderChromeOverlay` → replaced by `DefaultReaderOverlay`). Capability surface `ReaderOverlayState`
>   (`app/ui/reader/ReaderChrome.kt`: `title` + `onBack`/`onHome`/`onSettings` + reader-specific `actions`).
>   **No `visible` flag in the surface:** visibility (chromeVisible) + E-Ink scrim (`readerOverlayScrim`)
>   host-enforced — `ReaderScaffold` renders only in `if (chromeVisible)` (Compose pitfall: BoxScope receiver
>   made explicit via `with(this) { overlay(state) }`). Reader engines/`Viewer` untouched; the whole surrounding scaffold (tap zones/footer/scaffold) is built with C1 (`readerChrome` region). Swap proof:
>   `app/src/debug/kotlin/com/komgareader/app/ui/reader/OverlaySlotPreview.kt`
>   (`AlternativeReaderOverlay`: shortcuts left, title centered).
> - **Region `detail` (current, 2026-06-12, sub-project D1 + D1.1):** seventh slot region — the **full-screen detail scaffold**
>   (not a chrome piece, but the shared scaffold that the detail routes compose via the `header` slot).
>   Contract: `DetailSlot` (typealias `@Composable (state: DetailScaffoldState) -> Unit`). Capability surface
>   `DetailScaffoldState` (`app/ui/detail/DetailScaffold.kt`: `title` + `onBack` + header `actions` + optional
>   header `search: HeaderSearch?` (D1.1) + optional `snackbarHost` + host-built `content: @Composable
>   (PaddingValues) -> Unit`). `DefaultDetailScaffold` = verbatim extracted `Scaffold` + header slot
>   (via `headerSlot(HeaderState(…, search))`) + snackbar. Switched: **all three** detail routes
>   `SeriesDetailScreen` + `GroupBrowseRoute` + (D1.1) `CollectionDetailScreen`; body/hero/grid/`MemberTile`/VMs
>   unchanged. Swap proof: `app/src/debug/kotlin/com/komgareader/app/ui/detail/DetailSlotPreview.kt`
>   (`AlternativeDetailScaffold`: slim own title bar instead of header slot, without scaffold/snackbar/actions).
>   `UiSlotPack(header, homeHeader, dialog, settings, tiles, overlay, detail)` · `ResolvedSlots(headerSlot, …, detail)`.
> - **Region `readerChrome` (current, 2026-06-12, sub-project C1):** eighth slot region — the **whole reader scaffold**
>   (`ReaderScaffold`: fullscreen background, tap zones, hints, status footer, `persistentBars`, start hint and the
>   already slotified `overlay`). Contract: `ReaderChromeSlot` (typealias `@Composable (state: ReaderScaffoldState)
>   -> Unit`). Capability surface `ReaderScaffoldState` (`app/ui/reader/ReaderScaffold.kt`): `chromeVisible` +
>   `onToggleChrome` + `title` + `onBack`/`onHome`/`onSettings` + `onPrev`/`onNext` + `background` + reader-specific
>   `actions` + `tapZones` (declarative, A1b — `ReaderTapZones`, replaces the old opaque `tapModifier`) + `footer` +
>   `persistentBars` + `showTapZoneHints` + host-built `content`. **The decisive
>   cut:** the surface does **NOT** carry the `Viewer` (seam B) — `ReaderScaffold` used it only for
>   `chromeVisible`/`toggleChrome` (grep-verified: no `refreshScheduler`/`navigateTo`/`onPageSettled` in the
>   scaffold), so the derived `chromeVisible: Boolean` + `onToggleChrome: () -> Unit` are carried instead of the `Viewer`.
>   `ReaderScaffold(chrome, …)` stays a thin host wrapper (collectAsState + build surface +
>   `LocalResolvedSlots.current.readerChrome(state)`); **the five reader call sites unchanged**.
>   `DefaultReaderScaffold` = verbatim extracted Onyx renderer (inner overlay call stays via the
>   `overlay` region). E-Ink scrim + animation gating host-enforced; reader engines/`Viewer.kt`/
>   `ReaderChrome.kt` helpers untouched. Swap proof: `app/src/debug/kotlin/com/komgareader/app/ui/reader/ReaderChromeSlotPreview.kt`
>   (`AlternativeReaderChrome`: status footer on top instead of bottom, tap hints/start hint omitted).
>   `UiSlotPack(header, homeHeader, dialog, settings, tiles, overlay, detail, readerChrome)` ·
>   `ResolvedSlots(headerSlot, …, detail, readerChrome)`.
> - **Header search capability (current, 2026-06-12, D1.1):** `HeaderSlot` is now `@Composable (HeaderState) -> Unit`;
>   `HeaderState(title, onBack?, actions, search: HeaderSearch?)` (`UiSlots.kt`) carries the optional search capability
>   `HeaderSearch` (title↔search field). `DefaultHeader` is the search-capable default renderer. Backward compatible via
>   `ResolvedSlots.headerSlot` (resolved property) + the compat extension `ResolvedSlots.header(title, onBack, actions)`
>   — search-less call sites textually unchanged.
> **Shell pack layer built (current, 2026-06-12):** `app/ui/shell/` carries the capability surface
> `AppShellState` (named pieces: `destinations` as nav data + `ShellDestination{icon,label,
> header:HomeHeaderState?,content}`), the contract `ShellPack`, the pure `formFactorFor(widthDp)` +
> `ShellPackRegistry.forFormFactor`. **L1 (current, 2026-06-12): one descriptor-driven
> `DeclarativeShell(ShellDescriptor)`** instead of two bespoke built-ins — `:ui-api` carries the Compose-free
> `ShellDescriptor(navStyle: ShellNavStyle{BOTTOM_BAR,DRAWER})` + `descriptorFor(formFactor)`; `:app`
> the `DeclarativeShell`, which switches the two verbatim skeletons (`BottomBarShell`/`DrawerShell`,
> compact: drawer nav, E-Ink-gated) per descriptor; the registry returns `DeclarativeShell(descriptorFor(ff))`.
> `HomeScreen` is the host (`HomeShellHost`):
> builds the surface, resolves by `screenWidthDp`, calls `pack.Render`. NavHost/reader untouched
> (`MainActivity` route graph, reader = sibling route). Emulator-verified (expanded→bottom bar,
> compact→drawer). **Form factor now user-overridable (current, S0.1):** `resolveFormFactor(ShellLayoutMode,
> widthDp)` pure+tested, settings picker (Auto/Compact/Wide), orthogonal to `displayMode`. Drawer accent
> token-driven since S0.3. Details: `architecture-seams.md` (shell pack seam). **External pack loader built
> (current, L2, 2026-06-12):** a data-only UI-pack APK (category `UI_PACK`, JSON descriptor) supplies
> `shell.navStyle`/`icons`/`theme` externally and thereby beats the form-factor default (`ShellPackRegistry.
> forFormFactor(ff, override)`); E-Ink accent gate host-enforced. **Still target:** the ui-api code ABI freeze
> + external code/per-slot packs (data packs don't link ui-api), compact header polish (S0.2). **The region slot series
> is complete** (all six chrome regions + `detail` + `readerChrome` built; `UiSlotPack` carries
> `header` + `homeHeader` + `dialog` + `settings` + `tiles` + `overlay` + `detail` + `readerChrome`; `nav` is
> shell-pack business, not a region slot). **`:ui-api` module built (current, A1, 2026-06-12):** the slot/shell/
> theme/icon **contract** + the decoupled built-ins (theme packs, icon stack) now lie in module
> `:ui-api` (`com.komgareader.ui.*`, DAG `domain → ui-api → app`), the coupled default renderers stay
> in `:app`; `UiSlots.resolve` is 2-arg + `LocalResolvedSlots` error default, the host feeds via
> app `resolveSlots`/`DefaultSlots.resolved`. **Reader chrome declarative built (current, A1b, 2026-06-12):**
> `ReaderTapZones` (sealed, `HorizontalThirds` + pure `dispatch`, `:ui-api`) replaces the opaque `tapModifier`;
> geometry host-owned, action per zone as data, comic opt-out via `null`. Also target: the **ABI freezing** of the
> `ui-api` contract (incl. the enum action form of the tap zones) — needed only for future external **code** packs;
> the external **data** pack loader (data-only UI pack) is **built** with L2. Whoever builds further here
> updates this current state and `architecture-seams.md` in the same commit and claims no
> type as real that `grep` doesn't find.

## docs-match-code

Binding rules/specs describe **target and current separately** and never present a
non-existent type as real. Whoever builds or reworks a seam/component updates the
affected rule **in the same commit** to the new current state. When reading a rule
that claims a type: verify it via `grep` before building (`architecture-seams.md` carried
`Viewer`/`RefreshScheduler` as real for a long time although they never existed — that costs every
reader a verification round and misleads the careless).

## See also

Umbrella over `architecture-seams.md` (the two seams), `source-agnostic-integration.md`
(integration side of seam A), `shared-structure-before-variants.md` (the opposite direction),
`eink-design-language.md` + `animation-gating.md` (device side). Belongs to
[[project-komga-eink-reader]].
