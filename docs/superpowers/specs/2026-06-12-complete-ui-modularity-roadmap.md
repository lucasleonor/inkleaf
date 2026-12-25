# Complete UI modularity — program roadmap (decomposition)

**State:** 2026-06-12 · **Status:** Roadmap (decomposition into sub-projects) · **Phase:** ui-modularity

## Purpose

The end goal is the **entire surface modular** (a completely community-built UI). That is
**not a single plan**, but a **program of independent sub-projects**, each its own
spec→plan→build round (project convention). This document **decomposes and orders** them — it builds nothing.

**Already built (starting point):** Theme pack (`UiPack`, look by device class) · Region slots
**header** + **homeHeader** · **Shell pack** for the home skeleton (`AppShellState`/`DefaultShell`/
`PhoneShell`, form factor). See `big-picture-and-goals.md` → ui-modularity.

## Fixed program decisions (2026-06-12)

- **Detail routes = region-slot-composed, NOT own shell packs** (fork A=a). They have **no
  tab nav** (only header+content+back) → no skeleton to swap, only regions. **Extendable:** if
  a route becomes structurally too inflexible, it gets a `DetailShell` pack *later* — the host-built
  pieces (header/content) are then pack-arranged, **no throwaway** (additive seam).
- **External APK pack loader last** (fork B=a): fully planned, but built **as the last phase** —
  it depends on everything (`ui-api` frozen + stable descriptor).
- **Extract the `ui-api` module late:** only once the in-tree contracts are stabilized by R+D+C
  (no premature-freeze churn).
- **Order: lowest-risk piece first** ("theme first, layout after that, loader last").

## Common recipe (every sub-project the same)

Every region/shell follows the [[komga-plugins]] recipe (pillar 3) — that is why every sub-project is **small
and patterned**: (1) capability surface of **named pieces** (data vs. host-built composable —
pure-presentation-over-data as data, logic-bound as composable); (2) **host owns the logic**,
the pack only arranges; (3) in-tree slot with **guaranteed default** (pack piece missing → default, never
`null`); (4) **E-Ink invariants host-enforced** (motion/accent never in the pack); (5) **swap proof**
(built-in alternative or debug preview). Binding: `architecture-seams.md`, `eink-design-language.md`,
`animation-gating.md`, `shared-structure-before-variants.md`.

## Sub-projects (decomposition)

### Phase R — the 4 remaining region slots (lowest-risk piece first)

Each slot is isolated, small, proves one region. `UiSlotPack`/`ResolvedSlots`/`DefaultSlots` are extended
additively by one optional field each.

- **R1 — `dialog` slot (`BaseDialog`).** The one dialog frame (sticky header/footer, scrolling body)
  behind a `dialog` region. Isolated, low risk. Swap proof: debug-preview alternative.
  *Dependency:* none. **First sub-project.**
- **R2 — `settings` slot.** The settings screen structure (side tabs + grouped rows) as a surface
  behind a `settings` region. Medium (has structure). *Dependency:* none.
- **R3 — `tiles` slot.** The tile/list rendering (`SeriesTile`/`TileViewMode`) behind a `tiles`
  region. Medium; used across (library **and** detail routes) → before D. *Dependency:* none.
- **R4 — `overlay` slot.** Chrome overlays (loading/empty state, transient hints) behind an
  `overlay` region. Couples lightly to the reader chrome → after R1–R3, before C. *Dependency:* none.

### Phase D — other full-screen routes modular (region-composed)

- **D1 — SeriesDetail/GroupBrowse/CollectionDetail.** Already use the `header` slot; their **body** becomes
  slot-composed (tiles from R3 + a slim detail `content` arrangement). **Region slot, no
  shell pack** (decision above); extendable to `DetailShell` if ever needed.
  *Dependency:* R3 (tiles).

### Phase C — reader chrome modular (engines stay core)

- **C1 — Reader chrome regions.** `ReaderScaffold`/overlay/chrome buttons/tap zones behind slots; the
  **declarative UI plugin form** (plugins (b): tap-zone→action description, the host renders + drives
  refresh). Largest/riskiest UI piece. **Reader engines untouched** (seam B, render/refresh/E-Ink
  guarantee). *Dependency:* R4 (overlay) + the existing `Viewer` seam.

### Phase A — `ui-api` module (freeze contracts)

- **A1 — `ui-api` module extraction.** Slot/shell/theme contracts (`UiSlotPack`/`ShellPack`/
  `AppShellState`/`UiPack`/`HomeHeaderState`/…) from `app/ui/...` into a thin, **additively stable**
  module (candidate next to `plugin-api`). Cross-cutting refactor, behavior-preserving.
  *Dependency:* R+D+C (contracts stable).

### Phase L — external pack loader (the real "community installs a UI") — last

- **L1 — `DeclarativeShell` + descriptor (in-tree).** **One** host `DeclarativeShell` that arranges
  `AppShellState`/slots from a **data descriptor** (nav-style enum, anchors) — proves the declarative form
  in-tree (approach 3 over the same surface). *Dependency:* A1.
- **L2 — external APK pack loader.** Separate APK, ABI gate, TOFU pinning (reuse the model from `plugin-host`
  ), discovery, install — the actually loadable UI pack. *Dependency:* A1 + L1.

### S0 — shell pack leftovers (small, parallel/anytime)

Form-factor user override · compact-header polish · PhoneShell drawer selection color on host mono tokens.
Low-prio, attachable to an early R round.

## Build sequence (dependency/risk ordered)

```
R1 dialog → R2 settings → R3 tiles → R4 overlay   (region slots, each isolated)
                                  └→ D1 detail routes (needs R3)
                                       R4 └→ C1 reader chrome (needs R4 + Viewer seam)
                                                 └→ A1 freeze ui-api (contracts stable)
                                                       └→ L1 DeclarativeShell
                                                             └→ L2 external APK loader
S0 shell leftovers — parallel, anytime (low-prio)
```

Each node = its own spec→plan→build round. After each, the app is runnable + one piece more modular.

## References

`big-picture-and-goals.md` (ui-modularity, "path to complete modularity"), `architecture-seams.md`
(region-slot + shell-pack seam), [[komga-plugins]] skill (capability recipe), `shared-structure-before-
variants.md`. Models: `2026-06-12-modular-home-header` (region slot) + `2026-06-12-modular-ui-shell-pack`
(shell pack).
