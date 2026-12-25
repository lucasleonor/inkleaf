# L1: `DeclarativeShell` — descriptor-driven home skeleton (in-tree) — design spec

**Date:** 2026-06-12 · **Status:** Design · **Sub-project L1** of the roadmap `…complete-ui-modularity-roadmap.md`.
Predecessor of **L2** (external APK pack loader + ABI freezing).

> **Self-contained.** Read first: `architecture-seams.md` (shell pack seam), `big-picture-and-goals.md`
> (ui-modularity → the three layers + the **1→3 path**: "form 3 is just form 1 where the arrangement logic
> is driven by **data** instead of code"). Module state: `AppShellState`/`ShellPack`/`ShellFormFactor`/
> `formFactorFor`/`resolveFormFactor` live in `:ui-api` (`com.komgareader.ui.shell`); the two bespoke
> built-ins `DefaultShell` (bottom bar) + `PhoneShell` (drawer) in `:app` (`com.komgareader.app.ui.shell`);
> `ShellPackRegistry` (app) selects by form factor; `HomeScreen` (HomeShellHost) is the host.

## 1. Goal (the 1→3 path, in-tree)

Today the two home skeletons are **two hand-written `ShellPack` objects** (`DefaultShell`/`PhoneShell`).
L1 replaces them with **one** `DeclarativeShell` that decides via a **data descriptor** (`ShellDescriptor`)
which skeleton to render — "form 1 with arrangement from data" (big picture). That way the **descriptor path
drives the real app** (no dead parallel code), and L2 only has to load a `ShellDescriptor` from an external APK
and hand it to `DeclarativeShell`. Pure behavior/pixel-identical refactor: same `AppShellState`,
same rendering per form factor.

## 2. Contract (new, `:ui-api`, `com.komgareader.ui.shell`)

New file `ui-api/src/main/kotlin/com/komgareader/ui/shell/ShellDescriptor.kt` — **pure data, no Compose**
(so an external pack can deliver it serialized later):
```kotlin
/**
 * Finite nav-arrangement vocabulary of the home skeleton. The only real variability between the
 * current built-ins. Extensible additively (SIDE_RAIL etc.) without breaking existing descriptors.
 */
enum class ShellNavStyle { BOTTOM_BAR, DRAWER }

/**
 * Data descriptor of a home skeleton: **what goes where**, not **how** (the `how` is rendered by the host-owned
 * [DeclarativeShell] from the host-built [AppShellState] pieces). No Compose, no opaque blob →
 * carries the 1→3 path: an external APK pack later supplies exactly this datum (L2), the host renders.
 */
data class ShellDescriptor(val navStyle: ShellNavStyle)

/** Pure form-factor → descriptor resolution: EXPANDED = bottom bar (tablet/E-Ink), COMPACT = drawer (phone).
 *  Compose-free, unit-testable — the built-in selection as data. */
fun descriptorFor(formFactor: ShellFormFactor): ShellDescriptor = when (formFactor) {
    ShellFormFactor.EXPANDED -> ShellDescriptor(ShellNavStyle.BOTTOM_BAR)
    ShellFormFactor.COMPACT -> ShellDescriptor(ShellNavStyle.DRAWER)
}
```

## 3. Renderer (app, `com.komgareader.app.ui.shell`)

New `app/ui/shell/DeclarativeShell.kt`:
```kotlin
/**
 * The ONE host-owned shell: interprets a [ShellDescriptor] (data) and renders the host-built
 * [AppShellState] pieces (header/content/nav) in the skeleton named by the descriptor. Replaces the former
 * bespoke built-ins [DefaultShell]/[PhoneShell] — same arrangement, now descriptor-switched. This is
 * the in-tree proof of the 1→3 path: an external pack (L2) only supplies the descriptor, this renderer stays.
 * E-Ink invariants (drawer snapTo instead of slide) remain host-enforced.
 */
class DeclarativeShell(val descriptor: ShellDescriptor) : ShellPack {
    @Composable
    override fun Render(state: AppShellState) = when (descriptor.navStyle) {
        ShellNavStyle.BOTTOM_BAR -> BottomBarShell(state)
        ShellNavStyle.DRAWER -> DrawerShell(state)
    }
}
```
The two private `@Composable fun BottomBarShell(state: AppShellState)` / `DrawerShell(state: AppShellState)`
are the **verbatim** bodies taken from `DefaultShell.Render`/`PhoneShell.Render` (Scaffold + bottom bar
resp. ModalNavigationDrawer + TopAppBar burger). They may live in `DeclarativeShell.kt` or in their own
private files — important: **byte-identical rendering**, no behavior change.

**`DefaultShell.kt`/`PhoneShell.kt` (the `object … : ShellPack`) are removed** (their bodies now live as the
private composables). If imports/helpers (`EinkBottomBar`/`BottomNavItem`/`LocalContentBottomInset`/
`NavigationDrawerItemDefaults`/`LocalEinkMode`/`LocalDesignTokens`) move along: take them over unchanged.

## 4. Registry (app)

`ShellPackRegistry.forFormFactor` now returns a `DeclarativeShell` with the form-factor descriptor:
```kotlin
object ShellPackRegistry {
    fun forFormFactor(formFactor: ShellFormFactor): ShellPack = DeclarativeShell(descriptorFor(formFactor))
}
```
`HomeScreen` (host) stays **unchanged** (`forFormFactor(resolveFormFactor(...))` still returns a
`ShellPack`). Adjust the KDoc comment in HomeScreen (line 348, "compact → PhoneShell/Drawer …") to
"compact → drawer descriptor, otherwise bottom-bar descriptor".

## 5. Tests

- **ui-api** new `ShellDescriptorTest.kt` (pure): `descriptorFor(EXPANDED).navStyle == BOTTOM_BAR`,
  `descriptorFor(COMPACT).navStyle == DRAWER`. Real umlauts.
- **app** migrate `ShellSelectionTest.kt`: `assertSame(DefaultShell, …)` is dropped (the registry now returns
  `DeclarativeShell` instances). New: `(forFormFactor(EXPANDED) as DeclarativeShell).descriptor.navStyle ==
  ShellNavStyle.BOTTOM_BAR` and `… COMPACT … == DRAWER`. Adjust KDoc (no `DefaultShell`/`PhoneShell` refs).

## 6. Swap proof (debug preview, optional but desired)

`app/src/debug/.../ui/shell/DeclarativeShellPreview.kt`: renders `DeclarativeShell(ShellDescriptor(DRAWER))`
and `DeclarativeShell(ShellDescriptor(BOTTOM_BAR))` over the **same** sample `AppShellState` side by side —
shows that only the descriptor switches the skeleton. Debug/preview only.

## 7. Acceptance

- `ShellNavStyle`/`ShellDescriptor`/`descriptorFor` in `:ui-api` (pure, Compose-free). `DeclarativeShell` (app)
  renders both skeletons descriptor-switched; `DefaultShell`/`PhoneShell` objects removed; registry returns
  `DeclarativeShell(descriptorFor(ff))`. `HomeScreen` unchanged.
- `./gradlew :ui-api:test :app:assembleDebug` green. `ShellDescriptorTest` + migrated `ShellSelectionTest` green.
- **E2E (emulator):** **both** form factors behavior/pixel-identical to before — EXPANDED (Boox dimensions) =
  bottom-bar home (Browse/Collections/Libraries/Plugins/Settings); COMPACT (via layout mode "Compact"
  or narrow width) = drawer with burger, active row mono accent, E-Ink snapTo. Tab switching works.
- **docs-match-code (same branch):** `architecture-seams.md` (shell pack seam: two bespoke built-ins →
  **one** `DeclarativeShell` + `ShellDescriptor`/`ShellNavStyle`/`descriptorFor`; built-in skeletons are now
  descriptor-switched private composables), `big-picture-and-goals.md` (ui-modularity: `DeclarativeShell`
  from target → actual; only the **external loader L2** remains open), `UiSlots.kt` KDoc (line 31 `DefaultShell`/
  `PhoneShell` → `DeclarativeShell`), memory roadmap [[ui-modularity-roadmap]] + [[modular-ui-shell-pack]].

## 8. Not in L1 (YAGNI)

**No** external pack loader / APK / ABI gate / TOFU (= L2). **No** serialization of the descriptor (comes with
L2 — today the data class suffices). **No** new nav geometry (SIDE_RAIL etc. — additive when needed).
**No** extension of the descriptor vocabulary beyond `navStyle` (header/content placement is identical in both
skeletons → no variability to describe; additive later). **No** behavior change.

## References

Roadmap · `architecture-seams.md` (shell pack seam) · `big-picture-and-goals.md` (1→3 path). Successor:
**L2** (external APK pack loader, ABI freezing of `:ui-api`, TOFU like `plugin-host`; loads a
`ShellDescriptor` externally and hands it to `DeclarativeShell`).
