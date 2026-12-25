# Modular UI: shell pack — the form-factor seam

**As of:** 2026-06-12 · **Status:** Design (not yet built) · **Phase:** ui-modularity (P2/P3 strand)

## 1. Goal

Make the whole UI **around the reader engines** replaceable — up to a completely
differently-structured surface that **can do the same but is fundamentally arranged differently**
(nav somewhere else, buttons in other places, different layout tree). Motivating case: a
**phone form factor** that differs from today's E-Ink/tablet layout in the **skeleton itself** —
not just in style.

Core holds the functionality, the UI only presents it. A new surface = **new impl behind the
seam, no core rework** (same seam principle as sources/devices/theme).

## 2. The 3-layer model

The modular UI is tiered in three layers, each a seam with a default + built-in variants:

| Layer | Swaps | Selection trigger | Status |
|---|---|---|---|
| **Theme pack** (`UiPack`) | Look: colour/token/typo/shapes | Device class (`DisplayBehavior`) | **built** (Mono/Kaleido/Lcd) |
| **Shell pack** (`AppShellState`/`DefaultShell`) | **whole layout skeleton**: nav location, arrangement, tree | **Form factor** (window width) | **this spec** |
| **Region slots** (`UiSlotPack`) | individual chrome regions, placed by a shell pack | chosen by the shell pack | header+homeHeader built, rest should |

The shell pack is the **new topmost seam**: the `homeHeader` pattern one level up
(`DefaultHomeHeader(state)` → `DefaultShell(appShellState)`).

**Form factor (shell) ⟂ device class (theme)** are orthogonal axes (consistent with
"device classes are not binary"):
- Boox = wide (expanded) + E-Ink → **tablet shell + mono theme**
- Phone = narrow (compact) + LCD → **phone shell + Lcd theme**
- small E-Ink = compact + eink → **phone shell + mono theme** (if out correctly by itself)

## 3. Contract form: approach 1 now, approach 3 as the end form

Two forms, tiered like source plugins and theme:

1. **In-tree Compose shell pack (this spec):** `@Composable (AppShellState) -> Unit`, arranges with
   full Compose freedom. Built-ins (Default-/Phone-Shell) are Compose — like `DefaultHomeHeader`.
3. **Declarative shell pack (end form, external APK packs, phase 4 — NOT this spec):** an external pack
   delivers **no** arbitrary Compose with host rights, but a **data descriptor** (nav-style enum,
   which region at which anchor). The host ships **one** `DeclarativeShell` (itself an approach-1 built-in,
   parametrized by descriptor) and renders the **same** `AppShellState` pieces at the named places.

**The 1→3 path is evolution, not a rewrite:** both forms consume the **same** `AppShellState`.
Form 3 is only form 1 where the arrangement is driven by data instead of code.

**The condition that carries 1→3 (enforce in the design from day 1):** `AppShellState` is a **set of
named, individually renderable pieces** with a **finite arrangement vocabulary** — **never** an opaque
"here is a content lambda, do something" blob. Opaque = a descriptor could never rebuild it.

## 4. The cut: core nav ⟂ shell arrangement

There are **two kinds of navigation**; the cut runs between them:

| | What | Owner |
|---|---|---|
| **Route nav** | Stack of full screens: `home` → `series/{}` → `reader/…` → `settings`. Back stack, deep link, route args, `onOpenSeries`/`onOpenBook`/`onHome` | **Core** (`MainActivity` NavHost) — **untouched** |
| **Destination nav** | Tab switch *within* `home`: library ↔ collections ↔ groups ↔ plugins ↔ settings | Shell pack renders the **control**; core owns **set + content + selection state** |

**The shell-pack area = exactly today's `HomeScreen`.** Nothing above it, nothing below:

```
NavHost (core, untouched)
├─ "home"      → AppShell(appShellState)   ◄── the shell pack swaps HERE
│                 DefaultShell = bottom bar | PhoneShell = drawer/rail
├─ "series/{}" → SeriesDetailScreen        (own route, header slot)
├─ "reader/…"  → ReaderRoute               (core, UNTOUCHED — sibling route)
└─ "settings"  → SettingsRoute
```

**The reader stays untouched because it is a sibling route** pushed **on top of** the home shell —
it does not lie *in* the shell. Opening a book = NavHost pushes `reader/…`, the shell pack
is not involved. "Reader untouched" therefore costs nothing.

## 5. The capability surface `AppShellState`

```kotlin
// Core builds it. Shell pack reads + arranges it.
data class AppShellState(
    val destinations: List<ShellDestination>,
    val selectedId: ShellDestinationId,
    val onSelect: (ShellDestinationId) -> Unit,
)

data class ShellDestination(
    val id: ShellDestinationId,            // stable enum ID (LIBRARY/COLLECTIONS/GROUPS/PLUGINS/SETTINGS)
    val icon: ImageVector,                 // for the nav control
    val label: String,                     // localized
    val header: HomeHeaderState,           // per-tab header — ALREADY BUILT, reused
    val content: @Composable () -> Unit,   // host-built tab screen (full logic in core)
)
```

### The decisive cut — data vs. host-built composable

| Piece | Form | Why |
|---|---|---|
| **nav** (`destinations` + `selectedId` + `onSelect`) | **Data** | The **widget itself** (bottom bar vs. drawer vs. rail) *is* the variability. Pack **builds** the nav control from the data → exactly here the form-factor difference arises. Pure presentation over (icon, label, selection), **zero logic** → no leak. |
| **content** | host-built `@Composable` | Carries the full screen logic. Pack only **places** it, never rebuilds it (else duplicate). |
| **header** | `HomeHeaderState` (surface) | Already a capability surface (status/search/filter/menu/actions host-built). Pack arranges via the existing `homeHeader` slot. |

**Principle (refinement of "new UI, same core logic"):** *pure-presentation-over-data* pieces
(nav) go in as **data** — the widget choice *is* the variability, so the pack may build it
new. *logic-bound* pieces (content, header menus) go in as **host-built** composables; the
pack only places them.

### Finite anchor vocabulary (should-be grammar, NOT built in this spec)

Only documented so in-tree packs do not break it (1→3 condition):
- `ShellNavStyle = BOTTOM_BAR | SIDE_RAIL | DRAWER` — what a future descriptor chooses.
- header sits fixed above the content; content fills the rest. **Only nav style + its location are variable.**
- → The descriptor grammar of a tabbed shell is tiny (essentially `navStyle`). YAGNI: today the
  in-tree pack builds freely in Compose; the enum exists only as the documented target form.

### Mechanics move along

`LocalContentBottomInset` (measured nav height → scrollers keep last items free) will belong to
**the shell pack** — a bottom-bar pack provides it, a drawer pack may not need it.
Core content reads it unchanged.

## 6. Selection: form-factor trigger

Mirror image of the theme selection: pure function + registry.

```kotlin
fun shellPackFor(windowSizeClass: WindowWidthSizeClass): ShellPack   // compact → Phone, else Default
object ShellPackRegistry { /* analogous to UiPackRegistry */ }
```

Evaluated in the host (`MainActivity`/`KomgaReaderTheme`), provided as `LocalAppShell`.
Missing pack → default (never `null`, analogous to `StubSource`/`DefaultSlots`).

- **Auto by window width (this spec):** compact (<600dp) → phone shell; medium/expanded → default.
- **User override (should, NOT this spec):** force a shell manually, like the `DisplayMode` override
  for the theme — additive, later.

## 7. Build order (phases)

- **Phase A — extract the surface (behavior-preserving):** define `AppShellState`/`ShellDestination`/
  `ShellDestinationId`. Move the **logic** from `HomeScreen` (tab state, query/typeFilter/
  downloadedOnly, dialog flags, openCollectionId, ViewModels) into a core "ShellHost" that
  builds `AppShellState`. The **rendering** (scaffold + `EinkBottomBar` + `when(selected)`)
  becomes `DefaultShell` — **pixel-identical** to today's layout. Existing tests as the safety net. Pure resolver test
  analogous to `SlotFallbackTest` (missing pack → default).
- **Phase B — selection seam:** `shellPackFor(windowSizeClass)` + `ShellPackRegistry` + `LocalAppShell`
  wiring in the host. For all current widths still `DefaultShell` → **no** behavior change.
- **Phase C — phone shell as the swap proof:** second built-in (`PhoneShell`, drawer/rail nav, different
  arrangement) from the **same** `AppShellState`. Proves the form-factor swap **end-to-end** on the
  emulator (compact width) — analogous to how Mono/Kaleido/Lcd prove the theme swap and
  `AlternativeHomeHeader` proves the header swap.

**Should/later (not this spec):** the remaining region slots (overlay/tiles/settings/dialog), `ui-api` module,
`DeclarativeShell` + external APK pack loader (phase 4), user override of the form factor.

## 8. Invariants (host-enforced, NEVER in the pack)

- **E-Ink: motion/accent** stay with the host (`LocalDisplayBehavior`/`LocalDesignTokens`/`LocalEinkMode`).
  A shell pack delivers content/structure/arrangement, **never** the motion/colour policy
  (`eink-design-language.md`, `animation-gating.md`).
- **Source-agnosticism:** the ShellHost builds content from the existing screens/VMs — no
  source-specific types (`source-agnostic-integration.md`).
- **docs-match-code:** this spec, `big-picture-and-goals.md` (ui-modularity), `architecture-seams.md`
  and the `komga-plugins` skill are brought up to the actual state in the same commit while building.

## 9. Tests

- **Pure:** resolver `shellPackFor` (compact→Phone, expanded→Default) + fallback (missing pack→Default)
  as a unit test, Compose-free.
- **E2E:** emulator `eink_test` (Boox dimensions, expanded) shows `DefaultShell` unchanged; a
  compact profile shows `PhoneShell` with drawer/rail — both navigate the same destinations, open
  the same reader.

## References

`big-picture-and-goals.md` (ui-modularity — 3 layers + shell pack), `architecture-seams.md`
(UI slot seam), `shared-structure-before-variants.md` (shared before the n-th variant),
`komga-plugins` skill (plugin/capability recipe). Model: `modular-home-header`
(`HomeHeaderState`/`DefaultHomeHeader` — the same shape one level down).
