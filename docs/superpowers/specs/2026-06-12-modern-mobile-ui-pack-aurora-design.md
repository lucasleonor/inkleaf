# Modern-mobile UI pack "Aurora" + declarative theme schema (2a) — Design spec

**As of:** 2026-06-12 · **Status:** Design · two-phase program. Connects to UI modularity
(`big-picture-and-goals.md` → ui-modularity; `architecture-seams.md` → theme-pack/shell-pack/slot seams)
and to the L2 UI-pack loader (`2026-06-12-ui-pack-loader-L2.md`).

> **Self-contained.** Read first: `big-picture-and-goals.md` (device classes not binary; "theme first,
> layout after"; **declarative, no arbitrary Compose**; E-Ink invariants **host-enforced**),
> `architecture-seams.md` (UiPack/`packFor`, ShellPack/`DeclarativeShell`/`ShellDescriptor`, `tiles` slot),
> `eink-design-language.md` + `animation-gating.md` (the axes the host enforces),
> `2026-06-12-ui-pack-loader-L2.md` (data-only pack mechanics, which phase 2 extends).

## 1. Goal & principle

A **distinctive modern-mobile look** (dark + light) for the **LCD device class** (phone/tablet) — deliberately
**not** the stock Material default and **not** the E-Ink look. It is the first "fully" community-ready
UI look and at the same time serves as the **reference implementation** from which the **declarative theme schema**
(phase 2, "2a") is derived — so the same look can later be shipped as an **external data-only UI-pack APK**
without third-party code.

**Guiding principle (non-negotiable):** the **look** belongs to the pack; the **motion/accent policy** stays
host-enforced at the device class (`DisplayBehavior`: `allowsMotion` ⟂ `allowsAccentColor`). Aurora is an
LCD look → on LCD colour + motion + elevation apply fully; on mono E-Ink the host would still clamp colour/motion
(Aurora is simply not the chosen device class there). That is not "bypassing E-Ink at the pack", but: the right device class is open — see `big-picture-and-goals.md`,
device-class table.

**Two phases, each with its own implementation plan, phase 1 first:**
- **Phase 1** — Aurora as an **in-tree `UiPack`** + mobile shell + card tiles. Visible/testable on the emulator.
- **Phase 2** — extend the `ui_pack.json` `theme` section to **full tokens** (the actual goal "2a"),
  docs, Aurora as an external data APK (1→3 proof).

## 2. The reference look (tokens) — binding

Structure ("Soft"): large radii, soft shadows, floating pill bottom nav, card tiles. Principle of both modes:
**nav = contrasting dock** (dark lighter than bg, light darker than bg).

| Token | Dark (slate grey) | Light (deeper grey) |
|---|---|---|
| `background` | `#15171C` | `#CDD1D9` |
| `surface` (cards/sheets) | `#1C1F26` | `#C3C8D1` |
| `navDock` (bottom nav) | `#1C1F26` | `#959CAA` |
| `accent` (primary) | `#3D5AFE` (cobalt/royal) | `#3D5AFE` |
| `onAccent` | `#FFFFFF` | `#FFFFFF` |
| `onBackground` / text | `#E9EAEE` | `#1A1D24` |
| `onSurfaceVariant` (secondary) | `#9296A0` | `#5F6570` |
| `chipActive` bg/on | `#262C45` / `#AEB7F5` | `#3D5AFE` / `#FFFFFF` |
| `outline` (hairline) | `#2E313A` | `#B1B7C2` |

**Shapes (SoftShapes scale):** small 12dp · medium 16dp (cards/cover) · large 20dp (nav/sheets) · buttons & chips
full pill (99dp).

**Typography:** system font (no font shipping), modern-tuned — headlines `FontWeight.Bold`/`ExtraBold`,
negative tracking (`-0.02em`), clear size scale; body Regular, readable scale. Expressible as tokens (weight/size/
tracking) → phase-2-ready.

**Depth/motion:** soft shadows (elevation) + motion allowed (LCD class: `allowsMotion = true`,
`allowsAccentColor = true`). Animation stays gated via `LocalEinkMode` (on LCD = on).

## 3. Phase 1 — In-tree Aurora (theme + shell + tiles)

### 3.1 Theme — `AuroraPack : UiPack`
- New `UiPack` in `:ui-api` (`com/komgareader/ui/theme/UiPack.kt` or own `AuroraPack.kt`): provides
  `colorScheme(dark)` (full Material roles from §2), `designTokens(dark)` (accent, elevation on, soft edges),
  `shapes = SoftShapes`, `typography = AuroraTypography` (tuned system typo).
- `id = "aurora"`. Next to `MonoEinkPack`/`KaleidoPack`/`LcdPack`.

### 3.2 Selection — Aurora as the LCD-class look, Lcd as fallback
- `packFor(behavior)` returns `LcdPack` today when `allowsMotion && allowsAccentColor`. **Decision:** for the
  LCD class return **`AuroraPack`**; `LcdPack` stays in code as the generic fallback (no behavior break of the other classes). Pure function → unit-tested (`packFor(LCD behavior) == AuroraPack`).
- No new persistence needed: the selection follows the existing `displayMode`/`DisplayBehavior` path
  (smartphone mode → LCD behavior → Aurora). `themeMode` (LIGHT/DARK/SYSTEM) controls dark/light unchanged.

### 3.3 Shell — mobile floating pill nav `FLOATING_NAV`
- Extend `ShellNavStyle` (`:ui-api`) additively with **`FLOATING_NAV`** (`{ BOTTOM_BAR, DRAWER, FLOATING_NAV }`).
- `descriptorFor(formFactor)` stays the form-factor default (EXPANDED→BOTTOM_BAR, COMPACT→DRAWER). Aurora should
  give **FLOATING_NAV** on phone → the selector additionally considers the active look:
  `descriptorFor(formFactor, pack)` or an Aurora override (detail in the plan; **default behavior without Aurora
  unchanged**).
- `DeclarativeShell` (`:app`) interprets `FLOATING_NAV` → new private `FloatingNavShell` composable
  (floating pill bottom nav, card look). `BottomBarShell`/`DrawerShell` unchanged. E-Ink gating
  (`snapTo`/no slide motion) host-enforced as in `DrawerShell`.

### 3.4 Tiles — card variant via the `tiles` slot
- Aurora supplies a `tiles` slot pack with a **card `SeriesTile`** (rounded 16dp, soft elevation, cover +
  title band). The `tiles` slot already exists (`TileState`/`DefaultSeriesTile`); grid/column count stays
  screen-owned. Cover loading + E-Ink filter (`FilteredAsyncImage`) stay **host-enforced**.
- Wiring: the active pack feeds a `UiSlotPack(tiles = AuroraTiles)` in `KomgaReaderTheme`
  (`resolveSlots`); missing regions → default (unchanged).

### 3.5 Reader
- Reader **engines** + chrome stay core/untouched; they only inherit the Aurora theme tokens (colours/shapes).
  No `readerChrome` rework in this round (deliberately, YAGNI; later round possible).

## 4. Phase 2 — Declarative theme schema (2a) + external Aurora APK

### 4.1 Schema extension (`ui_pack.json` `theme`)
Today `theme: { accent, cornerRadius }`. Extend to **full, host-rendered tokens** (all data, no
Compose types in `domain`/`data`):
```json
"theme": {
  "colorScheme": "DARK",
  "background": "#15171C", "surface": "#1C1F26", "navDock": "#1C1F26",
  "accent": "#3D5AFE", "onAccent": "#FFFFFF",
  "onBackground": "#E9EAEE", "onSurfaceVariant": "#9296A0", "outline": "#2E313A",
  "cornerRadius": 16, "navRadius": 20, "elevation": true,
  "typography": { "headlineWeight": 800, "headlineTracking": -0.02, "scale": "regular" }
}
```
- **Purity:** `UiPackSpec` (domain) carries the new fields as **primitives** (hex strings, ints, bool, enum-as-
  string). `parseUiPackSpec` (data, `org.json`) parses tolerantly (missing → null/default). Translation into a
  runtime `UiPack` (ColorScheme/Shapes/Typo) **only in `:app`** (`UiPackApply.kt` → e.g. `toUiPackOrNull()`),
  analogous to `tokenOverride`/`toIconPack`/`shellOverride`.
- **Dark+light symmetry:** `colorScheme` = `LIGHT|DARK` (host `dark` flag) **and/or** explicit colour roles.
  Both modes expressible (user condition). A pack can supply only-dark, only-light, or both.
- **`navStyle` enum** extended with `FLOATING_NAV` (the phase-1 value becomes data-expressible).

### 4.2 E-Ink invariant (host-enforced, central)
- Colour roles + elevation + motion apply **only** when `DisplayBehavior.allowsAccentColor`/`allowsMotion`
  (LCD). On **mono E-Ink** the host ignores the colour/motion tokens (stays B/W, flat) — exactly the L2 accent
  gate mechanism, extended to the full token set. Shapes/typography/`navStyle`/icons are invariant-neutral and
  always apply. **Test:** token apply on mono behavior drops colour roles.

### 4.3 Docs (mandatory deliverable)
- `docs/ui-packs/README.md`: schema reference (every section/field), **complete Aurora `ui_pack.json`**
  as a worked example, "How to build a UI pack" walkthrough (manifest, asset, build, install via
  repo). Audience **agents + humans**, with code examples.
- KDoc on `UiPackSpec`, `parseUiPackSpec`, `UiPackApply` for the new fields.

### 4.4 External Aurora APK (1→3 proof)
- `plugin/komga-ui-pack-aurora/` (data-only, `hasCode=false`, `DATA_CATEGORY=UI_PACK`, `ABI_VERSION=2`), asset =
  the full Aurora `ui_pack.json`. Debug-signed. Entry in `KomgaReaderPlugins/repo.json` (`type: ui_pack`).
- Proof: the installed data APK reproduces the in-tree Aurora look (on the LCD device class) — the look is
  1:1 expressible as data.

## 5. Affected modules / files (overview)

**Phase 1:** `:ui-api` (`UiPack.kt`/`AuroraPack.kt`, `packFor`, `ShellNavStyle`, `ShellDescriptor`/`descriptorFor`),
`:app` (`DeclarativeShell` → `FloatingNavShell`, Aurora `tiles` pack, `KomgaReaderTheme` wiring).
**Phase 2:** `domain` (`UiPackSpec` fields), `data` (`UiPackParser`), `:app` (`UiPackApply` → `toUiPackOrNull`,
string→`ShellNavStyle` mapping incl. `FLOATING_NAV`), `docs/ui-packs/`, `plugin/komga-ui-pack-aurora/`,
`KomgaReaderPlugins/repo.json`. **Not** affected: `plugin-api`/`plugin-host` (category `UI_PACK` + ABI
exist from L2; `navStyle` is a pure JSON string, the enum lives in `:ui-api`).

## 6. Tests (test-driven)

- **Pure/unit:** `packFor(LCD) == AuroraPack`; `descriptorFor`/`FLOATING_NAV` selection; `parseUiPackSpec` full +
  empty/partial + broken; `toUiPackOrNull` (set tokens → UiPack, missing → null/default); E-Ink gate
  (mono behavior discards colour tokens).
- **Swap preview (debug):** `AuroraPackPreview` (dark+light) + `FloatingNavShellPreview`.
- **E2E (emulator):** smartphone display mode → Aurora look visible (dark+light), floating nav, card tiles;
  phase 2: Aurora data APK discovered/installed → identical look; mono E-Ink mode ignores the colour tokens.

## 7. Deliberate non-goals (YAGNI)

- **No** ui-api code-ABI freeze and **no** external Compose code pack (plugin type b stays nogo/should).
- **No** reader-chrome rework, **no** font bundling, **no** per-slot third-party packs.
- **No** break of the existing device-class looks (mono/Kaleido/Lcd fallback stay).

## 8. Open detail points (for the implementation plan)
- Exact signature of the look-aware shell selection (`descriptorFor(formFactor, pack)` vs. Aurora override hook) —
  default without Aurora must stay bit-identical.
- Whether `colorScheme: LIGHT|DARK` (flag) **and** explicit colour roles are both supported or only the
  explicit roles (flag is the smaller but less expressive variant). Recommendation: explicit roles
  (full expressiveness), `colorScheme` flag optional as shorthand.
