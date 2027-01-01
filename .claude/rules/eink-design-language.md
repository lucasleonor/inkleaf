# E-Ink design language (mandatory)

The target device is an **E-Ink display** (Onyx Boox Go Color 7 Gen2): slow refresh, ghosting,
muted Kaleido colors, no smooth animation. The design language is therefore a **technical
necessity, not a matter of taste**. Every UI work follows it (Spec §8).

## The rules

- **Depth via borders, not shadows:** 1.5px border (`MaterialTheme.colorScheme.outline`), rounded
  corners 8px. No elevation, no gradients, no ripple — flat Material3.
- **No animations:** immediate state changes + targeted refresh instead of transitions/fades/slides.
  (`AnimatedVisibility` for simple expand/collapse is ok, but no motion frills.)
- **Maximum contrast, monochrome:** white background / black text (dark mode inverted). **No accent
  color** — accent = solid black, or inverted white. Theme: `app/ui/theme/Theme.kt`.
- **Icons:** **Lucide** (uniform outline stroke, generated as `ImageVector` with E-Ink stroke
  2.5px) — monochrome, E-Ink-bold. Central registry `app/ui/icons/AppIcons.kt` (SSOT), generated
  via `tools/icons`; never Material icons, never scattered icons. **Replaceable (current state,
  2026-06-12, I1):**
  `AppIcons.*` delegates via `ActiveIconPack`/`IconKey` to the active icon pack (default =
  `DefaultIconPack`, today's Lucide map) — one pack replaces glyphs app-wide without call-site
  changes (`app/ui/icons/IconPack.kt`). Deliberately **process-global** instead of
  `CompositionLocal` (data class fields read `AppIcons.*` outside Composition). New need =
  `IconKey` + mapping in `DefaultIconPack`.
  Details: `komga-eink-ui-polish` skill, section "Icon system".
- **Labeled action icons:** in the Boox-native look, actions carry text labels, not just glyphs.
- **`BaseDialog`:** one composable as the basis for **all** dialogs — sticky header/footer,
  scrolling body, hardware back = cancel. **Max. one dialog** at a time above the main view.
- **Reader chrome:** tap center = toggle bars, otherwise immersive. Hardware buttons + tap zones
  page.
- **Control refresh deliberately:** run visible state changes through
  `OnyxRefresher`/`EinkController` (partial while paging, full after N partials / on image change)
  — don't invalidate blindly.
  (A device-independent `RefreshScheduler` is *target*, not yet built — see
  `architecture-seams.md`.)

## Layout note from practice

Balance matters on 7": don't keep cards artificially small (e.g. hero card with a large cover
carrying the title), omit granular metadata that nobody scans on E-Ink. Verify on real Boox
geometry — the `eink_test` emulator is set to **1264×1680 @ 300dpi** (= real Boox dimensions, see
[[local-test-komga]]).

## i18n coupling

Visible text **always** via `i18n` (type-safe keys, DE+EN, compile-time parity). Proper umlauts
and eszett. Show raw values from sources (status `ONGOING` etc.) localized, never pass them
through.

> Note: there is a `komga-eink-ui-polish` skill (Onyx look, UI entry point + index) and an ongoing
> UI refactor in branch `feat/eink-ui-refactor` (see [[eink-ui-refactor-worktree]]). When doing UI
> work, consult there/this skill — this rule is the binding short version of the spec.

Belongs to [[project-komga-eink-reader]].
