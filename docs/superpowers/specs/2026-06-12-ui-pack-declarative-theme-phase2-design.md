# Phase 2: Declarative `ui_pack.json` theme — the whole look as data (2a) — Design-Spec

**State:** 2026-06-12 · **Status:** Design · Phase 2 of the Aurora program
(`2026-06-12-modern-mobile-ui-pack-aurora-design.md` §4). Builds on Phase 1 (in-tree `AuroraPack`,
`FLOATING_NAV`, card tiles — **merged**) and on L2 (`ui_pack.json` loader, `UiPackSpec`/`parseUiPackSpec`/
`UiPackApply`).

> **Self-contained.** Read first: `big-picture-and-goals.md` (ui-modularity → "community installs a
> UI"; **declarative, no arbitrary Compose**; E-Ink invariants **host-enforced**), `architecture-seams.md`
> (theme pack seam `UiPack`/`packFor`/`KomgaReaderTheme`; Aurora current state), `2026-06-12-ui-pack-loader-L2.md`
> (data-only pack mechanics, which we extend), `komga-plugins` skill (declarative, "UI new, core logic same").

## 1. Goal & principle

Today the `theme` section of an external `ui_pack.json` carries only **two knobs** (`accent`, `cornerRadius`) —
too thin for a *whole* look. Phase 2 extends it to a **full, host-rendered theme descriptor**
(color roles light+dark, radii, elevation, typo tuning), so that an **external data-only APK** can deliver the same look
as the in-tree `AuroraPack` — **purely declarative** (no code, no host-privilege risk). That is
the actual "2a" step: the whole look as **data**.

**The reference look is the benchmark:** the schema exposes **exactly** the knobs that the built `AuroraPack`
sets — no more (YAGNI), no fewer. Acid test: the Aurora data APK reproduces the in-tree Aurora look
1:1 (the 1→3 proof).

**E-Ink host-enforced (central):** the **entire external color look** (ColorScheme + elevation) applies **only** when
`DisplayBehavior.allowsAccentColor` (= smartphone mode). On **mono/Kaleido E-Ink** the host ignores the
external colors → the device-class-selected pack (mono B/W) stays. **Invariant-neutral** parts (corner radii,
typo weights, `navStyle`, icons) always apply. Motion stays gated via `LocalEinkMode`.

## 2. JSON schema (the extended contract)

`theme` is extended additively; the old flat fields (`accent`/`cornerRadius`) stay valid (old packs
untouched). Full pack (all fields optional):
```json
"theme": {
  "cornerRadius": 16,
  "elevation": true,
  "typography": { "headlineWeight": 700, "titleWeight": 700, "headlineTrackingEm": -0.02 },
  "light": {
    "background": "#CDD1D9", "surface": "#C3C8D1", "navDock": "#959CAA",
    "accent": "#3D5AFE", "onAccent": "#FFFFFF",
    "onBackground": "#1A1D24", "onSurfaceVariant": "#3F4450", "outline": "#B1B7C2"
  },
  "dark": {
    "background": "#15171C", "surface": "#1C1F26", "navDock": "#1C1F26",
    "accent": "#3D5AFE", "onAccent": "#FFFFFF",
    "onBackground": "#E9EAEE", "onSurfaceVariant": "#9296A0", "outline": "#2E313A"
  }
}
```
- **`light`/`dark`** each optional (a pack may deliver only-dark, only-light, or both — satisfies the
  symmetry condition). If a mode is missing → the host falls back for that mode to the device-class pack.
- **Color roles** = exactly the 8 that Aurora sets. `navDock` is the bottom-nav surface (→ ColorScheme role
  `surfaceVariant`, which `FloatingNavBar` reads). Other Material roles are derived conservatively by the host
  (`primary`=accent, `onPrimary`=onAccent, `onSurface`=onBackground …).
- **Invalid hex/missing fields** → tolerantly discarded, the host fills from the device-class pack (never a crash).
- **`navStyle`** stays in the `shell` section (L2, already present; `FLOATING_NAV` has been a valid
  value since Phase 1 — `UiPackApply.shellOverride()` already maps the string via `ShellNavStyle.entries`).

## 3. Purity (module cut — like L2)

- **domain** (`UiPackSpec`): new fields as **pure primitives** — a `data class ThemeSpec` (all
  String-hex/Int/Boolean/Float), with `light: ColorRolesSpec?`/`dark: ColorRolesSpec?` (8 nullable hex strings each),
  `cornerRadiusDp: Int?`, `elevation: Boolean?`, `typography: TypoSpec?`. **No** Compose-/ui-api
  types in domain. (The floating-nav corner stays host-fixed — no own token, YAGNI.)
- **data** (`parseUiPackSpec`): read the new fields tolerantly from `org.json` (sub-objects `light`/`dark`/
  `typography`). ABI range check unchanged.
- **app** (`UiPackApply`): `UiPackSpec.toUiPackOrNull(): UiPack?` — builds a **runtime `UiPack`** (ColorScheme
  light/dark from the roles via `lightColorScheme`/`darkColorScheme`, `Shapes` from the radii, `Typography` from
  the typo tuning, `DesignTokens` from accent/elevation/cornerRadius). `null` when no `theme` color section
  is present (then the existing `tokenOverride` path still applies for pure accent/cornerRadius packs).
  The **translation data→Compose/ui-api lives exclusively here** (spec §4 principle).

## 4. Host application (`KomgaReaderTheme`)

Today: `val pack = UiPackRegistry.forBehavior(behavior)`; `tokenOverride` patches accent/cornerRadius.
New — a **full external pack** replaces the device-class pack, host-gated:
```kotlin
val devicePack = UiPackRegistry.forBehavior(behavior)
// An external full theme pack applies ONLY if the device class allows color (mono/Kaleido E-Ink ignores it).
val pack = if (behavior.allowsAccentColor) externalPack ?: devicePack else devicePack
```
- `externalPack: UiPack?` is passed by the host from the active `UiPackSpec` (`activeSpec?.toUiPackOrNull()`,
  in `MainActivity` next to the existing `tokenOverride`/`slotPack`).
- `MaterialTheme(colorScheme = pack.colorScheme(dark), shapes = pack.shapes, typography = pack.typography)` and
  `LocalDesignTokens` then automatically pull in the external look. The existing `tokenOverride` path stays for
  **partial** packs (only accent/cornerRadius, no full theme) — it keeps patching `pack.designTokens(dark)`.
- **No** intervention in slot/shell resolution (those already run via the L2 paths `toIconPack`/`shellOverride`).

## 5. Docs (mandatory deliverable — point 2 of the phase-2 promise)

- `docs/ui-packs/README.md`: **schema reference** (every section/field, type, default behavior),
  **complete Aurora `ui_pack.json`** as a worked example, **walkthrough "How to build a
  UI pack"** (manifest `DATA_CATEGORY=UI_PACK`/`hasCode=false`, asset, build, repo entry, install). Audience
  **agents + humans**, with code examples. An explicit sentence: **what is NOT possible** (no Compose, no
  font files, E-Ink ignores colors).
- KDoc on `UiPackSpec.ThemeSpec`, `parseUiPackSpec` (new fields), `toUiPackOrNull`.

## 6. External Aurora APK (1→3 proof)

- `plugin/komga-ui-pack-aurora/` (data-only, `hasCode=false`, `DATA_CATEGORY=UI_PACK`, `ABI_VERSION=2`), asset =
  the full Aurora `ui_pack.json` (shell.navStyle=FLOATING_NAV + theme light/dark as in §2). Debug-signed.
- Entry in `Gabriel-Graf/KomgaReaderPlugins/repo.json` (`type: ui_pack`, fingerprint).
- **Proof:** the installed+activated data APK reproduces (in smartphone mode) the in-tree Aurora look.

## 7. Tests (test-driven)

- **data** `parseUiPackSpec`: full (light+dark+typo+radii), partial (only dark), legacy-only (accent/cornerRadius),
  broken (invalid hex → field null), ABI out of range → null.
- **app** `toUiPackOrNull`: full → UiPack with expected ColorScheme roles (background/surface/surfaceVariant/
  primary), Shapes (medium=cornerRadius), DesignTokens (accent/usesShadows); missing `theme` colors → null;
  only-dark → light falls back to default (test the documented behavior).
- **app** host gate (pure helper, if extracted): `behavior.allowsAccentColor=false` → externalPack
  ignored (devicePack); `=true` → externalPack.
- **E2E (emulator):** Aurora data APK discovered/installed/activated → smartphone mode shows the Aurora look
  (dark+light), identical to the in-tree pack; mono E-Ink mode ignores the colors.

## 8. Deliberate non-goals (YAGNI)

- **No** ui-api code-ABI freeze, **no** Compose code pack (plugin type b stays no-go/planned).
- **No** font bundling (typo only weight/tracking as numbers), **no** arbitrary Material roles (only the
  8 Aurora roles + conservative derivation), **no** per-slot theme granularity.
- **No** breakage of old packs (flat accent/cornerRadius stays valid) and **no** breakage of the device-class looks.

## 9. Open detail points (for the plan)
- Exact derivation of the non-exposed Material roles (`secondary`/`tertiary`/container) — recommendation:
  derive conservatively from `accent`/`surface` or keep the mode's Material defaults; fix in the plan.
- Whether `externalPack` comes in as a new `KomgaReaderTheme` parameter (analogous to `tokenOverride`) or the host makes the
  selection before — recommendation: new optional parameter (smallest diff, symmetric to `tokenOverride`).
