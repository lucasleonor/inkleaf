---
name: komga-plugins
description: Use when building or extending plugins (source/preset/UI), designing the plugin/UI-pack/shell-pack ABI, or making ANY subsystem pluggable in the Komga-Reader. Bundles the plugin philosophy, how a plugin is built, and the recipe for a new pluggable subsystem (capability surface, "new UI, same core logic").
---

# Plugin domain: philosophy, plugin building, pluggable subsystem

This skill is the entry point as soon as something in the Komga reader is to become **pluggable** —
a new source, a color preset, a UI pack, or a previously monolithic subsystem that you want to cut
in a swappable way. It records the **philosophy**, shows **how a plugin is built**, and gives the
**recipe** for making a subsystem pluggable.

It **duplicates no rules** — it points to the authoritative rules and to the current state
of the loader. Read the referenced rules before building; they are binding, this skill
is their application-oriented bundle.

---

## Pillar 1 — Plugin philosophy

The app's promise: **source- and device-agnostic, with user-installable plugins,
and a modular UI.** That only holds if all variability lies **behind the two seams**
(seam A = sources, seam B = render/E-Ink — see [[architecture-seams]]) or behind a
cleanly cut capability contract. The guiding principles:

### Core stays — chrome + capabilities become swappable

| Layer | Examples | Pluggable? |
|---|---|---|
| **Core (stays)** | reader engines (paged/webtoon/comic/novel), the `Viewer` seam, reading/sync/refresh path, seam A/B contracts | never replaceable — they carry render and E-Ink correctness |
| **Capabilities/chrome (swappable)** | sources, color presets, UI slots (header/overlay/tiles/…), theme/token packs | behind addressable, named contracts; default = bundled pack |

A plugin/pack may reinvent the **frame**, never the **engine** that puts pixels on the E-Ink panel.
Source of the philosophy: [[big-picture-and-goals]] (plugins section + ui-modularity).

### "New UI, same core logic"

The core idea of every capability plugin: the pack **arranges/restyles** a capability set built by the
host — it **never re-implements the logic**. A UI pack does not build search/sync/filter itself; it receives
them as named capabilities and only decides on arrangement and appearance. This keeps the core logic in
*one* place (host) and avoids duplicating it per pack.

### Declarative instead of arbitrary Compose code

UI plugins deliver **no** arbitrary Compose with host rights (compiler coupling, one crash
takes the host down, E-Ink invariants not enforceable). Instead the pack delivers a
**description** (slot→content, tap zone→action, style token) that the **host renders and controls
the refresh for**. This keeps the E-Ink invariants (motion/accent color gated via the device
class) **host-enforced**, no matter what the pack wants — see [[eink-design-language]] and
[[animation-gating]].

### ABI gate = two ints, extend additively

The compatibility contract is `PluginAbi` (`VERSION`, `MIN_SUPPORTED`) — **two integers**,
no semver strings. The plugin manifest declares its `ABI_VERSION`; outside the range →
"incompatible", never instantiated (`AbiGate`). **New capability = new optional interface**
(additive), no ABI bump that breaks old plugins.

### The three plugin types + order

| Type | What | Risk | Order |
|---|---|---|---|
| **(c) Color preset** | data-only APK (no code), delivers a `ColorPresetSpec` list as an asset | minimal | **first** |
| **(a) Source** | `SourcePlugin` → `BrowsableSource` (+ optionally `SyncingSource`) | medium (code loads) | **then** |
| **(b) UI/capability** | declarative pack fills slots/capability surfaces | high | **last** |

Order **from lowest to highest risk** (preset → source → UI). "Theme first,
layout after" applies analogously within UI modularity.

### Security: TOFU signature pinning

Trust-on-First-Use: the trust gate is the **cert SHA-256 pin**, confirmed by the
user on first add (`PluginSignature`). A code plugin is only instantiated if the current
package signature matches the pin (`PluginHost.sourceFor` with `expectedSignature`). Repo installs
additionally verify against the index `fingerprint` before the `PackageInstaller` session
(`PluginInstaller`) — mismatch = hard abort, never installed. Only the
OS-installed APK is loaded via `PathClassLoader`, **no** `DexClassLoader` of downloaded `.dex`.

### Distribution: `plugin-sdk` as the only `compileOnly` artifact

External plugins link **exactly one** artifact `compileOnly`: the shaded `:plugin-sdk`
(`com.komgareader:plugin-sdk:0.1.0`) — it bundles plugin-api + source-api + domain (only
`com.komgareader.**`, no third-party libs). The contract classes must **not** be bundled into the
plugin APK (otherwise `ClassCastException` from duplicate interface classes).

---

## Pillar 2 — How a plugin is built

**Current state (built + E2E green):** loader, source plugin (Kavita), color-preset plugin,
repo browser with APK install. Details: [[plugin-host-kavita]].

### Common (every plugin type)

1. **Separate APK** (own git repo, gitignored in the main repo). Links `:plugin-sdk`
   `compileOnly`.
2. **Manifest metadata** declares the identity (`PluginManifestKeys`): code plugins declare
   `ENTRY_CLASS` + `ABI_VERSION`; preset plugins declare `COLOR_PRESETS` (asset name) + `ABI_VERSION`.
3. **Discovery** is done by the host: `PluginHost.discoverPlugins()` (code plugins) resp.
   `PluginHost.discoverColorPresetPlugins()` (presets). Prerequisite: `QUERY_ALL_PACKAGES`
   in the app manifest (package visibility from API 30).
4. **Signature/fingerprint**: locally added plugins via TOFU pin (`PluginSignature`);
   repo installs via index `fingerprint` (`PluginInstaller`, `fingerprintMatches`).

### Type (a) — Source (reference: Kavita)

- Class implements `SourcePlugin` (`metadata`, `configSchema()`, `create(config)`).
  `create` returns a `BrowsableSource` (+ `SyncingSource`, if the server can sync progress).
- Config fields via `ConfigSchema`/`ConfigField`/`FieldType` (TEXT/SECRET/URL/BOOL) — the host
  generically renders the `PluginConfigForm` from them.
- Loaded via `PluginHost.sourceFor(pkg, entry, expectedSignature, config)` → `SourceRegistration`
  (`SourceKind.PLUGIN` branch) → `SourceManager`. Follow seam-A integration:
  [[source-agnostic-integration]], [[source-extensibility]] (recipe B).

### Type (c) — Color preset (reference: Kindle preset)

- **No code**: the APK only carries `assets/*.json` (list of `ColorPresetSpec`) + manifest metadata.
- Host reads via `createPackageContext(pkg, 0)` (**flags 0 = resources only, no classloader/
  TOFU/multidex**), `parsePresetSpecs` → `ColorPresetImporter` clamps to `ColorProfile` limits.
  Domain rule: [[komga-eink-color-filter]].

### Distribution via repo

- The repo delivers `repo.json` (`name` + entries with `packageName`/`type`/`abiVersion`/`versionCode`/
  `apkUrl`/`fingerprint`). `:data` parses it, unit-tested (`parseRepoIndex`, `mergeRepoEntries`
  by highest `versionCode`, `fingerprintMatches`). `PluginRepoClient` (OkHttp) downloads; official
  default repo = `PluginRepoDefaults.OFFICIAL_URL` (+ settings toggle, can be disabled). `domain` stays network-free.

---

## Pillar 3 — Recipe: making a new subsystem pluggable

If a previously hard-wired subsystem (e.g. a UI area) is to become swappable, in **this order** —
analogous to the seam-A recipe in [[source-extensibility]]:

1. **Define the capability contract.** A **named set of data + callbacks**
   (a `data class` with capabilities + actions), **no** arbitrary code. That is the
   *capability surface*: what the subsystem can do, without *how* it looks.
   **Overlays/menus are host-built `@Composable` fields of the surface** (e.g. a `menu` field),
   which the pack only **places** — never invented by the slot itself, otherwise the menu/filter logic
   leaks into the pack.
2. **The host owns the logic.** The host (core) **builds** the surface — it holds state, sync,
   filter, I/O. The plugin/pack receives the finished surface, never the mechanics.
   A surface field may also be a **host-built `@Composable`** (status, menu, actions),
   not just plain data — as long as the **host** builds it and the pack only **places/arranges** it.
   That remains "host owns logic": built in the core, positioned in the pack.
3. **In-tree slot with a default.** A named, addressable hook point with a
   **guaranteed default**: if the pack piece is missing, it falls back cleanly to the default —
   **never `null`**, analogous to `StubSource` for sources. (Model: the `header` region in `UiSlots`.)
4. **Cut ABI-compatible, E-Ink host-enforced.** Keep the contract additive (new capability =
   optional field) so a pack doesn't break with every app version. **E-Ink invariants
   (motion/accent) stay with the host** — never part of the surface, never pack-controllable.
5. **Pack/plugin arranges/delivers.** The pack arranges/restyles the surface — it **never implements
   the logic** ("new UI, same core logic"). **Shared UI mechanics (e.g. anchor measurement via
   `onGloballyPositioned`, or the host-expected bar frame) live once, parameterized, in the
   default layout**; per variant only data/callbacks flow into the surface — not the
   mechanics ([[shared-structure-before-variants]]). **Scoped-lambda gotcha:** scope-bound fields
   (`@Composable RowScope.() -> Unit`) are invoked by the slot with an explicit receiver (`state.actions(this)`
   from a `Row`), never just `state.actions()`.

> **Litmus test:** Does the subsystem work unchanged when the slot stays empty (default),
> and can a pack completely rearrange it without duplicating a single line of core logic? If not,
> the cut is wrong — the logic is leaking into the slot.

**Reference implementations (built + E2E green, 2026-06-12), from small to whole:**

1. **Region slot — `modular-home-header`:** the whole home header as a `HomeHeaderState` capability
   surface behind a `HomeHeaderSlot` (second UI slot region after `header`). Code:
   `app/ui/home/HomeHeader.kt` (surface + `DefaultHomeHeader`), `app/ui/slots/UiSlots.kt`
   (`homeHeader` region), `app/ui/home/HomeScreen.kt` (host builds the surface per tab), swap proof
   `app/src/debug/.../HomeHeaderSlotPreview.kt`.
2. **Shell pack — the whole layout skeleton (recipe applied one level up):** the complete
   home frame as an `AppShellState` capability surface behind the `ShellPack` contract. Code:
   `app/ui/shell/` (`AppShellState`/`ShellDestination`, `ShellPack`, `formFactorFor`/`ShellPackRegistry`,
   `DefaultShell` = bottom bar + `PhoneShell` = drawer); host = `HomeScreen` (`HomeShellHost`).
   Selection by **form factor** (`screenWidthDp`), orthogonal to the device class. Emulator swap proven
   (expanded→Default, compact→Phone drawer). Spec/plan: `2026-06-12-modular-ui-shell-pack*`.
   **The most important sharpening of this build (steps 1+2 of the recipe):** *pure-presentation-over-data*
   pieces go in as **data**, **not** as a host-built composable — when the **widget choice
   itself** is the variability (nav: bottom bar ⟷ drawer, the pack builds it from `destinations` data).
   Logic-bound pieces (content/header) stay host-built. Rule of thumb: *Does the piece
   carry core logic? → host-built composable, pack places it. Is it pure layout over data, and is
   precisely the layout what varies? → data, pack builds the widget.* Both remain expressible
   via descriptors (1→3 path, see [[big-picture-and-goals]] → ui-modularity).

Both validated against this recipe (all 5 steps + litmus test; the insights above come from these builds).

---

## References

Belongs to [[project-komga-eink-reader]]. Binding rules: [[architecture-seams]] (the two
seams + loader state), [[source-extensibility]] (seam-A recipe, model for the capability recipe),
[[source-agnostic-integration]] (seam-A integration), [[big-picture-and-goals]] (plugin philosophy
+ ui-modularity), [[shared-structure-before-variants]] (shared before the N-th variant).
Loader state: [[plugin-host-kavita]].
