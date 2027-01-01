---
name: komga-eink-ui-polish
description: Use at the START of any UI/visual task in the Komga-Reader app (Jetpack Compose, Onyx Boox Go Color 7 Gen2). Entry point + index for the Komga UI — the device-native "Onyx-look" design language, the three device classes (mono E-Ink / colour E-Ink Kaleido / LCD) on two orthogonal axes (motion ⟂ accent colour), component catalogue, tokens, Lucide/AppIcons, settings architecture, anti-patterns. Routes to the domain skills (viewer-type, guided-comic, colour-filter), to frontend-design for LCD craft, and to android-development / chrisbanes-skills for Kotlin/Compose design patterns and code conventions (E-Ink invariants override them). Building or refactoring a screen, component, dialog, theme, indicator, list, reader chrome — start here.
---

# Komga UI — Design Philosophy & Index

Entry point for **every** UI task in this project's `app/`. It carries the design language
("Onyx Boox look") **and** the device-class discipline, and points to the focused domain
skills. Load it first, then the matching sub-skill.

> Design language extracted from the **stock firmware of the Onyx Boox Go Color 7 Gen2**. Goal: the app
> feels **native to the device** — flat, maximum contrast, depth via borders instead of shadows,
> no motion on E-Ink. Onyx icon assets are proprietary; we match their visual language with
> **Lucide icons** (E-Ink-tuned to a 2.5px stroke), copying no assets.

> **Companion skill for LCD craft:** For the creative implementation on **non-E-Ink** (LCD phone/tablet,
> where motion + color are allowed), additionally load `frontend-design`. This skill provides **rules
> & building blocks + the E-Ink invariants**; `frontend-design` provides the **design quality** for the
> motion/color path. They do not contradict each other — the E-Ink design language is mandatory on mono/color
> E-Ink, and on LCD deliberately **not** the goal.

## The backbone: three device classes, two orthogonal axes

The target device is **not binary**. "E-Ink vs. smartphone" conflates two *independent* axes
that belong apart (see `big-picture-and-goals.md` → "Device classes are not binary"):

| Class | `allowsMotion` | `allowsAccentColor` | UI consequence |
|---|---|---|---|
| mono E-Ink | **false** | **false** | no motion, monochrome (black/white accent) |
| Color E-Ink (Kaleido) | **false** | **false** | no motion, **UI accent black** (cover color via color filter, separate) |
| LCD phone/tablet | **true** | **true** | motion + color allowed (this is where `frontend-design` shines) |

> **User decision (verified on a real Go Color 7):** in E-Ink mode the UI accent is
> **monochrome — black even on Kaleido** (`DisplayMode.EINK` sets `allowsAccentColor = false`,
> regardless of `canColor`). The color of **covers/pages** is handled by the color filter, not the accent.
> The model keeps both axes (no binary `isEink`); only E-Ink mode selects black.

**Source of truth (as-built, wired):** `DisplayBehavior(allowsMotion, allowsAccentColor)`
(`domain/model/DisplayBehavior.kt`), derived via `displayBehaviorFor(mode, capabilities)` in
`MainActivity`, passed into the UI as **`LocalDisplayBehavior.current`**
(`app/ui/components/LoadingIndicator.kt`). `LocalEinkMode` is the **derived thin bridge**
`!allowsMotion` — it stays for existing animation gates but is **not** the place for *new*
mode-sensitive behavior.

**The per-element rule:** Every UI piece answers **both** axes separately:
- **Motion?** → `LocalDisplayBehavior.current.allowsMotion` (resp. `LocalEinkMode` = `!allowsMotion`
  for existing gates). See `animation-gating.md` — every animation has a motion-free path.
- **Color/accent?** → `LocalDisplayBehavior.current.allowsAccentColor`. Accent color **only** behind
  this gate, **never** unconditional, **never** tied to `allowsMotion`/`LocalEinkMode` (that is the
  *motion* axis). Today the **E-Ink mode sets `allowsAccentColor = false`** → UI accent black
  (Kaleido too); accent color only in smartphone mode.

> **Target/actual honesty (docs-match-code):** The `allowsAccentColor` axis is wired, **but**
> `Theme.kt` is monochrome today (`primary = Black`/`White`) — there is **still no accent color token**
> and therefore **no** consumer of `allowsAccentColor`. In practice, every class therefore renders
> monochrome today. Whoever builds the **first** color-sensitive element: create a **central muted
> accent token** in `Theme.kt`, read it **exclusively** behind `allowsAccentColor`, verify on real
> Kaleido hardware ("looks fine on LCD" is not enough — Kaleido dampens saturation) and update this
> paragraph in the same commit.

## Index — where things belong

| You are building / need… | → Skill / rule |
|---|---|
| Selecting the reader/viewer **mode** (PAGED/WEBTOON/COMIC/NOVEL), `readingDirection` | **`komga-viewer-type-resolution`** |
| Guided comic reader (panel zoom, PanelDetector, tap zones) | **`komga-guided-comic-reader`** |
| Color filter for covers/pages (Kaleido saturation/contrast, `ColorProfile`) | **`komga-eink-color-filter`** |
| LCD craft (motion + color allowed) — creative quality | **`frontend-design`** |
| Kotlin/Compose **design patterns** (slot API, state hoisting, state-holder/UI split, modifier convention, flow/event modeling, recomposition perf, stability) | **`chrisbanes-skills:*`** — *E-Ink invariants override them* (see below) |
| Android **architecture & naming/file conventions** (route/screen split, `UiState` as sealed interface, repo pattern, offline-first) | **`android-development`** — *E-Ink invariants override them* (see below) |
| Gating animations (every motion needs an E-Ink path) | rule `animation-gating.md` |
| Binding short version of the design language (spec) | rule `eink-design-language.md` |
| Why not binary (device classes, goals, no-gos) | rule `big-picture-and-goals.md` |
| Building chrome/UI elements swappable (modular UI, community looks) | rule `big-picture-and-goals.md` → "Modular UI"/`ui-modularity` |

The device-class discipline (above) applies in **all** sub-skills. **Modular UI goal:** every
chrome element (overlay/header/buttons/navigation/tiles/settings) belongs behind an addressable,
swappable boundary — never hard-wired into the Compose tree (otherwise the community can't
replace anything without a fork). Keep this in mind while building.

## Android/Compose craftsmanship: source skills — E-Ink overrides them

Two external skill families carry general Kotlin/Compose craftsmanship. Load them for **design patterns
and code/naming conventions** — **not** for look or behavior. Look/motion/color/icons/dialogs
are dictated **exclusively** by this skill + the project rules.

- **`android-development`** — architecture & file/naming conventions (route/screen split,
  `UiState` as sealed interface, `onAction`/explicit callbacks, repo interface + `OfflineFirst` impl,
  `toModel`/`toEntity` mappers, `stateIn(WhileSubscribed(5_000))`). It is **NowInAndroid/Material-3-oriented** —
  adopt the structure, **never** the Material look.
- **`chrisbanes-skills:*`** — the canonical reference for **individual** Compose patterns. Load the
  matching sub-skill specifically: `compose-slot-api-pattern`, `compose-state-hoisting`,
  `compose-state-holder-ui-split`, `compose-modifier-and-layout-style`, `kotlin-flow-state-event-modeling`,
  `compose-state-authoring`, `compose-recomposition-performance`, `compose-stability-diagnostics`,
  `kotlin-types-value-class`, `compose-side-effects`, `compose-animations`.

> **REQUIRED — the E-Ink/project invariants override every recommendation of these skills.** These skills know
> neither E-Ink nor the two seams nor the device-class discipline. Where their advice collides with anything in **this**
> skill or the `.claude/rules/*`, the **E-Ink/project side wins — always.** Following the letter
> of an external pattern while breaking an invariant is a bug, not a "best practice".

**Collisions where the E-Ink/project side wins (close the gap):**

| External advice | What applies here instead |
|---|---|
| `compose-animations` shows `AnimatedVisibility`/`animate*AsState` as the default | **Every** motion gated via `allowsMotion`/`LocalEinkMode`, motion-free path mandatory (`animation-gating.md`). Default = **no** motion. |
| Material 3 components (`AlertDialog`, `Checkbox`, `Button`, `OutlinedTextField`, `ListItem`) as building blocks | **Never raw.** Grep first, use the shared `Eink*` component (replacement table below). Dialog = `EinkModal`. |
| Material icons / `Icons.*` in examples | **Only** `AppIcons.<purpose>` (Lucide). Material icons are removed from the deps. |
| `dynamicColor`/Material `primary` accent, colored indicators | UI accent only behind `allowsAccentColor`; E-Ink mode (mono **+** Kaleido) = black. Never tie to `allowsMotion`. |
| `isSystemInDarkTheme()`/device boolean as behavior gate | Behavior from `LocalDisplayBehavior` (two axes), **never** a binary `isEink`/boolean (no-go, `big-picture-and-goals.md`). |
| Material default `FontWeight.Normal`, disabled gray | Central `EinkTypography` (body 500 / labels 600); disabled text explicitly `onSurface` (E-Ink readability). |
| Multi-module split `feature:api/impl`, `core:*` from NowInAndroid | Komga has **its own** module split (`domain`/`source-api`/`ui-api`/`app`/…) + the two seams. **Do not** restructure to NiA — `architecture-seams.md` is authoritative. |

**Conventions we adopt (design pattern + language/naming convention):**

| Convention (source) | Rule for new components/VMs here |
|---|---|
| **Slot API instead of primitive flooding** (`compose-slot-api-pattern`) | Content varies per caller → `@Composable () -> Unit` slots, **no** `title: String, …icon: ImageVector?, showX: Boolean`-style accumulation. Aligns with the slot seam (`UiSlotPack`/capability surfaces) — apply to **new** components. |
| **State-holder/UI split** (`compose-state-holder-ui-split`) | `XRoute(viewModel)` collects state/effects + wires → `XScreen(state, onAbc, modifier)` is pure (only state + callbacks), previewable. Matches the `*Route.kt`/`Viewer` patterns — continue like this. |
| **`modifier` parameter convention** (`compose-modifier-and-layout-style`) | Layout composable gets `modifier: Modifier = Modifier`, **named exactly like that**, **after** required params, **before** content lambdas, applied to the root. No hard `.fillMaxWidth()` on the root. Modifier chain as **one** fluent expression. |
| **UiState as sealed interface** (`android-development`) | `sealed interface XUiState { data object Loading; data class Success(...); data class Error(...) }` instead of loose booleans/nullables. |
| **Flow/event modeling** (`kotlin-flow-state-event-modeling`) | State: `StateFlow` via `stateIn(WhileSubscribed(5_000))`, **no** sentinel values (phasing). One-shot events (navigation/snackbar): `Channel(BUFFERED).receiveAsFlow()`, **not** `SharedFlow`. |
| **collectAsStateWithLifecycle** (`compose-state-holder-ui-split`) | In `*Route` composables use `collectAsStateWithLifecycle()` instead of `collectAsState()`. |
| **Stability/value class** (`kotlin-types-value-class`, `compose-stability-diagnostics`) | At recomposition hotspots: `@JvmInline value class` for ID wrappers, check stable parameter types (compiler report) — **before** "optimizing" a motion (there is none on E-Ink anyway). |

The naming convention remains project-wide: components `Eink*`/semantic purpose, icons `AppIcons.<purpose>`,
view split `*Route`/`*Screen`, sub-skill patterns **within** these boundaries — never against them.

## Token source (single source of truth)

| Token | Value | Usage |
|-------|------|-----------|
| `outline` (colorScheme) | black / inverted white | **strong** borders: modals, active elements |
| `outlineVariant` (colorScheme) | `#777777` / `#8A8A8A` | **hairline** for tiles/cards/dividers (medium gray — visible on E-Ink) |
| Radius small/medium/large | 6 / 8 / 12 dp | standard Compose `Shapes` |
| `EinkTokens.tileRadius` | 10 dp | settings tiles, quick-action tiles |
| `EinkTokens.hairline` | 1.5 dp | card/tile/row borders (thinner becomes invisible on E-Ink) |
| `EinkTokens.strongBorder` | 2 dp | modal border (always black) |
| `EinkTokens.screenPadding` | 16 dp | screen padding |
| `EinkTokens.sectionGap` | 16 dp | between sections |
| `EinkTokens.tileGap` | 8 dp | in the tile grid |
| Icon size | 24 dp standard, 28 dp bottom nav, 20 dp inline | |

Hairline (`outlineVariant`) for calm surfaces (tiles, list rows), **black** `outline` only for
emphasis and **always** for modals. **Accent/color token: see the target/actual note above** — none today.

## Component catalog (`ui/components/`)

> **Search first, never build raw (mandatory).** Before you build a chrome piece (search field, top bar,
> tile, list row, dialog, toggle, choice), **grep first** for an existing `Eink*`/shared component and use the **same**
> one as the rest of the app — never a raw Material control, never a one-off next to an existing pattern.
> If one is missing, add it **in `ui/components/`** (don't duplicate locally). Happened in practice:
> a raw search field / own top bar was built although `EinkSearchBar` + the `HomeScreen` `TopAppBar`
> existed → "looks different from the rest of the app".

| Instead of (raw/Material) | use (shared) |
|---|---|
| `OutlinedTextField` as **search** | **`EinkSearchBar`** |
| `Checkbox` | `ChoiceRow` (checkmark) |
| `FilterChip` / `RadioButton` | `SegmentedChoiceRow` resp. `ChoiceRow` |
| `Button` | `EinkOutlinedButton` |
| own top bar / `SubPageScaffold` in a tab | the **same** `TopAppBar` as `HomeScreen` (box: back · title/search · actions) |
| `AlertDialog` | `EinkModal` (title optional — empty = no header, compact) |
| status/context dropdown | `AnchoredMenuPopup` (outside tap closes) |
| cover tile / collage / list row | `CollageTile` · `CompositeCover` · `EntityListRow` · `TileTitleBand` |

### Bottom menu bar — `EinkBottomBar`
Main navigation. Flat, equal-width items, **icon above label**, outlined icon (28 dp) + ~11 sp label.
Active item: **short accent bar (3 dp) above the icon** + bold label. Order fixed: primary tab
**left**, settings **right**. Current set: `Bibliothek · Gruppen · Plugins(bald) · Einstellungen`.
> **Accent bar color:** reads `LocalDesignTokens.current.accent` (behind `allowsAccentColor`) —
> **E-Ink mode (mono + Kaleido) → black**, LCD/smartphone → accent (indigo). The **mechanics**
> (bar, no Material indicator, no animation) stay the same across all classes — only the color branches.

### Top action bar
Icons only (no text) on the right of the `TopAppBar`, outlined, 24 dp. Only **working** actions —
no dead buttons. Optional view-toggle cluster on the left.

### Tile — `SettingsTile` / `Tile`
Rectangle with **hairline border** (`outlineVariant`), radius 10 dp, padding 14–16 dp. **Icon left** (24 dp)
· title (titleSmall) + summary (bodySmall, `onSurfaceVariant`) · chevron right on drill-in. Two-column
grid on the landing (`GridCells.Fixed(2)`, `tileGap`). Summary shows the **current value**.

### List row / choice — `ChoiceRow`
Full width, `selectable`, label left + **checkmark right when selected** (calmer on E-Ink than
RadioButton). Hairline divider between rows.

### Sub-page scaffold — `SubPageScaffold`
`Scaffold` + `TopAppBar` with title + back arrow, scrolling body with `screenPadding`.

### Modal — `EinkModal`
**Always a black border** (`strongBorder`, `outline`), white surface, radius `large`. `Dialog` + bordered
`Surface`, **not** the bare `AlertDialog`. Sticky title at the top, actions at the bottom (confirm right,
cancel left). Exactly **one** modal at a time.

### Empty state
Centered line art/icon + label + **full-width outlined buttons** stacked below for primary actions.

## Icon system: Lucide via the central `AppIcons` registry (mandatory)

**No Material icons** (`material-icons-extended` has been removed from the Gradle deps). Instead,
**Lucide glyphs** as `ImageVector`s **generated** from the Lucide MIT SVGs with an E-Ink-suitable
**2.5px stroke** (instead of Lucide's 2px default).

**Three layers:**
1. `tools/icons/` — Node generator (`icon-set.mjs` lists glyphs, `lib/svg-to-pathdata.mjs` pure +
   unit-tested, `generate.mjs` emits Kotlin).
2. `app/ui/icons/LucideIcons.kt` — **generated**, do NOT edit by hand. Holds the `ImageVector`s + the
   central **`STROKE` constant** (stroke tunable **without** regeneration).
3. `app/ui/icons/AppIcons.kt` — **SSOT**. Semantic names (purpose, not glyph) → Lucide glyph.
   **The UI uses exclusively `AppIcons.*`.**

**Rule:** In `app/` **never** `androidx.compose.material.icons.*` and **never** `LucideIcons.*` directly —
always `AppIcons.<purpose>`. One variant per purpose (outline), no **stylistic** filled/outlined mix.
**Exception:** a **filled** glyph as the **active state** of the same outline glyph is allowed/desired
(e.g. bookmark set) — via `lucideFilled(...)` in `LucideIcons.kt` + its own `AppIcons` entry
(`BookmarkFilled`); `Icon(...)` tints it like any other.
(`androidx.compose.material3.Icon` — the composable — stays.)

**New icon:** glyph on [lucide.dev/icons](https://lucide.dev/icons) → add to `icon-set.mjs` →
`cd tools/icons && npm run generate` → set the semantic entry in `AppIcons.kt` → call site uses
`AppIcons.<purpose>`. **Adjust stroke:** only `STROKE` in `LucideIcons.kt`. Verify on a real Boox/`eink_test`
(too thin = faint on E-Ink).

### Animated icons: `AnimatedAppIcon` (LCD) — but E-Ink does NOT rotate

`AnimatedAppIcon(imageVector, animation, running, …)` (`app/ui/components/AnimatedAppIcon.kt`) is the
**one** home for animated icons — motion is decided centrally here via `LocalEinkMode`, never at
the call site. `IconAnimation` = additive vocabulary (`SpinClockwise`, `BobVertical`); new animation = new
variant + branch in `iconAnimationPlan`. **Never** animate an icon directly with raw `rotate`/`animate*`.
Concretizes `animation-gating.md`.

**HW finding (2026-06-16, Go Color 7 Gen2): smooth rotation/bob does NOT render visibly on E-Ink.** A
`graphicsLayer` rotation over 400 ms produces intermediate frames that the panel does not push through in
the normal GC refresh → the icon simply stays static. This matches the `LoadingIndicator` decision
(static "Loading…" text instead of a spinner). **Sub-pixel motion is not valid feedback on E-Ink** —
only a **discrete state change** (different glyph / different text) refreshes reliably. `AnimatedAppIcon`
is thus effectively **only the LCD path**; don't expect anything on E-Ink.

**Sync/reload/refresh buttons: `SyncIconButton`** (`app/ui/components/SyncIconButton.kt`) — the shared
home of **all** sync buttons (`shared-structure-before-variants`). **LCD:** `AnimatedAppIcon(SpinClockwise)`
spins while `syncing`. **E-Ink:** the glyph **switches discretely** to an hourglass (`AppIcons.Busy` →
Lucide `hourglass`) while `syncing`, back to `Refresh` when done — a state change, which refreshes.
Every refresh button uses this instead of `IconButton { Icon(AppIcons.Refresh) }`.

**Keep the `syncing` flag with a minimum duration:** `holdSpinning()` (`app/ui/common/SyncSpin.kt`, default 700 ms)
wraps the sync work in the VM (`CollectionsViewModel.syncing`, `PluginsViewModel.reloading`,
`LibraryViewModel.refreshing`, `GroupBrowseViewModel.refreshing` — **own latch, NOT** derived from a
`Loading` state). Without the floor, an instant sync (offline, no server, local DB)
flips `true→false` in <1 frame; `StateFlow` **conflates** that, the collector never sees `true`, the busy state
never appears. The floor guarantees that the discrete busy glyph becomes visible.

## Settings architecture

**Adaptive master-detail.** A section registry (`SettingsSection`: id, icon, title, `searchTerms`,
`content(query)` in `SettingsSections.kt`) drives three layouts via `BoxWithConstraints`
(`SettingsScreen.kt`) — **no** NavHost pages per section:

- **< 600 dp (phone):** accordion — section header tappable, content expands inline
  (`AnimatedVisibility`, motion gated **only** via `allowsMotion`/`LocalEinkMode`).
- **600–900 dp (tablet):** sidebar left (icon 28 dp + `titleMedium`, active = accent bar left + bold)
  + scrolling detail right.
- **≥ 900 dp (large E-Ink):** like tablet, larger (icon 32 dp, more padding).

Sections (fixed): **Connection** · **Appearance** (theme + **display mode**) · **Reader** · **Downloads**
· **Language** · **About**. Contents are scaffold-free content composables (`SettingsContent.kt`).

**Search highlight:** the top-bar search passes `query` live to `SettingsScreen`. Pure functions
`matchRanges`/`sectionMatches` (`SettingsSearch.kt`, unit-tested) filter + jump to the first section;
`HighlightText` marks **bold + `outlineVariant` background** (monochrome).

## Pattern: long description next to the cover (truncate + "Read more")

Description **next to** the cover, filling up to the **bottom edge of the cover** (right column
`height(HERO_COVER_HEIGHT)`, text with `weight(1f)`). If the text doesn't fit: truncate with **"…"**
(`TextOverflow.Ellipsis`, `maxLines` from the box height via `BoxWithConstraints`, overflow via
`onTextLayout { hasVisualOverflow }`), a **"Read more"** line, full text in the readonly modal
(`EinkInfoDialog`: title + **only X**, no footer, scrollable). The hero card **always** keeps its shape.
Missing description → placeholder (`noDescription`, muted). Reference: `TruncatedDescription` /
`DescriptionModal` in `SeriesDetailScreen.kt`.

## E-Ink layout stability (no reflow on open/load)

On E-Ink, **every layout jump is a visible full refresh/flash**. Modal/list **opens at final size**
and does not grow afterwards:
- Cover/content grid in the modal: **fixed height** (`Modifier.height(…)`) — not `heightIn`/
  `wrapContent`, which grows with the content.
- Tiles: **fixed frame placeholder** (`aspectRatio` + border) **before** the image; in the picker
  **without title** (uniform frames). `crossfade(false)`.
- No "loading → content" swap that changes the height (see full-reload anti-pattern).

Observed in practice: the "add works" modal grew on open (list/covers loaded afterwards) →
visible motion/flash. Fix: fixed grid height + frame placeholders.

## More patterns (from practice)

- **One selection signal:** ALL selection indicators (checkmark, nav/sidebar bar, segment,
  +/✓ overlay) read the **same** `LocalDesignTokens.current.accent`. Never one black, the other
  accent (in practice: the `ChoiceRow` checkmark was `onSurface`, while bars/segments carried the accent).
- **Search as overlay:** the magnifier replaces the title with `EinkSearchBar`; an **always visible X**
  (action icon = `AppIcons.Close`, `onSubmit` = close) folds back to the title; blur **with an empty field**
  closes — guard: only close after the **first** focus (otherwise it closes immediately on open);
  `FocusRequester` for auto-focus.
- **Chrome ownership / TopBar DRY:** a sub-view living in a tab **suppresses the host top bar** and provides
  the **same** `TopAppBar` itself (title centered via `textAlign = Center`). Never two bars stacked.
- **Staged selection → one transaction:** apply a multi-selection on confirm in **one** coroutine
  (`forEach { repo… }`), never a `viewModelScope.launch` per item — a read-modify-write
  state (e.g. `addMember`) would otherwise overwrite itself (only the last would remain marked-but-saved).
- **i18n scope:** also **snackbars/events/error states** and inline strings (`"Quelle $id"`)
  via `Strings` keys — not just visible labels. Hard-coded German there is a common leak.

## Checklist per UI piece

1. **Both axes answered?** Motion via `allowsMotion`/`LocalEinkMode`, color via
   `allowsAccentColor` — separate, never coupled. Does it work on mono E-Ink **and** Kaleido **and** LCD?
2. Token from the table — no magic dp/colors inline; **one** line weight (`hairline`), **one**
   grid gap (`tileGap`) — consistent across two different grids as well.
3. **Grep first, then build:** for every chrome piece, use the shared `Eink*` component from the
   replacement table (search → `EinkSearchBar`, top bar → `HomeScreen` `TopAppBar`, …) — never raw,
   never a one-off next to an existing one. If one is missing, add it in `ui/components/`
   (don't duplicate locally).
4. Icon via `AppIcons.<purpose>` — never Material icons, never `LucideIcons.*` directly. Filled glyph only
   as active state (`lucideFilled`).
5. Modal? → `EinkModal` (black border; empty title = compact without header).
6. New visible text → `Strings` key in **DE + EN**, with real umlaut characters — **also** snackbars/errors/inline.
7. Partial update instead of full reload (see anti-pattern) — no `Loading` flash on small changes.
8. **Opens at final size?** Modal/list with fixed height + frame placeholders — no growing while
   loading (E-Ink layout stability).
9. **One selection signal:** every selection via the same `accent` token.
10. Verify on a real Boox/`eink_test` (1264×1680@300) — "looks fine on LCD" is not enough.

## Anti-pattern: full reload on partial update

A small state change must **never** reload the whole page. On E-Ink the `Loading` pass is
a visible flash + full refresh (ghosting) — unnecessary, because only one detail changed.
- **Wrong:** mark-as-read / type assignment / favorite toggle triggers `refreshTrigger` →
  `Loading → Content` (whole list reloaded).
- **Right:** keep the loaded `Content`, patch the affected part **optimistically** — separate
  `MutableStateFlow` (`_readOverrides`/`_typeOverride`) via `combine(baseState, …)`. Roll back on server
  error. **Full reload only** on a real context switch. Reference: `SeriesDetailViewModel`.

## Anti-patterns (reject immediately)

- **Raw instead of shared.** A raw Material control (`OutlinedTextField` search, `Checkbox`,
  `FilterChip`, `Button`) **or** a chrome one-off (own top bar, own search field) next to an
  existing shared component — even if it "works" locally. Grep the replacement
  table (above) first, use the same component as the rest of the app. Symptom: "looks different from the
  rest of the app" / "two top bars".
- **Binary device assumption / color tied to motion.** `if (LocalEinkMode) monochrome else colored`
  ties color to the *motion* axis — color E-Ink (Kaleido: no motion, **but** color) would
  wrongly fall back to monochrome. Color **always** via `allowsAccentColor`, motion via `allowsMotion`. Introducing
  a new `isEink`/boolean as a mode-sensitive gate cements the binary `EINK/SMARTPHONE`
  as the end state — a declared **no-go** (`big-picture-and-goals.md`). A new mode-sensitive spot reads
  `LocalDisplayBehavior`, never a fresh boolean.
- **Unconditional / global accent color.** Accent without the `allowsAccentColor` gate breaks mono E-Ink
  (mandatory: monochrome). Color belongs behind the gate **and** as a central theme token (not inline).
- **Too thin / too faint lines.** On E-Ink a 1px stroke and a light gray
  (`#CCCCCC`) disappear. Borders **≥ 1.5 dp**, color ≥ medium gray (`outlineVariant`), emphasis `outline` (black).
  **Never bare Material controls:** buttons via **`EinkOutlinedButton`** (`EinkButtons.kt`, border =
  `EinkTokens.hairline`), dividers with `thickness = EinkTokens.hairline`. **All** equally thin lines
  share **one** weight — no mixed 1 dp/1.5 dp in the same screen.
- **Too thin font.** Material's default is `FontWeight.Normal` (400) — too faint on E-Ink at small sizes.
  **Not** a `fontWeight` per `Text`, but **centrally** via `EinkTypography` (`Theme.kt`):
  body → Medium (500), labels + small titles → SemiBold (600); large headings stay.
- **Disabled text too faint.** Material dims disabled content to gray (alpha 0.38, barely
  readable on E-Ink) — and in doing so **overrides an explicit text color in the button**
  (`EinkOutlinedButton` does not pass `disabledContentColor` through). Important, must-be-readable text
  (e.g. download progress "Loading… NN %") therefore does **not** belong in an `enabled = false` button:
  instead, while the work is running, render a **dedicated full-contrast row**
  (`Row` + `Text(color = onSurface, fontWeight = Bold)` + optionally
  `AnimatedAppIcon`), and show the clickable button only in the idle state. Reference: `UpdateSection`
  in `SettingsContent.kt`.
- **Magic dp/colors inline instead of tokens.** Stock Material controls (slider, continuous) on E-Ink.
- **Asymmetry between sibling elements.** Same row / same role → **shared dimension constant**:
  button next to input field = same height; flanking slots left/right = same width; action buttons
  same size. On E-Ink a 4 dp offset is immediately noticeable.
- **Inconsistent button order.** Secondary (cancel/delete) **always left**, primary (save/OK)
  **right** — consistent across all dialogs/footers.

## References

Belongs to [[project-komga-eink-reader]]. Domain skills: [[komga-viewer-type-resolution]],
[[komga-guided-comic-reader]], [[komga-eink-color-filter]]. Rules: `eink-design-language.md`
(mandatory short version), `animation-gating.md`, `big-picture-and-goals.md` (device classes/no-gos).
LCD craft: `frontend-design`. Kotlin/Compose craftsmanship (design patterns + code conventions,
**E-Ink overrides them**): `android-development`, `chrisbanes-skills:*` — see the section above.
