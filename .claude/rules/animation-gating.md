# Animations: always gate via the E-Ink setting

The target device is E-Ink (Onyx Boox): every movement causes ghosting and a visibly jerky
partial refresh. Therefore, **without exception**: **every** animation is gated via the display
mode and has an **immediate E-Ink alternative**. An ungated animation is a bug, not a style
mistake.

## The rule

- **Single source of truth:** `LocalEinkMode.current` (`app/ui/components/LoadingIndicator.kt`,
  set in `MainActivity` from the display-mode setting; default `true` = E-Ink).
- **E-Ink (`true`):** **no** motion — immediate state change. No fade, no slide, no scale, no
  spinner, no animated expand/collapse.
- **Smartphone (`false`):** animation allowed, but subtle (see `eink-design-language`).
- **There is no animation without this branch.** Whoever animates delivers both paths.

## Patterns

```kotlin
val eink = LocalEinkMode.current
AnimatedVisibility(
    visible = expanded,
    enter = if (eink) EnterTransition.None else expandVertically(expandFrom = Alignment.Top),
    exit  = if (eink) ExitTransition.None  else shrinkVertically(shrinkTowards = Alignment.Top),
) { /* … */ }
```

- **Expand/collapse:** `expandVertically`/`shrinkVertically` (height only, vertically from the
  top) — **never** the default `expandIn`/`shrinkOut`, which shrinks diagonally into the corner.
- **Loading indicator:** always use `LoadingIndicator` (E-Ink: static "Loading…" text,
  smartphone: spinner) — never `CircularProgressIndicator` directly.
- **Icon animations:** always via **`AnimatedAppIcon(imageVector, animation, running)`**
  (`app/ui/components/AnimatedAppIcon.kt`) — the **one** gated home for animated icons
  (current state, 2026-06-15). LCD: continuously while `running`; E-Ink: **one** limited
  rotation/a bob at start, then static (no continuous ghosting); nothing animates when
  `running == false`. Motion is decided centrally here via `LocalEinkMode` — **never** animate an
  icon directly with raw, ungated `animate*`/`rotate`. `IconAnimation` is the additive vocabulary
  (`SpinClockwise`, `BobVertical`); new animation = new variant + branch in `iconAnimationPlan`.
  (Used in the "About" update section: refresh spins at `Checking`, download bobs at `installing`.)
- **`animate*AsState` / `Animatable`:** set duration to `0` or write the target value directly
  when `eink` — or skip entirely.
- **`Crossfade`, `AnimatedContent`:** replace with direct `if`/`when` rendering in the E-Ink path.

## References

Concretizes "No animations" from `eink-design-language.md` (binding) and the partial-update
anti-pattern from the `komga-eink-ui-polish` skill. Belongs to [[project-komga-eink-reader]].
