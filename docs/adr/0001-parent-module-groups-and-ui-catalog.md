# Group sibling modules under parent directories and introduce a generic UI element catalog

**Date:** 2026-12-27
**Status:** Accepted
**Supersedes:** none
**Related:** `docs/superpowers/plans/2026-12-27-reader-type-split.md` (issues #71–#73)

## Context

All Gradle modules sat flat at the repo root (`source-*`, `render-core`, `render-crengine`,
`eink-onyx`, `ui-api`, `plugin-*`, …), hiding the two seams (sources, render/eink) and making
it unclear where a new source/renderer/device/plugin belongs. UI elements had no generic
layer: screens made EInk-vs-Smartphone decisions at call sites and every dialog was a bespoke
copy. Contracts for sources live in their own `sources/api` because plugins implement them;
render/eink contracts stay in `:domain` (domain itself references them — extracting them would
create a Gradle cycle, and `plugin-sdk` already bundles `:domain`).

## Options Considered

### Option A: parent groups + new ui/catalog (chosen)
`sources/{api,komga,opds,local}`, `render/{mupdf,crengine}`, `eink/onyx`, `ui/{api,catalog}`,
`plugins/{api,sdk,host}`; Gradle paths `:group:name`; parents are doc-only containers with
README + docs/; every leaf gets README + `.claude/` rules. New generic UI elements live in
`:ui:catalog` as public generic composable + `internal` per-platform impls (Kotlin
`internal` is module-scoped, so interface and EInk/Smartphone impls share the module).
**Verdict:** chosen — encodes the seam structure in the directory layout, gives plugins a
clear home, and lets UI elements own the EInk/Smartphone branch.

### Option B: keep flat layout, only add ui-catalog
**Verdict:** rejected — the flat layout was the original problem; adding one module doesn't fix discoverability of the seams.

### Option C: put the catalog inside ui-api
**Verdict:** rejected — `internal` visibility is per Gradle module; inside `ui-api` the platform impls would be visible to every consumer, defeating the hiding.

### Option D: extract render/api + eink/api for plugin symmetry with sources/api
**Verdict:** rejected — `domain` imports `domain.eink`/`domain.render` types (SettingsRepository, DisplayBehavior), so extraction creates a `domain → render/api → render/mupdf → domain` cycle; and `plugin-sdk` already bundles `:domain`, so plugins can compile against the contracts without new modules. Revisit only if a renderer/eink plugin ships.

### Option E: themes/icons into ui/catalog
**Verdict:** rejected — they are swappable packs (IconPack/ThemePack via LocalResolvedSlots), not UI-type-branching elements; they must stay public. If ui/api grows, split into ui/theme + ui/icons leaves instead.

## Decision

We will group sibling modules under parent directories (`sources/`, `render/`, `eink/`,
`ui/`, `plugins/`) with doc-only parents and documented leaves (README + `.claude/` per
module), rename `render-core` → `render/mupdf`, and create `:ui:catalog` for generic UI
elements: one public generic element per primitive, `internal` interface + EInk/Smartphone
implementations in separate files of the same module, specialized wrappers next to their
consumers. Seam contracts stay in `:domain`; `sources/api` remains the plugin-facing
source contract.

```mermaid
flowchart BT
    domain[":domain"] --> uiapi[":ui:api"]
    uiapi --> uicat[":ui:catalog"]
    domain --> data[":data"]
    domain --> sapi[":sources:api"]
    sapi --> skomga[":sources:komga"]
    sapi --> sopds[":sources:opds"]
    sapi --> slocal[":sources:local"]
    domain --> rmupdf[":render:mupdf"]
    domain --> rcr[":render:crengine"]
    domain --> eonyx[":eink:onyx"]
    domain --> papi[":plugins:api"]
    papi --> psdk[":plugins:sdk"]
    papi --> phost[":plugins:host"]
    sapi --> phost
    uicat --> app[":app"]
    uiapi --> app
    data --> app
    skomga --> app
    sopds --> app
    slocal --> app
    rmupdf --> app
    rcr --> app
    eonyx --> app
    phost --> app
```

## Consequences

**Positive:** seam structure is visible in the repo tree; new sources/devices/renderers have
an obvious home; UI elements own the EInk/Smartphone decision; per-module docs and agent
rules.
**Negative / accepted risks:** large one-time `git mv` churn; all `project(":...")`
references must be updated atomically or the build breaks; `internal` hiding depends on
keeping platform impls in the same Gradle module.
**Follow-ups created:** issues #71 (restructure + catalog, T0–T2), #72 (reader rework,
T3–T10), #73 (plugin render/eink loading, T11).
