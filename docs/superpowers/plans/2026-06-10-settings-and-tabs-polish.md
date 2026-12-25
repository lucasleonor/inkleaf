# Plan: Settings & tab polish (straightening out the design language)

**Branch:** `feat/reader-ui-polish` (after merge `feat/source-agnostic-integration`)
**Companions:** `docs/mockups/settings-redesign.{html,png}`, `docs/mockups/tabs-redesign.{html,png}`

Goal: fix the remaining design-language violations left after the merge — no
cover-grid rebuilds, no architecture change. Token-/i18n-faithful, accent via
`LocalDesignTokens` (mono = black, Kaleido = #445A86, LCD = vivid indigo).

## Invariants
- Visible text **always** i18n (DE+EN, compile parity via the `Strings` interface).
- Icons **only** `AppIcons.*` (Lucide), never Material icons.
- No naked Material controls (`Checkbox`/`FilterChip`/`Button`) — app components.
- Accent never hardcoded, never coupled to motion — `LocalDesignTokens.current.accent`.
- One line weight (`EinkTokens.hairline`), one tile gap (`EinkTokens.tileGap`).

## Settings

- **S1 — Source-type toggle (`SettingsContent.kt` ConnectionModal):** two raw `Button`/
  `EinkOutlinedButton` → `SegmentedChoiceRow` (label `serverSectionKind`, keys
  `KOMGA`/`OPDS`). `FieldCaption` is dropped (the segment carries the label).
- **S2 — ChoiceRow checkmark (`EinkComponents.kt` ChoiceRow):** check `tint` from
  `colorScheme.onSurface` → `LocalDesignTokens.current.accent`. App-wide (theme/language/
  picker). Mono unchanged (accent = black).
- **S3 — "About" (`SettingsContent.kt` AboutContent):** info rows version · device ·
  license (AGPL-3.0) · source-code link. New keys `aboutLicense`, `aboutSourceCode`.

## Tabs

- **T1 — Libraries dialog (`GroupsScreen.kt` LibraryEditDialog):** Material `Checkbox`
  list → `ChoiceRow` rows (checkmark = selected, multi-select). `FilterChip` row
  (fallback type) → `SegmentedChoiceRow` (keys `""`=Auto / `MANGA` / `COMIC` / `NOVEL` /
  `WEBTOON`).
- **T2 — Browse empty/error + i18n (`LibraryScreen.kt`):** hardcoded snackbar strings
  (`:51-53`) + "Retry" (`:106`) → i18n. Error state → line-art icon (`AppIcons.Library`)
  + text + `EinkOutlinedButton`. New keys: `fun downloadingChapters(count)`,
  `downloadComplete`, `fun downloadFailed(msg)`, `retry`.
- **T3 — Lines & grid:** `TypeChip` border `1.dp` → `EinkTokens.hairline`. Library grid
  `4.dp` → `EinkTokens.tileGap` (= Groups, 8). Title band Series+Group → shared
  `TileTitleBand` composable (one scrim/text constant instead of 2× hardcoded `Color.Black`/`10.sp`).

## Order (test-driven where there is logic)
1. i18n keys into the `Strings` interface + StringsDe/StringsEn (compile parity = the test).
2. Extract `TileTitleBand` (behavior-preserving) → SeriesTile + GroupTile on top of it.
3. S2 ChoiceRow accent (1 line, app-wide).
4. S1, S3, T1, T2, T3 — pure UI wiring via existing components.
5. `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest` green.
```
