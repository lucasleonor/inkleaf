# Plan: Unified UI + 3 platform skins (eink/smartphone/tablet) as token packs

Status: 2026-06-09 · Branch `feat/ui-platform-skins` · Worktree `.claude/worktrees/ui-platform-skins`

## Goal

A **unified, modern (2026), professional** UI at Kindle/KOReader level and better —
coherent across **three device classes**: mono E-Ink · colour E-Ink (Kaleido) · LCD phone/tablet. It lays
the foundation for the **modular UI** (`big-picture-and-goals.md` → ui-modularity): platform looks
as swappable skins, later as a complete UI plugin.

## Strategic guardrails (decided with user 2026-06-09)

1. **No 3 separate UI trees.** ONE host UI; platforms = **token packs** behind it. Otherwise the
   reader core gets duplicated 3× (Seam B violated), E-Ink invariants re-enforced per tree → drift.
   Core (reader engines, `Viewer` seam, `RefreshScheduler`, reading/sync path) is **never** a pack.
2. **"Skin now, UX later".** Now: 1 layout + token packs (coherent). Prepare the slot seam so that
   **divergent layout UX** (phone = bottom-sheets/gesture-nav/material-rich; E-Ink = button-driven,
   flat) can be retrofitted later as a layout pack **without a core rewrite**.
3. **Do NOT freeze the ABI now.** Build skins in-tree as packs, structured so they can later be pulled out
   as a complete UI plugin. **No** `ui-api` module freeze before 3 real clients
   (= the 3 platform packs) have been built against the contract. The contract is *extracted* from them,
   not invented upfront.
4. **"Other E-Ink displays" is Seam B, not the UI seam.** The theme is already `capabilities`-driven
   (not Onyx-hardcoded). Better non-Onyx support = new `EinkController` impls + non-Onyx
   capability detection — **separate** track, do not mix into this refactor.

## Current state (verified via grep, not docs)

- **2-axis model** (`allowsMotion`/`allowsAccentColor`, `domain/model/DisplayBehavior.kt`) wired all the
  way to `MainActivity` — **but `allowsAccentColor` has 0 UI consumers**, `Theme.kt` globally mono,
  **no accent token**. `LocalDisplayBehavior` never read in the UI, only `LocalEinkMode` (=`!allowsMotion`).
- Both axes cleanly separate all 3 classes: mono=`(!motion,!accent)` · kaleido=`(!motion,accent)` ·
  lcd=`(motion,accent)`. (The combo `(motion,!accent)` is pointless → fallback mono.)
- **Reader chrome is strong** (`ReaderScaffold`+`Viewer`, 5 slots ~6.5/10). **Rest monolith** (~3/10):
  no `SeriesTile`, TopAppBar duplicated per screen, tabs as local state, **no slot outside the reader**.

## Phases (risk cheap→expensive)

### P0 — Make the axis live & decompose the monoliths (foundation, no plugin)
- **P0.1 Token seam:** `DesignTokens` (accent, shadow flag, …) + `LocalDesignTokens`, derived in
  `KomgaReaderTheme` from `LocalDisplayBehavior` (`designTokensFor`). First consumer:
  `EinkBottomBar` accent bar reads `LocalDesignTokens.current.accent` instead of hardcoded `onSurface`.
  *Initially monochrome* (plumbing, 0 visual change, green build) — afterwards the accent **value**
  is a 1-line token change.
- **P0.2 Pick the accent identity** (design fork with user): LCD accent (emulator-verifiable),
  Kaleido accent muted (real HW verification mandatory), mono stays black/white.
- **P0.3 Monoliths → components:** extract `SeriesTile`, `StandardTopAppBar`, `SettingsPageScaffold`
  (`shared-structure-before-variants.md`). Only this makes non-reader chrome slot-capable.

### P1 — Token-pack seam (declarative, plugin-type-(c)-analog, lowest risk)
- Grow `DesignTokens` into a full skin contract (colors incl. accent/secondary, radius, border weight,
  typo weights, motion/shadow policy, icon stroke). 3 built-in packs: `MonoEinkPack`/`KaleidoPack`/
  `LcdPack` (×light/dark). Host picks the pack from the device class. **Smartphone pack** brings animation+shadow+color,
  E-Ink packs flat+static — all over the *same* host UI.

### P2 — Slot/region seam for chrome (the heavy end)
- Named, addressable slots (header/overlay/tiles/nav/settings/dialog). Host renders + enforces
  E-Ink invariants (motion/accent stay host-gated, never pack-gated). Missing slot → default pack
  (like `StubSource`). This is where a community UI pack hooks in; here divergent phone UX becomes a layout pack.

### P3 — Extract `ui-api` module + pack loader (phase 4, with the plugin architecture)
- Extract the contract from the 3 proven packs, freeze it (ABI as 2 integers like the plugin plan),
  load a separate APK pack via `PackageManager`. **Only once P1/P2 have proven the contract.**

## Invariants (hold throughout)
- E-Ink invariants **host-enforced**, never pack-delegated (`eink-design-language.md`, `animation-gating.md`).
- Motion via `allowsMotion`/`LocalEinkMode`, color via `allowsAccentColor` — separate, never coupled.
- Reader engines = core, never replaceable. Tokens via theme, never hardcoded. Visible text via i18n DE+EN.
- test-driven where pure (`designTokensFor`, mappers); E2E/emulator screenshot per visible feature.
